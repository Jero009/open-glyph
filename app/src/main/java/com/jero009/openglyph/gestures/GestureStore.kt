package com.jero009.openglyph.gestures

import android.content.Context

/** WP-B5: gesture persisted settings, on the shared 'open_glyph' prefs under wp:b5_ keys.
 *  The master switch is deliberately NOT here: it is the real tool key `tool_gestures`
 *  (Settings.toolEnabled(ctx, "gestures")), so Settings.anyToolEnabled keeps TriggerService
 *  alive with gestures alone - zero TriggerService edits. */
object GestureStore {
    private fun p(ctx: Context) = ctx.getSharedPreferences("open_glyph", Context.MODE_PRIVATE)

    /** Sensitivity: "firm" | "medium" | "gentle" (Sensitivity.of falls back to MEDIUM).
     *  Audit Task 3: this is the ONE stored sensitivity (`shake_sensitivity`, shared with
     *  the charging pack picker and the games player via Games.gameShakeThreshold); the old
     *  gestures-only `wp:b5_sensitivity` key migrates forward (migrateSensitivity). */
    fun sensitivityRaw(ctx: Context): String =
        p(ctx).getString("shake_sensitivity", "medium") ?: "medium"
    fun setSensitivityRaw(ctx: Context, raw: String) =
        p(ctx).edit().putString("shake_sensitivity", raw).apply()

    /** One-time migration (audit Task 3): the gestures page used to store `wp:b5_sensitivity`;
     *  `shake_sensitivity` is canonical. Runs at GestureControls composition start (the only
     *  gestures-page writer path). b5 present + shake absent -> copy forward; both present ->
     *  the shared key wins; b5 is removed whenever it existed. */
    fun migrateSensitivity(ctx: Context) {
        val prefs = p(ctx)
        val b5 = prefs.getString("wp:b5_sensitivity", null) ?: return
        val target = migratedSensitivity(b5, prefs.getString("shake_sensitivity", null))
        val e = prefs.edit()
        if (target != null) e.putString("shake_sensitivity", target)
        e.remove("wp:b5_sensitivity")
        e.apply()
    }

    /** Optional short vibration when a gesture fires. */
    fun vibrate(ctx: Context): Boolean = p(ctx).getBoolean("wp:b5_vibrate", false)
    fun setVibrate(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("wp:b5_vibrate", on).apply()

    /** Museum parity relaxation: arm gestures even with the screen on. */
    fun withScreenOn(ctx: Context): Boolean = p(ctx).getBoolean("wp:b5_screen_on", false)
    fun setWithScreenOn(ctx: Context, on: Boolean) =
        p(ctx).edit().putBoolean("wp:b5_screen_on", on).apply()

    /** A10 optional CSV debug file behind this toggle (file lands in ctx.cacheDir). */
    fun debugCsv(ctx: Context): Boolean = p(ctx).getBoolean("wp:b5_debug_csv", false)
    fun setDebugCsv(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("wp:b5_debug_csv", on).apply()

    /** Per-event B2 action binding; unset (blank) events fire nothing (audit Task 4:
     *  defaults are UNSET; Museum parity media:next is an explicit bind). */
    fun binding(ctx: Context, event: GestureEvent): String =
        p(ctx).getString("wp:b5_bind_${event.key}", null) ?: GestureEngine.defaultBinding(event)
    fun setBinding(ctx: Context, event: GestureEvent, action: String?) {
        val e = p(ctx).edit()
        if (action == null) e.remove("wp:b5_bind_${event.key}") else e.putString("wp:b5_bind_${event.key}", action)
        e.apply()
    }
}

/** Pure migration decision (JVM tested): null = keep the current `shake_sensitivity`;
 *  otherwise the value to copy forward. b5 present + shake absent -> copy; both present ->
 *  the shared key wins. Deterministic in both directions, no silent drop. */
fun migratedSensitivity(b5: String?, shake: String?): String? = when {
    b5 == null -> null
    shake == null -> b5
    else -> null
}
