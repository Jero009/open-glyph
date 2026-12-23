package com.jero009.openglyph.gestures

import kotlin.math.sqrt

/** WP-A1 (Museum 16.5): dt-based gravity estimate - a per-axis EMA with alpha = dt/(150+dt)
 *  (tau ~150 ms). Pure: plain JVM tests drive it with synthetic samples. Samples whose gap
 *  exceeds [MAX_SAMPLE_GAP_MS] are DROPPED (the tracker resyncs on the next sample) so a
 *  doze/suspend stall never smears a stale estimate across minutes. */
const val GRAVITY_TAU_MS = 150.0
const val MAX_SAMPLE_GAP_MS = 200.0

data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    fun norm(): Double = sqrt(x * x + y * y + z * z)
    fun magnitude(): Double = norm()
}

class GravityTracker {
    private var g = Vec3(0.0, 0.0, 0.0)
    private var lastMs = Long.MIN_VALUE

    /** Norm of the change the last accepted sample caused - the stillness movement signal. */
    var lastShift: Double = 0.0
        private set

    /** The gravity estimate, or null when the sample was dropped (first-ever sample seeds;
     *  a gap over [MAX_SAMPLE_GAP_MS] drops and resyncs). */
    fun onSample(x: Double, y: Double, z: Double, nowMs: Long): Vec3? {
        if (lastMs == Long.MIN_VALUE || nowMs <= lastMs) {
            // first sample (or a non-advancing clock): seed and resync
            g = Vec3(x, y, z)
            lastShift = 0.0
            lastMs = nowMs
            return g
        }
        val dt = (nowMs - lastMs).toDouble()
        if (dt > MAX_SAMPLE_GAP_MS) {
            lastMs = Long.MIN_VALUE   // drop: the next sample seeds fresh
            return null
        }
        val a = dt / (GRAVITY_TAU_MS + dt)
        val ng = Vec3(g.x + (x - g.x) * a, g.y + (y - g.y) * a, g.z + (z - g.z) * a)
        lastShift = (ng - g).norm()
        g = ng
        lastMs = nowMs
        return g
    }

    fun reset() {
        g = Vec3(0.0, 0.0, 0.0)
        lastMs = Long.MIN_VALUE
        lastShift = 0.0
    }
}
