package com.hhst.youtubelite.shorts.data

import com.hhst.youtubelite.shorts.domain.ShortsPage

/**
 * A Shorts feed without what [memory] leaves out. A page that loses every Short is followed to the
 * next one, because an empty page would end the feed while more Shorts follow.
 */
class FilteredShortsRepository(
    private val source: ShortsRepository,
    private val memory: ShortsMemory,
    /** Shorts that were opened on purpose: shown even when they were seen before. */
    private val chosen: Set<String> = emptySet(),
    /** Pages in a row that may lose every Short before the feed counts as seen to the end. */
    private val maxEmptyPages: Int = 8,
) : ShortsRepository by source {
    override suspend fun shorts(): ShortsPage = readOn(source.shorts())

    override suspend fun shortsNext(cursor: String): ShortsPage = readOn(source.shortsNext(cursor))

    private suspend fun readOn(first: ShortsPage): ShortsPage {
        var page = first
        val used = mutableSetOf<String>()
        while (true) {
            val kept = page.items.filter { it.id in chosen || memory.allows(it.id, it.channelId) }
            val next = page.nextKey
            if (kept.isNotEmpty() || next == null || page.items.isEmpty()) return page.copy(items = kept)
            // A cursor that comes back again, or too many seen pages in a row: stop here. The cursor
            // is dropped too, since the caller reads an empty page as the end.
            if (!used.add(next) || used.size > maxEmptyPages) return ShortsPage(emptyList())
            page = source.shortsNext(next)
        }
    }
}
