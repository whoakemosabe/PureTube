package com.hhst.youtubelite.shorts

import com.hhst.youtubelite.extension.PrefStore
import com.hhst.youtubelite.shorts.data.DatedShort
import com.hhst.youtubelite.shorts.data.FilteredShortsRepository
import com.hhst.youtubelite.shorts.data.ShortsMemory
import com.hhst.youtubelite.shorts.data.ShortsRepository
import com.hhst.youtubelite.shorts.data.SubscriptionShortsRepository
import com.hhst.youtubelite.shorts.domain.ShortItem
import com.hhst.youtubelite.shorts.domain.ShortsLimit
import com.hhst.youtubelite.shorts.domain.ShortsPage
import com.hhst.youtubelite.subscriptions.domain.ChannelDirectoryPage
import com.hhst.youtubelite.subscriptions.domain.SubscribedChannel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class MapPrefs : PrefStore {
    val map = mutableMapOf<String, Any>()
    override fun contains(key: String) = key in map
    override fun getBool(key: String, default: Boolean) = map[key] as? Boolean ?: default
    override fun putBool(key: String, value: Boolean) { map[key] = value }
    override fun getLong(key: String, default: Long) = map[key] as? Long ?: default
    override fun putLong(key: String, value: Long) { map[key] = value }
    override fun getString(key: String, default: String) = map[key] as? String ?: default
    override fun putString(key: String, value: String) { map[key] = value }
}

internal fun short(id: String, channel: String = "UC_$id") = ShortItem(id, id, channel, channel, "", "", "", "")

class ShortsFeedsTest {
    private class Pages(private vararg val pages: ShortsPage) : ShortsRepository {
        var reads = 0
        override suspend fun shorts() = pages[0].also { reads++ }
        override suspend fun shortsNext(cursor: String) = pages[cursor.toInt()].also { reads++ }
    }

    @Test
    fun whatYouSawOrHidStaysOutAndSurvivesARestart() {
        val prefs = MapPrefs()
        var hideSeen = true
        ShortsMemory(prefs).apply { markSeen("a"); hide("b"); block("UC_c") }
        val memory = ShortsMemory(prefs, hideSeen = { hideSeen })
        assertEquals(listOf("d"), memory.filter(listOf(short("a"), short("b"), short("c"), short("d"))).map { it.id })
        // Turning the setting off brings back what was seen, never what was hidden.
        hideSeen = false
        assertEquals(listOf("a", "d"), memory.filter(listOf(short("a"), short("b"), short("c"), short("d"))).map { it.id })
        memory.clearBlocked()
        assertTrue(ShortsMemory(prefs).allows("c", "UC_c"))
    }

    @Test
    fun privateBrowsingRemembersNothingAndOldestEntriesDrop() {
        val prefs = MapPrefs()
        ShortsMemory(prefs, remembers = { false }).markSeen("a")
        assertEquals(0, ShortsMemory(prefs).seenCount)
        val memory = ShortsMemory(prefs)
        repeat(ShortsMemory.MAX_BLOCKED + 1) { memory.block("UC$it") }
        assertEquals(ShortsMemory.MAX_BLOCKED, memory.blockedCount)
        assertFalse(memory.isBlocked("UC0"))
    }

    @Test
    fun aPageOfSeenShortsIsPassedOverInsteadOfEndingTheFeed() = runTest {
        val memory = ShortsMemory(MapPrefs()).apply { markSeen("a"); markSeen("b") }
        val source = Pages(ShortsPage(listOf(short("a")), "1"), ShortsPage(listOf(short("b")), "2"), ShortsPage(listOf(short("c")), "3"))
        assertEquals(ShortsPage(listOf(short("c")), "3"), FilteredShortsRepository(source, memory).shorts())
    }

    @Test
    fun aRepeatedCursorStopsTheFeedAndAChosenShortIsKept() = runTest {
        val memory = ShortsMemory(MapPrefs()).apply { markSeen("a") }
        val source = Pages(ShortsPage(listOf(short("a")), "1"), ShortsPage(listOf(short("a")), "1"))
        val page = FilteredShortsRepository(source, memory).shorts()
        assertTrue(page.items.isEmpty())
        assertNull(page.nextKey)
        assertEquals(2, source.reads)
        assertEquals(listOf("a"), FilteredShortsRepository(source, memory, chosen = setOf("a")).shorts().items.map { it.id })
    }

    @Test
    fun subscriptionShortsComeNewestFirstAcrossChannels() = runTest {
        val now = 1_000L * SubscriptionShortsRepository.FRESH_MS
        fun dated(id: String, age: Long) = DatedShort(short(id), now - age)
        val byChannel = mapOf("one" to listOf(dated("a", 30), dated("b", 10)), "two" to listOf(dated("c", 20)))
        val repo = SubscriptionShortsRepository(
            channels = { ChannelDirectoryPage(listOf(channel("one"), channel("broken"), channel("two"))) },
            channelShorts = { byChannel[it.channelId] ?: error("offline") }, detail = { null }, now = { now })
        // One channel that can't be read is left out.
        val page = repo.shorts()
        assertEquals(listOf("b", "c", "a"), page.items.map { it.id })
        assertNull(page.nextKey)
    }

    @Test
    fun anOldShortWaitsUntilEveryChannelWasRead() = runTest {
        val now = 1_000L * SubscriptionShortsRepository.FRESH_MS
        val fresh = (1..8).map { DatedShort(short("new$it"), now - it) }
        val old = DatedShort(short("old"), now - 3 * SubscriptionShortsRepository.FRESH_MS)
        val newer = DatedShort(short("newer"), now - 2 * SubscriptionShortsRepository.FRESH_MS)
        val repo = SubscriptionShortsRepository(
            channels = { cursor -> if (cursor == null) ChannelDirectoryPage(listOf(channel("one")), "2") else ChannelDirectoryPage(listOf(channel("two"))) },
            channelShorts = { if (it.channelId == "one") fresh + old else listOf(newer) }, detail = { null }, now = { now })
        val first = repo.shorts()
        assertEquals(fresh.map { it.item.id }, first.items.map { it.id })
        assertEquals(listOf("newer", "old"), repo.shortsNext(first.nextKey!!).items.map { it.id })
    }

    @Test
    fun theConnectionFailingIsAFailureNotAnEmptyFeed() = runTest {
        val repo = SubscriptionShortsRepository(channels = { ChannelDirectoryPage(listOf(channel("one"))) },
            channelShorts = { error("offline") }, detail = { null }, now = { 0L })
        assertTrue(runCatching { repo.shorts() }.isFailure)
    }

    @Test
    fun theDailyLimitCountsPerDayAndKeepWatchingLastsTheDay() {
        var day = 1L
        val limit = ShortsLimit(MapPrefs(), limitMinutes = { 15 }, today = { day })
        limit.watched(14 * 60_000L)
        assertFalse(limit.reached)
        limit.watched(60_000L)
        assertTrue(limit.reached)
        limit.ignoreToday()
        assertFalse(limit.reached)
        day = 2
        assertEquals(0L, limit.watchedTodayMs)
        limit.watched(15 * 60_000L)
        assertTrue(limit.reached)
        assertFalse(ShortsLimit(MapPrefs(), { 0 }, { day }).apply { watched(Long.MAX_VALUE / 2) }.reached)
    }

    private fun channel(id: String) = SubscribedChannel(id, id, "", "")
}
