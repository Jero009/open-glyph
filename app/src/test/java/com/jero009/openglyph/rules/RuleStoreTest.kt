package com.jero009.openglyph.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-B3 store tests over the PURE line codec (the Android store is a thin prefs wrapper
 * around it): corrupt-line skip, JSON-lines round-trip, enabled/disabled preserved.
 */
class RuleStoreTest {

    private val rule = Rule(
        id = "r1", name = "Commute mode", enabled = true,
        conditions = listOf(Condition.OnWifi, Condition.Charging(yes = true)),
        actions = listOf(RuleAction.ShowDesign("Rain", whileItLasts = false)),
    )

    @Test fun roundTrip_list() {
        val text = RuleStore.encodeAll(listOf(rule))
        assertEquals(listOf(rule), RuleStore.decodeAll(text))
    }

    @Test fun roundTrip_enabledFlagPreserved() {
        val off = rule.copy(enabled = false)
        val back = RuleStore.decodeAll(RuleStore.encodeAll(listOf(rule, off)))
        assertEquals(listOf(rule, off), back)
        assertTrue(back[0].enabled)
        assertFalse(back[1].enabled)
    }

    @Test fun corruptLines_skipped_neverCrash() {
        val text = "\n" + ";;;" + "\n" + RuleStore.encodeAll(listOf(rule)) + "\nnot json\n{}"
        assertEquals(listOf(rule), RuleStore.decodeAll(text))
    }

    @Test fun emptyText_emptyList() {
        assertTrue(RuleStore.decodeAll("").isEmpty())
        assertTrue(RuleStore.decodeAll(null).isEmpty())
    }

    @Test fun multipleRules_oneJsonPerLine() {
        val r2 = rule.copy(id = "r2", name = "other", conditions = listOf(Condition.FaceDown))
        val text = RuleStore.encodeAll(listOf(rule, r2))
        assertEquals(2, text.lines().filter { it.isNotBlank() }.size)
        assertEquals(listOf(rule, r2), RuleStore.decodeAll(text))
    }

    @Test fun alertsQuietPureFlag() {
        // pure toggle used by the guarded Alerts.onPosted line
        assertEquals(false, Rules.suppressNormal(quietActive = false, essential = false))
        assertEquals(true, Rules.suppressNormal(quietActive = true, essential = false))
        assertEquals(false, Rules.suppressNormal(quietActive = true, essential = true))
    }
}
