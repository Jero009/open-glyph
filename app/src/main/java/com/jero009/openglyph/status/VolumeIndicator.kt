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
    private var lastEventMs = 0L     // diagnostics: ms gap between consecutive volume events
    // wp:a1-shake
    /** Moment of the last volume event (SystemClock base): the shake pipeline rejects
     *  shakes within 2 s of any volume-key press (Museum 16.5 pocket/cable rule). */
    @Volatile var lastVolumeEventMs: Long = 0L
    // /wp:a1-shake
    private var lastExtendedBucket = Int.MIN_VALUE   // bucket of the last authoritative x10 event
    private val handler = Handler(Looper.getMainLooper())
    private val pendingBuckets = ArrayDeque<Int>()   // buckets waiting for display, oldest first
    private var pumpScheduled = false
    private var lastCtx: Context? = null
    private var lastRaw = ""
    private var lastCustom: Frame? = null
    private var lastValue = 0
    private var lastMax = 0
    // wp:volpoll
    /** Last STREAM_MUSIC bucket the poll observed; null until the first sample primes it. */
    private var pollPrevBucket: Int? = null
    // /wp:volpoll

    /** Dwell per glyph while walking the pending queue: writes spaced wider than the panel's
     *  tear threshold, so no frame rips mid-update ("intrusion" of the previous glyph). */
    private val VOLUME_DWELL_MS = 120L
    private val QUEUE_CAP = 13   // every step walks, in order (Jernej's spec): cap = full range

    /** Queues a mapped bucket for display. The pump walks the queue at [VOLUME_DWELL_MS] per
     *  glyph: every bucket shows, writes never land close enough to tear a frame, and the queue
     *  cap keeps the walk at most a few hundred ms behind the finger. */
    private fun enqueue(bucket: Int, context: Context, raw: String, custom: Frame?, value: Int, max: Int) {
        lastCtx = context; lastRaw = raw; lastCustom = custom; lastValue = value; lastMax = max
        if (pendingBuckets.lastOrNull() == bucket) return
        if (pendingBuckets.size >= QUEUE_CAP) pendingBuckets.removeFirst()
        val wasEmpty = pendingBuckets.isEmpty()
        pendingBuckets.addLast(bucket)
        if (!pumpScheduled) {
            pumpScheduled = true
            if (wasEmpty) handler.post(pump) else handler.postDelayed(pump, VOLUME_DWELL_MS)
        }
    }

    private val pump = object : Runnable {
        override fun run() {
            val b = pendingBuckets.removeFirstOrNull()
            val ctx = lastCtx
            if (b == null || ctx == null) { pumpScheduled = false; return }
            show(ctx, lastRaw, lastCustom, b, lastValue, lastMax)
            if (pendingBuckets.isNotEmpty()) handler.postDelayed(this, VOLUME_DWELL_MS) else pumpScheduled = false
        }
    }

    /** The single display path for every event kind. */
    private fun show(context: Context, raw: String, custom: Frame?, bucket: Int, value: Int, max: Int) {
        // wp:a4-volhold
        // teardown timing: the flash window is volumeSeconds, extended by volume_hold_ms so the
        // indicator holds ~2 s after the LAST event (each queued event re-shows through this
        // path, resetting the teardown - a burst keeps it alive and the hold counts from the
        // last press). hold 0 = the legacy volumeSeconds window only.
        val teardownMs = volumeTeardownMs(Settings.volumeSeconds(context) * 1000L, Settings.volumeHoldMs(context))
        // /wp:a4-volhold
        if (raw == STEPS_VOLUME_STYLE) {
            // STEPS: the drawn glyph for the nearest bucket at or below the current volume
            // (falling back upward, then to plain BAR when the pack is empty) + BAR level dots
            AppMode.flash(stepsVolumeFrame(Settings.nearestStepIcon(context, bucket), bucket), teardownMs)
        } else if (custom != null) {
            // a drawn custom indicator replaces the whole frame - no level dots over it
            AppMode.flash(custom, teardownMs)
        } else {
            val (style, _) = resolveVolumeStyle(raw, null)
            AppMode.flash(volumeFrame(style, value, max), teardownMs)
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
                // 2.6.12: INSTANT display for every event kind, each mapped by its own scale:
                // - x10 events (value > max, e.g. 130/16): the authoritative bucket, value/10*10
                // - /15 classics (e.g. 7/15): the same volume on the 15-step scale -> v/15*16 steps
                //   *10 (7/15 -> 70, 12/15 -> 130); before 2.6.12 they flashed glyph 0
                // - /16 slider-unit twins (e.g. 13/16): when value*10 == the last x10 bucket the
                //   twin is the OLD state re-reported on the small scale (13*10 == 130) -> skipped
                //   INSTANTLY (no deferral lag); anything else maps value -> bucket as confirmed
                //   ("UI 10 -> glyph 10")
                val gap = now - lastEventMs
                lastEventMs = now
                // wp:a1-shake
                lastVolumeEventMs = now
                // /wp:a1-shake
                val bucket: Int
                when {
                    extended -> {
                        bucket = volumeBucket(value, max)
                        lastExtendedBucket = bucket
                    }
                    // /16 small-scale events are the SAME volume in slider steps: 2/16 is 20,
                    // 1/16 is 10 (the log proves it: each is followed by its x10 twin ~10 ms
                    // later, and the sweep steps agree). Mapping value -> value flashed garbage
                    // buckets 1/2/3 (whose nearest glyph is 0) between the real steps.
                    max == 16 -> {
                        bucket = (value * 10).coerceIn(0, 160)
                        lastExtendedBucket = bucket
                    }
                    else -> {
                        bucket = classicBucket(value)
                        lastExtendedBucket = bucket
                    }
                }
                MatrixController.log("volume $value/$max -> bucket $bucket style=$raw +${gap}ms")
                enqueue(bucket, context, raw, custom, value, max)
            }
        }
        receiver = r
        ContextCompat.registerReceiver(ctx, r, IntentFilter("android.media.VOLUME_CHANGED_ACTION"), ContextCompat.RECEIVER_NOT_EXPORTED)
        MatrixController.log("volume receiver registered")   // diagnostics: first link of the register -> event -> render chain
    }

    fun stop(ctx: Context) {
        receiver?.let { runCatching { ctx.unregisterReceiver(it) } }
        receiver = null
        pendingBuckets.clear()
        pumpScheduled = false
        pollPrevBucket = null   // the next start primes on the current level without flashing it
    }

    // wp:volpoll
    /** Poll hook, called by TriggerService.renderLoop every tick while the volume tool is
     *  enabled. The OS delivers VOLUME_CHANGED_ACTION to backgrounded apps ~500 ms late (A069P
     *  measurement: AudioService 13:56:13.341 -> receiver 13:56:13.852), so the poll samples
     *  STREAM_MUSIC directly: a press shows within one fast tick even with the app closed. The
     *  delayed broadcast echo stays harmless - its bucket lands on an already-shown state, the
     *  pump re-shows the same frame (the write is dedupe-skipped) and resets the teardown
     *  exactly like today's multi-event presses. Unchanged buckets never re-show
     *  (pollPrevBucket). Media volume only: ringer/alarm streams keep the broadcast path. */
    fun poll(ctx: Context) {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return
        val value = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(-1)
        val max = runCatching { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0)
        if (value < 0 || max <= 0) return
        val bucket = classicBucket(value)
        val prev = pollPrevBucket
        pollPrevBucket = bucket   // every sample primes, show or not
        if (!pollShowsChanged(prev, bucket)) return
        val now = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
        lastVolumeEventMs = now   // wp:a1-shake: a poll-driven flash suppresses shakes like a press
        MatrixController.log("volume poll $value/$max -> bucket $bucket")
        val glyphs = Settings.customGlyphs(ctx)
        val raw = Settings.volumeStyleRaw(ctx)
        val custom = customStyleGlyphId(raw)?.let { id -> glyphs.firstOrNull { it.id == id }?.frame }
        // hop to the main handler: the pump and the broadcast receiver mutate the queue there
        handler.post { enqueue(bucket, ctx, raw, custom, value, max) }
    }
    // /wp:volpoll
}

/** Pure (JVM tested): a classic-scale event is dropped as the duplicate of an extended-scale
 *  press while it lands within the 1 s window (2.4.11: the phone fires TWO events per press on
 *  different scales). Exactly 1 s after the extended event the window has closed. */
/** Pure (JVM tested): a /15 classic event's bucket on the real volume scale - the classic value
 *  is the step on a 15-step slider, and the real scale is the 16-step slider * 10 (7/15 -> 70,
 *  12/15 -> 130). FLOOR division, never rounding: 8/15 -> 80 (rounding gave 90, one step up). */
internal fun classicBucket(value: Int): Int =
    ((value * 16 / 15) * 10).coerceAtMost(160)

internal fun classicDuplicateDropped(extended: Boolean, nowMs: Long, lastExtendedAtMs: Long): Boolean =
    !extended && nowMs - lastExtendedAtMs < 1000

/** Pure (JVM tested): the poll shows a bucket only once primed and only on a change. The first
 *  sample after a stop primes without showing, so restarting the tool or the service never
 *  flashes the stored volume. */
internal fun pollShowsChanged(prevBucket: Int?, bucket: Int): Boolean =
    prevBucket != null && prevBucket != bucket

/** Pure (JVM tested): the teardown window for a volume flash. WP-A4: with a hold, the window is
 *  `volumeSeconds` + `volume_hold_ms` (each queued event re-shows and resets it, so it expires
 *  hold ms after the LAST event); hold 0 = the legacy `volumeSeconds` window only. */
internal fun volumeTeardownMs(baseMs: Long, holdMs: Int): Long =
    if (holdMs > 0) baseMs + holdMs.coerceIn(0, VOLUME_HOLD_MAX_MS).toLong() else baseMs

/** WP-A4: the hold after the last volume event, in ms; only 0 and [VOLUME_HOLD_MAX_MS] are valid. */
const val VOLUME_HOLD_MAX_MS = 2000

/** Pure (JVM tested): the read-side clamp for `volume_hold_ms` - anything but 0 snaps to the 2000 default. */
internal fun volumeHoldClamped(ms: Int): Int = if (ms <= 0) 0 else VOLUME_HOLD_MAX_MS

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
