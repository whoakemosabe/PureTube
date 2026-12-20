package com.hhst.youtubelite.tv.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.hhst.youtubelite.channel.domain.membershipJoinUrl
import com.hhst.youtubelite.tv.FrostPill
import com.hhst.youtubelite.tv.TvColors
import com.hhst.youtubelite.tv.TvLogShare
import com.hhst.youtubelite.tv.TvMenuRow
import com.hhst.youtubelite.tv.TvSidePanel
import com.hhst.youtubelite.tv.requestFocusSoon
import com.hhst.youtubelite.ui.design.Artwork
import kotlinx.coroutines.launch

/**
 * A channel page, YouTube TV style: the channel's banner fading into the page behind its picture,
 * name, details and description, then Subscribe, Join and the tabs as pills, then the tab: Home's
 * shelves as rows, every other tab as a grid of tiles.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ChannelScreen(model: TvChannelModel, onPlay: (TvCard, List<TvCard>) -> Unit, onOpen: (TvCard) -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val header = state.header
    // Entering this page lands on its first video. Until the channel itself is read there is no
    // grid to say "still loading", so the page says it.
    val entry = LocalTvEntry.current
    val showsGrid = !state.loading && !state.failed && header != null
    SideEffect { if (!showsGrid) entry?.loading = state.loading }
    DisposableEffect(entry) { onDispose { entry?.loading = false } }
    // Members-only videos are read once the header is in; the Members pill and Join show if any.
    val members = if (header != null) model.list(TvChannelTab.Members) else null
    val membersState = members?.state?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(members) { members?.loadFirst() }
    val hasMembers = membersState?.cards?.isNotEmpty() == true
    val joinable = header?.joinable == true || hasMembers
    // A member's account plays the members-only videos: then Join reads Member and does nothing.
    val firstMembersVideo = membersState?.cards?.firstOrNull()?.videoId
    val member by produceState(false, firstMembersVideo) {
        value = firstMembersVideo?.let { model.membership(it) } == true
    }
    var joining by remember { mutableStateOf(false) }
    val joinPill = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        header?.banner?.takeIf(String::isNotBlank)?.let { banner ->
            Box(Modifier.fillMaxWidth().height(BANNER_HEIGHT)) {
                Artwork(banner, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    0f to TvColors.Background.copy(alpha = 0.35f), 1f to TvColors.Background)))
            }
        }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(start = 40.dp, top = 36.dp, end = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                header?.avatar?.takeIf(String::isNotBlank)?.let {
                    Artwork(it, Modifier.size(96.dp).clip(CircleShape))
                    Spacer(Modifier.width(24.dp))
                }
                Column(Modifier.weight(1f, fill = false)) {
                    Text(header?.name ?: "Channel", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                        color = TvColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val meta = listOfNotNull(header?.handle, header?.subscribers, header?.videoCount).filter(String::isNotBlank).joinToString(" • ")
                    if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodyLarge, color = TvColors.Muted, maxLines = 1)
                    header?.description?.lineSequence()?.firstOrNull(String::isNotBlank)?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = TvColors.Muted, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 720.dp).padding(top = 4.dp))
                    }
                }
            }
            when {
                state.loading -> Text("Loading…", color = TvColors.Muted, modifier = Modifier.padding(start = 40.dp, top = 24.dp))
                state.failed || header == null -> Column(Modifier.padding(start = 40.dp, top = 24.dp)) {
                    Text("Couldn't load this channel.", color = TvColors.Muted)
                    Spacer(Modifier.height(12.dp))
                    FrostPill("Try again", model::load)
                }
                else -> {
                    Row(
                        Modifier.padding(start = 40.dp, top = 18.dp, bottom = 4.dp).focusRestorer(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FrostPill(
                            when {
                                state.busy -> "…"
                                state.subscribed == true -> "Subscribed"
                                else -> "Subscribe"
                            },
                            model::toggleSubscribe,
                            active = state.subscribed == true,
                            bell = state.subscribed == true,
                        )
                        if (joinable) FrostPill(if (member) "✓ Member" else "Join", { if (!member) joining = true },
                            Modifier.focusRequester(joinPill), active = member)
                        Spacer(Modifier.width(14.dp))
                        TvChannelTab.entries.filter { tab ->
                            when (tab) {
                                TvChannelTab.Home -> header.hasHome
                                TvChannelTab.Members -> hasMembers
                                else -> true
                            }
                        }.forEach { tab ->
                            FrostPill(tab.label, { model.selectTab(tab) }, selected = tab == state.tab)
                        }
                    }
                    state.notice?.let {
                        Text(it, color = TvColors.Muted, modifier = Modifier.padding(start = 40.dp, top = 4.dp))
                    }
                    key(state.tab) {
                        if (state.tab == TvChannelTab.Home) ChannelHomeRows(
                            model = model.list(TvChannelTab.Home),
                            onPlay = onPlay,
                            onOpen = onOpen,
                            placeKey = channelPlace(model.channelId, TvChannelTab.Home),
                        ) else CardGrid(
                            title = null,
                            model = model.list(state.tab),
                            onPlay = onPlay,
                            onOpen = onOpen,
                            tall = state.tab == TvChannelTab.Shorts,
                            // Each tab keeps its own spot, to come back to after a video.
                            placeKey = channelPlace(model.channelId, state.tab),
                            enters = true,
                        )
                    }
                }
            }
        }
        if (joining && header != null) {
            val close = {
                joining = false
                scope.launch { requestFocusSoon(joinPill) }
                Unit
            }
            BackHandler(onBack = close)
            TvSidePanel("Join ${header.name}", eyebrow = "Membership") { JoinPanel(header.id, close) }
        }
    }
}

/**
 * Home's shelves, each a row of tiles under its name, as on the phone. Entering the page lands
 * on the first tile; back from a video lands on the tile that was played.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ChannelHomeRows(model: TvListModel, onPlay: (TvCard, List<TvCard>) -> Unit, onOpen: (TvCard) -> Unit, placeKey: String) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(model) { model.loadFirst() }
    val places = LocalTvPlaces.current
    val saved = remember(placeKey) { places[placeKey] }
    var focusedKey by remember { mutableStateOf(saved?.focusedKey) }
    val groups = remember(state.cards) { homeGroups(state.cards) }
    val column = rememberLazyListState(saved?.index ?: 0, saved?.offset ?: 0)
    DisposableEffect(placeKey) {
        onDispose { places[placeKey] = TvPlace(column.firstVisibleItemIndex, column.firstVisibleItemScrollOffset, focusedKey) }
    }
    val entry = LocalTvEntry.current
    val showsTiles = !state.loading && !state.failed && state.cards.isNotEmpty()
    SideEffect {
        entry?.loading = state.loading
        entry?.tiles = showsTiles
    }
    DisposableEffect(entry) {
        onDispose {
            entry?.loading = false
            entry?.tiles = false
        }
    }
    val firstTile = remember { FocusRequester() }
    val restore = remember { FocusRequester() }
    LaunchedEffect(entry?.pending, showsTiles) {
        if (entry?.pending != true || !showsTiles) return@LaunchedEffect
        withFrameNanos { }
        val back = saved?.focusedKey?.let { key -> state.cards.any { it.key == key } } == true &&
            runCatching { restore.requestFocus() }.getOrDefault(false)
        if (back || requestFocusSoon(firstTile)) entry.pending = false
    }
    when {
        state.loading -> Message("Loading…")
        state.failed -> RetryMessage("Couldn't load this.", model::reload)
        groups.isEmpty() -> Message("Nothing here yet.")
        else -> LazyColumn(
            state = column,
            modifier = Modifier.fillMaxSize().focusRestorer(),
            contentPadding = PaddingValues(top = 16.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            itemsIndexed(groups, key = { index, group -> "$index:${group.first}" }) { groupIndex, (title, cards) ->
                Column(Modifier.fillMaxWidth()) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = TvColors.Text,
                        modifier = Modifier.padding(start = 40.dp, bottom = 10.dp))
                    val savedIndex = cards.indexOfFirst { it.key == saved?.focusedKey }
                    val row = rememberLazyListState((savedIndex - 1).coerceAtLeast(0))
                    LazyRow(
                        state = row,
                        modifier = Modifier.fillMaxWidth().focusRestorer(),
                        contentPadding = PaddingValues(start = 40.dp, end = 48.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        itemsIndexed(cards, key = { _, card -> card.key }) { index, card ->
                            var target: Modifier = Modifier.width(HOME_TILE)
                            if (card.key == saved?.focusedKey) target = target.focusRequester(restore)
                            if (groupIndex == 0 && index == 0) target = target.focusRequester(firstTile)
                            VideoTile(
                                card,
                                onClick = { if (card.videoId != null) onPlay(card, cards) else onOpen(card) },
                                onFocused = { focusedKey = card.key },
                                modifier = target,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * A membership is bought on YouTube, never on the TV: the phone's camera reads the code and opens
 * the channel's join page there. Same Google account, and members-only videos play here too.
 */
@Composable
private fun JoinPanel(channelId: String, onDone: () -> Unit) {
    val url = membershipJoinUrl(channelId)
    val qr = remember(url) { runCatching { TvLogShare.qrBitmap(url, QR_PIXELS).asImageBitmap() }.getOrNull() }
    val done = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusSoon(done) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Memberships are paid on YouTube. Point your phone's camera at the code to open this channel's join page.",
            color = TvColors.Text, style = MaterialTheme.typography.bodyLarge)
        qr?.let { Image(it, contentDescription = "Code for the join page", modifier = Modifier.size(220.dp)) }
        Text("Join with the Google account this TV is signed in with, and members-only videos play here.",
            color = TvColors.Muted, style = MaterialTheme.typography.bodyMedium)
        TvMenuRow("Done", onDone, Modifier.focusRequester(done))
    }
}

private val BANNER_HEIGHT = 300.dp
private val HOME_TILE = 300.dp
private const val QR_PIXELS = 360
