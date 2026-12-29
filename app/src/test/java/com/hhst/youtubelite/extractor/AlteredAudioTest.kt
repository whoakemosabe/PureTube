package com.hhst.youtubelite.extractor

import com.liskovsoft.youtubeapi.videoinfo.V2.PlayerFormat
import com.liskovsoft.youtubeapi.videoinfo.V2.playerAnswer
import org.junit.Assert.assertEquals
import org.junit.Test

class AlteredAudioTest {
    private fun formats(json: String): List<PlayerFormat> =
        playerAnswer("""{"playabilityStatus":{"status":"OK"},"streamingData":{"adaptiveFormats":[$json]}}""").adaptiveFormats

    private fun audio(bitrate: Int, extra: String = "", itag: Int = 251) =
        """{"itag":$itag,"mimeType":"audio/webm; codecs=\"opus\"","bitrate":$bitrate,"url":"https://media.example.test/$bitrate"$extra}"""

    private fun track(id: String) = ""","audioTrack":{"id":"$id","displayName":"$id"}"""

    @Test fun theNormalSoundWinsOverALouderCopyOfIt() {
        val kept = withoutAlteredAudio(formats(listOf(audio(108013, ""","isDrc":true"""), audio(106944), audio(110000, ""","isVb":true""")).joinToString(",")))
        assertEquals(listOf(106944), kept.map { it.bitrate })
    }

    @Test fun anAlteredTrackStaysWhenItIsTheOnlySoundInThatLanguage() {
        val kept = withoutAlteredAudio(formats(listOf(
            audio(1, track("en.4")), audio(2, track("en.4") + ""","isDrc":true"""), audio(3, track("de.3") + ""","isDrc":true""")).joinToString(",")))
        assertEquals(listOf(1, 3), kept.map { it.bitrate })
    }
}
