package com.hhst.youtubelite.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * A screen's first read, started when its row or tab is tapped instead of when the new page
 * has been created. The page's first [read] for the same key joins that work, so the request
 * is already in flight while Android brings the page up. Each started read serves one page
 * once; later reads (refresh, retry) go to the network as before. Work from another account
 * or older than [ttlMs] is dropped, and a failed head start is retried once by the page itself.
 */
class ReadAhead<K : Any, V>(
    private val identity: () -> Long,
    private val ttlMs: Long = 20_000,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private class Pending<V>(val generation: Long, val started: Long, val result: Deferred<V>)
    private val lock = Any()
    private val pending = LinkedHashMap<K, Pending<V>>()

    private fun usable(work: Pending<V>): Boolean = work.generation == identity() &&
        now() - work.started < ttlMs && !work.result.isCancelled

    private fun prune() {
        val stale = pending.entries.filterNot { usable(it.value) }
        stale.forEach { it.value.result.cancel(); pending.remove(it.key) }
        // A handful of quick taps at most; never let unclaimed work pile up.
        while (pending.size >= 4) pending.remove(pending.keys.first())?.result?.cancel()
    }

    /** Starts [load] for [key] unless the same read is already running. */
    fun start(key: K, load: suspend () -> V) {
        synchronized(lock) {
            prune()
            if (pending[key] != null) return
            pending[key] = Pending(identity(), now(), scope.async(start = CoroutineStart.LAZY) { load() })
                .also { it.result.start() }
        }
    }

    /** Takes the started read for [key], or runs [load] when nothing usable was started. */
    suspend fun read(key: K, load: suspend () -> V): V {
        val work = synchronized(lock) {
            prune()
            pending.remove(key)
        } ?: return load()
        val value = try {
            work.result.await()
        } catch (cancelled: CancellationException) {
            // Our own caller was cancelled: stop. A cancelled head start just reads afresh.
            if (!work.result.isCancelled) throw cancelled
            return load()
        } catch (_: Exception) {
            return load()
        }
        return if (work.generation == identity()) value else load()
    }

    internal fun startedKeys(): Set<K> = synchronized(lock) { pending.keys.toSet() }
}
