package com.jero009.openglyph.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class LabyrinthTest {
    @Test fun wallsAreDim_insideTheCircle_andFrameIs169() {
        val g = Labyrinth(1)
        val f = g.step(0, 0f, 0f)
        assertEquals(169, f.size)
        // wall cell of layout 2: (5,5) part of Seg(5,5,10,5)
        assertEquals(90, f[5 * 13 + 5])
        dumpPpm("labyrinth", f)
    }

    @Test fun wallBlocksTheBall() {
        val g = Labyrinth(0)
        g.x = 5f; g.y = 4f; g.vx = 0f; g.vy = 0f
        repeat(10) { g.step(50, 0f, 1f) }   // straight into the wall on row 5
        assertTrue("ball never enters the wall cell", g.y.roundToInt() <= 4)
    }

    @Test fun ballReachesTheGoal_onLayout1() {
        val g = Labyrinth(0)
        repeat(200) {
            g.step(50, if (g.x < 8.6f) 1f else 0f, 1f)
        }
        assertTrue("layout 1 should be solvable", g.over)
        dumpPpm("labyrinth_goal", g.step(0, 0f, 0f))
    }

    @Test fun ballReachesTheGoal_onLayout3_spiral() {
        val g = Labyrinth(2)
        var phase = 0
        repeat(400) {
            val tx = when (phase) {
                0 -> { if (g.x >= 9.4f) phase = 1; 1f }
                1 -> { if (g.x <= 3.4f) phase = 2; -1f }
                2 -> { if (g.x >= 9.4f && g.y > 8.4f) phase = 3; 1f }
                else -> -1f
            }
            g.step(50, tx, 1f)
        }
        assertTrue("layout 3 should be solvable", g.over)
        dumpPpm("labyrinth_spiral", g.step(0, 0f, 0f))
    }
}
