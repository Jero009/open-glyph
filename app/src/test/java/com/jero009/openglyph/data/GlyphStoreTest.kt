package com.jero009.openglyph.data

import com.jero009.openglyph.matrix.frameOf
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
    }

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
}
