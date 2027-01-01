package com.hhst.youtubelite

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.hhst.youtubelite.shorts.data.FixtureShortsRepository
import com.hhst.youtubelite.shorts.domain.ShortsContent
import com.hhst.youtubelite.shorts.domain.ShortsFeed
import com.hhst.youtubelite.shorts.domain.ShortsPage
import com.hhst.youtubelite.shorts.domain.ShortsUiState
import com.hhst.youtubelite.shorts.presentation.ShortSeekBar
import com.hhst.youtubelite.shorts.presentation.ShortsLimitDialog
import com.hhst.youtubelite.shorts.presentation.ShortsScreen
import com.hhst.youtubelite.watch.domain.VideoRating

private val Ready = FixtureShortsRepository.sample().let { items ->
    ShortsUiState(content = ShortsContent.Ready(ShortsPage(items)), currentItemId = items[0].id, live = true,
        feeds = ShortsFeed.entries, ratings = mapOf(items[0].id to VideoRating.Like))
}

@PreviewTest
@Preview(name = "Phone", widthDp = 411, heightDp = 891)
@Composable
fun ShortsPhoneScreenshot() = ScreenshotHost {
    ShortsScreen(Ready, {}, playbackControls = { _, _ -> ShortSeekBar(remember { mutableLongStateOf(21_000L) }, remember { mutableLongStateOf(30_000L) }, 48_000L, {}) }, onSearch = {})
}

@PreviewTest
@Preview(name = "Phone", widthDp = 411, heightDp = 891)
@Composable
fun ShortsSignedOutScreenshot() = ScreenshotHost {
    ShortsScreen(Ready.copy(content = ShortsContent.SignedOut, feed = ShortsFeed.Subscriptions), {}, onSearch = {}, onSignIn = {})
}
