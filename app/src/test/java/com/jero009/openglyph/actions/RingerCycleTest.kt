package com.jero009.openglyph.actions

import org.junit.Assert.assertEquals
import org.junit.Test

class RingerCycleTest {
    @Test
    fun cycleNormalToVibrateToSilentToNormal() {
        assertEquals(1, Actions.nextRinger(0)) // normal -> vibrate
        assertEquals(2, Actions.nextRinger(1)) // vibrate -> silent
        assertEquals(0, Actions.nextRinger(2)) // silent -> normal
    }

    @Test
    fun unknownModeFallsBackToNormal() {
        assertEquals(0, Actions.nextRinger(99))
        assertEquals(0, Actions.nextRinger(-1))
    }
}
