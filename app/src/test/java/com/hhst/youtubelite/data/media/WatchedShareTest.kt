package com.hhst.youtubelite.data.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchedShareTest {
    @Test fun aStartedVideoShowsHowFarYouGot() {
        assertEquals(0.4f, watchedShare(40)!!, 0.0001f)
        assertEquals(1f, watchedShare(130)!!, 0.0001f)
    }

    @Test fun anUnstartedOrUnknownVideoShowsNoBar() {
        assertNull(watchedShare(0))
        assertNull(watchedShare(null))
    }
}
