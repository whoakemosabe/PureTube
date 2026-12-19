package com.hhst.youtubelite.ui.design

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Frosted glass over the playing video. The video is drawn by a SurfaceView, which Compose
 * can't blur, so a tiny copy of the frame is taken a few times a second while the controls
 * are up, and a [FrostedPane] draws its own part of that copy, blurred, under a dark tint.
 * With no copy (nothing playing, a protected or HDR surface that refuses the copy) the pane
 * is plain dark glass.
 */
@Stable
class VideoFrost {
    var frame by mutableStateOf<ImageBitmap?>(null)
        private set
    /** Where the copied picture sits in the window, in px. */
    var videoInWindow by mutableStateOf(IntRect.Zero)
        private set

    fun show(frame: ImageBitmap?, videoInWindow: IntRect) {
        this.videoInWindow = videoInWindow
        this.frame = frame
    }
}

val LocalVideoFrost = staticCompositionLocalOf<VideoFrost?> { null }

/** Copies the frame into [frost] while [active]; slower while paused, when it barely changes. */
@Composable
fun VideoFrostSampler(
    frost: VideoFrost,
    active: Boolean,
    playing: () -> Boolean,
    intervalMs: Long = FROST_INTERVAL_MS,
    surface: () -> SurfaceView?,
) {
    LaunchedEffect(frost, active) {
        if (!active) return@LaunchedEffect
        val handler = Handler(Looper.getMainLooper())
        try {
            while (true) {
                val view = surface()
                if (view != null && view.width > 0 && view.height > 0 && view.holder.surface?.isValid == true) {
                    val copy = Bitmap.createBitmap(FROST_WIDTH, FROST_HEIGHT, Bitmap.Config.ARGB_8888)
                    if (copyFrame(view, copy, handler)) {
                        val at = IntArray(2)
                        view.getLocationInWindow(at)
                        frost.show(copy.asImageBitmap(), IntRect(at[0], at[1], at[0] + view.width, at[1] + view.height))
                    }
                }
                delay(if (playing()) intervalMs else FROST_PAUSED_MS)
            }
        } finally {
            // A stale picture must not flash up the next time the controls show.
            frost.show(null, IntRect.Zero)
        }
    }
}

private suspend fun copyFrame(view: SurfaceView, into: Bitmap, handler: Handler): Boolean =
    suspendCancellableCoroutine { done ->
        runCatching {
            PixelCopy.request(view, into, { result -> if (done.isActive) done.resume(result == PixelCopy.SUCCESS) }, handler)
        }.onFailure { if (done.isActive) done.resume(false) }
    }

/** A pane of frosted glass in [shape]: the blurred video behind it, a dark tint, a lit edge. */
@Composable
fun FrostedPane(shape: Shape, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val frost = LocalVideoFrost.current
    val frame = frost?.frame
    var at by remember { mutableStateOf(IntOffset.Zero) }
    Box(
        modifier
            .onGloballyPositioned {
                val p = it.positionInWindow()
                val now = IntOffset(p.x.roundToInt(), p.y.roundToInt())
                if (now != at) at = now
            }
            .clip(shape)
            .background(if (frame == null) FrostPlain else Color.Black),
    ) {
        if (frame != null) {
            Canvas(Modifier.matchParentSize().blur(FROST_BLUR, BlurredEdgeTreatment.Rectangle)) {
                val video = frost.videoInWindow
                drawImage(
                    frame,
                    dstOffset = IntOffset(video.left - at.x, video.top - at.y),
                    dstSize = IntSize(video.width, video.height),
                    filterQuality = FilterQuality.Medium,
                )
            }
            Box(Modifier.matchParentSize().background(FrostTint))
        }
        Box(Modifier.matchParentSize().border(0.5.dp, FrostEdge, shape))
        content()
    }
}

private const val FROST_WIDTH = 96
private const val FROST_HEIGHT = 54
private const val FROST_INTERVAL_MS = 200L
private const val FROST_PAUSED_MS = 1_000L
private val FROST_BLUR = 18.dp
/** Dark enough that white icons read over a bright, blurred sky. */
private val FrostTint = Color(0x8C0C0E10)
private val FrostPlain = Color(0xD9141618)
private val FrostEdge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.08f)))
