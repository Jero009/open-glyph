package com.jero009.openglyph.data

import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.designs.animationDelayMs
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.hexOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** store v4: per-frame durations ("name|d1,d2,...|hex|hex") beside the v3 uniform format
 *  ("name|durMs|hex|hex"), which stays the common case and the old-reader contract. */
class GlyphStoreV4Test {
    companion object {
        private fun dot(v: Int): Frame = Frame(169) { if (it == 6 * 13 + 6) v else 0 }
        private val F0 = dot(255); private val F1 = dot(128); private val F2 = dot(40)
        private val H0 = hexOf(F0); private val H1 = hexOf(F1); private val H2 = hexOf(F2)
    }

    // ---- decode ----

    @Test fun v3_line_decodesUniform_withoutPerFrameList() {
        val g = Settings.decodeGlyphLine("anim|300|$H0|$H1")!!
        assertEquals(300, g.frameDurMs)
        assertNull(g.frameDurMsList)
        assertEquals(2, g.frames.size)
        assertEquals(300, g.frameDurAt(0))
    }

    @Test fun v4_line_decodesPerFrameDurations() {
        val g = Settings.decodeGlyphLine("anim|100,250,2000|$H0|$H1|$H2")!!
        assertEquals(listOf(100, 250, 2000), g.frameDurMsList)
        assertEquals(3, g.frames.size)
        assertEquals(783, g.frameDurMs)   // uniform mean so v3-only consumers see a sane duration
        assertEquals(100, g.frameDurAt(0))
        assertEquals(250, g.frameDurAt(1))
        assertEquals(2000, g.frameDurAt(2))
    }

    @Test fun v4_frameCountMismatch_fallsBackToUniform() {
        val g = Settings.decodeGlyphLine("anim|100,200|$H0|$H1|$H2")!!   // 2 durations, 3 frames
        assertNull(g.frameDurMsList)
        assertEquals(150, g.frameDurMs)   // mean of the parseable entries
    }

    @Test fun v4_malformedEntries_fallBackToUniform() {
        val g = Settings.decodeGlyphLine("anim|100,abc|$H0|$H1")!!
        assertNull(g.frameDurMsList)
        assertEquals(100, g.frameDurMs)
        val g2 = Settings.decodeGlyphLine("anim|abc,def|$H0|$H1")!!
        assertNull(g2.frameDurMsList)
        assertEquals(200, g2.frameDurMs)   // nothing parseable -> the editor default
    }

    @Test fun v4_durations_clampTo20And2000_onDecode() {
        val g = Settings.decodeGlyphLine("anim|1,5000|$H0|$H1")!!
        assertEquals(listOf(20, 2000), g.frameDurMsList)
    }

    @Test fun corruptLines_stillSkipped() {
        assertNull(Settings.decodeGlyphLine("bad|notanumber|$H0"))
        assertNull(Settings.decodeGlyphLine("|200|$H0"))
        assertNull(Settings.decodeGlyphLine("noframes|200|"))
    }

    // ---- encode / round-trip ----

    @Test fun uniformGlyphs_encodeAsV3_commonCaseStaysCompatible() {
        val line = Settings.encodeGlyphStore(listOf(CustomGlyph("custom:x", "x", listOf(F0, F1), 300)))
        assertEquals(listOf("x", "300", H0, H1), line.split("|"))
    }

    @Test fun perFrameGlyphs_encodeAsV4_andRoundTrip() {
        val g = Settings.decodeGlyphLine("anim|100,250,2000|$H0|$H1|$H2")!!
        val line = Settings.encodeGlyphStore(listOf(g))
        assertEquals(listOf("anim", "100,250,2000", H0, H1, H2), line.split("|"))
        val back = Settings.decodeGlyphLine(line)!!
        assertEquals(listOf(100, 250, 2000), back.frameDurMsList)
        assertTrue(back.frames[1].contentEquals(F1))
    }

    @Test fun encode_clampsPerFrameDurations() {
        val g = CustomGlyph("custom:x", "x", listOf(F0, F1), 200, listOf(1, 99999))
        assertEquals("20,2000", Settings.encodeGlyphStore(listOf(g)).split("|")[1])
    }

    @Test fun mixedStore_v2v3v4_roundTrips() {
        val store = "heart|111\nanim|200|$H0|$H1\ngif|100,250,2000|$H0|$H1|$H2"
        val glyphs = Settings.decodeGlyphStore(store)
        assertEquals(3, glyphs.size)
        assertNull(glyphs[0].frameDurMsList)
        assertEquals(200, glyphs[1].frameDurMs)
        assertEquals(listOf(100, 250, 2000), glyphs[2].frameDurMsList)
        val back = Settings.decodeGlyphStore(Settings.encodeGlyphStore(glyphs))
        assertEquals(glyphs.map { it.name }, back.map { it.name })
        assertEquals(glyphs.map { it.frameDurMs }, back.map { it.frameDurMs })
        assertEquals(glyphs.map { it.frames.size }, back.map { it.frames.size })
        assertEquals(glyphs[2].frameDurMsList, back[2].frameDurMsList)
        assertTrue(back[2].frames[2].contentEquals(F2))
    }

    @Test fun upsertGlyph_writesV4_onlyWithPerFrameList() {
        val v3 = Settings.upsertGlyph("", "a", listOf(F0, F1), 500)
        assertEquals("a|500|$H0|$H1", v3)
        val v4 = Settings.upsertGlyph("", "a", listOf(F0, F1), 500, listOf(100, 250))
        assertEquals("a|100,250|$H0|$H1", v4)
        assertEquals(listOf(100, 250), Settings.decodeGlyphLine(v4)!!.frameDurMsList)
    }

    // ---- playback helpers ----

    @Test fun frameDurAt_clampsAtLeast1_andFallsBackToUniform() {
        val per = CustomGlyph("custom:x", "x", listOf(F0, F1), 300, listOf(0, 5))
        assertEquals(1, per.frameDurAt(0))
        assertEquals(5, per.frameDurAt(1))
        assertEquals(300, per.frameDurAt(2))   // out of range -> uniform
        assertEquals(300, per.frameDurAt(-1))
        val uni = CustomGlyph("custom:y", "y", listOf(F0, F1), 300)
        assertEquals(300, uni.frameDurAt(1))
    }

    @Test fun frameIndexAt_stepsByAccumulatedDurations() {
        val g = CustomGlyph("custom:x", "x", listOf(F0, F1, F2), 200, listOf(100, 200, 300))
        assertEquals(0, g.frameIndexAt(0))
        assertEquals(0, g.frameIndexAt(99))
        assertEquals(1, g.frameIndexAt(100))
        assertEquals(2, g.frameIndexAt(350))
        assertEquals(0, g.frameIndexAt(600))   // cycle length 600 wraps
        assertEquals(1, g.frameIndexAt(700))
    }

    @Test fun frameIndexAt_uniformGlyphs_strideAtFrameDurMs() {
        val g = CustomGlyph("custom:x", "x", listOf(F0, F1, F2), 200)
        assertEquals(0, g.frameIndexAt(0))
        assertEquals(2, g.frameIndexAt(450))
        assertEquals(0, CustomGlyph("custom:y", "y", listOf(F0)).frameIndexAt(12345))
    }

    @Test fun animationDelayMs_perFrameDesign_showsEachFrameItsOwnDuration() {
        val g = CustomGlyph("custom:gif", "gif", listOf(F0, F1, F2), 200, listOf(100, 250, 2000))
        val d = Designs.customDesignOf(g)
        assertEquals(100L, animationDelayMs(d, 0))
        assertEquals(250L, animationDelayMs(d, 1))
        assertEquals(2000L, animationDelayMs(d, 2))
        assertEquals(100L, animationDelayMs(d, 3))
    }
}
