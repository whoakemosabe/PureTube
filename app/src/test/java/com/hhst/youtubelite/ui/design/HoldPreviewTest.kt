package com.hhst.youtubelite.ui.design

import org.junit.Assert.assertEquals
import org.junit.Test

class HoldPreviewTest {
    @Test fun usesTheCardsPicture() = assertEquals("https://x/y.jpg", HoldPreview("abc", "t", artwork = "https://x/y.jpg").picture)

    @Test fun fallsBackToYoutubesPicture() =
        assertEquals("https://i.ytimg.com/vi/abc/hqdefault.jpg", HoldPreview("abc", "t", artwork = " ").picture)
}
