package com.jero009.openglyph.alerts

import android.content.Context
import com.jero009.openglyph.alerts.AlertRuleStore.escape
import com.jero009.openglyph.alerts.AlertRuleStore.unescape

/**
 * WP-B4b per-rule store on top of the B4a core. Each rule is ONE line on the
 * "open_glyph" SharedPreferences under the single key alert_rule_list, |-separated fields:
 * id|name|enabled|essential|source|glyphRef|text|useSenderName|match|durationRaw|durationValue|speed|loop
 * name/text are sanitised ('|' and '\n' become spaces); the match field escapes its own
 * specials (apps entries legitimately contain '|'). Corrupt lines are skipped, never crash.
 */
data class AlertRuleDef(
    val id: String,
    val name: String,
    val enabled: Boolean,
    val essential: Boolean,
    val source: String,           // GLYPH | PRESET | TEXT
    val glyphRef: String,         // "custom:<glyphId>" (GLYPH) or a built-in design id (PRESET)
    val text: String,             // TEXT source
    val useSenderName: Boolean,
    val match: AlertRules,
    val durationRaw: String,      // SECONDS | LOOPS | UNTIL_DISMISS | UNTIL_UNLOCK
    val durationValue: Int,
    val speed: Float,             // 0.5..2.0
    val loop: String,             // FORWARD | REVERSE | PINGPONG (stored only for a later WP)
)

object AlertRuleStore {

    private const val KEY = "alert_rule_list"

    private fun p(ctx: Context) = ctx.getSharedPreferences("open_glyph", Context.MODE_PRIVATE)

    fun list(ctx: Context): List<AlertRuleDef> = decodeList(p(ctx).getString(KEY, null))

    fun save(ctx: Context, rules: List<AlertRuleDef>) =
        p(ctx).edit().putString(KEY, encodeList(rules)).apply()

    fun upsert(ctx: Context, rule: AlertRuleDef) = save(ctx, upsertOp(list(ctx), rule))

    fun delete(ctx: Context, id: String) = save(ctx, deleteOp(list(ctx), id))

    // ---- pure ops (JVM tested) ----

    fun upsertOp(rules: List<AlertRuleDef>, rule: AlertRuleDef): List<AlertRuleDef> {
        val i = rules.indexOfFirst { it.id == rule.id }
        return if (i < 0) rules + rule else rules.toMutableList().also { it[i] = rule }
    }

    fun deleteOp(rules: List<AlertRuleDef>, id: String): List<AlertRuleDef> =
        rules.filterNot { it.id == id }

    /**
     * The simulated id's rule when present, else the FIRST enabled rule whose match hits,
     * else null (the caller then keeps the legacy B4a path).
     */
    fun pickRule(rules: List<AlertRuleDef>, snap: AlertSnapshot, simulatedId: String?): AlertRuleDef? {
        if (simulatedId != null) return rules.firstOrNull { it.id == simulatedId }
        return rules.firstOrNull { it.enabled && AlertMatcher.matches(it.match, snap) }
    }

    /** One line per rule; the match field is its AlertRules.encode with entries ;-joined and escaped. */
    fun encodeList(rules: List<AlertRuleDef>): String = rules.joinToString("\n") { r ->
        listOf(
            r.id,
            sanitize(r.name),
            if (r.enabled) "1" else "0",
            if (r.essential) "1" else "0",
            r.source,
            r.glyphRef,
            sanitize(r.text),
            if (r.useSenderName) "1" else "0",
            escape(r.match.encode().replace("\n", ";").trimEnd(';')),
            r.durationRaw,
            r.durationValue.toString(),
            r.speed.toString(),
            r.loop,
        ).joinToString("|")
    }

    /** Parses [encodeList] output; lines with the wrong field count or bad flags are skipped. */
    fun decodeList(raw: String?): List<AlertRuleDef> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<AlertRuleDef>()
        for (line in raw.lines()) {
            if (line.isBlank()) continue
            val f = splitFields(line)
            if (f.size != 13) continue
            val enabled = f[2] == "1"
            val sender = f[7] == "1"
            val speed = f[11].toFloatOrNull()
            val dur = f[10].toIntOrNull()
            if (!enabled && f[2] != "0") continue
            if (!sender && f[7] != "0") continue
            if (speed == null || dur == null) continue
            val m = unescape(f[8])
            out.add(
                AlertRuleDef(
                    id = f[0], name = f[1], enabled = enabled, essential = f[3] == "1",
                    source = f[4], glyphRef = f[5], text = f[6], useSenderName = sender,
                    match = AlertMatcher.decodeRules(m.replace(";", "\n")),
                    durationRaw = f[9], durationValue = dur, speed = speed, loop = f[12],
                )
            )
        }
        return out
    }

    /** '|' and '\n' in name/text become spaces (the field separator must stay unambiguous). */
    private fun sanitize(s: String) = s.replace('|', ' ').replace('\n', ' ')

    /** Field split on '|' that respects the match field's escaping. */
    private fun splitFields(line: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (c == '\\' && i + 1 < line.length) { sb.append(c); sb.append(line[i + 1]); i += 2; continue }
            if (c == '|') { out.add(sb.toString()); sb.clear(); i += 1; continue }
            sb.append(c); i += 1
        }
        out.add(sb.toString())
        return out
    }

    /** Escape so escaped fields survive the '|'-split: backslash first, then the specials. */
    fun escape(s: String) = s.replace("\\", "\\\\").replace("|", "\\p").replace("\n", "\\n")

    fun unescape(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    'p' -> sb.append('|')
                    'n' -> sb.append('\n')
                    else -> sb.append(s[i + 1])
                }
                i += 2
            } else { sb.append(c); i += 1 }
        }
        return sb.toString()
    }
}
