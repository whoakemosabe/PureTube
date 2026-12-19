package com.hhst.youtubelite.player.surface

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hhst.youtubelite.ui.theme.AppStyle

@Composable
internal fun PlayerModalDialog(
    onDismiss: () -> Unit,
    fullscreen: Boolean = false,
    tag: String = "player-dialog",
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BarePlayerWindow(fullscreen)
        // Our own quick fade replaces the platform's slower fade-and-zoom.
        val motion = com.hhst.youtubelite.ui.design.LocalMotionScale.current
        val shown = remember { androidx.compose.animation.core.Animatable(if (motion > 0f) 0f else 1f) }
        LaunchedEffect(Unit) {
            shown.animateTo(1f, androidx.compose.animation.core.tween(
                com.hhst.youtubelite.ui.design.motionDuration(ChoiceMotion.ENTER_MS, motion)))
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }) {
            Box(Modifier.matchParentSize().background(com.hhst.youtubelite.ui.design.DesignTokens.MenuScrim).testTag("player-dialog-scrim")
                .pointerInput(onDismiss) { detectTapGestures { onDismiss() } })
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
                contentAlignment = Alignment.Center) {
                Surface(Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(max = maxHeight).testTag(tag)
                    .pointerInput(Unit) { detectTapGestures {} },
                    shape = AppStyle.MenuShape, color = AppStyle.Panel,
                    contentColor = MaterialTheme.colorScheme.onSurface, tonalElevation = 0.dp) {
                    Column(Modifier.fillMaxWidth().heightIn(max = maxHeight).padding(vertical = 8.dp), content = content)
                }
            }
        }
    }
}
