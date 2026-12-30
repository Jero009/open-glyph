package com.jero009.openglyph.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-B3 pure engine tests: per-condition predicates over an injected snapshot, 1..6 AND
 * semantics, >6 rejected, midnight-wrap time window (same shape as Settings.isNight), days set.
 */
class RuleEngineTest {

    // snapshot builder helper (explicit, no magic)
    private fun s(
        nowMin: Int = 720, day: Int = 3,
        screenOff: Boolean = false, locked: Boolean = false,
        faceDown: Boolean = false, dnd: Boolean = false, ringer: Int = 0,
        batteryPct: Int = 50, charging: Boolean = false, saver: Boolean = false,
        headphones: Boolean = false, bt: Boolean = false, wifi: Boolean = false,
        appOpen: Set<String> = emptySet(),
        usage: List<UsageEvent> = emptyList(), usageNowMs: Long = 0L,
        triggerPlaying: Boolean = false, appAsking: Boolean = false,
    ) = RuleSnapshot(
        nowMin = nowMin, dayOfWeek = day, screenOff = screenOff, keyguardLocked = locked,
        faceDown = faceDown, dndOn = dnd, ringerMode = ringer, batteryPct = batteryPct,
        charging = charging, batterySaver = saver, headphones = headphones, btAudio = bt,
        wifi = wifi, appOpen = appOpen, usage = usage, usageNowMs = usageNowMs,
        triggerPlaying = triggerPlaying, appAsking = appAsking,
    )

    private fun cond(c: Condition, snap: RuleSnapshot) = Rules.conditionMatches(c, snap)

    // ---- per-condition predicates ----

    @Test fun timeWindowStraight() {
        val c = Condition.TimeWindow(600, 700, setOf())
        assertTrue(cond(c, s(nowMin = 650)))
        assertFalse(cond(c, s(nowMin = 599)))
        assertFalse(cond(c, s(nowMin = 700)))
    }

    @Test fun timeWindowMidnightWrap_likeIsNight() {
        // 22:00-07:00 matches 23:00, 00:30 and 06:59, not 07:00 nor 21:59
        val c = Condition.TimeWindow(22 * 60, 7 * 60, setOf())
        assertTrue(cond(c, s(nowMin = 23 * 60)))
        assertTrue(cond(c, s(nowMin = 30)))
        assertTrue(cond(c, s(nowMin = 7 * 60 - 1)))
        assertFalse(cond(c, s(nowMin = 7 * 60)))
        assertFalse(cond(c, s(nowMin = 21 * 60 + 59)))
    }

    @Test fun timeWindowStartEqualsEnd_neverMatches() {
        assertFalse(cond(Condition.TimeWindow(600, 600, setOf()), s(nowMin = 600)))
    }

    @Test fun timeWindowDaysSet() {
        val c = Condition.TimeWindow(0, 1440 - 1, setOf(1, 2, 3, 4, 5)) // MON..FRI, nearly all day
        assertTrue(cond(c, s(day = 3)))
        assertFalse(cond(c, s(day = 6)))
        assertFalse(cond(c, s(day = 7)))
    }

    @Test fun timeWindowEmptyDays_everyDay() {
        val c = Condition.TimeWindow(0, 1439, setOf())
        assertTrue(cond(c, s(day = 6)))
        assertTrue(cond(c, s(day = 7)))
    }

    @Test fun screenState() {
        assertTrue(cond(Condition.ScreenState(ScreenMode.OFF), s(screenOff = true)))
        assertFalse(cond(Condition.ScreenState(ScreenMode.OFF), s(screenOff = false, locked = true)))
        assertTrue(cond(Condition.ScreenState(ScreenMode.LOCKED), s(screenOff = false, locked = true)))
        assertTrue(cond(Condition.ScreenState(ScreenMode.UNLOCKED), s(screenOff = false, locked = false)))
    }

    @Test fun faceDown() {
        assertTrue(cond(Condition.FaceDown, s(faceDown = true)))
        assertFalse(cond(Condition.FaceDown, s()))
    }

    @Test fun dnd() {
        assertTrue(cond(Condition.Dnd(on = true), s(dnd = true)))
        assertTrue(cond(Condition.Dnd(on = false), s(dnd = false)))
        assertFalse(cond(Condition.Dnd(on = true), s()))
    }

    @Test fun ringerMode() {
        assertTrue(cond(Condition.RingerMode(1), s(ringer = 1)))
        assertFalse(cond(Condition.RingerMode(1), s(ringer = 0)))
        assertTrue(cond(Condition.RingerMode(2), s(ringer = 2)))
    }

    @Test fun batteryUnderAndAbove() {
        assertTrue(cond(Condition.BatteryUnder(20), s(batteryPct = 19)))
        assertFalse(cond(Condition.BatteryUnder(20), s(batteryPct = 20)))
        assertTrue(cond(Condition.BatteryAbove(80), s(batteryPct = 81)))
        assertFalse(cond(Condition.BatteryAbove(80), s(batteryPct = 80)))
    }

    @Test fun chargingAndNotCharging() {
        assertTrue(cond(Condition.Charging(yes = true), s(charging = true)))
        assertTrue(cond(Condition.Charging(yes = false), s(charging = false)))
        assertFalse(cond(Condition.Charging(yes = true), s()))
    }

    @Test fun batterySaverHeadphonesBtWifi() {
        assertTrue(cond(Condition.BatterySaver, s(saver = true)))
        assertTrue(cond(Condition.Headphones(connected = true), s(headphones = true)))
        assertTrue(cond(Condition.Headphones(connected = false), s()))
        assertTrue(cond(Condition.BtAudio(connected = true), s(bt = true)))
        assertTrue(cond(Condition.OnWifi, s(wifi = true)))
        assertFalse(cond(Condition.OnWifi, s()))
    }

    @Test fun appOpen_takesPackageList() {
        val c = Condition.AppOpen(listOf("com.a", "com.b"))
        assertTrue(cond(c, s(appOpen = setOf("com.b"))))
        assertTrue(cond(c, s(appOpen = setOf("com.x", "com.a"))))
        assertFalse(cond(c, s(appOpen = setOf("com.c"))))
        assertFalse(cond(c, s()))
    }

    @Test fun triggerPlaying_and_appAsking() {
        assertTrue(cond(Condition.TriggerPlaying, s(triggerPlaying = true)))
        assertTrue(cond(Condition.AppAsking, s(appAsking = true)))
        assertFalse(cond(Condition.AppAsking, s(triggerPlaying = true)))
    }

    @Test fun screenTimeNoBreak_usesUsageSession() {
        // one open 40-minute session of com.a ending "now"
        val now = 100L * 60 * 1000
        val ev = listOf(UsageEvent("com.a", UsageSession.RESUMED, now - 40 * 60_000))
        val c = Condition.ScreenTimeNoBreak(listOf("com.a"), minMinutes = 30, breakGapMinutes = 5)
        assertTrue(cond(c, s(usage = ev, usageNowMs = now)))
        assertFalse(cond(Condition.ScreenTimeNoBreak(listOf("com.b"), 30, 5), s(usage = ev, usageNowMs = now)))
    }

    // ---- AND semantics and validation ----

    private fun rule(vararg cs: Condition) =
        Rule(id = "r1", name = "n", enabled = true, conditions = cs.toList(), actions = listOf(RuleAction.MatrixOff))

    @Test fun andSemantics_allMustMatch() {
        val r = rule(Condition.OnWifi, Condition.Charging(yes = true))
        assertTrue(Rules.ruleMatches(r, s(wifi = true, charging = true)))
        assertFalse(Rules.ruleMatches(r, s(wifi = true, charging = false)))
        assertFalse(Rules.ruleMatches(r, s(wifi = false, charging = true)))
    }

    @Test fun sixConditions_ok_seven_rejected() {
        val six = listOf(
            Condition.OnWifi, Condition.Charging(true), Condition.BatterySaver,
            Condition.FaceDown, Condition.OnWifi, Condition.OnWifi)
        assertNull(Rules.validate(rule(*six.toTypedArray())))
        val seven = six + Condition.OnWifi
        assertTrue(Rules.validate(rule(*seven.toTypedArray())) != null)
    }

    @Test fun zeroConditions_rejected_emptyActions_rejected() {
        assertTrue(Rules.validate(rule()) != null)
        assertTrue(Rules.validate(Rule("r", "n", true, listOf(Condition.OnWifi), emptyList())) != null)
    }

    @Test fun disabledRule_neverMatches() {
        val r = Rule("r", "n", enabled = false, conditions = listOf(Condition.OnWifi), actions = listOf(RuleAction.MatrixOff))
        assertFalse(Rules.ruleMatches(r, s(wifi = true)))
    }

    @Test fun conditionCountBounds() {
        assertTrue(Rules.validConditionCount(1))
        assertTrue(Rules.validConditionCount(6))
        assertFalse(Rules.validConditionCount(0))
        assertFalse(Rules.validConditionCount(7))
    }

    // ---- keep-alerts-quiet pure helper (used by the guarded Alerts.onPosted line) ----

    @Test fun suppressNormal_onlyWhileQuietActive_andOnlyNormalTier() {
        assertTrue(Rules.suppressNormal(quietActive = true, essential = false))
        assertFalse(Rules.suppressNormal(quietActive = true, essential = true))
        assertFalse(Rules.suppressNormal(quietActive = false, essential = false))
    }

    @Test fun quietOrCombines() {
        assertEquals(false, Rules.quietOr(false, false))
        assertEquals(true,  Rules.quietOr(true,  false))
        assertEquals(true,  Rules.quietOr(false, true))
        assertEquals(true,  Rules.quietOr(true,  true))
    }

    // ---- JSON lines round-trip ----

    @Test fun jsonRoundTrip_fullRule() {
        val r = Rule(
            id = "abc", name = "Night wind-down", enabled = false,
            conditions = listOf(
                Condition.TimeWindow(1320, 420, setOf(1, 2, 3, 4, 5)),
                Condition.ScreenState(ScreenMode.UNLOCKED),
                Condition.FaceDown, Condition.Dnd(true), Condition.RingerMode(2),
                Condition.BatteryUnder(15)),
            actions = listOf(
                RuleAction.ShowDesign("Rain", whileItLasts = true),
                RuleAction.PresetFrame("aod:star"),
                RuleAction.MatrixOff,
                RuleAction.RunAction("torch:on"),
                RuleAction.KeepAlertsQuiet),
        )
        assertEquals(r, RuleJson.decode(RuleJson.encode(r)))
    }

    @Test fun jsonRoundTrip_stringEscapes() {
        val r = Rule("i\"d\\1", "na|me\nx", true,
            listOf(Condition.AppOpen(listOf("com.\"a\\b"))),
            listOf(RuleAction.ShowDesign("de\"sign", false)))
        assertEquals(r, RuleJson.decode(RuleJson.encode(r)))
    }

    @Test fun jsonDecode_corruptLineNull() {
        assertNull(RuleJson.decode("not json at all"))
        assertNull(RuleJson.decode("{}"))
        assertNull(RuleJson.decode(RuleJson.encode(Rule("x", "y", true, emptyList(), listOf(RuleAction.MatrixOff)))))
    }

    @Test fun jsonDecodeList_skipsCorruptLines() {
        val good = Rule("g", "n", true, listOf(Condition.OnWifi), listOf(RuleAction.MatrixOff))
        val text = "garbage\n" + RuleJson.encode(good) + "\n{}\n"
        assertEquals(listOf(good), RuleJson.decodeList(text))
    }

    @Test fun jsonUnknownConditionOrActionType_rejected() {
        // unknown condition type must not crash decode; the rule is dropped (corrupt line)
        val bad = """{"id":"i","name":"n","enabled":true,"conditions":[{"t":"zzz"}],"actions":[{"a":"off"}]}"""
        assertNull(RuleJson.decode(bad))
    }
}
