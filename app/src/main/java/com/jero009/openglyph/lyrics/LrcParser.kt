package com.jero009.openglyph.lyrics

// wp:b8-lyrics
// WP-B8 pure .lrc parser (JVM tested, no Android types - never throws). Shapes:
//   - line timestamps [mm:ss.xx] (several per line are expanded into repeated lines),
//   - word tags <mm:ss.xx> inside a line (word-timed lyrics),
//   - metadata tags [ti:title] / [ar:artist],
//   - [offset:+/-ms] shifting every timestamp (positive = later).
// Malformed lines are SKIPPED, never thrown: a hostile file degrades to whatever parses.
// The broadcast feed path reuses this parser on the pushed payload (see synthLrc for the
// plain-lines Museum shape); it bypasses the .lrc FILE loading, not the parsing.

/** One word of a word-timed line; [startMs] is absolute (offset already applied). */
data class LrcWord(val text: String, val startMs: Long)

/** One timed lyric line; [words] non-empty only for word-timed lines. */
data class LrcLine(val startMs: Long, val text: String, val words: List<LrcWord>) {
    val wordTimed: Boolean get() = words.isNotEmpty()
}

/** Parsed track: metadata + the timed lines, sorted by start time. */
data class LrcTrack(
    val title: String? = null,
    val artist: String? = null,
    val offsetMs: Long = 0,
    val lines: List<LrcLine> = emptyList(),
) {
    val wordTimed: Boolean get() = lines.any { it.wordTimed }
}

object LrcParser {

    /** Line timestamp `[mm:ss]`, `[mm:ss.xx]` .. `[mm:ss.xxx]` (1-2 digit fractions too). */
    val LINE_TS = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\]""")

    /** Word tag `<mm:ss.xx>` inside a line (same numeric shapes as the line timestamps). */
    val WORD_TS = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?>""")

    /** A metadata tag is a line that is ONLY one `[tag:value]` bracket (letters in the tag). */
    private val META = Regex("""^\[([A-Za-z]+):(.*)]\s*$""")

    /** `[mm:ss(.frac)]` -> ms; 1 fraction digit = tenths, 2 = hundredths, 3 = ms. */
    internal fun toMs(mm: String, ss: String, frac: String): Long {
        val base = mm.toLongOrNull()?.times(60_000) ?: return -1
        val s = ss.toLongOrNull() ?: return -1
        if (s >= 60) return -1
        val f = when (frac.length) {
            0 -> 0L
            1 -> frac.toLongOrNull()?.times(100)
            2 -> frac.toLongOrNull()?.times(10)
            else -> frac.toLongOrNull()
        } ?: return -1
        return base + s * 1000 + f
    }

    /**
     * Parses .lrc text. Never throws: malformed lines (no leading timestamp, bad digits,
     * empty content, garbage) are skipped. Metadata keys other than ti/ar/offset (by, al,
     * re, ...) are recognized and ignored. Positive [offset] shifts timestamps later.
     */
    fun parse(text: String): LrcTrack {
        var title: String? = null
        var artist: String? = null
        var offset = 0L
        val lines = ArrayList<Pair<Long, LrcLine>>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val meta = META.find(line)
            if (meta != null) {
                val value = meta.groupValues[2].trim()
                when (meta.groupValues[1].lowercase()) {
                    "ti" -> if (title == null && value.isNotEmpty()) title = value
                    "ar" -> if (artist == null && value.isNotEmpty()) artist = value
                    "offset" -> offset = value.toLongOrNull() ?: 0L
                }
                continue
            }
            val ts = LINE_TS.findAll(line).toList()
            if (ts.isEmpty() || ts[0].range.first != 0) continue // no leading timestamp: skip
            val content = line.substring(ts.last().range.last + 1).trim()
            if (content.isEmpty()) continue
            val times = ts.mapNotNull { m -> toMs(m.groupValues[1], m.groupValues[2], m.groupValues[3]) }
            if (times.isEmpty()) continue // all timestamps malformed: skip
            val words = extractWords(content, offset)
            val text0 = if (words != null) content.replace(WORD_TS, "").trim() else content
            if (text0.isEmpty()) continue
            for (t in times) lines += t + offset to LrcLine(t + offset, text0, words.orEmpty())
        }
        return LrcTrack(title, artist, offset, lines.sortedBy { it.first }.map { it.second })
    }

    /**
     * Word tags from a line's content: every `<ts>` starts a word running to the next tag.
     * Returns null when the line carries no word tags (plain line-timed line).
     */
    private fun extractWords(content: String, offsetMs: Long): List<LrcWord>? {
        val tags = WORD_TS.findAll(content).toList()
        if (tags.isEmpty() || tags[0].range.first != 0) return null
        val words = ArrayList<LrcWord>()
        for ((i, m) in tags.withIndex()) {
            val start = m.range.last + 1
            val end = tags.getOrNull(i + 1)?.range?.first ?: content.length
            val w = content.substring(start, end).trim()
            val ms = toMs(m.groupValues[1], m.groupValues[2], m.groupValues[3])
            if (w.isNotEmpty() && ms >= 0) words += LrcWord(w, ms + offsetMs)
        }
        return words.ifEmpty { null }
    }

    /**
     * Feed-path helper (Museum `lines` extra with plain, untimed lines): wraps each line in a
     * synthetic timestamp stepping [stepMs] apart so the normal parser can time it. Plain
     * .lrc payloads pass through unchanged instead (the receiver checks for timestamps).
     */
    fun synthLrc(lines: List<String>, stepMs: Long = 3000): String =
        lines.filter { it.isNotBlank() }
            .mapIndexed { i, l -> String.format(java.util.Locale.US, "[%02d:%05.2f]%s", i * stepMs / 60000, (i * stepMs % 60000) / 1000.0, l.trim()) }
            .joinToString("\n")
}
// /wp:b8-lyrics
