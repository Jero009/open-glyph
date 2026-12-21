package com.jero009.openglyph.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Day/night AOD schedule guards: the midnight-wrap-aware night window [startMin, endMin). */
class DayNightScheduleTest {

    @Test fun wrapWindow_nightCrossesMidnight() {
        // 22:00 -> 08:30 (1320 -> 510): night from the start, over midnight, up to the end
        assertTrue(Settings.isNight(nowMin = 1320, startMin = 1320, endMin = 510))
        assertTrue(Settings.isNight(nowMin = 0, startMin = 1320, endMin = 510))
        assertTrue(Settings.isNight(nowMin = 509, startMin = 1320, endMin = 510))
        assertFalse("end is exclusive", Settings.isNight(nowMin = 510, startMin = 1320, endMin = 510))
        assertFalse(Settings.isNight(nowMin = 600, startMin = 1320, endMin = 510))
    }

    @Test fun straightWindow_startBeforeEnd() {
        assertTrue(Settings.isNight(nowMin = 700, startMin = 600, endMin = 800))
        assertFalse(Settings.isNight(nowMin = 500, startMin = 600, endMin = 800))
        assertFalse("end is exclusive", Settings.isNight(nowMin = 800, startMin = 600, endMin = 800))
    }

    @Test fun startEqualsEnd_disablesTheWindow() {
        for (now in listOf(0, 300, 720, 1320, 1439)) assertFalse(Settings.isNight(now, 360, 360))
    }

    @Test fun valuesCoerceIntoZeroTo1439() {
        assertTrue("now -5 -> 0 inside [0, 100)", Settings.isNight(-5, -100, 100))
        assertFalse("now 2000 -> 1439 outside [100, 200)", Settings.isNight(2000, 100, 200))
        assertFalse("end 1500 clamps to 1439, end exclusive: [1300, 1439) excludes 1439", Settings.isNight(2000, 1300, 1500))
        assertTrue("now 1300 is the inclusive start", Settings.isNight(1300, 1300, 1500))
    }
}
