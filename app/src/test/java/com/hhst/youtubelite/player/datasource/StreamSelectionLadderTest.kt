package com.hhst.youtubelite.player.datasource

import com.hhst.youtubelite.extractor.Format
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamSelectionLadderTest {
    private fun video(height: Int, codec: String) = Format(
        url = "https://rr.googlevideo.com/videoplayback?itag=$height$codec", height = height, width = height * 16 / 9,
        fps = 30, codec = codec, videoOnly = true,
        mimeType = if (codec.startsWith("vp")) "video/webm" else "video/mp4", bitrate = height * 1000,
    )
    private fun audio(codec: String, bitrate: Int) = Format(
        url = "https://rr.googlevideo.com/videoplayback?a=$codec", codec = codec, audioOnly = true, bitrate = bitrate,
        mimeType = if (codec == "opus") "audio/webm" else "audio/mp4",
    )

    @Test fun aFourKVideoGetsOneCodecFromTopToBottom() {
        val formats = listOf(2160, 1440, 1080, 720, 480, 360).flatMap { h ->
            listOfNotNull(video(h, "vp09.00.51.08"), if (h <= 1080) video(h, "avc1.640028") else null)
        }
        val ladder = StreamSelection.adaptiveLadder(formats)
        assertEquals(listOf(2160, 1440, 1080, 720, 480, 360), ladder.map { it.height })
        assertEquals(setOf(3), ladder.map { StreamSelection.codecPriority(it.codec) }.toSet())
    }

    @Test fun aSingleCodecPoolStaysAsItWas() {
        val formats = listOf(1080, 720, 360).map { video(it, "avc1.640028") }
        assertEquals(StreamSelection.filterBest(formats), StreamSelection.adaptiveLadder(formats))
    }

    @Test fun aTopCodecWithoutLowRungsKeepsTheMixedLadder() {
        val formats = listOf(video(2160, "vp09.00.51.08"), video(1440, "vp09.00.50.08")) +
            listOf(1080, 720, 360).map { video(it, "avc1.640028") }
        assertEquals(listOf(2160, 1440, 1080, 720, 360), StreamSelection.adaptiveLadder(formats).map { it.height })
    }

    @Test fun commonAudioWinsOverAHigherBitrateSurroundTrack() {
        val picked = StreamSelection.bestAudio(listOf(audio("opus", 160_000), audio("mp4a.40.2", 128_000), audio("ec-3", 384_000)))
        assertEquals("opus", picked?.codec)
        assertEquals("ec-3", StreamSelection.bestAudio(listOf(audio("ec-3", 384_000)))?.codec)
        assertNull(StreamSelection.bestAudio(emptyList()))
    }

    @Test fun decoderFailuresNameTheirCodecFamily() {
        assertEquals(3, StreamSelection.failedFamily("video/x-vnd.on2.vp9", null))
        assertEquals(3, StreamSelection.failedFamily(null, "vp09.02.51.10"))
        assertEquals(4, StreamSelection.failedFamily("video/avc", null))
        assertEquals(1, StreamSelection.failedFamily("video/av01", null))
        assertNull(StreamSelection.failedFamily("audio/opus", null))
    }
}
