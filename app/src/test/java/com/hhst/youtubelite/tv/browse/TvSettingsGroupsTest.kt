package com.hhst.youtubelite.tv.browse

import com.hhst.youtubelite.ui.theme.AccentColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TvSettingsGroupsTest {
    @Test
    fun accentStepsThroughTheTvColoursAndRoundAgain() {
        assertEquals(AccentColor.Blue, nextTvAccent(AccentColor.Red))
        assertEquals(AccentColor.Red, nextTvAccent(TV_ACCENTS.last()))
        assertFalse(AccentColor.Wallpaper in TV_ACCENTS)
    }

    @Test
    fun everySettingIsInOneGroupOnly() {
        val keys = TV_SETTING_GROUPS.flatMap { group ->
            group.toggles.map { when (it) { is TvToggle -> it.key; is TvChoice -> it.key; is TvAction -> it.id } }
        }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun theGroupsFitBesideTheHeaderWithoutScrolling() {
        // Eight 50 dp rows under the header fit a 540 dp TV screen, so the list never scrolls the header away.
        assert(TV_SETTING_GROUPS.size <= 8)
    }
}
