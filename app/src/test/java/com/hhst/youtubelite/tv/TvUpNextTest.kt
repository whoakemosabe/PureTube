package com.hhst.youtubelite.tv

import com.hhst.youtubelite.player.engine.LoopMode
import com.hhst.youtubelite.player.engine.PlaybackSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvUpNextTest {
    private fun at(positionMs: Long, durationMs: Long = 600_000L, live: Boolean = false, ended: Boolean = false,
        loop: LoopMode = LoopMode.QUEUE_NEXT) =
        PlaybackSnapshot(videoId = "v", positionMs = positionMs, durationMs = durationMs, isLive = live, ended = ended, loopMode = loop)

    @Test fun comesInOverTheLastTenSeconds() {
        assertFalse(upNextLead(at(589_999L)))
        assertTrue(upNextLead(at(590_000L)))
        assertTrue(upNextLead(at(599_999L)))
    }

    @Test fun notOnceEndedOrForLiveOrShortVideos() {
        // Ended is the old end-of-video countdown, not the lead-in.
        assertFalse(upNextLead(at(600_000L, ended = true)))
        assertFalse(upNextLead(at(600_000L)))
        assertFalse(upNextLead(at(595_000L, live = true)))
        assertFalse(upNextLead(at(25_000L, durationMs = 30_000L)))
        assertFalse(upNextLead(at(0L, durationMs = 0L)))
    }

    @Test fun nothingFollowsALoopOrAPauseAtTheEnd() {
        assertFalse(upNextLead(at(595_000L, loop = LoopMode.LOOP_ONE)))
        assertFalse(upNextLead(at(595_000L, loop = LoopMode.PAUSE_AT_END)))
        assertTrue(upNextLead(at(595_000L, loop = LoopMode.QUEUE_RANDOM)))
    }

    @Test fun secondsRoundUpAndNeverGoBelowZero() {
        assertEquals(10, upNextSeconds(10_000L))
        assertEquals(10, upNextSeconds(9_001L))
        assertEquals(1, upNextSeconds(1L))
        assertEquals(0, upNextSeconds(0L))
        assertEquals(0, upNextSeconds(-50L))
    }
}
