package com.jero009.openglyph.presets

import android.content.Context
import android.content.Intent
import com.jero009.openglyph.aod.AodGalleryToyService
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.effects.EffectStep
import com.jero009.openglyph.effects.breathe
import com.jero009.openglyph.effects.invert
import com.jero009.openglyph.effects.mirror
import com.jero009.openglyph.effects.outline
import com.jero009.openglyph.effects.rotate90
import com.jero009.openglyph.matrix.Frame
import java.time.LocalDateTime

// wp:b10-presets
// WP-B10 frame presets: 12 local slots (design/glyph ref + named B7 effect-stack ids +
// speed 1..5) on the shared 'open_glyph' prefs under wp:b10_ keys - the LyricsStore pattern
// (nothing in data/Settings.kt). Encode/decode and the slot ops are pure and JVM tested;
// the Context accessors wrap them with runCatching so a hostile store never crashes the reader.

/** One preset slot: which design/glyph plays, which named effects ride on top, how fast. */
data class PresetSlot(val designId: String, val effectIds: List<String> = emptyList(), val speed: Int = 1)

object PresetsStore {
    const val MAX_SLOTS = 12
    const val KEY_SLOTS = "wp:b10_slots"     // sparse JSON array, exactly 12 entries (null = empty)
    const val KEY_ACTIVE = "wp:b10_active"   // index of the slot currently set as always-on, -1 = none

    private fun p(ctx: Context) = ctx.getSharedPreferences("open_glyph", Context.MODE_PRIVATE)

    // ---- pure encode / decode ----

    /** Sparse JSON: `[null,{"d":"classic","e":"rotate,breathe","s":3},...]`, always 12 entries. */
    fun encode(slots: List<PresetSlot?>): String {
        val entries = List(MAX_SLOTS) { i ->
            slots.getOrNull(i)?.let { s ->
                val e = if (s.effectIds.isEmpty()) "" else ",\"e\":\"" + s.effectIds.joinToString(",") + "\""
                "{\"d\":\"${s.designId}\"$e,\"s\":${s.speed.coerceIn(1, 5)}}"
            } ?: "null"
        }
        return "[" + entries.joinToString(",") + "]"
    }

    /** Tolerant reader: malformed stores (or elements) decode as empty slots; output is always 12 entries. */
    fun decode(json: String): List<PresetSlot?> = runCatching {
        val out = MutableList<PresetSlot?>(MAX_SLOTS) { null }
        var i = 0
        var slot = 0
        while (slot < MAX_SLOTS) {
            i = json.indexOfFirstOrEnd(i) { it == '{' || it == 'n' }
            if (i >= json.length) break
            if (json[i] == 'n') { slot++; i++; continue }
            val end = json.indexOfOrEnd(i) { it == '}' }
            val obj = json.substring(i, end)
            val d = field(obj, "d")
            if (d != null) {
                val e = field(obj, "e")?.split(',')?.filter { it.isNotBlank() } ?: emptyList()
                val s = field(obj, "s")?.toIntOrNull()?.coerceIn(1, 5) ?: 1
                out[slot] = PresetSlot(d, e, s)
            }
            slot++
            i = end + 1
        }
        out.toList()
    }.getOrDefault(List(MAX_SLOTS) { null })

    private fun field(obj: String, name: String): String? {
        val key = "\"$name\":\""
        val s = obj.indexOf(key)
        if (s >= 0) {
            val e = obj.indexOf('"', s + key.length)
            if (e > s) return obj.substring(s + key.length, e)
        }
        val k2 = "\"$name\":"
        val s2 = obj.indexOf(k2)
        if (s2 >= 0) {
            val e = obj.indexOfFirstOrEnd(s2 + k2.length) { it == ',' }
            return obj.substring(s2 + k2.length, e).takeIf { it.isNotEmpty() }
        }
        return null
    }

    private inline fun String.indexOfOrEnd(from: Int, pred: (Char) -> Boolean): Int {
        for (i in from until length) if (pred(this[i])) return i
        return length
    }

    private inline fun String.indexOfFirstOrEnd(from: Int, pred: (Char) -> Boolean): Int {
        for (i in from until length) if (pred(this[i])) return i
        return length
    }

    // ---- pure slot ops ----

    fun withSlot(slots: List<PresetSlot?>, index: Int, slot: PresetSlot): List<PresetSlot?> {
        val i = index.coerceIn(0, MAX_SLOTS - 1)
        return List(MAX_SLOTS) { k -> if (k == i) slot else slots.getOrNull(k) }
    }

    fun withoutSlot(slots: List<PresetSlot?>, index: Int): List<PresetSlot?> {
        val i = index.coerceIn(0, MAX_SLOTS - 1)
        return List(MAX_SLOTS) { k -> if (k == i) null else slots.getOrNull(k) }
    }

    // ---- Context accessors ----

    fun slots(ctx: Context): List<PresetSlot?> =
        decode(runCatching { p(ctx).getString(KEY_SLOTS, "") ?: "" }.getOrDefault(""))

    fun setSlot(ctx: Context, index: Int, slot: PresetSlot) {
        p(ctx).edit().putString(KEY_SLOTS, encode(withSlot(slots(ctx), index, slot))).apply()
    }

    fun clearSlot(ctx: Context, index: Int) {
        p(ctx).edit().putString(KEY_SLOTS, encode(withoutSlot(slots(ctx), index))).apply()
    }

    fun activeIndex(ctx: Context): Int =
        runCatching { p(ctx).getInt(KEY_ACTIVE, -1) }.getOrDefault(-1).coerceIn(-1, MAX_SLOTS - 1)

    fun setActiveIndex(ctx: Context, index: Int) {
        p(ctx).edit().putInt(KEY_ACTIVE, index.coerceIn(-1, MAX_SLOTS - 1)).apply()
    }

    fun activeSlot(ctx: Context): PresetSlot? {
        val i = activeIndex(ctx)
        return if (i < 0) null else slots(ctx)[i]
    }
}

/** The named B7 effect stack + speed a slot rides, and the one-tap always-on write. */
object Presets {
    /** Canonical effect ids (B7 transforms); unknown ids are skipped when decoding a slot. */
    val EFFECT_IDS = listOf("rotate", "mirror", "invert", "outline", "breathe")

    fun effectSteps(ids: List<String>): List<EffectStep> = ids.mapNotNull { id ->
        when (id) {
            "rotate" -> EffectStep("rotate") { f, el -> rotate90(f, (el / 1000L).toInt()) }
            "mirror" -> EffectStep("mirror") { f, _ -> mirror(f) }
            "invert" -> EffectStep("invert") { f, _ -> invert(f) }
            "outline" -> EffectStep("outline") { f, _ -> outline(f) }
            "breathe" -> EffectStep("breathe", periodMs = 3000) { f, el -> breathe(f, 3000L, el) }
            else -> null
        }
    }

    /** Playback cadence for a slot's speed: 1 fps at speed 1, 5 fps at speed 5. */
    fun frameDelayMs(speed: Int): Long = 1000L / speed.coerceIn(1, 5)

    /** The design's frame at [tick] with the slot's effect stack folded on top (pure). */
    fun applyEffects(frame: Frame, steps: List<EffectStep>, elapsedMs: Long): Frame =
        steps.fold(frame) { f, step -> step.apply(f, elapsedMs) }

    fun render(design: Design, slot: PresetSlot, tick: Int, now: LocalDateTime): Frame =
        applyEffects(design.render(13, tick, now), effectSteps(slot.effectIds), tick * frameDelayMs(slot.speed))

    /** One-tap set as always-on: writes `aod_design`, fires the existing refresh broadcast
     *  pattern (startService ACTION_REFRESH), returns the design id. The single TOY service
     *  picks it up - no second service anywhere. */
    fun applyAlwaysOn(ctx: Context, slot: PresetSlot): String {
        Settings.setAodDesignId(ctx, slot.designId)
        // wp:b15-achievements: count one preset switch (always-on write)
        com.jero009.openglyph.achievements.AchievementStore.record(ctx,
            com.jero009.openglyph.achievements.Counter.PRESETS_SWITCHED)
        // /wp:b15-achievements
        runCatching {
            ctx.startService(Intent(ctx, AodGalleryToyService::class.java).setAction(AodGalleryToyService.ACTION_REFRESH))
        }
        return slot.designId
    }
}
// /wp:b10-presets
