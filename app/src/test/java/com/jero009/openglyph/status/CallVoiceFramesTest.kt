package com.jero009.openglyph.status

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallVoiceFramesTest {
    @Test fun ringing_hasFourDistinctFrames_insideTheCircle() {
        val frames = (0..3).map { ringing(it) }
        frames.forEach { f ->
            assertEquals(169, f.size)
            for (p in 0 until 169) if (f[p] > 0) assertTrue(inCircle(13, p % 13, p / 13))
        }
        for (i in frames.indices) for (j in i + 1 until frames.size)
            assertFalse("ringing($i) == ringing($j)", frames[i].contentEquals(frames[j]))
        frames.forEachIndexed { i, f -> dump("calls_ringing_$i", f) }
    }

    @Test fun inCallPulse_hasThreeDistinctFrames() {
        val frames = (0..2).map { pulse(it) }
        for (i in frames.indices) for (j in i + 1 until frames.size)
            assertFalse("pulse($i) == pulse($j)", frames[i].contentEquals(frames[j]))
        frames.forEachIndexed { i, f -> dump("calls_pulse_$i", f) }
    }

    @Test fun voiceMeter_hasFiveBars_andChangesWithTicks() {
        val frames = (0..4).map { meter(it) }
        for (i in frames.indices) for (j in i + 1 until frames.size)
            assertFalse("meter($i) == meter($j)", frames[i].contentEquals(frames[j]))
        frames.forEach { f ->
            assertEquals(169, f.size)
            for (x in 4..8) assertTrue("no bar in column $x", (0 until 13).any { y -> f[y * 13 + x] > 0 })
        }
        (0..2).forEach { dump("voice_meter_$it", frames[it]) }
    }
}
