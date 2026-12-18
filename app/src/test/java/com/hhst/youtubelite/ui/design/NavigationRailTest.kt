package com.hhst.youtubelite.ui.design

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationRailTest {
    @Test
    fun railStartsAt600dpWide() {
        assertFalse(NavigationRail.shows(390f))
        assertFalse(NavigationRail.shows(599.9f))
        assertTrue(NavigationRail.shows(600f))
        assertTrue(NavigationRail.shows(1280f))
    }

    @Test
    fun railTakesTheStartEdgeAndFreesTheBottom() {
        assertEquals(NavigationRail.Width, NavigationRail.startSpace(rail = true))
        assertEquals(0.dp, NavigationRail.startSpace(rail = false))
        assertEquals(0.dp, NavigationRail.bottomSpace(rail = true))
        assertEquals(DesignTokens.BottomBarHeight + 1.dp, NavigationRail.bottomSpace(rail = false))
    }
}
