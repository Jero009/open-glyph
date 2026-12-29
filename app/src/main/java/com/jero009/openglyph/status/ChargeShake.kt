package com.jero009.openglyph.status

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.data.Settings.V4_MAX_FRAME_MS
import com.jero009.openglyph.data.Settings.V4_MIN_FRAME_MS
import com.jero009.openglyph.gestures.Sensitivity
import com.jero009.openglyph.gestures.ShakePipeline
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.MatrixController
import kotlin.math.abs

/** v2.6 charging shake percent pack. While the Battery tool is on, an accelerometer listener
 *  detects a shake and flashes the active charge pack's glyph for the current battery percent
 *  bucket: an animated glyph plays ONE full cycle at its own per-frame durations, a static glyph
 *  flashes 4 s, an empty bucket plays the nearest drawn bucket at or below the level; the plain
 *  percent number only for a completely empty pack. Fires only when the phone
 *  is LAYING FLAT (2.6.1), plugged in or not. WP-A1: detection itself delegated to the shared
 *  gestures.ShakePipeline (Museum 16.5: stillness arm, gravity EMA, pocket + volume gates,
 *  sensitivity thresholds) - this file keeps only session + playback. */

/** Pure (JVM tested): the phone is FACE DOWN - screen toward the table, glyph toward the sky
 *  (gravity along -z in Android's device frame). The shake pack only fires from this pose
 *  (Jernej: face up on the table must NOT fire - 2.6.4). */
internal fun isFacingDown(gx: Float, gy: Float, gz: Float): Boolean =
    abs(gx) < 4f && abs(gy) < 4f && gz < -6f

/** Minimum gap between two shake triggers, ms - one shake fires one flash. (WP-A1: the
 *  re-arm gate; the 500 ms debounce lives in gestures/ShakeDetector.kt.) */
const val SHAKE_REFRACTORY_MS = 1500L

/** Static (empty slot / single-frame glyph) flash length, ms. */
const val SHAKE_STATIC_MS = 4000L

/** Minimum flash length for an animated glyph: a cycle shorter than this LOOPS until 4 s pass
 *  (Jernej: the takeover was too short to read); a cycle of 4 s+ plays exactly once. */
const val SHAKE_MIN_MS = 4000L

/** Cap on an animated cycle so a long imported glyph cannot hold the matrix forever. */
const val SHAKE_MAX_CYCLE_MS = 15000L

/** Pure (JVM tested): battery percent -> charge bucket. Coarse (packs of 10%): 0..100 step 10,
 *  only exactly 100% hits bucket 100 (91-99% -> 90). Fine mode (per-percent packs): the exact
 *  clamped percent. */
fun chargeBucket(percent: Int, fine: Boolean = false): Int =
    if (fine) percent.coerceIn(0, 100) else ((percent / 10).coerceIn(0, 10)) * 10

/** Pure (JVM tested): the per-frame playback duration of a glyph, clamped like store v4. */
private fun frameMs(glyph: CustomGlyph, index: Int): Long =
    glyph.frameDurAt(index).coerceIn(V4_MIN_FRAME_MS, V4_MAX_FRAME_MS).toLong()

/** Pure (JVM tested): total playback length - static 4 s for null/single-frame; animated, the one-
 *  cycle sum of the clamped per-frame durations capped at [SHAKE_MAX_CYCLE_MS], but never shorter
 *  than [SHAKE_MIN_MS] (a shorter cycle LOOPS until 4 s pass). */
fun shakeFlashMs(glyph: CustomGlyph?): Long {
    if (glyph == null || glyph.frames.size <= 1) return SHAKE_STATIC_MS
    var total = 0L
    for (i in glyph.frames.indices) total += frameMs(glyph, i)
    return total.coerceAtLeast(SHAKE_MIN_MS).coerceAtMost(SHAKE_MAX_CYCLE_MS)
}

/** Pure (JVM tested): the frame playing at [elapsedMs] into the flash - always 0 for a single-frame
 *  glyph; for animated ones a cumulative-duration walk that LOOPS while the cycle is shorter than
 *  [SHAKE_MIN_MS] (matching [shakeFlashMs]'s 4 s floor) and plays ONCE past 4 s, returning -1 once
 *  the final cycle ends. Uses the same per-frame clamps as [shakeFlashMs]. */
fun shakeFrameIndex(glyph: CustomGlyph, elapsedMs: Long): Int {
    if (glyph.frames.size <= 1) return 0
    val capped = shakeFlashMs(glyph)
    if (elapsedMs >= capped) return -1
    var cycle = 0L
    for (i in glyph.frames.indices) cycle += frameMs(glyph, i)
    if (cycle <= 0) return -1
    val loops = cycle < SHAKE_MIN_MS
    val t = if (loops) elapsedMs % cycle else elapsedMs
    var acc = 0L
    for (i in glyph.frames.indices) {
        acc += frameMs(glyph, i)
        if (t < acc) return i
    }
    return -1
}

/** Pure (JVM tested): the bucket whose glyph plays for the level's [bucket] - the nearest drawn
 *  bucket at or below it, else the lowest drawn one; null only when the pack is COMPLETELY empty
 *  (the caller then falls back to the plain percent number). WP-fix-shake: an empty bucket must
 *  not silently degrade to a number. */
internal fun playbackBucket(drawn: Collection<Int>, bucket: Int): Int? =
    drawn.filter { it <= bucket }.maxOrNull() ?: drawn.minOrNull()

/** The shake sensor session (2.6.1): runs whenever the Battery tool is on, CHARGING OR NOT -
 *  the pose gate (laying flat) replaces charging as the trigger condition. The partial wake
 *  lock is only held while plugged in (external power, screen-off shakes must work there);
 *  unplugged the sensor sleeps with the SoC in doze, so a shake may not register until the
 *  screen wakes - accepted, a permanent wake lock would drain the battery. */
object ChargeShake {
    private const val HOLD_ID = "charge_shake"
    private var sensorManager: SensorManager? = null
    private var listener: SensorEventListener? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    /** Cable state from the last BatteryTool tick: the shake reads the pack that matches it. */
    @Volatile private var chargingNow = false
    private val endPlayback = Runnable {
        AppMode.hold(HOLD_ID, null)
        AppMode.render()   // drop the hold on the next tick so the AOD design resumes
    }
    @Volatile private var lastTriggerMs = 0L
    /** WP-A1: the shared gesture pipeline (gravity EMA, stillness arm, pocket gate, thresholds). */
    private var pipeline = ShakePipeline(Sensitivity.MEDIUM)
    /** Which stored sensitivity the current pipeline was built from (rebuild on change). */
    private var pipelineSensitivityRaw: String? = null

    /** Ensures the sensor matches the Battery tool state: registered while the tool is on,
     *  unregistered when it goes off. The wake lock follows the CABLE, not the session.
     *  [charging] is also remembered for the shake moment: it picks the unplugged pack.
     *  WP-A1: the pipeline rebuilds when the stored sensitivity changed (no tool restart). */
    fun sync(ctx: Context, charging: Boolean) {
        chargingNow = charging
        val raw = Settings.shakeSensitivityRaw(ctx)
        if (raw != pipelineSensitivityRaw) {
            pipeline = ShakePipeline(Sensitivity.of(raw))
            pipelineSensitivityRaw = raw
        }
        if (listener == null) start(ctx)
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (charging && wakeLock == null) {
            wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "openglyph:charge_shake")?.apply {
                setReferenceCounted(false)
                acquire(SHAKE_MAX_SESSION_MS)
            }
            MatrixController.log("charge shake wake lock on")
        } else if (!charging && wakeLock != null) {
            runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
            wakeLock = null
            MatrixController.log("charge shake wake lock off")
        }
    }

    private fun start(ctx: Context) {
        if (listener != null) return
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val l = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val v = event.values
                val now = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
                // WP-A1: detection lives in gestures/ShakePipeline; the face-down pose gate
                // (2.6.4, unchanged) and the vibration option stay here at the call site.
                val fired = pipeline.onSample(
                    v[0].toDouble(), v[1].toDouble(), v[2].toDouble(), now,
                    VolumeIndicator.lastVolumeEventMs,
                )
                if (fired) {
                    lastTriggerMs = now
                    val g = pipeline.gravity
                    if (isFacingDown(g.x.toFloat(), g.y.toFloat(), g.z.toFloat())) {
                        onShake(ctx, now)
                        if (Settings.shakeVibrate(ctx)) vibrateOnce(ctx)
                    }
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        sensorManager = sm
        listener = l
        sm.registerListener(l, sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SensorManager.SENSOR_DELAY_GAME,
            Handler(Looper.getMainLooper()))
        MatrixController.log("charge shake sensor on")
    }

    fun stop(ctx: Context) {
        if (listener == null && wakeLock == null && !AppMode.hasHold(HOLD_ID)) return
        listener?.let { runCatching { sensorManager?.unregisterListener(it) } }
        listener = null
        sensorManager = null
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
        // a flash still playing when the cable comes out must not linger: kill the hold and its
        // scheduled release right here (unplug mid-shake used to leave a dead hold for up to 15 s)
        handler.removeCallbacks(endPlayback)
        AppMode.hold(HOLD_ID, null)
        MatrixController.log("charge shake sensor off")
    }

    /** Optional buzz on fire (WP-A1): a short click, best effort - vibration is cosmetic. */
    private fun vibrateOnce(ctx: Context) {
        runCatching {
            ctx.getSystemService(android.os.Vibrator::class.java)
                ?.vibrate(android.os.VibrationEffect.createPredefined(android.os.VibrationEffect.EFFECT_CLICK))
        }
    }

    /** The shake moment: resolve the pack's glyph for the current percent bucket and show it.
     *  v2.7: shakes on battery read the UNPLUGGED pack, plug-in and shakes while charging the
     *  active (charging) pack. */
    private fun onShake(ctx: Context, nowMs: Long) {
        // wp:b15-achievements: a genuine shake fired (pose gate passed) - count it even when
        // the tool/level gates below skip the flash, the counter tracks shakes FIRED
        com.jero009.openglyph.achievements.AchievementStore.record(ctx,
            com.jero009.openglyph.achievements.Counter.SHAKES)
        // /wp:b15-achievements
        if (!Settings.toolEnabled(ctx, StatusTools.BATTERY)) return
        if (AppMode.flashBusy()) return   // same ownership rule as the plug-in percent flash
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? android.os.BatteryManager
        val level = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: Int.MIN_VALUE
        if (level !in 1..100) return
        if (!playPackGlyph(ctx, level, nowMs, chargingNow)) {
            AppMode.flash(percentFrame(level), SHAKE_STATIC_MS)
            AppMode.render()
        }
    }

    /** Plays the pack's glyph for the level (animated: loop to the 4 s minimum, longer
     *  cycles once; static: 4 s). The pack follows the cable: [charging] reads the active pack,
     *  unplugged shakes read the unplugged pack when one is set ("" = the active pack).
     *  WP-fix-shake: the level's own bucket being empty (or holding a stale glyph reference)
     *  plays the NEAREST drawn bucket at or below the level, else the lowest drawn one - the
     *  plain percent number only for a completely empty pack. Returns false when no glyph at
     *  all can be played. Shared by the shake AND the plug-in moment (v2.6.1). */
    fun playPackGlyph(ctx: Context, level: Int, nowMs: Long, charging: Boolean): Boolean {
        val packId = Settings.chargePackIdFor(Settings.chargeUnpluggedPackId(ctx), Settings.chargeActivePackId(ctx), charging)
        val fine = Settings.chargeFine(ctx)
        val bucket = chargeBucket(level, fine)
        val byId = HashMap<String, CustomGlyph>()
        Settings.customGlyphs(ctx).forEach { byId[it.id] = it }
        fun glyphAt(b: Int): CustomGlyph? {
            val ref = Settings.chargeGlyphIdIn(ctx, packId, b)
            if (ref.isEmpty()) return null
            return byId[ref]?.takeIf { it.frames.isNotEmpty() }
        }
        val drawn = (0..100).filter { glyphAt(it) != null }
        val b = playbackBucket(drawn, bucket)
        val glyph = b?.let { glyphAt(it) }
        MatrixController.log("charge pack -> bucket ${b ?: -1} pack=$packId charging=$charging glyph=${glyph?.id ?: "builtin"} level=$level fine=$fine")
        if (glyph == null) return false
        val startMs = nowMs
        AppMode.hold(HOLD_ID) {
            val elapsed = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L) - startMs
            val idx = shakeFrameIndex(glyph, elapsed)
            if (idx < 0 || idx >= glyph.frames.size) null else glyph.frames[idx]
        }
        handler.removeCallbacks(endPlayback)
        handler.postDelayed(endPlayback, shakeFlashMs(glyph) + 100)   // 100 ms grace over the last frame
        AppMode.render()   // push frame 0 NOW - waiting a tick made the takeover feel late (volume lesson)
        return true
    }

    /** The session is bounded by the Battery tool state, not by this cap; the cap is a
     *  leak-protection ceiling in case a stop is somehow missed while the tool stays on forever. */
    private const val SHAKE_MAX_SESSION_MS = 24 * 60 * 60 * 1000L
}
