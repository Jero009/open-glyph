package com.jero009.openglyph.status

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.bluetooth.BluetoothAdapter
import android.database.ContentObserver
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Handler
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.jero009.openglyph.data.Settings as Prefs
import com.jero009.openglyph.data.TriggerMode
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.Frame
import java.util.concurrent.Executor

/** What Triggers.set() should do to the matrix for a trigger state change. */
enum class TorchAction { HOLD_ON, HOLD_CLEAR, NONE }

/** Pure torch dispatch (JVM tested): the torch is HOLD semantics regardless of the stored FLASH/HOLD mode -
 *  hold while the flashlight is on (first samples included), clear the hold when it goes off, nothing off->off. */
internal fun torchDispatch(mode: TriggerMode, was: Boolean?, now: Boolean): TorchAction = when {
    now -> TorchAction.HOLD_ON
    was == true -> TorchAction.HOLD_CLEAR
    else -> TorchAction.NONE
}

/** Pure airplane poll mapping (JVM tested): Settings.Global.AIRPLANE_MODE_ON (0 = off, nonzero = on). */
internal fun airplaneOn(raw: Int): Boolean = raw != 0

/** Trigger engine: system state changes become glyph flashes or dimmed holds, per the per-trigger settings. */
object Triggers {
    private val state = HashMap<String, Boolean>()
    private var lastAlarm = 0L
    private val receivers = mutableListOf<BroadcastReceiver>()
    private var cameraManager: CameraManager? = null
    private var torchCallback: CameraManager.TorchCallback? = null
    private var dataObserver: ContentObserver? = null

    fun start(ctx: Context, handler: Handler) {
        val exec = Executor { r -> handler.post(r) }

        reg(ctx, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val mode = context.getSystemService(AudioManager::class.java)?.ringerMode ?: return
                set(context, "ringer", mode != AudioManager.RINGER_MODE_NORMAL, flashAlways = true)
            }
        }, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION))

        reg(ctx, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                set(context, "wifi", intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, -1) == WifiManager.WIFI_STATE_ENABLED)
            }
        }, IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION))

        reg(ctx, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                set(context, "hotspot", intent.getIntExtra("wifi_state", -1) == 13)
            }
        }, IntentFilter("android.net.wifi.WIFI_AP_STATE_CHANGED_ACTION"))

        reg(ctx, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                set(context, "bluetooth", intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_ON)
            }
        }, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))

        reg(ctx, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                set(context, "airplane", intent.getBooleanExtra("state", false))
            }
        }, IntentFilter(Intent.ACTION_AIRPLANE_MODE_CHANGED))

        reg(ctx, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                set(context, "battery_low", intent.action == Intent.ACTION_BATTERY_LOW)
            }
        }, IntentFilter().apply { addAction(Intent.ACTION_BATTERY_LOW); addAction(Intent.ACTION_BATTERY_OKAY) })

        reg(ctx, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                set(context, "charging", intent.action == Intent.ACTION_POWER_CONNECTED)
            }
        }, IntentFilter().apply { addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED) })

        reg(ctx, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val next = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime ?: 0L
                if (next == lastAlarm) return
                val isNew = next > 0L
                lastAlarm = next
                if (!isNew) { AppMode.hold("trigger:alarm", null); return }
                if (!Prefs.toolEnabled(context, StatusTools.TRIGGERS)) return
                when (Prefs.triggerMode(context, "alarm")) {
                    TriggerMode.HOLD -> AppMode.hold("trigger:alarm") { dim(animIcon(context, "alarm")) }
                    TriggerMode.FLASH -> flash(context, "alarm")
                }
            }
        }, IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED))

        cameraManager = ctx.getSystemService(CameraManager::class.java)
        torchCallback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(id: String, enabled: Boolean) { set(ctx, "torch", enabled) }
        }
        runCatching { cameraManager?.registerTorchCallback(exec, torchCallback!!) }

        dataObserver = object : ContentObserver(Handler(handler.looper)) {
            override fun onChange(selfChange: Boolean) { set(ctx, "data", dataOn(ctx)) }
        }
        ctx.contentResolver.registerContentObserver(Settings.Global.getUriFor("mobile_data"), true, dataObserver!!)
        set(ctx, "data", dataOn(ctx))
    }

    /** Polled once per second by the service. */
    fun tick(ctx: Context) {
        if (!Prefs.toolEnabled(ctx, StatusTools.TRIGGERS)) {
            (state.keys + "alarm").forEach { AppMode.hold("trigger:$it", null) }
            return
        }
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val f = nm.currentInterruptionFilter
        set(ctx, "dnd", f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN)
        // v2.0.1: the airplane broadcast path is unreliable - the poll is authoritative and converges within a second.
        // The broadcast receiver stays registered (it makes reactions instant).
        set(ctx, "airplane", airplaneOn(Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0)))
        for ((id, now) in state)
            // torch holds while the flashlight is on regardless of its stored mode; other holds re-arm in HOLD mode only
            if (now && !AppMode.hasHold("trigger:$id") && (id == "torch" || Prefs.triggerMode(ctx, id) == TriggerMode.HOLD))
                AppMode.hold("trigger:$id") { dim(animIcon(ctx, id)) }
    }

    fun stop(ctx: Context) {
        receivers.forEach { runCatching { ctx.unregisterReceiver(it) } }
        receivers.clear()
        torchCallback?.let { runCatching { cameraManager?.unregisterTorchCallback(it) } }
        torchCallback = null; cameraManager = null
        dataObserver?.let { ctx.contentResolver.unregisterContentObserver(it) }
        dataObserver = null
        state.clear()
    }

    private fun reg(ctx: Context, receiver: BroadcastReceiver, filter: IntentFilter) {
        receivers += receiver
        ContextCompat.registerReceiver(ctx, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun set(ctx: Context, id: String, now: Boolean, flashAlways: Boolean = false) {
        val was = state.put(id, now)
        if (!Prefs.toolEnabled(ctx, StatusTools.TRIGGERS)) { AppMode.hold("trigger:$id", null); return }
        if (id == "torch") {
            // v2.0.1 HOLD semantics: the icon holds while the flashlight is on and clears when it goes
            // off, regardless of the stored per-trigger FLASH/HOLD mode (the UI hides the picker).
            when (torchDispatch(Prefs.triggerMode(ctx, id), was, now)) {
                TorchAction.HOLD_ON -> AppMode.hold("trigger:$id") { dim(animIcon(ctx, id)) }
                TorchAction.HOLD_CLEAR -> AppMode.hold("trigger:$id", null)
                TorchAction.NONE -> {}
            }
            return
        }
        // The first sample after a (re)start seeds the state: no flash, but an already-on
        // trigger must still HOLD its icon (reboot, app update, service restart - Jernej's spec).
        val first = was == null
        val changed = !first && was != now
        if (now && (changed || first)) {
            when (Prefs.triggerMode(ctx, id)) {
                TriggerMode.FLASH -> if (changed) flashIcon(ctx, id)
                TriggerMode.HOLD -> AppMode.hold("trigger:$id") { dim(animIcon(ctx, id)) }
            }
        }
        if (changed && !now && flashAlways) AppMode.flash(icon(ctx, id), 1500)
        if (!now) AppMode.hold("trigger:$id", null)
    }

    /** FLASH mode: static icons flash one frame; multi-frame glyphs (GIFs) animate for the window. */
    private fun flashIcon(ctx: Context, id: String) {
        if (TriggerIcons.assignedMulti(ctx, id) == null) { AppMode.flash(icon(ctx, id), 1500); return }
        val deadline = System.currentTimeMillis() + 1500
        AppMode.hold("flash:$id") { if (System.currentTimeMillis() < deadline) dim(animIcon(ctx, id)) else null }
    }

    private fun flash(ctx: Context, id: String) {
        if (!Prefs.toolEnabled(ctx, StatusTools.TRIGGERS)) return
        AppMode.flash(icon(ctx, id), 1500)
    }

    private fun icon(ctx: Context, id: String): Frame {
        val silent = id == "ringer" &&
            ctx.getSystemService(AudioManager::class.java)?.ringerMode != AudioManager.RINGER_MODE_NORMAL
        val f = TriggerIcons.resolve(ctx, id, silent)
        return if (Prefs.triggerInvert(ctx, id)) invert(f) else f
    }

    private val animPos = HashMap<String, Int>()

    /** Current frame of an (animated) trigger icon, for HOLD providers. Multi-frame glyphs
     *  advance ONE frame per render tick, strictly in order - time-based indexing sampled at
     *  ~4 Hz with jitter looked shuffled (skipped/mixed frames). Static glyphs resolve as usual. */
    private fun animIcon(ctx: Context, id: String): Frame {
        val g = TriggerIcons.assignedMulti(ctx, id) ?: return icon(ctx, id)
        val i = ((animPos[id] ?: -1) + 1) % g.frames.size
        animPos[id] = i
        val f = g.frames[i].copyOf()
        return if (Prefs.triggerInvert(ctx, id)) invert(f) else f
    }

    private fun dataOn(ctx: Context): Boolean {
        val v = Settings.Global.getInt(ctx.contentResolver, "mobile_data", -1)
        if (v >= 0) return v > 0
        if (ctx.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED)
            return runCatching { ctx.getSystemService(TelephonyManager::class.java)?.isDataEnabled ?: false }.getOrDefault(false)
        return false
    }
}
