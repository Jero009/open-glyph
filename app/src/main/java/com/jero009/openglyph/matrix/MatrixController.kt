package com.jero009.openglyph.matrix

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import com.nothing.ketchum.Common
import com.nothing.ketchum.Glyph
import com.nothing.ketchum.GlyphMatrixManager

/** Process-wide wrapper around Nothing's GlyphMatrixManager, shared by the screen and the foreground service. */
object MatrixController {
    private var gmm: GlyphMatrixManager? = null
    private var ready = false
    val lines = mutableStateListOf<String>()          // UI log
    var live = mutableStateOf<Frame?>(null)           // last frame sent by the service, mirrored on screen

    fun device(): String? = runCatching {
        when {
            Common.is25111p() -> Glyph.DEVICE_25111p
            Common.is23112() -> Glyph.DEVICE_23112
            else -> null
        }
    }.getOrNull()

    fun matrixLength(): Int = if (device() == null) 13 else Common.getDeviceMatrixLength()

    fun log(s: String) {
        Log.i("OpenGlyph", s)
        lines.add(s)
        if (lines.size > 200) lines.removeAt(0)
    }

    /** Binds the Glyph service once. onReady fires after a successful register. Safe to call repeatedly. */
    fun connect(context: Context, onReady: (() -> Unit)? = null) {
        val dev = device() ?: run { log("unsupported device: ${Build.MODEL}"); return }
        if (ready) { onReady?.invoke(); return }
        val m = GlyphMatrixManager.getInstance(context.applicationContext)
            ?: run { log("GlyphMatrixManager unavailable"); return }
        gmm = m
        m.init(object : GlyphMatrixManager.Callback {
            override fun onServiceConnected(name: ComponentName) {
                ready = m.register(dev)
                log("service connected, register($dev)=$ready")
                if (ready) onReady?.invoke()
            }
            override fun onServiceDisconnected(name: ComponentName) { ready = false; log("service disconnected") }
        })
    }

    fun showToy(f: Frame) {
        runCatching { gmm?.setMatrixFrame(f) }.onSuccess { log("toy setMatrixFrame ok") }.onFailure { log("toy setMatrixFrame failed: $it") }
    }

    fun showApp(f: Frame) {
        live.value = f
        runCatching { gmm?.setAppMatrixFrame(f) }.onFailure { log("setAppMatrixFrame failed: $it") }
    }

    fun closeApp() {
        live.value = null
        runCatching { gmm?.closeAppMatrix() }.onFailure { log("closeAppMatrix failed: $it") }
    }
}
