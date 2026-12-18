package com.hhst.youtubelite.tv.browse

import org.junit.Assert.assertEquals
import org.junit.Test

class TvSearchKeyboardTest {
    @Test fun lettersAddAndDeleteTakesOneOff() {
        var text = ""
        "cat".forEach { text = typeKey(text, TvKey.Letter(it)) }
        assertEquals("cat", text)
        assertEquals("ca", typeKey(text, TvKey.Delete))
        assertEquals("", typeKey("", TvKey.Delete))
        assertEquals("", typeKey(text, TvKey.Clear))
    }

    @Test fun noLeadingOrDoubleSpaces() {
        assertEquals("", typeKey("", TvKey.Space))
        assertEquals("cat ", typeKey("cat", TvKey.Space))
        assertEquals("cat ", typeKey("cat ", TvKey.Space))
    }

    @Test fun searchAndTheSystemKeyboardLeaveTheText() {
        assertEquals("cat", typeKey("cat", TvKey.Search))
        assertEquals("cat", typeKey("cat", TvKey.System))
    }

    @Test fun everyRowIsSevenKeysAndTheAlphabetIsComplete() {
        KEYBOARD_ROWS.forEach { assertEquals(7, it.size) }
        val chars = KEYBOARD_ROWS.flatten().map { (it as TvKey.Letter).char }
        assertEquals(('a'..'z').toList() + ('0'..'9').toList(), chars.filter { it.isLetterOrDigit() }.sortedBy { if (it.isDigit()) 1 else 0 }.let { list ->
            list.filter { it.isLetter() } + list.filter { it.isDigit() }.sorted()
        })
    }
}
