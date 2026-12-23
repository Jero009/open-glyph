package com.jero009.openglyph.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-A1: dt-based gravity EMA - settling within 2 s of a pose change, gap dropping. */
class GravityTrackerTest {

    private fun still(tracker: GravityTracker, x: Double, y: Double, z: Double, t0: Long, n: Int, stepMs: Long = 20L) {
        for (i in 0 until n) tracker.onSample(x, y, z, t0 + i * stepMs)
    }

    @Test fun firstSample_seeds() {
        val t = GravityTracker()
        val g = t.onSample(0.0, 0.0, 9.8, 100)
        assertEquals(Vec3(0.0, 0.0, 9.8), g)
        assertEquals(0.0, t.lastShift, 1e-9)
    }

    @Test fun ema_convergesTowardNewPose_within2s() {
        val t = GravityTracker()
        still(t, 0.0, 0.0, 9.8, t0 = 0, n = 30)                       // 600 ms face-up settle
        // flip: gravity now along -z (face down); EMA must get most of the way in 2 s
        var last = t.onSample(0.0, 0.0, -9.8, 600)!!
        for (i in 1..99) last = t.onSample(0.0, 0.0, -9.8, 600 + i * 20L)!!
        assertTrue("z after 2 s = ${last.z}, expected < -6", last.z < -6.0)
        assertTrue(last.z > -9.8)   // asymptotic, never fully there
    }

    @Test fun gapOver200ms_dropsSample_andResyncsOnNext() {
        val t = GravityTracker()
        still(t, 0.0, 0.0, 9.8, t0 = 0, n = 10)
        assertNull(t.onSample(0.0, 0.0, -9.8, 0 + 9 * 20 + 201))      // gap 201 ms -> dropped
        val g = t.onSample(0.0, 0.0, -9.8, 0 + 9 * 20 + 221)          // next sample seeds fresh
        assertEquals(Vec3(0.0, 0.0, -9.8), g)
    }

    @Test fun shift_reportsPerSampleChange() {
        val t = GravityTracker()
        t.onSample(0.0, 0.0, 9.8, 0)
        t.onSample(0.0, 0.0, 9.8, 20)          // stationary: shift ~ 0
        assertTrue(t.lastShift < 0.01)
        t.onSample(3.0, 0.0, 9.8, 40)          // lateral kick: measurable shift
        assertTrue(t.lastShift > 0.01)
    }

    @Test fun magnitude_consistent() {
        assertEquals(9.8, Vec3(0.0, 0.0, 9.8).magnitude(), 1e-9)
        assertEquals(9.8, Vec3(9.8, 0.0, 0.0).magnitude(), 1e-9)
    }
}
