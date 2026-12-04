package com.hhst.youtubelite.player.datasource

import android.app.Activity
import android.os.Build
import android.view.Display

/** Whether the screen an activity is on shows HDR video. */
object HdrScreen {

    fun of(activity: Activity): Boolean {
        @Suppress("DEPRECATION")
        val display = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.display
            else activity.windowManager.defaultDisplay) ?: return false
        return runCatching { showsHdr(hdrTypes(display)) }.getOrDefault(false)
    }

    /** YouTube's HDR streams are PQ (HDR10) or HLG, so a screen needs one of those. */
    fun showsHdr(types: IntArray): Boolean = types.any {
        it == Display.HdrCapabilities.HDR_TYPE_HDR10 || it == Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS ||
            it == Display.HdrCapabilities.HDR_TYPE_HLG
    }

    private fun hdrTypes(display: Display): IntArray =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) display.mode.supportedHdrTypes
        else @Suppress("DEPRECATION") display.hdrCapabilities?.supportedHdrTypes ?: IntArray(0)
}
