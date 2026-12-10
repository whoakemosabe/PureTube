@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.hhst.youtubelite.player.engine

import com.hhst.youtubelite.player.engine.PlaybackEngine.Companion.TAG
import android.util.Log
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import com.hhst.youtubelite.R
import com.hhst.youtubelite.diagnostics.AppLog
import com.hhst.youtubelite.diagnostics.PlaybackFailureReport
import com.hhst.youtubelite.diagnostics.AndroidDiagnosticState
import com.hhst.youtubelite.diagnostics.DiagnosticRedaction
import com.hhst.youtubelite.BuildConfig
import android.os.Build
import com.hhst.youtubelite.extractor.Format
import com.hhst.youtubelite.extractor.PlaybackResolutionException
import com.hhst.youtubelite.extractor.InvalidMediaResponseException

internal fun PlaybackEngine.playbackFailed(t: Throwable): String {
    Log.w(TAG, "playback failed", t)
    val causes = generateSequence(t) { it.cause }.take(12).toList()
    val verification = causes.filterIsInstance<PlaybackResolutionException>()
        .any { it.error.kind == com.liskovsoft.youtubeapi.videoinfo.V2.RequestFailure.VERIFICATION }
    return appContext.getString(when {
        PlaybackSignInRecovery.askToSignInAgain(t, com.hhst.youtubelite.data.media.MediaSession.signedIn(),
            android.os.SystemClock.elapsedRealtime(), signInRenewedAtMs) -> R.string.player_sign_in_again
        verification -> R.string.player_verification_required
        causes.any { it.message == "LIVE_STREAM_SOURCE_UNAVAILABLE" } -> R.string.player_live_unavailable
        else -> PlaybackNetworkMessage.resource(t, AndroidDiagnosticState.networkSnapshot()["connected"] as? Boolean)
            ?: R.string.player_error
    })
}

internal fun PlaybackEngine.failureReport(error: Throwable, phase: String): PlaybackFailureReport {
    val state = _snapshot.value
    val attempt = playbackAttempt?.takeIf { it.videoId == state.videoId }
    val stream = currentStream.takeIf { currentMetadata?.id == state.videoId }
    val causes = generateSequence(error) { it.cause }.take(8).toList()
    val resolution = causes.filterIsInstance<PlaybackResolutionException>().firstOrNull()
    val request = causes.filterIsInstance<HttpDataSource.HttpDataSourceException>().firstOrNull()
    val response = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
    val invalidResponse = causes.filterIsInstance<InvalidMediaResponseException>().firstOrNull()
    val plan = stream?.hlsRequestPlan ?: stream?.dashRequestPlan ?: stream?.formats?.firstNotNullOfOrNull { it.requestPlan }
    fun format(value: Format?) = value?.let {
        mapOf("itag" to it.itag, "mime" to it.mimeType, "codec" to it.codec,
            "height" to it.height, "bitrate" to it.bitrate, "client" to it.requestPlan?.client?.name)
    }
    val fields = linkedMapOf<String, Any?>(
        "position_ms" to player.currentPosition, "duration_ms" to state.durationMs,
        "buffered_ms" to player.bufferedPosition, "prepared" to state.prepared,
        "first_frame" to state.firstFrameRendered, "play_when_ready" to userWantsPlay,
        "live" to state.isLive, "quality" to state.qualityLabel, "active_quality" to state.activeQuality,
        "video" to format(state.videoFormat), "audio" to format(state.audioFormat),
        "video_decoder" to state.diagnostics.videoDecoder, "audio_decoder" to state.diagnostics.audioDecoder,
        "video_codec" to state.diagnostics.videoCodec, "audio_codec" to state.diagnostics.audioCodec,
        "video_width" to state.diagnostics.width, "video_height" to state.diagnostics.height,
        "video_bitrate" to state.diagnostics.videoBitrate, "audio_bitrate" to state.diagnostics.audioBitrate,
        "account_state" to (plan?.session?.account?.name ?: resolution?.diagnostics?.accountState),
        "configuration_source" to (plan?.session?.configurationSource ?: resolution?.diagnostics?.configurationSource),
        "network_generation" to (plan?.session?.networkGeneration ?: resolution?.diagnostics?.networkGeneration),
        "hls_client" to stream?.hlsRequestPlan?.client?.name, "dash_client" to stream?.dashRequestPlan?.client?.name,
        "format_count" to stream?.formats?.size, "light_refreshes" to (attempt?.lightRefreshes ?: 0),
        "full_refreshes" to (attempt?.fullRefreshes ?: 0), "backup_attempted" to (attempt?.backupAttempted ?: false),
        "muxed_fallback" to muxedFallbackActive,
        "recovery_history" to attempt?.history.orEmpty(),
        "error_code" to ((error as? PlaybackException)?.errorCode ?: resolution?.error?.kind?.name),
        "error_name" to ((error as? PlaybackException)?.errorCodeName ?: resolution?.error?.code),
        "transport_cause" to resolution?.error?.cause,
        "http_status" to (response?.responseCode ?: invalidResponse?.statusCode ?: resolution?.error?.status),
        "content_type" to (response?.headerFields?.entries?.firstOrNull { it.key.equals("content-type", true) }?.value?.firstOrNull() ?: invalidResponse?.contentType),
        "transport_method" to invalidResponse?.method, "failed_client" to invalidResponse?.client?.name,
        "request_method" to request?.dataSpec?.httpMethodString,
        "request_position" to request?.dataSpec?.position, "request_length" to request?.dataSpec?.length,
        "player_attempts" to resolution?.diagnostics?.attempts?.map { attempt ->
            mapOf("client" to attempt.client.name, "status" to attempt.status,
                "outcome" to (attempt.error?.code ?: "PLAYABLE"), "duration_ms" to attempt.elapsedMs,
                "transport_cause" to attempt.error?.cause)
        },
    )
    request?.let { fields["request"] = DiagnosticRedaction.resource(it.dataSpec.uri.toString()) }
    val report = PlaybackFailureReport.create(playbackFailed(error), error, phase, diagnosticContext,
        mapOf("app_version" to BuildConfig.VERSION_NAME, "build_id" to BuildConfig.DIAGNOSTIC_BUILD_ID,
            "build_type" to BuildConfig.BUILD_TYPE, "android_sdk" to Build.VERSION.SDK_INT,
            "android_release" to Build.VERSION.RELEASE, "manufacturer" to Build.MANUFACTURER,
            "model" to Build.MODEL, "network" to AndroidDiagnosticState.networkSnapshot()),
        fields, AppLog.recent(diagnosticContext))
    playerLog("terminal_failure", mapOf("report_id" to report.id, "phase" to phase), error)
    return report
}
