package com.hhst.youtubelite.shorts.domain

import com.hhst.youtubelite.extension.PrefStore

/**
 * The daily Shorts limit: how long Shorts have played today, and whether it's time to say so.
 * Only playing time counts. "Keep watching" silences it until the next day.
 */
class ShortsLimit(
    private val store: PrefStore,
    /** Minutes a day; 0 is no limit. */
    private val limitMinutes: () -> Int,
    /** Today as a number that changes at midnight, local time. */
    private val today: () -> Long,
) {
    val watchedTodayMs: Long get() = if (store.getLong(KEY_DAY, -1L) == today()) store.getLong(KEY_WATCHED, 0L) else 0L

    val minutes: Int get() = limitMinutes()

    fun watched(ms: Long) {
        if (ms <= 0) return
        val total = watchedTodayMs + ms
        store.putLong(KEY_DAY, today())
        store.putLong(KEY_WATCHED, total)
    }

    val reached: Boolean get() {
        val limit = limitMinutes()
        return limit > 0 && watchedTodayMs >= limit * 60_000L && store.getLong(KEY_IGNORED_DAY, -1L) != today()
    }

    fun ignoreToday() = store.putLong(KEY_IGNORED_DAY, today())

    private companion object {
        const val KEY_DAY = "shorts_limit_day"
        const val KEY_WATCHED = "shorts_limit_watched_ms"
        const val KEY_IGNORED_DAY = "shorts_limit_ignored_day"
    }
}
