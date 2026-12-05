package com.hhst.youtubelite.downloader.io

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.RandomAccessFile

/**
 * Writes iTunes-style tags (title, artist, comment, cover art) into a finished MP4/M4A,
 * the tags music players, galleries and file managers show. Media3's muxer can't write them.
 *
 * Sample offsets point into `mdat`, which never moves: when `moov` is the last box it is
 * rewritten in place; otherwise the old one becomes a `free` box and the tagged `moov` goes
 * at the end of the file. [restore] undoes either.
 */
object Mp4Tags {
    data class Tags(val title: String?, val artist: String?, val comment: String?, val cover: ByteArray?)

    /** What [write] changed, so a file that fails its check can be put back. */
    class Undo internal constructor(val length: Long, val moovAt: Long, val moov: ByteArray)

    fun write(file: File, tags: Tags): Undo? {
        val ilst = ilst(tags) ?: return null
        RandomAccessFile(file, "rw").use { raf ->
            val length = raf.length()
            var at = 0L
            var moovAt = -1L
            var moovSize = 0L
            var moovHeader = 8
            while (at + 8 <= length) {
                raf.seek(at)
                var size = raf.readInt().toLong() and 0xFFFFFFFFL
                val type = raf.readInt()
                var header = 8
                if (size == 1L) { size = raf.readLong(); header = 16 }
                if (size == 0L) size = length - at
                if (size < header || at + size > length) return null
                if (type == fourcc("moov")) { moovAt = at; moovSize = size; moovHeader = header }
                at += size
            }
            if (moovAt < 0 || moovSize > 64L * 1024 * 1024) return null
            val moov = ByteArray(moovSize.toInt())
            raf.seek(moovAt); raf.readFully(moov)
            if (hasChild(moov, moovHeader, "udta")) return null
            val udta = box("udta", box("meta", ByteArray(4) + hdlr() + ilst))
            val children = moov.copyOfRange(moovHeader, moov.size)
            val tagged = box("moov", children + udta)
            val last = moovAt + moovSize == length
            if (last) {
                raf.setLength(moovAt)
                raf.seek(moovAt)
            } else {
                // Keep the size, change the type: players skip a free box.
                raf.seek(moovAt + 4); raf.writeInt(fourcc("free"))
                raf.seek(length)
            }
            raf.write(tagged)
            return Undo(length, moovAt, moov)
        }
    }

    fun restore(file: File, undo: Undo) = RandomAccessFile(file, "rw").use { raf ->
        raf.setLength(undo.length)
        raf.seek(undo.moovAt)
        raf.write(undo.moov)
    }

    private fun ilst(tags: Tags): ByteArray? {
        val items = ByteArrayOutputStream()
        fun text(key: String, value: String?) {
            val v = value?.trim()?.takeIf { it.isNotEmpty() } ?: return
            items.write(box(key, data(1, v.take(1024).toByteArray(Charsets.UTF_8))))
        }
        text("©nam", tags.title)
        text("©ART", tags.artist)
        text("aART", tags.artist)
        text("©cmt", tags.comment)
        tags.cover?.let { image ->
            val type = imageType(image) ?: return@let
            items.write(box("covr", data(type, image)))
        }
        return if (items.size() == 0) null else box("ilst", items.toByteArray())
    }

    /** 13 = JPEG, 14 = PNG, the only cover formats players read. */
    fun imageType(image: ByteArray): Int? = when {
        image.size > 3 && image[0] == 0xFF.toByte() && image[1] == 0xD8.toByte() -> 13
        image.size > 8 && image[0] == 0x89.toByte() && image[1] == 'P'.code.toByte() && image[2] == 'N'.code.toByte() -> 14
        else -> null
    }

    private fun data(type: Int, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply { writeInt(type); writeInt(0); write(payload) }
        return box("data", out.toByteArray())
    }

    private fun hdlr(): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply {
            writeInt(0); writeInt(0); writeInt(fourcc("mdir")); writeInt(fourcc("appl")); writeInt(0); writeInt(0); writeByte(0)
        }
        return box("hdlr", out.toByteArray())
    }

    private fun box(type: String, body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(body.size + 8)
        DataOutputStream(out).apply { writeInt(body.size + 8); writeInt(fourcc(type)); write(body) }
        return out.toByteArray()
    }

    private fun hasChild(moov: ByteArray, from: Int, type: String): Boolean {
        var at = from
        val wanted = fourcc(type)
        while (at + 8 <= moov.size) {
            val size = int(moov, at).toLong() and 0xFFFFFFFFL
            if (int(moov, at + 4) == wanted) return true
            if (size < 8) return false
            at += size.toInt()
        }
        return false
    }

    private fun int(b: ByteArray, at: Int): Int =
        (b[at].toInt() and 0xFF shl 24) or (b[at + 1].toInt() and 0xFF shl 16) or (b[at + 2].toInt() and 0xFF shl 8) or (b[at + 3].toInt() and 0xFF)

    /** Box names are Latin-1: '©' is the single byte 0xA9. */
    private fun fourcc(type: String): Int = type.toByteArray(Charsets.ISO_8859_1).let { int(it, 0) }
}
