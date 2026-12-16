package com.jero009.openglyph.matrix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bug hunt: Grid / font / inCircle / clockTwoLine / gradient / bounce edge cases. */
class BughuntMatrixEdgesTest {
    @Test fun inCircleOutOsRangeAndSymmetry() {
        assertFalse(inCircle(13, -1, -1)); assertFalse(inCircle(13, 13, 0)); assertFalse(inCircle(13, 0, 13))
        for (y in 0 until 13) for (x in 0 until 13)
            assertEquals("symmetry x/y", inCircle(13, x, y), inCircle(13, y, x))
        // tiny grids must not crash and stay self-consistent
        assertEquals(true, inCircle(1, 0, 0))
        for (n in 0..3) for (y in -1..n) for (x in -1..n) inCircle(n, x, y)
    }

    @Test fun gridTinySizesAreCrashFree() {
        assertEquals(0, Grid(0).frame().size)
        Grid(0).apply { set(0, 0); set(-1, -1); text("1", 0, 0) }
        val one = Grid(1).apply { set(0, 0) }.frame()
        assertEquals(1, one.size); assertEquals(255, one[0])
    }

    @Test fun gridClampsBrightness() {
        val g = Grid(1)
        g.set(0, 0, 300); assertEquals(255, g.frame()[0])
        g.set(0, 0, -5); assertEquals(0, g.frame()[0])
    }

    @Test fun textSkipsUnknownCharsAndClipsNegativeStarts() {
        val f = Grid(13).apply { text("a1b", 3, 4) }.frame()
        assertEquals("only the known glyph renders", 8, f.count { it > 0 })   // "1" is 8 px
        val clipped = Grid(13).apply { text("12", -2, 1) }.frame()           // hangs off the left edge
        assertEquals(169, clipped.size)
        for (i in clipped.indices) if (clipped[i] > 0) assertTrue(inCircle(13, i % 13, i / 13))
    }

    @Test fun colonIsOneWideWithOneGap() {
        val f = Grid(13).apply { text("1:1", 3, 4) }.frame()
        assertEquals("colon dark on the blink row", 0, f[4 * 13 + 7])
        assertEquals("colon lit on row 5", 255, f[5 * 13 + 7])
        assertEquals("second 1 starts at x=9", 255, f[8 * 13 + 9])
    }

    @Test fun clockTwoLineEveryHourAndMinuteStaysInsideTheCircle() {
        for (h in 0..23) for (m in listOf(0, 5, 30, 55, 59)) {
            val f = clockTwoLine(13, h, m)
            assertEquals(169, f.size)
            for (i in f.indices) if (f[i] > 0) assertTrue("h=$h m=$m @${i % 13},${i / 13}", inCircle(13, i % 13, i / 13))
        }
    }

    @Test fun clockTwoLineMidnightRollover() {
        val before = clockTwoLine(13, 23, 59)
        val midnight = clockTwoLine(13, 0, 0)
        assertFalse(before.contentEquals(midnight))
        assertFalse(midnight.contentEquals(clockTwoLine(13, 0, 1)))
        assertTrue(midnight.count { it > 0 } >= 20)   // "00" twice
    }

    @Test fun bounceWrapsAndIgnoresNegativeTicks() {
        assertTrue(bounce(13, 13).contentEquals(bounce(13, 0)))
        assertTrue("negative tick draws a clean blank frame", bounce(13, -7).all { it == 0 })
        assertEquals(255, bounce(13, 12)[6 * 13 + 12])
    }

    @Test fun gradientEndpointsAndMonotonicity() {
        val f = gradient(13)
        assertEquals(0, f[6 * 13 + 0]); assertEquals(255, f[6 * 13 + 12])
        var last = -1
        for (x in 0 until 13) { val v = f[6 * 13 + x]; assertTrue(v >= last); last = v }
    }

    @Test fun sideOfHandlesSquareAndRoundedSquares() {
        assertEquals(13, sideOf(IntArray(169)))
        assertEquals(13, sideOf(IntArray(170)))
        assertEquals(0, sideOf(IntArray(0)))
    }
}
