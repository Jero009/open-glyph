package com.jero009.openglyph.tools.visualizer

/** One evaluation of the lazy-capture state machine: open the recorder, release it, or wait. */
enum class MicAction { START_CAPTURE, STOP_CAPTURE, KEEP }

/** How long a desired capture state must hold before the recorder opens/closes (~track-skip guard). */
const val MIC_DEBOUNCE_MS = 500L

/**
 * Lazy mic capture (v2.3.1): the recorder is open only while music is actually audible, so the
 * Android 12+ mic indicator disappears during silence. Pure + JVM tested.
 *
 * Desired state = [evaluate]'s `toolEnabled && musicPlaying && appIncluded`. A change of the
 * desired state must persist for [debounceMs] before the recorder opens or closes, so track
 * skips and short gaps never flap the capture. The policy keeps the current [capturing] state
 * and the timestamp of the pending transition ([lastTransitionMs]); time is injected ([nowMs]).
 */
class MicPolicy(private val debounceMs: Long = MIC_DEBOUNCE_MS) {

    /** Whether the recorder is currently open. */
    var capturing: Boolean = false
        private set

    /** When the pending (not yet applied) desired state was first observed; 0 while idle. */
    var lastTransitionMs: Long = 0
        private set

    private var pending: Boolean? = null

    /** True after a failed/lost recorder open until a clean STOP or a successful (re)start. */
    private var stopped = false

    /** The last [evaluate] timestamp; [forceStopped] anchors its retry debounce on it. */
    private var lastNowMs: Long = 0

    /**
     * Feed the current inputs at [nowMs]; returns what to do with the recorder this instant.
     * Deterministic: the same sequence of inputs yields the same actions.
     */
    fun evaluate(toolEnabled: Boolean, musicPlaying: Boolean, appIncluded: Boolean, nowMs: Long): MicAction {
        lastNowMs = nowMs
        val desired = toolEnabled && musicPlaying && appIncluded
        if (stopped && !desired) {
            // the recorder died and the music stopped anyway: emit one clean stop, go idle
            stopped = false; capturing = false; pending = null; lastTransitionMs = 0
            return MicAction.STOP_CAPTURE
        }
        if (desired == capturing && !stopped) {
            pending = null
            lastTransitionMs = 0
            return MicAction.KEEP
        }
        if (pending != desired) {
            pending = desired
            lastTransitionMs = nowMs
        }
        if (nowMs - lastTransitionMs < debounceMs) return MicAction.KEEP
        capturing = desired
        pending = null
        lastTransitionMs = 0
        stopped = false
        return if (desired) MicAction.START_CAPTURE else MicAction.STOP_CAPTURE
    }

    /** The recorder failed to open (mic busy, consent gone, permission revoked): the policy must
     *  not claim an open capture. Anchors the retry debounce at the last evaluated instant. */
    fun forceStopped() {
        if (!capturing) return
        capturing = false
        stopped = true
        pending = true
        lastTransitionMs = lastNowMs
    }
}

/** Which renderer draws a tick. */
enum class FrameSource { CAPTURED, SYNTHETIC_PLAYING, SYNTHETIC_PAUSED, DARK }

/**
 * Mode arbitration (pure): the include gate darkens both modes; no-mic mode never captures and
 * renders synthetically while the session plays; a paused session shows the paused static in
 * both modes (the recorder is released either way); mic mode captures while music plays.
 */
fun frameSource(noMic: Boolean, musicPlaying: Boolean, appIncluded: Boolean): FrameSource = when {
    !appIncluded -> FrameSource.DARK
    musicPlaying && !noMic -> FrameSource.CAPTURED
    musicPlaying -> FrameSource.SYNTHETIC_PLAYING
    else -> FrameSource.SYNTHETIC_PAUSED
}
