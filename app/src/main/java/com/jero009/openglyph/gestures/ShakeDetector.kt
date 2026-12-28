package com.jero009.openglyph.gestures

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * WP-A1 (Museum 16.5): the shared shake decision pipeline, pure so plain JVM tests drive it
 * and WP-B5/A3 reuse it. One accelerometer sample in, one boolean out. Museum semantics:
 * the detector ARMS after 500 ms of stillness (Stillness) with a gravity reference
 * (GravityTracker, dt/(150+dt) EMA), ignores pocket/cable chaos (Pocket) and volume-key
 * moments (caller passes VolumeIndicator.lastVolumeEventMs), then fires when the
 * INSTANTANEOUS per-sample burst peak |mag - prevMag| crosses the sensitivity threshold
 * (a real 3-5 Hz hand shake plateaus far below its peaks on the slow delta-EMA; v2.8.0
 * regressed this way - see WP-A1 recal). The 80 ms DeltaEma keeps feeding Pocket and
 * Stillness (sustained-irregularity detection wants the slow signal). The existing
 * 1500 ms refractory stays (re-arm gate); a 500 ms debounce additionally separates
 * firing from arming.
 */
enum class Sensitivity(val thresholdMs2: Double) {
    /** Per-sample thresholds: m/s^2 change on ONE ~20 ms sample (SENSOR_DELAY_GAME). */
    FIRM(15.0), MEDIUM(10.0), GENTLE(7.0);

    companion object {
        /** Stored-string -> sensitivity; anything unknown (or null) is MEDIUM. */
        fun of(raw: String?): Sensitivity = when (raw?.lowercase()) {
            "firm" -> FIRM
            "gentle" -> GENTLE
            else -> MEDIUM
        }
    }
}

const val DELTA_EMA_TAU_MS = 80.0
const val SHAKE_DEBOUNCE_MS = 500L
const val SHAKE_REFRACTORY_MS2 = 1500L
const val VOLUME_REJECT_MS = 2000L

/** EMA of |magnitude change| - the slow sustained-irregularity signal feeding Pocket and
 * Stillness (NOT the fire signal any more: firing uses [lastDelta], the instantaneous
 * per-sample burst peak). Same dt-based alpha as the gravity tracker, gap-dropping. */
class DeltaEma {
    private var value = 0.0
    private var prevMag = 0.0
    private var lastMs = Long.MIN_VALUE

    /** Instantaneous per-sample burst peak |mag - prevMag| of the LAST accepted sample
     *  (0 on the seeding sample). The fire signal. */
    var lastDelta: Double = 0.0
        private set

    /** Current delta-EMA, or null when the sample was dropped (gap over 200 ms). */
    fun onSample(mag: Double, nowMs: Long): Double? {
        if (lastMs == Long.MIN_VALUE || nowMs <= lastMs) {
            value = 0.0
            prevMag = mag
            lastMs = nowMs
            lastDelta = 0.0
            return value
        }
        val dt = (nowMs - lastMs).toDouble()
        if (dt > MAX_SAMPLE_GAP_MS) {
            lastMs = Long.MIN_VALUE
            return null
        }
        val a = dt / (DELTA_EMA_TAU_MS + dt)
        lastDelta = abs(mag - prevMag)
        value += (lastDelta - value) * a
        prevMag = mag
        lastMs = nowMs
        return value
    }

    fun reset() {
        value = 0.0
        prevMag = 0.0
        lastMs = Long.MIN_VALUE
        lastDelta = 0.0
    }
}

class ShakePipeline(private val sensitivity: Sensitivity) {
    private val grav = GravityTracker()
    private val stillness = Stillness()
    private val pocket = Pocket()
    private val deltaEma = DeltaEma()
    private var armed = false
    private var lastFireMs = Long.MIN_VALUE

    /** Latest gravity estimate (for the unchanged face-down pose gate at the call site). */
    var gravity: Vec3 = Vec3(0.0, 0.0, 0.0)
        private set

    /** Feed one raw accelerometer sample (m/s^2 axes + sample time + the last volume-key
     *  moment, SystemClock-based). True EXACTLY on the sample where a shake fires.
     *  ORDER MATTERS: the fire check runs BEFORE this sample's movement updates the
     *  stillness window, or the burst's own motion would kill its own trigger. */
    fun onSample(x: Double, y: Double, z: Double, nowMs: Long, lastVolumeEventMs: Long): Boolean {
        val rawMag = sqrt(x * x + y * y + z * z)
        val d = deltaEma.onSample(rawMag, nowMs) ?: return false   // gap drop (gravity resyncs too)
        val g = grav.onSample(x, y, z, nowMs) ?: return false
        gravity = g
        if (lastVolumeEventMs > 0 && nowMs - lastVolumeEventMs <= VOLUME_REJECT_MS) return false
        if (pocket.onSample(nowMs, d)) return false

        // fire on the stillness state AS OF the previous samples: armed by quiet, burst trips it.
        // Fire signal is the instantaneous per-sample burst peak, not the slow delta-EMA.
        if (armed && deltaEma.lastDelta >= sensitivity.thresholdMs2 &&
            (lastFireMs == Long.MIN_VALUE || nowMs - lastFireMs >= SHAKE_DEBOUNCE_MS)) {
            armed = false
            lastFireMs = nowMs
            stillness.onSample(nowMs, grav.lastShift, d)   // burst resets the window
            return true
        }

        val still = stillness.onSample(nowMs, grav.lastShift, d)
        if (still && (lastFireMs == Long.MIN_VALUE || nowMs - lastFireMs >= SHAKE_REFRACTORY_MS2)) {
            armed = true
        }
        return false
    }

    fun reset() {
        grav.reset(); stillness.reset(); pocket.reset(); deltaEma.reset()
        armed = false
        lastFireMs = Long.MIN_VALUE
    }
}
