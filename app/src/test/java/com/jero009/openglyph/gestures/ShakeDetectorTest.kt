package com.jero009.openglyph.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-A1: the composed shake pipeline - sensitivity thresholds (30/25/20), stillness arm,
 *  volume-key suppression, refractory, end-to-end fire. */
class ShakeDetectorTest {

    companion object {
        /** One 50 ms sample at acceleration (x, y, z). */
        private const val STEP = 50L
    }

    /** Feed a pose until the pipeline arms: n quiet samples, then assert the burst fires. */
    private fun quiet(p: ShakePipeline, x: Double, y: Double, z: Double, t0: Long, n: Int) {
        for (i in 0 until n) p.onSample(x, y, z, t0 + i * STEP, 0L)
    }

    /** A shake burst: magnitude alternates 9.8+[amp] and 9.8, so |dmag| == amp per sample. */
    private fun burst(p: ShakePipeline, t0: Long, n: Int, amp: Double, lastVolumeMs: Long = 0L): Boolean {
        var fired = false
        var up = true
        for (i in 0 until n) {
            val z = if (up) 9.8 + amp else 9.8
            up = !up
            fired = p.onSample(0.0, 0.0, z, t0 + i * STEP, lastVolumeMs).let { if (it) true else fired }
        }
        return fired
    }

    @Test fun sensitivities_mapToThresholds() {
        assertEquals(30.0, Sensitivity.FIRM.thresholdMs2, 1e-9)
        assertEquals(25.0, Sensitivity.MEDIUM.thresholdMs2, 1e-9)
        assertEquals(20.0, Sensitivity.GENTLE.thresholdMs2, 1e-9)
    }

    @Test fun sensitivity_of_parsesStoredString() {
        assertEquals(Sensitivity.FIRM, Sensitivity.of("firm"))
        assertEquals(Sensitivity.FIRM, Sensitivity.of("FIRM"))
        assertEquals(Sensitivity.GENTLE, Sensitivity.of("gentle"))
        assertEquals(Sensitivity.MEDIUM, Sensitivity.of("medium"))
        assertEquals(Sensitivity.MEDIUM, Sensitivity.of(null))
        assertEquals(Sensitivity.MEDIUM, Sensitivity.of("nonsense"))
    }

    @Test fun quietThenBurst_fires() {
        val p = ShakePipeline(Sensitivity.MEDIUM)
        quiet(p, 0.0, 0.0, 9.8, t0 = 0, n = 20)          // 1 s still -> armed
        assertTrue(burst(p, t0 = 1000, n = 12, amp = 26.0))
    }

    @Test fun noStillness_noFire() {
        val p = ShakePipeline(Sensitivity.MEDIUM)
        // burst from the very start: never armed, must not fire
        assertFalse(burst(p, t0 = 0, n = 20, amp = 30.0))
    }

    @Test fun gentle_threshold_firesWhereMediumDoesNot() {
        // a burst whose delta-EMA plateaus ~22: over GENTLE (20), under MEDIUM (25)
        val medium = ShakePipeline(Sensitivity.MEDIUM)
        quiet(medium, 0.0, 0.0, 9.8, 0, 20)
        assertFalse(burst(medium, 1000, n = 26, amp = 22.0))   // |dmag| = 22, EMA settles ~21.5
        val gentle = ShakePipeline(Sensitivity.GENTLE)
        quiet(gentle, 0.0, 0.0, 9.8, 0, 20)
        assertTrue(burst(gentle, 1000, n = 26, amp = 22.0))
    }

    @Test fun firm_threshold_blocksWeakBurst() {
        val p = ShakePipeline(Sensitivity.FIRM)
        quiet(p, 0.0, 0.0, 9.8, 0, 20)
        assertFalse(burst(p, 1000, n = 26, amp = 22.0))        // plateau ~22 < 30
    }

    @Test fun recentVolumeKey_suppresses() {
        val p = ShakePipeline(Sensitivity.MEDIUM)
        quiet(p, 0.0, 0.0, 9.8, 0, 20)
        // volume press 1 s ago: inside the 2 s window -> dropped
        assertFalse(burst(p, 1000, n = 12, amp = 25.0, lastVolumeMs = 0))
        // volume press long ago (lastVolume at -3000 vs burst at 1000): allowed
        val p2 = ShakePipeline(Sensitivity.MEDIUM)
        quiet(p2, 0.0, 0.0, 9.8, 0, 20)
        assertTrue(burst(p2, 1000, n = 12, amp = 26.0, lastVolumeMs = -3000))
    }

    @Test fun refractory_secondBurstInside1500ms_doesNotFire() {
        val p = ShakePipeline(Sensitivity.MEDIUM)
        quiet(p, 0.0, 0.0, 9.8, 0, 20)
        assertTrue(burst(p, 1000, n = 8, amp = 26.0))
        // re-quiet briefly then burst again: inside the refractory -> no fire
        quiet(p, 0.0, 0.0, 9.8, t0 = 1500, n = 12)             // 600 ms quiet
        assertFalse(burst(p, 2200, n = 10, amp = 26.0))
        // much later: armed and refractory passed -> fires again
        quiet(p, 0.0, 0.0, 9.8, t0 = 3000, n = 20)
        assertTrue(burst(p, 4100, n = 12, amp = 26.0))
    }

    @Test fun carriedPhone_pocketProfile_suppressesEvenWhenArmed() {
        val p = ShakePipeline(Sensitivity.MEDIUM)
        quiet(p, 0.0, 0.0, 9.8, 0, 20)                          // armed on the table
        // 2 s of pocket-like chaos: pipeline enters pocket mode -> burst dropped
        assertFalse(burst(p, 1000, n = 40, amp = 6.0))
    }

    @Test fun sampleGap_dropsAndPipelineSurvives() {
        val p = ShakePipeline(Sensitivity.MEDIUM)
        quiet(p, 0.0, 0.0, 9.8, 0, 20)
        // a 300 ms stall (doze): sample dropped, no crash, pipeline still works after re-quiet
        assertFalse(p.onSample(0.0, 0.0, 9.8, 1000 + 300, 0L))
        quiet(p, 0.0, 0.0, 9.8, 2000, 20)
        assertTrue(burst(p, 3000, n = 12, amp = 26.0))
    }

    @Test fun reset_clearsEverything() {
        val p = ShakePipeline(Sensitivity.MEDIUM)
        quiet(p, 0.0, 0.0, 9.8, 0, 20)
        p.reset()
        // after reset there is no arm: a burst alone cannot fire
        assertFalse(burst(p, 0, n = 12, amp = 25.0))
    }
}
