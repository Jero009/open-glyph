package com.jero009.openglyph.presets

import android.content.Context
import android.os.BatteryManager
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import com.jero009.openglyph.matrix.inCircle

// wp:b10-presets
// WP-B10 battery live design: a clockwise percent ring (radius 5, the unique band cells
// ordered from 12 o'clock) + the number as 3x5 digit dots in the centre band. Pure geometry, JVM tested
// (37% -> ceil(37%) of the ring lit + 17 digit dots). The live percent is a process-wide cache the
// AOD toy refreshes each tick - the render lambda itself stays android-free so the frame
// maths is JVM testable.

object BatteryFrame {
    const val RING_R = 5.0
    const val RING_SEGMENTS = 36
    const val DIGIT_X0 = 3      // two 3x5 digits + gap = 7 wide, centred on 13
    const val DIGIT_Y0 = 4

    /** The ring's cells, clockwise from 12 o'clock: every in-circle cell whose centre sits
     *  within half a cell of [RING_R], ordered by angle (so the path has no duplicates). */
    fun ringPath(n: Int): List<Pair<Int, Int>> {
        val c = (n - 1) / 2.0
        return (0 until n).flatMap { y -> (0 until n).map { x -> x to y } }
            .filter { (x, y) -> inCircle(n, x, y) && kotlin.math.abs(kotlin.math.hypot(x - c, y - c) - RING_R) <= 0.5 }
            .sortedBy { (x, y) -> val a = kotlin.math.atan2(x - c, c - y); if (a < 0) a + 2 * kotlin.math.PI else a }
    }

    /** The cells lit for [percent]: the first ceil(path * pct) cells of the clockwise path. */
    fun ringCells(n: Int, percent: Int): Set<Pair<Int, Int>> {
        val p = percent.coerceIn(0, 100)
        val path = ringPath(n)
        val lit = (path.size * p + 99) / 100        // round up: 37% of 28 -> 11
        return path.take(lit).toSet()
    }

    /** Digit dots only (no ring): the percent number centred in the 5-row band. */
    fun digitCells(n: Int, percent: Int): List<Pair<Int, Int>> {
        val g = Grid(n)
        g.text("%d".format(percent.coerceIn(0, 100)), DIGIT_X0, DIGIT_Y0)
        return g.px.withIndex().filter { it.value > 0 }.map { it.index % n to it.index / n }
    }

    fun batteryFrame(n: Int, percent: Int): Frame = Grid(n).apply {
        for ((x, y) in ringCells(n, percent)) set(x, y)
        text("%d".format(percent.coerceIn(0, 100)), DIGIT_X0, DIGIT_Y0)
    }.frame()

    // ---- live percent: cached process-wide, refreshed by the AOD toy's tick ----

    @Volatile var cachedPercent: Int = 0

    fun refresh(ctx: Context) {
        val cap = runCatching {
            (ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager)
                ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        }.getOrNull() ?: return
        if (cap in 1..100) cachedPercent = cap
    }

    fun livePercent(): Int = cachedPercent.coerceIn(0, 100)
}
// /wp:b10-presets
