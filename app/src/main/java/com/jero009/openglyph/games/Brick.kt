package com.jero009.openglyph.games

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import com.jero009.openglyph.matrix.inCircle
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/** Two rows of six bricks (or a custom drawn level, v2.7), paddle on row 11 follows the tilt,
 *  three lives, clear all bricks to win. [level] maps brick cell -> authored brightness; the
 *  paddle zone (row >= 10) never holds bricks ([levelOf] drops it, empty levels fall back to
 *  [DEFAULT_LEVEL] where they are loaded). */
class Brick(private val rnd: Random = Random.Default,
            level: Map<Pair<Int, Int>, Int> = DEFAULT_LEVEL) : Game {
    val bricks = level.toMutableMap()
    var lives = 3; private set
    var won = false; private set
    var lost = false; private set
    override val over get() = won || lost
    var px = 6f; internal set
    internal var x = 6f; internal var y = 9f
    internal var vx = 0f; internal var vy = 0f

    init {
        serve()
    }

    internal fun serve() {
        x = px; y = 9f
        vx = rnd.nextFloat() * 4f - 2f
        vy = -6f
    }

    override fun step(dtMs: Long, tiltX: Float, tiltY: Float): Frame {
        if (!over) {
            val dt = dtMs / 1000f
            px = (6f + tiltX * 4f).coerceIn(3f, 9f)
            x += vx * dt; y += vy * dt
            if (x < 2.5f) { x = 2.5f; vx = abs(vx) }
            if (x > 9.5f) { x = 9.5f; vx = -abs(vx) }
            if (y < 2.5f) { y = 2.5f; vy = abs(vy) }
            val cell = x.roundToInt() to y.roundToInt()
            if (cell in bricks) {
                bricks.remove(cell)
                vy = -vy
            }
            if (y >= 10f && vy > 0) {
                if (abs(x - px) <= 1.5f) { y = 10f; vy = -abs(vy); vx = (x - px) * 2f }
                else if (y > 11.5f) {
                    lives--
                    if (lives <= 0) lost = true else serve()
                }
            }
            if (bricks.isEmpty()) won = true
        }
        return draw()
    }

    override fun status() = when {
        won -> "CLEARED!"
        lost -> "GAME OVER"
        else -> "lives $lives · bricks ${bricks.size}"
    }

    private fun draw(): Frame {
        val pi = px.roundToInt(); val bi = x.roundToInt(); val bj = y.roundToInt()
        return Grid(13).apply {
            for ((cell, v) in bricks) set(cell.first, cell.second, v)
            for (dx in -1..1) set(pi + dx, 11)
            if (!over) set(bi, bj)
            for (i in 0 until lives) set(2 + i, 6)
        }.frame()
    }

    companion object {
        /** The built-in layout: rows 3 and 4, columns 3..8, shaded by row. */
        val DEFAULT_LEVEL: Map<Pair<Int, Int>, Int> = buildMap {
            for (bx in 3..8) { put(bx to 3, 255); put(bx to 4, 150) }
        }

        /** Pure (JVM tested): a drawn 13x13 frame -> the level map. Lit dots become bricks at
         *  their authored brightness; dots in the paddle zone (row >= 10) or outside the round
         *  window are dropped (invisible and unreachable cells would only confuse the win check). */
        fun levelOf(frame: Frame): Map<Pair<Int, Int>, Int> = buildMap {
            for (y in 0..9) for (x in 0 until 13) {
                val v = frame.getOrNull(y * 13 + x) ?: 0
                if (v > 0 && inCircle(13, x, y)) put(x to y, v)
            }
        }
    }
}
