package com.hhst.youtubelite.tv

import android.view.KeyEvent
import com.hhst.youtubelite.tv.browse.TvCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TvScreensaverTest {
    @Before fun reset() = TvIdle.touch(now = 0L)

    @Test fun theWakingKeyDoesNothingElse() {
        TvIdle.show()
        assertTrue(TvIdle.onKey(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN, now = 10L))
        assertFalse(TvIdle.showing.value)
        // Its repeats and its release are used up too, so OK doesn't also click a tile.
        assertTrue(TvIdle.onKey(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN, now = 20L))
        assertTrue(TvIdle.onKey(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_UP, now = 30L))
        // The next press is an ordinary one.
        assertFalse(TvIdle.onKey(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN, now = 40L))
        assertFalse(TvIdle.onKey(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_UP, now = 50L))
    }

    @Test fun keysPassWhileItIsDownAndRestartTheWait() {
        assertFalse(TvIdle.onKey(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.ACTION_DOWN, now = 5_000L))
        assertEquals(5_000L, TvIdle.lastInput.value)
        assertEquals(SCREENSAVER_IDLE_MS, TvIdle.untilDue(now = 5_000L))
        assertEquals(0L, TvIdle.untilDue(now = 5_000L + SCREENSAVER_IDLE_MS + 1))
    }

    @Test fun volumeNeitherWakesItNorCountsAsUse() {
        TvIdle.show()
        assertFalse(TvIdle.onKey(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.ACTION_DOWN, now = 99L))
        assertTrue(TvIdle.showing.value)
        assertEquals(0L, TvIdle.lastInput.value)
    }

    @Test fun theScreenStaysOnOnlyAsLongAsItShould() {
        assertTrue(keepScreenOn(playing = true, screensaver = false, lastInput = 0L, now = Long.MAX_VALUE / 2))
        assertFalse(keepScreenOn(playing = false, screensaver = false, lastInput = 0L, now = 1L))
        assertTrue(keepScreenOn(playing = false, screensaver = true, lastInput = 0L, now = SCREENSAVER_IDLE_MS + SCREENSAVER_MAX_MS - 1))
        // Then the TV's own screensaver and sleep take over.
        assertFalse(keepScreenOn(playing = false, screensaver = true, lastInput = 0L, now = SCREENSAVER_IDLE_MS + SCREENSAVER_MAX_MS))
    }

    @Test fun picturesAreWideVideosEachOnce() {
        fun card(key: String, videoId: String?, short: Boolean = false, artwork: String = "https://i.ytimg.com/vi/$key/hqdefault.jpg") =
            TvCard(key, key, "", artwork, videoId = videoId, short = short)
        val picked = screensaverCards(listOf(
            card("a", "a"), card("a2", "a"), card("short", "s", short = true), card("channel", null),
            card("bare", "b", artwork = ""), card("c", "c"),
        ), seed = 1L)
        assertEquals(setOf("a", "c"), picked.map { it.videoId }.toSet())
        assertEquals(2, picked.size)
    }

    @Test fun aVideoThatJustStoppedRestartsTheWait() {
        // A long video with no keys pressed: the last key is far in the past.
        TvIdle.active(now = 2 * 60 * 60_000L)
        assertEquals(SCREENSAVER_IDLE_MS, TvIdle.untilDue(now = 2 * 60 * 60_000L))
        assertTrue(keepScreenOn(playing = false, screensaver = true, lastInput = TvIdle.lastInput.value, now = 2 * 60 * 60_000L + 1))
    }

    @Test fun backWakesItAndRestartsTheWait() {
        TvIdle.show()
        TvIdle.wokenByBack(now = 7_000L)
        assertFalse(TvIdle.showing.value)
        assertEquals(SCREENSAVER_IDLE_MS, TvIdle.untilDue(now = 7_000L))
    }

    @Test fun okPlaysTheVideoOnScreenOtherKeysOnlyWake() {
        val card = TvCard("v", "A video", "", "https://i.ytimg.com/vi/v/hqdefault.jpg", videoId = "v")
        TvIdle.shown = card
        TvIdle.show()
        assertTrue(TvIdle.onKey(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_DOWN, now = 1L))
        assertEquals(null, TvIdle.takePicked())
        TvIdle.onKey(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_UP, now = 2L)
        TvIdle.show()
        assertTrue(TvIdle.onKey(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN, now = 3L))
        assertFalse(TvIdle.showing.value)
        assertEquals(card, TvIdle.takePicked())
        // Taken once: the player gets it, nothing plays it again.
        assertEquals(null, TvIdle.takePicked())
        TvIdle.onKey(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_UP, now = 4L)
        TvIdle.shown = null
    }
}
