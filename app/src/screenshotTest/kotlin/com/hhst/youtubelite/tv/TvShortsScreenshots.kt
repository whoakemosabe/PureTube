package com.hhst.youtubelite.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.hhst.youtubelite.ScreenshotHost
import com.hhst.youtubelite.player.engine.PlaybackSnapshot
import com.hhst.youtubelite.tv.browse.TvCard
import com.hhst.youtubelite.watch.domain.VideoRating
import com.hhst.youtubelite.watch.domain.VoteCounts
import com.hhst.youtubelite.watch.domain.WatchComment
import com.hhst.youtubelite.watch.domain.WatchVideo

private val Card = TvCard("s-1", "He really thought nobody was watching him do this #fails #funny", "", "", videoId = "1", author = "More Magnus", short = true)
private val Playing = PlaybackSnapshot(videoId = "1", isPlaying = true, userWantsPlay = true, positionMs = 21_000, durationMs = 48_000, bufferedPositionMs = 40_000)
private val Page = TvVideoState(videoId = "1", rating = VideoRating.Like, votes = VoteCounts(184_000, 2_100), video = WatchVideo(
    id = "1", title = Card.title, channel = "More Magnus", handle = "", channelId = "UC1", artwork = "", likes = "184K",
    views = "3.2M views", age = "2d ago", commentCount = "1.4K", topComment = WatchComment("", "", ""), description = "", avatar = "dream"))

@Composable
private fun Frame(video: TvVideoState, focus: String? = null, over: @Composable () -> Unit = {}) = ScreenshotHost {
    TvTheme { CompositionLocalProvider(LocalShownFocus provides focus) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            ShortLayout(Card, video, 9f / 16f, remember { ShortSpot.entries.associateWith { FocusRequester() } }, {}, {}, {}, {}, {}, {}, {}, hint = true) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF8FD3F4), Color(0xFF5E6B70))))) {
                    Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 4.dp)) { ProgressBar(Playing) }
                }
            }
            TvClock(dimmed = false, Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 40.dp))
            over()
        }
    } }
}

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvShortPlayingScreenshot() = Frame(Page, focus = "Comments")

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvShortLoadingPageScreenshot() = Frame(TvVideoState(videoId = "1"))

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvShortsLimitScreenshot() = Frame(Page) { Box(Modifier.fillMaxSize()) { ShortsLimitCard(45, {}, {}, Modifier.align(Alignment.Center)) } }
