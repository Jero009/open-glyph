package com.jero009.openglyph.tools

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.tools.visualizer.PEAK_DECAY_PER_TICK
import com.jero009.openglyph.tools.visualizer.PEAK_FLOOR
import com.jero009.openglyph.tools.visualizer.PeakNormalizer
import com.jero009.openglyph.tools.visualizer.VIS_BANDS
import com.jero009.openglyph.tools.visualizer.bands
import com.jero009.openglyph.tools.visualizer.customFrame
import com.jero009.openglyph.tools.visualizer.customFrameIndex
import com.jero009.openglyph.tools.visualizer.goertzel
import com.jero009.openglyph.tools.visualizer.level
import com.jero009.openglyph.tools.visualizer.visualizerFrame
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    // ---- v2.2.1 custom animated glyph style ----

    /** Three distinct frames: dot, mid ring, outer ring. */
    private fun ring(radius: Int): Frame = Grid(13).apply {
        for (a in 0 until 60) {
            val t = 2 * PI * a / 60
            set((6.0 + radius * cos(t)).toInt(), (6.0 + radius * sin(t)).toInt())
        }
    }.frame()

    private val animated = listOf(Grid(13).apply { set(6, 6) }.frame(), ring(2), ring(4))

    @Test fun customFrameIndexFollowsTheLevelAcrossTheFrames() {
        assertEquals(0, customFrameIndex(3, 0))
        assertEquals(2, customFrameIndex(3, 255))
        assertEquals(1, customFrameIndex(3, 128))   // round(128/255*2) = 1
        assertEquals(0, customFrameIndex(3, 60))
        assertEquals(0, customFrameIndex(1, 255))   // single frame: always 0
        assertEquals(1, customFrameIndex(2, 128))
    }

    @Test fun customFramePicksTheFrameTheLevelSelects() {
        val f0 = animated[0].toList(); val f1 = animated[1].toList(); val f2 = animated[2].toList()
        assertEquals(f0, customFrame(animated, 0)!!.toList())
        assertEquals(f1, customFrame(animated, 128)!!.toList())
        assertEquals(f2, customFrame(animated, 255)!!.toList())
        assertNull(customFrame(emptyList(), 128))
    }

    @Test fun singleFrameGlyphPulsesBrightnessWithAFloor() {
        val glyph = listOf(Frame(169) { if (it == 6 * 13 + 6) 255 else if (it == 6 * 13 + 7) 40 else 0 })
        val dark = customFrame(glyph, 0)!!
        assertEquals(20, dark[6 * 13 + 6])   // floor: never fully disappears
        assertEquals(20, dark[6 * 13 + 7])
        assertEquals(0, dark[0])
        assertEquals(128, customFrame(glyph, 128)!![6 * 13 + 6])
        assertEquals(255, customFrame(glyph, 255)!![6 * 13 + 6])
        assertEquals(40, customFrame(glyph, 255)!![6 * 13 + 7])
        assertEquals(0, customFrame(glyph, 255)!![0])   // unlit pixels stay dark
    }

    // ---- v2.3.4 rolling-peak normalization: the mic-mode custom frame range fix ----

    /** A plausible mic sweep under music: beats attack to ~110-120 and decay to near-silence. */
    private val micSweep = listOf(0, 45, 110, 90, 70, 55, 40, 30, 20, 12, 0, 60, 95, 120, 85, 65, 45, 25, 10, 0)

    @Test fun customFramesAllReachableUnderAPlausibleMicSweep() {
        val p = PeakNormalizer()
        val raw = micSweep.map { customFrameIndex(8, it) }.toSet()
        val norm = micSweep.map { customFrameIndex(8, p.update(it)) }.toSet()
        // the bug: raw mic levels sit in the bottom of 0..255, an 8-frame glyph never gets past
        // its first frames (Jerneh's imported 8-frame GIF showed only ~2)
        assertTrue("raw sweep stuck at $raw", raw.max()!! <= 3)
        // the fix: the rolling peak rescales the same sweep so every frame index 0..7 appears
        assertEquals((0..7).toSet(), norm)
    }

    @Test fun theNormalizedSweepServesAllEightGlyphFramesByContent() {
        // eight distinct frames, like an imported 8-frame GIF: one lit dot marching across the grid
        val frames = (0 until 8).map { i -> Frame(169) { if (it == i * 21) 255 else 0 } }
        val p = PeakNormalizer()
        val served = micSweep.map { customFrame(frames, p.update(it))!!.toList() }.toSet()
        assertEquals(frames.map { it.toList() }.toSet(), served)
    }

    @Test fun peakJumpsToAMaximumAndDecaysPerTick() {
        val p = PeakNormalizer()
        p.update(200)
        assertEquals(200.0, p.peak, 1e-9)
        assertEquals(0, p.update(0))
        assertEquals(200.0 * PEAK_DECAY_PER_TICK, p.peak, 1e-9)   // one silent tick decays the peak
        assertEquals(255, p.update(200))                          // the same loud level is still full
        assertEquals(200.0, p.peak, 1e-9)
    }

    @Test fun peakDecaysExponentiallyToTheFloorOverLongSilence() {
        val p = PeakNormalizer()
        p.update(255)
        repeat(200) { p.update(0) }
        assertEquals(PEAK_FLOOR, p.peak, 1e-6)
        assertEquals(0, p.update(0))                               // silence always maps to 0
    }

    @Test fun afterSilenceAMidLevelSweepsHighNotJustTheBottomFrames() {
        val p = PeakNormalizer()
        repeat(100) { p.update(0) }
        val idx = customFrameIndex(8, p.update(60))               // 60 against the floor peak
        assertTrue("stuck low at $idx", idx >= 5)
    }

    @Test fun updateClampsItsInputAndResetRestartsTheStatistics() {
        val p = PeakNormalizer()
        assertEquals(0, p.update(-50))
        assertEquals(255, p.update(300))
        assertEquals(255.0, p.peak, 1e-9)
        p.reset()
        assertEquals(PEAK_FLOOR, p.peak, 1e-9)
        assertEquals(255, p.update(255))
    }

    @Test fun normalizerIsDeterministicInItsTickSequence() {
        val a = PeakNormalizer(); val b = PeakNormalizer()
        val sweep = listOf(3, 90, 12, 140, 70, 0, 55, 200)
        assertEquals(sweep.map { a.update(it) }, sweep.map { b.update(it) })
    }

    @Test fun dumps() {
        val levels = intArrayOf(255, 210, 150, 120, 90, 60, 30, 10)
        dump("visualizer_bars", visualizerFrame("bars", levels))
        dump("visualizer_eq", visualizerFrame("eq", levels))
        dump("visualizer_pulse", visualizerFrame("pulse", intArrayOf(220, 0, 0, 0, 0, 0, 0, 0)))
        dump("visualizer_radial", visualizerFrame("radial", levels))
        dump("visualizer_wave", visualizerFrame("wave", levels, 2))
        // custom glyph selection states: quiet -> dot, mid -> ring, loud -> outer ring
        dump("visualizer_custom_l0", customFrame(animated, 0)!!)
        dump("visualizer_custom_l128", customFrame(animated, 128)!!)
        dump("visualizer_custom_l255", customFrame(animated, 255)!!)
        // single-frame pulse states
        val pulseGlyph = listOf(Grid(13).apply { set(6, 6); set(6, 5, 40) }.frame())
        dump("visualizer_custom_pulse_l0", customFrame(pulseGlyph, 0)!!)
        dump("visualizer_custom_pulse_l128", customFrame(pulseGlyph, 128)!!)
        dump("visualizer_custom_pulse_l255", customFrame(pulseGlyph, 255)!!)
        // rolling-peak normalized mic sweep: an 8-frame glyph (dot -> growing rings) sweeps its
        // full range under plausible mic levels (first beat, raw levels 0..110)
        val eight = (0 until 8).map { k -> ring(k) }
        val p = PeakNormalizer()
        micSweep.take(10).forEachIndexed { i, lv -> dump("visualizer_peak_t$i", customFrame(eight, p.update(lv))!!) }
    }
}
