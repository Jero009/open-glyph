package com.jero009.openglyph.gestures

/** WP-A1 (Museum 16.5): pocket rejection - a SUSTAINED irregular force profile (the phone
 *  being carried, or resting on a trembling cable) drops shake events while it lasts.
 *  "Sustained" = the magnitude delta-EMA has stayed above [POCKET_DELTA] continuously for
 *  [POCKET_SUSTAIN_MS]: a deliberate shake burst is over well before that, pocket chaos
 *  never is. The profile clears after [POCKET_SETTLE_MS] below the threshold. Pure. */
const val POCKET_DELTA = 0.35
const val POCKET_SUSTAIN_MS = 1500L
const val POCKET_SETTLE_MS = 500L

class Pocket {
    private var elevatedSince = Long.MIN_VALUE
    private var lastElevatedMs = Long.MIN_VALUE

    /** Feed one sample (delta-EMA of the raw magnitude); true while the profile looks
     *  pocket-like and shake events must drop. */
    fun onSample(nowMs: Long, deltaEma: Double): Boolean {
        if (deltaEma > POCKET_DELTA) {
            if (elevatedSince == Long.MIN_VALUE) elevatedSince = nowMs
            lastElevatedMs = nowMs
        } else if (elevatedSince != Long.MIN_VALUE && nowMs - lastElevatedMs > POCKET_SETTLE_MS) {
            elevatedSince = Long.MIN_VALUE
        }
        return elevatedSince != Long.MIN_VALUE && nowMs - elevatedSince >= POCKET_SUSTAIN_MS
    }

    fun reset() {
        elevatedSince = Long.MIN_VALUE
        lastElevatedMs = Long.MIN_VALUE
    }
}
