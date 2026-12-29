package com.jero009.openglyph.matrix

import org.junit.Assert.assertEquals
import org.junit.Test

/** WP-B12 playbackOf: all four preview modes (pure, JVM only). */
class PlaybackTest {
    @Test fun loop_wrapsAround() {
        assertEquals(0, playbackOf(PlaybackMode.LOOP, 5, 0))
        assertEquals(4, playbackOf(PlaybackMode.LOOP, 5, 4))
        assertEquals(0, playbackOf(PlaybackMode.LOOP, 5, 5))
        assertEquals(2, playbackOf(PlaybackMode.LOOP, 5, 7))
    }

    @Test fun once_stopsOnTheLastFrame() {
        assertEquals(0, playbackOf(PlaybackMode.ONCE, 5, 0))
        assertEquals(4, playbackOf(PlaybackMode.ONCE, 5, 4))
        assertEquals(4, playbackOf(PlaybackMode.ONCE, 5, 5))
        assertEquals(4, playbackOf(PlaybackMode.ONCE, 5, 100))
    }

    @Test fun pingPong_walksDownThenBackUp() {
        // period = 2*5-2 = 8
        assertEquals(listOf(0, 1, 2, 3, 4, 3, 2, 1, 0, 1),
            (0..9).map { playbackOf(PlaybackMode.PING_PONG, 5, it) })
    }

    @Test fun reverse_playsBackwardsAndWraps() {
        assertEquals(4, playbackOf(PlaybackMode.REVERSE, 5, 0))
        assertEquals(0, playbackOf(PlaybackMode.REVERSE, 5, 4))
        assertEquals(4, playbackOf(PlaybackMode.REVERSE, 5, 5))
    }

    @Test fun singleFrame_isAlwaysZero() {
        for (mode in PlaybackMode.entries) {
            for (t in listOf(0, 1, 5, 99)) assertEquals(0, playbackOf(mode, 1, t))
        }
    }

    @Test fun everyTick_mapsInsideTheFrameRange() {
        for (mode in PlaybackMode.entries) for (t in 0 until 64) {
            val i = playbackOf(mode, 6, t)
            assert(i in 0 until 6)
        }
    }
}
