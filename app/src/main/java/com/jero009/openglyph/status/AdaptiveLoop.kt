package com.jero009.openglyph.status

import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.designs.frameIndexAt
import com.jero009.openglyph.matrix.Frame
import java.time.LocalDateTime

/**
 * Adaptive render loop policy (pure, JVM tested): TriggerService used to render AND push the
 * matrix every 100 ms around the clock. The tick delay and the push decision live here so the
 * battery-relevant rules stay testable without an Android device.
 *
 * - 100 ms tick whenever tool frames (flash/holds) or an in-app toy could change the matrix, or
 *   the AOD design animates - flash-vs-hold priority and animation pacing depend on the rate.
 * - 100 ms tick while the volume tool is enabled: its STREAM_MUSIC poll rides the loop (the OS
 *   delivers VOLUME_CHANGED_ACTION to backgrounded apps ~500 ms late).
 * - 1000 ms tick when nothing but a static AOD design is up (same frame at t and t+1000).
 * - A content-equal frame is never re-pushed: the matrix keeps the last frame, so clock designs
 *   still update on the slow tick (new minute -> different frame -> push) while nothing changes
 *   for free.
 * - After an invalidation (holds appear/disappear, toy ownership, design change, session
 *   rebuild, closeApp) the fast tick is kept briefly so the changed frame is pushed on the very
 *   next tick - nothing stale can stick.
 */
internal object AdaptiveLoop {
    /** Tool/animated cadence (unchanged legacy rate). */
    const val FAST_MS = 100L

    /** Idle cadence for a static AOD design. */
    const val SLOW_MS = 1000L

    /**
     * Tick delay for the render loop: fast whenever tools are active, the volume poll rides the
     * loop, no design could be pushed, the design animates, or an invalidation happened less
     * than [SLOW_MS] ago (the next tick must push the changed frame immediately, not a full slow
     * period later).
     */
    fun tickDelayMs(toolsActive: Boolean, designUp: Boolean, designStatic: Boolean,
                    msSinceInvalidation: Long, volumeTool: Boolean = false): Long = when {
        toolsActive || volumeTool || !designUp || !designStatic -> FAST_MS
        msSinceInvalidation < SLOW_MS -> FAST_MS
        else -> SLOW_MS
    }

    /**
     * True when the design shows the same frame now and [SLOW_MS] later: its playback index does
     * not step within one slow period (single frame, or a frame longer than the remaining window)
     * and the rendered pixels match (tick-independent designs such as clocks count as static -
     * their once-a-minute change is caught by the push dedupe on the slow tick).
     */
    fun isStaticDesign(d: Design, n: Int, elapsedMs: Long, now: LocalDateTime): Boolean {
        val i1 = frameIndexAt(d, elapsedMs)
        val i2 = frameIndexAt(d, elapsedMs + SLOW_MS)
        if (i1 != i2) return false
        return d.render(n, i1, now).contentEquals(d.render(n, i2, now))
    }
}

/**
 * Content-equality dedupe for matrix pushes (pure, JVM tested): frames are fresh IntArrays on
 * every render, so equality is by content, not reference. [invalidate] must be called whenever
 * the display slot's real content can diverge from the last recorded frame (closeApp, session
 * rebuild, hold/toy transitions) - a skipped push on a stale cache would leave the slot wrong.
 */
internal class PushDedupe {
    private var last: Frame? = null

    /** True when [f] must be pushed to the SDK. */
    @Synchronized
    fun shouldPush(f: Frame): Boolean = last?.let { !it.contentEquals(f) } ?: true

    /** Records [f] as the frame now on the matrix (content snapshot). */
    @Synchronized
    fun record(f: Frame) { last = f.copyOf() }

    /** Drops the cache: the next frame pushes even if content-equal to the last one. */
    @Synchronized
    fun invalidate() { last = null }
}
