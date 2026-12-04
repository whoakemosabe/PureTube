package com.hhst.youtubelite.player.datasource

import android.view.Display
import com.hhst.youtubelite.extractor.Format
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamSelectionHdrTest {

    @After
    fun tearDown() {
        StreamSelection.preferHdr = false
    }

    private fun video(height: Int, codec: String, bitrate: Int, label: String? = null) = Format(
        url = "https://example.com/v$height-$codec", itag = height + bitrate, height = height, width = height * 16 / 9,
        fps = 60, bitrate = bitrate, codec = codec, qualityLabel = label, videoOnly = true, mimeType = "video/webm",
    )

    private val sdrVp9 = video(2160, "vp09.00.51.08", 20_000_000, "2160p60")
    private val hdrVp9 = video(2160, "vp09.02.51.10.01.09.16.09.00", 30_000_000, "2160p60 HDR")
    private val sdrAvc = video(1080, "avc1.64002a", 4_000_000, "1080p60")
    private val hdrVp9At1080 = video(1080, "vp09.02.41.10.01.09.16.09.00", 6_000_000, "1080p60 HDR")

    @Test
    fun isHdr_readsTheLabelAndTheCodec() {
        assertTrue(StreamSelection.isHdr(hdrVp9))
        assertTrue(StreamSelection.isHdr(video(2160, "vp09.02.51.10.01.09.16.09.00", 1)))
        assertTrue(StreamSelection.isHdr(video(2160, "av01.0.13M.10.0.110.09.16.09.0", 1)))
        assertFalse(StreamSelection.isHdr(video(2160, "av01.0.12M.08", 1)))
        assertFalse(StreamSelection.isHdr(sdrVp9))
        assertFalse(StreamSelection.isHdr(sdrAvc))
    }

    @Test
    fun sdrScreen_leavesHdrOut_evenWhenItHasTheHigherBitrate() {
        val pool = StreamSelection.filterBest(listOf(hdrVp9, sdrVp9, hdrVp9At1080, sdrAvc))
        assertEquals(listOf(sdrVp9, sdrAvc), pool)
    }

    @Test
    fun sdrScreen_keepsHdrWhenAVideoHasNothingElse() {
        assertEquals(listOf(hdrVp9), StreamSelection.filterBest(listOf(hdrVp9)))
    }

    @Test
    fun hdrScreen_hdrWinsAtEveryHeight_overH264Too() {
        StreamSelection.preferHdr = true
        val pool = StreamSelection.filterBest(listOf(sdrVp9, hdrVp9, sdrAvc, hdrVp9At1080))
        assertEquals(listOf(hdrVp9, hdrVp9At1080), pool)
    }

    @Test
    fun hdrScreen_keepsSdrWhereNoHdrExists() {
        StreamSelection.preferHdr = true
        assertEquals(listOf(sdrVp9, sdrAvc), StreamSelection.filterBest(listOf(sdrVp9, sdrAvc)))
    }

    @Test
    fun screenNeedsHdr10OrHlg() {
        assertTrue(HdrScreen.showsHdr(intArrayOf(Display.HdrCapabilities.HDR_TYPE_HDR10)))
        assertTrue(HdrScreen.showsHdr(intArrayOf(Display.HdrCapabilities.HDR_TYPE_HLG)))
        assertFalse(HdrScreen.showsHdr(intArrayOf(Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION)))
        assertFalse(HdrScreen.showsHdr(IntArray(0)))
    }
}
