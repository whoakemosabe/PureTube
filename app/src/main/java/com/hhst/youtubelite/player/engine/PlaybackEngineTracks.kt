@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.hhst.youtubelite.player.engine

import com.hhst.youtubelite.player.engine.PlaybackEngine.Companion.KEY_QUALITY
import com.hhst.youtubelite.player.engine.PlaybackEngine.VideoTrackRef
import androidx.media3.common.C
import androidx.media3.common.Format as MediaFormat
import androidx.media3.common.TrackSelectionOverride
import com.hhst.youtubelite.extension.PreferenceKeys
import com.hhst.youtubelite.extractor.Format
import com.hhst.youtubelite.player.PREF_TTL_MS
import com.hhst.youtubelite.player.datasource.AudioTrackIdentity
import com.hhst.youtubelite.player.datasource.StreamSelection
import com.hhst.youtubelite.player.datasource.SubtitleSelection

/**
 * Pins the video track selector to [label]'s height; false when the source
 * has no supported video track and a rebuild is needed.
 */
internal fun PlaybackEngine.switchQualityByTrack(label: String): Boolean {
    val height = StreamSelection.parseHeight(label)
    if (height <= 0) return false
    val match = findVideoTrack(height, StreamSelection.parseFps(label)) ?: return false
    applyVideoTrackOverride(match)
    pinnedQuality = qualityLabelOf(match.format.height, kotlin.math.round(match.format.frameRate).toInt())
    _snapshot.value = _snapshot.value.copy(qualityLabel = pinnedQuality)
    if (prefs.isEnabled(PreferenceKeys.REMEMBER_QUALITY)) {
        cache.put(KEY_QUALITY, label, PREF_TTL_MS)
    }
    if (castPlayer != null) {
        handler.post { onCastManifestReload?.invoke() }
    }
    return true
}

/** Align missing qualities to supported tracks using the resolver's fallback policy. */
internal fun PlaybackEngine.findVideoTrack(height: Int, fps: Int): VideoTrackRef? {
    val candidates = mutableListOf<VideoTrackRef>()
    for (group in player.currentTracks.groups) {
        if (group.type != C.TRACK_TYPE_VIDEO) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            candidates += VideoTrackRef(group, i, group.getTrackFormat(i))
        }
    }
    return StreamSelection.selectVideoQuality(candidates, "${height}p${if (fps > 0) fps else ""}",
        { it.format.height }, { kotlin.math.round(it.format.frameRate).toInt() })
}

/**
 * Drops every video constraint (overrides + size bounds). First step of any
 * rebuild: a leftover pin from the previous source must not steer the new one.
 */
internal fun PlaybackEngine.clearVideoConstraints() {
    trackSelector.parameters = trackSelector.parameters.buildUpon()
        // clearVideoSizeConstraints only resets max; min must go back to 0.
        .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        .clearVideoSizeConstraints()
        .setMinVideoSize(0, 0)
        .setExceedVideoConstraintsIfNecessary(true)
        .build()
}

/** Height-only pin without an explicit override; the selector adapts within it. */
internal fun PlaybackEngine.pinVideoHeight(height: Int) {
    trackSelector.parameters = trackSelector.parameters.buildUpon()
        .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        .setMaxVideoSize(Int.MAX_VALUE, height)
        .setMinVideoSize(0, height)
        // Remote manifests may not carry this height. Allow initial selection
        // until onTracksChanged can align the pin to a supported rendition.
        .setExceedVideoConstraintsIfNecessary(true)
        .build()
}

/** Deterministic pick: explicit override + matching size constraints. */
internal fun PlaybackEngine.applyVideoTrackOverride(match: VideoTrackRef) {
    trackSelector.parameters = trackSelector.parameters.buildUpon()
        .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        .setMaxVideoSize(Int.MAX_VALUE, match.format.height)
        .setMinVideoSize(0, match.format.height)
        .setExceedVideoConstraintsIfNecessary(false)
        .setOverrideForType(TrackSelectionOverride(match.group.mediaTrackGroup, match.index))
        .build()
}

/**
 * Track-derived quality state after every tracks change: honest menu
 * entries, the actually-rendering label, and a re-apply of a pin the
 * source swap dropped. Missing qualities align to the supported track pool.
 */
internal fun PlaybackEngine.updateQualityFromTracks() {
    if (castPlayer != null && !localDivergedFromReceiver()) return
    val active = selectedVideoTrackFormat()
    val activeLabel = active?.let {
        qualityLabelOf(it.height, kotlin.math.round(it.frameRate).toInt())
    }
    val labels = trackQualityLabels()
    var poolMatch: Format? = null
    if (active != null && adaptiveVideoPool.isNotEmpty()) {
        val fps = kotlin.math.round(active.frameRate).toInt()
        poolMatch = adaptiveVideoPool.firstOrNull {
            it.height == active.height && it.fps == fps
        } ?: adaptiveVideoPool.firstOrNull { it.height == active.height }
    }
    _snapshot.value = _snapshot.value.copy(
        qualities = labels,
        activeQuality = activeLabel,
        videoFormat = poolMatch ?: _snapshot.value.videoFormat,
    )
    val pin = pinnedQuality ?: return
    val pinHeight = StreamSelection.parseHeight(pin)
    if (pinHeight <= 0) return
    val match = findVideoTrack(pinHeight, StreamSelection.parseFps(pin))
    if (match == null) {
        if (_snapshot.value.prepared && attachedGeneration == playbackGeneration.get() &&
            player.currentTracks.groups.any { it.type == C.TRACK_TYPE_VIDEO }) {
            clearVideoConstraints()
        }
        return
    }
    val aligned = qualityLabelOf(match.format.height, kotlin.math.round(match.format.frameRate).toInt())
    if (aligned != pin) {
        pinnedQuality = aligned
        _snapshot.value = _snapshot.value.copy(qualityLabel = aligned)
        playerLog("manual_quality_aligned", mapOf("requested" to pin, "selected" to aligned))
    }
    if (active == null || match.format != active) {
        applyVideoTrackOverride(match)
    }
}

/**
 * When HLS exposes several audio renditions, those rows are the menu and a
 * pick is a track override. One player audio track leaves the extractor
 * list in place.
 */
internal fun PlaybackEngine.publishRenditionAudio() {
    val entries = playerAudioEntries()
    val choices = AudioTrackIdentity.renditionChoices(entries)
    if (choices.isEmpty()) return
    val key = _snapshot.value.audioTrackKey
    val renditionKey = AudioTrackIdentity.renditionFor(entries, currentStream?.formats.orEmpty(),
        audioPreference ?: startAudio(currentStream?.formats.orEmpty()))
    if (audioPreference == null) audioPreference = renditionKey
    if (choices != _snapshot.value.audioTracks || renditionKey != key) {
        _snapshot.value = _snapshot.value.copy(
            audioTracks = choices,
            audioTrackKey = renditionKey,
        )
    }
    if (renditionKey != null && selectedRenditionKey() != renditionKey) {
        applyRenditionAudio(renditionKey)
    }
}

internal fun PlaybackEngine.rememberAudio(format: Format?) {
    lastAudioFormat = format
    applyVolumeLevelling(format)
    if (audioPreference == null) audioPreference = format?.let(AudioTrackIdentity::key)?.takeIf { it.isNotBlank() }
}

internal fun PlaybackEngine.playerAudioEntries(): List<Pair<String?, String?>> {
    val entries = mutableListOf<Pair<String?, String?>>()
    for (group in player.currentTracks.groups) {
        if (group.type != C.TRACK_TYPE_AUDIO) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            entries += format.language to format.label
        }
    }
    return entries
}

internal fun PlaybackEngine.selectedRenditionKey(): String? {
    for (group in player.currentTracks.groups) {
        if (group.type != C.TRACK_TYPE_AUDIO) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSelected(i)) continue
            val format = group.getTrackFormat(i)
            return AudioTrackIdentity.renditionKey(format.language, format.label)
        }
    }
    return null
}

internal fun PlaybackEngine.applyRenditionAudio(trackKey: String?) {
    val selected = trackKey ?: AudioTrackIdentity.originalRenditionKey(playerAudioEntries(), currentStream?.formats.orEmpty())
    val builder = trackSelector.parameters.buildUpon()
        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        .setPreferredAudioLanguage(null)
    if (!selected.isNullOrBlank()) {
        val match = findRendition(selected) ?: return
        val language = selected.removePrefix("hls:").substringBefore(':')
        if (language.isNotEmpty()) builder.setPreferredAudioLanguage(language)
        builder.setOverrideForType(
            TrackSelectionOverride(match.group.mediaTrackGroup, match.index),
        )
    }
    trackSelector.parameters = builder.build()
}

internal fun PlaybackEngine.findRendition(trackKey: String): VideoTrackRef? {
    for (group in player.currentTracks.groups) {
        if (group.type != C.TRACK_TYPE_AUDIO) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            if (AudioTrackIdentity.renditionKey(format.language, format.label) == trackKey) {
                return VideoTrackRef(group, i, format)
            }
        }
    }
    return null
}

internal fun PlaybackEngine.selectedVideoTrackFormat(): MediaFormat? {
    for (group in player.currentTracks.groups) {
        if (group.type != C.TRACK_TYPE_VIDEO) continue
        for (i in 0 until group.length) {
            if (group.isTrackSelected(i)) return group.getTrackFormat(i)
        }
    }
    return null
}

/** Quality menu entries from the live tracks; pool fallback pre-prepare. */
internal fun PlaybackEngine.trackQualityLabels(): List<String> {
    val labels = mutableListOf<String>()
    for (group in player.currentTracks.groups) {
        if (group.type != C.TRACK_TYPE_VIDEO) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val f = group.getTrackFormat(i)
            if (f.height > 0) {
                labels += qualityLabelOf(f.height, kotlin.math.round(f.frameRate).toInt())
            }
        }
    }
    if (labels.isEmpty()) labels += adaptiveVideoPool.map {
        qualityLabelOf(it.height, it.fps)
    }
    return labels.distinct().sortedWith(
        compareByDescending<String> { StreamSelection.parseHeight(it) }
            .thenByDescending { StreamSelection.parseFps(it) },
    )
}

internal fun PlaybackEngine.qualityLabelOf(height: Int, fps: Int): String =
    "${height}p" + if (fps > 30) "$fps" else ""

internal fun PlaybackEngine.resetAudioSupplement() {
    audioSupplementJob?.cancel()
    audioSupplementJob = null
    audioSupplement = null
    audioSupplementVideo = null
}

internal fun PlaybackEngine.applySubtitle(trackKey: String?) {
    val iso = trackKey?.let { SubtitleSelection.languageOf(it) }
    trackSelector.parameters = trackSelector.parameters.buildUpon()
        .setPreferredTextLanguage(iso)
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, trackKey == null)
        .build()
    _snapshot.value = _snapshot.value.copy(
        subtitleEnabled = trackKey != null,
        subtitleKey = trackKey,
    )
}
