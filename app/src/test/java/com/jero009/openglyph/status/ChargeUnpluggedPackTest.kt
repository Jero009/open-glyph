package com.jero009.openglyph.status

import com.jero009.openglyph.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Test

/** v2.7 two-packs-per-cable-state: the pack a charge flash reads depends on the cable. */
class ChargeUnpluggedPackTest {
    @Test fun plugInAlwaysReadsTheChargingPack() {
        assertEquals("Cable", Settings.chargePackIdFor("Battery", "Cable", charging = true))
    }

    @Test fun shakesWhileChargingReadTheChargingPack() {
        assertEquals("Cable", Settings.chargePackIdFor("Battery", "Cable", charging = true))
    }

    @Test fun shakesOnBatteryReadTheUnpluggedPack() {
        assertEquals("Battery", Settings.chargePackIdFor("Battery", "Cable", charging = false))
    }

    @Test fun noUnpluggedPackFallsBackToTheChargingPack() {
        assertEquals("Cable", Settings.chargePackIdFor("", "Cable", charging = false))
    }
}
