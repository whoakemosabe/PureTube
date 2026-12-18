package com.hhst.youtubelite.player.engine
import com.hhst.youtubelite.player.datasource.PlaybackRecovery
import com.hhst.youtubelite.player.datasource.PlaybackClaim
import com.hhst.youtubelite.player.datasource.PlaybackRecovery.Reason as RecoveryReason

import com.hhst.youtubelite.diagnostics.DiagnosticContext
import com.hhst.youtubelite.diagnostics.DiagnosticOperation
import com.hhst.youtubelite.diagnostics.DiagnosticOutcome
import com.hhst.youtubelite.diagnostics.DiagnosticProgressWatchdog
import com.hhst.youtubelite.diagnostics.DiagnosticNetwork
import com.hhst.youtubelite.diagnostics.PlaybackTelemetry

import android.content.Context
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.SurfaceView
import android.view.View
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format as MediaFormat
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.annotation.OptIn
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.hhst.youtubelite.R
import com.hhst.youtubelite.core.PageKind
import com.hhst.youtubelite.core.JsonCache
import com.hhst.youtubelite.diagnostics.AppLog
import com.hhst.youtubelite.diagnostics.PlaybackFailureReport
import com.hhst.youtubelite.diagnostics.AndroidDiagnosticState
import com.hhst.youtubelite.diagnostics.DiagnosticRedaction
import com.hhst.youtubelite.BuildConfig
import android.os.Build
import com.hhst.youtubelite.extension.ExtensionManager
import com.hhst.youtubelite.extension.PreferenceKeys
import com.hhst.youtubelite.extractor.Chapter
import com.hhst.youtubelite.extractor.Extractor
import com.hhst.youtubelite.extractor.Format
import com.hhst.youtubelite.extractor.Metadata
import com.hhst.youtubelite.extractor.PlaybackDemand
import com.hhst.youtubelite.extractor.PlaybackResolutionException
import com.hhst.youtubelite.extractor.StreamClient
import com.hhst.youtubelite.extractor.OEmbedTitleFetcher
import com.hhst.youtubelite.extractor.Stream
import com.hhst.youtubelite.extractor.VideoId
import com.hhst.youtubelite.extractor.InvalidMediaResponseException
import com.liskovsoft.youtubeapi.videoinfo.V2.PlayerTracking
import com.hhst.youtubelite.player.PREF_TTL_MS
import com.hhst.youtubelite.player.datasource.AudioTrackChoice
import com.hhst.youtubelite.player.datasource.AudioTrackIdentity
import com.hhst.youtubelite.player.datasource.AudioCatalogSupplement
import com.hhst.youtubelite.player.datasource.CastAudioSelection
import com.hhst.youtubelite.player.datasource.CodecCapabilities
import com.hhst.youtubelite.player.datasource.MediaSourceResolver
import com.hhst.youtubelite.player.datasource.StreamSelection
import com.hhst.youtubelite.player.PlaybackDefaults
import com.hhst.youtubelite.player.datasource.SubtitleSelection
import com.hhst.youtubelite.player.sponsor.SponsorBlockManager
import com.hhst.youtubelite.player.sponsor.SponsorSkipController
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@UnstableApi
class PlaybackEngine(
    context: Context,
    internal val extractor: Extractor,
    internal val resolver: MediaSourceResolver,
    internal val cache: JsonCache,
    internal val prefs: ExtensionManager,
    private val sponsorBlock: SponsorBlockManager,
    internal val titleFetcher: OEmbedTitleFetcher? = null,
    private val remoteResumePosition: (suspend (String) -> Long?)? = null,
) : PlaybackApi {

    internal val appContext = context.applicationContext
    internal val trackSelector = DefaultTrackSelector(context).apply {
        parameters = parameters.buildUpon()
            .setAudioOffloadPreferences(PlayerPowerSaving.audioOffload(
                PlayerPowerSaving.offloadAllowed(prefs.isEnabled(PreferenceKeys.LOW_POWER_AUDIO))))
            .build()
    }

    private val television = runCatching { com.hhst.youtubelite.tv.TvDevice.isTelevision(context) }.getOrDefault(false)

    internal val player: ExoPlayer = ExoPlayer.Builder(context)
        .setRenderersFactory(PlaybackRenderersFactory(context).setEnableDecoderFallback(true))
        .setTrackSelector(trackSelector)
        .setLoadControl(defaultLoadControl(television))
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true,
        )
            // LOCAL (not NETWORK): steady playback renders locally, and the
            // screen-off background-play path needs the CPU held through it.
            .setWakeMode(C.WAKE_MODE_LOCAL)
        .setHandleAudioBecomingNoisy(true)
        .setUsePlatformDiagnostics(false)
        .withDynamicScheduling()
        .build()

    /** The playback loop wakes only when a renderer can make progress, not every 10 ms. */
    @OptIn(ExperimentalApi::class)
    private fun ExoPlayer.Builder.withDynamicScheduling(): ExoPlayer.Builder = experimentalSetDynamicSchedulingEnabled(true)

    internal val handler = Handler(Looper.getMainLooper())
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal var playJob: Job? = null
    private var chapterJob: Job? = null
    private var firstMediaReady: CompletableDeferred<Unit>? = null
    internal var rebuildJob: Job? = null
    internal var fallbackPreparation: Job? = null
    /** Lifecycle counters for diagnostics and instrumented regression checks. */
    private val mediaPrepares = AtomicInteger()
    private val surfaceSwitches = AtomicInteger()
    val mediaPrepareCount: Int get() = mediaPrepares.get()
    val surfaceSwitchCount: Int get() = surfaceSwitches.get()
    /**
     * Last explicit play/pause from the user (or a play() load). Not inferred
     * from [Player.isPlaying]: a pause during prepare must survive the later
     * playWhenReady assignment.
     */
    @Volatile internal var userWantsPlay = false
    internal val playbackGeneration = AtomicLong()
    internal val discontinuityEpoch = AtomicLong()
    /** Generation of the media currently attached to [player]. */
    @Volatile internal var attachedGeneration = 0L
    /** Explicit start of the newest fresh load request, held until that load
        attaches: a first-load failure must retry at "t=" (0 included), not at
        remembered progress. */
    @Volatile private var pendingExplicitStartMs: Long? = null
    private val refreshCastMutex = Mutex()

    // refreshCastUrl (proxy server thread) reads both the fields above and the
    // flag pair below: everything crossing that thread boundary is @Volatile.
    @Volatile internal var currentStream: Stream? = null
    @Volatile internal var currentMetadata: Metadata? = null
    internal var playbackAttempt: PlaybackAttempt? = null

    @Volatile internal var muxedFallbackActive = false
    /** Audio format of the attached source; the match key for cast switching and track recovery. */
    internal var lastAudioFormat: Format? = null
    /** Video formats of the current adaptive manifest; empty when non-adaptive. */
    internal var adaptiveVideoPool: List<Format> = emptyList()
    /** The user's quality pin (menu pick); null = "Auto". */
    internal var pinnedQuality: String? = null
    /** Cast delegate: while non-null every command/state read goes to it. */
    internal var castPlayer: Player? = null
    private var castListener: Player.Listener? = null
    /** Video the receiver is actually playing; may differ from [PlaybackSnapshot.videoId]. */
    private var receiverVideoId: String? = null
    /** True across the seek this engine issued for a sponsor skip. */
    internal var skipSeekInProgress = false
    internal val sponsorSkip = SponsorSkipController()

    internal val _snapshot = MutableStateFlow(PlaybackSnapshot())
    override val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()

    override var onEnded: (() -> Unit)? = null
    override var onPausedAtEndOfVideo: (() -> Unit)? = null

    override fun setPauseAtEndOfVideo(enabled: Boolean) {
        player.pauseAtEndOfMediaItems = enabled
    }

    internal var shortsMode = false

    override var onCastError: (() -> Unit)? = null

    override var onCastManifestReload: (() -> Unit)? = null

    override var onWatchContext: ((videoId: String, tracking: PlayerTracking?, sessionGeneration: Long) -> Unit)? = null
    override var onWatchBoundary: ((PlaybackSnapshot, Long) -> Unit)? = null

    /** Drives the playback notification service; injected to avoid a hard dep. */
    var notificationController: PlaybackNotificationController? = null

    private var videoVisible = true
    private var videoSurface: SurfaceView? = null
    private val surfaceLifecycle = object : android.view.SurfaceHolder.Callback {
        override fun surfaceCreated(holder: android.view.SurfaceHolder) {
            if (videoSurface?.holder === holder) {
                invalidateFirstFrame()
                playerLog("surface_created", mapOf("valid" to holder.surface.isValid))
            }
        }
        override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {
            if (videoSurface?.holder === holder) {
                invalidateFirstFrame()
                playerLog("surface_destroyed")
            }
        }
        override fun surfaceChanged(holder: android.view.SurfaceHolder, format: Int, width: Int, height: Int) = Unit
    }
    private fun invalidateFirstFrame() {
        _snapshot.value = _snapshot.value.copy(firstFrameRendered = false)
    }
    private var outputWasVisible = false
    private var loadStartedAt = 0L
    private var firstFrameMs: Long? = null
    private var videoDecoderName: String? = null
    private var audioDecoderName: String? = null
    @Volatile internal var diagnosticContext: DiagnosticContext? = null
    @Volatile internal var attachedContext: DiagnosticContext? = null
    internal var playbackOperation: DiagnosticOperation? = null
    internal val progressWatchdog = DiagnosticProgressWatchdog(10_000, { state, duration ->
        playerLog("playback_progress.$state", mapOf("reason" to "no_playback_progress", "duration_ms" to duration), critical = state == "stalled")
    }, 15_000, { diagnosticContext?.let(AppLog::playbackThreads) })
    internal fun beginDiagnostics(videoId: String, generation: Long): DiagnosticContext {
        progressWatchdog.reset("superseded")
        loadStartedAt = elapsed(); firstFrameMs = null; videoDecoderName = null; audioDecoderName = null
        performance.reset(loadStartedAt)
        playbackOperation?.finish(DiagnosticOutcome.SUPERSEDED, "source_replaced")
        val attempt = playbackAttempt?.takeIf { it.videoId == videoId }
            ?: PlaybackAttempt(videoId).also { playbackAttempt = it }
        val context = attempt.diagnosticRoot.child().copy(generation = generation)
        diagnosticContext = context
        playbackOperation = AppLog.operation(AppLog.Category.PLAYER, "playback", context)
        val heap = Runtime.getRuntime().maxMemory()
        playerLog("buffer_budget", mapOf("budget_mb" to mediaBufferBudgetBytes(heap, television) / (1024 * 1024),
            "heap_mb" to heap / (1024 * 1024), "television" to television))
        return context
    }
    private val performance = PlaybackPerformanceMonitor { kind, state, fields ->
        playerLog("performance_$kind", fields + mapOf("state" to state), critical = state == "start" || state == "ongoing")
    }
    internal fun playerLog(event: String, fields: Map<String, Any?> = emptyMap(), failure: Throwable? = null, critical: Boolean = failure != null) {
        AppLog.event(AppLog.Category.PLAYER, event,
            fields, failure, critical, diagnosticContext)
    }
    internal fun elapsed() = SystemClock.elapsedRealtime()
    private val diagnosticTicker = object : Runnable {
        override fun run() {
            runCatching { sampleDiagnostics() }
            if (_snapshot.value.videoId != null) handler.postDelayed(this, 1000)
        }
    }
    private fun sampleDiagnostics() {
        val now = elapsed()
        val counters = player.videoDecoderCounters
        counters?.ensureUpdated()
        val rendered = counters?.renderedOutputBufferCount ?: 0
        val dropped = counters?.droppedBufferCount ?: 0
        val video = player.videoFormat; val audio = player.audioFormat
        val nominal = video?.frameRate?.takeIf { it > 0 }
        val refresh = appContext.getSystemService(DisplayManager::class.java)
            ?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate ?: 60f
        val expected = PlaybackPerformanceMonitor.expectedFps(nominal, player.playbackParameters.speed, refresh)
        val buffering = castPlayer == null && userWantsPlay &&
            (player.playbackState == Player.STATE_BUFFERING || !_snapshot.value.prepared)
        val visibleOutput = videoVisible && videoSurface?.let {
            it.isShown && it.windowVisibility == View.VISIBLE && it.holder.surface.isValid
        } == true
        if (visibleOutput != outputWasVisible) {
            outputWasVisible = visibleOutput
            performance.stabilize(now)
        }
        performance.sample(now, rendered, dropped, expected,
            visibleOutput && castPlayer == null && userWantsPlay &&
                player.playbackState == Player.STATE_READY && video != null && _snapshot.value.prepared,
            buffering)
        val diagnostics = PlaybackDiagnostics(
            nominalFps = nominal, renderedFps = performance.fps, expectedFps = expected,
            videoCodec = video?.codecs ?: video?.sampleMimeType, audioCodec = audio?.codecs ?: audio?.sampleMimeType,
            videoDecoder = videoDecoderName, audioDecoder = audioDecoderName,
            width = video?.width?.takeIf { it > 0 }, height = video?.height?.takeIf { it > 0 },
            videoBitrate = video?.bitrate?.takeIf { it > 0 }, audioBitrate = audio?.bitrate?.takeIf { it > 0 },
            renderedFrames = rendered, droppedFrames = dropped,
            droppedRatio = (rendered + dropped).takeIf { it > 0 }?.let { dropped.toFloat() / it },
            firstFrameMs = firstFrameMs, bufferingMs = performance.bufferDuration, bufferCount = performance.bufferCount,
            playbackState = when { castPlayer != null -> "cast"; buffering -> "buffering"; player.isPlaying -> "playing"; player.playbackState == Player.STATE_ENDED -> "ended"; else -> "paused" }, sampledAt = now)
        _snapshot.value = _snapshot.value.copy(diagnostics = diagnostics)
        val sourceAttached = attachedContext == diagnosticContext
        AppLog.snapshot(AppLog.Category.PLAYER, diagnosticContext, mapOf(
            "phase" to when { !sourceAttached || !_snapshot.value.prepared -> "extraction"; firstFrameMs == null && video != null -> "awaiting_first_frame"; else -> "playback" },
            "state" to player.playbackState, "play_when_ready" to player.playWhenReady, "user_wants_play" to userWantsPlay,
            "suppression_reason" to player.playbackSuppressionReason, "position_ms" to player.currentPosition.takeIf { sourceAttached },
            "buffered_position_ms" to player.bufferedPosition.takeIf { sourceAttached }, "buffer_duration_ms" to diagnostics.bufferingMs,
            "rendered_frames" to counters?.renderedOutputBufferCount?.takeIf { sourceAttached }, "dropped_frames" to counters?.droppedBufferCount?.takeIf { sourceAttached },
            "video_decoder" to videoDecoderName, "audio_decoder" to audioDecoderName, "first_frame_ms" to firstFrameMs,
            "surface_attached" to (videoSurface != null), "surface_valid" to videoSurface?.holder?.surface?.isValid,
            "surface_visible" to visibleOutput, "first_frame_rendered" to _snapshot.value.firstFrameRendered,
            "pending_requests" to diagnosticContext?.let(DiagnosticNetwork::pending)))
        val shouldAdvance = castPlayer == null && userWantsPlay && player.playerError == null &&
            player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
            player.playbackState != Player.STATE_ENDED && (_snapshot.value.isBuffering || _snapshot.value.prepared)
        val progress = if (!sourceAttached) null else if (video != null && videoVisible) counters?.renderedOutputBufferCount?.toLong() else player.currentPosition
        progressWatchdog.sample(now, progress, shouldAdvance)
    }

    init {
        // An order picked in a Short before the switch existed shows on the switch too.
        storedShortsLoopMode()?.let { prefs.setEnabled(PreferenceKeys.SHORTS_AUTO_ADVANCE, ShortsAdvance.switchFor(it)) }
        prefs.addOnChangedListener { key ->
            if (key == PreferenceKeys.SHORTS_AUTO_ADVANCE || key == "*") handler.post { applyShortsAdvanceSwitch() }
            if (key == PreferenceKeys.SKIP_SILENCE || key == "*") handler.post { applySkipSilence() }
            if (key == com.hhst.youtubelite.extension.PreferenceChoices.AUDIO_DELAY_MS || key == "*") applyAudioDelay()
            if (key == PreferenceKeys.VOLUME_LEVELLING || key == "*") handler.post { applyVolumeLevelling() }
            if (key == PreferenceKeys.LOW_POWER_AUDIO || key == "*") handler.post {
                trackSelector.parameters = trackSelector.parameters.buildUpon()
                    .setAudioOffloadPreferences(PlayerPowerSaving.audioOffload(
                        PlayerPowerSaving.offloadAllowed(prefs.isEnabled(PreferenceKeys.LOW_POWER_AUDIO))))
                    .build()
            }
        }
        applySkipSilence()
        applyAudioDelay()
        val telemetry = PlaybackTelemetry()
        player.addAnalyticsListener(telemetry)
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                if (telemetry.context(eventTime) != diagnosticContext || attachedContext != diagnosticContext) return
                videoDecoderName = decoderName; performance.stabilize(elapsed())
            }
            override fun onAudioDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                if (telemetry.context(eventTime) == diagnosticContext && attachedContext == diagnosticContext) audioDecoderName = decoderName
            }
            // The sound card ran dry while video data was still buffered: Media3 shows this as
            // buffering. Logged so a short spinner can be told apart from a slow network.
            override fun onAudioUnderrun(eventTime: AnalyticsListener.EventTime, bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
                if (telemetry.context(eventTime) != diagnosticContext) return
                playerLog("audio_underrun", mapOf("buffer_ms" to bufferSizeMs, "since_feed_ms" to elapsedSinceLastFeedMs,
                    "buffered_ahead_ms" to (player.bufferedPosition - player.currentPosition).coerceAtLeast(0L)))
            }
            override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) {
                val rejection = when {
                    telemetry.context(eventTime) != diagnosticContext || attachedContext != diagnosticContext -> "source_changed"
                    attachedGeneration != playbackGeneration.get() -> "generation_changed"
                    output != videoSurface?.holder?.surface || videoSurface?.holder?.surface?.isValid != true -> "output_changed"
                    else -> null
                }
                if (rejection != null) {
                    playerLog("video_output_frame_ignored", mapOf("reason" to rejection,
                        "attached_generation" to attachedGeneration, "request_generation" to playbackGeneration.get()))
                    return
                }
                _snapshot.value = _snapshot.value.copy(firstFrameRendered = true, hasRenderedVideoFrame = true)
                if (firstFrameMs == null && loadStartedAt > 0) {
                    firstFrameMs = elapsed() - loadStartedAt
                    performance.stabilize(elapsed())
                }
            }
        })
        resolver.configureStartupTrackSelection { trackSelector.parameters }
        resolver.configureSubtitleLoadError { context, error ->
            if (context != null && context == diagnosticContext && attachedContext == context &&
                attachedGeneration == playbackGeneration.get() && _snapshot.value.subtitleKey != null) {
                // Source-bound identity also works when the caption's analytics timeline is empty.
                // A/V is still healthy, so disabling captions must not rebuild or interrupt it.
                playerLog("subtitle_disabled", mapOf("reason" to "caption_load_failed"), error)
                applySubtitle(null)
                _snapshot.value = _snapshot.value.copy(subtitleCues = emptyList())
            }
        }
        // No tunneling: it is a decoder-pair constraint that
        // can silently veto track-selection changes on some devices.
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                publish()
                if (playbackState == Player.STATE_ENDED) handleEnded()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    player.pauseAtEndOfMediaItems = false
                    onPausedAtEndOfVideo?.invoke()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying && attachedGeneration == playbackGeneration.get()) {
                    // Video can render while audio is still opening. Keep the bounded
                    // fallback preparation until all selected tracks can play.
                    fallbackPreparation?.cancel()
                    firstMediaReady?.complete(Unit)
                }
                handler.removeCallbacks(ticker)
                if (isPlaying) handler.post(ticker)
                else persistPosition()
                publish()
                notifyTransport(isPlaying)
            }

            override fun onRenderedFirstFrame() {
                if (attachedGeneration == playbackGeneration.get()) {
                    firstMediaReady?.complete(Unit)
                    // First frame proves the explicit start was applied; a later
                    // retry must follow the playback position, not the request.
                    pendingExplicitStartMs = null
                }
            }

            override fun onCues(cueGroup: CueGroup) {
                val texts = cueGroup.cues.mapNotNull { it.text?.toString() }
                    .filter { it.isNotBlank() }
                if (texts != _snapshot.value.subtitleCues) {
                    _snapshot.value = _snapshot.value.copy(subtitleCues = texts)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                performance.stabilize(elapsed())
                // Track truth drives the quality menu/badge (and re-applies
                // a pin the source swap dropped). Skipped while casting: the
                // cast player owns the visible stream then.
                if (castPlayer == null) {
                    updateQualityFromTracks()
                    publishRenditionAudio()
                }
                publish()
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                _snapshot.value = _snapshot.value.copy(
                    videoWidth = videoSize.width,
                    videoHeight = videoSize.height,
                )
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                // Publish paused seeks too — the ticker only runs while playing.
                // A seek the engine did NOT issue is deliberate: landing inside
                // a sponsor segment opts out of auto-skipping it.
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    performance.stabilize(elapsed())
                    discontinuityEpoch.incrementAndGet()
                    if (skipSeekInProgress) {
                        skipSeekInProgress = false
                    } else {
                        sponsorSkip.onUserSeek(
                            newPosition.positionMs.coerceAtLeast(0L),
                            sponsorBlock.currentSegments,
                        )
                    }
                }
                publish()
            }

            override fun onPlayerError(error: PlaybackException) {
                handleError(error)
            }
        })
        sponsorBlock.onSegmentsLoaded = { segments ->
            // Fired from the manager's IO scope; snapshot writes are main-confined.
            handler.post {
                _snapshot.value = _snapshot.value.copy(sponsorSegments = segments)
            }
        }
    }

    private val ticker = object : Runnable {
        private var persistTick = 0
        override fun run() {
            // Load fence: between the snapshot reset (loadInternal) and the
            // media swap the player still holds the PREVIOUS video, so running
            // skip checks against the new video's segments on the old timeline
            // would issue a bogus seek.
            if (_snapshot.value.prepared) {
                // No skipping while casting, by design: the receiver owns the
                // timeline and its seeks cannot be mirrored back with sample
                // accuracy, so SponsorBlock stays local-only.
                if (activePlayer() === player) {
                    val p = player
                    val skipTo = sponsorSkip.tick(
                        p.currentPosition, sponsorBlock.currentSegments,
                        prefs.isEnabled(PreferenceKeys.SPONSOR_COUNTDOWN),
                    )
                    if (skipTo != null) {
                        skipSeekInProgress = true
                        p.seekTo(skipTo)
                    }
                }
            }
            // Steady playback emits no listener events; without this poll the
            // time bar would freeze between buffering transitions.
            notePlayedTime()
            publish()
            persistTick++
            if (persistTick % 4 == 0) persistPosition()
            handler.postDelayed(this, TICK_MS)
        }
    }

    /**
     * Recovery budgets are for one failure, not for the whole video: once a recovered
     * source has played a while they return, and a muxed (360p) stopgap goes back to
     * adaptive quality once, so one transient stall does not pin the rest of the video.
     */
    private fun notePlayedTime() {
        if (activePlayer() !== player || !player.isPlaying) return
        val videoId = _snapshot.value.videoId ?: return
        val attempt = playbackAttempt?.takeIf { it.videoId == videoId } ?: return
        if (!attempt.played(TICK_MS)) return
        playerLog("recovery_budget_restored", mapOf("muxed_fallback" to muxedFallbackActive))
        if (!muxedFallbackActive || !attempt.tryRestoreAdaptive()) return
        val stream = currentStream ?: return
        val metadata = currentMetadata?.takeIf { it.id == videoId } ?: return
        muxedFallbackActive = false
        rebuildAtCurrentPosition(stream, metadata, forceMuxed = false, startMs = player.currentPosition, reloadCast = true)
    }

    override fun play(urlOrId: String) {
        if (PageKind.isShorts(urlOrId)) return
        val videoId = VideoId.parse(urlOrId) ?: return
        PlaybackClaim.videoId = videoId
        val requestUrl = VideoId.watchUrl(videoId)
        val explicitStart = VideoId.startPositionMs(urlOrId)
        userWantsPlay = true
        if (videoId == _snapshot.value.videoId && _snapshot.value.prepared) {
            _snapshot.value = _snapshot.value.copy(url = requestUrl)
            if (explicitStart != null) {
                seekTo(PlaybackProgress.clampStartMs(explicitStart, activePlayer().duration))
            }
            resumePlayback(activePlayer())
            return
        }
        reportWatchBoundary()
        persistPosition()
        playbackAttempt = PlaybackAttempt(videoId)
        nextPlaybackGeneration()
        playJob?.cancel()
        rebuildJob?.cancel()
        fallbackPreparation?.cancel(); fallbackPreparation = null
        pendingExplicitStartMs = explicitStart
        resetAudioSupplement()
        playJob = scope.launch {
            loadInternal(
                videoId,
                reExtract = false,
                requestUrl = requestUrl,
                startPositionMs = explicitStart,
            )
        }
    }

    override fun retry() {
        val videoId = _snapshot.value.videoId ?: return
        extractor.resetRecovery(videoId)
        playbackAttempt = PlaybackAttempt(videoId)
        val position = player.currentPosition.takeIf {
            currentMetadata?.id == videoId && attachedGeneration == playbackGeneration.get() &&
                firstMediaReady?.isCompleted == true
        }
            // The failed load never reached first frame: its request's explicit
            // start (0 included) must survive the retry instead of falling back
            // to remembered progress.
            ?: pendingExplicitStartMs
        userWantsPlay = true
        nextPlaybackGeneration()
        playJob?.cancel()
        rebuildJob?.cancel()
        fallbackPreparation?.cancel(); fallbackPreparation = null
        muxedFallbackActive = false
        playJob = scope.launch {
            loadInternal(videoId, reExtract = true, requestUrl = _snapshot.value.url, startPositionMs = position)
        }
    }

    /** When a stale sign-in was last renewed after a failed load (elapsed realtime); see [PlaybackSignInRecovery]. */
    @Volatile internal var signInRenewedAtMs: Long? = null

    internal var audioPreference: String? = null
    /** The video the viewer last picked captions on (or off) for; their pick beats the default there. */
    internal var captionChosenFor: String? = null

    /** Chapters belong to one attached source, independently of source submission. */
    internal fun nextPlaybackGeneration(): Long {
        chapterJob?.cancel()
        chapterJob = null
        return playbackGeneration.incrementAndGet()
    }

    /** Menu-open catalog probe: one bounded fresh read per video; never blocks playback. */
    internal var audioSupplementJob: Job? = null
    @Volatile internal var audioSupplement: Pair<Metadata, Stream>? = null
    @Volatile internal var audioSupplementVideo: String? = null

    internal suspend fun loadInternal(
        videoId: String,
        reExtract: Boolean,
        requestUrl: String? = null,
        startPositionMs: Long? = null,
    ) {
        val generation = playbackGeneration.get()
        val reportingGeneration = com.hhst.youtubelite.data.media.MediaSession.snapshot().generation
        val context = beginDiagnostics(videoId, generation)
        val preparing = AppLog.operation(AppLog.Category.PLAYER, "prepare", context.child(), mapOf("reextract" to reExtract))
        val remoteResume = if (startPositionMs == null && prefs.isEnabled(PreferenceKeys.REMEMBER_LAST_POSITION) &&
            !com.hhst.youtubelite.data.media.MediaSession.privateBrowsing()) {
            remoteResumePosition?.let { load -> scope.async {
                try {
                    withTimeoutOrNull(3_000) { load(videoId) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    AppLog.detail(AppLog.Category.PLAYER, "resume.read_failed", mapOf("reason" to error.javaClass.simpleName), context)
                    null
                }
            } }
        } else null
        if (videoId != _snapshot.value.videoId) {
            audioPreference = null
            captionChosenFor = null
            pinnedQuality = startQuality()
        }
        handler.removeCallbacks(diagnosticTicker); handler.post(diagnosticTicker)
        val speed = rememberedSpeed()
        val loop = rememberedLoopMode()
        // Selector constraints and hold state are per-video: a pin left over
        // from the previous video (or its interrupted speed hold) must not
        // apply here. The remembered quality is re-applied after resolve.
        speedHoldActive = false
        skipSeekInProgress = false
        sponsorSkip.reset()
        trackSelector.parameters = trackSelector.parameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setPreferredAudioLanguage(null)
            .build()
        val previous = _snapshot.value
        val sameVideo = previous.videoId == videoId
        val pendingPosition = (startPositionMs ?: previous.positionMs).coerceAtLeast(0L)
        _snapshot.value = (if (sameVideo) previous else PlaybackSnapshot()).copy(
            videoId = videoId,
            url = VideoId.watchUrl(videoId),
            positionMs = if (sameVideo) pendingPosition else (startPositionMs ?: 0L).coerceAtLeast(0L),
            bufferedPositionMs = if (sameVideo) pendingPosition else 0L,
            isPlaying = false,
            isBuffering = true,
            userWantsPlay = userWantsPlay,
            speed = speed,
            loopMode = loop,
            qualityLabel = pinnedQuality,
            prepared = false,
            firstFrameRendered = false,
            ended = false,
            error = null,
            notice = null,
            failureReport = null,
        )
        player.repeatMode = loop.repeatMode
        castPlayer?.repeatMode = loop.repeatMode
        try {
            val extraction = if (reExtract) extractor.extractFresh(videoId, diagnosticContext = context)
                else extractor.extract(videoId, demand = playbackDemand(), diagnosticContext = context)
            val stream = withContext(Dispatchers.IO) { extraction.stream.await() }
            val metadata = withContext(Dispatchers.IO) { extraction.metadata.await() }
            coroutineContext.ensureActive()
            if (!stillCurrent(generation)) return

            muxedFallbackActive = false
            AppLog.event(AppLog.Category.PLAYER, "extraction_complete", mapOf("format_count" to stream.formats.size, "has_hls" to !stream.hlsUrl.isNullOrBlank(), "has_dash" to !stream.dashUrl.isNullOrBlank()), context = context)
            val source = withContext(Dispatchers.IO) { resolveSource(stream, metadata, context) }
            coroutineContext.ensureActive()
            if (!stillCurrent(generation)) return
            currentStream = stream
            currentMetadata = metadata
            // Short-lived reporting endpoints travel with this response; hand them
            // to the session owner while the media identity is still this load.
            onWatchContext?.invoke(videoId, stream.tracking, reportingGeneration)
            rememberAudio(source.audioFormat)
            adaptiveVideoPool = source.videoFormats
            // Clear just before the new source attaches: the old one keeps its
            // pin while the extraction runs and must not adapt up in the gap.
            clearVideoConstraints()
            applyPreferredQualityConstraint(source)
            sponsorBlock.load(videoId, context)

            val durationMs = metadata.duration * 1000L
            // A settled account read still wins, but an in-flight one must never hold the
            // source: the read started at load begin, so waiting the full three seconds here
            // would delay a cached/fast extraction behind the network instead of overlapping it.
            val remoteMs = remoteResume?.let { withTimeoutOrNull(REMOTE_RESUME_GRACE_MS) { it.await() } }?.takeIf {
                !metadata.isLive && reportingGeneration == com.hhst.youtubelite.data.media.MediaSession.snapshot().generation
            }
            coroutineContext.ensureActive()
            if (!stillCurrent(generation)) return
            val startMs = PlaybackProgress.resolveStartMs(
                startPositionMs,
                rememberedPosition(videoId, metadata.duration),
                durationMs,
                remoteMs,
            )
            AppLog.detail(AppLog.Category.PLAYER, "resume.selected", mapOf("position_ms" to startMs,
                "source" to when { startPositionMs != null -> "explicit"; remoteMs != null -> "account"; else -> "local" }), context)
            val mediaReady = CompletableDeferred<Unit>()
            firstMediaReady = mediaReady
            attachedContext = context
            player.setMediaSource(source.mediaSource, startMs)
            player.setPlaybackSpeed(speed)
            mediaPrepares.incrementAndGet()
            player.prepare()
            attachedGeneration = generation
            // System media card / AVRCP read the session player's metadata;
            // PlaybackService.refresh() mirrors it into the notification too.
            // Player.mediaMetadata is read-only — title/author ride on the
            // MediaItem built by MediaSourceResolver instead.
            // While casting, the receiver keeps the audio; local stays paused
            // until the host recasts the prepared source onto the TV.
            player.playWhenReady = castPlayer == null && userWantsPlay

            // Restore persisted captions only when the key still maps to a
            // parseable track, or the badge would lie.
            val subKey = SubtitleSelection.migrate(
                startSubtitleKey(stream.subtitles),
                stream.subtitles,
            )
            if (subKey != null && resolver.hasSubtitleTrack(stream.subtitles, subKey)) {
                applySubtitle(subKey)
            }

            val audioChoices = AudioTrackIdentity.choices(stream.formats)
            _snapshot.value = _snapshot.value.copy(
                title = metadata.title,
                author = metadata.author,
                isLive = metadata.isLive,
                qualities = trackQualityLabels(),
                subtitleKey = subKey,
                subtitleTracks = stream.subtitles.map {
                    SubtitleTrack(it.languageCode, it.autoGenerated)
                },
                audioTracks = audioChoices,
                audioTrackKey = source.audioFormat?.let { AudioTrackIdentity.key(it) }
                    ?: audioPreference,
                durationMs = durationMs,
                prepared = true,
                error = null,
                chapters = emptyList(), storyboard = null,
                videoFormat = source.videoFormat,
                audioFormat = source.audioFormat,
            )
            publishRenditionAudio()
            AppLog.event(AppLog.Category.PLAYER, "media_source_submitted", mapOf("duration_ms" to (elapsed() - loadStartedAt)), context = context)
            preparing.finish(DiagnosticOutcome.SUCCESS, "media_source_submitted")

            // During recast the local player is paused and the receiver still
            // plays the previous video until startCasting succeeds. Binding the
            // notification now would show the new title for that receiver.
            // markReceiverIdentity updates it after the handoff.
            if (castPlayer == null) {
                publishNotification(
                    player = activePlayer(),
                    title = metadata.title,
                    author = metadata.author,
                    videoId = videoId,
                )
            }
            maybeFetchOriginalTitle(videoId, metadata.title)
            // Publish the prepared source immediately. Optional /next must not compete
            // with initial media reads, or hold the title/controls behind chapter parsing.
            if (castPlayer != null) mediaReady.complete(Unit)
            chapterJob = scope.launch {
                if (withTimeoutOrNull(15_000) { mediaReady.await(); true } != true) return@launch
                var failure: String? = null
                val extras = try {
                    withContext(Dispatchers.IO) { extraction.chapters.await() }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    failure = e.javaClass.simpleName + ":" + e.message
                    null
                }
                // The account's read can come back without chapters (a TV sign-in reads through the
                // TV client, which sends none). Chapters are public: read the public page directly.
                var source = if (extras?.chapters.isNullOrEmpty()) "none" else "watch"
                val chapters = extras?.chapters.orEmpty().ifEmpty {
                    try {
                        withContext(Dispatchers.IO) { extractor.publicChapters(videoId) }.also { if (it.isNotEmpty()) source = "public" }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (e: Exception) {
                        failure = (failure?.plus(" | ") ?: "") + e.javaClass.simpleName + ":" + e.message
                        emptyList()
                    }
                }
                AppLog.event(AppLog.Category.PLAYER, "chapters_loaded", mapOf("count" to chapters.size, "source" to source,
                    "failure" to failure.orEmpty().take(200)), context = context)
                if (stillCurrent(generation) && attachedGeneration == generation) {
                    _snapshot.value = _snapshot.value.copy(chapters = chapters, storyboard = extras?.storyboard)
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) {
                preparing.finish(DiagnosticOutcome.CANCELLED, "load_cancelled")
                if (diagnosticContext === context) playbackOperation?.finish(DiagnosticOutcome.CANCELLED, "load_cancelled")
                throw t
            }
            if (!stillCurrent(generation)) return
            val notice = (t as? PlaybackResolutionException)?.accessNotice
            if (notice != null) {
                val reason = notice.name.lowercase()
                preparing.finish(DiagnosticOutcome.DEFERRED, reason)
                if (diagnosticContext === context) playbackOperation?.finish(DiagnosticOutcome.DEFERRED, reason)
                player.pause()
                userWantsPlay = false
                _snapshot.value = _snapshot.value.copy(isBuffering = false, isPlaying = false,
                    userWantsPlay = false, notice = notice,
                    error = null, failureReport = null)
                return
            }
            val now = android.os.SystemClock.elapsedRealtime()
            if (PlaybackSignInRecovery.shouldRenew(t, com.hhst.youtubelite.data.media.MediaSession.signedIn(), now, signInRenewedAtMs)) {
                // Signing out and back in fixed this by hand; do the same without losing the account.
                signInRenewedAtMs = now
                val renewed = withContext(Dispatchers.IO) { com.hhst.youtubelite.data.media.MediaSession.renewSignIn() }
                playerLog("signin_renewed", mapOf("ok" to renewed))
                if (stillCurrent(generation)) {
                    preparing.finish(DiagnosticOutcome.DEFERRED, "signin_renewed")
                    if (diagnosticContext === context) playbackOperation?.finish(DiagnosticOutcome.DEFERRED, "signin_renewed")
                    retry()
                }
                return
            }
            preparing.finish(DiagnosticOutcome.FAILURE, "prepare_failed", t)
            if (diagnosticContext === context) playbackOperation?.finish(DiagnosticOutcome.FAILURE, "prepare_failed")
            // The previous media stays attached on failure. Pausing it prevents
            // its audio from continuing under the new video's error screen.
            // A failed local load does not pause the receiver; the active Cast
            // session keeps playing.
            player.pause()
            val report = failureReport(t, "prepare")
            _snapshot.value = _snapshot.value.copy(
                isBuffering = false,
                error = report.summary,
                failureReport = report,
            )
        } finally {
            remoteResume?.cancel()
            preparing.finish(DiagnosticOutcome.SUPERSEDED, "generation_replaced")
        }
    }

    override fun stop() {
        PlaybackClaim.videoId = null
        reportWatchBoundary()
        progressWatchdog.reset("cancelled")
        playbackOperation?.finish(DiagnosticOutcome.CANCELLED, "user_stopped")
        nextPlaybackGeneration()
        userWantsPlay = false
        playJob?.cancel()
        rebuildJob?.cancel()
        fallbackPreparation?.cancel(); fallbackPreparation = null
        persistPosition()
        receiverVideoId = null
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(diagnosticTicker)
        performance.reset(elapsed())
        player.stop()
        player.clearMediaItems()
        adaptiveVideoPool = emptyList()
        pinnedQuality = null
        resetAudioSupplement()
        _snapshot.value = PlaybackSnapshot()
        diagnosticContext = null; attachedContext = null
        playbackAttempt = null
        attachCastPlayer(null)
        notificationController?.onStopped()
    }

    private fun reportWatchBoundary() {
        val state = _snapshot.value
        if (state.videoId == null || state.videoId != currentMetadata?.id || attachedGeneration != playbackGeneration.get()) return
        val active = activePlayer()
        onWatchBoundary?.invoke(state.copy(isPlaying = active.isPlaying), active.currentPosition.coerceAtLeast(0))
    }

    override fun setVideoVisible(visible: Boolean) {
        if (videoVisible != visible) performance.stabilize(elapsed())
        videoVisible = visible
    }

    override fun setAudioOnly(enabled: Boolean) {
        trackSelector.parameters = trackSelector.parameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, enabled)
            .build()
    }

    override fun setVideoSurface(surface: SurfaceView?) {
        if (surface === videoSurface) return
        playerLog("surface_changed", mapOf("attached" to (surface != null), "valid" to surface?.holder?.surface?.isValid))
        if (surface != null && surface !== videoSurface) surfaceSwitches.incrementAndGet()
        videoSurface?.holder?.removeCallback(surfaceLifecycle)
        invalidateFirstFrame()
        videoSurface = surface
        surface?.holder?.addCallback(surfaceLifecycle)
        performance.stabilize(elapsed())
        player.setVideoSurfaceView(surface)
    }

    internal fun activePlayer(): Player = castPlayer ?: player

    override fun playOrPause() {
        // Reaching the end can leave the play intent set; the next tap is replay.
        if (activePlayer().playbackState == Player.STATE_ENDED || !userWantsPlay) play() else pause()
    }

    override fun play() {
        if (_snapshot.value.notice != null) return
        userWantsPlay = true
        performance.stabilize(elapsed())
        playerLog("resume", mapOf("position_ms" to activePlayer().currentPosition))
        resumePlayback(activePlayer())
        notifyTransport(activePlayer().isPlaying)
    }

    override fun pause() {
        userWantsPlay = false
        playerLog("pause", mapOf("position_ms" to activePlayer().currentPosition))
        activePlayer().pause()
        notifyTransport(false)
    }

    private fun notifyTransport(isPlaying: Boolean) {
        notificationController?.onPlayingChanged(
            PlaybackTransport.showAsPlaying(userWantsPlay, isPlaying),
        )
    }

    override fun cancelPending(pausePlayback: Boolean) {
        progressWatchdog.reset("cancelled")
        if (pausePlayback) playbackOperation?.finish(DiagnosticOutcome.CANCELLED, "closed")
        val retainedSource = _snapshot.value.prepared &&
            _snapshot.value.videoId == currentMetadata?.id &&
            attachedContext != null && attachedContext == diagnosticContext &&
            attachedGeneration == playbackGeneration.get()
        val generation = nextPlaybackGeneration()
        // Closing cancels asynchronous work but retains prepared media for
        // reopening. Its new surface frames, errors and end events still belong
        // to this session; a pending replacement must remain invalidated.
        if (retainedSource) attachedGeneration = generation
        playerLog("pending_cancelled", mapOf("retained_source" to retainedSource, "pause_playback" to pausePlayback))
        if (pausePlayback) userWantsPlay = false
        playJob?.cancel()
        rebuildJob?.cancel()
        fallbackPreparation?.cancel(); fallbackPreparation = null
        persistPosition()
        if (pausePlayback) runCatching { activePlayer().pause() }
    }

    /** Headset / notification Play and in-player resume share this path. */
    private fun resumePlayback(p: Player) {
        // Never let both ends roll: handing control to local pauses the TV,
        // and handing control back to the receiver pauses the phone.
        if (p === player) castPlayer?.pause() else player.pause()
        when {
            !_snapshot.value.prepared && _snapshot.value.videoId != null -> {
                if (playJob?.isActive == true) {
                    _snapshot.value = _snapshot.value.copy(userWantsPlay = userWantsPlay)
                } else retry()
            }
            _snapshot.value.error != null -> retry()
            p.playbackState == Player.STATE_ENDED -> replayFromStart(p)
            p.playerError != null -> retry()
            // Paused for hours (the phone or TV slept): the stream's signed URLs have
            // expired, so playing on would run out of buffer and fail. Read it again first.
            p === player && sourceExpiresSoon() -> {
                playerLog("resume_expired_source", mapOf("position_ms" to player.currentPosition))
                retry()
            }
            else -> p.play()
        }
    }

    private fun sourceExpiresSoon(): Boolean {
        if (currentMetadata?.isLive == true) return false
        val formats = listOfNotNull(_snapshot.value.videoFormat, _snapshot.value.audioFormat)
        val expiry = formats.mapNotNull { format ->
            format.requestPlan?.expiresAtMillis?.takeIf { it != Long.MAX_VALUE } ?: format.expiresAtMillis
        }.minOrNull() ?: return false
        return expiry - System.currentTimeMillis() < RESUME_EXPIRY_MARGIN_MS
    }

    override fun pauseLocal() { player.pause() }

    override fun markReceiverIdentity(videoId: String, title: String, author: String?) {
        receiverVideoId = videoId
        val p = castPlayer ?: return
        publishNotification(p, title, author)
    }

    override fun markReceiverSource(source: CastSource) {
        markReceiverIdentity(source.videoId, source.title, source.author)
        if (castPlayer == null || source.videoId != _snapshot.value.videoId) return
        val video = source.video ?: return
        val label = qualityLabelOf(video.height, video.fps)
        val pool = if (source.audio == null) currentStream?.formats.orEmpty().filter(StreamSelection::isMuxed)
            else castCandidates()
        val compatible = pool.filter { it.url.isNotBlank() && isAvc(it) && it.height <= CAST_MAX_HEIGHT }
            .ifEmpty { pool }
        if (pinnedQuality != null) pinnedQuality = label
        _snapshot.value = _snapshot.value.copy(
            qualityLabel = pinnedQuality,
            activeQuality = label,
            qualities = compatible.filter { it.height > 0 }.sortedByDescending { it.height }
                .map { qualityLabelOf(it.height, it.fps) }.distinct(),
            videoFormat = video,
            audioFormat = source.audio ?: video,
        )
    }

    /** STATE_ENDED ignores playWhenReady: rewind to 0 and start over. */
    private fun replayFromStart(p: Player) {
        // Only the local listener consumes skipSeekInProgress (in
        // onPositionDiscontinuity); the cast listener has none, so setting
        // the flag for a cast replay would leak it into the next LOCAL user
        // seek and wrongly suppress sponsorSkip.onUserSeek there.
        if (p === player) skipSeekInProgress = true
        p.seekTo(0)
        p.play()
    }

    override fun seekTo(positionMs: Long) {
        val p = activePlayer()
        val duration = p.duration
        val target = if (duration > 0) positionMs.coerceAtMost(duration) else positionMs
        p.seekTo(target.coerceAtLeast(0L))
    }

    override fun setScrubbing(active: Boolean) {
        if (castPlayer != null && active) return
        if (player.isScrubbingModeEnabled != active) player.setScrubbingModeEnabled(active)
    }

    override fun scrubTo(positionMs: Long) {
        if (castPlayer != null || !player.isScrubbingModeEnabled) return
        seekTo(positionMs)
    }

    override fun seekRelative(offsetMs: Long) {
        seekTo(activePlayer().currentPosition + offsetMs)
    }

    override fun setSpeed(speed: Float) {
        if (speed != activePlayer().playbackParameters.speed) performance.stabilize(elapsed())
        val clamped = speed.coerceIn(0.25f, 3f)
        activePlayer().setPlaybackSpeed(clamped)
        // A long-press 2x rate is transient. Persisting it would store a rate
        // the user did not select.
        if (speed != 2f || !speedHoldActive) {
            if (prefs.isEnabled(PreferenceKeys.REMEMBER_PLAYBACK_SPEED)) {
                cache.put(KEY_SPEED, clamped.toString(), PREF_TTL_MS)
            }
        }
    }

    private var speedHoldActive = false

    override fun setSpeedHold(active: Boolean) {
        speedHoldActive = active
    }

    override fun setQueueNavigation(hasNext: Boolean, hasPrevious: Boolean) {
        notificationController?.onQueueNavigation(hasNext, hasPrevious)
    }

    override fun setLoopMode(mode: LoopMode) {
        player.repeatMode = mode.repeatMode
        castPlayer?.repeatMode = mode.repeatMode
        _snapshot.value = _snapshot.value.copy(loopMode = mode)
        cache.put(if (shortsMode) KEY_SHORTS_LOOP_MODE else KEY_LOOP_MODE, mode.persistedValue.toString(), PREF_TTL_MS)
        if (shortsMode) prefs.setEnabled(PreferenceKeys.SHORTS_AUTO_ADVANCE, ShortsAdvance.switchFor(mode))
    }

    private fun storedShortsLoopMode(): LoopMode? =
        cache.get(KEY_SHORTS_LOOP_MODE, String::class.java)?.toIntOrNull()?.let(LoopMode::fromPersisted)

    /** The Settings switch moved: store the matching Shorts order, live if a Short is playing. */
    private fun applyShortsAdvanceSwitch() {
        val mode = ShortsAdvance.modeForSwitch(prefs.isEnabled(PreferenceKeys.SHORTS_AUTO_ADVANCE), storedShortsLoopMode()) ?: return
        cache.put(KEY_SHORTS_LOOP_MODE, mode.persistedValue.toString(), PREF_TTL_MS)
        if (!shortsMode) return
        player.repeatMode = mode.repeatMode
        castPlayer?.repeatMode = mode.repeatMode
        _snapshot.value = _snapshot.value.copy(loopMode = mode)
    }

    override fun setShortsMode(enabled: Boolean) {
        if (shortsMode == enabled) return
        shortsMode = enabled
        val mode = rememberedLoopMode()
        player.repeatMode = mode.repeatMode
        castPlayer?.repeatMode = mode.repeatMode
        _snapshot.value = _snapshot.value.copy(loopMode = mode)
    }

    /**
     * Quality change. A pick is a pure track-selection change (instantaneous,
     * keeps position/buffer) on multi-track sources; full rebuild only when
     * the source carries no choice (single rep / muxed / live / pre-prepare).
     */
    override fun setQuality(label: String?) {
        (castPlayer as? RemoteTrackControl)?.let { remote ->
            remote.setRemoteQuality(label)
            _snapshot.value = _snapshot.value.copy(qualityLabel = label)
            return
        }
        if (castPlayer != null && !localDivergedFromReceiver()) {
            // The receiver's format pool can differ from the paused local tracks. Keep the
            // requested pin until its source is published, including an explicit return to auto.
            pinnedQuality = label
            _snapshot.value = _snapshot.value.copy(qualityLabel = label)
            if (prefs.isEnabled(PreferenceKeys.REMEMBER_QUALITY)) {
                if (label == null) cache.invalidate(KEY_QUALITY) else cache.put(KEY_QUALITY, label, PREF_TTL_MS)
            }
            handler.post { if (castPlayer != null) onCastManifestReload?.invoke() }
            return
        }
        val rebuilding = rebuildJob?.isActive == true || _snapshot.value.error != null
        if (label == null) {
            clearVideoConstraints()
            pinnedQuality = null
            _snapshot.value = _snapshot.value.copy(qualityLabel = null)
            if (prefs.isEnabled(PreferenceKeys.REMEMBER_QUALITY)) cache.invalidate(KEY_QUALITY)
            if (rebuilding) {
                val stream = currentStream ?: return
                val metadata = currentMetadata ?: return
                rebuildAtCurrentPosition(stream, metadata, preferredQuality = null, reloadCast = true)
            }
            return
        }
        if (!rebuilding && switchQualityByTrack(label)) return
        // An explicit pick is a request for that quality: a muxed stopgap left by an
        // earlier stall must not keep forcing 360p onto the rebuild.
        muxedFallbackActive = false
        val stream = currentStream ?: return
        val metadata = currentMetadata ?: return
        pinnedQuality = label
        if (prefs.isEnabled(PreferenceKeys.REMEMBER_QUALITY)) {
            cache.put(KEY_QUALITY, label, PREF_TTL_MS)
        }
        rebuildAtCurrentPosition(
            stream, metadata, preferredQuality = label, reloadCast = true,
        )
    }

    internal data class VideoTrackRef(
        val group: Tracks.Group,
        val index: Int,
        val format: MediaFormat,
    )

    override fun setAudioTrack(trackKey: String?) {
        (castPlayer as? RemoteTrackControl)?.let { remote ->
            remote.setRemoteAudio(trackKey)
            _snapshot.value = _snapshot.value.copy(audioTrackKey = trackKey)
            return
        }
        // A manual dub applies to this video. Every new video starts with Original.
        audioPreference = trackKey
        val renditionMenu = _snapshot.value.audioTracks.any { it.key.startsWith("hls:") }
        if (trackKey?.startsWith("hls:") == true || (trackKey == null && renditionMenu)) {
            _snapshot.value = _snapshot.value.copy(audioTrackKey = trackKey)
            applyRenditionAudio(trackKey)
            return
        }
        val stream = currentStream ?: return
        val metadata = currentMetadata ?: return
        if (trackKey == null) {
            rebuildAtCurrentPosition(stream, metadata, audioTrackKey = null, reloadCast = true)
            return
        }
        // The catalog supplement may expose tracks the current pool lacks; rebuild
        // from that source so the picked track actually decodes. Same identity and
        // generation: the supplement was read for this video under the live session.
        val supplement = audioSupplement
        val target = supplement?.takeIf { (supMetadata, supStream) ->
            supMetadata.id == metadata.id && supStream !== stream &&
                AudioCatalogSupplement.needsSupplement(stream.formats, supStream.formats, trackKey)
        }
        rebuildAtCurrentPosition(
            target?.second ?: stream, target?.first ?: metadata,
            audioTrackKey = trackKey, reloadCast = true,
        )
    }

    /**
     * The user opened the audio menu while the source exposed fewer named
     * tracks than the service can provide (intermittent client answers). One
     * bounded catalog read per video, on demand only, never on the playback path.
     */
    override fun onAudioMenuOpened() {
        val snapshot = _snapshot.value
        if (snapshot.isLive == true || snapshot.audioTracks.size > 1) return
        val metadata = currentMetadata ?: return
        val generation = playbackGeneration.get()
        if (metadata.id == audioSupplementVideo) return
        if (audioSupplementJob?.isActive == true) return
        audioSupplementJob = scope.launch {
            try {
                val (supMetadata, supStream) = withContext(Dispatchers.IO) {
                    extractor.awaitMedia(metadata.id)
                }
                if (currentMetadata?.id != metadata.id || generation != playbackGeneration.get()) return@launch
                audioSupplementVideo = metadata.id
                val known = _snapshot.value.audioTracks.map { it.key }.toSet()
                val extra = AudioCatalogSupplement.extraChoices(known, supStream.formats)
                if (extra.isEmpty()) {
                    AppLog.detail(AppLog.Category.PLAYER, "audio_supplement_empty",
                        mapOf("video_id" to metadata.id))
                    return@launch
                }
                audioSupplement = supMetadata to supStream
                _snapshot.value = _snapshot.value.copy(audioTracks = _snapshot.value.audioTracks + extra)
                AppLog.detail(AppLog.Category.PLAYER, "audio_supplement_added",
                    mapOf("video_id" to metadata.id, "tracks" to extra.size))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // One bounded attempt per video: a failed probe must not loop behind the menu.
                audioSupplementVideo = metadata.id
                AppLog.detail(AppLog.Category.PLAYER, "audio_supplement_failed",
                    mapOf("video_id" to metadata.id, "reason" to (error.message ?: error.javaClass.simpleName)))
            }
        }
    }

    /**
     * Caption selection. Off disables the text renderer but keeps the
     * remembered key so turning captions back on restores the same track.
     */
    override fun setSubtitle(trackKey: String?): Boolean {
        captionChosenFor = _snapshot.value.videoId
        (castPlayer as? RemoteTrackControl)?.let { remote ->
            remote.setRemoteCaptions(trackKey)
            _snapshot.value = _snapshot.value.copy(subtitleKey = trackKey, subtitleEnabled = trackKey != null)
            return true
        }
        val previousKey = _snapshot.value.subtitleKey
        if (trackKey != null &&
            !resolver.hasSubtitleTrack(currentStream?.subtitles.orEmpty(), trackKey)
        ) {
            return false
        }
        if (trackKey == null) {
            cache.put(KEY_SUBTITLE_OFF, "1", PREF_TTL_MS)
            _snapshot.value = _snapshot.value.copy(subtitleKey = null)
        } else {
            cache.invalidate(KEY_SUBTITLE_OFF)
            cache.put(KEY_SUBTITLE, trackKey, PREF_TTL_MS)
            _snapshot.value = _snapshot.value.copy(subtitleKey = trackKey)
        }
        val stream = currentStream
        val metadata = currentMetadata
        if (stream != null && metadata != null && (trackKey != null || previousKey != null)) {
            rebuildAtCurrentPosition(stream, metadata, subtitleKey = trackKey)
        }
        applySubtitle(trackKey)
        return true
    }

    override fun cancelSponsorSkip() {
        sponsorSkip.cancelPending()
        updateSnapshotFromSponsor()
    }

    override fun skipSponsorNow() {
        if (activePlayer() !== player) return
        val target = sponsorSkip.skipPending()
        if (target != null) {
            skipSeekInProgress = true
            player.seekTo(target)
        }
    }

    override fun skipSponsorChipSegment() {
        if (activePlayer() !== player) return
        val target = sponsorSkip.chipTarget(player.currentPosition, sponsorBlock.currentSegments)
        if (target != null) {
            if (sponsorSkip.chipIsHighlight) sponsorSkip.dismissHighlightChip()
            skipSeekInProgress = true
            player.seekTo(target)
        }
    }

    /**
     * Cast-friendly stream pick: H.264 MP4 + AAC decode on every receiver
     * (sidx-friendly); VP9/AV1/Opus only when nothing else matched, capped at
     * 1080p so the LAN proxy is not saturated. A muxed stream carries its own
     * audio and may serve as the video representation alone.
     */
    override fun currentCastSource(): CastSource? {
        val meta = currentMetadata ?: return null
        val id = _snapshot.value.videoId ?: return null
        // A failed load (extraction error) leaves the previous video's stream
        // data in place; casting it under the NEW id would play the old video.
        if (meta.id != id) return null
        val pool = castCandidates()
        val preferred = _snapshot.value.qualityLabel
        val avcCapped = pool.filter { isAvc(it) && it.height <= CAST_MAX_HEIGHT }
        val video = StreamSelection.selectVideo(avcCapped, preferred)
            ?: pool.firstOrNull { isAvc(it) && it.height <= CAST_MAX_HEIGHT }
            ?: pool.firstOrNull { isAvc(it) }
            ?: pool.firstOrNull { it.height <= CAST_MAX_HEIGHT }
            ?: pool.firstOrNull()
        val audio = castAudio(video)
        if (video == null || audio == null) return null
        return CastSource(
            videoId = id,
            title = meta.title.ifBlank { _snapshot.value.title },
            durationSec = meta.duration,
            video = video,
            audio = if (audio == video) null else audio,
            author = meta.author,
            // Public CDN URL. The receiver fetches artwork directly; the LAN
            // proxy is not required, and CORS does not apply.
            thumbnailUrl = VideoId.thumbnailUrl(id),
        )
    }

    /**
     * DLNA renderers play one progressive file: pick the best muxed format
     * (H.264/AAC first, 1080p cap like the chromecast pick). Separate A/V
     * tracks have no receiver-side remux, so they are not considered; null
     * means the caller surfaces the no-muxed failure instead of casting.
     */
    override fun currentMuxedCastSource(): CastSource? {
        val meta = currentMetadata ?: return null
        val id = _snapshot.value.videoId ?: return null
        if (meta.id != id) return null
        val pool = currentStream?.formats
            ?.filter(StreamSelection::isMuxed)
            ?.filter { it.url.isNotBlank() }
            .orEmpty()
        val preferred = _snapshot.value.qualityLabel
        val avcCapped = pool.filter { isAvc(it) && it.height <= CAST_MAX_HEIGHT }
        val video = StreamSelection.selectVideo(avcCapped, preferred)
            ?: pool.firstOrNull { isAvc(it) && it.height <= CAST_MAX_HEIGHT }
            ?: pool.firstOrNull { isAvc(it) }
            ?: pool.firstOrNull { it.height <= CAST_MAX_HEIGHT }
            ?: pool.firstOrNull()
            ?: return null
        return CastSource(
            videoId = id,
            title = meta.title.ifBlank { _snapshot.value.title },
            durationSec = meta.duration,
            video = video,
            audio = null,
            author = meta.author,
            thumbnailUrl = VideoId.thumbnailUrl(id),
        )
    }

    override suspend fun prepareCastSource(): CastSource? = prepareThenPick { currentCastSource() }

    override suspend fun prepareMuxedCastSource(): CastSource? = prepareThenPick { currentMuxedCastSource() }

    override fun attachCastPlayer(delegate: Player?): Boolean {
        val keepLocal = localDivergedFromReceiver() && delegate == null
        // The listener lives on the CAST player; removing it from the local
        // one is a silent no-op and leaks one listener per session.
        castListener?.let { l -> runCatching { castPlayer?.removeListener(l) } }
        castListener = null
        castPlayer = delegate
        skipSeekInProgress = false
        sponsorSkip.reset()
        if (delegate == null) {
            receiverVideoId = null
            if (pinnedQuality == null) clearVideoConstraints()
            else findVideoTrack(StreamSelection.parseHeight(pinnedQuality!!), StreamSelection.parseFps(pinnedQuality!!))
                ?.let(::applyVideoTrackOverride)
            handler.removeCallbacks(ticker)
            if (player.isPlaying) handler.post(ticker)
            publishNotification(player)
            publish()
            return keepLocal
        }
        receiverVideoId = _snapshot.value.videoId
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (localDivergedFromReceiver()) return
                handler.removeCallbacks(ticker)
                if (isPlaying) handler.post(ticker)
                else persistPosition()
                publish()
                notifyTransport(isPlaying)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (localDivergedFromReceiver()) return
                publish()
                if (playbackState == Player.STATE_ENDED) handleEnded()
            }

            override fun onPlayerError(error: PlaybackException) {
                if (castPlayer == null) return
                val pos = castPlayer?.currentPosition ?: 0L
                val keepLocal = attachCastPlayer(null)
                if (!keepLocal) {
                    if (pos > 0L) seekTo(pos)
                    play()
                }
                onCastError?.invoke()
            }
        }
        delegate.addListener(listener)
        castListener = listener
        delegate.repeatMode = _snapshot.value.loopMode.repeatMode
        delegate.setPlaybackSpeed(player.playbackParameters.speed)
        // Local surface blacks out; keep it paused and silent.
        player.pause()
        // The notification/MediaSession must follow the delegation too, or
        // headset keys and the play state keep driving the paused local player.
        publishNotification(delegate)
        publish()
        return false
    }

    /**
     * Re-extracts [videoId] (the published proxy identity, not necessarily
     * the phone's current media) and returns a fresh URL for token "v"/"a".
     */
    override fun refreshCastUrl(token: String, videoId: String?, itag: Int?): String? {
        val id = videoId ?: _snapshot.value.videoId ?: return null
        val generation = playbackGeneration.get()
        val reportingGeneration = com.hhst.youtubelite.data.media.MediaSession.snapshot().generation
        return runCatching {
            runBlocking {
                refreshCastMutex.withLock {
                    val fresh = withTimeoutOrNull(45_000) {
                        withContext(Dispatchers.IO) {
                            val extracted = extractor.extractFresh(id).stream.await()
                            val url = pickPublishedUrl(extracted, token, itag)
                            val localMeta = currentMetadata
                            val source = if (localMeta != null && localMeta.id == id) {
                                resolveSource(extracted, localMeta)
                            } else {
                                null
                            }
                            handler.post {
                                // A proxy may still need its URL after local playback changes.
                                // Only the captured source may update local state and reporting.
                                if (stillCurrent(generation) && attachedGeneration == generation &&
                                    _snapshot.value.videoId == id && reportingGeneration ==
                                    com.hhst.youtubelite.data.media.MediaSession.snapshot().generation) {
                                    currentStream = extracted
                                    onWatchContext?.invoke(id, extracted.tracking, reportingGeneration)
                                    if (source != null) {
                                        rememberAudio(source.audioFormat)
                                        adaptiveVideoPool = source.videoFormats
                                    }
                                }
                            }
                            url
                        }
                    }
                    fresh
                }
            }
        }.getOrNull()
    }

    override fun backupCastUrl(token: String, videoId: String?, itag: Int?, failedProfile: String?): String? {
        if (currentMetadata?.id != videoId) return null
        val profile = failedProfile?.let(StreamClient::byName) ?: return null
        val stream = currentStream ?: return null
        return pickPublishedUrl(stream.excluding(profile), token, itag)
    }

    override fun preparePlayback(urlOrId: String) {
        if (PageKind.isShorts(urlOrId)) return
        // Playback owns this video now: stop warming it so the prefetch cannot take the pipe.
        PlaybackClaim.videoId = VideoId.parse(urlOrId)
        extractor.preparePlayback(urlOrId, playbackDemand(VideoId.parse(urlOrId)))
    }

    override fun prefetchDemand(videoId: String): PlaybackDemand = playbackDemand(videoId)

    private fun updateSnapshotFromSponsor() {
        val s = _snapshot.value
        if (s.sponsorCountdownSec != sponsorSkip.countdownSec ||
            s.sponsorChip != sponsorSkip.chipActive ||
            s.sponsorChipHighlight != sponsorSkip.chipIsHighlight
        ) {
            _snapshot.value = s.copy(
                sponsorCountdownSec = sponsorSkip.countdownSec,
                sponsorChip = sponsorSkip.chipActive,
                sponsorChipHighlight = sponsorSkip.chipIsHighlight,
            )
        }
    }

    internal fun stillCurrent(generation: Long): Boolean =
        generation == playbackGeneration.get()

    internal fun publishNotification(
        player: Player,
        title: String = _snapshot.value.title,
        author: String? = _snapshot.value.author,
        videoId: String? = _snapshot.value.videoId,
    ) {
        if (castPlayer != null &&
            receiverVideoId != null && receiverVideoId != _snapshot.value.videoId
        ) {
            return
        }
        val id = videoId ?: return
        notificationController?.onLoaded(player, title, author, VideoId.thumbnailUrl(id))
    }

    internal fun localDivergedFromReceiver(): Boolean {
        val id = _snapshot.value.videoId ?: return false
        val recv = receiverVideoId ?: return false
        return id != recv
    }

    companion object {
        internal const val TAG = "PlaybackEngine"
        internal const val TICK_MS = 250L
        internal const val CAST_MAX_HEIGHT = 1080
        /** A paused source re-reads before playing when its URLs expire within this. */
        internal const val RESUME_EXPIRY_MARGIN_MS = 2 * 60 * 1000L
        internal val PROGRESS_TTL_MS = TimeUnit.DAYS.toMillis(3)
        internal const val KEY_SPEED = "player:speed"
        internal const val KEY_QUALITY = "player:quality"
        internal const val KEY_LOOP_MODE = "player:loop_mode"
        internal const val KEY_SHORTS_LOOP_MODE = "player:shorts_loop_mode"
        internal const val KEY_SUBTITLE = "player:subtitle_language"
        /** How long a still-running account resume read may delay source submission. */
        internal const val REMOTE_RESUME_GRACE_MS = 600L
        internal const val KEY_SUBTITLE_OFF = "player:subtitle_off"
    }
}
