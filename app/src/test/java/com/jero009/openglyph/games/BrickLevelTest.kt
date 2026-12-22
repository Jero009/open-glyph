package com.jero009.openglyph.games

import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** v2.7 Brick custom levels: a drawn 13x13 frame becomes the wall, paddle zone and round-window
 *  corners excluded, empty drawings fall back to the built-in rows where they are loaded. */
class BrickLevelTest {
    private fun cellFrame(cells: List<Pair<Int, Int>>, v: Int = WHITE): com.jero009.openglyph.matrix.Frame =
        com.jero009.openglyph.matrix.Frame(169).also { f -> cells.forEach { (x, y) -> f[y * 13 + x] = v } }

    @Test fun levelOfKeepsLitCellsAboveThePaddleZone() {
        val cells = listOf(2 to 2, 6 to 5, 10 to 9)   // all inside the round window
        val level = Brick.levelOf(cellFrame(cells))
        assertEquals(cells.map { it to WHITE }.toMap(), level)
    }

    @Test fun levelOfDropsThePaddleZoneAndOutsideCorners() {
        val inCircleRow10 = (0 until 13).filter { inCircle(13, it, 10) }
        val outside = (0 until 13).flatMap { x -> (0 until 13).map { y -> x to y } }.filter { (x, y) -> !inCircle(13, x, y) }
        val level = Brick.levelOf(cellFrame(inCircleRow10.map { it to 10 } + outside))
        assertTrue("row 10+ never holds bricks: ${level.keys}", level.isEmpty())
    }

    @Test fun levelOfKeepsAuthoredBrightness() {
        val level = Brick.levelOf(cellFrame(listOf(5 to 4), v = 120))
        assertEquals(120, level[5 to 4])
    }

    @Test fun anEmptyDrawingIsEmptySoTheLoaderCanFallBack() {
        assertTrue(Brick.levelOf(com.jero009.openglyph.matrix.Frame(169)).isEmpty())
    }

    @Test fun theBuiltInLevelIsTheHistoricTwoRows() {
        val expected = buildMap {
            for (bx in 3..8) { put(bx to 3, 255); put(bx to 4, 150) }
        }
        assertEquals(expected, Brick.DEFAULT_LEVEL)
        assertEquals(12, Brick().bricks.size)
    }

    @Test fun aCustomLevelIsPlayableEndToEnd() {
        val level = mapOf(5 to 5 to 255, 6 to 5 to 150, 7 to 6 to 255)
        val b = Brick(level = level, rnd = Random(1))
        assertEquals(level, b.bricks.toMap())
        assertFalse(b.over)
        b.bricks.clear()                       // last brick gone -> the win check must fire
        b.step(16, 0f, 0f)
        assertTrue(b.won)
        assertTrue(b.bricks.isEmpty())
    }

    @Test fun customBricksRenderAtTheirAuthoredBrightness() {
        val b = Brick(level = mapOf(6 to 3 to 255, 6 to 5 to 120), rnd = Random(2))
        val f = b.step(0, 0f, 0f)
        assertEquals(255, f[3 * 13 + 6])
        assertEquals(120, f[5 * 13 + 6])
    }
}
