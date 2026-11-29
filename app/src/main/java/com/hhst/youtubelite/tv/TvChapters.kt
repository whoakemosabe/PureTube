package com.hhst.youtubelite.tv

import com.hhst.youtubelite.extractor.Chapter
import com.hhst.youtubelite.player.engine.PlaybackSnapshot

/**
 * Chapters read from a video's description, as YouTube itself makes them: a list of
 * timestamps, one per line, the first at 0:00, at least three, each later than the one
 * before. Used when the player got no chapters for the video, so the bar still splits.
 */
internal fun descriptionChapters(description: String): List<Chapter> {
    val chapters = mutableListOf<Chapter>()
    for (line in description.lineSequence()) {
        val text = line.trim()
        val start = LEADING.find(text)
        val end = if (start == null) TRAILING.find(text) else null
        val match = start ?: end ?: continue
        val seconds = toSeconds(match.groupValues[1]) ?: continue
        val title = (if (start != null) text.substring(match.range.last + 1) else text.substring(0, match.range.first))
            .trim().trim('-', '–', '—', ':', '|', '•', '·').trim()
        if (chapters.isEmpty() && seconds != 0) continue
        if (chapters.isNotEmpty() && seconds <= chapters.last().startSeconds) break
        chapters += Chapter(title, seconds)
    }
    return if (chapters.size >= MIN_CHAPTERS) chapters else emptyList()
}

/** [snapshot] with [fallback] chapters when the player has none of its own. */
internal fun withChapters(snapshot: PlaybackSnapshot, fallback: List<Chapter>): PlaybackSnapshot {
    if (snapshot.chapters.isNotEmpty() || fallback.isEmpty()) return snapshot
    val duration = snapshot.durationMs
    val fits = if (duration > 0) fallback.filter { it.startSeconds * 1000L < duration } else fallback
    return if (fits.size >= MIN_CHAPTERS) snapshot.copy(chapters = fits) else snapshot
}

private fun toSeconds(stamp: String): Int? {
    val parts = stamp.split(':').map { it.toIntOrNull() ?: return null }
    return when (parts.size) {
        2 -> parts[0] * 60 + parts[1]
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        else -> null
    }
}

private const val STAMP = """((?:\d{1,2}:)?\d{1,2}:\d{2})"""
/** "0:00 Intro", "(1:23) Intro", "[01:02:03] - Intro". */
private val LEADING = Regex("""^[(\[]?$STAMP[)\]]?(?=\s|$|[-–—:|])""")
/** "Intro - 1:23". */
private val TRAILING = Regex("""[(\[]?$STAMP[)\]]?$""")
private const val MIN_CHAPTERS = 3
