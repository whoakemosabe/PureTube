package com.hhst.youtubelite.ui.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrostSoftenTest {
    private fun grey(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    @Test
    fun aHardEdgeBecomesAGradient() {
        // One row: black on the left half, white on the right.
        val w = 8
        val src = IntArray(w) { if (it < 4) grey(0) else grey(255) }
        val dst = IntArray(w)
        boxPass(src, dst, w, 1, radius = 1, horizontal = true)
        val values = dst.map { it and 0xFF }
        assertEquals(0, values[0])
        assertEquals(255, values[7])
        // The two pixels either side of the edge are now in between, so the stretched copy has no hard step.
        assertTrue(values[3] in 1..254 && values[4] in 1..254)
        assertTrue(values.zipWithNext().all { (a, b) -> a <= b })
    }

    @Test
    fun anEvenColourStaysTheSame() {
        val src = IntArray(12) { grey(120) }
        val dst = IntArray(12)
        boxPass(src, dst, 3, 4, radius = 2, horizontal = false)
        assertTrue(dst.all { it == grey(120) })
    }
}
