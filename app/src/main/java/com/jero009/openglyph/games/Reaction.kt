package com.jero009.openglyph.games

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import kotlin.math.sin
import kotlin.random.Random

/**
 * Random 1 to 5 s wait with a breathing dot, then a full flash; the first tap after the flash wins,
 * tapping early loses. Two players use the left and right halves of the screen.
 */
class Reaction(private val rnd: Random = Random.Default) : Game {
    internal var state = WAIT; private set
    internal var waitMs = rnd.nextLong(1000, 5001); internal set
    internal var t = 0L; private set
    var winner = 0; private set      // 1 or 2, 0 = nobody tapped in time
    var early = false; private set
    override val over get() = state == DONE

    override fun step(dtMs: Long, tiltX: Float, tiltY: Float): Frame {
        t += dtMs
        if (state == WAIT && t >= waitMs) { state = GO; t = 0 }
        else if (state == GO && t > TIMEOUT_MS) state = DONE
        return draw()
    }

    override fun onTap(xFraction: Float) {
        val side = if (xFraction < 0.5f) 1 else 2
        when (state) {
            WAIT -> { winner = 3 - side; early = true; state = DONE }
            GO -> { winner = side; state = DONE }
        }
    }

    override fun status() = when {
        early -> "player $winner wins · other tapped early"
        winner == 0 -> "nobody tapped"
        over -> "player $winner wins!"
        else -> "wait for the flash"
    }

    private fun draw() = Grid(13).apply {
        when (state) {
            WAIT -> set(6, 6, (100 + 90 * sin(t / 250f)).toInt().coerceIn(30, 255))
            GO -> for (y in 0 until 13) for (x in 0 until 13) set(x, y)
            else -> {
                if (winner == 0) for (x in 5..7) set(x, 6) else text("$winner", 5, 4)
            }
        }
    }.frame()

    private companion object {
        const val WAIT = 0
        const val GO = 1
        const val DONE = 2
        const val TIMEOUT_MS = 3000L
    }
}
