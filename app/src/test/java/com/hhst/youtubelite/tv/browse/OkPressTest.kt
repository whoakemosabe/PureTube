package com.hhst.youtubelite.tv.browse

import org.junit.Assert.assertEquals
import org.junit.Test

/** The remote's OK key on tiles, sidebar rows and hold menus: a press clicks, a hold never does. */
class OkPressTest {
    @Test fun aPressGoesThroughDownAndUp() {
        val press = OkPress()
        assertEquals(OkStep.Pass, press.down(0, holds = true))
        assertEquals(OkStep.Pass, press.up())
    }

    @Test fun aHoldFiresOnceAndItsReleaseDoesNotClick() {
        val press = OkPress()
        assertEquals(OkStep.Pass, press.down(0, holds = true))
        assertEquals(OkStep.Hold, press.down(1, holds = true))
        assertEquals(OkStep.Swallow, press.down(2, holds = true))
        assertEquals(OkStep.Swallow, press.down(3, holds = true))
        assertEquals(OkStep.Swallow, press.up())
    }

    /** The menu took focus, so the tile never saw the release; the next press must still click. */
    @Test fun thePressAfterAHoldWhoseReleaseWentElsewhereClicks() {
        val press = OkPress()
        press.down(0, holds = true)
        assertEquals(OkStep.Hold, press.down(1, holds = true))
        // No up() here: focus was in the menu when OK was let go.
        assertEquals(OkStep.Pass, press.down(0, holds = true))
        assertEquals(OkStep.Pass, press.up())
    }

    /** A hold menu opens under a held OK: what's left of that hold must not press a row. */
    @Test fun aMenuIgnoresTheHoldThatOpenedIt() {
        val menu = OkPress()
        assertEquals(OkStep.Swallow, menu.down(2, holds = false))
        assertEquals(OkStep.Swallow, menu.down(3, holds = false))
        assertEquals(OkStep.Swallow, menu.up())
        // A fresh press made in the menu counts.
        assertEquals(OkStep.Pass, menu.down(0, holds = false))
        assertEquals(OkStep.Pass, menu.up())
    }

    @Test fun aReleaseWithNoPressHereDoesNotClick() {
        assertEquals(OkStep.Swallow, OkPress().up())
    }

    @Test fun whereHoldingDoesNothingAHeldPressStillClicksOnRelease() {
        val press = OkPress()
        assertEquals(OkStep.Pass, press.down(0, holds = false))
        assertEquals(OkStep.Pass, press.down(1, holds = false))
        assertEquals(OkStep.Pass, press.down(2, holds = false))
        assertEquals(OkStep.Pass, press.up())
    }

    @Test fun losingFocusEndsThePress() {
        val press = OkPress()
        press.down(0, holds = true)
        press.reset()
        assertEquals(OkStep.Swallow, press.down(1, holds = true))
        assertEquals(OkStep.Swallow, press.up())
    }

    @Test fun aSecondHoldFiresAgain() {
        val press = OkPress()
        press.down(0, holds = true)
        assertEquals(OkStep.Hold, press.down(1, holds = true))
        assertEquals(OkStep.Swallow, press.up())
        press.down(0, holds = true)
        assertEquals(OkStep.Hold, press.down(1, holds = true))
    }
}
