package com.jero009.openglyph.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Bug hunt: Reaction state machine edges (tap sides, timeout boundary, huge dt). */
class BughuntReactionEdgeTest {
    @Test fun zeroDtLoopsStayInWait() {
        val r = Reaction(Random(1))
        r.waitMs = 5000
        repeat(50) {
            r.step(0, 0f, 0f)
            assertEquals(0, r.state)
            assertEquals(0, r.t)
        }
    }

    @Test fun tapExactlyAtHalfScreenCountsAsTheRightPlayer() {
        val r = Reaction(Random(2))
        r.onTap(0.5f)
        assertTrue(r.early)
        assertEquals(1, r.winner)             // 3 - side(2)
    }

    @Test fun tapBelowHalfAndAtTheFarEdge() {
        val a = Reaction(Random(3)); a.onTap(-0.2f); assertEquals(2, a.winner)   // side 1 early
        val b = Reaction(Random(4)); b.onTap(1f); assertEquals(1, b.winner)      // side 2 early
    }

    @Test fun tapsAfterTheResultAreIgnored() {
        val r = Reaction(Random(5))
        r.waitMs = 10
        r.step(10, 0f, 0f)                    // GO
        r.onTap(0.9f)
        assertEquals(2, r.winner)
        r.onTap(0.1f); r.onTap(0.9f)
        assertEquals(2, r.winner)
        assertTrue(r.over)
    }

    @Test fun timeoutNeedsStrictlyMoreThanThreeSeconds() {
        val r = Reaction(Random(6))
        r.waitMs = 1
        r.step(1, 0f, 0f)                     // GO, t = 0
        r.step(3000, 0f, 0f)                  // t = 3000: not out yet
        assertFalse(r.over)
        r.step(66, 0f, 0f)                    // t = 3066 -> out
        assertTrue(r.over)
        assertEquals(0, r.winner)
        assertFalse(r.early)
        assertEquals("nobody tapped", r.status())
    }

    @Test fun enormousDtJumpsStraightToGoWithoutSkippingIt() {
        val r = Reaction(Random(7))
        r.step(10_000, 0f, 0f)
        assertEquals(1, r.state)
        assertEquals("t reset when the flash starts", 0, r.t)
        assertFalse(r.over)
    }

    @Test fun earlyTapRendersTheWinnerDigit() {
        val r = Reaction(Random(8))
        r.onTap(0.1f)                         // left taps early: right wins
        val f = r.step(0, 0f, 0f)
        assertTrue("winner digit drawn", f.count { it > 0 } >= 5)
    }

    @Test fun nobodyDrawsTheDashLine() {
        val r = Reaction(Random(9))
        r.waitMs = 1
        r.step(1, 0f, 0f)
        repeat(60) { r.step(100, 0f, 0f) }
        assertTrue(r.over)
        assertEquals(3, r.step(0, 0f, 0f).count { it > 0 })   // 5..7 on the middle row
    }
}
