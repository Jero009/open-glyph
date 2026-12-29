package com.jero009.openglyph.rules

import android.content.Context

/**
 * WP-B3 rule persistence: JSON LINES (one rule per line) on the worker's own key
 * `wp:b3_rules` of the shared 'open_glyph' SharedPreferences (same store as the rest of
 * the app). Corrupt lines are skipped, never crash. The keep-alerts-quiet and preset-frame
 * flags live here too (wp:b3_alerts_quiet / wp:b3_preset_frame; the frame flag is consumed
 * by WP-B10 later).
 */
object RuleStore {

    private const val KEY = "wp:b3_rules"
    private const val KEY_QUIET = "wp:b3_alerts_quiet"
    private const val KEY_FRAME = "wp:b3_preset_frame"

    private fun p(ctx: Context) = ctx.getSharedPreferences("open_glyph", Context.MODE_PRIVATE)

    // ---- pure line-codec ops (JVM tested; no Context involved) ----

    fun encodeAll(rules: List<Rule>): String = RuleJson.encodeAll(rules)
    fun decodeAll(text: String?): List<Rule> = RuleJson.decodeAll(text)

    fun list(ctx: Context): List<Rule> = decodeAll(p(ctx).getString(KEY, null))

    fun save(ctx: Context, rules: List<Rule>) =
        p(ctx).edit().putString(KEY, RuleJson.encodeAll(rules)).apply()

    fun upsert(ctx: Context, rule: Rule) {
        val cur = list(ctx).toMutableList()
        val i = cur.indexOfFirst { it.id == rule.id }
        if (i < 0) cur.add(rule) else cur[i] = rule
        save(ctx, cur)
    }

    fun delete(ctx: Context, id: String) = save(ctx, list(ctx).filterNot { it.id == id })

    // ---- keep-alerts-quiet flag (read by the guarded Alerts.onPosted line) ----

    fun alertsQuiet(ctx: Context): Boolean = p(ctx).getBoolean(KEY_QUIET, false)

    fun setAlertsQuiet(ctx: Context, on: Boolean) {
        if (alertsQuiet(ctx) != on) p(ctx).edit().putBoolean(KEY_QUIET, on).apply()
    }

    // ---- preset frame flag (STORED ONLY; consumed by WP-B10) ----

    /** The frame name an enabled matching rule put up, or "" when none. */
    fun presetFrame(ctx: Context): String = p(ctx).getString(KEY_FRAME, "") ?: ""

    fun setPresetFrame(ctx: Context, name: String) {
        if (presetFrame(ctx) != name) p(ctx).edit().putString(KEY_FRAME, name).apply()
    }
}
