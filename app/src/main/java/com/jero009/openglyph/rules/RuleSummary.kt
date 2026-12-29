package com.jero009.openglyph.rules

/**
 * WP-B3 UI helper (pure, Android-free so plain JVM tests cover it): the one-line
 * condition -> action summary shown on the rules list rows, per the approved b3-rules
 * mockup ("22:00–07:00 · MON–FRI → Keep alerts quiet"). Built from the parsed rule
 * JSON, never hardcoded per rule. Tokens are fixed English (the app is English-only).
 */
object RuleSummary {

    private val DAY_NAMES = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")

    /** ISO day numbers (1..7), ascending, compressed into "MON–FRI · SAT, SUN" style runs. */
    fun daysLabel(days: Set<Int>): String {
        if (days.isEmpty()) return ""
        val sorted = days.filter { it in 1..7 }.distinct().sorted()
        if (sorted.isEmpty()) return ""
        val parts = ArrayList<String>()
        var runStart = sorted[0]
        var prev = sorted[0]
        for (d in sorted.drop(1)) {
            if (d == prev + 1) { prev = d; continue }
            parts.add(runLabel(runStart, prev)); runStart = d; prev = d
        }
        parts.add(runLabel(runStart, prev))
        return parts.joinToString(", ")
    }

    private fun runLabel(a: Int, b: Int): String =
        if (a == b) DAY_NAMES[a - 1] else DAY_NAMES[a - 1] + "–" + DAY_NAMES[b - 1]

    fun hhmm(min: Int): String {
        val m = min.coerceIn(0, 1439)
        return "%02d:%02d".format(m / 60, m % 60)
    }

    fun conditionLabel(c: Condition): String = when (c) {
        is Condition.TimeWindow -> buildString {
            append(hhmm(c.startMin)); append("–"); append(hhmm(c.endMin))
            val d = daysLabel(c.days)
            if (d.isNotEmpty()) { append(" · "); append(d) }
        }
        is Condition.ScreenState -> when (c.mode) {
            ScreenMode.OFF -> "SCREEN OFF"
            ScreenMode.LOCKED -> "SCREEN LOCKED"
            ScreenMode.UNLOCKED -> "SCREEN UNLOCKED"
        }
        is Condition.FaceDown -> "FACE DOWN"
        is Condition.Dnd -> if (c.on) "DND ON" else "DND OFF"
        is Condition.RingerMode -> when (c.mode) {
            1 -> "RINGER VIBRATE"
            2 -> "RINGER SILENT"
            else -> "RINGER NORMAL"
        }
        is Condition.BatteryUnder -> "BATTERY < ${c.pct}%"
        is Condition.BatteryAbove -> "BATTERY > ${c.pct}%"
        is Condition.Charging -> if (c.yes) "CHARGING" else "NOT CHARGING"
        is Condition.BatterySaver -> "BATTERY SAVER"
        is Condition.Headphones -> if (c.connected) "HEADPHONES" else "NO HEADPHONES"
        is Condition.BtAudio -> if (c.connected) "BT AUDIO" else "NO BT AUDIO"
        is Condition.OnWifi -> "WI-FI"
        is Condition.AppOpen -> "APP " + c.packages.joinToString(",")
        is Condition.ScreenTimeNoBreak ->
            "SCREEN TIME ${c.minMinutes} MIN" + (c.packages.takeIf { it.isNotEmpty() }
                ?.joinToString(",", " ", "") { it } ?: "")
        is Condition.TriggerPlaying -> "TRIGGER PLAYING"
        is Condition.AppAsking -> "APP ASKING"
    }

    fun actionLabel(a: RuleAction): String = when (a) {
        is RuleAction.ShowDesign ->
            "SHOW DESIGN " + a.name + if (a.whileItLasts) " (WHILE IT LASTS)" else ""
        is RuleAction.PresetFrame -> "PRESET FRAME " + a.name
        is RuleAction.MatrixOff -> "MATRIX OFF"
        is RuleAction.RunAction -> "ACTION " + a.action
        is RuleAction.KeepAlertsQuiet -> "KEEP ALERTS QUIET"
    }

    /** "cond · cond → action"; empty conditions collapse to just the action. */
    fun summary(rule: Rule): String {
        val conds = rule.conditions.joinToString(" · ") { conditionLabel(it) }
        val acts = rule.actions.joinToString(" | ") { actionLabel(it) }
        return if (conds.isEmpty()) "→ " + acts else "$conds → $acts"
    }
}
