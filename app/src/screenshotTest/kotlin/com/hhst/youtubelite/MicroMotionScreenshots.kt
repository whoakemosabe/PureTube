package com.hhst.youtubelite

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.ui.design.AppText
import com.hhst.youtubelite.ui.design.DesignTokens
import com.hhst.youtubelite.ui.design.DownloadGlyph
import com.hhst.youtubelite.ui.design.MicroMotion
import com.hhst.youtubelite.ui.design.PlayPauseGlyph
import com.hhst.youtubelite.ui.design.PopIcon
import com.hhst.youtubelite.ui.design.PuretubeLoader
import com.hhst.youtubelite.ui.design.RingingBell
import com.hhst.youtubelite.ui.design.TabMoveIcon

private val Frames = listOf(0f, 0.15f, 0.3f, 0.5f, 0.7f, 1f)

/** Each small animation as a strip of frames, start to rest, so its look is pinned. */
@PreviewTest
@Preview(name = "Phone", widthDp = 390, heightDp = 620)
@Composable
fun MicroMotionScreenshot() = ScreenshotHost {
    Column(Modifier.background(Color(0xFF0F0F0F)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Strip("Play to pause") { PlayPauseGlyph(true, Color.White, Modifier.size(32.dp)) }
        Strip("Like") { PopIcon(AppIcon.LikeFilled, true, DesignTokens.Accent, Modifier.size(32.dp), accent = DesignTokens.Accent) }
        Strip("Subscribe bell") { RingingBell(true, true, Color.White, Modifier.size(32.dp)) }
        Strip("Loading") { PuretubeLoader(color = Color.White, size = 32.dp) }
        Strip("Download fills") { at -> DownloadGlyph(at, false, DesignTokens.Accent, Modifier.size(32.dp)) }
        Strip("Download done") { DownloadGlyph(1f, true, DesignTokens.Accent, Modifier.size(32.dp)) }
        Strip("Home tab") { TabMoveIcon(AppIcon.Home, true, DesignTokens.Accent, Modifier.size(32.dp)) }
        Strip("Shorts tab") { TabMoveIcon(AppIcon.Shorts, true, DesignTokens.Accent, Modifier.size(32.dp)) }
        Strip("Explore tab") { TabMoveIcon(AppIcon.Explore, true, DesignTokens.Accent, Modifier.size(32.dp)) }
    }
}

@Composable
private fun Strip(label: String, content: @Composable (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AppText(label, Modifier.width(110.dp), size = 12, line = 16, color = Color.White)
        Frames.forEach { at ->
            CompositionLocalProvider(MicroMotion.LocalFrozenAt provides at) {
                Column(Modifier.size(44.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    content(at)
                }
            }
        }
    }
}
