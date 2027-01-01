package com.hhst.youtubelite.tv

import androidx.compose.ui.input.key.Key
import com.hhst.youtubelite.player.engine.PlaybackSnapshot
import com.hhst.youtubelite.shorts.domain.ShortsFeed
import com.hhst.youtubelite.tv.browse.TileAction
import com.hhst.youtubelite.tv.browse.TvBrowseModels
import com.hhst.youtubelite.tv.browse.TvBrowseSource
import com.hhst.youtubelite.tv.browse.TvCard
import com.hhst.youtubelite.tv.browse.TvChannelReads
import com.hhst.youtubelite.tv.browse.TvPage
import com.hhst.youtubelite.tv.browse.TvSection
import com.hhst.youtubelite.tv.browse.tileActions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TvShortsTest {
    private fun card(id: String, channel: String? = null) = TvCard("s-$id", id, "", "", videoId = id, short = true, ownerId = channel)

    @Test
    fun upAndDownChangeShortsOncePerPress() {
        assertEquals(ShortKey.Next, shortKey(Key.DirectionDown, down = true, repeat = 0, seeking = false))
        assertEquals(ShortKey.Previous, shortKey(Key.DirectionUp, down = true, repeat = 0, seeking = false))
        assertNull(shortKey(Key.DirectionDown, down = true, repeat = 3, seeking = false))
        assertNull(shortKey(Key.DirectionDown, down = false, repeat = 0, seeking = false))
    }

    @Test
    fun aTapSidewaysReachesTheButtonsAndHoldingSeeks() {
        assertNull(shortKey(Key.DirectionRight, down = true, repeat = 0, seeking = false))
        assertEquals(ShortKey.Actions, shortKey(Key.DirectionRight, down = false, repeat = 0, seeking = false))
        assertEquals(ShortKey.Channel, shortKey(Key.DirectionLeft, down = false, repeat = 0, seeking = false))
        assertEquals(ShortKey.Forward, shortKey(Key.DirectionRight, down = true, repeat = 1, seeking = false))
        // Letting go after a seek goes nowhere.
        assertNull(shortKey(Key.DirectionRight, down = false, repeat = 0, seeking = true))
    }

    @Test
    fun theVideoKeepsItsShape() {
        assertEquals(9f / 16f, shortStageAspect(0, 0))
        assertEquals(9f / 16f, shortStageAspect(1080, 2340))
        assertEquals(0.8f, shortStageAspect(1920, 1080))
        assertNull(videoAspect(PlaybackSnapshot()))
        assertEquals(0.5625f, videoAspect(PlaybackSnapshot(videoWidth = 1080, videoHeight = 1920)))
    }

    @Test
    fun aShortOnItsOwnIsAListOfOne() {
        assertEquals(listOf(card("a")), playQueue(card("a"), emptyList()))
    }

    @Test
    fun aShortsMenuHidesItSignedOutToo() {
        val signedOut = tileActions(card("a", "UC1"), signedIn = false)
        assertTrue(TileAction.NotInterested in signedOut && TileAction.BlockChannel in signedOut)
        assertTrue(TileAction.BlockChannel !in tileActions(card("a"), signedIn = false))
    }

    @Test
    fun hidingAChannelClearsBothFeedsEvenWhenYouTubeFails() = runTest {
        val source = Source()
        val browse = TvBrowseModels(this, source)
        ShortsFeed.entries.forEach { browse.shorts(it).loadFirst() }
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), browse.shorts(ShortsFeed.ForYou).state.value.cards.map { it.videoId })
        assertEquals(listOf("d", "e"), browse.shorts(ShortsFeed.Subscriptions).state.value.cards.map { it.videoId })
        // Home's Shorts shelf reads the same list whichever tab is open.
        browse.pickShortsFeed(ShortsFeed.Subscriptions)
        assertTrue(browse.list(TvSection.Shorts) === browse.shorts(ShortsFeed.ForYou))
        browse.hideShort(card("a", "UC1"), "UC1", wholeChannel = true)
        advanceUntilIdle()
        assertEquals(listOf("b"), browse.shorts(ShortsFeed.ForYou).state.value.cards.map { it.videoId })
        assertEquals(listOf("e"), browse.shorts(ShortsFeed.Subscriptions).state.value.cards.map { it.videoId })
        assertEquals(listOf("a UC1 true"), source.hidden)
    }

    private inner class Source : TvBrowseSource {
        val hidden = mutableListOf<String>()
        override val signedIn = true
        private val none = TvPage(emptyList())
        override suspend fun home(cursor: String?) = none
        override suspend fun subscriptions(cursor: String?) = none
        override suspend fun shorts(cursor: String?) = TvPage(listOf(card("a", "UC1"), card("b", "UC2"), card("c", "UC1")))
        override suspend fun subscriptionShorts(cursor: String?) = TvPage(listOf(card("d", "UC1"), card("e", "UC3")))
        override suspend fun hideShort(card: TvCard, channelId: String?, wholeChannel: Boolean) {
            hidden += "${card.videoId} $channelId $wholeChannel"
            error("offline")
        }
        override suspend fun explore(category: String, cursor: String?) = none
        override suspend fun channels(cursor: String?) = none
        override suspend fun channel(id: String): TvChannelReads = error("unused")
        override suspend fun subscribe(channelId: String, subscribed: Boolean) {}
        override suspend fun search(query: String, cursor: String?) = none
        override suspend fun history(cursor: String?) = none
        override suspend fun playlists(cursor: String?) = none
        override suspend fun playlist(id: String, cursor: String?) = none
        override suspend fun related(videoId: String) = none
    }
}
