@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.hhst.youtubelite.preview

import android.content.Context
import android.net.ConnectivityManager
import android.view.TextureView
import androidx.media3.common.C
import androidx.media3.common.Player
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
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var job: Job? = null
    private var requested: String? = null
        set(value) { field = value; _target.value = value }

    private val _target = MutableStateFlow<String?>(null)
    /** The video being loaded or played. Its card holds the picture's view from the start:
     *  the player draws no first frame without somewhere to draw it. */
    val target: StateFlow<String?> = _target.asStateFlow()

    private val _playing = MutableStateFlow<String?>(null)
    /** The video whose preview is showing a picture; null while loading or stopped. */
    val playing: StateFlow<String?> = _playing.asStateFlow()

    private val _muted = MutableStateFlow(true)
    val muted: StateFlow<Boolean> = _muted.asStateFlow()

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

    /** Plays [videoId]'s preview, replacing any other. */
    fun request(videoId: String) {
        if (videoId == requested || !allowed()) return
        stop()
        requested = videoId
        job = scope.launch {
            try {
                val extraction = extractor.extract(videoId, demand = DEMAND)
                val stream = withContext(Dispatchers.IO) { extraction.stream.await() }
                val metadata = withContext(Dispatchers.IO) { extraction.metadata.await() }
                if (requested != videoId || metadata.isLive) return@launch
                val source = withContext(Dispatchers.IO) { resolver.resolve(stream, metadata, preferredQuality = "360p") }
                if (requested != videoId) return@launch
                val p = player ?: create().also { player = it }
                view?.let(p::setVideoTextureView)
                p.volume = if (_muted.value) 0f else 1f
                p.setMediaSource(source.mediaSource)
                p.prepare()
                p.playWhenReady = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // A preview is a nicety: the thumbnail just stays.
                AppLog.event(AppLog.Category.PLAYER, "feed_preview_failed", mapOf("kind" to failure.javaClass.simpleName))
                if (requested == videoId) requested = null
            }
        }
    }

    /** Stops the preview; the player is kept for the next card. */
    fun stop() {
        job?.cancel()
        job = null
        requested = null
        _playing.value = null
        player?.stop()
        player?.clearMediaItems()
    }

    /** Leaving the app: give the decoder back. */
    fun release() {
        stop()
        player?.release()
        player = null
    }

    fun toggleSound() {
        _muted.value = !_muted.value
        player?.volume = if (_muted.value) 0f else 1f
    }

    /** Where the preview draws; the card showing it passes its own view. */
    private var view: TextureView? = null

    /** The card's view usually arrives before the player exists; the player picks it up when made. */
    fun attach(view: TextureView) {
        this.view = view
        player?.setVideoTextureView(view)
    }

    fun detach(view: TextureView) {
        if (this.view === view) this.view = null
        player?.clearVideoTextureView(view)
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
                    override fun onRenderedFirstFrame() { _playing.value = requested }
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_ENDED) _playing.value = null
                    }
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        _playing.value = null
                    }
                })
            }
    }

    private companion object {
        val DEMAND = PlaybackDemand(360, null, false, setOf("avc", "vp9", "vp09"))
    }
}
