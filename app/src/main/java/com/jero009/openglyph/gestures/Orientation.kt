package com.jero009.openglyph.gestures

import kotlin.math.acos

/** WP-B5 (Museum 16.5): orientation/tilt core, pure (JVM tests over synthetic gravity vectors
 *  from A1's [GravityTracker]). Orientation is evaluated at most every [ORIENT_PERIOD_MS].
 *  Museum semantics: a face-up gravity reference; face-down = the angle to the INVERTED
 *  reference is below the sensitivity angle; turned over = angle from the reference > 60 deg;
 *  tilt fires after a 150 ms persist; pick-up = tilted and not back within 2500 ms. */
const val ORIENT_PERIOD_MS = 250L
const val TILT_PERSIST_MS = 150L
const val PICKUP_WINDOW_MS = 2500L
const val TURNED_OVER_DEG = 60.0

/** The 5x5-face-up capture gate: a reference is only taken from a clearly flat face-up pose. */
private const val REFERENCE_FLAT_SHARE = 0.85

/** Face-down angle tolerance per sensitivity (angle to the inverted reference, degrees):
 *  a face-down phone is ~180 deg from the reference; the tolerance is how flat-on-its-back
 *  (screen to the table) counts. Firm is strictest. */
val Sensitivity.faceDownDeg: Double
    get() = when (this) {
        Sensitivity.FIRM -> 15.0
        Sensitivity.MEDIUM -> 25.0
        Sensitivity.GENTLE -> 35.0
    }

/** Angle between two vectors in degrees (0..180); zero-length inputs yield 0. */
fun angleBetweenDeg(a: Vec3, b: Vec3): Double {
    val na = a.norm(); val nb = b.norm()
    if (na <= 1e-9 || nb <= 1e-9) return 0.0
    val c = (a.x * b.x + a.y * b.y + a.z * b.z) / (na * nb)
    return Math.toDegrees(acos(c.coerceIn(-1.0, 1.0)))
}

/** The orientation gesture events. */
enum class OrientationEvent { FACE_DOWN, TILT, PICKUP }

class Orientation(private val sensitivity: Sensitivity) {

    /** The face-up reference gravity; captured automatically the first time the device is
     *  clearly flat face-up, or set explicitly (the screen can calibrate). */
    var reference: Vec3? = null
        private set

    private var lastCheckMs = Long.MIN_VALUE
    private var tilted = false
    private var tiltStartMs = Long.MIN_VALUE
    private var tiltFired = false
    private var pickUpFired = false
    private var faceDown = false
    private var faceDownFired = false

    /** Whether the device currently looks face down (screen to the table). */
    fun isFaceDown(): Boolean = faceDown

    /** Whether the device is currently turned over past [TURNED_OVER_DEG]. */
    fun isTilted(): Boolean = tilted

    /** Feed one gravity-estimate sample; an [OrientationEvent] at most every [ORIENT_PERIOD_MS],
     *  null otherwise. */
    fun onSample(g: Vec3, nowMs: Long): OrientationEvent? {
        if (reference == null) {
            val n = g.norm()
            if (n > 1e-9 && g.z / n > REFERENCE_FLAT_SHARE) {
                captureReference(g)
                lastCheckMs = nowMs
            }
            return null
        }
        if (lastCheckMs != Long.MIN_VALUE && nowMs - lastCheckMs < ORIENT_PERIOD_MS) return null
        lastCheckMs = nowMs
        val ref = reference!!

        val angle = angleBetweenDeg(g, ref)
        val inverted = Vec3(-ref.x, -ref.y, -ref.z)
        val nowFaceDown = angleBetweenDeg(g, inverted) < sensitivity.faceDownDeg
        val wasFaceDown = faceDown
        faceDown = nowFaceDown
        if (!nowFaceDown) faceDownFired = false

        // face-down is its own pose: never also "tilted" (a face-down phone is 180 deg over)
        val nowTilted = angle > TURNED_OVER_DEG && !nowFaceDown
        if (nowTilted && !tilted) {
            tilted = true
            tiltStartMs = nowMs
            tiltFired = false
            pickUpFired = false
        } else if (!nowTilted) {
            tilted = false
        }

        var ev: OrientationEvent? = null
        if (nowFaceDown && !wasFaceDown && !faceDownFired) {
            faceDownFired = true
            ev = OrientationEvent.FACE_DOWN
        }
        if (tilted && !tiltFired && nowMs - tiltStartMs >= TILT_PERSIST_MS) {
            tiltFired = true
            if (ev == null) ev = OrientationEvent.TILT
        }
        if (tilted && !pickUpFired && nowMs - tiltStartMs >= PICKUP_WINDOW_MS) {
            pickUpFired = true
            if (ev == null) ev = OrientationEvent.PICKUP
        }
        return ev
    }

    /** Explicit calibration of the face-up reference (resets the tilt/pick-up episode). */
    fun captureReference(g: Vec3) {
        reference = g
        tilted = false
        tiltStartMs = Long.MIN_VALUE
        tiltFired = false
        pickUpFired = false
        faceDown = false
        faceDownFired = false
    }

    fun reset() {
        reference = null
        lastCheckMs = Long.MIN_VALUE
        tilted = false
        tiltStartMs = Long.MIN_VALUE
        tiltFired = false
        pickUpFired = false
        faceDown = false
        faceDownFired = false
    }
}

