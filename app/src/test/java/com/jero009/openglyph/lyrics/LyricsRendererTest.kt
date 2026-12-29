package com.jero009.openglyph.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// wp:b8-lyrics: JVM tests for the pure renderer: t -> active line/word -> B6 text frames
// via the M1 core. Pins word-index mapping incl. gaps (no active word -> null) and
// overshoot (past the last word -> null), the line-level fallback, the track-title
// fallback, and clear() resetting to empty.
class LyricsRendererTest {

    private val wordTimed = LrcParser.parse(
        "[00:01.00]<00:01.00>Hey <00:02.00>now\n" + // words at 1s, 2s
            "[00:10.00]<00:11.00>You\n", // next line at 10s, its word at 11s: a gap after 10s
    )
    private val lineTimed = LrcParser.parse("[00:01.00]First line\n[00:05.00]Second line")

    // ---- gaps (word mode) ----

    @Test fun wordMode_beforeFirstWord_null() {
        val r = LyricsRenderer(wordTimed)
        assertNull(r.frameAt(0))
        assertNull(r.frameAt(500)) // inside the first second, before the first word
    }

    @Test fun wordMode_betweenLines_gapNull() {
        val r = LyricsRenderer(wordTimed)
        // line 1's last word holds until line 2 starts at 10s; line 2's first word only
        // at 11s, so the 10s..11s window is a real gap: no active word -> null frame.
        assertNull(r.frameAt(10500))
    }

    @Test fun wordMode_lineStartedBeforeItsFirstWord_null() {
        val r = LyricsRenderer(wordTimed)
        assertNull(r.frameAt(10000)) // line 2 active at 10s, its first word only at 11s
        assertTrue(r.frameAt(11000) != null)
    }

    // ---- word index mapping ----

    @Test fun wordMode_activeWordChangesAtWordStarts() {
        val r = LyricsRenderer(wordTimed)
        assertTrue(r.frameAt(1000) != null)
        assertTrue(r.frameAt(1500) != null)
        // distinct words render distinct frames
        assertFalse(r.frameAt(1000)!!.contentEquals(r.frameAt(2000)))
    }

    @Test fun wordMode_overshootPastLastWord_null() {
        val r = LyricsRenderer(wordTimed)
        // last event: word "You" at 11s; after WORD_TAIL_MS the song is over
        assertNull(r.frameAt(11000 + LyricsRenderer.WORD_TAIL_MS))
        assertNull(r.frameAt(600000))
    }

    @Test fun wordMode_lastWordOfLineHoldsUntilNextLine() {
        val r = LyricsRenderer(wordTimed)
        // "now" starts at 2s and holds until the next line starts at 10s
        assertTrue(r.frameAt(5000) != null)
        assertTrue(r.frameAt(9999) != null)
    }

    // ---- line-level fallback ----

    @Test fun lineMode_beforeFirstLine_null() {
        val r = LyricsRenderer(lineTimed)
        assertNull(r.frameAt(0))
        assertNull(r.frameAt(999))
    }

    @Test fun lineMode_activeLineScrolls() {
        val r = LyricsRenderer(lineTimed)
        val f1 = r.frameAt(1000)
        assertTrue(f1 != null)
        assertTrue(f1!!.any { it != 0 })
        // the strip advances over time: different t within the same line -> different frame
        assertFalse(f1!!.contentEquals(r.frameAt(4000)))
    }

    @Test fun lineMode_switchesLines() {
        val r = LyricsRenderer(lineTimed)
        assertFalse(r.frameAt(1000)!!.contentEquals(r.frameAt(5000)))
    }

    @Test fun lineMode_pastLastLine_stillScrolls() {
        // line mode has no word overshoot: the last line keeps scrolling
        val r = LyricsRenderer(lineTimed)
        assertTrue(r.frameAt(600000) != null)
    }

    // ---- track-title fallback ----

    @Test fun fallbackTitle_scrollsWhenNoLyrics() {
        val r = LyricsRenderer(LrcParser.parse("[ti:Song X]\n"), fallbackTitle = "Song X")
        val f = r.frameAt(1000)
        assertTrue(f != null && f.any { it != 0 })
    }

    @Test fun fallbackTitle_nullWhenNoTrackAndNoLines() {
        val r = LyricsRenderer(LrcParser.parse("[ti:Song X]\n"), fallbackTitle = null)
        assertNull(r.frameAt(1000))
    }

    @Test fun fallbackTitle_usedWhenLinesEmpty() {
        val r = LyricsRenderer(null, fallbackTitle = "Title")
        assertTrue(r.frameAt(0) != null)
    }

    // ---- clear ----

    @Test fun clear_resetsToEmpty() {
        val r = LyricsRenderer(lineTimed)
        assertTrue(r.frameAt(1000) != null)
        r.clear()
        assertNull(r.frameAt(1000))
    }

    @Test fun clear_thenTitleFallback() {
        val r = LyricsRenderer(lineTimed, fallbackTitle = "T")
        assertTrue(r.frameAt(1000) != null)
        r.clear()
        // clear empties the lyrics; the title fallback still answers (caller decides)
        assertTrue(r.frameAt(1000) != null)
    }

    @Test fun wordMode_emptyWordRendersSomethingOrNull_neverCrashes() {
        val r = LyricsRenderer(LrcParser.parse("[00:01.00]<00:01.00>ok"))
        r.frameAt(2000)
        r.frameAt(-5000) // long before everything
    }
}
