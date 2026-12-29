package com.jero009.openglyph.import

import com.jero009.openglyph.data.GlyphParseResult
import com.jero009.openglyph.data.MiniJson
import com.jero009.openglyph.data.Json
import com.jero009.openglyph.data.decimate25to13
import com.jero009.openglyph.data.museumJson
import com.jero009.openglyph.data.unpackVisible
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.WHITE

/**
 * WP-B12 RAW IMPORT: paste arbitrary data and decode it locally with the A6 codecs
 * (GlyphFiles.kt). Pure - JVM tested by RawImportTest, no Android types, no network.
 *
 * Three formats (the mockup's radio rows):
 *  - MUSEUM_JSON: a Glyph Museum design document -> [museumJson] (v1..v4, 137/489 dot arrays,
 *    too-new versions surface as TooNew).
 *  - PIXEL_ARRAY: bare comma/whitespace-separated 0..15 tone values for the VISIBLE dots
 *    (137 on 13x13); tones scale x17 to 0..255, out-of-range values clamp with a warning.
 *  - FRAME_LIST: a JSON array of visible-dot arrays (137 or 489 values each) -> frames.
 */
object RawImport {

    enum class RawFormat { MUSEUM_JSON, PIXEL_ARRAY, FRAME_LIST }

    sealed interface Result {
        /** Decoded frames plus non-fatal warnings (e.g. clamped tones). */
        data class Ok(val frames: List<Frame>, val warnings: List<String>) : Result
        data object TooNew : Result
        data object Failed : Result
    }

    private const val MAX_CHARS = com.jero009.openglyph.data.MAX_IMPORT_CHARS
    private val TONE_SPLIT = Regex("[\\s,;\\[\\]]+")

    fun parse(raw: String, format: RawFormat): Result {
        if (raw.isBlank() || raw.length > MAX_CHARS) return Result.Failed
        return when (format) {
            RawFormat.MUSEUM_JSON -> when (val r = museumJson(raw)) {
                is GlyphParseResult.Ok -> Result.Ok(r.doc.frames, emptyList())
                GlyphParseResult.TooNew -> Result.TooNew
                GlyphParseResult.Malformed -> Result.Failed
            }
            RawFormat.PIXEL_ARRAY -> parsePixelArray(raw)
            RawFormat.FRAME_LIST -> parseFrameList(raw)
        }
    }

    /** Bare tone values (0..15) for the visible dots; tones out of 0..15 clamp with a warning. */
    private fun parsePixelArray(raw: String): Result {
        val tokens = raw.trim().split(TONE_SPLIT).filter { it.isNotEmpty() }
        val tones = ArrayList<Int>(tokens.size)
        var clamped = 0
        for (t in tokens) {
            val v = t.toIntOrNull() ?: return Result.Failed
            if (v < 0 || v > 15) clamped++
            tones.add(v.coerceIn(0, 15) * 17)
        }
        val frame = unpackVisible(tones, 13) ?: return Result.Failed
        val warnings = if (clamped > 0)
            listOf("$clamped out-of-range tones clamped to 15") else emptyList()
        return Result.Ok(listOf(frame), warnings)
    }

    /** JSON array of arrays; each inner array is a visible-dot brightness list (137 or 489). */
    private fun parseFrameList(raw: String): Result {
        val root = MiniJson.parse(raw) as? Json.Arr ?: return Result.Failed
        if (root.items.isEmpty()) return Result.Failed
        val frames = ArrayList<Frame>(root.items.size)
        for (item in root.items) {
            val arr = (item as? Json.Arr)?.items ?: return Result.Failed
            val p = arr.map { (it as? Json.Num)?.int ?: return Result.Failed }
            val frame = if (p.size == 137) unpackVisible(p.map { it.coerceIn(0, WHITE) }, 13)
                else if (p.size == 489) decimate25to13(p)
                else return Result.Failed
            frames.add(frame ?: return Result.Failed)
        }
        return Result.Ok(frames, emptyList())
    }
}
