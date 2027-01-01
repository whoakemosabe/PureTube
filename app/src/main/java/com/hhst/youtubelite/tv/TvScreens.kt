package com.hhst.youtubelite.tv

import androidx.compose.foundation.layout.heightIn
import com.hhst.youtubelite.core.compactCount
import com.hhst.youtubelite.tv.browse.okPress
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import com.hhst.youtubelite.extractor.descriptionChapters
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.hhst.youtubelite.R
import com.hhst.youtubelite.player.engine.PlaybackApi
import com.hhst.youtubelite.player.engine.PlaybackSnapshot
import com.hhst.youtubelite.player.engine.PlaybackDiagnostics
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.draw.alpha
import com.hhst.youtubelite.player.SleepChoice
import com.hhst.youtubelite.player.surface.PlayerUi
import com.hhst.youtubelite.player.surface.SubtitleStyle
import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.ui.design.Artwork
import com.hhst.youtubelite.watch.domain.VideoRating
import com.hhst.youtubelite.tv.browse.RelatedRow
import com.hhst.youtubelite.tv.browse.TvBrowse
import com.hhst.youtubelite.tv.browse.TvBrowseModels
import com.hhst.youtubelite.tv.browse.TvCard
import com.hhst.youtubelite.tv.browse.TvListModel
import com.hhst.youtubelite.tv.browse.TvPage
import com.hhst.youtubelite.tv.browse.RepositoryTvBrowseSource
import com.hhst.youtubelite.tv.browse.TvSettingsStore
import com.hhst.youtubelite.diagnostics.AppLog
import com.hhst.youtubelite.extension.PreferenceKeys
import com.hhst.youtubelite.watch.chat.LiveChatUiState
import com.hhst.youtubelite.watch.chat.LiveChatViewModel
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
internal fun TvApp(receiver: TvReceiver, engine: PlaybackApi, browse: TvBrowseModels, player: TvPlayerSession,
    account: String?, accountPhoto: String?, settings: TvSettingsStore, version: String, chat: LiveChatViewModel,
    captions: TvCaptionStyleStore,
    accounts: com.hhst.youtubelite.tv.browse.TvAccounts,
    onAccount: (com.hhst.youtubelite.tv.browse.TvAccountPick) -> Unit,
    onSignOut: () -> Unit, openSignIn: () -> TvSignInSession, onOpenDownloads: () -> Unit,
    onDownload: (videoId: String, title: String, author: String?, artwork: String?) -> Unit, onExit: () -> Unit,
    shorts: TvShortsExtras = TvShortsExtras()) {
    var signingIn by remember { mutableStateOf(false) }
    // The player reads position (four times a second) only where it shows it; everything
    // else sees a copy without it, so the whole overlay doesn't redraw on every tick.
    val snapshotState = receiver.snapshot.collectAsStateWithLifecycle()
    val snapshot by remember { derivedStateOf(structuralEqualityPolicy()) { withoutPosition(snapshotState.value) } }
    val live: () -> PlaybackSnapshot = remember { { snapshotState.value } }
    val link by receiver.server.state.collectAsStateWithLifecycle()
    val nowPlaying by receiver.nowPlaying.collectAsStateWithLifecycle()
    val values by settings.values.collectAsStateWithLifecycle()
    /** The list the current video was started from, when it plays in order (a playlist, or Shorts). */
    var queue by remember { mutableStateOf<List<TvCard>>(emptyList()) }
    /** The paged list behind [queue], so a long playlist keeps reading pages as it plays. */
    var queueSource by remember { mutableStateOf<TvListModel?>(null) }
    var queueShorts by remember { mutableStateOf(false) }
    /** Cards put first with "Play next" from a tile's menu. */
    var playNext by remember { mutableStateOf<List<TvCard>>(emptyList()) }
    val play: (TvCard, List<TvCard>) -> Unit = { card, list ->
        queue = playQueue(card, list)
        queueSource = browse.sourceOf(list).takeIf { queue.isNotEmpty() }
        queueShorts = card.short
        playNext = playNext.filterNot { it.videoId == card.videoId }
        // OK on a tile whose preview plays carries on from the preview's spot.
        card.videoId?.let { receiver.playLocal(it, card.title, card.author, com.hhst.youtubelite.preview.FeedPreview.startFor(it), short = card.short) }
    }
    /** Another Short of the same list: the list and its pages stay as they are. */
    val playShort: (TvCard) -> Unit = { card ->
        card.videoId?.let {
            shorts.preloader?.select(it)
            receiver.playLocal(it, card.title, card.author, short = true)
        }
    }
    val currentQueue: () -> List<TvCard> = {
        queueSource?.state?.value?.cards?.let { cards -> playQueue(cards.firstOrNull { it.short == queueShorts } ?: return@let null, cards) }
            ?.takeIf { it.isNotEmpty() } ?: queue
    }
    Box(Modifier.fillMaxSize().background(TvColors.Background)) {
        val videoId = snapshot.videoId
        if (videoId != null) {
            // A phone that is only connected doesn't pick what follows a video chosen on the TV.
            val hasPhone = phoneLeads(link.connectedPhone, nowPlaying)
            val related = browse.related(videoId)
            // Hide recommended videos hides the row; autoplay has its own switch.
            val relatedRow = if (values[PreferenceKeys.ENABLE_HIDE_RELATED] == true) NO_RELATED else related
            val relatedState by related.state.collectAsStateWithLifecycle()
            val following: (Boolean) -> TvCard? = { forward ->
                val list = currentQueue()
                val index = list.indexOfFirst { it.videoId == videoId }
                list.getOrNull(if (forward) index + 1 else index - 1).takeIf { index >= 0 }
            }
            LaunchedEffect(videoId) { player.video.load(videoId) }
            val shortCard = if (queueShorts) currentQueue().firstOrNull { it.videoId == videoId } else null
            // The next video comes from here even when the overlay (and its row) never opened.
            // One lost answer used to leave the video with nothing after it, so it asks again.
            LaunchedEffect(related, snapshot.ended) { if (shortCard == null) related.loadUntilRead() }
            // Near the end of what's loaded of a playlist or Shorts, read its next page.
            LaunchedEffect(videoId, queueSource) {
                val list = currentQueue()
                val index = list.indexOfFirst { it.videoId == videoId }
                if (index >= 0 && index >= list.size - QUEUE_PREFETCH) queueSource?.loadMore()
            }
            // Watching on the TV alone, the next video follows, like YouTube's autoplay: a
            // "Play next" pick, the next one in the playlist or Shorts, else the top recommendation.
            val autoplay = shortCard == null && !hasPhone && player.sleptOn != videoId && values[PreferenceKeys.ENABLE_AUTOPLAY] != false
            // The Up next card comes in over the last seconds of the video, as on YouTube TV,
            // not only once it has ended. The sleep timer's "End of video" stops there instead.
            val nearEnd by remember { derivedStateOf { upNextLead(snapshotState.value) } }
            val sleep by player.sleep.collectAsStateWithLifecycle()
            val leadIn = nearEnd && sleep != SleepChoice.EndOfVideo
            val nextUp = if (!(snapshot.ended || leadIn) || !autoplay) null else
                playNext.firstOrNull() ?: following(true)
                    ?: nextRecommended(relatedState.cards, videoId)
            // One line per finished video saying what follows it, or why nothing does.
            LaunchedEffect(videoId, snapshot.ended) {
                if (snapshot.ended && shortCard == null) AppLog.event(AppLog.Category.PLAYER, "autoplay", mapOf(
                    "setting" to (values[PreferenceKeys.ENABLE_AUTOPLAY] != false), "phone_leads" to hasPhone,
                    "slept" to (player.sleptOn == videoId), "loop" to snapshot.loopMode.name, "next" to (nextUp != null),
                    "related" to relatedState.cards.size, "related_failed" to relatedState.failed))
            }
            // About 20 s before the end, get the next video's streams so it starts at once.
            if (autoplay) LaunchedEffect(videoId) {
                androidx.compose.runtime.snapshotFlow { live().let { it.durationMs > 0 && it.durationMs - it.positionMs in 1..WARM_NEXT_MS } }
                    .first { it }
                val next = playNext.firstOrNull() ?: following(true)
                    ?: nextRecommended(related.state.value.cards, videoId)
                TvWarmup.now(next?.videoId)
            }
            if (shortCard != null) {
                val browseNotice by browse.notice.collectAsStateWithLifecycle()
                TvShortsPlayer(
                    shortCard, snapshot, live, engine, player, captions, shorts,
                    upcoming = {
                        val list = currentQueue()
                        list.drop(list.indexOfFirst { it.videoId == videoId } + 1).take(TV_SHORTS_AHEAD).mapNotNull(TvCard::videoId)
                    },
                    onMove = { forward ->
                        // "Play next" picks come first, whatever they are.
                        val picked = playNext.firstOrNull()?.takeIf { forward }
                        val next = following(forward)
                        when {
                            picked != null -> play(picked, if (picked.short) listOf(picked) + currentQueue() else emptyList())
                            next != null -> playShort(next)
                            else -> queueSource?.loadMore()
                        }
                        picked != null || next != null
                    },
                    onSeen = { browse.shortSeen(videoId) },
                    onHide = { channelId, wholeChannel ->
                        val gone: (TvCard) -> Boolean = { it.videoId == videoId || (wholeChannel && channelId != null && it.ownerId == channelId) }
                        val list = currentQueue()
                        val index = list.indexOfFirst { it.videoId == videoId }
                        val next = list.drop(index + 1).firstOrNull { !gone(it) } ?: list.take(index.coerceAtLeast(0)).lastOrNull { !gone(it) }
                        if (next != null) playShort(next) else receiver.stopPlayback()
                        queue = queue.filterNot(gone)
                        browse.hideShort(shortCard, channelId, wholeChannel)
                    },
                    notice = browseNotice,
                    onNoticeDone = browse::clearNotice,
                    onOpenChannel = { channelId ->
                        if (channelId.isNotBlank()) {
                            receiver.stopPlayback()
                            browse.openChannel(channelId)
                        }
                    },
                    onDownload = onDownload,
                    onStop = receiver::stopPlayback,
                )
            } else PlayerScreen(
                snapshot, live, nowPlaying, engine, player, chat, captions,
                canSkip = hasPhone || currentQueue().isNotEmpty() || playNext.isNotEmpty(),
                related = relatedRow,
                nextUp = nextUp,
                remainingMs = { live().let { if (it.ended) null else (it.durationMs - it.positionMs).coerceAtLeast(0L) } },
                waitingForNext = snapshot.ended && autoplay && nextUp == null && relatedState.loading,
                onPlayNext = { card -> play(card, if (card in playNext) emptyList() else currentQueue()) },
                onSkip = { forward ->
                    when {
                        hasPhone -> receiver.skip(forward)
                        forward && playNext.isNotEmpty() -> play(playNext.first(), emptyList())
                        else -> following(forward)?.let { play(it, currentQueue()) }
                    }
                },
                onPlayCard = play,
                onOpenChannel = { channelId ->
                    // Only leave the video for a channel that exists; before the page loads there's none.
                    if (channelId.isNotBlank()) {
                        receiver.stopPlayback()
                        browse.openChannel(channelId)
                    }
                },
                onDownload = onDownload,
                onStop = receiver::stopPlayback,
            )
        } else if (signingIn) {
            TvSignInScreen(openSignIn, onClose = { signingIn = false })
        } else {
            // The focused tile plays a silent preview after a moment, like Google TV's home screen.
            com.hhst.youtubelite.preview.FeedPreviewHost(focusDriven = true) {
                TvBrowse(browse, link, account, accountPhoto, settings, version, accounts, onAccount, onPlay = play,
                    onPlayNext = { card -> playNext = playNext + card },
                    onForgetPhones = receiver.server::forgetPhones,
                    onSignOut = onSignOut, onSignIn = { signingIn = true }, onOpenDownloads = onOpenDownloads,
                    onDownload = onDownload, onExit = onExit)
            }
            // A newer Puretube: the panel with what's new pops up over Home (Matt wants this, not a bar, on the TV).
            if (tvUpdateWaiting()) TvUpdatePanel()
        }
        // Idle with nothing playing (browsing, or a paused video): Home's pictures fill the
        // screen. Not over the sign-in code, which waits for a phone for minutes on end.
        val playing = snapshot.isPlaying || (snapshot.videoId != null && snapshot.userWantsPlay && !snapshot.ended)
        TvScreensaverHost(
            enabled = values[PreferenceKeys.TV_SCREENSAVER] != false,
            allowed = !playing && !signingIn,
            dataSaver = values[PreferenceKeys.DATA_SAVER] == true,
            cards = { browse.list(com.hhst.youtubelite.tv.browse.TvSection.Home).state.value.cards },
            // OK on a picture: that video plays, followed by its recommendations.
            onPlay = { card -> play(card, emptyList()) },
        )
    }
}

/** Whether the connected phone started this video, and so picks the next one. */
internal fun phoneLeads(connectedPhone: String?, nowPlaying: TvNowPlaying?): Boolean =
    connectedPhone != null && nowPlaying?.fromPhone == true

/** The top recommendation that can follow [videoId]; a members-only video would stop there with a notice. */
internal fun nextRecommended(cards: List<TvCard>, videoId: String): TvCard? =
    cards.firstOrNull { it.videoId != null && it.videoId != videoId && !it.membersOnly }

/** The snapshot without the fields that change on every tick, for screens that don't show them. */
internal fun withoutPosition(snapshot: PlaybackSnapshot): PlaybackSnapshot =
    snapshot.copy(positionMs = 0L, bufferedPositionMs = 0L, diagnostics = PlaybackDiagnostics(), discontinuityEpoch = 0L,
        subtitleCues = emptyList())

/** Playlists and Shorts play in order; anything else is followed by its recommendations. */
internal fun playQueue(card: TvCard, list: List<TvCard>): List<TvCard> = when {
    // On its own (from a tile's menu) a Short is a list of one.
    card.short -> list.filter { it.short && it.videoId != null }.ifEmpty { listOf(card) }
    list.isNotEmpty() && list.all { it.key.startsWith(RepositoryTvBrowseSource.ENTRY_PREFIX) } -> list.filter { it.videoId != null }
    else -> emptyList()
}

/** The recommended row when Hide recommended videos is on: never any tiles. */
private val NO_RELATED by lazy {
    TvListModel(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main.immediate)) { TvPage(emptyList()) }
}

@Composable
private fun PlayerScreen(
    snapshot: PlaybackSnapshot,
    live: () -> PlaybackSnapshot,
    nowPlaying: TvNowPlaying?,
    engine: PlaybackApi,
    player: TvPlayerSession,
    chat: LiveChatViewModel,
    captions: TvCaptionStyleStore,
    canSkip: Boolean,
    related: TvListModel,
    nextUp: TvCard?,
    /** Time left in the video; null once it has ended. */
    remainingMs: () -> Long?,
    waitingForNext: Boolean,
    onPlayNext: (TvCard) -> Unit,
    onSkip: (Boolean) -> Unit,
    onPlayCard: (TvCard, List<TvCard>) -> Unit,
    onOpenChannel: (String) -> Unit,
    onDownload: (videoId: String, title: String, author: String?, artwork: String?) -> Unit,
    onStop: () -> Unit,
) {
    val video by player.video.state.collectAsStateWithLifecycle()
    // No chapters from the player (it happens): read them from the description instead,
    // as YouTube does, so the bar still splits into its parts.
    val watchPage = video.video?.takeIf { it.id == snapshot.videoId }
    val fallbackChapters = remember(watchPage?.id, watchPage?.description) { descriptionChapters(watchPage?.description.orEmpty()) }
    @Suppress("NAME_SHADOWING") val snapshot = withChapters(snapshot, fallbackChapters)
    @Suppress("NAME_SHADOWING") val live: () -> PlaybackSnapshot = remember(live, fallbackChapters) { { withChapters(live(), fallbackChapters) } }
    val chatState by chat.uiState.collectAsStateWithLifecycle()
    val sleep by player.sleep.collectAsStateWithLifecycle()
    val captionStyle by captions.style.collectAsStateWithLifecycle()
    var panel by remember { mutableStateOf<TvPanel?>(null) }
    /** The settings row last opened, so going back lands on it again. */
    var settingsReturn by remember { mutableStateOf<String?>(null) }
    /**
     * The panel a player button opened. Back from it (or from what it led to) ends on that
     * button, and a list opened straight from its own button (Quality, Speed, Captions) closes
     * back to the player instead of going through Settings.
     */
    var panelOrigin by remember { mutableStateOf<TvPanel?>(null) }
    val openPanel: (TvPanel?) -> Unit = { next ->
        if (panel == null) panelOrigin = next
        if (next in SETTINGS_CHILDREN) settingsReturn = next?.name
        if (next == null) settingsReturn = null
        panel = next
    }
    var controlsVisible by remember { mutableStateOf(true) }
    var statsVisible by remember { mutableStateOf(false) }
    // The clock dims while the video plays with nothing over it, and comes back with the controls.
    val clockDimmed = LocalClockDimmed.current
    androidx.compose.runtime.SideEffect { clockDimmed.value = !controlsVisible && panel == null }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { clockDimmed.value = false } }
    // Any key press restarts the hide timer.
    var activity by remember { mutableIntStateOf(0) }
    val screenFocus = remember { FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val playFocus = remember { FocusRequester() }
    val returnFocus = remember { FocusRequester() }
    /** The player button pressed last, which takes focus when the controls come back. */
    val lastButton = remember { mutableStateOf<String?>(null) }
    val lastFocus = remember { FocusRequester() }
    /** True while focus sits on the screen itself and not on a control, a panel row or a card. */
    var screenFocused by remember { mutableStateOf(false) }
    /** The key that brought the controls up; its release must not also press what got focus. */
    var swallowRelease by remember { mutableStateOf<Key?>(null) }

    LaunchedEffect(controlsVisible, activity, snapshot.isPlaying, panel) {
        if (controlsVisible && snapshot.isPlaying && panel == null) {
            delay(CONTROLS_HIDE_MS)
            controlsVisible = false
        }
    }
    // A failed video brings the controls up, where the error and Try again are.
    LaunchedEffect(snapshot.error) { if (snapshot.error != null) controlsVisible = true }
    // Up next, as on YouTube TV: a countdown that Back or Cancel stops.
    var upNextCancelled by remember(snapshot.videoId) { mutableStateOf(false) }
    // Before the end it waits for the controls and panels to close, so it never pulls focus
    // away from something you're using; once the video has ended it shows regardless.
    val showUpNext = nextUp != null && !upNextCancelled && (snapshot.ended || (!controlsVisible && panel == null))
    val showEnd = snapshot.ended && !showUpNext && !waitingForNext
    LaunchedEffect(showUpNext, showEnd) { if (showUpNext || showEnd) { controlsVisible = false; panel = null; panelOrigin = null } }
    // The Captions button is there only for videos that have captions.
    val returnTo = panelOrigin?.takeIf { it != TvPanel.Captions || snapshot.subtitleTracks.isNotEmpty() }
    // Left and right with the controls hidden add up, and seek once the presses stop.
    var pendingSeek by remember { mutableStateOf(0L) }
    LaunchedEffect(controlsVisible, panel) {
        // A panel focuses its own rows; Up next and the end card their own buttons.
        if (panel != null || showUpNext || showEnd) return@LaunchedEffect
        when {
            !controlsVisible -> requestFocusSoon(screenFocus)
            // Back from a panel: the button that opened it.
            returnTo != null && requestFocusSoon(returnFocus) -> panelOrigin = null
            // The controls just came up: the button pressed last, else the bar as on YouTube TV.
            // Left or right brought them up to seek: the bar, where that seek goes on.
            else -> {
                panelOrigin = null
                if (pendingSeek != 0L || lastButton.value == null || !requestFocusSoon(lastFocus)) requestFocusSoon(playFocus)
            }
        }
    }
    // A focused control that leaves the screen (Try again, once it worked) drops focus onto the
    // screen itself, where OK does nothing: the bar takes it.
    LaunchedEffect(screenFocused) {
        if (screenFocused && controlsVisible && panel == null && !showUpNext && !showEnd) requestFocusSoon(playFocus)
    }
    var seekPresses by remember { mutableIntStateOf(0) }
    /** Where that seek lands, until the player reports it: presses on the bar build on it. */
    var landingMs by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(seekPresses) {
        if (pendingSeek == 0L) return@LaunchedEffect
        delay(HIDDEN_SEEK_SETTLE_MS)
        val now = live()
        landingMs = seekTarget(now.positionMs, pendingSeek, now.durationMs)
        engine.seekRelative(pendingSeek)
        pendingSeek = 0L
        try {
            delay(SCRUB_HOLD_MS)
        } finally {
            landingMs = null
        }
    }
    LaunchedEffect(video.notice) {
        if (video.notice != null) {
            delay(NOTICE_MS)
            player.video.clearNotice()
        }
    }
    // The chat streams only while its panel is open.
    val page = video.video
    val chatKey = page?.chatKey?.takeIf { (page.live || snapshot.isLive) && it.isNotBlank() }
    DisposableEffect(panel == TvPanel.Chat, chatKey) {
        if (panel == TvPanel.Chat && chatKey != null && page != null) {
            chat.open(chatKey, com.liskovsoft.youtubeapi.videoinfo.V2.chatMessageParameters(page.id, page.channelId))
        }
        onDispose { chat.close() }
    }
    BackHandler {
        val open = panel
        when {
            showUpNext -> upNextCancelled = true
            open == TvPanel.Comments && player.video.closeReplies() -> {}
            // One step back the way the panel was reached, then the controls, then out.
            open != null -> openPanel(panelAfterBack(open, panelOrigin))
            controlsVisible -> controlsVisible = false
            else -> onStop()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(screenFocus)
            .onFocusChanged { screenFocused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp) {
                    // A media key's release belongs to the press handled here, and to nothing else.
                    if (event.key in MEDIA_KEYS) return@onPreviewKeyEvent true
                    if (event.key != swallowRelease) return@onPreviewKeyEvent false
                    swallowRelease = null
                    return@onPreviewKeyEvent true
                }
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                activity++
                // A held key repeats: play, pause and skip act once a press, seeking keeps going.
                val pressed = event.nativeKeyEvent.repeatCount == 0
                when (event.key) {
                    Key.MediaPlayPause -> { if (pressed) engine.playOrPause(); true }
                    Key.MediaPlay -> { if (pressed) engine.play(); true }
                    Key.MediaPause -> { if (pressed) engine.pause(); true }
                    Key.MediaFastForward -> { engine.seekRelative(seekStep(event.nativeKeyEvent.repeatCount, snapshot.durationMs)); true }
                    Key.MediaRewind -> { engine.seekRelative(-seekStep(event.nativeKeyEvent.repeatCount, snapshot.durationMs)); true }
                    Key.MediaNext -> { if (pressed && canSkip) onSkip(true); true }
                    Key.MediaPrevious -> { if (pressed && canSkip) onSkip(false); true }
                    Key.MediaStop -> { if (pressed) onStop(); true }
                    // The remote's Captions button opens the captions choices, as on YouTube TV.
                    Key.Captions -> {
                        if (pressed && snapshot.subtitleTracks.isNotEmpty()) openPanel(TvPanel.Captions)
                        true
                    }
                    // Info shows the title and details, or hides them again.
                    Key.Info -> {
                        if (pressed && panel == null) controlsVisible = !controlsVisible
                        true
                    }
                    else -> {
                        val sideways = event.key == Key.DirectionLeft || event.key == Key.DirectionRight
                        val bare = panel == null && !showUpNext && !showEnd
                        when {
                            // Left and right with the controls hidden seek. The first press also
                            // brings the controls up, so the presses that follow it quickly keep
                            // adding to the same jump here instead of starting another on the bar.
                            sideways && bare && (!controlsVisible || pendingSeek != 0L) -> {
                                val step = seekStep(event.nativeKeyEvent.repeatCount, snapshot.durationMs)
                                pendingSeek += if (event.key == Key.DirectionLeft) -step else step
                                seekPresses++
                                controlsVisible = true
                                swallowRelease = event.key
                                true
                            }
                            // With the controls up, the D-pad moves between them; the bar seeks.
                            controlsVisible || !bare -> false
                            // OK, up or down brings the controls up and leaves the video playing,
                            // as on YouTube TV.
                            event.key in SHOW_CONTROLS_KEYS -> {
                                controlsVisible = true
                                swallowRelease = event.key
                                true
                            }
                            else -> false
                        }
                    }
                }
            }
            // Up with nothing above the focused control (the top row): the overlay goes away.
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || event.key != Key.DirectionUp) return@onKeyEvent false
                if (!controlsVisible || panel != null) return@onKeyEvent false
                if (!focusManager.moveFocus(FocusDirection.Up)) {
                    controlsVisible = false
                    swallowRelease = Key.DirectionUp
                }
                true
            }
            .focusable(),
    ) {
        // The dock is clear smoked glass: the video itself shows through it. No copy of the frame is
        // taken on a TV: TV boxes put video on a hardware layer that a frame copy can't read, so the
        // "frost" froze as one splotchy picture on the Onn and never showed the video moving behind.
        val frost = remember { com.hhst.youtubelite.ui.design.VideoFrost() }
        val frostSurface = remember { arrayOfNulls<SurfaceView>(1) }
        VideoSurface(engine, frostSurface, videoAspect(snapshot))
        TvCaptionLayer(live, captionStyle, lifted = controlsVisible || panel != null)
        if (statsVisible) StatsOverlay(live, Modifier.align(Alignment.TopStart).padding(32.dp))
        // A spinner whenever the video is loading or catching up, controls or not.
        if (snapshot.isBuffering && snapshot.error == null) {
            com.hhst.youtubelite.ui.design.PuretubeLoader(Modifier.align(Alignment.Center).size(56.dp), color = TvColors.Text, strokeWidth = 4.dp)
        }
        if (pendingSeek != 0L) {
            Text((if (pendingSeek > 0) "+" else "−") + PlayerUi.formatTime(kotlin.math.abs(pendingSeek)),
                color = TvColors.Text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 18.dp, vertical = 8.dp))
        }
        if (showUpNext && nextUp != null) {
            UpNextCard(nextUp, remainingMs, onPlay = { onPlayNext(nextUp) }, onCancel = { upNextCancelled = true },
                modifier = Modifier.align(Alignment.BottomEnd).padding(48.dp))
        } else if (showEnd) {
            EndCard(onReplay = { engine.seekTo(0L); engine.playOrPause() }, onBack = onStop, modifier = Modifier.align(Alignment.Center))
        }
        AnimatedVisibility(
            visible = controlsVisible && panel == null,
            enter = fadeIn(tween(FADE_IN_MS)),
            exit = fadeOut(tween(FADE_OUT_MS)),
        ) {
            androidx.compose.runtime.CompositionLocalProvider(com.hhst.youtubelite.ui.design.LocalVideoFrost provides frost) {
            PlayerControls(
                snapshot = snapshot,
                live = live,
                engine = engine,
                video = video,
                onPanel = openPanel,
                onLike = player.video::like,
                onDislike = player.video::dislike,
                onSubscribe = player.video::toggleSubscribe,
                title = nowPlaying?.title?.takeIf { it.isNotBlank() } ?: snapshot.title,
                author = nowPlaying?.author ?: snapshot.author,
                playFocus = playFocus,
                returnTo = returnTo,
                returnFocus = returnFocus,
                seekBase = { landingMs },
                canSkip = canSkip,
                onPlayPause = engine::playOrPause,
                onPrevious = { onSkip(false) },
                onNext = { onSkip(true) },
                related = related,
                onPlayCard = onPlayCard,
                hasChat = chatKey != null,
                onDownload = {
                    val id = video.videoId ?: snapshot.videoId
                    if (id != null) onDownload(id, page?.title ?: snapshot.title, page?.channel ?: snapshot.author, page?.artwork)
                },
                lastButton = lastButton,
                lastFocus = lastFocus,
            )
            }
        }
        // The last panel stays drawn while it fades out.
        var shownPanel by remember { mutableStateOf<TvPanel?>(null) }
        if (panel != null) shownPanel = panel
        // Same timing as the phone's choice sheets: in at 140 ms, out at 100 ms.
        AnimatedVisibility(
            visible = panel != null,
            enter = fadeIn(tween(PANEL_IN_MS)) + androidx.compose.animation.slideInHorizontally(tween(PANEL_IN_MS)) { it / 10 },
            exit = fadeOut(tween(PANEL_OUT_MS)),
        ) {
          shownPanel?.let { open ->
            PlayerPanel(open, panelOrigin, snapshot, video, sleep, engine, player, statsVisible, settingsReturn, chatState, captionStyle, captions::set,
                onStats = { statsVisible = !statsVisible; openPanel(null) }, onPanel = openPanel,
                onOpenChannel = onOpenChannel,
                onDownload = {
                    val id = video.videoId ?: snapshot.videoId
                    if (id != null) onDownload(id, page?.title ?: snapshot.title, page?.channel ?: snapshot.author, page?.artwork)
                    openPanel(null)
                })
          }
        }
        video.notice?.let {
            Text(
                it,
                color = TvColors.Text,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 32.dp)
                    .background(Color.Black.copy(alpha = 0.8f), TvSharp.Slab)
                    .padding(horizontal = 24.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
internal fun PlayerPanel(
    panel: TvPanel,
    /** The panel a player button opened, which decides where a pick goes back to. */
    origin: TvPanel?,
    snapshot: PlaybackSnapshot,
    video: TvVideoState,
    sleep: SleepChoice,
    engine: PlaybackApi,
    player: TvPlayerSession,
    statsVisible: Boolean,
    settingsReturn: String?,
    chat: LiveChatUiState,
    captionStyle: SubtitleStyle,
    onCaptionStyle: (SubtitleStyle) -> Unit,
    onStats: () -> Unit,
    onPanel: (TvPanel?) -> Unit,
    onOpenChannel: (String) -> Unit,
    onDownload: () -> Unit,
    /** Rows of its own a Short puts first in Settings, which is then called More. */
    more: List<TvPanelRow> = emptyList(),
    onMore: (String) -> Unit = {},
) {
    val pick: (TvPanelRow) -> Unit = { row ->
        applyPick(panel, row.key, engine, player::setSleep)
        onPanel(panelAfterPick(origin))
    }
    val nowTitle = video.video?.title ?: snapshot.title
    when (panel) {
        TvPanel.Description -> TvSidePanel(video.video?.title ?: snapshot.title, eyebrow = "Description") {
            val page = video.video
            TvDescription(
                meta = listOfNotNull(page?.views, page?.age,
                    video.votes?.likes?.let { "${compactCount(it)} likes" } ?: page?.likes?.let { "$it likes" },
                    video.votes?.dislikes?.let { "${compactCount(it)} dislikes" }).filter(String::isNotBlank).joinToString(" • "),
                text = page?.description.orEmpty(),
            )
        }
        TvPanel.Comments -> TvSidePanel(listOf("Comments", video.comments.total).filter(String::isNotBlank).joinToString(" • "), wide = true) {
            LaunchedEffect(video.videoId) { if (!video.comments.started) player.video.loadComments() }
            TvCommentList(video.comments, onNearEnd = player.video::loadComments,
                onReplies = player.video::loadReplies,
                onMoreReplies = { video.comments.replyThread?.let(player.video::loadReplies) })
        }
        TvPanel.Chat -> TvSidePanel("Live chat", wide = true) { TvChatList(chat) }
        TvPanel.Channel -> TvSidePanel(video.video?.channel.orEmpty(), eyebrow = "Channel") {
            val channelId = video.video?.channelId.orEmpty()
            // Before the video's page is in there's no channel to open yet: read it again.
            if (channelId.isBlank()) {
                LaunchedEffect(Unit) { player.video.retry() }
                Text(if (video.loadFailed) "Couldn't load this channel." else "Loading the channel…", color = TvColors.Muted)
                return@TvSidePanel
            }
            TvPanelList(listOf(
                TvPanelRow(GO_TO_CHANNEL, "Go to channel", icon = AppIcon.ChannelGrid),
                TvPanelRow(SUBSCRIBE, if (video.subscribed) "Unsubscribe" else "Subscribe", icon = AppIcon.Bell),
            )) { row ->
                when (row.key) {
                    GO_TO_CHANNEL -> onOpenChannel(channelId)
                    SUBSCRIBE -> { player.video.toggleSubscribe(); onPanel(null) }
                }
            }
        }
        TvPanel.Save -> TvSidePanel("Save to", eyebrow = nowTitle) {
            LaunchedEffect(video.videoId) { player.video.openSaves() }
            val choices = video.saveChoices
            when {
                video.savesFailed -> Text("Couldn't load your playlists.", color = TvColors.Muted)
                choices == null -> Text("Loading…", color = TvColors.Muted)
                choices.isEmpty() -> Text("No playlists yet.", color = TvColors.Muted)
                else -> TvPanelList(choices.map { TvPanelRow(it.id, it.title, checked = it.contains) }) { row ->
                    choices.firstOrNull { it.id == row.key }?.let(player.video::toggleSave)
                }
            }
        }
        TvPanel.Settings -> TvSidePanel(if (more.isEmpty()) "Settings" else "More", eyebrow = nowTitle) {
            TvPanelList(more + settingsRows(snapshot, sleep) + TvPanelRow(DOWNLOAD, "Download", icon = AppIcon.Download) +
                TvPanelRow(STATS, "Stats for nerds", if (statsVisible) "On" else "Off", icon = AppIcon.Info),
                focusKey = settingsReturn) { row ->
                when (row.key) {
                    SHORT_NOT_INTERESTED, SHORT_BLOCK -> onMore(row.key)
                    STATS -> onStats()
                    DOWNLOAD -> onDownload()
                    LOOP -> engine.setLoopMode(toggledLoop(snapshot.loopMode))
                    else -> onPanel(TvPanel.valueOf(row.key))
                }
            }
        }
        TvPanel.Quality -> TvSidePanel("Quality", eyebrow = "Settings") { TvPanelList(qualityRows(snapshot), onPick = pick) }
        TvPanel.Speed -> TvSidePanel("Playback speed", eyebrow = "Settings") { TvPanelList(speedRows(snapshot), onPick = pick) }
        TvPanel.Captions -> TvSidePanel("Captions", eyebrow = "Settings") {
            TvPanelList(listOf(TvPanelRow(CAPTION_STYLE, "Caption style", captionSummary(captionStyle), icon = AppIcon.Palette, opens = true)) + captionRows(snapshot)) { row ->
                if (row.key == CAPTION_STYLE) onPanel(TvPanel.CaptionStyle) else pick(row)
            }
        }
        TvPanel.CaptionStyle -> TvSidePanel("Caption style", eyebrow = "Captions") {
            TvPanelList(captionStyleRows(captionStyle), focusKey = CaptionSetting.Size.name) { row ->
                onCaptionStyle(stepCaptionStyle(captionStyle, CaptionSetting.valueOf(row.key)))
            }
        }
        TvPanel.Audio -> TvSidePanel("Audio track", eyebrow = "Settings") { TvPanelList(audioRows(snapshot), onPick = pick) }
        TvPanel.Sleep -> TvSidePanel("Sleep timer", eyebrow = "Settings") { TvPanelList(sleepRows(sleep), onPick = pick) }
    }
}

/**
 * The engine draws into a SurfaceView it already owns on the phone, so the TV reuses that
 * output rather than a second render path.
 */
@Composable
internal fun VideoSurface(engine: PlaybackApi, holder: Array<SurfaceView?> = remember { arrayOfNulls<SurfaceView>(1) },
    /** The picture's width to height; null fills the space. A surface stretches what it's given, so it takes the video's shape. */
    aspect: Float? = null) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val room = maxWidth / maxHeight
        AndroidView(
            factory = { context -> SurfaceView(context).also { holder[0] = it } },
            modifier = if (aspect == null || kotlin.math.abs(aspect / room - 1f) < SAME_SHAPE) Modifier.fillMaxSize()
                else Modifier.size(width = minOf(maxWidth, maxHeight * aspect), height = minOf(maxHeight, maxWidth / aspect)),
        )
        // Set after the surface before this one was let go: going from a Short to a video, the old
        // screen leaves as the new one comes in, and would otherwise take the new surface with it.
        // In here because the surface is only made once the room for it is known.
        DisposableEffect(Unit) {
            holder[0]?.let(engine::setVideoSurface)
            onDispose { if (holder[0] != null) engine.setVideoSurface(null) }
        }
    }
}

/** The playing video's width to height; null until it is known. */
internal fun videoAspect(snapshot: PlaybackSnapshot): Float? =
    if (snapshot.videoWidth > 0 && snapshot.videoHeight > 0) snapshot.videoWidth.toFloat() / snapshot.videoHeight else null

/** Closer to the screen's own shape than this, the video just fills it. */
private const val SAME_SHAPE = 0.02f

/**
 * The full info overlay, sized for a 960 x 540 dp TV screen. From the top: the channel, title
 * and numbers; chapter names over the bar; the bar; the times; one row of named buttons in
 * three groups; then the top of the recommended row, which Down slides up into view.
 *
 * Heights in dp, tallest case: 44 fade + 62 info + 12 + 18 chapters + 24 bar + 20 times +
 * 8 + 56 buttons + 34 for the focused button's name + 32 of Recommended = 310, so it starts
 * 230 from the top, clear of the clock. With the recommended row open the info goes, and
 * 204 + 287 = 491 still fits.
 */
@Composable
private fun PlayerControls(
    snapshot: PlaybackSnapshot,
    live: () -> PlaybackSnapshot,
    engine: PlaybackApi,
    video: TvVideoState,
    onPanel: (TvPanel) -> Unit,
    onLike: () -> Unit,
    onDislike: () -> Unit,
    onSubscribe: () -> Unit,
    title: String,
    author: String?,
    playFocus: FocusRequester,
    /** The panel that just closed: the button that opened it takes focus back through [returnFocus]. */
    returnTo: TvPanel?,
    returnFocus: FocusRequester,
    /** Where a seek made with the controls hidden lands, while the player hasn't reported it yet. */
    seekBase: () -> Long?,
    canSkip: Boolean,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    related: TvListModel,
    onPlayCard: (TvCard, List<TvCard>) -> Unit,
    hasChat: Boolean,
    onDownload: () -> Unit,
    /** The button pressed last; focus comes back to it, through [lastFocus]. Kept while the controls hide. */
    lastButton: androidx.compose.runtime.MutableState<String?>,
    lastFocus: FocusRequester,
) {
    // Down from the buttons slides the recommended row up from below, as on YouTube TV.
    var relatedOpen by remember { mutableStateOf(false) }
    val open by animateFloatAsState(if (relatedOpen) 1f else 0f, label = "relatedOpen")
    // While a seek target is being picked, its preview frame takes the info's place.
    var scrubbing by remember { mutableStateOf(false) }
    // The clock in the corner adds when this video ends, while the controls are up.
    val clockNote = LocalClockNote.current
    val endsAt = endsAtText(snapshot)
    SideEffect { clockNote.value = endsAt }
    DisposableEffect(Unit) { onDispose { clockNote.value = null } }
    val peek = with(LocalDensity.current) { RELATED_PEEK.roundToPx() }
    val playButton = remember { FocusRequester() }
    fun Modifier.returnsFrom(vararg panels: TvPanel): Modifier = if (returnTo in panels) focusRequester(returnFocus) else this
    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            PlayerStack(
                snapshot, live, video, title, author,
                showInfo = !relatedOpen && !scrubbing, showLabels = !scrubbing,
                onChannel = { onPanel(TvPanel.Channel) }, onSubscribe = onSubscribe,
                avatarModifier = Modifier.returnsFrom(TvPanel.Channel),
                bar = { Scrubber(live, engine, Modifier.focusRequester(playFocus), seekBase = seekBase, onScrubbing = { scrubbing = it }) },
                buttons = {
                    PlayerButtons(snapshot, video, canSkip, hasChat, playButton, lastButton, lastFocus, returnTo, returnFocus,
                        onPanel, onLike, onDislike, onPlayPause, onPrevious, onNext,
                        onLoop = { engine.setLoopMode(toggledLoop(snapshot.loopMode)) }, onDownload = onDownload,
                        onQuickPick = { panel, key -> applyPick(panel, key, engine) {} })
                },
            ) {
                // Paid or members-only: a plain sentence, nothing to retry.
                snapshot.notice?.let {
                    Text(stringResource(it.textRes()), color = TvColors.Text, maxLines = 2, modifier = Modifier.padding(top = 12.dp))
                }
                snapshot.error?.let {
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(it, color = TvColors.Red, maxLines = 2, modifier = Modifier.weight(1f, fill = false))
                        Spacer(Modifier.width(14.dp))
                        FrostPill("Try again", engine::retry)
                    }
                }
            }
            // 4. Down for more: the label and the top of the thumbnails peek in at the bottom.
            Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = OVERLAY_DARK)).padding(bottom = 14.dp)) {
                RelatedLabel()
                RelatedRow(related, onPlay = onPlayCard, modifier = Modifier.onFocusChanged { relatedOpen = it.hasFocus })
            }
        },
    ) { measurables, constraints ->
        // Both parts keep their own height and stack against the bottom of the screen. Closed,
        // the recommended part hangs below the screen edge with RELATED_PEEK of it showing,
        // whatever its height; open, all of it is up.
        val loose = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val main = measurables[0].measure(loose)
        val more = measurables[1].measure(loose)
        layout(constraints.maxWidth, constraints.maxHeight) {
            val hidden = (more.height - peek).coerceAtLeast(0)
            val top = constraints.maxHeight - main.height - more.height + (hidden * (1f - open)).roundToInt()
            main.place(0, top)
            more.place(0, top + main.height)
        }
    }
}

/**
 * Everything about the video in one block against the bottom of the screen, on one grid:
 * 48 dp side margins, and from the top the title, the channel line, chapter names over their
 * parts of the bar, the bar, the times under its ends, then the buttons. Nothing sits at the
 * top of the screen but the clock.
 */
@Composable
internal fun PlayerStack(
    snapshot: PlaybackSnapshot,
    live: () -> PlaybackSnapshot,
    video: TvVideoState,
    title: String,
    author: String?,
    showInfo: Boolean,
    showLabels: Boolean,
    onChannel: () -> Unit,
    onSubscribe: () -> Unit,
    avatarModifier: Modifier = Modifier,
    bar: @Composable () -> Unit,
    buttons: @Composable () -> Unit,
    below: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            // Dark enough behind the title for a bright video, then down to the solid part.
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.22f to Color.Black.copy(alpha = 0.55f),
                0.5f to Color.Black.copy(alpha = 0.82f), 1f to Color.Black.copy(alpha = OVERLAY_DARK)))
            .padding(start = SIDE_MARGIN, end = SIDE_MARGIN, top = 44.dp, bottom = LABEL_LANE),
    ) {
        // 1. About the video: the title, then the channel, the numbers and what's streaming.
        if (showInfo) {
            VideoInfo(snapshot, video, title, author, onChannel, onSubscribe, avatarModifier)
            Spacer(Modifier.height(12.dp))
        }
        // 2. Where you are: chapter names over their parts of the bar, the bar, then the times.
        if (showLabels) ChapterLabels(live)
        bar()
        TimeRow(live)
        Spacer(Modifier.height(8.dp))
        // 3. The buttons.
        buttons()
        below()
    }
}

/** The label over the recommended row, which peeks in under the buttons. */
@Composable
internal fun RelatedLabel() {
    Text(
        "Recommended",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Medium,
        color = TvColors.Text.copy(alpha = 0.85f),
        modifier = Modifier.padding(start = SIDE_MARGIN, top = 6.dp, bottom = 6.dp),
    )
}

/** The screen's side margin, shared by every line of the player overlay. */
internal val SIDE_MARGIN = 48.dp
/** Room under the buttons for the focused button's name, so it never covers "Recommended". */
private val LABEL_LANE = 34.dp

/**
 * The player's buttons in one dock of frosted glass, in three groups: how you watch on the left
 * (captions, quality, speed, loop, settings), Previous, Play and Next in the middle, things to do
 * with this video on the right. Buttons show
 * their state (filled thumbs and bookmark, lit captions and loop, the quality playing), the
 * focused one grows with a glow while the rest dim, and focus comes back to the one pressed last.
 */
@Composable
internal fun PlayerButtons(
    snapshot: PlaybackSnapshot,
    video: TvVideoState,
    canSkip: Boolean,
    hasChat: Boolean,
    playButton: FocusRequester,
    lastButton: androidx.compose.runtime.MutableState<String?>,
    lastFocus: FocusRequester,
    returnTo: TvPanel?,
    returnFocus: FocusRequester,
    onPanel: (TvPanel) -> Unit,
    onLike: () -> Unit,
    onDislike: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLoop: () -> Unit,
    onDownload: () -> Unit,
    /** A choice made in a button's hold menu: the same as picking it in that button's panel. */
    onQuickPick: (TvPanel, String) -> Unit = { _, _ -> },
) {
    var focusedButton by remember { mutableStateOf<String?>(null) }
    // Holding OK on Captions, Quality or Speed opens its choices in a small menu just above
    // the button; a plain press still opens the full panel.
    var quick by remember { mutableStateOf<String?>(null) }
    val slotX = remember { androidx.compose.runtime.mutableStateMapOf<String, Int>() }
    val quickRows: (String) -> Pair<TvPanel, List<TvPanelRow>>? = { key ->
        when (key) {
            "Captions" -> TvPanel.Captions to captionRows(snapshot)
            "Quality" -> TvPanel.Quality to qualityRows(snapshot)
            "Speed" -> TvPanel.Speed to speedRows(snapshot)
            else -> null
        }
    }
    val closeQuick: () -> Unit = {
        quick?.let { lastButton.value = it }
        quick = null
    }
    LaunchedEffect(quick) { if (quick == null && lastButton.value != null) requestFocusSoon(lastFocus) }
    fun Modifier.returnsFrom(vararg panels: TvPanel): Modifier = if (returnTo in panels) focusRequester(returnFocus) else this
    fun Modifier.button(key: String): Modifier = this
        .then(if (key == lastButton.value) Modifier.focusRequester(lastFocus) else Modifier)
        .onFocusChanged { if (it.isFocused) focusedButton = key else if (focusedButton == key) focusedButton = null }
        // Pressing a button makes it the one focus comes back to.
        .onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyUp && event.key in OK_KEYS) lastButton.value = key
            false
        }
    @Composable
    fun Slot(key: String, button: @Composable (Modifier) -> Unit) {
        val dim = focusedButton != null && focusedButton != key
        val holds = quickRows(key)?.second?.isNotEmpty() == true
        Box(Modifier.height(DOCK_HEIGHT).graphicsLayer { alpha = if (dim) DIMMED else 1f }
            .onGloballyPositioned { slotX[key] = it.positionInParent().x.toInt() + it.parentLayoutCoordinates.let { p -> p?.positionInParent()?.x?.toInt() ?: 0 } },
            contentAlignment = Alignment.Center) {
            button(Modifier.button(key).then(
                if (holds) Modifier.okPress("quick-$key", onHold = { quick = key }) else Modifier))
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalFocusLabelBelow provides true, LocalInDock provides true) {
    // One dock of frosted glass holds all three groups.
    Box(Modifier.fillMaxWidth()) {
    // The glass is only a backdrop, so a focused button's glow and the quick menus aren't clipped by it.
    com.hhst.youtubelite.ui.design.FrostedPane(RoundedCornerShape(DOCK_RADIUS), Modifier.matchParentSize()) {}
    // Three groups, as on the phone: how you watch on the left, playback in the
    // middle with Play dead centre, this video's actions on the right.
    Box(
        // Down from the bar lands on the button used last, else Play/Pause, as on
        // YouTube TV. Up from Recommended still goes to the button above the tile.
        Modifier
            .focusProperties {
                onEnter = {
                    if (requestedFocusDirection == FocusDirection.Down &&
                        !(lastButton.value != null && runCatching { lastFocus.requestFocus() }.getOrDefault(false))) {
                        playButton.requestFocus()
                    }
                }
            }
            .fillMaxWidth()
            .focusGroup()
            .padding(horizontal = 8.dp),
    ) {
        Row(Modifier.align(Alignment.CenterStart), horizontalArrangement = Arrangement.spacedBy(BUTTON_GAP),
            verticalAlignment = Alignment.CenterVertically) {
            if (snapshot.subtitleTracks.isNotEmpty()) Slot("Captions") {
                // Lit red while captions show.
                FrostButton(if (snapshot.subtitleEnabled) R.drawable.ic_subtitles_on else R.drawable.ic_subtitles_off,
                    if (snapshot.subtitleEnabled) "Captions on" else "Captions", { onPanel(TvPanel.Captions) },
                    it.returnsFrom(TvPanel.Captions), size = CONTROL_SIZE, active = snapshot.subtitleEnabled, focusLabel = true)
            }
            Slot("Quality") {
                // The quality playing now, "4K" or "1080", in place of an icon.
                val playing = qualityBadge(snapshot.activeQuality ?: snapshot.qualityLabel)
                if (playing != null) FrostTextButton(playing, "Quality", { onPanel(TvPanel.Quality) }, it.returnsFrom(TvPanel.Quality), size = CONTROL_SIZE)
                else FrostButton(AppIcon.Sparkle, "Quality", { onPanel(TvPanel.Quality) }, it.returnsFrom(TvPanel.Quality), size = CONTROL_SIZE)
            }
            // The speed itself, "1×", in place of a clock.
            Slot("Speed") {
                FrostTextButton(com.hhst.youtubelite.player.surface.PlayerUi.chipSpeedLabel(snapshot.speed), "Speed",
                    { onPanel(TvPanel.Speed) }, it.returnsFrom(TvPanel.Speed), size = CONTROL_SIZE)
            }
            Slot("Loop") {
                FrostButton(AppIcon.Refresh, "Loop", onLoop, it, size = CONTROL_SIZE,
                    active = snapshot.loopMode == com.hhst.youtubelite.player.engine.LoopMode.LOOP_ONE)
            }
            Slot("Settings") { FrostButton(AppIcon.Settings, "Settings", { onPanel(TvPanel.Settings) }, it.returnsFrom(TvPanel.Settings), size = CONTROL_SIZE) }
        }
        Row(Modifier.align(Alignment.Center).testTag("tv-player-transport"), horizontalArrangement = Arrangement.spacedBy(BUTTON_GAP),
            verticalAlignment = Alignment.CenterVertically) {
            if (canSkip) Slot("Previous") { FrostButton(R.drawable.ic_player_previous, "Previous", onPrevious, it, size = CONTROL_SIZE, focusLabel = true) }
            Slot("Play") {
                FrostButton(if (snapshot.userWantsPlay) R.drawable.ic_player_pause else R.drawable.ic_player_play,
                    if (snapshot.userWantsPlay) "Pause" else "Play", onPlayPause, it.focusRequester(playButton), size = PLAY_SIZE, focusLabel = true,
                    filled = true, showPause = snapshot.userWantsPlay)
            }
            if (canSkip) Slot("Next") { FrostButton(R.drawable.ic_player_next, "Next", onNext, it, size = CONTROL_SIZE, focusLabel = true) }
        }
        Row(Modifier.align(Alignment.CenterEnd).alpha(if (video.busy) 0.55f else 1f), horizontalArrangement = Arrangement.spacedBy(BUTTON_GAP),
            verticalAlignment = Alignment.CenterVertically) {
            // Pressed thumbs and a saved video fill in, as on YouTube; dimmed while YouTube is still answering.
            Slot("Like") {
                FrostButton(if (video.rating == VideoRating.Like) AppIcon.LikeFilled else AppIcon.Like, "Like", onLike, it, size = CONTROL_SIZE,
                    pop = video.rating == VideoRating.Like)
            }
            Slot("Dislike") {
                FrostButton(if (video.rating == VideoRating.Dislike) AppIcon.DislikeFilled else AppIcon.Dislike, "Dislike", onDislike, it, size = CONTROL_SIZE,
                    pop = video.rating == VideoRating.Dislike)
            }
            Slot("Save") {
                val saved = video.saveChoices?.any { choice -> choice.contains } == true
                FrostButton(if (saved) AppIcon.BookmarkFilled else AppIcon.Bookmark, if (saved) "Saved" else "Save",
                    { onPanel(TvPanel.Save) }, it.returnsFrom(TvPanel.Save), size = CONTROL_SIZE)
            }
            Slot("Comments") {
                FrostButton(AppIcon.Comment, if (hasChat) "Live chat" else "Comments",
                    { onPanel(if (hasChat) TvPanel.Chat else TvPanel.Comments) },
                    it.returnsFrom(TvPanel.Chat, TvPanel.Comments), size = CONTROL_SIZE)
            }
            Slot("Description") { FrostButton(AppIcon.Info, "Description", { onPanel(TvPanel.Description) }, it.returnsFrom(TvPanel.Description), size = CONTROL_SIZE) }
            Slot("Download") { FrostButton(AppIcon.Download, "Download", onDownload, it, size = CONTROL_SIZE) }
        }
    }
    val open = quick?.let { key -> quickRows(key)?.let { key to it } }
    if (open != null) {
        val (key, menu) = open
        val (panel, rows) = menu
        val x = slotX[key] ?: 0
        androidx.activity.compose.BackHandler(onBack = closeQuick)
        QuickMenu(
            rows,
            onPick = { row ->
                onQuickPick(panel, row.key)
                closeQuick()
            },
            // Above the button, its left edge at the button's, drawn over the info above.
            modifier = Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                layout(0, 0) { placeable.place(x, -placeable.height - QUICK_GAP.roundToPx()) }
            },
        )
    }
    }
    }
}

/** A button's choices in a small card above it; OK picks, Back closes. */
@Composable
private fun QuickMenu(rows: List<TvPanelRow>, onPick: (TvPanelRow) -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .width(QUICK_WIDTH)
            .heightIn(max = QUICK_MAX_HEIGHT)
            .background(TvMenu.Card, TvMenu.CardShape)
            .padding(6.dp)
            // The OK still held from opening the menu is let go here: it must not pick a row.
            .okPress("quick-menu"),
    ) {
        TvMenuScroll { TvPanelList(rows, compact = true, onPick = onPick) }
    }
}

private val QUICK_WIDTH = 240.dp
private val QUICK_MAX_HEIGHT = 300.dp
private val QUICK_GAP = 8.dp

/**
 * Channel picture, name and Subscribe; the title; then views, date, likes and dislikes, with
 * what's streaming (quality, frame rate, codec, captions) as small badges on the right.
 * One line of title (about 28 dp) + 4 + one 30 dp line of the rest = 62 dp.
 */
@Composable
internal fun VideoInfo(
    snapshot: PlaybackSnapshot,
    video: TvVideoState,
    title: String,
    author: String?,
    onChannel: () -> Unit,
    onSubscribe: () -> Unit,
    avatarModifier: Modifier = Modifier,
) {
    val page = video.video
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // A members-only video gets YouTube's green star right before its title.
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (page?.membersOnly == true) {
                com.hhst.youtubelite.ui.design.MembersStar(size = 16)
                Spacer(Modifier.width(10.dp))
            }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium,
                color = TvColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
            val soft = TvColors.Text.copy(alpha = 0.85f)
            val channel = page?.channel?.takeIf(String::isNotBlank) ?: author.orEmpty()
            // A size given here wins over the avatar's and the pill's own larger defaults.
            FrostAvatar(page?.avatar, channel, onChannel, avatarModifier.size(28.dp))
            Spacer(Modifier.width(8.dp))
            Text(channel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = TvColors.Text,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
            if (page?.channelId?.isNotBlank() == true) {
                Spacer(Modifier.width(8.dp))
                // One pill whose words change, so it keeps focus when Subscribe becomes Subscribed.
                FrostPill(if (video.subscribed) "Subscribed" else "Subscribe", if (video.subscribed) onChannel else onSubscribe,
                    Modifier.height(28.dp))
            }
            val likes = video.votes?.likes?.let(::compactCount) ?: page?.likes?.takeIf(String::isNotBlank)
            val dislikes = video.votes?.dislikes?.let(::compactCount)
            val meta = listOfNotNull(page?.views, page?.age).filter(String::isNotBlank).joinToString("  •  ")
            // The numbers take the rest of the row, so the stream badges sit at its right edge.
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (page?.membersOnly == true) {
                    Spacer(Modifier.width(14.dp))
                    Text("Members only" + if (meta.isNotEmpty()) "  •" else "", style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium, color = com.hhst.youtubelite.ui.design.MembersGreen, maxLines = 1)
                }
                if (meta.isNotEmpty()) {
                    Spacer(Modifier.width(if (page?.membersOnly == true) 8.dp else 14.dp))
                    Text(meta, style = MaterialTheme.typography.bodyMedium, color = soft, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
                listOf(AppIcon.Like to likes, AppIcon.Dislike to dislikes).forEach { (icon, count) ->
                    if (count != null) {
                        Spacer(Modifier.width(12.dp))
                        AppIcon(icon, Modifier.size(14.dp), color = soft)
                        Spacer(Modifier.width(4.dp))
                        Text(count, style = MaterialTheme.typography.bodyMedium, color = soft, maxLines = 1)
                    }
                }
            }
            streamBadges(snapshot).forEach { badge ->
                Spacer(Modifier.width(6.dp))
                Text(badge, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = TvColors.Text, maxLines = 1,
                    modifier = Modifier.border(1.dp, TvColors.Text.copy(alpha = 0.4f), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
            }
        }
    }
}

/** "2160p", "60 fps", "VP9", "CC": what's playing right now. */
internal fun streamBadges(snapshot: PlaybackSnapshot): List<String> {
    val d = snapshot.diagnostics
    val fps = (d.renderedFps ?: d.nominalFps)?.takeIf { it > 0 }?.let { "%.0f fps".format(it) }
    val codec = d.videoCodec?.substringBefore('.')?.uppercase()?.let {
        when {
            it.startsWith("AVC") -> "H.264"
            it.startsWith("HEV") || it.startsWith("HVC") -> "HEVC"
            it.startsWith("VP09") || it == "VP9" -> "VP9"
            it.startsWith("AV01") -> "AV1"
            else -> it.take(6)
        }
    }
    return listOfNotNull(snapshot.activeQuality, fps, codec, "CC".takeIf { snapshot.subtitleEnabled && snapshot.subtitleKey != null })
}

/** "ends 1:01 AM" at normal speed, for the clock; null for live or before the length is known. */
@Composable
private fun endsAtText(snapshot: PlaybackSnapshot): String? {
    if (snapshot.isLive || snapshot.durationMs <= 0) return null
    val context = androidx.compose.ui.platform.LocalContext.current
    val leftMs = ((snapshot.durationMs - snapshot.positionMs).coerceAtLeast(0) / snapshot.speed.coerceAtLeast(0.25f)).toLong()
    // To the minute, so it doesn't change every second.
    val at = (System.currentTimeMillis() + leftMs) / 60_000L * 60_000L
    return remember(at) { "ends " + android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(at)) }
}

/**
 * Each chapter's name over its own part of the bar; the one playing is bold. A part too
 * narrow for a few letters keeps its place but shows no name.
 */
@Composable
internal fun ChapterLabels(live: () -> PlaybackSnapshot) {
    val snapshot = live()
    val duration = snapshot.durationMs
    val chapters = snapshot.chapters
    if (chapters.size < 2 || duration <= 0 || snapshot.isLive) return
    val current = chapters.indexOfLast { it.startSeconds * 1000L <= snapshot.positionMs }
    Row(Modifier.fillMaxWidth().height(18.dp), verticalAlignment = Alignment.CenterVertically) {
        chapters.forEachIndexed { index, chapter ->
            val end = chapters.getOrNull(index + 1)?.startSeconds?.times(1000L) ?: duration
            val share = ((end - chapter.startSeconds * 1000L).toFloat() / duration).coerceAtLeast(0.001f)
            if (share < MIN_LABEL_SHARE) {
                Spacer(Modifier.weight(share))
            } else {
                Text(
                    chapter.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (index == current) FontWeight.Bold else FontWeight.Normal,
                    color = if (index == current) TvColors.Text else TvColors.Text.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(share).padding(end = 6.dp),
                )
            }
        }
    }
}

/**
 * Under the bar, as on the phone: where you are at the left end, the time left (−12:40) at
 * the right end. The chapter sits centred between them when the labels above the bar
 * aren't shown; the only text that changes as the video plays.
 */
@Composable
internal fun TimeRow(live: () -> PlaybackSnapshot) {
    val snapshot = live()
    Row(Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            PlayerUi.formatTime(snapshot.positionMs),
            color = TvColors.Text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1,
        )
        // One chapter has no names over the bar, so it shows here.
        val chapter = currentChapter(snapshot)?.takeIf { snapshot.chapters.size < 2 }
        Text(
            chapter?.uppercase().orEmpty(),
            color = TvColors.Text.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium, letterSpacing = 1.4.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
        )
        Text(
            when {
                snapshot.isLive -> "LIVE"
                snapshot.durationMs <= 0 -> ""
                else -> PlayerUi.remainingLabel(snapshot.positionMs, snapshot.durationMs)
            },
            color = if (snapshot.isLive) TvColors.Red else TvColors.Text.copy(alpha = 0.75f),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1,
        )
    }
}

/** Up next with a countdown, as on YouTube TV; it plays when the count runs out. */
@Composable
private fun UpNextCard(card: TvCard, remainingMs: () -> Long?, onPlay: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    var left by remember(card.key) { mutableIntStateOf(remainingMs()?.let(::upNextSeconds) ?: UP_NEXT_SECONDS) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(card.key) {
        requestFocusSoon(focus)
        // Came in before the end: count down what's left of the video (a pause holds it),
        // and the next one starts the moment this one ends.
        var followedVideo = false
        while (true) {
            val remaining = remainingMs() ?: break
            followedVideo = true
            left = upNextSeconds(remaining)
            delay(UP_NEXT_TICK_MS)
        }
        if (!followedVideo) {
            // The video had already ended (the next pick arrived late): a short countdown.
            while (left > 0) { delay(1_000L); left-- }
        }
        onPlay()
    }
    Column(modifier.width(380.dp).background(Color(0xE6181818), TvSharp.Slab).padding(18.dp)) {
        Text("Up next in $left", style = MaterialTheme.typography.titleSmall, color = TvColors.Muted)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(card.artwork, Modifier.width(140.dp).height(79.dp).clip(RoundedCornerShape(8.dp)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(card.title, style = MaterialTheme.typography.titleSmall, color = TvColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                card.author?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TvColors.Muted, maxLines = 1) }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FrostPill("Play now", onPlay, Modifier.focusRequester(focus))
            FrostPill("Cancel", onCancel)
        }
    }
}

/** The end of a video with nothing to play next. */
@Composable
private fun EndCard(onReplay: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusSoon(focus) }
    Row(modifier.background(Color.Black.copy(alpha = 0.6f), TvSharp.Slab).padding(18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FrostPill("Replay", onReplay, Modifier.focusRequester(focus))
        FrostPill("Back", onBack)
    }
}

private fun currentChapter(snapshot: PlaybackSnapshot): String? = chapterAt(snapshot, snapshot.positionMs)

/** The name of the chapter playing at [positionMs]; null with no chapters. */
internal fun chapterAt(snapshot: PlaybackSnapshot, positionMs: Long): String? =
    snapshot.chapters.lastOrNull { it.startSeconds * 1000L <= positionMs }?.title?.takeIf { it.isNotBlank() }

private val CHAPTER_GAP = 4.dp
/** Like, Dislike, Save, Comments, Description, Download. */
/** How much the buttons without focus fade while one has it. */
private const val DIMMED = 0.6f
private val BUTTON_GAP = 8.dp
private val DOCK_RADIUS = 12.dp
/** The TV's chip is weak: the frost follows the video three times a second. */
private val OK_KEYS = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

/** "4K", "1440", "1080": the quality playing, short enough for a round button; null when unknown. */
internal fun qualityBadge(label: String?): String? {
    val lines = label?.trim()?.takeWhile { it.isDigit() }?.toIntOrNull() ?: return null
    return when {
        lines >= 4320 -> "8K"
        lines >= 2160 -> "4K"
        else -> lines.toString()
    }
}
/** Every button in the dock is one size; Play, in the middle, is the same height and half as wide again. */
private val CONTROL_SIZE = 44.dp
private val PLAY_SIZE = 44.dp
private val DOCK_HEIGHT = 56.dp
/** A chapter under 5% of the bar, about 43 dp, is too narrow for its name. */
private const val MIN_LABEL_SHARE = 0.05f
private const val OVERLAY_DARK = 0.94f

/**
 * The progress bar takes focus first when the controls come up, as on YouTube TV: left and
 * right seek (further the longer they are held), OK plays or pauses, down reaches the buttons.
 */
@Composable
private fun Scrubber(
    live: () -> PlaybackSnapshot,
    engine: PlaybackApi,
    modifier: Modifier = Modifier,
    seekBase: () -> Long? = { null },
    onScrubbing: (Boolean) -> Unit = {},
) {
    val snapshot = live()
    var focused by remember { mutableStateOf(false) }
    // Left and right move a target with a preview frame over it, as on YouTube TV; the video
    // jumps there once the presses stop, instead of seeking on every press.
    var target by remember { mutableStateOf<Long?>(null) }
    var presses by remember { mutableIntStateOf(0) }
    LaunchedEffect(presses) {
        val pending = target ?: return@LaunchedEffect
        delay(SCRUB_SETTLE_MS)
        engine.seekTo(pending)
        // Keep the playhead on the target until the player reports the new spot.
        delay(SCRUB_HOLD_MS)
        target = null
    }
    val duration = snapshot.durationMs.coerceAtLeast(1)
    // The preview frame needs the room above the bar, so the overlay is told while one is up.
    val previewing = target != null && !snapshot.isLive
    LaunchedEffect(previewing) { onScrubbing(previewing) }
    Column(modifier.fillMaxWidth()) {
        val shown = target
        if (shown != null && !snapshot.isLive) {
            ScrubPreview(snapshot, shown, duration)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(24.dp)
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    val step = seekStep(event.nativeKeyEvent.repeatCount, snapshot.durationMs)
                    when (event.key) {
                        Key.DirectionLeft, Key.DirectionRight -> {
                            // From the spot already being picked, else where a seek just made is
                            // about to land, else where the video is.
                            val from = target ?: seekBase() ?: snapshot.positionMs
                            target = seekTarget(from, if (event.key == Key.DirectionLeft) -step else step, snapshot.durationMs)
                            presses++
                            true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            // A held OK repeats: only the press itself counts, or the video would
                            // flick between playing and paused. Seeking now also restarts the
                            // settle wait, which then finds no target.
                            if (event.nativeKeyEvent.repeatCount == 0) {
                                target?.let { engine.seekTo(it); target = null; presses++ } ?: engine.playOrPause()
                            }
                            true
                        }
                        else -> false
                    }
                }
                .focusable(),
            contentAlignment = Alignment.Center,
        ) {
            ProgressBar(snapshot, thick = focused, headMs = target)
        }
    }
}

/** The frame at the scrub target and its time, floating over that spot on the bar. */
@Composable
private fun ScrubPreview(snapshot: PlaybackSnapshot, targetMs: Long, durationMs: Long) {
    val fraction = (targetMs.toFloat() / durationMs).coerceIn(0f, 1f)
    val frame = snapshot.storyboard?.frame(targetMs, durationMs)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        val width = PREVIEW_WIDTH
        val left = (maxWidth * fraction - width / 2).coerceIn(0.dp, (maxWidth - width).coerceAtLeast(0.dp))
        Column(Modifier.offset(x = left).width(width), horizontalAlignment = Alignment.CenterHorizontally) {
            frame?.let { StoryboardFrameImage(it, width) }
            Text(
                PlayerUi.formatTime(targetMs) + (chapterAt(snapshot, targetMs)?.let { "  •  $it" } ?: ""),
                color = TvColors.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

/** One cell of YouTube's preview sheet; the last sheet stays up while the next one loads. */
@Composable
private fun StoryboardFrameImage(frame: com.hhst.youtubelite.extractor.StoryboardFrame, width: androidx.compose.ui.unit.Dp) {
    var sheet by remember { mutableStateOf<Pair<String, android.graphics.Bitmap>?>(null) }
    LaunchedEffect(frame.url) {
        com.hhst.youtubelite.core.YoutubeThumbnail.await(frame.url)?.let { sheet = frame.url to it }
    }
    val height = width * frame.height / frame.width.coerceAtLeast(1)
    val loaded = sheet?.second
    Box(Modifier.size(width, height).clip(RoundedCornerShape(10.dp)).background(Color.Black)) {
        if (loaded != null) {
            val image = remember(loaded) { loaded.asImageBitmap() }
            // The frame from the newest sheet when it's in, else the same cell of the last one.
            Canvas(Modifier.fillMaxSize()) {
                val cellW = image.width / frame.columns.coerceAtLeast(1)
                val cellH = image.height / frame.rows.coerceAtLeast(1)
                drawImage(
                    image,
                    srcOffset = androidx.compose.ui.unit.IntOffset(frame.column * cellW, frame.row * cellH),
                    srcSize = androidx.compose.ui.unit.IntSize(cellW, cellH),
                    dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()),
                )
            }
        }
    }
}

/**
 * Settings' skip step a press (10 s unless changed). Held down, the steps grow the longer the key is held, and on a long video they
 * grow with its length too (a share of it), so a three-hour video crosses as quickly as a short one.
 */
internal fun seekStep(repeatCount: Int, durationMs: Long = 0L): Long {
    val (floor, share) = when {
        repeatCount >= 35 -> 120_000L to 50
        repeatCount >= 20 -> 60_000L to 100
        repeatCount >= 8 -> 30_000L to 200
        else -> return com.hhst.youtubelite.player.PlaybackDefaults.seekStepMs()
    }
    return maxOf(floor, if (durationMs > 0) durationMs / share else 0L)
}

/** [fromMs] moved by [deltaMs], kept inside the video; a length that isn't known yet (0) doesn't limit it. */
internal fun seekTarget(fromMs: Long, deltaMs: Long, durationMs: Long): Long =
    (fromMs + deltaMs).coerceIn(0L, if (durationMs > 0) durationMs else Long.MAX_VALUE)

/**
 * Moves focus to [requester] once its target is on screen, trying for about a second; true
 * when it landed. A request for something not on screen yet (or one that was refused) comes
 * back false rather than throwing, and is tried again on the next frame.
 */
internal suspend fun requestFocusSoon(requester: FocusRequester): Boolean {
    repeat(FOCUS_TRIES) {
        if (runCatching { requester.requestFocus() }.getOrDefault(false)) return true
        withFrameNanos { }
    }
    return false
}

/** Played in white, buffered in grey, split at chapters, with SponsorBlock parts coloured by kind. */
@Composable
internal fun ProgressBar(snapshot: PlaybackSnapshot, thick: Boolean = false, headMs: Long? = null) {
    val duration = snapshot.durationMs.coerceAtLeast(1)
    val played = ((headMs ?: snapshot.positionMs).toFloat() / duration).coerceIn(0f, 1f)
    val buffered = (snapshot.bufferedPositionMs.toFloat() / duration).coerceIn(played, 1f)
    val chapterStarts = snapshot.chapters.map { it.startSeconds * 1000f / duration }.filter { it > 0f && it < 1f }
    val sponsors = snapshot.sponsorSegments.map { it to ((it.startMs.toFloat() / duration).coerceIn(0f, 1f) to (it.endMs.toFloat() / duration).coerceIn(0f, 1f)) }
    val accent = com.hhst.youtubelite.ui.design.DesignTokens.Accent
    // The cinematic line, as on the phone: a thin track, red for played, a white thumb.
    // Drawn offscreen so the chapter gaps cut clean through the bar, showing the video behind.
    Box(Modifier.fillMaxWidth().height(THUMB_SIZE * 1.6f), contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxWidth().height(THUMB_SIZE * 1.6f)
        .graphicsLayer(compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen)) {
        val h = (if (thick) BAR_FOCUSED else BAR_THIN).toPx()
        val top = (size.height - h) / 2
        val corner = CornerRadius(h / 2, h / 2)
        drawRoundRect(Color.White.copy(alpha = 0.28f), topLeft = Offset(0f, top), size = Size(size.width, h), cornerRadius = corner)
        drawRoundRect(Color.White.copy(alpha = 0.45f), topLeft = Offset(0f, top), size = Size(size.width * buffered, h), cornerRadius = corner)
        drawRoundRect(accent, topLeft = Offset(0f, top), size = Size(size.width * played, h), cornerRadius = corner)
        // SponsorBlock parts in their usual colours, over the played part too, as on the phone.
        sponsors.forEach { (segment, range) ->
            val (start, end) = range
            drawRect(PlayerUi.segmentColor(segment.category), topLeft = Offset(size.width * start, top), size = Size(size.width * (end - start), h))
        }
        // Chapter gaps, as in the YouTube TV bar: a clear cut between each chapter.
        val gap = CHAPTER_GAP.toPx()
        chapterStarts.forEach { start ->
            drawRect(Color.Black, topLeft = Offset(size.width * start - gap / 2, 0f), size = Size(gap, size.height),
                blendMode = androidx.compose.ui.graphics.BlendMode.Clear)
        }
    }
    // The white thumb, a little bigger while the bar has focus. Drawn outside the offscreen layer,
    // which clips to the bar: at 0:00 and at the end half the thumb hangs past the bar's ends.
    Canvas(Modifier.fillMaxWidth().height(THUMB_SIZE * 1.6f)) {
        val r = (if (thick) THUMB_SIZE * 1.4f else THUMB_SIZE).toPx() / 2
        drawCircle(Color.Black.copy(alpha = 0.35f), radius = r + 2.dp.toPx(), center = Offset(size.width * played, size.height / 2 + 1.dp.toPx()))
        drawCircle(Color.White, radius = r, center = Offset(size.width * played, size.height / 2))
    }
    }
}

private val BAR_THIN = 3.dp
private val BAR_FOCUSED = 6.dp
private val THUMB_SIZE = 10.dp

/** What the TV is actually doing, to compare buffering against other apps on the same TV. */
@Composable
internal fun StatsOverlay(live: () -> PlaybackSnapshot, modifier: Modifier = Modifier) {
    val lines = statsLines(live())
    Column(
        modifier
            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        lines.forEach { line ->
            Text(line, color = TvColors.Text, fontFamily = FontFamily.Monospace, fontSize = 14.sp)
        }
    }
}

internal fun statsLines(snapshot: PlaybackSnapshot): List<String> {
    val d = snapshot.diagnostics
    val fps = d.renderedFps ?: d.nominalFps
    val size = if (d.width != null && d.height != null) "${d.width}x${d.height}" else "?"
    val ahead = ((snapshot.bufferedPositionMs - snapshot.positionMs) / 1000).coerceAtLeast(0)
    return listOfNotNull(
        "Video   $size" + (fps?.let { " @ %.0f fps".format(it) } ?: "") + (snapshot.activeQuality?.let { "  ($it)" } ?: ""),
        "Codec   ${d.videoCodec ?: "?"} / ${d.audioCodec ?: "?"}",
        d.videoDecoder?.let { "Decoder $it" },
        "Bitrate " + listOfNotNull(d.videoBitrate?.let { "%.1f Mbps".format(it / 1_000_000f) },
            d.audioBitrate?.let { "${it / 1000} kbps" }).joinToString(" + ").ifEmpty { "?" },
        "Buffer  ${ahead}s ahead",
        "Stalls  ${d.bufferCount} (${"%.1f".format(d.bufferingMs / 1000f)}s)",
        "Frames  ${d.droppedFrames} dropped of ${d.renderedFrames}",
        d.firstFrameMs?.let { "Start   ${it}ms to first frame" },
    )
}

private const val WARM_NEXT_MS = 20_000L
private const val CAPTION_STYLE = "caption-style"
private val MEDIA_KEYS = setOf(Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause, Key.MediaFastForward, Key.MediaRewind,
    Key.MediaNext, Key.MediaPrevious, Key.MediaStop, Key.Captions, Key.Info)
/** The keys that bring the hidden controls up without doing anything else. */
private val SHOW_CONTROLS_KEYS = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.DirectionUp, Key.DirectionDown)
private const val NOTICE_MS = 3_000L
/** How much of the recommended part shows while closed: just its label, as a hint that Down opens it. */
private val RELATED_PEEK = 32.dp
private const val STATS = "stats"
private const val FADE_IN_MS = 150
private const val PANEL_IN_MS = com.hhst.youtubelite.player.surface.ChoiceMotion.ENTER_MS
private const val PANEL_OUT_MS = com.hhst.youtubelite.player.surface.ChoiceMotion.EXIT_MS
private const val SCRUB_SETTLE_MS = 650L
private const val SCRUB_HOLD_MS = 400L
private val PREVIEW_WIDTH = 240.dp
private const val FADE_OUT_MS = 320
private const val DOWNLOAD = "download"
private const val GO_TO_CHANNEL = "channel"
private const val SUBSCRIBE = "subscribe"
private const val FOCUS_TRIES = 60
private const val CONTROLS_HIDE_MS = 5_000L
private const val HIDDEN_SEEK_SETTLE_MS = 350L
private const val UP_NEXT_SECONDS = 8
private const val UP_NEXT_TICK_MS = 250L
/** The Up next card comes in this long before the end... */
internal const val UP_NEXT_LEAD_MS = 10_000L
/** ...of a video at least this long; a shorter one (a Short) gets it once it has ended. */
internal const val UP_NEXT_MIN_VIDEO_MS = 60_000L

/** Whether the Up next card should be on screen already, while the video still plays its last seconds. */
internal fun upNextLead(s: PlaybackSnapshot): Boolean {
    if (s.isLive || s.ended || s.durationMs < UP_NEXT_MIN_VIDEO_MS) return false
    // Looping the video or pausing at its end means nothing follows it.
    if (s.loopMode != com.hhst.youtubelite.player.engine.LoopMode.QUEUE_NEXT &&
        s.loopMode != com.hhst.youtubelite.player.engine.LoopMode.QUEUE_RANDOM) return false
    return s.durationMs - s.positionMs in 1..UP_NEXT_LEAD_MS
}

/** Whole seconds left, rounded up, so the card says 1 until the very end and never 0 early. */
internal fun upNextSeconds(remainingMs: Long): Int = ((remainingMs.coerceAtLeast(0L) + 999L) / 1000L).toInt()
private const val QUEUE_PREFETCH = 3
