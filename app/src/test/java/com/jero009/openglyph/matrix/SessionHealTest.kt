package com.jero009.openglyph.matrix

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.6.1 session self-heal budget: a failed SDK push re-arms the session, but max 3 attempts
 *  per 30 s window so a permanently hostile slot (another glyph SDK consumer) cannot turn into
 *  a rebuild loop. A quiet window resets the budget. */
class SessionHealTest {
    @Test fun firstFailureAlwaysHeals() {
        assertTrue(MatrixController.healAllowed(nowMs = 1000L, lastHealAtMs = 0L, count = 0,
            windowMs = 30_000L, maxHeals = 3))
    }

    @Test fun stopsAfterThreeAttemptsInsideTheWindow() {
        assertTrue(MatrixController.healAllowed(10_000L, 9_000L, 2, 30_000L, 3))
        assertFalse(MatrixController.healAllowed(10_000L, 9_000L, 3, 30_000L, 3))
    }

    @Test fun quietWindowResetsTheBudget() {
        // 3 failures long ago: the window has passed, healing is allowed again
        assertTrue(MatrixController.healAllowed(60_000L, 5_000L, 3, 30_000L, 3))
    }

    @Test fun hostileSlotIsCapped_notLooped() {
        var count = 0
        var lastHeal = 0L
        var now = 1_000L
        val heals = mutableListOf<Boolean>()
        // 10 rapid failures: only the first 3 may heal, then the budget stops it
        repeat(10) {
            val allowed = MatrixController.healAllowed(now, lastHeal, count, 30_000L, 3)
            heals += allowed
            if (allowed) { count++; lastHeal = now }
            now += 1_000L
        }
        assertEquals(listOf(true, true, true, false, false, false, false, false, false, false), heals)
    }

    private fun assertEquals(expected: List<Boolean>, actual: List<Boolean>) {
        check(expected == actual) { "expected $expected but was $actual" }
    }
}
