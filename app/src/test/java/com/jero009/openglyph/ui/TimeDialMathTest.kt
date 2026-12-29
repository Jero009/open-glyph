package com.jero009.openglyph.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/** Pure dial math: 00:00 at TOP, clockwise; 24 h ring = 15 deg/h, minute ring = 6 deg/min. */
class TimeDialMathTest {

    @Test
    fun minuteAngle_topAtZero_clockwise() {
        assertEquals(0, angleOf(0))
        assertEquals(90, angleOf(15))
        assertEquals(270, angleOf(45))
    }

    @Test
    fun hourAngle_topAtMidnight_clockwise() {
        assertEquals(0, angleOfHour(0))
        assertEquals(90, angleOfHour(6))
        assertEquals(270, angleOfHour(18))
    }

    @Test
    fun minuteForAngle_snapsToFiveMinutes() {
        assertEquals(0, minuteForAngle(0.0))
        assertEquals(15, minuteForAngle(90.0))
        assertEquals(45, minuteForAngle(270.0))
    }

    @Test
    fun minuteForAngle_wrapsAndRoundsNearest() {
        assertEquals(0, minuteForAngle(359.0))
        assertEquals(30, minuteForAngle(177.0))
    }

    @Test
    fun hourForAngle_mapsClockwise() {
        assertEquals(0, hourForAngle(0.0))
        assertEquals(6, hourForAngle(90.0))
        assertEquals(12, hourForAngle(180.0))
        assertEquals(18, hourForAngle(270.0))
        assertEquals(0, hourForAngle(359.0))
    }

    @Test
    fun tickMajor_everyFifth() {
        assertTrue(tickMajor(0))
        assertTrue(tickMajor(5))
        assertTrue(tickMajor(55))
        assertFalse(tickMajor(3))
        assertFalse(tickMajor(59))
    }

    @Test
    fun minuteForAngle_customSnap() {
        assertEquals(45, minuteForAngle(270.0, snap = 15))
    }
}
