package com.jero009.openglyph.data

import android.content.Context
// wp:a8-floor
import com.jero009.openglyph.aod.aodFloorClamped
// /wp:a8-floor
// wp:b9-beat
import com.jero009.openglyph.beat.BeatStore
// /wp:b9-beat
import com.jero009.openglyph.status.volumeHoldClamped
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.frameOf
import com.jero009.openglyph.matrix.frameOfHex
import com.jero009.openglyph.matrix.hexOf
import kotlin.math.roundToInt
// wp:a5-stepaside
import com.jero009.openglyph.tools.visualizer.StepAside
import com.jero009.openglyph.tools.visualizer.stepAsideScopeClamped
import com.jero009.openglyph.tools.visualizer.stepAsideSecondsClamped
// /wp:a5-stepaside

enum class TriggerMode { FLASH, HOLD }
enum class VolumeStyle { BAR, RING, NUMBER, FILL }

/**
 * One saved glyph. Animated glyphs carry [frames] (at least one) and one [frameDurMs] for all frames;
 * [frame] is frame 0, the only frame trigger/volume icons ever show.
 * Store v4: [frameDurMsList] (null = uniform v3) holds one duration per frame (imported GIFs);
 * [frameDurAt]/[frameIndexAt] are the playback helpers that honour it.
 */
class CustomGlyph(val id: String, val name: String, val frames: List<Frame>, val frameDurMs: Int = DEFAULT_FRAME_MS,
                  val frameDurMsList: List<Int>? = null) {
    val frame: Frame get() = frames.first()

    /** Duration of [frameIndex]: the per-frame v4 entry when present, else the uniform [frameDurMs]; at least 1. */
    fun frameDurAt(frameIndex: Int): Int = (frameDurMsList?.getOrNull(frameIndex) ?: frameDurMs).coerceAtLeast(1)

    /** The frame playing [elapsedMs] after playback start (pure): per-frame durations accumulate
     *  (v4), uniform glyphs stride at [frameDurMs] (v3). Always in 0 until frames.size. */
    fun frameIndexAt(elapsedMs: Long): Int = when {
        frames.size <= 1 -> 0
        frameDurMsList != null && frameDurMsList.size == frames.size -> frameIndexAt(elapsedMs, frameDurMsList)
        else -> ((elapsedMs.coerceAtLeast(0) / frameDurMs.coerceAtLeast(1).toLong()).mod(frames.size)).toInt()
    }

    companion object { const val DEFAULT_FRAME_MS = 200 }
}

/** Pure stepping by accumulated durations: the frame index [elapsedMs] into a cycle where frame i
 *  lasts durations[i] ms (each at least 1), wrapping at the cycle total. */
internal fun frameIndexAt(elapsedMs: Long, durations: List<Int>): Int {
    if (durations.isEmpty()) return 0
    var t = elapsedMs.coerceAtLeast(0).mod(durations.sumOf { it.toLong().coerceAtLeast(1) })
    for (i in durations.indices) { t -= durations[i].toLong().coerceAtLeast(1); if (t < 0) return i }
    return durations.size - 1
}

/** Every user setting lives in one SharedPreferences file ("open_glyph"). Getters take a Context. */
object Settings {
    private fun p(ctx: Context) = ctx.getSharedPreferences("open_glyph", Context.MODE_PRIVATE)

    fun aodDesignId(ctx: Context): String = p(ctx).getString("aod_design", "classic")!!
    fun setAodDesignId(ctx: Context, id: String) = p(ctx).edit().putString("aod_design", id).apply()

    // ---- v2.6.21 day/night AOD schedule: inside the night window the AOD toy renders a
    // separate night design instead of [aodDesignId]. Inert until the toggle is on AND a
    // night design is picked (blank night_design = feature off, defaults keep it that way).

    /** Night window [startMin, endMin) in minutes-of-day, midnight wrap aware: start > end
     *  wraps over midnight (now >= start || now < end), start < end is a straight window,
     *  start == end never matches (disabled). Every value coerced into 0..1439. Pure (JVM tested). */
    internal fun isNight(nowMin: Int, startMin: Int, endMin: Int): Boolean {
        val now = nowMin.coerceIn(0, 1439)
        val start = startMin.coerceIn(0, 1439)
        val end = endMin.coerceIn(0, 1439)
        if (start == end) return false
        return if (start < end) now >= start && now < end else now >= start || now < end
    }

    fun nightSchedule(ctx: Context): Boolean = p(ctx).getBoolean("night_schedule", false)
    fun setNightSchedule(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("night_schedule", on).apply()
    fun nightDesignId(ctx: Context): String = p(ctx).getString("night_design", "")!!
    fun setNightDesignId(ctx: Context, id: String) = p(ctx).edit().putString("night_design", id).apply()
    fun nightStartMin(ctx: Context): Int = p(ctx).getInt("night_start", 22 * 60).coerceIn(0, 1439)
    fun nightEndMin(ctx: Context): Int = p(ctx).getInt("night_end", 6 * 60).coerceIn(0, 1439)
    fun setNightWindow(ctx: Context, startMin: Int, endMin: Int) =
        p(ctx).edit().putInt("night_start", startMin.coerceIn(0, 1439))
            .putInt("night_end", endMin.coerceIn(0, 1439)).apply()

    /** The design id the AOD toy renders at [nowMin] minutes-of-day: the night design inside
     *  the enabled night window, the always-on design otherwise (the toy re-resolves per tick). */
    fun effectiveAodDesignId(ctx: Context, nowMin: Int): String {
        val night = nightDesignId(ctx)
        return if (nightSchedule(ctx) && night.isNotBlank() && isNight(nowMin, nightStartMin(ctx), nightEndMin(ctx))) night
        else aodDesignId(ctx)
    }

    // wp:a8-floor
    /** WP-A8 AOD battery floor: below this capacity percentage the AOD toy renders nothing
     *  until the level recovers. 0 = feature off; otherwise up to 100. Clamped on both the
     *  read and the write path: backup restore writes raw (same reasoning as volume_seconds). */
    fun aodBatteryFloor(ctx: Context): Int = aodFloorClamped(p(ctx).getInt("aod_battery_floor", 0))
    fun setAodBatteryFloor(ctx: Context, floor: Int) = p(ctx).edit().putInt("aod_battery_floor", aodFloorClamped(floor)).apply()
    // /wp:a8-floor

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
    fun volumeSeconds(ctx: Context): Int = p(ctx).getInt("volume_seconds", 3).coerceIn(1, 10)   // read-side clamp: the restore path writes raw
    fun setVolumeSeconds(ctx: Context, s: Int) = p(ctx).edit().putInt("volume_seconds", s.coerceIn(1, 10)).apply()

    /** Custom glyph per volume bucket (0..100 in steps of 10, 11 buckets); "" = the default level indicator.
     *  v2.0.1 legacy keys - read only by [stepIcon]'s one-time migration, never written by the UI any more. */
    fun volumeStepGlyphId(ctx: Context, bucket: Int): String = p(ctx).getString("volume_step_${bucket.coerceIn(0, 100)}", "")!!
    fun setVolumeStepGlyphId(ctx: Context, bucket: Int, glyphId: String) =
        p(ctx).edit().putString("volume_step_${bucket.coerceIn(0, 100)}", glyphId).apply()

    // ---- v2.0.2 step icon pack, v2.1 packs: stepicon_<pack>_<bucket> holds the 169-value frame
    // hex-encoded (2 chars per dot, same field format as the v3 animated glyph store). Dedicated
    // storage: step icons never enter the shared custom glyph store, so CUSTOM STYLES / ALWAYS ON /
    // trigger pickers stay clean. The pack registry lives in volume_packs (lines "id|name", id =
    // sanitized name), the active pack id in volume_active_pack.

    /** One named set of volume step glyphs. */
    data class VolumePack(val id: String, val name: String)

    private const val PACKS = "volume_packs"
    private const val ACTIVE_PACK = "volume_active_pack"
    internal const val DEFAULT_PACK_ID = "Default"

    /** Names cannot break the pipe-separated registry format: no '|', no line breaks, trimmed, at most 24 chars. */
    internal fun sanitizePackName(name: String): String = name.replace(Regex("[|\r\n]"), "").trim().take(24)

    /** Pure store ops (JVM tested): registry lines "id|name"; corrupt lines are skipped. */
    internal fun decodePacks(store: String): List<VolumePack> = store.split('\n').filter { it.contains('|') }
        .mapNotNull { line ->
            val parts = line.split('|')
            val id = parts.getOrNull(0) ?: ""
            val name = parts.getOrNull(1) ?: ""
            if (id.isEmpty() || name.isEmpty()) null else VolumePack(id, name)
        }

    internal fun encodePacks(packs: List<VolumePack>): String = packs.joinToString("\n") { "${it.id}|${it.name}" }

    /** Pure (JVM tested): the desired id, or the first free "id_2", "id_3", ... variant. */
    internal fun uniquePackId(existing: Collection<String>, desired: String): String {
        if (desired !in existing) return desired
        var n = 2
        while ("${desired}_$n" in existing) n++
        return "${desired}_$n"
    }

    /** Pure (JVM tested): appends a pack under a unique sanitized id; null when the name sanitizes away. */
    internal fun createPackOp(store: String, name: String): Pair<String, VolumePack>? {
        val safe = sanitizePackName(name)
        if (safe.isEmpty()) return null
        val packs = decodePacks(store)
        val pack = VolumePack(uniquePackId(packs.map { it.id }, safe), safe)
        val body = encodePacks(packs)
        return Pair(if (body.isEmpty()) encodePacks(listOf(pack)) else "$body\n${encodePacks(listOf(pack))}", pack)
    }

    /** Pure (JVM tested): removes a pack; when it was the active one the first remaining pack becomes
     *  active (null when none is left). Deleting a non-active pack keeps the active pack. */
    internal fun deletePackOp(store: String, id: String, active: String): Pair<String, String?> {
        val kept = decodePacks(store).filter { it.id != id }
        val newActive = when {
            id != active -> active
            kept.isEmpty() -> null
            else -> kept.first().id
        }
        return Pair(encodePacks(kept), newActive)
    }

    /** The step icon key of one bucket inside a pack; bucket coerced to 0..160. */
    internal fun packStepIconKey(packId: String, bucket: Int) = "stepicon_${packId}_${bucket.coerceIn(0, 160)}"

    /** Pure (JVM tested): "stepicon_40" is a v2.0 global key -> (null, 40); "stepicon_<pack>_<n>" ->
     *  (pack, bucket); not a step icon key -> null. The bucket is always the last numeric segment. */
    internal fun parseStepIconKey(key: String): Pair<String?, Int>? {
        if (!key.startsWith("stepicon_")) return null
        val rest = key.removePrefix("stepicon_")
        val bucket = rest.substringAfterLast('_').toIntOrNull() ?: return null
        val pack = rest.substringBeforeLast('_', "")
        return if (pack.isEmpty()) null to bucket else pack to bucket
    }

    /** Pure (JVM tested): the first-read bootstrap — the v2.0 global stepicon_<bucket> keys become the
     *  "Default" pack. Returns the fresh registry store plus the key moves to apply (old -> new). */
    internal fun bootstrapPackMigration(all: Map<String, *>): Pair<String, List<Pair<String, String>>> {
        val moves = all.keys.mapNotNull { key ->
            val parsed = parseStepIconKey(key) ?: return@mapNotNull null
            if (parsed.first != null) return@mapNotNull null   // already a pack-scoped key
            key to packStepIconKey(DEFAULT_PACK_ID, parsed.second)
        }
        return Pair(encodePacks(listOf(VolumePack(DEFAULT_PACK_ID, DEFAULT_PACK_ID))), moves)
    }

    /** Creates the registry + active pack on first read and folds the global stepicon keys into "Default". */
    private fun ensurePacks(ctx: Context) {
        if (p(ctx).getString(PACKS, null) != null) return
        val snapshot = p(ctx).all
        val (store, moves) = bootstrapPackMigration(snapshot)
        p(ctx).edit().apply {
            putString(PACKS, store)
            putString(ACTIVE_PACK, DEFAULT_PACK_ID)
            moves.forEach { (from, to) -> (snapshot[from] as? String)?.let { v -> putString(to, v); remove(from) } }
        }.apply()
    }

    /** Every saved pack, in registry order (bootstrapping the "Default" pack on first read). */
    fun volumePacks(ctx: Context): List<VolumePack> { seedBuiltinPacks(ctx); ensurePacks(ctx); return decodePacks(p(ctx).getString(PACKS, "")!!) }

    /** The active pack id; falls back to the first pack when the stored id is gone (deleted store). */
    fun volumeActivePackId(ctx: Context): String {
        val packs = volumePacks(ctx)
        if (packs.isEmpty()) return ""
        val stored = p(ctx).getString(ACTIVE_PACK, null)
        val id = stored?.takeIf { s -> packs.any { it.id == s } } ?: packs.first().id
        if (id != stored) p(ctx).edit().putString(ACTIVE_PACK, id).apply()
        return id
    }

    fun setVolumeActivePack(ctx: Context, id: String) { ensurePacks(ctx); p(ctx).edit().putString(ACTIVE_PACK, id).apply() }

    /** Creates a pack from a display name (unique sanitized id) and activates it; null on an empty name. */
    fun createVolumePack(ctx: Context, name: String): String? {
        ensurePacks(ctx)
        val (store, pack) = createPackOp(p(ctx).getString(PACKS, "")!!, name) ?: return null
        p(ctx).edit().putString(PACKS, store).putString(ACTIVE_PACK, pack.id).apply()
        return pack.id
    }

    /** Deletes a pack and its step icons; the last remaining pack cannot go. When the deleted pack was
     *  active, the first remaining pack becomes active (fallback). */
    fun deleteVolumePack(ctx: Context, id: String) {
        ensurePacks(ctx)
        val packs = decodePacks(p(ctx).getString(PACKS, "")!!)
        if (packs.size <= 1) return
        val active = volumeActivePackId(ctx)
        val (store, newActive) = deletePackOp(p(ctx).getString(PACKS, "")!!, id, active)
        p(ctx).edit().apply {
            putString(PACKS, store)
            newActive?.let { putString(ACTIVE_PACK, it) } ?: remove(ACTIVE_PACK)
            p(ctx).all.keys.filter { parseStepIconKey(it)?.first == id }.forEach { remove(it) }
        }.apply()
    }

    /** Pure (JVM tested): appends pack ids (caller filters duplicates) to a registry store. */
    internal fun appendPacksOp(store: String, ids: List<String>): String =
        encodePacks(decodePacks(store) + ids.map { VolumePack(it, it) })

    // ---- v2.16 built-in packs: seeded ONCE into the normal stores (flag-guarded). Missing packs
    // append to the registries, volume art lands in the normal stepicon keys, charge glyphs are
    // created in the custom store and referenced by the normal chargeicon slots (which keeps them
    // hidden from the gallery). One batched apply; a re-run after a partial write is harmless
    // (id-skip + upsert + overwrite). The flag is NOT backup-allowlisted, so a restore onto a
    // fresh install re-seeds around the file's own packs. Deleting a seeded pack deletes it for
    // good - the flag never resets, so nothing resurrects. ----

    private const val BUILTIN_SEEDED = "builtin_packs_v1"

    private fun seedBuiltinPacks(ctx: Context) {
        val prefs = p(ctx)
        if (prefs.getBoolean(BUILTIN_SEEDED, false)) return
        ensurePacks(ctx)
        ensureChargePacks(ctx)
        val volHave = decodePacks(prefs.getString(PACKS, "")!!).map { it.id }.toSet()
        val chHave = decodePacks(prefs.getString(CHARGE_PACKS, "")!!).map { it.id }.toSet()
        val volNew = BuiltinPacks.volumePackIds.filter { it !in volHave }
        val chNew = BuiltinPacks.chargePackIds.filter { it !in chHave }
        var customs = prefs.getString(CUSTOMS, "")!!
        prefs.edit().apply {
            if (volNew.isNotEmpty()) putString(PACKS, appendPacksOp(prefs.getString(PACKS, "")!!, volNew))
            for (id in volNew) for (b in 0..160 step 10)
                putString(packStepIconKey(id, b), hexOf(BuiltinPacks.volumeFrame(id, b)))
            for (id in chNew) for (b in 0..100 step 10) {
                val name = BuiltinPacks.chargeGlyphName(id, b)
                customs = upsertGlyph(customs, name, BuiltinPacks.chargeFrame(id, b))
                putString(packChargeIconKey(id, b), "custom:" + sanitizeGlyphName(name))
            }
            if (chNew.isNotEmpty()) putString(CHARGE_PACKS, appendPacksOp(prefs.getString(CHARGE_PACKS, "")!!, chNew))
            putString(CUSTOMS, customs)
            putBoolean(BUILTIN_SEEDED, true)
        }.apply()
    }

    /** How many buckets of a pack carry a drawn glyph (home card subtitle). */
    fun volumePackStepCount(ctx: Context, packId: String): Int =
        p(ctx).all.keys.count { parseStepIconKey(it)?.first == packId }

    /** The pack glyph for a volume bucket in the ACTIVE pack, or null (plain level indicator). Buckets
     *  still carrying a v2.0.1 legacy glyph id migrate their bits into the active pack. */
    fun stepIcon(ctx: Context, bucket: Int): Frame? {
        val b = bucket.coerceIn(0, 160)
        val key = packStepIconKey(volumeActivePackId(ctx), b)
        p(ctx).getString(key, null)?.let { return decodeStepIcon(it) }
        val legacyId = volumeStepGlyphId(ctx, b)
        if (legacyId.isEmpty()) return null
        val migrated = migrateStepIcons(mapOf(b to legacyId), p(ctx).getString(CUSTOMS, "")!!)[b] ?: return null
        p(ctx).edit().putString(key, hexOf(migrated)).apply()
        if (b <= 100) p(ctx).edit().remove("volume_step_$b").apply()   // migrated: never resurrect after reset
        return migrated
    }

    /** Saves (overwrites) the active pack's glyph for a bucket; the bucket is the identity, no name involved. */
    fun setStepIcon(ctx: Context, bucket: Int, frame: Frame) {
        p(ctx).edit().putString(packStepIconKey(volumeActivePackId(ctx), bucket), hexOf(frame)).apply()
    }

    /** Removes the active pack's glyph for a bucket; the built-in level indicator shows again.
     *  Also clears the v2.0-era sources (legacy glyph-id key and the pre-v2.1 global key) so the
     *  one-time migration cannot resurrect the glyph on the next read. */
    fun clearStepIcon(ctx: Context, bucket: Int) {
        val b = bucket.coerceIn(0, 160)
        p(ctx).edit().apply {
            remove(packStepIconKey(volumeActivePackId(ctx), b))
            remove(packStepIconKey(DEFAULT_PACK_ID, b))
            if (b <= 100) remove("volume_step_$b")            // v2.0.1 legacy glyph-id key
            if (b <= 100) remove("stepicon_$b")               // pre-v2.1 global key
        }.apply()
    }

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

    // ---- v2.6 charging shake percent pack: chargeicon_<pack>_<bucket> holds a glyph REFERENCE
    // ("custom:<glyphId>" into the shared custom store, "" = empty slot -> plain number), so the
    // multi-frame v4 animations with per-frame durations come from the existing custom glyph store
    // for free. Registry mirrors the volume packs (shared encode/decode ops, own keys).

    private const val CHARGE_PACKS = "charge_packs"
    private const val CHARGE_ACTIVE_PACK = "charge_active_pack"

    /** The charge glyph reference key of one percent bucket inside a pack; bucket clamped 0..100.
     *  The granularity comes from the caller: coarse mode passes multiples of 10, fine mode any
     *  percent - the key stores the bucket EXACTLY as asked so both modes coexist per pack. */
    internal fun packChargeIconKey(packId: String, bucket: Int): String =
        "chargeicon_${packId}_${bucket.coerceIn(0, 100)}"

    /** Pure (JVM tested): "chargeicon_Default_40" -> ("Default", 40); only pack-scoped keys parse,
     *  the bucket is clamped 0..100 (fine buckets like 44 pass through unrounded). */
    internal fun parseChargeIconKey(key: String): Pair<String, Int>? {
        if (!key.startsWith("chargeicon_")) return null
        val rest = key.removePrefix("chargeicon_")
        val bucket = rest.substringAfterLast('_').toIntOrNull() ?: return null
        val pack = rest.substringBeforeLast('_', "")
        if (pack.isEmpty()) return null
        return pack to bucket.coerceIn(0, 100)
    }

    /** Creates the charge pack registry + active pack on first read (no legacy bootstrap needed). */
    private fun ensureChargePacks(ctx: Context) {
        if (p(ctx).getString(CHARGE_PACKS, null) != null) return
        p(ctx).edit()
            .putString(CHARGE_PACKS, encodePacks(listOf(VolumePack(DEFAULT_PACK_ID, DEFAULT_PACK_ID))))
            .putString(CHARGE_ACTIVE_PACK, DEFAULT_PACK_ID)
            .apply()
    }

    /** Every saved charge pack, in registry order (bootstrapping the "Default" pack on first read). */
    fun chargePacks(ctx: Context): List<VolumePack> { seedBuiltinPacks(ctx); ensureChargePacks(ctx); return decodePacks(p(ctx).getString(CHARGE_PACKS, "")!!) }

    /** The active charge pack id; falls back to the first pack when the stored id is gone. */
    fun chargeActivePackId(ctx: Context): String {
        val packs = chargePacks(ctx)
        if (packs.isEmpty()) return ""
        val stored = p(ctx).getString(CHARGE_ACTIVE_PACK, null)
        val id = stored?.takeIf { s -> packs.any { it.id == s } } ?: packs.first().id
        if (id != stored) p(ctx).edit().putString(CHARGE_ACTIVE_PACK, id).apply()
        return id
    }

    fun setChargeActivePack(ctx: Context, id: String) { ensureChargePacks(ctx); p(ctx).edit().putString(CHARGE_ACTIVE_PACK, id).apply() }

    /** Creates a charge pack from a display name and activates it; null on an empty name. */
    fun createChargePack(ctx: Context, name: String): String? {
        ensureChargePacks(ctx)
        val (store, pack) = createPackOp(p(ctx).getString(CHARGE_PACKS, "")!!, name) ?: return null
        p(ctx).edit().putString(CHARGE_PACKS, store).putString(CHARGE_ACTIVE_PACK, pack.id).apply()
        return pack.id
    }

    /** Deletes a charge pack and its glyph references; the last remaining pack cannot go. When the
     *  deleted pack was active, the first remaining pack becomes active (fallback). */
    fun deleteChargePack(ctx: Context, id: String) {
        ensureChargePacks(ctx)
        val packs = decodePacks(p(ctx).getString(CHARGE_PACKS, "")!!)
        if (packs.size <= 1) return
        val active = chargeActivePackId(ctx)
        val (store, newActive) = deletePackOp(p(ctx).getString(CHARGE_PACKS, "")!!, id, active)
        p(ctx).edit().apply {
            putString(CHARGE_PACKS, store)
            newActive?.let { putString(CHARGE_ACTIVE_PACK, it) } ?: remove(CHARGE_ACTIVE_PACK)
            p(ctx).all.keys.filter { parseChargeIconKey(it)?.first == id }.forEach { remove(it) }
        }.apply()
    }

    /** How many buckets of a charge pack carry a glyph reference (home/settings subtitle). */
    fun chargePackGlyphCount(ctx: Context, packId: String): Int =
        p(ctx).all.keys.count { parseChargeIconKey(it)?.first == packId && !p(ctx).getString(it, "")!!.isEmpty() }

    /** The active charge pack's glyph reference for a percent bucket, "" = empty slot (plain number). */
    fun chargeGlyphId(ctx: Context, bucket: Int): String = chargeGlyphIdIn(ctx, chargeActivePackId(ctx), bucket)

    /** A named pack's glyph reference for a bucket (v2.7: the unplugged shake reads a second pack). */
    fun chargeGlyphIdIn(ctx: Context, packId: String, bucket: Int): String =
        p(ctx).getString(packChargeIconKey(packId, bucket), "")!!

    /** Saves (overwrites) the active pack's glyph reference for a percent bucket. */
    fun setChargeGlyph(ctx: Context, bucket: Int, glyphId: String) =
        setChargeGlyphIn(ctx, chargeActivePackId(ctx), bucket, glyphId)

    fun setChargeGlyphIn(ctx: Context, packId: String, bucket: Int, glyphId: String) {
        p(ctx).edit().putString(packChargeIconKey(packId, bucket), glyphId).apply()
    }

    /** Pure (JVM tested): a slot reference "custom:<glyphId>" -> the glyph id, else null. */
    internal fun chargeIconRefToGlyphId(ref: String): String? =
        if (ref.startsWith("custom:")) ref.removePrefix("custom:").takeIf { it.isNotEmpty() } else null

    /** Glyph ids referenced by ANY charge pack slot (any pack, not just the active one). These
     *  are hidden from the gallery and the other pickers (2.6.1) - they are managed on the
     *  TOOLS page, mirroring how the volume step icons never pollute the shared lists. */
    fun chargePackGlyphIds(ctx: Context): Set<String> =
        p(ctx).all.keys.mapNotNull { key ->
            if (parseChargeIconKey(key) == null) null else p(ctx).getString(key, "")!!
        }.mapNotNull(::chargeIconRefToGlyphId).toSet()

    /** The custom glyphs the REST of the app sees (gallery, visualizer, trigger icon picker,
     *  settings list): charge-pack glyphs filtered out. NOTE: custom store ids carry the
     *  "custom:" prefix, slot refs and ids must be compared on the same normalized form. */
    fun visibleCustomGlyphs(ctx: Context): List<CustomGlyph> {
        val hidden = chargePackGlyphIds(ctx)
        return if (hidden.isEmpty()) customGlyphs(ctx)
        else customGlyphs(ctx).filter { it.id.removePrefix("custom:") !in hidden }
    }

    /** True when [id] (with or without the "custom:" prefix) is a charge-pack slot's glyph. */
    fun isChargePackGlyphId(ctx: Context, id: String): Boolean =
        id.removePrefix("custom:") in chargePackGlyphIds(ctx)

    /** Fine-control mode: every percent gets its own slot (v2.6); default off = 10% steps. */
    fun chargeFine(ctx: Context): Boolean = p(ctx).getBoolean("charge_fine", false)
    fun setChargeFine(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("charge_fine", on).apply()

    /** Separate wattage readout toggle (v2.6): the live watts/mA hold while charging. */
    fun wattageEnabled(ctx: Context): Boolean = p(ctx).getBoolean("battery_wattage", true)
    fun setWattageEnabled(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("battery_wattage", on).apply()
    /** v2.6.1: plug-in playback of the charging pack (or the plain percent flash) - off = the pack
     *  answers the SHAKE only. */
    fun plugFlashEnabled(ctx: Context): Boolean = p(ctx).getBoolean("battery_plug_flash", true)
    fun setPlugFlashEnabled(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("battery_plug_flash", on).apply()

    /** Pin Nothing's Charging meter off through Shizuku (v2.6.1): enforced on plug-in and while
     *  charging, because the OS keeps re-enabling it. Default off - an explicit user choice. */
    fun chargingMeterPin(ctx: Context): Boolean = p(ctx).getBoolean("pin_charging_meter", false)
    fun setChargingMeterPin(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("pin_charging_meter", on).apply()

    /** Clears the active pack's glyph reference for a bucket; the plain percent number shows again. */
    fun clearChargeGlyph(ctx: Context, bucket: Int) = clearChargeGlyphIn(ctx, chargeActivePackId(ctx), bucket)

    fun clearChargeGlyphIn(ctx: Context, packId: String, bucket: Int) {
        p(ctx).edit().remove(packChargeIconKey(packId, bucket)).apply()
    }

    // ---- v2.7 two-packs-per-cable-state: the plug-in flash and shakes WHILE CHARGING read the
    // active pack; shakes ON BATTERY read the unplugged pack ("" = same pack as charging). Both
    // share the same pack registry, so a pack is just a named set of per-bucket slots.

    private const val CHARGE_UNPLUGGED_PACK = "charge_unplugged_pack"

    /** Pure (JVM tested): the pack id a flash reads for [charging]. Unplugged moments use the
     *  stored unplugged pack when set; everything else (plug-in, shakes while charging, and the
     *  unplugged fallback) reads the charging pack. */
    internal fun chargePackIdFor(storedUnplugged: String, pluggedId: String, charging: Boolean): String =
        if (!charging && storedUnplugged.isNotEmpty()) storedUnplugged else pluggedId

    /** The validated unplugged pack id: "" when unset or no longer in the registry (deleted packs
     *  fall back to the charging pack everywhere without a cleanup write). */
    fun chargeUnpluggedPackId(ctx: Context): String {
        val stored = p(ctx).getString(CHARGE_UNPLUGGED_PACK, "")!!
        return stored.takeIf { chargePacks(ctx).any { pack -> pack.id == it } } ?: ""
    }

    /** Selects the unplugged pack ("" = same as plugged). */
    fun setChargeUnpluggedPack(ctx: Context, id: String) {
        ensureChargePacks(ctx)
        p(ctx).edit().putString(CHARGE_UNPLUGGED_PACK, id).apply()
    }

    /** The saved glyph of the nearest bucket at or below [bucket] in [packId] (null = the active
     *  charging pack) - the charging editor's template prefill, mirroring [stepTemplate]. Scans
     *  EVERY percent so both granularities feed the nearest search. Null when the pack is empty. */
    fun chargeTemplate(ctx: Context, bucket: Int, packId: String? = null): CustomGlyph? {
        val pack = packId ?: chargeActivePackId(ctx)
        val drawn = (0..100).filter { chargeGlyphIdIn(ctx, pack, it).isNotEmpty() }
        val b = nearestBucket(drawn, bucket) ?: return null
        return customGlyphs(ctx).firstOrNull { it.id == chargeGlyphIdIn(ctx, pack, b) }
    }

    // ---- v2.7 game customization: the Coin toy's idle animation and both faces are gallery glyph
    // refs ("custom:<id>", "" = built-in); the Brick toy's level is one saved hex frame
    // ("" = built-in two rows). Dedicated keys: game customs never enter the packs or the gallery.

    private fun coinRef(ctx: Context, slot: String): String = p(ctx).getString("coin_$slot", "")!!

    /** The idle spin replacement ("custom:<glyphId>", "" = built-in spin). */
    fun coinIdleRef(ctx: Context): String = coinRef(ctx, "idle")

    /** The heads-face replacement (frame 0 shows on a heads result, "" = built-in H letter). */
    fun coinHeadsRef(ctx: Context): String = coinRef(ctx, "heads")

    /** The tails-face replacement (frame 0 shows on a tails result, "" = built-in T letter). */
    fun coinTailsRef(ctx: Context): String = coinRef(ctx, "tails")

    /** Saves a coin slot ref; [slot] is "idle", "heads" or "tails" (the identity, no name involved). */
    fun setCoinRef(ctx: Context, slot: String, ref: String) =
        p(ctx).edit().putString("coin_$slot", ref).apply()

    /** The drawn brick level as one v3 hex frame (169 dots, 2 chars per dot); "" = built-in rows.
     *  Lit dots above the paddle zone (row <= 9) inside the round window become bricks. */
    fun brickLevelHex(ctx: Context): String = p(ctx).getString("brick_level", "")!!
    fun setBrickLevelHex(ctx: Context, hex: String) = p(ctx).edit().putString("brick_level", hex).apply()

    /** Download progress style; Ring is the default. */
    fun downloadStyle(ctx: Context): VolumeStyle =
        p(ctx).getString("download_style", "RING")!!.let { s -> VolumeStyle.entries.firstOrNull { it.name == s } ?: VolumeStyle.RING }
    fun setDownloadStyle(ctx: Context, style: VolumeStyle) = p(ctx).edit().putString("download_style", style.name).apply()

    /** Visualizer style: bars, eq, pulse, radial, wave — or "custom:<glyphId>" (v2.2.1, same
     *  prefix convention as volume_style/customStyleKey; the glyph dances to the music). */
    fun visualizerStyle(ctx: Context): String = p(ctx).getString("visualizer_style", "bars")!!
    fun setVisualizerStyle(ctx: Context, style: String) = p(ctx).edit().putString("visualizer_style", style).apply()

    /** v2.2.1 app awareness: the visualizer include allowlist. Empty = All apps (default, legacy
     *  behaviour); non-empty = render only while the detected playing app package is on the list. */
    fun musicIncludeApps(ctx: Context): Set<String> = p(ctx).getStringSet("music_include_apps", emptySet())!!
    fun setMusicIncludeApps(ctx: Context, apps: Set<String>) = p(ctx).edit().putStringSet("music_include_apps", apps).apply()

    /** v2.3.1 no-mic mode: the visualizer never captures audio (no RECORD_AUDIO use, no mic
     *  indicator); frames follow the media session synthetically. v2.3.4 default TRUE = the
     *  dance runs without any capture; mic/projection capture is opt-in (stored choice). */
    fun musicNoMic(ctx: Context): Boolean = p(ctx).getBoolean("music_no_mic", true)
    fun setMusicNoMic(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("music_no_mic", on).apply()

    /** Pomodoro end sound, 1..7. */
    fun pomodoroSound(ctx: Context): Int = p(ctx).getInt("pomodoro_sound", 1).coerceIn(1, 7)
    fun setPomodoroSound(ctx: Context, n: Int) = p(ctx).edit().putInt("pomodoro_sound", n.coerceIn(1, 7)).apply()

    fun pomodoroWork(ctx: Context): Int = p(ctx).getInt("pomodoro_work", 25).coerceIn(1, 120)   // read-side clamp: the restore path writes raw
    fun pomodoroBreak(ctx: Context): Int = p(ctx).getInt("pomodoro_break", 5).coerceIn(1, 60)
    fun setPomodoro(ctx: Context, work: Int, brk: Int) = p(ctx).edit().putInt("pomodoro_work", work.coerceIn(1, 120))
        .putInt("pomodoro_break", brk.coerceIn(1, 60)).apply()

    fun onboardingDone(ctx: Context): Boolean = p(ctx).getBoolean("onboarding_done", false)
    fun setOnboardingDone(ctx: Context) = p(ctx).edit().putBoolean("onboarding_done", true).apply()

    // Custom glyphs: one line per glyph. v3 animated format "name|durMs|frame|frame..." (frame fields are
    // 2 hex digits per dot so brush brightness survives); v4 "name|d1,d2,...|frame|frame..." carries one
    // clamped (20..2000 ms) duration per frame when the count matches (imported GIFs); legacy v2 lines
    // "name|bits" read as 1 frame @200 ms. v3 stays the common case and the old-reader contract.
    private const val CUSTOMS = "custom_glyphs"

    fun customGlyphs(ctx: Context): List<CustomGlyph> = decodeGlyphStore(p(ctx).getString(CUSTOMS, "")!!)

    /** The raw glyph store string; lets callers cache decoded glyphs per store version (VisualizerService). */
    fun customGlyphStore(ctx: Context): String = p(ctx).getString(CUSTOMS, "")!!

    /** Names cannot break the pipe-separated store format: no '|', no line breaks, trimmed, at most 24 chars. */
    internal fun sanitizeGlyphName(name: String): String =
        name.replace(Regex("[|\r\n]"), "").trim().take(24)

    /** Pure store ops (JVM tested, used by the editor): parse, serialise, add or replace (same name). */
    internal fun decodeGlyphStore(store: String): List<CustomGlyph> = store.split('\n').filter { it.contains('|') }
        .mapNotNull(::decodeGlyphLine)

    /** One store line -> glyph, or null when the line is corrupt (skipped, never crashes the reader).
     *  v3 "name|durMs|hex..." (uniform, the common case) and v4 "name|d1,d2,...|hex..." (per-frame,
     *  only when the count matches) both decode; a malformed v4 list falls back to uniform. */
    internal fun decodeGlyphLine(line: String): CustomGlyph? {
        val parts = line.split('|')
        val name = parts.first()
        if (name.isEmpty()) return null
        return when {
            parts.size == 2 -> CustomGlyph("custom:$name", name, listOf(frameOf(parts[1])))   // legacy v2
            parts.size >= 3 -> {
                val frames = parts.drop(2).mapNotNull(::frameField)
                if (frames.isEmpty()) return null
                val field = parts[1]
                val perFrame = parseFrameDurList(field, frames.size)
                when {
                    perFrame != null -> CustomGlyph("custom:$name", name, frames, uniformDurOf(perFrame), perFrame)
                    field.contains(',') -> CustomGlyph("custom:$name", name, frames, malformedDurMs(field))
                    else -> {
                        val dur = field.toIntOrNull()?.coerceIn(MIN_FRAME_MS, MAX_FRAME_MS) ?: return null
                        CustomGlyph("custom:$name", name, frames, dur)
                    }
                }
            }
            else -> null
        }
    }

    /** store v4 field 2: "d1,d2,...,dn" -> one clamped (20..2000 ms) duration per frame; only when
     *  every entry parses and the count matches [frameCount]; null for v3 fields (no comma). */
    internal fun parseFrameDurList(field: String, frameCount: Int): List<Int>? {
        if (!field.contains(',')) return null
        val list = field.split(',').map { it.trim().toIntOrNull()?.coerceIn(V4_MIN_FRAME_MS, V4_MAX_FRAME_MS) ?: return null }
        return list.takeIf { it.size == frameCount }
    }

    /** The uniform duration standing in for a per-frame list: the mean clamped into the v3 store
     *  range (what v3-only consumers keep playing). */
    internal fun uniformDurOf(durs: List<Int>): Int =
        if (durs.isEmpty()) CustomGlyph.DEFAULT_FRAME_MS
        else (durs.sum().toDouble() / durs.size).roundToInt().coerceIn(MIN_FRAME_MS, MAX_FRAME_MS)

    /** A malformed v4 duration list falls back to uniform: the mean of its parseable entries
     *  (the editor default when none parse). */
    internal fun malformedDurMs(field: String): Int =
        field.split(',').mapNotNull { it.trim().toIntOrNull() }.let { if (it.isEmpty()) CustomGlyph.DEFAULT_FRAME_MS else uniformDurOf(it) }

    /** A frame field: v3 hex brightness (2*n*n chars) or a legacy v2 bits string (thresholded). */
    private fun frameField(s: String): Frame? = when {
        s.isEmpty() -> null
        s.length == 2 * 13 * 13 && s.all { it in "0123456789abcdefABCDEF" } -> frameOfHex(s.lowercase())
        else -> frameOf(s)
    }

    /** v3 lines stay the common output (old readers must never break): a valid per-frame list
     *  (same count as the frames) writes the v4 comma field, everything else the uniform field. */
    internal fun encodeGlyphStore(glyphs: List<CustomGlyph>): String =
        glyphs.joinToString("\n") { g ->
            val durField = g.frameDurMsList
                ?.takeIf { it.isNotEmpty() && it.size == g.frames.size }
                ?.joinToString(",") { it.coerceIn(V4_MIN_FRAME_MS, V4_MAX_FRAME_MS).toString() }
                ?: g.frameDurMs.toString()
            (listOf(g.name, durField) + g.frames.map { hexOf(it) }).joinToString("|")
        }

    /** Adds or replaces (same name); every save writes the v3 format, or v4 with [frameDurMsList]. */
    internal fun upsertGlyph(store: String, name: String, frames: List<Frame>, frameDurMs: Int = CustomGlyph.DEFAULT_FRAME_MS,
                             frameDurMsList: List<Int>? = null): String {
        val safe = sanitizeGlyphName(name)
        if (safe.isEmpty() || frames.isEmpty()) return store
        val kept = decodeGlyphStore(store).filter { it.name != safe }
        val body = encodeGlyphStore(kept)
        val glyph = CustomGlyph("custom:$safe", safe, frames, frameDurMs.coerceIn(MIN_FRAME_MS, MAX_FRAME_MS), frameDurMsList)
        val line = encodeGlyphStore(listOf(glyph))
        return if (body.isEmpty()) line else "$body\n$line"
    }

    internal fun upsertGlyph(store: String, name: String, frame: Frame): String = upsertGlyph(store, name, listOf(frame))

    fun addCustomGlyph(ctx: Context, name: String, frames: List<Frame>, frameDurMs: Int = CustomGlyph.DEFAULT_FRAME_MS,
                       frameDurMsList: List<Int>? = null) {
        p(ctx).edit().putString(CUSTOMS, upsertGlyph(p(ctx).getString(CUSTOMS, "")!!, name, frames, frameDurMs, frameDurMsList)).apply()
    }

    fun addCustomGlyph(ctx: Context, name: String, frame: Frame) = addCustomGlyph(ctx, name, listOf(frame))

    /** v2.3.3 import: replaces the whole store (mergeGlyphsOp output from GlyphFiles). */
    fun setCustomGlyphStore(ctx: Context, store: String) = p(ctx).edit().putString(CUSTOMS, store).apply()

    fun deleteCustomGlyph(ctx: Context, id: String) {
        val kept = decodeGlyphStore(p(ctx).getString(CUSTOMS, "")!!).filter { it.id != id }
        p(ctx).edit().putString(CUSTOMS, encodeGlyphStore(kept)).apply()
    }

    // ---- v2.3.3 full backup / restore ----

    /** The allowlisted settings snapshot for backupToJson (GlyphFiles): scalar allowlisted keys only. */
    fun backupSettings(ctx: Context): Map<String, String> = exportSettingsMap(p(ctx).all)

    /** Every drawn glyph of one pack: bucket -> frame (stepIcon reads the active pack only; the
     *  backup export needs all packs). */
    fun packStepIcons(ctx: Context, packId: String): Map<Int, Frame> =
        (0..160 step 10).mapNotNull { b ->
            p(ctx).getString(packStepIconKey(packId, b), null)?.let { hex -> decodeStepIcon(hex)?.let { b to it } }
        }.toMap()

    /** Restore: merges glyphs (collision rename) and packs (by id, genuinely new ones also get
     *  their step hexes), overwrites the allowlisted settings and restores the file's active pack
     *  when it survives the merge. Returns (glyphs in the file, packs added) for the feedback. */
    fun applyBackup(ctx: Context, data: BackupData): Pair<Int, Int> {
        volumePacks(ctx)   // bootstrap the registry before touching the raw stores
        val (glyphStore, _) = mergeGlyphsOp(p(ctx).getString(CUSTOMS, "")!!, data.glyphs)
        val (packStore, newPacks) = mergePacksOp(p(ctx).getString(PACKS, "")!!, data.packs)
        // known-but-locally-empty packs (fresh-install Default) adopt the file's drawn glyphs
        val knownIds = decodePacks(packStore).map { it.id }.toSet()
        val drawnIds = knownIds.filter { packStepIcons(ctx, it).isNotEmpty() }.toSet()
        val adopted = adoptablePackSteps(data.packs, knownIds, drawnIds)
        val fromFile = data.packs.firstOrNull { it.active }?.id
        val active = mergedActivePack(volumeActivePackId(ctx), fromFile, knownIds.toList())
        p(ctx).edit().apply {
            putString(CUSTOMS, glyphStore)
            putString(PACKS, packStore)
            if (active.isNotEmpty()) putString(ACTIVE_PACK, active)
            for (pack in newPacks) for ((bucket, hex) in pack.steps) putString(packStepIconKey(pack.id, bucket), hex)
            for (pack in adopted) for ((bucket, hex) in pack.steps) putString(packStepIconKey(pack.id, bucket), hex)
            for ((k, v) in data.settings) if (isBackupSettingKey(k)) applySetting(this, k, v)
        }.apply()
        return Pair(data.glyphs.size, newPacks.size)
    }

    private const val MIN_FRAME_MS = 50
    private const val MAX_FRAME_MS = 10000

    /** store v4 per-frame durations: the GIF-playable range (one LED refresh per 20 ms, nothing over 2 s). */
    internal const val V4_MIN_FRAME_MS = 20
    internal const val V4_MAX_FRAME_MS = 2000

    // wp:b1-automation
    // Master switch deliberately NOT here: it is toolEnabled(ctx, "automation") / setToolEnabled
    // (stored as tool_automation), so the existing anyToolEnabled keeps TriggerService alive
    // with zero edits. Everything below rides the same "open_glyph" prefs under wp:b1 keys.

    /** "Tell other apps" outbound switch (ACTION_TRIGGER broadcasts). */
    fun automationTellApps(ctx: Context): Boolean = p(ctx).getBoolean("wp:b1_tell_apps", false)
    fun setAutomationTellApps(ctx: Context, on: Boolean) =
        p(ctx).edit().putBoolean("wp:b1_tell_apps", on).apply()

    /** The automation API key: generated once, persisted; [regenerate] returns the new one. */
    fun automationKey(ctx: Context): String {
        var k = p(ctx).getString("wp:b1_key", null)
        if (k == null) {
            k = com.jero009.openglyph.automation.Automation.generateKey()
            p(ctx).edit().putString("wp:b1_key", k).apply()
        }
        return k
    }

    fun regenerateAutomationKey(ctx: Context): String {
        val k = com.jero009.openglyph.automation.Automation.generateKey()
        p(ctx).edit().putString("wp:b1_key", k).apply()
        return k
    }

    /** Wrong-key attempt timestamps, comma-separated; purged to the 7-day window on every write. */
    fun automationWrongKeys(ctx: Context): List<Long> =
        p(ctx).getString("wp:b1_wrong_keys", "")?.split(',')?.mapNotNull { it.toLongOrNull() } ?: emptyList()

    fun recordAutomationWrongKey(ctx: Context, nowMs: Long) {
        val next = com.jero009.openglyph.automation.Automation
            .recordWrongKey(nowMs, automationWrongKeys(ctx))
        p(ctx).edit().putString("wp:b1_wrong_keys", next.joinToString(",")).apply()
    }

    /** Named automation event store (`name|glyphRef|W|O` lines) the settings card edits. */
    fun automationEventsStore(ctx: Context): String = p(ctx).getString("wp:b1_events", "") ?: ""
    fun setAutomationEventsStore(ctx: Context, store: String) =
        p(ctx).edit().putString("wp:b1_events", store).apply()
    // /wp:b1-automation
    // wp:a1-shake
    /** One sensitivity for all three consumers: the WP-A1 pipeline maps it to per-sample delta
     *  thresholds (15/10/7, ShakeDetector), the game player to absolute magnitudes (30/25/20,
     *  Games.gameShakeThreshold). */
    fun shakeSensitivityRaw(ctx: Context): String = p(ctx).getString("shake_sensitivity", "medium") ?: "medium"
    fun setShakeSensitivityRaw(ctx: Context, raw: String) = p(ctx).edit().putString("shake_sensitivity", raw).apply()

    /** Optional short vibration when the shake fires. */
    fun shakeVibrate(ctx: Context): Boolean = p(ctx).getBoolean("shake_vibrate", false)
    fun setShakeVibrate(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("shake_vibrate", on).apply()
    // /wp:a1-shake

    // wp:a2-charging
    /** Charging trigger mode: "FLASH" | "HOLD" | "UNTIL_UNPLUG" (raw, in trigger_mode_charging;
     *  raw because TriggerMode is a 2-value enum and the third mode is charging-only). */
    fun chargingModeRaw(ctx: Context): String = p(ctx).getString("trigger_mode_charging", "FLASH") ?: "FLASH"
    fun setChargingModeRaw(ctx: Context, raw: String) = p(ctx).edit().putString("trigger_mode_charging", raw).apply()

    /** Optional battery ring composited around the AOD design while charging. */
    fun chargingRing(ctx: Context): Boolean = p(ctx).getBoolean("charging_ring", false)
    fun setChargingRing(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("charging_ring", on).apply()
    // /wp:a2-charging

    // wp:b5core-gestures
    /** WP-B5: the gestures master switch is the REAL tool key `tool_gestures`, so the existing
     *  anyToolEnabled keep-alive keeps TriggerService alive with gestures alone (zero
     *  TriggerService edits). Sensitivity/vibrate/screen-on/bindings live in gestures/GestureStore
     *  on the same 'open_glyph' prefs under wp:b5_ keys. */
    fun gesturesEnabled(ctx: Context): Boolean = toolEnabled(ctx, "gestures")
    fun setGesturesEnabled(ctx: Context, on: Boolean) = setToolEnabled(ctx, "gestures", on)
    // /wp:b5core-gestures

    // wp:a5-stepaside
    /** WP-A5 visualizer step-aside window length in seconds (valid 3/5/8/15, default 5). */
    fun visStepAsideS(ctx: Context): Int =
        stepAsideSecondsClamped(p(ctx).getInt("vis_step_aside_s", StepAside.DEFAULT_STEP_ASIDE_S))

    fun setVisStepAsideS(ctx: Context, s: Int) =
        p(ctx).edit().putInt("vis_step_aside_s", stepAsideSecondsClamped(s)).apply()

    /** WP-A5 step-aside scope: "calls" (default) or "calls+alerts". */
    fun visStepAsideScope(ctx: Context): String =
        stepAsideScopeClamped(p(ctx).getString("vis_step_aside_scope", StepAside.DEFAULT_SCOPE))

    fun setVisStepAsideScope(ctx: Context, scope: String) =
        p(ctx).edit().putString("vis_step_aside_scope", stepAsideScopeClamped(scope)).apply()
    // /wp:a5-stepaside

    // wp:b3-rules
    /** WP-B3: the rules master switch is the REAL tool key `tool_rules` (via the existing
     *  toolEnabled/setToolEnabled, so the anyToolEnabled keep-alive holds - same pattern as
     *  tool_gestures). Rule lines live in rules/RuleStore under the wp:b3_ keys. */
    fun rulesEnabled(ctx: Context): Boolean = toolEnabled(ctx, "rules")
    fun setRulesEnabled(ctx: Context, on: Boolean) = setToolEnabled(ctx, "rules", on)
    // /wp:b3-rules

    // wp:a4-volhold
    /** WP-A4: hold after the LAST volume event, in ms (valid 0 or 2000, default 2000). Read-side
     *  clamp: the restore path writes raw. 0 = the legacy volumeSeconds window only. */
    fun volumeHoldMs(ctx: Context): Int = volumeHoldClamped(p(ctx).getInt("volume_hold_ms", 2000))

    fun setVolumeHoldMs(ctx: Context, ms: Int) =
        p(ctx).edit().putInt("volume_hold_ms", volumeHoldClamped(ms)).apply()
    // /wp:a4-volhold

    // wp:b9-beat
    /** WP-B9 beat: the rule/theme store lives in beat/BeatStore on the SAME 'open_glyph' prefs
     *  under wp:b9_ keys (LyricsStore pattern - no new schema here). These accessors exist so
     *  service/UI reads go through Settings like every other tool knob: beat's OWN tool-path
     *  low-battery floor (5..100, default 15 - NOT the A8 toy floor key) and the beat-sync
     *  switch (default OFF). */
    fun beatLowBatteryFloor(ctx: Context): Int = BeatStore.lowBatteryFloor(ctx)
    fun setBeatLowBatteryFloor(ctx: Context, v: Int) = BeatStore.setLowBatteryFloor(ctx, v)
    fun beatSyncEnabled(ctx: Context): Boolean = BeatStore.syncEnabled(ctx)
    fun setBeatSyncEnabled(ctx: Context, on: Boolean) = BeatStore.setSyncEnabled(ctx, on)
    fun beatPauseHoldMs(ctx: Context): Long = BeatStore.pauseHoldMs(ctx)
    fun setBeatPauseHoldMs(ctx: Context, ms: Long) = BeatStore.setPauseHoldMs(ctx, ms)
    // /wp:b9-beat

    // wp:b11-widgets
    /** WP-B11 widget pack rotation: the pack/mode store lives in widget/RotationJobs.kt
     *  (RotationStore, PresetsStore pattern) on the widget prefs under wp:b11_ keys.
     *  These accessors keep service/UI reads going through Settings like every knob. */
    fun widgetRotationMode(ctx: Context, widgetId: Int): String =
        com.jero009.openglyph.widget.RotationStore.mode(ctx, widgetId)
    fun setWidgetRotationMode(ctx: Context, widgetId: Int, mode: String) {
        com.jero009.openglyph.widget.RotationStore.setMode(ctx, widgetId, mode)
        com.jero009.openglyph.widget.RotationJobs.schedule(ctx, widgetId)
    }
    fun widgetRotationPack(ctx: Context, widgetId: Int): List<String> =
        com.jero009.openglyph.widget.RotationStore.pack(ctx, widgetId)
    fun setWidgetRotationPack(ctx: Context, widgetId: Int, pack: List<String>) =
        com.jero009.openglyph.widget.RotationStore.setPack(ctx, widgetId, pack)
    fun widgetRotationNextDesign(ctx: Context, widgetId: Int): String? {
        val pack = com.jero009.openglyph.widget.RotationStore.pack(ctx, widgetId)
        if (pack.isEmpty()) return null
        return pack[com.jero009.openglyph.widget.RotationStore.nextPosition(
            pack, com.jero009.openglyph.widget.RotationStore.position(ctx, widgetId))]
    }
    // /wp:b11-widgets
    // wp:b12-editor
    /** WP-B12 editor autosave (Museum parity): OFF by default; the switch in the editor's
     *  SAFEGUARD panel writes this key only on user action. The draft document itself lives
     *  under `editor_autosave_doc` (JSON: name + hex frames + duration), written by the
     *  editor while autosave is on; never part of the glyph store (D4). */
    fun autosaveEnabled(ctx: Context): Boolean = p(ctx).getBoolean("editor_autosave", false)

    fun setAutosaveEnabled(ctx: Context, on: Boolean) =
        p(ctx).edit().putBoolean("editor_autosave", on).apply()

    fun editorDraft(ctx: Context): String? = p(ctx).getString("editor_autosave_doc", null)

    fun setEditorDraft(ctx: Context, doc: String?) =
        p(ctx).edit().putString("editor_autosave_doc", doc).apply()
    // /wp:b12-editor
}
