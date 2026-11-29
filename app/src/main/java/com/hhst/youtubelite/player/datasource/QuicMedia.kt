package com.hhst.youtubelite.player.datasource

import android.content.Context
import android.net.http.HttpEngine
import android.net.http.HttpException
import android.net.http.UrlRequest
import android.net.http.UrlResponseInfo
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import com.hhst.youtubelite.diagnostics.AppLog
import okhttp3.Call
import okhttp3.Headers
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Video and audio bytes over HTTP/3 (QUIC) through Android's built-in HttpEngine (Matt,
 * 2026-11-29). QUIC copes with weak Wi-Fi and mobile data better than TCP. Only plain GET
 * reads of googlevideo media go this way; everything else, and every read the engine can't
 * start, takes the usual OkHttp connection, so a QUIC problem costs one fallback, not a video.
 */
internal fun interface QuicTransport {
    /**
     * Opens [request]. Throws [QuicUnavailable] when the engine failed before any response
     * arrived, so the caller can send the same read over OkHttp; any other IOException is final.
     */
    @Throws(IOException::class)
    fun execute(request: Request, call: Call, readTimeoutMs: Long, onBodyFailure: () -> Unit): Response
}

internal class QuicUnavailable(reason: String, cause: Throwable? = null) : IOException(reason, cause)

/** Stops using QUIC for a while after [limit] failures in a row, and tries again after [coolDownMs]. */
internal class QuicBreaker(
    private val limit: Int = 3,
    private val coolDownMs: Long = TimeUnit.MINUTES.toMillis(10),
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    private var failures = 0
    private var openUntil = 0L

    @Synchronized fun allows(): Boolean {
        if (openUntil == 0L) return true
        if (clock() < openUntil) return false
        openUntil = 0L
        failures = 0
        return true
    }

    @Synchronized fun failed() {
        if (++failures >= limit) openUntil = clock() + coolDownMs
    }

    @Synchronized fun succeeded() {
        failures = 0
    }
}

internal class QuicMediaInterceptor(
    private val enabled: () -> Boolean,
    private val transport: () -> QuicTransport?,
    private val breaker: QuicBreaker = QuicBreaker(),
    private val eligible: (Request) -> Boolean = ::isQuicMediaRead,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!eligible(request) || !runCatching(enabled).getOrDefault(false) || !breaker.allows()) return chain.proceed(request)
        val quic = transport() ?: return chain.proceed(request)
        val response = try {
            quic.execute(request, chain.call(), chain.readTimeoutMillis().toLong(), breaker::failed)
        } catch (unavailable: QuicUnavailable) {
            breaker.failed()
            AppLog.detail(AppLog.Category.PLAYER, "quic_fallback", mapOf("reason" to unavailable.message))
            return chain.proceed(request)
        }
        breaker.succeeded()
        return response
    }
}

/** Plain GET reads of media bytes. POSTs, other hosts and plain HTTP keep OkHttp. */
internal fun isQuicMediaRead(request: Request): Boolean =
    request.method == "GET" && request.isHttps && request.body == null &&
        request.url.host.endsWith(".googlevideo.com")

/** Response headers as OkHttp should see them once the engine has already decoded the body. */
internal fun quicResponseHeaders(entries: List<Pair<String, String>>): Headers {
    val encoded = entries.any { (name, value) ->
        name.equals("Content-Encoding", ignoreCase = true) && !value.equals("identity", ignoreCase = true)
    }
    return Headers.Builder().apply {
        entries.forEach { (name, value) ->
            val dropped = encoded && (name.equals("Content-Encoding", ignoreCase = true) ||
                name.equals("Content-Length", ignoreCase = true))
            if (!dropped) addUnsafeNonAscii(name, value)
        }
    }.build()
}

internal fun quicProtocol(negotiated: String?): Protocol = when {
    negotiated == null -> Protocol.HTTP_1_1
    negotiated.startsWith("h3") || negotiated.startsWith("quic") -> Protocol.QUIC
    negotiated == "h2" -> Protocol.HTTP_2
    else -> Protocol.HTTP_1_1
}

/** The process's QUIC transport: built on first use, never on Android 13 or older. */
internal object QuicMedia {
    @Volatile private var context: Context? = null
    @Volatile private var enabled: () -> Boolean = { false }
    @Volatile private var transport: QuicTransport? = null
    @Volatile private var built = false

    val interceptor: Interceptor = QuicMediaInterceptor({ enabled() }, { engineTransport() })

    fun install(context: Context, enabled: () -> Boolean) {
        this.context = context.applicationContext
        this.enabled = enabled
    }

    private fun engineTransport(): QuicTransport? {
        if (built) return transport
        synchronized(this) {
            if (built) return transport
            val app = context ?: return null
            transport = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) runCatching {
                HttpEngineTransport.create(app)
            }.onFailure {
                AppLog.event(AppLog.Category.PLAYER, "quic_unavailable", emptyMap(), it)
            }.getOrNull() else null
            built = true
            return transport
        }
    }
}

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private class HttpEngineTransport(private val engine: HttpEngine) : QuicTransport {
    private sealed interface Event {
        class Started(val info: UrlResponseInfo, val redirect: Boolean) : Event
        class Data(val buffer: ByteBuffer) : Event
        object Done : Event
        class Failed(val error: HttpException) : Event
        object Canceled : Event
    }

    override fun execute(request: Request, call: Call, readTimeoutMs: Long, onBodyFailure: () -> Unit): Response {
        val events = LinkedBlockingQueue<Event>()
        val callback = object : UrlRequest.Callback {
            override fun onRedirectReceived(r: UrlRequest, info: UrlResponseInfo, newLocationUrl: String) {
                // The media plan follows redirects itself, so it gets the 3xx as-is.
                events.put(Event.Started(info, redirect = true))
                r.cancel()
            }
            override fun onResponseStarted(r: UrlRequest, info: UrlResponseInfo) { events.put(Event.Started(info, redirect = false)) }
            override fun onReadCompleted(r: UrlRequest, info: UrlResponseInfo, buffer: ByteBuffer) {
                buffer.flip()
                events.put(Event.Data(buffer))
            }
            override fun onSucceeded(r: UrlRequest, info: UrlResponseInfo) { events.put(Event.Done) }
            override fun onFailed(r: UrlRequest, info: UrlResponseInfo?, error: HttpException) { events.put(Event.Failed(error)) }
            override fun onCanceled(r: UrlRequest, info: UrlResponseInfo?) { events.put(Event.Canceled) }
        }
        val builder = engine.newUrlRequestBuilder(request.url.toString(), callbacks, callback)
            .setHttpMethod("GET")
            .setCacheDisabled(true)
            .setPriority(UrlRequest.REQUEST_PRIORITY_HIGHEST)
        request.headers.forEach { (name, value) -> if (!name.equals("Host", ignoreCase = true)) builder.addHeader(name, value) }
        val urlRequest = builder.build()
        if (call.isCanceled()) throw IOException("Canceled")
        urlRequest.start()
        // Headers wait until the caller cancels the call: MediaOpenTimeout and OkHttp's own
        // call timeout bound the open exactly as they do for an OkHttp exchange.
        val started = when (val event = await(events, call, urlRequest, deadline = Long.MAX_VALUE)) {
            is Event.Started -> event
            is Event.Failed -> throw QuicUnavailable("QUIC_OPEN_FAILED", event.error)
            else -> throw IOException("Canceled")
        }
        val info = started.info
        val headers = quicResponseHeaders(info.headers.asList.map { it.key to it.value })
        val body: ResponseBody = if (started.redirect) ByteArray(0).toResponseBody(null) else object : ResponseBody() {
            private val source = EngineSource(urlRequest, events, call, readTimeoutMs, onBodyFailure).buffer()
            override fun contentType() = headers["Content-Type"]?.toMediaTypeOrNull()
            override fun contentLength() = headers["Content-Length"]?.toLongOrNull() ?: -1L
            override fun source(): BufferedSource = source
        }
        return Response.Builder()
            .request(request)
            .protocol(quicProtocol(info.negotiatedProtocol))
            .code(info.httpStatusCode)
            .message(info.httpStatusText.orEmpty())
            .headers(headers)
            .body(body)
            .build()
    }

    private class EngineSource(
        private val request: UrlRequest,
        private val events: LinkedBlockingQueue<Event>,
        private val call: Call,
        private val readTimeoutMs: Long,
        private val onBodyFailure: () -> Unit,
    ) : Source {
        private val buffer: ByteBuffer = ByteBuffer.allocateDirect(READ_BUFFER_BYTES)
        private var pending: ByteBuffer? = null
        private var finished = false

        override fun read(sink: Buffer, byteCount: Long): Long {
            if (finished) return -1L
            while (pending?.hasRemaining() != true) {
                buffer.clear()
                request.read(buffer)
                val deadline = SystemClock.elapsedRealtime() + readTimeoutMs.coerceAtLeast(1L)
                when (val event = await(events, call, request, deadline)) {
                    is Event.Data -> pending = event.buffer
                    Event.Done -> { finished = true; return -1L }
                    is Event.Failed -> { finished = true; onBodyFailure(); throw IOException("QUIC_READ_FAILED", event.error) }
                    null -> { finished = true; request.cancel(); throw SocketTimeoutException("timeout") }
                    else -> { finished = true; throw IOException("Canceled") }
                }
            }
            val data = pending!!
            val count = minOf(byteCount, data.remaining().toLong()).toInt()
            val limit = data.limit()
            data.limit(data.position() + count)
            sink.write(data)
            data.limit(limit)
            return count.toLong()
        }

        override fun timeout(): Timeout = Timeout.NONE

        override fun close() {
            if (!finished) {
                finished = true
                request.cancel()
            }
        }
    }

    companion object {
        private const val READ_BUFFER_BYTES = 64 * 1024
        private const val POLL_MS = 50L
        private val callbacks = Executors.newSingleThreadExecutor { task ->
            Thread(task, "quic-media").apply { isDaemon = true }
        }

        /** The next event, or null at [deadline]. A cancelled call cancels the engine request. */
        private fun await(events: LinkedBlockingQueue<Event>, call: Call, request: UrlRequest, deadline: Long): Event? {
            while (true) {
                if (call.isCanceled()) {
                    request.cancel()
                    throw IOException("Canceled")
                }
                val left = deadline - SystemClock.elapsedRealtime()
                if (left <= 0) return null
                events.poll(minOf(POLL_MS, left), TimeUnit.MILLISECONDS)?.let { return it }
            }
        }

        fun create(context: Context): HttpEngineTransport {
            val storage = File(context.cacheDir, "quic").apply { mkdirs() }
            val engine = HttpEngine.Builder(context)
                .setEnableQuic(true)
                .setEnableHttp2(true)
                // Remembers which servers speak QUIC across launches; no response bodies.
                .setStoragePath(storage.absolutePath)
                .setEnableHttpCache(HttpEngine.Builder.HTTP_CACHE_DISK_NO_HTTP, 1024 * 1024)
                .build()
            return HttpEngineTransport(engine)
        }
    }
}
