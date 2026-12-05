@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.hhst.youtubelite.downloader.io

import com.hhst.youtubelite.downloader.core.MuxResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Mp4TagsTest {
    init { com.hhst.youtubelite.cast.TestBuildFingerprint.ensure() }

    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)

    private fun muxed(name: String, audioOnly: Boolean): File = runBlocking {
        val input = File.createTempFile("tag-in", if (audioOnly) ".m4a" else ".mp4")
        javaClass.classLoader!!.getResourceAsStream(name)!!.use { s -> input.outputStream().use { s.copyTo(it) } }
        val out = File.createTempFile("tag-out", if (audioOnly) ".m4a" else ".mp4")
        assertTrue(DownloadFinalizerImpl().muxAndVerify(listOf(input), out, audioOnly) is MuxResult.Ok)
        input.delete()
        out
    }

    @Test fun taggedVideoStillPlays() {
        val file = muxed("downloader/media/avc_aac.mp4", audioOnly = false)
        val before = MediaFileIo.scan(file).map { it.mime to it.durationUs }
        assertNotNull(Mp4Tags.write(file, Mp4Tags.Tags("Title é", "Channel", "https://youtu.be/x", jpeg)))
        assertNull(MediaFileIo.verify(MediaFileIo.scan(file), audioOnly = false))
        assertEquals(before, MediaFileIo.scan(file).map { it.mime to it.durationUs })
        val bytes = file.readBytes()
        assertTrue(String(bytes, Charsets.ISO_8859_1).contains("ilst"))
        assertTrue(String(bytes, Charsets.UTF_8).contains("Title é"))
        assertTrue(String(bytes, Charsets.ISO_8859_1).contains("covr"))
        // A second pass finds the tags already there and leaves the file alone.
        assertNull(Mp4Tags.write(file, Mp4Tags.Tags("Other", null, null, null)))
        file.delete()
    }

    @Test fun taggedAudioStillPlaysAndRestoreUndoes() {
        val file = muxed("downloader/media/aac.m4a", audioOnly = true)
        val original = file.readBytes()
        val undo = Mp4Tags.write(file, Mp4Tags.Tags("Song", "Artist", null, null))!!
        assertNull(MediaFileIo.verify(MediaFileIo.scan(file), audioOnly = true))
        Mp4Tags.restore(file, undo)
        assertTrue(original.contentEquals(file.readBytes()))
        file.delete()
    }

    @Test fun nothingToWriteIsANoOp() {
        val file = muxed("downloader/media/aac.m4a", audioOnly = true)
        assertNull(Mp4Tags.write(file, Mp4Tags.Tags(" ", null, null, byteArrayOf(1, 2, 3))))
        file.delete()
    }
}
