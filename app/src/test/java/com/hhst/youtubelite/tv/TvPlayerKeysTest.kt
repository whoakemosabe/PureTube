package com.hhst.youtubelite.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Back and picks in the player's panels, and how far Left and Right seek. */
class TvPlayerKeysTest {
    @Test fun backFromAListReachedThroughSettingsReturnsToSettings() {
        SETTINGS_CHILDREN.forEach { assertEquals(TvPanel.Settings, panelAfterBack(it, origin = TvPanel.Settings)) }
    }

    /** Quality, Speed and Captions have their own buttons: Back from there is one step, not two. */
    @Test fun backFromAListOpenedByItsOwnButtonCloses() {
        listOf(TvPanel.Quality, TvPanel.Speed, TvPanel.Captions).forEach { assertNull(panelAfterBack(it, origin = it)) }
    }

    @Test fun backFromCaptionStyleReturnsToCaptionsHoweverItWasReached() {
        assertEquals(TvPanel.Captions, panelAfterBack(TvPanel.CaptionStyle, origin = TvPanel.Settings))
        assertEquals(TvPanel.Captions, panelAfterBack(TvPanel.CaptionStyle, origin = TvPanel.Captions))
    }

    @Test fun backFromATopPanelCloses() {
        listOf(TvPanel.Settings, TvPanel.Description, TvPanel.Comments, TvPanel.Chat, TvPanel.Channel, TvPanel.Save)
            .forEach { assertNull(panelAfterBack(it, origin = it)) }
    }

    @Test fun backNeverLoops() {
        TvPanel.entries.forEach { start ->
            listOf(TvPanel.Settings, start).forEach { origin ->
                var panel: TvPanel? = start
                var steps = 0
                while (panel != null) {
                    panel = panelAfterBack(panel, origin)
                    assertTrue("Back from $start goes round in circles", ++steps <= 3)
                }
            }
        }
    }

    @Test fun aPickGoesBackToSettingsOnlyWhenItCameFromThere() {
        assertEquals(TvPanel.Settings, panelAfterPick(origin = TvPanel.Settings))
        assertNull(panelAfterPick(origin = TvPanel.Quality))
        assertNull(panelAfterPick(origin = null))
    }

    @Test fun seekStepsGrowWhileTheKeyIsHeld() {
        assertEquals(10_000L, seekStep(0))
        assertEquals(10_000L, seekStep(7))
        assertEquals(30_000L, seekStep(8))
        assertEquals(60_000L, seekStep(20))
        assertEquals(120_000L, seekStep(35))
    }

    @Test fun heldSeekStepsGrowWithTheVideosLength() {
        val threeHours = 3 * 3_600_000L
        assertEquals(10_000L, seekStep(0, threeHours))
        assertEquals(threeHours / 200, seekStep(8, threeHours))
        assertEquals(threeHours / 100, seekStep(20, threeHours))
        assertEquals(threeHours / 50, seekStep(35, threeHours))
        // A short video keeps the plain steps.
        assertEquals(30_000L, seekStep(8, 600_000L))
    }

    @Test fun aSeekStaysInsideTheVideo() {
        assertEquals(0L, seekTarget(5_000L, -10_000L, durationMs = 60_000L))
        assertEquals(60_000L, seekTarget(55_000L, 10_000L, durationMs = 60_000L))
        assertEquals(30_000L, seekTarget(20_000L, 10_000L, durationMs = 60_000L))
    }

    @Test fun anUnknownLengthDoesNotLimitASeekForward() {
        assertEquals(25_000L, seekTarget(15_000L, 10_000L, durationMs = 0L))
        assertEquals(0L, seekTarget(5_000L, -10_000L, durationMs = 0L))
    }

    @Test fun theQualityButtonShowsWhatIsPlaying() {
        assertEquals("4K", qualityBadge("2160p60"))
        assertEquals("8K", qualityBadge("4320p"))
        assertEquals("1080", qualityBadge("1080p"))
        assertEquals(null, qualityBadge("Auto"))
        assertEquals(null, qualityBadge(null))
    }
}
