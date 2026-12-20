package com.jero009.openglyph.status

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.media.AudioManager
import androidx.core.content.ContextCompat
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.data.VolumeStyle
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.matrix.inCircle
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Volume tool: flashes a BAR/RING/NUMBER frame whenever a stream volume changes. */
object VolumeIndicator {
    private var receiver: BroadcastReceiver? = null
    private var logged = false
    private var lastEventMs = 0L   // diagnostics: ms gap between consecutive volume events
    private val handler = Handler(Looper.getMainLooper())
    private var pendingX1: Runnable? = null

    /** Displays the volume indicator for [bucket] - the single display path for every event kind. */
    private fun show(context: Context, raw: String, custom: Frame?, bucket: Int, value: Int, max: Int) {
        if (raw == STEPS_VOLUME_STYLE) {
            // STEPS: the drawn glyph for the nearest bucket at or below the current volume
            // (falling back upward, then to plain BAR when the pack is empty) + BAR level dots
            AppMode.flash(stepsVolumeFrame(Settings.nearestStepIcon(context, bucket), bucket),
                Settings.volumeSeconds(context) * 1000L)
        } else if (custom != null) {
            // a drawn custom indicator replaces the whole frame - no level dots over it
            AppMode.flash(custom, Settings.volumeSeconds(context) * 1000L)
        } else {
            val (style, _) = resolveVolumeStyle(raw, null)
            AppMode.flash(volumeFrame(style, value, max), Settings.volumeSeconds(context) * 1000L)
        }
        if (!logged) { logged = true; MatrixController.log("volume indicator active") }
        AppMode.render()   // push the volume frame NOW - waiting for the next 100 ms tick made the takeover feel late
    }

    fun start(ctx: Context) {
        if (receiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (!Settings.toolEnabled(context, StatusTools.VOLUME)) return
                val type = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                val value = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)
                // a bogus stream type from a hostile broadcast must not crash (AudioService throws)
                val max = runCatching { context.getSystemService(AudioManager::class.java)?.getStreamMaxVolume(type) }.getOrDefault(0) ?: 0
                if (value < 0 || max <= 0) return
                val glyphs = Settings.customGlyphs(context)
                val raw = Settings.volumeStyleRaw(context)
                val custom = customStyleGlyphId(raw)?.let { id -> glyphs.firstOrNull { it.id == id }?.frame }
                val extended = value > max
                val now = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)   // JVM-reachable: unmocked SystemClock throws
                if (classicDuplicateDropped(extended, now, MatrixController.lastExtendedAtMs)) return
                if (extended) MatrixController.lastExtendedAtMs = now
                // 2.6.7/2.6.9: EVERY non-x10 event (the /15 classic scale like 7/15 AND the /16
                // slider-unit twins like 13/16) maps to a WRONG bucket (7/15 -> 0, 13/16 -> 10) and
                // is always followed within ~100 ms by the authoritative x10 event (70/16, 130/16).
                // Displaying them flashes a wrong glyph for a split second - the "skipped steps"
                // jank. All non-x10 events are therefore DEFERRED 150 ms: if the x10 event arrives
                // in that window (it always does on a press) it does the display; a lone non-x10
                // state (volume 0) still shows, just 150 ms late.
                if (!extended) {
                    MatrixController.log("volume $value/$max pre-x10 deferred (+${now - lastEventMs}ms)")
                    lastEventMs = now
                    pendingX1?.let { handler.removeCallbacks(it) }
                    val scheduledAt = now
                    val eventValue = value
                    val eventMax = max
                    val display = Runnable {
                        pendingX1 = null
                        if (MatrixController.lastExtendedAtMs > scheduledAt) return@Runnable   // x10 twin handled it
                        val b = volumeBucket(eventValue, eventMax)
                        MatrixController.log("volume $eventValue/$eventMax -> bucket $b style=$raw (deferred)")
                        show(context, raw, custom, b, eventValue, eventMax)
                    }
                    pendingX1 = display
                    handler.postDelayed(display, 150)
                    return
                }
                val gap = now - lastEventMs
                lastEventMs = now
                val bucket = volumeBucket(value, max)
                MatrixController.log("volume $value/$max -> bucket $bucket style=$raw +${gap}ms")
                show(context, raw, custom, bucket, value, max)
            }
        }
        receiver = r
        ContextCompat.registerReceiver(ctx, r, IntentFilter("android.media.VOLUME_CHANGED_ACTION"), ContextCompat.RECEIVER_NOT_EXPORTED)
        MatrixController.log("volume receiver registered")   // diagnostics: first link of the register -> event -> render chain
    }

    fun stop(ctx: Context) {
        receiver?.let { runCatching { ctx.unregisterReceiver(it) } }
        receiver = null
    }
}

/** Pure (JVM tested): a classic-scale event is dropped as the duplicate of an extended-scale
 *  press while it lands within the 1 s window (2.4.11: the phone fires TWO events per press on
 *  different scales). Exactly 1 s after the extended event the window has closed. */
internal fun classicDuplicateDropped(extended: Boolean, nowMs: Long, lastExtendedAtMs: Long): Boolean =
    !extended && nowMs - lastExtendedAtMs < 1000

/** Prefix marking a volume style backed by a saved custom glyph; the rest is the glyph id. */
const val CUSTOM_STYLE_PREFIX = "custom:"

/** The volume style rendered from the step icon pack (v2.0.2), stored raw in volume_style. */
const val STEPS_VOLUME_STYLE = "steps"

/** The stored style string for a custom indicator built from the glyph [glyphId]. */
fun customStyleKey(glyphId: String): String = "$CUSTOM_STYLE_PREFIX$glyphId"

/** Pure (JVM tested): the glyph id inside a "custom:<glyphId>" style string, null for built-in styles. */
internal fun customStyleGlyphId(raw: String): String? =
    if (raw.length > CUSTOM_STYLE_PREFIX.length && raw.startsWith(CUSTOM_STYLE_PREFIX))
        raw.removePrefix(CUSTOM_STYLE_PREFIX)
    else null

/** Pure resolution (JVM tested): "custom:<glyphId>" renders the glyph composited with the level dots
 *  (the BAR dot row, same composite renderer as the step icons); a deleted glyph falls back to plain BAR.
 *  Built-in style names pass through, unknown strings fall back to BAR. */
fun resolveVolumeStyle(raw: String, custom: Frame?): Pair<VolumeStyle, Frame?> {
    if (customStyleGlyphId(raw) != null) return VolumeStyle.BAR to custom
    return (VolumeStyle.entries.firstOrNull { it.name == raw } ?: VolumeStyle.BAR) to null
}

/** Volume bucket = the slider number rounded to tens (Nothing's 0..160 slider), capped at 160.
 *  Max is ignored: the same press also fires a classic-scale duplicate (e.g. 10/15) that the
 *  receiver filters by the extended-event gate. */
fun volumeBucket(level: Int, max: Int): Int = (level / 10).coerceIn(0, 16) * 10

/** Pure frame for a volume level (0..max) in the configured style; level 0 is a single dim centre dot.
 *  With a `step` glyph, the glyph renders beside the level dots; dots win where both are lit. */
fun volumeFrame(style: VolumeStyle, level: Int, max: Int, n: Int = 13, step: Frame? = null): Frame {
    val base = levelFrame(style, level, max, n)
    if (step == null) return base
    val g = Grid(n)
    for (i in 0 until n * n) { val v = step.getOrNull(i) ?: 0; if (v > 127) g.set(i % n, i / n, v) }
    for (i in 0 until n * n) if (base[i] > 0) g.set(i % n, i / n, base[i])
    return g.frame()
}

/** Pure (JVM tested): the STEPS style frame — ONLY the drawn bucket glyph. A null glyph (bucket
 *  without a saved icon) falls back to the built-in ladder: a progress fill that grows with the
 *  bucket, so every step is distinct without drawing anything. */
fun stepsVolumeFrame(stepIcon: Frame?, bucket: Int, n: Int = 13): Frame =
    stepIcon ?: builtInLadderFrame(bucket, n)

/** Built-in STEPS pattern: the round window fills top-left to bottom-right with the bucket
 *  (0..160). Distinct for every bucket; bucket 0 is a single dim centre dot. */
fun builtInLadderFrame(bucket: Int, n: Int = 13): Frame {
    val cells = (0 until n * n).filter { inCircle(n, it % n, it / n) }
    if (bucket <= 0) {
        // the documented contract: one dim centre dot at silence
        val g0 = Grid(n); g0.set(n / 2, n / 2, 120); return g0.frame()
    }
    val lit = (bucket.coerceIn(0, 160) / 160.0 * cells.size).roundToInt()
    val g = Grid(n)
    for (i in 0 until lit) { val idx = cells[i]; g.set(idx % n, idx / n) }
    return g.frame()
}

private fun levelFrame(style: VolumeStyle, level: Int, max: Int, n: Int): Frame {
    val g = Grid(n)
    val mid = n / 2
    if (level <= 0 || max <= 0) { g.set(mid, mid, 120); return g.frame() }
    val frac = level.coerceAtMost(max).toDouble() / max
    when (style) {
        VolumeStyle.RING -> {
            val maxA = frac * 2 * PI
            for ((x, y, a) in boundaryRing(n)) if (a <= maxA) g.set(x, y)
        }
        VolumeStyle.NUMBER -> {
            val pct = (frac * 100).roundToInt()
            if (pct >= 100) g.text("100", 1, 4)
            else g.text(String.format(java.util.Locale.US, "%02d", pct), 3, 4)
        }
        else -> {
            g.set(1, mid, 120); g.set(n - 2, mid, 120)
            val lit = (frac * 8).roundToInt()
            for (i in 0 until lit.coerceAtMost(4)) g.set(2 + i, mid)
            for (i in 0 until (lit - 4).coerceAtMost(4)) g.set(7 + i, mid)
        }
    }
    return g.frame()
}

/** The visible circle boundary pixels of an n*n grid, with their clockwise-from-top angle, ordered by angle. */
internal fun boundaryRing(n: Int): List<Triple<Int, Int, Double>> {
    val c = (n - 1) / 2.0
    val px = mutableListOf<Triple<Int, Int, Double>>()
    for (y in 0 until n) for (x in 0 until n) {
        if (!inCircle(n, x, y)) continue
        val edge = !inCircle(n, x - 1, y) || !inCircle(n, x + 1, y) || !inCircle(n, x, y - 1) || !inCircle(n, x, y + 1)
        if (edge) {
            var a = atan2(x - c, c - y)
            if (a < 0) a += 2 * PI
            px += Triple(x, y, a)
        }
    }
    return px.sortedBy { it.third }
}
