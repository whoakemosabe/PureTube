package com.hhst.youtubelite.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ReadAheadTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Test fun thePageJoinsTheReadStartedAtTheTap() = runBlocking {
        val calls = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val ahead = ReadAhead<String, String>({ 1L }, scope = scope)
        ahead.start("a") { calls.incrementAndGet(); gate.await(); "early" }
        gate.complete(Unit)
        assertEquals("early", ahead.read("a") { calls.incrementAndGet(); "late" })
        assertEquals(1, calls.get())
    }

    @Test fun aStartedReadServesOnlyOnePage() = runBlocking {
        val ahead = ReadAhead<String, String>({ 1L }, scope = scope)
        ahead.start("a") { "early" }
        assertEquals("early", ahead.read("a") { "late" })
        assertEquals("late", ahead.read("a") { "late" })
    }

    @Test fun anotherKeyReadsAfresh() = runBlocking {
        val ahead = ReadAhead<String, String>({ 1L }, scope = scope)
        ahead.start("a") { "early" }
        assertEquals("other", ahead.read("b") { "other" })
    }

    @Test fun aFailedHeadStartIsRetriedByThePage() = runBlocking {
        val ahead = ReadAhead<String, String>({ 1L }, scope = scope)
        ahead.start("a") { error("offline") }
        assertEquals("retry", ahead.read("a") { "retry" })
    }

    @Test fun anAccountSwitchDropsTheHeadStart() = runBlocking {
        var account = 1L
        val ahead = ReadAhead<String, String>({ account }, scope = scope)
        ahead.start("a") { "old account" }
        account = 2L
        assertEquals("new account", ahead.read("a") { "new account" })
    }

    @Test fun oldWorkExpires() = runBlocking {
        var clock = 0L
        val ahead = ReadAhead<String, String>({ 1L }, ttlMs = 1_000, now = { clock }, scope = scope)
        ahead.start("a") { "early" }
        clock = 5_000
        assertEquals("late", ahead.read("a") { "late" })
    }

    @Test fun repeatedTapsDoNotStartTheSameReadTwice() = runBlocking {
        val calls = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val ahead = ReadAhead<String, String>({ 1L }, scope = scope)
        repeat(3) { ahead.start("a") { calls.incrementAndGet(); gate.await(); "early" } }
        gate.complete(Unit)
        assertEquals("early", ahead.read("a") { "late" })
        assertEquals(1, calls.get())
    }

    @Test fun unclaimedWorkIsCapped() {
        val ahead = ReadAhead<String, String>({ 1L }, scope = scope)
        repeat(10) { i -> ahead.start("k$i") { CompletableDeferred<String>().await() } }
        assertTrue(ahead.startedKeys().size <= 4)
    }
}
