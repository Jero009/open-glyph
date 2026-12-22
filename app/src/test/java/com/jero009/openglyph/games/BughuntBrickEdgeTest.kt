package com.jero009.openglyph.games

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin
import kotlin.random.Random

/** Bug hunt: Brick physics, lives and clearing edge cases. */
class BughuntBrickEdgeTest {
    @Test fun zeroDtDrawsTheInitialLayoutWithoutMoving() {
        val b = Brick(Random(1))
        b.step(0, 0f, 0f)
        assertEquals(12, b.bricks.size)
        assertEquals(9f, b.y, 1e-6f)
        assertEquals("lives 3 · bricks 12", b.status())
    }

    @Test fun enormousDtIsCrashFree() {
        val b = Brick(Random(2))
        val f = b.step(3_600_000, 0f, 0f)
        assertEquals(169, f.size)
        for (i in f.indices) if (f[i] > 0) assertTrue(inCircle(13, i % 13, i / 13))
    }

    @Test fun ballNeverEscapesTheWallsDuringLongPlay() {
        val b = Brick(Random(3))
        repeat(3000) {
            b.step(33, sin(it / 19.0).toFloat(), 0f)
            if (!b.over) {
                assertTrue("x ${b.x}", b.x in 2.5f..9.5f)
                assertTrue("y ${b.y}", b.y >= 2.5f)
                assertTrue(b.bricks.all { (cell, _) -> cell.second == 3 || cell.second == 4 })
            }
        }
    }

    @Test fun clearingTheLastBrickWinsImmediately() {
        val b = Brick(Random(4))
        b.bricks.clear(); b.bricks[4 to 3] = 255
        b.x = 4f; b.y = 2.6f; b.vx = 0f; b.vy = 6f
        b.step(50, 0f, 0f)
        assertTrue(b.bricks.isEmpty())
        assertTrue(b.won && b.over)
        assertEquals("CLEARED!", b.status())
    }

    @Test fun serveAfterAMissResetsToThePaddle() {
        val b = Brick(Random(5))
        b.x = 3f; b.y = 11f; b.vx = 0f; b.vy = 6f
        b.step(100, 1f, 0f)                   // miss
        assertEquals(2, b.lives)
        assertEquals(9f, b.y, 1e-4f)
        assertEquals(b.px, b.x, 1e-4f)
        assertTrue(b.vy < 0)                  // launched upward again
    }

    @Test fun paddleHitSetsVxFromTheOffset() {
        val b = Brick(Random(6))
        b.px = 4f; b.x = 5.4f; b.y = 9.999f; b.vx = 0f; b.vy = 6f
        b.step(1, -0.5f, 0f)                  // px = 4, offset 1.4 -> vx = 2.8
        assertTrue(b.vy < 0)
        assertEquals(2.8f, b.vx, 1e-4f)
    }

    @Test fun threeMissesLoseAndTheBallHides() {
        val b = Brick(Random(7))
        repeat(3) {
            b.x = 3f; b.y = 11f; b.vx = 0f; b.vy = 6f
            b.step(100, 1f, 0f)
        }
        assertTrue(b.lost && b.over)
        assertEquals("GAME OVER", b.status())
        assertEquals(0, b.step(0, 0f)[9 * 13 + 6])   // no ball at the old position
    }

    @Test fun livesIndicatorDropsWithEachMiss() {
        val b = Brick(Random(8))
        val f0 = b.step(0, 0f, 0f)
        assertEquals(255, f0[6 * 13 + 2]); assertEquals(255, f0[6 * 13 + 3]); assertEquals(255, f0[6 * 13 + 4])
        b.x = 3f; b.y = 11f; b.vx = 0f; b.vy = 6f
        b.step(100, 1f, 0f)
        assertEquals(0, b.step(0, 0f)[6 * 13 + 4])
    }
}
