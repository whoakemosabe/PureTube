package com.whoakemosabe.puretube.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opens Puretube, waits for Home, scrolls the feed, opens a video and goes back: the paths
 * people take first. Works by screen position, so it needs no test hooks in the app.
 */
@RunWith(AndroidJUnit4::class)
class StartupProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    @Test
    fun startupAndHome() {
        val packageName = InstrumentationRegistry.getArguments().getString("targetAppId")
            ?: "com.whoakemosabe.puretube.benchmark"
        rule.collect(packageName = packageName, includeInStartupProfile = true) {
            pressHome()
            startActivityAndWait()
            device.waitForIdle()
            Thread.sleep(SETTLE_MS) // the feed arrives from the network
            val w = device.displayWidth
            val h = device.displayHeight
            repeat(3) {
                device.swipe(w / 2, h * 3 / 4, w / 2, h / 4, 20)
                device.waitForIdle()
            }
            repeat(3) {
                device.swipe(w / 2, h / 4, w / 2, h * 3 / 4, 20)
                device.waitForIdle()
            }
            // The first video card sits just under the header.
            device.click(w / 2, h * 3 / 10)
            device.waitForIdle()
            Thread.sleep(SETTLE_MS)
            device.pressBack()
            device.waitForIdle()
        }
    }

    private companion object {
        const val SETTLE_MS = 4_000L
    }
}
