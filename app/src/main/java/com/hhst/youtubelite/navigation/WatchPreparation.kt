package com.hhst.youtubelite.navigation

/**
 * Starts the tapped video's extraction while its watch page opens. The watch page asks the
 * engine for the same video with the same demand moments later and joins this work, so the
 * player request is already in flight while Android starts the activity.
 */
object WatchPreparation {
    /** Calls [prepare] with [videoId] when it names a real video outside fixture scenes. */
    fun start(videoId: String?, fixtures: Boolean, prepare: (String) -> Unit) {
        if (fixtures) return
        val id = videoId?.trim()?.takeIf { it.isNotEmpty() } ?: return
        runCatching { prepare(id) }
    }
}
