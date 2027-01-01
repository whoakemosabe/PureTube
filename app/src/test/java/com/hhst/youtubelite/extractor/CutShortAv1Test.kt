package com.hhst.youtubelite.extractor

import com.liskovsoft.youtubeapi.videoinfo.V2.PlayerFormat
import com.liskovsoft.youtubeapi.videoinfo.V2.playerAnswer
import org.junit.Assert.assertEquals
import org.junit.Test

class CutShortAv1Test {
    private fun kept(vararg formats: String): List<Int?> = withoutCutShortAv1(
        playerAnswer("""{"playabilityStatus":{"status":"OK"},"streamingData":{"adaptiveFormats":[${formats.joinToString(",")}]}}""")
            .adaptiveFormats).map(PlayerFormat::itag)

    private fun format(itag: Int, mime: String, ms: Long?) =
        """{"itag":$itag,"mimeType":"$mime","url":"https://media.example.test/$itag"${ms?.let { ""","approxDurationMs":"$it"""" }.orEmpty()}}"""

    private fun av1(ms: Long?) = format(399, """video/mp4; codecs=\"av01.0.08M.08\"""", ms)
    private fun vp9(ms: Long?) = format(248, """video/webm; codecs=\"vp9\"""", ms)
    private fun opus(ms: Long?) = format(251, """audio/webm; codecs=\"opus\"""", ms)

    @Test fun anAv1CopyThatEndsEarlyIsLeftOut() {
        // The lengths YouTube gave for KHoHFKaZhmE on 2027-01-01.
        assertEquals(listOf(248, 251), kept(av1(244_680), vp9(254_710), opus(254_741)))
    }

    @Test fun anAv1CopyOfTheFullLengthStays() {
        assertEquals(listOf(399, 248), kept(av1(254_700), vp9(254_710)))
        assertEquals(listOf(399, 248), kept(av1(252_711), vp9(254_710)))
    }

    @Test fun nothingIsDroppedWithoutSomethingToCompare() {
        assertEquals(listOf(399, 251), kept(av1(244_680), opus(254_741)))
        assertEquals(listOf(399, 248), kept(av1(null), vp9(254_710)))
        assertEquals(listOf(399, 248), kept(av1(244_680), vp9(null)))
    }
}
