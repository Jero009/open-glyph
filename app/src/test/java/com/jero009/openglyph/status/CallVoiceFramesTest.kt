package com.jero009.openglyph.status

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallVoiceFramesTest {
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
