package com.jero009.openglyph.games

import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.WHITE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** v2.7 Coin customization: idle animation and both faces replaceable with gallery glyphs. */
class CoinCustomizationTest {
    /** Three-frame glyph: one lit dot walking right, [durMs] per frame. */
    private fun glyph(name: String, mark: Int, durMs: Int = 100) =
        CustomGlyph("custom:$name", name, (0..2).map { i ->
            Frame(169).also { it[mark + i] = WHITE }
        }, durMs)

    @Test fun customIdlePlaysItsFramesInOrder() {
        val c = Coin(Random(1))
        c.idleGlyph = glyph("idle", 30)
        assertEquals(c.idleGlyph!!.frames[0], c.step(0, 0f, 0f))       // 0 ms -> frame 0
        assertEquals(c.idleGlyph!!.frames[0], c.step(50, 0f, 0f))      // 50 ms -> still frame 0
        assertEquals(c.idleGlyph!!.frames[1], c.step(50, 0f, 0f))      // 100 ms -> frame 1
        assertEquals(c.idleGlyph!!.frames[2], c.step(100, 0f, 0f))     // 200 ms -> frame 2
    }

    @Test fun customIdleLeavesTossAndResultUntouched() {
        val c = Coin(Random(2))
        c.idleGlyph = glyph("idle", 30)
        c.flip()
        c.step(320, 0f, 0f)
        assertTrue(c.tossing)
        assertFalse("toss is still the built-in flip, not the idle glyph",
            c.step(0, 0f, 0f).contentEquals(c.idleGlyph!!.frames[0]))
        while (c.tossing) c.step(100, 0f, 0f)
        assertFalse("result shows the built-in letter when no face is picked",
            c.step(0, 0f, 0f).contentEquals(c.idleGlyph!!.frames[0]))
        assertTrue(c.step(0, 0f, 0f).count { it > 0 } >= 7)
    }

    @Test fun customFacesShowTheirFramesOnTheResult() {
        val c = Coin(Random(3))
        c.headsGlyph = glyph("heads", 30)
        c.tailsGlyph = glyph("tails", 90)
        c.result = 'H'
        assertEquals(c.headsGlyph!!.frame, c.step(0, 0f, 0f))
        c.result = 'T'
        assertEquals(c.tailsGlyph!!.frame, c.step(0, 0f, 0f))
    }

    @Test fun aMissingFaceFallsBackToTheLetter() {
        val c = Coin(Random(4))
        c.headsGlyph = glyph("heads", 30)      // tails deliberately left on the built-in
        c.result = 'T'
        val f = c.step(0, 0f, 0f)
        assertTrue(f.count { it > 0 } >= 7)    // the T letter (7 dots), not a custom frame
        assertFalse(f.contentEquals(c.headsGlyph!!.frame))
    }

    @Test fun idleClockDoesNotRunWhileAResultShows() {
        val c = Coin(Random(5))
        c.idleGlyph = glyph("idle", 30)
        c.flip()
        while (c.tossing) c.step(100, 0f, 0f)   // toss completes, a result shows
        repeat(5) { c.step(1000, 0f, 0f) }      // the idle clock must not run underneath a result
        c.result = null
        // 5000 ms of drift would land on frame 2 (50 ticks mod 3); a paused clock shows frame 0
        assertEquals(c.idleGlyph!!.frames[0], c.step(0, 0f, 0f))
    }
}
