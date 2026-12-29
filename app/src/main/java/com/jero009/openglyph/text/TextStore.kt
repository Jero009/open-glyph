package com.jero009.openglyph.text

import android.content.Context

// wp:b6m2-text
// Pure mapping helpers for the text tool screen (JVM tested) + the tool's own store.
// Store follows the RuleStore pattern: the tool's OWN keys on the shared 'open_glyph'
// SharedPreferences, all prefixed wp:b6m2_ (nothing new in data/Settings.kt).

/**
 * Dots/second for a 1..5 speed level: Scroll.kt's offset is tMs*speed/1000 dots, so the
 * level feeds the scroll speed parameter directly through this mapping (2..10 dots/s on
 * the 13x13 window, matching the mockup's five discrete ticks with SLOW/FAST ends).
 */
fun speedDotsPerSec(level: Int): Int = level.coerceIn(1, 5) * 2

/** Frame interval for the preview/push loop at a speed level (2..10 FPS, like the mockup's MARQUEE line). */
fun previewTickMs(level: Int): Long = 1000L / speedDotsPerSec(level)

/**
 * Marquee-vs-scroll path decision: the SDK marquee animator (GlyphMatrixFrameWithMarquee,
 * pinned from the AAR - see MatrixController) scrolls a text band horizontally, in one
 * direction only. That is exactly ScrollDir.L (the classic right-to-left marquee); R, U
 * and D fall back to the M1 Scroll compositing. App mode ALWAYS uses the M1 scroll path.
 */
fun usesSdkMarquee(dir: ScrollDir): Boolean = dir == ScrollDir.L

/** The 4-way segmented order on the screen: L→R, R→L, T→B, B→T (mockup order). */
val DIR_OPTIONS = listOf(ScrollDir.L, ScrollDir.R, ScrollDir.U, ScrollDir.D)

fun dirFor(optionIndex: Int): ScrollDir = DIR_OPTIONS[optionIndex.coerceIn(0, 3)]

fun dirOptionIndex(dir: ScrollDir): Int = DIR_OPTIONS.indexOf(dir).coerceAtLeast(0)

/** Characters the M1 budget sees AFTER dynamic substitution (the counter's number). */
fun substitutedCount(template: String, sender: String, batteryPercent: Int, time: String): Int =
    substitute(template, sender, batteryPercent, time)?.length ?: 0

/** True when the substituted text would exceed the M1 static cap - the field rejects it. */
fun overBudget(template: String, sender: String, batteryPercent: Int, time: String): Boolean =
    substitutedCount(template, sender, batteryPercent, time) > MAX_STATIC_CHARS

/** Text tool persistence on the 'open_glyph' prefs, own wp:b6m2_ keys. */
object TextStore {
    private const val KEY_TEXT = "wp:b6m2_text_text"
    private const val KEY_FONT_DOT = "wp:b6m2_text_font_dot"   // false = PIXEL, true = DOT
    private const val KEY_DIR = "wp:b6m2_text_dir"             // ScrollDir name
    private const val KEY_SPEED = "wp:b6m2_text_speed"         // 1..5
    private const val KEY_ENABLED = "wp:b6m2_text_enabled"

    private fun p(ctx: Context) = ctx.getSharedPreferences("open_glyph", Context.MODE_PRIVATE)

    fun text(ctx: Context): String = p(ctx).getString(KEY_TEXT, "") ?: ""

    fun setText(ctx: Context, v: String) = p(ctx).edit().putString(KEY_TEXT, v).apply()

    fun fontIsDot(ctx: Context): Boolean = p(ctx).getBoolean(KEY_FONT_DOT, true)

    fun setFontIsDot(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean(KEY_FONT_DOT, v).apply()

    fun dir(ctx: Context): ScrollDir =
        runCatching { ScrollDir.valueOf(p(ctx).getString(KEY_DIR, null) ?: "L") }.getOrDefault(ScrollDir.L)

    fun setDir(ctx: Context, v: ScrollDir) = p(ctx).edit().putString(KEY_DIR, v.name).apply()

    fun speed(ctx: Context): Int = p(ctx).getInt(KEY_SPEED, 3).coerceIn(1, 5)

    fun setSpeed(ctx: Context, v: Int) = p(ctx).edit().putInt(KEY_SPEED, v.coerceIn(1, 5)).apply()

    fun enabled(ctx: Context): Boolean = p(ctx).getBoolean(KEY_ENABLED, false)

    fun setEnabled(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean(KEY_ENABLED, v).apply()
}
// /wp:b6m2-text
