package com.hhst.youtubelite.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchPreparationTest {
    @Test
    fun startsTheTappedVideo() {
        val prepared = mutableListOf<String>()
        WatchPreparation.start("dQw4w9WgXcQ", fixtures = false) { prepared += it }
        assertEquals(listOf("dQw4w9WgXcQ"), prepared)
    }

    @Test
    fun skipsMissingIdsAndFixtureScenes() {
        val prepared = mutableListOf<String>()
        WatchPreparation.start(null, fixtures = false) { prepared += it }
        WatchPreparation.start("  ", fixtures = false) { prepared += it }
        WatchPreparation.start("dQw4w9WgXcQ", fixtures = true) { prepared += it }
        assertEquals(emptyList<String>(), prepared)
    }

    @Test
    fun aFailingPreparationNeverBlocksTheTap() {
        WatchPreparation.start("dQw4w9WgXcQ", fixtures = false) { error("engine unavailable") }
    }
}
