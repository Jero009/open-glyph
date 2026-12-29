package com.jero009.openglyph.gestures

import android.content.Context

/** WP-B5: gesture persisted settings, on the shared 'open_glyph' prefs under wp:b5_ keys.
 *  The master switch is deliberately NOT here: it is the real tool key `tool_gestures`
 *  (Settings.toolEnabled(ctx, "gestures")), so Settings.anyToolEnabled keeps TriggerService
 *  alive with gestures alone - zero TriggerService edits. */
object GestureStore {
    private fun p(ctx: Context) = ctx.getSharedPreferences("open_glyph", Context.MODE_PRIVATE)

    /** Sensitivity: "firm" | "medium" | "gentle" (Sensitivity.of falls back to MEDIUM). */
    fun sensitivityRaw(ctx: Context): String =
        p(ctx).getString("wp:b5_sensitivity", "medium") ?: "medium"
    fun setSensitivityRaw(ctx: Context, raw: String) =
        p(ctx).edit().putString("wp:b5_sensitivity", raw).apply()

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

    /** Per-event B2 action binding; unset events use the Museum parity default (media:next). */
    fun binding(ctx: Context, event: GestureEvent): String =
        p(ctx).getString("wp:b5_bind_${event.key}", null) ?: GestureEngine.defaultBinding(event)
    fun setBinding(ctx: Context, event: GestureEvent, action: String?) {
        val e = p(ctx).edit()
        if (action == null) e.remove("wp:b5_bind_${event.key}") else e.putString("wp:b5_bind_${event.key}", action)
        e.apply()
    }
}
