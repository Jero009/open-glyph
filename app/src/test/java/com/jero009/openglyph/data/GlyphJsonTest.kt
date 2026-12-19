package com.jero009.openglyph.data

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.hexOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.3.3: the single-glyph .glyph JSON codec (pure). */
class GlyphJsonTest {
    companion object {
        private fun dot(v: Int): Frame = Frame(169) { if (it == 6 * 13 + 6) v else 0 }
        private val F0 = dot(255); private val F1 = dot(128); private val F2 = dot(40)
    }

    @Test fun roundTrips_multiFrame_unicodeName_withQuotes() {
        val name = "Herz ♥ \"12\"\n"
        val json = glyphToJson(name, "design", listOf(F0, F1, F2), 500)
        val r = parseGlyphJson(json)
        assertTrue(r is GlyphParseResult.Ok)
        val doc = (r as GlyphParseResult.Ok).doc
        assertEquals("Herz ♥ \"12\"", doc.name)   // store-style sanitize strips the line break
        assertEquals("design", doc.type)
        assertEquals(3, doc.frames.size)
        assertEquals(500, doc.frameDurMs)
        assertTrue(doc.frames[0].contentEquals(F0))
        assertTrue(doc.frames[1].contentEquals(F1))
        assertTrue(doc.frames[2].contentEquals(F2))
    }

    @Test fun roundTrips_iconType_singleFrame() {
        val json = glyphToJson("dot", "icon", listOf(F0), 200)
        val r = parseGlyphJson(json)
        assertTrue(r is GlyphParseResult.Ok)
        assertEquals("icon", (r as GlyphParseResult.Ok).doc.type)
        assertEquals(1, r.doc.frames.size)
    }

    @Test fun writer_emitsThePlannedShape() {
        val json = glyphToJson("a", "design", listOf(F0), 200)
        assertTrue(json.startsWith("{\"version\":1,\"type\":\"design\",\"name\":\"a\",\"frames\":["))
        assertTrue(json.contains("\"durMs\":200"))
        assertTrue(json.contains("\"hex\":\"${hexOf(F0)}\""))
        assertTrue(json.endsWith("]}"))
    }

    @Test fun parser_acceptsHandWrittenJson_anyKeyOrder_whitespace_escapes() {
        val hex = hexOf(F1)
        val json = "{ \"name\" : \"x\" , \"frames\" : [ { \"hex\" : \"$hex\" , \"durMs\" : 100 } ]," +
            " \"type\" : \"icon\", \"version\" : 1 }"
        val r = parseGlyphJson(json)
        assertTrue(r is GlyphParseResult.Ok)
        assertEquals("x", (r as GlyphParseResult.Ok).doc.name)
        assertEquals("icon", r.doc.type)
        assertEquals(100, r.doc.frameDurMs)
        assertTrue(r.doc.frames[0].contentEquals(F1))
    }

    @Test fun parser_acceptsUnicodeEscapes() {
        val json = "{\"version\":1,\"type\":\"design\",\"name\":\"caf\\u00e9\"," +
            "\"frames\":[{\"durMs\":200,\"hex\":\"${hexOf(F0)}\"}]}"
        assertEquals("café", (parseGlyphJson(json) as GlyphParseResult.Ok).doc.name)
        val doc = (parseGlyphJson(glyphToJson("café", "design", listOf(F0), 200)) as GlyphParseResult.Ok).doc
        assertEquals("café", doc.name)   // raw unicode stays raw on the wire
    }

    @Test fun parser_normalizesHexCase() {
        val upper = glyphToJson("a", "design", listOf(F0), 200).replace(hexOf(F0), hexOf(F0).uppercase())
        val doc = (parseGlyphJson(upper) as GlyphParseResult.Ok).doc
        assertTrue(doc.frames[0].contentEquals(F0))
    }

    @Test fun parser_versionTooNew() {
        val json = glyphToJson("a", "design", listOf(F0), 200).replace("\"version\":1", "\"version\":2")
        assertEquals(GlyphParseResult.TooNew, parseGlyphJson(json))
        val json99 = json.replace("\"version\":2", "\"version\":99")
        assertEquals(GlyphParseResult.TooNew, parseGlyphJson(json99))
    }

    @Test fun parser_malformedInputs() {
        assertEquals(GlyphParseResult.Malformed, parseGlyphJson("not json at all"))
        assertEquals(GlyphParseResult.Malformed, parseGlyphJson(""))
        assertEquals(GlyphParseResult.Malformed, parseGlyphJson("{}"))
        assertEquals(GlyphParseResult.Malformed, parseGlyphJson("{\"version\":1}"))
        assertEquals(GlyphParseResult.Malformed, parseGlyphJson("{\"version\":0}"))
        assertEquals(GlyphParseResult.Malformed, parseGlyphJson("{\"version\":\"1\"}"))
        // missing name
        assertEquals(GlyphParseResult.Malformed,
            parseGlyphJson("{\"version\":1,\"type\":\"design\",\"frames\":[]}"))
        // unknown type
        assertEquals(GlyphParseResult.Malformed,
            parseGlyphJson("{\"version\":1,\"type\":\"thing\",\"name\":\"a\",\"frames\":[{\"durMs\":200,\"hex\":\"${hexOf(F0)}\"}]}"))
        // empty frames
        assertEquals(GlyphParseResult.Malformed,
            parseGlyphJson("{\"version\":1,\"type\":\"design\",\"name\":\"a\",\"frames\":[]}"))
        // bad frame hex
        assertEquals(GlyphParseResult.Malformed,
            parseGlyphJson("{\"version\":1,\"type\":\"design\",\"name\":\"a\",\"frames\":[{\"durMs\":200,\"hex\":\"zz\"}]}"))
        assertEquals(GlyphParseResult.Malformed,
            parseGlyphJson("{\"version\":1,\"type\":\"design\",\"name\":\"a\",\"frames\":[{\"durMs\":200,\"hex\":\"ab\"}]}"))
        // frame without duration / hex
        assertEquals(GlyphParseResult.Malformed,
            parseGlyphJson("{\"version\":1,\"type\":\"design\",\"name\":\"a\",\"frames\":[{\"hex\":\"${hexOf(F0)}\"}]}"))
        assertEquals(GlyphParseResult.Malformed,
            parseGlyphJson("{\"version\":1,\"type\":\"design\",\"name\":\"a\",\"frames\":[{\"durMs\":200}]}"))
        // non-integer duration
        assertEquals(GlyphParseResult.Malformed,
            parseGlyphJson("{\"version\":1,\"type\":\"design\",\"name\":\"a\",\"frames\":[{\"durMs\":\"200\",\"hex\":\"${hexOf(F0)}\"}]}"))
        // frames not an array
        assertEquals(GlyphParseResult.Malformed,
            parseGlyphJson("{\"version\":1,\"type\":\"design\",\"name\":\"a\",\"frames\":{}}"))
        // trailing garbage
        assertEquals(GlyphParseResult.Malformed,
            parseGlyphJson(glyphToJson("a", "design", listOf(F0), 200) + "x"))
    }

    @Test fun parser_clampsFrameDuration() {
        val slow = (parseGlyphJson(glyphToJson("a", "design", listOf(F0), 1)) as GlyphParseResult.Ok).doc
        assertEquals(50, slow.frameDurMs)
        val fast = (parseGlyphJson(glyphToJson("a", "design", listOf(F0), 999999)) as GlyphParseResult.Ok).doc
        assertEquals(10000, fast.frameDurMs)
    }

    @Test fun parser_distinctDurations_areAStoreV4Glyph_uniformDurationsFold() {
        // 2.5.0 bug fix: distinct per-frame durMs values are a store-v4 glyph (imported GIF
        // timing survives the round trip); the old reader folded them to the FIRST frame's
        // duration, which silently flattened every restored GIF glyph to uniform playback.
        val hex0 = hexOf(F0); val hex1 = hexOf(F1)
        val json = "{\"version\":1,\"type\":\"design\",\"name\":\"a\",\"frames\":" +
            "[{\"durMs\":100,\"hex\":\"$hex0\"},{\"durMs\":900,\"hex\":\"$hex1\"}]}"
        val doc = (parseGlyphJson(json) as GlyphParseResult.Ok).doc
        assertEquals(listOf(100, 900), doc.frameDurMsList)
        assertEquals(500, doc.frameDurMs)   // uniform mean, matching the store-v4 decode
        assertEquals(2, doc.frames.size)
        // all-equal durations stay the uniform v3 case - no list
        val uniform = "{\"version\":1,\"type\":\"design\",\"name\":\"a\",\"frames\":" +
            "[{\"durMs\":300,\"hex\":\"$hex0\"},{\"durMs\":300,\"hex\":\"$hex1\"}]}"
        val udoc = (parseGlyphJson(uniform) as GlyphParseResult.Ok).doc
        assertEquals(null, udoc.frameDurMsList)
        assertEquals(300, udoc.frameDurMs)
    }

    @Test fun parser_rejectsBlankNames_toGlyphFallback() {
        val json = "{\"version\":1,\"type\":\"design\",\"name\":\" | x\",\"frames\":[{\"durMs\":200,\"hex\":\"${hexOf(F0)}\"}]}"
        assertEquals("x", (parseGlyphJson(json) as GlyphParseResult.Ok).doc.name)
        val empty = json.replace("\" | x\"", "\"\"")
        assertEquals("glyph", (parseGlyphJson(empty) as GlyphParseResult.Ok).doc.name)
    }

    @Test fun roundTrip_isNotConfusedByDifferentGlyphs() {
        val a = (parseGlyphJson(glyphToJson("a", "icon", listOf(F0), 100)) as GlyphParseResult.Ok).doc
        val b = (parseGlyphJson(glyphToJson("a", "icon", listOf(F1), 100)) as GlyphParseResult.Ok).doc
        assertNotEquals(a.frames[0].toList(), b.frames[0].toList())
        assertNotEquals(hexOf(a.frames[0]), hexOf(b.frames[0]))
        assertTrue(a.frames[0].contentEquals(F0))
        assertTrue(b.frames[0].contentEquals(F1))
    }
}
