package com.jero009.openglyph.gestures

import kotlin.math.abs

/** WP-B5 (Museum 16.5): the knock FSM, pure over recorded sample arrays. Three EMAs of
 *  |delta a| (tau [KNOCK_TAU20_MS]/[KNOCK_TAU150_MS]/[KNOCK_TAU1000_MS] ms); a hit is a
 *  per-sample delta above the sensitivity threshold; the "too soft" band 0.4x..1x threshold
 *  is ignored - except ONE faint knock while a timer is ringing. Rejects: sustained movement
 *  (tau20 EMA > [KNOCK_MOVE_TAU20] or tau1000 > [KNOCK_MOVE_TAU1000], evaluated on the EMA
 *  state BEFORE the hit sample so a knock never rejects itself), hits off the phone's normal
 *  axis (z-share check), pattern magnitude ratio > [KNOCK_MAX_RATIO] ("too unlike"), the phone
 *  turning more than [KNOCK_TURN_DEG] degrees between knocks, and anything within
 *  [VOLUME_REJECT_MS] of a volume-key press (caller passes VolumeIndicator.lastVolumeEventMs).
 *  Window: min gap = clamp(0.45*period+39, 70, 120) ms (period = the sensor period); max gap
 *  tracks the measured knock tempo (default [KNOCK_DEFAULT_PERIOD_MS]) as 1.7 * tempo.
 *  Second hit within <= [KNOCK_BOUNCE_MS] is a bounce (absorbed, not counted); a third hit =
 *  TRIPLE immediately; a fourth is discarded; settle = window + [KNOCK_SETTLE_EXTRA_MS].
 *
 *  The 7 states are idle, k1, k2, k3, bounce, settle and faint (the ringing-knock latch);
 *  they live in the pattern counters + flags below. */
const val KNOCK_TAU20_MS = 20.0
const val KNOCK_TAU150_MS = 150.0
const val KNOCK_TAU1000_MS = 1000.0
const val KNOCK_MOVE_TAU20 = 0.25
const val KNOCK_MOVE_TAU1000 = 0.6
const val KNOCK_BOUNCE_MS = 30L
const val KNOCK_SETTLE_EXTRA_MS = 180L
const val KNOCK_MAX_RATIO = 5.0
const val KNOCK_Z_SHARE = 0.5
const val KNOCK_TURN_DEG = 15.0
const val KNOCK_DEFAULT_PERIOD_MS = 250.0
const val KNOCK_SOFT_SHARE = 0.4

/** The knock FSM's own dt-based EMA of |delta a| (same gap-drop rule as A1's trackers). */
internal class KnockEma(private val tauMs: Double) {
    var value = 0.0
        private set
    private var lastMs = Long.MIN_VALUE

    /** Returns the value BEFORE this sample's update (movement is judged on that state). */
    fun onSample(delta: Double, nowMs: Long): Double {
        if (lastMs == Long.MIN_VALUE || nowMs <= lastMs) { value = delta; lastMs = nowMs; return 0.0 }
        val dt = (nowMs - lastMs).toDouble()
        if (dt > MAX_SAMPLE_GAP_MS) { value = delta; lastMs = nowMs; return 0.0 }
        val before = value
        value += (delta - value) * (dt / (tauMs + dt))
        lastMs = nowMs
        return before
    }

    fun reset() { value = 0.0; lastMs = Long.MIN_VALUE }
}

/** Knock gesture events. FAINT = the one soft knock accepted while a timer is ringing. */
enum class KnockEvent { DOUBLE, TRIPLE, FAINT }

class KnockFsm(private val sensitivity: Sensitivity, private val periodMs: Double = 10.0) {

    /** Set by the runtime while a timer hold is on the matrix: one soft knock then counts. */
    var timerRinging = false

    /** Why the last candidate hit was rejected (diagnostics/A10); sticky until the next one. */
    var lastRejectReason: String? = null
        private set

    private val ema20 = KnockEma(KNOCK_TAU20_MS)
    private val ema150 = KnockEma(KNOCK_TAU150_MS)
    private val ema1000 = KnockEma(KNOCK_TAU1000_MS)
    private val pocket = Pocket()
    private var prevVec: Vec3? = null            // previous raw sample (delta vector, z-share)
    private var prevMs = Long.MIN_VALUE
    private var gravEma = Vec3(0.0, 0.0, 0.0)    // tau-150 vector EMA (turn-between-knocks)

    // pattern state (the 7-state FSM: idle = hits==0 && !settled; k1/k2/k3 = hits; bounce =
    // absorbed within KNOCK_BOUNCE_MS; settle = the window-expiry resolution; faint = faintUsed)
    private var hits = 0
    private var minPeak = Double.MAX_VALUE
    private var maxPeak = 0.0
    private var lastHitMs = Long.MIN_VALUE
    private var lastHitGrav: Vec3? = null
    private var settled = false                  // TRIPLE fired; discarding until the window ends
    private var tempoMs = KNOCK_DEFAULT_PERIOD_MS
    private var faintUsed = false

    private val minGapMs: Long
        get() = (0.45 * periodMs + 39.0).coerceIn(70.0, 120.0).toLong()
    private val maxGapMs: Long
        get() = (1.7 * tempoMs).toLong().coerceAtLeast(minGapMs + 30)

    /** Feed one raw accelerometer sample; a [KnockEvent] when a pattern resolves/fires. */
    fun onSample(x: Double, y: Double, z: Double, nowMs: Long, lastVolumeEventMs: Long): KnockEvent? {
        if (!timerRinging) faintUsed = false

        val vec = Vec3(x, y, z)
        val prev = prevVec
        val dt = if (prev == null) 0L else nowMs - prevMs
        prevVec = vec
        prevMs = nowMs
        if (prev == null || dt <= 0 || dt > MAX_SAMPLE_GAP_MS) { seed(vec, nowMs); return null }

        val deltaVec = vec - prev
        val delta = deltaVec.magnitude()
        val movingBefore20 = ema20.onSample(delta, nowMs)
        val movingBefore1000 = ema1000.onSample(delta, nowMs)
        ema150.onSample(delta, nowMs)
        val a = dt / (KNOCK_TAU150_MS + dt)
        gravEma = Vec3(gravEma.x + (x - gravEma.x) * a, gravEma.y + (y - gravEma.y) * a,
            gravEma.z + (z - gravEma.z) * a)

        if (pocket.onSample(nowMs, ema150.value)) { reject("pocket"); patternReset(); return null }
        if (lastVolumeEventMs > 0 && nowMs - lastVolumeEventMs <= VOLUME_REJECT_MS) {
            reject("volume"); patternReset(); return null
        }
        // settle: a double/triple resolves here (window + settle extra since the last hit)
        if (hits >= 1 && nowMs - lastHitMs > maxGapMs + KNOCK_SETTLE_EXTRA_MS) {
            val ev = if (!settled && hits >= 2) (if (hits >= 3) KnockEvent.TRIPLE else KnockEvent.DOUBLE) else null
            patternReset()
            return ev
        }
        if (delta < sensitivity.thresholdMs2 * KNOCK_SOFT_SHARE) return null   // background
        // a hit candidate: the bounce window first (a knock's own ring-down lands here)
        if (hits in 1..2 && !settled && lastHitMs != Long.MIN_VALUE &&
            nowMs - lastHitMs <= KNOCK_BOUNCE_MS) return null                  // bounce
        if (settled) { reject("discarded (settled)"); return null }            // fourth hit
        if (delta < sensitivity.thresholdMs2) {                                // too-soft band
            if (timerRinging && !faintUsed) {
                faintUsed = true
                patternReset()
                return KnockEvent.FAINT
            }
            reject("too soft"); return null
        }
        // sustained movement gates the FIRST hit of a pattern; in-pattern hits are judged by
        // the bounce/turn/ratio checks (a strong first knock legitimately elevates the slow EMAs)
        if (hits == 0 && (movingBefore20 > KNOCK_MOVE_TAU20 || movingBefore1000 > KNOCK_MOVE_TAU1000)) {
            reject("moving"); patternReset(); return null
        }
        if (abs(deltaVec.z) / delta.coerceAtLeast(1e-9) < KNOCK_Z_SHARE) {
            reject("not on normal axis"); return null
        }
        if (hits > 0 && lastHitGrav != null &&
            angleBetweenDeg(gravEma, lastHitGrav!!) > KNOCK_TURN_DEG) {
            reject("turned between knocks"); patternReset(); return null
        }
        acceptHit(delta, nowMs)
        if (hits >= 3) {
            settled = true
            return KnockEvent.TRIPLE
        }
        return null
    }

    private fun seed(vec: Vec3, nowMs: Long) {
        ema20.reset(); ema150.reset(); ema1000.reset()
        gravEma = vec
        prevMs = nowMs
        prevVec = vec
    }

    private fun acceptHit(peak: Double, nowMs: Long) {
        if (hits == 0) {
            hits = 1
            minPeak = peak
            maxPeak = peak
            lastHitMs = nowMs
            lastHitGrav = Vec3(gravEma.x, gravEma.y, gravEma.z)
            tempoMs = KNOCK_DEFAULT_PERIOD_MS
            return
        }
        tempoMs = (nowMs - lastHitMs).toDouble().coerceAtLeast(minGapMs.toDouble())
        lastHitMs = nowMs
        lastHitGrav = Vec3(gravEma.x, gravEma.y, gravEma.z)
        minPeak = minOf(minPeak, peak)
        maxPeak = maxOf(maxPeak, peak)
        if (maxPeak / minPeak.coerceAtLeast(1e-9) > KNOCK_MAX_RATIO) {
            reject("too unlike"); patternReset(); return
        }
        hits++
    }

    private fun patternReset() {
        hits = 0
        minPeak = Double.MAX_VALUE
        maxPeak = 0.0
        lastHitMs = Long.MIN_VALUE
        lastHitGrav = null
        settled = false
        tempoMs = KNOCK_DEFAULT_PERIOD_MS
    }

    private fun reject(reason: String) { lastRejectReason = reason }

    fun reset() {
        ema20.reset(); ema150.reset(); ema1000.reset()
        pocket.reset()
        prevVec = null
        prevMs = Long.MIN_VALUE
        gravEma = Vec3(0.0, 0.0, 0.0)
        faintUsed = false
        patternReset()
    }
}
