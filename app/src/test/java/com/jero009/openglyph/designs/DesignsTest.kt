package com.jero009.openglyph.designs

import com.jero009.openglyph.matrix.clockTwoLine
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.matrix.sideOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDateTime

class DesignsTest {
    private val now = LocalDateTime.of(2026, 12, 15, 10, 42)   // a Tuesday

    @Test fun everyDesign_returnsFullFrame_withLitPixelsOnlyInsideTheCircle() {
        for (d in Designs.all) for (f in 0 until d.frames) {
            val fr = d.render(13, f, now)
            assertEquals("${d.id} frame size", 169, fr.size)
            for (i in fr.indices) if (fr[i] > 0)
                assertTrue("${d.id} frame $f pixel $i outside the circle", inCircle(13, i % 13, i / 13))
        }
    }

    @Test fun bold_isTheExistingClockTwoLine() {
        val f = Designs.byId("bold")!!.render(13, 0, now)
        assertTrue(f.contentEquals(clockTwoLine(13, 10, 42)))
        // digit pixels of "42": "4" starts at x=3 on row 7
        assertEquals(255, f[7 * 13 + 3]); assertEquals(0, f[7 * 13 + 4]); assertEquals(255, f[7 * 13 + 5])
    }

    @Test fun classic_threeOClockLightsBothHands_andTickMarks() {
        val f = Designs.byId("classic")!!.render(13, 0, LocalDateTime.of(2026, 12, 15, 3, 0))
        val c = 6
        for (i in 1..3) assertEquals("hour hand east", 255, f[c * 13 + c + i])
        for (i in 1..4) assertEquals("minute hand up", 255, f[(c - i) * 13 + c])
        assertEquals(120, f[c])                       // centre dot dimmed by the hand
        assertEquals(120, f[0 * 13 + c]); assertEquals(120, f[6 * 13 + 12])   // tick marks
        dump("design_classic_300", f)
    }

    @Test fun retro_lcd_showsSeparatorLine_andWeekdayDots() {
        val f = Designs.byId("retro_lcd")!!.render(13, 0, now)
        // separator at the middle row centre (dim so it does not merge with the digits)
        assertEquals(120, f[6 * 13 + 5]); assertEquals(120, f[6 * 13 + 6]); assertEquals(120, f[6 * 13 + 7])
        assertEquals(255, f[7 * 13 + 3]); assertEquals(0, f[7 * 13 + 4])   // digits present
        // Tuesday: T = 11010 on the left end, U = 00111 on the right end
        assertEquals(DayOfWeek.TUESDAY, now.dayOfWeek)
        assertEquals(255, f[6 * 13 + 0]); assertEquals(255, f[6 * 13 + 1]); assertEquals(0, f[6 * 13 + 2])
        assertEquals(255, f[6 * 13 + 3]); assertEquals(0, f[6 * 13 + 4])
        assertEquals(0, f[6 * 13 + 8]); assertEquals(255, f[6 * 13 + 10])
        assertEquals(255, f[6 * 13 + 12])
    }

    @Test fun animations_changeAcrossTicks() {
        for (d in Designs.all.filter { it.frames > 1 }) {
            val a = d.render(13, 0, now)
            val b = d.render(13, 1, now)
            assertFalse("${d.id} is static", a.contentEquals(b))
        }
    }

    @Test fun clocks_renderDifferentTimesDifferently() {
        val a = Designs.byId("bold")!!.render(13, 0, LocalDateTime.of(2026, 12, 15, 0, 5))
        val b = Designs.byId("bold")!!.render(13, 0, now)
        assertFalse(a.contentEquals(b))
    }

    @Test fun everyDesignAndFrame_isDumpedToPpm() {
        for (d in Designs.all) for (f in 0 until d.frames)
            dump("design_${d.id}_f$f", d.render(13, f, now))
    }

    /** PPM snapshot for visual review (convert with PIL on the PC). */
    private fun dump(name: String, f: IntArray) {
        val n = sideOf(f)
        val dir = File("build/reports/frames").apply { mkdirs() }
        File(dir, "$name.ppm").writeText(buildString {
            append("P3\n$n $n\n255\n")
            f.forEach { v -> val g = v and 0xFF; append("$g $g $g\n") }
        })
    }
}
