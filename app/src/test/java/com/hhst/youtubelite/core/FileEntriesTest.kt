package com.hhst.youtubelite.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.Executor

class FileEntriesTest {
    @get:Rule val temp = TemporaryFolder()

    /** Runs writes only when asked, so a test can see the state before they land. */
    private class HeldWriter : Executor {
        val jobs = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { jobs.addLast(command) }
        fun runAll() { while (jobs.isNotEmpty()) jobs.removeFirst().run() }
    }

    @Test
    fun writesAreReadableAtOnceAndLandOnDiskInOneFile() {
        val writer = HeldWriter()
        val dir = File(temp.root, "cache")
        val entries = FileEntries(dir, writer = writer)
        entries.write("player:speed", "1.5")
        entries.write("player:speed", "2.0")
        assertEquals("2.0", entries.read("player:speed"))
        writer.runAll()
        assertEquals(listOf(FileEntries.encode("player:speed")), dir.list()!!.toList())
        // A fresh instance reads it from disk.
        assertEquals("2.0", FileEntries(dir, writer = writer).read("player:speed"))
        assertEquals(setOf("player:speed"), FileEntries(dir, writer = writer).keys().toSet())
    }

    @Test
    fun removeHidesTheEntryBeforeAndAfterTheFileGoes() {
        val writer = HeldWriter()
        val dir = File(temp.root, "cache")
        val entries = FileEntries(dir, writer = writer)
        entries.write("a", "1"); writer.runAll()
        entries.remove("a")
        assertNull(entries.read("a"))
        assertTrue(entries.keys().isEmpty())
        writer.runAll()
        assertNull(FileEntries(dir, writer = writer).read("a"))
        assertTrue(dir.list()!!.isEmpty())
    }

    @Test
    fun keysWithAnyCharactersRoundTrip() {
        val key = "extractor:segment:v2:a/b?c=ä é."
        assertEquals(key, FileEntries.decode(FileEntries.encode(key)))
        assertFalse(FileEntries.encode(key).contains('.'))
        assertFalse(FileEntries.encode(key).contains('/'))
    }

    @Test
    fun oldPreferencesAnswerUntilMigratedThenMoveIntoFiles() {
        val writer = HeldWriter()
        val dir = File(temp.root, "cache")
        val legacy = mutableMapOf<String, String>("player:speed" to "1.25", "player:loop" to "2", "gone" to "x")
        var dropped = false
        val store = fakeStore(legacy)
        val entries = FileEntries(dir, legacy = { store }, dropLegacy = { dropped = true }, writer = writer)
        assertEquals("1.25", entries.read("player:speed"))
        // A newer write and a removal both win over the old file.
        entries.write("player:loop", "3")
        entries.remove("gone")
        assertNull(entries.read("gone"))
        entries.migrateLegacy()
        writer.runAll()
        assertTrue(dropped)
        val fresh = FileEntries(dir, legacy = { error("old file read after migration") }, writer = writer)
        assertEquals("1.25", fresh.read("player:speed"))
        assertEquals("3", fresh.read("player:loop"))
        assertNull(fresh.read("gone"))
        assertEquals(setOf("player:speed", "player:loop"), fresh.keys().toSet())
    }

    @Test
    fun jsonCacheSweepWorksOnFiles() {
        val writer = Executor { it.run() }
        val dir = File(temp.root, "cache")
        val entries = FileEntries(dir, writer = writer)
        entries.write("extractor:stream:live", """{"until":60000,"str":"kept"}""")
        entries.write("extractor:stream:old", """{"until":1000,"str":"gone"}""")
        entries.write("broken", "not json")
        val cache = PreferenceJsonCache(entries)
        assertEquals(2, cache.sweepExpired(now = 5_000))
        assertEquals(setOf("extractor:stream:live"), FileEntries(dir, writer = writer).keys().toSet())
        assertEquals(1, cache.removeWhere(listOf("extractor:stream:")))
        assertTrue(FileEntries(dir, writer = writer).keys().isEmpty())
    }

    private fun fakeStore(values: MutableMap<String, String>): PreferenceStore {
        lateinit var editor: android.content.SharedPreferences.Editor
        editor = java.lang.reflect.Proxy.newProxyInstance(android.content.SharedPreferences.Editor::class.java.classLoader,
            arrayOf(android.content.SharedPreferences.Editor::class.java)) { _, method, args ->
            when (method.name) {
                "putString" -> { values[args[0] as String] = args[1] as String; editor }
                "remove" -> { values.remove(args[0] as String); editor }
                "commit" -> true
                "apply" -> Unit
                else -> editor
            }
        } as android.content.SharedPreferences.Editor
        val prefs = java.lang.reflect.Proxy.newProxyInstance(android.content.SharedPreferences::class.java.classLoader,
            arrayOf(android.content.SharedPreferences::class.java)) { _, method, args ->
            when (method.name) {
                "getAll" -> values.toMap()
                "getString" -> values[args[0] as String] ?: args[1]
                "contains" -> values.containsKey(args[0] as String)
                "edit" -> editor
                else -> null
            }
        } as android.content.SharedPreferences
        return PreferenceStore.of(object : android.content.ContextWrapper(null) {
            override fun getSharedPreferences(name: String?, mode: Int) = prefs
        }, "media-cache-test")
    }
}
