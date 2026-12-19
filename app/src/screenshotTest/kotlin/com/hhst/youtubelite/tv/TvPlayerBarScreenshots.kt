package com.hhst.youtubelite.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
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
import com.hhst.youtubelite.extractor.Chapter
import com.hhst.youtubelite.player.engine.PlaybackSnapshot
import com.hhst.youtubelite.player.sponsor.SponsorBlockManager

private val TvSample = PlaybackSnapshot(
    title = "Northern Lakes at Golden Hour", author = "Wild Light", isPlaying = true, userWantsPlay = true,
    positionMs = 252_000, durationMs = 724_000, bufferedPositionMs = 400_000, qualityLabel = "1080p",
    subtitleTracks = listOf(com.hhst.youtubelite.player.engine.SubtitleTrack("en", false)), subtitleKey = "en",
    chapters = listOf(Chapter("Intro", 0), Chapter("The north shore", 95), Chapter("Golden hour", 210),
        Chapter("Night falls", 450), Chapter("Credits", 680)),
    sponsorSegments = listOf(SponsorBlockManager.Segment(30_000, 60_000, "sponsor")),
)

@PreviewTest
@Preview(name = "TV player bar", widthDp = 960, heightDp = 540)
@Composable
fun TvPlayerBarScreenshot() = ScreenshotHost {
    TvTheme {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            listOf(Color(0xFF2E4057), Color(0xFF7A5C45), Color(0xFF15110E))))) {
            Box(Modifier.fillMaxWidth().padding(start = 48.dp, end = 160.dp, top = 28.dp)) {
                VideoInfo(TvSample, TvVideoState(), TvSample.title, TvSample.author, onChannel = {}, onSubscribe = {})
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 48.dp, end = 48.dp, bottom = 40.dp)) {
                TimeRow { TvSample }
                ProgressBar(TvSample)
                PlayerButtons(
                    TvSample, TvVideoState(), canSkip = true, hasChat = false,
                    playButton = remember { FocusRequester() }, lastButton = remember { mutableStateOf<String?>(null) },
                    lastFocus = remember { FocusRequester() }, returnTo = null, returnFocus = remember { FocusRequester() },
                    onPanel = {}, onLike = {}, onDislike = {}, onPlayPause = {}, onPrevious = {}, onNext = {},
                    onLoop = {}, onDownload = {},
                )
            }
        }
    }
}

@PreviewTest
@Preview(name = "TV bar at the start", widthDp = 960, heightDp = 120)
@Composable
fun TvPlayerBarStartScreenshot() = ScreenshotHost {
    TvTheme {
        Column(Modifier.fillMaxSize().background(Color(0xFF2E4A2A)).padding(start = 48.dp, end = 48.dp, top = 30.dp)) {
            val start = TvSample.copy(positionMs = 0, bufferedPositionMs = 60_000)
            TimeRow { start }
            ProgressBar(start)
            ProgressBar(start.copy(positionMs = start.durationMs), thick = true)
        }
    }
}
