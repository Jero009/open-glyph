package com.jero009.openglyph.gestures

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import com.jero009.openglyph.actions.ActionExecutor
import com.jero009.openglyph.actions.Actions
import com.jero009.openglyph.aod.AodGalleryToyService
import com.jero009.openglyph.aod.toyActive // wp:b5core-gestures
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.status.TriggerService
import com.jero009.openglyph.status.VolumeIndicator
import java.io.File

/** WP-B5 (Museum 16.5): the gesture events. Each binds to a B2 action string parsed by
 *  actions/Actions.kt (GestureStore bindings; default [GestureEngine.defaultBinding]). */
enum class GestureEvent {
    DOUBLE_KNOCK, TRIPLE_KNOCK, TILT, PICKUP, FACE_DOWN, FAINT_KNOCK;

    /** The storage suffix of the binding key (wp:b5_bind_<key>) and the log name. */
    val key: String get() = name.lowercase()
}

/** WP-B5 (Museum 16.5): the pure gesture engine over recorded sample arrays. Reuses A1's
 *  [GravityTracker] for the gravity estimate and [Pocket] for pocket-force rejection; adds
 *  [Orientation] (tilt/pick-up/face-down) and [KnockFsm] (double/triple/faint knock).
 *
 *  Arming (Museum parity): design up AND (screen off OR face down); the
 *  `gestures_with_screen_on` pref (Config.withScreenOn) relaxes the screen condition. The
 *  runtime inputs are plain properties: [designUp], [screenOff], [timerRinging].
 *
 *  Events processed at most every [EVENT_PERIOD_MS]; orientation at most every
 *  [ORIENT_PERIOD_MS] (inside [Orientation]). */
const val EVENT_PERIOD_MS = 100L

class GestureEngine(private val cfg: Config = Config()) {

    /** Immutable engine configuration (all Museum-derived, JVM-testable). */
    data class Config(
        val sensitivity: Sensitivity = Sensitivity.MEDIUM,
        val periodMs: Double = 10.0,          // the B5 sensor period (TYPE_ACCELEROMETER, 10 ms)
        val withScreenOn: Boolean = false,    // the gestures_with_screen_on relaxation
    )

    /** Runtime inputs, refreshed by the runtime each tick/callback. */
    var designUp: Boolean = false
    var screenOff: Boolean = false
    var timerRinging: Boolean = false

    /** Why the last candidate event was dropped (A10 diagnostics); null when nothing rejected. */
    var lastReject: String? = null
        private set

    private val grav = GravityTracker()
    private val orientation = Orientation(cfg.sensitivity)
    private val knock = KnockFsm(cfg.sensitivity, cfg.periodMs)
    private var armed = false
    private var lastEventMs = Long.MIN_VALUE

    /** Current arming state from the live inputs (pure; no cached state). */
    fun armedNow(): Boolean =
        designUp && (screenOff || orientation.isFaceDown() || cfg.withScreenOn)

    /** Feed one raw accelerometer sample (m/s^2 + elapsed ms + the last volume-key moment).
     *  Returns the gesture event that fired on THIS sample, null otherwise. */
    fun onSample(x: Double, y: Double, z: Double, nowMs: Long, lastVolumeEventMs: Long): GestureEvent? {
        knock.timerRinging = timerRinging
        val g = grav.onSample(x, y, z, nowMs)

        // orientation only advances on accepted gravity samples; face-down state feeds arming
        val orientEvent = if (g != null) orientation.onSample(g, nowMs) else null
        val wasArmed = armed
        armed = armedNow()
        if (armed != wasArmed) {
            if (armed) GestureLog.armed("design=$designUp screenOff=$screenOff faceDown=${orientation.isFaceDown()}")
            else GestureLog.disarmed("design=$designUp screenOff=$screenOff")
        }
        if (!armed) { if (orientEvent != null) reject("not armed"); return null }

        // knock gate: volume + pocket are inside the FSM; engine adds nothing knock-specific
        val knockEvent = knock.onSample(x, y, z, nowMs, lastVolumeEventMs)
        knock.lastRejectReason?.let { reject("knock: $it") }

        val ev = when {
            knockEvent == KnockEvent.DOUBLE -> GestureEvent.DOUBLE_KNOCK
            knockEvent == KnockEvent.TRIPLE -> GestureEvent.TRIPLE_KNOCK
            knockEvent == KnockEvent.FAINT -> GestureEvent.FAINT_KNOCK
            orientEvent == OrientationEvent.FACE_DOWN -> GestureEvent.FACE_DOWN
            orientEvent == OrientationEvent.TILT -> GestureEvent.TILT
            orientEvent == OrientationEvent.PICKUP -> GestureEvent.PICKUP
            else -> null
        } ?: return null

        // at most one event per EVENT_PERIOD_MS
        if (lastEventMs != Long.MIN_VALUE && nowMs - lastEventMs < EVENT_PERIOD_MS) {
            reject("throttled"); return null
        }
        lastEventMs = nowMs
        GestureLog.fire(ev.name)
        return ev
    }

    fun reset() {
        grav.reset()
        orientation.reset()
        knock.reset()
        armed = false
        lastEventMs = Long.MIN_VALUE
    }

    private fun reject(reason: String) {
        lastReject = reason
        GestureLog.reject(reason)
    }

    companion object {
        /** Audit Task 4: every gesture event defaults to UNSET (blank): no action on fresh
         *  installs (a pocket pickup must not skip tracks). Museum parity (media:next) is an
         *  explicit bind in the gestures picker. */
        fun defaultBinding(event: GestureEvent): String = ""
    }

    // wp:b3-rules
    /** WP-B3: the live face-down flag for the rules snapshot (false until gravity samples flow). */
    fun isFaceDown(): Boolean = orientation.isFaceDown()
    // /wp:b3-rules
}

/** WP-B5 runtime wiring (started via the wp:b5core-gestures ServiceHooks hook - never edits
 *  TriggerService). Registers a TYPE_ACCELEROMETER listener at the 10 ms period with a 50 ms
 *  maxReportLatency batch while the master switch (tool_gestures) is on; feeds the pure
 *  engine; on fire: optional vibration + the bound B2 action via ActionExecutor.
 *
 *  Arming inputs, refreshed on the 1 s lifecycle tick and used per-sample:
 *  - designUp: the C2-9 toyActive flag OR the service design-up approximation (TriggerService
 *    is up, nothing owns/holds the matrix, and the selected AOD design resolves);
 *  - screenOff: PowerManager.isInteractive == false (relaxed by wp:b5_screen_on in Config);
 *  - timerRinging: the timer hold ("action:timer", ActionExecutor.TIMER_HOLD) on the matrix -
 *    exactly the one-faint-knock ring window. */
object GestureRuntime {
    private const val TAG = "GestureRuntime"
    private const val SAMPLE_PERIOD_US = 10_000     // 10 ms (Museum 16.5)
    private const val MAX_REPORT_LATENCY_US = 50_000  // 50 ms batching, no HIGH_SAMPLING_RATE_SENSORS
    private const val ACTION_TIMER_HOLD_ID = "action:timer"

    private var appCtx: Context? = null
    private var handler: Handler? = null
    private var sensorManager: SensorManager? = null
    private var listener: SensorEventListener? = null
    private var engine: GestureEngine? = null
    private val ticker = object : Runnable {
        override fun run() {
            val ctx = appCtx ?: return
            updateListening(ctx)
            handler?.postDelayed(this, 1000L)
        }
    }

    fun start(ctx: Context) {
        appCtx = ctx.applicationContext
        GestureLog.sink = { line -> MatrixController.log(line) }
        handler = Handler(Looper.getMainLooper())
        handler?.post(ticker)
        MatrixController.log("$TAG started")
    }

    fun stop(ctx: Context) {
        handler?.removeCallbacks(ticker)
        unregister()
        sensorManager = null
        engine = null
        handler = null
        appCtx = null
        MatrixController.log("$TAG stopped")
    }

    // wp:b3-rules
    /** WP-B3: the merged gestures tracker's face-down flag for the rules snapshot. */
    fun faceDown(): Boolean = runCatching { engine?.isFaceDown() == true }.getOrDefault(false)
    // /wp:b3-rules

    /** Register/unregister per the master switch, and refresh the engine's runtime inputs. */
    private fun updateListening(ctx: Context) {
        val want = Settings.gesturesEnabled(ctx)
        val e = engine
        if (want && e == null) {
            val cfg = GestureEngine.Config(
                sensitivity = Sensitivity.of(GestureStore.sensitivityRaw(ctx)),
                periodMs = SAMPLE_PERIOD_US / 1000.0,
                withScreenOn = GestureStore.withScreenOn(ctx))
            engine = GestureEngine(cfg)
        } else if (!want && e != null) {
            unregister()
            engine = null
        }
        if (want && listener == null) register(ctx)
        val eng = engine ?: return
        eng.designUp = designUp(ctx)
        eng.screenOff = !isInteractive(ctx)
        eng.timerRinging = runCatching { AppMode.hasHold(ACTION_TIMER_HOLD_ID) }.getOrDefault(false)
        GestureLog.csvEnabled = GestureStore.debugCsv(ctx)
        GestureLog.csvFile = if (GestureLog.csvEnabled) File(ctx.cacheDir, "gestures_debug.csv") else null
    }

    /** Design live on the matrix: the toy, or the service design-up state (approximated without
     *  touching TriggerService: it is RUNNING, nothing owns/holds the matrix, and the selected
     *  AOD design resolves). */
    private fun designUp(ctx: Context): Boolean {
        if (toyActive) return true
        if (!TriggerService.RUNNING) return false
        if (runCatching { AppMode.owned() || AppMode.holdsActive() }.getOrDefault(true)) return false
        return runCatching {
            Designs.resolve(ctx, Settings.aodDesignId(ctx)) != null
        }.getOrDefault(false)
    }

    private fun isInteractive(ctx: Context): Boolean = runCatching {
        val pm = ctx.getSystemService(PowerManager::class.java)
        pm?.isInteractive ?: true
    }.getOrDefault(true)

    private fun unregister() {
        listener?.let { l -> runCatching { sensorManager?.unregisterListener(l) } }
        listener = null
    }

    /** Register the accelerometer listener (call on a tick when engine exists but no listener). */
    private fun register(ctx: Context): Boolean {
        val eng = engine ?: return false
        val sm = ctx.getSystemService(SensorManager::class.java) ?: return false
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: run {
            MatrixController.log("$TAG: no accelerometer"); return false
        }
        val l = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val nowMs = runCatching { SystemClock.elapsedRealtime() }
                    .getOrDefault(System.currentTimeMillis())
                val ev = engine?.onSample(
                    event.values[0].toDouble(), event.values[1].toDouble(), event.values[2].toDouble(),
                    nowMs, VolumeIndicator.lastVolumeEventMs) ?: return
                onGesture(ev)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        val ok = runCatching {
            sm.registerListener(l, sensor, SAMPLE_PERIOD_US, MAX_REPORT_LATENCY_US)
        }.getOrDefault(false)
        if (ok) {
            listener = l
            sensorManager = sm
            MatrixController.log("$TAG listening (${SAMPLE_PERIOD_US / 1000} ms, batch ${MAX_REPORT_LATENCY_US / 1000} ms)")
        }
        return ok
    }

    private fun onGesture(ev: GestureEvent) {
        val ctx = appCtx ?: return
        // audit Task 4: unset (blank) binding - no action, no log noise
        val raw = GestureStore.binding(ctx, ev)
        if (raw.isBlank()) return
        if (GestureStore.vibrate(ctx)) {
            runCatching {
                val v = ctx.getSystemService(Vibrator::class.java)
                if (Build.VERSION.SDK_INT >= 29)
                    v?.vibrate(VibrationEffect.createOneShot(120, VibrationEffect.DEFAULT_AMPLITUDE))
                else @Suppress("DEPRECATION") v?.vibrate(120)
            }
        }
        val action = Actions.parse(raw)
        if (action == null) {
            MatrixController.log("$TAG: unparseable binding for ${ev.key}")
            return
        }
        val result = ActionExecutor.execute(ctx, action)
        MatrixController.log("$TAG fired ${ev.key} -> ${result::class.simpleName}")
    }
}
