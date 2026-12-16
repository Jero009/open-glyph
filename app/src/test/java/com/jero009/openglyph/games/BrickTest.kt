package com.jero009.openglyph.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BrickTest {
    @Test fun frameIs169_twoRowsOfSixBricksWithDimSecondRow() {
        val b = Brick(Random(1))
        val f = b.step(0, 0f)
        assertEquals(169, f.size)
        assertEquals(255, f[3 * 13 + 3])   // top brick row full brightness
        assertEquals(150, f[4 * 13 + 3])   // bottom brick row dim
        assertEquals(12, b.bricks.size)
        dumpPpm("brick", f)
    }

    @Test fun ballKnocksOutABrick_andClearingWins() {
        val b = Brick(Random(1))
        b.x = 4f; b.y = 2.5f; b.vx = 0f; b.vy = 6f
        b.step(100, 0f)
        assertFalse("brick removed", b.bricks.contains(4 to 3))
        assertEquals(11, b.bricks.size)
        assertTrue("ball bounced back down", b.vy < 0)
        b.bricks.clear()
        b.step(100, 0f)
        assertTrue(b.won && b.over)
    }

    @Test fun missingThePaddleCostsALives_andThreeMissesLose() {
        val b = Brick(Random(2))
        repeat(3) {
            assertEquals(3 - it, b.lives)
            b.x = 3f; b.y = 11f; b.vx = 0f; b.vy = 6f
            b.step(100, 1f)   // paddle pushed right, ball drops on the left
        }
        assertEquals(0, b.lives)
        assertTrue(b.lost && b.over)
    }
}
