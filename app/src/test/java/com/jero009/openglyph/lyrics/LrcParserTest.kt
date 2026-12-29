package com.jero009.openglyph.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// wp:b8-lyrics: JVM tests for the pure .lrc parser. Pins: line timestamps (multiple per
// line), word tags, metadata [ti:]/[ar:], the [offset:] shift, malformed lines skipped
// (never thrown), and the plain-lines synth used by the broadcast feed path.
class LrcParserTest {

    // ---- line timestamps ----

    @Test fun parse_lineTimestamps_withFractions() {
        val t = LrcParser.parse("[00:01.50]Hello\n[01:02.25]World")
        assertEquals(2, t.lines.size)
        assertEquals(1500L, t.lines[0].startMs)
        assertEquals("Hello", t.lines[0].text)
        // 01:02.25 = 62 s + 250 ms
        assertEquals(62250L, t.lines[1].startMs)
    }

    @Test fun parse_wholeSecondTimestamps() {
        val t = LrcParser.parse("[00:10]Ten\n[01:00]Minute")
        assertEquals(10000L, t.lines[0].startMs)
        assertEquals(60000L, t.lines[1].startMs)
    }

    @Test fun parse_linesSortedByTime() {
        val t = LrcParser.parse("[00:10]later\n[00:02]earlier")
        assertEquals(listOf(2000L, 10000L), t.lines.map { it.startMs })
        assertEquals("earlier", t.lines[0].text)
    }

    // ---- multiple timestamps per line ----

    @Test fun parse_multiTimestampLine_duplicated() {
        val t = LrcParser.parse("[00:01.00][00:05.00]Chorus")
        assertEquals(listOf(1000L, 5000L), t.lines.map { it.startMs })
        assertEquals("Chorus", t.lines[0].text)
        assertEquals("Chorus", t.lines[1].text)
    }

    // ---- word timing ----

    @Test fun parse_wordTags_insideLines() {
        val t = LrcParser.parse("[00:01.00]<00:01.00>He<00:01.50>llo <00:02.00>world")
        assertTrue(t.wordTimed)
        val line = t.lines.single()
        assertTrue(line.wordTimed)
        assertEquals(3, line.words.size)
        assertEquals(1000L, line.words[0].startMs)
        assertEquals("He", line.words[0].text)
        assertEquals(1500L, line.words[1].startMs)
        assertEquals("llo", line.words[1].text)
        assertEquals(2000L, line.words[2].startMs)
        assertEquals("world", line.words[2].text)
        // line text has the tags stripped
        assertEquals("Hello world", line.text)
    }

    @Test fun parse_wordTags_absoluteTimes() {
        // word tags carry their own absolute timestamps, independent of the line tag
        val t = LrcParser.parse("[00:01.00]<00:01.00>a<00:09.50>b")
        assertEquals(9500L, t.lines.single().words[1].startMs)
    }

    @Test fun parse_lineWithoutWordTags_isLineTimed() {
        val t = LrcParser.parse("[00:01.00]plain")
        assertFalse(t.wordTimed)
        assertFalse(t.lines.single().wordTimed)
        assertTrue(t.lines.single().words.isEmpty())
    }

    // ---- metadata ----

    @Test fun parse_metadataTitleArtist() {
        val t = LrcParser.parse("[ti:Test Song]\n[ar:Ada]\n[00:01.00]hi")
        assertEquals("Test Song", t.title)
        assertEquals("Ada", t.artist)
        assertEquals(1, t.lines.size)
    }

    @Test fun parse_missingMetadataNull() {
        val t = LrcParser.parse("[00:01.00]hi")
        assertNull(t.title)
        assertNull(t.artist)
    }

    // ---- offset ----

    @Test fun parse_offsetShiftsAllTimestampsLater() {
        val t = LrcParser.parse("[offset:+500]\n[00:01.00]a\n[00:02.00]b")
        assertEquals(500L, t.offsetMs)
        assertEquals(listOf(1500L, 2500L), t.lines.map { it.startMs })
    }

    @Test fun parse_negativeOffset() {
        val t = LrcParser.parse("[offset:-1000]\n[00:03.00]a")
        assertEquals(-1000L, t.offsetMs)
        assertEquals(2000L, t.lines.single().startMs)
    }

    @Test fun parse_offsetAppliesToWordTags() {
        val t = LrcParser.parse("[offset:250]\n[00:01.00]<00:01.00>hi")
        assertEquals(1250L, t.lines.single().words.single().startMs)
    }

    @Test fun parse_brokenOffsetIgnored() {
        val t = LrcParser.parse("[offset:abc]\n[00:01.00]a")
        assertEquals(0L, t.offsetMs)
        assertEquals(1000L, t.lines.single().startMs)
    }

    // ---- malformed lines skipped ----

    @Test fun parse_malformedLinesSkipped() {
        val t = LrcParser.parse(
            """
            no timestamp here
            [xx:yy]bad digits
            [00:01.00]good
            []
            [abc
            12:34 late bracket
            """.trimIndent(),
        )
        assertEquals(1, t.lines.size)
        assertEquals("good", t.lines.single().text)
    }

    @Test fun parse_emptyTextLinesSkipped() {
        val t = LrcParser.parse("[00:01.00]\n[00:02.00]  \n[00:03.00]real")
        assertEquals(1, t.lines.size)
        assertEquals("real", t.lines.single().text)
    }

    @Test fun parse_emptyInput() {
        val t = LrcParser.parse("")
        assertTrue(t.lines.isEmpty())
        assertNull(t.title)
    }

    @Test fun parse_neverThrows() {
        // hostile input of all kinds: garbage, huge numbers, unclosed brackets
        LrcParser.parse("[99:99:99:99]x\n[12345:67890]y\n[<><>]\n[[[[")
        LrcParser.parse("]]]]\n[ti:\n[offset")
    }

    // ---- feed synth (plain lines -> timed pseudo-lrc) ----

    @Test fun synthLrc_distributesPlainLines() {
        val lrc = LrcParser.synthLrc(listOf("one", "two", "three"), stepMs = 3000)
        val t = LrcParser.parse(lrc)
        assertEquals(listOf(0L, 3000L, 6000L), t.lines.map { it.startMs })
        assertEquals(listOf("one", "two", "three"), t.lines.map { it.text })
    }

    @Test fun synthLrc_emptyList() {
        assertTrue(LrcParser.parse(LrcParser.synthLrc(emptyList())).lines.isEmpty())
    }

    // ---- fractional forms ----

    @Test fun parse_oneAndTwoDigitFractions() {
        // 1 digit = tenths, 2 digits = hundredths, 3 digits = milliseconds
        assertEquals(1200L, LrcParser.parse("[00:01.2]a").lines.single().startMs)
        assertEquals(1230L, LrcParser.parse("[00:01.23]a").lines.single().startMs)
        assertEquals(1234L, LrcParser.parse("[00:01.234]a").lines.single().startMs)
    }
}
