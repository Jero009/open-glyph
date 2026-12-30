package com.jero009.openglyph.matrix

import org.junit.Assert.assertSame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** v2 editor core: toggle, invert, circle mask, bits round-trip (pure, JVM only). */
class EditorLogicTest {

    @Test fun previewFpsDerivesFromDurations() {
        assertEquals(10, previewFpsFor(listOf(100, 100, 100)))      // avg 100 ms -> 10 fps
        assertEquals(30, previewFpsFor(listOf(1, 1)))               // clamped high
        assertEquals(1,  previewFpsFor(listOf(5000)))               // clamped low
        assertEquals(12, previewFpsFor(emptyList()))                // legacy default
    }
    companion object {
        // A heart inside the central 9x9 safe zone; exactly 13 rows of 13.
        private val HEART_BITS = listOf(
            ".............",
            ".............",
            "...11...11...",
            "..1111.1111..",
            "..111111111..",
            "..111111111..",
            "...1111111...",
            "....11111....",
            ".....111.....",
            "......1......",
            ".............",
            ".............",
            ".............",
        ).joinToString("")
    }

    @Test fun toggled_flipsDotsInsideTheCircle_only() {
        var f = cleared()
        f = toggled(f, 13, 6, 6)
        assertEquals(WHITE, f[6 * 13 + 6])
        f = toggled(f, 13, 6, 6)
        assertEquals(0, f[6 * 13 + 6])
        // corner dots are outside the round window: taps there never change the frame
        f = toggled(f, 13, 0, 0)
        assertEquals(0, f[0])
        f = toggled(f, 13, 0, 0)
        assertEquals(0, f[0])
        // edge middles are inside the window
        f = toggled(f, 13, 6, 0)
        assertEquals(WHITE, f[6])
    }

    @Test fun toggled_returnsACopy_theInputStaysUntouched() {
        val base = cleared()
        val next = toggled(base, 13, 6, 6)
        assertEquals(0, base[6 * 13 + 6])
        assertEquals(WHITE, next[6 * 13 + 6])
    }

    @Test fun inverted_flipsInsideTheCircle_andKeepsCornersDark() {
        val f = toggled(toggled(cleared(), 13, 6, 6), 13, 3, 3)
        val g = inverted(f)
        assertEquals(0, g[6 * 13 + 6])
        assertEquals(0, g[3 * 13 + 3])
        assertEquals(WHITE, g[5 * 13 + 5])
        for (p in g.indices) if (g[p] > 0) assertTrue("lit outside circle at ${p % 13},${p / 13}", inCircle(13, p % 13, p / 13))
        // invert twice is the original
        assertTrue(inverted(inverted(f)).contentEquals(f))
    }

    @Test fun cleared_isAnEmpty13x13() {
        assertEquals(169, cleared().size)
        assertEquals(0, cleared().count { it != 0 })
    }

    @Test fun frameOf_and_bitsOf_roundTrip() {
        assertEquals(169, frameOf(HEART_BITS).size)
        assertEquals(HEART_BITS.replace(".", "0"), bitsOf(frameOf(HEART_BITS)))
        // values above 50% count as lit
        val f = Frame(169) { if (it == 6 * 13 + 6) 128 else 0 }
        assertEquals('1', bitsOf(f)[6 * 13 + 6])
    }

    @Test fun dumps() {
        val heart = frameOf(HEART_BITS)
        dump("editor_empty", cleared())
        dump("editor_heart", heart)
        dump("editor_heart_inverted", inverted(heart))
        dump("editor_heart_one_dot_off", toggled(heart, 13, 6, 9))
    }

    /** PPM snapshot for visual review (same format as MatrixTest.dump; convert with PIL on the PC). */
    private fun dump(name: String, f: Frame) {
        val n = sideOf(f)
        val dir = File("build/reports/frames").apply { mkdirs() }
        File(dir, "$name.ppm").writeText(buildString {
            append("P3\n$n $n\n255\n")
            f.forEach { v -> val g = v and 0xFF; append("$g $g $g\n") }
        })
    }
    @Test fun normalizeToFull_liftsTheBrightestDotTo255_andKeepsRatios() {
        val dim = Frame(169)
        dim[66] = 100
        dim[68] = 50
        val out = normalizeToFull(listOf(dim))
        assertEquals(255, out[0][66])
        assertEquals(127, out[0][68])   // 50 * 255/100 keeps its ratio to the brightest dot
        assertEquals(0, out[0][0])
        // already-full and empty inputs pass through untouched
        val full = Frame(169) { if (it == 84) 255 else 0 }
        assertSame(full, normalizeToFull(listOf(full))[0])
        assertTrue(normalizeToFull(emptyList()).isEmpty())
    }
}
