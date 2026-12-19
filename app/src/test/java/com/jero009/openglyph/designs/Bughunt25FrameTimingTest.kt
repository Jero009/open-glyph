package com.jero009.openglyph.designs

import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.status.dim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bug hunt for 2.5.0: v4 per-frame timing on the DESIGN playback path, frameIndexAt boundaries,
 *  and the 2.4.10 dim scaling.
 *
 *  RED: `frameIndexAt(d, elapsedMs)` walks uniform strides at [animationDelayMs] even when the
 *  design carries a store-v4 frameDurMsList - so a GIF glyph selected as the AOD design plays at
 *  the uniform mean and the per-frame durations are ignored outside the gallery previews. */
class Bughunt25FrameTimingTest {
    companion object {
        private fun dot(v: Int): Frame = Frame(169) { if (it == 6 * 13 + 6) v else 0 }
        private val F0 = dot(100); private val F1 = dot(150); private val F2 = dot(200)
    }

    private fun gifGlyph(durs: List<Int>) =
        CustomGlyph("custom:gif", "gif", listOf(F0, F1, F2), 200, durs.takeIf { it.size == 3 })

    // ---- RED: the design playback index must follow the per-frame list ----

    @Test fun perFrameDesign_indexFollowsTheList_notTheUniformMean() {
        val d = Designs.customDesignOf(gifGlyph(listOf(100, 250, 2000)))
        assertEquals(0, frameIndexAt(d, 0))
        assertEquals(0, frameIndexAt(d, 99))
        assertEquals(1, frameIndexAt(d, 100))    // RED: uniform 783 ms stride says 0
        assertEquals(1, frameIndexAt(d, 349))
        assertEquals(2, frameIndexAt(d, 350))    // RED
        assertEquals(2, frameIndexAt(d, 2349))
        assertEquals(0, frameIndexAt(d, 2350))   // cycle wraps (100+250+2000)
        assertEquals(1, frameIndexAt(d, 2450))
    }

    @Test fun perFrameDesign_honoursTheHelperClamp_forEachFrame() {
        // animationDelayMs(d, i) clamps each entry into 50..10000; the walk must use the same values
        val d = Designs.customDesignOf(gifGlyph(listOf(10, 300, 300)))
        assertEquals(50L, animationDelayMs(d, 0))
        assertEquals(1, frameIndexAt(d, 50))     // first frame effectively 50 ms, not 10
        assertEquals(2, frameIndexAt(d, 350))
    }

    // ---- boundaries (guards) ----

    @Test fun negativeElapsed_staysInBounds() {
        // frameIndex's documented contract: negative ticks wrap within 0 until frames
        val uniform = Designs.customDesignOf(CustomGlyph("custom:x", "x", listOf(F0, F1), 200))
        assertTrue(frameIndexAt(uniform, -1) in 0..1)
        assertTrue(frameIndexAt(uniform, -5000) in 0..1)
        assertEquals(0, gifGlyph(listOf(100, 250, 2000)).frameIndexAt(-1))
    }

    @Test fun hugeElapsed_wrapsCleanly() {
        // in bounds no matter the magnitude (Long division overflow keeps the index inside the mod)
        val uniform = Designs.customDesignOf(CustomGlyph("custom:x", "x", listOf(F0, F1), 200))
        assertTrue(frameIndexAt(uniform, Long.MAX_VALUE / 4) in 0..1)
        assertTrue(frameIndexAt(uniform, 123456789L) in 0..1)
    }

    @Test fun singleFrameDesign_alwaysShowsIndex0() {
        val one = Designs.customDesignOf(CustomGlyph("custom:one", "one", listOf(F0), 200, listOf(100)))
        for (t in longArrayOf(0, 99, 100, 5000, -5, Long.MAX_VALUE / 2)) assertEquals(0, frameIndexAt(one, t))
        assertEquals(0, CustomGlyph("custom:one", "one", listOf(F0), 200, listOf(100)).frameIndexAt(99999))
    }

    @Test fun customGlyphFrameIndexAt_boundaries() {
        val g = gifGlyph(listOf(100, 250, 2000))
        assertEquals(0, g.frameIndexAt(-100))          // negative t clamps to 0
        assertEquals(2, g.frameIndexAt(2349))
        assertEquals(0, g.frameIndexAt(2350))          // wrap
        assertTrue(g.frameIndexAt(Long.MAX_VALUE / 2) in 0..2)   // huge t stays in bounds
        // mismatched list falls back to the uniform stride, still in bounds
        val bad = CustomGlyph("custom:b", "b", listOf(F0, F1), 200, listOf(100))
        assertEquals(0, bad.frameIndexAt(0))
        assertEquals(1, bad.frameIndexAt(200))
    }

    // ---- 2.4.10 dim scaling (guards): scale, never flatten ----

    @Test fun dim_atBrightnessExtremes_scalesAndPreservesOrder() {
        val f = Frame(4); f[0] = 0; f[1] = 1; f[2] = 254; f[3] = 255
        val d = dim(f)
        assertEquals(0, d[0])
        assertEquals(0, d[1])                  // 1 * 120 / 255 rounds down to dark
        assertEquals(119, d[2])                // 254 scales just under the max
        assertEquals(120, d[3])                // full brightness lands on the dim level
        assertTrue("relative levels preserved", d[1] <= d[2] && d[2] < d[3])
    }

    @Test fun dim_atFull255_isIdentity() {
        val f = Frame(3); f[0] = 0; f[1] = 64; f[2] = 255
        assertTrue(dim(f, 255).contentEquals(f))
    }

    @Test fun dim_multiLevelGlyph_keepsRelativeLevels() {
        val g = Frame(169) { i -> if (i % 3 == 0) 255 else if (i % 3 == 1) 128 else 40 }
        val d = dim(g)
        assertEquals(120, d[0]); assertEquals(60, d[1]); assertEquals(18, d[2])
        assertTrue(d[2] < d[1] && d[1] < d[0])
    }
}
