package com.jero009.openglyph.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bug hunt (v2.3.5): adversarial import documents against the hand-rolled MiniJson parser.
 *  The import pickers accept files from anywhere (file managers, chat apps): a corrupt or
 *  hostile document must yield a Malformed result, never a crash. */
class BughuntJsonAdversarialTest {
    private fun nested(depth: Int) = "[\"a\"],".let { "[".repeat(depth) + "1" + "]".repeat(depth) }

    // ---- RED: deep nesting blew the stack (StackOverflowError) instead of parsing to null ----

    @Test fun deeplyNestedGlyphDoc_isMalformed_notACrash() {
        val json = "{\"version\":1,\"type\":\"design\",\"name\":\"x\",\"frames\":[{\"durMs\":200," +
            "\"hex\":\"${"00".repeat(169)}\"}],\"junk\":" + nested(5000)
        assertEquals(GlyphParseResult.Malformed, parseGlyphJson(json))
    }

    @Test fun deeplyNestedBackupDoc_isMalformed_notACrash() {
        assertEquals(BackupParseResult.Malformed, parseBackupJson("{\"version\":1," + nested(100000) + "}"))
    }

    @Test fun deeplyNestedValue_aloneIsMalformed_notACrash() {
        assertNull(MiniJson.parse(nested(50000)))
    }

    // ---- sanity: legal nesting depth keeps parsing after the cap ----

    @Test fun legalNestingDepth_stillParses() {
        val json = "{\"version\":1,\"type\":\"icon\",\"name\":\"x\"," +
            "\"frames\":[{\"durMs\":200,\"hex\":\"${"00".repeat(169)}\"}]}"
        assertTrue(parseGlyphJson(json) is GlyphParseResult.Ok)
        val boxed = buildString { repeat(60) { append('[') }; append('1'); repeat(60) { append(']') } }
        assertTrue(MiniJson.parse(boxed) != null)
    }

    // ---- RED: huge import files must be rejected by the reader, not read into memory ----

    @Test fun oversizedImportText_isRejectedByTheCappedReader() {
        val big = "a".repeat(MAX_IMPORT_CHARS + 1)
        assertNull(readTextCapped(big.reader(), MAX_IMPORT_CHARS))
    }

    @Test fun cappedReader_returnsShortDocumentsIntact() {
        assertEquals("hello", readTextCapped("hello".reader(), MAX_IMPORT_CHARS))
        assertEquals("xy", readTextCapped("xy".reader(), MAX_IMPORT_CHARS))
        assertEquals("ab", readTextCapped("ab".reader(), 2))
        assertNull(readTextCapped("abc".reader(), 2))
        assertNull(readTextCapped("".reader(), 0))
    }

    // ---- truncated documents stay Malformed (regression guard while touching the parser) ----

    @Test fun truncatedDocuments_stayMalformed() {
        assertEquals(GlyphParseResult.Malformed, parseGlyphJson("{\"version\":1,\"type\":\"des"))
        assertEquals(GlyphParseResult.Malformed, parseGlyphJson("{\"version\":1,\"glyphs\":"))
        assertNull(MiniJson.parse("[1,2"))
        assertNull(MiniJson.parse("{\"a\":}"))
        assertNull(MiniJson.parse("{\"a\"}"))
        assertNull(MiniJson.parse("["))
        assertNull(MiniJson.parse("]"))
    }
}
