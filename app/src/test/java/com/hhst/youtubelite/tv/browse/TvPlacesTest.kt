package com.hhst.youtubelite.tv.browse

import com.hhst.youtubelite.search.domain.SearchFilters
import com.hhst.youtubelite.search.domain.SearchSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Where screens keep the tile to come back to after a video. */
class TvPlacesTest {
    @Test fun theSameSearchComesBackToTheSamePlace() {
        assertEquals(searchPlace("cats", SearchFilters()), searchPlace("cats", SearchFilters()))
    }

    @Test fun anotherSearchOrFilterStartsFresh() {
        val cats = searchPlace("cats", SearchFilters())
        assertNotEquals(cats, searchPlace("dogs", SearchFilters()))
        val sorted = SearchFilters().copy(sort = SearchSort.entries.first { it != SearchFilters().sort })
        assertNotEquals(cats, searchPlace("cats", sorted))
    }

    @Test fun eachChannelTabKeepsItsOwnPlace() {
        val tabs = TvChannelTab.entries
        assertEquals(tabs.size, tabs.map { channelPlace("UC1", it) }.toSet().size)
        assertNotEquals(channelPlace("UC1", tabs.first()), channelPlace("UC2", tabs.first()))
    }
}
