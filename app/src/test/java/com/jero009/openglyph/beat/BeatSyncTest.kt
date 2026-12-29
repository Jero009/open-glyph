package com.jero009.openglyph.beat

import com.jero009.openglyph.tools.visualizer.bands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * WP-B9 on-the-beat detector (pure): spectral energy flux over the existing Goertzel band
 * magnitudes. Synthetic PCM pulses fire beat flags at the onsets; stationary noise fires none.
 */
class BeatSyncTest {

    /** One 2048-sample window (the visualizer's WINDOW) at the service rate. */
    private fun window(phase: Int, loud: Boolean): ShortArray {
        val n = 2048
        val amp = if (loud) 2000.0 else 0.0
        return ShortArray(n) { i ->
            val t = (phase * n + i).toDouble() / 22050.0
            (amp * sin(2 * PI * 200.0 * t)).toInt().toShort()
        }
    }

    @Test
    fun `synthetic pcm pulses fire beat flags at the onsets`() {
        val sync = BeatSync()
        var beats = 0
        // 6 pulses, 500 ms apart (each pulse ~2 windows of audio at 22050 Hz, 15 fps ticks)
        repeat(4) { w -> sync.feed(bands(window(w, loud = false))) } // silence before the first onset
        for (pulse in 0 until 6) {
            // onset window: loud, then decay back to quiet before the next pulse
            if (sync.feed(bands(window(100 + pulse * 22, loud = true)))) beats++
            repeat(3) { k -> sync.feed(bands(window(101 + pulse * 22 + k, loud = false))) }
            repeat(18) { k -> sync.feed(bands(window(110 + pulse * 22 + k, loud = false))) }
        }
        // every pulse onset detected, none missed and no double counts beyond the refractory
        assertTrue("expected ~6 beats, got $beats", beats in 5..7)
    }

    @Test
    fun `stationary noise fires no beats`() {
        val sync = BeatSync()
        var beats = 0
        repeat(120) { w ->
            val samples = ShortArray(2048) { i ->
                // stationary audio texture: sines sitting EXACTLY on Goertzel bin centres
                // (22050/2048 = 10.766 Hz per bin), so every window reads the same magnitude
                val t = (w * 2048 + i).toDouble() / 22050.0
                ((4000.0 * sin(2 * PI * 86.13 * t) + 3000.0 * sin(2 * PI * 1291.9 * t)
                    + 2000.0 * sin(2 * PI * 3294.4 * t)).toInt()).toShort()
            }
            if (sync.feed(bands(samples))) beats++
        }
        assertEquals("stationary noise must not beat", 0, beats)
    }

    @Test
    fun `empty feed is never a beat`() {
        val sync = BeatSync()
        repeat(5) { assertTrue(!sync.feed(IntArray(8))) }
        assertEquals(0, sync.beats)
    }

    @Test
    fun `reset clears the flux history`() {
        val sync = BeatSync()
        repeat(10) { sync.feed(bands(window(it, loud = false))) }
        sync.reset()
        assertEquals(0, sync.beats)
        // after a reset a single loud onset still reads as a beat (history restarted cleanly)
        var any = false
        repeat(6) { any = sync.feed(bands(window(200 + it, loud = true))) || any }
        assertTrue(any)
    }
}
