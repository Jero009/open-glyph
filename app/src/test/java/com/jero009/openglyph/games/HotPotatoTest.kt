package com.jero009.openglyph.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class HotPotatoTest {
    @Test fun fuseIsRandomWithinSixToFourteenSeconds() {
        for (seed in 0L..30L) {
            val p = HotPotato(Random(seed))
            assertTrue("fuse ${p.fuseMs} out of bounds", p.remaining in 6000..14000)
        }
    }

    @Test fun stepBurnsTheFuse_andShakeResetsItAndPassesOn() {
        val p = HotPotato(Random(7))
        val before = p.remaining
        p.step(500, 0f)
        assertEquals(before - 500, p.remaining)
        p.onShake()
        assertEquals(1, p.passes)
        assertEquals(p.fuseMs, p.remaining)
    }

    @Test fun shakeDetectionNeedsThresholdAndDebounce() {
        assertTrue(isShake(30f, 0L, 1000L))
        assertFalse("below threshold", isShake(20f, 0L, 1000L))
        assertFalse("too soon after last shake", isShake(30f, 900L, 1000L))
        assertTrue(isShake(30f, 400L, 1000L))
    }

    @Test fun blowingEndsTheGame_sadFace_tapRestarts() {
        val p = HotPotato(Random(3))
        var guard = 0
        while (!p.over && guard++ < 20) p.step(1000, 0f)
        assertTrue(p.over)
        repeat(12) { p.step(100, 0f) }        // past the burst animation
        dumpPpm("hot_potato_sad", p.step(0, 0f))
        p.onTap(0.5f)
        assertFalse(p.over)
        assertEquals(0, p.passes)
        assertTrue("new fuse after restart", p.remaining in 6000..14000)
        dumpPpm("hot_potato", p.step(0, 0f))
    }
}
