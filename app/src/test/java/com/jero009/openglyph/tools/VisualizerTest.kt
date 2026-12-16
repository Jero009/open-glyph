package com.jero009.openglyph.tools

import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.tools.visualizer.VIS_BANDS
import com.jero009.openglyph.tools.visualizer.bands
import com.jero009.openglyph.tools.visualizer.goertzel
import com.jero009.openglyph.tools.visualizer.level
import com.jero009.openglyph.tools.visualizer.visualizerFrame
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualizerTest {
    private fun sine(freq: Int, count: Int = 2048, rate: Int = 22050) =
        ShortArray(count) { i -> (12000 * sin(2 * PI * freq * i / rate)).toInt().toShort() }

    @Test fun goertzelFindsItsFrequency() {
        val s = sine(200)
        val on = goertzel(s, 200, 22050)
        val off = goertzel(s, 3000, 22050)
        assertTrue("on $on off $off", on > 10 * off)
        assertTrue(on > 1e6)
    }

    @Test fun bandsPeakAtTheRightBin_andSumToLevels() {
        val b = bands(sine(200))
        assertEquals(VIS_BANDS, b.size)
        assertTrue("band0 ${b[0]} band4 ${b[4]}", b[0] > b[4])
        for (v in b) assertTrue(v in 0..255)
        // silence is dark
        for (v in bands(ShortArray(2048))) assertEquals(0, v)
    }

    @Test fun levelScalesMonotonically_andClamps() {
        assertTrue(level(0.0) == 0)
        assertTrue(level(10.0) < level(1000.0))
        assertEquals(0, level(1.0))
        for (i in 0..30) assertEquals(255, level(1e14))
    }

    private fun lit(f: IntArray) = f.count { it > 0 }

    @Test fun stylesRenderInsideTheCircle() {
        val levels = intArrayOf(255, 200, 150, 100, 80, 60, 30, 10)
        for (style in listOf("bars", "eq", "pulse", "radial", "wave", "unknown-style")) {
            val f = visualizerFrame(style, levels, tick = 2)
            assertEquals(169, f.size)
            for (i in f.indices) if (f[i] > 0) assertTrue("$style @${i % 13},${i / 13}", inCircle(13, i % 13, i / 13))
        }
    }

    @Test fun barsGrowWithLevel() {
        val quiet = visualizerFrame("bars", IntArray(VIS_BANDS) { 30 })
        val loud = visualizerFrame("bars", IntArray(VIS_BANDS) { 255 })
        assertTrue("quiet ${lit(quiet)} loud ${lit(loud)}", lit(quiet) < lit(loud))
        assertEquals(0, lit(visualizerFrame("bars", IntArray(VIS_BANDS) { 0 })))
    }

    @Test fun pulseFollowsBass() {
        val soft = visualizerFrame("pulse", intArrayOf(0, 255, 255, 255, 255, 255, 255, 255))
        val loud = visualizerFrame("pulse", intArrayOf(255, 0, 0, 0, 0, 0, 0, 0))
        assertTrue("soft ${lit(soft)} loud ${lit(loud)}", lit(loud) > lit(soft))
    }

    @Test fun eqIsMirroredAroundTheMiddleRow() {
        val f = visualizerFrame("eq", intArrayOf(255, 0, 0, 0, 0, 0, 0, 0))
        for (d in 0..4) {
            assertEquals("up $d", 255, f[(6 - d) * 13 + 2])
            assertEquals("down $d", 255, f[(6 + d) * 13 + 2])
        }
    }

    @Test fun waveMovesWithTick() {
        val levels = intArrayOf(255, 128, 255, 128, 255, 128, 255, 128)
        assertTrue(lit(visualizerFrame("wave", levels, 0)) > 0)
        val t0 = visualizerFrame("wave", levels, 0).toList()
        val t3 = visualizerFrame("wave", levels, 3).toList()
        assertTrue("wave animates", t0 != t3)
    }

    @Test fun dumps() {
        val levels = intArrayOf(255, 210, 150, 120, 90, 60, 30, 10)
        dump("visualizer_bars", visualizerFrame("bars", levels))
        dump("visualizer_eq", visualizerFrame("eq", levels))
        dump("visualizer_pulse", visualizerFrame("pulse", intArrayOf(220, 0, 0, 0, 0, 0, 0, 0)))
        dump("visualizer_radial", visualizerFrame("radial", levels))
        dump("visualizer_wave", visualizerFrame("wave", levels, 2))
    }
}
