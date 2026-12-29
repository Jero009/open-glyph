package com.jero009.openglyph.tools.visualizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-A5: pure step-aside window tests. While the visualizer hold is up, a call
 * (or a playing alert, per scope) suppresses it for step_aside_s; the window then
 * expires and the visualizer returns. A new event re-arms the window.
 */
class StepAsideTest {

    @Test
    fun `suppression starts on a call event`() {
        val sa = StepAside(5, StepAside.SCOPE_CALLS)
        assertTrue(sa.mayShow(0, callActive = false, alertActive = false))
        assertFalse("call up -> visualizer yields", sa.mayShow(1, callActive = true, alertActive = false))
    }

    @Test
    fun `window expires and visualizer returns`() {
        val sa = StepAside(5, StepAside.SCOPE_CALLS)
        assertFalse(sa.mayShow(0, callActive = true, alertActive = false))
        assertFalse(sa.mayShow(4_999, callActive = false, alertActive = false))
        assertTrue("after 5 s the visualizer is back", sa.mayShow(5_000, callActive = false, alertActive = false))
        assertTrue(sa.mayShow(60_000, callActive = false, alertActive = false))
    }

    @Test
    fun `suppression persists while the call stays up`() {
        val sa = StepAside(3, StepAside.SCOPE_CALLS)
        assertFalse(sa.mayShow(0, callActive = true, alertActive = false))
        assertFalse(sa.mayShow(10_000, callActive = true, alertActive = false))
        assertFalse(sa.mayShow(12_999, callActive = false, alertActive = false))
        assertTrue(sa.mayShow(13_000, callActive = false, alertActive = false))
    }

    @Test
    fun `a new event after expiry re-arms`() {
        val sa = StepAside(5, StepAside.SCOPE_CALLS)
        assertFalse(sa.mayShow(0, callActive = true, alertActive = false))
        assertTrue(sa.mayShow(5_000, callActive = false, alertActive = false))
        assertFalse("second call re-arms the window", sa.mayShow(6_000, callActive = true, alertActive = false))
        assertFalse(sa.mayShow(10_999, callActive = false, alertActive = false))
        assertTrue(sa.mayShow(11_000, callActive = false, alertActive = false))
    }

    @Test
    fun `calls-only scope ignores alerts`() {
        val sa = StepAside(5, StepAside.SCOPE_CALLS)
        assertTrue("alert alone does not suppress in calls scope", sa.mayShow(0, callActive = false, alertActive = true))
        assertTrue(sa.mayShow(1_000, callActive = false, alertActive = true))
    }

    @Test
    fun `calls+alerts scope suppresses on alerts too`() {
        val sa = StepAside(5, StepAside.SCOPE_CALLS_ALERTS)
        assertFalse(sa.mayShow(0, callActive = false, alertActive = true))
        assertTrue(sa.mayShow(5_000, callActive = false, alertActive = false))
        // and calls still suppress
        val sa2 = StepAside(8, StepAside.SCOPE_CALLS_ALERTS)
        assertFalse(sa2.mayShow(0, callActive = true, alertActive = false))
        assertFalse(sa2.mayShow(7_999, callActive = false, alertActive = false))
        assertTrue(sa2.mayShow(8_000, callActive = false, alertActive = false))
    }

    @Test
    fun `default configuration is 5 seconds calls scope`() {
        assertEquals(5, StepAside.DEFAULT_STEP_ASIDE_S)
        assertEquals("calls", StepAside.DEFAULT_SCOPE)
        val sa = StepAside(StepAside.DEFAULT_STEP_ASIDE_S.toLong(), StepAside.DEFAULT_SCOPE)
        assertFalse(sa.mayShow(0, callActive = true, alertActive = false))
        assertTrue(sa.mayShow(5_000, callActive = false, alertActive = false))
    }

    @Test
    fun `configured window length is honoured`() {
        StepAside.VALID_STEP_ASIDE_S.forEach { s ->
            val sa = StepAside(s.toLong(), StepAside.SCOPE_CALLS)
            assertFalse(sa.mayShow(0, callActive = true, alertActive = false))
            assertFalse(sa.mayShow(s * 1000L - 1, callActive = false, alertActive = false))
            assertTrue(sa.mayShow(s * 1000L, callActive = false, alertActive = false))
        }
    }
}

private fun assertEquals(a: Any, b: Any) = org.junit.Assert.assertEquals(a, b)
