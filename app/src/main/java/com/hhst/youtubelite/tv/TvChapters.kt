package com.hhst.youtubelite.tv

import com.hhst.youtubelite.extractor.Chapter
import com.hhst.youtubelite.player.engine.PlaybackSnapshot

/** [snapshot] with [fallback] chapters when the player has none of its own. */
internal fun withChapters(snapshot: PlaybackSnapshot, fallback: List<Chapter>): PlaybackSnapshot {
    if (snapshot.chapters.isNotEmpty() || fallback.isEmpty()) return snapshot
    val duration = snapshot.durationMs
    val fits = if (duration > 0) fallback.filter { it.startSeconds * 1000L < duration } else fallback
    return if (fits.size >= MIN_CHAPTERS) snapshot.copy(chapters = fits) else snapshot
}

private const val MIN_CHAPTERS = 3
