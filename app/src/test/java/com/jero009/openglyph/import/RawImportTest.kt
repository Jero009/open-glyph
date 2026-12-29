package com.jero009.openglyph.import

import com.jero009.openglyph.import.RawImport.RawFormat
import com.jero009.openglyph.import.RawImport.Result.Failed
import com.jero009.openglyph.import.RawImport.Result.Ok
import com.jero009.openglyph.import.RawImport.Result.TooNew
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-B12 raw import over the A6 codecs (pure, JVM only). */
class RawImportTest {
    private val museum137 = com.jero009.openglyph.data.packVisible(
        run {
            val f = com.jero009.openglyph.matrix.cleared()
            f[6 * 13 + 6] = 255
            f
        }, 13)

    @Test fun museumJson_reusesTheA6Codec() {
        val json = """{"v":1,"frames":[{"d":200,"p":[${museum137.joinToString(",")}]}]}"""
        val r = RawImport.parse(json, RawFormat.MUSEUM_JSON)
        assertTrue(r is Ok)
        assertEquals(1, (r as Ok).frames.size)
        assertEquals(255, r.frames[0][6 * 13 + 6])
    }

    @Test fun museumJson_tooNewStaysTooNew() {
        val r = RawImport.parse("""{"v":9,"frames":[]}""", RawFormat.MUSEUM_JSON)
        assertTrue(r is TooNew)
    }

    @Test fun pixelArray_137TonesUnpackOntoTheVisibleDots() {
        val tones = museum137.map { it / 17 }   // 0..15 tone scale
        val r = RawImport.parse(tones.joinToString(","), RawFormat.PIXEL_ARRAY)
        assertTrue(r is Ok)
        val f = (r as Ok).frames[0]
        assertEquals(255, f[6 * 13 + 6])
        assertEquals(0, f[0])   // corner stays dark
    }

    @Test fun pixelArray_fullSquare169_isRejectedNotClipped() {
        val r = RawImport.parse(List(169) { 15 }.joinToString(","), RawFormat.PIXEL_ARRAY)
        assertTrue(r is Failed)
    }

    @Test fun pixelArray_outOfRangeTonesClampWithWarnings() {
        val tones = museum137.map { 20 }
        val r = RawImport.parse(tones.joinToString(","), RawFormat.PIXEL_ARRAY) as Ok
        assertTrue(r.warnings.isNotEmpty())
        assertEquals(255, r.frames[0][6 * 13 + 6])   // clamped to 15 -> 255
    }

    @Test fun frameList_isAnArrayOfVisibleDotArrays() {
        val json = """[[${museum137.joinToString(",")}],[${museum137.joinToString(",")}]]"""
        val r = RawImport.parse(json, RawFormat.FRAME_LIST)
        assertTrue(r is Ok)
        assertEquals(2, (r as Ok).frames.size)
    }

    @Test fun garbageIsFailed() {
        for (fmt in RawFormat.entries) assertTrue(RawImport.parse("not json at all", fmt) is Failed)
    }
}
