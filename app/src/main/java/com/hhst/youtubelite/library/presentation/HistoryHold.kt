package com.hhst.youtubelite.library.presentation

import com.hhst.youtubelite.library.domain.HistoryEntry

/** This entry as the head of its hold menu. */
internal fun holdPreviewOf(entry: HistoryEntry): com.hhst.youtubelite.ui.design.HoldPreview = with(entry) {
    com.hhst.youtubelite.ui.design.HoldPreview(videoId, title, listOf(author, views).filter(String::isNotBlank).joinToString(" · "), artwork)
}
