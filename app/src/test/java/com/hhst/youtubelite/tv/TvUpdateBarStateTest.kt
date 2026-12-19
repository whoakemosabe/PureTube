package com.hhst.youtubelite.tv

import com.hhst.youtubelite.update.UpdateUi
import com.hhst.youtubelite.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TvUpdateBarStateTest {
    private val release = Updater.Release("1.1.34", "https://example.com/puretube.apk", 5_000_000)

    @Test fun nothingWaitingShowsNoBar() = assertNull(tvUpdateBarState(null, null, UpdateUi.Idle, 0f))

    @Test fun aWaitingVersionOffersUpdate() =
        assertEquals(TvUpdateBarState("Puretube 1.1.34 is out", "Update", null), tvUpdateBarState("1.1.34", null, UpdateUi.Idle, 0f))

    @Test fun downloadingFillsTheBar() {
        val state = tvUpdateBarState("1.1.34", null, UpdateUi.Downloading(release), 0.5f)!!
        assertEquals(0.5f, state.progress)
        assertNull(state.action)
    }

    @Test fun laterHidesItUntilTheNextVersion() {
        assertNull(tvUpdateBarState("1.1.34", "1.1.34", UpdateUi.Idle, 0f))
        assertEquals("Update", tvUpdateBarState("1.1.35", "1.1.34", UpdateUi.Idle, 0f)!!.action)
    }

    @Test fun aDownloadedUpdateOffersInstall() =
        assertEquals("Install", tvUpdateBarState(null, null, UpdateUi.Ready(java.io.File("x"), release), 1f)!!.action)
}
