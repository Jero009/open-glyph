package com.jero009.openglyph.status

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import kotlin.math.abs
import kotlin.math.sqrt

/** Call tool: ringing animation and in-call pulse, from TelephonyCallback or the phone-state broadcast. */
object CallStatus {
    private var state = TelephonyManager.CALL_STATE_IDLE
    private var held = false
    private var t = 0
    private var callback: TelephonyCallback? = null
    private var receiver: BroadcastReceiver? = null

    fun start(ctx: Context) {
        val tm = ctx.getSystemService(TelephonyManager::class.java) ?: return
        if (callback != null || receiver != null) {   // already started: never register twice, but re-read the mirrored state
            if (ctx.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED)
                runCatching { state = tm.callState }
            sync()
            return
        }
        if (ctx.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            runCatching {
                val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(callState: Int) { state = callState; sync() }
                }
                tm.registerTelephonyCallback(ctx.mainExecutor, cb)
                callback = cb
                state = tm.callState
            }
        }
        if (callback == null) {
            val r = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    state = when (intent.getStringExtra(TelephonyManager.EXTRA_STATE)) {
                        TelephonyManager.EXTRA_STATE_RINGING -> TelephonyManager.CALL_STATE_RINGING
                        TelephonyManager.EXTRA_STATE_OFFHOOK -> TelephonyManager.CALL_STATE_OFFHOOK
                        else -> TelephonyManager.CALL_STATE_IDLE
                    }
                    sync()
                }
            }
            receiver = r
            ContextCompat.registerReceiver(ctx, r, IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        sync()
    }

    private fun sync() {
        val want = state == TelephonyManager.CALL_STATE_RINGING || state == TelephonyManager.CALL_STATE_OFFHOOK
        if (want && (!held || !AppMode.hasHold("calls"))) {
            held = true
            AppMode.hold("calls") { if (state == TelephonyManager.CALL_STATE_RINGING) ringing(t++) else pulse(t++) }
        } else if (!want && held) {
            held = false
            AppMode.hold("calls", null)
        }
    }

    fun tick(ctx: Context) {
        if (!Settings.toolEnabled(ctx, StatusTools.CALLS) && held) { held = false; AppMode.hold("calls", null) }
    }

    fun stop(ctx: Context) {
        callback?.let { cb -> runCatching { ctx.getSystemService(TelephonyManager::class.java)?.unregisterTelephonyCallback(cb) } }
        callback = null
        receiver?.let { runCatching { ctx.unregisterReceiver(it) } }
        receiver = null
        if (held) { held = false; AppMode.hold("calls", null) }
    }
}

/** Ringing: phone with an expanding ring, 4 frames. */
fun ringing(t: Int, n: Int = 13): Frame {
    val g = Grid(n)
    val c = (n - 1) / 2.0
    val r = 4.2 + (t % 4) * 0.8
    for (y in 0 until n) for (x in 0 until n) {
        val d = sqrt((x - c) * (x - c) + (y - c) * (y - c))
        if (abs(d - r) <= 0.5) g.set(x, y)
    }
    outlineRect(g, 4, 2, 8, 8)
    g.set(6, 3); g.set(6, 7)
    return g.frame()
}

/** In-call: pulsing disc, 3 frames. */
fun pulse(t: Int, n: Int = 13): Frame {
    val g = Grid(n)
    val c = (n - 1) / 2.0
    val r = 1.4 + (t % 3) * 0.9
    for (y in 0 until n) for (x in 0 until n)
        if ((x - c) * (x - c) + (y - c) * (y - c) <= r * r) g.set(x, y)
    return g.frame()
}

private fun outlineRect(g: Grid, x0: Int, y0: Int, x1: Int, y1: Int) {
    for (x in x0..x1) { g.set(x, y0); g.set(x, y1) }
    for (y in y0..y1) { g.set(x0, y); g.set(x1, y) }
}
