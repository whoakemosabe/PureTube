package com.hhst.youtubelite.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.hhst.youtubelite.ScreenshotHost
import com.hhst.youtubelite.sampleBackdrop
import com.hhst.youtubelite.tv.browse.TvHoldAction
import com.hhst.youtubelite.tv.browse.TvHoldMenu
import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.update.UpdateUi
import com.hhst.youtubelite.update.Updater

// The TV's hold menu and update panel at the Onn 4K's 960 x 540 dp.

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvHoldMenuScreenshot() = ScreenshotHost {
    TvTheme {
        Box(Modifier.fillMaxSize().background(TvColors.Background)) {
            TvHoldMenu(
                title = "Building a cabin in 30 days, from the first log to the roof",
                meta = "Outdoor Boys · 4.2M views · 1mo ago",
                artwork = "bunny", videoId = null,
                actions = listOf(
                    TvHoldAction("Open channel", AppIcon.ChannelGrid), TvHoldAction("Play", AppIcon.Play),
                    TvHoldAction("Play next", AppIcon.QueueAdd), TvHoldAction("Not interested", AppIcon.Block),
                    TvHoldAction("Save to Watch later", AppIcon.Clock), TvHoldAction("Subscribe", AppIcon.Bell, enabled = false, detail = "Checking…"),
                    TvHoldAction("Download", AppIcon.Download),
                ),
                onPick = {}, onClose = {}, focusKey = "shot", presetBackdrop = sampleBackdrop(),
            )
        }
    }
}

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvUpdatePanelScreenshot() = ScreenshotHost {
    val ui = UpdateUi.Downloading(Updater.Release("1.1.60", "https://example.com/puretube.apk", 5_000_000, behind = 3, notes = listOf(
        "Hold a video for a big playing preview and its actions",
        "TV: the update panel matches the phone",
        "Fix the crash when casting a live stream",
        "Faster loading with card outlines",
    )))
    TvTheme { Box(Modifier.fillMaxSize().background(TvColors.Background)) { TvUpdatePanel("1.1.60", ui, 0.42f) } }
}
