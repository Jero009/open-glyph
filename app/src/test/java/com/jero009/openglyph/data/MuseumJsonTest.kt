package com.jero009.openglyph.data

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-A6: Glyph Museum JSON codec — round trip (frames AND frameDurMsList), 137/489 arrays,
 *  the 25->13 box decimate, malformed/hostile rejection, clamps. JVM-pure. */
class MuseumJsonTest {
    companion object {
        /** Row-major walk of the visible dots of a round nxn matrix. */
        private fun visibleCoords(n: Int): List<Pair<Int, Int>> =
            (0 until n).flatMap { y -> (0 until n).map { x -> x to y } }.filter { (x, y) -> inCircle(n, x, y) }

        private fun pulse(v: Int): Frame = Frame(169) { i ->
            val x = i % 13; val y = i / 13
            when {
                x == 6 && y == 6 -> v
                x == 5 && y == 6 -> v / 2
                x == 7 && y == 6 -> v / 2
                else -> 0
            }
        }

        private fun museumJsonOf(vararg frames: Pair<Int, List<Int>>): String =
            "{\"v\":4,\"frames\":" + frames.joinToString(",", prefix = "[", postfix = "]") { (d, p) ->
                "{\"d\":$d,\"p\":[${p.joinToString(",")}]}"
            } + "}"
    }

    @Test fun roundTrip_preservesFramesAndPerFrameDurations() {
        val durs = listOf(200, 40, 1234)
        val glyph = CustomGlyph("custom:RT", "Round Trip", listOf(pulse(255), pulse(128), pulse(40)), 200, durs)
        val json = glyphToMuseumJson(glyph)
        val doc = when (val r = museumJson(json)) {
            is GlyphParseResult.Ok -> r.doc
            else -> throw AssertionError("museum round-trip parse failed: $r")
        }
        assertEquals(3, doc.frames.size)
        glyph.frames.forEachIndexed { i, f -> assertTrue("frame $i identical", doc.frames[i].contentEquals(f)) }
        assertEquals(durs, doc.frameDurMsList)
    }

    @Test fun v1Fixture_489Arrays_parseAndDecimateTo137() {
        // 25x25 source: only the four 25-dots covered by the 13-grid centre cell are lit.
        val lit = visibleCoords(25).map { (x, y) -> x in 11..12 && y in 11..12 }
        val p = lit.map { on -> if (on) 255 else 0 }
        assertEquals(489, p.size)
        val json = "{\"v\":1,\"frames\":[{\"d\":100,\"p\":[${p.joinToString(",")}]}]}"
        val doc = when (val r = museumJson(json)) {
            is GlyphParseResult.Ok -> r.doc
            else -> throw AssertionError("v1 489 parse failed: $r")
        }
        assertEquals(1, doc.frames.size)
        assertEquals(169, doc.frames[0].size)
        assertEquals(255, doc.frames[0][6 * 13 + 6])
        assertEquals("far corner of the box stays dark", 0, doc.frames[0][2 * 13 + 2])
    }

    @Test fun v4Fixture_137Arrays_parseOneToOne() {
        val p = (0 until 137).map { it }
        val doc = when (val r = museumJson(museumJsonOf(200 to p))) {
            is GlyphParseResult.Ok -> r.doc
            else -> throw AssertionError("v4 137 parse failed: $r")
        }
        val f = doc.frames[0]
        assertEquals(169, f.size)
        visibleCoords(13).forEachIndexed { k, (x, y) -> assertEquals("visible dot $k at ($x,$y)", k, f[y * 13 + x]) }
        // every hidden dot stays 0
        (0 until 169).filter { !inCircle(13, it % 13, it / 13) }.forEach { assertEquals(0, f[it]) }
    }

    @Test fun malformedArrayLengths_areRejected() {
        for (len in listOf(0, 136, 138, 488, 490)) {
            val p = List(len) { 100 }
            val r = museumJson(museumJsonOf(100 to p))
            assertEquals("length $len", GlyphParseResult.Malformed, r)
        }
    }

    @Test fun hostileInput_isMalformed_neverThrows() {
        val cases = listOf("garbage", "not json at all", "[]", "{\"v\":4}", "{\"v\":4,\"frames\":[{}]}",
            "{\"v\":4,\"frames\":[{\"d\":100,\"p\":[\"a\",1]}]}",
            "[".repeat(100) + "1" + "]".repeat(100))
        for (c in cases) assertEquals("case: ${c.take(30)}", GlyphParseResult.Malformed, museumJson(c))
        assertEquals(GlyphParseResult.Malformed, museumJson(" ".repeat(MAX_IMPORT_CHARS + 1)))
    }

    @Test fun valuesAndDurations_clamp() {
        val p = listOf(300, -5) + List(135) { 0 }
        val doc = when (val r = museumJson(museumJsonOf(5 to p, 9999 to List(137) { 0 }))) {
            is GlyphParseResult.Ok -> r.doc
            else -> throw AssertionError("clamp parse failed: $r")
        }
        assertEquals(255, doc.frames[0][visibleCoords(13)[0].let { (x, y) -> y * 13 + x }])
        assertEquals(0, doc.frames[0][visibleCoords(13)[1].let { (x, y) -> y * 13 + x }])
        assertEquals(20, doc.frameDurMsList?.first())
        assertEquals(2000, doc.frameDurMsList?.last())
    }

    @Test fun all255_489_decimatesToAll255_visibleDots() {
        val doc = when (val r = museumJson(museumJsonOf(100 to List(489) { 255 }))) {
            is GlyphParseResult.Ok -> r.doc
            else -> throw AssertionError("all-255 parse failed: $r")
        }
        val f = doc.frames[0]
        visibleCoords(13).forEach { (x, y) -> assertEquals("dot ($x,$y)", 255, f[y * 13 + x]) }
    }
}
