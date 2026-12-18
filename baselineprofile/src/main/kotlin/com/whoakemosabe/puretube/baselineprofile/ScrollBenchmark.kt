package com.whoakemosabe.puretube.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Times Puretube on the emulator: how long a cold start takes to show Home, and how long each
 * frame takes while the Home feed scrolls. Each runs twice, once with no ahead-of-time
 * compiling and once with the app's startup profile, to show what the profile buys.
 *
 * Emulator numbers are slower than a phone's; compare them with each other and with earlier
 * runs, not with a phone.
 */
@RunWith(AndroidJUnit4::class)
class ScrollBenchmark {
    @get:Rule val rule = MacrobenchmarkRule()

    private val packageName = InstrumentationRegistry.getArguments().getString("targetAppId")
        ?: "com.whoakemosabe.puretube.benchmark"

    @Test fun startupNoProfile() = startup(CompilationMode.None())
    @Test fun startupWithProfile() = startup(CompilationMode.Partial(BaselineProfileMode.Require))
    @Test fun scrollHomeNoProfile() = scrollHome(CompilationMode.None())
    @Test fun scrollHomeWithProfile() = scrollHome(CompilationMode.Partial(BaselineProfileMode.Require))

    private fun startup(compilation: CompilationMode) = rule.measureRepeated(
        packageName = packageName,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = compilation,
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
        setupBlock = { pressHome() },
    ) { startActivityAndWait() }

    private fun scrollHome(compilation: CompilationMode) = rule.measureRepeated(
        packageName = packageName,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = compilation,
        startupMode = StartupMode.WARM,
        iterations = ITERATIONS,
        setupBlock = {
            pressHome()
            startActivityAndWait()
            waitForFeed()
        },
    ) {
        // Down the feed and back up: new cards come in both ways.
        val w = device.displayWidth
        val h = device.displayHeight
        repeat(4) {
            device.swipe(w / 2, h * 3 / 4, w / 2, h / 4, 12)
            device.waitForIdle()
        }
        repeat(4) {
            device.swipe(w / 2, h / 4, w / 2, h * 3 / 4, 12)
            device.waitForIdle()
        }
    }

    private fun MacrobenchmarkScope.waitForFeed() {
        device.waitForIdle()
        Thread.sleep(FEED_MS) // the feed arrives from the network
    }

    private companion object {
        const val ITERATIONS = 5
        const val FEED_MS = 4_000L
    }
}
