package com.jero009.openglyph.tools

import com.jero009.openglyph.tools.visualizer.MicAction
import com.jero009.openglyph.tools.visualizer.MicPolicy
import com.jero009.openglyph.tools.visualizer.FrameSource
import com.jero009.openglyph.tools.visualizer.frameSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lazy mic capture: the recorder opens only while music is actually audible, debounced. */
class MicPolicyTest {
    private fun MicPolicy.runToCapturing(atMs: Long = 500): MicPolicy {
        assertEquals(MicAction.KEEP, evaluate(true, true, true, 0))
        assertEquals(MicAction.START_CAPTURE, evaluate(true, true, true, atMs))
        assertTrue(capturing)
        return this
    }

    @Test fun capturesOnlyAfterTheDesiredStateHoldsForTheDebounce() {
        val p = MicPolicy()
        assertEquals(MicAction.KEEP, p.evaluate(true, true, true, 0))
        assertEquals(MicAction.KEEP, p.evaluate(true, true, true, 499))
        assertFalse(p.capturing)
        assertEquals(MicAction.START_CAPTURE, p.evaluate(true, true, true, 500))
        assertTrue(p.capturing)
        assertEquals(MicAction.KEEP, p.evaluate(true, true, true, 1000))
    }

    @Test fun releasesAfterTheDebounceWhenMusicPauses() {
        val p = MicPolicy().runToCapturing()
        assertEquals(MicAction.KEEP, p.evaluate(true, false, true, 700))
        assertTrue(p.capturing)
        assertEquals(MicAction.STOP_CAPTURE, p.evaluate(true, false, true, 1200))
        assertFalse(p.capturing)
        assertEquals(MicAction.KEEP, p.evaluate(true, false, true, 1300))
    }

    @Test fun stopsWhenThePlayingAppIsNotIncluded() {
        val p = MicPolicy().runToCapturing()
        assertEquals(MicAction.KEEP, p.evaluate(true, true, false, 1500))
        assertEquals(MicAction.STOP_CAPTURE, p.evaluate(true, true, false, 2000))
        assertFalse(p.capturing)
    }

    @Test fun neverCapturesWhenTheAppIsExcludedEvenWhilePlaying() {
        val p = MicPolicy()
        for (t in longArrayOf(0, 400, 1000, 5000)) {
            assertEquals(MicAction.KEEP, p.evaluate(true, true, false, t))
        }
        assertFalse(p.capturing)
    }

    @Test fun stopsWhenTheToolIsDisabled() {
        val p = MicPolicy().runToCapturing()
        assertEquals(MicAction.KEEP, p.evaluate(false, true, true, 1200))
        assertEquals(MicAction.STOP_CAPTURE, p.evaluate(false, true, true, 1700))
        assertFalse(p.capturing)
    }

    @Test fun trackSkipFlapNeverReleasesTheRecorder() {
        val p = MicPolicy().runToCapturing()
        // Music pauses for 480 ms (track skip gap), then plays again: never a STOP.
        assertEquals(MicAction.KEEP, p.evaluate(true, false, true, 1000))
        assertEquals(MicAction.KEEP, p.evaluate(true, true, true, 1480))
        assertEquals(MicAction.KEEP, p.evaluate(true, false, true, 2000))
        assertEquals(MicAction.KEEP, p.evaluate(true, true, true, 2400))
        assertTrue("still capturing after flaps", p.capturing)
        // A pause that holds past the debounce does release.
        assertEquals(MicAction.KEEP, p.evaluate(true, false, true, 3000))
        assertEquals(MicAction.STOP_CAPTURE, p.evaluate(true, false, true, 3500))
        assertFalse(p.capturing)
    }

    @Test fun startBlipShorterThanTheDebounceNeverOpensTheRecorder() {
        val p = MicPolicy()
        assertEquals(MicAction.KEEP, p.evaluate(true, true, true, 0))
        assertEquals(MicAction.KEEP, p.evaluate(true, false, true, 400))
        assertEquals(MicAction.KEEP, p.evaluate(true, false, true, 1000))
        assertFalse(p.capturing)
    }

    @Test fun reopensAfterARealPauseAndResume() {
        val p = MicPolicy().runToCapturing()
        assertEquals(MicAction.KEEP, p.evaluate(true, false, true, 1500))
        assertEquals(MicAction.STOP_CAPTURE, p.evaluate(true, false, true, 2000))
        assertFalse(p.capturing)
        // Lasting resume -> debounced restart.
        assertEquals(MicAction.KEEP, p.evaluate(true, true, true, 2200))
        assertEquals(MicAction.START_CAPTURE, p.evaluate(true, true, true, 2700))
        assertTrue(p.capturing)
    }

    @Test fun lastTransitionMsTracksThePendingChangeOnly() {
        val p = MicPolicy()
        p.evaluate(true, true, true, 0)
        assertEquals("pending start observed at t=0", 0, p.lastTransitionMs)
        p.evaluate(true, true, true, 600)          // transition applied
        assertEquals(0, p.lastTransitionMs)
        p.evaluate(true, false, true, 900)         // pending stop observed
        assertEquals(900, p.lastTransitionMs)
        p.evaluate(true, true, true, 1000)         // flap cancels the pending stop
        assertEquals(0, p.lastTransitionMs)
    }

    @Test fun customDebounceIsHonoured() {
        val p = MicPolicy(debounceMs = 200)
        assertEquals(MicAction.KEEP, p.evaluate(true, true, true, 199))
        assertEquals(MicAction.KEEP, p.evaluate(true, true, true, 300))
        assertEquals(MicAction.START_CAPTURE, p.evaluate(true, true, true, 400))
    }

    // ---- v2.3.1 mode arbitration ----

    @Test fun micModeCapturesWhileMusicPlays() {
        assertEquals(FrameSource.CAPTURED, frameSource(noMic = false, musicPlaying = true, appIncluded = true))
    }

    @Test fun noMicModeIsAlwaysSynthetic() {
        assertEquals(FrameSource.SYNTHETIC_PLAYING, frameSource(noMic = true, musicPlaying = true, appIncluded = true))
        assertEquals(FrameSource.SYNTHETIC_PAUSED, frameSource(noMic = true, musicPlaying = false, appIncluded = true))
    }

    @Test fun pausedMusicShowsThePausedStaticInBothModes() {
        assertEquals(FrameSource.SYNTHETIC_PAUSED, frameSource(noMic = false, musicPlaying = false, appIncluded = true))
        assertEquals(FrameSource.SYNTHETIC_PAUSED, frameSource(noMic = true, musicPlaying = false, appIncluded = true))
    }

    @Test fun includeGateDarkensBothModes() {
        assertEquals(FrameSource.DARK, frameSource(noMic = false, musicPlaying = true, appIncluded = false))
        assertEquals(FrameSource.DARK, frameSource(noMic = true, musicPlaying = true, appIncluded = false))
        assertEquals(FrameSource.DARK, frameSource(noMic = true, musicPlaying = false, appIncluded = false))
    }
}
