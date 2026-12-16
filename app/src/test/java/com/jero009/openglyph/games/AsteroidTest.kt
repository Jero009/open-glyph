package com.jero009.openglyph.games

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AsteroidTest {
    @Test fun asteroidsFall_fasterOverTime_andScoreGrows() {
        val a = Asteroid(Random(1))
        assertEquals(169, a.step(16, 0f).size)
        a.step(1000, 0f)
        assertTrue("score counts seconds", a.scoreSeconds >= 1)
        assertTrue("asteroid spawned", a.asteroids.isNotEmpty())
        val y0 = a.asteroids[0].second
        a.step(500, 0f)
        assertTrue("asteroid falls", a.asteroids[0].second > y0)
        a.elapsedMs = 20000
        assertTrue("speed grows with time", a.asteroidSpeed() > 3f)
        val s = a.step(16, 0f)
        for (y in 0..6) for (x in 0 until 13) if (s[y * 13 + x] > 0 && x !in 3..9) {
            assertTrue("two-digit score must sit centred in x 3..9, pixel ($x,$y) is outside", x in 3..9)
        }
        assertEquals("top-right pixel of the last digit must not be clipped", 255, s[1 * 13 + 9])
        dumpPpm("asteroid", s)
    }

    @Test fun collisionWithTheShipEndsTheGameWithABurst() {
        val a = Asteroid(Random(2))
        a.step(100, 0f)
        a.asteroids.clear()
        a.asteroids.add(6f to 10.5f)   // straight onto the ship (tilt 0 -> x 6)
        a.step(16, 0f)
        assertTrue(a.over)
        val f = a.step(400, 0f)        // burst ring mid-expansion
        assertEquals(169, f.size)
        assertTrue(f.any { it > 0 })
    }
}
