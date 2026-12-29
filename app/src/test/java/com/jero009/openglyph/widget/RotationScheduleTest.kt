package com.jero009.openglyph.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-B11 pack rotation scheduling: next boundary computation for hourly + daily modes
 * (epoch ms in, epoch ms out, explicit zone offset seconds so the JVM test stays pure).
 * Unlock is event-driven - no boundary math (nextBoundary returns -1).
 */
class RotationScheduleTest {

    private val HOUR = 3_600_000L
    private val DAY = 86_400_000L

    // ---- hourly ----

    @Test fun hourly_nextBoundaryFromEpochZero() = assertEquals(HOUR, RotationSchedule.nextBoundaryMs(RotationSchedule.MODE_HOURLY, 0, 0))

    @Test fun hourly_rollsToTheNextTopOfHour() {
        assertEquals(2 * HOUR, RotationSchedule.nextBoundaryMs(RotationSchedule.MODE_HOURLY, HOUR + 1, 0))
        assertEquals(HOUR, RotationSchedule.nextBoundaryMs(RotationSchedule.MODE_HOURLY, HOUR - 1, 0))
    }

    @Test fun hourly_exactlyOnTheBoundaryAdvancesPast() {
        // Strictly-after semantics: a job firing exactly on the hour schedules the NEXT hour.
        assertEquals(2 * HOUR, RotationSchedule.nextBoundaryMs(RotationSchedule.MODE_HOURLY, HOUR, 0))
    }

    @Test fun hourly_honoursZoneOffset() {
        // 01:30 UTC + 30 min offset = 02:00 local -> next local hour 03:00 = 150 min UTC.
        assertEquals(150 * 60_000L, RotationSchedule.nextBoundaryMs(RotationSchedule.MODE_HOURLY, 90 * 60_000L, 1800))
    }

    // ---- daily ----

    @Test fun daily_nextBoundaryFromEpochZero() = assertEquals(DAY, RotationSchedule.nextBoundaryMs(RotationSchedule.MODE_DAILY, 0, 0))

    @Test fun daily_nextLocalMidnight() {
        // 01:30 UTC, no offset -> midnight at 24h.
        assertEquals(DAY, RotationSchedule.nextBoundaryMs(RotationSchedule.MODE_DAILY, 90 * 60_000L, 0))
        // 01:30 UTC + 1h offset -> local 02:30 -> next local midnight is 22.5h away.
        assertEquals(DAY - HOUR, RotationSchedule.nextBoundaryMs(RotationSchedule.MODE_DAILY, 90 * 60_000L, 3600))
    }

    // ---- unlock / off: event-driven, no boundary ----

    @Test fun unlockAndOff_haveNoBoundary() {
        assertEquals(-1L, RotationSchedule.nextBoundaryMs(RotationSchedule.MODE_UNLOCK, 12345L, 0))
        assertEquals(-1L, RotationSchedule.nextBoundaryMs(RotationSchedule.MODE_OFF, 12345L, 0))
        assertEquals(-1L, RotationSchedule.nextBoundaryMs("garbage", 12345L, 0))
    }

    @Test fun modes_areTheStoredStrings() {
        assertTrue(RotationSchedule.valid(RotationSchedule.MODE_OFF))
        assertTrue(RotationSchedule.valid(RotationSchedule.MODE_HOURLY))
        assertTrue(RotationSchedule.valid(RotationSchedule.MODE_DAILY))
        assertTrue(RotationSchedule.valid(RotationSchedule.MODE_UNLOCK))
        assertEquals(false, RotationSchedule.valid("weekly"))
    }

    // ---- JobScheduler job id mapping stays inside one app id space ----

    @Test fun jobId_isStablePerWidget() {
        assertEquals(RotationSchedule.jobId(3), RotationSchedule.jobId(3))
        assertTrue(RotationSchedule.jobId(3) != RotationSchedule.jobId(4))
    }
}
