package com.jero009.openglyph.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-B5 (Museum 16.5): orientation/tilt state machine over the A1 gravity tracker's estimate.
 *  Pure: synthetic gravity vectors at the real 250 ms orientation cadence. Covers face-down
 *  detection (angle to the inverted face-up reference below the sensitivity threshold),
 *  turned-over > 60 degrees with the 150 ms tilt persist, pick-up = tilted and not back
 *  within 2500 ms, and the face-up reference capture. */
class OrientationTest {

    companion object {
        /** Orientation updates every 250 ms - the tests drive the real cadence. */
        private const val STEP = 250L
        private const val G = 9.8
    }

    private fun flat() = Vec3(0.0, 0.0, G)

    private fun faceDown() = Vec3(0.0, 0.0, -G)

    /** Lying on its left edge: gravity fully along x (90 degrees from face-up). */
    private fun onSide() = Vec3(G, 0.0, 0.0)

    private fun feed(o: Orientation, v: Vec3, t0: Long, n: Int): List<OrientationEvent> {
        val events = ArrayList<OrientationEvent>()
        for (i in 0 until n) o.onSample(v, t0 + i * STEP)?.let { events.add(it) }
        return events
    }

    @Test
    fun `face-up reference is captured automatically from a flat face-up device`() {
        val o = Orientation(Sensitivity.MEDIUM)
        assertNull(o.onSample(flat(), 0L))                  // seeds the reference
        assertTrue(o.reference != null)
        assertFalse(o.isFaceDown())
        assertFalse(o.isTilted())
    }

    @Test
    fun `face-down fires once when the device is inverted past the sensitivity angle`() {
        val o = Orientation(Sensitivity.MEDIUM)
        o.onSample(flat(), 0L)
        val events = feed(o, faceDown(), 1000, 4)
        assertEquals(listOf(OrientationEvent.FACE_DOWN), events)   // exactly once
        assertTrue(o.isFaceDown())
        // a small wobble near face-down stays face-down without re-firing
        assertTrue(feed(o, Vec3(0.5, -0.5, -G), 3000, 2).isEmpty())
    }

    @Test
    fun `turned over more than 60 degrees persists 150 ms and fires tilt once`() {
        val o = Orientation(Sensitivity.MEDIUM)
        o.onSample(flat(), 0L)
        // checks run at the 250 ms cadence: the first check after the flip is past 150 ms
        val events = feed(o, onSide(), 1000, 3)
        assertEquals(listOf(OrientationEvent.TILT), events)
        assertTrue(o.isTilted())
        assertFalse(o.isFaceDown())   // 90 deg on the side is not face-down
    }

    @Test
    fun `a tilt shorter than the persist window and a return to flat fire nothing`() {
        val o = Orientation(Sensitivity.MEDIUM)
        o.onSample(flat(), 0L)
        // tilted at t=1000, back flat before the first check at t=1250 (< 150 ms persist... and
        // never sampled while tilted at a check time)
        o.onSample(onSide(), 1000L)
        assertTrue(feed(o, flat(), 1250, 4).isEmpty())
        assertFalse(o.isTilted())
    }

    @Test
    fun `pick-up fires when tilted and not back within 2500 ms`() {
        val o = Orientation(Sensitivity.MEDIUM)
        o.onSample(flat(), 0L)
        val events = feed(o, onSide(), 1000, 14)   // 3.5 s held tilted off the table
        assertEquals(listOf(OrientationEvent.TILT, OrientationEvent.PICKUP), events)
    }

    @Test
    fun `returning flat inside the pick-up window cancels pick-up`() {
        val o = Orientation(Sensitivity.MEDIUM)
        o.onSample(flat(), 0L)
        // tilted at t=1000 (TILT fires at the t=1250 check), back flat at t=1500 (< 2500 ms
        // after the tilt started)
        val tiltedPhase = feed(o, onSide(), 1000, 2)
        val events = feed(o, flat(), 1500, 12)
        assertEquals(listOf(OrientationEvent.TILT), tiltedPhase)   // tilt fired while tilted
        assertEquals(emptyList<OrientationEvent>(), events)        // pick-up never
    }

    @Test
    fun `no events without a face-up reference`() {
        val o = Orientation(Sensitivity.MEDIUM)
        // first sample is face-down-ish and never flat: no reference, no events
        assertTrue(feed(o, faceDown(), 0, 6).isEmpty())
    }

    @Test
    fun `reset clears reference and state`() {
        val o = Orientation(Sensitivity.MEDIUM)
        o.onSample(flat(), 0L)
        feed(o, faceDown(), 1000, 2)
        assertTrue(o.isFaceDown())
        o.reset()
        assertNull(o.reference)
        assertFalse(o.isFaceDown())
    }

    @Test
    fun `angleBetweenDeg helper matches expectations`() {
        assertEquals(0.0, angleBetweenDeg(flat(), flat()), 1e-9)
        assertEquals(180.0, angleBetweenDeg(flat(), faceDown()), 1e-6)
        assertEquals(90.0, angleBetweenDeg(flat(), onSide()), 1e-6)
    }
}
