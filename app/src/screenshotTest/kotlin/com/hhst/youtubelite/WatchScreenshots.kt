package com.hhst.youtubelite

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.hhst.youtubelite.watch.data.FixtureWatchRepository
import com.hhst.youtubelite.watch.domain.WatchContent
import com.hhst.youtubelite.watch.domain.WatchUiState
import com.hhst.youtubelite.watch.presentation.WatchScreen

@PreviewTest
@Preview(name = "Phone", widthDp = 390, heightDp = 844)
@Preview(name = "Tablet", widthDp = 1280, heightDp = 800)
@Preview(name = "Small phone large text", widthDp = 360, heightDp = 780, fontScale = 1.5f)
@Composable
fun WatchPageScreenshot() = ScreenshotHost {
    // A black block stands in for the player, which needs a real device.
    WatchScreen(WatchUiState(videoId = "bunny", content = WatchContent.Ready(FixtureWatchRepository.samplePage("bunny"))),
        {}, {}, playerSlot = { slot -> Box(slot.background(Color.Black)) })
}

