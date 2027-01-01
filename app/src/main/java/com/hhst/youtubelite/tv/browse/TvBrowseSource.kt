package com.hhst.youtubelite.tv.browse

import com.hhst.youtubelite.data.media.ContentRepositories
import com.hhst.youtubelite.data.media.MediaSession
import com.hhst.youtubelite.home.domain.FeedItem
import com.hhst.youtubelite.home.domain.FeedVisibility
import com.hhst.youtubelite.library.domain.HistoryEntry
import com.hhst.youtubelite.playlist.domain.PlaylistEntry
import com.hhst.youtubelite.playlist.domain.PlaylistSummary
import com.hhst.youtubelite.channel.domain.ChannelVideo
import com.hhst.youtubelite.explore.domain.ExploreCategory
import com.hhst.youtubelite.search.domain.SearchChannel
import com.hhst.youtubelite.search.domain.SearchFilters
import com.hhst.youtubelite.data.media.SearchRowSet
import com.hhst.youtubelite.search.domain.SearchResult
import com.hhst.youtubelite.shorts.domain.ShortItem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import com.hhst.youtubelite.subscriptions.data.SubscriptionsFilter
import com.hhst.youtubelite.watch.domain.WatchRelated

/** One tile on a TV screen: a video to play or a playlist to open. */
data class TvCard(
    val key: String,
    val title: String,
    val subtitle: String,
    val artwork: String,
    val videoId: String? = null,
    val playlistId: String? = null,
    val author: String? = null,
    val duration: String = "",
    val progress: Float? = null,
    val live: Boolean = false,
    /** A channel to open instead of a video or playlist. */
    val channelId: String? = null,
    /** A Short: a tall tile, and the player keeps going through its list. */
    val short: Boolean = false,
    /** A subscribed channel with videos you haven't seen. */
    val fresh: Boolean = false,
    /** The channel a video belongs to, for its menu's "Open channel". */
    val ownerId: String? = null,
    /** The YouTube Home shelf this came in, so TV Home can show YouTube's shelves by name. */
    val group: String? = null,
    /** YouTube badged it "Members only". */
    val membersOnly: Boolean = false,
)

/** One page of tiles and the cursor for the next, if the list goes on. */
data class TvPage(val cards: List<TvCard>, val next: String? = null)

/**
 * The TV's sections, in sidebar order, laid out like SmartTube's: your feeds first, then
 * the topic feeds, then this TV's own pages. [explore] names a topic's Explore category.
 */
enum class TvSection(val label: String, val needsAccount: Boolean = false, val explore: String? = null) {
    Search("Search"),
    Home("Home"),
    Shorts("Shorts"),
    Subscriptions("Subscriptions", needsAccount = true),
    /** Read for Subscriptions' channel list; it has no screen or sidebar entry of its own. */
    Channels("Channels", needsAccount = true),
    /** History, Playlists, Watch later and Downloads under one entry, as on YouTube TV. */
    Library("Library"),
    History("History", needsAccount = true),
    Playlists("Playlists", needsAccount = true),
    WatchLater("Watch later", needsAccount = true),
    Music("Music", explore = "Music"),
    Gaming("Gaming", explore = "Gaming"),
    News("News", explore = "News"),
    Sports("Sports", explore = "Sports"),
    Downloads("Downloads"),
    Phone("Phone"),
    Settings("Settings"),
}

/** The tabs of a channel page, as on YouTube TV. */
enum class TvChannelTab(val label: String) {
    Home("Home"), Videos("Videos"), Members("Members"), Shorts("Shorts"), Live("Live"), Playlists("Playlists"),
}

/** The top of a channel page. [subscribed] is null when the page did not say. */
data class TvChannelHeader(
    val id: String,
    val name: String,
    val handle: String = "",
    val avatar: String = "",
    val banner: String = "",
    val subscribers: String = "",
    val videoCount: String = "",
    val description: String = "",
    val subscribed: Boolean? = null,
    /** The header offers a channel membership (a Join button). */
    val joinable: Boolean = false,
    /** The channel's Home has shelves to show; otherwise the page opens on Videos. */
    val hasHome: Boolean = false,
)

/** One opened channel: its header, and its tabs read against that same opened page. */
internal interface TvChannelReads {
    val header: TvChannelHeader
    suspend fun tab(tab: TvChannelTab, cursor: String?): TvPage
    /** Whether this TV's account can watch [membersVideoId] (a member); null when it can't tell. */
    suspend fun membership(membersVideoId: String): Boolean? = null
}

/** The phone's own repositories, read for TV screens. Same data, same rules, TV-shaped tiles. */
internal interface TvBrowseSource {
    val signedIn: Boolean
    suspend fun home(cursor: String?): TvPage
    /** Home's chips (All, Music, Gaming…), the first being everything. */
    val homeFilters: List<String> get() = emptyList()
    suspend fun home(filter: String, cursor: String?): TvPage = home(cursor)
    suspend fun subscriptions(cursor: String?): TvPage
    suspend fun subscriptions(filter: SubscriptionsFilter, cursor: String?): TvPage = subscriptions(cursor)
    suspend fun search(query: String, filters: SearchFilters, cursor: String?): TvPage = search(query, cursor)
    /** Your recent searches, then YouTube's suggestions for [query]. */
    suspend fun searchRows(query: String): SearchRowSet = SearchRowSet(emptyList(), emptyList())
    fun recordSearch(query: String) {}
    /** Takes one entry out of the recent searches. */
    fun removeSearch(entry: String) {}
    /** Server-confirmed: returns only after Watch later took the video. */
    suspend fun saveToWatchLater(videoId: String) {}
    /** Tells YouTube you're not interested; false when the tile can't say that (no account, not a feed tile). */
    suspend fun notInterested(card: TvCard): Boolean = false
    suspend fun shorts(cursor: String?): TvPage
    /** Shorts from the channels you're subscribed to only. */
    suspend fun subscriptionShorts(cursor: String?): TvPage = TvPage(emptyList())
    /** A Short played: the feeds don't bring it back while Hide seen Shorts is on. */
    fun shortSeen(videoId: String) {}
    /** Keeps this Short, or with [wholeChannel] every Short of [channelId], out of the feeds from now on, and tells YouTube if it can. */
    suspend fun hideShort(card: TvCard, channelId: String?, wholeChannel: Boolean) {}
    /** The Explore page for one category; its shelves come flattened into one grid. */
    suspend fun explore(category: String, cursor: String?): TvPage
    suspend fun channels(cursor: String?): TvPage
    /** One subscribed channel's latest videos, for Subscriptions' channel list. */
    suspend fun channelFeed(channelId: String, cursor: String?): TvPage = TvPage(emptyList())
    suspend fun channel(id: String): TvChannelReads
    /** Server-confirmed: returns only after the server took the change. */
    suspend fun subscribe(channelId: String, subscribed: Boolean)
    suspend fun dislike(videoId: String) {}
    /** Whether the account subscribes to [channelId]; null when it can't tell. */
    suspend fun isSubscribed(channelId: String): Boolean? = channel(channelId).header.subscribed
    suspend fun search(query: String, cursor: String?): TvPage
    suspend fun history(cursor: String?): TvPage
    suspend fun playlists(cursor: String?): TvPage
    suspend fun playlist(id: String, cursor: String?): TvPage
    suspend fun related(videoId: String): TvPage
    /** The channel [videoId] belongs to, for tiles that don't name it; null when it can't tell. */
    suspend fun channelOf(videoId: String): String? = null
}

internal class RepositoryTvBrowseSource(
    private val repos: ContentRepositories,
    /** Hide Shorts and Hide watched, read at each page so a change applies to the next read. */
    private val visibility: () -> FeedVisibility = { FeedVisibility() },
) : TvBrowseSource {
    override val signedIn: Boolean get() = MediaSession.signedIn()

    override suspend fun home(cursor: String?): TvPage = home(HOME_ALL, cursor)

    override val homeFilters: List<String> get() = repos.home.filters

    /** Home's videos by key, so a tile's "Not interested" can find the feed item it came from. */
    private val feedVideos = java.util.concurrent.ConcurrentHashMap<String, FeedItem.Video>()

    override suspend fun home(filter: String, cursor: String?): TvPage {
        val page = repos.home.loadHome(filter, cursor)
        val items = page.items.filter(visibility()::shows)
        items.filterIsInstance<FeedItem.Video>().forEach { feedVideos["v-${it.id}"] = it }
        return TvPage(items.flatMap(::cardsOf), page.nextKey)
    }

    override suspend fun subscriptions(cursor: String?): TvPage = subscriptions(SubscriptionsFilter.All, cursor)

    override suspend fun subscriptions(filter: SubscriptionsFilter, cursor: String?): TvPage {
        val page = repos.subscriptions.subscriptions(filter, cursor)
        val shows = visibility()
        return TvPage(page.items.filterNot { it.short }.filter(shows::shows).map(::videoCard), page.nextKey)
    }

    override suspend fun searchRows(query: String): SearchRowSet = repos.suggestions.rows(query)
    override fun recordSearch(query: String) = repos.suggestions.record(query)
    override fun removeSearch(entry: String) = repos.suggestions.remove(entry)

    override suspend fun saveToWatchLater(videoId: String) = repos.saves.setContaining(WATCH_LATER, videoId, true)

    override suspend fun notInterested(card: TvCard): Boolean {
        val video = feedVideos[card.key] ?: return false
        if (!signedIn) return false
        val withMenu = repos.home.menu(video)
        if (withMenu.notInterestedToken.isNullOrBlank()) return false
        repos.home.feedback(withMenu, com.hhst.youtubelite.home.domain.FeedMenuAction.NotInterested)
        feedVideos.remove(card.key)
        return true
    }

    override suspend fun search(query: String, cursor: String?): TvPage = search(query, SearchFilters(), cursor)

    override suspend fun search(query: String, filters: SearchFilters, cursor: String?): TvPage {
        val page = if (cursor == null) repos.search.search(query, filters) else repos.search.next(query, filters, cursor)
        // Channels first, as YouTube shows them, then videos, Shorts and playlists.
        return TvPage(page.channels.map(::channelCard) + page.results.map(::searchCard) +
            page.shorts.map { searchCard(it).copy(key = "s-${it.id}", short = true) } + page.playlists.map(::playlistCard), page.nextCursor)
    }

    private val shortsFeed by lazy { repos.shorts(null, null) }

    private val subscriptionFeed by lazy { repos.subscriptionShorts() }

    override fun shortSeen(videoId: String) { repos.shortsMemory?.markSeen(videoId) }

    override suspend fun hideShort(card: TvCard, channelId: String?, wholeChannel: Boolean) {
        val id = card.videoId ?: return
        // On this TV first, so it holds even when YouTube doesn't take it.
        if (wholeChannel && !channelId.isNullOrBlank()) repos.shortsMemory?.block(channelId) else repos.shortsMemory?.hide(id)
        if (!signedIn) return
        val item = ShortItem(id, card.title, card.author.orEmpty(), channelId.orEmpty(), card.artwork, "", "", "")
        if (wholeChannel) repos.shortsFeedback.dontRecommend(item) else repos.shortsFeedback.notInterested(item)
    }

    override suspend fun shorts(cursor: String?): TvPage = shorts(shortsFeed, cursor)

    override suspend fun subscriptionShorts(cursor: String?): TvPage = shorts(subscriptionFeed, cursor)

    private suspend fun shorts(shortsFeed: com.hhst.youtubelite.shorts.data.ShortsRepository, cursor: String?): TvPage {
        // Hide Shorts empties the Shorts section and shelf too.
        if (visibility().hideShorts) return TvPage(emptyList())
        var page = if (cursor == null) shortsFeed.shorts() else shortsFeed.shortsNext(cursor)
        // The feed's first answer can be an empty seed with only a cursor; read on to real Shorts.
        var skips = 0
        while (page.items.isEmpty() && skips++ < EMPTY_SHORTS_SKIPS) page = shortsFeed.shortsNext(page.nextKey ?: break)
        // The feed sends ids with no title or picture (the phone fills them in as you swipe);
        // a tile needs both, so fill them in here, a few at a time.
        val items = coroutineScope {
            val gate = Semaphore(HYDRATE_PARALLEL)
            page.items.map { item ->
                async {
                    if (item.title.isNotBlank() && item.artwork.isNotBlank()) item
                    else gate.withPermit {
                        withTimeoutOrNull(HYDRATE_TIMEOUT_MS) { runCatching { shortsFeed.hydrate(item.id) }.getOrNull() }
                    }?.item?.let { found -> found.copy(artwork = found.artwork.ifBlank { item.artwork }) } ?: item
                }
            }.awaitAll()
        }
        return TvPage(items.map(::shortCard), page.nextKey)
    }

    override suspend fun explore(category: String, cursor: String?): TvPage {
        val which = ExploreCategory.parse(category)
        val page = if (cursor == null) repos.explore.explore(which) else repos.explore.exploreNext(which, cursor)
        val shows = visibility()
        val videos = (page.videos + page.sections.flatMap { it.videos }).filter(shows::shows)
        val playlists = page.playlists + page.sections.flatMap { it.playlists }
        return TvPage(videos.filterNot { it.short }.map(::videoCard) + playlists.map(::playlistCard), page.nextKey)
    }

    override suspend fun channelFeed(channelId: String, cursor: String?): TvPage {
        val shows = visibility()
        val channel = subscribedChannels[channelId]
        if (channel != null) {
            val page = repos.subscriptions.channelSubscriptions(channel, SubscriptionsFilter.All, cursor)
            return TvPage(page.items.filterNot { it.short }.filter(shows::shows).map(::videoCard), page.nextKey)
        }
        // Not read from the directory yet: the channel's own uploads.
        return channel(channelId).tab(TvChannelTab.Videos, cursor)
    }

    private val subscribedChannels = java.util.concurrent.ConcurrentHashMap<String, com.hhst.youtubelite.subscriptions.domain.SubscribedChannel>()

    override suspend fun channels(cursor: String?): TvPage {
        val page = repos.subscriptions.subscribedChannelsPage(cursor)
        page.channels.forEach { subscribedChannels[it.channelId] = it }
        return TvPage(page.channels.map { channel ->
            TvCard("c-${channel.channelId}", channel.name, channel.metadata, channel.avatar, channelId = channel.channelId,
                fresh = channel.hasNewContent)
        }, page.nextKey)
    }

    override suspend fun channel(id: String): TvChannelReads {
        val opened = repos.channel.channel(id)
        val profile = opened.profile
        val header = TvChannelHeader(id, profile.name, profile.handle, profile.avatar, profile.banner.orEmpty(),
            profile.subscribers, profile.videoCount, profile.fullDescription.ifBlank { profile.description }, profile.subscribed,
            joinable = profile.joinable, hasHome = opened.homeShelves.any { it.videos.isNotEmpty() || it.playlists.isNotEmpty() })
        val channels = repos.channel
        return object : TvChannelReads {
            override val header = header
            override suspend fun membership(membersVideoId: String): Boolean? = channels.membership(membersVideoId)
            override suspend fun tab(tab: TvChannelTab, cursor: String?): TvPage = when (tab) {
                // Home is the channel's own shelves, each tile carrying its shelf's name.
                TvChannelTab.Home -> if (cursor != null) TvPage(emptyList()) else TvPage(opened.homeShelves.flatMapIndexed { index, shelf ->
                    val name = shelf.title.ifBlank { if (index == 0) "Videos" else "More" }
                    shelf.videos.map { channelVideoCard(it).copy(key = "h$index-${it.id}", group = name) } +
                        shelf.playlists.map { playlistCard(it).copy(key = "h$index-p-${it.id}", group = name) }
                })
                TvChannelTab.Members -> channels.members(id, cursor).let { page ->
                    TvPage(page.videos.map { channelVideoCard(it).copy(key = "m-${it.id}") }, page.nextKey)
                }
                TvChannelTab.Videos -> when {
                    cursor != null -> channels.videos(id, cursor).let { TvPage(it.videos.map(::channelVideoCard), it.nextKey) }
                    opened.videosDeferred -> channels.videos(id, opened).let { TvPage(it.videos.map(::channelVideoCard), it.nextKey) }
                    else -> TvPage(opened.videos.map(::channelVideoCard), opened.videosNextKey)
                }
                TvChannelTab.Shorts -> (if (cursor == null) channels.shorts(id, opened) else channels.shortsNext(id, cursor)).let { page ->
                    TvPage(page.shorts.map { TvCard("s-${it.id}", it.title, it.views, it.artwork, videoId = it.id, author = profile.name, short = true) }, page.nextKey)
                }
                TvChannelTab.Live -> (if (cursor == null) channels.live(id, opened) else channels.liveNext(id, cursor)).let { page ->
                    TvPage(page.all.map {
                        TvCard("l-${it.id}", it.title, listOf(it.views, it.time).filter(String::isNotBlank).joinToString(" • "), it.artwork,
                            videoId = it.id, author = profile.name, duration = it.duration, live = it.liveNow)
                    }, page.nextKey)
                }
                TvChannelTab.Playlists -> (if (cursor == null) channels.playlists(id, opened) else channels.playlistsNext(id, cursor)).let { page ->
                    TvPage(page.playlists.map(::playlistCard), page.nextKey)
                }
            }

            private fun channelVideoCard(video: ChannelVideo) = TvCard(
                "v-${video.id}", video.title, listOf(video.views, video.age).filter(String::isNotBlank).joinToString(" • "), video.artwork,
                videoId = video.id, author = profile.name, duration = video.duration, live = video.live, progress = video.progress,
                membersOnly = video.membersOnly,
            )
        }
    }

    override suspend fun subscribe(channelId: String, subscribed: Boolean) = repos.videoActions.subscribe(channelId, subscribed)
    override suspend fun dislike(videoId: String) = repos.videoActions.rate(videoId,
        com.hhst.youtubelite.watch.domain.VideoRating.Dislike, com.hhst.youtubelite.watch.domain.VideoRating.None)

    override suspend fun history(cursor: String?): TvPage {
        val page = if (cursor == null) repos.library.history() else repos.library.historyNext(cursor)
        return TvPage(page.entries.map(::historyCard), page.nextKey)
    }

    override suspend fun playlists(cursor: String?): TvPage {
        val page = if (cursor == null) repos.library.playlists() else repos.library.playlistsNext(cursor)
        return TvPage(page.playlists.map(::playlistCard), page.nextKey)
    }

    override suspend fun playlist(id: String, cursor: String?): TvPage {
        if (cursor == null) {
            val page = repos.playlist.playlist(id) ?: return TvPage(emptyList())
            return TvPage(page.entries.map(::entryCard), page.nextKey)
        }
        val page = repos.playlist.playlistNext(id, cursor) ?: return TvPage(emptyList())
        return TvPage(page.entries.map(::entryCard), page.nextKey)
    }

    override suspend fun related(videoId: String): TvPage =
        TvPage(repos.watch.watch(videoId).related.map(::relatedCard))

    override suspend fun channelOf(videoId: String): String? =
        repos.watch.watch(videoId).video.channelId.ifBlank { null }

    companion object {
        const val WATCH_LATER = "WL"
        private const val EMPTY_SHORTS_SKIPS = 2
        private const val HYDRATE_PARALLEL = 3
        const val HOME_ALL = "All"
        private const val HYDRATE_TIMEOUT_MS = 8_000L
        /** Keys of playlist entries; a list of only these plays in order. */
        const val ENTRY_PREFIX = "e-"

        internal fun cardsOf(item: FeedItem): List<TvCard> = when (item) {
            is FeedItem.Video -> if (item.short) emptyList() else listOf(videoCard(item))
            is FeedItem.Playlist -> listOf(playlistCard(item.summary))
            is FeedItem.Mix -> listOf(TvCard("mix-${item.id}", item.title, item.authors, item.artwork, playlistId = item.id))
            // Shorts have their own section with tall tiles; posts have no TV screen.
            is FeedItem.Shorts, is FeedItem.Post -> emptyList()
        }

        internal fun channelCard(channel: SearchChannel) = TvCard(
            key = "c-${channel.id}", title = channel.name,
            subtitle = listOf(channel.handle, channel.subscribers).filter(String::isNotBlank).joinToString(" • "),
            artwork = channel.artwork, channelId = channel.id,
        )

        internal fun shortCard(item: ShortItem) = TvCard(
            key = "s-${item.id}", title = item.title, subtitle = listOf(item.author, item.views).filter(String::isNotBlank).joinToString(" • "),
            // The tall frame YouTube keeps for every Short, when the feed sent no picture.
            artwork = item.artwork.ifBlank { "https://i.ytimg.com/vi/${item.id}/oar2.jpg" },
            videoId = item.id, author = item.author, short = true, ownerId = item.channelId.ifBlank { null },
        )

        internal fun videoCard(video: FeedItem.Video) = TvCard(
            key = "v-${video.id}", title = video.title,
            subtitle = listOf(video.author, video.metadata).filter(String::isNotBlank).joinToString(" • "),
            artwork = video.artwork, videoId = video.id, author = video.author, duration = video.duration,
            progress = video.progress, live = video.live, ownerId = video.channelId.ifBlank { null },
            group = video.group, membersOnly = video.membersOnly,
        )

        internal fun searchCard(result: SearchResult) = TvCard(
            key = "v-${result.id}", title = result.title,
            subtitle = listOf(result.channel, result.views, result.age).filter(String::isNotBlank).joinToString(" • "),
            artwork = result.artwork, videoId = result.id, author = result.channel, duration = result.duration,
            progress = result.progress, ownerId = result.channelId.ifBlank { null }, membersOnly = result.membersOnly,
        )

        internal fun historyCard(entry: HistoryEntry) = TvCard(
            key = "h-${entry.id}", title = entry.title,
            subtitle = listOf(entry.author, entry.views).filter(String::isNotBlank).joinToString(" • "),
            artwork = entry.artwork, videoId = entry.videoId, author = entry.author, duration = entry.duration,
            progress = entry.progress,
        )

        internal fun playlistCard(summary: PlaylistSummary) = TvCard(
            key = "p-${summary.id}", title = summary.title,
            subtitle = listOfNotNull(summary.owner.takeIf(String::isNotBlank), summary.videoCount?.let { "$it videos" }).joinToString(" • "),
            artwork = summary.artwork, playlistId = summary.id,
        )

        internal fun entryCard(entry: PlaylistEntry) = TvCard(
            key = "e-${entry.id}", title = entry.title,
            subtitle = listOf(entry.channel, entry.views).filter(String::isNotBlank).joinToString(" • "),
            artwork = entry.artwork, videoId = entry.videoId, author = entry.channel, duration = entry.duration,
            membersOnly = entry.membersOnly,
        )

        internal fun relatedCard(related: WatchRelated) = TvCard(
            key = "r-${related.id}", title = related.title,
            subtitle = listOf(related.channel, related.views, related.age).filter(String::isNotBlank).joinToString(" • "),
            artwork = related.artwork, videoId = related.id, author = related.channel, duration = related.duration,
            progress = related.progress, ownerId = related.channelId.ifBlank { null }, membersOnly = related.membersOnly,
        )
    }
}
