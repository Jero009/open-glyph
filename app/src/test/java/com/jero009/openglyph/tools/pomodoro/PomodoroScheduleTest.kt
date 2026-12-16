package com.jero009.openglyph.tools.pomodoro

import org.junit.Assert.assertEquals
import org.junit.Test

/** S1 regression: the pomodoro tick schedule is derived from elapsed real time, not fixed 1 s delays. */
class PomodoroScheduleTest {
    @Test fun earlyRunIsZero() {
        assertEquals(0, PomodoroService.dueSeconds(9_999, 10_000))
    }

    @Test fun onTimeRunIsExactlyOne() {
        assertEquals(1, PomodoroService.dueSeconds(10_000, 10_000))
        assertEquals(1, PomodoroService.dueSeconds(10_599, 10_000))
    }

    @Test fun lateRunCountsEachFullyElapsedSecond() {
        assertEquals(1, PomodoroService.dueSeconds(10_600, 10_000))
        assertEquals(2, PomodoroService.dueSeconds(11_600, 10_000))
        assertEquals(4, PomodoroService.dueSeconds(13_000, 10_000))
    }
}
