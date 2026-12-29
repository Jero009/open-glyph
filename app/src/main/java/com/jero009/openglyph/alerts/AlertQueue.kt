package com.jero009.openglyph.alerts

import com.jero009.openglyph.matrix.Frame

/**
 * WP-B4a pure queue FSM, driven by [tick] with an injected clock (no Android types). The
 * essential tier is never covered by normal alerts and overrides their dismiss timers (a
 * covered normal alert comes back with a fresh window); normal alerts: newest wins; waiting
 * alerts rotate (essential first). Duration modes: seconds 1..60 / loops 1..30 / until-dismiss
 * (survives unlock) / until-unlock (5 s when the screen is already on). Clearing the
 * notification clears the alert in EVERY mode; a waiting alert self-expires after 2 h;
 * ~2 s post-arrival delay; stays-dark = (interactive AND unlocked) OR dnd (both default on);
 * battery saver rests on a user-picked frame after a few loops.
 */

sealed class AlertDuration {
    /** 1..60 seconds. */
    data class Seconds(val n: Int) : AlertDuration()

    /** 1..30 loops of the frame cycle. */
    data class Loops(val n: Int) : AlertDuration()

    /** Until the notification is cleared (survives unlock). */
    data object UntilDismiss : AlertDuration()

    /** Until the unlock is observed; 5 s when the screen is already on at display start. */
    data object UntilUnlock : AlertDuration()
}

/** One alert playback: already reduced to its frames by the caller. */
data class AlertJob(
    val id: String,
    val essential: Boolean,
    val frames: List<Frame>,
    val frameDurMs: Long,
    val duration: AlertDuration,
    val arrivedAtMs: Long,
)

/** Battery-saver option: rest on [restFrame] after [loops] full loops (null = off). */
data class AlertSaver(val loops: Int, val restFrame: Int)

/** One tick's verdict. [normalId]/[essentialId] stay set while a job is active even when
 *  stays-dark or quiet suppresses rendering (so nothing dark is ever pushed - the caller
 *  releases the hold instead). */
data class AlertTick(
    val normalFrame: Frame?,
    val essentialFrame: Frame?,
    val normalId: String?,
    val essentialId: String?,
) {
    fun frameFor(essential: Boolean): Frame? = if (essential) essentialFrame else normalFrame
}

class AlertQueue(
    /** Injected clock (pure, deterministic under test). */
    private val now: () -> Long = { 0L },
    /** ~2 s post-arrival delay so the system glyph finishes first. */
    private val arrivalDelayMs: Long = 2000,
    /** Waiting alerts self-expire after 2 h. */
    private val waitingTtlMs: Long = 2L * 60 * 60 * 1000,
    /** 5 s when the screen is already on at display start (until-unlock). */
    private val untilUnlockAlreadyOnMs: Long = 5000,
    /** Stays-dark while in use (interactive AND unlocked); default on. */
    val staysDarkInUse: Boolean = true,
    /** Stays-dark during DND; default on. */
    val staysDarkDnd: Boolean = true,
) {
    private class Slot(val job: AlertJob) {
        var started = false
        var showStartMs = 0L
        var endAtMs = Long.MAX_VALUE
        var sawLock = false
    }

    private var activeNormal: Slot? = null
    private var activeEssential: Slot? = null
    private val waiting = ArrayDeque<Slot>()

    // memo: both tiers' providers tick once per render pass; same-millisecond repeats reuse it
    private var lastTickMs = -1L
    private var lastTick: AlertTick? = null

    fun post(job: AlertJob) {
        synchronized(this) {
            lastTickMs = -1
            internalRemove(job.id)
            val slot = Slot(job)
            if (job.essential) {
                activeEssential?.let { waiting.addFirst(it) }
                activeEssential = slot
            } else {
                activeNormal?.let { waiting.addFirst(it) }
                activeNormal = slot
            }
        }
    }

    /** Clearing the notification clears the alert in every duration mode. */
    fun remove(id: String) {
        synchronized(this) {
            lastTickMs = -1
            internalRemove(id)
        }
    }

    fun clearAll() {
        synchronized(this) {
            lastTickMs = -1
            activeNormal = null
            activeEssential = null
            waiting.clear()
        }
    }

    /** Active + waiting job count (diagnostics/tests). */
    fun queued(): Int = synchronized(this) {
        (if (activeNormal != null) 1 else 0) + (if (activeEssential != null) 1 else 0) + waiting.size
    }

    fun normalActive(): Boolean = synchronized(this) { activeNormal != null }

    fun essentialActive(): Boolean = synchronized(this) { activeEssential != null }

    fun anyQueued(): Boolean = synchronized(this) {
        activeNormal != null || activeEssential != null || waiting.isNotEmpty()
    }

    /**
     * The seam tick: recomputes the whole FSM from the injected clock + the environment flags
     * and returns what each tier should render (null = release the hold, never a dark frame).
     */
    fun tick(
        isInteractive: Boolean,
        isKeyguardLocked: Boolean,
        dndOn: Boolean,
        quiet: Boolean = false,
        saver: AlertSaver? = null,
    ): AlertTick = synchronized(this) {
        val nowMs = now()
        if (nowMs == lastTickMs) return lastTick ?: tick0(nowMs, isInteractive, isKeyguardLocked, dndOn, quiet, saver)
        return tick0(nowMs, isInteractive, isKeyguardLocked, dndOn, quiet, saver)
    }

    private fun tick0(
        nowMs: Long,
        isInteractive: Boolean,
        isKeyguardLocked: Boolean,
        dndOn: Boolean,
        quiet: Boolean,
        saver: AlertSaver?,
    ): AlertTick {
        lastTickMs = nowMs
        // 1. waiting alerts self-expire after 2 h
        waiting.removeAll { nowMs - it.job.arrivedAtMs > waitingTtlMs }
        if (isKeyguardLocked) {
            activeNormal?.sawLock = true
            activeEssential?.sawLock = true
            for (s in waiting) s.sawLock = true
        }
        // 2. display starts after the post-arrival delay; an alert that arrives while the
        //    screen is in use or DND is on WAITS (stays-dark) and starts fresh when it clears,
        //    so an until-unlock alert never burns its 5 s window invisibly (audit 4)
        val dark = staysDark(isInteractive, isKeyguardLocked, dndOn)
        for (s in listOfNotNull(activeEssential, activeNormal)) startIfDue(s, nowMs, isInteractive, isKeyguardLocked, dark)
        // 3. essential tier never silenced by keep-alerts-quiet; covers normal alerts
        var essRendering = rendering(activeEssential, nowMs, isInteractive, isKeyguardLocked, dndOn, quiet = false, saver)
        if (essRendering) activeNormal?.let { it.started = false } // overrides its dismiss timer; comes back fresh
        // 4. end checks (normal only counts while not covered)
        if (ended(activeEssential, nowMs, isKeyguardLocked)) activeEssential = null
        if (!essRendering && ended(activeNormal, nowMs, isKeyguardLocked)) activeNormal = null
        // 5. rotation: waiting alerts rotate, essential first
        if (activeEssential == null) promote(essential = true)
        if (activeNormal == null) promote(essential = false)
        for (s in listOfNotNull(activeEssential, activeNormal)) startIfDue(s, nowMs, isInteractive, isKeyguardLocked, dark)
        essRendering = rendering(activeEssential, nowMs, isInteractive, isKeyguardLocked, dndOn, quiet = false, saver)
        // both tiers render only through rendering(): started (past the arrival delay), not
        // stays-dark, not silenced, frame non-null - never before the 2 s delay (gate fix)
        val normRendering = !essRendering && rendering(activeNormal, nowMs, isInteractive, isKeyguardLocked, dndOn, quiet, saver)
        val tick = AlertTick(
            normalFrame = if (normRendering) frame(activeNormal!!, nowMs, saver) else null,
            essentialFrame = if (essRendering) frame(activeEssential!!, nowMs, saver) else null,
            normalId = activeNormal?.job?.id,
            essentialId = activeEssential?.job?.id,
        )
        lastTick = tick
        return tick
    }

    private fun internalRemove(id: String) {
        if (activeEssential?.job?.id == id) activeEssential = null
        if (activeNormal?.job?.id == id) activeNormal = null
        waiting.removeAll { it.job.id == id }
    }

    /** Waiting alerts rotate (essential first); the promoted alert starts a fresh window. */
    private fun promote(essential: Boolean) {
        val next = waiting.firstOrNull { it.job.essential == essential } ?: return
        waiting.remove(next)
        if (essential) activeEssential = next else activeNormal = next
    }

    private fun startIfDue(s: Slot, nowMs: Long, isInteractive: Boolean, isKeyguardLocked: Boolean, dark: Boolean) {
        if (s.started || dark || nowMs < s.job.arrivedAtMs + arrivalDelayMs) return
        s.started = true
        s.showStartMs = nowMs
        s.endAtMs = when (val d = s.job.duration) {
            is AlertDuration.Seconds -> nowMs + d.n.coerceIn(1, 60) * 1000
            is AlertDuration.Loops -> nowMs + d.n.coerceIn(1, 30) * cycle(s)
            is AlertDuration.UntilDismiss -> Long.MAX_VALUE
            is AlertDuration.UntilUnlock ->
                if (isInteractive && !isKeyguardLocked) nowMs + untilUnlockAlreadyOnMs else Long.MAX_VALUE
        }
    }

    private fun ended(s: Slot?, nowMs: Long, isKeyguardLocked: Boolean): Boolean {
        if (s == null || !s.started) return false
        if (nowMs >= s.endAtMs) return true
        return s.job.duration is AlertDuration.UntilUnlock && s.sawLock && !isKeyguardLocked
    }

    /** Rendering decision for a tier: false while stayed-dark (or silenced for normal). */
    private fun rendering(
        s: Slot?,
        nowMs: Long,
        isInteractive: Boolean,
        isKeyguardLocked: Boolean,
        dndOn: Boolean,
        quiet: Boolean,
        saver: AlertSaver?,
    ): Boolean {
        if (s == null || !s.started || quiet) return false
        if (staysDark(isInteractive, isKeyguardLocked, dndOn)) return false
        return frame(s, nowMs, saver) != null
    }

    private fun staysDark(isInteractive: Boolean, isKeyguardLocked: Boolean, dndOn: Boolean): Boolean =
        (staysDarkInUse && isInteractive && !isKeyguardLocked) || (staysDarkDnd && dndOn)

    /** Current frame of an active, started slot; battery saver rests on the picked frame. */
    private fun frame(s: Slot, nowMs: Long, saver: AlertSaver?): Frame? {
        if (s.job.frames.isEmpty()) return null
        val elapsed = nowMs - s.showStartMs
        if (elapsed < 0) return null
        val frames = s.job.frames
        val cyc = cycle(s)
        val idx = if (saver != null && elapsed >= saver.loops.coerceAtLeast(1) * cyc) {
            saver.restFrame.coerceIn(0, frames.size - 1)
        } else {
            ((elapsed / s.job.frameDurMs.coerceAtLeast(1)).toInt()) % frames.size
        }
        return frames[idx]
    }

    private fun cycle(s: Slot): Long = (s.job.frames.size * s.job.frameDurMs.coerceAtLeast(1)).coerceAtLeast(1)
}
