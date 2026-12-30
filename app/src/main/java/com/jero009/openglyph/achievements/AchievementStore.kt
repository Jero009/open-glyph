package com.jero009.openglyph.achievements

import android.content.Context
import com.jero009.openglyph.matrix.MatrixController

/**
 * WP-B15 counter persistence on the shared "open_glyph" prefs under `wp:b15_` keys (one
 * putLong per counter; the map-level ops are pure and JVM tested in AchievementsTest).
 * The reader is TOLERANT: any corrupted/absent/non-numeric entry reads as 0 - a bad store
 * can never crash a hook, the service or the screen. Negative values clamp to 0; bumps are
 * non-negative and saturate at Long.MAX_VALUE instead of overflowing.
 */
object AchievementStore {

    /** The prefs key of one counter (`wp:b15_show_minutes`, `wp:b15_alert_fires`, ...). */
    fun key(c: Counter): String = "wp:b15_" + c.name.lowercase()

    private fun p(ctx: Context) = ctx.getSharedPreferences("open_glyph", Context.MODE_PRIVATE)

    /** Pure (JVM tested): one counter from a prefs snapshot - non-Number/absent -> 0, negative -> 0. */
    fun readCounter(all: Map<String, Any?>, c: Counter): Long =
        (all[key(c)] as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L

    /** Pure (JVM tested): all three counters from a prefs snapshot (corrupt entries read as 0). */
    fun readCounters(all: Map<String, Any?>): Map<Counter, Long> =
        Counter.entries.associateWith { readCounter(all, it) }

    /** Pure (JVM tested): saturating bump - non-positive [n] is a no-op, overflow clamps. */
    fun bumpOp(counters: Map<Counter, Long>, c: Counter, n: Long): Map<Counter, Long> {
        if (n <= 0L) return counters
        val cur = counters[c] ?: 0L
        val next = if (cur > Long.MAX_VALUE - n) Long.MAX_VALUE else cur + n
        return counters + (c to next)
    }

    /** The current counters as persisted on this device. */
    fun counters(ctx: Context): Map<Counter, Long> = readCounters(p(ctx).all)

    /** Records [n] more events of [c] (best effort: a failed write never throws into a hook). */
    fun record(ctx: Context, c: Counter, n: Long = 1L) {
        runCatching {
            val cur = readCounter(p(ctx).all, c)
            val add = if (n <= 0L) 0L else if (cur > Long.MAX_VALUE - n) Long.MAX_VALUE - cur else n
            if (add > 0L) p(ctx).edit().putLong(key(c), cur + add).apply()
        }
    }

    // ---- ServiceHooks wp:b15-achievements hook: warm-read + log on service start/stop ----

    fun onServiceStart(ctx: Context) {
        runCatching {
            val c = counters(ctx)
            MatrixController.log("achievements: shows=${c[Counter.SHOW_MINUTES]} alerts=${c[Counter.ALERT_FIRES]}")
        }
    }

    fun onServiceStop(ctx: Context) {
        runCatching { MatrixController.log("achievements: store OK") }
    }
}
