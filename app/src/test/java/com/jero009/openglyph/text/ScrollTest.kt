package com.jero009.openglyph.text

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure marquee: determinism, offsets, wrap, both axes, round-window mask. */
class ScrollTest {
    private val n = 13

    @Test fun `same inputs give the same frame`() {
        val a = scroll("GLYPH", PIXEL, ScrollDir.L, 4, 1500, n)
        val b = scroll("GLYPH", PIXEL, ScrollDir.L, 4, 1500, n)
        assertTrue(a.contentEquals(b))
        val c = scroll("GLYPH", DOT, ScrollDir.U, 3, 900, n)
        val d = scroll("GLYPH", DOT, ScrollDir.U, 3, 900, n)
        assertTrue(c.contentEquals(d))
    }

    @Test fun `left scroll at t zero shows the first strip column`() {
        val f = scroll("AB", PIXEL, ScrollDir.L, 4, 0, n)
        // 'A' column 0 is fully lit; glyph rows sit centred: y0 = (13-5)/2 = 4
        for (r in 0 until PIXEL.cellH) assertEquals("row $r", 255, f[(4 + r) * n + 0])
    }

    @Test fun `up scroll at t zero shows the first glyph row on top`() {
        val f = scroll("AB", PIXEL, ScrollDir.U, 4, 0, n)
        // strip row 0 = 'A' row 0 = 111, centred columns: x0 = (13-3)/2 = 5
        for (x in 5..7) assertEquals("col $x", 255, f[0 * n + x])
    }

    @Test fun `left and right scroll differ`() {
        val l = scroll("AB", PIXEL, ScrollDir.L, 4, 500, n)
        val r = scroll("AB", PIXEL, ScrollDir.R, 4, 500, n)
        assertFalse(l.contentEquals(r))
    }

    @Test fun `up and down scroll differ`() {
        val u = scroll("AB", PIXEL, ScrollDir.U, 4, 500, n)
        val d = scroll("AB", PIXEL, ScrollDir.D, 4, 500, n)
        assertFalse(u.contentEquals(d))
    }

    @Test fun `scroll wraps after one strip length`() {
        val speed = 4
        val period = 2 * (PIXEL.cellW + 1) * 1000L / speed      // "AB" strip = 8 dots wide
        val a = scroll("AB", PIXEL, ScrollDir.L, speed, 500, n)
        val b = scroll("AB", PIXEL, ScrollDir.L, speed, 500 + period, n)
        assertTrue(a.contentEquals(b))
    }

    @Test fun `lit text never scrolls to a fully dark frame`() {
        for (t in listOf(0L, 371L, 12345L)) {
            for (d in ScrollDir.values()) {
                val f = scroll("GLYPH 12:34", PIXEL, d, 3, t, n)
                assertTrue("$d at $t ms", f.any { it != 0 })
            }
        }
    }

    @Test fun `only the round window is lit and only in two levels`() {
        val f = scroll("GLYPH 12:34", DOT, ScrollDir.L, 5, 777, n)
        for (i in f.indices) {
            if (inCircle(n, i % n, i / n)) assertTrue("pixel $i", f[i] == 0 || f[i] == 255)
            else assertEquals("corner $i", 0, f[i])
        }
    }
}
