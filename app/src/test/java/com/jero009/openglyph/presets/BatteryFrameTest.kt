package com.jero009.openglyph.presets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** wp:b10-presets: pure battery frame - 37% -> expected ring fraction + digit dots. */
class BatteryFrameTest {

    @Test fun ringPath_isAUniqueClockwiseLoopStartingAtTwelve() {
        val path = BatteryFrame.ringPath(13)
        assertTrue(path.isNotEmpty())
        assertEquals("starts at 12 o'clock", 6 to 1, path.first())
        assertEquals("no duplicate cells", path.size, path.toSet().size)
        // every cell sits on the radius-5 ring
        val pathSet = path.toSet()
        assertTrue(pathSet.containsAll(setOf(11 to 6, 6 to 11, 1 to 6)))   // 3, 6 and 9 o'clock
        // clockwise order: 3 o'clock after the start, 6 o'clock after that
        assertTrue(path.indexOf(11 to 6) < path.indexOf(6 to 11))
        assertTrue(path.indexOf(6 to 11) < path.indexOf(1 to 6))
    }

    @Test fun hundredPercent_lightsTheWholeRing() {
        val ring = BatteryFrame.ringCells(13, 100)
        assertEquals(BatteryFrame.ringPath(13).toSet(), ring)
    }

    @Test fun thirtySevenPercent_lightsAbout37PercentFromTheTop() {
        val lit = BatteryFrame.ringCells(13, 37)
        val path = BatteryFrame.ringPath(13)
        assertEquals("ceil(37% of the path)", (path.size * 37 + 99) / 100, lit.size)
        assertEquals(path.take(lit.size).toSet(), lit)
    }

    @Test fun zeroPercent_emptyRing_andClamping() {
        assertTrue(BatteryFrame.ringCells(13, 0).isEmpty())
        assertEquals(BatteryFrame.ringCells(13, 100), BatteryFrame.ringCells(13, 150))
        assertTrue(BatteryFrame.ringCells(13, -5).isEmpty())
    }

    @Test fun digits_37_drawsTheTwoGlyphs_inTheCentreBand() {
        val digits = BatteryFrame.digitCells(13, 37)
        // '3' = 3+1+2+1+3 = 10 dots, '7' = 3+1+1+1+1 = 7 dots in the 3x5 font
        assertEquals(17, digits.size)
        assertTrue(digits.all { (x, y) -> y >= 4 && y <= 8 && x >= 2 && x <= 10 })
        assertTrue("digits must not touch the ring", digits.none { it in BatteryFrame.ringCells(13, 100) })
    }

    @Test fun frame_litDotsAreRingPlusDigits() {
        val f = BatteryFrame.batteryFrame(13, 37)
        assertEquals(BatteryFrame.ringCells(13, 37).size + 17, f.count { it > 0 })
    }

    @Test fun zeroAndHundred_framesRender() {
        assertEquals(BatteryFrame.ringCells(13, 100).toSet().union(BatteryFrame.digitCells(13, 100).toSet()).size,
            BatteryFrame.batteryFrame(13, 100).count { it > 0 })   // full ring + "100" digits, overlap-tolerant
        assertEquals(BatteryFrame.digitCells(13, 0).toSet().size,
            BatteryFrame.batteryFrame(13, 0).count { it > 0 })     // empty ring, digits "0" only
    }

    @Test fun digitCount_tracksTheGlyphFont() {
        // "0" (font 111/101/101/101/111 = 3+2+2+2+3 = 12) vs "37" (17)
        assertEquals(12, BatteryFrame.digitCells(13, 0).size)
        assertEquals(17, BatteryFrame.digitCells(13, 37).size)
    }
}
