package com.jero009.openglyph.tools

import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.tools.pomodoro.PomodoroLogic
import com.jero009.openglyph.tools.pomodoro.PomodoroPhase
import com.jero009.openglyph.tools.pomodoro.phaseFlashFrame
import com.jero009.openglyph.tools.pomodoro.pomodoroFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PomodoroTest {
    @Test fun workPhaseTicksDown_thenBreakStarts_thenFinished() {
        val l = PomodoroLogic(25, 5, 3)
        l.start()
        repeat(25 * 60 - 1) { assertFalse(l.tick()) }
        assertEquals(PomodoroPhase.WORK, l.phase)
        assertEquals(1, l.remaining)
        assertTrue(l.tick())
        assertEquals(PomodoroPhase.BREAK, l.phase)
        assertEquals(300, l.remaining)
        repeat(299) { assertFalse(l.tick()) }
        assertTrue(l.tick())
        assertTrue(l.finished)
        assertFalse(l.running)
        assertEquals(1, l.cycles)
        assertFalse(l.tick())
    }

    @Test fun oneBigTickCrossesBoundaries() {
        val l = PomodoroLogic(1, 1, 1)
        l.start()
        assertTrue(l.tick(60))
        assertEquals(PomodoroPhase.BREAK, l.phase)
        assertTrue(l.tick(120))
        assertTrue(l.finished)
    }

    @Test fun pauseStopsTheClock_resumeContinues_resetRestarts() {
        val l = PomodoroLogic(25, 5, 1)
        l.start()
        repeat(600) { l.tick() }
        l.pause()
        assertFalse(l.tick())
        assertEquals(900, l.remaining)
        l.start()
        assertFalse(l.tick()) // plain resumed tick is not a phase change
        assertEquals(899, l.remaining)
        l.reset()
        assertEquals(PomodoroPhase.WORK, l.phase)
        assertEquals(1500, l.remaining)
        assertEquals(0, l.cycles)
        assertFalse(l.running)
        assertFalse(l.finished)
    }

    @Test fun stateIsRestorableForPersistence() {
        val l = PomodoroLogic(25, 5, 7)
        l.phase = PomodoroPhase.BREAK
        l.remaining = 122
        l.cycles = 2
        l.running = true
        assertFalse(l.tick())
        assertEquals(PomodoroPhase.BREAK, l.phase)
        assertEquals(121, l.remaining)
        assertEquals(7, l.sound)
    }

    @Test fun frameShowsMinutesDigits_andPhaseBarSide() {
        val f = pomodoroFrame(25, PomodoroPhase.WORK, 1)
        assertEquals(169, f.size)
        assertTrue(f[1 * 13 + 3] > 0); assertTrue(f[1 * 13 + 7] > 0) // "25" top digits
        assertEquals(120, f[6 * 13 + 3]); assertEquals(120, f[6 * 13 + 5]) // work bar left, dim
        assertEquals(0, f[6 * 13 + 7]); assertEquals(0, f[6 * 13 + 9]) // break side dark
        assertEquals(0, f[3 * 13 + 6]) // blink dot off on odd tick
        val blink = pomodoroFrame(25, PomodoroPhase.WORK, 0)
        assertEquals(255, blink[3 * 13 + 6])
        val brk = pomodoroFrame(5, PomodoroPhase.BREAK, 0)
        assertEquals(120, brk[6 * 13 + 7]); assertEquals(0, brk[6 * 13 + 3])
    }

    @Test fun phaseFlashHighlightsTheNewPhase() {
        val toBreak = phaseFlashFrame(PomodoroPhase.BREAK, 5)
        assertEquals(255, toBreak[6 * 13 + 7]); assertEquals(60, toBreak[6 * 13 + 3])
        assertTrue(toBreak[1 * 13 + 7] > 0) // "05"
        val toWork = phaseFlashFrame(PomodoroPhase.WORK, 25)
        assertEquals(255, toWork[6 * 13 + 3]); assertEquals(60, toWork[6 * 13 + 7])
    }

    @Test fun framesStayInsideTheCircle() {
        for (f in listOf(pomodoroFrame(99, PomodoroPhase.WORK, 0), phaseFlashFrame(PomodoroPhase.BREAK, 60)))
            for (i in f.indices) if (f[i] > 0) assertTrue(inCircle(13, i % 13, i / 13))
    }

    @Test fun dumps() {
        dump("pomodoro_work_25", pomodoroFrame(25, PomodoroPhase.WORK, 0))
        dump("pomodoro_work_25_off", pomodoroFrame(25, PomodoroPhase.WORK, 1))
        dump("pomodoro_break_5", pomodoroFrame(5, PomodoroPhase.BREAK, 0))
        dump("pomodoro_flash_break", phaseFlashFrame(PomodoroPhase.BREAK, 5))
        dump("pomodoro_flash_work", phaseFlashFrame(PomodoroPhase.WORK, 25))
    }
}
