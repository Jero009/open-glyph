package com.jero009.openglyph.data

import android.content.Context
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.frameOf
import com.jero009.openglyph.matrix.frameOfHex
import com.jero009.openglyph.matrix.hexOf

enum class TriggerMode { FLASH, HOLD }
enum class VolumeStyle { BAR, RING, NUMBER, FILL }

/**
 * One saved glyph. Animated glyphs carry [frames] (at least one) and one [frameDurMs] for all frames;
 * [frame] is frame 0, the only frame trigger/volume icons ever show.
 */
class CustomGlyph(val id: String, val name: String, val frames: List<Frame>, val frameDurMs: Int = DEFAULT_FRAME_MS) {
    val frame: Frame get() = frames.first()
    companion object { const val DEFAULT_FRAME_MS = 200 }
}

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

    /** Custom glyph per volume bucket (0..100 in steps of 10, 11 buckets); "" = the default level indicator.
     *  v2.0.1 legacy keys - read only by [stepIcon]'s one-time migration, never written by the UI any more. */
    fun volumeStepGlyphId(ctx: Context, bucket: Int): String = p(ctx).getString("volume_step_${bucket.coerceIn(0, 100)}", "")!!
    fun setVolumeStepGlyphId(ctx: Context, bucket: Int, glyphId: String) =
        p(ctx).edit().putString("volume_step_${bucket.coerceIn(0, 100)}", glyphId).apply()

    // ---- v2.0.2 step icon pack: stepicon_<bucket> holds the 169-value frame hex-encoded (2 chars per
    // dot, same field format as the v3 animated glyph store). Dedicated storage: step icons never enter
    // the shared custom glyph store, so CUSTOM STYLES / ALWAYS ON / trigger pickers stay clean.

    internal fun stepIconKey(bucket: Int) = "stepicon_${bucket.coerceIn(0, 160)}"

    /** The pack glyph for a volume bucket, or null (plain level indicator). First read of a bucket
     *  still carrying a v2.0.1 legacy glyph id migrates its bits into the pack. */
    fun stepIcon(ctx: Context, bucket: Int): Frame? {
        val b = bucket.coerceIn(0, 160)
        p(ctx).getString(stepIconKey(b), null)?.let { return decodeStepIcon(it) }
        val legacyId = volumeStepGlyphId(ctx, b)
        if (legacyId.isEmpty()) return null
        val migrated = migrateStepIcons(mapOf(b to legacyId), p(ctx).getString(CUSTOMS, "")!!)[b] ?: return null
        p(ctx).edit().putString(stepIconKey(b), hexOf(migrated)).apply()
        return migrated
    }

    /** Saves (overwrites) the pack glyph for a bucket; the bucket is the identity, no name involved. */
    fun setStepIcon(ctx: Context, bucket: Int, frame: Frame) =
        p(ctx).edit().putString(stepIconKey(bucket), hexOf(frame)).apply()

    /** Removes the pack glyph for a bucket; the built-in level indicator shows again. */
    fun clearStepIcon(ctx: Context, bucket: Int) = p(ctx).edit().remove(stepIconKey(bucket)).apply()

    /** The drawn glyph of the nearest other bucket, to prefill a new step icon as a template. */
    fun stepTemplate(ctx: Context, bucket: Int): Frame? {
        val pack = stepPack(ctx)
        val below = pack.keys.filter { it < bucket }.maxOrNull()
        val above = pack.keys.filter { it > bucket }.minOrNull()
        val b = below ?: above ?: return null
        return pack[b]
    }

    /** All drawn pack glyphs: bucket -> frame (migrating legacy ids on the way). */
    fun stepPack(ctx: Context): Map<Int, Frame> =
        (0..160 step 10).associateWith { stepIcon(ctx, it) }.filterValues { it != null }.mapValues { it.value!! }

    /** The drawn glyph for the nearest bucket at or below [bucket] (then nearest above); null when the pack is empty. */
    fun nearestStepIcon(ctx: Context, bucket: Int): Frame? {
        val pack = stepPack(ctx)
        val b = nearestBucket(pack.keys, bucket) ?: return null
        return pack[b]
    }

    /** Pure (JVM tested): nearest drawn bucket at or below [bucket], else the lowest drawn one. */
    internal fun nearestBucket(packKeys: Collection<Int>, bucket: Int): Int? {
        if (packKeys.isEmpty()) return null
        return packKeys.filter { it <= bucket }.maxOrNull() ?: packKeys.minOrNull()
    }

    /** Pure (JVM tested): a stored step-icon field -> frame; null unless it is a full 169-dot hex field. */
    internal fun decodeStepIcon(hex: String): Frame? =
        if (hex.length == 2 * 13 * 13 && hex.all { it in "0123456789abcdefABCDEF" }) frameOfHex(hex.lowercase()) else null

    /** Pure (JVM tested): legacy volume_step_<bucket> glyph ids -> pack frames. Only ids that still
     *  exist in the shared store migrate; empty or unknown ids are skipped, buckets are coerced to 0..100. */
    internal fun migrateStepIcons(legacy: Map<Int, String>, store: String): Map<Int, Frame> {
        val glyphs = decodeGlyphStore(store)
        return legacy.mapNotNull { (bucket, id) ->
            if (id.isEmpty()) null else glyphs.firstOrNull { it.id == id }?.let { bucket.coerceIn(0, 100) to it.frame }
        }.toMap()
    }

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

    // Custom glyphs: one line per glyph. v3 animated format "name|durMs|frame|frame..." (frame fields are
    // 2 hex digits per dot so brush brightness survives); legacy v2 lines "name|bits" read as 1 frame @200 ms.
    private const val CUSTOMS = "custom_glyphs"

    fun customGlyphs(ctx: Context): List<CustomGlyph> = decodeGlyphStore(p(ctx).getString(CUSTOMS, "")!!)

    /** Names cannot break the pipe-separated store format: no '|', no line breaks, trimmed, at most 24 chars. */
    internal fun sanitizeGlyphName(name: String): String =
        name.replace(Regex("[|\r\n]"), "").trim().take(24)

    /** Pure store ops (JVM tested, used by the editor): parse, serialise, add or replace (same name). */
    internal fun decodeGlyphStore(store: String): List<CustomGlyph> = store.split('\n').filter { it.contains('|') }
        .mapNotNull(::decodeGlyphLine)

    /** One store line -> glyph, or null when the line is corrupt (skipped, never crashes the reader). */
    internal fun decodeGlyphLine(line: String): CustomGlyph? {
        val parts = line.split('|')
        val name = parts.first()
        if (name.isEmpty()) return null
        return when {
            parts.size == 2 -> CustomGlyph("custom:$name", name, listOf(frameOf(parts[1])))   // legacy v2
            parts.size >= 3 -> {
                val dur = parts[1].toIntOrNull()?.coerceIn(MIN_FRAME_MS, MAX_FRAME_MS) ?: return null
                val frames = parts.drop(2).mapNotNull(::frameField)
                if (frames.isEmpty()) null else CustomGlyph("custom:$name", name, frames, dur)
            }
            else -> null
        }
    }

    /** A frame field: v3 hex brightness (2*n*n chars) or a legacy v2 bits string (thresholded). */
    private fun frameField(s: String): Frame? = when {
        s.isEmpty() -> null
        s.length == 2 * 13 * 13 && s.all { it in "0123456789abcdefABCDEF" } -> frameOfHex(s.lowercase())
        else -> frameOf(s)
    }

    internal fun encodeGlyphStore(glyphs: List<CustomGlyph>): String =
        glyphs.joinToString("\n") { g ->
            (listOf(g.name, g.frameDurMs.toString()) + g.frames.map { hexOf(it) }).joinToString("|")
        }

    /** Adds or replaces (same name); every save writes the v3 format. Empty/sanitized-away names keep the store. */
    internal fun upsertGlyph(store: String, name: String, frames: List<Frame>, frameDurMs: Int = CustomGlyph.DEFAULT_FRAME_MS): String {
        val safe = sanitizeGlyphName(name)
        if (safe.isEmpty() || frames.isEmpty()) return store
        val kept = decodeGlyphStore(store).filter { it.name != safe }
        val body = encodeGlyphStore(kept)
        val line = (listOf(safe, frameDurMs.coerceIn(MIN_FRAME_MS, MAX_FRAME_MS).toString()) + frames.map { hexOf(it) }).joinToString("|")
        return if (body.isEmpty()) line else "$body\n$line"
    }

    internal fun upsertGlyph(store: String, name: String, frame: Frame): String = upsertGlyph(store, name, listOf(frame))

    fun addCustomGlyph(ctx: Context, name: String, frames: List<Frame>, frameDurMs: Int = CustomGlyph.DEFAULT_FRAME_MS) {
        p(ctx).edit().putString(CUSTOMS, upsertGlyph(p(ctx).getString(CUSTOMS, "")!!, name, frames, frameDurMs)).apply()
    }

    fun addCustomGlyph(ctx: Context, name: String, frame: Frame) = addCustomGlyph(ctx, name, listOf(frame))

    fun deleteCustomGlyph(ctx: Context, id: String) {
        val kept = decodeGlyphStore(p(ctx).getString(CUSTOMS, "")!!).filter { it.id != id }
        p(ctx).edit().putString(CUSTOMS, encodeGlyphStore(kept)).apply()
    }

    private const val MIN_FRAME_MS = 50
    private const val MAX_FRAME_MS = 10000
}
