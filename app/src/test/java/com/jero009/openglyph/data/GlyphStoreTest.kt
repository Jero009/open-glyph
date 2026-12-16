package com.jero009.openglyph.data

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.frameOf
import com.jero009.openglyph.matrix.frameOfHex
import com.jero009.openglyph.matrix.hexOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2: the custom glyph store ops are pure so the editor save round-trip is JVM tested. */
class GlyphStoreTest {
    companion object {
        private val HEART_BITS = listOf(
            ".............",
            ".............",
            "...11...11...",
            "..1111.1111..",
            "..111111111..",
            "..111111111..",
            "...1111111...",
            "....11111....",
            ".....111.....",
            "......1......",
            ".............",
            ".............",
            ".............",
        ).joinToString("")
        private val DOT_BITS = HEART_BITS.mapIndexed { i, c -> if (i == 6 * 13 + 6) '1' else '0' }.joinToString("")

        // v3: brightness frames for the animated store format (centre dot at varying brightness)
        private fun dot(v: Int): Frame = Frame(169) { if (it == 6 * 13 + 6) v else 0 }
        private val F0 = dot(255); private val F1 = dot(128); private val F2 = dot(40)
    }

    // ---- v2 (unchanged behaviour) ----

    @Test fun upsert_thenDecode_roundTripsNameAndFrame() {
        val store = Settings.upsertGlyph("", "heart", frameOf(HEART_BITS))
        val g = Settings.decodeGlyphStore(store).single()
        assertEquals("heart", g.name)
        assertEquals("custom:heart", g.id)
        assertTrue(g.frame.contentEquals(frameOf(HEART_BITS)))
    }

    @Test fun upsert_replacesSameName_andKeepsOthersInOrder() {
        val s = Settings.upsertGlyph(Settings.upsertGlyph("", "heart", frameOf(HEART_BITS)), "dot", frameOf(DOT_BITS))
        assertEquals(listOf("heart", "dot"), Settings.decodeGlyphStore(s).map { it.name })
        val s2 = Settings.upsertGlyph(s, "heart", frameOf(DOT_BITS))
        val glyphs = Settings.decodeGlyphStore(s2)
        assertEquals(listOf("dot", "heart"), glyphs.map { it.name })
        assertTrue(glyphs.last().frame.contentEquals(frameOf(DOT_BITS)))
    }

    @Test fun upsert_sanitizesNames_andKeepsTheStoreWhenEmpty() {
        val s = Settings.upsertGlyph("", " he|art\nx ", frameOf(HEART_BITS))
        assertEquals("heartx", Settings.decodeGlyphStore(s).single().name)
        val before = "dot|$DOT_BITS"
        assertEquals(before, Settings.upsertGlyph(before, " | \n", frameOf(HEART_BITS)))
    }

    @Test fun decode_skipsMalformedLines_andThresholdsOnBits() {
        val s = "garbage line\nheart|$HEART_BITS\nno pipe\n"
        assertEquals(listOf("heart"), Settings.decodeGlyphStore(s).map { it.name })
        assertTrue(Settings.decodeGlyphStore(s).single().frame[2 * 13 + 3] > 127)
        assertTrue(Settings.decodeGlyphStore(s).single().frame[0] == 0)
    }

    @Test fun delete_encodeDecode_staysLossless() {
        val s = Settings.upsertGlyph(Settings.upsertGlyph("", "heart", frameOf(HEART_BITS)), "dot", frameOf(DOT_BITS))
        val kept = Settings.encodeGlyphStore(Settings.decodeGlyphStore(s).filter { it.name != "heart" })
        assertEquals(listOf("dot"), Settings.decodeGlyphStore(kept).map { it.name })
    }

    // ---- v3: multi-frame animated store ----

    @Test fun upsertMultiFrame_thenDecode_roundTripsFramesAndDuration() {
        val store = Settings.upsertGlyph("", "anim", listOf(F0, F1, F2), 500)
        val g = Settings.decodeGlyphStore(store).single()
        assertEquals("anim", g.name)
        assertEquals("custom:anim", g.id)
        assertEquals(3, g.frames.size)
        assertEquals(500, g.frameDurMs)
        assertTrue(g.frames[0].contentEquals(F0))
        assertTrue(g.frames[1].contentEquals(F1))
        assertTrue(g.frames[2].contentEquals(F2))
    }

    @Test fun frame_isFrame0_soIconsKeepWorkingForAnimatedGlyphs() {
        val g = Settings.decodeGlyphStore(Settings.upsertGlyph("", "anim", listOf(F0, F1), 100)).single()
        assertTrue(g.frame.contentEquals(F0))
    }

    @Test fun legacyLine_readsAsOneFrame_atDefault200ms() {
        val g = Settings.decodeGlyphStore("heart|$HEART_BITS").single()
        assertEquals(1, g.frames.size)
        assertEquals(200, g.frameDurMs)
        assertTrue(g.frames[0].contentEquals(frameOf(HEART_BITS)))
    }

    @Test fun mixedStore_legacyAndAnimatedLines_bothDecode() {
        val store = "heart|$HEART_BITS\nanim|200|$HEX_OF_F1|$HEX_OF_F2"
        val glyphs = Settings.decodeGlyphStore(store)
        assertEquals(listOf("heart", "anim"), glyphs.map { it.name })
        assertEquals(200, glyphs[0].frameDurMs)
        assertEquals(200, glyphs[1].frameDurMs)
        assertEquals(1, glyphs[0].frames.size)
        assertEquals(2, glyphs[1].frames.size)
        assertTrue(glyphs[1].frames[0].contentEquals(F1))
        assertTrue(glyphs[1].frames[1].contentEquals(F2))
    }

    @Test fun brushBrightness_roundTripsExactly_throughTheStore() {
        val painted = Frame(169) { i ->
            when (i) { 6 * 13 + 5 -> 255; 6 * 13 + 6 -> 128; 6 * 13 + 7 -> 60; else -> 0 }
        }
        val g = Settings.decodeGlyphStore(Settings.upsertGlyph("", "grad", listOf(painted), 200)).single()
        assertTrue("brightness survives the store", g.frames[0].contentEquals(painted))
    }

    @Test fun save_alwaysWritesTheNewFormat_evenForOneFrame() {
        val line = Settings.encodeGlyphStore(listOf(CustomGlyph("custom:x", "x", listOf(F0))))
        val parts = line.split("|")
        assertEquals(3, parts.size)
        assertEquals("x", parts[0])
        assertEquals("200", parts[1])
        assertTrue(Settings.decodeGlyphStore(line).single().frames[0].contentEquals(F0))
    }

    @Test fun corruptLines_areSkipped() {
        val store = listOf(
            "bad|notanumber|$HEX_OF_F0",      // unparseable duration
            "|200|$HEX_OF_F0",                // empty name
            "noframes|200|",                  // no frame payload
            "ok|200|$HEX_OF_F0|$HEX_OF_F2",   // the one good animated line
            "heart|$HEART_BITS",              // the one good legacy line
        ).joinToString("\n")
        val glyphs = Settings.decodeGlyphStore(store)
        assertEquals(listOf("ok", "heart"), glyphs.map { it.name })
        assertEquals(200, glyphs[0].frameDurMs)
        assertEquals(2, glyphs[0].frames.size)
    }

    @Test fun duration_isClampedIntoAPlayableRange_onDecode() {
        val g = Settings.decodeGlyphStore("a|1|$HEX_OF_F0").single()
        assertEquals(50, g.frameDurMs)
        val g2 = Settings.decodeGlyphStore("b|999999|$HEX_OF_F0").single()
        assertEquals(10000, g2.frameDurMs)
    }

    @Test fun hexOf_frameOfHex_roundTripsBrightness() {
        val f = Frame(169) { (it * 37) % 256 }
        assertTrue(frameOfHex(hexOf(f)).contentEquals(f))
        assertEquals(338, hexOf(f).length)
        assertEquals('f', hexOf(dot(255))[2 * 84]); assertEquals('f', hexOf(dot(255))[2 * 84 + 1])   // centre dot 255 -> "ff"
    }

    // hex payloads shared by the tests above
    private val HEX_OF_F0 = hexOf(F0)
    private val HEX_OF_F1 = hexOf(F1)
    private val HEX_OF_F2 = hexOf(F2)
}
