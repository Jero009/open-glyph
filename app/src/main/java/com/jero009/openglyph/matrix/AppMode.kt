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
    private val handler = Handler(Looper.getMainLooper())
    var flash = mutableStateOf<Frame?>(null)
        private set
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

    /** Registers a persistent frame provider under [id]; pass null to remove it. */
    fun hold(id: String, provider: (() -> Frame?)?) {
        if (provider == null) holds.remove(id) else holds[id] = provider
    }

    fun holdsActive(): Boolean = holds.isNotEmpty()

    /** An in-app toy takes the matrix (games, coin); the service loop stops drawing until release. */
    fun own(id: String?) { owner = id }

    /** Called by the service loop. Returns true while something is on the matrix. */
    fun render(): Boolean {
        if (owner != null) return false
        val provider = holds.values.lastOrNull { it() != null }
        val f = flash.value ?: provider?.invoke()
        if (f != showing) {
            showing = f
            if (f != null) MatrixController.showApp(f) else MatrixController.closeApp()
        }
        return f != null
    }

    fun clear() {
        holds.clear()
        flash.value = null
        owner = null
        showing = null
        MatrixController.closeApp()
    }
}
