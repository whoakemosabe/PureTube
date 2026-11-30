package com.hhst.youtubelite.tv

import org.junit.Assert.assertEquals
import org.junit.Test

class TvMenuScrollTest {
    private val spec = InstantBringIntoView(lead = 50f)

    @Test
    fun aRowWellInsideTheMenuDoesNotScroll() {
        assertEquals(0f, spec.calculateScrollDistance(offset = 100f, size = 60f, containerSize = 500f))
    }

    @Test
    fun aRowNearTheBottomScrollsSoTheNextRowShows() {
        // Row ends at 480 of 500: it moves up until 50 px of room show below it.
        assertEquals(30f, spec.calculateScrollDistance(offset = 420f, size = 60f, containerSize = 500f))
    }

    @Test
    fun aRowNearTheTopScrollsSoThePreviousRowShows() {
        assertEquals(-40f, spec.calculateScrollDistance(offset = 10f, size = 60f, containerSize = 500f))
    }

    @Test
    fun aRowTallerThanTheRoomLeftJustFits() {
        // Only 10 px of room each side: it keeps that, not the full 50.
        assertEquals(-10f, spec.calculateScrollDistance(offset = 0f, size = 480f, containerSize = 500f))
    }
}
