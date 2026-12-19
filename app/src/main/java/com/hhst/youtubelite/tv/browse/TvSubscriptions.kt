package com.hhst.youtubelite.tv.browse

import com.hhst.youtubelite.tv.pickedMark

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.hhst.youtubelite.subscriptions.data.SubscriptionsFilter
import com.hhst.youtubelite.tv.TvColors
import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.ui.design.Artwork
import kotlinx.coroutines.delay

/**
 * Subscriptions as on YouTube TV: your channels down the left (All, the most relevant, then
 * A–Z), and the videos of the one picked on the right. Resting on a channel shows its videos;
 * pressing it opens the channel's page.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SubscriptionsSection(
    browse: TvBrowseModels,
    feed: TvListModel,
    filter: SubscriptionsFilter,
    onPlay: (TvCard, List<TvCard>) -> Unit,
    onOpen: (TvCard) -> Unit,
) {
    val directory = browse.list(TvSection.Channels)
    val channels by directory.state.collectAsStateWithLifecycle()
    LaunchedEffect(directory) { directory.loadFirst() }
    // Read every page, so A–Z holds every channel.
    LaunchedEffect(channels.cards.size, channels.done, channels.appending, channels.appendFailed) {
        if (!channels.done && !channels.appending && !channels.appendFailed && channels.cards.isNotEmpty()) directory.loadMore()
    }
    val cards = channels.cards.filter { it.channelId != null }
    val relevant = remember(cards) { subscriptionsRelevant(cards) }
    val alphabetical = remember(cards) { subscriptionsAlphabetical(cards) }
    var picked by rememberSaveable { mutableStateOf(ALL) }
    var resting by remember { mutableStateOf<String?>(null) }
    // The right side follows focus once it rests, so holding the D-pad doesn't read every channel.
    LaunchedEffect(resting) {
        val next = resting ?: return@LaunchedEffect
        delay(CHANNEL_SETTLE_MS)
        picked = next
    }
    val pickedCard = cards.firstOrNull { it.channelId == picked }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(LIST_WIDTH).fillMaxHeight()) {
            SectionTitle(TvSection.Subscriptions.label)
            LazyColumn(
                modifier = Modifier.fillMaxSize().focusRestorer(),
                contentPadding = PaddingValues(start = 28.dp, end = 12.dp, top = 4.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item(key = "all") {
                    SubscriptionChannelRow("All", null, fresh = false, selected = picked == ALL,
                        onFocused = { resting = ALL }, onClick = { resting = ALL; picked = ALL })
                }
                items(relevant, key = { "r-" + it.key }) { card ->
                    SubscriptionChannelRow(card.title, card.artwork, card.fresh, picked == card.channelId,
                        onFocused = { resting = card.channelId }, onClick = { onOpen(card) })
                }
                if (alphabetical.size > relevant.size) {
                    item(key = "az") {
                        Text("A–Z", color = TvColors.Muted, style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(start = 12.dp, top = 14.dp, bottom = 6.dp))
                    }
                    items(alphabetical, key = { "a-" + it.key }) { card ->
                        SubscriptionChannelRow(card.title, card.artwork, card.fresh, picked == card.channelId,
                            onFocused = { resting = card.channelId }, onClick = { onOpen(card) })
                    }
                }
                when {
                    channels.loading -> item(key = "loading") { ListNote("Loading…") }
                    channels.failed -> item(key = "failed") { ListNote("Couldn't load your channels.") }
                }
            }
        }
        Box(Modifier.padding(top = 96.dp, bottom = 24.dp).width(1.dp).fillMaxHeight().background(com.hhst.youtubelite.tv.TvSharp.Edge))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            // On the same line as "Subscriptions" on the left, in the same size, a step quieter.
            Text(pickedCard?.title ?: "Most relevant", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                color = TvColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 24.dp, top = 28.dp, end = 48.dp, bottom = 8.dp))
            if (pickedCard == null) {
                // The filters stay where they are while the list under them changes, so the one just pressed keeps focus.
                ChipRow(TV_SUBSCRIPTION_FILTERS, filter, { it.label() }, browse::filterSubscriptions,
                    Modifier.padding(start = 24.dp, bottom = 4.dp))
                key(feed) {
                    CardGrid(null, feed, onPlay = onPlay, onOpen = onOpen, placeKey = TvSection.Subscriptions.name,
                        columnCount = GRID_COLUMNS, startPadding = 24.dp)
                }
            } else {
                val channelFeed = browse.channelFeed(picked)
                key(channelFeed) {
                    CardGrid(null, channelFeed, onPlay = onPlay, onOpen = onOpen, placeKey = "sub-$picked",
                        columnCount = GRID_COLUMNS, startPadding = 24.dp)
                }
            }
        }
    }
}

@Composable
private fun SubscriptionChannelRow(
    name: String,
    avatar: String?,
    fresh: Boolean,
    selected: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
) {
    // Squared like every other highlight on the TV; the channel on the right carries the accent mark.
    val shape = com.hhst.youtubelite.tv.TvSharp.Control
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(44.dp).onFocusChanged { if (it.isFocused) onFocused() }
            .pickedMark(selected, com.hhst.youtubelite.ui.design.DesignTokens.Accent),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) com.hhst.youtubelite.tv.TvSharp.Picked else Color.Transparent,
            contentColor = TvColors.Text,
            focusedContainerColor = TvColors.Focused,
            focusedContentColor = TvColors.OnFocused,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                if (avatar == null) com.hhst.youtubelite.ui.design.AppIcon(AppIcon.Subscriptions, Modifier.size(22.dp), androidx.tv.material3.LocalContentColor.current)
                else Artwork(avatar, Modifier.size(32.dp).clip(CircleShape))
                if (fresh) Box(Modifier.align(Alignment.BottomEnd).size(9.dp).background(NEW_DOT, CircleShape))
            }
            Spacer(Modifier.width(14.dp))
            Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ListNote(text: String) {
    Text(text, color = TvColors.Muted, modifier = Modifier.padding(start = 12.dp, top = 12.dp))
}

/** YouTube lists your channels most relevant first: the top few in its order lead the list. */
internal fun subscriptionsRelevant(cards: List<TvCard>): List<TvCard> = cards.take(RELEVANT_CHANNELS)

/** Every channel by name, ignoring case and a leading "@". */
internal fun subscriptionsAlphabetical(cards: List<TvCard>): List<TvCard> =
    cards.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title.trim().removePrefix("@") })

private const val ALL = ""
private const val RELEVANT_CHANNELS = 8
private const val CHANNEL_SETTLE_MS = 300L
private const val GRID_COLUMNS = 2
private val LIST_WIDTH = 290.dp
private val NEW_DOT = Color(0xFF3EA6FF)
