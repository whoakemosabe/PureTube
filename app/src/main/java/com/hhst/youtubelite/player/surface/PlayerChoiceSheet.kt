package com.hhst.youtubelite.player.surface

import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.hhst.youtubelite.R
import com.hhst.youtubelite.ui.design.DesignTokens
import com.hhst.youtubelite.ui.design.LocalMotionScale
import com.hhst.youtubelite.ui.design.MenuMotion
import com.hhst.youtubelite.ui.design.MenuSheetLayout
import com.hhst.youtubelite.ui.design.motionDuration
import com.hhst.youtubelite.ui.design.rememberHapticAction
import kotlinx.coroutines.launch

/** Player choice sheets: same timing on phone, tablet and TV (the TV side panel uses these too). */
internal object ChoiceMotion {
    const val ENTER_MS = MenuMotion.enterMs
    const val EXIT_MS = MenuMotion.exitMs

    /** Widest a choice sheet gets on a tablet held upright, so rows stay a thumb's reach. */
    const val MAX_WIDTH_DP = 560f

    fun sheetWidth(width: Float, height: Float): Float =
        MenuSheetLayout.sheetWidth(width, height).coerceAtMost(MAX_WIDTH_DP)
}

/**
 * The window under player dialogs and sheets, without Android's own fade-and-zoom and dim:
 * that animation is what made Quality and Speed feel slow. Our own motion is the only motion,
 * and it runs at once. Must be called first inside [Dialog] content.
 */
@Composable
internal fun BarePlayerWindow(fullscreen: Boolean) {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        // Runs in the first composition, before the window's first frame, so the enter
        // animation never starts.
        window.setWindowAnimations(R.style.PlayerWindowBare)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0f)
        if (fullscreen) {
            WindowCompat.getInsetsController(window, view).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
}

/**
 * A list of choices (Quality, Speed, Captions, Audio, Sleep timer, End of video, Resize) that
 * slides up from the bottom like the app's other menus: same 140 ms in, 100 ms out, 56 dp rows,
 * 18 sp labels, the current choice in bold with a check. Drag the handle down or tap outside
 * to close. Its own window, so it sits over the whole screen from the small player, fullscreen
 * and Shorts alike.
 */
@Composable
internal fun <T> PlayerChoiceSheet(
    title: String,
    rows: List<OptionRow<T>>,
    selected: T?,
    onPick: (T?) -> Unit,
    onDismiss: () -> Unit,
    fullscreen: Boolean = false,
    tag: String = "player-dialog-options",
    header: (@Composable () -> Unit)? = null,
) {
    val haptic = rememberHapticAction()
    PlayerSheetWindow(title = title, onDismiss = onDismiss, fullscreen = fullscreen, tag = tag) { close ->
        header?.invoke()
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).testTag("player-choice-rows")) {
            rows.forEach { row ->
                val isSelected = row.value == selected
                Row(
                    Modifier.fillMaxWidth().heightIn(min = MenuSheetLayout.RowHeight.dp)
                        .selectable(selected = isSelected, enabled = row.enabled, role = Role.RadioButton) {
                            if (!isSelected) haptic()
                            // The pick takes effect at once; the sheet slides away after.
                            close { onPick(row.value) }
                        }
                        .padding(start = MenuSheetLayout.RowStart.dp, end = 16.dp, top = MenuSheetLayout.RowVertical.dp,
                            bottom = MenuSheetLayout.RowVertical.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            row.label, Modifier.weight(1f, fill = false), fontSize = 18.sp, lineHeight = 24.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (row.enabled) 1f else 0.38f),
                        )
                        row.detail?.let {
                            Spacer(Modifier.width(10.dp))
                            Text(it, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 1,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.size(24.dp)) {
                        if (isSelected) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(24.dp),
                            tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

/**
 * The sheet frame: scrim, handle, title, and the slide. [content] gets `close(after)`, which
 * slides the sheet out and then calls [onDismiss]; `after` runs at once, before the slide.
 */
@Composable
internal fun PlayerSheetWindow(
    title: String,
    onDismiss: () -> Unit,
    fullscreen: Boolean,
    tag: String,
    content: @Composable ColumnScope.(close: (after: () -> Unit) -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val motion = LocalMotionScale.current
    val density = LocalDensity.current.density
    val progress = remember { Animatable(0f) }
    var drag by remember { mutableFloatStateOf(0f) }
    var closing by remember { mutableStateOf(false) }
    val dismiss by rememberUpdatedState(onDismiss)
    val closeLabel = stringResource(R.string.a11y_close_menu)

    fun close(after: () -> Unit = {}) {
        if (closing) return
        closing = true
        after()
        scope.launch {
            if (motion > 0f) progress.animateTo(0f,
                tween(motionDuration((ChoiceMotion.EXIT_MS * progress.value).toInt(), motion), easing = FastOutLinearInEasing))
            dismiss()
        }
    }
    val closeNow: (() -> Unit) -> Unit = { after -> close(after) }

    Dialog(onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BarePlayerWindow(fullscreen)
        LaunchedEffect(Unit) {
            if (motion > 0f) progress.animateTo(1f, tween(motionDuration(ChoiceMotion.ENTER_MS, motion), easing = FastOutSlowInEasing))
            else progress.snapTo(1f)
        }
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = progress.value }
                .background(DesignTokens.MenuScrim).testTag("player-dialog-scrim")
                .pointerInput(Unit) { detectTapGestures { close() } })
            BoxWithConstraints(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
                contentAlignment = Alignment.BottomCenter,
            ) {
                val bottomGap = MenuSheetLayout.BottomInset.dp
                Column(
                    Modifier
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(top = 24.dp, bottom = bottomGap)
                        .width(ChoiceMotion.sheetWidth(maxWidth.value, maxHeight.value).dp)
                        .heightIn(max = maxHeight)
                        .graphicsLayer {
                            translationY = (1f - progress.value) * (size.height + bottomGap.toPx()) + drag
                        }
                        .clip(RoundedCornerShape(MenuSheetLayout.Corner.dp))
                        .background(DesignTokens.Panel)
                        // Taps on the sheet itself stay on it.
                        .pointerInput(Unit) { detectTapGestures {} }
                        .testTag(tag)
                        .semantics {
                            paneTitle = title
                            customActions = listOf(CustomAccessibilityAction(closeLabel) { close(); true })
                        },
                ) {
                    // Handle and title: drag either down to close.
                    Column(Modifier.fillMaxWidth().pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, amount ->
                                change.consume()
                                if (!closing) drag = (drag + amount).coerceAtLeast(0f)
                            },
                            onDragEnd = {
                                if (drag >= MenuMotion.dismissDragPx * density) close()
                                else scope.launch {
                                    animate(drag, 0f, animationSpec = spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)) { v, _ -> drag = v }
                                }
                            },
                            onDragCancel = { drag = 0f },
                        )
                    }) {
                        Box(Modifier.fillMaxWidth().height(MenuSheetLayout.HandleStrip.dp), contentAlignment = Alignment.BottomCenter) {
                            Box(Modifier.padding(bottom = 1.dp).size(MenuSheetLayout.HandleWidth.dp, MenuSheetLayout.HandleHeight.dp)
                                .background(DesignTokens.Ink.copy(alpha = 0.15f), CircleShape))
                        }
                        Text(
                            title,
                            Modifier.padding(start = MenuSheetLayout.RowStart.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
                            fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    content(closeNow)
                }
            }
        }
    }
}
