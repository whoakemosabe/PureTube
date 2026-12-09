package com.hhst.youtubelite.player.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackLoadControlTest {
    private val mb = 1024L * 1024

    @Test fun aTvKeepsTwentySecondsOfHighBitrateVideoOnASmallHeap() {
        // A 192 MB TV heap playing 4K at 20 Mbit/s (2.5 MB/s): an eighth held under 10 s.
        val budget = mediaBufferBudgetBytes(192 * mb, television = true)
        assertEquals(48 * mb, budget.toLong())
        assertTrue(budget / (2.5 * mb) >= 19)
    }

    @Test fun budgetsStayWithinTheirBounds() {
        assertEquals(32 * mb, mediaBufferBudgetBytes(64 * mb, television = true).toLong())
        assertEquals(96 * mb, mediaBufferBudgetBytes(1024 * mb, television = true).toLong())
        assertEquals(16 * mb, mediaBufferBudgetBytes(64 * mb).toLong())
        assertEquals(32 * mb, mediaBufferBudgetBytes(256 * mb).toLong())
        assertEquals(64 * mb, mediaBufferBudgetBytes(1024 * mb).toLong())
    }
}
