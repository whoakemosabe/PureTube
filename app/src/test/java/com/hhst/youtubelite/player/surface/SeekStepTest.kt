package com.hhst.youtubelite.player.surface

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SeekStepTest {
    @Test fun withoutChaptersStepsAreTenths() {
        assertEquals(0, seekStepIndex(0, 100_000, emptyList()))
        assertEquals(0, seekStepIndex(9_999, 100_000, emptyList()))
        assertEquals(1, seekStepIndex(10_000, 100_000, emptyList()))
        assertEquals(9, seekStepIndex(100_000, 100_000, emptyList()))
    }

    @Test fun chaptersAreTheSteps() {
        val chapters = listOf(0L, 30_000L, 60_000L)
        assertEquals(0, seekStepIndex(29_000, 100_000, chapters))
        assertEquals(1, seekStepIndex(30_000, 100_000, chapters))
        assertEquals(2, seekStepIndex(99_000, 100_000, chapters))
    }

    @Test fun movingWithinAStepGivesNoTick() =
        assertEquals(seekStepIndex(31_000, 100_000, listOf(30_000L)), seekStepIndex(59_000, 100_000, listOf(30_000L)))

    @Test fun crossingAStepTicks() =
        assertNotEquals(seekStepIndex(29_000, 100_000, listOf(30_000L)), seekStepIndex(31_000, 100_000, listOf(30_000L)))

    @Test fun unknownLengthNeverTicks() = assertEquals(0, seekStepIndex(5_000, 0, emptyList()))
}
