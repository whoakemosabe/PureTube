package com.hhst.youtubelite

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.hhst.youtubelite.library.data.FixtureLibraryRepository
import com.hhst.youtubelite.library.domain.LibraryContent
import com.hhst.youtubelite.library.domain.LibraryUiState
import com.hhst.youtubelite.library.presentation.YouScreen
import kotlinx.coroutines.runBlocking

// The You tab, upright phone (bottom tab bar) and tablet (side rail, with the account picture as the tab).

@PreviewTest
@Preview(name = "Phone", widthDp = 390, heightDp = 844)
@Preview(name = "Tablet", widthDp = 1280, heightDp = 800)
@Composable
fun YouScreenshot() = ScreenshotHost {
    val page = runBlocking { FixtureLibraryRepository().you() }
    YouScreen(LibraryUiState(signedIn = true, content = LibraryContent.Ready(page)), {})
}
