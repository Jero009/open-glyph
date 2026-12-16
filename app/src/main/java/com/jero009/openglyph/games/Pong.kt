package com.jero009.openglyph.games

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/** Player paddle on row 11 vs AI paddle on row 1, ball inside the 9-wide safe zone, first to 5. */
class Pong(private val rnd: Random = Random.Default) : Game {
    var player = 0; internal set
    var ai = 0; internal set
    var px = 6f; internal set                       // paddle centres, x 3..9
    var ax = 6f; internal set
    internal var x = 6f; internal var y = 6f        // ball
    internal var vx = 0f; internal var vy = 0f
    override val over get() = player >= WIN || ai >= WIN
    val score get() = player to ai

    init { serve() }

    internal fun serve() {
        x = 6f; y = 6f
        vx = rnd.nextFloat() * 3f - 1.5f
        vy = if (rnd.nextBoolean()) 5f else -5f
    }

    override fun step(dtMs: Long, tiltX: Float, tiltY: Float): Frame {
        val dt = dtMs / 1000f
        if (!over) {
            px = (6f + tiltX * 4f).coerceIn(3f, 9f)
            val want = x.coerceIn(3f, 9f)
            ax += (want - ax).coerceIn(-AI_SPEED * dt, AI_SPEED * dt)
            x += vx * dt; y += vy * dt
            if (x < LEFT) { x = LEFT; vx = abs(vx) }
            if (x > RIGHT) { x = RIGHT; vx = -abs(vx) }
            if (y >= BOTTOM && vy > 0) {
                if (abs(x - px) <= HALF_PADDLE) { y = BOTTOM; vy = -abs(vy); vx += (x - px) * SPIN }
                else if (y > 11.5f) { player++; serve() }
            }
            if (y <= TOP && vy < 0) {
                if (abs(x - ax) <= HALF_PADDLE) { y = TOP; vy = abs(vy); vx += (x - ax) * SPIN }
                else if (y < 1f) { ai++; serve() }
            }
            vx = vx.coerceIn(-6f, 6f)
        }
        return draw()
    }

    override fun status() = when {
        over && player > ai -> "YOU WIN $player:$ai"
        over -> "AI WINS $player:$ai"
        else -> "$player : $ai"
    }

    private fun draw(): Frame {
        val pi = px.roundToInt(); val ai2 = ax.roundToInt(); val bi = x.roundToInt(); val bj = y.roundToInt()
        return Grid(13).apply {
            for (dx in -1..1) { set(pi + dx, 11); set(ai2 + dx, 1) }
            if (!over) set(bi, bj)
            for (i in 0 until player) set(2, 6 + i)   // score stacks at the middle-row ends
            for (i in 0 until ai) set(10, 6 - i)
        }.frame()
    }

    private companion object {
        const val WIN = 5
        const val TOP = 2f
        const val BOTTOM = 10f
        const val LEFT = 2.5f
        const val RIGHT = 9.5f
        const val HALF_PADDLE = 1.5f
        const val SPIN = 1.5f
        const val AI_SPEED = 5f
    }
}
