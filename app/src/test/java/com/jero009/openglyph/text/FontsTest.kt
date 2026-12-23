package com.jero009.openglyph.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Font tables: full charset, fixed cells, bit rows, non-empty glyphs (space may be blank). */
class FontsTest {
    private val charset: List<Char> =
        ('A'..'Z').toList() + ('0'..'9').toList() + ".,:!?'-/()%{}".toList() + listOf(' ')

    private fun checkFont(label: String, f: Font) {
        assertEquals("charset for $label", charset.sorted(), f.glyphs.keys.sorted())
        for ((c, rows) in f.glyphs) {
            assertEquals("cell height for '$c'", f.cellH, rows.size)
            for (row in rows) {
                assertEquals("cell width for '$c'", f.cellW, row.length)
                assertTrue("bits only in '$c'", row.all { it == '0' || it == '1' })
            }
            if (c != ' ') assertTrue("'$c' must have lit dots", rows.any { r -> r.any { it == '1' } })
        }
    }

    @Test fun `pixel font covers letters digits punctuation and space`() = checkFont("PIXEL", PIXEL)

    @Test fun `dot font covers letters digits punctuation and space`() = checkFont("DOT", DOT)

    @Test fun `cell sizes are 3x5 pixel and 5x7 dot`() {
        assertEquals(3, PIXEL.cellW); assertEquals(5, PIXEL.cellH)
        assertEquals(5, DOT.cellW); assertEquals(7, DOT.cellH)
    }

    @Test fun `pixel digits keep the existing Matrix 3x5 style`() {
        // Copied from FONT in matrix/Matrix.kt: the text module must not drift from the clock.
        val digits = mapOf(
            '0' to listOf("111", "101", "101", "101", "111"),
            '1' to listOf("010", "110", "010", "010", "111"),
            '2' to listOf("111", "001", "111", "100", "111"),
            '3' to listOf("111", "001", "011", "001", "111"),
            '4' to listOf("101", "101", "111", "001", "001"),
            '5' to listOf("111", "100", "111", "001", "111"),
            '6' to listOf("111", "100", "111", "101", "111"),
            '7' to listOf("111", "001", "001", "001", "001"),
            '8' to listOf("111", "101", "111", "101", "111"),
            '9' to listOf("111", "101", "111", "001", "111"),
        )
        for ((c, rows) in digits) assertEquals("digit $c", rows, PIXEL.glyphs[c])
    }

    /** Full alphabet strip as a rectangular frame, for the PPM eyeball dumps below. */
    private fun strip(s: String, f: Font): Pair<IntArray, Int> {
        val w = f.advance(s)
        val px = IntArray(w * f.cellH)
        f.drawInto(px, w, s, 0, 0)
        return px to w
    }

    /** PPM snapshot for visual review (convert with PIL on the PC; same as the GIF import dumps). */
    private fun dump(name: String, px: IntArray, w: Int, h: Int) {
        val dir = File("build/reports/frames").apply { mkdirs() }
        File(dir, "$name.ppm").writeText(buildString {
            append("P3\n$w $h\n255\n")
            px.forEach { v -> val g = v and 0xFF; append("$g $g $g\n") }
        })
    }

    @Test fun `dumps full glyph strips as PPM for eyeballing`() {
        val s = "GLYPH 12:34 ABCDEFGHIJKLMNOPQRSTUVWXYZ 0123456789 .,:!? '-/()%{}"
        val (pixel, pw) = strip(s, PIXEL)
        dump("text_table_pixel", pixel, pw, PIXEL.cellH)
        val (dot, dw) = strip(s, DOT)
        dump("text_table_dot", dot, dw, DOT.cellH)
        assertTrue(pixel.any { it != 0 } && dot.any { it != 0 })
    }
}
