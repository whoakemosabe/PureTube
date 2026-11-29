package com.hhst.youtubelite.player.engine

import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPowerSavingTest {
    @Test
    fun offloadNeedsTheSwitchAndAndroid10() {
        assertTrue(PlayerPowerSaving.offloadAllowed(switchOn = true, sdk = 29))
        assertFalse(PlayerPowerSaving.offloadAllowed(switchOn = true, sdk = 28))
        assertFalse(PlayerPowerSaving.offloadAllowed(switchOn = false, sdk = 35))
    }

    @Test
    fun offloadKeepsSpeedAndGaplessOrStaysOff() {
        val on = PlayerPowerSaving.audioOffload(true)
        assertEquals(AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED, on.audioOffloadMode)
        assertTrue(on.isSpeedChangeSupportRequired)
        assertTrue(on.isGaplessSupportRequired)
        assertEquals(AudioOffloadPreferences.DEFAULT, PlayerPowerSaving.audioOffload(false))
        assertEquals(AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED, AudioOffloadPreferences.DEFAULT.audioOffloadMode)
    }
}
