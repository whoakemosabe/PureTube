package com.hhst.youtubelite.watch.presentation

import com.hhst.youtubelite.R
import com.hhst.youtubelite.watch.domain.WatchAction
import org.junit.Assert.assertEquals
import org.junit.Test

/** The watch page's tiles never scroll; the rarer actions live behind More (2026-12-19). */
class WatchActionTilesTest {

    @Test fun moreHoldsQueueOpenWithAndReport() {
        assertEquals(listOf(WatchAction.Queue, WatchAction.OpenWith, WatchAction.Report),
            watchMoreActions(live = false).map { it.third })
        assertEquals(listOf(R.string.add_to_queue, R.string.open_with, R.string.ui_report),
            watchMoreActions(live = false).map { it.second })
    }

    @Test fun reportHidesOnLiveVideos() {
        assertEquals(listOf(WatchAction.Queue, WatchAction.OpenWith), watchMoreActions(live = true).map { it.third })
    }

    @Test fun moreActionsKeepTheirOldTestTags() {
        assertEquals(listOf("queue", "open-with", "report"), watchMoreActions(false).map { watchActionTag(it.third) })
    }
}
