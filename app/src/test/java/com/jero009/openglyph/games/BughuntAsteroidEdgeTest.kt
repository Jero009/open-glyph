package com.jero009.openglyph.games

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Bug hunt: Asteroid spawn/speed/collision edges, including high-speed tunneling. */
class BughuntAsteroidEdgeTest {
    @Test fun zeroDtStillSpawnsButNothingMoves() {
        val a = Asteroid(Random(1))
        a.step(0, 0f, 0f)
        assertEquals(1.5f, a.asteroids.single().second, 1e-6f)
        assertEquals(0, a.scoreSeconds)
    }

    @Test fun enormousDtIsCrashFreeAndSweepsTheRockAway() {
        val a = Asteroid(Random(2))
        a.step(3_600_000, 0f, 0f)
        assertTrue("rock past the bottom must despawn", a.asteroids.isEmpty())
        assertFalse(a.over)
    }

    @Test fun collisionWindowIsPlusMinus0_6AroundTheShipCentre() {
        val hit = Asteroid(Random(3))
        hit.asteroids.clear(); hit.asteroids.add(6f to 10.4f)
        hit.step(16, 0.1f, 0f)                // ship centre 6.4: |6 - 6.4| = 0.4
        assertTrue("inside the window hits", hit.over)

        val miss = Asteroid(Random(4))
        miss.asteroids.clear(); miss.asteroids.add(6f to 10.4f)
        miss.step(16, 0.18f, 0f)              // ship centre 6.72: 0.72 away
        assertFalse("just outside the window must miss", miss.over)
    }

    @Test fun `asteroid cannot tunnel over the ship lane however fast it falls`() {
        val a = Asteroid(Random(5))
        a.elapsedMs = 300_000                 // ~5 min in: speed 48 px/s, 3.2 px per 15fps frame
        a.asteroids.clear()
        a.asteroids.add(6f to 10.3f)          // dead-centre above the ship (tilt 0 -> sx 6)
        a.step(66, 0f, 0f)                    // one GameScreen frame
        assertTrue("the rock must hit the ship, not jump over it and despawn", a.over)
    }

    @Test fun scoreFreezesAtDeath() {
        val a = Asteroid(Random(6))
        a.asteroids.clear(); a.asteroids.add(6f to 10.4f)
        a.step(16, 0f, 0f)                    // dies during this step
        assertTrue(a.over)
        val frozen = a.elapsedMs
        repeat(5) { a.step(100, 0f, 0f) }
        assertEquals(frozen, a.elapsedMs)
    }

    @Test fun burstStaysInsideTheCircleForever() {
        val a = Asteroid(Random(7))
        a.asteroids.clear(); a.asteroids.add(6f to 10.4f)
        a.step(100, 0f, 0f)
        assertTrue(a.over)
        repeat(30) {
            val f = a.step(100, 0f, 0f)
            for (i in f.indices) if (f[i] > 0) assertTrue(inCircle(13, i % 13, i / 13))
        }
    }

    @Test fun speedGrowsLinearlyWithoutBound() {
        val a = Asteroid(Random(8))
        assertEquals(3f, a.asteroidSpeed(), 1e-6f)
        a.elapsedMs = 3_600_000
        assertEquals(543f, a.asteroidSpeed(), 1e-4f)
    }

    @Test fun everySpawnColumnIsInsideTheSafeZone() {
        for (seed in 0L..40L) {
            val a = Asteroid(Random(seed))
            a.step(1, 0f, 0f)                 // forces a spawn
            val x = a.asteroids.first().first
            assertTrue("seed $seed spawned at $x", x in 2f..10f)
        }
    }
}
