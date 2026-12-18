package com.hhst.youtubelite.preview

import android.os.SystemClock
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import com.hhst.youtubelite.ui.design.sharedState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.hhst.youtubelite.ui.design.AppIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.koin.java.KoinJavaComponent.get

/**
 * Which card in a feed plays: once scrolling has rested for a moment, the fully visible
 * thumbnail nearest the upper middle of the screen, as in the YouTube app.
 */
class PreviewSlots internal constructor(val preview: FeedPreview, private val scope: CoroutineScope, private val viewportHeight: () -> Int) {
    private val bounds = LinkedHashMap<String, Rect>()
    private var settle: Job? = null
    /** TV: the focused tile plays instead of the most visible one. */
    var focusDriven = false

    fun report(videoId: String, rect: Rect) {
        // Switched off: no bookkeeping while the feed scrolls.
        if (focusDriven || !preview.enabled) return
        val before = bounds.put(videoId, rect)
        if (before != rect) restart()
    }

    fun remove(videoId: String) {
        bounds.remove(videoId)
        // Only the card that plays stops it: on a TV, rows drop tiles that scroll off while
        // the focused one keeps playing.
        if (preview.target.value == videoId) preview.stop()
        else if (!focusDriven && preview.enabled) restart()
    }

    /** A TV tile took focus: play it after a short pause, like the Google TV home screen. */
    fun focus(videoId: String?) {
        focused = videoId
        settle?.cancel()
        if (videoId == null) { preview.stop(); return }
        settle = scope.launch {
            delay(FOCUS_MS)
            preview.request(videoId, this@PreviewSlots)
        }
    }

    private var focused: String? = null

    /** A TV tile lost focus: its preview stops, even one still loading. */
    fun blur(videoId: String?) {
        if (videoId != null && focused == videoId) focus(null)
    }

    private var movedAt = 0L

    private fun restart() {
        movedAt = SystemClock.uptimeMillis()
        // Moving: whatever plays now scrolls away or under the finger, so it stops.
        if (preview.playing.value != null && bounds[preview.playing.value]?.let(::fits) != true) preview.stop()
        // One waiter for the whole scroll: each move only pushes its deadline back.
        if (settle?.isActive == true) return
        settle = scope.launch {
            while (true) {
                val wait = movedAt + REST_MS - SystemClock.uptimeMillis()
                if (wait <= 0) break
                delay(wait)
            }
            pick()?.let { preview.request(it, this@PreviewSlots) } ?: preview.stop(this@PreviewSlots)
        }
    }

    /** Back on this screen: the card already resting in place plays without a scroll. */
    fun resume() {
        if (focusDriven) focused?.let(::focus) else if (preview.enabled && bounds.isNotEmpty()) restart()
    }

    private fun fits(rect: Rect): Boolean {
        val height = viewportHeight().toFloat()
        return rect.height > 0f && rect.top >= height * 0.08f && rect.bottom <= height * 0.95f
    }

    private fun pick(): String? {
        val target = viewportHeight() * 0.4f
        return bounds.entries.filter { fits(it.value) }
            .minByOrNull { kotlin.math.abs(it.value.center.y - target) }?.key
    }

    fun pause() {
        settle?.cancel()
        preview.stop(this)
    }

    fun release() = preview.release(this)

    private companion object {
        const val REST_MS = 700L
        const val FOCUS_MS = 1_200L
    }
}

val LocalPreviewSlots = compositionLocalOf<PreviewSlots?> { null }

/** Wrap a feed (Home, Subscriptions, search results) so its cards can play previews. */
@Composable
fun FeedPreviewHost(focusDriven: Boolean = false, content: @Composable () -> Unit) {
    val preview = remember { get<FeedPreview>(FeedPreview::class.java) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val slots = remember { PreviewSlots(preview, scope) { view.rootView.height } }
    slots.focusDriven = focusDriven
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> slots.resume()
                Lifecycle.Event.ON_PAUSE -> slots.pause()
                Lifecycle.Event.ON_STOP -> slots.release()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            slots.pause()
        }
    }
    // The real player stopped (mini player closed, video ended): the resting card plays again.
    androidx.compose.runtime.LaunchedEffect(preview) {
        preview.freed.drop(1).collect {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) slots.resume()
        }
    }
    CompositionLocalProvider(LocalPreviewSlots provides slots, content = content)
}

/** The preview over a card's thumbnail, once it has a picture, with its sound button. */
@Composable
fun BoxScope.PreviewLayer(videoId: String?, slots: PreviewSlots?, showSound: Boolean = true) {
    if (slots == null || videoId == null) return
    // Shared state: every card watches these, and a collector each made scrolling start two coroutines per card.
    val target by slots.preview.target.sharedState()
    val playing by slots.preview.playing.sharedState()
    DisposableEffect(videoId) { onDispose { slots.remove(videoId) } }
    if (target != videoId) return
    val muted by slots.preview.muted.collectAsState()
    // The view is there while the preview loads so the player has a surface to draw its first
    // frame on. It stays a hair above invisible: a fully transparent layer may never be drawn,
    // and a TextureView that is never drawn never gets its surface.
    AndroidView(
        factory = { context -> TextureView(context).also(slots.preview::attach) },
        onRelease = slots.preview::detach,
        modifier = Modifier.matchParentSize().graphicsLayer { alpha = if (playing == videoId) 1f else 0.01f },
    )
    if (showSound && playing == videoId) {
        Box(
            Modifier.align(Alignment.TopEnd).padding(8.dp).size(32.dp)
                .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                .clickable(onClick = slots.preview::toggleSound),
            contentAlignment = Alignment.Center,
        ) {
            com.hhst.youtubelite.ui.design.AppIcon(if (muted) AppIcon.VolumeOff else AppIcon.VolumeOn, Modifier.size(18.dp), color = Color.White)
        }
    }
}

/** [FeedPreviewHost] when [enabled]; screenshot fixtures leave it out. */
@Composable
fun MaybeFeedPreviews(enabled: Boolean, content: @Composable () -> Unit) {
    if (enabled) FeedPreviewHost(content = content) else content()
}
