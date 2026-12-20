package com.hhst.youtubelite.tv

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.ui.design.Artwork
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.darkColorScheme

/** Puretube on a TV: black, white type, red only for progress and the brand. */
internal object TvColors {
    val Background = Color(0xFF0F0F0F)
    val Red = Color(0xFFFF0033)
    val Text = Color(0xFFF1F1F1)
    val Muted = Color(0xFFAAAAAA)
    /** The frost: a light tint over the video. Real blur is too heavy for low-end TV chips. */
    val Frost = Color(0x29FFFFFF)
    val FrostEdge = Color(0x8CFFFFFF)
    val FrostSelected = Color(0x59FFFFFF)
    /** "3 replies": YouTube's link blue, readable on dark glass. */
    val FocusedLink = Color(0xFF3EA6FF)
    val Focused = Color(0xFFF1F1F1)
    val OnFocused = Color(0xFF0F0F0F)
    val Sponsor = Color(0xFFF2C94C)
}

/**
 * The sharp look the TV shares with the phone and the player's dock: squared slabs with a
 * hairline edge instead of bubbles of glass, bare icons, white focus, and one accent colour
 * for whatever is picked.
 */
internal object TvSharp {
    /** Thumbnails. */
    val Tile = RoundedCornerShape(8.dp)
    /** The white focus ring, 3 dp outside a [Tile]. */
    val TileRing = RoundedCornerShape(11.dp)
    /** Buttons, keys, rows, search bars. */
    val Control = RoundedCornerShape(8.dp)
    /** Panels and cards. */
    val Slab = RoundedCornerShape(12.dp)
    /** A slab on the black page: lists, cards, the open sidebar. */
    val SlabFill = Color(0xFF17191B)
    /** The same slab over a picture (Home's search bar over the big thumbnail). */
    val SlabOverPicture = Color(0xD917191B)
    /** The 1 dp edge of every slab and control. */
    val Edge = Color(0x1FFFFFFF)
    /** A control at rest. */
    val Fill = Color(0x1AFFFFFF)
    /** The picked control of a row (a chip, the open group), unfocused. */
    val Picked = Color(0x2EFFFFFF)
    val EdgeStroke = BorderStroke(1.dp, Edge)
}

/**
 * The picked item's mark: a short bar of the accent on its leading edge, the way the phone's
 * rail marks its tab. Drawn over the item, so it stays when focus turns it white.
 */
internal fun Modifier.pickedMark(on: Boolean, color: Color, bottom: Boolean = false): Modifier = if (!on) this else
    drawWithContent {
        drawContent()
        val thick = 3.dp.toPx()
        if (bottom) {
            val long = 18.dp.toPx()
            drawRoundRect(color, androidx.compose.ui.geometry.Offset((size.width - long) / 2f, size.height - thick - 5.dp.toPx()),
                androidx.compose.ui.geometry.Size(long, thick), androidx.compose.ui.geometry.CornerRadius(thick / 2f))
        } else {
            val long = size.height * 0.5f
            drawRoundRect(color, androidx.compose.ui.geometry.Offset(0f, (size.height - long) / 2f),
                androidx.compose.ui.geometry.Size(thick, long), androidx.compose.ui.geometry.CornerRadius(thick / 2f))
        }
    }

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun TvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        typography = CenteredTypography,
        colorScheme = darkColorScheme(
            primary = TvColors.Red,
            background = TvColors.Background,
            surface = TvColors.Background,
            onSurface = TvColors.Text,
            onBackground = TvColors.Text,
        ),
    ) {
        // Tiles read how far you got in each video from here. Lists and rows keep their usual
        // focus position but get there in a quick glide instead of the default spring, which
        // trails behind the D-pad and makes every move feel late.
        val base = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
        val quick = remember(base) { QuickBringIntoView(base) }
        androidx.compose.runtime.CompositionLocalProvider(
            com.hhst.youtubelite.ui.design.LocalWatchProgress provides com.hhst.youtubelite.ui.design.rememberWatchProgress(),
            androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides quick,
            content = content,
        )
    }
}

/** [base]'s scroll positions, reached with a short tween so focus moves feel immediate. */
@Suppress("DEPRECATION")
private class QuickBringIntoView(private val base: androidx.compose.foundation.gestures.BringIntoViewSpec) :
    androidx.compose.foundation.gestures.BringIntoViewSpec {
    override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float> =
        androidx.compose.animation.core.tween(SCROLL_GLIDE_MS, easing = androidx.compose.animation.core.LinearOutSlowInEasing)

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        base.calculateScrollDistance(offset, size, containerSize)
}

private const val SCROLL_GLIDE_MS = 110

/**
 * Menus and side panels: the list jumps to the focused row at once, with no glide, and keeps
 * [MENU_LOOK_AHEAD] of the next row in view so a held D-pad never waits on the scroll.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun TvMenuScroll(content: @Composable () -> Unit) {
    val lead = with(androidx.compose.ui.platform.LocalDensity.current) { MENU_LOOK_AHEAD.toPx() }
    val instant = remember(lead) { InstantBringIntoView(lead) }
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides instant,
        content = content,
    )
}

/** Scrolls so the focused item sits at least [lead] px from either edge, without animating. */
@Suppress("DEPRECATION")
internal class InstantBringIntoView(private val lead: Float) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float> =
        androidx.compose.animation.core.snap()

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val margin = lead.coerceAtMost(((containerSize - size) / 2f).coerceAtLeast(0f))
        return when {
            offset < margin -> offset - margin
            offset + size > containerSize - margin -> offset + size - (containerSize - margin)
            else -> 0f
        }
    }
}

private val MENU_LOOK_AHEAD = 56.dp

/**
 * Text sits in the middle of its line: the extra line height is split evenly above and below
 * and the font's own padding is left out, so labels centre in rows, pills and buttons.
 */
private val CenteredLine = androidx.compose.ui.text.TextStyle(
    platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
        androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
        androidx.compose.ui.text.style.LineHeightStyle.Trim.None,
    ),
)

private val CenteredTypography = androidx.tv.material3.Typography().let { t ->
    androidx.tv.material3.Typography(
        displayLarge = t.displayLarge.merge(CenteredLine), displayMedium = t.displayMedium.merge(CenteredLine),
        displaySmall = t.displaySmall.merge(CenteredLine), headlineLarge = t.headlineLarge.merge(CenteredLine),
        headlineMedium = t.headlineMedium.merge(CenteredLine), headlineSmall = t.headlineSmall.merge(CenteredLine),
        titleLarge = t.titleLarge.merge(CenteredLine), titleMedium = t.titleMedium.merge(CenteredLine),
        titleSmall = t.titleSmall.merge(CenteredLine), bodyLarge = t.bodyLarge.merge(CenteredLine),
        bodyMedium = t.bodyMedium.merge(CenteredLine), bodySmall = t.bodySmall.merge(CenteredLine),
        labelLarge = t.labelLarge.merge(CenteredLine), labelMedium = t.labelMedium.merge(CenteredLine),
        labelSmall = t.labelSmall.merge(CenteredLine),
    )
}

/** Light catching the top edge of the glass, fading out by the middle. */
private val litEdge = Brush.verticalGradient(0f to TvColors.FrostEdge, 0.5f to Color.Transparent)

/**
 * The round control button: clear, slightly frosted glass with a lit top edge and a solid
 * icon inside. Focus fills it white with a dark icon, the way the YouTube TV player does.
 */
@Composable
internal fun FrostButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    /** False inside a [FrostGroup], which already supplies the glass. */
    glass: Boolean = true,
    /** On (captions showing): the icon is tinted red, as the other buttons show an on state. */
    active: Boolean = false,
    /** Its name pops up over it while focused. */
    focusLabel: Boolean = false,
    /** Always white with a dark icon (the player's Play), not only while focused. */
    filled: Boolean = false,
    /** Set on the player's Play: the bars and the triangle morph into each other, as on the phone. */
    showPause: Boolean? = null,
) {
    var real by remember { mutableStateOf(false) }
    val focused = real || LocalShownFocus.current == contentDescription
    FrostShell(onClick, modifier.onFocusChanged { real = it.isFocused }, size, glass,
        label = contentDescription.takeIf { focused && focusLabel }, filled = filled, forced = focused && !real) {
        val tint = if (active && !focused) TvColors.Red else if (focused && !real && !filled) TvColors.OnFocused else LocalContentColor.current
        if (showPause != null) com.hhst.youtubelite.ui.design.PlayPauseGlyph(showPause, tint,
            Modifier.fillMaxSize().padding(size * 0.25f), contentDescription)
        else Icon(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize().padding(size * 0.25f),
            tint = tint,
        )
    }
}

/** The same round button showing a word instead of an icon (the playing quality, "4K"). */
@Composable
internal fun FrostTextButton(
    text: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
) {
    var real by remember { mutableStateOf(false) }
    val focused = real || LocalShownFocus.current == contentDescription
    FrostShell(onClick, modifier.onFocusChanged { real = it.isFocused }.semantics { this.contentDescription = contentDescription },
        size, glass = true, label = contentDescription.takeIf { focused }, forced = focused && !real) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = if (focused && !real) TvColors.OnFocused else LocalContentColor.current, maxLines = 1)
        }
    }
}

/** The same button with one of the app's own icons; [active] (liked, subscribed, on) tints it red. */
@Composable
internal fun FrostButton(
    icon: AppIcon,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    glass: Boolean = true,
    active: Boolean = false,
    /** False where the name is already written under the button. */
    focusLabel: Boolean = true,
    /** Set on Like and Dislike: the thumb pops with a ring of sparks when it turns on. */
    pop: Boolean? = null,
) {
    var real by remember { mutableStateOf(false) }
    val focused = real || LocalShownFocus.current == contentDescription
    FrostShell(onClick, modifier.onFocusChanged { real = it.isFocused }.semantics { this.contentDescription = contentDescription },
        size, glass, label = contentDescription.takeIf { focused && focusLabel }, forced = focused && !real) {
        val tint = if (active && !focused) TvColors.Red else if (focused && !real) TvColors.OnFocused else LocalContentColor.current
        if (pop != null) com.hhst.youtubelite.ui.design.PopIcon(icon, pop, tint,
            Modifier.fillMaxSize().padding(size * 0.25f), accent = com.hhst.youtubelite.ui.design.DesignTokens.Accent,
            tilt = if (icon == AppIcon.Dislike || icon == AppIcon.DislikeFilled) 14f else -14f)
        else AppIcon(
            icon,
            Modifier.fillMaxSize().padding(size * 0.25f),
            color = tint,
        )
    }
}

/** True inside the player's dock, which is the glass: its buttons are bare icons on rounded tiles. */
internal val LocalInDock = androidx.compose.runtime.staticCompositionLocalOf { false }
/** For still pictures only: the button drawn as focused, by its name. Null in the app. */
internal val LocalShownFocus = androidx.compose.runtime.staticCompositionLocalOf<String?> { null }

internal val DockTileShape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)

@Composable
private fun FrostShell(onClick: () -> Unit, modifier: Modifier, size: Dp, glass: Boolean, label: String? = null,
    filled: Boolean = false, forced: Boolean = false, round: Boolean = false, content: @Composable () -> Unit) {
    val dock = LocalInDock.current
    val accent = com.hhst.youtubelite.ui.design.DesignTokens.Accent
    // A pale accent (white, yellow) takes the dark icon.
    val onAccent = if (accent.luminance() > 0.6f) TvColors.OnFocused else TvColors.Text
    // The dock's Play is only outlined in the accent until it has focus, so it never looks picked when it isn't.
    val lit = filled && dock
    val rest = when {
        forced && lit -> accent
        forced -> TvColors.Focused
        lit -> Color.Transparent
        filled -> TvColors.Focused
        glass && !dock -> TvColors.Frost
        else -> Color.Transparent
    }
    val restContent = when {
        forced && lit -> onAccent
        forced -> TvColors.OnFocused
        lit -> TvColors.Text
        filled -> TvColors.OnFocused
        else -> TvColors.Text
    }
    // The button's own box, before the focus zoom: its middle doesn't move when it grows, so the name is centred on it.
    var box by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val sized = if (dock && filled) modifier.size(width = size * 1.5f, height = size) else modifier.size(size)
    Surface(
        onClick = onClick,
        // Play, the dock's one filled button, is wider than it is tall.
        modifier = sized.onGloballyPositioned { box = it.boundsInWindow() },
        // Squared like the dock's tiles everywhere; only a channel's picture stays round.
        shape = ClickableSurfaceDefaults.shape(if (round) CircleShape else if (dock) DockTileShape else TvSharp.Control),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = rest,
            contentColor = restContent,
            focusedContainerColor = if (lit) accent else TvColors.Focused,
            focusedContentColor = if (lit) onAccent else TvColors.OnFocused,
            pressedContainerColor = if (lit) accent else TvColors.Focused,
            pressedContentColor = if (lit) onAccent else TvColors.OnFocused,
        ),
        border = ClickableSurfaceDefaults.border(
            border = when {
                lit && !forced -> Border(BorderStroke(2.dp, accent))
                glass && !dock -> Border(TvSharp.EdgeStroke)
                else -> Border.None
            },
            focusedBorder = Border.None,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = FOCUS_ZOOM),
        // A soft white glow round the focused button, so it's plain from the sofa which one it is.
        glow = ClickableSurfaceDefaults.glow(focusedGlow = androidx.tv.material3.Glow(Color.White.copy(alpha = 0.45f), 10.dp)),
    ) {
        content()
        if (label != null && !forced) box?.let { FocusLabel(label, it) }
    }
}

/**
 * A text button in the same glass (soft corners, not a pill), for Subscribe and Description. Unfocused it is always glass
 * (dimmed text when [active], e.g. already subscribed), so only the focused pill is ever white.
 */
@Composable
internal fun FrostPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    /** The chosen tab of a row of pills: brighter glass, so it reads as picked even unfocused. */
    selected: Boolean = false,
    /** Set on Subscribe: a bell sits before the word once subscribed and rings as it turns on, as on the phone. */
    bell: Boolean? = null,
) {
    val accent = com.hhst.youtubelite.ui.design.DesignTokens.Accent
    Surface(
        onClick = onClick,
        modifier = modifier.height(PILL_HEIGHT).pickedMark(selected, accent, bottom = true),
        shape = ClickableSurfaceDefaults.shape(TvSharp.Control),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) TvSharp.Picked else TvSharp.Fill,
            contentColor = if (active) TvColors.Muted else TvColors.Text,
            focusedContainerColor = TvColors.Focused,
            focusedContentColor = TvColors.OnFocused,
            pressedContainerColor = TvColors.Focused,
            pressedContentColor = TvColors.OnFocused,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(TvSharp.EdgeStroke),
            focusedBorder = Border.None,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
    ) {
        Row(Modifier.fillMaxHeight().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            if (bell != null) {
                com.hhst.youtubelite.ui.design.RingingBell(bell, bell, LocalContentColor.current,
                    Modifier.size(if (bell) 18.dp else 0.dp))
                if (bell) Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Medium)
        }
    }
}

/** Every text button and chip is this tall. */
internal val PILL_HEIGHT = 44.dp

/** The channel's picture in a glass ring, far left of the player's bottom row. */
@Composable
internal fun FrostAvatar(artwork: String?, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    // Focused, the channel's name shows small above the picture.
    FrostShell(onClick, modifier.onFocusChanged { focused = it.isFocused }.semantics { this.contentDescription = contentDescription },
        48.dp, glass = true, label = contentDescription.takeIf { focused && it.isNotBlank() }, round = true) {
        if (artwork.isNullOrBlank()) {
            AppIcon(AppIcon.You, Modifier.fillMaxSize().padding(12.dp), color = LocalContentColor.current)
        } else {
            Artwork(artwork, Modifier.fillMaxSize().clip(CircleShape))
        }
    }
}

/**
 * The name of a round button, in small text just above it while it has focus, as the
 * YouTube TV player labels its icons. It floats, so the row around it doesn't move.
 */
@Composable
private fun FocusLabel(text: String, box: androidx.compose.ui.geometry.Rect) {
    if (LocalFocusLabelBelow.current) {
        // The player's buttons: a white pill under the focused button, as in the picked mockup.
        val gap = with(androidx.compose.ui.platform.LocalDensity.current) { LABEL_GAP.roundToPx() }
        androidx.compose.ui.window.Popup(
            popupPositionProvider = remember(gap, box) { CentredOn(box, below = true, gap) },
            properties = androidx.compose.ui.window.PopupProperties(focusable = false, clippingEnabled = false),
        ) {
            Text(text, style = MaterialTheme.typography.labelLarge, color = TvColors.OnFocused, maxLines = 1,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 320.dp).background(TvColors.Focused, RoundedCornerShape(5.dp))
                    .padding(horizontal = 12.dp, vertical = 3.dp))
        }
        return
    }
    val lift = with(androidx.compose.ui.platform.LocalDensity.current) { (LABEL_LIFT - 32.dp).roundToPx() }
    androidx.compose.ui.window.Popup(
        popupPositionProvider = remember(lift, box) { CentredOn(box, below = false, lift) },
        properties = androidx.compose.ui.window.PopupProperties(focusable = false, clippingEnabled = false),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = TvColors.Text, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 320.dp).background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

/** Focus names show under the button instead of over it (the player's button row). */
internal val LocalFocusLabelBelow = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * Puts a focus name centred on its button, measured before the focus zoom. Compose anchors a popup to the zoomed
 * button's top-left corner but its un-zoomed size, which put every name a little left of centre.
 */
internal class CentredOn(private val box: androidx.compose.ui.geometry.Rect, private val below: Boolean, private val gap: Int) :
    androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: androidx.compose.ui.unit.IntRect,
        windowSize: androidx.compose.ui.unit.IntSize,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        popupContentSize: androidx.compose.ui.unit.IntSize,
    ): androidx.compose.ui.unit.IntOffset {
        val grow = box.height * (FOCUS_ZOOM - 1f) / 2f
        val x = kotlin.math.round(box.center.x - popupContentSize.width / 2f).toInt()
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val y = if (below) kotlin.math.round(box.bottom + grow).toInt() + gap
            else kotlin.math.round(box.top - grow).toInt() - gap - popupContentSize.height
        return androidx.compose.ui.unit.IntOffset(x, y)
    }
}

/** How much a focused round button grows. */
internal const val FOCUS_ZOOM = 1.1f

private val LABEL_GAP = 8.dp

/** A pill of glass holding several [FrostButton]s, like the YouTube TV player's action groups. */
@Composable
internal fun FrostGroup(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier
            .background(TvColors.Frost, TvSharp.Slab)
            .border(TvSharp.EdgeStroke, TvSharp.Slab)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** How far above its button's top a focus label sits: its own height plus a small gap. */
private val LABEL_LIFT = 40.dp
