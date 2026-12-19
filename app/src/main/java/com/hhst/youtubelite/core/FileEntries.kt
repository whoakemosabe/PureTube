package com.hhst.youtubelite.core

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** Raw string entries behind [PreferenceJsonCache]. */
interface RawEntries {
    fun read(key: String): String?
    fun write(key: String, raw: String)
    fun remove(key: String)
    fun keys(): Collection<String>
}

/** [PreferenceStore] as [RawEntries], for small stores that stay in SharedPreferences. */
internal class PreferenceEntries(private val kv: PreferenceStore) : RawEntries {
    override fun read(key: String): String? = kv.readString(key)
    override fun write(key: String, raw: String) = kv.putString(key, raw)
    override fun remove(key: String) = kv.remove(key)
    override fun keys(): Collection<String> = kv.keys().asList()
}

/**
 * One small file per entry. The player's cache used to be one SharedPreferences file holding
 * every stream, page and resume point of the last days: each write (a resume point every
 * second of playback) rewrote all of it, its first read parsed all of it on the main thread,
 * and Android made the screen wait for unfinished writes whenever an activity stopped.
 *
 * Reads see a write at once; files are written in order on one background thread, and a
 * burst of writes to one key costs one file write. Until [migrateLegacy] has run, a key not
 * on disk yet is read from the old SharedPreferences file.
 */
class FileEntries(
    private val directory: File,
    private val legacy: (() -> PreferenceStore?)? = null,
    private val dropLegacy: () -> Unit = {},
    private val writer: Executor = DEFAULT_WRITER,
) : RawEntries {
    private val pending = ConcurrentHashMap<String, Any>()
    private val memory = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) = size > MEMORY_ENTRIES
    }
    @Volatile private var migrated: Boolean? = null

    override fun read(key: String): String? {
        pending[key]?.let { return if (it === DELETED) null else it as String }
        synchronized(memory) { memory[key] }?.let { return it }
        val file = fileFor(key) ?: return null
        val raw = runCatching { if (file.isFile) file.readText() else null }.getOrNull()
            ?: if (!isMigrated()) legacyStore()?.readString(key) else null
        if (raw != null && raw.length <= MEMORY_VALUE_CHARS) synchronized(memory) { memory[key] = raw }
        return raw
    }

    override fun write(key: String, raw: String) = enqueue(key, raw)

    override fun remove(key: String) {
        enqueue(key, DELETED)
        // Until migration, the old file would answer for a key whose new file is gone.
        if (!isMigrated()) runCatching { legacyStore()?.remove(key) }
    }

    override fun keys(): Collection<String> {
        val onDisk = directory.list().orEmpty().filterNot { it.endsWith(TMP) || it == MARKER }.mapNotNull(::decode)
        val legacyKeys = if (!isMigrated()) runCatching { legacyStore()?.keys()?.asList() }.getOrNull().orEmpty() else emptyList()
        return LinkedHashSet<String>(onDisk.size + pending.size).apply {
            addAll(onDisk); addAll(legacyKeys)
            pending.forEach { (key, value) -> if (value === DELETED) remove(key) else add(key) }
        }
    }

    /** Copies the old SharedPreferences entries into files once, in write order, then deletes it. */
    fun migrateLegacy() {
        if (isMigrated()) return
        writer.execute {
            if (isMigrated()) return@execute
            runCatching {
                val old = legacyStore()
                if (old != null) {
                    directory.mkdirs()
                    old.keys().forEach { key ->
                        val file = fileFor(key) ?: return@forEach
                        if (file.exists() || pending.containsKey(key)) return@forEach
                        old.readString(key)?.let { persist(file, it) }
                    }
                }
                File(directory, MARKER).createNewFile()
                migrated = true
                dropLegacy()
            }
        }
    }

    private fun isMigrated(): Boolean {
        if (legacy == null) return true
        migrated?.let { return it }
        return File(directory, MARKER).exists().also { migrated = it }
    }

    private fun legacyStore(): PreferenceStore? = legacy?.invoke()

    private fun enqueue(key: String, value: Any) {
        val file = fileFor(key)
        synchronized(memory) {
            memory.remove(key)
            // Small values stay in memory, so the next read skips the disk. A key too long for
            // a file name is kept for this run only.
            if (value !== DELETED && ((value as String).length <= MEMORY_VALUE_CHARS || file == null)) memory[key] = value
        }
        if (file == null) return
        pending[key] = value
        writer.execute {
            val latest = pending[key] ?: return@execute
            runCatching {
                if (latest === DELETED) file.delete()
                else { directory.mkdirs(); persist(file, latest as String) }
            }
            pending.remove(key, latest)
        }
    }

    private fun persist(file: File, raw: String) {
        val temp = File(file.parentFile, file.name + TMP)
        temp.writeText(raw)
        if (!temp.renameTo(file)) {
            file.delete()
            if (!temp.renameTo(file)) temp.delete()
        }
    }

    private fun fileFor(key: String): File? {
        val name = encode(key)
        return if (name.length > MAX_NAME) null else File(directory, name)
    }

    companion object {
        private val DELETED = Any()
        private const val TMP = ".tmp"
        private const val MARKER = ".migrated"
        private const val MAX_NAME = 200
        private const val MEMORY_ENTRIES = 256
        private const val MEMORY_VALUE_CHARS = 16 * 1024
        private val DEFAULT_WRITER: Executor by lazy {
            Executors.newSingleThreadExecutor { job -> Thread(job, "media-cache-writer").apply { isDaemon = true } }
        }

        internal fun encode(key: String): String = buildString(key.length + 8) {
            key.toByteArray(Charsets.UTF_8).forEach { byte ->
                val c = byte.toInt() and 0xff
                if (c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code || c == '-'.code || c == '_'.code) append(c.toChar())
                else append('%').append(HEX[c shr 4]).append(HEX[c and 15])
            }
        }

        internal fun decode(name: String): String? = runCatching {
            val out = java.io.ByteArrayOutputStream(name.length)
            var i = 0
            while (i < name.length) {
                val c = name[i]
                if (c == '%') { out.write(name.substring(i + 1, i + 3).toInt(16)); i += 3 }
                else { out.write(c.code); i++ }
            }
            out.toString(Charsets.UTF_8.name())
        }.getOrNull()

        private const val HEX = "0123456789ABCDEF"
    }
}
