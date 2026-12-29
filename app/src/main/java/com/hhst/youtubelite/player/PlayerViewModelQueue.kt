@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.hhst.youtubelite.player

import com.hhst.youtubelite.player.PlayerViewModel.QueueNav
import com.hhst.youtubelite.player.PlayerViewModel.Companion.PREVIOUS_RESTART_MS
import androidx.lifecycle.viewModelScope
import com.hhst.youtubelite.diagnostics.AppLog
import com.hhst.youtubelite.extension.PreferenceKeys
import com.hhst.youtubelite.extractor.VideoId
import com.hhst.youtubelite.player.engine.LoopMode
import com.hhst.youtubelite.player.engine.PlaybackSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun PlayerViewModel.playlistNeighbor(direction: Int): QueueItem? {
    val index = playlistItems.indexOfFirst { it.videoId == playbackQueueId() }
    return if (index < 0) null else playlistItems.getOrNull(index + direction)
}

/**
 * Forward inside the playlist, honoring Shuffle the way the queue does. Shuffle used to
 * be ignored here, and at the end of a video it stopped playback altogether.
 */
internal fun PlayerViewModel.playlistForward(): QueueItem? =
    if (_uiState.value.loopMode == LoopMode.QUEUE_RANDOM) shufflePick(playlistItems, playbackQueueId())
    else playlistNeighbor(1)

internal fun PlayerViewModel.shufflePick(items: List<QueueItem>, current: String?): QueueItem? {
    val others = items.filter { it.videoId != current }
    if (others.isEmpty()) return null
    val fresh = others.filter { it.videoId !in shufflePlayed }
    return fresh.ifEmpty { others }.random()
}

/** A shuffle pick is starting: count [current] as played and start a new round when all are. */
internal fun PlayerViewModel.recordShufflePick(items: List<QueueItem>, current: String?, target: QueueItem) {
    if (_uiState.value.loopMode != LoopMode.QUEUE_RANDOM) return
    val ids = items.mapTo(HashSet()) { it.videoId }
    shufflePlayed.retainAll(ids)
    current?.let { shufflePlayed += it }
    if (ids.all { it in shufflePlayed || it == target.videoId }) shufflePlayed.clear()
}

/** The queue or playlist that Shuffle is moving through, or null outside one. */
internal fun PlayerViewModel.shuffleContext(id: String?): List<QueueItem>? = when {
    id == null || _uiState.value.loopMode != LoopMode.QUEUE_RANDOM -> null
    queueActive() && currentInQueue() -> queue.state.value.items
    playlistActive && playlistItems.any { it.videoId == id } -> playlistItems
    else -> null
}

/** Previous in Shuffle goes back to the video played before this one, not the one above it. */
internal fun PlayerViewModel.shuffleBack(id: String?): String? {
    val items = shuffleContext(id) ?: return null
    val last = sessionTrail.lastOrNull() ?: return null
    return last.takeIf { trail -> items.any { it.videoId == trail } }
}

internal fun PlayerViewModel.armQueueHandoff(videoId: String, replace: Boolean) {
    val current = playbackQueueId() ?: return
    if (mediaKind != MediaKind.WATCH || current == videoId || currentInQueue()) return
    if (!replace && queueHandoff?.first == current) return
    queueHandoff = current to videoId
}

internal fun PlayerViewModel.handoffTarget(id: String?): QueueItem? {
    val (from, target) = queueHandoff ?: return null
    if (from != id || !queueActive()) return null
    return queue.state.value.items.firstOrNull { it.videoId == target }
}

internal fun PlayerViewModel.queueActive(): Boolean {
    val q = queue.state.value
    return !playlistActive && q.enabled && q.items.isNotEmpty()
}

internal fun PlayerViewModel.playbackQueueId(): String? =
    engine.snapshot.value.videoId ?: _uiState.value.videoId

internal fun PlayerViewModel.currentInQueue(): Boolean {
    val id = playbackQueueId() ?: return false
    return queue.state.value.items.any { it.videoId == id }
}

/**
 * The single navigation decision shared by surface buttons, the media
 * notification, PiP actions and headset keys. Queue and playlist navigate
 * only inside their own context (no stale-queue hijack); Shorts expose
 * no watch navigation.
 */
internal fun PlayerViewModel.nextTarget(id: String?): QueueItem? {
    if (id == null) return null
    return when {
        queueActive() && currentInQueue() -> when (_uiState.value.loopMode) {
            LoopMode.QUEUE_RANDOM -> shufflePick(queue.state.value.items, id)
            else -> queue.nextStrict(id)
        }
        playlistActive && playlistItems.any { it.videoId == id } -> playlistForward()
        else -> handoffTarget(id)
    }
}

internal fun PlayerViewModel.previousTarget(id: String?): QueueItem? {
    if (id == null) return null
    shuffleBack(id)?.let { back -> return shuffleContext(id)?.firstOrNull { it.videoId == back } }
    return when {
        queueActive() && currentInQueue() -> queue.previous(id)
        playlistActive && playlistItems.any { it.videoId == id } -> playlistNeighbor(-1)
        else -> null
    }
}

internal fun PlayerViewModel.relatedAvailable(id: String?): Boolean {
    if (id == null || nextVideo == null) return false
    if (queueActive() && currentInQueue()) return false
    if (handoffTarget(id) != null) return false
    if (playlistActive && playlistItems.any { it.videoId == id }) return false
    val resolved = relatedNext
    return resolved?.first != id || resolved.second != null
}

internal fun PlayerViewModel.autoplayLoop(): Boolean =
    _uiState.value.loopMode == LoopMode.QUEUE_NEXT || _uiState.value.loopMode == LoopMode.QUEUE_RANDOM

internal fun PlayerViewModel.restartAvailable(): Boolean =
    engine.snapshot.value.positionMs > PREVIOUS_RESTART_MS

internal fun PlayerViewModel.queueNavAvailability(): QueueNav {
    val id = playbackQueueId()
    if (mediaKind == MediaKind.SHORTS || id == null) return QueueNav(false, false)
    val next = nextTarget(id) != null || relatedAvailable(id)
    val previous = restartAvailable() || previousTarget(id) != null || sessionTrail.isNotEmpty()
    return QueueNav(next, previous)
}

/** What the related look-up said: a video, nothing to follow, or no answer at all. */
private sealed interface RelatedAnswer {
    data class Found(val videoId: String?) : RelatedAnswer
    data object Failed : RelatedAnswer
}

/** Asks for the video after [id], again after each wait in [retryWaitsMs] while no answer comes. */
private suspend fun askRelated(provider: suspend (String) -> String?, id: String, retryWaitsMs: List<Long>): RelatedAnswer {
    for (wait in listOf(0L) + retryWaitsMs) {
        if (wait > 0) delay(wait)
        try { return RelatedAnswer.Found(provider(id)) }
        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { }
    }
    return RelatedAnswer.Failed
}

/**
 * Manual next resolves the related target even when autoplay is off;
 * a resolved miss keeps the current playback untouched and refreshes
 * the button to its now-known disabled state. A look-up that failed is
 * not a miss: nothing is remembered, so the next ask tries again.
 */
internal fun PlayerViewModel.startRelatedNext(id: String, atEnd: Boolean = false) {
    val provider = nextVideo ?: return
    if (atEnd && (!prefs.isEnabled(PreferenceKeys.ENABLE_AUTOPLAY) || !autoplayLoop())) return logAutoplay("off")
    val resolved = relatedNext
    if (resolved?.first == id) {
        if (atEnd && !engine.snapshot.value.ended) return
        playRelated(id, resolved.second, atEnd)
        return
    }
    val token = playbackRequestSeq
    val request = autoplayRequestId.incrementAndGet()
    // The prefetch belongs to the identity it was requested under; an
    // identity switch discards it so Next never uses another identity's data.
    val owner = queue.currentOwner()
    viewModelScope.launch {
        val answer = askRelated(provider, id, if (atEnd) RELATED_END_RETRY_MS else emptyList())
        // Stopping, pausing, seeking or another video since then moved one of these on.
        if (request != autoplayRequestId.get() || token != playbackRequestSeq) return@launch
        if (queue.currentOwner() != owner) return@launch
        if (atEnd && (!prefs.isEnabled(PreferenceKeys.ENABLE_AUTOPLAY) ||
            !autoplayLoop() || mediaKind != MediaKind.WATCH)) return@launch
        if (answer !is RelatedAnswer.Found) {
            if (atEnd) logAutoplay("lookup_failed")
            return@launch
        }
        if (relatedNext?.first != id) relatedNext = id to answer.videoId
        if (atEnd && !engine.snapshot.value.ended) return@launch
        playRelated(id, answer.videoId, atEnd)
    }
}

private fun PlayerViewModel.playRelated(id: String, next: String?, atEnd: Boolean) {
    if (atEnd) logAutoplay(if (next != null && next != id) "related" else "nothing_follows")
    if (next != null && next != id) startPlayback(VideoId.watchUrl(next), keepMini = true, keepHidden = atEnd)
    else refreshNavAvailability()
}

/** One line per finished video saying what followed it, or why nothing did. */
internal fun PlayerViewModel.logAutoplay(outcome: String) = AppLog.event(AppLog.Category.PLAYER, "autoplay",
    mapOf("outcome" to outcome, "loop" to _uiState.value.loopMode.name, "visible" to _uiState.value.visible))

internal fun PlayerViewModel.refreshNavAvailability() {
    val nav = queueNavAvailability()
    pushNavIfChanged(nav.next, nav.previous)
    _uiState.update { it.copy(hasNext = nav.next, hasPrevious = nav.previous) }
}

/** Resolves the related next once per video so the Next button is honest. */
internal fun PlayerViewModel.maybePrefetchRelated(s: PlaybackSnapshot) {
    val id = s.videoId ?: return
    if (mediaKind != MediaKind.WATCH || !s.prepared) return
    if (queueActive() || playlistActive || nextVideo == null) return
    if (relatedNext?.first == id || relatedAskedFor == id) return
    relatedAskedFor = id
    // A look-up still waiting for the previous video must not hold this one's back.
    relatedJob?.cancel()
    val provider = nextVideo!!
    val token = playbackRequestSeq
    val owner = queue.currentOwner()
    relatedJob = viewModelScope.launch {
        val answer = askRelated(provider, id, RELATED_PREFETCH_RETRY_MS)
        if (token != playbackRequestSeq) return@launch
        if (queue.currentOwner() != owner) return@launch
        // No answer after all: Next and the end of the video ask again themselves.
        if (answer !is RelatedAnswer.Found) return@launch
        if (relatedNext?.first != id) relatedNext = id to answer.videoId
        refreshNavAvailability()
    }
}

private val RELATED_PREFETCH_RETRY_MS = listOf(5_000L, 20_000L)
private val RELATED_END_RETRY_MS = listOf(1_000L, 3_000L)
