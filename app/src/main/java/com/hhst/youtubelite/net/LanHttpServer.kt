package com.hhst.youtubelite.net

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.util.Collections
import java.util.Locale

/**
 * Puretube's own small HTTP/1.1 server for the phone's local network: the cast proxy the TV
 * reads video through, and the TV's diagnostic-log download. Replaces NanoHTTPD 2.3.1 (2016,
 * unmaintained); the names follow NanoHTTPD's so the two servers read as before.
 *
 * Only what those two need: GET, HEAD and OPTIONS without request bodies, fixed-length or
 * chunked replies, keep-alive. A HEAD reply never carries a body. A reply's stream is always
 * closed once written, also when the peer goes away mid-transfer.
 */
abstract class LanHttpServer(private val hostname: String?, private val port: Int) {

    enum class Method {
        GET, PUT, POST, DELETE, HEAD, OPTIONS, TRACE, CONNECT, PATCH;

        companion object {
            fun lookup(name: String): Method? = entries.firstOrNull { it.name == name.uppercase(Locale.ROOT) }
        }
    }

    interface IHTTPSession {
        val method: Method
        /** The decoded path, without the query string. */
        val uri: String
        /** Header names in lower case. */
        val headers: Map<String, String>
        val parameters: Map<String, List<String>>
        val queryParameterString: String?
    }

    /** Runs each accepted connection; [closed] is called when its handler ends. */
    interface AsyncRunner {
        fun exec(clientHandler: ClientHandler)
        fun closed(clientHandler: ClientHandler)
        fun closeAll()
    }

    class Response(
        val status: IStatus,
        val mimeType: String?,
        data: InputStream?,
        /** Body length in bytes; -1 sends the body chunked. */
        val contentLength: Long,
    ) : Closeable {
        interface IStatus {
            val requestStatus: Int
            val description: String
        }

        enum class Status(override val requestStatus: Int, private val text: String) : IStatus {
            OK(200, "OK"),
            NO_CONTENT(204, "No Content"),
            PARTIAL_CONTENT(206, "Partial Content"),
            BAD_REQUEST(400, "Bad Request"),
            FORBIDDEN(403, "Forbidden"),
            NOT_FOUND(404, "Not Found"),
            METHOD_NOT_ALLOWED(405, "Method Not Allowed"),
            GONE(410, "Gone"),
            RANGE_NOT_SATISFIABLE(416, "Requested Range Not Satisfiable"),
            INTERNAL_ERROR(500, "Internal Server Error"),
            SERVICE_UNAVAILABLE(503, "Service Unavailable");

            override val description: String get() = "$requestStatus $text"
        }

        val data: InputStream = data ?: ByteArrayInputStream(ByteArray(0))
        private val headerMap = LinkedHashMap<String, String>()
        /** Headers added with [addHeader], in order. */
        val headers: Map<String, String> get() = headerMap

        fun addHeader(name: String, value: String) { headerMap[name] = value }
        fun getHeader(name: String): String? = headerMap.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

        override fun close() { runCatching { data.close() } }
    }

    @Volatile private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var asyncRunner: AsyncRunner = DefaultAsyncRunner()
    private var readTimeoutMs = SOCKET_READ_TIMEOUT

    /** The bound port; -1 until [start]. */
    val listeningPort: Int get() = serverSocket?.localPort ?: -1

    val isAlive: Boolean get() = serverSocket?.isClosed == false && acceptThread?.isAlive == true

    fun setAsyncRunner(runner: AsyncRunner) { asyncRunner = runner }

    abstract fun serve(session: IHTTPSession): Response

    @Synchronized
    @Throws(IOException::class)
    fun start(timeout: Int = SOCKET_READ_TIMEOUT, daemon: Boolean = true) {
        readTimeoutMs = timeout
        val socket = ServerSocket().apply {
            reuseAddress = true
            bind(if (hostname != null) InetSocketAddress(hostname, port) else InetSocketAddress(port))
        }
        serverSocket = socket
        acceptThread = Thread({ acceptLoop(socket) }, "lan-http-${socket.localPort}").apply {
            isDaemon = daemon
            start()
        }
    }

    @Synchronized
    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        asyncRunner.closeAll()
        acceptThread?.let { runCatching { it.join(JOIN_MS) } }
        acceptThread = null
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (!socket.isClosed) {
            val client = try { socket.accept() } catch (_: IOException) { break }
            try {
                client.soTimeout = readTimeoutMs
                client.tcpNoDelay = true
                asyncRunner.exec(ClientHandler(client))
            } catch (_: Exception) {
                runCatching { client.close() }
            }
        }
    }

    inner class ClientHandler internal constructor(private val socket: Socket) : Runnable {
        fun close() { runCatching { socket.close() } }

        override fun run() {
            try {
                val input = BufferedInputStream(socket.getInputStream())
                val output = BufferedOutputStream(socket.getOutputStream(), BUFFER)
                var served = 0
                while (!socket.isClosed && served < MAX_REQUESTS_PER_CONNECTION) {
                    val request = readRequest(input) ?: break
                    served++
                    val keepAlive = request.keepAlive && served < MAX_REQUESTS_PER_CONNECTION
                    val response = request.session?.let { session ->
                        try { serve(session) } catch (e: Exception) {
                            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Internal error")
                        }
                    } ?: newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Bad request")
                    val wrote = response.use { send(it, output, request.session?.method == Method.HEAD, keepAlive && request.session != null) }
                    if (!wrote || !keepAlive || request.session == null) break
                }
            } catch (_: IOException) {
                // The peer went away or timed out; nothing to answer.
            } finally {
                close()
                asyncRunner.closed(this)
            }
        }
    }

    private class Request(val session: IHTTPSession?, val keepAlive: Boolean)

    private class Session(
        override val method: Method,
        override val uri: String,
        override val headers: Map<String, String>,
        override val parameters: Map<String, List<String>>,
        override val queryParameterString: String?,
    ) : IHTTPSession

    /** Null at the end of the connection; a [Request] with no session for a request that can't be read. */
    private fun readRequest(input: InputStream): Request? {
        val line = readLine(input) ?: return null
        if (line.isEmpty()) return readRequest(input)
        val parts = line.split(' ')
        val headers = LinkedHashMap<String, String>()
        var headerBytes = 0
        while (true) {
            val header = readLine(input) ?: return null
            if (header.isEmpty()) break
            headerBytes += header.length
            if (headerBytes > MAX_HEADER_BYTES) return Request(null, keepAlive = false)
            val colon = header.indexOf(':')
            if (colon <= 0) continue
            headers[header.substring(0, colon).trim().lowercase(Locale.ROOT)] = header.substring(colon + 1).trim()
        }
        if (parts.size < 2) return Request(null, keepAlive = false)
        val method = Method.lookup(parts[0]) ?: return Request(null, keepAlive = false)
        // No request bodies here: skip a small one, refuse a large or chunked one.
        val bodyLength = headers["content-length"]?.toLongOrNull() ?: 0L
        if (bodyLength > MAX_SKIPPED_BODY || headers["transfer-encoding"] != null) return Request(null, keepAlive = false)
        var left = bodyLength
        while (left > 0) {
            val skipped = input.skip(left)
            if (skipped <= 0) { if (input.read() < 0) return null else left-- } else left -= skipped
        }
        val target = parts[1]
        val question = target.indexOf('?')
        val rawPath = if (question >= 0) target.substring(0, question) else target
        val query = if (question >= 0) target.substring(question + 1) else null
        val version = parts.getOrNull(2).orEmpty()
        val connection = headers["connection"]?.lowercase(Locale.ROOT)
        val keepAlive = if (version == "HTTP/1.0") connection == "keep-alive" else connection != "close"
        val path = runCatching { URLDecoder.decode(rawPath.replace("+", "%2B"), "UTF-8") }.getOrDefault(rawPath)
        return Request(Session(method, path, Collections.unmodifiableMap(headers), parseQuery(query), query), keepAlive)
    }

    private fun readLine(input: InputStream): String? {
        val out = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (out.isEmpty()) null else out.toString()
            if (b == '\n'.code) break
            if (b != '\r'.code) out.append(b.toChar())
            if (out.length > MAX_LINE) throw IOException("Line too long")
        }
        return out.toString()
    }

    /** Writes [response]; false when the peer went away before it was all sent. */
    private fun send(response: Response, out: OutputStream, head: Boolean, keepAlive: Boolean): Boolean {
        val chunked = response.contentLength < 0 && !head
        val text = StringBuilder()
        text.append("HTTP/1.1 ").append(response.status.description).append("\r\n")
        response.mimeType?.let { text.append("Content-Type: ").append(it).append("\r\n") }
        val extra = response.headers
        if (extra.keys.none { it.equals("content-length", ignoreCase = true) }) {
            if (chunked) text.append("Transfer-Encoding: chunked\r\n")
            else text.append("Content-Length: ").append(response.contentLength.coerceAtLeast(0)).append("\r\n")
        }
        extra.forEach { (name, value) -> text.append(name).append(": ").append(value).append("\r\n") }
        text.append("Connection: ").append(if (keepAlive) "keep-alive" else "close").append("\r\n\r\n")
        return try {
            out.write(text.toString().toByteArray(Charsets.ISO_8859_1))
            if (!head) {
                if (chunked) writeChunked(response.data, out) else writeFixed(response.data, out, response.contentLength)
            }
            out.flush()
            true
        } catch (_: SocketException) {
            false
        } catch (_: IOException) {
            false
        }
    }

    private fun writeFixed(data: InputStream, out: OutputStream, length: Long) {
        val buffer = ByteArray(BUFFER)
        var left = length
        while (left > 0) {
            val n = data.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
            if (n < 0) throw IOException("Body ended $left bytes early")
            out.write(buffer, 0, n)
            left -= n
        }
    }

    private fun writeChunked(data: InputStream, out: OutputStream) {
        val buffer = ByteArray(BUFFER)
        while (true) {
            val n = data.read(buffer)
            if (n < 0) break
            if (n == 0) continue
            out.write("${Integer.toHexString(n)}\r\n".toByteArray(Charsets.ISO_8859_1))
            out.write(buffer, 0, n)
            out.write(CRLF)
        }
        out.write("0\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
    }

    /** One plain daemon thread per connection: for servers with a handful of visitors. */
    private class DefaultAsyncRunner : AsyncRunner {
        private val running = Collections.synchronizedSet(mutableSetOf<ClientHandler>())
        override fun exec(clientHandler: ClientHandler) {
            running += clientHandler
            Thread(clientHandler, "lan-http-client").apply { isDaemon = true }.start()
        }
        override fun closed(clientHandler: ClientHandler) { running -= clientHandler }
        override fun closeAll() { synchronized(running) { running.toList() }.forEach { it.close() } }
    }

    companion object {
        const val SOCKET_READ_TIMEOUT = 5_000
        const val MIME_PLAINTEXT = "text/plain"
        const val MIME_HTML = "text/html"
        private const val BUFFER = 16 * 1024
        private const val MAX_LINE = 8 * 1024
        private const val MAX_HEADER_BYTES = 32 * 1024
        private const val MAX_SKIPPED_BODY = 64 * 1024L
        private const val MAX_REQUESTS_PER_CONNECTION = 1_000
        private const val JOIN_MS = 1_000L
        private val CRLF = "\r\n".toByteArray(Charsets.ISO_8859_1)

        fun newFixedLengthResponse(status: Response.IStatus, mimeType: String?, data: InputStream?, totalBytes: Long): Response =
            Response(status, mimeType, data, totalBytes)

        fun newFixedLengthResponse(status: Response.IStatus, mimeType: String?, text: String?): Response {
            val bytes = (text ?: "").toByteArray(Charsets.UTF_8)
            val mime = mimeType?.let { if ("charset=" in it.lowercase(Locale.ROOT)) it else "$it; charset=UTF-8" }
            return Response(status, mime, ByteArrayInputStream(bytes), bytes.size.toLong())
        }

        fun newFixedLengthResponse(text: String): Response = newFixedLengthResponse(Response.Status.OK, MIME_HTML, text)

        fun newChunkedResponse(status: Response.IStatus, mimeType: String?, data: InputStream?): Response =
            Response(status, mimeType, data, -1)

        internal fun parseQuery(query: String?): Map<String, List<String>> {
            if (query.isNullOrEmpty()) return emptyMap()
            val out = LinkedHashMap<String, MutableList<String>>()
            query.split('&').forEach { pair ->
                if (pair.isEmpty()) return@forEach
                val eq = pair.indexOf('=')
                val key = decode(if (eq >= 0) pair.substring(0, eq) else pair)
                val value = if (eq >= 0) decode(pair.substring(eq + 1)) else ""
                out.getOrPut(key) { mutableListOf() } += value
            }
            return out
        }

        private fun decode(text: String): String = runCatching { URLDecoder.decode(text, "UTF-8") }.getOrDefault(text)
    }
}
