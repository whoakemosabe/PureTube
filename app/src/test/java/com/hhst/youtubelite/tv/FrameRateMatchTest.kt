package com.hhst.youtubelite.tv

import com.hhst.youtubelite.tv.FrameRateMatch.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameRateMatchTest {
    private val m60 = Mode(1, 3840, 2160, 60f)
    private val m50 = Mode(2, 3840, 2160, 50f)
    private val m24 = Mode(3, 3840, 2160, 23.976f)
    private val hd24 = Mode(4, 1920, 1080, 24f)
    private val modes = listOf(m60, m50, m24, hd24)

    @Test fun filmsGoTo24HzAtTheSameResolution() = assertEquals(m24, FrameRateMatch.pick(modes, m60, 24f))
    @Test fun pal25GoesTo50Hz() = assertEquals(m50, FrameRateMatch.pick(modes, m60, 25f))
    @Test fun thirtyAndSixtyStayOn60Hz() {
        assertNull(FrameRateMatch.pick(modes, m60, 30f))
        assertNull(FrameRateMatch.pick(modes, m60, 60f))
    }
    @Test fun noSuitableModeLeavesTheScreenAlone() = assertNull(FrameRateMatch.pick(listOf(m60), m60, 24f))
    @Test fun oddRatesAreIgnored() = assertNull(FrameRateMatch.pick(modes, m60, 12f))
}
