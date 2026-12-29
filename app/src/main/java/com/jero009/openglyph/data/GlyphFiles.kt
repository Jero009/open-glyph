package com.jero009.openglyph.data

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.matrix.frameOfHex
import com.jero009.openglyph.matrix.hexOf
import com.jero009.openglyph.matrix.inCircle

/**
 * v2.3.3 file formats, pure codecs + merge ops (JVM tested, no Android types).
 *
 * Single glyph file `.glyph`: `{"version":1,"type":"design|icon","name":"...","frames":[{"durMs":200,"hex":"..."},...]}`;
 * hex is the existing 169-dot frame encoding (2 chars per dot, as in the store).
 * Backup file `.glyphbackup`: `{"version":1,"glyphs":[...],"volumePacks":[{"id","name","active","steps":{bucket:hex}}],
 * "settings":{key:value}}` — settings are an explicit allowlist; the pack registry and the active
 * pack travel inside volumePacks, everything else scalar.
 */

const val GLYPH_FORMAT_VERSION = 1
const val GLYPH_TYPE_DESIGN = "design"
const val GLYPH_TYPE_ICON = "icon"

/** One exported glyph document: the `.glyph` payload in typed form. [frameDurMsList] (store v4)
 *  carries one duration per frame; null = the uniform v3 case. */
data class GlyphDoc(val name: String, val type: String, val frames: List<Frame>, val frameDurMs: Int,
                    val frameDurMsList: List<Int>? = null)

/** A saved glyph as its export document: store-v4 glyphs keep their per-frame durations so the
 *  backup round trip cannot flatten an imported GIF back to uniform playback. */
fun glyphDocOf(g: com.jero009.openglyph.data.CustomGlyph, type: String = GLYPH_TYPE_DESIGN): GlyphDoc =
    GlyphDoc(g.name, type, g.frames, g.frameDurMs, g.frameDurMsList)

sealed interface GlyphParseResult {
    data class Ok(val doc: GlyphDoc) : GlyphParseResult
    data object TooNew : GlyphParseResult
    data object Malformed : GlyphParseResult
}

/** One exported volume pack: registry entry plus its drawn step icons (bucket -> hex field). */
data class BackupPack(val id: String, val name: String, val active: Boolean, val steps: Map<Int, String>)

/** One parsed backup: glyphs, packs and the allowlisted settings snapshot. */
data class BackupData(val glyphs: List<GlyphDoc>, val packs: List<BackupPack>, val settings: Map<String, String>)

sealed interface BackupParseResult {
    data class Ok(val data: BackupData) : BackupParseResult
    data object TooNew : BackupParseResult
    data object Malformed : BackupParseResult
}

// ---- single glyph codec ----

fun glyphToJson(name: String, type: String, frames: List<Frame>, frameDurMs: Int,
                frameDurMsList: List<Int>? = null): String {
    val durs = perFrameDurList(frames.size, frameDurMs, frameDurMsList)
    val fs = frames.mapIndexed { i, f -> "{\"durMs\":${durs[i]},\"hex\":\"${hexOf(f)}\"}" }.joinToString(",")
    return "{\"version\":$GLYPH_FORMAT_VERSION,\"type\":\"${jsonEscape(type)}\"," +
        "\"name\":\"${jsonEscape(name)}\",\"frames\":[$fs]}"
}

fun parseGlyphJson(text: String): GlyphParseResult {
    val root = MiniJson.parse(text) as? Json.Obj ?: return GlyphParseResult.Malformed
    val version = root.obj("version")?.int ?: return GlyphParseResult.Malformed
    if (version < 1) return GlyphParseResult.Malformed
    if (version > GLYPH_FORMAT_VERSION) return GlyphParseResult.TooNew
    return parseGlyphEntry(root)?.let { GlyphParseResult.Ok(it) } ?: GlyphParseResult.Malformed
}

/** The glyph entry shared by the single file (inside version) and the backup's glyphs array.
 *  Frames carrying distinct durMs values are a store-v4 glyph: the per-frame list (clamped into
 *  the v4 range) is rebuilt; all-equal durations stay the uniform v3 case (today's contract). */
internal fun parseGlyphEntry(obj: Json.Obj): GlyphDoc? {
    val type = obj.obj("type")?.str ?: return null
    if (type != GLYPH_TYPE_DESIGN && type != GLYPH_TYPE_ICON) return null
    val name = obj.obj("name")?.str ?: return null
    val framesArr = obj.obj("frames")?.arr ?: return null
    if (framesArr.isEmpty()) return null
    val frames = ArrayList<Frame>(framesArr.size)
    val durs = ArrayList<Int>(framesArr.size)
    for (f in framesArr) {
        val fo = f as? Json.Obj ?: return null
        val dur = fo.obj("durMs")?.int ?: return null
        val hex = fo.obj("hex")?.str ?: return null
        frames.add(validFrameHex(hex) ?: return null)
        durs.add(dur)
    }
    val perFrame = if (durs.size > 1 && durs.distinct().size > 1)
        durs.map { it.coerceIn(Settings.V4_MIN_FRAME_MS, Settings.V4_MAX_FRAME_MS) } else null
    val uniform = (perFrame?.let { Settings.uniformDurOf(it) } ?: durs.first().coerceIn(MIN_FRAME_MS, MAX_FRAME_MS))
    val safeName = Settings.sanitizeGlyphName(name).ifEmpty { "glyph" }
    return GlyphDoc(safeName, type, frames, uniform, perFrame)
}

// ---- backup codec ----

fun backupToJson(glyphs: List<GlyphDoc>, packs: List<BackupPack>, settings: Map<String, String>): String {
    val gs = glyphs.joinToString(",") { g ->
        val durs = perFrameDurList(g.frames.size, g.frameDurMs, g.frameDurMsList)
        val fs = g.frames.mapIndexed { i, f -> "{\"durMs\":${durs[i]},\"hex\":\"${hexOf(f)}\"}" }.joinToString(",")
        "{\"type\":\"${jsonEscape(g.type)}\",\"name\":\"${jsonEscape(g.name)}\",\"frames\":[$fs]}"
    }
    val ps = packs.joinToString(",") { p ->
        val steps = p.steps.entries.joinToString(",") { (b, hex) -> "\"${b.coerceIn(0, 160)}\":\"${hex.lowercase()}\"" }
        "{\"id\":\"${jsonEscape(p.id)}\",\"name\":\"${jsonEscape(p.name)}\",\"active\":${p.active},\"steps\":{$steps}}"
    }
    val ss = settings.entries.joinToString(",") { (k, v) -> "\"${jsonEscape(k)}\":\"${jsonEscape(v)}\"" }
    return "{\"version\":$GLYPH_FORMAT_VERSION,\"glyphs\":[$gs],\"volumePacks\":[$ps],\"settings\":{$ss}}"
}

fun parseBackupJson(text: String): BackupParseResult {
    val root = MiniJson.parse(text) as? Json.Obj ?: return BackupParseResult.Malformed
    val version = root.obj("version")?.int ?: return BackupParseResult.Malformed
    if (version < 1) return BackupParseResult.Malformed
    if (version > GLYPH_FORMAT_VERSION) return BackupParseResult.TooNew
    val glyphs = (root.obj("glyphs")?.arr ?: emptyList())
        .mapNotNull { it as? Json.Obj }.mapNotNull(::parseGlyphEntry)
    val packs = (root.obj("volumePacks")?.arr ?: emptyList()).mapNotNull(::parsePackEntry)
    val settings = LinkedHashMap<String, String>()
    for ((k, v) in (root.obj("settings") as? Json.Obj)?.map ?: emptyMap()) {
        when (v) {
            is Json.Str -> settings[k] = v.v
            is Json.Bool -> settings[k] = v.v.toString()
            is Json.Num -> settings[k] = v.v.toLong().let { n -> if (n.toDouble() == v.v) n.toString() else v.v.toString() }
            else -> {}   // arrays / null / nested objects never travel in settings
        }
    }
    return BackupParseResult.Ok(BackupData(glyphs, packs, settings))
}

/** Import files larger than this are rejected before being read into memory (hostile-file guard). */
const val MAX_IMPORT_CHARS = 200_000
private const val MAX_JSON_DEPTH = 64

/** Reads at most [max] chars; null when the source is larger (or max <= 0). Never reads it all. */
fun readTextCapped(reader: java.io.Reader, max: Int = MAX_IMPORT_CHARS): String? {
    if (max <= 0) return null
    val buf = CharArray(max + 1)
    var n = 0
    while (n <= max) {
        val r = reader.read(buf, n, buf.size - n)
        if (r < 0) break
        n += r
        if (n > max) return null
    }
    return String(buf, 0, n)
}

private fun parsePackEntry(v: Json): BackupPack? {
    val o = v as? Json.Obj ?: return null
    val rawId = o.obj("id")?.str ?: return null
    if (rawId.contains(Regex("[|\r\n]"))) return null   // store-unsafe id: skip the pack
    val id = Settings.sanitizePackName(rawId)
    if (id.isEmpty()) return null
    val name = Settings.sanitizePackName(o.obj("name")?.str ?: "").ifEmpty { id }
    val active = o.obj("active")?.bool ?: false
    val steps = LinkedHashMap<Int, String>()
    for ((k, sv) in (o.obj("steps") as? Json.Obj)?.map ?: emptyMap()) {
        val bucket = k.toIntOrNull()?.coerceIn(0, 160) ?: return null
        val hex = sv.str ?: return null
        steps[bucket] = validFrameHex(hex)?.let { hex.lowercase() } ?: return null
    }
    return BackupPack(id, name, active, steps)
}

// ---- settings allowlist ----

/** Keys a backup restores: the AOD design, volume/download/visualizer styles, the
 *  pomodoro numbers, tool enables, trigger modes/icons/inverts. Custom glyphs and the pack
 *  registry travel in their own sections; unknown keys stay local ("brightness" died in 2.6.1
 *  - old backups carrying it restore as an ignored unknown key). */
internal val BACKUP_SETTING_KEYS = setOf(
    "aod_design", "volume_style", "volume_seconds", "download_style",
    "visualizer_style", "music_no_mic", "pomodoro_sound", "pomodoro_work", "pomodoro_break",
)

internal fun isBackupSettingKey(key: String): Boolean = when {
    key in BACKUP_SETTING_KEYS -> true
    key.startsWith("tool_") -> true
    key.startsWith("trigger_mode_") -> true
    key.startsWith("trigger_invert_") -> true
    key.startsWith("icon:") -> true
    else -> false
}

/** The backup snapshot of a preferences dump: allowlisted keys only, values normalised to strings
 *  (booleans -> "true"/"false", whole numbers -> decimal). Sets and anything else never leave. */
internal fun exportSettingsMap(all: Map<String, *>): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for ((k, v) in all) {
        if (!isBackupSettingKey(k)) continue
        when (v) {
            is Boolean -> out[k] = v.toString()
            is Int -> out[k] = v.toString()
            is Long -> out[k] = v.toString()
            is String -> out[k] = v
            else -> {}
        }
    }
    return out
}

/** Restore typing: which allowlisted keys are ints / booleans, everything else is a string. */
internal val BACKUP_INT_KEYS = setOf("volume_seconds", "pomodoro_sound", "pomodoro_work", "pomodoro_break")
internal val BACKUP_BOOL_KEYS = setOf("music_no_mic")

/** Pure (JVM tested): a restored int setting gets the same clamp its setter applies - a corrupt
 *  or hostile backup must not write an unclamped value past the write-side check. */
internal fun clampBackupInt(key: String, v: Int): Int = when (key) {
    "volume_seconds" -> v.coerceIn(1, 10)
    "pomodoro_sound" -> v.coerceIn(1, 7)
    "pomodoro_work" -> v.coerceIn(1, 120)
    "pomodoro_break" -> v.coerceIn(1, 60)
    else -> v
}

internal fun applySetting(edit: android.content.SharedPreferences.Editor, key: String, raw: String) {
    fun bool(): Boolean? = raw.toBooleanStrictOrNull()
    when {
        key in BACKUP_INT_KEYS -> raw.toIntOrNull()?.let { edit.putInt(key, clampBackupInt(key, it)) }
        key in BACKUP_BOOL_KEYS -> bool()?.let { edit.putBoolean(key, it) }
        key.startsWith("tool_") -> bool()?.let { edit.putBoolean(key, it) }
        key.startsWith("trigger_invert_") -> bool()?.let { edit.putBoolean(key, it) }
        else -> edit.putString(key, raw)
    }
}

// ---- merge semantics ----

/** Pure: the desired glyph name, or the first free "Name (2)", "Name (3)", ... variant. */
internal fun uniqueGlyphName(existing: Collection<String>, desired: String): String {
    if (desired !in existing) return desired
    var n = 2
    while ("$desired ($n)" in existing) n++
    return "$desired ($n)"
}

/** Pure: merges imported glyph docs into a custom-store string; name collisions get " (2)"
 *  suffixes. Returns the new store plus the final names in import order. */
internal fun mergeGlyphsOp(store: String, docs: List<GlyphDoc>): Pair<String, List<String>> {
    val glyphs = Settings.decodeGlyphStore(store).toMutableList()
    val names = ArrayList<String>(docs.size)
    for (doc in docs) {
        val clean = Settings.sanitizeGlyphName(doc.name).ifEmpty { "glyph" }
        val name = uniqueGlyphName(glyphs.map { it.name }, clean)
        glyphs.add(CustomGlyph("custom:$name", name, doc.frames, doc.frameDurMs, doc.frameDurMsList))
        names.add(name)
    }
    return Pair(Settings.encodeGlyphStore(glyphs), names)
}

/** Pure: merges pack entries into a registry store string; packs with new (sanitised) ids are
 *  appended with their step icons, known ids keep the local pack. Returns the new registry store
 *  plus the entries that are genuinely new (their step icons still need to be written). */
internal fun mergePacksOp(store: String, incoming: List<BackupPack>): Pair<String, List<BackupPack>> {
    val registry = Settings.decodePacks(store).toMutableList()
    val newPacks = ArrayList<BackupPack>()
    for (p in incoming) {
        val id = Settings.sanitizePackName(p.id)
        if (id.isEmpty() || registry.any { it.id == id }) continue
        val name = Settings.sanitizePackName(p.name).ifEmpty { id }
        registry.add(Settings.VolumePack(id, name))
        newPacks.add(BackupPack(id, name, p.active, p.steps))
    }
    return Pair(Settings.encodePacks(registry), newPacks)
}

/** Pure: backup packs whose step glyphs should be ADOPTED into known, locally-empty packs.
 *  mergePacksOp skips known ids - but on a fresh install the bootstrapped "Default" pack is
 *  known AND empty, and dropping the file's Default glyphs lost the primary restore scenario.
 *  Adoption never touches locally drawn packs and skips entries without steps. */
internal fun adoptablePackSteps(incoming: List<BackupPack>, knownIds: Set<String>, drawnIds: Set<String>): List<BackupPack> =
    incoming.mapNotNull { p ->
        val id = Settings.sanitizePackName(p.id)
        if (id.isEmpty() || id !in knownIds || id in drawnIds || p.steps.isEmpty()) null else p
    }

/** Pure: the active pack after a restore — the file's id when it exists in the merged registry,
 *  otherwise the current one ("" when there is nothing). */
internal fun mergedActivePack(current: String, fromFile: String?, mergedIds: List<String>): String =
    if (fromFile != null && mergedIds.contains(fromFile)) fromFile else current

// ---- filename sanitizing ----

/** A share-sheet filename from a glyph name: separators, reserved and control chars out, trimmed,
 *  no trailing dots (Windows hygiene), at most 48 chars, never empty ("glyph" fallback). Unicode stays. */
fun sanitizeFileName(name: String): String {
    val cleaned = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "").trim().trimEnd('.').trim()
        .let { it.trimEnd('.').trim().ifEmpty { it } }
    return cleaned.take(48).trimEnd('.', ' ').ifEmpty { "glyph" }
}

// ---- shared frame helpers ----

private const val MIN_FRAME_MS = 50
private const val MAX_FRAME_MS = 10000

/** The durMs written per frame: the store-v4 per-frame list when it matches the frames (v4 range,
 *  so every imported GIF duration survives the round trip exactly), the clamped uniform duration
 *  otherwise (unchanged output for v3 glyphs and pre-v4 backups). */
internal fun perFrameDurList(frameCount: Int, frameDurMs: Int, frameDurMsList: List<Int>?): List<Int> =
    if (frameDurMsList != null && frameCount > 1 && frameDurMsList.size == frameCount)
        frameDurMsList.map { it.coerceIn(Settings.V4_MIN_FRAME_MS, Settings.V4_MAX_FRAME_MS) }
    else List(frameCount) { frameDurMs.coerceIn(MIN_FRAME_MS, MAX_FRAME_MS) }

/** A full 169-dot hex frame field (2 chars per dot), any case; null otherwise. */
internal fun validFrameHex(hex: String): Frame? =
    if (hex.length == 2 * 13 * 13 && hex.all { it in "0123456789abcdefABCDEF" }) frameOfHex(hex.lowercase()) else null

// ---- minimal JSON reader ----

/** The subset of JSON the two file formats need: objects, arrays, strings (with escapes),
 *  numbers, booleans, null. Pure; any syntax error yields null. */
internal sealed interface Json {
    data class Obj(val map: Map<String, Json>) : Json
    data class Arr(val items: List<Json>) : Json
    data class Str(val v: String) : Json
    data class Num(val v: Double) : Json
    data class Bool(val v: Boolean) : Json
    data object Null : Json

    fun obj(key: String): Json? = (this as? Obj)?.map?.get(key)
    val str: String? get() = (this as? Str)?.v
    val int: Int? get() = (this as? Num)?.v?.takeIf { d -> d == d.toLong().toDouble() }?.toInt()
    val bool: Boolean? get() = (this as? Bool)?.v
    val arr: List<Json>? get() = (this as? Arr)?.items
}

internal object MiniJson {
    /** Parses one complete JSON document; null on any syntax error or trailing garbage. */
    fun parse(s: String): Json? = Parser(s).run {
        parseValue()?.takeIf { ws(); atEnd() }
    }
}

private fun jsonEscape(s: String): String = buildString {
    for (c in s) when (c) {
        '"' -> append("\\\"")
        '\\' -> append("\\\\")
        '\n' -> append("\\n")
        '\r' -> append("\\r")
        '\t' -> append("\\t")
        else -> if (c.code < 0x20) append("\\u%04x".format(c.code)) else append(c)
    }
}

private class Parser(private val s: String) {
    private var i = 0
    fun atEnd() = i >= s.length
    fun ws() { while (!atEnd() && s[i] in " \t\r\n") i++ }

    private var depth = 0

    fun parseValue(): Json? {
        ws()
        if (atEnd()) return null
        return when (s[i]) {
            '{' -> parseObj()
            '[' -> parseArr()
            '"' -> Json.Str(parseString() ?: return null)
            't' -> literal("true", Json.Bool(true))
            'f' -> literal("false", Json.Bool(false))
            'n' -> literal("null", Json.Null)
            else -> parseNum()
        }
    }

    private fun literal(word: String, v: Json): Json? =
        if (s.startsWith(word, i)) { i += word.length; v } else null

    private fun parseObj(): Json? {
        if (++depth > MAX_JSON_DEPTH) { depth--; return null }   // hostile nesting: Malformed, not SOE
        i++   // '{'
        val map = LinkedHashMap<String, Json>()
        ws()
        if (!atEnd() && s[i] == '}') { i++; depth--; return Json.Obj(map) }
        while (true) {
            ws()
            if (atEnd() || s[i] != '"') return null
            val key = parseString() ?: return null
            ws()
            if (atEnd() || s[i] != ':') return null
            i++
            map[key] = parseValue() ?: return null
            ws()
            if (atEnd()) return null
            when (s[i]) {
                ',' -> i++
                '}' -> { i++; return Json.Obj(map) }
                else -> return null
            }
        }
    }

    private fun parseArr(): Json? {
        if (++depth > MAX_JSON_DEPTH) { depth--; return null }   // hostile nesting: Malformed, not SOE
        i++   // '['
        val items = ArrayList<Json>()
        ws()
        if (!atEnd() && s[i] == ']') { i++; depth--; return Json.Arr(items) }
        while (true) {
            items.add(parseValue() ?: return null)
            ws()
            if (atEnd()) return null
            when (s[i]) {
                ',' -> i++
                ']' -> { i++; depth--; return Json.Arr(items) }
                else -> { depth--; return null }
            }
        }
    }

    private fun parseString(): String? {
        i++   // '"'
        val b = StringBuilder()
        while (true) {
            if (atEnd()) return null
            when (val c = s[i]) {
                '"' -> { i++; return b.toString() }
                '\\' -> {
                    i++
                    if (atEnd()) return null
                    when (val e = s[i]) {
                        '"' -> b.append('"')
                        '\\' -> b.append('\\')
                        '/' -> b.append('/')
                        'b' -> b.append('\b')
                        'f' -> b.append('\u000C')
                        'n' -> b.append('\n')
                        'r' -> b.append('\r')
                        't' -> b.append('\t')
                        'u' -> {
                            if (i + 4 >= s.length) return null
                            val cp = s.substring(i + 1, i + 5).toIntOrNull(16) ?: return null
                            b.append(cp.toChar())
                            i += 4
                        }
                        else -> return null
                    }
                    i++
                }
                else -> {
                    if (c.code < 0x20) return null
                    b.append(c); i++
                }
            }
        }
    }

    private fun parseNum(): Json? {
        val start = i
        if (!atEnd() && s[i] == '-') i++
        var digits = false
        while (!atEnd() && (s[i] in "0123456789" || s[i] in ".eE+-")) {
            if (s[i] in "0123456789") digits = true
            i++
        }
        if (!digits) return null
        return s.substring(start, i).toDoubleOrNull()?.let(Json::Num)
    }
}

// ---- Glyph Museum design JSON (WP-A6) ----
//
// Museum schema: {"v":1|4,"frames":[{"d":ms,"p":[brightness ...]}]}. A `p` array holds the
// VISIBLE dots of a round matrix, row-major: 137 for 13x13 (this build), 489 for 25x25.
// Import maps a 489 array onto a 13x13 build by a pure box decimate (below); everything else
// about the array is malformed. Mirrors parseGlyphJson's result/error style exactly.

/** Pure (JVM tested): the first [p.size] brightness values laid onto the visible dots of a round
 *  nxn grid, row-major (inCircle walk). Null unless p matches the visible count exactly —
 *  137 on 13x13. Hidden dots stay 0; values clamp into 0..255. */
fun unpackVisible(p: List<Int>, n: Int): Frame? {
    val count = (0 until n * n).count { inCircle(n, it % n, it / n) }
    if (p.size != count) return null
    val f = Frame(n * n)
    var k = 0
    for (i in 0 until n * n) if (inCircle(n, i % n, i / n)) f[i] = p[k++].coerceIn(0, WHITE)
    return f
}

/** Pure (JVM tested): the inverse of [unpackVisible] — the visible dots of a frame, row-major. */
fun packVisible(frame: Frame, n: Int): List<Int> =
    (0 until n * n).filter { inCircle(n, it % n, it / n) }.map { frame[it].coerceIn(0, WHITE) }

/** Pure (JVM tested, documented rule): a 25x25 Museum array (489 visible dots) decimated to a
 *  13x13 frame. Each 13-cell covers the 25x25 source cells x in [x*25/13, (x+1)*25/13) (same
 *  for y); the target value is the MEAN of the covered cells that are VISIBLE on the 25x25
 *  circle (rounded to nearest), 0 when none are. A 13-cell whose covered cells contain no
 *  VISIBLE source dot (the extreme edge cells — 25x25's circle is inside theirs) falls back to
 *  the nearest visible source dot. Visible-only averaging keeps an all-255
 *  source all-255 after decimation — hidden corner cells would otherwise drag edge dots down.
 *  This approximates Museum's rescale-to-fit; WP-B13 may upgrade to proper rescale/centre. */
fun decimate25to13(p: List<Int>): Frame? {
    val src = unpackVisible(p, 25) ?: return null
    val f = Frame(13 * 13)
    for (y in 0 until 13) for (x in 0 until 13) {
        var sum = 0L; var count = 0
        for (sy in y * 25 / 13 until (y + 1) * 25 / 13) for (sx in x * 25 / 13 until (x + 1) * 25 / 13) {
            if (!inCircle(25, sx, sy)) continue
            sum += src[sy * 25 + sx]; count++
        }
        if (count > 0) { f[y * 13 + x] = ((sum / count + 0.5).toInt()).coerceIn(0, WHITE); continue }
        // nearest visible 25x25 dot to this cell's centre (edge fallback, keeps all-255 all-255)
        val cx = (2 * x + 1) * 25 / 26.0; val cy = (2 * y + 1) * 25 / 26.0
        var best = -1; var bestD = Double.MAX_VALUE
        for (sy in 0 until 25) for (sx in 0 until 25) {
            if (!inCircle(25, sx, sy)) continue
            val d = (sx - cx) * (sx - cx) + (sy - cy) * (sy - cy)
            if (d < bestD) { bestD = d; best = sy * 25 + sx }
        }
        f[y * 13 + x] = if (best >= 0) src[best] else 0
    }
    return f
}

/** Parses a Glyph Museum design JSON into a glyph doc: `p` arrays of 137 unpack 1:1 onto the
 *  visible dots, arrays of 489 decimate 25->13, any other array (or non-numeric entry) is
 *  Malformed. Durations clamp into the store v4 range (20..2000 ms); values clamp 0..255.
 *  Never throws — hostile input (garbage, over-deep nesting, over [MAX_IMPORT_CHARS] chars)
 *  comes back Malformed, mirroring [parseGlyphJson]. v>4 is TooNew. */
fun museumJson(raw: String): GlyphParseResult {
    if (raw.length > MAX_IMPORT_CHARS) return GlyphParseResult.Malformed
    val root = MiniJson.parse(raw) as? Json.Obj ?: return GlyphParseResult.Malformed
    val v = root.obj("v")?.int ?: return GlyphParseResult.Malformed
    if (v < 1) return GlyphParseResult.Malformed
    if (v > 4) return GlyphParseResult.TooNew
    val framesArr = root.obj("frames")?.arr ?: return GlyphParseResult.Malformed
    if (framesArr.isEmpty()) return GlyphParseResult.Malformed
    val frames = ArrayList<Frame>(framesArr.size)
    val durs = ArrayList<Int>(framesArr.size)
    for (f in framesArr) {
        val fo = f as? Json.Obj ?: return GlyphParseResult.Malformed
        val d = fo.obj("d")?.int ?: return GlyphParseResult.Malformed
        val pArr = fo.obj("p")?.arr ?: return GlyphParseResult.Malformed
        val p = pArr.map { (it as? Json.Num)?.int ?: return GlyphParseResult.Malformed }
        val frame = if (p.size == 137) unpackVisible(p, 13)
            else if (p.size == 489) decimate25to13(p)
            else return GlyphParseResult.Malformed
        frames.add(frame ?: return GlyphParseResult.Malformed)
        durs.add(d.coerceIn(Settings.V4_MIN_FRAME_MS, Settings.V4_MAX_FRAME_MS))
    }
    val perFrame = if (durs.size > 1 && durs.distinct().size > 1) durs else null
    val uniform = perFrame?.first() ?: durs.first()
    return GlyphParseResult.Ok(GlyphDoc("museum", GLYPH_TYPE_DESIGN, frames, uniform, perFrame))
}

/** Export: any glyph as a Glyph Museum v4 file — 137 visible dots per frame, one `d` per frame
 *  from the store-v4 per-frame durations (uniform glyphs write their uniform duration). */
fun glyphToMuseumJson(glyph: CustomGlyph): String {
    val durs = perFrameDurList(glyph.frames.size, glyph.frameDurMs, glyph.frameDurMsList)
    val fs = glyph.frames.mapIndexed { i, f ->
        "{\"d\":${durs[i]},\"p\":[${packVisible(f, 13).joinToString(",")}]}"
    }.joinToString(",")
    return "{\"v\":4,\"frames\":[$fs]}"
}
