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

    /** Shows a frame for [ms], then falls back to the current hold (or clears). */
    fun flash(frame: Frame, ms: Long = 1500) {
        flash.value = frame
        handler.removeCallbacks(endFlash)
        handler.postDelayed(endFlash, ms)
    }

    /** Registers a persistent frame provider under [id]; pass null to remove it. Re-registering replaces the provider and moves it last. */
    fun hold(id: String, provider: (() -> Frame?)?) {
        synchronized(lock) {
            if (provider == null) holds.remove(id)
            else { holds.remove(id); holds[id] = provider }
        }
    }

    fun holdsActive(): Boolean = synchronized(lock) { holds.isNotEmpty() }

    /** How many holds are registered right now (diagnostics line). */
    fun holdsCount(): Int = synchronized(lock) { holds.size }

    /** True while a flash is on the matrix (or briefly after, so the toy does not fight it). */
    fun flashBusy(): Boolean = synchronized(lock) { flash.value != null }

    fun hasHold(id: String): Boolean = synchronized(lock) { holds.containsKey(id) }

    /** An in-app toy takes the matrix (games, coin); the service loop stops drawing until release. */
    fun own(id: String?) { synchronized(lock) { owner = id } }

    /** True while a game or other in-app screen owns the matrix. */
    fun owned(): Boolean = synchronized(lock) { owner != null }

    /** Called by the service loop. Returns true while something is on the matrix. */
    fun render(): Boolean {
        var f: Frame? = null
        var changed = false
        synchronized(lock) {
            if (owner != null) return false
            var held: Frame? = null
            // status events (trigger:/flash:) outrank everything - the visualizer re-registers
            // itself last every loop, which used to override an event icon mid-flash (Jernej).
            val hs = holds.entries.toList().asReversed()
            for (pass in 1 downTo 0) {
                for ((k, p) in hs) {
                    val event = k.startsWith("trigger:") || k.startsWith("flash:")
                    if (pass == 1 != event) continue
                    held = p(); if (held != null) break
                }
                if (held != null) break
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
