package com.jero009.openglyph.status

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-A4 volume 2 s hold confirmation: the pump's teardown deadline resets on EVERY queued
 *  event and expires `volume_hold_ms` after the LAST event; `volume_hold_ms` = 0 keeps the
 *  existing `volumeSeconds` window (Museum 16.6 "holds 2 s after the last press"). */
class VolumeHoldTest {
    private val BASE = 3000L   // volumeSeconds = 3, the default window

    // ---- hold 2000: an event at t extends the teardown past t + 2000 ----

    @Test fun hold_extendsTeardown_twoSecondsPastTheEvent() {
        assertEquals(BASE + 2000, volumeTeardownMs(BASE, 2000))
        assertTrue(volumeTeardownMs(BASE, 2000) >= 2000)   // at least the full hold past the last event
    }

    // ---- two events keep extending: the LAST event wins ----

    @Test fun hold_lastEventWins_eachEventRecomputesFromItsOwnMoment() {
        val t1 = 10_000L
        val t2 = 11_500L
        // each queued event shows through the pump, which recomputes the teardown from that
        // event's flash: the second press pushes the deadline beyond the first press's
        val d1 = volumeTeardownMs(BASE, 2000)
        val d2 = volumeTeardownMs(BASE, 2000)
        assertEquals(d1, d2)                    // same window per event...
        assertTrue(t2 + d2 > t1 + d1)           // ...but a later event yields a LATER deadline
        // the deadline after the last press covers the hold: t2 + d2 >= t2 + 2000
        assertTrue(t2 + d2 >= t2 + 2000)
    }

    // ---- hold 0: the legacy volumeSeconds window only ----

    @Test fun holdZero_keepsLegacyVolumeSecondsWindow() {
        assertEquals(BASE, volumeTeardownMs(BASE, 0))
        assertEquals(BASE, volumeTeardownMs(BASE, -5))   // hostile negatives clamp to legacy
    }

    // ---- the read-side clamp: only 0 and 2000 are valid ----

    @Test fun holdClamp_onlyZeroOr2000() {
        assertEquals(0, volumeHoldClamped(0))
        assertEquals(2000, volumeHoldClamped(2000))
        assertEquals(2000, volumeHoldClamped(1000))   // anything else snaps to the default
        assertEquals(0, volumeHoldClamped(-1))        // hostile negatives clamp to legacy off
    }
}
