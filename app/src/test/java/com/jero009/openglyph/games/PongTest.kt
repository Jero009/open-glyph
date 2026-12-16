package com.jero009.openglyph.games

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PongTest {
    @Test fun frameIs169_ballStaysInSafeZone_allPixelsInsideCircle() {
        val p = Pong(Random(1))
        repeat(2000) {
            val f = p.step(50, 0f)
            assertEquals(169, f.size)
            assertTrue("ball x escaped", p.x in 2f..10f)
            for (i in f.indices) if (f[i] > 0) assertTrue(inCircle(13, i % 13, i / 13))
        }
    }

    @Test fun missingPaddleScores_firstToFiveWins() {
        val p = Pong(Random(2))
        repeat(5) {
            assertFalse(p.over)
            p.x = 3f; p.y = 11f; p.vx = 0f; p.vy = 6f
            p.step(100, 1f)   // paddle pushed to the right, ball drops on the left
        }
        assertEquals(5, p.player)
        assertEquals(0, p.ai)
        assertTrue(p.over)
        assertEquals(5 to 0, p.score)

        val q = Pong(Random(3))
        q.x = 3f; q.y = 1.5f; q.vx = 0f; q.vy = -6f
        q.step(100, 0f)      // AI paddle cannot reach in time
        assertEquals(1, q.ai)
    }

    @Test fun ballBouncesOffTheWall_andOffThePaddle() {
        val p = Pong(Random(4))
        p.x = 2.6f; p.vx = -6f; p.y = 6f; p.vy = 0f
        p.step(100, 0f)
        assertTrue("wall bounce", p.vx > 0 && p.x >= 2.5f)
        p.x = 6f; p.y = 9.6f; p.vx = 0f; p.vy = 6f
        val vyBefore = p.vy
        p.step(100, 0f)      // paddle centred by tilt 0 -> hit
        assertTrue("paddle bounce", p.vy * vyBefore < 0)
    }

    @Test fun dumpsOneFrame() {
        val p = Pong(Random(5))
        p.player = 2; p.ai = 3
        p.px = 5f; p.ax = 7f; p.x = 6.5f; p.y = 6f
        dumpPpm("pong", p.step(0, 0f))
    }
}
