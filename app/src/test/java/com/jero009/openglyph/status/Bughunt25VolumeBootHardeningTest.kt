package com.jero009.openglyph.status

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bug hunt fix guards (2.5.0): the volume duplicate-drop gate (2.4.11) as a pure decision,
 *  the banned-boot-start alarm retry decision, and store-v4 per-frame pacing of animated
 *  trigger icons in the [FramePacer]. */
class Bughunt25VolumeBootHardeningTest {

    // ---- classic-vs-extended duplicate window: exactly 1 s ----

    @Test fun classicDuplicate_droppedInsideTheWindow() {
        assertTrue(classicDuplicateDropped(extended = false, nowMs = 1000, lastExtendedAtMs = 1000))
        assertTrue(classicDuplicateDropped(extended = false, nowMs = 1999, lastExtendedAtMs = 1000))
        assertTrue(classicDuplicateDropped(extended = false, nowMs = 500, lastExtendedAtMs = 0))
    }

    @Test fun classicEvent_atExactlyOneSecond_isNoLongerADuplicate() {
        assertFalse(classicDuplicateDropped(extended = false, nowMs = 2000, lastExtendedAtMs = 1000))
        assertFalse(classicDuplicateDropped(extended = false, nowMs = 1000, lastExtendedAtMs = 0))
    }

    @Test fun extendedEvents_areNeverDropped() {
        assertFalse(classicDuplicateDropped(extended = true, nowMs = 0, lastExtendedAtMs = 0))
        assertFalse(classicDuplicateDropped(extended = true, nowMs = 1000, lastExtendedAtMs = 1000))
    }

    // ---- banned boot start: one alarm retry, scheduled once ----

    @Test fun bannedImmediateStart_schedulesExactlyOneRetry() {
        assertTrue(TriggerService.bootRetryNeeded(started = false, isRetryDelivery = false))
        assertFalse("the retry delivery never re-schedules", TriggerService.bootRetryNeeded(started = false, isRetryDelivery = true))
        assertFalse("a successful start needs no retry", TriggerService.bootRetryNeeded(started = true, isRetryDelivery = false))
        assertFalse(TriggerService.bootRetryNeeded(started = true, isRetryDelivery = true))
    }

    @Test fun retryDelay_isFifteenSeconds() {
        assertEquals(15_000L, TriggerService.BOOT_RETRY_DELAY_MS)
    }

    // ---- swipe-away (task removal): re-arm through the proven boot-retry alarm ----

    @Test fun taskRemoved_reArmWheneverTheMatrixIsStillNeeded() {
        assertTrue("a tool on: re-arm", TriggerService.taskRemovedShouldReArm(anyToolEnabled = true, holdsActive = true))
        assertTrue(TriggerService.taskRemovedShouldReArm(anyToolEnabled = true, holdsActive = false))
        assertTrue("hold up without a tool: re-arm", TriggerService.taskRemovedShouldReArm(anyToolEnabled = false, holdsActive = true))
        assertFalse("nothing to render: no alarm", TriggerService.taskRemovedShouldReArm(anyToolEnabled = false, holdsActive = false))
    }

    // ---- store-v4 per-frame pacing in the FramePacer ----

    @Test fun perFramePacer_eachFrameItsOwnDuration() {
        val p = FramePacer()
        val durs = listOf(100, 250, 2000)
        assertEquals(0, p.next("t", "custom:gif", 3, durs, 200, 0))
        assertEquals(0, p.next("t", "custom:gif", 3, durs, 200, 99))
        assertEquals(1, p.next("t", "custom:gif", 3, durs, 200, 100))
        assertEquals(1, p.next("t", "custom:gif", 3, durs, 200, 349))
        assertEquals(2, p.next("t", "custom:gif", 3, durs, 200, 350))
        assertEquals(2, p.next("t", "custom:gif", 3, durs, 200, 2349))
        assertEquals(0, p.next("t", "custom:gif", 3, durs, 200, 2350))   // wraps
        assertEquals(1, p.next("t", "custom:gif", 3, durs, 200, 2450))
    }

    @Test fun perFramePacer_longGap_foldsWholeCyclesWithoutWalking() {
        val p = FramePacer()
        val durs = listOf(20, 2000)
        assertEquals(0, p.next("t", "custom:gif", 2, durs, 1010, 0))
        // 1 hour of silence, then a poll: cycles fold (30 * 2020 ms = 60600 -> remainder 19800 -> frame 1)
        val index = p.next("t", "custom:gif", 2, durs, 1010, 3_600_000)
        assertTrue(index in 0..1)
        // and the anchor moved forward: a poll 10 ms later stays on the same frame
        assertEquals(index, p.next("t", "custom:gif", 2, durs, 1010, 3_600_010))
    }

    @Test fun perFramePacer_fallsBackToUniform_onNullOrMismatchedDurations() {
        val p = FramePacer()
        assertEquals(0, p.next("t", "custom:x", 3, null, 100, 0))
        assertEquals(1, p.next("t", "custom:x", 3, null, 100, 100))
        assertEquals(2, p.next("t", "custom:x", 3, null, 100, 200))
        assertEquals(0, p.next("u", "custom:y", 3, listOf(50), 100, 0))       // 1 duration, 3 frames -> uniform
        assertEquals(0, p.next("u", "custom:y", 3, listOf(50), 100, 99))
        assertEquals(1, p.next("u", "custom:y", 3, listOf(50), 100, 100))
    }

    @Test fun perFramePacer_resetAndReassign_stillWork() {
        val p = FramePacer()
        val durs = listOf(100, 250, 2000)
        assertEquals(0, p.next("t", "custom:gif", 3, durs, 200, 0))       // first poll seeds state
        assertEquals(1, p.next("t", "custom:gif", 3, durs, 200, 150))
        p.reset("t")
        assertEquals(0, p.next("t", "custom:gif", 3, durs, 200, 160))
        assertEquals(0, p.next("t", "custom:other", 3, durs, 200, 9999))      // glyph change restarts
        assertEquals(0, p.next("single", "custom:one", 1, durs, 200, 5000))   // single frame -> 0
        assertEquals(0, p.next("zero", "custom:z", 0, durs, 200, 5000))       // degenerate -> 0
    }
}
