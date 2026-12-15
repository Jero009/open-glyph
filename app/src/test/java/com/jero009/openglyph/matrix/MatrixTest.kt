package com.jero009.openglyph.matrix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MatrixTest {
    @Test fun clockTwoLine_laysHourOnTopAndMinuteAtBottom() {
        val f = clockTwoLine(13, 10, 42)
        assertEquals(169, f.size)
        // "1" of "10" starts at x=3: only column 4 on row 0, full base on row 4
        assertEquals(255, f[4]); assertEquals(0, f[3]); assertEquals(0, f[0])
        assertEquals(255, f[4 * 13 + 3]); assertEquals(255, f[4 * 13 + 5])
        // "0" of "10" is a ring at x 7..9
        assertEquals(255, f[7]); assertEquals(255, f[9]); assertEquals(0, f[13 + 8])
        // "4" of "42" on row 8 (n-5): 101 at x 3..5
        assertEquals(255, f[8 * 13 + 3]); assertEquals(0, f[8 * 13 + 4]); assertEquals(255, f[8 * 13 + 5])
        // "2" at x 7: row 9 is 001
        assertEquals(255, f[9 * 13 + 9]); assertEquals(0, f[9 * 13 + 7])
        dump("clock_10_42", f)
    }

    @Test fun gradient_growsAlongTheTopRow_andSecondRowIsArgbWhite() {
        val f = gradient(13)
        assertTrue(f[0] < f[6] && f[6] < f[12])
        assertEquals(-1, f[13])
        dump("gradient", f)
    }

    @Test fun cornerL_lightsTopRowAndLeftColumn() {
        val f = cornerL(13)
        assertEquals(255, f[12]); assertEquals(255, f[12 * 13]); assertEquals(0, f[6 * 13 + 6])
        dump("corner_l", f)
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
}
