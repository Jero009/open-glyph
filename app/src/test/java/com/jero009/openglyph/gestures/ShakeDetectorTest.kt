package com.jero009.openglyph.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** WP-A1 recal (v2.8.1): the shake fires on the INSTANTANEOUS per-sample burst peak
 *  |mag - prevMag| against per-sample thresholds (15/10/7 m/s^2 per ~20 ms sample), not the
 *  80 ms delta-EMA (which plateaus far below a real 3-5 Hz hand shake). Tests drive the real
 *  sensor period (STEP = 20 ms, SENSOR_DELAY_GAME ~50 Hz) with realistic waveforms: 4 Hz
 *  sine shakes, single-sample bumps, hand tremor while arming, pocket chaos, volume-key
 *  suppression, refractory, sample-gap drop, reset. The slow delta-EMA still feeds the
 *  Pocket and Stillness gates (unchanged constants). */
class ShakeDetectorTest {

    companion object {
        /** One 20 ms sample - the real SENSOR_DELAY_GAME period (~50 Hz). */
        private const val STEP = 20L

        /** A deliberate hand shake is 3-5 Hz; 4 Hz is the middle. */
        private const val SHAKE_FREQ_HZ = 4.0
    }

    /** Feed n quiet samples (flat 9.8 m/s^2 on z). */
    private fun quiet(p: ShakePipeline, t0: Long, n: Int) {
        for (i in 0 until n) p.onSample(0.0, 0.0, 9.8, t0 + i * STEP, 0L)
    }

    /** A sinusoidal shake: z = 9.8 + amp*sin(2*pi*f*t), phase 0 at the burst start.
     *  Peak per-sample |dmag| ~ amp*0.5 (amp 25 -> ~12.4, amp 10 -> ~5.0). */
    private fun sineBurst(p: ShakePipeline, t0: Long, n: Int, amp: Double, lastVolumeMs: Long = 0L): Boolean {
        var fired = false
        for (i in 0 until n) {
            val z = 9.8 + amp * sin(2.0 * PI * SHAKE_FREQ_HZ * i * STEP / 1000.0)
            fired = p.onSample(0.0, 0.0, z, t0 + i * STEP, lastVolumeMs) || fired
        }
        return fired
    }

    /** One-sample bump: z jumps 9.8 -> 18.8 (|dmag| = 9) and back. */
    private fun singleBump(p: ShakePipeline): Boolean {
        var fired = false
        for (i in 0 until 25) fired = p.onSample(0.0, 0.0, 9.8, 600 + i * STEP, 0L) || fired
        fired = p.onSample(0.0, 0.0, 18.8, 1100, 0L) || fired
        for (i in 0 until 25) fired = p.onSample(0.0, 0.0, 9.8, 1120 + i * STEP, 0L) || fired
        return fired
    }

    /** Hand-held tremor: x alternates +-16 m/s^2 (same |mag|). Gravity estimate shifts
     *  ~2.0 m/s^2 per sample (real hand-held micro-motion) while |dmag| stays 0. */
    private fun tremor(p: ShakePipeline, t0: Long, n: Int): Boolean {
        var fired = false
        for (i in 0 until n) {
            val x = if (i % 2 == 0) 16.0 else -16.0
            fired = p.onSample(x, 0.0, 9.8, t0 + i * STEP, 0L) || fired
        }
        return fired
    }

    @Test fun sensitivities_mapToThresholds() {
        assertEquals(15.0, Sensitivity.FIRM.thresholdMs2, 1e-9)
        assertEquals(10.0, Sensitivity.MEDIUM.thresholdMs2, 1e-9)
        assertEquals(7.0, Sensitivity.GENTLE.thresholdMs2, 1e-9)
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
        // 4 Hz sine, amp 25 -> per-sample |dmag| peaks ~12.4: over MEDIUM (10)
        val p = ShakePipeline(Sensitivity.MEDIUM)
        quiet(p, t0 = 0, n = 30)                        // 600 ms still -> armed
        assertTrue(sineBurst(p, t0 = 600, n = 30, amp = 25.0))
    }

    @Test fun firm_threshold_blocksBurstWithPeakUnder15() {
        // the same amp-25 burst peaks at ~12.4 per sample: under FIRM (15)
        val p = ShakePipeline(Sensitivity.FIRM)
        quiet(p, t0 = 0, n = 30)
        assertFalse(sineBurst(p, t0 = 600, n = 30, amp = 25.0))
    }

    @Test fun subGentleSineBurst_doesNotFireOnAnySensitivity() {
        // 4 Hz sine, amp 10 -> per-sample |dmag| peaks ~5.0: under GENTLE (7)
        for (s in Sensitivity.entries) {
            val p = ShakePipeline(s)
            quiet(p, t0 = 0, n = 30)
            assertFalse("$s fired on a sub-gentle burst", sineBurst(p, t0 = 600, n = 150, amp = 10.0))
        }
    }

    @Test fun singleSampleBump_gentleFires_mediumDoesNot() {
        // a 9 m/s^2 one-sample bump: over GENTLE (7), under MEDIUM (10)
        val gentle = ShakePipeline(Sensitivity.GENTLE)
        quiet(gentle, t0 = 0, n = 30)
        assertTrue(singleBump(gentle))
        val medium = ShakePipeline(Sensitivity.MEDIUM)
        quiet(medium, t0 = 0, n = 30)
        assertFalse(singleBump(medium))
    }

    @Test fun handheldTremor_duringQuiet_stillArmsAndFires() {
        // a phone picked up and held: gravity estimate shifts ~2.0 m/s^2 per sample -
        // over the old 1.2 gate, under the relaxed 3.0 one - so it must still arm
        val p = ShakePipeline(Sensitivity.MEDIUM)
        assertFalse(tremor(p, t0 = 0, n = 80))          // tremor alone: nothing to fire on
        assertTrue(sineBurst(p, t0 = 1600, n = 30, amp = 25.0))
    }

    @Test fun pocketChaos_afterArming_doesNotFire() {
        val p = ShakePipeline(Sensitivity.MEDIUM)
        quiet(p, t0 = 0, n = 30)                        // armed on the table
        // irregular carried-phone chaos: per-sample |dmag| 2-6, never a clean burst
        val steps = intArrayOf(3, 5, 2, 6, 4, 3, 5, 2, 6, 4)
        var z = 9.8
        var fired = false
        for (i in 0 until 40) {
            z += steps[i % steps.size] * (if (i % 2 == 0) 1.0 else -1.0)
            fired = p.onSample(0.0, 0.0, z, 600 + i * STEP, 0L) || fired
        }
        assertFalse(fired)
    }

    @Test fun recentVolumeKey_suppresses() {
        val p = ShakePipeline(Sensitivity.MEDIUM)
        quiet(p, t0 = 0, n = 50)
        // volume press at 1000 ms, burst right after: inside the 2 s window -> dropped
        assertFalse(sineBurst(p, t0 = 1000, n = 20, amp = 25.0, lastVolumeMs = 1000))
        quiet(p, t0 = 1380, n = 90)                     // re-quiet (EMA settles)
        // same volume press 2.2 s later: outside the window -> fires
        assertTrue(sineBurst(p, t0 = 3200, n = 20, amp = 25.0, lastVolumeMs = 1000))
    }

    @Test fun refractory_secondBurstInside1500ms_doesNotFire() {
        val p = ShakePipeline(Sensitivity.MEDIUM)
        quiet(p, t0 = 0, n = 30)
        assertTrue(sineBurst(p, t0 = 600, n = 8, amp = 25.0))
        quiet(p, t0 = 760, n = 38)                      // re-quiet briefly
        // second burst ~1 s after the fire: inside the refractory -> no fire
        assertFalse(sineBurst(p, t0 = 1560, n = 10, amp = 25.0))
        quiet(p, t0 = 1760, n = 40)                     // past 1.5 s, re-armed
        assertTrue(sineBurst(p, t0 = 2600, n = 10, amp = 25.0))
    }

    @Test fun sampleGap_dropsAndPipelineSurvives() {
        val p = ShakePipeline(Sensitivity.MEDIUM)
        quiet(p, t0 = 0, n = 30)
        // a 300 ms stall (doze): the sample is dropped, no crash
        assertFalse(p.onSample(0.0, 0.0, 9.8, 880, 0L))
        quiet(p, t0 = 900, n = 30)                      // pipeline re-syncs
        assertTrue(sineBurst(p, t0 = 1500, n = 20, amp = 25.0))
    }

    @Test fun reset_clearsEverything() {
        val p = ShakePipeline(Sensitivity.MEDIUM)
        quiet(p, t0 = 0, n = 30)
        p.reset()
        // after reset there is no arm: a burst alone cannot fire
        assertFalse(sineBurst(p, t0 = 0, n = 20, amp = 25.0))
        // and the pipeline still works normally afterwards
        quiet(p, t0 = 400, n = 40)
        assertTrue(sineBurst(p, t0 = 1200, n = 20, amp = 25.0))
    }
}
