package com.jero009.openglyph.data

import android.content.Context
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.WHITE

enum class TriggerMode { FLASH, HOLD }
enum class VolumeStyle { BAR, RING, NUMBER, FILL }

class CustomGlyph(val id: String, val name: String, val frame: Frame)

/** Every user setting lives in one SharedPreferences file ("open_glyph"). Getters take a Context. */
object Settings {
    private fun p(ctx: Context) = ctx.getSharedPreferences("open_glyph", Context.MODE_PRIVATE)

    fun brightness(ctx: Context): Int = p(ctx).getInt("brightness", 200)
    fun setBrightness(ctx: Context, v: Int) = p(ctx).edit().putInt("brightness", v.coerceIn(20, 255)).apply()

    fun aodDesignId(ctx: Context): String = p(ctx).getString("aod_design", "classic")!!
    fun setAodDesignId(ctx: Context, id: String) = p(ctx).edit().putString("aod_design", id).apply()

    fun toolEnabled(ctx: Context, id: String): Boolean = p(ctx).getBoolean("tool_$id", false)
    fun setToolEnabled(ctx: Context, id: String, on: Boolean) = p(ctx).edit().putBoolean("tool_$id", on).apply()
    fun anyToolEnabled(ctx: Context): Boolean =
        p(ctx).all.filterKeys { it.startsWith("tool_") }.values.any { it as? Boolean == true }

    fun triggerMode(ctx: Context, id: String): TriggerMode =
        p(ctx).getString("trigger_mode_$id", "FLASH")!!.let { s -> TriggerMode.entries.firstOrNull { it.name == s } ?: TriggerMode.FLASH }
    fun setTriggerMode(ctx: Context, id: String, mode: TriggerMode) = p(ctx).edit().putString("trigger_mode_$id", mode.name).apply()

    /** "auto" = the built-in icon for the trigger; otherwise a custom glyph id. */
    fun triggerIcon(ctx: Context, id: String): String = p(ctx).getString("trigger_icon_$id", "auto")!!
    fun setTriggerIcon(ctx: Context, id: String, glyphId: String) = p(ctx).edit().putString("trigger_icon_$id", glyphId).apply()
    fun triggerInvert(ctx: Context, id: String): Boolean = p(ctx).getBoolean("trigger_invert_$id", false)
    fun setTriggerInvert(ctx: Context, id: String, on: Boolean) = p(ctx).edit().putBoolean("trigger_invert_$id", on).apply()

    fun volumeStyle(ctx: Context): VolumeStyle =
        p(ctx).getString("volume_style", "BAR")!!.let { s -> VolumeStyle.entries.firstOrNull { it.name == s } ?: VolumeStyle.BAR }
    fun setVolumeStyle(ctx: Context, style: VolumeStyle) = p(ctx).edit().putString("volume_style", style.name).apply()
    fun volumeSeconds(ctx: Context): Int = p(ctx).getInt("volume_seconds", 2)
    fun setVolumeSeconds(ctx: Context, s: Int) = p(ctx).edit().putInt("volume_seconds", s.coerceIn(1, 5)).apply()

    /** Download progress style; Ring is the default. */
    fun downloadStyle(ctx: Context): VolumeStyle =
        p(ctx).getString("download_style", "RING")!!.let { s -> VolumeStyle.entries.firstOrNull { it.name == s } ?: VolumeStyle.RING }
    fun setDownloadStyle(ctx: Context, style: VolumeStyle) = p(ctx).edit().putString("download_style", style.name).apply()

    /** Visualizer style: bars, eq, pulse, radial, wave. */
    fun visualizerStyle(ctx: Context): String = p(ctx).getString("visualizer_style", "bars")!!
    fun setVisualizerStyle(ctx: Context, style: String) = p(ctx).edit().putString("visualizer_style", style).apply()

    /** Pomodoro end sound, 1..7. */
    fun pomodoroSound(ctx: Context): Int = p(ctx).getInt("pomodoro_sound", 1).coerceIn(1, 7)
    fun setPomodoroSound(ctx: Context, n: Int) = p(ctx).edit().putInt("pomodoro_sound", n.coerceIn(1, 7)).apply()

    fun pomodoroWork(ctx: Context): Int = p(ctx).getInt("pomodoro_work", 25)
    fun pomodoroBreak(ctx: Context): Int = p(ctx).getInt("pomodoro_break", 5)
    fun setPomodoro(ctx: Context, work: Int, brk: Int) = p(ctx).edit().putInt("pomodoro_work", work.coerceIn(1, 120))
        .putInt("pomodoro_break", brk.coerceIn(1, 60)).apply()

    fun onboardingDone(ctx: Context): Boolean = p(ctx).getBoolean("onboarding_done", false)
    fun setOnboardingDone(ctx: Context) = p(ctx).edit().putBoolean("onboarding_done", true).apply()

    // Custom glyphs: one line per glyph "name|bits", bits = n*n chars of '0'/'1' for n = 13.
    private const val CUSTOMS = "custom_glyphs"

    fun customGlyphs(ctx: Context): List<CustomGlyph> = p(ctx).getString(CUSTOMS, "")!!
        .split('\n').filter { it.contains('|') }.map { line ->
            val (name, bits) = line.split('|', limit = 2)
            CustomGlyph("custom:$name", name, Frame(13 * 13) { if (bits.getOrNull(it) == '1') WHITE else 0 })
        }

    /** Names cannot break the "name|bits" store format: no '|', no line breaks, trimmed, at most 24 chars. */
    internal fun sanitizeGlyphName(name: String): String =
        name.replace(Regex("[|\r\n]"), "").trim().take(24)

    /** Adds or replaces (same name). The frame is thresholded at 50% and clipped to the circle. */
    fun addCustomGlyph(ctx: Context, name: String, frame: Frame) {
        val safe = sanitizeGlyphName(name)
        if (safe.isEmpty()) return
        val bits = buildString { for (i in 0 until 13 * 13) append(if (frame.getOrNull(i) ?: 0 > 127) '1' else '0') }
        val kept = customGlyphs(ctx).filter { it.name != safe }.joinToString("\n") { "${it.name}|${encode(it.frame)}" }
        val next = if (kept.isEmpty()) "$safe|$bits" else kept + "\n" + "$safe|$bits"
        p(ctx).edit().putString(CUSTOMS, next).apply()
    }

    fun deleteCustomGlyph(ctx: Context, id: String) {
        val kept = customGlyphs(ctx).filter { it.id != id }.joinToString("\n") { "${it.name}|${encode(it.frame)}" }
        p(ctx).edit().putString(CUSTOMS, kept).apply()
    }

    private fun encode(f: Frame) = buildString { for (i in 0 until 13 * 13) append(if ((f.getOrNull(i) ?: 0) > 127) '1' else '0') }
}
