package com.hhst.youtubelite.preview

import org.junit.Assert.assertEquals
import org.junit.Test

class FeedPreviewShapeTest {
    @Test fun aWidescreenVideoFillsAWidescreenCard() {
        assertEquals(1f to 1f, FeedPreview.fitScale(640, 360, 640, 360))
    }

    @Test fun aVerticalVideoKeepsItsShapeInAWidescreenCard() {
        val (x, y) = FeedPreview.fitScale(1600, 900, 360, 640)
        assertEquals(0.316f, x, 0.001f)
        assertEquals(1f, y)
    }

    @Test fun anUltrawideVideoIsLetterboxedTopAndBottom() {
        val (x, y) = FeedPreview.fitScale(1600, 900, 2100, 900)
        assertEquals(1f, x)
        assertEquals(0.762f, y, 0.001f)
    }

    @Test fun anUnknownSizeLeavesTheViewFilled() {
        assertEquals(1f to 1f, FeedPreview.fitScale(1600, 900, 0, 0))
        assertEquals(1f to 1f, FeedPreview.fitScale(0, 0, 640, 360))
    }
}
