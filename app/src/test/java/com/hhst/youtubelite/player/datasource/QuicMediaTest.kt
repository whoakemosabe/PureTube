package com.hhst.youtubelite.player.datasource

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class QuicMediaTest {
    private val server = MockWebServer()

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun client(interceptor: QuicMediaInterceptor) = OkHttpClient.Builder().addInterceptor(interceptor).build()
    private fun get() = Request.Builder().url(server.url("/videoplayback")).build()

    private fun quicAnswer(request: Request, body: String) = Response.Builder().request(request)
        .protocol(Protocol.QUIC).code(200).message("OK").body(body.toResponseBody(null)).build()

    @Test
    fun aQuicFailureBeforeTheResponseFallsBackToTheUsualConnection() {
        server.enqueue(MockResponse().setBody("tcp"))
        var attempts = 0
        val interceptor = QuicMediaInterceptor({ true }, {
            QuicTransport { _, _, _, _ -> attempts++; throw QuicUnavailable("QUIC_OPEN_FAILED") }
        }, eligible = { true })
        val body = client(interceptor).newCall(get()).execute().use { it.body!!.string() }
        assertEquals("tcp", body)
        assertEquals(1, attempts)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aWorkingQuicReadNeverTouchesTheUsualConnection() {
        val interceptor = QuicMediaInterceptor({ true }, {
            QuicTransport { request, _, _, _ -> quicAnswer(request, "quic") }
        }, eligible = { true })
        val response = client(interceptor).newCall(get()).execute()
        assertEquals("quic", response.use { it.body!!.string() })
        assertEquals(Protocol.QUIC, response.protocol)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun theSettingsSwitchAndOtherReadsKeepTheUsualConnection() {
        server.enqueue(MockResponse().setBody("off"))
        server.enqueue(MockResponse().setBody("other"))
        val never = QuicTransport { _, _, _, _ -> error("QUIC must not run") }
        assertEquals("off", client(QuicMediaInterceptor({ false }, { never }, eligible = { true }))
            .newCall(get()).execute().use { it.body!!.string() })
        assertEquals("other", client(QuicMediaInterceptor({ true }, { never }))
            .newCall(get()).execute().use { it.body!!.string() })
    }

    @Test
    fun repeatedFailuresRestQuicUntilTheCoolDownEnds() {
        var now = 0L
        val breaker = QuicBreaker(limit = 3, coolDownMs = 1_000, clock = { now })
        repeat(3) { breaker.failed() }
        assertFalse(breaker.allows())
        now = 999
        assertFalse(breaker.allows())
        now = 1_000
        assertTrue(breaker.allows())
        // A success in between resets the count.
        breaker.failed(); breaker.failed(); breaker.succeeded(); breaker.failed()
        assertTrue(breaker.allows())
    }

    @Test
    fun onlyPlainGetMediaReadsAreEligible() {
        val media = "https://rr1---sn-abc.googlevideo.com/videoplayback?id=1"
        assertTrue(isQuicMediaRead(Request.Builder().url(media).build()))
        assertFalse(isQuicMediaRead(Request.Builder().url("https://www.youtube.com/youtubei/v1/player").build()))
        assertFalse(isQuicMediaRead(Request.Builder().url(media.replace("https", "http")).build()))
        assertFalse(isQuicMediaRead(Request.Builder().url(media).post(ByteArray(1).toRequestBody()).build()))
    }

    @Test
    fun decodedBodiesLoseTheirEncodingHeaders() {
        val headers = quicResponseHeaders(listOf("Content-Encoding" to "gzip", "Content-Length" to "10", "Content-Type" to "video/mp4"))
        assertEquals(null, headers["Content-Encoding"])
        assertEquals(null, headers["Content-Length"])
        assertEquals("video/mp4", headers["Content-Type"])
        val plain = quicResponseHeaders(listOf("Content-Length" to "10"))
        assertEquals("10", plain["Content-Length"])
        assertEquals(Protocol.QUIC, quicProtocol("h3"))
        assertEquals(Protocol.HTTP_2, quicProtocol("h2"))
        assertEquals(Protocol.HTTP_1_1, quicProtocol(null))
    }

}
