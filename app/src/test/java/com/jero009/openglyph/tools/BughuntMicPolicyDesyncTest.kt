package com.jero009.openglyph.tools

import com.jero009.openglyph.tools.visualizer.MicAction
import com.jero009.openglyph.tools.visualizer.MicPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bug hunt (v2.3.5): the lazy-capture policy trusts START_CAPTURE. When the service fails to
 *  open the recorder (mic busy, projection consent consumed, permission revoked mid-run), the
 *  policy stayed capturing=true forever -> the visualizer read silence and held a black frame
 *  for the whole track. A failed open must be reported so the policy retries. */
class BughuntMicPolicyDesyncTest {
    @Test fun failedOpen_reportsTheRecorderClosed_andRetriesAfterDebounce() {
        val p = MicPolicy(debounceMs = 500)
        // music starts -> debounce elapses -> open
        assertEquals(MicAction.KEEP, p.evaluate(true, true, true, 0))
        assertEquals(MicAction.START_CAPTURE, p.evaluate(true, true, true, 600))
        // ...the open FAILS on the device (no recorder!). Report it:
        p.forceStopped()
        assertFalse("the policy must not claim an open capture after a failed open", p.capturing)
        // still within the debounce: wait, then retry
        assertEquals(MicAction.KEEP, p.evaluate(true, true, true, 700))
        assertEquals(MicAction.START_CAPTURE, p.evaluate(true, true, true, 1300))
    }

    @Test fun forceStopped_whileIdleIsHarmless() {
        val p = MicPolicy(debounceMs = 100)
        p.forceStopped()
        assertFalse(p.capturing)
        assertEquals(MicAction.KEEP, p.evaluate(false, true, true, 0))
    }

    @Test fun successfulFlow_unaffected_byTheFailurePath() {
        val p = MicPolicy(debounceMs = 100)
        assertEquals(MicAction.KEEP, p.evaluate(true, true, true, 0))
        assertEquals(MicAction.START_CAPTURE, p.evaluate(true, true, true, 200))
        p.forceStopped()
        // desired drops -> clean STOP semantics preserved
        assertEquals(MicAction.STOP_CAPTURE, p.evaluate(true, false, true, 400))
        assertFalse(p.capturing)
    }
}
