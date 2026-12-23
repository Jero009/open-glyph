package com.jero009.openglyph.gestures

/** WP-A1 (Museum 16.5): stillness gate - the shake detector only arms after 500 ms without
 *  movement. Movement = the gravity estimate shifted more than [MOVEMENT_SHIFT_MS2] on the
 *  last sample, or the magnitude delta-EMA rose above [MOVEMENT_DELTA]. Pure. */
const val STILLNESS_MS = 500L
const val MOVEMENT_SHIFT_MS2 = 1.2
const val MOVEMENT_DELTA = 0.35

class Stillness {
    private var lastMoveMs = 0L
    private var seeded = false

    /** Feed one sample (already gap-checked upstream); true while the device has been still
     *  for at least [STILLNESS_MS]. A movement resets the window to this sample. */
    fun onSample(nowMs: Long, gravShift: Double, deltaEma: Double): Boolean {
        val moved = gravShift > MOVEMENT_SHIFT_MS2 || deltaEma > MOVEMENT_DELTA
        if (!seeded || moved) {
            lastMoveMs = nowMs
            seeded = true
        }
        return nowMs - lastMoveMs >= STILLNESS_MS
    }

    fun reset() {
        seeded = false
        lastMoveMs = 0L
    }
}
