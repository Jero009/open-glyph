package com.jero009.openglyph.status

import com.jero009.openglyph.data.VolumeStyle
import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bug hunt: volumeFrame + boundaryRing edge cases. */
class BughuntVolumeEdgeTest {
    private fun lit(f: IntArray) = f.count { it > 0 }

    @Test fun `zero max falls back to the level zero dot instead of dividing by zero`() {
        for (max in listOf(0, -1)) for (style in VolumeStyle.entries) {
            val f = volumeFrame(style, 5, max)
            assertEquals("$style with max $max must render the level-0 dot, not garbage", 1, lit(f))
            assertEquals("$style with max $max", 120, f[6 * 13 + 6])
        }
    }

    @Test fun levelAboveMaxClampsToFull() {
        for (style in VolumeStyle.entries)
            assertTrue(volumeFrame(style, 500, 100).contentEquals(volumeFrame(style, 100, 100)))
    }

    @Test fun maxOfOneFullAndEmpty() {
        for (style in listOf(VolumeStyle.BAR, VolumeStyle.RING, VolumeStyle.NUMBER)) {
            assertEquals("$style", 1, lit(volumeFrame(style, 0, 1)))
            assertTrue("$style full", lit(volumeFrame(style, 1, 1)) >= 10)
        }
    }

    @Test fun ringArcGrowsMonotonically() {
        var last = 0
        for (lvl in listOf(10, 30, 50, 70, 90)) {
            val c = lit(volumeFrame(VolumeStyle.RING, lvl, 100))
            assertTrue("$lvl: $c after $last", c > last)
            last = c
        }
    }

    @Test fun barAtLowestLevelShowsOnlyTheCaps() {
        val f = volumeFrame(VolumeStyle.BAR, 1, 100)
        assertEquals(2, lit(f))
        assertEquals(120, f[6 * 13 + 1]); assertEquals(120, f[6 * 13 + 11])
    }

    @Test fun numberRoundsToFamiliarPercentages() {
        val third = volumeFrame(VolumeStyle.NUMBER, 1, 3)
        assertTrue(third[4 * 13 + 3] > 0); assertTrue(third[4 * 13 + 5] > 0)   // "33"
        val twoThirds = volumeFrame(VolumeStyle.NUMBER, 2, 3)
        assertTrue(twoThirds[4 * 13 + 3] > 0); assertTrue(twoThirds[4 * 13 + 5] > 0)   // "67" shares the "6"
        assertTrue(twoThirds[4 * 13 + 9] > 0)
    }

    @Test fun numberAt100SpansElevenColumnsCentred() {
        val f = volumeFrame(VolumeStyle.NUMBER, 100, 100)
        val cols = (0 until 13).filter { x -> (0 until 13).any { y -> f[y * 13 + x] > 0 } }
        assertEquals(1, cols.first()); assertEquals(11, cols.last())
    }

    @Test fun boundaryRingIsOrderedClockwiseFromTheTop() {
        val ring = boundaryRing(13)
        assertTrue("ring too small: ${ring.size}", ring.size > 30)
        val first = ring.first()
        assertTrue("first boundary pixel near the top", first.third == 0.0 && first.second < 2)
        for (i in 1 until ring.size) assertTrue("angles must ascend", ring[i].third >= ring[i - 1].third)
        for ((x, y, _) in ring) assertTrue(inCircle(13, x, y))
    }

    @Test fun ringAt50CoversRightHalfButNotTheLeft() {
        val f = volumeFrame(VolumeStyle.RING, 50, 100)
        assertTrue(f[6 * 13 + 12] > 0)   // right
        assertFalse("left must still be dark at 50%", f[6 * 13 + 0] > 0)
    }
}
