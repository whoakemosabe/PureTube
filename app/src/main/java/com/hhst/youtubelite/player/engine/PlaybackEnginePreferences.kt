@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.hhst.youtubelite.player.engine

import com.hhst.youtubelite.player.engine.PlaybackEngine.Companion.PROGRESS_TTL_MS
import com.hhst.youtubelite.player.engine.PlaybackEngine.Companion.KEY_SPEED
import com.hhst.youtubelite.player.engine.PlaybackEngine.Companion.KEY_QUALITY
import com.hhst.youtubelite.player.engine.PlaybackEngine.Companion.KEY_SHORTS_SPEED
import com.hhst.youtubelite.player.engine.PlaybackEngine.Companion.KEY_SHORTS_QUALITY
import com.hhst.youtubelite.player.engine.PlaybackEngine.Companion.KEY_LOOP_MODE
import com.hhst.youtubelite.player.engine.PlaybackEngine.Companion.KEY_SHORTS_LOOP_MODE
import com.hhst.youtubelite.player.engine.PlaybackEngine.Companion.KEY_SUBTITLE
import com.hhst.youtubelite.player.engine.PlaybackEngine.Companion.KEY_SUBTITLE_OFF
import android.content.Context
import androidx.media3.common.Player
import com.hhst.youtubelite.extension.PreferenceKeys
import com.hhst.youtubelite.extractor.Format
import com.hhst.youtubelite.extractor.PlaybackDemand
import com.hhst.youtubelite.player.datasource.CodecCapabilities
import com.hhst.youtubelite.player.datasource.StreamSelection
import com.hhst.youtubelite.player.PlaybackDefaults

internal fun PlaybackEngine.persistPosition() {
    // Load fence: with a load in flight the snapshot's videoId is the NEW
    // video while position/duration still come from the old player —
    // persisting would write the old position under the new video's key.
    if (!_snapshot.value.prepared || com.hhst.youtubelite.data.media.MediaSession.privateBrowsing()) return
    val videoId = _snapshot.value.videoId ?: return
    val p = if (localDivergedFromReceiver()) player else activePlayer()
    val ended = p.playbackState == Player.STATE_ENDED
    when (PlaybackProgress.write(p.currentPosition, p.duration, ended)) {
        PlaybackProgress.Write.CLEAR -> cache.invalidate(progressKey(videoId))
        PlaybackProgress.Write.SAVE ->
            if (prefs.isEnabled(PreferenceKeys.REMEMBER_LAST_POSITION)) {
                cache.put(
                    progressKey(videoId),
                    ResumePoint(p.currentPosition),
                    PROGRESS_TTL_MS,
                )
            }
        PlaybackProgress.Write.SKIP -> Unit
    }
}

/** Shorts remember their own speed and quality: a talk at 1.5x doesn't speed up the next Short. */
internal val PlaybackEngine.remembersSpeed: Boolean
    get() = prefs.isEnabled(if (shortsMode) PreferenceKeys.REMEMBER_SHORTS_PLAYBACK else PreferenceKeys.REMEMBER_PLAYBACK_SPEED)

internal val PlaybackEngine.remembersQuality: Boolean
    get() = prefs.isEnabled(if (shortsMode) PreferenceKeys.REMEMBER_SHORTS_PLAYBACK else PreferenceKeys.REMEMBER_QUALITY)

internal val PlaybackEngine.speedKey: String get() = if (shortsMode) KEY_SHORTS_SPEED else KEY_SPEED
internal val PlaybackEngine.qualityKey: String get() = if (shortsMode) KEY_SHORTS_QUALITY else KEY_QUALITY

internal fun PlaybackEngine.rememberedSpeed(): Float =
    if (remembersSpeed) cache.get(speedKey, String::class.java)?.toFloatOrNull() ?: 1f else 1f

internal fun PlaybackEngine.rememberedLoopMode(): LoopMode =
    cache.get(if (shortsMode) KEY_SHORTS_LOOP_MODE else KEY_LOOP_MODE, String::class.java)
        ?.toIntOrNull()
        ?.let(LoopMode::fromPersisted)
        ?.takeUnless { shortsMode && it == LoopMode.QUEUE_RANDOM }
        ?: if (shortsMode) LoopMode.LOOP_ONE else LoopMode.QUEUE_NEXT

internal fun PlaybackEngine.rememberedQuality(): String? =
    if (remembersQuality) cache.get(qualityKey, String::class.java) else null

internal fun PlaybackEngine.playbackDemand(videoId: String? = _snapshot.value.videoId) = PlaybackDemand(
    (if (videoId == _snapshot.value.videoId) pinnedQuality else startQuality())
        ?.let(StreamSelection::parseHeight) ?: 0,
    audioPreference?.takeIf { videoId == _snapshot.value.videoId && it.startsWith("id:") }?.removePrefix("id:"), false,
    setOf("avc", "vp9", "vp09", "hvc", "hev") +
        if (CodecCapabilities.isDecodable(
                Format(codec = "av01", height = 1080))) setOf("av01") else emptySet())

/** Captions for a video: the viewer's own pick for it, else Settings' default (see [PlaybackDefaults]). */
internal fun PlaybackEngine.startSubtitleKey(subtitles: List<com.hhst.youtubelite.extractor.Subtitle>): String? {
    if (captionChosenFor != null && captionChosenFor == _snapshot.value.videoId) return _snapshot.value.subtitleKey
    return PlaybackDefaults.startCaption(rememberedSubtitleKey(), prefs.isEnabled(PreferenceKeys.CAPTIONS_ON),
        PlaybackDefaults.captionLanguage(prefs), subtitles)
}

internal fun PlaybackEngine.startAudio(formats: List<Format>): String? =
    PlaybackDefaults.startAudio(prefs.choice(com.hhst.youtubelite.extension.PreferenceChoices.AUDIO_LANGUAGE), formats)

/** A quality picked in Shorts is kept for Shorts, ahead of the default quality for videos. */
internal fun PlaybackEngine.startQuality(): String? =
    rememberedQuality()?.takeIf { shortsMode } ?: PlaybackDefaults.startQuality(prefs, rememberedQuality(), networkMetered())

internal fun PlaybackEngine.networkMetered(): Boolean = runCatching {
    (appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager)?.isActiveNetworkMetered
}.getOrNull() ?: false

/** Volume levelling turns a loud video down to YouTube's reference level; see [PlaybackDefaults.levelledVolume]. */
internal fun PlaybackEngine.applyVolumeLevelling(format: Format? = lastAudioFormat) {
    val volume = PlaybackDefaults.levelledVolume(format?.loudnessDb, PlaybackDefaults.levelling(prefs))
    if (player.volume != volume) player.volume = volume
}

internal fun PlaybackEngine.applyAudioDelay() {
    AudioDelay.us = (prefs.choice(com.hhst.youtubelite.extension.PreferenceChoices.AUDIO_DELAY_MS).toLongOrNull() ?: 0L) * 1_000L
}

internal fun PlaybackEngine.applySkipSilence() {
    val skip = prefs.isEnabled(PreferenceKeys.SKIP_SILENCE)
    if (player.skipSilenceEnabled != skip) player.skipSilenceEnabled = skip
}

internal fun PlaybackEngine.rememberedSubtitleKey(): String? {
    if (cache.get(KEY_SUBTITLE_OFF, String::class.java) != null) return null
    return cache.get(KEY_SUBTITLE, String::class.java)
}

internal fun PlaybackEngine.rememberedPosition(videoId: String, durationSec: Long): Long {
    if (!prefs.isEnabled(PreferenceKeys.REMEMBER_LAST_POSITION) ||
        com.hhst.youtubelite.data.media.MediaSession.privateBrowsing()) return 0L
    val point = cache.get(progressKey(videoId), ResumePoint::class.java) ?: return 0L
    val durationMs = durationSec * 1000
    return if (point.positionMs > PlaybackProgress.SAFE_ZONE_MS &&
        (durationMs <= 0 || point.positionMs < durationMs - PlaybackProgress.SAFE_ZONE_MS)
    ) point.positionMs else 0L
}

internal fun PlaybackEngine.progressKey(videoId: String): String {
    val identity = com.hhst.youtubelite.data.media.MediaSession.snapshot()
    val owner = com.hhst.youtubelite.player.QueueOwner.from(identity.signedIn, identity.accountId, identity.onBehalfOfUser)
    return PlaybackProgress.cacheKey(videoId, owner.id)
}

internal fun PlaybackEngine.publish() {
    // Load fence: while a load is in flight the snapshot already carries
    // the NEW video id but the player still holds the previous one —
    // publishing here would label the old timeline/duration with the new
    // id (and hide the loading spinner). Listeners and the ticker both
    // route through this single gate.
    if (!_snapshot.value.prepared) return
    val p = if (localDivergedFromReceiver()) player else activePlayer()
    val s = _snapshot.value
    _snapshot.value = s.copy(
        isPlaying = p.isPlaying,
        isBuffering = p.playbackState == Player.STATE_BUFFERING,
        userWantsPlay = userWantsPlay,
        positionMs = p.currentPosition.coerceAtLeast(0L),
        durationMs = p.duration.takeIf { it > 0 } ?: s.durationMs,
        bufferedPositionMs = p.bufferedPosition.coerceAtLeast(0L),
        speed = p.playbackParameters.speed,
        ended = p.playbackState == Player.STATE_ENDED,
        sponsorCountdownSec = sponsorSkip.countdownSec,
        sponsorChip = sponsorSkip.chipActive,
        sponsorChipHighlight = sponsorSkip.chipIsHighlight,
        discontinuityEpoch = discontinuityEpoch.get(),
    )
}
