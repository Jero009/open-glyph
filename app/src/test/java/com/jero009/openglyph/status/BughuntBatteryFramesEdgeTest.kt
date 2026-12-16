package com.jero009.openglyph.status

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bug hunt: percentFrame + wattageFrame edge cases. */
class BughuntBatteryFramesEdgeTest {
    private fun lit(f: IntArray) = f.count { it > 0 }

    @Test fun `percent frame at 100 renders three centred digits fully inside the grid`() {
        val f = percentFrame(100)
        val cols = (0 until 13).filter { x -> (0 until 13).any { y -> f[y * 13 + x] > 0 } }
        assertEquals("\"100\" is 11 wide: it must centre at x=1 like the NUMBER style", 1, cols.first())
        assertEquals("last digit must not hang into the clipped edge", 11, cols.last())
        assertEquals("left stroke of the leading 1", 255, f[8 * 13 + 1])
    }

    @Test fun percentFrameZeroNineAndNinetyNine() {
        for (p in listOf(0, 7, 99)) {
            val f = percentFrame(p)
            assertEquals(169, f.size)
            assertTrue("p=$p too sparse ${lit(f)}", lit(f) >= 10)
            for (i in f.indices) if (f[i] > 0) assertTrue("p=$p @${i % 13},${i / 13}", inCircle(13, i % 13, i / 13))
        }
        assertTrue(percentFrame(0).count { it > 0 } >= 10)   // "00"
    }

    @Test fun percentFrameClampsOutOfRangeValues() {
        assertTrue(percentFrame(-5).contentEquals(percentFrame(0)))
        assertTrue(percentFrame(250).contentEquals(percentFrame(100)))
    }

    @Test fun wattageZeroShowsADotAboveAndZeroDigits() {
        val f = wattageFrame(0.0, 0)
        assertTrue("sign dot above missing", f[6 * 13 + 6] > 0)
        assertEquals("no dot below", 0, f[12 * 13 + 6])
        assertTrue("mA digit missing", f[7 * 13 + 6] > 0)   // "0" at centre
    }

    @Test fun wattageZeroCurrentStillCountsAsCharging() {
        val f = wattageFrame(5.0, 0)
        assertTrue(f[6 * 13 + 6] > 0); assertEquals(0, f[12 * 13 + 6])
    }

    @Test fun wattageNegativeCurrentDotsBelow() {
        val f = wattageFrame(3.2, -1)
        assertTrue(f[12 * 13 + 6] > 0); assertEquals(0, f[6 * 13 + 6])
        assertTrue("abs() of mA must drop the sign from the digits", f[7 * 13 + 6] > 0)   // "1"
    }

    @Test fun wattageHugeValuesDoNotCrashAndStayOnGrid() {
        for (w in listOf(0.04, 12.5, 99.99, 1234.5)) for (mA in listOf(1, 420, 9_999_999, -9_999_999)) {
            val f = wattageFrame(w, mA)
            assertEquals("w=$w mA=$mA", 169, f.size)
            for (i in f.indices) if (f[i] > 0) assertTrue("w=$w mA=$mA @${i % 13},${i / 13}", inCircle(13, i % 13, i / 13))
        }
    }

    @Test fun wattageTwoDigitMilliampsAreCentred() {
        val f = wattageFrame(12.5, 42)
        assertTrue(f[7 * 13 + 3] > 0)   // "4" starts at x=3
        assertTrue(f[7 * 13 + 7] > 0)   // "2" starts at x=7
    }
}
