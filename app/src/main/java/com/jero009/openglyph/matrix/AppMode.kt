package com.jero009.openglyph.matrix

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateOf

/**
 * Arbitrates what app mode shows on the matrix. The background service loop calls [render] about 4x per second.
 * Priority: an in-app toy that owns the matrix (games draw themselves) > a flash (short transient frame)
 * > holds (persistent frame providers; the last registered non-null provider wins).
 */
object AppMode {
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    var flash = mutableStateOf<Frame?>(null)
        private set
    private val lock = Any()
    private val holds = LinkedHashMap<String, () -> Frame?>()
    private var owner: String? = null
    private var showing: Frame? = null
    private val endFlash = Runnable { flash.value = null }

    /**
     * Wake hook for the service's adaptive render loop: at the 1000 ms idle cadence a hold
     * appearing/disappearing, a flash starting or a toy taking the matrix must not wait for the
     * next slow tick. Set by TriggerService; other components (games, tools) fire it for free.
     */
    var onFrameNudge: (() -> Unit)? = null
    private fun nudge() { onFrameNudge?.invoke() }

    /** Shows a frame for [ms], then falls back to the current hold (or clears). */
    fun flash(frame: Frame, ms: Long = 1500) {
        flash.value = frame
        handler.removeCallbacks(endFlash)
        handler.postDelayed(endFlash, ms)
        nudge()
    }

    /** Registers a persistent frame provider under [id]; pass null to remove it. Re-registering replaces the provider and moves it last. */
    fun hold(id: String, provider: (() -> Frame?)?) {
        synchronized(lock) {
            val had = holds.containsKey(id)
            if (provider == null) holds.remove(id)
            else { holds.remove(id); holds[id] = provider }
            // only real appear/disappear transitions wake the loop - frequent re-registrations
            // (visualizer, triggers tick) must not add churn
            if (had != (provider != null)) nudge()
        }
    }

    fun holdsActive(): Boolean = synchronized(lock) { holds.isNotEmpty() }

    /** How many holds are registered right now (diagnostics line). */
    fun holdsCount(): Int = synchronized(lock) { holds.size }

    /** True while a flash is on the matrix (or briefly after, so the toy does not fight it). */
    fun flashBusy(): Boolean = synchronized(lock) { flash.value != null }

    fun hasHold(id: String): Boolean = synchronized(lock) { holds.containsKey(id) }

    /** An in-app toy takes the matrix (games, coin); the service loop stops drawing until release. */
    fun own(id: String?) {
        val changed: Boolean = synchronized(lock) { val prev = owner; owner = id; prev != id }
        if (changed) nudge()
    }

    /** True while a game or other in-app screen owns the matrix. */
    fun owned(): Boolean = synchronized(lock) { owner != null }

    /** Called by the service loop. Returns true while something is on the matrix. */
    fun render(): Boolean {
        var f: Frame? = null
        var changed = false
        synchronized(lock) {
            if (owner != null) return false
            var held: Frame? = null
            // Tiered render pass (C2-2): essential alerts (alert:e:) > normal alerts (alert:) >
            // the rest. Within pass 0 the old trigger:/flash: event priority stands - the
            // visualizer re-registers itself last every loop, which used to override an event
            // icon mid-flash (Jernej).
            val hs = holds.entries.toList().asReversed()
            fun tierOf(k: String) = when {
                k.startsWith("alert:e:") -> 2
                k.startsWith("alert:") -> 1
                else -> 0
            }
            for (pass in 2 downTo 0) {
                if (pass == 0) for (event in booleanArrayOf(true, false)) {
                    for ((k, p) in hs) {
                        if (tierOf(k) != 0) continue
                        if ((k.startsWith("trigger:") || k.startsWith("flash:")) != event) continue
                        held = p(); if (held != null) break
                    }
                    if (held != null) break
                } else {
                    for ((k, p) in hs) {
                        if (tierOf(k) != pass) continue
                        held = p(); if (held != null) break
                    }
                    if (held != null) break
                }
            }
            f = flash.value ?: held
            changed = f != showing
            if (changed) showing = f
        }
        if (changed) {
            if (f != null) MatrixController.showApp(f!!) else MatrixController.closeApp()
        }
        return f != null
    }

    fun clear() {
        synchronized(lock) {
            holds.clear()
            flash.value = null
            owner = null
            showing = null
        }
        MatrixController.closeApp()
    }
}
