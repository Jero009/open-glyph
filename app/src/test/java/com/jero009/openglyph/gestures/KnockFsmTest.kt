package com.jero009.openglyph.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-B5 (Museum 16.5): the 7-state knock FSM over recorded sample arrays. The tests drive the
 *  real 10 ms sensor period. A physical knock is modelled as a one-sample spike and its
 *  next-sample return (both deltas equal): the return spike lands inside the 30 ms bounce
 *  window and must be absorbed, not counted. */
class KnockFsmTest {

    companion object {
        private const val STEP = 10L          // the B5 sensor period
        private const val BASE = 9.8          // resting z
        private const val MIN_GAP = 70L       // clamp(0.45*10+39, 70, 120)
        private const val MAX_GAP = (1.7 * KNOCK_DEFAULT_PERIOD_MS).toLong()   // 425
        private const val SETTLE = MAX_GAP + KNOCK_SETTLE_EXTRA_MS             // 605
    }

    /** One physical knock at [t0]: a spike to BASE+[peak] and the return sample (the return
     *  delta lands 10 ms later and is absorbed as a bounce). */
    private fun knock(f: KnockFsm, t0: Long, peak: Double): List<KnockEvent> {
        val ev = ArrayList<KnockEvent>()
        f.onSample(0.0, 0.0, BASE + peak, t0, 0L)?.let { ev.add(it) }
        f.onSample(0.0, 0.0, BASE, t0 + STEP, 0L)?.let { ev.add(it) }
        return ev
    }

    private fun quiet(f: KnockFsm, t0: Long, n: Int) {
        for (i in 0 until n) f.onSample(0.0, 0.0, BASE, t0 + i * STEP, 0L)
    }

    @Test
    fun `double knock fires once on settle after two hits in the window`() {
        val f = KnockFsm(Sensitivity.MEDIUM)
        quiet(f, 0, 20)
        assertTrue(knock(f, 500, 12.0).isEmpty())                       // k1, nothing yet
        assertTrue(knock(f, 500 + 200, 12.0).isEmpty())                 // k2 (200 <= maxGap)
        val ev = ArrayList<KnockEvent>()
        for (i in 0 until ((SETTLE - 200) / STEP + 2).toInt())
            f.onSample(0.0, 0.0, BASE, 900 + i * STEP, 0L)?.let { ev.add(it) }
        assertEquals(listOf(KnockEvent.DOUBLE), ev)
    }

    @Test
    fun `triple knock fires immediately on the third hit and the fourth is discarded`() {
        val f = KnockFsm(Sensitivity.MEDIUM)
        quiet(f, 0, 20)
        assertTrue(knock(f, 500, 12.0).isEmpty())
        assertTrue(knock(f, 650, 12.0).isEmpty())
        assertEquals(listOf(KnockEvent.TRIPLE), knock(f, 800, 12.0))
        // a fourth hit during settle is discarded
        quiet(f, 1000, 5)
        assertTrue(knock(f, 1300, 12.0).isEmpty())
    }

    @Test
    fun `a return spike within 30 ms is a bounce, not a second hit`() {
        val f = KnockFsm(Sensitivity.MEDIUM)
        quiet(f, 0, 20)
        // knock() already includes the bounce pair: only ONE hit may have registered
        assertTrue(knock(f, 500, 12.0).isEmpty())
        quiet(f, 700, (SETTLE / STEP + 1).toInt())
        assertNull(f.onSample(0.0, 0.0, BASE, 1400, 0L))   // settle fires nothing for a single
        // if the bounce had been counted, the pattern would have ended DOUBLE above (it didn't)
    }

    @Test
    fun `magnitude ratio over 5 rejects the pattern`() {
        val f = KnockFsm(Sensitivity.MEDIUM)
        quiet(f, 0, 20)
        assertTrue(knock(f, 500, 60.0).isEmpty())         // peak 60
        // peak 11: ratio 5.45 > 5 -> the pattern is rejected on the second hit
        assertNull(f.onSample(0.0, 0.0, BASE + 11.0, 650, 0L))
        assertEquals("too unlike", f.lastRejectReason)
        assertNull(f.onSample(0.0, 0.0, BASE, 660, 0L))   // the ring-down return
        quiet(f, 800, (SETTLE / STEP + 1).toInt())
        assertNull(f.onSample(0.0, 0.0, BASE, 1600, 0L))  // no DOUBLE from a rejected pattern
    }

    @Test
    fun `sustained movement rejects hits`() {
        val f = KnockFsm(Sensitivity.MEDIUM)
        quiet(f, 0, 20)
        // hand motion: alternating x raises the fast EMA well above the 0.25 moving threshold
        for (i in 0 until 40) {
            val x = if (i % 2 == 0) 16.0 else -16.0
            f.onSample(x, 0.0, BASE, 500 + i * STEP, 0L)
        }
        assertNull(f.onSample(0.0, 0.0, BASE + 12, 1100, 0L))   // spike while moving
        assertEquals("moving", f.lastRejectReason)
    }

    @Test
    fun `hits off the normal axis are rejected by the z-share check`() {
        val f = KnockFsm(Sensitivity.MEDIUM)
        quiet(f, 0, 20)
        // spike entirely along x, 300 ms after the last quiet sample (< the 200 ms gap drop)
        assertNull(f.onSample(12.0 + 0.0, 0.0, BASE, 300, 0L))
        assertEquals("not on normal axis", f.lastRejectReason)
    }

    @Test
    fun `phone turning more than 15 degrees between knocks rejects the pattern`() {
        val f = KnockFsm(Sensitivity.MEDIUM)
        quiet(f, 0, 20)
        assertTrue(knock(f, 600, 12.0).isEmpty())
        // between the knocks the phone rotates onto its side (90 degrees) with per-sample
        // deltas small enough to stay background noise
        quiet(f, 700, 5)
        for (i in 0..40) {
            val s = i / 40.0
            f.onSample(BASE * s, 0.0, BASE * (1 - s), 760 + i * STEP, 0L)
        }
        assertNull(f.onSample(0.0, 0.0, BASE + 12, 1200, 0L))
        assertEquals("turned between knocks", f.lastRejectReason)
    }

    @Test
    fun `while a timer is ringing one faint knock is accepted`() {
        val f = KnockFsm(Sensitivity.MEDIUM)
        quiet(f, 0, 20)
        f.timerRinging = true
        // 6 m/s^2: inside the too-soft band 0.4x..1x of the MEDIUM threshold (10)
        assertEquals(listOf(KnockEvent.FAINT), knock(f, 500, 6.0))
        // one per ring: a second faint knock is dropped
        quiet(f, 700, 10)
        assertTrue(knock(f, 900, 6.0).isEmpty())
        // a fresh ring re-arms the faint knock
        f.timerRinging = false
        quiet(f, 1100, 10)
        f.timerRinging = true
        assertEquals(listOf(KnockEvent.FAINT), knock(f, 1300, 6.0))
    }

    @Test
    fun `a hit within 2 s of a volume key press is rejected`() {
        val f = KnockFsm(Sensitivity.MEDIUM)
        quiet(f, 0, 20)
        // 300 ms after the last quiet sample (a < 200 ms gap so the spike is not dropped)
        assertNull(f.onSample(0.0, 0.0, BASE + 12, 300, 100L))
        assertEquals("volume", f.lastRejectReason)
    }

    @Test
    fun `too-soft hits below the band and the window bounds hold`() {
        val f = KnockFsm(Sensitivity.MEDIUM)
        quiet(f, 0, 20)
        // far below the band (0.4*10 = 4): plain background noise, nothing at all
        assertTrue(knock(f, 500, 1.0).isEmpty())
        // second knock after the max gap starts a NEW pattern, and the stale single is dropped
        assertTrue(knock(f, 500 + MAX_GAP + 100, 12.0).isEmpty())
        assertTrue(knock(f, 500 + MAX_GAP + 100 + 200, 12.0).isEmpty())
        var double = false
        for (i in 0 until ((SETTLE - 200) / STEP + 2).toInt())
            if (f.onSample(0.0, 0.0, BASE, 2000 + i * STEP, 0L) == KnockEvent.DOUBLE) double = true
        assertTrue(double)
    }

    @Test
    fun `reset clears the pattern and emas`() {
        val f = KnockFsm(Sensitivity.MEDIUM)
        quiet(f, 0, 20)
        knock(f, 500, 12.0)
        f.reset()
        quiet(f, 1000, 30)
        assertTrue(knock(f, 1600, 12.0).isEmpty())
    }
}
