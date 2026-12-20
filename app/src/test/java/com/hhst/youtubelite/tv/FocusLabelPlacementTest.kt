package com.hhst.youtubelite.tv

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class FocusLabelPlacementTest {
    private val window = IntSize(1920, 1080)
    // What Compose hands a popup for a zoomed button: the zoomed corner with the un-zoomed size.
    private val skewedAnchor = IntRect(IntOffset(895, 896), IntSize(168, 112))

    @Test fun nameSitsCentredUnderTheButton() {
        val play = Rect(900f, 900f, 1068f, 1012f) // centre 984
        val at = CentredOn(play, below = true, gap = 16)
            .calculatePosition(skewedAnchor, window, LayoutDirection.Ltr, IntSize(120, 40))
        assertEquals(984 - 60, at.x)
        // Under the zoomed bottom (1012 + 112 * 0.05), plus the gap.
        assertEquals(1012 + 6 + 16, at.y)
    }

    @Test fun nameAboveIsCentredToo() {
        val b = Rect(100f, 500f, 212f, 612f)
        val at = CentredOn(b, below = false, gap = 16)
            .calculatePosition(skewedAnchor, window, LayoutDirection.Ltr, IntSize(80, 40))
        assertEquals(156 - 40, at.x)
        assertEquals(500 - 6 - 16 - 40, at.y)
    }

    @Test fun staysOnScreenAtTheEdge() {
        val b = Rect(0f, 500f, 40f, 540f)
        val at = CentredOn(b, below = true, gap = 0)
            .calculatePosition(skewedAnchor, window, LayoutDirection.Ltr, IntSize(200, 40))
        assertEquals(0, at.x)
    }
}
