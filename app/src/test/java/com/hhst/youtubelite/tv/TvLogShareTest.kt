package com.hhst.youtubelite.tv

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.hhst.youtubelite.net.LanHttpServer
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TvLogShareTest {
    @Test fun theCodeReadsBackAsTheLink() {
        val url = TvLogShare.urlFor("192.168.1.23", 41234, "abcdefghjk")
        assertEquals("http://192.168.1.23:41234/abcdefghjk.zip", url)
        val size = 360
        val source = RGBLuminanceSource(size, size, TvLogShare.qrPixels(url, size))
        assertEquals(url, QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text)
    }

    @Test fun keysAreLongAndUnguessable() {
        val keys = (1..50).map { TvLogShare.randomKey() }
        assertTrue(keys.all { it.length == 10 && it.all { c -> c in "abcdefghjkmnpqrstuvwxyz23456789" } })
        assertNotEquals(keys[0], keys[1])
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test fun onlyTheKeyedPathServesTheLogAndTheOfferEnds() {
        val archive = File.createTempFile("log", ".zip").apply { writeBytes(byteArrayOf(1, 2, 3, 4)); deleteOnExit() }
        var now = 0L
        val server = TvLogShare.Server("127.0.0.1", archive, "/key123.zip") { now }
        server.start(LanHttpServer.SOCKET_READ_TIMEOUT, true)
        try {
            fun get(path: String): Pair<Int, ByteArray> {
                val connection = URL("http://127.0.0.1:${server.listeningPort}$path").openConnection() as HttpURLConnection
                connection.setRequestProperty("Connection", "close")
                val code = connection.responseCode
                val body = (if (code < 400) connection.inputStream else connection.errorStream)?.use { it.readBytes() } ?: ByteArray(0)
                return code to body
            }
            val (code, body) = get("/key123.zip")
            assertEquals(200, code)
            assertArrayEquals(byteArrayOf(1, 2, 3, 4), body)
            assertEquals(404, get("/other.zip").first)
            assertEquals(404, get("/").first)
            now = TvLogShare.OFFER_MS + 1
            assertEquals(410, get("/key123.zip").first)
        } finally {
            server.stop()
        }
    }
}
