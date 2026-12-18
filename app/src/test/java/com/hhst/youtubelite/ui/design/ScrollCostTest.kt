package com.hhst.youtubelite.ui.design

import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Constraints
import com.hhst.youtubelite.ui.slotPixels
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pieces a feed card leans on while scrolling: shared flow state, the press layer, the picture slot. */
class ScrollCostTest {
    @Test fun everyReaderOfAFlowSharesOneStateThatFollowsIt() {
        val flow = MutableStateFlow(false)
        val first = SharedFlowStates.of(flow)
        val second = SharedFlowStates.of(flow)
        assertSame(first, second)
        assertFalse(first.value)
        flow.value = true
        assertTrue(second.value)
    }

    @Test fun separateFlowsKeepSeparateStates() {
        val on = SharedFlowStates.of(MutableStateFlow(true))
        val off = SharedFlowStates.of(MutableStateFlow(false))
        assertTrue(on.value)
        assertFalse(off.value)
    }

    @Test fun aPressShowsUntilItsOwnReleaseOrCancel() {
        val tracker = StateLayerTracker()
        val first = PressInteraction.Press(Offset.Zero)
        val second = PressInteraction.Press(Offset.Zero)
        tracker.on(first)
        tracker.on(second)
        tracker.on(PressInteraction.Release(first))
        assertTrue(tracker.pressed)
        tracker.on(PressInteraction.Cancel(second))
        assertFalse(tracker.pressed)
    }

    @Test fun hoverAndFocusAreTrackedApartAndClearTogether() {
        val tracker = StateLayerTracker()
        val hover = HoverInteraction.Enter()
        val focus = FocusInteraction.Focus()
        tracker.on(hover)
        tracker.on(focus)
        assertTrue(tracker.hovered)
        assertTrue(tracker.focused)
        tracker.on(HoverInteraction.Exit(hover))
        assertFalse(tracker.hovered)
        assertTrue(tracker.focused)
        tracker.on(FocusInteraction.Unfocus(focus))
        assertFalse(tracker.focused)
        tracker.on(PressInteraction.Press(Offset.Zero))
        tracker.clear()
        assertFalse(tracker.pressed)
    }

    @Test fun aPictureSlotIsItsLargerBoundedSide() {
        assertEquals(640, slotPixels(Constraints(maxWidth = 640, maxHeight = 360)))
        assertEquals(360, slotPixels(Constraints.fixed(96, 360)))
    }

    @Test fun anUnboundedPictureSlotAsksForTheFullDecodeSize() {
        assertEquals(Int.MAX_VALUE, slotPixels(Constraints(maxWidth = 640)))
        assertEquals(Int.MAX_VALUE, slotPixels(Constraints()))
    }
}
