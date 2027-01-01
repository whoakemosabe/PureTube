package com.hhst.youtubelite.tv.browse

import com.hhst.youtubelite.watch.domain.SignInRequiredException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TvListState(
    val cards: List<TvCard> = emptyList(),
    val loading: Boolean = false,
    val appending: Boolean = false,
    /** The first page failed; nothing to show but a retry. */
    val failed: Boolean = false,
    /** A later page failed; the rows already shown stay. */
    val appendFailed: Boolean = false,
    val needsAccount: Boolean = false,
    val done: Boolean = false,
)

/**
 * One paged list on a TV screen. Follows the phone's paging rules: loaded rows stay when
 * a later page fails, a cursor is spent only after its page arrived, a repeated cursor
 * ends the list, and a reload drops any answer to an older request.
 */
internal class TvListModel(
    private val scope: CoroutineScope,
    private val load: suspend (cursor: String?) -> TvPage,
) {
    private val _state = MutableStateFlow(TvListState())
    val state: StateFlow<TvListState> = _state.asStateFlow()
    private var next: String? = null
    private val seenCursors = mutableSetOf<String>()
    private var generation = 0L
    private var job: Job? = null

    /** Set when a setting changed what the list shows; the next [loadFirst] reads it again. */
    private var stale = false

    fun loadFirst() {
        if (_state.value.loading) return
        if (stale) { reload(); return }
        if (_state.value.cards.isNotEmpty() && !_state.value.failed) return
        reload()
    }

    /** [loadFirst], asked again after each wait while the read fails; for a list something else depends on. */
    suspend fun loadUntilRead(retryWaitsMs: List<Long> = RETRY_WAITS_MS) {
        loadFirst()
        for (wait in retryWaitsMs) {
            val settled = state.first { !it.loading }
            if (!settled.failed || settled.needsAccount) return
            delay(wait)
            loadFirst()
        }
    }

    /** Drops one tile (Not interested) without reading the list again. */
    fun remove(key: String) = removeAll { it.key == key }

    fun removeAll(gone: (TvCard) -> Boolean) = _state.update { it.copy(cards = it.cards.filterNot(gone)) }

    /** Read again the next time the list comes on screen, instead of now. */
    fun markStale() { stale = true }

    fun reload() {
        stale = false
        job?.cancel()
        val request = ++generation
        next = null
        seenCursors.clear()
        _state.value = TvListState(loading = true)
        job = scope.launch {
            val result = readOn(null, request) ?: return@launch
            result.fold(
                onSuccess = { cards -> _state.value = TvListState(cards = cards, done = next == null || cards.isEmpty()) },
                onFailure = { error ->
                    _state.value = TvListState(failed = true, needsAccount = error is SignInRequiredException)
                },
            )
        }
    }

    /**
     * Reads from [cursor] until a page brings a tile that isn't shown yet. The Shorts and watched
     * filters can empty a whole page while more videos follow, and an empty page gives focus
     * nothing to move to that would ask for the next one. Null when a reload replaced this read.
     */
    private suspend fun readOn(cursor: String?, request: Long): Result<List<TvCard>>? {
        var from = cursor
        repeat(MAX_EMPTY_PAGES) {
            val result = runCatching { load(from) }
            if (request != generation) return null
            result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            val page = result.getOrElse { return Result.failure(it) }
            // A cursor that comes back again would loop forever: the list ends here.
            next = page.next?.takeIf(seenCursors::add)
            val known = _state.value.cards.mapTo(HashSet(), TvCard::key)
            val added = page.cards.filter { it.key !in known }.distinctBy(TvCard::key)
            if (added.isNotEmpty()) return Result.success(added)
            from = next ?: return Result.success(emptyList())
        }
        return Result.success(emptyList())
    }

    /** Called as focus nears the end of the list. */
    fun loadMore() {
        val cursor = next ?: return
        val current = _state.value
        if (current.loading || current.appending || current.done) return
        val request = generation
        _state.update { it.copy(appending = true, appendFailed = false) }
        job = scope.launch {
            val result = readOn(cursor, request) ?: return@launch
            result.fold(
                onSuccess = { cards ->
                    _state.update { it.copy(cards = it.cards + cards, appending = false, done = next == null) }
                },
                onFailure = { _state.update { it.copy(appending = false, appendFailed = true) } },
            )
        }
    }

    private companion object {
        /** Pages in a row that may add nothing before the list stops asking on its own. */
        const val MAX_EMPTY_PAGES = 10

        val RETRY_WAITS_MS = listOf(2_000L, 5_000L, 15_000L)
    }
}
