package com.jero009.openglyph.automation

import com.jero009.openglyph.data.CustomGlyph

/**
 * WP-B1 named automation event store: pure string ops over a pipe/newline store, the exact
 * shape the settings card edits and the RUN command plays. One event per line, fields
 * `name|glyphRef|flag` where flag W = while-it-lasts (hold until stop, 10-minute cap) and
 * O = once (a single playback cycle). Names are unique; `|` and newlines are rejected.
 */
data class AutomationEvent(val name: String, val glyphRef: String, val whileItLasts: Boolean)

object AutomationEvents {

    fun decode(store: String): List<AutomationEvent> =
        store.split('\n').mapNotNull { line ->
            val parts = line.split('|')
            if (parts.size != 3) return@mapNotNull null
            val (name, ref, flag) = parts
            if (name.isEmpty() || ref.isEmpty()) return@mapNotNull null
            when (flag) {
                "W" -> AutomationEvent(name, ref, whileItLasts = true)
                "O" -> AutomationEvent(name, ref, whileItLasts = false)
                else -> null
            }
        }

    fun encode(events: List<AutomationEvent>): String =
        events.joinToString("\n") { (name, ref, w) ->
            "${name}|${ref}|${if (w) "W" else "O"}"
        }

    /**
     * Upsert by exact name: replaces the existing event with that name, appends otherwise.
     * Returns the new store, or null when [name]/[glyphRef] are empty or contain separators.
     */
    fun upsertEventOp(store: String, name: String, glyphRef: String, whileItLasts: Boolean): String? {
        if (name.isEmpty() || glyphRef.isEmpty()) return null
        if (name.contains('|') || name.contains('\n') || glyphRef.contains('|') || glyphRef.contains('\n')) return null
        val ev = AutomationEvent(name, glyphRef, whileItLasts)
        val rest = decode(store).filter { it.name != name }
        return encode(rest + ev)
    }

    /** Remove by exact name; missing name is a no-op returning the store unchanged. */
    fun removeEventOp(store: String, name: String): String =
        encode(decode(store).filter { it.name != name })

    fun find(store: String, name: String): AutomationEvent? =
        decode(store).firstOrNull { it.name == name }

    /** Resolve a glyphRef (`custom:<id>`, bare `<id>` or custom name) against a glyph list. Pure. */
    fun resolveGlyph(ref: String?, glyphs: List<CustomGlyph>): CustomGlyph? {
        if (ref.isNullOrEmpty()) return null
        val bare = ref.removePrefix("custom:")
        return glyphs.firstOrNull { it.id == ref || it.id == "custom:$bare" || it.name == bare }
    }
}
