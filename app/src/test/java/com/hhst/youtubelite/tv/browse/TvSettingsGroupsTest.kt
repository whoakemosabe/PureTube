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
    fun theGroupListStaysShort() {
        // "Settings" stays put over the list, so the last group may need one step of scrolling, never a page.
        assert(TV_SETTING_GROUPS.size <= 9)
    }
}
