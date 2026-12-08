package com.hhst.youtubelite.cast

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalStreamProxyRequestLogTest {

    @Test
    fun countsRequestsByKindAndStatus() {
        val log = LocalStreamProxy.RequestLog()
        log.record(LocalStreamProxy.RequestLog.kind("GET", "/key/manifest.mpd", segment = false, range = false), 200)
        log.record(LocalStreamProxy.RequestLog.kind("OPTIONS", "/key/stream/v", segment = false, range = false), 200)
        log.record(LocalStreamProxy.RequestLog.kind("GET", "/key/stream/v", segment = false, range = true), 206)
        log.record(LocalStreamProxy.RequestLog.kind("GET", "/key/stream/v", segment = true, range = false), 200)
        log.record(LocalStreamProxy.RequestLog.kind("GET", "/key/stream/v", segment = true, range = false), 403)
        log.record(LocalStreamProxy.RequestLog.kind("GET", "/key/stream/a", segment = true, range = false), 200)
        assertEquals(
            "manifest 200 x1, OPTIONS stream-v 200 x1, stream-v-range 206 x1, stream-v-segment 200 x1, " +
                "stream-v-segment 403 x1, stream-a-segment 200 x1",
            log.summary(),
        )
    }

    @Test
    fun saysNoneWhenTheReceiverNeverCalled() {
        val log = LocalStreamProxy.RequestLog()
        assertEquals("none", log.summary())
        log.record("manifest", 200)
        log.clear()
        assertEquals("none", log.summary())
    }
}
