package com.jero009.openglyph.matrix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sweep bug 3: Triggers.flashIcon registered a temporary "flash:<id>" hold that returned null
 * forever after its deadline - the entry stayed in the hold map for good and was re-registered
 * on every rapid retrigger. The fix makes the provider remove itself when its window is over.
 * These tests pin the AppMode mechanism that enables that: a provider may call hold(id, null)
 * during render (reentrant lock, snapshot iteration) and the map shrinks immediately.
 */
class SweepAppModeTest {
    private val fA = Grid(13).apply { set(6, 6) }.frame()
    private val fB = Grid(13).apply { set(5, 6); set(7, 6) }.frame()

    private fun shown(): Frame? = MatrixController.live.value

    @Test
    fun `a provider may remove itself during render and the map shrinks at once`() {
        AppMode.clear()
        AppMode.hold("viz") { fA }
        AppMode.hold("flash:self") {
            AppMode.hold("flash:self", null)   // deadline passed: self-destruct
            null
        }
        assertTrue(AppMode.holdsActive())
        assertTrue(AppMode.render())   // self-removed provider yields null in the same pass, viz shows
        assertTrue(shown()?.contentEquals(fA) == true)
        assertFalse(AppMode.hasHold("flash:self"))   // removed during that render, not later
        AppMode.hold("viz", null)
        assertFalse(AppMode.render())   // nothing left
        assertNull(shown())
        AppMode.clear()
    }

    @Test
    fun `self-removing event provider falls through to lower-priority holds in one render`() {
        AppMode.clear()
        var calls = 0
        AppMode.hold("flash:x") { calls++; if (calls == 1) fA else { AppMode.hold("flash:x", null); null } }
        AppMode.hold("viz") { fB }
        assertTrue(AppMode.render())
        assertTrue(shown()?.contentEquals(fA) == true)   // window 1: flash frame up
        assertTrue(AppMode.render())
        assertTrue(shown()?.contentEquals(fB) == true)   // window over: hold shows, no null gap
        assertFalse(AppMode.hasHold("flash:x"))          // no stale entry
        AppMode.clear()
    }

    @Test
    fun `holdsActive false with only a self-removed provider left`() {
        AppMode.clear()
        AppMode.hold("flash:x") { AppMode.hold("flash:x", null); null }
        AppMode.render()
        assertFalse(AppMode.holdsActive())
        assertFalse(AppMode.render())
        assertNull(shown())
        AppMode.clear()
    }
}
