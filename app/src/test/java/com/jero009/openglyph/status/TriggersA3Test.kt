package com.jero009.openglyph.status

import com.jero009.openglyph.data.TriggerMode
import com.jero009.openglyph.gestures.Sensitivity
import com.jero009.openglyph.gestures.ShakePipeline
import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * WP-A3: pure dispatch tests for the unlock/lock/camera/incall triggers.
 * State triggers (unlock, camera, incall) ride the shared [stateDispatch]; the momentary
 * trigger (lock) rides [momentaryDispatch] - released after the play window and
 * never resurrected by the tick re-arm loop (C2-6). Shake runs over recorded fixtures
 * (STEP = 20 ms, 600 ms quiet, then a 4 Hz sine burst) through A1's ShakePipeline.
 * WP-fix-shake: the standalone A3 shake trigger is REMOVED - ChargeShake (Battery tool)
 * owns shake playback entirely.
 */
class TriggersA3Test {
    // ---- the ids join the icon table (rows + outbound set derive from it) ----
    @Test fun a3Ids_areInTriggerIconsIds_andEventIdsAreUppercase() {
        for (id in listOf("unlock", "lock", "camera", "incall"))
            assertTrue("$id missing from TriggerIcons.ids", TriggerIcons.ids.contains(id))
        for (id in Triggers.A3_TRIGGER_IDS)
            assertEquals(id.uppercase(), Triggers.triggerEventId(id))
    }

    @Test fun shake_isNoLongerATrigger() {
        assertFalse("shake must not be a TriggerIcons row", TriggerIcons.ids.contains("shake"))
        assertFalse("shake must not fire outbound events", Triggers.A3_TRIGGER_IDS.contains("shake"))
        assertFalse(MomentaryIds.contains("shake"))
    }

    // ---- state triggers: first-sample seed rule + rising/falling edges ----
    @Test fun stateDispatch_firstSampleSeed_showsWithoutFlashing() {
        // a reboot with the state already on holds the icon, never flashes
        assertEquals(StateAction.SEED_HOLD, stateDispatch(TriggerMode.FLASH, null, true))
        assertEquals(StateAction.SEED_HOLD, stateDispatch(TriggerMode.HOLD, null, true))
        assertEquals(StateAction.NONE, stateDispatch(TriggerMode.FLASH, null, false))
    }

    @Test fun unlock_onUserPresent_firesPerMode_releasedOnScreenOff() {
        assertEquals(StateAction.FLASH, stateDispatch(TriggerMode.FLASH, false, true))
        assertEquals(StateAction.HOLD_ON, stateDispatch(TriggerMode.HOLD, false, true))
        assertEquals(StateAction.CLEAR, stateDispatch(TriggerMode.HOLD, true, false))
    }

    @Test fun camera_availabilityRises_holds_falls_releases() {
        assertEquals(StateAction.HOLD_ON, stateDispatch(TriggerMode.HOLD, false, true))
        assertEquals(StateAction.SEED_HOLD, stateDispatch(TriggerMode.HOLD, null, true))   // seed shows without flashing
        assertEquals(StateAction.CLEAR, stateDispatch(TriggerMode.HOLD, true, false))
        assertEquals(StateAction.NONE, stateDispatch(TriggerMode.HOLD, false, false))
    }

    @Test fun incall_trueForTelephonyInCall_andForModeInCall() {
        val MODE_IN_CALL = 3   // AudioManager.MODE_IN_CALL
        assertTrue(inCallNow(telInCall = true, audioMode = 0, modeInCall = MODE_IN_CALL))
        assertTrue(inCallNow(telInCall = false, audioMode = MODE_IN_CALL, modeInCall = MODE_IN_CALL))
        assertFalse(inCallNow(telInCall = false, audioMode = 0, modeInCall = MODE_IN_CALL))
        assertFalse(inCallNow(telInCall = true, audioMode = 0, modeInCall = MODE_IN_CALL) == false)
    }

    // ---- momentary triggers: play once, never re-armed ----
    @Test fun lockMomentary_firesOnRisingEdge_thenYields_neverReFires() {
        assertEquals(MomentaryAction.SEED, momentaryDispatch(TriggerMode.FLASH, null, true))
        assertEquals(MomentaryAction.SEED, momentaryDispatch(TriggerMode.HOLD, null, true))
        assertEquals(MomentaryAction.PLAY_FLASH, momentaryDispatch(TriggerMode.FLASH, false, true))
        assertEquals(MomentaryAction.PLAY_HOLD, momentaryDispatch(TriggerMode.HOLD, false, true))
        // still-on at the next tick: nothing (momentary already played, must not re-arm - C2-6)
        assertEquals(MomentaryAction.NONE, momentaryDispatch(TriggerMode.HOLD, true, true))
        assertEquals(MomentaryAction.NONE, momentaryDispatch(TriggerMode.FLASH, true, true))
        // a stale release clears nothing new
        assertEquals(MomentaryAction.RELEASE, momentaryDispatch(TriggerMode.HOLD, true, false))
    }

    @Test fun momentaryDispatch_genericSemanticsHoldAfterShakeRemoval() {
        assertEquals(MomentaryAction.PLAY_FLASH, momentaryDispatch(TriggerMode.FLASH, false, true))
        assertEquals(MomentaryAction.PLAY_HOLD, momentaryDispatch(TriggerMode.HOLD, false, true))
        assertEquals(MomentaryAction.NONE, momentaryDispatch(TriggerMode.HOLD, true, true))
        assertEquals(MomentaryAction.SEED, momentaryDispatch(TriggerMode.HOLD, null, true))
    }

    // ---- C2-6: the tick re-arm loop must exclude the momentary ids ----
    @Test fun reArmLoop_excludesLock_butKeepsOtherHolds() {
        assertTrue(MomentaryIds.contains("lock"))
        assertEquals(1, MomentaryIds.size)
        assertFalse(MomentaryIds.contains("unlock"))
        assertFalse(MomentaryIds.contains("camera"))
    }

    // ---- recorded shake fixtures: STEP = 20 ms, 600 ms quiet then a 4 Hz sine burst ----
    private fun quiet600(): MutableList<Triple<Double, Double, Double>> {
        val s = mutableListOf<Triple<Double, Double, Double>>()
        var t = 0L
        while (t <= 600) { s.add(Triple(0.0, 0.0, 9.81 + 0.01 * sin(2 * PI * t / 1000.0))); t += 20 }
        return s
    }

    /** A 4 Hz sine burst on z (vertical, like the A1 fixtures): peak per-sample
     *  |dmag| ~ amp/2 (amp 25 -> ~12.4, amp 10 -> ~5.0). */
    private fun burst(s: MutableList<Triple<Double, Double, Double>>, startMs: Long, durMs: Long, amp: Double): MutableList<Triple<Double, Double, Double>> {
        var t = startMs
        while (t <= startMs + durMs) {
            val z = 9.81 + amp * sin(2 * PI * 4.0 * (t - startMs) / 1000.0)
            s.add(Triple(0.0, 0.0, z)); t += 20
        }
        return s
    }

    private fun fires(samples: List<Triple<Double, Double, Double>>, sens: Sensitivity): Int {
        val p = ShakePipeline(sens)
        var n = 0
        samples.forEachIndexed { i, (x, y, z) -> if (p.onSample(x, y, z, i * 20L, 0L)) n++ }
        return n
    }

    @Test fun shakeFixture_4HzBurstAmp25_firesExactlyOnce() {
        val s = burst(quiet600(), 620, 600, 25.0)
        assertEquals(1, fires(s, Sensitivity.MEDIUM))
    }

    @Test fun shakeFixture_subGentleAmp10_firesNone() {
        val s = burst(quiet600(), 620, 600, 10.0)
        assertEquals(0, fires(s, Sensitivity.GENTLE))
    }

    @Test fun shakeFixture_volumeEventNearby_gateSuppresses() {
        val s = burst(quiet600(), 620, 600, 25.0)
        val p = ShakePipeline(Sensitivity.MEDIUM)
        var n = 0
        s.forEachIndexed { i, (x, y, z) -> if (p.onSample(x, y, z, i * 20L, lastVolumeEventMs = (i - 1) * 20L)) n++ }
        assertEquals(0, n)
    }
}
