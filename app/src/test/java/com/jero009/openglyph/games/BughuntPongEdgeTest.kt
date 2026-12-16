package com.jero009.openglyph.games

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin
import kotlin.random.Random

/** Bug hunt: Pong physics and scoring edge cases. */
class BughuntPongEdgeTest {
    @Test fun zeroDtDrawsWithoutMoving() {
        val p = Pong(Random(1))
        p.step(0, 0f)
        assertEquals(6f, p.x, 1e-6f); assertEquals(6f, p.y, 1e-6f); assertEquals(6f, p.px, 1e-6f)
        assertEquals(0 to 0, p.score)
    }

    @Test fun serveKeepsBallSpeedsInSpec() {
        for (seed in 0L..30L) {
            val p = Pong(Random(seed))
            assertTrue("seed $seed vx ${p.vx}", p.vx in -1.5f..1.5f)
            assertTrue("seed $seed vy ${p.vy}", p.vy == 5f || p.vy == -5f)
        }
    }

    @Test fun paddleTiltClampsToThreeAndNine() {
        val p = Pong(Random(2))
        p.step(1, -1f, 0f); assertEquals(3f, p.px, 1e-6f)
        p.step(1, 1f, 0f); assertEquals(9f, p.px, 1e-6f)
        p.step(1, 0.5f, 0f); assertEquals(8f, p.px, 1e-6f)
    }

    @Test fun spinCannotPushVxPastSix() {
        val p = Pong(Random(3))
        p.x = 5f; p.y = 9.999f; p.vx = 6f; p.vy = 5f
        p.step(1, -0.6225f, 0f)               // paddle at 3.51: edge hit with maximum spin
        assertTrue("paddle hit", p.vy < 0)
        assertEquals("vx clamped", 6f, p.vx, 1e-4f)
    }

    @Test fun aiPaddleChasesTheBall() {
        val q = Pong(Random(4))
        q.ax = 3f; q.x = 9f
        q.step(100, 0f, 0f)
        assertTrue("ai moved toward the ball", q.ax > 3f)
        assertTrue(q.ax <= 9f)
    }

    @Test fun enormousDtScoresOnceThenReserves() {
        val p = Pong(Random(5))
        p.step(100_000, 0f, 0f)
        assertEquals(1, p.player)
        assertEquals(6f, p.y, 1e-4f)          // re-served to the centre
        assertFalse(p.over)
        assertEquals(169, p.step(0, 0f).size)
    }

    @Test fun scoreFreezesAtFiveAndTheBallDisappears() {
        val p = Pong(Random(6))
        repeat(5) {
            p.x = 3f; p.y = 11f; p.vx = 0f; p.vy = 6f
            p.step(100, 1f, 0f)
        }
        assertTrue(p.over)
        repeat(20) {
            val before = p.score
            val f = p.step(66, 0f, 0f)
            assertEquals(before, p.score)
            assertEquals("ball hidden after game over", 0, f[6 * 13 + 6])
        }
        assertEquals("YOU WIN 5:0", p.status())
    }

    @Test fun ballStaysWithinTheWallsThroughLongPlay() {
        val p = Pong(Random(7))
        repeat(3000) {
            val t = tilt(it)
            p.step(66, t, 0f)
            if (!p.over) {
                assertTrue("x ${p.x}", p.x in 2.5f..9.5f)
                assertTrue("score sanity ${p.score}", p.player <= 5 && p.ai <= 5)
            }
        }
    }

    @Test fun framesStayInsideTheCircleDuringRallies() {
        val p = Pong(Random(8))
        repeat(500) {
            val f = p.step(33, tilt(it), 0f)
            for (i in f.indices) if (f[i] > 0) assertTrue(inCircle(13, i % 13, i / 13))
        }
    }

    private fun tilt(i: Int) = sin(i / 17.0).toFloat()
}
