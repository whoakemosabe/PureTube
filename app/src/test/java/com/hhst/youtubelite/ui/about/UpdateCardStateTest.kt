package com.hhst.youtubelite.ui.about

import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.update.UpdateUi
import com.hhst.youtubelite.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCardStateTest {
    private val release = Updater.Release("1.1.60", "https://example.com/puretube.apk", 5_000_000,
        notes = listOf("Faster Home", "TV remote fix"), behind = 3)

    @Test fun noReleaseNoCard() = assertNull(updateCardState(UpdateUi.Idle, 0f))

    @Test fun availableOffersDownloadAndCanClose() {
        val card = updateCardState(UpdateUi.Available(release), 0f)!!
        assertEquals("Download", card.action)
        assertNull(card.progress)
        assertTrue(card.canClose)
        assertEquals(3, card.behind)
    }

    @Test fun downloadingFillsTheButton() {
        val card = updateCardState(UpdateUi.Downloading(release), 0.42f)!!
        assertEquals("Downloading 42%", card.action)
        assertEquals(0.42f, card.progress)
        assertFalse(card.canClose)
    }

    @Test fun progressStaysInRange() = assertEquals(1f, updateCardState(UpdateUi.Downloading(release), 1.7f)!!.progress)

    @Test fun readyInstalls() = assertEquals("Install", updateCardState(UpdateUi.Ready(java.io.File("p.apk"), release), 1f)!!.action)

    @Test fun emptyNotesStillSaySomething() =
        assertEquals(listOf("Fixes and improvements"), updateCardState(UpdateUi.Available(release.copy(notes = emptyList())), 0f)!!.notes)

    @Test fun noteIconsFollowTheWords() {
        assertEquals(AppIcon.Device, updateNoteIcon("TV: focus names centred under their buttons"))
        assertEquals(AppIcon.Check, updateNoteIcon("Fix the crash when casting"))
        assertEquals(AppIcon.Download, updateNoteIcon("Downloads keep their names"))
        assertEquals(AppIcon.Palette, updateNoteIcon("Sharper look for the dock"))
        assertEquals(AppIcon.Sparkle, updateNoteIcon("Hello there"))
    }

    @Test fun tvMatchesOnlyTheWord() = assertEquals(AppIcon.Sparkle, updateNoteIcon("Attvar"))
}
