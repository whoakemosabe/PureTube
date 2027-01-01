@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.hhst.youtubelite.player.engine

import com.hhst.youtubelite.player.datasource.PlaybackRecovery
import com.hhst.youtubelite.player.datasource.PlaybackRecovery.Reason as RecoveryReason
import com.hhst.youtubelite.diagnostics.DiagnosticOutcome
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import com.hhst.youtubelite.diagnostics.AppLog
import com.hhst.youtubelite.diagnostics.DiagnosticRedaction
import com.hhst.youtubelite.extension.PreferenceKeys
import com.hhst.youtubelite.extractor.Metadata
import com.hhst.youtubelite.extractor.Stream
import com.hhst.youtubelite.extractor.InvalidMediaResponseException
import com.hhst.youtubelite.player.datasource.AudioTrackIdentity
import com.hhst.youtubelite.player.datasource.StreamSelection
import com.hhst.youtubelite.player.datasource.SubtitleSelection
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun PlaybackEngine.handleEnded() {
    if (playJob?.isActive == true || rebuildJob?.isActive == true) return
    if (attachedGeneration != playbackGeneration.get()) return
    progressWatchdog.reset("completed")
    playbackOperation?.finish(DiagnosticOutcome.SUCCESS, "ended")
    persistPosition()
    when (_snapshot.value.loopMode) {
        LoopMode.LOOP_ONE -> Unit // REPEAT_MODE_ONE already replays
        LoopMode.PAUSE_AT_END -> Unit
        LoopMode.QUEUE_NEXT, LoopMode.QUEUE_RANDOM -> {
            if (localDivergedFromReceiver()) return
            onEnded?.invoke()
        }
    }
}

internal fun PlaybackEngine.handleError(error: PlaybackException) {
    if (attachedGeneration != playbackGeneration.get()) return
    if (castPlayer != null && !localDivergedFromReceiver()) {
        playerLog("local_source_failed_while_casting", mapOf("error_code" to error.errorCode))
        publish()
        return
    }
    val videoId = _snapshot.value.videoId
    val attempt = playbackAttempt?.takeIf { it.videoId == videoId }
    val metadata = currentMetadata
    // Ownership: an error fired from media a pending load is replacing
    // (old video still attached) must not drive recovery — same
    // metadata/snapshot identity guard as refreshCastUrl.
    if (metadata != null && metadata.id != videoId) return
    if (_snapshot.value.subtitleKey != null && (isTextRendererError(error) || isSubtitleSourceError(error))) {
        recoverFromTextError(error)
        return
    }
    if (attempt != null && metadata != null && recoverFromDecoderError(error, attempt, metadata)) return
    // A live stream that buffered past the server's window (a long stall, a network
    // drop) cannot resume where it was; Media3's answer is to rejoin the live edge.
    // Without this every long live watch eventually ended in the error screen.
    if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW &&
        activePlayer() === player && attempt?.tryLiveRejoin() == true) {
        playerLog("recovery_live_rejoin", mapOf("attempt" to attempt.liveRejoins))
        player.seekToDefaultPosition()
        player.prepare()
        return
    }
    var reason = recoveryReason(error)
    val causes = generateSequence<Throwable>(error) { it.cause }.take(8).toList()
    val failedRequest = causes.filterIsInstance<HttpDataSource.HttpDataSourceException>().firstOrNull()
    val invalidResponse = causes.filterIsInstance<InvalidMediaResponseException>().firstOrNull()
    playerLog("recovery_decision", mapOf("reason" to (reason?.name ?: "unsupported"), "light_attempts" to (attempt?.lightRefreshes ?: 0), "full_attempts" to (attempt?.fullRefreshes ?: 0)), critical = false)
    val stream = currentStream

    val rejection = reason?.rejection
    val failedUri = if (rejection != null) failingUri(error) else null
    // YouTube refuses some answers of the main client at random, and its next one often plays at
    // full quality. Ask it once more before setting it aside for the lower-quality backups.
    val freshAnswer = reason == RecoveryReason.HTTP_403 && videoId != null && metadata?.isLive != true &&
        failedUri?.let { extractor.mediaClient(it.toString()) } == com.hhst.youtubelite.extractor.StreamClient.VISIONOS &&
        attempt?.tryFreshAnswer() == true
    val rejectedProfile = if (freshAnswer) com.hhst.youtubelite.extractor.StreamClient.VISIONOS
    else if (videoId != null && rejection != null) failedUri?.let {
        extractor.noteMediaRejected(videoId, it.toString(), rejection, diagnosticContext)
    } else null
    if (rejection != null) playerLog("recovery_client_feedback", mapOf(
        "applied" to (rejectedProfile != null && !freshAnswer), "ask_again" to freshAnswer, "client" to rejectedProfile?.name,
        "reason" to if (rejectedProfile != null) rejection.code else "unknown_or_stale_request_plan"))
    attempt?.recordRecovery(mapOf(
        "reason" to reason?.name, "error_name" to error.errorCodeName, "client" to (rejectedProfile ?: invalidResponse?.client)?.name,
        "http_status" to (causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode ?: invalidResponse?.statusCode),
        "content_type" to invalidResponse?.contentType, "transport_method" to invalidResponse?.method,
        "cause" to causes.lastOrNull()?.let { DiagnosticRedaction.text("${it.javaClass.name}: ${it.message.orEmpty()}").take(512) },
        "request" to failedRequest?.let { DiagnosticRedaction.resource(it.dataSpec.uri.toString()) },
    ))

    // A failed CDN connection does not invalidate the client or its tokens. Reuse
    // the already issued HLS path before re-extracting the same direct URLs.
    if (reason == RecoveryReason.TRANSPORT_FAILED &&
        stream != null && metadata != null && !metadata.isLive &&
        _snapshot.value.videoFormat != null && !stream.hlsUrl.isNullOrBlank() &&
        attempt?.tryTransportManifest() == true) {
        val manifest = Stream().also { it.copyFrom(stream); it.formats = emptyList() }
        playerLog("recovery_transport_manifest", mapOf("protocol" to "HLS"))
        rebuildAtCurrentPosition(manifest, metadata, startMs = player.currentPosition, reloadCast = true)
        return
    }

    // Refresh the source once with the current session and tokens. A transport failure
    // is evidence about the connection, so it must not reset tokens or blame a client.
    if (reason?.needsLightRefresh == true) {
        if (videoId != null && attempt?.tryLightRefresh() == true) {
            playerLog("recovery_light_refresh", mapOf("reason" to reason.name, "attempt" to attempt.lightRefreshes))
            val position = player.currentPosition
            nextPlaybackGeneration()
            playJob?.cancel()
            rebuildJob?.cancel()
            playJob = scope.launch {
                _snapshot.value = _snapshot.value.copy(isBuffering = true, error = null)
                skipSeekInProgress = true
                withContext(Dispatchers.IO) { extractor.invalidateStream(videoId) }
                loadInternal(
                    videoId, reExtract = false,
                    requestUrl = _snapshot.value.url,
                    startPositionMs = position,
                )
            }
            return
        }
        // A local account/route fence is not a server refusal. Do not consume
        // the 403 fallback chain or reset the challenge runtime for it.
        reason = reason.afterLightBudget()
    }

    if (reason?.rejection != null && stream != null && metadata != null && attempt?.tryBackup() == true) {
        // The failed request owns its client. Selected video/audio and the current manifest
        // can belong to different clients, especially after a fresh extraction or prefetch.
        val profile = rejectedProfile ?: stream.formats.firstOrNull {
            it.url == failedUri?.toString()
        }?.requestPlan?.client
        val backup = profile?.let(stream::excluding)
        if (backup != null && runCatching { resolveSource(backup, metadata) }.isSuccess) {
            currentStream = backup
            rebuildAtCurrentPosition(backup, metadata, startMs = player.currentPosition, reloadCast = true)
            return
        }
    }

    // Adaptive failure → muxed only if a muxed itag the resolver would
    // actually select can play (sidx ranges or a poToken). VR formats are
    // excluded by preferPlayable; counting them viable makes the forceMuxed
    // rebuild throw instead of reaching the re-extract recovery below.
    if (reason == RecoveryReason.TRANSPORT_FAILED && !muxedFallbackActive && stream != null && metadata != null) {
        val muxedViable = stream.formats.any {
            StreamSelection.isMuxed(it) && !StreamSelection.isAndroidVr(it) &&
                (it.requestPlan != null || it.hasDashRanges || it.url.contains("&pot="))
        }
        if (muxedViable) {
            val position = player.currentPosition
            muxedFallbackActive = true
            attempt?.recovering()
            rebuildAtCurrentPosition(stream, metadata, forceMuxed = true, startMs = position, reloadCast = true)
            return
        }
    }

    // One more answer from the main client, then one full session/token refresh without it,
    // followed by one existing compatible backup.
    if (reason?.rejection != null &&
        videoId != null && (freshAnswer || attempt?.tryFullRefresh() == true)
    ) {
        muxedFallbackActive = false
        val position = player.currentPosition
        nextPlaybackGeneration()
        playJob?.cancel()
        rebuildJob?.cancel()
        playJob = scope.launch {
            _snapshot.value = _snapshot.value.copy(isBuffering = true, error = null)
            skipSeekInProgress = true
            loadInternal(
                videoId, reExtract = true,
                requestUrl = _snapshot.value.url,
                startPositionMs = position,
            )
        }
        return
    }

    val report = failureReport(error, "playback")
    _snapshot.value = _snapshot.value.copy(
        isBuffering = false,
        // play()/playOrPause() check this to reload instead of issuing a
        // no-op playWhenReady against an idle-with-error player.
        prepared = false,
        error = report.summary,
        failureReport = report,
    )
    playbackOperation?.finish(DiagnosticOutcome.FAILURE, reason?.name ?: "playback_error")
}

/**
 * A video or audio decoder failed (could not start, the stream exceeds what it handles, or it
 * broke mid-play). Re-extracting gives the same formats and the same failure, so rebuild
 * without what failed: HDR first, then that codec (VP9 → H.264), then the muxed 360p stream.
 * Without this, a video whose top format the TV over-reports ended on the error screen.
 */
internal fun PlaybackEngine.recoverFromDecoderError(
    error: PlaybackException, attempt: PlaybackAttempt, metadata: Metadata,
): Boolean {
    val exo = error as? ExoPlaybackException ?: return false
    if (exo.type != ExoPlaybackException.TYPE_RENDERER || metadata.isLive) return false
    val stream = currentStream ?: return false
    val failed = exo.rendererFormat
    val mime = failed?.sampleMimeType.orEmpty()
    val audio = MimeTypes.isAudio(mime)
    if (!audio && !MimeTypes.isVideo(mime) && failed != null) return false
    if (!attempt.tryDecoderFallback()) return false
    val hdr = !audio && failed?.colorInfo?.colorTransfer.let {
        it == C.COLOR_TRANSFER_ST2084 || it == C.COLOR_TRANSFER_HLG
    }
    val family = if (audio) null else StreamSelection.failedFamily(mime, failed?.codecs)
    val audioKey = if (audio) (failed?.codecs ?: mime.substringAfter('/')).substringBefore('.').lowercase() else null
    val kept = stream.formats.filter { f ->
        when {
            failed == null || StreamSelection.isMuxed(f) -> true
            audio -> !f.audioOnly || f.codec?.substringBefore('.')?.lowercase() != audioKey
            hdr -> !f.videoOnly || !StreamSelection.isHdr(f)
            family != null -> !f.videoOnly || StreamSelection.codecPriority(f.codec) != family
            else -> true
        }
    }
    val narrowed = kept.size < stream.formats.size && kept.any { it.videoOnly } && kept.any { it.audioOnly }
    playerLog("recovery_decoder_fallback", mapOf(
        "error_name" to error.errorCodeName, "mime" to mime, "codecs" to failed?.codecs, "hdr" to hdr,
        "height" to failed?.height, "narrowed" to narrowed, "attempt" to attempt.decoderFallbacks,
    ))
    attempt.recordRecovery(mapOf("reason" to "DECODER", "error_name" to error.errorCodeName, "mime" to mime, "codecs" to failed?.codecs))
    if (narrowed) {
        val safer = Stream().also { it.copyFrom(stream); it.formats = kept }
        rebuildAtCurrentPosition(safer, metadata, startMs = player.currentPosition, reloadCast = true)
        return true
    }
    if (muxedFallbackActive || stream.formats.none { StreamSelection.isMuxed(it) && !StreamSelection.isAndroidVr(it) }) return false
    muxedFallbackActive = true
    rebuildAtCurrentPosition(stream, metadata, forceMuxed = true, startMs = player.currentPosition, reloadCast = true)
    return true
}

internal fun PlaybackEngine.recoveryReason(error: PlaybackException): RecoveryReason? = PlaybackRecovery.classify(error)

internal fun PlaybackEngine.failingUri(error: PlaybackException): Uri? {
    val seen = mutableSetOf<Throwable>()
    var cause: Throwable? = error
    while (cause != null && seen.add(cause)) {
        if (cause is HttpDataSource.HttpDataSourceException && PlaybackRecovery.classify(cause)?.rejection != null) {
            return cause.dataSpec.uri
        }
        cause = cause.cause
    }
    return null
}

internal fun PlaybackEngine.isTextRendererError(error: PlaybackException): Boolean {
    val exo = error as? ExoPlaybackException
    if (exo != null && exo.type == ExoPlaybackException.TYPE_RENDERER) {
        val mime = exo.rendererFormat?.sampleMimeType.orEmpty()
        if (mime.startsWith("text/") ||
            mime.contains("ttml", ignoreCase = true) ||
            mime.contains("x-media3-cues", ignoreCase = true)
        ) {
            return true
        }
        if (exo.rendererName?.contains("Text", ignoreCase = true) == true) return true
    }
    var cause: Throwable? = error
    while (cause != null) {
        val msg = cause.message.orEmpty()
        if (msg.contains("Legacy decoding is disabled", ignoreCase = true) ||
            msg.contains("application/ttml+xml", ignoreCase = true) ||
            msg.contains("application/x-media3-cues", ignoreCase = true)
        ) {
            return true
        }
        cause = cause.cause
    }
    return false
}

internal fun PlaybackEngine.isSubtitleSourceError(error: PlaybackException): Boolean {
    val urls = SubtitleSelection.select(currentStream?.subtitles.orEmpty(), _snapshot.value.subtitleKey)
        .map { Uri.parse(it.url) }.toSet()
    return generateSequence<Throwable>(error) { it.cause }.take(8)
        .filterIsInstance<HttpDataSource.HttpDataSourceException>().any { it.dataSpec.uri in urls }
}

internal fun PlaybackEngine.recoverFromTextError(error: PlaybackException) {
    val stream = currentStream ?: return
    val metadata = currentMetadata ?: return
    playerLog("subtitle_disabled", mapOf("error_code" to error.errorCode), error)
    applySubtitle(null)
    // Disabling the renderer leaves a failed merged source attached. Remove that source too.
    rebuildAtCurrentPosition(stream, metadata, subtitleKey = null)
}

internal fun PlaybackEngine.rebuildAtCurrentPosition(
    stream: Stream,
    metadata: Metadata,
    preferredQuality: String? = pinnedQuality,
    audioTrackKey: String? = _snapshot.value.audioTrackKey,
    forceMuxed: Boolean = muxedFallbackActive,
    startMs: Long = player.currentPosition,
    subtitleKey: String? = _snapshot.value.subtitleKey,
    reloadCast: Boolean = false,
) {
    val speed = activePlayer().playbackParameters.speed
    if (preferredQuality != null) pinnedQuality = preferredQuality
    val generation = nextPlaybackGeneration()
    val context = beginDiagnostics(metadata.id, generation)
    val rebuilding = AppLog.operation(AppLog.Category.PLAYER, "rebuild", context.child(), mapOf("quality" to preferredQuality, "force_muxed" to forceMuxed))
    rebuildJob?.cancel()
    rebuildJob = scope.launch {
        _snapshot.value = _snapshot.value.copy(isBuffering = true)
        try {
            val source = withContext(Dispatchers.IO) {
                resolver.resolve(
                    stream, metadata, preferredQuality, audioTrackKey, forceMuxed,
                    subtitleKey,
                    diagnosticContext = context,
                )
            }
            coroutineContext.ensureActive()
            if (!stillCurrent(generation)) return@launch
            // Audio discovery can rebuild from a different catalog. Keep it
            // as the active pool for subsequent quality and Default picks.
            currentStream = stream
            currentMetadata = metadata
            // Clear just before the swap: the old source keeps playing (and
            // its pin) while the resolve runs and must not adapt up in the gap.
            clearVideoConstraints()
            pinnedQuality = preferredQuality
            applyPreferredQualityConstraint(source)
            attachedContext = context
            player.setMediaSource(source.mediaSource, startMs)
            player.setPlaybackSpeed(speed)
            player.prepare()
            attachedGeneration = generation
            // A rebuild while casting retargets the paused local player
            // only (quality/audio picks are remembered and take effect
            // when the session ends); the receiver keeps playing until
            // onCastManifestReload recasts.
            player.playWhenReady = castPlayer == null && userWantsPlay
            rememberAudio(source.audioFormat)
            adaptiveVideoPool = source.videoFormats
            val discoveredAudio = audioSupplement?.takeIf { it.first.id == metadata.id }?.second?.formats.orEmpty()
            val audioChoices = AudioTrackIdentity.choices(stream.formats + discoveredAudio)
            _snapshot.value = _snapshot.value.copy(
                qualityLabel = pinnedQuality,
                audioTrackKey = source.audioFormat?.let { AudioTrackIdentity.key(it) }
                    ?: audioTrackKey,
                audioTracks = audioChoices,
                subtitleKey = subtitleKey,
                prepared = true,
                isBuffering = false,
                error = null,
                failureReport = null,
                videoFormat = source.videoFormat,
                audioFormat = source.audioFormat,
            )
            publishRenditionAudio()
            rebuilding.finish(DiagnosticOutcome.SUCCESS, "media_source_submitted")
            if (reloadCast && castPlayer != null) {
                handler.post { onCastManifestReload?.invoke() }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) { rebuilding.finish(DiagnosticOutcome.CANCELLED, "rebuild_cancelled"); throw t }
            if (!stillCurrent(generation)) return@launch
            rebuilding.finish(DiagnosticOutcome.FAILURE, "rebuild_failed", t)
            if (diagnosticContext == context) playbackOperation?.finish(DiagnosticOutcome.FAILURE, "rebuild_failed", t)
            val report = failureReport(t, "rebuild")
            if (castPlayer != null && !localDivergedFromReceiver()) {
                publish()
            } else {
                _snapshot.value = _snapshot.value.copy(isBuffering = false, error = report.summary, failureReport = report)
            }
        } finally { rebuilding.finish(DiagnosticOutcome.SUPERSEDED, "generation_replaced") }
    }
}

/**
 * `use_original_title`: swaps the localized title for the oEmbed canonical
 * one. Off-main fetch; a stale result is dropped when the video changed.
 */
internal fun PlaybackEngine.maybeFetchOriginalTitle(videoId: String, localizedTitle: String) {
    val fetcher = titleFetcher ?: return
    if (!prefs.isEnabled(PreferenceKeys.USE_ORIGINAL_TITLE)) return
    if (localizedTitle.isBlank()) return
    scope.launch {
        val original = withContext(Dispatchers.IO) { fetcher.fetchOriginalTitle(videoId) }
        if (original != null &&
            videoId == _snapshot.value.videoId &&
            original != _snapshot.value.title
        ) {
            _snapshot.value = _snapshot.value.copy(title = original)
            // Recast in progress: the receiver still plays the previous video,
            // so this title is not published on its notification.
            publishNotification(activePlayer(), title = original)
        }
    }
}
