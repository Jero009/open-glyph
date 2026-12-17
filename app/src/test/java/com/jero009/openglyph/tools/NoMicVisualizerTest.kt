package com.jero009.openglyph.tools

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.tools.visualizer.CUSTOM_PULSE_FLOOR
import com.jero009.openglyph.tools.visualizer.FrameSource
import com.jero009.openglyph.tools.visualizer.NO_MIC_DEFAULT_FRAME_MS
import com.jero009.openglyph.tools.visualizer.NO_MIC_PAUSED_LEVEL
import com.jero009.openglyph.tools.visualizer.NO_MIC_PULSE_MS
import com.jero009.openglyph.tools.visualizer.NO_MIC_SYNTHETIC_MAX
import com.jero009.openglyph.tools.visualizer.VIS_BANDS
import com.jero009.openglyph.tools.visualizer.customNoMicFrame
import com.jero009.openglyph.tools.visualizer.frameSource
import com.jero009.openglyph.tools.visualizer.noMicFrameIndex
import com.jero009.openglyph.tools.visualizer.noMicPulseLevel
import com.jero009.openglyph.tools.visualizer.syntheticLevels
import com.jero009.openglyph.tools.visualizer.syntheticPausedLevels
import com.jero009.openglyph.tools.visualizer.visualizerFrame
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** No-mic mode: synthetic levels and glyph cycles driven by the media session, never the audio. */
class NoMicVisualizerTest {
    private fun lit(f: Frame) = f.count { it > 0 }

    // ---- synthetic band envelope (built-in styles) ----

    @Test fun syntheticLevelsAreDeterministicAndGentle() {
        for (t in listOf(0, 3, 17, 44, 90)) assertEquals(syntheticLevels(t).toList(), syntheticLevels(t).toList())
        for (t in 0..90) for (v in syntheticLevels(t)) assertTrue("$t -> $v", v in 0..NO_MIC_SYNTHETIC_MAX)
    }

    @Test fun syntheticLevelsAnimateAcrossAllBands() {
        for (i in 0 until VIS_BANDS) {
            val col = (0 until 90).map { syntheticLevels(it)[i] }
            assertTrue("band $i static: ${col.min()}..${col.max()}", col.max()!! - col.min()!! > 50)
        }
        val sums = (0 until 90).map { syntheticLevels(it).sum() }
        assertTrue("envelope breathes", sums.max()!! > sums.min()!!)
    }

    @Test fun pausedLevelsAreConstantDim() {
        val lv = syntheticPausedLevels()
        assertEquals(VIS_BANDS, lv.size)
        assertTrue(lv.all { it == NO_MIC_PAUSED_LEVEL })
        assertEquals(VIS_BANDS, syntheticPausedLevels(90).size)
    }

    @Test fun builtInStylesRenderSyntheticFramesInsideTheCircle() {
        for (style in listOf("bars", "eq", "pulse", "radial", "wave")) {
            val f = visualizerFrame(style, syntheticLevels(9), 9)
            assertEquals(169, f.size)
            assertTrue("$style empty", lit(f) > 0)
            for (i in f.indices) if (f[i] > 0) assertTrue("$style @${i % 13},${i / 13}", inCircle(13, i % 13, i / 13))
        }
    }

    // ---- custom style: time-driven glyph cycling ----

    @Test fun noMicFrameIndexCyclesAtTheGlyphDuration() {
        assertEquals(0, noMicFrameIndex(3, 0))
        assertEquals(0, noMicFrameIndex(3, NO_MIC_DEFAULT_FRAME_MS - 1))
        assertEquals(1, noMicFrameIndex(3, NO_MIC_DEFAULT_FRAME_MS))
        assertEquals(2, noMicFrameIndex(3, 2 * NO_MIC_DEFAULT_FRAME_MS))
        assertEquals(0, noMicFrameIndex(3, 3 * NO_MIC_DEFAULT_FRAME_MS))
        assertEquals(1, noMicFrameIndex(2, NO_MIC_DEFAULT_FRAME_MS, NO_MIC_DEFAULT_FRAME_MS))
        assertEquals(1, noMicFrameIndex(2, 750, 500))
        assertEquals(0, noMicFrameIndex(1, 99_999))
        assertEquals(0, noMicFrameIndex(3, -50))   // elapsed never negative
    }

    @Test fun noMicPulseLevelSweepsFloorToFullOverOneSine() {
        assertEquals(CUSTOM_PULSE_FLOOR, noMicPulseLevel(0))
        assertEquals(255, noMicPulseLevel(NO_MIC_PULSE_MS / 2))
        assertEquals(CUSTOM_PULSE_FLOOR, noMicPulseLevel(NO_MIC_PULSE_MS))
        val sweep = (0..NO_MIC_PULSE_MS step 10).map { noMicPulseLevel(it) }
        assertEquals(CUSTOM_PULSE_FLOOR, sweep.min()!!)
        assertEquals(255, sweep.max()!!)
        assertEquals(noMicPulseLevel(150), noMicPulseLevel(150))
        assertEquals(20, noMicPulseLevel(-1))      // never negative
    }

    private fun ring(radius: Int): Frame = Grid(13).apply {
        for (a in 0 until 60) {
            val t = 2 * PI * a / 60
            set((6.0 + radius * cos(t)).toInt(), (6.0 + radius * sin(t)).toInt())
        }
    }.frame()

    private val animated = listOf(Grid(13).apply { set(6, 6) }.frame(), ring(2), ring(4))

    /** Eight distinct frames, like an imported 8-frame GIF: one lit dot marching across row 6. */
    private val eightFrames: List<Frame> = (0 until 8).map { i -> Frame(169) { if (it == 6 * 13 + i) 255 else 0 } }

    @Test fun eightFrameGlyphVisitsAllEightIndicesOverDeterministicTicks() {
        // synthetic mode cycles the glyph's ALL frames at its frameDurMs: over 4 s of 15 fps
        // ticks every index 0..7 is served (a v2.3.4 requirement: the dance needs no mic)
        val visited = (0 until 8L * 15).map { t ->
            val f = customNoMicFrame(eightFrames, t * 1000L / 15)!!   // tick -> wall-clock
            eightFrames.indexOfFirst { g -> g.toList() == f.toList() }
        }.toSet()
        assertEquals((0 until 8).toSet(), visited)
        // the glyph's own duration drives the cycle and it wraps
        for (k in 0 until 8) assertEquals(k, noMicFrameIndex(8, k * 120L, 120L))
        assertEquals(0, noMicFrameIndex(8, 8 * 120L, 120L))
    }

    @Test fun customNoMicFrameCyclesMultiFrameGlyphsByTime() {
        val f0 = animated[0].toList(); val f1 = animated[1].toList(); val f2 = animated[2].toList()
        assertEquals(f0, customNoMicFrame(animated, 0)!!.toList())
        assertEquals(f1, customNoMicFrame(animated, NO_MIC_DEFAULT_FRAME_MS)!!.toList())
        assertEquals(f2, customNoMicFrame(animated, 2 * NO_MIC_DEFAULT_FRAME_MS)!!.toList())
        assertEquals(f0, customNoMicFrame(animated, 3 * NO_MIC_DEFAULT_FRAME_MS)!!.toList())
        assertNull(customNoMicFrame(emptyList(), 300))
    }

    @Test fun customNoMicSingleFramePulsesBrightness() {
        val glyph = listOf(Frame(169) { if (it == 6 * 13 + 6) 255 else 0 })
        assertEquals(CUSTOM_PULSE_FLOOR, customNoMicFrame(glyph, 0)!![6 * 13 + 6])
        assertEquals(255, customNoMicFrame(glyph, NO_MIC_PULSE_MS / 2)!![6 * 13 + 6])
        assertEquals(0, customNoMicFrame(glyph, 300)!![0])   // unlit pixels stay dark
    }

    @Test fun pausedCustomIsStaticAtLevelZero() {
        // multi-frame: frozen on frame 0; single-frame: dim floor glyph; both static in time
        val paused = customNoMicFrame(animated, 4321, playing = false)!!.toList()
        assertEquals(animated[0].toList(), paused)
        assertEquals(paused, customNoMicFrame(animated, 987, playing = false)!!.toList())
        val glyph = listOf(Frame(169) { if (it == 6 * 13 + 6) 255 else 0 })
        assertEquals(CUSTOM_PULSE_FLOOR, customNoMicFrame(glyph, 555, playing = false)!![6 * 13 + 6])
        assertNull(customNoMicFrame(emptyList(), 0, playing = false))
    }

    // ---- mode arbitration sanity (deeper cases in MicPolicyTest) ----

    @Test fun arbitrationFeedsTheRightRendererPerMode() {
        assertEquals(FrameSource.CAPTURED, frameSource(false, true, true))
        assertEquals(FrameSource.SYNTHETIC_PLAYING, frameSource(true, true, true))
        assertEquals(FrameSource.SYNTHETIC_PAUSED, frameSource(true, false, true))
        assertEquals(FrameSource.DARK, frameSource(true, true, false))
    }

    @Test fun dumps() {
        // synthetic no-mic playback states for PPM -> PNG review
        dump("nomic_bars_t10", visualizerFrame("bars", syntheticLevels(10), 10))
        dump("nomic_bars_t35", visualizerFrame("bars", syntheticLevels(35), 35))
        dump("nomic_eq_t20", visualizerFrame("eq", syntheticLevels(20), 20))
        dump("nomic_pulse_t15", visualizerFrame("pulse", syntheticLevels(15), 15))
        dump("nomic_radial_t25", visualizerFrame("radial", syntheticLevels(25), 25))
        dump("nomic_wave_t8", visualizerFrame("wave", syntheticLevels(8), 8))
        dump("nomic_paused_bars", visualizerFrame("bars", syntheticPausedLevels(), 0))
        dump("nomic_paused_wave", visualizerFrame("wave", syntheticPausedLevels(), 0))
        // custom glyph cycle (dot -> inner ring -> outer ring) and paused static
        dump("nomic_custom_t0", customNoMicFrame(animated, 0)!!)
        dump("nomic_custom_t250", customNoMicFrame(animated, NO_MIC_DEFAULT_FRAME_MS)!!)
        dump("nomic_custom_t500", customNoMicFrame(animated, 2 * NO_MIC_DEFAULT_FRAME_MS)!!)
        dump("nomic_custom_paused", customNoMicFrame(animated, 0, playing = false)!!)
        // 8-frame glyph (imported-GIF shape): one full synthetic cycle, one dump per frame
        for (k in 0 until 8) dump("nomic_8frame_f$k", customNoMicFrame(eightFrames, k * NO_MIC_DEFAULT_FRAME_MS)!!)
        dump("nomic_8frame_wrap", customNoMicFrame(eightFrames, 8 * NO_MIC_DEFAULT_FRAME_MS)!!)
        // single-frame 600 ms pulse: floor and peak
        val pulseGlyph = listOf(Grid(13).apply { set(6, 6); set(6, 5, 40) }.frame())
        dump("nomic_single_t0", customNoMicFrame(pulseGlyph, 0)!!)
        dump("nomic_single_t300", customNoMicFrame(pulseGlyph, NO_MIC_PULSE_MS / 2)!!)
    }
}
