package com.hhst.youtubelite.player

import com.hhst.youtubelite.player.FrameRateMatch.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameRateMatchTest {
    @Test fun theModeHoldsWhileTheNextVideoLoadsAndReturnsWhenPlaybackCloses() {
        assertEquals(FrameRateMatch.Wanted.Rate(24f), FrameRateMatch.wanted(true, hasVideo = true, prepared = true, fps = 24))
        assertEquals(FrameRateMatch.Wanted.Keep, FrameRateMatch.wanted(true, hasVideo = true, prepared = false, fps = 0))
        assertEquals(FrameRateMatch.Wanted.Keep, FrameRateMatch.wanted(true, hasVideo = true, prepared = true, fps = 0))
        assertEquals(FrameRateMatch.Wanted.Normal, FrameRateMatch.wanted(true, hasVideo = false, prepared = false, fps = 0))
        assertEquals(FrameRateMatch.Wanted.Normal, FrameRateMatch.wanted(false, hasVideo = true, prepared = true, fps = 24))
    }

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

    private val p60 = Mode(10, 1080, 2400, 60f)
    private val p90 = Mode(11, 1080, 2400, 90f)
    private val p120 = Mode(12, 1080, 2400, 120f)
    private val p48 = Mode(13, 1080, 2400, 48f)
    private val phone = listOf(p60, p90, p120, p48)

    @Test fun phoneFilmsTakeTheLowestSuitingRateAboveTheScrollFloor() {
        assertEquals(p48, FrameRateMatch.pick(phone, p60, 24f, FrameRateMatch.PHONE_MIN_HZ))
        assertEquals(p120, FrameRateMatch.pick(listOf(p60, p90, p120), p60, 24f, FrameRateMatch.PHONE_MIN_HZ))
    }
    @Test fun phoneOn120HzAlreadySuitsFilms() =
        assertNull(FrameRateMatch.pick(phone, p120, 24f, FrameRateMatch.PHONE_MIN_HZ))
    @Test fun phoneThirtyStaysOn60Hz() =
        assertNull(FrameRateMatch.pick(phone, p60, 30f, FrameRateMatch.PHONE_MIN_HZ))
    @Test fun phoneWithoutA50HzModeLeavesPalAlone() =
        assertNull(FrameRateMatch.pick(phone, p60, 25f, FrameRateMatch.PHONE_MIN_HZ))
    @Test fun phoneOn90HzAlreadySuitsThirty() =
        assertNull(FrameRateMatch.pick(phone, p90, 30f, FrameRateMatch.PHONE_MIN_HZ))
    @Test fun phoneOn90HzMovesTo120ForFilms() =
        assertEquals(p120, FrameRateMatch.pick(listOf(p60, p90, p120), p90, 24f, FrameRateMatch.PHONE_MIN_HZ))
}
