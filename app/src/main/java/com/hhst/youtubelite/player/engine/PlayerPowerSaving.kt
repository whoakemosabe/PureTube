package com.hhst.youtubelite.player.engine

import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.util.UnstableApi

/**
 * Low-power audio (Matt, 2026-11-29). With the picture off (background or screen-off play),
 * the phone's audio chip can decode the sound itself while the main processor sleeps.
 * Media3 uses it only when no video track plays and the device reports support for the
 * format, speed changes and gapless joins; otherwise playback stays exactly as before.
 */
@OptIn(UnstableApi::class)
internal object PlayerPowerSaving {
    /** Offload needs Android 10's offload playback API; the Settings switch turns it off. */
    fun offloadAllowed(switchOn: Boolean, sdk: Int = Build.VERSION.SDK_INT): Boolean =
        switchOn && sdk >= Build.VERSION_CODES.Q

    fun audioOffload(allowed: Boolean): AudioOffloadPreferences =
        if (!allowed) AudioOffloadPreferences.DEFAULT
        else AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED)
            // Speed presets and queue joins keep working: skip offload where they would not.
            .setIsSpeedChangeSupportRequired(true)
            .setIsGaplessSupportRequired(true)
            .build()
}
