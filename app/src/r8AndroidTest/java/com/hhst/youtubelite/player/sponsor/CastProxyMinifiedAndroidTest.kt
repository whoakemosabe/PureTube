package com.hhst.youtubelite.player.sponsor

import com.hhst.youtubelite.cast.LocalStreamProxy
import com.hhst.youtubelite.net.LanHttpServer
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class CastProxyMinifiedAndroidTest {
    /** The HEAD reply keeps GET's length in a minified build too. */
    @Test fun headReplyKeepsLengthAndHeadersInTheMinifiedApk() {
        val body = "abcdef".toByteArray()
        val get = LanHttpServer.newFixedLengthResponse(
            LanHttpServer.Response.Status.OK, "video/mp4", ByteArrayInputStream(body), body.size.toLong())
        get.addHeader("Accept-Ranges", "bytes")
        val head = LocalStreamProxy.asHeadResponse(get)
        assertEquals(body.size.toLong(), head.contentLength)
        assertEquals("bytes", head.getHeader("Accept-Ranges"))
        assertEquals(0, head.data.available())
    }
}
