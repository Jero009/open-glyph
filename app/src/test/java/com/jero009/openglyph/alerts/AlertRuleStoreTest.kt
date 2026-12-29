package com.jero009.openglyph.alerts

import com.jero009.openglyph.alerts.AlertRuleStore.decodeList
import com.jero009.openglyph.alerts.AlertRuleStore.encodeList
import com.jero009.openglyph.alerts.AlertRuleStore.pickRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-B4b RED-first JVM tests for the per-rule store: pure encode/decode of the
 * alert_rule_list line format and pickRule resolution.
 */
class AlertRuleStoreTest {

    private fun rule(id: String, name: String = "Rule $id", enabled: Boolean = true,
                     essential: Boolean = false, apps: List<String> = listOf("com.a"),
                     keywords: List<String> = emptyList()) = AlertRuleDef(
        id = id, name = name, enabled = enabled, essential = essential,
        source = "GLYPH", glyphRef = "custom:$id", text = "", useSenderName = false,
        match = AlertRules(apps = apps, keywords = keywords),
        durationRaw = "SECONDS", durationValue = 10, speed = 1.0f, loop = "FORWARD",
    )

    @Test
    fun `round trip of a 3-rule list`() {
        val rules = listOf(
            rule("r1", name = "Mom texts", essential = true),
            rule("r2", name = "Work pings", apps = listOf("com.slack", "com.slack|chan1"),
                keywords = listOf("standup")),
            rule("r3", name = "pipe | and newline\nname"),
        )
        val back = decodeList(encodeList(rules))
        assertEquals(3, back.size)
        assertEquals(rules[0], back[0])
        assertEquals(rules[1], back[1])
        // name/text are sanitised ('|' and '\n' become spaces), everything else round-trips
        assertEquals("pipe   and newline name", back[2].name)
    }

    @Test
    fun `corrupt lines are skipped, never crash`() {
        val raw = encodeList(listOf(rule("r1"))) + "\ngarbage\n" +
            encodeList(listOf(rule("r2"))) + "\n1|2|3\n"
        val back = decodeList(raw)
        assertEquals(listOf("r1", "r2"), back.map { it.id })
    }

    @Test
    fun `empty and null stores decode empty`() {
        assertTrue(decodeList("").isEmpty())
        assertTrue(decodeList(null).isEmpty())
    }

    @Test
    fun `upsert keeps list order and replaces by id`() {
        var rules = listOf(rule("a"), rule("b"))
        rules = AlertRuleStore.upsertOp(rules, rule("b", name = "Edited"))
        assertEquals(listOf("a", "b"), rules.map { it.id })
        assertEquals("Edited", rules[1].name)
        rules = AlertRuleStore.upsertOp(rules, rule("c"))
        assertEquals(listOf("a", "b", "c"), rules.map { it.id })
        rules = AlertRuleStore.deleteOp(rules, "b")
        assertEquals(listOf("a", "c"), rules.map { it.id })
    }

    @Test
    fun `pickRule simulated id wins even when disabled`() {
        val rules = listOf(rule("r1", enabled = false), rule("r2", enabled = false))
        assertEquals("r2", pickRule(rules, snap(), "r2")?.id)
    }

    @Test
    fun `pickRule first enabled match wins`() {
        val both = AlertRules(apps = listOf("com.a"))
        val rules = listOf(rule("r1"), rule("r2"))
        assertEquals("r1", pickRule(rules, snap(), null)?.id)
        // reordered: the new first one wins
        assertEquals("r2", pickRule(listOf(rules[1], rules[0]), snap(), null)?.id)
    }

    @Test
    fun `pickRule disabled rules are skipped`() {
        val rules = listOf(rule("r1", enabled = false), rule("r2", enabled = false))
        assertNull(pickRule(rules, snap(), null))
    }

    @Test
    fun `pickRule no match or empty list returns null`() {
        assertNull(pickRule(emptyList(), snap(), null))
        assertNull(pickRule(listOf(rule("r1", apps = listOf("com.zzz"))), snap(), null))
        assertNull(pickRule(listOf(rule("r1")), snap(), "missing"))
    }

    @Test
    fun `picked rule keeps its essential flag`() {
        assertTrue(pickRule(listOf(rule("r1", essential = true)), snap(), null)!!.essential)
        assertFalse(pickRule(listOf(rule("r1")), snap(), null)!!.essential)
    }

    private fun snap() = AlertSnapshot(
        pkg = "com.a", channelId = "ch", conversationId = null,
        conversationLabel = null, title = "Hello", text = "World",
    )
}
