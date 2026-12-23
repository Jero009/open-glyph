package com.jero009.openglyph.gestures

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-A1: the stillness arm window - 500 ms quiet arms, any movement resets, a spike inside
 *  the window must NOT leave the detector armed. */
class StillnessTest {

    @Test fun quietSamples_armAfter500ms() {
        val s = Stillness()
        assertFalse(s.onSample(0, 0.0, 0.0))
        assertFalse(s.onSample(499, 0.0, 0.0))
        assertTrue(s.onSample(500, 0.0, 0.0))
        assertTrue(s.onSample(700, 0.0, 0.0))
    }

    @Test fun spikeInsideTheWindow_resetsAndDisarms() {
        val s = Stillness()
        s.onSample(0, 0.0, 0.0)
        assertTrue(s.onSample(600, 0.0, 0.0))     // armed
        // a spike: gravity shift over 1.2 m/s^2 -> window resets, not armed again until 500 ms quiet
        assertFalse(s.onSample(620, 2.0, 0.0))
        assertFalse(s.onSample(900, 0.0, 0.0))
        assertTrue(s.onSample(1120, 0.0, 0.0))    // 500 ms after the spike
    }

    @Test fun deltaEmaSpike_countsAsMovement() {
        val s = Stillness()
        s.onSample(0, 0.0, 0.0)
        assertTrue(s.onSample(600, 0.0, 0.0))
        assertFalse(s.onSample(620, 0.0, 0.4))    // delta-EMA above 0.35 = movement
        assertFalse(s.onSample(900, 0.0, 0.0))
        assertTrue(s.onSample(1120, 0.0, 0.0))
    }

    @Test fun belowThresholdValues_areNotMovement() {
        val s = Stillness()
        s.onSample(0, 0.0, 0.0)
        // shift 1.0 < 1.2 and delta 0.3 < 0.35: sensor noise, stillness keeps growing
        assertTrue(s.onSample(500, 1.0, 0.3))
    }

    @Test fun firstSample_neverArms() {
        val s = Stillness()
        assertFalse(s.onSample(10_000, 0.0, 0.0))
    }
}
