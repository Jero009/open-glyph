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

    @Test fun `vertical scroll renders the last glyph fully`() {
        // t zero samples strip row y directly, so B's bottom rows survive only when the
        // strip is one cellH+1 band per glyph tall (advance counts columns, not rows).
        for (d in listOf(ScrollDir.U, ScrollDir.D)) {
            val p = scroll("AB", PIXEL, d, 4, 0, n)
            // B sits at strip row 6: row 10 = B row 4 "110", x0 = 5, gap row 11 under it
            assertEquals("B baseline lit", 255, p[10 * n + 5])
            assertEquals("B baseline lit", 255, p[10 * n + 6])
            assertEquals("B cell ends dark", 0, p[10 * n + 7])
            assertEquals("gap row under A stays dark", 0, p[11 * n + 5])
            val f = scroll("AB", DOT, d, 4, 0, n)
            // B sits at strip row 8: row 12 = B row 4 "01001", x0 = 4
            assertEquals("B cell left stays dark", 0, f[12 * n + 4])
            assertEquals("B row 4 lit", 255, f[12 * n + 5])
            assertEquals("B row 4 lit", 255, f[12 * n + 8])
        }
    }

    @Test fun `vertical scroll wraps after one strip length`() {
        // vertical strip = cellH + 1 rows per glyph: "AB" = 2 * 6 = 12 rows, not advance's 8
        val period = 2 * (PIXEL.cellH + 1) * 1000L / 4
        val a = scroll("AB", PIXEL, ScrollDir.U, 4, 500, n)
        val b = scroll("AB", PIXEL, ScrollDir.U, 4, 500 + period, n)
        assertTrue(a.contentEquals(b))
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
