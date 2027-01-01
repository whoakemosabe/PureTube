package com.hhst.youtubelite.data.media

import android.content.Intent
import com.hhst.youtubelite.BuildConfig

class ContentRepositories(val client: MediaClient,
    kv: com.hhst.youtubelite.core.PreferenceStore? = null,
    val snapshots: com.hhst.youtubelite.core.ContentSnapshots? = null,
    private val sharedWatchReads: SharedWatchReads? = null,
    private val postWebContext: (com.liskovsoft.youtubeapi.videoinfo.V2.RequestContext) -> com.liskovsoft.youtubeapi.videoinfo.V2.RequestContext? =
        { it.takeIf { it.webSession?.signedIn == true } },
    /** Settings > Pause search history; searches still run, they just aren't remembered. */
    private val searchHistoryPaused: () -> Boolean = { false },
    val shortsMemory: com.hhst.youtubelite.shorts.data.ShortsMemory? = null) {
    private val authKv = object : AuthStore {
        private val storage = kv ?: error("device_library_store_missing")
        override fun read(key: String) = storage.readString(key)
        override fun write(key: String, value: String?) {
            storage.writeStringDurably(key, value)
        }
    }
    val localLibrary by lazy { LocalLibraryStore(authKv, writer = LocalLibraryStore.backgroundWriter()) }
    val home by lazy { MediaHomeRepository(client) }
    val search by lazy { MediaSearchRepository(client) }
    val watch by lazy { CachedWatchRepository(MediaWatchRepository(client, sharedWatchReads), identity = { MediaSession.snapshot().generation }) }
    private val identity: () -> Long = { MediaSession.snapshot().generation }
    private val playlistAhead = com.hhst.youtubelite.core.ReadAhead<String, com.hhst.youtubelite.playlist.domain.PlaylistPage?>(identity)
    private val channelAhead = com.hhst.youtubelite.core.ReadAhead<String, com.hhst.youtubelite.channel.domain.ChannelPage>(identity)
    private val subscriptionsAhead = com.hhst.youtubelite.core.ReadAhead<com.hhst.youtubelite.subscriptions.data.SubscriptionsFilter, com.hhst.youtubelite.subscriptions.domain.SubscriptionsPage>(identity)
    private val channelDirectoryAhead = com.hhst.youtubelite.core.ReadAhead<Unit, com.hhst.youtubelite.subscriptions.domain.ChannelDirectoryPage>(identity)
    private val youAhead = com.hhst.youtubelite.core.ReadAhead<Unit, com.hhst.youtubelite.library.domain.YouPage>(identity)
    private val playlistSource by lazy { MediaPlaylistRepository(client, localLibrary) }
    private val channelSource by lazy { MediaChannelRepository(client, posts) }
    private val subscriptionsSource by lazy { MediaSubscriptionsRepository(client, avatars = avatars) }
    private val librarySource by lazy { MediaLibraryRepository(client, localLibrary) }
    val playlist: com.hhst.youtubelite.playlist.domain.PlaylistRepository by lazy {
        object : com.hhst.youtubelite.playlist.domain.PlaylistRepository by playlistSource {
            override suspend fun playlist(id: String) = playlistAhead.read(id) { playlistSource.playlist(id) }
        }
    }
    val posts by lazy { MediaPostRepository(client, postWebContext) }
    val channel: com.hhst.youtubelite.channel.domain.ChannelRepository by lazy {
        object : com.hhst.youtubelite.channel.domain.ChannelRepository by channelSource {
            override suspend fun channel(channelId: String) = channelAhead.read(channelId) { channelSource.channel(channelId) }
        }
    }
    val votes by lazy { MediaVoteRepository(client) }
    val videoActions by lazy { MediaVideoActions(client, onConfirmed = {
        watch.clearMemory()
        sharedWatchReads?.clear()
    }) }
    val saves by lazy { MediaSaveRepository(client, localLibrary) }
    val library: com.hhst.youtubelite.library.data.LibraryRepository by lazy {
        object : com.hhst.youtubelite.library.data.LibraryRepository by librarySource {
            override suspend fun you() = youAhead.read(Unit) { librarySource.you() }
        }
    }
    val subscriptions: com.hhst.youtubelite.subscriptions.data.SubscriptionsRepository by lazy {
        object : com.hhst.youtubelite.subscriptions.data.SubscriptionsRepository by subscriptionsSource {
            override suspend fun subscriptions(filter: com.hhst.youtubelite.subscriptions.data.SubscriptionsFilter, continuation: String?) =
                if (continuation != null) subscriptionsSource.subscriptions(filter, continuation)
                else subscriptionsAhead.read(filter) { subscriptionsSource.subscriptions(filter, null) }
            override suspend fun subscribedChannelsPage(cursor: String?) =
                if (cursor != null) subscriptionsSource.subscribedChannelsPage(cursor)
                else channelDirectoryAhead.read(Unit) { subscriptionsSource.subscribedChannelsPage(null) }
        }
    }

    /**
     * Starts the first read of the page [intent] opens while Android creates it (the page's
     * own first read joins it). Only pages that load on creation; a tab that already exists
     * comes back as it was and reads nothing, so it is skipped.
     */
    fun readAhead(intent: Intent, alreadyOpen: (Class<*>) -> Boolean) {
        if (fixtures(intent) || MediaSession.privateBrowsing()) return
        val target = intent.component?.className ?: return
        runCatching {
            when (target) {
                com.hhst.youtubelite.channel.ChannelActivity::class.java.name ->
                    intent.getStringExtra(com.hhst.youtubelite.channel.ChannelActivity.EXTRA_CHANNEL_ID)?.takeIf(String::isNotBlank)
                        ?.let { id -> channelAhead.start(id) { channelSource.channel(id) } }
                com.hhst.youtubelite.playlist.PlaylistActivity::class.java.name ->
                    intent.getStringExtra(com.hhst.youtubelite.playlist.PlaylistActivity.EXTRA_PLAYLIST_ID)?.takeIf(String::isNotBlank)
                        ?.let { id -> playlistAhead.start(id) { playlistSource.playlist(id) } }
                com.hhst.youtubelite.subscriptions.SubscriptionsActivity::class.java.name -> {
                    if (alreadyOpen(com.hhst.youtubelite.subscriptions.SubscriptionsActivity::class.java) || !MediaSession.snapshot().signedIn) return
                    val filter = com.hhst.youtubelite.subscriptions.data.SubscriptionsFilter.from(
                        com.hhst.youtubelite.subscriptions.domain.SubscriptionsChip.All)
                    subscriptionsAhead.start(filter) { subscriptionsSource.subscriptions(filter, null) }
                    channelDirectoryAhead.start(Unit) { subscriptionsSource.subscribedChannelsPage(null) }
                }
                com.hhst.youtubelite.library.YouActivity::class.java.name -> {
                    if (alreadyOpen(com.hhst.youtubelite.library.YouActivity::class.java)) return
                    if (!MediaSession.snapshot().signedIn && !librarySource.supportsLocal) return
                    youAhead.start(Unit) { librarySource.you() }
                }
            }
        }
    }
    val explore by lazy { MediaExploreRepository(client) }
    val avatars by lazy { MediaAvatarDirectory(client, disk = kv?.let { com.hhst.youtubelite.core.PreferenceJsonCache(it) }) }
    val suggestions by lazy { MediaSearchSuggestions(client, kv ?: error("search_history_store_missing"),
        privateBrowsing = { MediaSession.privateBrowsing() || searchHistoryPaused() }) }
    val shortsEntry by lazy { com.hhst.youtubelite.shorts.data.ShortsEntryPreparation(
        load = { MediaShortsRepository(client).shorts() },
        identity = { MediaSession.snapshot().generation }, enabled = { !MediaSession.privateBrowsing() }) }
    /** [queue] is the list [startId] was opened from, such as search results; swiping goes through it first. */
    fun shorts(startId: String?, channelId: String?, queue: List<String> = emptyList()): com.hhst.youtubelite.shorts.data.ShortsRepository {
        val repository = MediaShortsRepository(client, startId, channelId, queue)
        if (channelId != null) return repository
        val feed = if (startId != null) repository else object : com.hhst.youtubelite.shorts.data.ShortsRepository by repository {
            override suspend fun shorts() = shortsEntry.read()
        }
        val memory = shortsMemory ?: return feed
        return com.hhst.youtubelite.shorts.data.FilteredShortsRepository(feed, memory, chosen = (queue + listOfNotNull(startId)).toSet())
    }

    /** Shorts from the channels the account is subscribed to, newest first. */
    fun subscriptionShorts(): com.hhst.youtubelite.shorts.data.ShortsRepository {
        val channelShorts = MediaChannelShorts(client)
        val details = MediaShortsRepository(client)
        val feed = com.hhst.youtubelite.shorts.data.SubscriptionShortsRepository(
            channels = { cursor ->
                if (!MediaSession.snapshot().signedIn) throw com.hhst.youtubelite.watch.domain.SignInRequiredException()
                subscriptions.subscribedChannelsPage(cursor)
            },
            channelShorts = channelShorts::of, detail = details::hydrate)
        val memory = shortsMemory ?: return feed
        // Its pages are mostly read already, so passing over a long run of seen ones costs nothing.
        return com.hhst.youtubelite.shorts.data.FilteredShortsRepository(feed, memory, maxEmptyPages = 100)
    }
    val shortsFeedback: com.hhst.youtubelite.shorts.data.ShortsFeedback by lazy { MediaShortsFeedback(home) }
    fun comments() = MediaCommentsRepository(client, sharedWatchReads, postWebContext)

    companion object {
        /** Debug-only marker a navigation intent carries so the destination screen stays in fixtures too. */
        const val EXTRA_FIXTURE_SCENE = "fixture_scene"

        fun fixtures(intent: Intent): Boolean = BuildConfig.DEBUG && (ContentSource.fixtures ||
            intent.getBooleanExtra(EXTRA_FIXTURE_SCENE, false) ||
            intent.extras?.keySet()?.any { it.endsWith("_scenario") } == true)
    }
}
