package com.jero009.openglyph.games

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Bug hunt: HotPotato fuse, shake and burst edges. */
class BughuntHotPotatoEdgeTest {
    @Test fun zeroDtOnlyAdvancesTheJitter() {
        val p = HotPotato(Random(1))
        val before = p.remaining
        p.step(0, 0f, 0f)
        assertEquals(before, p.remaining)
    }

    @Test fun enormousDtBlowsInstantlyAndReachesTheSadFace() {
        val p = HotPotato(Random(2))
        p.step(1_000_000, 0f, 0f)             // way past any fuse: blows with a fresh burst
        assertTrue(p.over)
        assertEquals("BOOM!", p.status())
        p.step(1000, 0f, 0f)                  // burstT past the 800ms window
        assertEquals("sad face is exactly 7 pixels", 7, p.step(0, 0f).count { it > 0 })
    }

    @Test fun burstAnimatesThroughRingsThenTheFace() {
        val p = HotPotato(Random(3))
        p.step(p.fuseMs, 0f, 0f)              // burns the whole fuse: blows with burstT = 0
        assertTrue(p.over)
        val r1 = p.step(0, 0f, 0f)            // radius 1
        assertEquals("a 12-ray burst must show 12 pixels at radius 1", 12, r1.count { it > 0 })
        p.step(200, 0f, 0f)                   // radius 2
        assertTrue(p.step(0, 0f, 0f).count { it > 0 } >= 12)
        p.step(600, 0f, 0f)                   // burstT = 800 -> face
        assertEquals(7, p.step(0, 0f, 0f).count { it > 0 })
    }

    @Test fun burstStaysInsideTheCircle() {
        val p = HotPotato(Random(4))
        p.step(p.fuseMs, 0f, 0f)
        repeat(10) {
            val f = p.step(100, 0f, 0f)
            for (i in f.indices) if (f[i] > 0) assertTrue(inCircle(13, i % 13, i / 13))
        }
    }

    @Test fun shakeAtTheLastMillisecondSavesAndPasses() {
        val p = HotPotato(Random(5))
        p.step(p.fuseMs - 1, 0f, 0f)          // 1 ms left on the fuse
        assertFalse(p.over)
        assertEquals(1, p.remaining)
        p.onShake()
        assertFalse(p.over)
        assertTrue("saved potato re-rolled the fuse", p.remaining >= 6000)
        assertEquals(1, p.passes)
        p.step(4, 0f, 0f)
        assertFalse("saved potato must not blow", p.over)
    }

    @Test fun shakingAfterTheBlowDoesNothing() {
        val p = HotPotato(Random(6))
        p.step(20000, 0f, 0f)
        assertTrue(p.over)
        p.onShake(); p.onShake()
        assertEquals(0, p.passes)
    }

    @Test fun everyShakeCountsAndResetsTheFuse() {
        val p = HotPotato(Random(7))
        repeat(3) {
            p.step(10, 0f, 0f)
            val burned = p.fuseMs - p.remaining
            p.onShake()
            assertEquals(it + 1, p.passes)
            assertEquals("fuse reset to a fresh full value", p.fuseMs, p.remaining)
            assertTrue("new fuse is a fresh 6..14 s roll", burned > 0)
        }
        assertTrue("passes 3", p.status().startsWith("passes 3"))
    }

    @Test fun tapRestartClearsEverything() {
        val p = HotPotato(Random(8))
        p.onShake(); p.onShake()
        p.step(20000, 0f, 0f)
        assertTrue(p.over)
        p.onTap(0.9f)
        assertFalse(p.over)
        assertEquals(0, p.passes)
        assertTrue(p.remaining in 6000..14000)
    }

    @Test fun jitterAnimatesWhileRunning() {
        val p = HotPotato(Random(9))
        val a = p.step(0, 0f, 0f)
        val b = p.step(0, 0f, 0f)
        assertFalse("jitter must move the blob", a.contentEquals(b))
    }
}
