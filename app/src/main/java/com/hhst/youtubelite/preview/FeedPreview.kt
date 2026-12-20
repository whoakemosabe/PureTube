@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.hhst.youtubelite.preview

import android.content.Context
import android.media.AudioManager
import android.net.ConnectivityManager
import android.os.SystemClock
import android.graphics.Matrix
import android.view.TextureView
import android.view.View
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.hhst.youtubelite.diagnostics.AppLog
import com.hhst.youtubelite.extension.ExtensionManager
import com.hhst.youtubelite.extension.PreferenceChoices
import com.hhst.youtubelite.extension.PreferenceKeys
import com.hhst.youtubelite.extractor.Extractor
import com.hhst.youtubelite.extractor.PlaybackDemand
import com.hhst.youtubelite.player.datasource.MediaSourceResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Feed previews, like the YouTube app: the card you stop on plays muted at low quality.
 * One small player for the whole app, separate from the real one: nothing here reports
 * watch time, adds to history or changes the remembered quality and speed.
 */
class FeedPreview(
    private val context: Context,
    private val extractor: Extractor,
    private val resolver: MediaSourceResolver,
    private val prefs: ExtensionManager,
    /** True while the real player plays (a video, the mini player, background audio): previews wait. */
    private val mainPlaying: Flow<Boolean> = emptyFlow(),
    /**
     * The real player's request for a video. A preview asks for exactly that, so it joins the
     * Home warm-up already in flight and a tap on the card opens on the same answer.
     */
    private val demandFor: (String) -> PlaybackDemand? = { null },
    /** Starts what opening a video starts (browser identity, media cache), once, before the first read. */
    private val startRuntime: () -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var job: Job? = null
    private var mainBusy = false
    /** The screen that asked for the current preview; another screen going away must not stop it. */
    private var owner: Any? = null
    private var videoSize = VideoSize.UNKNOWN

    /** Cheap answer for feeds on every scroll frame: false when previews are switched off. */
    @Volatile var enabled: Boolean = readEnabled()
        private set

    private fun readEnabled() = !prefs.isEnabled(PreferenceKeys.DATA_SAVER) &&
        prefs.choice(PreferenceChoices.FEED_PREVIEWS) != "off"

    init {
        prefs.addOnChangedListener { key ->
            if (key == "*" || key == PreferenceChoices.FEED_PREVIEWS || key == PreferenceKeys.DATA_SAVER) {
                enabled = readEnabled()
                if (!enabled) scope.launch { stop() }
            }
            if (key == "*" || key == PreferenceKeys.FEED_PREVIEW_SOUND) scope.launch {
                setMuted(!prefs.isEnabled(PreferenceKeys.FEED_PREVIEW_SOUND))
            }
        }
        scope.launch {
            mainPlaying.collect { busy ->
                val was = mainBusy
                mainBusy = busy
                // One video at a time: the real player takes the decoder and the speakers.
                if (busy) stop()
                else if (was) _freed.value++
            }
        }
    }
    private var requested: String? = null
        set(value) { field = value; _target.value = value }

    private val _target = MutableStateFlow<String?>(null)
    /** The video being loaded or played. Its card holds the picture's view from the start:
     *  the player draws no first frame without somewhere to draw it. */
    val target: StateFlow<String?> = _target.asStateFlow()

    private val _playing = MutableStateFlow<String?>(null)
    /** The video whose preview is showing a picture; null while loading or stopped. */
    val playing: StateFlow<String?> = _playing.asStateFlow()

    private val _muted = MutableStateFlow(!prefs.isEnabled(PreferenceKeys.FEED_PREVIEW_SOUND))
    /** Settings > Preview sound, unless other audio (music, a podcast) was already playing. */
    val muted: StateFlow<Boolean> = _muted.asStateFlow()

    private val _freed = MutableStateFlow(0)
    /** Counts the times the real player stopped, so feeds can pick a card again. */
    val freed: StateFlow<Int> = _freed.asStateFlow()

    /** Off, on Wi-Fi only (the default) or always; never with Data saver on. */
    fun allowed(): Boolean {
        if (prefs.isEnabled(PreferenceKeys.DATA_SAVER)) return false
        return when (prefs.choice(PreferenceChoices.FEED_PREVIEWS)) {
            "off" -> false
            "always" -> true
            else -> (context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)
                ?.isActiveNetworkMetered == false
        }
    }

    /**
     * Plays [videoId]'s preview, replacing any other. [explicit] is a preview the user asked for
     * (holding a card opens its menu with the video playing): it plays on mobile data too, but
     * never with previews off or Data saver on.
     */
    fun request(videoId: String, owner: Any? = null, explicit: Boolean = false) {
        if (mainBusy || !(if (explicit) enabled else allowed())) return
        // The same video already playing for a card moves to the asker's view as it is.
        if (videoId == requested) { if (explicit) this.owner = owner; return }
        stop()
        this.owner = owner
        requested = videoId
        requestedAt = SystemClock.elapsedRealtime()
        job = scope.launch {
            // Two tries: a cold start can lose its first read to a session that is still settling.
            for (attempt in 1..2) {
                try {
                    play(videoId)
                    return@launch
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    // A preview is a nicety: the thumbnail just stays.
                    AppLog.event(AppLog.Category.PLAYER, "feed_preview_failed", mapOf("kind" to failure.javaClass.simpleName,
                        "attempt" to attempt, "ms" to SystemClock.elapsedRealtime() - requestedAt))
                    if (requested != videoId) return@launch
                    if (attempt == 2) { requested = null; return@launch }
                    delay(RETRY_MS)
                }
            }
        }
    }

    private var requestedAt = 0L

    private suspend fun play(videoId: String) {
        // On the main thread, as opening a video does: it registers app-wide listeners. Once per process.
        startRuntime()
        val extraction = extractor.extract(videoId, demand = demandFor(videoId) ?: DEMAND)
        val stream = withContext(Dispatchers.IO) { extraction.stream.await() }
        val metadata = withContext(Dispatchers.IO) { extraction.metadata.await() }
        if (requested != videoId || metadata.isLive) return
        val source = withContext(Dispatchers.IO) { resolver.resolve(stream, metadata, preferredQuality = "360p") }
        if (requested != videoId) return
        AppLog.event(AppLog.Category.PLAYER, "feed_preview_loaded", mapOf("ms" to SystemClock.elapsedRealtime() - requestedAt))
        val p = player ?: create().also { player = it }
        view?.let(p::setVideoTextureView)
        // Music already playing keeps the speakers; this preview stays silent.
        setMuted(!prefs.isEnabled(PreferenceKeys.FEED_PREVIEW_SOUND) || otherAudioPlaying())
        run {
            p.setMediaSource(source.mediaSource)
            p.prepare()
            p.playWhenReady = true
        }
        // A preview is a taste, not the video: after a minute the thumbnail comes back.
        delay(MAX_PLAY_MS)
        if (requested == videoId) {
            _playing.value = null
            p.stop()
            p.clearMediaItems()
        }
    }

    private fun otherAudioPlaying(): Boolean =
        (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.isMusicActive == true && player?.isPlaying != true

    /** Stops [owner]'s preview; one started by another screen since then is left alone. */
    fun stop(owner: Any?) {
        if (this.owner == null || this.owner === owner) stop()
    }

    /** Stops the preview; the player is kept for the next card. */
    fun stop() {
        // A tap on the card stops the preview as the video opens: keep where it got to.
        _playing.value?.let { id -> position(id)?.let { handoff = Handoff(id, it, SystemClock.elapsedRealtime()) } }
        job?.cancel()
        job = null
        owner = null
        videoSize = VideoSize.UNKNOWN
        requested = null
        _playing.value = null
        player?.stop()
        player?.clearMediaItems()
    }

    /** [owner]'s screen left the foreground: give the decoder back, unless another screen now plays. */
    fun release(owner: Any?) {
        if (this.owner != null && this.owner !== owner) return
        stop()
        player?.release()
        player = null
    }

    /** The card's sound button: flips Settings > Preview sound, so the next preview keeps the choice. */
    fun toggleSound() {
        val sound = _muted.value
        setMuted(!sound)
        if (prefs.isEnabled(PreferenceKeys.FEED_PREVIEW_SOUND) != sound) prefs.setEnabled(PreferenceKeys.FEED_PREVIEW_SOUND, sound)
    }

    private fun setMuted(muted: Boolean) {
        _muted.value = muted
        player?.let { p ->
            p.volume = if (muted) 0f else 1f
            // Sound takes audio focus like any player; a silent preview never does.
            p.setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, !muted)
        }
    }

    /** Where the preview draws; the card showing it passes its own view. */
    private var view: TextureView? = null

    /** The card's view usually arrives before the player exists; the player picks it up when made. */
    fun attach(view: TextureView) {
        this.view = view
        view.addOnLayoutChangeListener(reshape)
        player?.setVideoTextureView(view)
        shape()
    }

    fun detach(view: TextureView) {
        view.removeOnLayoutChangeListener(reshape)
        if (this.view === view) this.view = null
        player?.clearVideoTextureView(view)
    }

    private val reshape = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> shape() }

    /** A TextureView stretches the picture to its own shape; this keeps the video's, centred in the card. */
    private fun shape() {
        val target = view ?: return
        val scale = fitScale(target.width, target.height, videoSize.width, videoSize.height, videoSize.pixelWidthHeightRatio)
        target.setTransform(Matrix().apply { setScale(scale.first, scale.second, target.width / 2f, target.height / 2f) })
    }

    private class Handoff(val videoId: String, val positionMs: Long, val at: Long)
    private var handoff: Handoff? = null

    /**
     * Where the full video should start when it opens from its card's preview, in ms:
     * the preview's spot while it still plays, or where it stopped a moment ago. Read once.
     */
    fun takeStart(videoId: String): Long? {
        position(videoId)?.let { handoff = null; return it }
        val last = handoff ?: return null
        handoff = null
        return last.positionMs.takeIf { last.videoId == videoId && SystemClock.elapsedRealtime() - last.at < HANDOFF_MS }
    }

    /** Where a tap on the playing card should start the full video, in ms. */
    fun position(videoId: String): Long? =
        player?.takeIf { _playing.value == videoId }?.currentPosition?.takeIf { it > 1_000 }

    private fun create(): ExoPlayer {
        val selector = DefaultTrackSelector(context).apply {
            parameters = buildUponParameters().setMaxVideoSize(640, 360).setForceLowestBitrate(true)
                .setPreferredTextLanguage(null).setIgnoredTextSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        }
        return ExoPlayer.Builder(context).setTrackSelector(selector)
            .setLoadControl(com.hhst.youtubelite.player.engine.defaultLoadControl())
            .setHandleAudioBecomingNoisy(true)
            .build().apply {
                // Sound only when asked for, and never taking audio focus from music.
                setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, false)
                repeatMode = Player.REPEAT_MODE_OFF
                addListener(object : Player.Listener {
                    override fun onRenderedFirstFrame() {
                        _playing.value = requested
                        AppLog.event(AppLog.Category.PLAYER, "feed_preview_shown", mapOf("ms" to SystemClock.elapsedRealtime() - requestedAt))
                    }
                    override fun onVideoSizeChanged(size: VideoSize) { this@FeedPreview.videoSize = size; shape() }
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_ENDED) _playing.value = null
                    }
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        _playing.value = null
                    }
                })
            }
    }

    companion object {
        /** [takeStart] from the app's one preview player; null where there is none (tests, fixtures). */
        fun startFor(videoId: String): Long? = runCatching {
            org.koin.java.KoinJavaComponent.getOrNull<FeedPreview>(FeedPreview::class.java)?.takeStart(videoId)
        }.getOrNull()

        private val DEMAND = PlaybackDemand(360, null, false, setOf("avc", "vp9", "vp09"))
        private const val MAX_PLAY_MS = 60_000L
        /** A tap opens the video well within this of the preview stopping. */
        private const val HANDOFF_MS = 10_000L
        private const val RETRY_MS = 1_500L

        /**
         * How much of a [viewWidth] x [viewHeight] view the video covers on each axis so it keeps
         * its shape (letterboxed, never stretched). Unknown sizes leave the view filled.
         */
        fun fitScale(viewWidth: Int, viewHeight: Int, videoWidth: Int, videoHeight: Int, pixelRatio: Float = 1f): Pair<Float, Float> {
            if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return 1f to 1f
            val video = videoWidth * (if (pixelRatio > 0f) pixelRatio else 1f) / videoHeight
            val view = viewWidth.toFloat() / viewHeight
            return if (video < view) (video / view) to 1f else 1f to (view / video)
        }
    }
}
