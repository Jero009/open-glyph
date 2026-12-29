package com.jero009.openglyph.beat

// wp:b9-beat
/**
 * WP-B9 beat rule engine (pure, JVM tested, no Android types). Rules pick a visualizer theme
 * by what is playing: app, artist or album (metadata from the existing notification-listener
 * path). Within one kind the match values OR (comma-separated), across kinds they AND.
 * Specificity album > artist > app; equal specificity resolves by list order, the LATER rule
 * winning. A rule whose Playing design no longer exists falls back to the default look
 * (resolve returns null). Up to [BEAT_MAX_RULES] rules, each with an enable switch.
 */

const val BEAT_MAX_RULES = 30

/** Condition kinds; each kind may appear at most once per rule (OR = commas in the match). */
object BeatKind {
    const val APP = "APP"
    const val ARTIST = "ARTIST"
    const val ALBUM = "ALBUM"
    val ALL = listOf(APP, ARTIST, ALBUM)
}

/** One rule condition: [match] holds comma-separated OR values ("spotify, vlc"). */
data class BeatCondition(val kind: String, val match: String) {

    /** True when [value] (the metadata for this kind; null when unknown) hits any match value.
     *  Contains (ignore case): apps are package names ("com.spotify.music" hits "spotify"). */
    fun matches(value: String?): Boolean {
        if (value == null) return false
        return match.split(',').any { it.trim().isNotEmpty() && value.contains(it.trim(), ignoreCase = true) }
    }

    /** "APP: spotify, vlc" for the editor row / summaries. */
    fun summary(): String = "$kind: $match"
}

/** The theme a rule applies: design refs (live-linked glyph ids) per state + speed + pulse. */
data class BeatTheme(
    val playing: String,   // REQUIRED: the design shown while music plays
    val paused: String = "",
    val nothing: String = "",
    val speed: Int = 3,    // 1..5 playback speed multiplier
    val pulse: Boolean = false, // on-the-beat pulse (only while beat sync is on)
) {
    init { speed.coerceIn(1, 5) }
}

data class BeatRule(
    val id: String,
    val name: String,
    val conditions: List<BeatCondition>,
    val theme: BeatTheme,
    val enabled: Boolean = true,
) {
    /** AND across kinds: every condition must match its metadata value. */
    fun matches(app: String?, artist: String?, album: String?): Boolean =
        conditions.isNotEmpty() && conditions.all {
            when (it.kind) {
                BeatKind.ALBUM -> it.matches(album)
                BeatKind.ARTIST -> it.matches(artist)
                else -> it.matches(app)
            }
        }

    /** Specificity weight: album > artist > app, more kinds beat fewer (lexicographic by weight). */
    fun specificity(): Int = conditions.sumOf {
        when (it.kind) {
            BeatKind.ALBUM -> 4
            BeatKind.ARTIST -> 2
            else -> 1
        }
    }

    /** The list-row summary "APP: spotify → rain" ([designName] null = deleted design). */
    fun summary(designName: (String) -> String?): String {
        val conds = conditions.joinToString(" + ") { it.summary() }
        val themeName = designName(theme.playing) ?: "Deleted"
        return "$conds → $themeName"
    }
}

object BeatRules {

    // ---- pure list ops ----

    /** Inserts or replaces [rule]; a NEW rule beyond the cap drops the OLDEST entries. */
    fun upsert(rules: List<BeatRule>, rule: BeatRule): List<BeatRule> {
        val cur = rules.toMutableList()
        val i = cur.indexOfFirst { it.id == rule.id }
        if (i >= 0) { cur[i] = rule; return cur }
        cur.add(rule)
        return if (cur.size > BEAT_MAX_RULES) cur.takeLast(BEAT_MAX_RULES) else cur
    }

    fun without(rules: List<BeatRule>, id: String): List<BeatRule> = rules.filterNot { it.id == id }

    /**
     * The theme matching (app, artist, album) right now, or null = default look.
     * [designExists] receives the Playing design ref: a rule whose design was deleted is
     * skipped (falls back), so deleted themes lose to an existing theme of equal specificity.
     */
    fun resolve(
        rules: List<BeatRule>,
        app: String?,
        artist: String?,
        album: String?,
        designExists: (String) -> Boolean,
    ): BeatTheme? {
        var best: BeatTheme? = null
        var bestScore = Int.MIN_VALUE
        rules.forEachIndexed { index, rule ->
            if (!rule.enabled || !rule.matches(app, artist, album)) return@forEachIndexed
            if (!designExists(rule.theme.playing)) return@forEachIndexed
            // ties by list order: >= so the later rule overwrites the earlier one
            val score = rule.specificity()
            if (score >= bestScore) { bestScore = score; best = rule.theme }
        }
        return best
    }

    // ---- line codec (wp:b9_ store payload), tolerant of corrupt lines ----
    // id|enabled|name|KIND:m1,m2;KIND:x|playing|paused|nothing|speed|pulse

    fun encodeAll(rules: List<BeatRule>): String = rules.joinToString("\n") { r ->
        listOf(
            sanitize(r.id),
            if (r.enabled) "1" else "0",
            sanitize(r.name),
            r.conditions.joinToString(";") { "${sanitize(it.kind)}:${sanitize(it.match)}" },
            sanitize(r.theme.playing),
            sanitize(r.theme.paused),
            sanitize(r.theme.nothing),
            r.theme.speed.coerceIn(1, 5).toString(),
            if (r.theme.pulse) "1" else "0",
        ).joinToString("|")
    }

    fun decodeAll(text: String?): List<BeatRule> {
        if (text.isNullOrBlank()) return emptyList()
        return text.split('\n').mapNotNull { line ->
            val f = line.split('|')
            if (f.size < 9) return@mapNotNull null
            val conds = f[3].split(';').filter { it.contains(':') }.map { c ->
                val kv = c.split(':', limit = 2)
                BeatCondition(kv[0].trim().uppercase(), kv[1])
            }.filter { it.kind in BeatKind.ALL }
            if (conds.isEmpty()) return@mapNotNull null
            BeatRule(
                id = f[0], enabled = f[1] == "1", name = f[2], conditions = conds,
                theme = BeatTheme(
                    playing = f[4], paused = f[5], nothing = f[6],
                    speed = f[7].toIntOrNull()?.coerceIn(1, 5) ?: 3, pulse = f[8] == "1",
                ),
            )
        }
    }

    /** Field separators must never appear inside a field. */
    private fun sanitize(s: String) = s.replace("|", "").replace("\n", "").trim()
}
// /wp:b9-beat
