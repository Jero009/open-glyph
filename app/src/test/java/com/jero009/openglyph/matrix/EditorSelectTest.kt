package com.jero009.openglyph.matrix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-B12 selection flood fills on synthetic frames (pure, JVM only). */
class EditorSelectTest {
    companion object {
        // Two blobs: a 2x2 bright block (255) at (4..5, 4..5) and a dim dot (128) at (8, 6),
        // joined by nothing. Row 0 is outside the circle - the flood fills never cross there.
        fun frame(): Frame {
            val f = cleared()
            for (y in 4..5) for (x in 4..5) f[y * 13 + x] = 255
            f[6 * 13 + 8] = 128
            return f
        }
    }

    @Test fun connectedShape_picksOnlyTheSameBrightnessConnectedRegion() {
        val sel = floodShape(frame(), 13, 4, 4)
        assertEquals(setOf(4 + 4 * 13, 5 + 4 * 13, 4 + 5 * 13, 5 + 5 * 13), sel)
    }

    @Test fun connectedShape_stopsAtDifferentTone() {
        val f = frame()
        f[5 * 13 + 5] = 100   // one corner dot dimmed: the flood splits around it
        val sel = floodShape(f, 13, 4, 4)
        assertTrue(5 + 5 * 13 !in sel)                       // the dimmed corner is out
        assertTrue(4 + 4 * 13 in sel && 5 + 4 * 13 in sel && 4 + 5 * 13 in sel)
    }

    @Test fun connectedShape_onADarkDot_selectsConnectedDarkDots() {
        val sel = floodShape(cleared(), 13, 6, 6)
        assertTrue(sel.isNotEmpty())
        // every picked dot is dark and inside the circle
        val f = cleared()
        assertTrue(sel.all { (f[it] == 0) && inCircle(13, it % 13, it / 13) })
    }

    @Test fun tone_picksEveryDotOfTheSeedTone_whateverTheShape() {
        val sel = floodTone(frame(), 13, 4, 4)
        assertEquals(setOf(4 + 4 * 13, 5 + 4 * 13, 4 + 5 * 13, 5 + 5 * 13), sel)
        val selDim = floodTone(frame(), 13, 8, 6)
        assertEquals(setOf(8 + 6 * 13), selDim)
    }

    @Test fun tone_and_shape_agreeOnAUniformFrame() {
        val f = cleared(); f[6 * 13 + 6] = 255
        assertEquals(floodTone(f, 13, 6, 6), floodShape(f, 13, 6, 6))
    }

    @Test fun floodFills_ignoreDotsOutsideTheRoundWindow() {
        val sel = floodTone(cleared(), 13, 0, 0)   // seed itself is outside: nothing picked
        assertEquals(emptySet<Int>(), sel)
    }

    @Test fun move_shiftsTheSelection_insideTheWindow() {
        val f = frame()
        val sel = floodShape(f, 13, 4, 4)
        val moved = moved(f, 13, sel, 1, 0)
        assertEquals(255, moved[4 * 13 + 5]); assertEquals(255, moved[5 * 13 + 6])
        assertEquals(0, moved[4 * 13 + 4])     // source cleared on MOVE
    }

    @Test fun copy_keepsTheSource() {
        val f = frame()
        val sel = floodShape(f, 13, 4, 4)
        val copied = copied(f, 13, sel, 1, 0)
        assertEquals(255, copied[4 * 13 + 4])  // source intact
        assertEquals(255, copied[4 * 13 + 5])
    }

    @Test fun dropOutside_reportsSelectionsThatWouldFallOutOfTheRoundWindow() {
        val f = frame()
        val sel = floodShape(f, 13, 4, 4)
        assertEquals(emptySet<Int>(), droppedOutside(sel, 13, 1, 0))
        // shifting a far-right dot 5 right pushes it out of the circle
        val single = setOf(8 + 6 * 13)
        assertTrue(droppedOutside(single, 13, 5, 0).contains(8 + 6 * 13))
    }
}
