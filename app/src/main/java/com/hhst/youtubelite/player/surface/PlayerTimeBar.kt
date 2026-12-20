package com.hhst.youtubelite.player.surface

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.unit.dp
import com.hhst.youtubelite.R
import com.hhst.youtubelite.player.sponsor.SponsorBlockManager

/**
 * Position and buffered position arrive as [State]s and are read inside the
 * draw scope, so a 4 Hz playback tick only redraws the bar instead of
 * recomposing the caller's tree.
 *
 * The 48 dp hit area stays centered for the finger, but the visible track is
 * drawn halfway down the hit canvas. BottomBar overlaps the controls row with
 * the lower half, keeping the track close to the labels without a tall spacer.
 */
@Composable
fun PlayerTimeBar(
    positionState: State<Long>,
    bufferedPositionState: State<Long>,
    durationMs: Long,
    segments: List<SponsorBlockManager.Segment>,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** Target-time preview while dragging: non-null shows, null clears. */
    onPreview: (Long?) -> Unit = {},
    /** Drag released (gesture overlay hides even when the seek is a no-op). */
    onCommit: () -> Unit = {},
    chapterStarts: List<Long> = emptyList(),
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    // A short tap you can feel each time the drag crosses a seek step (a chapter, or a tenth).
    val tick = com.hhst.youtubelite.ui.design.rememberHapticAction(com.hhst.youtubelite.core.HapticsController.Event.GESTURE_THRESHOLD)
    val currentChapters by androidx.compose.runtime.rememberUpdatedState(chapterStarts)
    val timeBarDescription = stringResource(R.string.player_time_bar)
    val announcedFraction = PlayerUi.progressFraction(positionState.value, durationMs)
    // The played part and the thumb follow the accent colour (Settings > Accent colour).
    val played = com.hhst.youtubelite.ui.design.DesignTokens.Accent

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(PlayerUi.TIME_BAR_HIT_DP.dp)
            // Drawn offscreen so the chapter gaps cut clean through the bar, showing the video behind.
            .graphicsLayer(compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen)
            .semantics {
                contentDescription = timeBarDescription
                progressBarRangeInfo = ProgressBarRangeInfo(announcedFraction, 0f..1f)
                // TalkBack and switch access adjust the bar through SetProgress; the
                // seek lands directly, the drag preview stays a pointer-only path.
                if (durationMs > 0) setProgress { target ->
                    onSeek((target.coerceIn(0f, 1f) * durationMs).toLong())
                    true
                }
            }
            .pointerInput(durationMs) {
                if (durationMs <= 0L) return@pointerInput
                awaitEachGesture {
                    try {
                        val down = awaitFirstDown()
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        fun fractionOf(x: Float) = (x / width).coerceIn(0f, 1f)
                        dragging = true
                        dragFraction = fractionOf(down.position.x)
                        var step = seekStepIndex((dragFraction * durationMs).toLong(), durationMs, currentChapters)
                        // Preview follows the finger; the seek lands once on
                        // release — seeking per move event re-buffers.
                        onPreview((dragFraction * durationMs).toLong())
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.positionChanged()) {
                                dragFraction = fractionOf(change.position.x)
                                onPreview((dragFraction * durationMs).toLong())
                                val now = seekStepIndex((dragFraction * durationMs).toLong(), durationMs, currentChapters)
                                if (now != step) { step = now; tick() }
                                change.consume()
                            }
                            if (change.changedToUpIgnoreConsumed()) {
                                onSeek((dragFraction * durationMs).toLong())
                                break
                            }
                        }
                    } finally {
                        dragging = false
                        onPreview(null)
                        onCommit()
                    }
                }
            },
    ) {
        // Snapshot reads here are draw-scoped: a position tick invalidates
        // only this draw, not the surrounding composition.
        val positionMs = positionState.value
        val fraction = if (dragging) dragFraction else PlayerUi.progressFraction(positionMs, durationMs)
        val buffered = PlayerUi.bufferedFraction(bufferedPositionState.value, durationMs)

        // A hairline at rest that thickens while dragging, with rounded ends.
        val thickness = (if (dragging) PlayerUi.TIME_BAR_DRAG_THICKNESS_DP else PlayerUi.TIME_BAR_THICKNESS_DP).dp.toPx()
        val centerY = size.height / 2f
        val y = centerY - thickness / 2f
        val radius = androidx.compose.ui.geometry.CornerRadius(thickness / 2f)
        val barSize = Size(size.width, thickness)

        drawRoundRect(PlayerUi.Unplayed, topLeft = Offset(0f, y), size = barSize, cornerRadius = radius)
        drawRoundRect(
            PlayerUi.Buffered,
            topLeft = Offset(0f, y),
            size = Size(size.width * buffered, thickness),
            cornerRadius = radius,
        )
        drawRoundRect(
            played,
            topLeft = Offset(0f, y),
            size = Size(size.width * fraction, thickness),
            cornerRadius = radius,
        )
        // Markers last so they stay visible over played and unplayed regions.
        segments.forEach { segment ->
            val range = PlayerUi.segmentRange(segment.startMs, segment.endMs, durationMs,
                point = segment.category == "poi_highlight") ?: return@forEach
            val point = range.first == range.second
            val width = (if (point) 4.dp.toPx() else
                (size.width * (range.second - range.first)).coerceAtLeast(2f)).coerceAtMost(size.width)
            val startX = (size.width * range.first - if (point) width / 2f else 0f)
                .coerceIn(0f, (size.width - width).coerceAtLeast(0f))
            drawRect(
                PlayerUi.segmentColor(segment.category),
                topLeft = Offset(startX, y),
                size = Size(width, thickness),
            )
        }
        if (durationMs > 0) chapterStarts.distinct().filter { it > 0 && it < durationMs }.forEach { start ->
            val x = size.width * (start.toFloat() / durationMs)
            // A clear cut between chapters, as on YouTube; black was lost against the dark track.
            val gap = 3.dp.toPx()
            drawRect(androidx.compose.ui.graphics.Color.Black, Offset(x - gap / 2, y), Size(gap, thickness),
                blendMode = androidx.compose.ui.graphics.BlendMode.Clear)
        }
        if (dragging) {
            // While dragging, a white playhead line marks the spot on the thick bar.
            val lineW = 2.dp.toPx()
            val lineH = thickness + 10.dp.toPx()
            drawRoundRect(androidx.compose.ui.graphics.Color.White,
                topLeft = Offset(size.width * fraction - lineW / 2f, centerY - lineH / 2f),
                size = Size(lineW, lineH), cornerRadius = androidx.compose.ui.geometry.CornerRadius(lineW / 2f))
        } else {
            drawCircle(
                color = androidx.compose.ui.graphics.Color.White,
                radius = PlayerUi.TIME_BAR_THUMB_DP.dp.toPx() / 2f,
                center = Offset(size.width * fraction, centerY),
            )
        }
    }
}

/**
 * Which seek step [positionMs] is in, for the drag's haptic ticks: the chapter it falls in
 * when the video has chapters, else which tenth of the video.
 */
internal fun seekStepIndex(positionMs: Long, durationMs: Long, chapterStarts: List<Long>): Int {
    if (durationMs <= 0) return 0
    val starts = chapterStarts.filter { it in 1 until durationMs }
    return if (starts.isNotEmpty()) starts.count { it <= positionMs }
    else ((positionMs.coerceIn(0, durationMs) * 10) / durationMs).toInt().coerceAtMost(9)
}
