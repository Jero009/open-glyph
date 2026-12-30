package com.jero009.openglyph.rules

/**
 * WP-B3 pure layer: rule model, per-condition predicates over a state snapshot, the pure
 * usage-session computation and the JSON-lines codec. Android-free so plain JVM tests
 * exercise everything; the Android side (RuleStore prefs, RuleSensors snapshot + runtime)
 * maps SDK state into [RuleSnapshot] and executes [RuleAction]s.
 *
 * Conditions are TOTAL functions of [RuleSnapshot] (never throw, unknown data -> false).
 * 1..6 conditions are AND-ed; the count is validated at parse/save time ([Rules.validate]).
 * The midnight-wrap window follows the exact Settings.isNight shape: wrap when start > end
 * (now >= start || now < end), straight window when start < end, start == end never matches.
 */

/** Screen state options (mockup: off / locked / unlocked). */
enum class ScreenMode { OFF, LOCKED, UNLOCKED }

/** A rule: 1..6 AND-ed conditions -> actions (mockup: condition rows + one action). */
data class Rule(
    val id: String,
    val name: String,
    val enabled: Boolean,
    val conditions: List<Condition>,
    val actions: List<RuleAction>,
)

sealed interface Condition {
    /** Minutes-of-day window 0..1439 + ISO days 1=MON..7=SUN; empty set = every day. */
    data class TimeWindow(val startMin: Int, val endMin: Int, val days: Set<Int>) : Condition
    data class ScreenState(val mode: ScreenMode) : Condition
    data object FaceDown : Condition
    data class Dnd(val on: Boolean) : Condition
    /** Pure ringer int: 0 normal, 1 vibrate, 2 silent (same encoding as actions/Actions.kt). */
    data class RingerMode(val mode: Int) : Condition
    data class BatteryUnder(val pct: Int) : Condition
    data class BatteryAbove(val pct: Int) : Condition
    /** yes = charging, no = not charging (two mockup rows). */
    data class Charging(val yes: Boolean) : Condition
    data object BatterySaver : Condition
    data class Headphones(val connected: Boolean) : Condition
    data class BtAudio(val connected: Boolean) : Condition
    /** Any Wi-Fi network (TRANSPORT_WIFI semantics); SSID deliberately NOT built. */
    data object OnWifi : Condition
    /** One of these packages is open (foreground). */
    data class AppOpen(val packages: List<String>) : Condition
    /** Screen time without a break: a continuous usage session >= minMinutes (gap threshold in minutes). */
    data class ScreenTimeNoBreak(val packages: List<String>, val minMinutes: Int, val breakGapMinutes: Int) : Condition
    /** Another trigger plays: AppMode.holdsActive()/flashBusy() (snapshot flag). */
    data object TriggerPlaying : Condition
    /** Another app asks: a B1 automation RUN event is live (snapshot flag). */
    data object AppAsking : Condition
}

sealed interface RuleAction {
    /** Show a design once (whileItLasts = false) or re-asserted while the rule matches. */
    data class ShowDesign(val name: String, val whileItLasts: Boolean) : RuleAction
    /** Preset frame: STORED FLAG consumed by WP-B10 later (this WP does not render it). */
    data class PresetFrame(val name: String) : RuleAction
    /** Turn the Matrix off: clear own holds + TriggerService.update - never a dark frame. */
    data object MatrixOff : RuleAction
    /** Run a B2 action (storage string, parsed by Actions.parse). */
    data class RunAction(val action: String) : RuleAction
    /** Keep alerts quiet: normal alerts suppressed, essential still show (B4 hook flag). */
    data object KeepAlertsQuiet : RuleAction
}

/** The whole device state one evaluation runs against; Android side builds it per tick. */
data class RuleSnapshot(
    val nowMin: Int = 720,
    val dayOfWeek: Int = 1,           // ISO: 1 = Monday .. 7 = Sunday
    val screenOff: Boolean = false,
    val keyguardLocked: Boolean = false,
    val faceDown: Boolean = false,    // fed by the merged gestures tracker
    val dndOn: Boolean = false,
    val ringerMode: Int = 0,          // 0 normal, 1 vibrate, 2 silent
    val batteryPct: Int = 50,
    val charging: Boolean = false,
    val batterySaver: Boolean = false,
    val headphones: Boolean = false,
    val btAudio: Boolean = false,
    val wifi: Boolean = false,
    val appOpen: Set<String> = emptySet(),
    val usage: List<UsageEvent> = emptyList(),  // injected UsageEvents-like list (empty = no access)
    val usageNowMs: Long = 0L,
    val triggerPlaying: Boolean = false,
    val appAsking: Boolean = false,
)

/** UsageEvents-like pure event: ACTIVITY_RESUMED = 1, ACTIVITY_PAUSED = 2. */
data class UsageEvent(val pkg: String, val type: Int, val tsMs: Long)

object UsageSession {

    const val RESUMED: Int = 1
    const val PAUSED: Int = 2

    /**
     * Length in ms of the current continuous usage session of [pkg], computed from an
     * injected (possibly unordered, possibly empty) event list. Resume opens an interval,
     * pause closes it; consecutive intervals whose gap is < [breakGapMs] merge into one
     * session; an interval still open at [nowMs] extends to it. A session that closed
     * longer than breakGapMs ago is over -> 0. Never throws.
     */
    fun continuousMs(events: List<UsageEvent>, pkg: String, nowMs: Long, breakGapMs: Long): Long {
        if (events.isEmpty()) return 0L
        val ev = events.filter { it.pkg == pkg }.sortedBy { it.tsMs }
        val intervals = ArrayList<Pair<Long, Long>>()   // start..end, end == Long.MAX when open
        var start = -1L
        for (e in ev) {
            when (e.type) {
                RESUMED -> if (start < 0) start = e.tsMs else {
                    // duplicate resume: if the open interval is stale (nothing since > gap),
                    // the session restarted after an untracked break
                    val last = intervals.lastOrNull()?.second
                    if (last != null && last != Long.MAX_VALUE && start < last) start = e.tsMs
                }
                PAUSED -> if (start >= 0) {
                    intervals.add(start to e.tsMs)
                    start = -1L
                }
            }
        }
        // merge intervals separated by gaps < breakGapMs
        val merged = ArrayList<Pair<Long, Long>>()
        for (iv in intervals) {
            val prev = merged.lastOrNull()
            if (prev != null && iv.first - prev.second < breakGapMs) {
                merged[merged.size - 1] = prev.first to iv.second
            } else merged.add(iv)
        }
        // the trailing still-open interval (resumed, never paused) extends to now
        val open = start >= 0
        var current: Pair<Long, Long>? = merged.lastOrNull()
        if (open) {
            current = if (current != null && start - current.second < breakGapMs)
                current.first to nowMs
            else start to nowMs
        }
        val c = current ?: return 0L
        if (c.second == Long.MAX_VALUE) return 0L
        // a CLOSED session only counts while it is still "recent" (not yet broken)
        if (!open && nowMs - c.second >= breakGapMs) return 0L
        return (c.second - c.first).coerceAtLeast(0L)
    }
}

object Rules {

    const val MIN_CONDITIONS = 1
    const val MAX_CONDITIONS = 6

    fun validConditionCount(n: Int): Boolean = n in MIN_CONDITIONS..MAX_CONDITIONS

    /**
     * Midnight-wrap window, same shape as Settings.isNight: values coerced to 0..1439,
     * start > end wraps (now >= start || now < end), start < end straight, start == end
     * never matches. [dayOfWeek] must be in [days] unless the set is empty (= every day).
     */
    fun windowMatches(nowMin: Int, startMin: Int, endMin: Int): Boolean {
        val now = nowMin.coerceIn(0, 1439)
        val start = startMin.coerceIn(0, 1439)
        val end = endMin.coerceIn(0, 1439)
        if (start == end) return false
        return if (start < end) now >= start && now < end else now >= start || now < end
    }

    /** Total per-condition predicate of the snapshot: never throws, unknown -> false. */
    fun conditionMatches(c: Condition, s: RuleSnapshot): Boolean = runCatching {
        when (c) {
            is Condition.TimeWindow ->
                windowMatches(s.nowMin, c.startMin, c.endMin) &&
                    (c.days.isEmpty() || s.dayOfWeek in c.days)
            is Condition.ScreenState -> when (c.mode) {
                ScreenMode.OFF -> s.screenOff
                ScreenMode.LOCKED -> !s.screenOff && s.keyguardLocked
                ScreenMode.UNLOCKED -> !s.screenOff && !s.keyguardLocked
            }
            is Condition.FaceDown -> s.faceDown
            is Condition.Dnd -> s.dndOn == c.on
            is Condition.RingerMode -> s.ringerMode == c.mode
            is Condition.BatteryUnder -> s.batteryPct < c.pct
            is Condition.BatteryAbove -> s.batteryPct > c.pct
            is Condition.Charging -> s.charging == c.yes
            is Condition.BatterySaver -> s.batterySaver
            is Condition.Headphones -> s.headphones == c.connected
            is Condition.BtAudio -> s.btAudio == c.connected
            is Condition.OnWifi -> s.wifi
            is Condition.AppOpen -> c.packages.isNotEmpty() && s.appOpen.intersect(c.packages.toSet()).isNotEmpty()
            is Condition.ScreenTimeNoBreak ->
                c.packages.any { pkg ->
                    UsageSession.continuousMs(
                        s.usage, pkg, s.usageNowMs,
                        breakGapMs = c.breakGapMinutes.coerceAtLeast(0) * 60_000L,
                    ) >= c.minMinutes.coerceAtLeast(1) * 60_000L
                }
            is Condition.TriggerPlaying -> s.triggerPlaying
            is Condition.AppAsking -> s.appAsking
        }
    }.getOrDefault(false)

    /** All (1..6 validated) conditions AND-ed; a disabled rule never matches. */
    fun ruleMatches(r: Rule, s: RuleSnapshot): Boolean =
        r.enabled && validConditionCount(r.conditions.size) && r.conditions.all { conditionMatches(it, s) }

    /** null = valid; otherwise a human-readable rejection reason (count/action checks). */
    fun validate(r: Rule): String? = when {
        !validConditionCount(r.conditions.size) ->
            "rule ${r.id}: needs $MIN_CONDITIONS..$MAX_CONDITIONS conditions, has ${r.conditions.size}"
        r.actions.isEmpty() -> "rule ${r.id}: no action"
        else -> null
    }

    /**
     * The pure keep-alerts-quiet gate used by the ONE guarded line in Alerts.onPosted:
     * while an enabled rule's quiet flag is active, normal-tier alerts are suppressed and
     * essential-tier alerts still show.
     */
    fun suppressNormal(quietActive: Boolean, essential: Boolean): Boolean = quietActive && !essential

    /** One decision point for "normal alerts are silenced": the user's standing switch
     *  (AlertStore.keepQuiet, `alert_keep_quiet`) OR the Rules engine's transient
     *  KeepAlertsQuiet state (`wp:b3_alerts_quiet`). Never collapse the two keys: rule
     *  re-evaluation writes the rule flag every pass and would clobber the user's choice. */
    fun quietOr(userQuiet: Boolean, ruleQuiet: Boolean): Boolean = userQuiet || ruleQuiet
}

// ---- JSON LINES codec (hand-rolled: no org.json in JVM tests, no new dependencies) ----

object RuleJson {

    fun encode(r: Rule): String {
        val sb = StringBuilder()
        sb.append("{\"id\":").append(str(r.id))
            .append(",\"name\":").append(str(r.name))
            .append(",\"enabled\":").append(r.enabled)
            .append(",\"conditions\":[")
        r.conditions.forEachIndexed { i, c ->
            if (i > 0) sb.append(',')
            sb.append(conditionJson(c))
        }
        sb.append("],\"actions\":[")
        r.actions.forEachIndexed { i, a ->
            if (i > 0) sb.append(',')
            sb.append(actionJson(a))
        }
        sb.append("]}")
        return sb.toString()
    }

    fun encodeAll(rules: List<Rule>): String =
        rules.joinToString("\n") { encode(it) }

    /** One JSON line -> rule, or null when corrupt (never throws). */
    fun decode(line: String?): Rule? = runCatching {
        if (line.isNullOrBlank()) return null
        val v = MiniJson.parse(line) as? Map<*, *> ?: return null
        val id = v["id"] as? String ?: return null
        val name = v["name"] as? String ?: return null
        val enabled = v["enabled"] as? Boolean ?: return null
        val cs = (v["conditions"] as? List<*>)?.map { conditionOf(it) ?: return null } ?: return null
        val as_ = (v["actions"] as? List<*>)?.map { actionOf(it) ?: return null } ?: return null
        Rule(id, name, enabled, cs, as_).takeIf { Rules.validate(it) == null }
    }.getOrDefault(null)

    /** Multi-line text -> rules; corrupt lines are skipped, never crash. */
    fun decodeList(text: String?): List<Rule> = decodeAll(text)
    fun decodeAll(text: String?): List<Rule> =
        text?.lines()?.mapNotNull { decode(it) } ?: emptyList()

    // ---- encode helpers ----

    private fun str(s: String): String {
        val sb = StringBuilder("\"")
        for (ch in s) when (ch) {
            '\\' -> sb.append("\\\\")
            '"' -> sb.append("\\\"")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            else -> if (ch < ' ') sb.append("\\u").append(ch.code.toString().padStart(4, '0')) else sb.append(ch)
        }
        return sb.append('"').toString()
    }

    private fun intArr(xs: Collection<Int>): String = xs.joinToString(",", "[", "]") { it.toString() }

    private fun conditionJson(c: Condition): String = when (c) {
        is Condition.TimeWindow -> "{\"t\":\"time\",\"s\":${c.startMin},\"e\":${c.endMin},\"d\":${intArr(c.days)}}"
        is Condition.ScreenState -> "{\"t\":\"screen\",\"v\":\"${c.mode.name}\"}"
        is Condition.FaceDown -> "{\"t\":\"facedown\"}"
        is Condition.Dnd -> "{\"t\":\"dnd\",\"v\":${c.on}}"
        is Condition.RingerMode -> "{\"t\":\"ringer\",\"v\":${c.mode}}"
        is Condition.BatteryUnder -> "{\"t\":\"batu\",\"v\":${c.pct}}"
        is Condition.BatteryAbove -> "{\"t\":\"bata\",\"v\":${c.pct}}"
        is Condition.Charging -> "{\"t\":\"chg\",\"v\":${c.yes}}"
        is Condition.BatterySaver -> "{\"t\":\"saver\"}"
        is Condition.Headphones -> "{\"t\":\"hp\",\"v\":${c.connected}}"
        is Condition.BtAudio -> "{\"t\":\"bt\",\"v\":${c.connected}}"
        is Condition.OnWifi -> "{\"t\":\"wifi\"}"
        is Condition.AppOpen -> "{\"t\":\"app\",\"p\":" +
            c.packages.joinToString(",", "[", "]") { str(it) } + "}"
        is Condition.ScreenTimeNoBreak -> "{\"t\":\"use\",\"p\":" +
            c.packages.joinToString(",", "[", "]") { str(it) } +
            ",\"m\":${c.minMinutes},\"g\":${c.breakGapMinutes}}"
        is Condition.TriggerPlaying -> "{\"t\":\"trig\"}"
        is Condition.AppAsking -> "{\"t\":\"ask\"}"
    }

    private fun actionJson(a: RuleAction): String = when (a) {
        is RuleAction.ShowDesign -> "{\"a\":\"design\",\"n\":${str(a.name)},\"w\":${a.whileItLasts}}"
        is RuleAction.PresetFrame -> "{\"a\":\"frame\",\"n\":${str(a.name)}}"
        is RuleAction.MatrixOff -> "{\"a\":\"off\"}"
        is RuleAction.RunAction -> "{\"a\":\"b2\",\"s\":${str(a.action)}}"
        is RuleAction.KeepAlertsQuiet -> "{\"a\":\"quiet\"}"
    }

    // ---- decode helpers (unknown type / shape -> null, rule dropped) ----

    private fun conditionOf(v: Any?): Condition? {
        val m = v as? Map<*, *> ?: return null
        return when (m["t"] as? String ?: return null) {
            "time" -> Condition.TimeWindow(
                (m["s"] as? Long)?.toInt() ?: return null,
                (m["e"] as? Long)?.toInt() ?: return null,
                (m["d"] as? List<*>)?.mapNotNull { (it as? Long)?.toInt() }?.toSet() ?: return null)
            "screen" -> Condition.ScreenState(
                runCatching { ScreenMode.valueOf(m["v"] as? String ?: return null) }.getOrNull() ?: return null)
            "facedown" -> Condition.FaceDown
            "dnd" -> Condition.Dnd(m["v"] as? Boolean ?: return null)
            "ringer" -> Condition.RingerMode((m["v"] as? Long)?.toInt() ?: return null)
            "batu" -> Condition.BatteryUnder((m["v"] as? Long)?.toInt() ?: return null)
            "bata" -> Condition.BatteryAbove((m["v"] as? Long)?.toInt() ?: return null)
            "chg" -> Condition.Charging(m["v"] as? Boolean ?: return null)
            "saver" -> Condition.BatterySaver
            "hp" -> Condition.Headphones(m["v"] as? Boolean ?: return null)
            "bt" -> Condition.BtAudio(m["v"] as? Boolean ?: return null)
            "wifi" -> Condition.OnWifi
            "app" -> Condition.AppOpen(
                (m["p"] as? List<*>)?.mapNotNull { it as? String }?.takeIf { it.isNotEmpty() } ?: return null)
            "use" -> Condition.ScreenTimeNoBreak(
                (m["p"] as? List<*>)?.mapNotNull { it as? String }?.takeIf { it.isNotEmpty() } ?: return null,
                (m["m"] as? Long)?.toInt() ?: return null,
                (m["g"] as? Long)?.toInt() ?: return null)
            "trig" -> Condition.TriggerPlaying
            "ask" -> Condition.AppAsking
            else -> null
        }
    }

    private fun actionOf(v: Any?): RuleAction? {
        val m = v as? Map<*, *> ?: return null
        return when (m["a"] as? String ?: return null) {
            "design" -> RuleAction.ShowDesign(m["n"] as? String ?: return null, m["w"] as? Boolean ?: false)
            "frame" -> RuleAction.PresetFrame(m["n"] as? String ?: return null)
            "off" -> RuleAction.MatrixOff
            "b2" -> RuleAction.RunAction(m["s"] as? String ?: return null)
            "quiet" -> RuleAction.KeepAlertsQuiet
            else -> null
        }
    }
}

/**
 * Minimal recursive JSON parser (objects, arrays, strings with escapes, numbers, booleans,
 * null) - just enough for the rule line codec, no external dependency.
 */
internal object MiniJson {

    fun parse(text: String): Any? {
        val p = P(text)
        val v = p.value() ?: return null
        p.ws()
        return if (p.atEnd()) v else null
    }

    private class P(val s: String) {
        var i = 0
        fun atEnd() = i >= s.length
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun fail(): Nothing = throw IllegalArgumentException("bad json at $i")

        fun value(): Any? {
            ws()
            if (atEnd()) fail()
            return when (s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> num()
            }
        }

        fun lit(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) fail()
            i += word.length
            return v
        }

        fun obj(): Map<String, Any?> {
            i++ // {
            val m = LinkedHashMap<String, Any?>()
            ws()
            if (!atEnd() && s[i] == '}') { i++; return m }
            while (true) {
                ws()
                if (atEnd() || s[i] != '"') fail()
                val k = str()
                ws()
                if (atEnd() || s[i] != ':') fail()
                i++
                m[k] = value()
                ws()
                if (atEnd()) fail()
                when (s[i]) {
                    ',' -> i++
                    '}' -> { i++; return m }
                    else -> fail()
                }
            }
        }

        fun arr(): List<Any?> {
            i++ // [
            val l = ArrayList<Any?>()
            ws()
            if (!atEnd() && s[i] == ']') { i++; return l }
            while (true) {
                l.add(value())
                ws()
                if (atEnd()) fail()
                when (s[i]) {
                    ',' -> i++
                    ']' -> { i++; return l }
                    else -> fail()
                }
            }
        }

        fun str(): String {
            i++ // opening quote
            val sb = StringBuilder()
            while (true) {
                if (atEnd()) fail()
                when (val c = s[i]) {
                    '"' -> { i++; return sb.toString() }
                    '\\' -> {
                        i++
                        if (atEnd()) fail()
                        when (val e = s[i]) {
                            '"' -> sb.append('"'); '\\' -> sb.append('\\'); '/' -> sb.append('/')
                            'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                            'b' -> sb.append('\b'); 'f' -> sb.append(12.toChar())
                            'u' -> {
                                if (i + 4 >= s.length) fail()
                                sb.append(s.substring(i + 1, i + 5).toInt(16).toChar())
                                i += 4
                            }
                            else -> fail()
                        }
                        i++
                    }
                    else -> { sb.append(c); i++ }
                }
            }
        }

        fun num(): Any? {
            val start = i
            if (!atEnd() && s[i] == '-') i++
            var dot = false
            while (!atEnd() && (s[i].isDigit() || s[i] == '.')) {
                if (s[i] == '.') dot = true
                i++
            }
            if (i == start) fail()
            val raw = s.substring(start, i)
            return runCatching {
                if (dot) raw.toDouble() else raw.toLong()
            }.getOrElse { fail() }
        }
    }
}
