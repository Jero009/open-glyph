package com.jero009.openglyph.aod

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-A8: the AOD battery-floor forced-off decision and the preference range clamp. */
class AodFloorTest {

    @Test fun belowFloor_forcesOff() {
        assertTrue(aodForcedOff(floor = 20, capacity = 19))
        assertTrue(aodForcedOff(floor = 20, capacity = 1))
    }

    @Test fun atFloor_isNotForcedOff() {
        assertFalse("the floor itself still renders", aodForcedOff(floor = 20, capacity = 20))
    }

    @Test fun aboveFloor_isNotForcedOff() {
        assertFalse(aodForcedOff(floor = 20, capacity = 21))
        assertFalse(aodForcedOff(floor = 20, capacity = 100))
    }

    @Test fun zeroFloor_disablesTheFeature() {
        for (cap in listOf(0, 1, 50, 100)) assertFalse(aodForcedOff(floor = 0, capacity = cap))
    }

    @Test fun negativeFloor_neverForcesOff() {
        assertFalse(aodForcedOff(floor = -10, capacity = 0))
    }

    @Test fun floorClamp_readPathRange() {
        assertEquals("negative restores clamp to 0 (off)", 0, aodFloorClamped(-5))
        assertEquals(0, aodFloorClamped(0))
        assertEquals(5, aodFloorClamped(5))
        assertEquals(100, aodFloorClamped(100))
        assertEquals("over 100 clamps to 100", 100, aodFloorClamped(150))
    }
}
