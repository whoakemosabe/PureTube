package com.hhst.youtubelite.tv

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.hhst.youtubelite.ScreenshotHost
import com.hhst.youtubelite.extractor.Chapter
import com.hhst.youtubelite.player.engine.PlaybackDiagnostics
import com.hhst.youtubelite.player.engine.PlaybackSnapshot
import com.hhst.youtubelite.player.engine.SubtitleTrack
import com.hhst.youtubelite.player.sponsor.SponsorBlockManager
import com.hhst.youtubelite.watch.domain.VoteCounts
import com.hhst.youtubelite.watch.domain.WatchComment
import com.hhst.youtubelite.watch.domain.WatchVideo

private val TvSample = PlaybackSnapshot(
    title = "PEANUT NEW BEST & FUNNIEST GTA 6 MOMENTS for 36 MINUTES", author = "BurntPeanut Plus",
    isPlaying = true, userWantsPlay = true,
    positionMs = 252_000, durationMs = 2_172_000, bufferedPositionMs = 400_000, qualityLabel = "1440p", activeQuality = "1440p60",
    subtitleTracks = listOf(SubtitleTrack("en", false)), subtitleKey = "en", subtitleEnabled = true,
    diagnostics = PlaybackDiagnostics(videoCodec = "av01.0.12M.08"),
    chapters = listOf(Chapter("Intro", 0), Chapter("The heist", 150), Chapter("Car trouble", 620),
        Chapter("Vape shop", 1100), Chapter("Police chase", 1500), Chapter("Outro", 2050)),
    sponsorSegments = listOf(SponsorBlockManager.Segment(60_000, 110_000, "sponsor")),
)

private val TvSampleVideo = TvVideoState(
    videoId = "sample",
    video = WatchVideo(
        id = "sample", title = TvSample.title, channel = "BurntPeanut Plus", handle = "@burntpeanutplus", channelId = "UC1",
        artwork = "", likes = "2.3K", views = "601K views", age = "3w ago", commentCount = "412",
        topComment = WatchComment("", "", ""), description = "",
    ),
    votes = VoteCounts(2_300, 71),
)

/** A bright, busy picture standing in for the video, so the text has something hard to sit on. */
@Composable
private fun BrightVideo() {
    Canvas(Modifier.fillMaxSize()) { brightVideo() }
}

/** The same picture as the small copy the app takes of the real frame, for the dock's frost. */
internal fun sampleFrost(widthPx: Int, heightPx: Int): com.hhst.youtubelite.ui.design.VideoFrost {
    val image = androidx.compose.ui.graphics.ImageBitmap(96, 54)
    val scope = androidx.compose.ui.graphics.drawscope.CanvasDrawScope()
    scope.draw(androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr,
        androidx.compose.ui.graphics.Canvas(image), Size(96f, 54f)) { brightVideo() }
    // Softened the same way the app softens each copy of the frame.
    com.hhst.youtubelite.ui.design.softenFrame(image.asAndroidBitmap())
    return com.hhst.youtubelite.ui.design.VideoFrost().apply {
        show(image, androidx.compose.ui.unit.IntRect(0, 0, widthPx, heightPx))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.brightVideo() {
    run {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF8FD3F4), Color(0xFFBFE6F2), Color(0xFF9AA7A8), Color(0xFF5E6B70))))
        // Buildings either side, a road down the middle.
        drawRect(Color(0xFFE8D9A8), Offset(0f, size.height * 0.18f), Size(size.width * 0.3f, size.height * 0.5f))
        drawRect(Color(0xFF2F6F8F), Offset(size.width * 0.05f, size.height * 0.3f), Size(size.width * 0.2f, size.height * 0.2f))
        drawRect(Color(0xFFD9B38C), Offset(size.width * 0.72f, size.height * 0.12f), Size(size.width * 0.28f, size.height * 0.55f))
        drawRect(Color(0xFFF4F4F4), Offset(size.width * 0.78f, size.height * 0.5f), Size(size.width * 0.14f, size.height * 0.12f))
        drawRect(Color(0xFF3B4347), Offset(0f, size.height * 0.68f), Size(size.width, size.height * 0.32f))
        drawRect(Color(0xFF1B1E20), Offset(size.width * 0.4f, size.height * 0.62f), Size(size.width * 0.22f, size.height * 0.2f))
    }
}

@Composable
private fun TvPlayerFrame(snapshot: PlaybackSnapshot, video: TvVideoState, showInfo: Boolean = true, focus: String? = null) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val frost = remember(constraints.maxWidth) { sampleFrost(constraints.maxWidth, constraints.maxHeight) }
        androidx.compose.runtime.CompositionLocalProvider(
            com.hhst.youtubelite.ui.design.LocalVideoFrost provides frost, LocalShownFocus provides focus) {
        BrightVideo()
        TvClock(dimmed = false, Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 48.dp), note = "ends 1:34 PM")
        Column(Modifier.align(Alignment.BottomCenter)) {
            PlayerStack(
                snapshot, { snapshot }, video, snapshot.title, snapshot.author,
                showInfo = showInfo, showLabels = true, onChannel = {}, onSubscribe = {},
                bar = { Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.Center) { ProgressBar(snapshot) } },
                buttons = {
                    PlayerButtons(
                        snapshot, video, canSkip = true, hasChat = false,
                        playButton = remember { FocusRequester() }, lastButton = remember { mutableStateOf<String?>(null) },
                        lastFocus = remember { FocusRequester() }, returnTo = null, returnFocus = remember { FocusRequester() },
                        onPanel = {}, onLike = {}, onDislike = {}, onPlayPause = {}, onPrevious = {}, onNext = {},
                        onLoop = {}, onDownload = {},
                    )
                },
            )
            // The top of the recommended row, as much as peeks in on the TV.
            Column(Modifier.fillMaxWidth().height(32.dp).background(Color.Black.copy(alpha = 0.94f))) {
                RelatedLabel()
                Row(Modifier.padding(start = SIDE_MARGIN), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(4) { Box(Modifier.width(200.dp).height(112.dp).background(Color(0xFF2A2A2A), RoundedCornerShape(10.dp))) }
                }
            }
        }
        }
    }
}

@PreviewTest
@Preview(name = "TV player, Speed focused", widthDp = 960, heightDp = 540)
@Composable
fun TvPlayerFocusScreenshot() = ScreenshotHost { TvTheme { TvPlayerFrame(TvSample, TvSampleVideo, focus = "Speed") } }

@PreviewTest
@Preview(name = "TV player bar", widthDp = 960, heightDp = 540)
@Composable
fun TvPlayerBarScreenshot() = ScreenshotHost { TvTheme { TvPlayerFrame(TvSample, TvSampleVideo) } }

@PreviewTest
@Preview(name = "TV player, no chapters, paused", widthDp = 960, heightDp = 540)
@Composable
fun TvPlayerPlainScreenshot() = ScreenshotHost {
    TvTheme {
        TvPlayerFrame(
            TvSample.copy(chapters = emptyList(), sponsorSegments = emptyList(), userWantsPlay = false, isPlaying = false,
                subtitleEnabled = false, positionMs = 5_000),
            TvSampleVideo.copy(subscribed = true, rating = com.hhst.youtubelite.watch.domain.VideoRating.Like),
        )
    }
}

@PreviewTest
@Preview(name = "TV bar at the start", widthDp = 960, heightDp = 120)
@Composable
fun TvPlayerBarStartScreenshot() = ScreenshotHost {
    TvTheme {
        Column(Modifier.fillMaxSize().background(Color(0xFF2E4A2A)).padding(start = 48.dp, end = 48.dp, top = 30.dp)) {
            val start = TvSample.copy(positionMs = 0, bufferedPositionMs = 60_000)
            ProgressBar(start)
            TimeRow { start }
            ProgressBar(start.copy(positionMs = start.durationMs), thick = true)
        }
    }
}
