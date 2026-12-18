package com.hhst.youtubelite.net

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.Socket

class LanHttpServerTest {
    @Volatile private var lastSession: LanHttpServer.IHTTPSession? = null
    @Volatile private var closedStreams = 0

    private val server = object : LanHttpServer("127.0.0.1", 0) {
        override fun serve(session: IHTTPSession): Response {
            lastSession = session
            val body = "hello".toByteArray()
            val stream = object : InputStream() {
                val inner = ByteArrayInputStream(body)
                override fun read() = inner.read()
                override fun read(b: ByteArray, off: Int, len: Int) = inner.read(b, off, len)
                override fun close() { closedStreams++ }
            }
            return if (session.uri == "/chunked") newChunkedResponse(Response.Status.OK, "text/plain", stream)
            else newFixedLengthResponse(Response.Status.OK, "video/mp4", stream, body.size.toLong()).apply { addHeader("X-Test", "1") }
        }
    }

    @After fun stop() = server.stop()

    private fun exchange(request: String): String = Socket("127.0.0.1", server.listeningPort).use { socket ->
        socket.soTimeout = 2_000
        socket.getOutputStream().write(request.toByteArray())
        socket.getInputStream().readBytes().toString(Charsets.ISO_8859_1)
    }

    @Test fun answersWithLengthHeadersAndDecodedQuery() {
        server.start()
        val reply = exchange("GET /a%20b?x=1&y=two%20words&x=3 HTTP/1.1\r\nHost: h\r\nRange: bytes=0-\r\nConnection: close\r\n\r\n")
        assertTrue(reply, reply.startsWith("HTTP/1.1 200 OK\r\n"))
        assertTrue(reply, "Content-Length: 5\r\n" in reply && "X-Test: 1\r\n" in reply && reply.endsWith("\r\n\r\nhello"))
        val session = lastSession!!
        assertEquals("/a b", session.uri)
        assertEquals(listOf("1", "3"), session.parameters["x"])
        assertEquals(listOf("two words"), session.parameters["y"])
        assertEquals("bytes=0-", session.headers["range"])
        assertEquals(1, closedStreams)
    }

    @Test fun headSendsTheLengthButNoBody() {
        server.start()
        val reply = exchange("HEAD /v HTTP/1.1\r\nHost: h\r\nConnection: close\r\n\r\n")
        assertTrue(reply, "Content-Length: 5\r\n" in reply && reply.endsWith("\r\n\r\n"))
        assertEquals(1, closedStreams)
    }

    @Test fun keepsTheConnectionForTheNextRequest() {
        server.start()
        val reply = exchange("GET /one HTTP/1.1\r\nHost: h\r\n\r\nGET /two HTTP/1.1\r\nHost: h\r\nConnection: close\r\n\r\n")
        assertEquals(2, Regex("HTTP/1.1 200 OK").findAll(reply).count())
        assertEquals("/two", lastSession!!.uri)
    }

    @Test fun sendsAnUnknownLengthChunked() {
        server.start()
        val reply = exchange("GET /chunked HTTP/1.1\r\nHost: h\r\nConnection: close\r\n\r\n")
        assertTrue(reply, "Transfer-Encoding: chunked\r\n" in reply && reply.endsWith("5\r\nhello\r\n0\r\n\r\n"))
    }

    @Test fun refusesAGarbledRequest() {
        server.start()
        val reply = exchange("NONSENSE\r\n\r\n")
        assertTrue(reply, reply.startsWith("HTTP/1.1 400"))
    }
}
