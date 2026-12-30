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
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.data.Settings as Prefs
import com.jero009.openglyph.data.TriggerMode
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.roundToInt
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

// wp:a2-charging
/** What Triggers.set() should do to the matrix for the charging trigger (WP-A2). */
enum class ChargingAction { FLASH_ONCE, HOLD_ON, HOLD_CLEAR, NONE }

const val CHARGING_MODE_UNTIL_UNPLUG = "UNTIL_UNPLUG"

/** Pure charging dispatch (JVM tested): plug-in fires once (FLASH) or holds until unplug
 *  (HOLD / UNTIL_UNPLUG); battery-change churn while already charging NEVER re-triggers;
 *  unplug clears a hold. First samples (was == null) seed like every other trigger:
 *  hold modes hold, FLASH stays silent (no flash for a state that predates the restart). */
internal fun chargingDispatch(mode: String, was: Boolean?, now: Boolean): ChargingAction = when {
    !now -> if (was == true) ChargingAction.HOLD_CLEAR else ChargingAction.NONE
    was == true -> ChargingAction.NONE
    else -> when (mode) {
        CHARGING_MODE_UNTIL_UNPLUG, TriggerMode.HOLD.name -> ChargingAction.HOLD_ON
        else -> ChargingAction.FLASH_ONCE
    }
}

enum class PlugInOwner { TRIGGER_ICON, PACK_OR_PERCENT, NONE }

/** Pure (JVM tested): who renders the cable-in moment. The Triggers charging row wins
 *  whenever the triggers tool is on (audit D3); the battery pack/percent flash is the
 *  fallback. There is NO per-row enable key (audit correction #5). */
fun plugInOwner(triggersOn: Boolean, plugFlashOn: Boolean): PlugInOwner = when {
    triggersOn -> PlugInOwner.TRIGGER_ICON
    plugFlashOn -> PlugInOwner.PACK_OR_PERCENT
    else -> PlugInOwner.NONE
}

/** Charging-ring cap: dots whose authored brightness is at or below this (12.5 percent)
 *  count as "dark" and may carry the ring; brighter dots keep their design value. */
const val RING_MAX_AUTHORED = 32

/** Ring LED brightness (WP-A2, Museum 16.6). */
const val RING_BRIGHTNESS = 120

/** Pure ring composite (JVM tested): a battery ring swept clockwise from 12 o'clock around
 *  the round window - [fraction] of the in-circle dots the design leaves dark (authored
 *  brightness <= [RING_MAX_AUTHORED]) become [RING_BRIGHTNESS]; every lit design dot and
 *  everything outside the round window keeps its authored value, so the ring can never
 *  overwrite the design. */
fun chargingRingFrame(design: Frame, fraction: Double, n: Int): Frame {
    val out = design.copyOf()
    val dots = ArrayList<Pair<Int, Double>>()
    val c = (n - 1) / 2.0
    for (y in 0 until n) for (x in 0 until n) {
        if (!inCircle(n, x, y)) continue
        val i = y * n + x
        if (design[i] > RING_MAX_AUTHORED) continue
        var angle = atan2(x - c, c - y)   // 0 at 12 o'clock, growing clockwise
        if (angle < 0) angle += 2 * PI
        dots.add(i to angle)
    }
    dots.sortBy { it.second }
    val lit = (fraction.coerceIn(0.0, 1.0) * dots.size).roundToInt()
    for (k in 0 until lit) out[dots[k].first] = RING_BRIGHTNESS
    return out
}
// /wp:a2-charging

// wp:a3-triggers
/** What Triggers.set() should do for the A3 STATE triggers (unlock, camera, incall; WP-A3).
 *  Same semantics as the generic tail of set(): a rising edge fires per the stored mode,
 *  a first sample (was == null) seeds - an already-on state SHOWS (holds its icon) without
 *  flashing - a falling edge clears a hold, and steady states do nothing. */
enum class StateAction { FLASH, HOLD_ON, SEED_HOLD, CLEAR, NONE }

internal fun stateDispatch(mode: TriggerMode, was: Boolean?, now: Boolean): StateAction = when {
    !now -> if (was == true) StateAction.CLEAR else StateAction.NONE
    was == true -> StateAction.NONE
    was == null -> StateAction.SEED_HOLD
    else -> if (mode == TriggerMode.HOLD) StateAction.HOLD_ON else StateAction.FLASH
}

/** What Triggers.set() should do for the A3 MOMENTARY triggers (lock, shake; WP-A3): the
 *  glyph plays ONCE per event and is then released (lock yields to the AOD design), never
 *  held persistently and never resurrected by the tick re-arm loop (C2-6). A first sample
 *  seeds - shows the icon without flashing - and a still-on steady state does nothing. */
enum class MomentaryAction { PLAY_FLASH, PLAY_HOLD, SEED, RELEASE, NONE }

internal fun momentaryDispatch(mode: TriggerMode, was: Boolean?, now: Boolean): MomentaryAction = when {
    !now -> if (was == true) MomentaryAction.RELEASE else MomentaryAction.NONE
    was == true -> MomentaryAction.NONE
    was == null -> MomentaryAction.SEED
    else -> if (mode == TriggerMode.HOLD) MomentaryAction.PLAY_HOLD else MomentaryAction.PLAY_FLASH
}

/** Momentary trigger ids excluded from the tick re-arm loop (C2-6). WP-fix-shake: "shake" left
 *  the trigger set - the Battery tool's ChargeShake owns shake playback entirely. */
internal val MomentaryIds = setOf("lock")

/** Pure in-call mapping (JVM tested): a telephony call state OR the VoIP approximation
 *  (AudioManager.mode == MODE_IN_CALL) counts as in-call. */
internal fun inCallNow(telInCall: Boolean, audioMode: Int, modeInCall: Int): Boolean =
    telInCall || audioMode == modeInCall
// wp:fix-shake: the standalone shake listener (shakeShouldListen/shakeUpdate/shakeFire) is gone -
// it flashed the A3 "shake" STATUS glyph and stole the moment from ChargeShake via
// AppMode.flashBusy(). Shake now belongs to the Battery tool only (status/ChargeShake.kt):
// Battery tool on -> pack/percent glyph, off -> nothing.
// /wp:a3-triggers

/** Trigger engine: system state changes become glyph flashes or dimmed holds, per the per-trigger settings. */
object Triggers {
    private val state = HashMap<String, Boolean>()
    private var lastAlarm = 0L
    private val receivers = mutableListOf<BroadcastReceiver>()
    private var cameraManager: CameraManager? = null
    private var torchCallback: CameraManager.TorchCallback? = null
    private var dataObserver: ContentObserver? = null
    // wp:a3-triggers
    private val unavailableCameras = mutableSetOf<String>()
    private var cameraAvailCallback: CameraManager.AvailabilityCallback? = null
    private var incallTel = false                      // telephony says a call is up (PHONE_STATE broadcast)

    /** A3 outbound trigger ids (Automation ACTION_TRIGGER events, uppercase). */
    val A3_TRIGGER_IDS = setOf("unlock", "lock", "camera", "incall")

    /** Outbound event id: uppercase trigger id (JVM tested). */
    internal fun triggerEventId(id: String): String = id.uppercase()
// /wp:a3-triggers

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
            override fun onReceive(context: Context, intent: Intent) { alarmChanged(context) }
        }, IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED))

        // wp:a3-triggers: unlock on USER_PRESENT (released on the next SCREEN_OFF),
        // lock on SCREEN_OFF (momentary, yields to the AOD design), reset on SCREEN_ON
        reg(ctx, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_USER_PRESENT -> set(context, "unlock", true)
                    Intent.ACTION_SCREEN_OFF -> { set(context, "unlock", false); set(context, "lock", true) }
                    Intent.ACTION_SCREEN_ON -> { set(context, "unlock", false); set(context, "lock", false) }
                }
            }
        }, IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        })

        // incall: instant reaction from the phone-state broadcast (no permission needed);
        // the MODE_IN_CALL VoIP half is polled in tick()
        reg(ctx, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                incallTel = intent.getStringExtra(TelephonyManager.EXTRA_STATE) != TelephonyManager.EXTRA_STATE_IDLE
                val mode = context.getSystemService(AudioManager::class.java)?.mode ?: 0
                set(context, "incall", inCallNow(incallTel, mode, AudioManager.MODE_IN_CALL))
            }
        }, IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED))

        // camera: hold while any camera is in use (availability callback needs no permission;
        // the initial callback deliveries seed the state at registration)
        cameraAvailCallback = object : CameraManager.AvailabilityCallback() {
            override fun onCameraAvailable(id: String) {
                unavailableCameras.remove(id)
                set(ctx, "camera", unavailableCameras.isNotEmpty())
            }

            override fun onCameraUnavailable(id: String) {
                unavailableCameras.add(id)
                set(ctx, "camera", unavailableCameras.isNotEmpty())
            }
        }
        runCatching { cameraManager?.registerAvailabilityCallback(exec, cameraAvailCallback!!) }
// /wp:a3-triggers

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
        alarmChanged(ctx)   // first-sample seed: an already-set alarm holds its icon after a restart, like every other trigger
    }

    /** Shared alarm sampling (receiver + the start seed): a changed next-alarm registers the
     *  alarm trigger per its stored mode; no alarm clears the hold. The seed matters - the
     *  broadcast only fires on CHANGE, so without it an alarm set before a service restart
     *  never re-registered until the user changed the alarm. */
    private fun alarmChanged(ctx: Context) {
        val next = ctx.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime ?: 0L
        if (next == lastAlarm) return
        val isNew = next > 0L
        lastAlarm = next
        if (!isNew) { AppMode.hold("trigger:alarm", null); return }
        if (!Prefs.toolEnabled(ctx, StatusTools.TRIGGERS)) return
        when (Prefs.triggerMode(ctx, "alarm")) {
            TriggerMode.HOLD -> AppMode.hold("trigger:alarm") { dim(animIcon(ctx, "alarm")) }
            TriggerMode.FLASH -> flash(ctx, "alarm")
        }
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
        // wp:a3-triggers: incall polls the VoIP half (AudioManager MODE_IN_CALL) once a second;
        // the telephony half arrives by broadcast
        set(ctx, "incall", inCallNow(incallTel, ctx.getSystemService(AudioManager::class.java)?.mode ?: 0, AudioManager.MODE_IN_CALL))
        for ((id, now) in state)
            // torch holds while the flashlight is on regardless of its stored mode; charging
            // re-arms in HOLD/UNTIL_UNPLUG; other holds re-arm in HOLD mode only - EXCEPT the
            // momentary lock/shake (C2-6): they play once per event and are never resurrected
            if (now && !AppMode.hasHold("trigger:$id") &&
                (id == "torch" || (id == "charging" && Prefs.chargingModeRaw(ctx) != "FLASH") ||
                    (id !in MomentaryIds && Prefs.triggerMode(ctx, id) == TriggerMode.HOLD)))
                AppMode.hold("trigger:$id") { dim(animIcon(ctx, id)) }
    }

    fun stop(ctx: Context) {
        receivers.forEach { runCatching { ctx.unregisterReceiver(it) } }
        receivers.clear()
        torchCallback?.let { runCatching { cameraManager?.unregisterTorchCallback(it) } }
        // wp:a3-triggers
        cameraAvailCallback?.let { runCatching { cameraManager?.unregisterAvailabilityCallback(it) } }
        cameraAvailCallback = null
        unavailableCameras.clear()
        incallTel = false
// /wp:a3-triggers
        torchCallback = null; cameraManager = null
        dataObserver?.let { ctx.contentResolver.unregisterContentObserver(it) }
        dataObserver = null
        state.clear()
        lastAlarm = 0L   // the next start() re-seeds the alarm trigger (broadcast-only sampling never re-fires unchanged)
        pacer.clear()
    }

    private fun reg(ctx: Context, receiver: BroadcastReceiver, filter: IntentFilter) {
        receivers += receiver
        ContextCompat.registerReceiver(ctx, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun set(ctx: Context, id: String, now: Boolean, flashAlways: Boolean = false) {
        val was = state.put(id, now)
        if (!Prefs.toolEnabled(ctx, StatusTools.TRIGGERS)) { AppMode.hold("trigger:$id", null); return }
        // wp:a3-triggers: momentary lock/shake - play once per event, never a persistent hold
        if (id in MomentaryIds) {
            when (momentaryDispatch(Prefs.triggerMode(ctx, id), was, now)) {
                MomentaryAction.PLAY_FLASH -> { flashIcon(ctx, id); outbound(ctx, id) }
                MomentaryAction.PLAY_HOLD -> { holdThenRelease(ctx, id); outbound(ctx, id) }
                MomentaryAction.SEED -> holdThenRelease(ctx, id)   // seed shows without flashing
                MomentaryAction.RELEASE -> AppMode.hold("trigger:$id", null)
                MomentaryAction.NONE -> {}
            }
            return
        }
// /wp:a3-triggers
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
        // wp:a2-charging
        // The charging trigger gets its own dispatch (FLASH once / HOLD / UNTIL_UNPLUG,
        // churn never re-triggers); everything else keeps the generic FLASH/HOLD path.
        if (id == "charging") {
            when (chargingDispatch(Prefs.chargingModeRaw(ctx), was, now)) {
                // FLASH_ONCE is THE owner path for the plug-in moment (plugInOwner): with the
                // triggers tool on, BatteryTool no longer renders, so there is no double fire.
                ChargingAction.FLASH_ONCE -> if (was == false) flashIcon(ctx, id)
                ChargingAction.HOLD_ON -> AppMode.hold("trigger:$id") { dim(animIcon(ctx, id)) }
                ChargingAction.HOLD_CLEAR -> AppMode.hold("trigger:$id", null)
                ChargingAction.NONE -> {}
            }
            if (!now) AppMode.hold("trigger:$id", null)
            return
        }
        // The first sample after a (re)start seeds the state: no flash, but an already-on
        // trigger must still HOLD its icon (reboot, app update, service restart - Jernej's spec).
        val first = was == null
        val changed = !first && was != now
        if (now && (changed || first)) {
            when (Prefs.triggerMode(ctx, id)) {
                TriggerMode.FLASH -> if (changed) { flashIcon(ctx, id); if (id in A3_TRIGGER_IDS) outbound(ctx, id) }
                TriggerMode.HOLD -> {
                    AppMode.hold("trigger:$id") { dim(animIcon(ctx, id)) }
                    if (id in A3_TRIGGER_IDS && changed) outbound(ctx, id)
                }
            }
        }
        if (changed && !now && flashAlways) AppMode.flash(icon(ctx, id), 1500)
        if (!now) AppMode.hold("trigger:$id", null)
    }

    /** FLASH mode: static icons flash one frame; multi-frame glyphs (GIFs) animate for the window
     *  via a temporary "flash:<id>" hold that removes itself once the deadline passed - the hold
     *  map cannot grow, and a rapid retrigger just replaces the entry and restarts the window. */
    private fun flashIcon(ctx: Context, id: String) {
        if (TriggerIcons.assignedMulti(ctx, id) == null) { AppMode.flash(icon(ctx, id), 1500); return }
        val deadline = System.currentTimeMillis() + 1500
        AppMode.hold("flash:$id") {
            if (System.currentTimeMillis() < deadline) dim(animIcon(ctx, id))
            else { AppMode.hold("flash:$id", null); null }
        }
    }

    // wp:a3-triggers
    /** MOMENTARY HOLD (lock/shake): like the FLASH window, but per the stored HOLD mode -
     *  the icon holds (animated glyphs animate) for the 1500 ms window, then the hold is
     *  RELEASED via AppMode.hold(id, null) - never a persistent hold, never a dark frame. */
    private fun holdThenRelease(ctx: Context, id: String) {
        val deadline = System.currentTimeMillis() + 1500
        AppMode.hold("trigger:$id") {
            if (System.currentTimeMillis() < deadline) dim(animIcon(ctx, id))
            else { AppMode.hold("trigger:$id", null); null }
        }
    }

    /** Outbound automation event (Automation ACTION_TRIGGER, uppercase id) behind its switch. */
    private fun outbound(ctx: Context, id: String) {
        runCatching { com.jero009.openglyph.automation.AutomationRuntime.notifyTriggerFired(ctx, triggerEventId(id)) }
    }

    // wp:fix-shake: shakeUpdate/shakeFire removed - the standalone shake trigger is gone;
    // ChargeShake (Battery tool) owns shake playback entirely.
// /wp:a3-triggers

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

    private val pacer = FramePacer()

    /** Current frame of an (animated) trigger icon, for HOLD providers. Multi-frame glyphs
     *  advance strictly in order, paced exactly one frame per their own frameDurMs in wall
     *  time - both per-poll advancing (2.5x too fast at the 100 ms loop) and time-sampled
     *  indexing (skipped/mixed frames at ~4 Hz with jitter) looked wrong. Static glyphs
     *  resolve as usual; a removed or replaced glyph resets the trigger's animation state. */
    private fun animIcon(ctx: Context, id: String): Frame {
        val g = TriggerIcons.assignedMulti(ctx, id)
        if (g == null) { pacer.reset(id); return icon(ctx, id) }
        val i = pacer.next(id, g.id, g.frames.size, g.frameDurMsList, g.frameDurMs, System.currentTimeMillis())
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

/** Sequential, duration-paced frame advance for animated trigger icons (pure, JVM tested).
 *  Frames advance strictly in order, exactly one step per frame duration in wall time (the
 *  per-frame overload honours store-v4 durations), no matter how often the render loop polls.
 *  State restarts at frame 0 when the assigned glyph changes and can be dropped per trigger
 *  ([reset]) or wholesale ([clear]) - the previous animPos map kept stale indices forever when
 *  a glyph was reassigned or deleted. */
internal class FramePacer {
    private data class State(val glyphId: String, val index: Int, val anchoredAtMs: Long)
    private val states = HashMap<String, State>()

    /** Frame index to show for [key] at [nowMs]: glyph [glyphId] with [frames] frames at [durMs] per frame. */
    fun next(key: String, glyphId: String, frames: Int, durMs: Int, nowMs: Long): Int =
        next(key, glyphId, frames, null, durMs, nowMs)

    /** Per-frame variant: [durations] (one per frame) paces each step its own duration (store v4);
     *  null or a count mismatch falls back to the uniform [durMs] stride. */
    fun next(key: String, glyphId: String, frames: Int, durations: List<Int>?, durMs: Int, nowMs: Long): Int {
        if (frames <= 0) return 0
        val s = states[key]
        if (frames == 1 || s == null || s.glyphId != glyphId) {
            states[key] = State(glyphId, 0, nowMs)
            return 0
        }
        if (durations == null || durations.size != frames) {
            val dur = durMs.coerceAtLeast(1)
            val steps = ((nowMs - s.anchoredAtMs) / dur).toInt()
            if (steps <= 0) return s.index % frames
            val index = (s.index + steps) % frames
            states[key] = State(glyphId, index, s.anchoredAtMs + steps.toLong() * dur)
            return index
        }
        val durs = LongArray(frames) { durations.getOrElse(it) { 1 }.toLong().coerceAtLeast(1L) }
        val total = durs.sum()
        var elapsed = (nowMs - s.anchoredAtMs).coerceAtLeast(0)
        if (elapsed <= 0) return s.index % frames
        val cycles = elapsed / total                       // whole cycles fold without walking
        elapsed -= cycles * total
        var index = (s.index + (cycles % frames)).mod(frames)
        while (elapsed >= durs[index]) { elapsed -= durs[index]; index = (index + 1) % frames }
        states[key] = State(glyphId, index, nowMs - elapsed)
        return index
    }

    /** Drops the animation state of one trigger (glyph reassigned or deleted). */
    fun reset(key: String) { states.remove(key) }

    /** Drops all animation state (service stop). */
    fun clear() = states.clear()
}
