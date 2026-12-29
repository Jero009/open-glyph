package com.jero009.openglyph.matrix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-B12 onion-skin composite math (pure, JVM only). */
class OnionTest {
    private fun dot(x: Int, y: Int, v: Int): Frame {
        val f = cleared(); f[y * 13 + x] = v; return f
    }

    @Test fun composite_keepsTheCurrentFrameExactly() {
        val cur = dot(6, 6, 255)
        val ghosts = listOf(dot(3, 3, 255))
        val out = onionComposite(listOf(cur, ghosts[0]), 0, 1, 20)
        assertEquals(255, out[6 * 13 + 6])
    }

    @Test fun ghost_dotsAreDimmedByOpacity() {
        // frame 1's dot rides at 20% of 255 = 51 when compositing onto frame 0
        val out = onionComposite(listOf(cleared(), dot(6, 6, 255)), 0, 1, 20)
        assertEquals(51, out[6 * 13 + 6])
    }

    @Test fun fartherFramesFadeMore() {
        val f1 = dot(6, 6, 255)
        val near = onionComposite(listOf(cleared(), f1, cleared()), 0, 2, 30)   // f1 at distance 1
        val far = onionComposite(listOf(cleared(), cleared(), f1), 0, 2, 30)    // f1 at distance 2
        assertEquals((255 * 30) / 100, near[6 * 13 + 6])
        assertEquals((255 * 30) / 200, far[6 * 13 + 6])
        assertTrue(near[6 * 13 + 6] > far[6 * 13 + 6])
    }

    @Test fun neighboursOnBothSidesComposite() {
        val frames = listOf(dot(4, 6, 255), cleared(), dot(8, 6, 255))
        val out = onionComposite(frames, 1, 1, 50)
        assertEquals(255 * 50 / 100, out[6 * 13 + 4])   // prev ghost
        assertEquals(255 * 50 / 100, out[6 * 13 + 8])   // next ghost
    }

    @Test fun countZero_orDisabledYieldsTheCurrentFrame() {
        val frames = listOf(cleared(), dot(6, 6, 255))
        assertEquals(frames[0].toList(), onionComposite(frames, 0, 0, 20).toList())
    }

    @Test fun compositeClampsAtTheEdges_andNeverTouchesHiddenDots() {
        val frames = listOf(dot(2, 2, 255), cleared())
        val out = onionComposite(frames, 1, 3, 100)   // asks for more neighbours than exist
        assertEquals(0, out[0])                        // corner stays dark
        assertEquals(255, out[2 * 13 + 2])
    }

    @Test fun ghostAndCurrentOverlap_takesTheBrighter() {
        val frames = listOf(dot(6, 6, 255), dot(6, 6, 60))
        val out = onionComposite(frames, 1, 1, 100)
        assertEquals(255, out[6 * 13 + 6])   // current 60 vs ghost 255 -> 255
    }
}
