package com.jero009.openglyph.status

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sweep bug 7: the boot receiver must answer exactly the hooks wired in the manifest -
 * boot completed, direct boot (locked boot), OEM quick boot, and package-replaced - and
 * nothing else. Pure contract so the receiver's when-branch cannot drift from the manifest.
 */
class SweepBootActionsTest {

    @Test
    fun `all four manifest hooks restart the service`() {
        assertTrue(restartAction("android.intent.action.BOOT_COMPLETED"))
        assertTrue(restartAction("android.intent.action.LOCKED_BOOT_COMPLETED"))
        assertTrue(restartAction("android.intent.action.QUICKBOOT_POWERON"))
        assertTrue(restartAction("android.intent.action.MY_PACKAGE_REPLACED"))
    }

    @Test
    fun `unrelated broadcasts never restart the service`() {
        assertFalse(restartAction(null))
        assertFalse(restartAction(""))
        assertFalse(restartAction("android.intent.action.TIME_SET"))
        assertFalse(restartAction("android.intent.action.TIMEZONE_CHANGED"))
        assertFalse(restartAction("com.jero009.openglyph.aod.ACTION_REFRESH"))
        // case-sensitive exact match: a spoofed casing must not trigger a start
        assertFalse(restartAction("android.intent.action.BOOT_COMPLETED "))   // trailing space
        assertFalse(restartAction("ANDROID.INTENT.ACTION.BOOT_COMPLETED"))
    }
}
