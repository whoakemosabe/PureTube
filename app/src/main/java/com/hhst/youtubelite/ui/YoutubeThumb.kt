package com.hhst.youtubelite.ui

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.os.Bundle
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import com.hhst.youtubelite.core.YoutubeThumbnail
import com.hhst.youtubelite.core.artworkDecodeDimension
import com.hhst.youtubelite.core.artworkSources
import com.hhst.youtubelite.ui.design.LocalMotionScale
import com.hhst.youtubelite.ui.design.motionDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter

/**
 * Counts screens coming back to the front. Pictures whose download failed try again then.
 * One counter for the app, so a picture needs no lifecycle observer of its own.
 */
object ThumbRetry : Application.ActivityLifecycleCallbacks {
    private val resumes = mutableIntStateOf(0)
    internal val resumeCount: Int get() = resumes.intValue
    override fun onActivityResumed(activity: Activity) { resumes.intValue++ }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

/**
 * A picture from YouTube's image hosts. A feed composes one or two of these for every card
 * that scrolls into view, so it stays light: the slot is sized in the layout pass (no
 * subcomposition), app-wide signals are shared state (no collector or observer each), and a
 * picture already in memory is drawn in the first frame with no fade.
 */
@Composable
fun YoutubeThumb(
    url: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    placeholderColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    fallbackUrl: String? = null,
    /** The decode size in pixels when the caller knows it (TV grids). */
    decodePx: Int? = null,
    placeholder: @Composable BoxScope.() -> Unit = {},
) {
    // The decode size for this slot, 0 until it is measured. Size-aware decode: small
    // slots (avatars) don't decode cover-sized bitmaps. Unbounded constraints (wrap-content)
    // fall back to the full decode size.
    val slot = remember { DecodeSlot() }
    if (decodePx != null) slot.dimension = decodeDimension(decodePx)
    val measured = if (decodePx != null) Modifier else SlotElement(slot)
    Box(modifier.background(placeholderColor).then(measured), contentAlignment = Alignment.Center) {
        ThumbContent(url, slot, fallbackUrl, contentDescription, contentScale, placeholder)
    }
}

/**
 * A picture's decode size, set by the layout pass and read by its loader. Not snapshot state:
 * learning the size must start the load without recomposing the picture.
 */
private class DecodeSlot {
    private val measured = MutableStateFlow(0)
    var dimension: Int
        get() = measured.value
        set(value) { measured.value = value }
    /** Each known size, newest last. */
    val known get() = measured.filter { it > 0 }
}

private data class SlotElement(val slot: DecodeSlot) : ModifierNodeElement<SlotNode>() {
    override fun create() = SlotNode(slot)
    override fun update(node: SlotNode) { node.slot = slot }
    override fun InspectorInfo.inspectableProperties() { name = "thumbSlot" }
}

/** Notes the slot's size as it is measured. A size asked about but not laid out (intrinsics) is not a slot. */
private class SlotNode(var slot: DecodeSlot) : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        slot.dimension = decodeDimension(slotPixels(constraints))
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = measurable.minIntrinsicWidth(height)
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = measurable.maxIntrinsicWidth(height)
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = measurable.minIntrinsicHeight(width)
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = measurable.maxIntrinsicHeight(width)
}

internal fun slotPixels(constraints: Constraints): Int {
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
    val height = if (constraints.hasBoundedHeight) constraints.maxHeight else Int.MAX_VALUE
    return maxOf(width, height).coerceAtLeast(1)
}

private fun decodeDimension(slotPx: Int): Int = artworkDecodeDimension(slotPx.coerceAtLeast(128))

private fun thumbSources(url: String?, fallbackUrl: String?, maxDim: Int): List<String> =
    (artworkSources(url, maxDim) + artworkSources(fallbackUrl, maxDim)).distinct()

private fun acceptable(source: String, url: String?, fallbackUrl: String?, image: Bitmap): Boolean =
    source == url || source == fallbackUrl || maxOf(image.width, image.height) > 120

/** Loads a picture into memory for a slot of [slotPx] pixels, so a [YoutubeThumb] about to show it draws it at once. */
internal suspend fun warmThumb(url: String?, fallbackUrl: String?, slotPx: Int) {
    val maxDim = decodeDimension(slotPx)
    for (source in thumbSources(url, fallbackUrl, maxDim)) {
        val image = YoutubeThumbnail.await(source, maxDim)
        if (image != null && acceptable(source, url, fallbackUrl, image)) return
    }
}

@Composable
private fun BoxScope.ThumbContent(
    url: String?,
    slot: DecodeSlot,
    fallbackUrl: String?,
    contentDescription: String?,
    contentScale: ContentScale,
    placeholder: @Composable BoxScope.() -> Unit,
) {
    val cacheVersion = YoutubeThumbnail.versionState.longValue
    val resumeVersion = ThumbRetry.resumeCount
    // A decode-size change or cache clear must not erase an image the view still owns.
    // Only an explicit source change starts a new visual identity.
    var bitmap by remember(url, fallbackUrl) {
        // Before the slot is measured its size is unknown: any decoded size of the picture
        // serves for the first frame, and the exact one follows if it differs.
        val measured = slot.dimension
        val maxDim = if (measured > 0) measured else 1600
        mutableStateOf(thumbSources(url, fallbackUrl, maxDim).firstNotNullOfOrNull { source ->
            ((if (measured > 0) YoutubeThumbnail.cached(source, maxDim) else null) ?: YoutubeThumbnail.cachedForDisplay(source))
                ?.takeIf { acceptable(source, url, fallbackUrl, it) }
        })
    }
    // Only a picture that had to be fetched fades in.
    val fade = remember(url, fallbackUrl) { if (bitmap == null) Animatable(0f) else null }
    LaunchedEffect(url, fallbackUrl, cacheVersion, resumeVersion) {
        slot.known.collectLatest { maxDim ->
            val sources = thumbSources(url, fallbackUrl, maxDim)
            if (sources.isEmpty()) {
                bitmap = null
                return@collectLatest
            }
            repeat(3) { attempt ->
                for (source in sources) {
                    val image = YoutubeThumbnail.await(source, maxDim)
                    if (image != null && acceptable(source, url, fallbackUrl, image)) {
                        bitmap = image
                        return@collectLatest
                    }
                }
                if (attempt == 2) return@collectLatest
                val retryAfter = sources.mapNotNull(YoutubeThumbnail::retryDelayMillis).minOrNull()
                    ?: return@collectLatest
                delay(retryAfter)
            }
        }
    }
    val shown = bitmap
    if (shown == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { placeholder() }
        return
    }
    if (fade != null) {
        val duration = motionDuration(90, LocalMotionScale.current)
        LaunchedEffect(fade) { if (fade.value < 1f) fade.animateTo(1f, tween(duration)) }
    }
    Image(
        bitmap = remember(shown) { shown.asImageBitmap() },
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = if (fade == null) Modifier.fillMaxSize() else Modifier.fillMaxSize().graphicsLayer { alpha = fade.value },
    )
}
