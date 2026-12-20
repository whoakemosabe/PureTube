package com.hhst.youtubelite.player.surface

import androidx.compose.ui.platform.testTag

import androidx.compose.animation.AnimatedVisibility
import com.hhst.youtubelite.ui.design.AppMotion
import com.hhst.youtubelite.ui.design.LocalMotionScale
import com.hhst.youtubelite.ui.design.motionDuration
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.hhst.youtubelite.ui.components.AppTextButton as TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hhst.youtubelite.R
import com.hhst.youtubelite.extractor.Chapter
import com.hhst.youtubelite.player.PlayerUiState
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

private val ScrimTop = Brush.verticalGradient(
    listOf(PlayerUi.Scrim, Color.Transparent),
)
private val ScrimBottom = Brush.verticalGradient(
    listOf(Color.Transparent, PlayerUi.Scrim),
)

@Composable
fun PlayerIconButton(
    icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = PlayerUi.Icon,
    enabled: Boolean = true,
    iconSize: Int = PlayerUi.CHROME_ICON_DP,
    onLongClick: (() -> Unit)? = null,
    loading: Boolean = false,
    /** Set on a play/pause button: the glyph morphs between bars and triangle. */
    showPause: Boolean? = null,
) {
    val haptic = com.hhst.youtubelite.ui.design.rememberHapticAction()
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(PlayerUi.TOP_ACTION_DP.dp)
            .clip(CircleShape)
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(
                        enabled = enabled,
                        interactionSource = interaction,
                        indication = ripple(bounded = false, radius = 24.dp),
                        onClick = { haptic(); onClick() },
                        onLongClick = onLongClick,
                    )
                } else {
                    Modifier.clickable(
                        enabled = enabled,
                        interactionSource = interaction,
                        indication = ripple(bounded = false, radius = 24.dp),
                        onClick = { haptic(); onClick() },
                    )
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            PlaybackLoadingIndicator(Modifier.size(iconSize.dp), tint)
        } else if (showPause != null) {
            com.hhst.youtubelite.ui.design.PlayPauseGlyph(showPause, tint.copy(alpha = if (enabled) 0.92f else 0.35f),
                Modifier.size(iconSize.dp), contentDescription)
        } else Icon(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            tint = tint.copy(alpha = if (enabled) 0.92f else 0.35f),
            modifier = Modifier.size(iconSize.dp),
        )
    }
}

@Composable
internal fun PlaybackLoadingIndicator(modifier: Modifier = Modifier, color: Color = Color.White) {
    com.hhst.youtubelite.ui.design.PuretubeLoader(modifier, color, size = 36.dp, strokeWidth = 3.dp, testTag = "player-buffering")
}

@Composable
fun TopBar(
    state: PlayerUiState,
    positionState: State<Long>,
    onBack: () -> Unit,
    onMore: () -> Unit,
    onSubtitle: () -> Unit,
    modifier: Modifier = Modifier,
    menu: PlayerAnchorMenu? = null,
    onDismissMenu: () -> Unit = {},
    callbacks: PlayerSurfaceCallbacks? = null,
    onSubtitleStyle: () -> Unit = {},
    showAuthor: Boolean = true,
    sizing: PlayerUi.ChromeSizing = PlayerUi.CompactChromeSizing,
    showTitle: Boolean = com.hhst.youtubelite.ui.design.rememberShowPlayerTitle(),
    /** False when the chip row under the bar carries CC. */
    showCaptions: Boolean = true,
    onCast: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().testTag("player-topbar")
            .padding(start = 2.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayerIconButton(
            icon = R.drawable.ic_chevron_down,
            contentDescription = stringResource(R.string.navigate_back),
            onClick = onBack,
            iconSize = sizing.iconDp,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = PlayerUi.TITLE_PADDING_DP.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            if (showTitle) Text(
                text = state.title,
                style = PlayerUi.TitleStyle.copy(fontSize = (sizing.textSp + 2).sp,
                    lineHeight = (sizing.textSp + 8).sp),
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
            )
            state.author?.takeIf { showAuthor && showTitle }?.let { author ->
                Text(
                    text = author,
                    style = PlayerUi.AuthorStyle.copy(fontSize = (sizing.textSp - 2).sp,
                        lineHeight = (sizing.textSp + 4).sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            if (onCast != null) PlayerIconButton(
                icon = if (state.casting) R.drawable.ic_cast_connected else R.drawable.ic_cast,
                contentDescription = stringResource(R.string.cast),
                onClick = onCast,
                modifier = Modifier.width(40.dp).testTag("player-cast"),
                iconSize = (sizing.iconDp * 5 / 6).coerceAtLeast(20),
            )
            if (showCaptions) Box {
                // The same CC chip as the sideways chip row, red dot while captions show.
                GlassChip(
                    text = "CC",
                    description = stringResource(R.string.subtitles),
                    onClick = onSubtitle,
                    onLongClick = onSubtitleStyle,
                    onLongClickLabel = stringResource(R.string.subtitle_style),
                    stateDescription = stringResource(if (state.subtitleEnabled) R.string.settings_state_on else R.string.settings_state_off),
                    dot = state.subtitleEnabled,
                    textSp = sizing.textSp,
                    modifier = Modifier.padding(horizontal = 4.dp).testTag("player-topbar-cc"),
                )
                if (menu == PlayerAnchorMenu.Subtitles && callbacks != null) {
                    PlayerAnchorDropdown(
                        menu,
                        state,
                        positionState,
                        callbacks,
                        onDismissMenu,
                        onSubtitleStyle = {
                            onDismissMenu()
                            onSubtitleStyle()
                        },
                    )
                }
            }
            Box {
                PlayerIconButton(
                    icon = R.drawable.ic_settings,
                    contentDescription = stringResource(R.string.more_options),
                    onClick = onMore,
                    modifier = Modifier.width(40.dp),
                    iconSize = (sizing.iconDp * 5 / 6).coerceAtLeast(20),
                )
            }
        }
    }
}

@Composable
fun CenterControls(
    state: PlayerUiState,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier,
    playSizeDp: Int = PlayerUi.CENTER_PLAY_DP,
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    iconSize: Int = PlayerUi.CHROME_ICON_DP,
    skipSizeDp: Int = 48,
    gapDp: Int = 12,
    /** The sharp look: Previous and Next on squared frosted tiles either side of a wide Play in the accent colour. */
    docked: Boolean = false,
) {
    if (state.notice != null) return
    val dock = docked
    val accent = com.hhst.youtubelite.ui.design.DesignTokens.Accent
    // A pale accent (white, yellow) takes the dark glyph.
    val accentGlyph = if (accent.luminance() > 0.6f) PlayerUi.PlayGlyph else Color.White
    val action = PlayerUi.playPauseAction(state)
    // The docked Play is only outlined in the accent; it fills while pressed (or focused by a keyboard), so it
    // never looks picked when it isn't.
    val playTouch = remember { MutableInteractionSource() }
    val playPressed by playTouch.collectIsPressedAsState()
    val playFocused by playTouch.collectIsFocusedAsState()
    val playLit = playPressed || playFocused
    val playShape = if (dock) RoundedCornerShape((playSizeDp / 4).dp) else CircleShape
    val playGlyph = when {
        !dock -> PlayerUi.PlayGlyph
        playLit -> accentGlyph
        else -> Color.White
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (dock) com.hhst.youtubelite.ui.design.FrostedPane(RoundedCornerShape((skipSizeDp / 4).dp), Modifier.size(skipSizeDp.dp)) {
            PlayerIconButton(
                icon = R.drawable.ic_player_previous,
                contentDescription = stringResource(R.string.action_previous),
                onClick = onPrevious,
                enabled = state.hasPrevious,
                modifier = Modifier.size(skipSizeDp.dp),
                iconSize = iconSize,
            )
        } else PlayerIconButton(
            icon = R.drawable.ic_player_previous,
            contentDescription = stringResource(R.string.action_previous),
            onClick = onPrevious,
            enabled = state.hasPrevious,
            modifier = Modifier.size(skipSizeDp.dp).glassCircle(),
            iconSize = iconSize,
        )
        Box(
            modifier = Modifier
                .padding(horizontal = gapDp.dp)
                .size(width = if (dock) (playSizeDp * 1.35f).dp else playSizeDp.dp, height = playSizeDp.dp)
                .clip(playShape)
                // Docked: frosted glass in an accent outline, filled with the accent only while pressed.
                // Otherwise the solid white play button with a dark glyph.
                .then(
                    when {
                        !dock -> Modifier.background(PlayerUi.PlayFill)
                        playLit -> Modifier.background(accent)
                        else -> Modifier.background(com.hhst.youtubelite.ui.design.FrostPlain)
                            .border(2.dp, accent, playShape)
                    },
                )
                .testTag("player-play")
                .clickable(
                    interactionSource = playTouch,
                    indication = ripple(bounded = false, radius = (playSizeDp / 2).dp),
                    onClick = onPlayPause,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (action == PlayerUi.PlayPauseAction.Loading) {
                PlaybackLoadingIndicator(Modifier.size(minOf(36, playSizeDp - 16).dp), playGlyph)
            } else if (action == PlayerUi.PlayPauseAction.Play || action == PlayerUi.PlayPauseAction.Pause) {
                com.hhst.youtubelite.ui.design.PlayPauseGlyph(
                    showPause = action == PlayerUi.PlayPauseAction.Pause,
                    color = playGlyph,
                    modifier = Modifier.size((playSizeDp * 0.5f).dp),
                    contentDescription = stringResource(action.label),
                )
            } else {
                Icon(
                    painter = painterResource(action.playerIcon),
                    contentDescription = stringResource(action.label),
                    tint = playGlyph,
                    modifier = Modifier.size((playSizeDp * 0.5f).dp),
                )
            }
        }
        if (dock) com.hhst.youtubelite.ui.design.FrostedPane(RoundedCornerShape((skipSizeDp / 4).dp), Modifier.size(skipSizeDp.dp)) {
            PlayerIconButton(
                icon = R.drawable.ic_player_next,
                contentDescription = stringResource(R.string.action_next),
                onClick = onNext,
                enabled = state.hasNext,
                modifier = Modifier.size(skipSizeDp.dp),
                iconSize = iconSize,
            )
        } else PlayerIconButton(
            icon = R.drawable.ic_player_next,
            contentDescription = stringResource(R.string.action_next),
            onClick = onNext,
            enabled = state.hasNext,
            modifier = Modifier.size(skipSizeDp.dp).glassCircle(),
            iconSize = iconSize,
        )
    }
}

/** Frosted glass circle behind prev/next and the lock. */
internal fun Modifier.glassCircle(): Modifier = this.clip(CircleShape)
    .background(PlayerUi.GlassBg)
    .border(0.5.dp, PlayerUi.GlassStroke, CircleShape)

/**
 * Cinematic line: times sit at the ends of a hairline bar with the chapter name
 * centred above it. Under the bar, one dock of frosted glass holds the buttons: how
 * you watch on the left (CC, speed, quality), this video on the right (comments, loop,
 * queue, PiP, fullscreen). Play, Previous and Next stay in the middle of the picture
 * (Matt, 2026-12-19). An upright phone's small player keeps CC, speed and fullscreen.
 *
 * Position/buffered arrive as [State]s and are consumed only by the time bar
 * and the time labels, so 4 Hz playback ticks never recompose this bar.
 * [onTrackAnchor] reports the px distance from this bar's bottom edge to the
 * visible track center so overlays anchor to the measured track.
 */
@Composable
fun BottomBar(
    state: PlayerUiState,
    positionState: State<Long>,
    bufferedPositionState: State<Long>,
    onSeek: (Long) -> Unit,
    onFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
    chapters: List<Chapter> = emptyList(),
    hasSegments: Boolean = false,
    onOpenChapters: () -> Unit = {},
    callbacks: PlayerSurfaceCallbacks? = null,
    compact: Boolean = false,
    sizing: PlayerUi.ChromeSizing = PlayerUi.CompactChromeSizing,
    onTrackAnchor: (Int) -> Unit = {},
    scrubbing: Boolean = false,
    chips: PlayerChipActions? = null,
    /** The surface decides once (it also moves CC out of the top bar); null works it out here. */
    showChipRow: Boolean? = null,
) {
    val trackMeasurements = remember { IntArray(2) }
    val density = LocalDensity.current.density
    fun reportTrackAnchor() = onTrackAnchor((trackMeasurements[0] - trackMeasurements[1]).coerceAtLeast(0))
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widthDp = maxWidth.value
        // Upright phone: the dock keeps captions, speed and fullscreen; the rest is in Settings.
        val slim = !(showChipRow ?: PlayerUi.showChipRow(state.fullscreen, widthDp, compact))
        val chipRow = chips != null
        Column(Modifier.fillMaxWidth().onSizeChanged { trackMeasurements[0] = it.height; reportTrackAnchor() }) {
            // While dragging, the chapter names sit over their stretches of the bar, the one
            // under the thumb in white, so you can see where you'll land. Same 28 dp as the times.
            if (scrubbing && chapters.size > 1 && state.durationMs > 0) {
                ScrubChapterNames(chapters, state.durationMs, positionState,
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(28.dp).zIndex(1f))
            } else Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 28.dp)
                    // While dragging, the big centred time and chapter replace this row.
                    .graphicsLayer { alpha = if (scrubbing) 0f else 1f }
                    // The bar's touch area reaches up under this row; drawn on top, the chapter chip
                    // keeps its taps while plain text lets a drag through to the bar.
                    .zIndex(1f)
                    .testTag("player-times"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ElapsedText(positionState, state.isLive, sizing.textSp)
                Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    ChapterEntryChip(
                        chapters = chapters,
                        hasSegments = hasSegments,
                        positionState = positionState,
                        onOpen = onOpenChapters,
                        textSizeSp = (sizing.textSp - 2).coerceAtLeast(11),
                    )
                }
                RemainingText(positionState, state.durationMs, state.isLive, sizing.textSp)
            }
            // While dragging, the chapter names sit over their stretches of the bar, the one
            // under the thumb in white, so you can see where you'll land.
            PlayerTimeBar(
                positionState = positionState,
                bufferedPositionState = bufferedPositionState,
                durationMs = state.durationMs,
                segments = state.sponsorSegments,
                chapterStarts = state.chapters.map { it.startSeconds.toLong() * 1000 },
                onSeek = onSeek,
                onPreview = { target -> callbacks?.onTimeBarPreview(target) },
                onCommit = { callbacks?.onTimeBarCommit() },
                // With a chip row below, the bar shares the 48 dp slot's lower half with
                // it, so the track sits close to the chips. onGloballyPositioned must
                // precede the layout modifier: after it, size.height would be the full
                // 48 dp canvas.
                // The track sits tight under the times, as in the picked design: the 48 dp canvas is
                // pulled up by TIMES_TUCK_DP into the times row. With a chip row below, the bar also
                // gives up its lower half so the track sits close to the chips. onGloballyPositioned
                // must precede the layout modifier, so it sees the tucked size.
                modifier = Modifier.padding(horizontal = 8.dp).onGloballyPositioned { coords ->
                    val tuck = (PlayerUi.TIMES_TUCK_DP * density).roundToInt()
                    val full = if (chipRow) (coords.size.height + tuck) * 2 else (coords.size.height + tuck - (8 * density).roundToInt()) * 2
                    trackMeasurements[1] = coords.positionInParent().y.roundToInt() + full / 2 - tuck
                    reportTrackAnchor()
                }.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val tuck = PlayerUi.TIMES_TUCK_DP.dp.roundToPx()
                    // Without a chip row the track sits near the player's bottom edge, the lower
                    // touch area hanging over the video's edge as before.
                    val kept = if (chipRow) placeable.height / 2 else placeable.height / 2 + 8.dp.roundToPx()
                    layout(placeable.width, kept - tuck) { placeable.place(0, -tuck) }
                },
            )
            if (chips != null) {
                // Hidden while dragging so only the bar and the time stay on screen.
                com.hhst.youtubelite.ui.design.FrostedPane(
                    RoundedCornerShape(PlayerUi.DOCK_RADIUS_DP.dp),
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = if (slim) 6.dp else 8.dp, bottom = if (slim) 6.dp else 8.dp).height((if (slim) PlayerUi.DOCK_SLIM_DP else PlayerUi.DOCK_HEIGHT_DP).dp)
                        .graphicsLayer { alpha = if (scrubbing) 0f else 1f }.testTag("player-chip-row"),
                ) {
                    Box(Modifier.align(Alignment.CenterStart).padding(start = 4.dp)) {
                        PlayerValueChips(state, positionState, callbacks, chips, sizing, slim = slim)
                    }
                    Box(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)) {
                        PlayerVideoActions(state, chips, sizing, wide = LocalConfiguration.current.smallestScreenWidthDp >= 600,
                            narrow = slim || PlayerUi.narrowChipRow(widthDp), onFullscreen = onFullscreen, comments = !slim)
                    }
                }
            }
        }
    }
}

/** Chapter titles laid over the bar at their start points; the current one bold, the rest dimmed. */
@Composable
private fun ScrubChapterNames(chapters: List<Chapter>, durationMs: Long, positionState: State<Long>, modifier: Modifier) {
    val current by remember(chapters) {
        derivedStateOf { chapters.indexOfLast { it.startSeconds * 1000L <= positionState.value }.coerceAtLeast(0) }
    }
    Layout(
        modifier = modifier.testTag("player-scrub-chapters"),
        content = {
            chapters.forEachIndexed { i, chapter ->
                Text(chapter.title, color = Color.White.copy(alpha = if (i == current) 1f else 0.6f),
                    fontSize = 12.sp, fontWeight = if (i == current) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val starts = chapters.map { (it.startSeconds * 1000f / durationMs).coerceIn(0f, 1f) }
        val placeables = measurables.mapIndexed { i, m ->
            val from = (starts[i] * width).toInt()
            val to = ((starts.getOrNull(i + 1) ?: 1f) * width).toInt()
            m.measure(Constraints(maxWidth = (to - from - 6).coerceAtLeast(0)))
        }
        layout(width, constraints.maxHeight) {
            placeables.forEachIndexed { i, p ->
                p.place((starts[i] * width).toInt(), constraints.maxHeight - p.height)
            }
        }
    }
}

/** What the chip row can open; the surface owns the sheets and dialogs. */
class PlayerChipActions(
    val onCaptionsMenu: () -> Unit,
    val onCaptionStyle: () -> Unit,
    val onSpeed: () -> Unit,
    val onQuality: () -> Unit,
    val onLoop: () -> Unit,
    val onQueue: () -> Unit,
    val onPip: () -> Unit,
    val menu: PlayerAnchorMenu?,
    val onDismissMenu: () -> Unit,
    val commentsLabel: String? = null,
    val onComments: (() -> Unit)? = null,
)

@Composable
private fun PlayerValueChips(
    state: PlayerUiState,
    positionState: State<Long>,
    callbacks: PlayerSurfaceCallbacks?,
    chips: PlayerChipActions,
    sizing: PlayerUi.ChromeSizing,
    slim: Boolean = false,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(0.dp)) {
        Box {
            GlassChip(
                text = "CC",
                description = stringResource(R.string.subtitles),
                onClick = chips.onCaptionsMenu,
                onLongClick = chips.onCaptionStyle,
                onLongClickLabel = stringResource(R.string.subtitle_style),
                stateDescription = stringResource(if (state.subtitleEnabled) R.string.settings_state_on else R.string.settings_state_off),
                dot = state.subtitleEnabled,
                textSp = sizing.textSp,
                modifier = Modifier.testTag("player-chip-cc"), bare = true,
            )
            if (chips.menu == PlayerAnchorMenu.Subtitles && callbacks != null) {
                PlayerAnchorDropdown(chips.menu, state, positionState, callbacks, chips.onDismissMenu,
                    onSubtitleStyle = { chips.onDismissMenu(); chips.onCaptionStyle() })
            }
        }
        GlassChip(
            text = PlayerUi.chipSpeedLabel(state.speed),
            description = stringResource(R.string.info_playback_speed),
            onClick = chips.onSpeed,
            textSp = sizing.textSp,
            modifier = Modifier.testTag("player-chip-speed"), bare = true,
        )
        if (!slim) GlassChip(
            text = PlayerUi.chipQualityLabel(state.qualityLabel, state.activeQuality, state.videoHeight,
                stringResource(R.string.player_quality_auto)),
            description = stringResource(R.string.player_info_quality),
            onClick = chips.onQuality,
            textSp = sizing.textSp,
            modifier = Modifier.testTag("player-chip-quality"), bare = true,
        )
    }
}

@Composable
private fun PlayerVideoActions(
    state: PlayerUiState,
    chips: PlayerChipActions,
    sizing: PlayerUi.ChromeSizing,
    wide: Boolean,
    onFullscreen: () -> Unit,
    /** Upright fullscreen (vertical videos): loop and queue stay in Settings so the row fits. */
    narrow: Boolean = false,
    comments: Boolean = true,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        chips.onComments?.takeIf { comments }?.let { open ->
            GlassChip(
                text = chips.commentsLabel ?: stringResource(R.string.comments_title),
                description = stringResource(R.string.comments_title),
                onClick = open,
                textSp = sizing.textSp,
                leading = com.hhst.youtubelite.ui.design.AppIcon.Comment,
                modifier = Modifier.padding(end = 4.dp).testTag("player-chip-comments"), bare = true,
            )
        }
        if (!narrow) PlayerIconButton(
            icon = PlayerUi.loopIcon(state.loopMode),
            contentDescription = stringResource(PlayerUi.loopLabelRes(state.loopMode)),
            onClick = chips.onLoop,
            iconSize = sizing.iconDp,
            modifier = Modifier.testTag("player-loop"),
        )
        if (!narrow) PlayerIconButton(
            icon = R.drawable.ic_queue,
            contentDescription = stringResource(R.string.queue),
            onClick = chips.onQueue,
            iconSize = sizing.iconDp,
            modifier = Modifier.testTag("player-queue"),
        )
        if (wide && state.pipAvailable) PlayerIconButton(
            icon = R.drawable.ic_pip,
            contentDescription = stringResource(R.string.pip),
            onClick = chips.onPip,
            iconSize = sizing.iconDp,
            modifier = Modifier.testTag("player-pip"),
        )
        PlayerIconButton(
            icon = if (state.fullscreen) R.drawable.ic_fullscreen_exit else R.drawable.ic_fullscreen,
            contentDescription = stringResource(R.string.action_fullscreen),
            onClick = onFullscreen,
            iconSize = sizing.iconDp,
            modifier = Modifier.testTag("player-fullscreen"),
        )
    }
}

/** Frosted capsule: 32 dp tall inside a 48 dp touch target. Hold opens a quick list where offered. */
@Composable
internal fun GlassChip(
    text: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    /** Spoken state (captions on/off), so the red dot isn't the only signal. */
    stateDescription: String? = null,
    dot: Boolean = false,
    textSp: Int = PlayerUi.CHROME_TEXT_SP,
    leading: com.hhst.youtubelite.ui.design.AppIcon? = null,
    /** Inside the dock, which is the glass: just the words. */
    bare: Boolean = false,
) {
    val dock = bare
    val haptic = com.hhst.youtubelite.ui.design.rememberHapticAction()
    val shape = RoundedCornerShape(50)
    Box(
        modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "$description: $text"
                if (stateDescription != null) this.stateDescription = stateDescription
            }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = { haptic(); onClick() },
                onLongClick = onLongClick,
                onLongClickLabel = onLongClickLabel,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            (if (dock) Modifier.height(PlayerUi.CHIP_HEIGHT_DP.dp) else Modifier.height(PlayerUi.CHIP_HEIGHT_DP.dp).clip(shape)
                .background(PlayerUi.GlassBg)
                .border(0.5.dp, PlayerUi.GlassStroke, shape))
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) {
                com.hhst.youtubelite.ui.design.AppIcon(leading, Modifier.size(16.dp), color = Color.White)
                Spacer(Modifier.width(6.dp))
            }
            // The red "on" dot leads, as a recording light would.
            if (dot) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(PlayerUi.YtRed).testTag("player-chip-dot"))
                Spacer(Modifier.width(6.dp))
            }
            Text(text, color = Color.White, fontSize = (textSp - 1).sp, fontWeight = FontWeight.Medium, maxLines = 1,
                modifier = Modifier.clearAndSetSemantics {})
        }
    }
}

/** Isolated so position ticks stay inside this leaf. */
@Composable
private fun ElapsedText(positionState: State<Long>, isLive: Boolean, textSizeSp: Int) {
    Text(
        text = PlayerUi.formatTime(positionState.value),
        color = Color.White,
        fontSize = textSizeSp.sp,
        maxLines = 1,
        style = TimeStyle,
        modifier = Modifier.testTag("player-time-elapsed"),
    )
}

@Composable
private fun RemainingText(positionState: State<Long>, durationMs: Long, isLive: Boolean, textSizeSp: Int) {
    if (isLive) {
        Text(
            text = stringResource(R.string.player_live),
            color = PlayerUi.YtRed,
            fontSize = textSizeSp.sp,
            maxLines = 1,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.testTag("player-time-remaining"),
        )
    } else {
        Text(
            text = PlayerUi.remainingLabel(positionState.value, durationMs),
            color = Color.White.copy(alpha = 0.75f),
            fontSize = textSizeSp.sp,
            maxLines = 1,
            style = TimeStyle,
            modifier = Modifier.testTag("player-time-remaining"),
        )
    }
}

/** Tabular digits so the times don't jitter as they tick. */
private val TimeStyle = TextStyle(
    fontFeatureSettings = "tnum",
    shadow = androidx.compose.ui.graphics.Shadow(Color(0x66000000), blurRadius = 6f),
)

@Composable
fun ControlScrims(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(PlayerUi.GRADIENT_DP.dp)
                .align(Alignment.TopCenter)
                .background(ScrimTop),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(PlayerUi.GRADIENT_DP.dp)
                .align(Alignment.BottomCenter)
                .background(ScrimBottom),
        )
    }
}

/** Keeps the last non-null text so the exit fade doesn't collapse the pill; reads [hintState] here so hint writes recompose only this overlay. */
@Composable
fun HintOverlay(hintState: State<String?>, enabled: Boolean, modifier: Modifier = Modifier) {
    val hint = if (enabled) hintState.value else null
    var lastText by remember { mutableStateOf("") }
    SideEffect { if (hint != null) lastText = hint }
    AnimatedVisibility(
        visible = hint != null,
        enter = fadeIn(tween(motionDuration(AppMotion.ChromeInMs, LocalMotionScale.current))),
        exit = fadeOut(tween(motionDuration(AppMotion.ChromeOutMs, LocalMotionScale.current))),
        modifier = modifier,
    ) {
        Text(
            text = lastText,
            color = Color.White,
            fontSize = PlayerUi.HINT_TEXT_SP.sp,
            modifier = Modifier
                .background(PlayerUi.HintBg, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun CastStatusBanners(
    casting: Boolean,
    deviceName: String?,
    linkUrl: String?,
    linkConnected: Boolean,
    onCast: () -> Unit,
    onCloseLink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (casting) {
            Row(
                modifier = Modifier
                    .background(PlayerUi.HintBg, RoundedCornerShape(12.dp))
                    .clickable(onClick = onCast)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_cast),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(16.dp),
                )
                Text(
                    text = stringResource(R.string.casting_to, deviceName ?: ""),
                    color = Color.White,
                    fontSize = 12.sp,
                )
            }
        }
        // The link banner needs an actually connected receiver/browser (30 s liveness
        // window in the proxy), not merely an opened cast dialog; a Chromecast session
        // is a separate mode whose proxy serves the receiver, so no banner then.
        if (linkUrl != null && linkConnected && !casting) {
            Row(
                modifier = Modifier
                    .background(PlayerUi.HintBg, RoundedCornerShape(12.dp))
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_cast_link),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(16.dp),
                )
                Text(
                    text = stringResource(R.string.cast_link_banner),
                    color = Color.White,
                    fontSize = 12.sp,
                )
                PlayerIconButton(
                    icon = R.drawable.ic_close,
                    contentDescription = stringResource(R.string.cast_link_close),
                    onClick = onCloseLink,
                    modifier = Modifier.size(24.dp),
                    iconSize = 16,
                )
            }
        }
    }
}

@Composable
fun ErrorOverlay(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onDetails: (() -> Unit)? = null,
) {
    val title = stringResource(R.string.player_error)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
        if (message.isNotBlank() && !message.trim().equals(title.trim(), ignoreCase = true)) Text(
            text = message,
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        TextButton(onClick = onRetry) {
            Text(
                text = stringResource(R.string.retry),
                color = PlayerUi.YtRed,
                fontWeight = FontWeight.Medium,
            )
        }
        if (onDetails != null) TextButton(onClick = onDetails, modifier = Modifier.testTag("playback-error-details")) {
            Text(stringResource(R.string.info), color = Color.White)
        }
    }
}

/** Fullscreen-only lock control; never inside More. */
@Composable
fun LockAffordance(
    locked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Int = PlayerUi.CHROME_ICON_DP,
) {
    PlayerIconButton(
        icon = PlayerUi.lockIconRes(locked),
        contentDescription = stringResource(PlayerUi.lockContentDescriptionRes(locked)),
        onClick = onToggle,
        modifier = modifier.glassCircle(),
        iconSize = iconSize,
    )
}

/**
 * Compact in-app mini-player chrome: background tap toggles chrome, the center
 * restore button returns to watch; drags/pinches are claimed before child controls.
 */
@Composable
fun MiniPlayerChrome(
    state: PlayerUiState,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    onRestore: () -> Unit,
    onQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val playPauseAction = PlayerUi.playPauseAction(state)
    val handle = LocalMiniPlayerHandle.current
    val collapsedSide = handle?.collapsedSide
    val suppressControls = handle?.interacting == true || collapsedSide != null
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .then(if (handle != null) Modifier.miniPlayerInteract(handle) else Modifier),
    ) {
        if (collapsedSide != null) {
            Box(Modifier.align(if (collapsedSide == MiniPlayerLayout.CollapsedSide.LEFT) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft)
                .width(MiniPlayerLayout.COLLAPSED_PEEK_DP.dp).fillMaxHeight()
                .background(Color(0xE6303030))
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.action_expand_miniplayer),
                    onClick = { handle?.tap?.invoke() })
                .testTag("mini-expand"), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_chevron_right), stringResource(R.string.action_expand_miniplayer),
                    tint = Color.White, modifier = Modifier.size(24.dp)
                        .rotate(if (collapsedSide == MiniPlayerLayout.CollapsedSide.RIGHT) 180f else 0f))
            }
        }
        val gap = MiniPlayerLayout.controlGap(maxWidth.value.toInt(), screenWidthDp)
        AnimatedVisibility(
            visible = !suppressControls && (state.controlsVisible || playPauseAction == PlayerUi.PlayPauseAction.Loading),
            modifier = if (suppressControls) Modifier.clearAndSetSemantics {} else Modifier,
            enter = fadeIn(tween(motionDuration(AppMotion.ChromeInMs, LocalMotionScale.current))),
            exit = fadeOut(tween(motionDuration(AppMotion.ChromeOutMs, LocalMotionScale.current))),
        ) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(MiniPlayerLayout.SCRIM_COLOR)),
                )
                PlayerIconButton(
                    icon = R.drawable.ic_queue,
                    contentDescription = stringResource(R.string.queue),
                    onClick = onQueue,
                    enabled = !suppressControls,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .size(48.dp),
                    iconSize = 24,
                )
                PlayerIconButton(
                    icon = R.drawable.ic_close,
                    contentDescription = stringResource(R.string.close),
                    onClick = onClose,
                    enabled = !suppressControls,
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(48.dp),
                    iconSize = 24,
                )
                PlayerIconButton(
                    icon = R.drawable.ic_fullscreen,
                    contentDescription = stringResource(R.string.action_restore_watch),
                    onClick = onRestore,
                    enabled = !suppressControls,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(40.dp),
                    iconSize = 20,
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = (-4).dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerIconButton(
                        icon = R.drawable.ic_player_previous,
                        contentDescription = stringResource(R.string.action_previous),
                        onClick = onPrevious,
                        enabled = state.hasPrevious && !suppressControls,
                        modifier = Modifier.size(MiniPlayerLayout.CONTROL_SIDE_DP.dp),
                        iconSize = 20,
                    )
                    Spacer(Modifier.width(gap.dp))
                    PlayerIconButton(
                        icon = playPauseAction.playerIcon,
                        contentDescription = stringResource(playPauseAction.label),
                        loading = playPauseAction == PlayerUi.PlayPauseAction.Loading,
                        showPause = when (playPauseAction) {
                            PlayerUi.PlayPauseAction.Pause -> true
                            PlayerUi.PlayPauseAction.Play -> false
                            else -> null
                        },
                        onClick = onPlayPause,
                        enabled = !suppressControls,
                        modifier = Modifier.size(MiniPlayerLayout.CONTROL_PLAY_DP.dp),
                        iconSize = 24,
                    )
                    Spacer(Modifier.width(gap.dp))
                    PlayerIconButton(
                        icon = R.drawable.ic_player_next,
                        contentDescription = stringResource(R.string.action_next),
                        onClick = onNext,
                        enabled = state.hasNext && !suppressControls,
                        modifier = Modifier.size(MiniPlayerLayout.CONTROL_SIDE_DP.dp),
                        iconSize = 20,
                    )
                }
            }
        }
    }
}

@Composable
private fun Modifier.miniPlayerInteract(handle: MiniPlayerHandle): Modifier {
    // The chrome moves with the window, so its local coordinates are a moving
    // frame: deltas measured in it shrink to half the finger distance while
    // dragging. Anchor drags and pinches in the window frame instead.
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    fun rootPos(change: PointerInputChange): Offset {
        val windowOrigin = coords?.localToWindow(Offset.Zero) ?: Offset.Zero
        return change.position + windowOrigin
    }

    return this
        .onGloballyPositioned { coords = it }
        .pointerInput(handle) {
            awaitEachGesture {
                try {
                // Initial pass observes button presses and takes ownership as
                // soon as movement crosses slop, before any child handles it.
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                handle.begin()
                val slop = viewConfiguration.touchSlop
                var dragging = false
                var pinching = false
                var pinchStartDist = 0f
                // True when the final up stayed unconsumed (no mini control
                // handled the tap) — only then it counts as a background tap.
                var backgroundTap = false
                val start = rootPos(down)
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.any { it.isConsumed }) {
                        handle.cancel()
                        return@awaitEachGesture
                    }
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.size >= 2) {
                        val p0 = rootPos(pressed[0])
                        val p1 = rootPos(pressed[1])
                        val dist = hypot(
                            (p0.x - p1.x).toDouble(),
                            (p0.y - p1.y).toDouble(),
                        ).toFloat()
                        if (pinchStartDist <= 0f) pinchStartDist = dist
                        if (dist > 0f && pinchStartDist > 0f &&
                            (pinching || abs(dist - pinchStartDist) > slop)) {
                            pinching = true
                            handle.interacting = true
                            dragging = false
                            pressed.forEach { it.consume() }
                            handle.pinchScale(dist / pinchStartDist)
                        }
                    } else if (pressed.isNotEmpty() && !pinching) {
                        val current = rootPos(pressed[0])
                        val delta = current - start
                        if (!dragging && (abs(delta.x) > slop || abs(delta.y) > slop)) {
                            dragging = true
                            handle.interacting = true
                        }
                        if (dragging) {
                            pressed[0].consume()
                            handle.dragFromStart(delta.x, delta.y)
                        }
                    }
                    // Consume UP too, even with no position change: a drag
                    // release must never click a control beneath the finger.
                    if (dragging || pinching) event.changes.forEach { it.consume() }
                    // Children handle ordinary taps in Main before the parent
                    // decides whether an unhandled tap toggles the chrome.
                    val mainEvent = awaitPointerEvent(PointerEventPass.Main)
                    backgroundTap = mainEvent.changes.none { it.isConsumed }
                } while (event.changes.any { it.pressed })
                when {
                    dragging || pinching -> {
                        if (dragging && !pinching) handle.release() else handle.end(true)
                    }
                    backgroundTap -> {
                        handle.end(false)
                        handle.tap()
                    }
                    else -> handle.end(false)
                }
                } catch (cancelled: CancellationException) {
                    handle.cancel()
                    throw cancelled
                }
            }
        }
}
