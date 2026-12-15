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
    @Test fun sidebarHasThreeGroupsWithoutTheSectionsFoldedIntoOthers() {
        val shown = SIDEBAR_GROUPS.flatten()
        assertEquals(listOf(TvSection.Search, TvSection.Home, TvSection.Shorts), SIDEBAR_GROUPS[0])
        assertEquals(listOf(TvSection.Subscriptions, TvSection.Library), SIDEBAR_GROUPS[1])
        assertEquals(emptyList<TvSection>(), shown.filter { it == TvSection.Channels || it in LIBRARY_TABS || it == TvSection.Settings })
        assertEquals(shown.size, shown.toSet().size)
    }

    @Test fun everySectionIsReachable() {
        val reachable = SIDEBAR_GROUPS.flatten() + LIBRARY_TABS + TvSection.Settings + TvSection.Channels
        assertEquals(TvSection.entries.toSet(), reachable.toSet())
    }
}
