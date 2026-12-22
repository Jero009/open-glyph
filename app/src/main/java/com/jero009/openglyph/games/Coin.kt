package com.jero009.openglyph.games

import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Idle spinning coin; shake or tap flips (8 frame toss) and shows H or T. v2.7: [idleGlyph],
 *  [headsGlyph] and [tailsGlyph] replace the built-in spin and faces with gallery glyphs
 *  (idle plays ALL frames at its own per-frame durations, faces show frame 0); the toss itself
 *  stays the built-in flip. Null = built-in. */
class Coin(private val rnd: Random = Random.Default) : Game {
    var idleGlyph: CustomGlyph? = null
    var headsGlyph: CustomGlyph? = null
    var tailsGlyph: CustomGlyph? = null
    private var tick = 0
    private var idleMs = 0L
    internal var tossing = false; private set
    internal var tossT = 0f; private set
    internal var result: Char? = null; internal set

    fun flip() {
        if (tossing) return
        tossing = true
        tossT = 0f
        result = null
    }

    override fun onTap(xFraction: Float) { flip() }
    override fun onShake() { flip() }

    override fun step(dtMs: Long, tiltX: Float, tiltY: Float): Frame {
        tick++
        if (tossing) {
            tossT += dtMs
            if (tossT >= TOSS_MS) { tossing = false; result = if (rnd.nextBoolean()) 'H' else 'T' }
        } else if (result == null) idleMs += dtMs   // the custom idle animation's playback clock
        return draw()
    }

    override fun status() = when {
        tossing -> "flipping..."
        result != null -> result!!.toString()
        else -> ""
    }

    private fun draw(): Frame {
        val face = if (result == 'H') headsGlyph else if (result == 'T') tailsGlyph else null
        if (result != null) return face?.frame ?: Grid(13).apply { letter(result!!, 5, 4) }.frame()
        if (tossing) return tossFrame()
        idleGlyph?.let { g -> return g.frames.getOrElse(g.frameIndexAt(idleMs)) { g.frame } }
        return Grid(13).apply { coin(IDLE_W[tick / 8 % 4], 0) }.frame()
    }

    private fun tossFrame() = Grid(13).apply {
        val i = (tossT / 80).toInt().coerceIn(0, 7)
        val yOff = -(sin(i / 7.0 * PI) * 2).roundToInt()
        coin(TOSS_W[i], yOff)
    }.frame()

    /** Vertical coin outline, half width [w] (0 = edge-on line), lifted by [yOff] rows mid-toss. */
    private fun Grid.coin(w: Int, yOff: Int) {
        for (dy in -3..3) {
            val y = 6 + dy + yOff
            if (w == 0) set(6, y) else { set(6 - w, y); set(6 + w, y); set(6, y, 120) }
        }
    }

    private fun Grid.letter(c: Char, x0: Int, y0: Int) {
        val g = LETTERS[c] ?: return
        for (r in g.indices) for (col in g[r].indices) if (g[r][col] == '1') set(x0 + col, y0 + r)
    }

    private companion object {
        const val TOSS_MS = 640L
        val IDLE_W = listOf(0, 1, 2, 1)
        val TOSS_W = listOf(2, 1, 0, 1, 2, 3, 2, 1)
        val LETTERS = mapOf(
            'H' to listOf("101", "101", "111", "101", "101"),
            'T' to listOf("111", "010", "010", "010", "010"),
        )
    }
}
