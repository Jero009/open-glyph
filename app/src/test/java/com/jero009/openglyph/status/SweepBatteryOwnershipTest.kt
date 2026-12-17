package com.jero009.openglyph.status

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sweep bug 5: plugging the charger fires BOTH the charging trigger (FLASH mode icon flash)
 * and the battery tool's percent flash - whichever landed later ate the whole window and the
 * charging icon never showed. Ownership: the trigger event flash owns the plug-in moment;
 * the battery tool only flashes its percent frame when the flash slot is free, and its
 * wattage hold resumes after.
 */
class SweepBatteryOwnershipTest {

    @Test
    fun `battery percent flash fires when the flash slot is free`() {
        assertTrue(BatteryTool.percentFlashAllowed(flashBusy = false))
    }

    @Test
    fun `battery percent flash yields while an event flash is up`() {
        // e.g. the charging trigger icon (or a volume flash) is already on the matrix
        assertFalse(BatteryTool.percentFlashAllowed(flashBusy = true))
    }
}
