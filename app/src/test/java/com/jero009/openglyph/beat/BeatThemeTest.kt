package com.jero009.openglyph.beat

import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.matrix.frameOfHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-B9 theme layer (pure): playback state -> design-ref resolution (incl. live-link to the
 * glyph store), pause-hold windows, the 3 s track-change blind gap and state frame rendering.
 */
class BeatThemeTest {

    private fun glyph(id: String, hex: String, frameDurMs: Int = 200, durs: List<Int>? = null) =
        CustomGlyph(id, id, listOf(frameOfHex(hex)), frameDurMs, durs)

    // ---- state -> design-ref resolution ----

    @Test
    fun `playing resolves the required playing design`() {
        val theme = BeatTheme(playing = "rain", paused = "waves", nothing = "empty")
        val glyphs = listOf(glyph("rain", "0ff"), glyph("waves", "00f"))
        assertEquals("rain", resolveThemeDesign(theme, BeatPlayback.PLAYING, glyphs)?.id)
    }

    @Test
    fun `paused and nothing resolve their optional designs`() {
        val theme = BeatTheme(playing = "rain", paused = "waves", nothing = "empty")
        val glyphs = listOf(glyph("rain", "0ff"), glyph("waves", "00f"), glyph("empty", "0f0"))
        assertEquals("waves", resolveThemeDesign(theme, BeatPlayback.PAUSED, glyphs)?.id)
        assertEquals("empty", resolveThemeDesign(theme, BeatPlayback.NOTHING, glyphs)?.id)
    }

    @Test
    fun `missing optional designs stand down (null), playing is required`() {
        val minimal = BeatTheme(playing = "rain")
        val glyphs = listOf(glyph("rain", "0ff"))
        assertNull(resolveThemeDesign(minimal, BeatPlayback.PAUSED, glyphs))
        assertNull(resolveThemeDesign(minimal, BeatPlayback.NOTHING, glyphs))
        val gone = BeatTheme(playing = "deleted", paused = "waves", nothing = "empty")
        assertNull(resolveThemeDesign(gone, BeatPlayback.PLAYING, glyphs))
    }

    @Test
    fun `live link - editing the underlying glyph changes the theme`() {
        val theme = BeatTheme(playing = "rain")
        val before = resolveThemeDesign(theme, BeatPlayback.PLAYING, listOf(glyph("rain", "00ff00")))
        val after = resolveThemeDesign(theme, BeatPlayback.PLAYING, listOf(glyph("rain", "ff0000")))
        // resolved fresh from the store each call: a glyph edit flows through with no copy
        assertFalse(before!!.frame.contentEquals(after!!.frame))
    }

    // ---- state frames ----

    @Test
    fun `playing cycles a multi frame glyph faster with speed`() {
        val g = CustomGlyph("g", "g", listOf(frameOfHex("00ff00"), frameOfHex("ff0000")), 400, null)
        // speed 1: frame 0 at 0 ms, frame 1 at 400 ms; speed 4 flips 4x sooner
        assertEquals(0, frameIndexOfBeat(g, 50, speed = 1))
        assertEquals(1, frameIndexOfBeat(g, 450, speed = 1))
        assertEquals(1, frameIndexOfBeat(g, 150, speed = 4))
    }

    @Test
    fun `playing pulses a single frame glyph with the beat level`() {
        val g = glyph("g", "00ff00")
        val f = beatStateFrame(g, BeatPlayback.PLAYING, elapsedMs = 0, speed = 3, pulseLevel = 51)!!
        assertEquals(51, f.max())
        // null pulse level (beat sync off): full brightness, never dark
        assertEquals(255, beatStateFrame(g, BeatPlayback.PLAYING, 0, 3, null)!!.max())
    }

    @Test
    fun `paused and nothing render their static look, never a dark frame`() {
        val g = glyph("g", "00ff00")
        for (state in listOf(BeatPlayback.PAUSED, BeatPlayback.NOTHING)) {
            val f = beatStateFrame(g, state, 0, 3, null)!!
            assertTrue("state $state must keep pixels lit", f.max() > 0)
        }
        assertNull(beatStateFrame(null, BeatPlayback.PAUSED, 0, 3, null))
    }

    @Test
    fun `a deleted design never renders`() {
        assertNull(resolveThemeDesign(BeatTheme(playing = "g"), BeatPlayback.PLAYING, emptyList()))
    }

    // ---- pause hold ----

    @Test
    fun `pause hold valid values clamp with the 3 s default`() {
        assertEquals(0L, beatPauseHoldClamped(0L))
        assertEquals(3000L, beatPauseHoldClamped(3000L))
        assertEquals(60000L, beatPauseHoldClamped(60000L))
        assertEquals(BEAT_PAUSE_HOLD_DEFAULT_MS, beatPauseHoldClamped(7L))
        assertEquals(BEAT_PAUSE_HOLD_DEFAULT_MS, beatPauseHoldClamped(-1L))
    }

    @Test
    fun `off skips the paused look`() {
        val hold = BeatPauseHold(0L)
        assertFalse(hold.pausedLook(0L))
        assertFalse(hold.pausedLook(999999L))
    }

    @Test
    fun `3 s hold shows the paused look for the window then stands down`() {
        val hold = BeatPauseHold(3000L)
        assertTrue(hold.pausedLook(0L))
        assertTrue(hold.pausedLook(2999L))
        assertFalse(hold.pausedLook(3000L))
    }

    // ---- track-change blind gap ----

    @Test
    fun `track change opens a 3 s blind gap`() {
        val gap = BeatTrackGap()
        assertFalse(gap.blind("song a", nowMs = 1000))
        assertFalse(gap.blind("song a", nowMs = 2000))
        assertTrue("skip must not blank the matrix", gap.blind("song b", nowMs = 2500))
        assertTrue(gap.blind("song c", nowMs = 3000))
        assertFalse(gap.blind("song c", nowMs = 6500))
    }

    @Test
    fun `the gap never opens when nothing is playing`() {
        val gap = BeatTrackGap()
        gap.blind("song a", nowMs = 1000)
        assertFalse(gap.blind(null, nowMs = 1100))
    }
}

/** The frame index the beat renderer picks for [elapsedMs] at [speed]. */
private fun frameIndexOfBeat(g: CustomGlyph, elapsedMs: Long, speed: Int): Int {
    val f = beatStateFrame(g, BeatPlayback.PLAYING, elapsedMs, speed, null)!!
    return g.frames.indexOfFirst { it.contentEquals(f) }
}
