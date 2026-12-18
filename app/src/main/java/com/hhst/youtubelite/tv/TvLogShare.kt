package com.hhst.youtubelite.tv

import android.content.Context
import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.hhst.youtubelite.diagnostics.AppLog
import com.hhst.youtubelite.net.LanHttpServer
import java.io.File
import java.io.FileInputStream
import java.security.SecureRandom

/**
 * Settings > About > Send diagnostic log (TV). A TV has no handy share sheet, so the TV writes
 * the same log the phone's About exports and offers it once on the home Wi-Fi: the phone's
 * camera reads the code, the browser downloads the file, and it can be sent on from the phone.
 * The address carries a random key, nothing else is served, and the offer ends when the
 * panel closes or after [OFFER_MS].
 */
internal object TvLogShare {
    data class Offer(val url: String, val qr: Bitmap)

    private var server: Server? = null

    /** Writes the log and starts the offer. Call off the main thread. Null without a Wi-Fi address. */
    @Synchronized
    fun start(context: Context): Offer? {
        stop()
        val host = tvLocalAddress() ?: return null
        val archive = AppLog.export(context.applicationContext)
        val key = randomKey()
        val started = Server(host, archive, "/$key.zip").also { it.start(LanHttpServer.SOCKET_READ_TIMEOUT, true) }
        server = started
        val url = urlFor(host, started.listeningPort, key)
        AppLog.event(AppLog.Category.APP, "tv_log_offer.start")
        return Offer(url, qrBitmap(url, QR_PIXELS))
    }

    @Synchronized
    fun stop() {
        server?.let { runCatching { it.stop() } }
        server = null
    }

    internal fun urlFor(host: String, port: Int, key: String) = "http://$host:$port/$key.zip"

    internal fun randomKey(): String {
        val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
        val random = SecureRandom()
        return (1..KEY_LENGTH).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }

    /** Black modules on white, with the quiet zone the camera needs. */
    internal fun qrPixels(text: String, size: Int): IntArray {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 2))
        return IntArray(size * size) { if (matrix[it % size, it / size]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    }

    internal fun qrBitmap(text: String, size: Int): Bitmap =
        Bitmap.createBitmap(qrPixels(text, size), size, size, Bitmap.Config.ARGB_8888)

    internal class Server(host: String, private val archive: File, private val path: String,
        private val clock: () -> Long = System::currentTimeMillis) : LanHttpServer(host, 0) {
        private val openedAt = clock()

        override fun serve(session: IHTTPSession): Response {
            // Expired: refuse; the server itself stops when the panel closes.
            if (clock() - openedAt > OFFER_MS) {
                return newFixedLengthResponse(Response.Status.GONE, MIME_PLAINTEXT, "This link has ended. Open it again from the TV.")
            }
            if (session.method != Method.GET || session.uri != path || !archive.isFile) {
                return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
            }
            AppLog.event(AppLog.Category.APP, "tv_log_offer.downloaded")
            return newFixedLengthResponse(Response.Status.OK, "application/zip", FileInputStream(archive), archive.length()).apply {
                addHeader("Content-Disposition", "attachment; filename=\"puretube-tv-log.zip\"")
                addHeader("Cache-Control", "no-store")
            }
        }
    }

    private const val KEY_LENGTH = 10
    private const val QR_PIXELS = 360
    const val OFFER_MS = 10 * 60 * 1000L
}
