package com.hhst.youtubelite.tv

import com.hhst.youtubelite.player.engine.LoopMode
import com.hhst.youtubelite.player.engine.PlaybackSnapshot
import com.hhst.youtubelite.tv.browse.TvCard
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

    // A phone still connected from casting earlier used to switch the TV's own autoplay off.
    @Test fun thePhonePicksWhatFollowsOnlyForItsOwnVideo() {
        val fromTv = TvNowPlaying("v", "Title", null)
        assertFalse(phoneLeads("Pixel", fromTv))
        assertTrue(phoneLeads("Pixel", fromTv.copy(fromPhone = true)))
        assertFalse(phoneLeads(null, fromTv.copy(fromPhone = true)))
        assertFalse(phoneLeads("Pixel", null))
    }

    @Test fun aRecommendationThatCannotPlayIsPassedOver() {
        fun card(id: String?, members: Boolean = false) = TvCard(key = "r-$id", title = "", subtitle = "", artwork = "",
            videoId = id, membersOnly = members)
        val cards = listOf(card(null), card("v"), card("m", members = true), card("next"), card("later"))
        assertEquals("next", nextRecommended(cards, "v")?.videoId)
        assertEquals(null, nextRecommended(cards.take(3), "v"))
    }
}
