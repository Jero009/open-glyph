package com.jero009.openglyph.games

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import kotlin.math.roundToInt

/** Ball rolls with gravity from the tilt through dim walls into the goal hole. */
class Labyrinth(private val layout: Int = 0) : Game {
    private val start = LAYOUTS[layout.coerceIn(0, LAYOUTS.size - 1)].first
    private val goal = LAYOUTS[layout.coerceIn(0, LAYOUTS.size - 1)].second
    private val walls = buildSet {
        for ((x1, y1, x2, y2) in WALLS[layout.coerceIn(0, WALLS.size - 1)]) {
            for (x in minOf(x1, x2)..maxOf(x1, x2)) for (y in minOf(y1, y2)..maxOf(y1, y2)) add(x to y)
        }
    }
    internal var x = start.first.toFloat(); internal set
    internal var y = start.second.toFloat(); internal set
    internal var vx = 0f; internal set
    internal var vy = 0f; internal set
    private var tick = 0
    override val over get() = won
    var won = false; private set

    override fun step(dtMs: Long, tiltX: Float, tiltY: Float): Frame {
        tick++
        if (!over) {
            val dt = dtMs / 1000f
            val k = (dt * 6f).coerceAtMost(1f)
            vx += (tiltX * SPEED - vx) * k
            vy += (tiltY * SPEED - vy) * k
            val nx = (x + vx * dt).coerceIn(2f, 10f)
            if ((nx.roundToInt() to y.roundToInt()) in walls) vx = 0f else x = nx
            val ny = (y + vy * dt).coerceIn(2f, 10f)
            if ((x.roundToInt() to ny.roundToInt()) in walls) vy = 0f else y = ny
            if ((goal.first - x) * (goal.first - x) + (goal.second - y) * (goal.second - y) < 0.7f * 0.7f) won = true
        }
        return draw()
    }

    override fun status() = if (won) "GOAL!" else ""

    private fun draw() = Grid(13).apply {
        for ((wx, wy) in walls) set(wx, wy, WALL_DIM)
        set(goal.first, goal.second, if (tick / 4 % 2 == 0) 255 else 110)
        set(x.roundToInt(), y.roundToInt())
    }.frame()

    private companion object {
        const val SPEED = 6f
        const val WALL_DIM = 90

        // hand-authored straight segments (x1, y1, x2, y2) inside the central 9x9
        val WALLS = listOf(
            listOf(intArrayOf(2, 5, 7, 5), intArrayOf(8, 6, 8, 7)),
            listOf(intArrayOf(5, 5, 10, 5), intArrayOf(6, 6, 6, 9)),
            listOf(intArrayOf(2, 4, 8, 4), intArrayOf(4, 6, 10, 6), intArrayOf(2, 8, 8, 8)),
        )
        val LAYOUTS = listOf(3 to 3 to (9 to 9), 9 to 3 to (3 to 9), 3 to 3 to (6 to 10))
    }
}
