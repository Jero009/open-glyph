package com.jero009.openglyph.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ReactionTest {
    @Test fun earlyTapLoses_theOtherPlayerWins() {
        val r = Reaction(Random(1))
        r.waitMs = 100
        r.step(50, 0f)
        assertEquals(WAIT_STATE, r.state)
        r.onTap(0.1f)               // left half taps early
        assertTrue(r.over)
        assertEquals(2, r.winner)
        assertTrue(r.early)
        dumpPpm("reaction_early", r.step(0, 0f))
    }

    @Test fun tapAfterTheFlashWins_showsTheWinnerDigit() {
        val w = Reaction(Random(2))
        w.waitMs = 100
        w.step(200, 0f)
        assertEquals(GO_STATE, w.state)
        w.onTap(0.9f)               // right half wins
        assertEquals(2, w.winner)
        assertTrue(w.over)
        dumpPpm("reaction_win", w.step(0, 0f))
    }

    @Test fun theFlashIsAFullFrame_afterTheRandomWait() {
        val r = Reaction(Random(3))
        r.waitMs = 500
        val early = r.step(100, 0f)
        assertTrue("only a breathing dot before the flash", early.count { it > 200 } <= 1)
        val flash = r.step(500, 0f)
        assertTrue("flash fills the round window", flash.count { it == 255 } >= 120)
    }

    @Test fun nobodyTappingTimesOut() {
        val r = Reaction(Random(4))
        r.waitMs = 100
        r.step(200, 0f)
        repeat(10) { r.step(500, 0f) }
        assertTrue(r.over)
        assertEquals(0, r.winner)
    }

    private companion object {
        const val WAIT_STATE = 0
        const val GO_STATE = 1
    }
}
