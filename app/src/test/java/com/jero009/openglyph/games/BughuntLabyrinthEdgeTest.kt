package com.jero009.openglyph.games

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bug hunt: Labyrinth layout coercion, wall clamp and goal blink edges. */
class BughuntLabyrinthEdgeTest {
    @Test fun outOfRangeLayoutsCoerceIntoRange() {
        assertEquals(3f, Labyrinth(-3).x, 1e-6f); assertEquals(3f, Labyrinth(-3).y, 1e-6f)   // layout 0
        assertEquals(9f, Labyrinth(1).x, 1e-6f)
        assertEquals(3f, Labyrinth(99).x, 1e-6f); assertEquals(3f, Labyrinth(99).y, 1e-6f)   // layout 2
    }

    @Test fun everyLayoutRendersInsideTheCircle() {
        for (layout in listOf(-3, 0, 1, 2, 99)) {
            val g = Labyrinth(layout)
            repeat(40) {
                val f = g.step(50, ((it % 7) - 3) / 3f, ((it % 5) - 2) / 2f)
                assertEquals(169, f.size)
                for (i in f.indices) if (f[i] > 0) assertTrue("layout $layout @${i % 13},${i / 13}", inCircle(13, i % 13, i / 13))
            }
        }
    }

    @Test fun zeroDtAdvancesOnlyTheBlink() {
        val g = Labyrinth(0)
        val a = g.step(0, 1f, 1f)
        assertEquals(3f, g.x, 1e-6f); assertEquals(3f, g.y, 1e-6f)
        repeat(3) { g.step(0, 1f, 1f) }
        val b = g.step(0, 1f, 1f)             // tick 5: blink phase flipped
        assertFalse(a.contentEquals(b))       // goal blink ticks on
    }

    @Test fun ballIsClampedToTheSafeZoneEvenWithWildTilt() {
        val g = Labyrinth(1)
        repeat(100) {
            g.step(500, (it % 2).toFloat(), (it % 2).toFloat())
            assertTrue("x ${g.x}", g.x in 2f..10f)
            assertTrue("y ${g.y}", g.y in 2f..10f)
        }
    }

    @Test fun winningFreezesTheBallOnTheGoalCell() {
        val g = Labyrinth(0)
        g.x = 8.8f; g.y = 8.8f
        g.step(16, 0f, 0f)
        assertTrue("adjacent to the goal wins", g.over)
        val x = g.x; val y = g.y
        repeat(4) {
            val f = g.step(66, 1f, 1f)
            assertEquals(x, g.x, 1e-6f); assertEquals(y, g.y, 1e-6f)
            assertEquals("won ball stays drawn on the goal", 255, f[9 * 13 + 9])
        }
        assertEquals("GOAL!", g.status())
    }

    @Test fun goalBlinkRunsOnAFourTickCycle() {
        val g = Labyrinth(0)
        val f0 = g.step(0, 0f, 0f)            // tick 1 -> 255
        repeat(3) { g.step(0, 0f, 0f) }
        val f4 = g.step(0, 0f, 0f)            // tick 5 -> 110
        assertEquals(255, f0[9 * 13 + 9])
        assertEquals(110, f4[9 * 13 + 9])
    }
}
