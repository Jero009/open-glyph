package com.jero009.openglyph.widget

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.jero009.openglyph.designs.Designs

// wp:b11-widgets
// WP-B11 local pack rotation: a design-id list per widget instance (the B10 slot pattern -
// a plain local list, no new format), rotating hourly / daily via JobScheduler one-shot jobs
// at the next wall-clock boundary, and on-unlock event-driven via USER_PRESENT. TIMESET /
// TIMEZONE_CHANGED re-schedule so boundaries stay correct after clock or timezone changes.
// ALL jobs are cancelled when a widget instance is removed (GlyphWidget.onDeleted).

/** Pure next-boundary math for the rotation modes. JVM tested - epoch ms in, epoch ms out. */
object RotationSchedule {
    const val MODE_OFF = "off"
    const val MODE_HOURLY = "hourly"
    const val MODE_DAILY = "daily"
    const val MODE_UNLOCK = "unlock"

    private const val HOUR_MS = 3_600_000L
    private const val DAY_MS = 86_400_000L

    /** JobScheduler job id for a widget id (stable per widget, distinct across widgets). */
    fun jobId(widgetId: Int): Int = 471_100 + widgetId

    fun valid(mode: String): Boolean =
        mode == MODE_OFF || mode == MODE_HOURLY || mode == MODE_DAILY || mode == MODE_UNLOCK

    /**
     * The next boundary STRICTLY AFTER [nowMs], as epoch ms, honouring [offsetSec] (the
     * zone offset: local ms = nowMs + offset*1000). Off/unlock/garbage -> -1 (event-driven,
     * no boundary math). Exactly-on-boundary times advance past the boundary.
     */
    fun nextBoundaryMs(mode: String, nowMs: Long, offsetSec: Int): Long {
        val offsetMs = offsetSec * 1000L
        val localMs = nowMs + offsetMs
        return when (mode) {
            MODE_HOURLY -> (localMs / HOUR_MS + 1) * HOUR_MS - offsetMs
            MODE_DAILY -> (localMs / DAY_MS + 1) * DAY_MS - offsetMs
            else -> -1L
        }
    }

    /** Zone offset in seconds, JVM-test safe (never throws). */
    fun zoneOffsetSeconds(nowMs: Long): Int = runCatching {
        java.time.ZoneId.systemDefault().rules.getOffset(java.time.Instant.ofEpochMilli(nowMs)).totalSeconds
    }.getOrDefault(0)
}

/**
 * Per-widget rotation store on the widget prefs (`glyph_widget`), PresetsStore pattern:
 * encode/decode pure, tolerant reader, Context accessors wrapped in runCatching.
 */
object RotationStore {
    const val KEY_PACK = "wp:b11_pack"      // <id>_pack  JSON array of design ids
    const val KEY_MODE = "wp:b11_mode"      // <id>_mode  RotationSchedule.MODE_*
    const val KEY_POS = "wp:b11_pos"        // <id>_pos   index into the pack

    fun encode(pack: List<String>): String =
        "[" + pack.joinToString(",") { "\"${it.replace("\"", "")}\"" } + "]"

    /** Tolerant: malformed stores read as an empty pack; ids capped at 48 entries. */
    fun decode(json: String): List<String> = runCatching {
        val out = mutableListOf<String>()
        var i = 0
        while (i < json.length && out.size < 48) {
            val start = json.indexOf('"', i)
            if (start < 0) break
            val end = json.indexOf('"', start + 1)
            if (end < 0) break
            val id = json.substring(start + 1, end)
            if (id.isNotBlank()) out.add(id)
            i = end + 1
        }
        out.toList()
    }.getOrDefault(emptyList())

    fun pack(ctx: Context, id: Int): List<String> =
        decode(runCatching { GlyphWidget.prefs(ctx).getString("${id}_$KEY_PACK", "") ?: "" }.getOrDefault(""))

    fun setPack(ctx: Context, id: Int, pack: List<String>) {
        runCatching { GlyphWidget.prefs(ctx).edit().putString("${id}_$KEY_PACK", encode(pack)).apply() }
    }

    fun mode(ctx: Context, id: Int): String = runCatching {
        val m = GlyphWidget.prefs(ctx).getString("${id}_$KEY_MODE", RotationSchedule.MODE_OFF) ?: RotationSchedule.MODE_OFF
        if (RotationSchedule.valid(m)) m else RotationSchedule.MODE_OFF
    }.getOrDefault(RotationSchedule.MODE_OFF)

    fun setMode(ctx: Context, id: Int, mode: String) {
        val m = if (RotationSchedule.valid(mode)) mode else RotationSchedule.MODE_OFF
        runCatching { GlyphWidget.prefs(ctx).edit().putString("${id}_$KEY_MODE", m).apply() }
    }

    fun position(ctx: Context, id: Int): Int = runCatching {
        GlyphWidget.prefs(ctx).getInt("${id}_$KEY_POS", 0)
    }.getOrDefault(0)

    /** The design the widget currently shows under rotation (null = not rotating). */
    fun currentDesignId(ctx: Context, id: Int): String? {
        val pack = pack(ctx, id)
        if (pack.isEmpty()) return null
        return pack[position(ctx, id).mod(pack.size)]
    }

    /** Advances the position; returns the NEW design id, or null when there is nothing to rotate. */
    fun advance(ctx: Context, id: Int): String? {
        val pack = pack(ctx, id)
        if (pack.isEmpty()) return null
        val next = (position(ctx, id) + 1).mod(pack.size)
        runCatching { GlyphWidget.prefs(ctx).edit().putInt("${id}_$KEY_POS", next).apply() }
        return pack[next]
    }

    /** Pure next-position helper (decode pack -> next index), for tests/UI previews. */
    fun nextPosition(pack: List<String>, pos: Int): Int =
        if (pack.isEmpty()) 0 else (pos + 1).mod(pack.size)
}

/** (Re)schedules and cancels the per-widget rotation jobs. SystemClock kept out of tests. */
object RotationJobs {
    /** (Re)schedule every widget instance's job according to its mode; unlock/off need none. */
    fun scheduleAll(ctx: Context) {
        val gm = runCatching { android.appwidget.AppWidgetManager.getInstance(ctx) }.getOrNull() ?: return
        val ids = runCatching {
            gm.getAppWidgetIds(ComponentName(ctx, GlyphWidget::class.java))
        }.getOrDefault(IntArray(0))
        for (id in ids) schedule(ctx, id)
    }

    fun schedule(ctx: Context, widgetId: Int) {
        val mode = RotationStore.mode(ctx, widgetId)
        cancel(ctx, widgetId)
        val delay = RotationSchedule.nextBoundaryMs(mode, System.currentTimeMillis(), RotationSchedule.zoneOffsetSeconds(System.currentTimeMillis())) -
            System.currentTimeMillis()
        if (delay <= 0) return   // off / unlock: event-driven, nothing to schedule
        runCatching {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            val job = JobInfo.Builder(RotationSchedule.jobId(widgetId),
                ComponentName(ctx, RotationJobService::class.java))
                .setMinimumLatency(delay)
                .setOverrideDeadline(delay + 5_000)
                .setPersisted(false)
                .build()
            js.schedule(job)
        }
    }

    fun cancel(ctx: Context, widgetId: Int) {
        runCatching { ctx.getSystemService(JobScheduler::class.java)?.cancel(RotationSchedule.jobId(widgetId)) }
    }

    /** Widget removed: cancel its job and clear its rotation store entries. */
    fun onWidgetRemoved(ctx: Context, widgetId: Int) {
        cancel(ctx, widgetId)
        runCatching {
            GlyphWidget.prefs(ctx).edit()
                .remove("${widgetId}_${RotationStore.KEY_PACK}")
                .remove("${widgetId}_${RotationStore.KEY_MODE}")
                .remove("${widgetId}_${RotationStore.KEY_POS}").apply()
        }
    }

    /** Advance the pack for every rotating widget and re-render. */
    fun advanceAll(ctx: Context) {
        val gm = runCatching { android.appwidget.AppWidgetManager.getInstance(ctx) }.getOrNull() ?: return
        val ids = runCatching {
            gm.getAppWidgetIds(ComponentName(ctx, GlyphWidget::class.java))
        }.getOrDefault(IntArray(0))
        for (id in ids) {
            when (RotationStore.mode(ctx, id)) {
                RotationSchedule.MODE_HOURLY, RotationSchedule.MODE_DAILY, RotationSchedule.MODE_UNLOCK -> {
                    RotationStore.advance(ctx, id)
                }
            }
        }
        GlyphWidget.update(ctx)
    }
}

/** One-shot job: advance the pack, re-render, schedule the next boundary. */
class RotationJobService : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        val id = params?.jobId?.minus(RotationSchedule.jobId(0)) ?: return false
        runCatching {
            RotationStore.advance(this, id)
            GlyphWidget.update(this)
            RotationJobs.schedule(this, id)
        }
        return false   // work done synchronously
    }

    override fun onStopJob(params: JobParameters?): Boolean = false
}

/**
 * Event receivers: USER_PRESENT advances on-unlock widgets; TIME_SET / TIMEZONE_CHANGED
 * re-schedule every widget so hourly/daily boundaries stay correct.
 */
class RotationReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_USER_PRESENT -> runCatching { RotationJobs.advanceAll(ctx) }
            "android.intent.action.TIME_SET", Intent.ACTION_TIMEZONE_CHANGED ->
                runCatching { RotationJobs.scheduleAll(ctx) }
        }
    }
}
// /wp:b11-widgets
