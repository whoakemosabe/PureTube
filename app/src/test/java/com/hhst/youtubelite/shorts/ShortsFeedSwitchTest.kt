package com.hhst.youtubelite.shorts

import androidx.lifecycle.SavedStateHandle
import com.hhst.youtubelite.shorts.data.ShortsFeedback
import com.hhst.youtubelite.shorts.data.ShortsMemory
import com.hhst.youtubelite.shorts.data.ShortsPreloader
import com.hhst.youtubelite.shorts.data.ShortsRepository
import com.hhst.youtubelite.shorts.data.ShortsScenario
import com.hhst.youtubelite.shorts.domain.ShortItem
import com.hhst.youtubelite.shorts.domain.ShortsAction
import com.hhst.youtubelite.shorts.domain.ShortsContent
import com.hhst.youtubelite.shorts.domain.ShortsFeed
import com.hhst.youtubelite.shorts.domain.ShortsPage
import com.hhst.youtubelite.shorts.presentation.ShortsViewModel
import com.hhst.youtubelite.watch.domain.SignInRequiredException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShortsFeedSwitchTest {
    @Before fun setup() { Dispatchers.setMain(StandardTestDispatcher()) }
    @After fun cleanup() { Dispatchers.resetMain() }

    private class Feed(private vararg val items: ShortItem) : ShortsRepository {
        override suspend fun shorts() = ShortsPage(items.toList())
        override suspend fun shortsNext(cursor: String) = ShortsPage(emptyList())
    }
    private class Feedback : ShortsFeedback {
        val said = mutableListOf<String>()
        override suspend fun notInterested(item: ShortItem): Boolean { said += "no ${item.id}"; return true }
        override suspend fun dontRecommend(item: ShortItem): Boolean { said += "block ${item.channelId}"; error("YouTube said no") }
    }
    private class Ahead : ShortsPreloader {
        var last: List<String> = emptyList()
        override fun select(videoId: String) {}
        override fun preload(videoId: String?) {}
        override fun preloadAhead(videoIds: List<String>) { last = videoIds }
        override fun cancel() {}
    }

    private val main = Feed(short("a", "UC1"), short("b", "UC2"), short("c", "UC1"), short("d", "UC3"), short("e", "UC4"))
    private fun ShortsViewModel.ids() = (uiState.value.content as ShortsContent.Ready).page.items.map { it.id }

    @Test fun theSubscriptionsTabShowsItsOwnShortsAndBack() = runTest {
        val vm = ShortsViewModel(main, SavedStateHandle(), ShortsScenario.Content, null, subscriptionsFeed = Feed(short("s1")))
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c", "d", "e"), vm.ids())
        vm.onAction(ShortsAction.SelectFeed(ShortsFeed.Subscriptions))
        advanceUntilIdle()
        assertEquals(listOf("s1"), vm.ids())
        vm.onAction(ShortsAction.SelectFeed(ShortsFeed.ForYou))
        advanceUntilIdle()
        assertEquals("a", vm.ids().first())
    }

    @Test fun theSubscriptionsTabAsksASignedOutPersonToSignIn() = runTest {
        val vm = ShortsViewModel(main, SavedStateHandle(), ShortsScenario.Content, null, subscriptionsFeed = object : ShortsRepository {
            override suspend fun shorts(): ShortsPage = throw SignInRequiredException()
            override suspend fun shortsNext(cursor: String) = ShortsPage(emptyList())
        })
        advanceUntilIdle()
        vm.onAction(ShortsAction.SelectFeed(ShortsFeed.Subscriptions))
        advanceUntilIdle()
        assertEquals(ShortsContent.SignedOut, vm.uiState.value.content)
    }

    @Test fun notInterestedMovesOnAndStaysHidden() = runTest {
        val memory = ShortsMemory(MapPrefs())
        val feedback = Feedback()
        val vm = ShortsViewModel(main, SavedStateHandle(), ShortsScenario.Content, null, memory = memory, feedback = feedback)
        advanceUntilIdle()
        vm.onAction(ShortsAction.SelectItem("a"))
        vm.onAction(ShortsAction.NotInterested("a"))
        advanceUntilIdle()
        assertEquals(listOf("b", "c", "d", "e"), vm.ids())
        assertEquals("b", vm.uiState.value.currentItemId)
        assertFalse(memory.allows("a", "UC1"))
        assertEquals(listOf("no a"), feedback.said)
    }

    @Test fun dontRecommendTakesEveryShortOfTheChannelEvenWhenYouTubeRefuses() = runTest {
        val memory = ShortsMemory(MapPrefs())
        val vm = ShortsViewModel(main, SavedStateHandle(), ShortsScenario.Content, null, memory = memory, feedback = Feedback())
        advanceUntilIdle()
        vm.onAction(ShortsAction.DontRecommend("a"))
        advanceUntilIdle()
        assertEquals(listOf("b", "d", "e"), vm.ids())
        assertTrue(memory.isBlocked("UC1"))
    }

    @Test fun aShortThatPlaysIsSeenAndTheNextThreeAreFetched() = runTest {
        val memory = ShortsMemory(MapPrefs())
        val ahead = Ahead()
        val vm = ShortsViewModel(main, SavedStateHandle(), ShortsScenario.Content, null, preloader = ahead, memory = memory)
        advanceUntilIdle()
        vm.onAction(ShortsAction.SelectItem("a"))
        vm.onPlaybackReady("a")
        advanceUntilIdle()
        assertEquals(1, memory.seenCount)
        assertEquals(listOf("b", "c", "d"), ahead.last)
    }
}
