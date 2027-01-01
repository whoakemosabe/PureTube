package com.hhst.youtubelite.shorts.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hhst.youtubelite.player.surface.PlayerTimeBar
import com.hhst.youtubelite.player.surface.PlayerUi
import com.hhst.youtubelite.ui.design.AppText
import com.hhst.youtubelite.ui.design.DesignTokens

/** How much room the bar takes at the bottom of a Short; the title and channel sit above it. */
internal val SHORT_SEEK_BAR_HEIGHT = 32.dp

/** The line along the bottom of a Short: drag it to move through the Short, with the time above your finger. */
@Composable
internal fun BoxScope.ShortSeekBar(
    position: State<Long>,
    buffered: State<Long>,
    durationMs: Long,
    onSeek: (Long) -> Unit,
) {
    if (durationMs <= 0) return
    var target by remember { mutableStateOf<Long?>(null) }
    Box(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing)) {
        PlayerTimeBar(position, buffered, durationMs, emptyList(), onSeek,
            Modifier.align(Alignment.BottomCenter).height(SHORT_SEEK_BAR_HEIGHT).testTag("short-seek-bar"),
            onPreview = { target = it })
        target?.let { at ->
            AppText("${PlayerUi.formatTime(at)} / ${PlayerUi.formatTime(durationMs)}",
                Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp)
                    .background(Color.Black.copy(alpha = 0.78f), DesignTokens.ControlShape)
                    .padding(horizontal = 16.dp, vertical = 8.dp).testTag("short-seek-time"),
                size = 20, line = 26, weight = FontWeight.Bold, color = Color.White)
        }
    }
}
