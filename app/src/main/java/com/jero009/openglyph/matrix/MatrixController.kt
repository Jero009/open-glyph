package com.jero009.openglyph.matrix

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.SystemClock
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
    private var armed: String? = null          // which frame API the session is armed for
    private var appCtx: Context? = null
    private var pendingPush: (() -> Unit)? = null   // frame to push once the rebuilt session is up
    private var rebuilding = false                  // a session rebuild is in flight
    private var lastAppPushAt = 0L                  // elapsedRealtime of the last app-mode push

    /** elapsedRealtime of the last extended-scale volume event; classic duplicates within 1 s are dropped. */
    var lastExtendedAtMs = 0L
    private fun nowMs(): Long = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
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
        if (appCtx == null) appCtx = context.applicationContext
        if (rebuilding) { pendingPush = onReady; return }
        if (ready && armed != null) { onReady?.invoke(); return }
        val m = GlyphMatrixManager.getInstance(context.applicationContext)
            ?: run { log("GlyphMatrixManager unavailable"); return }
        gmm = m
        m.init(object : GlyphMatrixManager.Callback {
            override fun onServiceConnected(name: ComponentName) {
                ready = m.register(dev)
                armed = if (ready) "app" else null   // register() opens the app-mode session
                log("service connected, register($dev)=$ready")
                pendingPush?.invoke(); pendingPush = null
            }
            override fun onServiceDisconnected(name: ComponentName) { ready = false; armed = null; log("service disconnected") }
        })
    }

    /**
     * One process owns one display slot, and the first registration fixes its mode: toy frames
     * (setMatrixFrame) and app frames (setAppMatrixFrame) cannot share one session. When a push
     * needs the other mode, rebuild the session fresh in that mode, then push.
     */
    private fun arm(mode: String, push: () -> Unit) {
        if (rebuilding) { pendingPush = push; return }   // one rebuild at a time; latest frame wins
        if (armed == mode && ready) { push(); return }
        val ctx = appCtx ?: return
        val dev = device() ?: return
        pendingPush = push
        rebuilding = true
        runCatching { gmm?.unInit() }
        val m = GlyphMatrixManager.getInstance(ctx) ?: run { rebuilding = false; return }
        gmm = m
        ready = false
        m.init(object : GlyphMatrixManager.Callback {
            override fun onServiceConnected(name: ComponentName) {
                ready = runCatching { m.register(dev) }.getOrDefault(false)
                armed = if (ready) mode else null
                rebuilding = false
                log("re-armed $mode ready=$ready")
                pendingPush?.invoke(); pendingPush = null
            }
            override fun onServiceDisconnected(name: ComponentName) { ready = false; log("service disconnected") }
        })
    }

    fun showToy(f: Frame) {
        arm("toy") { runCatching { gmm?.setMatrixFrame(f) }.onSuccess { log("toy setMatrixFrame ok") }.onFailure { log("toy setMatrixFrame failed: $it") } }
    }

    fun showApp(f: Frame) {
        live.value = f
        lastAppPushAt = nowMs()
        arm("app") { runCatching { gmm?.setAppMatrixFrame(f) }.onFailure { log("setAppMatrixFrame failed: $it") } }
    }

    /** True while tools or flashes own the matrix (plus a cooldown) - the AOD toy must yield. */
    fun appRecentlyActive(): Boolean =
        AppMode.holdsActive() || AppMode.flashBusy() || nowMs() - lastAppPushAt < 4000

    fun closeApp() {
        live.value = null
        runCatching { gmm?.closeAppMatrix() }.onFailure { log("closeAppMatrix failed: $it") }
    }
}
