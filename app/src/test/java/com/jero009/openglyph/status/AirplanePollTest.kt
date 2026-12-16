package com.jero009.openglyph.status

import org.junit.Assert.assertEquals
import org.junit.Test

/** v2.0.1 authoritative airplane poll: Settings.Global.AIRPLANE_MODE_ON maps 0 -> off, nonzero -> on. */
class AirplanePollTest {
    @Test fun mapping() {
        assertEquals(false, airplaneOn(0))
        assertEquals(true, airplaneOn(1))
    }

    @Test fun otherNonzeroValuesReadAsOn() {
        assertEquals(true, airplaneOn(2))
    }
}
