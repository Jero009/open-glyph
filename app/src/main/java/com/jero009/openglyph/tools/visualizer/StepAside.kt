package com.jero009.openglyph.tools.visualizer

/**
 * WP-A5 visualizer step-aside: pure (JVM tested), no Android types. Decides whether the
 * visualizer hold may show, given the current call/alert state. A ringing/in-call state or
 * a playing alert (per [scope]) starts a suppression window of [stepAsideS] seconds; the
 * window expires after [stepAsideS] and the visualizer returns. A new event after expiry
 * re-arms the window; while the event stays active the window keeps extending, so the
 * visualizer stays aside for the whole call. Valid windows are {3,5,8,15} s (default 5);
 * the read-side clamp lives in Settings.visStepAsideS.
 */
class StepAside(private val stepAsideS: Long, private val scope: String) {

    /** ElapsedRealtime ms until which the visualizer stays aside (0 = no window armed). */
    private var until = 0L

    /** True when the visualizer may show at [nowMs]; arms/extends the window on an event. */
    fun mayShow(nowMs: Long, callActive: Boolean, alertActive: Boolean): Boolean {
        val relevant = if (scope == SCOPE_CALLS_ALERTS) callActive || alertActive else callActive
        if (relevant && nowMs >= until) until = nowMs + stepAsideS * 1000L
        // until == 0 means no window ever armed: the visualizer may show.
        return nowMs >= until
    }

    companion object {
        const val SCOPE_CALLS = "calls"
        const val SCOPE_CALLS_ALERTS = "calls+alerts"
        const val DEFAULT_STEP_ASIDE_S = 5
        const val DEFAULT_SCOPE = SCOPE_CALLS
        val VALID_STEP_ASIDE_S = listOf(3, 5, 8, 15)
    }
}

/** Read-side clamp (Settings backup hardening): a hostile store value falls back to 5. */
internal fun stepAsideSecondsClamped(raw: Int): Int =
    if (raw in StepAside.VALID_STEP_ASIDE_S) raw else StepAside.DEFAULT_STEP_ASIDE_S

/** Read-side clamp: anything but "calls+alerts" falls back to "calls". */
internal fun stepAsideScopeClamped(raw: String?): String =
    if (raw == StepAside.SCOPE_CALLS_ALERTS) raw else StepAside.DEFAULT_SCOPE
