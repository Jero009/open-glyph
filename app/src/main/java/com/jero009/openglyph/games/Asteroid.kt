package com.jero009.openglyph.games

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Ship on row 11 steered by the tilt, asteroids fall at increasing speed, survive as long as you can. */
class Asteroid(private val rnd: Random = Random.Default) : Game {
    internal var elapsedMs = 0L; internal set
    var dead = false; private set
    override val over get() = dead
    private var burstT = 0f
    private var spawnIn = 0f
    internal val asteroids = mutableListOf<Pair<Float, Float>>()   // (x, y)
    val scoreSeconds get() = elapsedMs / 1000

    internal fun asteroidSpeed() = 3f + elapsedMs / 1000f * 0.15f

    override fun step(dtMs: Long, tiltX: Float, tiltY: Float): Frame {
        val dt = dtMs / 1000f
        if (!dead) {
            elapsedMs += dtMs
            val sx = (6f + tiltX * 4f).coerceIn(2f, 10f)
            spawnIn -= dtMs / 1000f
            if (spawnIn <= 0f) {
                asteroids += (rnd.nextInt(2, 11)).toFloat() to 1.5f
                spawnIn = (1.2f - (elapsedMs / 1000f * 0.08f)).coerceAtLeast(0.4f)
            }
            val sp = asteroidSpeed()
            asteroids.replaceAll { it.first to it.second + sp * dt }
            if (asteroids.any {
                    val prev = it.second - sp * dt
                    prev > 1.5f && prev <= 11.6f && it.second >= 10.4f && abs(it.first - sx) <= 0.6f
                }) { dead = true; burstT = 0f }
            asteroids.removeAll { it.second > 12f }
            return draw(sx.roundToInt())
        }
        burstT += dtMs
        return draw(6)
    }

    override fun status() = when {
        dead -> "HIT · ${scoreSeconds}s"
        else -> "${scoreSeconds}s"
    }

    private fun draw(shipX: Int) = Grid(13).apply {
        text("%02d".format(scoreSeconds), 3, 1)   // centred x 3..9, fully inside the circle
        if (dead) {
            val r = (burstT / 150).toInt().coerceAtMost(5) + 1
            for (a in 0 until 12) {
                val ang = PI * a / 6
                set(6 + (cos(ang) * r).roundToInt(), 6 + (sin(ang) * r).roundToInt())
            }
        } else {
            for ((ax, ay) in asteroids) set(ax.roundToInt(), ay.roundToInt(), 200)
            set(shipX, 11)
            set(shipX - 1, 11, 150); set(shipX + 1, 11, 150)
        }
    }.frame()
}
