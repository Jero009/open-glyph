package com.jero009.openglyph.status

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.matrix.inCircle
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-A2: the charging battery ring - fraction maps to dot count, only dark in-circle dots
 *  carry the ring, lit design dots and out-of-window dots are never overwritten. */
class ChargingRingTest {

    private fun darkFrame(n: Int) = Frame(n * n)   // all zeros: every in-circle dot is ringable

    @Test fun fraction_zero_noRing_full_allDots() {
        val out0 = chargingRingFrame(darkFrame(13), 0.0, 13)
        assertTrue(out0.all { it == 0 })
        val n = 13
        val total = (0 until n * n).count { inCircle(n, it % n, it / n) }
        val out1 = chargingRingFrame(darkFrame(13), 1.0, 13)
        assertEquals(total, out1.count { it == RING_BRIGHTNESS })
    }

    @Test fun halfFraction_halfOfTheDots() {
        val n = 13
        val total = (0 until n * n).count { inCircle(n, it % n, it / n) }
        val out = chargingRingFrame(darkFrame(13), 0.5, 13)
        assertEquals((0.5 * total).roundToInt(), out.count { it == RING_BRIGHTNESS })
    }

    @Test fun fraction_clamped() {
        val over = chargingRingFrame(darkFrame(13), 1.7, 13)
        val full = chargingRingFrame(darkFrame(13), 1.0, 13)
        assertTrue(over.contentEquals(full))
        assertTrue(chargingRingFrame(darkFrame(13), -0.5, 13).all { it == 0 })
    }

    @Test fun litDesignDots_neverOverwritten() {
        // a design that fills the whole round window at WHITE: the ring has no dark dots to take
        val n = 13
        val lit = Frame(n * n) { i -> if (inCircle(n, i % n, i / n)) WHITE else 0 }
        val out = chargingRingFrame(lit, 1.0, 13)
        assertTrue(out.contentEquals(lit))
    }

    @Test fun dimDots_ringable_brightDots_not() {
        val n = 13
        // exactly one dark dot and one 33-bright dot inside the window: ring 1.0 takes only the dark one
        val f = Frame(n * n)
        var darkIdx = -1; var brightIdx = -1
        outer@ for (y in 0 until n) for (x in 0 until n) {
            if (inCircle(n, x, y)) {
                if (darkIdx == -1) { darkIdx = y * n + x; continue }
                brightIdx = y * n + x
                break@outer
            }
        }
        f[darkIdx] = 32          // exactly at the cap: ringable
        f[brightIdx] = 33        // one over: protected
        val out = chargingRingFrame(f, 1.0, 13)
        assertEquals(RING_BRIGHTNESS, out[darkIdx])
        assertEquals(33, out[brightIdx])
    }

    @Test fun outOfWindowDots_neverTouched() {
        val n = 13
        val f = Frame(n * n) { 5 }    // even corners carry an authored value
        val out = chargingRingFrame(f, 1.0, 13)
        for (i in out.indices) {
            val x = i % n; val y = i / n
            if (!inCircle(n, x, y)) assertEquals(5, out[i])
        }
    }

    @Test fun sweep_startsAtTwelveOclock_clockwise() {
        val n = 13
        val total = (0 until n * n).count { inCircle(n, it % n, it / n) }
        val out = chargingRingFrame(darkFrame(13), 2.0 / total, 13)   // exactly 2 dots lit
        val lit = out.withIndex().filter { it.value == RING_BRIGHTNESS }.map { it.index }
        assertEquals(2, lit.size)
        // the two lit dots must sit at the top of the round window (smallest y inside the circle)
        val minY = lit.minOf { it / n }
        assertTrue(lit.all { it / n <= minY + 1 })
    }
}
