package com.jero009.openglyph.designs

import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.sideOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** v3: custom glyphs as animated Designs (render = tick % frames) and the AOD toy cadence choice. */
class CustomDesignPlaybackTest {
    companion object {
        private val F0 = Frame(169) { if (it == 6 * 13 + 5) 255 else 0 }   // left dot
        private val F1 = Frame(169) { if (it == 6 * 13 + 6) 255 else 0 }   // centre dot
        private val F2 = Frame(169) { if (it == 6 * 13 + 7) 255 else 0 }   // right dot
    }

    @Test fun customDesign_carriesFrameCountAndDuration() {
        val d = Designs.customDesignOf(CustomGlyph("custom:anim", "anim", listOf(F0, F1, F2), 500))
        assertEquals(3, d.frames)
        assertEquals(500L, d.frameDurMs)
        assertEquals("custom:anim", d.id)
    }

    @Test fun customDesign_renderCyclesTickModuloFrames() {
        val d = Designs.customDesignOf(CustomGlyph("custom:anim", "anim", listOf(F0, F1, F2), 500))
        assertTrue(d.render(13, 0, NOW).contentEquals(F0))
        assertTrue(d.render(13, 1, NOW).contentEquals(F1))
        assertTrue(d.render(13, 2, NOW).contentEquals(F2))
        assertTrue("wraps", d.render(13, 3, NOW).contentEquals(F0))
        assertTrue("wraps from any tick", d.render(13, 5, NOW).contentEquals(F2))
        assertTrue("negative ticks stay in range", d.render(13, -1, NOW).contentEquals(F2))
    }

    @Test fun customDesign_singleFrameAlwaysShowsFrame0() {
        val d = Designs.customDesignOf(CustomGlyph("custom:still", "still", listOf(F1), 200))
        assertEquals(1, d.frames)
        assertTrue(d.render(13, 0, NOW).contentEquals(F1))
        assertTrue(d.render(13, 99, NOW).contentEquals(F1))
    }

    @Test fun customDesign_nonSquareGridsRenderEmpty_notCrash() {
        val d = Designs.customDesignOf(CustomGlyph("custom:x", "x", listOf(F0, F1), 200))
        val f = d.render(8, 1, NOW)
        assertEquals(64, f.size)
        assertEquals(0, f.count { it != 0 })
    }

    @Test fun cadence_animatedCustomsUseTheirDuration_builtInsStayAtOneFps() {
        assertEquals(200L, animationDelayMs(Designs.customDesignOf(CustomGlyph("custom:a", "a", listOf(F0, F1), 200))))
        assertEquals(1000L, animationDelayMs(Designs.customDesignOf(CustomGlyph("custom:a", "a", listOf(F0, F1), 1000))))
        assertEquals("static glyph -> 1 fps", 1000L,
            animationDelayMs(Designs.customDesignOf(CustomGlyph("custom:s", "s", listOf(F0), 200))))
        // built-ins keep the shipped behaviour: halo animates, but at 1 fps
        assertEquals(1000L, animationDelayMs(Designs.byId("halo")!!))
        assertEquals("single-frame built-in -> 1 fps", 1000L, animationDelayMs(Designs.byId("frostfall")!!))
    }

    @Test fun cadence_isClampedToAPlayableRange() {
        assertEquals(50L, animationDelayMs(Design("d", 0, 0, DesignKind.AMBIENT, frames = 4, frameDurMs = 1) { n, _, _ -> Frame(n * n) }))
        assertEquals(10000L, animationDelayMs(Design("d", 0, 0, DesignKind.AMBIENT, frames = 4, frameDurMs = 999_999) { n, _, _ -> Frame(n * n) }))
    }

    @Test fun dumps_threeFrameAnimatedTestDesign() {
        val d = Designs.customDesignOf(CustomGlyph("custom:anim", "anim", listOf(F0, F1, F2), 200))
        for (f in 0 until d.frames) dump("custom_anim_f$f", d.render(13, f, NOW))
    }

    private val NOW = java.time.LocalDateTime.of(2026, 12, 16, 12, 0)

    /** PPM snapshot for visual review (same format as the other dumps; convert with PIL on the PC). */
    private fun dump(name: String, f: Frame) {
        val n = sideOf(f)
        val dir = File("build/reports/frames").apply { mkdirs() }
        File(dir, "$name.ppm").writeText(buildString {
            append("P3\n$n $n\n255\n")
            f.forEach { v -> val g = v and 0xFF; append("$g $g $g\n") }
        })
    }
}
