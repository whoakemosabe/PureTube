package com.hhst.youtubelite.tv

import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.hhst.youtubelite.R
import com.hhst.youtubelite.core.compactCount
import com.hhst.youtubelite.player.engine.LoopMode
import com.hhst.youtubelite.player.engine.PlaybackApi
import com.hhst.youtubelite.player.engine.PlaybackSnapshot
import com.hhst.youtubelite.player.surface.PlayerUi
import com.hhst.youtubelite.shorts.data.ShortsPreloader
import com.hhst.youtubelite.shorts.domain.ShortsLimit
import com.hhst.youtubelite.shorts.presentation.limitLabel
import com.hhst.youtubelite.shorts.presentation.rememberShortsLimitReached
import com.hhst.youtubelite.shorts.presentation.shortCoverUrl
import com.hhst.youtubelite.tv.browse.TvCard
import com.hhst.youtubelite.ui.YoutubeThumb
import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.watch.chat.LiveChatUiState
import com.hhst.youtubelite.watch.domain.VideoRating
import kotlinx.coroutines.delay

/** What Shorts on the TV need beside the player: the daily limit and the read-ahead. */
internal class TvShortsExtras(val limit: ShortsLimit? = null, val preloader: ShortsPreloader? = null)

/** What a key does while the Short itself (not one of the buttons beside it) has focus. */
internal enum class ShortKey { Next, Previous, PlayPause, Actions, Channel, Forward, Rewind }

/**
 * Up and Down change Shorts, OK plays or pauses. A tap on Left or Right steps to the channel or
 * the buttons, which is only known once the key is let go: held down it seeks instead.
 */
internal fun shortKey(key: Key, down: Boolean, repeat: Int, seeking: Boolean): ShortKey? = when (key) {
    Key.DirectionDown, Key.ChannelDown, Key.PageDown, Key.MediaNext -> ShortKey.Next.takeIf { down && repeat == 0 }
    Key.DirectionUp, Key.ChannelUp, Key.PageUp, Key.MediaPrevious -> ShortKey.Previous.takeIf { down && repeat == 0 }
    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> ShortKey.PlayPause.takeIf { down && repeat == 0 }
    Key.DirectionRight -> if (down) ShortKey.Forward.takeIf { repeat > 0 } else ShortKey.Actions.takeIf { !seeking }
    Key.DirectionLeft -> if (down) ShortKey.Rewind.takeIf { repeat > 0 } else ShortKey.Channel.takeIf { !seeking }
    else -> null
}

/** The Short's width to height, kept to what the middle of the screen has room for. */
internal fun shortStageAspect(width: Int, height: Int): Float =
    if (width <= 0 || height <= 0) SHORT_ASPECT else (width.toFloat() / height).coerceIn(SHORT_ASPECT, MAX_STAGE_ASPECT)

/**
 * A Short on the TV: the video upright in the middle, what it is on the left and what you can do
 * with it on the right, as in YouTube's TV app.
 */
@Composable
internal fun TvShortsPlayer(
    card: TvCard,
    snapshot: PlaybackSnapshot,
    live: () -> PlaybackSnapshot,
    engine: PlaybackApi,
    player: TvPlayerSession,
    captions: TvCaptionStyleStore,
    extras: TvShortsExtras,
    /** The Shorts after this one, nearest first. */
    upcoming: () -> List<String>,
    /** Goes one Short on or back; false at the end of the list. */
    onMove: (forward: Boolean) -> Boolean,
    onSeen: () -> Unit,
    /** Hides this Short, or with true every Short from its channel, and moves on. */
    onHide: (channelId: String?, wholeChannel: Boolean) -> Unit,
    notice: String?,
    onNoticeDone: () -> Unit,
    onOpenChannel: (String) -> Unit,
    onDownload: (videoId: String, title: String, author: String?, artwork: String?) -> Unit,
    onStop: () -> Unit,
) {
    val loaded by player.video.state.collectAsStateWithLifecycle()
    // Until this Short's own page is in, the last one's likes and channel must not show under it.
    val video = loaded.takeIf { it.videoId == card.videoId } ?: TvVideoState(videoId = card.videoId)
    val sleep by player.sleep.collectAsStateWithLifecycle()
    val captionStyle by captions.style.collectAsStateWithLifecycle()
    val current = snapshot.videoId == card.videoId
    val stage = remember { FocusRequester() }
    val buttons = remember { ShortSpot.entries.associateWith { FocusRequester() } }
    var stageFocused by remember { mutableStateOf(false) }
    var lastSpot by remember { mutableStateOf<ShortSpot?>(null) }
    var panel by remember { mutableStateOf<TvPanel?>(null) }
    var panelOrigin by remember { mutableStateOf<TvPanel?>(null) }
    var settingsReturn by remember { mutableStateOf<String?>(null) }
    var statsVisible by remember { mutableStateOf(false) }
    var seeking by remember { mutableStateOf(false) }
    /** Which way the last move went, for the cover's slide. */
    var movedForward by remember { mutableStateOf(true) }
    var endNotice by remember { mutableStateOf<String?>(null) }
    var moves by remember { mutableIntStateOf(0) }

    val openPanel: (TvPanel?) -> Unit = { next ->
        if (panel == null) panelOrigin = next
        if (next in SETTINGS_CHILDREN) settingsReturn = next?.name
        if (next == null) settingsReturn = null
        panel = next
    }
    val move: (Boolean) -> Unit = { forward ->
        movedForward = forward
        if (onMove(forward)) {
            moves++
            endNotice = null
        } else if (forward) endNotice = "No more Shorts right now"
    }
    val (limitReached, keepWatching) = rememberShortsLimitReached(extras.limit, snapshot.isPlaying, engine::pause)

    val clockDimmed = LocalClockDimmed.current
    SideEffect { clockDimmed.value = snapshot.isPlaying && panel == null && !limitReached }
    DisposableEffect(Unit) {
        onDispose {
            clockDimmed.value = false
            extras.preloader?.cancel()
        }
    }

    // The screen opens on the Short; a closed panel gives focus back to the button that opened it.
    LaunchedEffect(panel, limitReached) {
        if (panel != null || limitReached) return@LaunchedEffect
        val spot = lastSpot?.takeIf { panelOrigin != null }
        panelOrigin = null
        if (spot == null || !requestFocusSoon(buttons.getValue(spot))) requestFocusSoon(stage)
    }
    val rendered = current && snapshot.hasRenderedVideoFrame
    LaunchedEffect(card.videoId, rendered) {
        if (!rendered) return@LaunchedEffect
        onSeen()
        // This one runs: now the ones behind it can have the connection.
        extras.preloader?.preloadAhead(upcoming())
    }
    // With auto-advance on, a Short that ends is followed by the next; otherwise it loops.
    LaunchedEffect(card.videoId, current && snapshot.ended) {
        if (current && snapshot.ended && snapshot.loopMode != LoopMode.LOOP_ONE && player.sleptOn != card.videoId) move(true)
    }
    LaunchedEffect(notice) { if (notice != null) { delay(SHORT_NOTICE_MS); onNoticeDone() } }
    LaunchedEffect(endNotice) { if (endNotice != null) { delay(SHORT_NOTICE_MS); endNotice = null } }
    LaunchedEffect(loaded.notice) { if (loaded.notice != null) { delay(SHORT_NOTICE_MS); player.video.clearNotice() } }

    BackHandler {
        val open = panel
        when {
            limitReached -> onStop()
            open == TvPanel.Comments && player.video.closeReplies() -> {}
            open != null -> openPanel(panelAfterBack(open, panelOrigin))
            !stageFocused -> runCatching { stage.requestFocus() }
            else -> onStop()
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).testTag("tv-shorts").onPreviewKeyEvent { event ->
            val down = event.type == KeyEventType.KeyDown
            if (limitReached) return@onPreviewKeyEvent false
            val pressed = down && event.nativeKeyEvent.repeatCount == 0
            when (event.key) {
                Key.MediaPlayPause -> { if (pressed) engine.playOrPause(); return@onPreviewKeyEvent true }
                Key.MediaPlay -> { if (pressed) engine.play(); return@onPreviewKeyEvent true }
                Key.MediaPause -> { if (pressed) engine.pause(); return@onPreviewKeyEvent true }
                Key.MediaFastForward -> { if (down) engine.seekRelative(SHORT_SEEK_MS); return@onPreviewKeyEvent true }
                Key.MediaRewind -> { if (down) engine.seekRelative(-SHORT_SEEK_MS); return@onPreviewKeyEvent true }
                Key.MediaStop -> { if (pressed) onStop(); return@onPreviewKeyEvent true }
                Key.MediaNext -> { if (pressed) move(true); return@onPreviewKeyEvent true }
                Key.MediaPrevious -> { if (pressed) move(false); return@onPreviewKeyEvent true }
                else -> Unit
            }
            if (!stageFocused || panel != null) return@onPreviewKeyEvent false
            if (event.key !in SHORT_STAGE_KEYS) return@onPreviewKeyEvent false
            when (shortKey(event.key, down, event.nativeKeyEvent.repeatCount, seeking)) {
                ShortKey.Next -> move(true)
                ShortKey.Previous -> move(false)
                // A failed Short tries again instead.
                ShortKey.PlayPause -> if (snapshot.error != null) engine.retry() else engine.playOrPause()
                ShortKey.Actions -> runCatching { buttons.getValue(ShortSpot.Like).requestFocus() }
                ShortKey.Channel -> runCatching { buttons.getValue(ShortSpot.Subscribe).requestFocus() }
                    .recoverCatching { buttons.getValue(ShortSpot.Channel).requestFocus() }
                ShortKey.Forward -> { seeking = true; engine.seekRelative(SHORT_SEEK_MS) }
                ShortKey.Rewind -> { seeking = true; engine.seekRelative(-SHORT_SEEK_MS) }
                null -> Unit
            }
            if (!down) seeking = false
            true
        },
    ) {
        ShortLayout(
            card = card, video = video, stageAspect = shortStageAspect(snapshot.videoWidth.takeIf { current } ?: 0, snapshot.videoHeight),
            buttons = buttons,
            onSpot = { lastSpot = it },
            onLeaveSide = { runCatching { stage.requestFocus() } },
            onLike = player.video::like,
            onDislike = player.video::dislike,
            onPanel = openPanel,
            onSubscribe = player.video::toggleSubscribe,
            onChannel = { (video.video?.channelId ?: card.ownerId)?.let(onOpenChannel) },
            hint = moves == 0,
            stage = {
                Box(Modifier.fillMaxSize().clipToBounds().focusRequester(stage).onFocusChanged { stageFocused = it.isFocused }.focusable()) {
                    val holder = remember { arrayOfNulls<SurfaceView>(1) }
                    VideoSurface(engine, holder, videoAspect(snapshot))
                    if (!rendered) ShortCover(card, movedForward)
                    TvCaptionLayer(live, captionStyle, lifted = false, side = 8.dp)
                    ShortStageStatus(snapshot, current, seeking, stringResource(snapshot.notice?.textRes() ?: R.string.app_name).takeIf { snapshot.notice != null })
                    if (current) Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 4.dp)) {
                        ShortProgress(live, thick = seeking)
                    }
                }
            },
        )
        if (statsVisible) StatsOverlay(live, Modifier.align(Alignment.TopStart).padding(32.dp))
        panel?.let { open ->
            PlayerPanel(
                open, panelOrigin, snapshot, video, sleep, engine, player, statsVisible, settingsReturn, LiveChatUiState(),
                captionStyle, captions::set,
                onStats = { statsVisible = !statsVisible; openPanel(null) },
                onPanel = openPanel,
                onOpenChannel = onOpenChannel,
                onDownload = {
                    card.videoId?.let { onDownload(it, video.video?.title ?: card.title, video.video?.channel ?: card.author, card.artwork) }
                    openPanel(null)
                },
                more = ShortMoreRows,
                onMore = { key ->
                    // The next Short takes over, so focus goes to it and not to this one's buttons.
                    lastSpot = null
                    openPanel(null)
                    movedForward = true
                    onHide(video.video?.channelId?.takeIf(String::isNotBlank) ?: card.ownerId, key == SHORT_BLOCK)
                },
            )
        }
        (loaded.notice ?: notice ?: endNotice)?.let {
            Text(it, color = TvColors.Text, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 32.dp)
                    .background(Color.Black.copy(alpha = 0.8f), TvSharp.Slab).padding(horizontal = 24.dp, vertical = 10.dp))
        }
        if (limitReached) ShortsLimitCard(extras.limit?.minutes ?: 0,
            onKeepWatching = { keepWatching(); engine.play() }, onLeave = onStop, Modifier.align(Alignment.Center))
    }
}

/** The places beside the Short that take focus. */
internal enum class ShortSpot { Channel, Subscribe, Like, Dislike, Comments, Save, More }

/** The three columns. The sides keep still while the Short changes, so the eye stays on the middle. */
@Composable
internal fun ShortLayout(
    card: TvCard,
    video: TvVideoState,
    stageAspect: Float,
    buttons: Map<ShortSpot, FocusRequester>,
    onSpot: (ShortSpot) -> Unit,
    onLeaveSide: () -> Unit,
    onLike: () -> Unit,
    onDislike: () -> Unit,
    onPanel: (TvPanel?) -> Unit,
    onSubscribe: () -> Unit,
    onChannel: () -> Unit,
    hint: Boolean,
    stage: @Composable () -> Unit,
) {
    val page = video.video
    fun Modifier.spot(spot: ShortSpot) = focusRequester(buttons.getValue(spot)).onFocusChanged { if (it.isFocused) onSpot(spot) }
    Row(Modifier.fillMaxSize()) {
        // Left: what it is, down by the bottom edge like every other video's details.
        Column(
            Modifier.weight(1f).fillMaxHeight().padding(start = 48.dp, end = 28.dp, bottom = 36.dp)
                // Right goes back to the Short from anywhere on this side.
                .sideKeys(back = Key.DirectionRight, onLeaveSide),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
        ) {
            Text(page?.title?.takeIf(String::isNotBlank) ?: card.title, style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Medium, color = TvColors.Text, maxLines = 5, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(page?.views, page?.age).filter(String::isNotBlank).joinToString("  •  ")
            if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodyMedium, color = TvColors.Muted, maxLines = 1)
            val channel = page?.channel?.takeIf(String::isNotBlank) ?: card.author.orEmpty()
            Row(verticalAlignment = Alignment.CenterVertically) {
                FrostAvatar(page?.avatar, channel, onChannel, Modifier.spot(ShortSpot.Channel).size(40.dp))
                Spacer(Modifier.width(12.dp))
                Text(channel, style = MaterialTheme.typography.titleSmall, color = TvColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (!page?.channelId.isNullOrBlank()) FrostPill(if (video.subscribed) "Subscribed" else "Subscribe", onSubscribe,
                Modifier.spot(ShortSpot.Subscribe), active = video.subscribed, bell = video.subscribed)
            if (hint) Text("Up and Down change Shorts. Hold Left or Right to seek.", style = MaterialTheme.typography.bodySmall, color = TvColors.Muted)
        }
        Box(Modifier.fillMaxHeight().width(SCREEN_HEIGHT * stageAspect)) { stage() }
        // Right: what you can do with it.
        Column(
            Modifier.weight(1f).fillMaxHeight().padding(start = 28.dp, end = 48.dp, bottom = 36.dp)
                .sideKeys(back = Key.DirectionLeft, onLeaveSide),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
        ) {
            val liked = video.rating == VideoRating.Like
            val disliked = video.rating == VideoRating.Dislike
            ShortAction(if (liked) AppIcon.LikeFilled else AppIcon.Like, "Like",
                video.votes?.likes?.let(::compactCount) ?: page?.likes?.takeIf(String::isNotBlank), onLike,
                Modifier.spot(ShortSpot.Like), active = liked, pop = liked)
            ShortAction(if (disliked) AppIcon.DislikeFilled else AppIcon.Dislike, "Dislike",
                video.votes?.dislikes?.let(::compactCount), onDislike,
                Modifier.spot(ShortSpot.Dislike), active = disliked, pop = disliked)
            ShortAction(AppIcon.Comment, "Comments", page?.commentCount?.takeIf(String::isNotBlank),
                { onPanel(TvPanel.Comments) }, Modifier.spot(ShortSpot.Comments))
            ShortAction(AppIcon.Bookmark, "Save", null, { onPanel(TvPanel.Save) }, Modifier.spot(ShortSpot.Save))
            ShortAction(AppIcon.More, "More", null, { onPanel(TvPanel.Settings) }, Modifier.spot(ShortSpot.More))
        }
    }
}

/** Leaves a side for the Short on [back]; the other three arrows stay within the side. */
private fun Modifier.sideKeys(back: Key, onLeave: () -> Unit): Modifier = onPreviewKeyEvent { event ->
    if (event.key != back) return@onPreviewKeyEvent false
    // On the release, so the same press isn't also read by the Short as a tap.
    if (event.type == KeyEventType.KeyUp) onLeave()
    true
}

/** An icon button with its count, or its name when there is none, beside it. */
@Composable
private fun ShortAction(icon: AppIcon, name: String, count: String?, onClick: () -> Unit, modifier: Modifier,
    active: Boolean = false, pop: Boolean? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FrostButton(icon, name, onClick, modifier, size = 48.dp, active = active, focusLabel = false, pop = pop)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(count ?: name, style = MaterialTheme.typography.titleSmall, color = TvColors.Text, maxLines = 1)
            if (count != null) Text(name, style = MaterialTheme.typography.bodySmall, color = TvColors.Muted, maxLines = 1)
        }
    }
}

/** The Short's own tall picture, sliding in the way you moved, until the video has a frame to show. */
@Composable
private fun ShortCover(card: TvCard, forward: Boolean) {
    val slide = remember(card.key) { Animatable(if (forward) 1f else -1f) }
    LaunchedEffect(card.key) { slide.animateTo(0f, tween(COVER_SLIDE_MS)) }
    YoutubeThumb(
        card.videoId?.let(::shortCoverUrl),
        Modifier.fillMaxSize().graphicsLayer { translationY = slide.value * size.height },
        contentScale = ContentScale.Fit,
        placeholderColor = Color.Black,
        fallbackUrl = card.artwork.takeIf { it.startsWith("https://") },
    )
}

/** Over the middle of the Short: loading, paused, where a seek is, or what went wrong. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.ShortStageStatus(
    snapshot: PlaybackSnapshot, current: Boolean, seeking: Boolean, notice: String?,
) {
    val problem = notice ?: snapshot.error?.takeIf { current }
    when {
        problem != null -> Column(
            Modifier.align(Alignment.Center).padding(16.dp).background(Color.Black.copy(alpha = 0.75f), TvSharp.Slab).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(problem, style = MaterialTheme.typography.bodyMedium, color = TvColors.Text)
            Text(if (notice != null) "Press Down for the next one." else "Press OK to try again, or Down for the next one.",
                style = MaterialTheme.typography.bodySmall, color = TvColors.Muted)
        }
        !current || snapshot.isBuffering -> com.hhst.youtubelite.ui.design.PuretubeLoader(
            Modifier.align(Alignment.Center).size(48.dp), color = TvColors.Text, strokeWidth = 4.dp)
        !snapshot.isPlaying && !snapshot.userWantsPlay && !seeking -> Box(
            Modifier.align(Alignment.Center).size(72.dp).background(Color.Black.copy(alpha = 0.55f), TvSharp.Slab),
            contentAlignment = Alignment.Center,
        ) { com.hhst.youtubelite.ui.design.AppIcon(AppIcon.Play, Modifier.size(34.dp), color = TvColors.Text) }
    }
}

@Composable
private fun ShortProgress(live: () -> PlaybackSnapshot, thick: Boolean) {
    val snapshot = live()
    Column {
        if (thick) Text("${PlayerUi.formatTime(snapshot.positionMs)} / ${PlayerUi.formatTime(snapshot.durationMs)}",
            style = MaterialTheme.typography.labelMedium, color = TvColors.Text,
            modifier = Modifier.background(Color.Black.copy(alpha = 0.6f), TvSharp.Control).padding(horizontal = 8.dp, vertical = 3.dp))
        ProgressBar(snapshot, thick)
    }
}

/** The daily limit's reminder. The Short is paused behind it. */
@Composable
internal fun ShortsLimitCard(minutes: Int, onKeepWatching: () -> Unit, onLeave: () -> Unit, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusSoon(focus) }
    Box(Modifier.fillMaxSize().background(TvMenu.Scrim))
    Column(modifier.widthIn(max = 460.dp).background(TvMenu.Panel, TvMenu.PanelShape).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.shorts_limit_title), style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold, color = TvColors.Text)
        Text(stringResource(R.string.shorts_limit_message, limitLabel(minutes)), style = MaterialTheme.typography.bodyLarge, color = TvColors.Muted)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FrostPill(stringResource(R.string.shorts_limit_leave), onLeave, Modifier.focusRequester(focus))
            FrostPill(stringResource(R.string.shorts_limit_keep), onKeepWatching)
        }
    }
}

internal const val SHORT_NOT_INTERESTED = "short_not_interested"
internal const val SHORT_BLOCK = "short_block"

/** What the More panel has for a Short, before the player's own settings. */
internal val ShortMoreRows = listOf(
    TvPanelRow(SHORT_NOT_INTERESTED, "Not interested", icon = AppIcon.Block),
    TvPanelRow(SHORT_BLOCK, "Don't recommend channel", icon = AppIcon.ChannelGrid),
    TvPanelRow(TvPanel.Description.name, "Description", icon = AppIcon.Info, opens = true),
)

private val SHORT_STAGE_KEYS = setOf(Key.DirectionDown, Key.DirectionUp, Key.DirectionLeft, Key.DirectionRight, Key.DirectionCenter,
    Key.Enter, Key.NumPadEnter, Key.ChannelDown, Key.ChannelUp, Key.PageDown, Key.PageUp)
private const val SHORT_ASPECT = 9f / 16f
private const val MAX_STAGE_ASPECT = 0.8f
/** A TV screen's height in dp; its width follows from it. */
private val SCREEN_HEIGHT = 540.dp
private const val SHORT_SEEK_MS = 2_000L
private const val SHORT_NOTICE_MS = 3_000L
private const val COVER_SLIDE_MS = 180
/** How many Shorts after this one are fetched ahead on a TV. */
internal const val TV_SHORTS_AHEAD = 2
