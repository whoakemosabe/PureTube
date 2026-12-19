package com.hhst.youtubelite.update

import android.content.Context
import android.content.ContextWrapper
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateWatchTest {
    private val context = object : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
    }
    private val release = Updater.Release("v1.0.99", "https://example.invalid/puretube.apk", 1)

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After fun tearDown() {
        UpdateWatch.downloader = { c, r, p -> Updater.download(c, r, p) }
        UpdateWatch.ui = UpdateUi.Idle
        Dispatchers.resetMain()
    }

    // Closing the What's new window (or scrolling the Home banner away) used to cancel the
    // download, leaving "Downloading" on screen with nothing running.
    @Test fun aDownloadKeepsGoingAfterTheWindowCloses() {
        val file = CompletableDeferred<File>()
        UpdateWatch.downloader = { _, _, progress -> progress(0.5f); file.await() }
        UpdateWatch.ui = UpdateUi.Available(release)
        UpdateWatch.tap(context)
        assertTrue(UpdateWatch.ui is UpdateUi.Downloading)
        assertEquals(0.5f, UpdateWatch.progress)
        UpdateWatch.notNow()
        val apk = File("puretube.apk")
        file.complete(apk)
        assertEquals(UpdateUi.Ready(apk, release), UpdateWatch.ui)
    }

    @Test fun aFailedDownloadOffersARetryInsteadOfStickingOnDownloading() {
        UpdateWatch.downloader = { _, _, _ -> throw java.io.IOException("reset") }
        UpdateWatch.ui = UpdateUi.Available(release)
        UpdateWatch.tap(context)
        assertTrue(UpdateWatch.ui is UpdateUi.Error)
    }
}

class UpdateCheckScheduleTest {
    private val minute = 60_000L

    @Test fun openingHomeAsksAgainAfterHalfAMinute() {
        assertTrue(UpdateWatch.checkDue(now = minute, lastAnswered = 0, background = false))
        org.junit.Assert.assertFalse(UpdateWatch.checkDue(now = minute / 4, lastAnswered = 0, background = false))
    }

    @Test fun theBackgroundCheckRunsEveryQuarterHour() {
        org.junit.Assert.assertFalse(UpdateWatch.checkDue(now = 10 * minute, lastAnswered = 0, background = true))
        assertTrue(UpdateWatch.checkDue(now = 15 * minute, lastAnswered = 0, background = true))
    }

    @Test fun theSameTagSkipsTheApi() {
        assertTrue(UpdateWatch.unchanged("v1.1.33", "v1.1.33"))
        org.junit.Assert.assertFalse(UpdateWatch.unchanged("v1.1.34", "v1.1.33"))
        // Couldn't read the tag, or never asked the API: ask it.
        org.junit.Assert.assertFalse(UpdateWatch.unchanged(null, "v1.1.33"))
        org.junit.Assert.assertFalse(UpdateWatch.unchanged("v1.1.33", null))
    }
}

class LatestTagTest {
    @Test fun readsTheTagFromTheRedirect() =
        assertEquals("v1.1.33", Updater.tagFromLocation("https://github.com/whoakemosabe/Puretube/releases/tag/v1.1.33"))

    @Test fun noRedirectNoTag() {
        org.junit.Assert.assertNull(Updater.tagFromLocation(null))
        org.junit.Assert.assertNull(Updater.tagFromLocation("https://github.com/whoakemosabe/Puretube/releases"))
    }
}

class TvBehindLineTest {
    @Test fun oneBehindNeedsNoLine() = org.junit.Assert.assertNull(com.hhst.youtubelite.tv.behindLine(1))

    @Test fun severalBehindSaysHowMany() =
        assertEquals("You're 3 updates behind. Here's everything new:", com.hhst.youtubelite.tv.behindLine(3))
}
