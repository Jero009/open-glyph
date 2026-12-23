package com.jero009.openglyph.effects

import android.os.Handler
import android.os.Looper
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.Frame

/**
 * Styled hold state machine: an ordered [EffectStep] stack over a base frame, with a dark-to-
 * frame transition on start and a frame-to-dark transition on stop. Pure and JVM-testable: the
 * clock is injected via [now] and the scheduler is passed to [start]/[stop]. The AppMode and
 * Handler glue lives in [StyledHolds].
 *
 * The slot is never held with a dark frame: dark endpoints exist only inside the spec'd in/out
 * transitions, a null base releases the slot, and a finished or aborted hold unregisters
 * (AppMode.hold(id, null)) on the provider's next pull.
 */
class StyledHold(
    val id: String,
    private val n: Int,
    private val base: () -> Frame?,
    private val steps: List<EffectStep> = emptyList(),
    private val inMs: Long = 0,
    private val outMs: Long = 0,
    private val kind: TransitionKind = TransitionKind.Fade,
    private val now: () -> Long = System::currentTimeMillis,
) {
    // attach()/detach() may be called from any thread; frame() is pulled on the service render loop.
    @Volatile private var startAt = 0L
    @Volatile private var stopAt = Long.MAX_VALUE

    /** True once finished: stopped and fully faded out, or aborted. */
    fun done(): Boolean = stopAt != Long.MAX_VALUE && now() >= stopAt + outMs

    /** Abort immediately (effect threw): the provider unregisters on its next pull. */
    fun abort() {
        stopAt = Long.MIN_VALUE
    }

    /** Begin: stamp the clock and ask for wake-ups at the next visual boundaries. */
    fun start(schedule: (Long) -> Unit) {
        startAt = now()
        stopAt = Long.MAX_VALUE
        val t = now()
        if (t < startAt + inMs) schedule(startAt + inMs - t)
        val period = steps.map { it.periodMs }.filter { it > 0 }.minOrNull()
        if (period != null) schedule(period - (t - startAt) % period)
    }

    /** Begin the out transition; the provider unregisters once [frame] turns null. Idempotent. */
    fun stop(schedule: (Long) -> Unit) {
        if (stopAt != Long.MAX_VALUE) return
        stopAt = now()
        if (outMs > 0) schedule(outMs)
    }

    /** Current frame, or null when nothing should be on the slot. */
    fun frame(): Frame? {
        val t = now()
        if (stopAt != Long.MAX_VALUE && t >= stopAt + outMs) return null
        val elapsed = t - startAt
        val styled = styledFrame(elapsed) ?: return null
        val dark = Frame(n * n)
        return when {
            t >= stopAt -> transition(styled, dark, n, (t - stopAt).toFloat() / outMs, kind)
            elapsed < inMs -> transition(dark, styled, n, elapsed.toFloat() / inMs, kind)
            else -> styled
        }
    }

    private fun styledFrame(elapsed: Long): Frame? {
        val f = base() ?: return null
        return steps.fold(f) { cur, step -> step.apply(cur, elapsed) }
    }
}

/** Thin AppMode/Handler glue for [StyledHold]. JVM tests pass their own [schedule]. */
object StyledHolds {
    private val handler by lazy { Handler(Looper.getMainLooper()) }

    /** Wake the service render loop on the main handler (never invoked on the JVM). */
    private val wakeLoop: (Long) -> Unit = { d ->
        handler.postDelayed({ AppMode.onFrameNudge?.invoke() }, d.coerceAtLeast(1))
    }

    /** Register the styled hold; a throwing effect aborts it and unregisters the slot. */
    fun attach(hold: StyledHold, schedule: (Long) -> Unit = wakeLoop) {
        AppMode.hold(hold.id) {
            val f = try {
                hold.frame()
            } catch (_: Throwable) {
                hold.abort()
                null
            }
            if (f == null && hold.done()) AppMode.hold(hold.id, null)   // finished or blown up: clean unregister
            f
        }
        hold.start(schedule)
    }

    /** Play the out transition, then unregister on the first pull after it ends. */
    fun detach(hold: StyledHold, schedule: (Long) -> Unit = wakeLoop) {
        hold.stop(schedule)
    }
}
