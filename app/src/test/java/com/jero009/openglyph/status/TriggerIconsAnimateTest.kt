package com.jero009.openglyph.status

import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.matrix.Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.4.4: animated trigger icons - a multi-frame custom glyph cycles at its stored duration. */
class TriggerIconsAnimateTest {
    private fun solid(v: Int): Frame = Frame(169) { v }

    private fun glyph(vararg vs: Int, dur: Int = 100) =
        CustomGlyph("custom:gif", "gif", vs.map { solid(it) }, dur)

    @Test fun animatedGlyph_cyclesAtItsDuration() {
        val g = glyph(10, 20, 30, dur = 100)
        assertTrue(TriggerIcons.frameAt(g, nowMs = 0).contentEquals(solid(10)))
        assertTrue(TriggerIcons.frameAt(g, nowMs = 99).contentEquals(solid(10)))
        assertTrue(TriggerIcons.frameAt(g, nowMs = 100).contentEquals(solid(20)))
        assertTrue(TriggerIcons.frameAt(g, nowMs = 250).contentEquals(solid(30)))
        assertTrue(TriggerIcons.frameAt(g, nowMs = 300).contentEquals(solid(10)))   // wraps
    }

    @Test fun staticGlyph_staysOnItsSingleFrame() {
        val g = glyph(77, dur = 100)
        assertTrue(TriggerIcons.frameAt(g, nowMs = 0).contentEquals(solid(77)))
        assertTrue(TriggerIcons.frameAt(g, nowMs = 9000).contentEquals(solid(77)))
    }

    @Test fun dim_scalesIntensity_preservingLevels() {
        val f = Frame(4); f[0] = 255; f[1] = 128; f[2] = 60; f[3] = 0
        val d = com.jero009.openglyph.status.dim(f)
        assertEquals(120, d[0])                 // full brightness lands exactly on the dim level
        assertEquals(60, d[1])                  // half scales proportionally
        assertTrue(d[2] in 1..59 && d[2] < d[1])
        assertEquals(0, d[3])
    }

    @Test fun zeroDurationNeverDividesByZero() {
        val g = glyph(5, 9, dur = 0)
        assertTrue(TriggerIcons.frameAt(g, nowMs = 150).contentEquals(solid(5)))
    }
}
