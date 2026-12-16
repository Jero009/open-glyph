package com.jero009.openglyph.matrix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bug hunt: AppMode arbitration edges (holds ordering, provider invocation counts, own/clear).
 * Uses the AppMode singleton — every test resets with clear() first, and never touches flash()
 * (it needs a Looper).
 */
class BughuntAppModeTest {
    private val fA = Grid(13).apply { set(6, 6) }.frame()
    private val fB = Grid(13).apply { set(5, 6); set(7, 6) }.frame()

    private fun shown(): Frame? = MatrixController.live.value

    @Test
    fun `hold provider runs exactly once per render`() {
        AppMode.clear()
        var calls = 0
        AppMode.hold("bh") { calls++; fA }
        AppMode.render()
        assertEquals("provider side effects must advance once per render, not twice", 1, calls)
        AppMode.clear()
    }

    @Test
    fun `last registered non-null hold wins and removal falls back`() {
        AppMode.clear()
        AppMode.hold("bhA") { fA }
        AppMode.hold("bhB") { fB }
        assertTrue(AppMode.render())
        assertTrue(shown()?.contentEquals(fB) == true)
        AppMode.hold("bhB", null)
        assertTrue(AppMode.render())
        assertTrue(shown()?.contentEquals(fA) == true)
        AppMode.clear()
    }

    @Test
    fun `null provider never wins over an earlier live hold`() {
        AppMode.clear()
        AppMode.hold("bhA") { fA }
        AppMode.hold("bhDead") { null }   // registered last: must be treated as absent
        assertTrue(AppMode.holdsActive())
        assertTrue(AppMode.render())
        assertTrue(shown()?.contentEquals(fA) == true)
        AppMode.clear()
    }

    @Test
    fun `re-registering the same id replaces the provider and moves it last`() {
        AppMode.clear()
        AppMode.hold("bhA") { fA }
        AppMode.hold("bhB") { fB }
        AppMode.hold("bhA") { fA }        // re-register: now the newest hold
        assertTrue(AppMode.render())
        assertTrue(shown()?.contentEquals(fA) == true)
        AppMode.clear()
    }

    @Test
    fun `own suppresses rendering and provider side effects until released`() {
        AppMode.clear()
        var calls = 0
        AppMode.hold("bh") { calls++; fA }
        AppMode.own("game")
        assertFalse(AppMode.render())
        assertEquals("owner must suppress provider side effects", 0, calls)
        AppMode.own(null)
        assertTrue(AppMode.render())
        assertEquals(1, calls)
        AppMode.clear()
    }

    @Test
    fun `clear removes holds owner and the shown frame`() {
        AppMode.hold("bhA") { fA }
        AppMode.hold("bhB") { fB }
        AppMode.own("x")
        AppMode.clear()
        assertFalse(AppMode.holdsActive())
        assertFalse(AppMode.render())
        assertNull(shown())
    }

    @Test
    fun `render with nothing registered is a clean false`() {
        AppMode.clear()
        assertFalse(AppMode.render())
        assertFalse(AppMode.holdsActive())
        assertNull(shown())
    }
}
