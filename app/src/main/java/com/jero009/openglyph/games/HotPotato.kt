package com.jero009.openglyph.games

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * A jittering potato with a random 6 to 14 s fuse. Shake passes it on (resets the fuse);
 * if it blows the matrix bursts and shows a sad face; tap restarts.
 */
class HotPotato(private val rnd: Random = Random.Default) : Game {
    var passes = 0; private set
    internal var fuseMs = newFuse(); private set
    internal var remaining = fuseMs; private set
    private var blown = false
    private var burstT = 0f
    private var tick = 0
    override val over get() = blown

    private fun newFuse() = rnd.nextLong(6000, 14001)

    override fun step(dtMs: Long, tiltX: Float, tiltY: Float): Frame {
        tick++
        if (!blown) {
            remaining -= dtMs
            if (remaining <= 0) { blown = true; burstT = 0f }
        } else burstT += dtMs
        return draw()
    }

    override fun onShake() {
        if (blown) return
        passes++
        fuseMs = newFuse()
        remaining = fuseMs
    }

    override fun onTap(xFraction: Float) { if (blown) restart() }

    fun restart() { blown = false; passes = 0; fuseMs = newFuse(); remaining = fuseMs }

    override fun status() = when {
        blown -> "BOOM!"
        else -> "passes $passes · ${String.format(java.util.Locale.US, "%.1f", remaining / 1000f)} s"
    }

    private fun draw() = Grid(13).apply {
        when {
            !blown -> {
                val j = JITTER[tick % JITTER.size]
                val ring = if (remaining < 3000 && tick % 2 == 0) 90 else 170
                for ((dx, dy) in BLOB) set(6 + j[0] + dx, 6 + j[1] + dy, if (dx == 0 && dy == 0) 255 else ring)
            }
            burstT < 800f -> {
                val r = (burstT / 200).toInt() + 2
                for (a in 0 until 12) {
                    val ang = PI * a / 6
                    set(6 + (cos(ang) * r).roundToInt(), 6 + (sin(ang) * r).roundToInt())
                }
            }
            else -> for ((fx, fy) in SAD_FACE) set(fx, fy)
        }
    }.frame()

    private companion object {
        val BLOB = listOf(0 to 0, -1 to 0, 1 to 0, 0 to -1, 0 to 1)
        val JITTER = listOf(intArrayOf(0, 0), intArrayOf(1, 0), intArrayOf(0, 1), intArrayOf(-1, 0), intArrayOf(0, -1))
        val SAD_FACE = listOf(4 to 5, 8 to 5, 4 to 8, 5 to 7, 6 to 7, 7 to 7, 8 to 8)
    }
}
