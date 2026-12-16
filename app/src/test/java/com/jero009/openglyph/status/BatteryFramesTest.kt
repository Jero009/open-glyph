package com.jero009.openglyph.status

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryFramesTest {
    @Test fun percentFrame_showsTwoDigits_insideTheCircle() {
        val f = percentFrame(87)
        assertEquals(169, f.size)
        assertTrue(f.count { it > 0 } >= 10)
        for (p in 0 until 169) if (f[p] > 0) assertTrue(inCircle(13, p % 13, p / 13))
        dump("battery_87", f)
    }

    @Test fun wattageFrame_for10_4Wand1850mA_showsSignDotAbove() {
        val f = wattageFrame(10.4, 1850)
        assertEquals(169, f.size)
        assertTrue("sign dot above missing", f[6 * 13 + 6] > 0)
        assertEquals("no dot below", 0, f[12 * 13 + 6])
        assertTrue("too sparse: ${f.count { it > 0 }}", f.count { it > 0 } >= 20)
        for (p in 0 until 169) if (f[p] > 0) assertTrue(inCircle(13, p % 13, p / 13))
        dump("battery_watts_10_4_1850", f)
    }

    @Test fun wattageFrame_negativeCurrent_showsSignDotBelow() {
        val f = wattageFrame(3.2, -420)
        assertTrue("sign dot below missing", f[12 * 13 + 6] > 0)
        assertEquals("no dot above", 0, f[6 * 13 + 6])
        dump("battery_watts_3_2_discharge", f)
    }
}
