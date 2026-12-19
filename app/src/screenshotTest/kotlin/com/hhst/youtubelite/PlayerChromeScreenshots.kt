package com.hhst.youtubelite

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.hhst.youtubelite.extractor.Chapter
import com.hhst.youtubelite.player.GestureUi
import com.hhst.youtubelite.player.PlayerUiState
import com.hhst.youtubelite.player.sponsor.SponsorBlockManager
import com.hhst.youtubelite.player.surface.BottomBar
import com.hhst.youtubelite.player.surface.CenterControls
import com.hhst.youtubelite.player.surface.ControlScrims
import com.hhst.youtubelite.player.surface.GestureOverlays
import com.hhst.youtubelite.player.surface.PlayerChipActions
import com.hhst.youtubelite.player.surface.PlayerUi
import com.hhst.youtubelite.player.surface.TopBar

private val SampleState = PlayerUiState(
    title = "Building a tiny cabin in the woods, start to finish",
    author = "Northwood Builds",
    durationMs = 1_412_000,
    isPlaying = true, userWantsPlay = true, prepared = true, firstFrameRendered = true,
    hasNext = true, hasPrevious = true, speed = 1f, activeQuality = "1080p", videoHeight = 1080,
    subtitleEnabled = true,
    chapters = listOf(Chapter("Intro", 0), Chapter("Foundation", 140), Chapter("Framing the walls", 330),
        Chapter("Roof", 720), Chapter("Finishing", 1100)),
    sponsorSegments = listOf(SponsorBlockManager.Segment(60_000, 95_000, "sponsor")),
)

/** Stand-in video: a warm dusk gradient, so the glass and the white Play read as they do over a real frame. */
private val FakeFrame = Brush.verticalGradient(listOf(Color(0xFF3A4A5E), Color(0xFF8C6A4F), Color(0xFF2B2420)))

@Composable
private fun PlayerChrome(state: PlayerUiState, scrubbing: Boolean = false) = ScreenshotHost {
    run {
    val position = remember { mutableLongStateOf(if (scrubbing) 391_000 else 391_000) }
    val buffered = remember { mutableLongStateOf(520_000) }
    BoxWithConstraints(Modifier.fillMaxSize().background(FakeFrame)) {
        val frost = remember(constraints.maxWidth) { fakeFrost(constraints.maxWidth, constraints.maxHeight) }
        androidx.compose.runtime.CompositionLocalProvider(com.hhst.youtubelite.ui.design.LocalVideoFrost provides frost) {
        val heightDp = maxHeight.value
        val sizing = PlayerUi.chromeSizing(maxWidth.value, maxHeight.value)
        val chipRow = PlayerUi.showChipRow(state.fullscreen, maxWidth.value, PlayerUi.compactChrome(maxWidth.value, 1f, true))
        if (!scrubbing) ControlScrims()
        Box(Modifier.fillMaxSize().padding(horizontal = if (state.fullscreen) 16.dp else 0.dp)) {
            if (!scrubbing) TopBar(state, position, onBack = {}, onMore = {}, onSubtitle = {}, sizing = sizing,
                showTitle = true, showCaptions = false, onCast = {}, modifier = Modifier.align(Alignment.TopCenter))
            // As in the app: the middle buttons shrink to the room between the top bar and the bottom bar.
            val room = (heightDp - 56f - (if (chipRow) 112f else 96f))
            if (!scrubbing) CenterControls(state, onPlayPause = {}, modifier = Modifier.align(Alignment.Center)
                    .padding(bottom = if (chipRow) 0.dp else 40.dp),
                playSizeDp = room.coerceIn(48f, sizing.playDp.toFloat()).toInt(), skipSizeDp = minOf(sizing.skipDp, room.coerceAtLeast(48f).toInt()),
                iconSize = sizing.iconDp, gapDp = sizing.centerGapDp, docked = true)
            BottomBar(state, position, buffered, onSeek = {}, onFullscreen = {}, chapters = state.chapters,
                hasSegments = true, sizing = sizing, scrubbing = scrubbing, showChipRow = chipRow,
                chips = PlayerChipActions({}, {}, {}, {}, {}, {}, {}, menu = null, onDismissMenu = {},
                    commentsLabel = "1.2K", onComments = {}),
                modifier = Modifier.align(Alignment.BottomCenter))
        }
        if (scrubbing) GestureOverlays(remember { mutableStateOf<GestureUi?>(GestureUi.Scrub(391_000, 139_000)) },
            Modifier.fillMaxSize(), chapters = state.chapters)
        }
    }
    }
}

/** The stand-in video as the small copy the app takes of the real frame, for the frosted glass. */
private fun fakeFrost(widthPx: Int, heightPx: Int): com.hhst.youtubelite.ui.design.VideoFrost {
    val image = androidx.compose.ui.graphics.ImageBitmap(96, 54)
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(androidx.compose.ui.unit.Density(1f),
        androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(image),
        androidx.compose.ui.geometry.Size(96f, 54f)) { drawRect(FakeFrame) }
    return com.hhst.youtubelite.ui.design.VideoFrost().apply { show(image, androidx.compose.ui.unit.IntRect(0, 0, widthPx, heightPx)) }
}

@PreviewTest
@Preview(name = "Phone upright", widthDp = 390, heightDp = 219)
@Composable
fun PlayerChromePhoneScreenshot() = PlayerChrome(SampleState)

@PreviewTest
@Preview(name = "Phone sideways", widthDp = 844, heightDp = 390)
@Composable
fun PlayerChromeSidewaysScreenshot() = PlayerChrome(SampleState.copy(fullscreen = true))

@PreviewTest
@Preview(name = "Tablet", widthDp = 1280, heightDp = 720)
@Composable
fun PlayerChromeTabletScreenshot() = PlayerChrome(SampleState.copy(fullscreen = true))

@PreviewTest
@Preview(name = "Dragging", widthDp = 844, heightDp = 390)
@Composable
fun PlayerChromeDraggingScreenshot() = PlayerChrome(SampleState.copy(fullscreen = true), scrubbing = true)

// Skills review, 2026-12-19: a vertical video in upright fullscreen, and large text.
@PreviewTest
@Preview(name = "Upright fullscreen", widthDp = 411, heightDp = 731)
@Composable
fun PlayerChromeUprightFullscreenScreenshot() = PlayerChrome(SampleState.copy(fullscreen = true))

@PreviewTest
@Preview(name = "Sideways large text", widthDp = 844, heightDp = 390, fontScale = 1.5f)
@Composable
fun PlayerChromeLargeTextScreenshot() = PlayerChrome(SampleState.copy(fullscreen = true))
