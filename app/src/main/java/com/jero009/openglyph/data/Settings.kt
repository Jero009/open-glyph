package com.jero009.openglyph.data

import android.content.Context
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.matrix.frameOf
import com.jero009.openglyph.matrix.bitsOf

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

    /** "auto" = the built-in icon for the trigger; otherwise a custom glyph id. Key: "icon:<triggerId>". */
    fun triggerIcon(ctx: Context, id: String): String = p(ctx).getString("icon:$id", "auto")!!
    fun setTriggerIcon(ctx: Context, id: String, glyphId: String) = p(ctx).edit().putString("icon:$id", glyphId).apply()
    fun triggerInvert(ctx: Context, id: String): Boolean = p(ctx).getBoolean("trigger_invert_$id", false)
    fun setTriggerInvert(ctx: Context, id: String, on: Boolean) = p(ctx).edit().putBoolean("trigger_invert_$id", on).apply()

    fun volumeStyle(ctx: Context): VolumeStyle = VolumeStyle.entries.firstOrNull { it.name == volumeStyleRaw(ctx) } ?: VolumeStyle.BAR

    /** The volume style key: a [VolumeStyle] name or "custom:<glyphId>" (custom indicators, v2.0.1). */
    fun volumeStyleRaw(ctx: Context): String = p(ctx).getString("volume_style", "BAR")!!
    fun setVolumeStyle(ctx: Context, style: VolumeStyle) = setVolumeStyle(ctx, style.name)
    fun setVolumeStyle(ctx: Context, raw: String) = p(ctx).edit().putString("volume_style", raw).apply()
    fun volumeSeconds(ctx: Context): Int = p(ctx).getInt("volume_seconds", 2)
    fun setVolumeSeconds(ctx: Context, s: Int) = p(ctx).edit().putInt("volume_seconds", s.coerceIn(1, 5)).apply()

    /** Custom glyph per volume bucket (0..100 in steps of 10, 11 buckets); "" = the default level indicator. */
    fun volumeStepGlyphId(ctx: Context, bucket: Int): String = p(ctx).getString("volume_step_${bucket.coerceIn(0, 100)}", "")!!
    fun setVolumeStepGlyphId(ctx: Context, bucket: Int, glyphId: String) =
        p(ctx).edit().putString("volume_step_${bucket.coerceIn(0, 100)}", glyphId).apply()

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

    fun customGlyphs(ctx: Context): List<CustomGlyph> = decodeGlyphStore(p(ctx).getString(CUSTOMS, "")!!)

    /** Names cannot break the "name|bits" store format: no '|', no line breaks, trimmed, at most 24 chars. */
    internal fun sanitizeGlyphName(name: String): String =
        name.replace(Regex("[|\r\n]"), "").trim().take(24)

    /** Pure store ops (JVM tested, used by the editor): parse, serialise, add or replace (same name). */
    internal fun decodeGlyphStore(store: String): List<CustomGlyph> = store.split('\n').filter { it.contains('|') }
        .map { line ->
            val (name, bits) = line.split('|', limit = 2)
            CustomGlyph("custom:$name", name, frameOf(bits))
        }

    internal fun encodeGlyphStore(glyphs: List<CustomGlyph>): String =
        glyphs.joinToString("\n") { "${it.name}|${bitsOf(it.frame)}" }

    /** Adds or replaces (same name); the frame is thresholded at 50%. Empty/sanitized-away names keep the store. */
    internal fun upsertGlyph(store: String, name: String, frame: Frame): String {
        val safe = sanitizeGlyphName(name)
        if (safe.isEmpty()) return store
        val kept = decodeGlyphStore(store).filter { it.name != safe }
        val body = encodeGlyphStore(kept)
        val next = if (body.isEmpty()) "$safe|${bitsOf(frame)}" else "$body\n$safe|${bitsOf(frame)}"
        return next
    }

    fun addCustomGlyph(ctx: Context, name: String, frame: Frame) {
        p(ctx).edit().putString(CUSTOMS, upsertGlyph(p(ctx).getString(CUSTOMS, "")!!, name, frame)).apply()
    }

    fun deleteCustomGlyph(ctx: Context, id: String) {
        val kept = decodeGlyphStore(p(ctx).getString(CUSTOMS, "")!!).filter { it.id != id }
        p(ctx).edit().putString(CUSTOMS, encodeGlyphStore(kept)).apply()
    }
}
