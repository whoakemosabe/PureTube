package com.hhst.youtubelite.tv

import android.text.format.DateFormat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.hhst.youtubelite.ui.design.AppIcon
import java.util.Date
import kotlinx.coroutines.delay

/**
 * The one look every TV menu shares: the player's side panels, the Settings page and the
 * pop-up menus. A dark solid card, a header with a small line above the title, and rows
 * that turn white when focused, with an icon on the left and the current value on the right.
 */
internal object TvMenu {
    val Panel = Color(0xFF1B1B1B)
    val Card = Color(0xFF242424)
    val Hairline = Color(0x1AFFFFFF)
    val Scrim = Color(0x8C000000)
    val PanelShape = RoundedCornerShape(12.dp)
    val CardShape = RoundedCornerShape(12.dp)
    /** Every focus highlight: rows, sidebar items, text buttons, search bars. Squared, like every control on the phone. */
    val RowShape = RoundedCornerShape(8.dp)
    val RowHeight = 60.dp
    val CompactRowHeight = 48.dp
}

/** A menu's title, with an optional small line above it (where it opened from). */
@Composable
internal fun TvMenuHeader(title: String, eyebrow: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
        if (!eyebrow.isNullOrBlank()) {
            Text(eyebrow, style = MaterialTheme.typography.labelLarge, color = TvColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = TvColors.Text,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(TvMenu.Hairline))
    }
}

/**
 * One menu row. [icon] leads; a picked row ([checked]) shows a check there instead when it
 * has no icon. [value] sits on the right, and [opens] adds an arrow for rows that open
 * another menu. [trailing] replaces the value, for a switch.
 */
@Composable
internal fun TvMenuRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: AppIcon? = null,
    summary: String? = null,
    value: String? = null,
    checked: Boolean = false,
    checkable: Boolean = false,
    opens: Boolean = false,
    enabled: Boolean = true,
    /** Shorter rows for a small menu, such as the one under a sidebar section. */
    compact: Boolean = false,
    /** The row is given a fixed height (a Settings card): its contents centre in all of it. */
    fill: Boolean = false,
    /** Replaces [icon] with something of its own, such as an account's picture. */
    leading: (@Composable () -> Unit)? = null,
    /** Last, so a trailing lambda (a switch) lands on the right, not in place of the icon. */
    trailing: (@Composable () -> Unit)? = null,
) {
    // The focused row's label goes bold, so dark text on the white focus reads from the sofa.
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(TvMenu.RowShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = TvColors.Text,
            focusedContainerColor = TvColors.Focused,
            focusedContentColor = TvColors.OnFocused,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = TvColors.Muted,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        val ink = LocalContentColor.current
        val gap = if (compact) 12.dp else 16.dp
        // The row itself holds the minimum height, so its contents centre in it. Set on the
        // Surface instead, the extra height all went below the text.
        Row(Modifier.fillMaxWidth().then(if (fill) Modifier.fillMaxHeight() else Modifier).heightIn(min = if (compact) TvMenu.CompactRowHeight else TvMenu.RowHeight).padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 6.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            when {
                leading != null -> {
                    leading()
                    Spacer(Modifier.width(gap))
                }
                icon != null -> {
                    AppIcon(icon, Modifier.size(24.dp), color = ink)
                    Spacer(Modifier.width(gap))
                }
                checkable -> {
                    Box(Modifier.size(24.dp)) { if (checked) AppIcon(AppIcon.Check, Modifier.size(24.dp), color = ink) }
                    Spacer(Modifier.width(16.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                // A long name goes onto a second line rather than ending in "…", so every setting reads in full.
                Text(label, style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (checked || focused) FontWeight.Bold else FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!summary.isNullOrBlank()) {
                    Text(summary, style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = 0.7f),
                        maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(gap))
                trailing()
            } else if (!value.isNullOrBlank()) {
                Spacer(Modifier.width(16.dp))
                Text(value, style = MaterialTheme.typography.bodyLarge, color = ink.copy(alpha = 0.72f), maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
            }
            if (opens) {
                Spacer(Modifier.width(8.dp))
                AppIcon(AppIcon.ChevronDown, Modifier.size(20.dp).rotate(-90f), color = ink.copy(alpha = 0.72f))
            }
        }
    }
}

/** A squared on/off switch, as on the phone, in the accent when on; it follows the row's focus colours. */
@Composable
internal fun TvSwitch(on: Boolean) {
    val ink = LocalContentColor.current
    val accent = com.hhst.youtubelite.ui.design.DesignTokens.Accent
    // A pale accent (white, yellow) takes a dark knob.
    val knob = if (on && accent.luminance() > 0.6f) TvColors.OnFocused else Color.White
    Box(
        Modifier
            .size(width = 44.dp, height = 24.dp)
            .background(if (on) accent else ink.copy(alpha = 0.3f), RoundedCornerShape(6.dp))
            .padding(3.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(18.dp).background(knob, RoundedCornerShape(4.dp)))
    }
}

/** Whether the clock is dimmed: the player dims it while its controls are hidden. */
internal val LocalClockDimmed = compositionLocalOf<MutableState<Boolean>> { mutableStateOf(false) }

/** A line the screen adds under the date: the player puts when the video ends there. */
internal val LocalClockNote = compositionLocalOf<MutableState<String?>> { mutableStateOf(null) }

/**
 * The time and date, top right, on every screen; the player adds when the video ends.
 * It fades a little while a video plays with no controls.
 */
@Composable
internal fun TvClock(dimmed: Boolean, modifier: Modifier = Modifier, note: String? = null) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            // Wake on the next minute, so the time changes when the minute does.
            delay(MINUTE_MS - now % MINUTE_MS + 50)
        }
    }
    val time = remember(now) { DateFormat.getTimeFormat(context).format(Date(now)) }
    val date = remember(now / MINUTE_MS) {
        DateFormat.format(DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "EEEMMMd"), now).toString()
    }
    val alpha by animateFloatAsState(if (dimmed) DIMMED_ALPHA else 1f, tween(CLOCK_FADE_MS), label = "clock")
    // The dimming goes into the colours, not a layer over the clock: a faded layer is drawn
    // offscreen at the clock's size and cuts the soft shadow off in a hard box.
    val shadow = Shadow(Color.Black.copy(alpha = 0.6f * alpha), blurRadius = 8f)
    Column(modifier, horizontalAlignment = Alignment.End) {
        Text(time, color = TvColors.Text.copy(alpha = alpha),
            style = MaterialTheme.typography.titleLarge.merge(TextStyle(fontWeight = FontWeight.Medium, shadow = shadow)))
        Text(listOfNotNull(date, note).joinToString(" · "), color = TvColors.Text.copy(alpha = 0.8f * alpha),
            style = MaterialTheme.typography.bodyMedium.merge(TextStyle(shadow = shadow)))
    }
}

private const val MINUTE_MS = 60_000L
private const val DIMMED_ALPHA = 0.45f
private const val CLOCK_FADE_MS = 600
