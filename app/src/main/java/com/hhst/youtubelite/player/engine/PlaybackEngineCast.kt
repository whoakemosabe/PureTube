@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.hhst.youtubelite.player.engine

import com.hhst.youtubelite.diagnostics.DiagnosticContext
import com.hhst.youtubelite.extension.PreferenceKeys
import com.hhst.youtubelite.extractor.Format
import com.hhst.youtubelite.extractor.Metadata
import com.hhst.youtubelite.extractor.Stream
import com.hhst.youtubelite.player.datasource.AudioTrackIdentity
import com.hhst.youtubelite.player.datasource.CastAudioSelection
import com.hhst.youtubelite.player.datasource.MediaSourceResolver
import com.hhst.youtubelite.player.datasource.StreamSelection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal suspend fun PlaybackEngine.prepareThenPick(pick: () -> CastSource?): CastSource? {
    pick()?.let { return it }
    val id = _snapshot.value.videoId ?: return null
    val generation = playbackGeneration.get()
    val media = try { withContext(Dispatchers.IO) { extractor.awaitMedia(id) } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { return null }
    if (!stillCurrent(generation) || _snapshot.value.videoId != id || media.first.id != id) return null
    currentStream = media.second
    return pick()
}

/**
 * Video pool for casting: the manifest pool when present, else muxed. All
 * entries carry sidx ranges — without them the receiver cannot address
 * segments and downloads the whole stream.
 */
internal fun PlaybackEngine.castCandidates(): List<Format> =
    (adaptiveVideoPool.ifEmpty {
        currentStream?.formats?.filter { it.videoOnly }
            ?.ifEmpty { currentStream?.formats?.filter(StreamSelection::isMuxed).orEmpty() }
            ?: emptyList()
    }).filter { it.hasDashRanges }

/**
 * Audio for casting: current identity first, then AAC (default receivers
 * cannot decode Opus). A muxed candidate needs no separate audio.
 */
internal fun PlaybackEngine.castAudio(video: Format?): Format? {
    if (video != null && !video.videoOnly) return video
    val audioOnly = currentStream?.formats?.filter { it.audioOnly && it.hasDashRanges }
        ?.ifEmpty { listOfNotNull(lastAudioFormat).filter { it.hasDashRanges } }
        .orEmpty()
    val preferredKey = lastAudioFormat?.let { AudioTrackIdentity.key(it) }
        ?: _snapshot.value.audioTrackKey
    return CastAudioSelection.select(audioOnly, preferredKey, ::isAac)
}

internal fun PlaybackEngine.isAvc(f: Format): Boolean =
    f.mimeType.contains("avc", true) || (f.codec ?: "").startsWith("avc")

internal fun PlaybackEngine.isAac(f: Format): Boolean =
    f.mimeType.contains("mp4a", true) || (f.codec ?: "").startsWith("mp4a")

internal fun PlaybackEngine.pickPublishedUrl(stream: Stream, token: String, itag: Int?): String? {
    val previous = if (token == "a") lastAudioFormat else _snapshot.value.videoFormat?.takeIf { itag == null || it.itag == itag }
    if (previous?.formatKey != null) {
        if (previous.resourceIdentity.isNullOrBlank()) return null
        return stream.formats.firstOrNull { it.formatKey == previous.formatKey && it.resourceIdentity == previous.resourceIdentity }?.url
    }
    if (itag != null) {
        stream.formats.filter { it.itag == itag }.distinctBy { it.audioTrackId to it.codec }.singleOrNull()?.url?.let { return it }
    }
    return stream.formats.firstOrNull {
        if (token == "a") it.audioOnly else !it.audioOnly
    }?.url
}

/**
 * Applies the remembered quality as track-selection constraints after a
 * fresh adaptive resolve. A new player/selector starts unconstrained, so
 * without this the first frames would render at the pool's top quality
 * before any later constraint lands.
 */
internal fun PlaybackEngine.applyPreferredQualityConstraint(source: MediaSourceResolver.Resolved) {
    val label = pinnedQuality ?: return
    // Direct/synthetic sources already chose a playable fallback. Remote
    // manifests align once their supported tracks arrive. Keep the saved
    // preference for the next video; only this session's pin is adjusted.
    val aligned = source.videoFormat?.takeIf { it.height > 0 }?.let {
        qualityLabelOf(it.height, it.fps)
    } ?: label
    val height = StreamSelection.parseHeight(aligned)
    if (height <= 0) return
    pinnedQuality = aligned
    pinVideoHeight(height)
    // The selector is hard-pinned; the badge must not claim "Auto".
    _snapshot.value = _snapshot.value.copy(qualityLabel = aligned)
}

/** Single resolve entry point for both load and cast-refresh paths. */
internal fun PlaybackEngine.resolveSource(
    stream: Stream,
    metadata: Metadata,
    context: DiagnosticContext? = diagnosticContext,
): MediaSourceResolver.Resolved {
    val generation = playbackGeneration.get()
    val slow = if (metadata.isLive || stream.hlsUrl.isNullOrBlank() || stream.hlsRequestPlan == null) null else ({
        handler.post {
            if (generation == playbackGeneration.get() && currentStream === stream &&
                !player.isPlaying && fallbackPreparation == null && castPlayer == null &&
                !com.hhst.youtubelite.data.media.MediaSession.privateBrowsing() &&
                !prefs.isEnabled(PreferenceKeys.DATA_SAVER)) {
                val identity = com.hhst.youtubelite.data.media.MediaSession.snapshot().generation
                fallbackPreparation = scope.launch {
                    val started = elapsed()
                    try {
                        val bytes = resolver.prepareHlsFallback(stream) {
                            if (Thread.currentThread().isInterrupted || snapshot.value.videoId != metadata.id ||
                                com.hhst.youtubelite.data.media.MediaSession.snapshot().generation != identity ||
                                com.hhst.youtubelite.data.media.MediaSession.privateBrowsing() ||
                                prefs.isEnabled(PreferenceKeys.DATA_SAVER)) throw java.io.InterruptedIOException("HLS_PREPARATION_STOPPED")
                        }
                        playerLog("fallback_manifest_prepared", mapOf("bytes" to bytes, "duration_ms" to elapsed()-started))
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) {
                        playerLog("fallback_manifest_skipped", mapOf("kind" to error.javaClass.simpleName, "duration_ms" to elapsed()-started))
                    }
                }
            }
        }
        Unit
    })
    return resolver.resolve(stream, metadata, preferredQuality = pinnedQuality,
        audioTrackKey = audioPreference ?: startAudio(stream.formats), forceMuxed = muxedFallbackActive,
        subtitleKey = startSubtitleKey(stream.subtitles), diagnosticContext = context, onSlowInitialRead = slow)
}
