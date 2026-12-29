package com.jero009.openglyph.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-B3 UI pure helpers: the condition -> action summary line formatter (the rules-list
 * mono summary, built from the parsed rule JSON) and the editor round-trip through
 * RuleJson (encode/decode preserves exactly what the editor built).
 */
class RuleSummaryTest {

    @Test
    fun daysLabelCompressesRuns() {
        assertEquals("MON–FRI", RuleSummary.daysLabel(setOf(1, 2, 3, 4, 5)))
        assertEquals("SAT–SUN", RuleSummary.daysLabel(setOf(6, 7)))
        assertEquals("MON", RuleSummary.daysLabel(setOf(1)))
        assertEquals("MON, WED, FRI", RuleSummary.daysLabel(setOf(5, 3, 1)))
        assertEquals("THU–SUN", RuleSummary.daysLabel(setOf(7, 4, 5, 6)))
        assertEquals("", RuleSummary.daysLabel(emptySet()))
    }

    @Test
    fun timeWindowFormatsMidnightWrap() {
        val c = Condition.TimeWindow(22 * 60, 7 * 60, setOf(1, 2, 3, 4, 5))
        assertEquals("22:00–07:00 · MON–FRI", RuleSummary.conditionLabel(c))
        assertEquals("00:00", RuleSummary.hhmm(0))
        assertEquals("23:59", RuleSummary.hhmm(1439))
    }

    @Test
    fun everyConditionTypeHasALabel() {
        val labels = listOf(
            Condition.TimeWindow(0, 1, emptySet()),
            Condition.ScreenState(ScreenMode.OFF),
            Condition.ScreenState(ScreenMode.LOCKED),
            Condition.ScreenState(ScreenMode.UNLOCKED),
            Condition.FaceDown,
            Condition.Dnd(true), Condition.Dnd(false),
            Condition.RingerMode(0), Condition.RingerMode(1), Condition.RingerMode(2),
            Condition.BatteryUnder(20), Condition.BatteryAbove(80),
            Condition.Charging(true), Condition.Charging(false),
            Condition.BatterySaver,
            Condition.Headphones(true), Condition.Headphones(false),
            Condition.BtAudio(true), Condition.BtAudio(false),
            Condition.OnWifi,
            Condition.AppOpen(listOf("com.a")),
            Condition.ScreenTimeNoBreak(listOf("com.a"), 30, 1),
            Condition.TriggerPlaying, Condition.AppAsking,
        )
        labels.forEach { assertTrue(RuleSummary.conditionLabel(it).isNotBlank()) }
    }

    @Test
    fun summaryJoinsConditionsAndAction() {
        val rule = Rule("r1", "Night wind-down", true,
            conditions = listOf(
                Condition.TimeWindow(22 * 60, 7 * 60, setOf(1, 2, 3, 4, 5)),
                Condition.OnWifi),
            actions = listOf(RuleAction.KeepAlertsQuiet))
        assertEquals("22:00–07:00 · MON–FRI · WI-FI → KEEP ALERTS QUIET",
            RuleSummary.summary(rule))
    }

    @Test
    fun actionLabels() {
        assertEquals("MATRIX OFF", RuleSummary.actionLabel(RuleAction.MatrixOff))
        assertEquals("SHOW DESIGN rain", RuleSummary.actionLabel(RuleAction.ShowDesign("rain", false)))
        assertEquals("SHOW DESIGN rain (WHILE IT LASTS)",
            RuleSummary.actionLabel(RuleAction.ShowDesign("rain", true)))
        assertEquals("PRESET FRAME dawn", RuleSummary.actionLabel(RuleAction.PresetFrame("dawn")))
        assertEquals("KEEP ALERTS QUIET", RuleSummary.actionLabel(RuleAction.KeepAlertsQuiet))
        assertEquals("ACTION torch:toggle",
            RuleSummary.actionLabel(RuleAction.RunAction("torch:toggle")))
    }
}

/** Editor round-trip: every rule shape the editor can build survives the store codec. */
class RuleEditorRoundTripTest {

    private fun roundTrip(r: Rule): Rule? = RuleJson.decode(RuleJson.encode(r))

    private fun assertEqualsRules(expected: Rule, actual: Rule?) {
        assertEquals(expected, actual)
    }

    @Test
    fun defaultEditorRuleRoundTrips() {
        val r = Rule("r1", "Night wind-down", true,
            listOf(Condition.TimeWindow(1320, 420, setOf(1, 2, 3, 4, 5))),
            listOf(RuleAction.KeepAlertsQuiet))
        assertEqualsRules(r, roundTrip(r))
    }

    @Test
    fun everyConditionTypeRoundTrips() {
        val conds = listOf(
            Condition.TimeWindow(0, 1439, setOf(6, 7)),
            Condition.TimeWindow(120, 120, emptySet()),
            Condition.ScreenState(ScreenMode.OFF),
            Condition.ScreenState(ScreenMode.LOCKED),
            Condition.ScreenState(ScreenMode.UNLOCKED),
            Condition.FaceDown,
            Condition.Dnd(false),
            Condition.RingerMode(1),
            Condition.BatteryUnder(15),
            Condition.BatteryAbove(90),
            Condition.Charging(false),
            Condition.BatterySaver,
            Condition.Headphones(false),
            Condition.BtAudio(true),
            Condition.OnWifi,
            Condition.AppOpen(listOf("com.a", "com.b")),
            Condition.ScreenTimeNoBreak(listOf("com.a"), 45, 2),
            Condition.TriggerPlaying,
            Condition.AppAsking)
        conds.forEach { c ->
            val r = Rule("r", "n", true, listOf(c), listOf(RuleAction.MatrixOff))
            assertEqualsRules(r, roundTrip(r))
        }
    }

    @Test
    fun everyActionTypeRoundTrips() {
        val actions = listOf(
            RuleAction.ShowDesign("rain", true),
            RuleAction.PresetFrame("dawn"),
            RuleAction.MatrixOff,
            RuleAction.RunAction("torch:toggle"),
            RuleAction.KeepAlertsQuiet)
        actions.forEach { a ->
            val r = Rule("r", "n", false, listOf(Condition.OnWifi), listOf(a))
            assertEqualsRules(r, roundTrip(r))
        }
    }

    @Test
    fun savedRuleSurvivesStoreLines() {
        val a = Rule("r1", "A", true, listOf(Condition.OnWifi), listOf(RuleAction.MatrixOff))
        val b = Rule("r2", "B \"quoted\"", false,
            listOf(Condition.TimeWindow(60, 120, setOf(3))),
            listOf(RuleAction.RunAction("dnd:on")))
        val text = RuleStore.encodeAll(listOf(a, b))
        assertEquals(listOf(a, b), RuleStore.decodeAll(text))
    }

    @Test
    fun invalidEditorShapesAreRejectedByValidate() {
        assertNotNull(Rules.validate(Rule("r", "n", true, emptyList(),
            listOf(RuleAction.MatrixOff)))) // 0 conditions -> rejected (non-null reason)
        assertTrue(Rules.validate(Rule("r", "n", true,
            listOf(Condition.OnWifi), emptyList())) != null) // no action -> rejected
    }
}
