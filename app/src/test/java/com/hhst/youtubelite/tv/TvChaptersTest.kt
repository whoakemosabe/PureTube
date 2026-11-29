package com.hhst.youtubelite.tv

import com.hhst.youtubelite.extractor.descriptionChapters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TvChaptersTest {
    @Test
    fun readsTimestampsAtLineStart() {
        val chapters = descriptionChapters(
            """
            Today we build a forge.

            0:00 Intro
            1:23 - Setting the PIN
            (12:05) Installing Doom
            1:02:03 Verdict
            """.trimIndent(),
        )
        assertEquals(listOf("Intro", "Setting the PIN", "Installing Doom", "Verdict"), chapters.map { it.title })
        assertEquals(listOf(0, 83, 725, 3723), chapters.map { it.startSeconds })
    }

    @Test
    fun readsTimestampsAtLineEnd() {
        val chapters = descriptionChapters("Intro 0:00\nMiddle - 2:00\nEnd 4:30")
        assertEquals(listOf(0, 120, 270), chapters.map { it.startSeconds })
        assertEquals("Middle", chapters[1].title)
    }

    @Test
    fun needsAStartAtZeroAndThreeChapters() {
        assertTrue(descriptionChapters("1:00 One\n2:00 Two\n3:00 Three").isEmpty())
        assertTrue(descriptionChapters("0:00 One\n2:00 Two").isEmpty())
    }

    @Test
    fun stopsWhenTimesGoBackwards() {
        val chapters = descriptionChapters("0:00 A\n1:00 B\n2:00 C\nTimes I liked: 0:30 again")
        assertEquals(3, chapters.size)
    }
}
