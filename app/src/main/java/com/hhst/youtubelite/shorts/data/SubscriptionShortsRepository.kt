package com.hhst.youtubelite.shorts.data

import com.hhst.youtubelite.shorts.domain.ShortDetail
import com.hhst.youtubelite.shorts.domain.ShortItem
import com.hhst.youtubelite.shorts.domain.ShortsPage
import com.hhst.youtubelite.subscriptions.domain.ChannelDirectoryPage
import com.hhst.youtubelite.subscriptions.domain.SubscribedChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/** One Short of a channel with the moment it was published, to order channels' Shorts against each other. */
data class DatedShort(val item: ShortItem, val publishedMs: Long)

/**
 * Shorts from the channels you're subscribed to and nothing else, newest first.
 *
 * YouTube offers no such feed, so each channel's newest Shorts are read and merged. The channels
 * come from the directory a page at a time, most recently active first; Shorts older than
 * [FRESH_MS] wait until every channel was read, so an old Short never comes before a newer one
 * from a later page.
 */
class SubscriptionShortsRepository(
    private val channels: suspend (cursor: String?) -> ChannelDirectoryPage,
    private val channelShorts: suspend (SubscribedChannel) -> List<DatedShort>,
    private val detail: suspend (String) -> ShortDetail?,
    private val now: () -> Long = System::currentTimeMillis,
) : ShortsRepository {
    private val lock = Mutex()
    private var pool: List<DatedShort> = emptyList()
    private val given = mutableSetOf<String>()
    private var directory: String? = null
    private var directoryDone = false
    private val usedDirectory = mutableSetOf<String>()
    private var channelsRead = 0
    private var page = 0

    override suspend fun shorts(): ShortsPage = lock.withLock {
        pool = emptyList()
        given.clear()
        directory = null
        directoryDone = false
        usedDirectory.clear()
        channelsRead = 0
        read()
    }

    override suspend fun shortsNext(cursor: String): ShortsPage = lock.withLock { read() }

    override suspend fun hydrate(itemId: String): ShortDetail? = detail(itemId)

    private suspend fun read(): ShortsPage {
        while (true) {
            val ready = if (directoryDone) pool else pool.filter { now() - it.publishedMs < FRESH_MS }
            if (ready.isNotEmpty() && (directoryDone || ready.size >= MIN_PAGE)) return take(ready)
            if (directoryDone) return ShortsPage(emptyList())
            readChannels()
        }
    }

    private fun take(ready: List<DatedShort>): ShortsPage {
        val items = ready.take(PAGE).map { it.item }
        given += items.map { it.id }
        pool = pool.filterNot { it.item.id in given }
        return ShortsPage(items, if (directoryDone && pool.isEmpty()) null else "subscriptions:${++page}")
    }

    private suspend fun readChannels() {
        val answer = channels(directory)
        val found = answer.channels.take(MAX_CHANNELS - channelsRead)
        val permits = Semaphore(PARALLEL)
        val answers: List<Result<List<DatedShort>>> = coroutineScope {
            found.map { channel ->
                async {
                    permits.withPermit {
                        try {
                            Result.success(channelShorts(channel))
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Result.failure(error)
                        }
                    }
                }
            }.awaitAll()
        }
        // One unreachable channel is left out. When none answered it's the connection, and the page
        // stays unread so Try again reads it.
        if (found.isNotEmpty() && answers.all { it.isFailure }) answers.first().getOrThrow()
        channelsRead += found.size
        pool = (pool + answers.flatMap { it.getOrDefault(emptyList()) }).distinctBy { it.item.id }.filterNot { it.item.id in given }.sortedByDescending { it.publishedMs }
        val next = answer.nextKey
        directoryDone = next == null || answer.channels.isEmpty() || channelsRead >= MAX_CHANNELS || !usedDirectory.add(next)
        directory = next
    }

    companion object {
        const val FRESH_MS = 14L * 24 * 60 * 60 * 1000
        const val MAX_CHANNELS = 400
        private const val PARALLEL = 8
        private const val MIN_PAGE = 8
        private const val PAGE = 30
    }
}
