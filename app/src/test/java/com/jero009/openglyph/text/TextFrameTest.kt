package com.jero009.openglyph.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Static compose: 16-char cap, centring, round-window mask; template substitution. */
class TextFrameTest {
    private val n = 13

    @Test fun `compose accepts up to 16 chars and rejects longer`() {
        assertNotNull(compose("ABCDEFGHIJKLMNOP", PIXEL, n))
        assertNull("17 chars must go to scroll instead", compose("ABCDEFGHIJKLMNOPQ", PIXEL, n))
    }

    @Test fun `compose rejects empty and inkless text`() {
        assertNull(compose("", PIXEL, n))
        assertNull("spaces only: nothing lit", compose("   ", PIXEL, n))
        assertNull("unknown chars only", compose("$$$", PIXEL, n))
    }

    @Test fun `compose centres short text`() {
        val f = compose("HI", PIXEL, n)!!
        // H spans x = (13-7)/2 = 3..5, rows y0 = (13-5)/2 = 4..8; row 2 is the full crossbar
        for (x in 3..5) assertEquals("H crossbar col $x", 255, f[6 * n + x])
        assertEquals("H left stem", 255, f[4 * n + 3])
        assertEquals("between the stems stays dark", 0, f[4 * n + 4])
        assertEquals("left margin stays dark", 0, f[4 * n + 2])
        assertEquals("round corner stays dark", 0, f[0])
    }

    @Test fun `compose dot font static text is masked to the circle`() {
        val f = compose("85%", DOT, n)!!
        assertEquals(169, f.size)
        assertTrue(f.any { it != 0 })
    }

    @Test fun `substitute fills sender and time`() {
        assertEquals("HERMES 12:34", substitute("{sender} {time}", "HERMES", 85, "12:34"))
    }

    @Test fun `substitute battery includes the percent sign`() {
        assertEquals("85%", substitute("%battery", "", 85, ""))
    }

    @Test fun `substitute fills a combined template`() {
        assertEquals("HERMES 85% 12:34", substitute("{sender} %battery {time}", "HERMES", 85, "12:34"))
    }

    @Test fun `substitute inserts values verbatim in one pass`() {
        // {sender} runs first, so a placeholder inside a value must not fire again
        assertEquals("A{time}B", substitute("{sender}", "A{time}B", 85, "12:34"))
        assertEquals("%battery says hi", substitute("{sender} says hi", "%battery", 85, "12:34"))
    }

    @Test fun `empty substitution result is null`() {
        assertNull(substitute("", "HERMES", 85, "12:34"))
        assertNull("unfilled sender leaves nothing", substitute("{sender}", "", 85, "12:34"))
    }

    /** PPM snapshot for visual review (convert with PIL on the PC; same as the GIF import dumps). */
    private fun dump(name: String, px: IntArray) {
        val w = com.jero009.openglyph.matrix.sideOf(px)
        val dir = File("build/reports/frames").apply { mkdirs() }
        File(dir, "$name.ppm").writeText(buildString {
            append("P3\n$w $w\n255\n")
            px.forEach { v -> val g = v and 0xFF; append("$g $g $g\n") }
        })
    }

    @Test fun `dumps compose snapshots as PPM for eyeballing`() {
        dump("text_glyph1234_pixel", compose("GLYPH 12:34", PIXEL, n)!!)
        dump("text_glyph1234_dot", compose("GLYPH 12:34", DOT, n)!!)
        dump("text_hermes_pixel", compose("HERMES", PIXEL, n)!!)
        dump("text_hermes_dot", compose("HERMES", DOT, n)!!)
        dump("text_battery_pixel", compose("85%", PIXEL, n)!!)
        dump("text_battery_dot", compose("85%", DOT, n)!!)
        assertTrue(File("build/reports/frames").listFiles().isNotEmpty())
    }
}
