package com.jero009.openglyph.beat

import android.content.Context

// wp:b9-beat
/**
 * WP-B9 beat persistence on the shared 'open_glyph' SharedPreferences under wp:b9_-prefixed
 * keys (same pattern as LyricsStore / RuleStore - nothing new in the main store schema).
 * Holds the rule lines ([BeatRules] codec), the pause hold, beat's OWN tool-path low-battery
 * floor (5..100, default 15 - deliberately NOT the A8 toy floor's key) and the beat-sync
 * switch (default OFF).
 */
object BeatStore {
    private const val KEY_RULES = "wp:b9_rules"
    private const val KEY_PAUSE_HOLD = "wp:b9_pause_hold_ms"
    private const val KEY_LOW_BATTERY = "wp:b9_low_battery"
    private const val KEY_SYNC = "wp:b9_sync"

    /** Beat's own stop_on_low_battery bounds for the tool path. */
    const val LOW_BATTERY_MIN = 5
    const val LOW_BATTERY_MAX = 100
    const val LOW_BATTERY_DEFAULT = 15

    private fun p(ctx: Context) = ctx.getSharedPreferences("open_glyph", Context.MODE_PRIVATE)

    // ---- rules ----

    fun rules(ctx: Context): List<BeatRule> = BeatRules.decodeAll(p(ctx).getString(KEY_RULES, null))

    fun saveRules(ctx: Context, rules: List<BeatRule>) =
        p(ctx).edit().putString(KEY_RULES, BeatRules.encodeAll(rules)).apply()

    fun upsertRule(ctx: Context, rule: BeatRule) = saveRules(ctx, BeatRules.upsert(rules(ctx), rule))

    fun deleteRule(ctx: Context, id: String) = saveRules(ctx, BeatRules.without(rules(ctx), id))

    // ---- pause hold ----

    fun pauseHoldMs(ctx: Context): Long = beatPauseHoldClamped(p(ctx).getLong(KEY_PAUSE_HOLD, BEAT_PAUSE_HOLD_DEFAULT_MS))

    fun setPauseHoldMs(ctx: Context, ms: Long) =
        p(ctx).edit().putLong(KEY_PAUSE_HOLD, beatPauseHoldClamped(ms)).apply()

    // ---- low-battery floor (tool path) ----

    fun lowBatteryFloor(ctx: Context): Int =
        p(ctx).getInt(KEY_LOW_BATTERY, LOW_BATTERY_DEFAULT).coerceIn(LOW_BATTERY_MIN, LOW_BATTERY_MAX)

    fun setLowBatteryFloor(ctx: Context, v: Int) =
        p(ctx).edit().putInt(KEY_LOW_BATTERY, v.coerceIn(LOW_BATTERY_MIN, LOW_BATTERY_MAX)).apply()

    // ---- beat sync (default OFF) ----

    fun syncEnabled(ctx: Context): Boolean = p(ctx).getBoolean(KEY_SYNC, false)

    fun setSyncEnabled(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean(KEY_SYNC, on).apply()
}
// /wp:b9-beat
