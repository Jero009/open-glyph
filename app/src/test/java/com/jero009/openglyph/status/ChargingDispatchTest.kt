package com.jero009.openglyph.status

import org.junit.Assert.assertEquals
import org.junit.Test

/** WP-A2: pure charging dispatch - plug-in fires once, churn never re-triggers, unplug clears. */
class ChargingDispatchTest {

    @Test fun flashMode_plugInFiresOnce() {
        assertEquals(ChargingAction.FLASH_ONCE, chargingDispatch("FLASH", was = false, now = true))
        assertEquals(ChargingAction.FLASH_ONCE, chargingDispatch("FLASH", was = null, now = true))
    }

    @Test fun churn_whileCharging_neverRetriggers() {
        assertEquals(ChargingAction.NONE, chargingDispatch("FLASH", was = true, now = true))
        assertEquals(ChargingAction.NONE, chargingDispatch("HOLD", was = true, now = true))
        assertEquals(ChargingAction.NONE, chargingDispatch("UNTIL_UNPLUG", was = true, now = true))
    }

    @Test fun holdModes_holdOnPlugIn() {
        assertEquals(ChargingAction.HOLD_ON, chargingDispatch("HOLD", was = false, now = true))
        assertEquals(ChargingAction.HOLD_ON, chargingDispatch("UNTIL_UNPLUG", was = false, now = true))
        assertEquals(ChargingAction.HOLD_ON, chargingDispatch("UNTIL_UNPLUG", was = null, now = true))
    }

    @Test fun flashMode_firstSeed_staysSilent() {
        // a state predating the restart must not flash (generic FLASH first-sample rule)
        assertEquals(ChargingAction.FLASH_ONCE, chargingDispatch("FLASH", was = null, now = true))
    }

    @Test fun unplug_clearsHolds_only() {
        // clearing is a no-op hold removal when FLASH never held, so mode doesn't matter here
        assertEquals(ChargingAction.HOLD_CLEAR, chargingDispatch("HOLD", was = true, now = false))
        assertEquals(ChargingAction.HOLD_CLEAR, chargingDispatch("UNTIL_UNPLUG", was = true, now = false))
        assertEquals(ChargingAction.HOLD_CLEAR, chargingDispatch("FLASH", was = true, now = false))
        assertEquals(ChargingAction.NONE, chargingDispatch("FLASH", was = false, now = false))
        assertEquals(ChargingAction.NONE, chargingDispatch("HOLD", was = null, now = false))
    }

    @Test fun plugInOwnerPrecedence() {
        assertEquals(PlugInOwner.TRIGGER_ICON, plugInOwner(triggersOn = true,  plugFlashOn = true))
        assertEquals(PlugInOwner.TRIGGER_ICON, plugInOwner(triggersOn = true,  plugFlashOn = false))
        assertEquals(PlugInOwner.PACK_OR_PERCENT, plugInOwner(triggersOn = false, plugFlashOn = true))
        assertEquals(PlugInOwner.NONE, plugInOwner(triggersOn = false, plugFlashOn = false))
    }
}
