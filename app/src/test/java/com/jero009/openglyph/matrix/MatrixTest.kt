package com.jero009.openglyph.matrix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MatrixTest {
    @Test fun clockTwoLine_laysHourOnTopAndMinuteAtBottom_insideTheRoundWindow() {
        val f = clockTwoLine(13, 10, 42)
        assertEquals(169, f.size)
        // "1" of "10" starts at x=3 on row 1: only column 4, full base on row 5
        assertEquals(255, f[13 + 4]); assertEquals(0, f[13 + 3]); assertEquals(0, f[0])
        assertEquals(255, f[5 * 13 + 3]); assertEquals(255, f[5 * 13 + 5])
        // "0" of "10" is a ring at x 7..9
        assertEquals(255, f[13 + 7]); assertEquals(255, f[13 + 9]); assertEquals(0, f[2 * 13 + 8])
        // "4" of "42" on row 7 (n-6): 101 at x 3..5
        assertEquals(255, f[7 * 13 + 3]); assertEquals(0, f[7 * 13 + 4]); assertEquals(255, f[7 * 13 + 5])
        // "2" at x 7: row 8 is 001
        assertEquals(255, f[8 * 13 + 9]); assertEquals(0, f[8 * 13 + 7])
        // every lit pixel is inside the circle (no invisible corners)
        for (i in f.indices) if (f[i] > 0) assertTrue(inCircle(13, i % 13, i / 13))
        dump("clock_10_42", f)
    }

    @Test fun gradient_growsAlongTheMiddleRow_andNextRowIsArgbWhite() {
        val f = gradient(13)
        assertTrue(f[6 * 13] < f[6 * 13 + 6] && f[6 * 13 + 6] < f[6 * 13 + 12])
        assertEquals(-1, f[7 * 13])
        dump("gradient", f)
    }

    @Test fun inCircle_cutsCorners_keepsEdgesAndTheSafeZone() {
        for (n in listOf(13, 25)) {
            assertFalse(inCircle(n, 0, 0)); assertFalse(inCircle(n, 1, 1)); assertFalse(inCircle(n, n - 1, n - 1))
            assertTrue(inCircle(n, 0, n / 2)); assertTrue(inCircle(n, n / 2, 0)); assertTrue(inCircle(n, n - 1, n / 2))
            assertTrue(inCircle(n, n / 2, n / 2))
            // central 9x9 on 13: fully visible
            if (n == 13) { for (y in 2..10) for (x in 2..10) assertTrue(inCircle(n, x, y)) }
        }
        assertFalse(inCircle(13, -1, 6)); assertFalse(inCircle(13, 13, 6))
    }

    @Test fun grid_dropsPixelsOutsideTheCircle() {
        val f = Grid(13).apply { set(0, 0); set(1, 1); set(2, 2); set(6, 0) }.frame()
        assertEquals(0, f[0]); assertEquals(0, f[14]); assertEquals(255, f[2 * 13 + 2]); assertEquals(255, f[6])
    }

    @Test fun text_rendersColonOnePixelWide_withZeroGap() {
        val f = Grid(13).apply { text("1:1", 4, 4, gap = 0) }.frame()
        assertEquals(255, f[5 * 13 + 7]); assertEquals(0, f[4 * 13 + 7])
        dump("colon", f)
    }

    @Test fun bounce_movesOneDotAcrossTheMiddleRow() {
        val f = bounce(13, 5)
        assertEquals(1, f.count { it > 0 }); assertEquals(255, f[6 * 13 + 5])
    }

    /** PPM snapshot for visual review (convert with PIL on the PC). */
    private fun dump(name: String, f: Frame) {
        val n = sideOf(f)
        val dir = File("build/reports/frames").apply { mkdirs() }
        File(dir, "$name.ppm").writeText(buildString {
            append("P3\n$n $n\n255\n")
            f.forEach { v -> val g = v and 0xFF; append("$g $g $g\n") }
        })
    }
    @Test fun applyBrightnessGain_unityAtDefault_overdriveAtMax_dimmerBelow() {
        val f = Frame(4); f[0] = 0; f[1] = 100; f[2] = 200; f[3] = -1   // -1: ARGB white marker
        assertSame(f, applyBrightnessGain(f, 200))                       // default = identity, no copy
        val full = applyBrightnessGain(f, 255)
        assertEquals(0, full[0])
        assertEquals(127, full[1])                                       // 100 * 255/200
        assertEquals(255, full[2])                                       // authored 200 reaches FULL
        assertEquals(-1, full[3])                                        // markers pass through
        val dim = applyBrightnessGain(f, 100)
        assertEquals(50, dim[1]); assertEquals(100, dim[2])
    }
}
