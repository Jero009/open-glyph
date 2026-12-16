package com.jero009.openglyph.matrix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class AppModeTest {
    private val frame = Grid(13).frame()

    @Test
    fun `concurrent hold mutations and renders never throw`() {
        val pool = Executors.newFixedThreadPool(8)
        val futures = (0 until 8).map { t ->
            pool.submit {
                repeat(500) { i ->
                    AppMode.hold("t$t") { frame }
                    AppMode.hold("t$t-${i % 7}", null)
                    AppMode.holdsActive()
                    AppMode.render()
                }
            }
        }
        futures.forEach { it.get(30, TimeUnit.SECONDS) }
        pool.shutdownNow()
        (0 until 8).forEach { AppMode.hold("t$it", null) }
        AppMode.clear()
        assertFalse(AppMode.holdsActive())
        assertFalse(AppMode.render())
    }

    @Test
    fun `render reports true while a hold provides a frame and false when removed`() {
        AppMode.clear()
        AppMode.hold("x") { frame }
        assertTrue(AppMode.holdsActive())
        assertTrue(AppMode.render())
        AppMode.hold("x", null)
        assertFalse(AppMode.holdsActive())
        assertEquals(null, AppMode.flash.value)
        AppMode.clear()
    }
}
