package com.hhst.youtubelite.downloader.io

import com.hhst.youtubelite.diagnostics.AppLog
import com.hhst.youtubelite.downloader.core.DownloadTask
import com.hhst.youtubelite.downloader.core.DownloadTagger
import java.io.File
import okhttp3.OkHttpClient
import okhttp3.Request

/** Title, channel, link and thumbnail go into each finished file; a failure leaves it untagged. */
class DownloadTaggerImpl(private val http: OkHttpClient?) : DownloadTagger {
    override fun tag(file: File, task: DownloadTask, audioOnly: Boolean) {
        val undo = runCatching {
            Mp4Tags.write(file, Mp4Tags.Tags(
                title = task.title,
                artist = task.author,
                comment = "https://youtu.be/${task.videoId}",
                cover = task.thumbnailUrl?.let(::cover),
            ))
        }.onFailure { AppLog.event(AppLog.Category.DOWNLOADER, "tag_failed", emptyMap(), it) }.getOrNull() ?: return
        // A tagged file must still read back; otherwise put the original moov back.
        val ok = runCatching { MediaFileIo.verify(MediaFileIo.scan(file), audioOnly) == null }.getOrDefault(false)
        if (!ok) runCatching { Mp4Tags.restore(file, undo) }
    }

    private fun cover(url: String): ByteArray? = runCatching {
        val client = http ?: return null
        // YouTube serves the same thumbnail as JPEG under /vi/; WebP is not read by players.
        val jpeg = url.replace("/vi_webp/", "/vi/").replace(".webp", ".jpg")
        client.newCall(Request.Builder().url(jpeg).build()).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body ?: return null
            if (body.contentLength() > MAX_COVER) return null
            body.bytes().takeIf { it.size <= MAX_COVER && Mp4Tags.imageType(it) != null }
        }
    }.getOrNull()

    private companion object { const val MAX_COVER = 2 * 1024 * 1024 }
}
