package com.hhst.youtubelite.tv

import android.app.Activity
import android.os.Build
import android.view.Display
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Settings > Match frame rate (TV): switch the screen to a refresh rate the video's frame rate
 * divides into evenly (24 fps on 24 or 48 Hz, 25 on 50, 30 on 60), at the screen's current
 * resolution, the way SmartTube's auto frame rate does. A switch blanks the picture for a moment,
 * so it only happens when the rate actually needs to change, and Puretube's normal mode comes back
 * when playback ends or the app leaves the screen.
 */
internal object FrameRateMatch {
    data class Mode(val id: Int, val width: Int, val height: Int, val refreshRate: Float)

    /** The mode to switch to, or null when [current] already suits [fps] or nothing does. */
    fun pick(modes: List<Mode>, current: Mode, fps: Float): Mode? {
        if (fps < 20f || fps > 70f) return null
        if (suits(current.refreshRate, fps)) return null
        return modes.filter { it.width == current.width && it.height == current.height && suits(it.refreshRate, fps) }
            .minByOrNull { it.refreshRate }
    }

    /** True when frames land on every refresh: the rate is a whole multiple of the frame rate. */
    fun suits(refreshRate: Float, fps: Float): Boolean {
        val ratio = refreshRate / fps
        val whole = ratio.roundToInt()
        return whole >= 1 && abs(ratio - whole) < 0.01f
    }

    sealed interface Wanted {
        /** Leave the screen as it is. */
        data object Keep : Wanted
        /** Hand the screen back to its usual mode. */
        data object Normal : Wanted
        data class Rate(val fps: Float) : Wanted
    }

    /**
     * What the screen should do for the player's state. While the next video (or a rebuilt source)
     * loads, the mode stays: dropping to normal and switching again would blank the screen twice
     * between two videos of the same frame rate. Normal comes back when playback is closed.
     */
    fun wanted(enabled: Boolean, hasVideo: Boolean, prepared: Boolean, fps: Int): Wanted = when {
        !enabled || !hasVideo -> Wanted.Normal
        prepared && fps > 0 -> Wanted.Rate(fps.toFloat())
        else -> Wanted.Keep
    }

    private var applied: Float? = null

    /** Applies the mode for [fps]; null [fps] hands the screen back to its usual mode. */
    fun apply(activity: Activity, fps: Float?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        if (fps == applied) return
        val window = activity.window ?: return
        val display: Display = activity.windowManager.defaultDisplay ?: return
        val attributes = window.attributes
        val target = fps?.let { rate ->
            val modes = display.supportedModes.map { Mode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
            val now = display.mode.let { Mode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
            pick(modes, now, rate)?.id ?: if (attributes.preferredDisplayModeId != 0 && suits(now.refreshRate, rate)) attributes.preferredDisplayModeId else 0
        } ?: 0
        applied = fps
        if (attributes.preferredDisplayModeId == target) return
        attributes.preferredDisplayModeId = target
        window.attributes = attributes
    }
}
