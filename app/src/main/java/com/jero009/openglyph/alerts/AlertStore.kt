package com.jero009.openglyph.alerts

import android.content.Context
import com.jero009.openglyph.data.Settings

/**
 * WP-B4a persistence: EVERY persisted alert value lives here, on the existing "open_glyph"
 * SharedPreferences file, every key prefixed `alert_`. Exception: the master switch is
 * `Settings.toolEnabled(ctx, TOOL_ID_ALERTS)` (stored as tool_alerts, so the existing
 * anyToolEnabled D9 keep-alive starts TriggerService with alerts alone).
 */
object AlertStore {

    /** Master switch id: stored as tool_alerts; no Settings edit needed. */
    const val TOOL_ID_ALERTS = "alerts"

    private fun p(ctx: Context) = ctx.getSharedPreferences("open_glyph", Context.MODE_PRIVATE)

    /** Match rules store ([AlertRules.encode] format), read by the legacy B4a path. Audit
     *  Task 13a FALLBACK: the legacy blob has no mechanical B4b conversion when
     *  `alert_glyph_ref` is blank (the default) - the legacy path renders the built-in default
     *  pulse, while an imported B4b GLYPH rule with a blank ref would post nothing and
     *  silently swallow every matching notification. Per the plan's decision rule the read
     *  path STAYS and only the dead writer was removed (zero call sites). */
    fun rules(ctx: Context): AlertRules = AlertMatcher.decodeRules(p(ctx).getString("alert_rules", null))

    /** Glyph source: "custom:<glyphId>" reference into the shared custom store; "" = default pulse. */
    fun glyphRef(ctx: Context): String = p(ctx).getString("alert_glyph_ref", "") ?: ""
    fun setGlyphRef(ctx: Context, ref: String) = p(ctx).edit().putString("alert_glyph_ref", ref).apply()

    /** Duration mode: "SECONDS" | "LOOPS" | "UNTIL_DISMISS" | "UNTIL_UNLOCK". */
    fun durationModeRaw(ctx: Context): String = p(ctx).getString("alert_duration_mode", "SECONDS") ?: "SECONDS"
    fun setDurationModeRaw(ctx: Context, raw: String) = p(ctx).edit().putString("alert_duration_mode", raw).apply()

    /** Seconds window, clamped on both the write and read path. */
    fun seconds(ctx: Context): Int = p(ctx).getInt("alert_seconds", 5).coerceIn(1, 60)
    fun setSeconds(ctx: Context, s: Int) = p(ctx).edit().putInt("alert_seconds", s.coerceIn(1, 60)).apply()

    /** Loop count, clamped on both the write and read path. */
    fun loops(ctx: Context): Int = p(ctx).getInt("alert_loops", 1).coerceIn(1, 30)
    fun setLoops(ctx: Context, n: Int) = p(ctx).edit().putInt("alert_loops", n.coerceIn(1, 30)).apply()

    /** Stays-dark while in use (interactive AND unlocked); default on. */
    fun staysDarkInUse(ctx: Context): Boolean = p(ctx).getBoolean("alert_stays_dark_in_use", true)
    fun setStaysDarkInUse(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("alert_stays_dark_in_use", on).apply()

    /** Stays-dark during DND; default on. */
    fun staysDarkDnd(ctx: Context): Boolean = p(ctx).getBoolean("alert_stays_dark_dnd", true)
    fun setStaysDarkDnd(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("alert_stays_dark_dnd", on).apply()

    /** "Keep alerts quiet": silences normal alerts; essential alerts are never silenced. */
    fun keepQuiet(ctx: Context): Boolean = p(ctx).getBoolean("alert_keep_quiet", false)
    fun setKeepQuiet(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("alert_keep_quiet", on).apply()

    /** Battery saver: play a few loops then rest on the picked frame. */
    fun batterySaver(ctx: Context): Boolean = p(ctx).getBoolean("alert_battery_saver", false)
    fun setBatterySaver(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("alert_battery_saver", on).apply()

    fun saverLoops(ctx: Context): Int = p(ctx).getInt("alert_saver_loops", 3).coerceIn(1, 30)
    fun setSaverLoops(ctx: Context, n: Int) = p(ctx).edit().putInt("alert_saver_loops", n.coerceIn(1, 30)).apply()

    fun saverRestFrame(ctx: Context): Int = p(ctx).getInt("alert_saver_frame", 0).coerceIn(0, 48)
    fun setSaverRestFrame(ctx: Context, n: Int) = p(ctx).edit().putInt("alert_saver_frame", n.coerceIn(0, 48)).apply()
}
