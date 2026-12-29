package com.jero009.openglyph.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-B3: pure usage-session computation from an injected UsageEvents-like list. */
class UsageSessionTest {
    private val MIN = 60_000L

    @Test fun emptyList_zero() {
        assertEquals(0L, UsageSession.continuousMs(emptyList(), "com.a", nowMs = 1000, breakGapMs = 5 * MIN))
    }

    @Test fun openSession_extendsToNow() {
        val now = 100L * MIN
        val ev = listOf(UsageEvent("com.a", UsageSession.RESUMED, now - 10 * MIN))
        assertEquals(10 * MIN, UsageSession.continuousMs(ev, "com.a", now, breakGapMs = 5 * MIN))
    }

    @Test fun pauseThenResume_withinGap_isOneContinuousSession() {
        val now = 100L * MIN
        val ev = listOf(
            UsageEvent("com.a", UsageSession.RESUMED, now - 30 * MIN),
            UsageEvent("com.a", UsageSession.PAUSED, now - 20 * MIN),
            UsageEvent("com.a", UsageSession.RESUMED, now - 18 * MIN), // 2 min pause < 5 min gap
        )
        assertEquals(30 * MIN, UsageSession.continuousMs(ev, "com.a", now, breakGapMs = 5 * MIN))
    }

    @Test fun gapBeyondThreshold_breaksTheSession() {
        val now = 100L * MIN
        val ev = listOf(
            UsageEvent("com.a", UsageSession.RESUMED, now - 40 * MIN),
            UsageEvent("com.a", UsageSession.PAUSED, now - 30 * MIN),
            UsageEvent("com.a", UsageSession.RESUMED, now - 10 * MIN), // 20 min break
        )
        assertEquals(10 * MIN, UsageSession.continuousMs(ev, "com.a", now, breakGapMs = 5 * MIN))
    }

    @Test fun sessionClosedWithinBreakGap_stillCounts() {
        val now = 100L * MIN
        val ev = listOf(
            UsageEvent("com.a", UsageSession.RESUMED, now - 20 * MIN),
            UsageEvent("com.a", UsageSession.PAUSED, now - 3 * MIN),
        )
        // closed 3 min ago (< breakGap): the recent 17 min session still counts
        assertEquals(17 * MIN, UsageSession.continuousMs(ev, "com.a", now, breakGapMs = 5 * MIN))
    }

    @Test fun sessionClosedLongerThanBreak_gap_zero() {
        val now = 100L * MIN
        val ev = listOf(
            UsageEvent("com.a", UsageSession.RESUMED, now - 60 * MIN),
            UsageEvent("com.a", UsageSession.PAUSED, now - 50 * MIN),
        )
        assertEquals(0L, UsageSession.continuousMs(ev, "com.a", now, breakGapMs = 5 * MIN))
    }

    @Test fun multiplePackages_filteredIndependently() {
        val now = 100L * MIN
        val ev = listOf(
            UsageEvent("com.a", UsageSession.RESUMED, now - 30 * MIN),
            UsageEvent("com.b", UsageSession.RESUMED, now - 2 * MIN),
        )
        assertEquals(30 * MIN, UsageSession.continuousMs(ev, "com.a", now, 5 * MIN))
        assertEquals(2 * MIN, UsageSession.continuousMs(ev, "com.b", now, 5 * MIN))
        assertEquals(0L, UsageSession.continuousMs(ev, "com.c", now, 5 * MIN))
    }

    @Test fun eventsOutOfOrder_handledBySorting() {
        val now = 100L * MIN
        val ev = listOf(
            UsageEvent("com.a", UsageSession.RESUMED, now - 10 * MIN),
            UsageEvent("com.a", UsageSession.RESUMED, now - 30 * MIN),
            UsageEvent("com.a", UsageSession.PAUSED, now - 29 * MIN),
        )
        // sorted: resume@-30, pause@-29 (1-min stub), resume@-10 -> current session 10 min
        assertEquals(10 * MIN, UsageSession.continuousMs(ev, "com.a", now, 5 * MIN))
    }

    @Test fun duplicateResumeWithoutPause_keepsOriginalStart() {
        val now = 100L * MIN
        val ev = listOf(
            UsageEvent("com.a", UsageSession.RESUMED, now - 30 * MIN),
            UsageEvent("com.a", UsageSession.RESUMED, now - 20 * MIN),
        )
        assertEquals(30 * MIN, UsageSession.continuousMs(ev, "com.a", now, 5 * MIN))
    }

    @Test fun pauseWithoutResume_ignored() {
        val now = 100L * MIN
        val ev = listOf(UsageEvent("com.a", UsageSession.PAUSED, now - 30 * MIN))
        assertEquals(0L, UsageSession.continuousMs(ev, "com.a", now, 5 * MIN))
    }

    @Test fun zeroBreakGap_everyDistinctIntervalIsASession() {
        val now = 100L * MIN
        val ev = listOf(
            UsageEvent("com.a", UsageSession.RESUMED, now - 30 * MIN),
            UsageEvent("com.a", UsageSession.PAUSED, now - 20 * MIN),
            UsageEvent("com.a", UsageSession.RESUMED, now - 20 * MIN),
        )
        // breakGap 0: every distinct interval is its own session; the current one is
        // the trailing open resume (now-20..now)
        assertEquals(20 * MIN, UsageSession.continuousMs(ev, "com.a", now, breakGapMs = 0L))
    }

    @Test fun mergeChainsAcrossManyShortGaps() {
        val now = 100L * MIN
        val ev = ArrayList<UsageEvent>()
        // 5 blocks of 10 min use separated by 1 min pauses, starting at now-54min
        var t = now - 55 * MIN
        repeat(5) {
            ev.add(UsageEvent("com.a", UsageSession.RESUMED, t))
            t += 10 * MIN
            ev.add(UsageEvent("com.a", UsageSession.PAUSED, t))
            t += 1 * MIN
        }
        // last resume lands exactly at "now", so the merged session spans the whole hour
        ev.add(UsageEvent("com.a", UsageSession.RESUMED, t))
        assertTrue(UsageSession.continuousMs(ev, "com.a", now, 5 * MIN) >= 50 * MIN)
    }
}
