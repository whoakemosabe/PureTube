package com.hhst.youtubelite.shorts.data

import com.hhst.youtubelite.extension.PrefStore
import com.hhst.youtubelite.shorts.domain.ShortItem

/**
 * What this device knows about your Shorts: the ones you've seen, the ones you said you're not
 * interested in, and channels you don't want Shorts from. It stays on the device, so it also works
 * signed out and doesn't wait for YouTube to take the hint.
 */
class ShortsMemory(
    private val store: PrefStore,
    private val hideSeen: () -> Boolean = { true },
    private val remembers: () -> Boolean = { true },
) {
    private val seen = decode(store.getString(KEY_SEEN, ""))
    private val hidden = decode(store.getString(KEY_HIDDEN, ""))
    private val blocked = decode(store.getString(KEY_BLOCKED, ""))

    val blockedCount: Int get() = synchronized(this) { blocked.size }
    val seenCount: Int get() = synchronized(this) { seen.size }

    /** A Short reached the screen. Private browsing leaves no trace. */
    fun markSeen(videoId: String) {
        if (remembers()) add(seen, KEY_SEEN, videoId, MAX_SEEN)
    }

    fun hide(videoId: String) = add(hidden, KEY_HIDDEN, videoId, MAX_HIDDEN)

    fun block(channelId: String) = add(blocked, KEY_BLOCKED, channelId, MAX_BLOCKED)

    fun isBlocked(channelId: String): Boolean = synchronized(this) { channelId.isNotBlank() && channelId in blocked }

    fun clearBlocked() = synchronized(this) {
        blocked.clear()
        store.putString(KEY_BLOCKED, "")
    }

    /** Whether a feed may show this Short. An empty [channelId] is one the feed didn't name. */
    fun allows(videoId: String, channelId: String): Boolean = synchronized(this) {
        videoId !in hidden && !isBlocked(channelId) && !(hideSeen() && videoId in seen)
    }

    fun filter(items: List<ShortItem>): List<ShortItem> = items.filter { allows(it.id, it.channelId) }

    private fun add(set: LinkedHashSet<String>, key: String, id: String, cap: Int) {
        if (!ID.matches(id)) return
        synchronized(this) {
            // Newest last; the oldest drop once the cap is reached.
            set.remove(id)
            set.add(id)
            while (set.size > cap) set.remove(set.first())
            store.putString(key, set.joinToString(","))
        }
    }

    companion object {
        const val KEY_SEEN = "shorts_seen"
        const val KEY_HIDDEN = "shorts_hidden"
        const val KEY_BLOCKED = "shorts_blocked_channels"
        const val MAX_SEEN = 3000
        const val MAX_HIDDEN = 1000
        const val MAX_BLOCKED = 500
        private val ID = Regex("[A-Za-z0-9_-]{1,64}")

        private fun decode(raw: String): LinkedHashSet<String> =
            raw.split(',').filterTo(LinkedHashSet()) { ID.matches(it) }
    }
}
