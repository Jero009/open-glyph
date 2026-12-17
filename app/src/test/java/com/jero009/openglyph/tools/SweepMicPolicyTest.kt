package com.jero009.openglyph.tools

import com.jero009.openglyph.tools.visualizer.MicAction
import com.jero009.openglyph.tools.visualizer.MicPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Sweep bug 6: the trigger render loop dropped to 100 ms - verify the MicPolicy debounce is
 * wall-time based, so the lazy recorder opens/closes after exactly [MIC_DEBOUNCE_MS] of a
 * persisted desired state no matter the evaluation cadence (the visualizer loop itself polls
 * every ~66 ms; any 100 ms-ish cadence must behave identically).
 */
class SweepMicPolicyTest {

    private fun eval(p: MicPolicy, nowMs: Long, playing: Boolean = true, enabled: Boolean = true, included: Boolean = true) =
        p.evaluate(enabled, playing, included, nowMs)

    @Test
    fun `desired flip at 100 ms cadence opens exactly after 500 ms`() {
        val p = MicPolicy(500)
        val actions = (0..6).map { t -> eval(p, t * 100L) }
        assertEquals(
            listOf(MicAction.KEEP, MicAction.KEEP, MicAction.KEEP, MicAction.KEEP, MicAction.KEEP, MicAction.START_CAPTURE, MicAction.KEEP),
            actions)
        assertEquals(true, p.capturing)
    }

    @Test
    fun `rapid flips every 100 ms never open the recorder`() {
        val p = MicPolicy(500)
        for (t in 0..20) {
            val playing = t % 2 == 0
            assertEquals(MicAction.KEEP, eval(p, t * 100L, playing = playing))
        }
        assertEquals(false, p.capturing)
    }

    @Test
    fun `music stopping releases the recorder within the debounce at 100 ms cadence`() {
        val p = MicPolicy(500)
        p.evaluate(true, true, true, 0)
        assertEquals(MicAction.START_CAPTURE, eval(p, 500))
        assertEquals(true, p.capturing)
        // music stops at 600: one clean STOP at 1100, then idle KEEPs
        assertEquals(MicAction.KEEP, eval(p, 600, playing = false))
        assertEquals(MicAction.KEEP, eval(p, 1000, playing = false))
        assertEquals(MicAction.STOP_CAPTURE, eval(p, 1100, playing = false))
        assertEquals(false, p.capturing)
        assertEquals(MicAction.KEEP, eval(p, 1200, playing = false))
    }

    @Test
    fun `failed recorder retry is anchored in wall time regardless of cadence`() {
        val p = MicPolicy(500)
        p.evaluate(true, true, true, 0)
        assertEquals(MicAction.START_CAPTURE, eval(p, 500))
        p.forceStopped()   // open failed at ~500
        assertEquals(false, p.capturing)
        // polls keep coming; retry must not fire before 1000
        assertEquals(MicAction.KEEP, eval(p, 600))
        assertEquals(MicAction.KEEP, eval(p, 900))
        assertEquals(MicAction.START_CAPTURE, eval(p, 1000))
        assertEquals(true, p.capturing)
    }

    @Test
    fun `failure with the music stopping emits one clean stop and goes idle`() {
        val p = MicPolicy(500)
        p.evaluate(true, true, true, 0)
        assertEquals(MicAction.START_CAPTURE, eval(p, 500))
        p.forceStopped()
        assertEquals(MicAction.STOP_CAPTURE, eval(p, 600, playing = false))
        assertEquals(false, p.capturing)
        assertEquals(MicAction.KEEP, eval(p, 700, playing = false))
    }

    @Test
    fun `tool disable mid-flip never opens and re-enable re-debounces`() {
        val p = MicPolicy(500)
        p.evaluate(true, true, true, 0)      // desired=true pending, recorder never opened
        // disabling drops the pending flip - there is no capture to release, so KEEP
        assertEquals(MicAction.KEEP, eval(p, 100, enabled = false))
        assertEquals(false, p.capturing)
        // a later re-enable must re-debounce, not insta-open from the stale anchor
        assertEquals(MicAction.KEEP, eval(p, 1000))
        assertEquals(MicAction.START_CAPTURE, eval(p, 1500))
        assertEquals(true, p.capturing)
    }
}
