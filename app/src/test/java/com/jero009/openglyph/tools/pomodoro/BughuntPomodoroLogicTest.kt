package com.jero009.openglyph.tools.pomodoro

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bug hunt: PomodoroLogic state machine + pomodoroFrame edge cases. */
class BughuntPomodoroLogicTest {
    @Test fun tickIsANoOpForZeroOrNegativeSeconds() {
        val l = PomodoroLogic(25, 5, 1)
        l.start()
        assertEquals(1500, l.remaining)
        assertFalse(l.tick(0))
        assertFalse(l.tick(-5))
        assertEquals(1500, l.remaining)
    }

    @Test fun tickBeforeStartDoesNothing() {
        val l = PomodoroLogic(25, 5, 1)
        assertFalse(l.tick())
        assertFalse(l.running)
        assertEquals(1500, l.remaining)
    }

    @Test fun minutesCeilsCorrectly() {
        val l = PomodoroLogic(25, 5, 1)
        l.remaining = 1; assertEquals(1, l.minutes())
        l.remaining = 59; assertEquals(1, l.minutes())
        l.remaining = 60; assertEquals(1, l.minutes())
        l.remaining = 61; assertEquals(2, l.minutes())
        l.remaining = 0; assertEquals(0, l.minutes())
    }

    @Test fun minutesOfMatchesConfiguredLengths() {
        assertEquals(25, PomodoroLogic(25, 5, 1).minutesOf(PomodoroPhase.WORK))
        assertEquals(5, PomodoroLogic(25, 5, 1).minutesOf(PomodoroPhase.BREAK))
        assertEquals(99, PomodoroLogic(99, 60, 1).minutesOf(PomodoroPhase.WORK))
    }

    @Test fun shortestConfigurableCycleRunsToEnd() {
        val l = PomodoroLogic(1, 1, 1)
        l.start()
        repeat(59) { assertFalse(l.tick()) }
        assertEquals(1, l.remaining)
        assertTrue(l.tick())
        assertEquals(PomodoroPhase.BREAK, l.phase)
        assertEquals(60, l.remaining)
        assertTrue(l.tick(60))
        assertTrue(l.finished)
        assertEquals(1, l.cycles)
        assertEquals(0, l.remaining)
        assertFalse(l.running)
    }

    @Test fun oneEnormousTickFinishesWithoutOverflow() {
        val l = PomodoroLogic(1, 1, 1)
        l.start()
        assertTrue(l.tick(Int.MAX_VALUE))
        assertTrue(l.finished)
        assertEquals(1, l.cycles)
        assertEquals(0, l.remaining)
        assertFalse("finished timer ignores further ticks", l.tick(10))
    }

    @Test fun hugeTickOnTheBreakPhaseCountsExactlyOneCycle() {
        val l = PomodoroLogic(1, 1, 1)
        l.start()
        l.tick(60)                       // into the break
        assertTrue(l.tick(100_000))      // through it
        assertTrue(l.finished)
        assertEquals(1, l.cycles)
    }

    @Test fun finishedBlocksStartUntilReset() {
        val l = PomodoroLogic(1, 1, 1)
        l.start(); l.tick(120)
        assertTrue(l.finished)
        l.start()
        assertFalse(l.running)
        l.reset()
        assertFalse(l.finished)
        l.start()
        assertTrue(l.running)
        assertEquals(PomodoroPhase.WORK, l.phase)
    }

    @Test fun pauseWhileRunningFreezesTheCountdown() {
        val l = PomodoroLogic(2, 1, 1)
        l.start()
        l.tick(30)
        l.pause()
        repeat(10) { assertFalse(l.tick()) }
        assertEquals(90, l.remaining)
    }

    @Test fun frameCoercesMinutesIntoTheZeroTo99Display() {
        assertTrue(pomodoroFrame(1000, PomodoroPhase.WORK, 0).contentEquals(pomodoroFrame(99, PomodoroPhase.WORK, 0)))
        assertTrue(pomodoroFrame(-3, PomodoroPhase.BREAK, 1).contentEquals(pomodoroFrame(0, PomodoroPhase.BREAK, 1)))
    }

    @Test fun framesStayInsideTheCircleAtExtremeMinutes() {
        for (m in listOf(0, 1, 59, 99, 100, -1)) for (p in PomodoroPhase.entries) for (t in 0..3) {
            val f = pomodoroFrame(m, p, t)
            assertEquals(169, f.size)
            for (i in f.indices) if (f[i] > 0) assertTrue(inCircle(13, i % 13, i / 13))
        }
    }

    @Test fun blinkDotOnlyOnEvenTicks() {
        for (t in listOf(-2, 0, 2, 4)) assertEquals("tick $t", 255, pomodoroFrame(25, PomodoroPhase.WORK, t)[3 * 13 + 6])
        for (t in listOf(-1, 1, 3)) assertEquals("tick $t", 0, pomodoroFrame(25, PomodoroPhase.WORK, t)[3 * 13 + 6])
    }

    @Test fun phaseFlashShowsZeroMinutesWhenABreakStartsAtZero() {
        val f = phaseFlashFrame(PomodoroPhase.BREAK, 0)
        assertTrue(f[1 * 13 + 3] > 0); assertTrue(f[1 * 13 + 7] > 0)   // "00"
        assertEquals(60, f[6 * 13 + 3]); assertEquals(255, f[6 * 13 + 7])
    }
}
