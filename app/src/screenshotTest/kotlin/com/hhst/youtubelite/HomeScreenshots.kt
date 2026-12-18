package com.hhst.youtubelite

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.hhst.youtubelite.home.data.HomeScenario
import com.hhst.youtubelite.home.domain.HomeOverlay
import com.hhst.youtubelite.home.domain.HomeUiState
import com.hhst.youtubelite.home.presentation.HomeScreen

// Phone 390 dp, an unfolded foldable or small tablet 840 dp, a landscape tablet 1280 dp.
// From 600 dp wide the tabs move into the side rail, so the foldable, tablet and phone on its
// side show the rail, and the upright phone the bottom tab bar.

@PreviewTest
@Preview(name = "Phone", widthDp = 390, heightDp = 844)
@Preview(name = "Foldable", widthDp = 840, heightDp = 1000)
@Preview(name = "Tablet", widthDp = 1280, heightDp = 800)
@Preview(name = "Phone sideways", widthDp = 844, heightDp = 390)
@Composable
fun HomeFeedScreenshot() = ScreenshotHost {
    HomeScreen(HomeUiState(content = HomeScenario.Feed.initialContent(), signedInPreview = true), {})
}

@PreviewTest
@Preview(name = "Phone", widthDp = 390, heightDp = 844)
@Composable
fun HomeLoadingScreenshot() = ScreenshotHost {
    HomeScreen(HomeUiState(content = HomeScenario.Loading.initialContent()), {})
}

@PreviewTest
@Preview(name = "Phone", widthDp = 390, heightDp = 844)
@Preview(name = "Large text", widthDp = 390, heightDp = 844, fontScale = 1.5f)
@Composable
fun HomeVideoMenuScreenshot() = ScreenshotHost {
    HomeScreen(HomeUiState(content = HomeScenario.Feed.initialContent(), signedInPreview = true,
        overlay = HomeOverlay.Menu("bunny")), {})
}

@PreviewTest
@Preview(name = "Phone", widthDp = 390, heightDp = 844)
@Composable
fun HomeErrorScreenshot() = ScreenshotHost {
    HomeScreen(HomeUiState(content = HomeScenario.Error.initialContent()), {})
}
