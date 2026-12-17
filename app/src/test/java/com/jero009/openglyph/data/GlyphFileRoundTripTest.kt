package com.jero009.openglyph.data

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.frameOfHex
import com.jero009.openglyph.matrix.hexOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.3.3 finish gate: one 3-frame glyph travels through BOTH file formats and comes back equal. */
class GlyphFileRoundTripTest {
    companion object {
        /** Three distinct frames of a pulsing centre dot (brightness animation, like the editor paints). */
        private fun pulse(v: Int): Frame = Frame(169) { i ->
            val x = i % 13; val y = i / 13
            when {
                x == 6 && y == 6 -> v
                x == 5 && y == 6 -> v / 2
                x == 7 && y == 6 -> v / 2
                else -> 0
            }
        }
        private val FRAMES = listOf(pulse(255), pulse(128), pulse(40))
        private const val NAME = "Puls ♥ anim"
        private const val DUR = 300
    }

    @Test fun threeFrameGlyph_survivesTheSingleGlyphFile() {
        val json = glyphToJson(NAME, "design", FRAMES, DUR)
        val doc = when (val r = parseGlyphJson(json)) {
            is GlyphParseResult.Ok -> r.doc
            else -> throw AssertionError("single-glyph parse failed: $r")
        }
        assertEquals(NAME, doc.name)
        assertEquals("design", doc.type)
        assertEquals(DUR, doc.frameDurMs)
        assertEquals(3, doc.frames.size)
        FRAMES.forEachIndexed { i, f -> assertTrue("frame $i identical", doc.frames[i].contentEquals(f)) }
    }

    @Test fun threeFrameGlyph_survivesTheFullBackupFile() {
        val doc = GlyphDoc(NAME, "design", FRAMES, DUR)
        val pack = BackupPack("Default", "Default", true, mapOf(0 to hexOf(FRAMES[0]), 160 to hexOf(FRAMES[2])))
        val settings = mapOf("aod_design" to "custom:$NAME", "volume_style" to "BAR")
        val json = backupToJson(listOf(doc), listOf(pack), settings)

        val data = when (val r = parseBackupJson(json)) {
            is BackupParseResult.Ok -> r.data
            else -> throw AssertionError("backup parse failed: $r")
        }
        val back = data.glyphs.single()
        assertEquals(NAME, back.name)
        assertEquals(DUR, back.frameDurMs)
        assertEquals(3, back.frames.size)
        FRAMES.forEachIndexed { i, f -> assertTrue("frame $i identical", back.frames[i].contentEquals(f)) }

        val mergedPack = data.packs.single()
        assertTrue(mergedPack.active)
        assertTrue(frameOfHex(mergedPack.steps.getValue(0)).contentEquals(FRAMES[0]))
        assertTrue(frameOfHex(mergedPack.steps.getValue(160)).contentEquals(FRAMES[2]))

        // ...and the glyph inside the backup merges into a fresh store under its own name
        val (store, names) = mergeGlyphsOp("", data.glyphs)
        assertEquals(listOf(NAME), names)
        val stored = com.jero009.openglyph.data.Settings.decodeGlyphStore(store).single()
        assertEquals(NAME, stored.name)
        assertEquals(DUR, stored.frameDurMs)
        FRAMES.forEachIndexed { i, f -> assertTrue("frame $i identical", stored.frames[i].contentEquals(f)) }
    }
}
