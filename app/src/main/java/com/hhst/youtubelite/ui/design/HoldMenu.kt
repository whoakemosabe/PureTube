package com.hhst.youtubelite.ui.design

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.hhst.youtubelite.R
import com.hhst.youtubelite.core.HapticsController
import com.hhst.youtubelite.preview.FeedPreview
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.context.GlobalContext

/** The video a hold menu is about: its picture leads the menu and plays as a preview. */
data class HoldPreview(
    val videoId: String,
    val title: String,
    val meta: String? = null,
    /** The card's own picture; YouTube's standard one for [videoId] when blank. */
    val artwork: String? = null,
) {
    val picture: String get() = artwork?.takeIf(String::isNotBlank) ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
}

/**
 * A blurred copy of the screen behind a hold menu. Compose can't blur what sits under an overlay,
 * so the window is copied once, small, as the menu opens, softened and drawn stretched: the
 * stretch does most of the blur and costs nothing per frame. Same on phone, tablet and TV.
 */
class Backdrop(val image: ImageBitmap, val windowWidth: Int, val windowHeight: Int)

/** Copies [context]'s window at 1/[BACKDROP_SCALE] size; null where PixelCopy can't (before Android 8, no window). */
internal suspend fun captureBackdrop(context: Context): Backdrop? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
    val window = context.findActivity()?.window ?: return null
    val decor = window.peekDecorView() ?: return null
    val width = decor.width
    val height = decor.height
    if (width <= 0 || height <= 0) return null
    val copy = Bitmap.createBitmap((width / BACKDROP_SCALE).coerceAtLeast(1), (height / BACKDROP_SCALE).coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val done = withTimeoutOrNull(BACKDROP_WAIT_MS) {
        suspendCancellableCoroutine { result ->
            runCatching {
                PixelCopy.request(window, copy, { code -> if (result.isActive) result.resume(code == PixelCopy.SUCCESS) }, Handler(Looper.getMainLooper()))
            }.onFailure { if (result.isActive) result.resume(false) }
        }
    } ?: false
    if (!done) return null
    softenFrame(copy, radius = 2, passes = 2)
    return Backdrop(copy.asImageBitmap(), width, height)
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val BACKDROP_SCALE = 12
private const val BACKDROP_WAIT_MS = 160L

/**
 * The blurred screen, placed where the window really is (an overlay may not start at the
 * window's corner), under a dark wash so the menu reads. Without a copy, a heavier wash.
 */
@Composable
fun BlurredBackdrop(backdrop: Backdrop?, modifier: Modifier = Modifier) {
    var origin by remember { mutableStateOf(IntOffset.Zero) }
    val density = LocalDensity.current
    Box(modifier.fillMaxSize().onGloballyPositioned {
        val at = it.positionInWindow()
        origin = IntOffset(at.x.roundToInt(), at.y.roundToInt())
    }) {
        if (backdrop != null) {
            Image(
                backdrop.image, contentDescription = null,
                modifier = Modifier
                    .offset { IntOffset(-origin.x, -origin.y) }
                    .size(with(density) { backdrop.windowWidth.toDp() }, with(density) { backdrop.windowHeight.toDp() })
                    // A real blur on top where the system has one (Android 12+); the stretch alone elsewhere.
                    .blur(18.dp, BlurredEdgeTreatment.Rectangle),
                contentScale = ContentScale.FillBounds,
                filterQuality = FilterQuality.Low,
            )
        }
        Box(Modifier.fillMaxSize().background(if (backdrop != null) HoldWash else HoldWashPlain))
    }
}

private val HoldWash = Color(0x8C000000)
private val HoldWashPlain = Color(0xE0000000)

/**
 * The menu a long press opens on a video, the same on every screen: the screen behind blurs,
 * the video's picture pops up big and starts playing (muted, as feed previews do), and its
 * actions sit under it as a grid of squared tiles. Sideways it is picture left, grid right.
 */
@Composable
fun HoldMenu(
    preview: HoldPreview,
    items: List<MenuSheetItem>,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    tag: String = "video-menu",
    paneTitle: String = stringResource(R.string.ui_video_actions),
    header: (@Composable () -> Unit)? = null,
    dismissEnabled: Boolean = true,
    actionsEnabled: Boolean = true,
    /** A ready-made blur, for screenshots, where the window can't be copied. */
    presetBackdrop: Backdrop? = null,
) {
    val context = LocalContext.current
    val inspection = LocalInspectionMode.current
    val scope = rememberCoroutineScope()
    val motion = LocalMotionScale.current
    val haptic = rememberHapticAction(HapticsController.Event.SELECTION)
    val closeMenuLabel = stringResource(R.string.a11y_close_menu)
    val progress = remember { Animatable(if (inspection) 1f else 0f) }
    var backdrop by remember { mutableStateOf(presetBackdrop) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // The copy is taken while the menu is still invisible, so the menu never blurs itself.
        if (!inspection) backdrop = captureBackdrop(context)
        if (motion > 0f) progress.animateTo(1f, tween(motionDuration(HoldMotion.enterMs, motion), easing = FastOutSlowInEasing))
        else progress.snapTo(1f)
    }
    fun finish() {
        if (closing || !dismissEnabled) return
        closing = true
        scope.launch {
            if (motion > 0f) progress.animateTo(0f, tween(motionDuration(HoldMotion.exitMs, motion), easing = FastOutLinearInEasing))
            else progress.snapTo(0f)
            onDismiss()
        }
    }
    BackHandler { finish() }
    BoxWithConstraints(
        modifier.fillMaxSize().testTag(tag).semantics {
            this.paneTitle = paneTitle
            customActions = listOf(CustomAccessibilityAction(closeMenuLabel) { if (dismissEnabled) { finish(); true } else false })
        },
    ) {
        BlurredBackdrop(backdrop, Modifier.graphicsLayer { alpha = progress.value }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = dismissEnabled) { finish() }
            .testTag("hold-menu-scrim"))
        val boxHeight = maxHeight
        val sideways = maxWidth > maxHeight && maxHeight < 560.dp
        val wide = maxWidth >= 600.dp
        val columns = if (sideways || wide) 4 else 3
        val pop = Modifier.graphicsLayer {
            alpha = progress.value
            val s = 0.92f + 0.08f * progress.value
            scaleX = s
            scaleY = s
        }
        val picture: @Composable (Modifier) -> Unit = { m -> HoldPicture(preview, m) }
        val grid: @Composable (Modifier) -> Unit = { m ->
            Column(m.verticalScroll(rememberScrollState()).testTag("menu-actions")) {
                header?.invoke()
                HoldGrid(items, columns, enabled = !closing && actionsEnabled) { index -> haptic(); onSelect(index) }
            }
        }
        if (sideways) {
            Row(pop.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(Modifier.weight(1f)) { picture(Modifier.fillMaxWidth()) }
                grid(Modifier.weight(1f).heightIn(max = boxHeight - 32.dp))
            }
        } else {
            Column(pop.align(Alignment.Center).widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.Center) {
                picture(Modifier.fillMaxWidth())
                Spacer(Modifier.height(14.dp))
                grid(Modifier.fillMaxWidth().heightIn(max = boxHeight * 0.5f))
            }
        }
    }
}

object HoldMotion {
    const val enterMs = 180
    const val exitMs = 110
}

/** The big picture, its live preview on top once a frame arrives, then the title and its line. */
@Composable
private fun HoldPicture(preview: HoldPreview, modifier: Modifier) {
    Column(modifier) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(DesignTokens.SlabShape).background(DesignTokens.Surface)
            .border(1.dp, HoldEdge, DesignTokens.SlabShape).testTag("hold-menu-picture")) {
            Artwork(preview.picture, Modifier.fillMaxSize())
            HoldLivePreview(preview.videoId)
        }
        Spacer(Modifier.height(12.dp))
        AppText(preview.title, size = 17, line = 22, weight = FontWeight.SemiBold, color = Color.White, maxLines = 2)
        preview.meta?.takeIf(String::isNotBlank)?.let {
            AppText(it, size = 13, line = 18, color = Color.White.copy(alpha = 0.72f), maxLines = 1, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** Plays the video in the picture with the app's one preview player; leaves the picture alone if it can't. */
@Composable
fun androidx.compose.foundation.layout.BoxScope.HoldLivePreview(videoId: String) {
    if (LocalInspectionMode.current) return
    val player = remember { GlobalContext.getOrNull()?.getOrNull<FeedPreview>() } ?: return
    val owner = remember { Any() }
    DisposableEffect(videoId) {
        player.request(videoId, owner, explicit = true)
        onDispose { player.stop(owner) }
    }
    val playing by player.playing.collectAsState()
    AndroidView(
        factory = { c -> TextureView(c).also(player::attach) },
        onRelease = player::detach,
        // A hair above invisible until the first frame: a never-drawn TextureView never gets its surface.
        modifier = Modifier.matchParentSize().graphicsLayer { alpha = if (playing == videoId) 1f else 0.01f },
    )
}

/** The actions as squared tiles, icon over label, [columns] to a row. */
@Composable
internal fun HoldGrid(items: List<MenuSheetItem>, columns: Int, enabled: Boolean, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(HoldGap)) {
        items.indices.chunked(columns).forEach { row ->
            // Every tile of a row as tall as its tallest label.
            Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(HoldGap)) {
                row.forEach { index ->
                    val item = items[index]
                    Column(
                        Modifier.weight(1f).fillMaxHeight().heightIn(min = 76.dp).clip(DesignTokens.ControlShape).background(HoldTile)
                            .border(1.dp, HoldEdge, DesignTokens.ControlShape)
                            .then(if (item.tag != null) Modifier.testTag(item.tag) else Modifier)
                            .clickable(enabled = enabled, role = Role.Button) { onSelect(index) }
                            .padding(horizontal = 6.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        when {
                            item.icon != null -> AppIcon(item.icon, Modifier.size(24.dp), color = Color.White)
                            item.iconResource != null -> androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(item.iconResource),
                                contentDescription = null, modifier = Modifier.size(24.dp), tint = Color.White)
                        }
                        Spacer(Modifier.height(8.dp))
                        AppText(item.label, size = 13, line = 16, weight = FontWeight.Medium, color = Color.White, maxLines = 2,
                            align = TextAlign.Center)
                    }
                }
                // The last row keeps the grid's tile width.
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private val HoldGap = 8.dp
/** The dock's slab: dark, a touch see-through over the blur, with a hairline edge. */
private val HoldTile = Color(0xD917191B)
private val HoldEdge = Color(0x1FFFFFFF)
