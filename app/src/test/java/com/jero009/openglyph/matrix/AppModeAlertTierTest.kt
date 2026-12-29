package com.jero009.openglyph.matrix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-B4a (C2-2): the render pass is 3-tier - alert:e: (pass 2) > alert: (pass 1) > the rest
 * (pass 0, where the existing trigger:/flash: priority over other holds stands).
 */
class AppModeAlertTierTest {

    private val frame = Grid(13).frame()

    @Test
    fun `essential alert pass first, normal second, trigger and other holds last`() {
        AppMode.clear()
        var callsE = 0; var callsN = 0; var callsT = 0; var callsO = 0
        AppMode.hold("alert:e:x") { callsE++; frame }
        AppMode.hold("alert:x") { callsN++; frame }
        AppMode.hold("trigger:x") { callsT++; frame }
        AppMode.hold("other") { callsO++; frame }
        assertTrue(AppMode.render())
        assertEquals(1, callsE); assertEquals(0, callsN); assertEquals(0, callsT); assertEquals(0, callsO)
        AppMode.hold("alert:e:x", null)
        assertTrue(AppMode.render())
        assertEquals(1, callsN); assertEquals(0, callsT); assertEquals(0, callsO)
        AppMode.hold("alert:x", null)
        assertTrue(AppMode.render()) // trigger outranks the plain hold in pass 0
        assertEquals(1, callsT); assertEquals(0, callsO)
        AppMode.hold("trigger:x", null)
        assertTrue(AppMode.render()) // only the plain hold is left: it renders last
        assertEquals(1, callsO)
        AppMode.hold("other", null)
        assertFalse(AppMode.holdsActive())
        AppMode.clear()
    }

    @Test
    fun `a null essential provider falls through to the normal alert`() {
        AppMode.clear()
        var callsN = 0
        AppMode.hold("alert:e:y") { null }
        AppMode.hold("alert:y") { callsN++; frame }
        assertTrue(AppMode.render())
        assertEquals(1, callsN)
        AppMode.hold("alert:y", null)
        AppMode.hold("alert:e:y", null)
        AppMode.clear()
    }
}
