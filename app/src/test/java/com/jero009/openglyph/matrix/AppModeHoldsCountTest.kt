package com.jero009.openglyph.matrix

import org.junit.Assert.assertEquals
import org.junit.Test

class AppModeHoldsCountTest {
    private val frame = Grid(13).frame()

    @Test
    fun `holdsCount tracks registrations, replacements and clears`() {
        AppMode.clear()
        assertEquals(0, AppMode.holdsCount())
        AppMode.hold("a") { frame }
        AppMode.hold("b") { null }
        assertEquals(2, AppMode.holdsCount())
        AppMode.hold("b", null)
        assertEquals(1, AppMode.holdsCount())
        AppMode.hold("a") { frame }   // re-registering the same id keeps one slot
        assertEquals(1, AppMode.holdsCount())
        AppMode.clear()
        assertEquals(0, AppMode.holdsCount())
    }
}
