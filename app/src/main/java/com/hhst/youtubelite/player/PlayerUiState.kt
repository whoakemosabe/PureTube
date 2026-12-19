@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.hhst.youtubelite.player

import com.hhst.youtubelite.cast.CastDevice
import com.hhst.youtubelite.extractor.Chapter
import com.hhst.youtubelite.player.datasource.AudioTrackChoice
import com.hhst.youtubelite.player.engine.LoopMode
import com.hhst.youtubelite.player.engine.PlaybackDiagnostics
import com.hhst.youtubelite.player.engine.SubtitleTrack
import com.hhst.youtubelite.player.sponsor.SponsorBlockManager
import com.hhst.youtubelite.player.surface.ResizeMode
import com.hhst.youtubelite.player.surface.SubtitleStyle
import kotlinx.coroutines.flow.first

sealed interface GestureUi {
    data class DoubleTapSeek(val forward: Boolean, val accumMs: Long) : GestureUi
    data object SpeedHold : GestureUi
    /** [frame]: the seek-bar preview picture at [targetMs], when YouTube sent previews. */
    data class Scrub(val targetMs: Long, val deltaMs: Long,
        val frame: com.hhst.youtubelite.extractor.StoryboardFrame? = null) : GestureUi
    data class EdgeSlider(val volume: Boolean, val percent: Int) : GestureUi
}

enum class MediaKind { NONE, WATCH, SHORTS }

data class PlayerUiState(
    val diagnostics: PlaybackDiagnostics = PlaybackDiagnostics(),
    val visible: Boolean = false,
    val fullscreen: Boolean = false,
    val fullscreenKeepsOrientation: Boolean = false,
    val fullscreenRestoresEntryOrientation: Boolean = false,
    val controlsVisible: Boolean = true,
    val loading: Boolean = false,
    val isPlaying: Boolean = false,
    val userWantsPlay: Boolean = false,
    val shortPausedByUser: Boolean = false,
    val durationMs: Long = 0L,
    val speed: Float = 1f,
    val title: String = "",
    val author: String? = null,
    val isLive: Boolean = false,
    val videoId: String? = null,
    /** Media is attached; the first video frame may still be pending. */
    val prepared: Boolean = false,
    /** Frames per second of the playing video track; 0 while unknown. */
    val videoFps: Int = 0,
    val firstFrameRendered: Boolean = false,
    /** This load has rendered video, even if a replacement surface is still waiting for its frame. */
    val hasRenderedVideoFrame: Boolean = false,
    val url: String? = null,
    val loopMode: LoopMode = LoopMode.QUEUE_NEXT,
    val qualityLabel: String? = null,
    val qualities: List<String> = emptyList(),
    val subtitleKey: String? = null,
    val subtitleTracks: List<SubtitleTrack> = emptyList(),
    val audioTracks: List<AudioTrackChoice> = emptyList(),
    val audioTrackKey: String? = null,
    val error: String? = null,
    val notice: com.hhst.youtubelite.player.engine.PlaybackNotice? = null,
    val failureReport: com.hhst.youtubelite.diagnostics.PlaybackFailureReport? = null,
    val failureDialogVisible: Boolean = false,
    /** True while the time bar is being dragged; keeps chrome from auto-hiding. */
    val scrubbing: Boolean = false,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val locked: Boolean = false,
    val queueItems: List<QueueItem> = emptyList(),
    /** The playlist being played through (from a playlist page), shown in place of the queue. */
    val playlistItems: List<QueueItem> = emptyList(),
    val sleepTimer: SleepChoice = SleepChoice.Off,
    val queueEnabled: Boolean = false,
    /** Owner of the published queue; gesture commits carry it back for validation. */
    val queueOwner: QueueOwner = QueueOwner.DEVICE,
    val sponsorSegments: List<SponsorBlockManager.Segment> = emptyList(),
    val resizeMode: ResizeMode = ResizeMode.Fit,
    val pipAvailable: Boolean = false,
    val ended: Boolean = false,
    val mini: Boolean = false,
    val pageHeightDp: Int? = null,
    val pageTopDp: Int? = null,
    val pageLeftDp: Int = 0,
    val pageWidthDp: Int? = null,
    val pageViewportWidthDp: Int? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val chapters: List<Chapter> = emptyList(),
    val storyboard: com.hhst.youtubelite.extractor.StoryboardSpec? = null,
    /** Quality actually rendering; badge shows "Auto · 720p" when unpinned. */
    val activeQuality: String? = null,
    val subtitleEnabled: Boolean = false,
    val videoItag: Int? = null,
    val audioBitrate: Int = 0,
    val audioSampleRate: Int = 0,
    val audioChannels: Int = 0,
    val sponsorCountdownSec: Int? = null,
    /** Manual skip chip while inside a suppressed segment. */
    val sponsorChip: Boolean = false,
    /** True when [sponsorChip] targets a highlight point (chip jumps TO it). */
    val sponsorChipHighlight: Boolean = false,
    /** Seek counter from the engine; watch reporting re-anchors its interval on change. */
    val discontinuityEpoch: Long = 0,
    val casting: Boolean = false,
    val castingDeviceName: String? = null,
    val castLinkUrl: String? = null,
    val castLinkConnected: Boolean = false,
    val castAvailable: Boolean = false,
    val castDevices: List<CastDevice> = emptyList(),
    val castFailure: com.hhst.youtubelite.cast.CastFailureReport? = null,
    /** Pairing with a Puretube TV: the cast dialog asks for the code the TV shows. */
    val tvPairing: com.hhst.youtubelite.tvlink.TvPairingPrompt? = null,
    /** Connected to a Puretube TV: the cast dialog offers to sign it in. */
    val tvSession: Boolean = false,
    val tvSignedIn: Boolean? = null,
    val tvAccountName: String? = null,
    val phoneSignedIn: Boolean = false,
    val subtitleStyle: SubtitleStyle = SubtitleStyle(),
)
