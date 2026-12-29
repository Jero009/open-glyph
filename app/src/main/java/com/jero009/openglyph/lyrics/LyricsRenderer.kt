package com.jero009.openglyph.lyrics

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.text.Font
import com.jero009.openglyph.text.PIXEL
import com.jero009.openglyph.text.ScrollDir
import com.jero009.openglyph.text.compose
import com.jero009.openglyph.text.scroll

// wp:b8-lyrics
// WP-B8 pure lyrics renderer (JVM tested): t -> the active line/word -> B6 text frames via
// the M1 core (TextFrame.compose for words, Scroll for lines and the title fallback).
// Word-by-word timing when the track carries word tags, line-level scrolling otherwise.
// Gaps (a line started but its word has not, or an instrumental stretch) return a null
// frame - the caller decides what shows (the visualizer then releases its hold). Overshoot
// past the last word of the track clears after WORD_TAIL_MS; a line-timed track's last line
// keeps scrolling (no end times exist to detect an ending).

class LyricsRenderer(
    track: LrcTrack?,
    private val fallbackTitle: String? = null,
    private val font: Font = PIXEL,
    private val n: Int = 13,
    private val scrollSpeed: Int = 6,
) {
    /** The active lyrics; [clear] resets to null (empty). */
    var track: LrcTrack? = track
        private set

    /** Resets to empty: no lyrics, no frames from the lyrics path until a new track is set. */
    fun clear() {
        track = null
    }

    /** The line active at [tMs]: the last one that started; null before the first (gap). */
    fun lineAt(tMs: Long): LrcLine? = track?.lines?.lastOrNull { it.startMs <= tMs }

    /** The frame for [tMs]: the active word (word mode) or the scrolling line; null on gaps. */
    fun frameAt(tMs: Long): Frame? {
        val tr = track
        if (tr == null || tr.lines.isEmpty()) {
            // Fallback: scroll the track title (B6), or null when there is nothing - the
            // caller decides (the chosen design shows through the released hold).
            val title = fallbackTitle?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return scroll(title.uppercase(), font, ScrollDir.L, scrollSpeed, tMs, n)
        }
        val line = lineAt(tMs) ?: return null
        return if (tr.wordTimed) wordFrame(tr, line, tMs)
        else scroll(line.text.uppercase(), font, ScrollDir.L, scrollSpeed, tMs - line.startMs, n)
    }

    /** Word mode: the last word started at or before [tMs] in the active line. */
    private fun wordFrame(tr: LrcTrack, line: LrcLine, tMs: Long): Frame? {
        val word = line.words.lastOrNull { it.startMs <= tMs } ?: return null // gap: word not yet
        // overshoot: the track's final word, past its tail window -> song over
        val isTrackEnd = line.startMs == tr.lines.last().startMs && word === line.words.last()
        if (isTrackEnd && tMs >= word.startMs + WORD_TAIL_MS) return null
        return compose(word.text.uppercase(), font, n)
    }

    companion object {
        /** How long the track's final word stays on after its start before clearing. */
        const val WORD_TAIL_MS = 2000L
    }
}
// /wp:b8-lyrics
