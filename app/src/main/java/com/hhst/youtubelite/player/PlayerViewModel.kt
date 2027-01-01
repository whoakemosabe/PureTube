@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.hhst.youtubelite.player

import android.content.Context
import android.os.SystemClock
import android.view.SurfaceView
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hhst.youtubelite.R
import com.hhst.youtubelite.cast.CastController
import com.hhst.youtubelite.cast.CastDevice
import com.hhst.youtubelite.cast.DlnaController
import com.hhst.youtubelite.cast.DlnaUiState
import com.hhst.youtubelite.cast.LocalStreamProxy
import com.hhst.youtubelite.core.HapticsController
import com.hhst.youtubelite.core.PipSupport
import com.hhst.youtubelite.core.JsonCache
import com.hhst.youtubelite.extension.ExtensionManager
import com.hhst.youtubelite.extension.PreferenceKeys
import com.hhst.youtubelite.extractor.Chapter
import com.hhst.youtubelite.extractor.VideoId
import com.hhst.youtubelite.player.datasource.AudioTrackChoice
import com.hhst.youtubelite.player.engine.LoopMode
import com.hhst.youtubelite.player.engine.PlaybackApi
import com.hhst.youtubelite.player.engine.CastSource
import com.hhst.youtubelite.player.engine.PlaybackDiagnostics
import com.hhst.youtubelite.player.engine.PlaybackSnapshot
import com.hhst.youtubelite.player.engine.SubtitleTrack
import com.hhst.youtubelite.player.service.PlaybackCommandRouter
import com.hhst.youtubelite.player.sponsor.SponsorBlockManager
import com.hhst.youtubelite.player.surface.GestureMath.GestureZone
import com.hhst.youtubelite.player.surface.PlayerPlaybackActions
import com.hhst.youtubelite.player.surface.PlayerUi
import com.hhst.youtubelite.player.surface.ResizeMode
import com.hhst.youtubelite.player.surface.SubtitleStyle
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Thin reducer between the surface and [PlaybackApi]: the engine is the single
 * source of truth for playback; UI-only state lives here, intents forward down.
 *
 * Registered as a Koin single (process scope): background play, MediaSession
 * keys and queue auto-advance must outlive the activity, so [onCleared] never runs.
 */
class PlayerViewModel(
    internal val engine: PlaybackApi,
    internal val queue: QueueRepository,
    internal val prefs: ExtensionManager,
    private val cache: JsonCache,
    internal val cast: CastController,
    /** DLNA route; null in unit tests, where all DLNA branches no-op. */
    internal val dlna: DlnaController? = null,
    internal val appContext: Context? = null,
    private val haptics: HapticsController? = null,
    internal val nextVideo: (suspend (String) -> String?)? = null,
    private val reporting: com.hhst.youtubelite.data.media.PlaybackWatchReporting? = null,
    private val identityChanges: Flow<Long> = com.hhst.youtubelite.data.media.MediaSession.changes.map { it.generation },
    /** Puretube TV route; null in unit tests, where all TV branches no-op. */
    internal val tv: com.hhst.youtubelite.tvlink.TvLinkController? = null,
) : ViewModel(), PlayerPlaybackActions {

    internal val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    /** The request whose end the sleep timer took; its later "ended" must not autoplay. */
    private var sleptAtEndSeq = -1
    private val sleepTimer = SleepTimer(viewModelScope,
        onChange = { choice -> _uiState.update { it.copy(sleepTimer = choice) } },
        onFire = { engine.pause() },
        armEndOfVideo = { engine.setPauseAtEndOfVideo(it) })

    override fun onSleepTimer(choice: SleepChoice) = sleepTimer.set(choice)

    // Position lives outside [PlayerUiState] so the ~4 Hz snapshot tick
    // recomposes only the time readouts, not the whole surface tree.
    internal val _positionState = mutableLongStateOf(0L)
    private val _bufferedPositionState = mutableLongStateOf(0L)

    // Transient overlays live outside [PlayerUiState] for the same reason:
    // ~60-120 Hz gesture updates recompose only the leaf overlay.
    private val _gestureState = mutableStateOf<GestureUi?>(null)
    private val _hintState = mutableStateOf<String?>(null)
    private val _subtitleCuesState = mutableStateOf<List<String>>(emptyList())

    val positionState: State<Long> get() = _positionState
    val bufferedPositionState: State<Long> get() = _bufferedPositionState

    val gestureState: State<GestureUi?> get() = _gestureState

    val hintState: State<String?> get() = _hintState

    val subtitleCuesState: State<List<String>> get() = _subtitleCuesState

    /** Resolved lazily; context may be null in tests. */
    internal val hintCastFailed: String by lazy {
        appContext?.getString(R.string.cast_failed) ?: "Cast failed"
    }

    /** Resolved lazily; context may be null in tests. */
    private val hintSubtitleUnavailable: String by lazy {
        appContext?.getString(R.string.subtitle_unavailable) ?: "Subtitle unavailable"
    }

    /** Avoid rewriting the queue on every 4 Hz snapshot tick. */
    private var queuedSignature: String? = null

    private var speedBeforeHold: Float? = null

    private val fullscreenState = FullscreenState()

    private var seekAccumMs = 0L
    private var lastSeekTapAt = 0L

    /** Live-scrub anchor: position captured on the first preview of a scrub. */
    private var scrubAnchorMs: Long? = null
    private var scrubFramesActive = false
    private var lastScrubSeekAt = Long.MIN_VALUE / 2
    private var lastScrubSeekMs = -1L

    /** Supersedes in-flight cast-handoff waiters when a newer play/close wins. */
    internal var playbackRequestSeq = 0
    internal var dlnaTransfer: kotlinx.coroutines.Job? = null
    internal var tvTransfer: kotlinx.coroutines.Job? = null
    internal var castReloadJob: kotlinx.coroutines.Job? = null
    private var handledEndSeq: Int? = null
    internal val autoplayRequestId = AtomicLong()

    /** Last notification nav push; snapshots tick 4x/s, refresh is not free. */
    private var lastNavNext: Boolean? = null
    private var lastNavPrev: Boolean? = null

    /**
     * Set when the user stops casting, held until the next session starts: a
     * late session-end echo must never resume local playback behind the user's
     * back; a fresh session clears it in [onCastSessionStarted].
     */
    internal var userCastStop = false

    /** Installed once in the init block; the process-scoped router is never re-pointed. */
    private val commandHandler = object : PlaybackCommandRouter.Handler {
        override fun onPlayPause() { this@PlayerViewModel.onPlayPause() }
        override fun onPlay() { autoplayRequestId.incrementAndGet(); engine.play() }
        override fun onPause() { autoplayRequestId.incrementAndGet(); engine.pause() }
        override fun onStop() { stopPlayback() }
        override fun onNext() { skipToNext() }
        override fun onPrevious() { skipToPrevious() }
    }

    fun gestureEnabled(zone: GestureZone): Boolean =
        prefs.isEnabled(gesturePrefKey(zone, _uiState.value.fullscreen))

    internal var playlistItems: List<QueueItem> = emptyList()
        set(value) {
            field = value
            _uiState.update { it.copy(playlistItems = value) }
        }
    internal var playlistActive = false
    /** The first notification establishes the startup identity, rather than switching it. */
    private var identityGeneration: Long? = null
    @Volatile private var inShorts = false
    private var shortsHoldWasPlaying = false
    private var shortsHeldItemId: String? = null
    private var shortsResumeOnOpen = false
    @Volatile internal var mediaKind = MediaKind.NONE
    val currentMediaKind: MediaKind get() = mediaKind
    internal val sessionTrail = ArrayDeque<String>()
    internal var relatedNext: Pair<String, String?>? = null
    internal var relatedJob: kotlinx.coroutines.Job? = null
    /** The video [relatedJob] was started for: one prefetch per video, not one per snapshot. */
    internal var relatedAskedFor: String? = null

    init {
        val rememberedResize = if (prefs.isEnabled(PreferenceKeys.REMEMBER_RESIZE_MODE)) {
            cache.get(KEY_RESIZE, String::class.java)
                ?.let { runCatching { ResizeMode.valueOf(it) }.getOrNull() }
        } else {
            null
        }
        val resize = rememberedResize ?: ResizeMode.Fit
        _uiState.update {
            it.copy(
                resizeMode = resize,
                pipAvailable = pipEnabled(),
                subtitleStyle = SubtitleStyle.decode(
                    cache.get(KEY_SUBTITLE_STYLE, String::class.java),
                ),
            )
        }
        viewModelScope.launch {
            engine.snapshot.collect { s -> mergeSnapshot(s) }
        }
        // Playback responses carry short-lived watch-reporting endpoints; the
        // session owner consumes them directly, keyed by the loaded media identity.
        engine.onWatchContext = { videoId, tracking, generation -> reporting?.armTracking(videoId, tracking, generation) }
        engine.onWatchBoundary = { state, position ->
            reporting?.finishPlayback(com.hhst.youtubelite.data.media.PlaybackSample(state.videoId, position,
                state.durationMs, state.isPlaying, state.discontinuityEpoch))
        }
        viewModelScope.launch {
            queue.state.collect { q ->
                val nav = queueNavAvailability()
                pushNavIfChanged(nav.next, nav.previous)
                _uiState.update {
                    it.copy(
                        queueItems = q.items,
                        queueEnabled = q.enabled,
                        // Attribution for gesture commits (drag reorder), not display data.
                        queueOwner = queue.currentOwner(),
                        hasNext = nav.next,
                        hasPrevious = nav.previous,
                    )
                }
            }
        }
        viewModelScope.launch {
            identityChanges.collect { generation ->
                val previousGeneration = identityGeneration
                val previousOwner = queue.currentOwner()
                queue.activate()
                // StateFlow skips structurally equal states: republish the owner
                // here or drag commits validate against a stale owner.
                _uiState.update { state -> state.copy(queueOwner = queue.currentOwner()) }
                identityGeneration = generation
                if (previousGeneration == null) return@collect
                // A missing access token can recover without a new transport
                // generation, but still move the queue from device to account.
                if (previousGeneration == generation && previousOwner == queue.currentOwner()) return@collect
                // The previous identity's playlist, back trail and prefetch die
                // with it; the current video keeps playing under the new identity.
                playlistActive = false
                playlistItems = emptyList()
                sessionTrail.clear()
                relatedNext = null
                relatedAskedFor = null
                relatedJob?.cancel()
                queuedSignature = null
                refreshNavAvailability()
            }
        }
        viewModelScope.launch {
            val dlnaState: Flow<DlnaUiState> = dlna?.state ?: flowOf(DlnaUiState())
            val tvState: Flow<com.hhst.youtubelite.tvlink.TvLinkPhoneState> =
                tv?.state ?: flowOf(com.hhst.youtubelite.tvlink.TvLinkPhoneState())
            combine(cast.state, dlnaState, tvState, com.hhst.youtubelite.data.media.MediaSession.changes) { c, d, t, identity ->
                CastStates(c, d, t, identity.signedIn)
            }.collect { (c, d, t, phoneSignedIn) ->
                _uiState.update {
                    it.copy(
                        casting = c.chromecastSession || d.session || t.session,
                        castingDeviceName = t.deviceName ?: c.deviceName ?: d.deviceName,
                        castLinkUrl = c.linkUrl,
                        castLinkConnected = c.linkConnected,
                        castAvailable = c.available || d.available || t.available,
                        // Puretube TVs first: they are the better route when there is one.
                        castDevices = t.devices + c.devices + d.devices,
                        tvPairing = t.pairing,
                        tvSession = t.session,
                        tvSignedIn = t.tvSignedIn,
                        tvAccountName = t.tvAccountName,
                        phoneSignedIn = phoneSignedIn,
                        castFailure = d.failure ?: c.failure ?: it.castFailure,
                    )
                }
            }
        }
        dlna?.initialize()
        dlna?.let { d ->
            d.onSessionEnded = {
                if (!userCastStop) {
                    detachCastAndResumeLocal(d.stopCasting(), resume = true)
                }
                d.endSession()
                cast.stopLink()
            }
            d.onSessionFailed = {
                if (!userCastStop) {
                    detachCastAndResumeLocal(d.stopCasting(), resume = false)
                    onHint(hintCastFailed)
                }
                d.endSession()
                cast.stopLink()
            }
        }
        tv?.initialize()
        tv?.let { t ->
            t.onSessionEnded = {
                // The TV stopped (Back on its remote) or left the Wi-Fi: playback stays
                // paused on the phone at the TV's last spot instead of starting aloud.
                if (!userCastStop) detachCastAndResumeLocal(t.stopCasting(), resume = false)
                t.endSession()
            }
            t.onSkip = { forward -> if (forward) skipToNext() else skipToPrevious() }
        }
        engine.onEnded = { onPlaybackEnded() }
        engine.onPausedAtEndOfVideo = { if (sleepTimer.onVideoEnded()) sleptAtEndSeq = playbackRequestSeq }
        engine.onCastManifestReload = { recastPublishedSource() }
        cast.onSessionStarted = ::onCastSessionStarted
        cast.onSessionEnded = {
            if (!userCastStop) {
                detachCastAndResumeLocal(cast.stopCasting(), resume = true)
            }
        }
        cast.onSessionFailed = {
            if (!userCastStop) {
                detachCastAndResumeLocal(cast.stopCasting(), resume = false)
                onHint(hintCastFailed)
            }
        }
        // Already detached (and resumed local unless a recast was in flight);
        // end whichever route is active.
        engine.onCastError = {
            if (!userCastStop) teardownCasting()
        }
        cast.urlRefresher = object : LocalStreamProxy.UrlRefresher {
            override fun refreshUrl(token: String, videoId: String?, itag: Int?) = engine.refreshCastUrl(token, videoId, itag)
            override fun backupUrl(token: String, videoId: String?, itag: Int?, failedProfile: String?) = engine.backupCastUrl(token, videoId, itag, failedProfile)
        }
        PlaybackCommandRouter.handler = commandHandler
        // Poll link liveness only while a link is live: 5 s stays snappy
        // against the proxy's 30 s window without busy-polling an idle session.
        viewModelScope.launch {
            while (true) {
                if (cast.state.value.linkUrl == null) {
                    cast.state.first { it.linkUrl != null }
                }
                cast.refreshLinkBanner()
                delay(5_000)
            }
        }
    }

    internal fun pushNavIfChanged(next: Boolean, prev: Boolean) {
        if (next == lastNavNext && prev == lastNavPrev) return
        lastNavNext = next
        lastNavPrev = prev
        engine.setQueueNavigation(next, prev)
    }

    private fun mergeSnapshot(s: PlaybackSnapshot) {
        if (_uiState.value.ended && !s.ended) {
            // Replaying/seeking also invalidates any previous end-of-video query.
            autoplayRequestId.incrementAndGet()
            handledEndSeq = null
        }
        _positionState.longValue = s.positionMs
        _bufferedPositionState.longValue = s.bufferedPositionMs
        _subtitleCuesState.value = s.subtitleCues
        val nav = queueNavAvailability()
        pushNavIfChanged(nav.next, nav.previous)
        _uiState.update {
            it.copy(
                diagnostics = s.diagnostics,
                loading = s.isBuffering && s.userWantsPlay,
                isPlaying = s.isPlaying,
                userWantsPlay = s.userWantsPlay,
                durationMs = s.durationMs,
                speed = s.speed,
                title = s.title,
                author = s.author,
                isLive = s.isLive,
                videoId = s.videoId,
                prepared = s.prepared,
                firstFrameRendered = s.firstFrameRendered,
                hasRenderedVideoFrame = s.hasRenderedVideoFrame,
                url = s.url,
                loopMode = s.loopMode,
                qualityLabel = s.qualityLabel,
                qualities = s.qualities,
                activeQuality = s.activeQuality,
                subtitleKey = s.subtitleKey,
                subtitleEnabled = s.subtitleEnabled,
                subtitleTracks = s.subtitleTracks,
                audioTracks = s.audioTracks,
                audioTrackKey = s.audioTrackKey,
                error = s.error,
                notice = s.notice,
                failureReport = s.failureReport,
                failureDialogVisible = s.failureReport != null &&
                    (it.failureReport?.id != s.failureReport.id || it.failureDialogVisible),
                hasNext = nav.next,
                hasPrevious = nav.previous,
                sponsorSegments = s.sponsorSegments,
                // Force controls on only when the screen ENTERS error/ended
                // (retry/replay must show); afterwards the user's hide toggle
                // must stick instead of being re-asserted by every snapshot.
                controlsVisible = if ((s.error != null || s.notice != null || s.ended) && !(it.error != null || it.notice != null || it.ended)) {
                    true
                } else {
                    it.controlsVisible
                },
                ended = s.ended,
                videoWidth = s.videoWidth,
                videoHeight = s.videoHeight,
                chapters = s.chapters,
                storyboard = s.storyboard,

                videoItag = s.videoFormat?.itag,
                videoFps = s.videoFormat?.fps ?: 0,

                audioSampleRate = s.audioFormat?.sampleRate ?: 0,
                audioChannels = s.audioFormat?.audioChannels ?: 0,
                sponsorCountdownSec = s.sponsorCountdownSec,
                sponsorChip = s.sponsorChip,
                sponsorChipHighlight = s.sponsorChipHighlight,
                discontinuityEpoch = s.discontinuityEpoch,
            )
        }
        maybeSyncQueue(s)
        maybePrefetchRelated(s)
    }

    private fun maybeSyncQueue(s: PlaybackSnapshot) {
        val id = s.videoId ?: return
        val signature = "$id|${s.title}|${s.author}"
        if (signature == queuedSignature) return
        queuedSignature = signature
        // Only refresh metadata for videos the user already queued — watching
        // must not silently grow a playlist (that made autoplay loop history).
        if (queue.state.value.items.any { it.videoId == id }) {
            queue.upsertPlaying(
                QueueItem(
                    videoId = id,
                    url = s.url ?: VideoId.watchUrl(id),
                    title = s.title,
                    author = s.author,
                ),
            )
        }
    }

    /** PiP entry can resume the browse host before the mode callback arrives. */
    fun onPipEntered() {
        _uiState.update { it.copy(mini = false) }
    }

    fun onBrowseOpened() {
        if (!_uiState.value.visible || _uiState.value.mini) return
        if (mediaKind == MediaKind.SHORTS) {
            onShortsStopped()
            return
        }
        if (prefs.isEnabled(PreferenceKeys.ENABLE_IN_APP_MINI_PLAYER)) enterMiniPlayer()
        else onLeaveWatch()
    }

    fun openVideo(videoId: String, startSeconds: Long? = null) {
        val id = VideoId.parse(videoId) ?: return
        inShorts = false
        mediaKind = MediaKind.WATCH
        engine.setShortsMode(false)
        if (playlistActive && playlistItems.none { it.videoId == id }) {
            playlistItems = emptyList()
            playlistActive = false
        }
        val current = engine.snapshot.value
        if (current.videoId == id && current.prepared && startSeconds != null) engine.seekTo(startSeconds.coerceAtLeast(0).coerceAtMost(Long.MAX_VALUE / 1000) * 1000)
        if (current.videoId == id && (current.prepared || _uiState.value.visible)) {
            _uiState.update { it.copy(visible = true, mini = false, controlsVisible = true) }
            // A Shorts session turned the engine output off; a same-video
            // restore must turn it back on or the surface stays black.
            engine.setVideoVisible(true)
            return
        }
        // Any non-null start (0 included) must stay explicit or resume logic overrides it.
        startPlayback(VideoId.watchUrl(id) + (startSeconds?.let { "&t=" + it } ?: ""), keepMini = false, kind = MediaKind.WATCH)
    }

    fun setVideoVisible(visible: Boolean) = engine.setVideoVisible(visible)

    fun onShortsOpened() {
        // Ends a 2x hold on the video before its speed counts as the Shorts one.
        if (!inShorts && speedBeforeHold != null) onSpeedHoldEnd()
        mediaKind = MediaKind.SHORTS
        engine.setShortsMode(true)
        if (inShorts) {
            engine.setVideoVisible(true)
            if (shortsResumeOnOpen) engine.play()
            shortsResumeOnOpen = false
            return
        }
        inShorts = true
        playbackRequestSeq++
        engine.cancelPending(pausePlayback = !_uiState.value.casting)
        engine.pauseLocal()
        fullscreenState.clearAutoEntry()
        _uiState.update { it.copy(visible = false, mini = false, fullscreen = false, locked = false) }
    }

    fun onShortsClosed() {
        if (mediaKind != MediaKind.SHORTS) return
        onShortsStopped()
        inShorts = false
        shortsResumeOnOpen = false
        stopShortsPresentation()
    }

    fun onShortsStopped() {
        if (mediaKind != MediaKind.SHORTS || !inShorts) return
        if (_uiState.value.visible) shortsResumeOnOpen = engine.snapshot.value.userWantsPlay
        onSpeedHoldEnd()
        playbackRequestSeq++
        engine.cancelPending(pausePlayback = true)
        engine.setVideoVisible(false)
        engine.pause()
        stopShortsPresentation()
    }

    /** Shorts never keep a floating window: every presentation flag ends here. */
    private fun stopShortsPresentation() {
        _uiState.update { it.copy(visible = false, mini = false, fullscreen = false, locked = false) }
    }

    fun openShort(videoId: String) {
        val id = VideoId.parse(videoId) ?: return
        inShorts = true
        mediaKind = MediaKind.SHORTS
        engine.setShortsMode(true)
        val current = engine.snapshot.value
        if (current.videoId == id && (current.prepared || _uiState.value.visible)) {
            _uiState.update { it.copy(visible = true, mini = false, fullscreen = false) }
            engine.setVideoVisible(true)
        } else {
            // A new short starts at zero; account/local resume belongs to watch playback.
            // Re-entering the prepared short above keeps its position and pause intent.
            startPlayback(VideoId.watchUrl(id) + "&t=0", keepMini = false, kind = MediaKind.SHORTS)
        }
    }

    fun pauseShort() {
        engine.pauseLocal()
        _uiState.update { it.copy(visible = false, fullscreen = false, mini = false) }
        inShorts = false
    }

    /** A swipe started: silence the settled short without leaving the Shorts session. */
    fun holdShortsForSwipe() {
        if (!inShorts) return
        shortsHeldItemId = engine.snapshot.value.videoId
        shortsHoldWasPlaying = engine.snapshot.value.userWantsPlay
        onSpeedHoldEnd()
        engine.pause()
    }

    /**
     * A swipe cancelled back to its origin short: only the short the engine
     * still owns resumes; a newer target keeps playback, a user-paused short
     * stays paused.
     */
    fun resumeShortsAfterSwipe(videoId: String) {
        if (!inShorts) return
        val expected = VideoId.parse(videoId)
        val resume = shortsHoldWasPlaying && expected != null && expected == shortsHeldItemId &&
            engine.snapshot.value.videoId == expected
        shortsHeldItemId = null
        shortsHoldWasPlaying = false
        if (resume) engine.play()
    }

    fun onLeaveWatch() {
        val state = _uiState.value
        if (state.mini || !state.visible) return
        if (prefs.isEnabled(PreferenceKeys.ENABLE_BACKGROUND_PLAY) || state.casting) {
            fullscreenState.clearAutoEntry()
            _uiState.update { it.copy(visible = false, fullscreen = false, locked = false, mini = false) }
            if (state.casting) engine.pauseLocal()
        } else stopAndHide()
    }

    fun enterMiniPlayer() {
        fullscreenState.clearAutoEntry()
        _uiState.update {
            it.copy(
                visible = true,
                mini = true,
                fullscreen = false,
                locked = false,
                controlsVisible = true,
            )
        }
    }

    /** A center-area downward drag on the embedded player asks for the mini player. */
    fun onMiniSwipeRequested() {
        if (mediaKind != MediaKind.WATCH || !prefs.isEnabled(PreferenceKeys.ENABLE_IN_APP_MINI_PLAYER)) return
        val state = _uiState.value
        if (!state.visible || state.mini || state.fullscreen) return
        enterMiniPlayer()
    }

    private fun stopAndHide(pausePlayback: Boolean = true) {
        playbackRequestSeq++
        autoplayRequestId.incrementAndGet()
        fullscreenState.clearAutoEntry()
        if (audioOnlyBackground) {
            audioOnlyBackground = false
            engine.setAudioOnly(false)
        }
        _uiState.update {
            it.copy(visible = false, fullscreen = false, locked = false, mini = false)
        }
        engine.cancelPending(pausePlayback)
    }

    /** Queue navigation keeps the current surface; an advance nobody pressed also stays out of sight ([keepHidden]). */
    internal fun startPlayback(url: String, keepMini: Boolean, kind: MediaKind? = null, recordHistory: Boolean = true,
        keepHidden: Boolean = false) {
        if (dlnaTransfer?.isActive == true) onCastStop()
        autoplayRequestId.incrementAndGet()
        playbackRequestSeq++
        val token = playbackRequestSeq
        val id = VideoId.parse(url)
        val previousId = _uiState.value.videoId
        // The handoff belongs to the video it was armed on; leaving it ends it.
        if (queueHandoff?.first != id) queueHandoff = null
        val previousKind = mediaKind
        if (kind != null) mediaKind = kind
        engine.setShortsMode(mediaKind == MediaKind.SHORTS)
        val switching = id != null && id != previousId
        if (recordHistory && switching && previousKind == MediaKind.WATCH && previousId != null) {
            if (sessionTrail.lastOrNull() != previousId) sessionTrail.addLast(previousId)
            if (sessionTrail.size > MAX_SESSION_TRAIL) sessionTrail.removeFirst()
        }
        // A speed-hold or scrub interrupted by surface mode swaps (PiP enter,
        // mini collapse) never sees its End/Commit; drop the stale gesture
        // state so the next video starts clean.
        speedBeforeHold = null
        engine.setSpeedHold(false)
        scrubAnchorMs = null
        seekAccumMs = 0L
        _gestureState.value = null
        _uiState.update {
            it.copy(
                visible = if (keepHidden) it.visible else true,
                mini = if (keepMini) it.mini else false,
                error = null,
                notice = null,
                failureReport = null,
                failureDialogVisible = false,
                locked = false,
                url = url,
                videoId = id ?: it.videoId,
                loading = if (switching) true else it.loading,
                prepared = if (switching) false else it.prepared,
                firstFrameRendered = if (switching) false else it.firstFrameRendered,
                hasRenderedVideoFrame = if (switching) false else it.hasRenderedVideoFrame,
                isPlaying = if (switching) false else it.isPlaying,
                userWantsPlay = if (switching) true else it.userWantsPlay,
                shortPausedByUser = if (switching) false else it.shortPausedByUser,
                ended = if (switching) false else it.ended,
                pageHeightDp = null,
                pageTopDp = null,
                pageLeftDp = 0,
                pageWidthDp = null,
                pageViewportWidthDp = null,
                sponsorCountdownSec = null,
                sponsorChip = false,
                sponsorChipHighlight = false,
                pipAvailable = pipEnabled(),
            )
        }
        // Activity.onStart can run before openVideo, while visible is still
        // false. Publish the new session's output intent as well as its UI.
        engine.setVideoVisible(!audioOnlyBackground)
        engine.play(url)
        applyAutoFullscreen()
        // Queue advance mid-cast: the receiver must switch videos too, or the
        // TV keeps the old stream under the new title. Skipped when the
        // receiver already plays this exact video (user re-opened its watch
        // page mid-cast): engine.play short-circuited and resumed the
        // receiver — re-handing off would reload it at 0.
        if (
            isCasting() &&
            id != null &&
            engine.currentCastSource()?.videoId != id
        ) {
            viewModelScope.launch {
                val ready = withTimeoutOrNull(PREPARED_WAIT_TIMEOUT_MS) {
                    engine.snapshot.first { loadSettledFor(it, id) }
                }
                if (token != playbackRequestSeq) return@launch
                if (ready == null) return@launch
                if (engine.snapshot.value.error != null || engine.snapshot.value.notice != null) return@launch
                val source = recastToActiveRoute(0L)
                if (token != playbackRequestSeq) return@launch
                if (source != null) {
                    engine.markReceiverSource(source)
                } else {
                    teardownCasting()
                    onHint(hintCastFailed)
                }
            }
        }
    }

    override fun onPlayPause() {
        autoplayRequestId.incrementAndGet()
        if (mediaKind == MediaKind.SHORTS) {
            val pausing = engine.snapshot.value.userWantsPlay && !engine.snapshot.value.ended
            _uiState.update { it.copy(shortPausedByUser = pausing) }
        }
        engine.playOrPause()
    }
    override fun onSeek(positionMs: Long) { autoplayRequestId.incrementAndGet(); engine.seekTo(positionMs) }

    override fun onDoubleTapSeek(offsetMs: Long) {
        // The gesture layer asks for a direction; Settings > Skip step says how far.
        @Suppress("NAME_SHADOWING")
        val offsetMs = if (offsetMs < 0) -PlaybackDefaults.seekStepMs(prefs) else PlaybackDefaults.seekStepMs(prefs)
        haptics?.perform(HapticsController.Event.SELECTION)
        autoplayRequestId.incrementAndGet()
        val now = SystemClock.uptimeMillis()
        if (now - lastSeekTapAt > SEEK_ACCUM_WINDOW_MS || (seekAccumMs > 0) != (offsetMs > 0)) seekAccumMs = 0L
        lastSeekTapAt = now
        seekAccumMs += offsetMs
        engine.seekRelative(offsetMs)
        _gestureState.value = GestureUi.DoubleTapSeek(forward = offsetMs > 0, accumMs = seekAccumMs)
        _hintState.value = null
    }

    /** Preview only: the bubble tracks the finger; the seek lands on commit. */
    override fun onScrubPreview(offsetMs: Long) {
        val anchor = scrubAnchorMs
            ?: _positionState.longValue.also { scrubAnchorMs = it }
        val target = scrubTarget(anchor + offsetMs)
        _gestureState.value = GestureUi.Scrub(targetMs = target, deltaMs = target - anchor, frame = previewFrame(target))
        scrubFrame(target)
    }

    override fun onScrubCommit(offsetMs: Long) {
        // Clear the bubble first: an anchor lost to a mid-scrub video switch
        // must not strand the overlay on the new video.
        _gestureState.value = null
        val anchor = scrubAnchorMs ?: return
        scrubAnchorMs = null
        autoplayRequestId.incrementAndGet()
        haptics?.perform(HapticsController.Event.SELECTION)
        engine.seekTo(scrubTarget(anchor + offsetMs))
        endScrubFrames()
    }

    override fun onTimeBarPreview(targetMs: Long?) {
        if (targetMs == null) {
            _gestureState.value = null
            _uiState.update { it.copy(scrubbing = false) }
            endScrubFrames()
            return
        }
        val target = scrubTarget(targetMs)
        val delta = target - _positionState.longValue
        _gestureState.value = GestureUi.Scrub(targetMs = target, deltaMs = delta, frame = previewFrame(target))
        _uiState.update { it.copy(scrubbing = true) }
        scrubFrame(target)
    }

    override fun onTimeBarCommit() {
        _gestureState.value = null
        _uiState.update { it.copy(scrubbing = false) }
        endScrubFrames()
    }

    /**
     * Shows the real frame under the finger: scrubbing mode on, then a seek at most every
     * [SCRUB_SEEK_INTERVAL_MS] while the target moves. The release seek still lands as before.
     */
    private fun scrubFrame(targetMs: Long) {
        if (!scrubFramesActive) {
            scrubFramesActive = true
            engine.setScrubbing(true)
        }
        val now = SystemClock.uptimeMillis()
        if (now - lastScrubSeekAt < SCRUB_SEEK_INTERVAL_MS || targetMs == lastScrubSeekMs) return
        lastScrubSeekAt = now
        lastScrubSeekMs = targetMs
        engine.scrubTo(targetMs)
    }

    private fun endScrubFrames() {
        if (!scrubFramesActive) return
        scrubFramesActive = false
        lastScrubSeekMs = -1L
        lastScrubSeekAt = Long.MIN_VALUE / 2
        engine.setScrubbing(false)
    }

    private fun previewFrame(targetMs: Long): com.hhst.youtubelite.extractor.StoryboardFrame? {
        val state = _uiState.value
        if (state.durationMs <= 0) return null
        return state.storyboard?.frame(targetMs, state.durationMs)
    }

    private fun scrubTarget(targetMs: Long): Long {
        val duration = _uiState.value.durationMs
        // duration <= 0 means unknown (live or not yet prepared); do not clamp
        // to an empty range.
        return if (duration > 0) targetMs.coerceIn(0L, duration) else targetMs.coerceAtLeast(0L)
    }

    override fun onSpeed(speed: Float) {
        haptics?.perform(HapticsController.Event.SELECTION)
        engine.setSpeed(speed)
        onHint(PlayerUi.speedLabel(speed))
    }

    override fun onSpeedHoldStart() {
        if (speedBeforeHold != null) return
        haptics?.perform(HapticsController.Event.HOLD)
        speedBeforeHold = _uiState.value.speed
        engine.setSpeedHold(true)
        engine.setSpeed(2f)
        _gestureState.value = GestureUi.SpeedHold
        _hintState.value = null
    }

    override fun onSpeedHoldEnd() {
        val previousSpeed = speedBeforeHold ?: return
        engine.setSpeedHold(false)
        engine.setSpeed(previousSpeed)
        speedBeforeHold = null
        _gestureState.value = null
    }

    override fun onLoopMode(mode: LoopMode) {
        engine.setLoopMode(mode)
    }

    override fun onQuality(label: String?) { haptics?.perform(HapticsController.Event.SELECTION); engine.setQuality(label) }

    /** No "off" row: tapping the active language turns captions off; other picks enable and switch. */
    override fun onSubtitle(trackKey: String?) {
        haptics?.perform(HapticsController.Event.SELECTION)
        if (trackKey == null) return
        val current = _uiState.value
        val off = current.subtitleEnabled && current.subtitleKey == trackKey
        val applied = engine.setSubtitle(if (off) null else trackKey)
        onHint(if (applied || off) null else hintSubtitleUnavailable)
    }

    override fun onAudioTrack(trackKey: String?) = engine.setAudioTrack(trackKey)

    override fun onAudioMenuOpened() = engine.onAudioMenuOpened()

    override fun onSubtitleStyle(style: SubtitleStyle) {
        val snapped = style.clamped()
        if (snapped == _uiState.value.subtitleStyle) return
        _uiState.update { it.copy(subtitleStyle = snapped) }
        cache.put(KEY_SUBTITLE_STYLE, snapped.encode(), PREF_TTL_MS)
    }

    fun startPlaylist(items: List<QueueItem>, shuffle: Boolean = false, startId: String? = null) {
        val clean = items.mapNotNull { item ->
            VideoId.parse(item.videoId)?.let { item.copy(videoId = it, url = VideoId.watchUrl(it)) }
        }
        playlistItems = if (shuffle) clean.shuffled() else clean
        playlistActive = playlistItems.isNotEmpty()
        (playlistItems.firstOrNull { it.videoId == startId } ?: playlistItems.firstOrNull())?.let { openVideo(it.videoId) }
    }

    /**
     * Shuffle without repeats: videos already played in this round are skipped until every
     * other video has had its turn. A plain random pick could go A, B, A, B and never reach C.
     */
    internal val shufflePlayed = LinkedHashSet<String>()

    /**
     * "Add to queue" while watching a video that is not itself queued: the video the user
     * just queued plays after this one. Without it the end of the video fell through to
     * related autoplay (or nothing, with autoplay off), as if the add never happened. Only
     * an add made during this video counts, so an old queue never hijacks plain watching.
     */
    internal var queueHandoff: Pair<String, String>? = null

    internal data class QueueNav(val next: Boolean, val previous: Boolean)

    fun skipToNext() {
        val id = playbackQueueId()
        if (mediaKind == MediaKind.SHORTS || id == null) return
        nextTarget(id)?.let { target ->
            shuffleContext(id)?.let { recordShufflePick(it, id, target) }
            startPlayback(target.url, keepMini = true); return
        }
        if (relatedAvailable(id)) startRelatedNext(id)
    }

    fun skipToPrevious() {
        if (engine.snapshot.value.positionMs > PREVIOUS_RESTART_MS) {
            engine.seekTo(0)
            return
        }
        val id = playbackQueueId()
        if (mediaKind == MediaKind.SHORTS || id == null) return
        if (shuffleBack(id) != null) {
            // Walk the trail back like plain watching does, so Previous twice goes two steps back.
            sessionTrail.removeLastOrNull()?.let { startPlayback(VideoId.watchUrl(it), keepMini = true, recordHistory = false) }
            return
        }
        previousTarget(id)?.let { startPlayback(it.url, keepMini = true); return }
        // Plain watch without queue/playlist: walk back this session's trail.
        sessionTrail.removeLastOrNull()?.let { startPlayback(VideoId.watchUrl(it), keepMini = true, recordHistory = false) }
    }

    override fun onNext() = skipToNext()

    override fun onPrevious() = skipToPrevious()

    /** A pick inside the playing playlist stays in that playlist (Next keeps walking it). */
    override fun onPlaylistItem(url: String) {
        val id = VideoId.parse(url) ?: return
        if (!playlistActive || playlistItems.none { it.videoId == id }) return onQueueItem(url)
        if (id == playbackQueueId()) return
        startPlayback(VideoId.watchUrl(id), keepMini = true)
    }

    override fun onQueueItem(url: String) {
        playlistActive = false
        playlistItems = emptyList()
        startPlayback(url, keepMini = true)
    }

    override fun onToggleControls() =
        _uiState.update { it.copy(controlsVisible = !it.controlsVisible) }

    override fun onHideControls() =
        _uiState.update { it.copy(controlsVisible = false) }

    override fun onHint(text: String?) {
        _hintState.value = text
    }

    override fun onFullscreenToggle() {
        val next = !_uiState.value.fullscreen
        fullscreenState.onManualChange(next)
        setFullscreen(next)
    }

    override fun onFullscreenSwipeExit() = setFullscreenManual(false)

    override fun onFullscreenSwipeRestore() {
        if (!_uiState.value.fullscreen) return
        fullscreenState.onManualChange(false)
        setFullscreen(false, restoreEntryOrientation = true)
    }

    /** Content pulls enter and fullscreen swipes exit in the current orientation. */
    fun setFullscreenManual(fullscreen: Boolean) {
        if (_uiState.value.fullscreen == fullscreen) return
        fullscreenState.onManualChange(fullscreen)
        setFullscreen(fullscreen, keepOrientation = true)
    }

    /**
     * Physical device tilt (OrientationEventListener). Landscape + system
     * auto-rotate enters; only an auto-entered session leaves on portrait.
     */
    fun onPhysicalOrientation(degrees: Int, systemAutoRotate: Boolean, inPip: Boolean) {
        if (fullscreenState.updateOrientation(degrees, systemAutoRotate, inPip)) applyAutoFullscreen()
    }

    /**
     * Apply enter/exit using the last sensor band. Watch can become visible
     * while already landscape; the listener would otherwise skip a same-band
     * event and leave the player embedded.
     */
    private fun applyAutoFullscreen() {
        val s = _uiState.value
        fullscreenState.evaluate(
            FullscreenState.Window(
                visible = s.visible,
                fullscreen = s.fullscreen,
                mini = s.mini,
                casting = s.casting,
                locked = s.locked,
            ),
        )?.let { setFullscreen(it) }
    }

    override fun onLockToggle() = setLocked(!_uiState.value.locked)

    override fun onResize(mode: ResizeMode) {
        _uiState.update { it.copy(resizeMode = mode) }
        if (prefs.isEnabled(PreferenceKeys.REMEMBER_RESIZE_MODE)) {
            cache.put(KEY_RESIZE, mode.name, PREF_TTL_MS)
        }
    }

    override fun onRetry() = engine.retry()
    override fun onErrorDetails() {
        _uiState.update { it.copy(failureDialogVisible = it.failureReport != null) }
    }
    fun dismissPlaybackFailure() {
        _uiState.update { it.copy(failureDialogVisible = false) }
    }

    override fun onQueueEnabled(enabled: Boolean) {
        playlistActive = false
        playlistItems = emptyList()
        queue.setEnabled(enabled)
    }
    override fun onQueueClear() = queue.clear()
    override fun onQueueRemove(videoId: String) = queue.remove(videoId)
    /** [owner] is the queue owner captured when the drag started; null applies to the active one. */
    override fun onQueueMove(fromIndex: Int, toIndex: Int, owner: QueueOwner?) = queue.move(fromIndex, toIndex, owner)

    /** Page "Add to queue" (media menu) — the manual queue population path. */
    override fun onQueueAdd(item: QueueItem) {
        playlistActive = false
        playlistItems = emptyList()
        if (!queue.state.value.enabled) queue.setEnabled(true)
        queue.add(item)
        armQueueHandoff(item.videoId, replace = false)
        refreshNavAvailability()
    }

    /** "Play next" — same manual population path, but positioned after the playing entry. */
    override fun onQueueAddNext(item: QueueItem) {
        playlistActive = false
        playlistItems = emptyList()
        if (!queue.state.value.enabled) queue.setEnabled(true)
        queue.addNext(item)
        armQueueHandoff(item.videoId, replace = true)
        refreshNavAvailability()
    }

    /** True when [videoId] is already in the manual queue (dedupe feedback for menus). */
    fun queueContains(videoId: String): Boolean = queue.state.value.items.any { it.videoId == videoId }

    override fun onCastStop() {
        castReloadJob?.cancel()
        castReloadJob = null
        if (tvActive() || tvTransfer?.isActive == true) {
            userCastStop = true
            tvTransfer?.cancel()
            tvTransfer = null
            detachCastAndResumeLocal(tv?.stopCasting() ?: 0L, resume = true)
            tv?.endSession()
            return
        }
        if (dlnaActive() || dlnaTransfer?.isActive == true) {
            userCastStop = true
            dlnaTransfer?.cancel()
            dlnaTransfer = null
            detachCastAndResumeLocal(dlna?.stopCasting() ?: 0L, resume = true)
            dlna?.endSession()
            cast.stopLink()
            return
        }
        // Guard against a stop tap after the session already ended: the
        // detached castPlayer keeps its last position, and seeking the local
        // player there would jump the video backward (or to 0) unprompted.
        // chromecastSession==false means the session-ended teardown already
        // ran, so there is nothing to stop.
        if (!cast.state.value.chromecastSession) return
        userCastStop = true
        detachCastAndResumeLocal(cast.stopCasting(), resume = true)
        cast.endSession()
    }

    override fun onCastDevice(id: String) {
        onCastFailureDismiss()
        if (id.startsWith(com.hhst.youtubelite.tvlink.TvLinkController.ID_PREFIX)) {
            startTvCast(id, code = null)
            return
        }
        if (tvActive() || tvTransfer?.isActive == true) onCastStop()
        if (id.startsWith(DlnaController.ID_PREFIX)) {
            startDlnaCast(id)
            return
        }
        if (dlnaActive() || dlnaTransfer?.isActive == true) onCastStop()
        // Only select the route; onSessionStarted performs the single load
        // once the CastSession actually exists (startCasting before it is a
        // silent no-op and races the session-started path).
        cast.selectDevice(id)
    }

    override fun onCastFailureDismiss() {
        dlna?.clearFailure()
        cast.clearFailure()
        _uiState.update { it.copy(castFailure = null) }
    }

    override fun onTvPairCode(code: String) {
        val prompt = tv?.state?.value?.pairing ?: return
        startTvCast(prompt.deviceId, code)
    }

    override fun onTvAddress(address: String): Boolean {
        val id = tv?.addAddress(address) ?: return false
        onCastDevice(id)
        return true
    }

    override fun onTvPairCancel() {
        tv?.cancelPairing()
    }

    override fun onTvSignIn() {
        tv?.sendSignIn()
    }

    override fun onTvSignOut() {
        tv?.signOutTv()
    }

    override fun onCastDiscovery(enabled: Boolean) {
        tv?.setDiscoveryEnabled(enabled)
        cast.setDiscoveryEnabled(enabled)
        dlna?.setDiscoveryEnabled(enabled)
    }

    override fun onShareCastLink(onReady: () -> Unit) {
        // A DLNA session owns the proxy for its own stream; reconfiguring it
        // for the link page would retarget the renderer's byte requests.
        if (dlnaActive()) return
        val token = playbackRequestSeq
        viewModelScope.launch {
            var stage = "media"
            try {
                val source = engine.prepareCastSource()
                if (token != playbackRequestSeq || dlnaActive() || dlnaTransfer?.isActive == true) return@launch
                checkNotNull(source) { "No compatible media is available for local sharing" }
                stage = "proxy"
                checkNotNull(cast.ensureProxy(source)) { "Could not publish media on the local network" }
                onReady()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (token != playbackRequestSeq) return@launch
                val report = com.hhst.youtubelite.cast.CastFailureReport.create(
                    "LOCAL_LINK", null, _uiState.value.videoId, stage, error)
                _uiState.update { it.copy(castFailure = report) }
            }
        }
    }

    override fun onCloseCastLink() {
        if (isCasting()) return
        cast.stopLink()
    }

    override fun onSponsorSkipCancel() {
        engine.cancelSponsorSkip()
    }

    override fun onSponsorSkipNow() {
        engine.skipSponsorNow()
    }

    override fun onSponsorChipSkip() {
        engine.skipSponsorChipSegment()
    }

    fun onEdgeSlider(volume: Boolean, percent: Int) {
        _gestureState.value = GestureUi.EdgeSlider(volume, percent)
    }

    override fun onGestureEnd() {
        scrubAnchorMs = null
        _gestureState.value = null
    }

    override fun onMiniClose() {
        val casting = _uiState.value.casting
        if (casting) engine.pauseLocal()
        stopAndHide(pausePlayback = !casting)
    }

    override fun onMiniRestore() {
        val id = _uiState.value.videoId ?: return
        appContext?.let { context ->
            prepareWindowHandoff {
                if (_uiState.value.visible && _uiState.value.mini && _uiState.value.videoId == id)
                    com.hhst.youtubelite.navigation.WatchTransition.restore(context, id)
            }
        }
    }

    fun prepareWindowHandoff(onReady: () -> Unit) =
        com.hhst.youtubelite.navigation.WatchTransition.captureVideo(_uiState.value.videoId, attachedSurface?.get(), onReady)

    fun hasRenderedFrame(surface: SurfaceView): Boolean =
        attachedSurface?.get() === surface && surface.holder.surface.isValid &&
            engine.snapshot.value.let { it.firstFrameRendered && it.videoId == _uiState.value.videoId }

    fun currentCastLink(): String? = cast.state.value.linkUrl

    fun refreshPipAvailability() {
        _uiState.update { it.copy(pipAvailable = pipEnabled()) }
    }

    fun refreshCastState() {
        cast.publishRoutes()
        cast.refreshLinkBanner()
    }

    private fun onPlaybackEnded() {
        // The Shorts host advances its own feed and pager, never the watch queue.
        if (mediaKind == MediaKind.SHORTS) return
        if (!engine.snapshot.value.ended || handledEndSeq == playbackRequestSeq) return
        handledEndSeq = playbackRequestSeq
        // "End of video" sleep: this end is where playback stops, not where it advances.
        // The player may already have paused itself there and turned the timer off.
        if (sleptAtEndSeq == playbackRequestSeq || sleepTimer.onVideoEnded()) return
        // Queue and playlist playback take priority over page autoplay; both
        // navigate strictly inside their own context (no stale-queue hijack).
        val queueContext = queueActive() && currentInQueue()
        val current = playbackQueueId()
        val target = when (_uiState.value.loopMode) {
            LoopMode.QUEUE_NEXT ->
                if (queueContext) queue.nextStrict(current) else handoffTarget(current)
            LoopMode.QUEUE_RANDOM ->
                if (queueContext) shufflePick(queue.state.value.items, current) else handoffTarget(current)
            LoopMode.LOOP_ONE, LoopMode.PAUSE_AT_END -> null
        }
        if (target != null) {
            if (queueContext) recordShufflePick(queue.state.value.items, current, target)
            // Auto-advance keeps the current surface (stays mini while suspended).
            logAutoplay("queue")
            startPlayback(target.url, keepMini = true, keepHidden = true)
            return
        }
        val loop = _uiState.value.loopMode
        if (!queueContext && playlistItems.any { it.videoId == current } &&
            (loop == LoopMode.QUEUE_NEXT || loop == LoopMode.QUEUE_RANDOM)) {
            playlistForward()?.let { recordShufflePick(playlistItems, current, it); startPlayback(it.url, keepMini = true, keepHidden = true) }
            return
        }
        // Shuffle with nothing to shuffle (a lone video) autoplays like Play next would.
        if (!queueContext && !playlistActive && mediaKind == MediaKind.WATCH &&
            (loop == LoopMode.QUEUE_NEXT || loop == LoopMode.QUEUE_RANDOM)) {
            current?.let { startRelatedNext(it, atEnd = true) }
        } else logAutoplay("list_finished")
    }

    // Weak on purpose: this VM is a process-scoped singleton; a missed
    // dispose must not pin the activity's view in memory. The engine holds
    // the surface until the next attach/detach (stop() does not clear it),
    // so only the normal dispose path releases a dead activity's view.
    private var attachedSurface: WeakReference<SurfaceView>? = null

    fun attachSurface(surface: SurfaceView) {
        attachedSurface = WeakReference(surface)
        engine.setVideoSurface(surface)
    }

    /**
     * A same-frame surface swap (mini -> embedded) attaches the replacement
     * before the old view is disposed; only the surface still attached may
     * clear the player output, otherwise the fresh one goes black.
     */
    fun detachSurface(surface: SurfaceView) {
        if (attachedSurface?.get() !== surface) return
        attachedSurface = null
        engine.setVideoSurface(null)
    }

    fun setFullscreen(fullscreen: Boolean, keepOrientation: Boolean = false, restoreEntryOrientation: Boolean = false) =
        _uiState.update { it.copy(fullscreen = fullscreen,
            fullscreenKeepsOrientation = keepOrientation,
            fullscreenRestoresEntryOrientation = restoreEntryOrientation, controlsVisible = true) }

    fun setLocked(locked: Boolean) =
        // Controls show on both: locking leaves the lock control up until the timer fades it.
        _uiState.update { it.copy(locked = locked, controlsVisible = true) }

    fun pauseForBackground() = engine.pauseLocal()

    fun onPipDismissed() {
        val remote = isCasting() || cast.state.value.linkConnected
        stopAndHide(pausePlayback = !remote)
        if (remote) engine.pauseLocal() else engine.stop()
    }

    /** Explicit PiP headphone action; applies to this background session only. */
    var audioOnlyBackground: Boolean = false
        private set

    fun playAudioOnlyInBackground() {
        audioOnlyBackground = true
        fullscreenState.clearAutoEntry()
        _uiState.update { it.copy(fullscreen = false, locked = false) }
        engine.setAudioOnly(true)
        engine.setVideoVisible(false)
    }

    fun returnFromAudioOnlyBackground() {
        if (!audioOnlyBackground) return
        audioOnlyBackground = false
        _uiState.update { it.copy(mini = false, controlsVisible = true) }
        engine.setAudioOnly(false)
        engine.setVideoVisible(_uiState.value.visible)
    }

    /**
     * Double-back exit. With background play enabled this mirrors the official
     * app: only the surface hides, playback (local or cast) continues and the
     * media notification owns control — a later receiver disconnect still
     * resumes local playback because [userCastStop] stays false. With the pref
     * off, leaving the app is silent: stop local/cast playback entirely.
     */
    fun stopOnExit() {
        if (prefs.isEnabled(PreferenceKeys.ENABLE_BACKGROUND_PLAY)) {
            stopAndHide(pausePlayback = false)
            return
        }
        stopPlayback()
    }

    /** Explicit Stop ends local and remote playback regardless of background-play preferences. */
    fun stopPlayback() {
        userCastStop = true
        tvTransfer?.cancel()
        tvTransfer = null
        tv?.stopCasting()
        tv?.endSession()
        dlnaTransfer?.cancel()
        dlnaTransfer = null
        castReloadJob?.cancel()
        castReloadJob = null
        dlna?.stopCasting()
        dlna?.endSession()
        // A selected receiver owns a pending session before chromecastSession becomes true.
        cast.stopCasting()
        cast.endSession()
        stopAndHide()
        engine.stop()
    }

    fun initializeCast() {
        cast.initialize()
    }

    companion object {
        private const val SEEK_ACCUM_WINDOW_MS = 600L
        /** Scrubbing-mode seeks while dragging; Media3 drops a seek still decoding when a newer one lands. */
        private const val SCRUB_SEEK_INTERVAL_MS = 60L
        private const val KEY_RESIZE = "player:resize_mode"
        internal const val KEY_SUBTITLE_STYLE = "player:subtitle_style"

        /** Cast handoff: never wait on a stuck load forever. */
        private const val PREPARED_WAIT_TIMEOUT_MS = 30_000L

        /** Previous tap past this position restarts the current video. */
        internal const val PREVIOUS_RESTART_MS = 3_000L

        /** Bound on the plain-watch Previous trail. */
        private const val MAX_SESSION_TRAIL = 50

        /** Cast handoff readiness: the target video prepared or failed. */
        internal fun loadSettledFor(snapshot: PlaybackSnapshot, videoId: String?): Boolean =
            videoId != null && snapshot.videoId == videoId &&
                (snapshot.prepared || snapshot.error != null || snapshot.notice != null)

        internal fun gesturePrefKey(zone: GestureZone, fullscreen: Boolean): String = when (zone) {
            GestureZone.TAP ->
                if (fullscreen) PreferenceKeys.GESTURE_TAP_FULLSCREEN
                else PreferenceKeys.GESTURE_TAP_WINDOWED
            GestureZone.DOUBLE_TAP ->
                if (fullscreen) PreferenceKeys.GESTURE_DOUBLE_TAP_FULLSCREEN
                else PreferenceKeys.GESTURE_DOUBLE_TAP_WINDOWED
            GestureZone.LONG_PRESS ->
                if (fullscreen) PreferenceKeys.GESTURE_LONG_PRESS_FULLSCREEN
                else PreferenceKeys.GESTURE_LONG_PRESS_WINDOWED
            GestureZone.BRIGHTNESS ->
                if (fullscreen) PreferenceKeys.GESTURE_BRIGHTNESS_FULLSCREEN
                else PreferenceKeys.GESTURE_BRIGHTNESS_WINDOWED
            GestureZone.VOLUME ->
                if (fullscreen) PreferenceKeys.GESTURE_VOLUME_FULLSCREEN
                else PreferenceKeys.GESTURE_VOLUME_WINDOWED
            GestureZone.SEEK ->
                if (fullscreen) PreferenceKeys.GESTURE_SEEK_FULLSCREEN
                else PreferenceKeys.GESTURE_SEEK_WINDOWED
            GestureZone.FULLSCREEN_SWIPE ->
                if (fullscreen) PreferenceKeys.GESTURE_FULLSCREEN_FULLSCREEN
                else PreferenceKeys.GESTURE_FULLSCREEN_WINDOWED
        }
    }
}

private data class CastStates(
    val cast: com.hhst.youtubelite.cast.CastUiState,
    val dlna: DlnaUiState,
    val tv: com.hhst.youtubelite.tvlink.TvLinkPhoneState,
    val phoneSignedIn: Boolean,
)
