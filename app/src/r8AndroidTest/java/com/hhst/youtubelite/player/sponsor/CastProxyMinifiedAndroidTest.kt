package com.hhst.youtubelite.player.sponsor

import com.hhst.youtubelite.cast.LocalStreamProxy
import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class CastProxyMinifiedAndroidTest {
    /** HEAD reads NanoHTTPD's private fields by name; R8 must leave those names alone. */
    @Test fun headReplyKeepsLengthAndHeadersInTheMinifiedApk() {
        val body = "abcdef".toByteArray()
        val get = NanoHTTPD.newFixedLengthResponse(
            NanoHTTPD.Response.Status.OK, "video/mp4", ByteArrayInputStream(body), body.size.toLong())
        get.addHeader("Accept-Ranges", "bytes")
        val head = LocalStreamProxy.asHeadResponse(get)
        assertEquals(body.size.toLong(), LocalStreamProxy.nanoContentLength(head))
        assertEquals("bytes", head.getHeader("Accept-Ranges"))
        assertEquals(0, head.data.available())
    }
}
