package com.hhst.youtubelite.shorts.data

interface ShortsPreloader {
    fun select(videoId: String)
    fun preload(videoId: String?)

    /** Warms the next Shorts one after the other, nearest first. */
    fun preloadAhead(videoIds: List<String>) = preload(videoIds.firstOrNull())
    fun cancel()
}
