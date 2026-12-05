package com.hhst.youtubelite.player.sponsor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SponsorLabelsTest {
    @Test fun parsesTheBucket() {
        val body = """[{"videoID":"hUbCswzZQ30","segments":[{"category":"selfpromo"}]},
            {"videoID":"aaaaaaaaaaa","segments":[{"category":"sponsor"}]},
            {"videoID":"bbbbbbbbbbb","segments":[{"category":"unknown"}]}]"""
        assertEquals(mapOf("hUbCswzZQ30" to "selfpromo", "aaaaaaaaaaa" to "sponsor"), SponsorLabels.parse(body))
    }

    @Test fun badJsonIsEmpty() = assertTrue(SponsorLabels.parse("Not Found").isEmpty())

    @Test fun prefixIsFourHexChars() = assertEquals(4, SponsorLabels.prefix("dQw4w9WgXcQ").length)
}
