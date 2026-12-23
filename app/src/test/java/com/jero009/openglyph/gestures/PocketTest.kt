package com.jero009.openglyph.gestures

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-A1: pocket rejection - sustained irregularity (carried phone) rejects; a short burst
 *  (a real shake, under 1.5 s) does not; quiet settles it back. */
class PocketTest {

    @Test fun shortBurst_notPocket() {
        val p = Pocket()
        var t = 0L
        var rejected = false
        repeat(10) { rejected = p.onSample(t, 0.5).let { if (it) true else rejected }; t += 50 }
        assertFalse("a 0.5 s burst is a shake, not a pocket", rejected)
    }

    @Test fun sustainedDither_rejectsAfter1500ms() {
        val p = Pocket()
        var t = 0L
        var rejected = false
        repeat(40) { rejected = p.onSample(t, 0.5).let { if (it) true else rejected }; t += 50 }
        assertTrue("2 s of chaos is a pocket", rejected)
    }

    @Test fun exactlyUnderSustain_stillAccepts() {
        val p = Pocket()
        var t = 0L
        var rejected = false
        repeat(29) { rejected = p.onSample(t, 0.5).let { if (it) true else rejected }; t += 50 }
        assertFalse(rejected)   // 1.45 s < 1.5 s
    }

    @Test fun settlesAfterQuiet() {
        val p = Pocket()
        var t = 0L
        repeat(40) { p.onSample(t, 0.5); t += 50 }
        assertTrue(p.onSample(t, 0.5))
        // quiet: below threshold for longer than the settle window -> profile clears
        t += POCKET_SETTLE_MS + 50
        assertFalse(p.onSample(t, 0.0))
    }

    @Test fun belowThresholdSample_notPocket_alone() {
        val p = Pocket()
        assertFalse(p.onSample(0, 0.3))
        assertFalse(p.onSample(10_000, 0.3))
    }
}
