package com.jero009.openglyph.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerTest {
    @Test
    fun countdownTicks() {
        assertEquals(2, Actions.timerSecondsLeft(0, 2))
        assertEquals(1, Actions.timerSecondsLeft(900, 2))
        assertEquals(1, Actions.timerSecondsLeft(1000, 2))
        assertEquals(0, Actions.timerSecondsLeft(1990, 2))
        assertEquals(0, Actions.timerSecondsLeft(2000, 2))
    }

    @Test
    fun expiryExactlyAtZero() {
        assertFalse(Actions.timerExpired(1999, 2))
        assertTrue(Actions.timerExpired(2000, 2))
        assertTrue(Actions.timerExpired(2500, 2))
    }

    @Test
    fun shortAndLongDurations() {
        assertEquals(1, Actions.timerSecondsLeft(0, 1)) // minimum (20 ms-scale tick test domain)
        assertEquals(3600, Actions.timerSecondsLeft(0, 3600)) // maximum
        assertEquals(3599, Actions.timerSecondsLeft(1000, 3600))
    }
}
