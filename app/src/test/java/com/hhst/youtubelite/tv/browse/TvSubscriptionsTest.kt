package com.hhst.youtubelite.tv.browse

import org.junit.Assert.assertEquals
import org.junit.Test

class TvSubscriptionsTest {
    private fun card(name: String) = TvCard("c-$name", name, "", "", channelId = "UC$name")

    @Test fun relevantKeepsYouTubesOrderAndStopsAtEight() {
        val cards = (1..12).map { card("n$it") }
        assertEquals(cards.take(8), subscriptionsRelevant(cards))
    }

    @Test fun alphabeticalIgnoresCaseAndTheAtSign() {
        val sorted = subscriptionsAlphabetical(listOf(card("zed"), card("@Alpha"), card("beta"), card("Charlie")))
        assertEquals(listOf("@Alpha", "beta", "Charlie", "zed"), sorted.map { it.title })
    }
}

class TvSidebarListTest {
    @Test fun channelsLiveInsideSubscriptionsNotInTheSidebar() {
        assertEquals(false, TvSection.Channels in SIDEBAR_LIST)
        assertEquals(true, TvSection.Subscriptions in SIDEBAR_LIST)
    }
}
