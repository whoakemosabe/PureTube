package com.hhst.youtubelite.ui.design

import androidx.activity.compose.setContent

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.*
import com.hhst.youtubelite.R
import androidx.annotation.StringRes
import kotlin.math.ceil

object DesignTokens {
    // Colors resolve through the shared palette so every screen follows one theme entry.
    val Background: Color @Composable get() = LocalAppColors.current.background
    val Panel: Color @Composable get() = com.hhst.youtubelite.ui.theme.AppStyle.Panel
    val Ink: Color @Composable get() = LocalAppColors.current.ink
    val Secondary: Color @Composable get() = LocalAppColors.current.secondary
    /** Grey inset containers (chips, fields, cards); use [Panel] for an overlay's body. */
    val Surface: Color @Composable get() = LocalAppColors.current.surface
    val Ghost: Color @Composable get() = LocalAppColors.current.ghost
    val Border: Color @Composable get() = LocalAppColors.current.border
    val NavigationDivider: Color @Composable get() = LocalAppColors.current.navigationDivider
    val Scrim: Color @Composable get() = LocalAppColors.current.scrim
    val MenuScrim: Color @Composable get() = LocalAppColors.current.menuScrim
    val StateLayer: Color @Composable get() = LocalAppColors.current.stateLayer
    /** Brand red: LIVE badges, destructive actions and the logo. Highlights use [Accent]. */
    val Red: Color @Composable get() = LocalAppColors.current.red
    /** The chosen accent colour (Settings > Accent colour). */
    val Accent: Color @Composable get() = LocalAppColors.current.accent
    val Link: Color @Composable get() = LocalAppColors.current.link
    val Heading: Color @Composable get() = LocalAppColors.current.heading
    val Font = FontFamily(
        Font(R.font.roboto_regular, FontWeight.Normal), Font(R.font.roboto_medium, FontWeight.Medium),
        Font(R.font.roboto_bold, FontWeight.Bold),
        Font(R.font.roboto_bold, FontWeight.Black),
    )
    /** One corner for every chip, button, field and tile: squared, never a pill. */
    val ControlShape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
    /** Larger slabs: cards, docks, sheets. */
    val SlabShape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    val TopBarHeight = 48.dp
    val BottomBarHeight = 56.dp
    val GridGap = 16.dp
    @Composable
    fun text(size: Int = 14, line: Int = 20, weight: FontWeight = FontWeight.Normal, color: Color = Ink) = TextStyle(
        color = color, fontFamily = Font, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
}

/** The one theme entry: follows the appearance setting and shares the color palette. */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val darkTheme = com.hhst.youtubelite.ui.theme.AppAppearance.dark ?: androidx.compose.foundation.isSystemInDarkTheme()
    val context = LocalContext.current
    // Re-read on every resume: the system animator scale may change while the process lives.
    val motion = remember { mutableStateOf(readMotionScale(context.contentResolver)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        motion.value = readMotionScale(context.contentResolver)
        onPauseOrDispose { }
    }
    val accent = com.hhst.youtubelite.ui.theme.AppAppearance.accent
    val wallpaper = remember(accent, darkTheme, context) { wallpaperAccent(context, darkTheme) }
    CompositionLocalProvider(LocalAppColors provides appPalette(darkTheme, com.hhst.youtubelite.ui.theme.AppAppearance.grey)
        .withAccent(accent, darkTheme, wallpaper),
        LocalMotionScale provides motion.value, LocalHideShorts provides rememberHideShorts(),
        LocalHideWatched provides rememberHideWatched(), LocalWatchMarks provides rememberWatchMarks(),
        LocalWatchProgress provides rememberWatchProgress(),
        LocalFeedLayout provides rememberFeedLayout()) {
        com.hhst.youtubelite.ui.theme.AppTheme(darkTheme = darkTheme) { content() }
    }
}

/** Material You's main colour on Android 12 and later, in the shade for this page darkness. */
internal fun wallpaperAccent(context: android.content.Context, dark: Boolean): Color? {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return null
    return runCatching {
        Color(context.getColor(if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600))
    }.getOrNull()
}

fun androidx.activity.ComponentActivity.setAppContent(content: @Composable () -> Unit) {
    setContent {
        AppTheme {
            Box(Modifier.fillMaxSize().background(DesignTokens.Background)) {
                content()
                StatusBarScrim()
            }
        }
    }
}

/**
 * Puretube keeps a solid black status bar on every screen, light or dark, with white icons.
 * The app draws edge to edge (Android 15+ ignores window.statusBarColor), so the black is a
 * strip drawn over the status bar area. It is zero height wherever the status bar is hidden,
 * such as the fullscreen player.
 */
@Composable
fun StatusBarScrim() {
    Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Color.Black))
}

/** White status bar icons, to sit on [StatusBarScrim]. */
fun android.app.Activity.whiteStatusBarIcons() {
    androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
}

/** Draws the message card shadow without platform elevation. */
fun Modifier.messageCardShadow() = drawWithCache {
    // Convert the Gaussian standard deviation to BlurMaskFilter's radius.
    val sigma = 8.dp.toPx()
    val blur = ((sigma - 0.5f) / 0.57735f).coerceAtLeast(0f)
    val padding = ceil(blur * 2).toInt()
    val bitmap = android.graphics.Bitmap.createBitmap(ceil(size.width).toInt() + 2 * padding,
        ceil(size.height).toInt() + 2 * padding, android.graphics.Bitmap.Config.ARGB_8888)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33000000
        maskFilter = android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL)
    }
    val left = padding.toFloat()
    val top = padding + 4.dp.toPx()
    android.graphics.Canvas(bitmap).drawRoundRect(left, top, left + size.width, top + size.height, 12.dp.toPx(), 12.dp.toPx(), paint)
    val shadow = bitmap.asImageBitmap()
    onDrawBehind { drawImage(shadow, topLeft = androidx.compose.ui.geometry.Offset(-left, -left)) }
}

@Composable
fun AppText(
    text: String, modifier: Modifier = Modifier, size: Int = 14, line: Int = 20,
    weight: FontWeight = FontWeight.Normal, color: Color = DesignTokens.Ink,
    maxLines: Int = Int.MAX_VALUE, align: TextAlign? = null,
    exactLineHeight: TextUnit? = null,
) {
    BasicText(text, modifier, style = DesignTokens.text(size, line, weight, color).copy(textAlign = align ?: TextAlign.Start,
        lineHeight = exactLineHeight ?: line.sp),
        maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

fun Modifier.headerShadow() = drawWithCache {
    val blur = ((1.dp.toPx() - 0.5f) / 0.57735f).coerceAtLeast(0.01f)
    val padding = ceil(blur * 2).toInt()
    val bitmap = android.graphics.Bitmap.createBitmap(ceil(size.width).toInt() + 2 * padding,
        ceil(size.height).toInt() + 2 * padding + 4.dp.roundToPx(), android.graphics.Bitmap.Config.ARGB_8888)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33000000
        maskFilter = android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL)
    }
    val origin = padding.toFloat()
    android.graphics.Canvas(bitmap).drawRect(origin + 2.dp.toPx(), origin + 6.dp.toPx(),
        origin + size.width - 2.dp.toPx(), origin + size.height + 2.dp.toPx(), paint)
    val shadow = bitmap.asImageBitmap()
    onDrawBehind { drawImage(shadow, topLeft = androidx.compose.ui.geometry.Offset(-origin, -origin)) }
}

@Composable
fun ShortsLogo(modifier: Modifier = Modifier) {
    Box(modifier.size(24.dp)) {
        AppIcon(AppIcon.ShortsBody, color = DesignTokens.Red)
        AppIcon(AppIcon.ShortsPlay, color = Color.White)
    }
}

/** Localized content description for plain tap targets; keeps a11y labels out of code strings. */
@Composable
fun Modifier.appDescription(@StringRes id: Int, vararg args: Any): Modifier {
    val description = stringResource(id, *args)
    return semantics { contentDescription = description }
}

@Composable
fun Modifier.appPaneTitle(@StringRes id: Int, vararg args: Any): Modifier {
    val title = stringResource(id, *args)
    return semantics { paneTitle = title }
}

/**
 * Icons drawn once and shared. A feed shows the same few icons on every card (the menu dots,
 * most of all), so each icon, size and colour is parsed and rastered a single time instead of
 * again for every card that scrolls into view.
 */
internal object AppIconRaster {
    private val paths = HashMap<AppIcon, List<android.graphics.Path>>()
    private data class Key(val icon: AppIcon, val width: Int, val height: Int, val argb: Int)
    private val images = object : android.util.LruCache<Key, androidx.compose.ui.graphics.ImageBitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: Key, value: androidx.compose.ui.graphics.ImageBitmap) = value.width * value.height * 4
    }

    private fun paths(icon: AppIcon): List<android.graphics.Path> = synchronized(paths) {
        paths.getOrPut(icon) {
            icon.paths.map { raw ->
                val path = PathParser().parsePathString(raw).toPath().asAndroidPath()
                if (icon.sourceUnit != 24f) {
                    // Map a non-24 source viewport (e.g. viewBox "0 -960 960 960") into 24 units:
                    val matrix = android.graphics.Matrix()
                    matrix.postScale(24f / icon.sourceUnit, 24f / icon.sourceUnit)
                    matrix.postTranslate(0f, -icon.sourceTop * 24f / icon.sourceUnit)
                    path.transform(matrix)
                }
                path
            }
        }
    }

    /** The icon at [width] x [height] pixels in [color]. The image is shared: never draw into it. */
    fun image(icon: AppIcon, width: Float, height: Float, color: Color): androidx.compose.ui.graphics.ImageBitmap {
        val key = Key(icon, ceil(width).toInt().coerceAtLeast(1), ceil(height).toInt().coerceAtLeast(1), color.toArgb())
        images.get(key)?.let { return it }
        // Cache at the displayed pixel size so vector edges retain anti-aliasing on every renderer.
        val bitmap = android.graphics.Bitmap.createBitmap(key.width, key.height, android.graphics.Bitmap.Config.ARGB_8888)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.color = key.argb
            if (icon.strokeWidth > 0f) {
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = icon.strokeWidth
                strokeCap = android.graphics.Paint.Cap.ROUND
                strokeJoin = android.graphics.Paint.Join.ROUND
            }
        }
        val canvas = android.graphics.Canvas(bitmap).apply { scale(width / 24f, height / 24f) }
        paths(icon).forEach { canvas.drawPath(it, paint) }
        return bitmap.asImageBitmap().also { images.put(key, it) }
    }
}

@Composable
fun AppIcon(icon: AppIcon, modifier: Modifier = Modifier, color: Color = DesignTokens.Ink) {
    val mirrored = icon.mirrorsInRtl && LocalLayoutDirection.current == LayoutDirection.Rtl
    Spacer(modifier.size(24.dp).drawWithCache {
        val raster = AppIconRaster.image(icon, size.width, size.height, color)
        onDrawBehind {
            if (mirrored) scale(scaleX = -1f, scaleY = 1f) { drawImage(raster) } else drawImage(raster)
        }
    })
}

@Composable
fun AppIconButton(
    icon: AppIcon, description: String, modifier: Modifier = Modifier,
    diameter: Dp = 48.dp, background: Color = Color.Transparent, color: Color = DesignTokens.Ink,
    enabled: Boolean = true, pending: Boolean = false, onClick: () -> Unit,
) {
    val interactions = rememberAppInteractions()
    val haptic = rememberHapticAction()
    Box(modifier.size(diameter).clip(DesignTokens.ControlShape)
        .then(if (background != Color.Transparent) Modifier.background(background) else Modifier)
        .appStateLayer(interactions, diameter / 2)
        .hoverable(interactions, enabled = enabled)
        .clickable(interactionSource = interactions, indication = null, enabled = enabled, role = Role.Button, onClick = { haptic(); onClick() })
        .semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        if (pending) ActionProgress(color = color)
        else AppIcon(icon, color = if (enabled) color else color.copy(alpha = 0.4f))
    }
}

@Composable
fun PuretubeMark(modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.ic_puretube_mark), contentDescription = stringResource(R.string.a11y_puretube), modifier = modifier)
}

@Composable
fun PuretubeBrand(modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(LocalDensity.current.density, 1f)) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        PuretubeMark(Modifier.size(26.dp))
        Spacer(Modifier.width(6.dp))
        AppText(stringResource(R.string.app_name), size = 22, line = 28, weight = FontWeight.Black, maxLines = 1)
    }
    }
}
