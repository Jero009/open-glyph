package com.jero009.openglyph.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** WP-B1: constant-time key compare wrapper, key generation, wrong-key 7-day window. */
class AutomationKeyTest {

    @Test fun keyMatches_equalKeys() {
        assertTrue(Automation.keyMatches("abc", "abc"))
    }

    @Test fun keyMatches_nullOrEmptyNeverMatches() {
        assertFalse(Automation.keyMatches(null, "abc"))
        assertFalse(Automation.keyMatches("abc", null))
        assertFalse(Automation.keyMatches("", "abc"))
        assertFalse(Automation.keyMatches("abc", ""))
    }

    @Test fun keyMatches_wrongKey() {
        assertFalse(Automation.keyMatches("aaa", "bbb"))
    }

    @Test fun generateKey_rightLengthAndCharset() {
        val k = Automation.generateKey(Random(42))
        assertEquals(KEY_LENGTH, k.length)
        assertTrue(k.all { it in Automation.chars })
    }

    @Test fun generateKey_seededIsDeterministic() {
        assertEquals(Automation.generateKey(Random(7)), Automation.generateKey(Random(7)))
        assertNotEquals(Automation.generateKey(Random(7)), Automation.generateKey(Random(8)))
    }

    @Test fun stopFlag_trueAndOne_only() {
        assertTrue(Automation.stopFlag("true"))
        assertTrue(Automation.stopFlag("TRUE"))
        assertTrue(Automation.stopFlag("1"))
        assertFalse(Automation.stopFlag("false"))
        assertFalse(Automation.stopFlag("0"))
        assertFalse(Automation.stopFlag("yes"))
        assertFalse(Automation.stopFlag(null))
    }

    @Test fun recordWrongKey_appendsAndPurgesOldEntries() {
        val now = 1_000_000_000L
        val old = now - WRONG_KEY_WINDOW_MS - 1
        val fresh = now - 1000
        val next = Automation.recordWrongKey(now, listOf(old, fresh))
        assertEquals(listOf(fresh, now), next)
    }

    @Test fun wrongKeyCount_countsOnlyWithinWindow() {
        val now = 2_000_000_000L
        val inWindow = listOf(now - 1, now - WRONG_KEY_WINDOW_MS + 5)
        val outOfWindow = listOf(now - WRONG_KEY_WINDOW_MS - 1)
        assertEquals(2, Automation.wrongKeyCount(now, inWindow + outOfWindow))
        assertEquals(0, Automation.wrongKeyCount(now, emptyList()))
    }
}
