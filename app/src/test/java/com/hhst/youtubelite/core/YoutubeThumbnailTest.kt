package com.hhst.youtubelite.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream

class YoutubeThumbnailTest {

    @Test
    fun readBounded_rejectsOversizeAndKeepsExactCap() {
        val exact = ByteArray(16) { 1 }
        val got = YoutubeThumbnail.readBounded(ByteArrayInputStream(exact), 16)
        assertNotNull(got)
        assertEquals(16, got!!.size)

        val over = ByteArray(17) { 2 }
        assertNull(YoutubeThumbnail.readBounded(ByteArrayInputStream(over), 16))
    }

    @Test
    fun memoryCache_growsWithTheDeviceButKeepsItsBounds() {
        val mb = 1024L * 1024
        // A 512 MB memory class gets a sixth of it.
        assertEquals(512 * mb / 6, YoutubeThumbnail.memoryCacheBytes(512, lowRam = false, sdk = 34))
        // Small classes keep the old 24 MB; very large ones stop at 96 MB.
        assertEquals(24 * mb, YoutubeThumbnail.memoryCacheBytes(96, lowRam = false, sdk = 34))
        assertEquals(96 * mb, YoutubeThumbnail.memoryCacheBytes(1024, lowRam = false, sdk = 34))
        // Low-RAM devices and Android 7 (pixels on the app heap) stay at 24 MB.
        assertEquals(24 * mb, YoutubeThumbnail.memoryCacheBytes(512, lowRam = true, sdk = 34))
        assertEquals(24 * mb, YoutubeThumbnail.memoryCacheBytes(512, lowRam = false, sdk = 25))
    }
}
