package com.jero009.openglyph.tools.pomodoro

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid

enum class PomodoroPhase { WORK, BREAK }

/**
 * Pure pomodoro state machine. Lengths come in minutes (Settings.pomodoroWork/Break), time advances by
 * [tick]. The service keeps the public fields in its own "pomodoro" SharedPreferences file so the timer
 * survives process death.
 */
class PomodoroLogic(workMin: Int, breakMin: Int, val sound: Int) {
    val workSec = workMin * 60
    val breakSec = breakMin * 60
    var phase = PomodoroPhase.WORK
    var remaining = workSec
    var running = false
    var cycles = 0
    var finished = false

    fun start() { if (!finished) running = true }
    fun pause() { running = false }

    fun reset() {
        phase = PomodoroPhase.WORK
        remaining = workSec
        running = false
        cycles = 0
        finished = false
    }

    /** Advances [seconds] while running. True when a phase ended (next one began, or the timer finished). */
    fun tick(seconds: Int = 1): Boolean {
        if (!running || finished || seconds <= 0) return false
        remaining -= seconds
        var ended = false
        while (remaining <= 0 && !finished) {
            ended = true
            if (phase == PomodoroPhase.WORK) {
                phase = PomodoroPhase.BREAK
                remaining += breakSec
            } else {
                cycles++
                finished = true
                running = false
                remaining = 0
            }
        }
        return ended
    }

    fun minutes(): Int = (remaining + 59) / 60
    fun minutesOf(phase: PomodoroPhase): Int = (if (phase == PomodoroPhase.WORK) workSec else breakSec) / 60
}

/** Remaining minutes as 3x5 digits, phase as a dim bar on the middle row (left = work, right = break), a blinking dot while ticking. */
fun pomodoroFrame(minutes: Int, phase: PomodoroPhase, tick: Int = 0, n: Int = 13): Frame {
    val g = Grid(n)
    g.text("%02d".format(minutes.coerceIn(0, 99)), 3, 1)
    val mid = n / 2
    val bar = if (phase == PomodoroPhase.WORK) 3..5 else 7..9
    for (x in bar) g.set(x, mid, 120)
    if (tick % 2 == 0) g.set(6, 3)
    return g.frame()
}

/** End-of-phase announcement: the new phase's minutes with its bar side bright, the other side faint. */
fun phaseFlashFrame(phase: PomodoroPhase, minutes: Int, n: Int = 13): Frame {
    val g = Grid(n)
    g.text("%02d".format(minutes.coerceIn(0, 99)), 3, 1)
    val mid = n / 2
    for (x in 3..5) g.set(x, mid, if (phase == PomodoroPhase.WORK) 255 else 60)
    for (x in 7..9) g.set(x, mid, if (phase == PomodoroPhase.BREAK) 255 else 60)
    return g.frame()
}
