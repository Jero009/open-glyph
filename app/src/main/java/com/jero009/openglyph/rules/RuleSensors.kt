package com.jero009.openglyph.rules

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo as Adi
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import com.jero009.openglyph.actions.Action
import com.jero009.openglyph.actions.ActionExecutor
import com.jero009.openglyph.actions.Actions
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.gestures.GestureRuntime
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.status.TriggerService
import java.time.DayOfWeek
import java.time.LocalDateTime

/**
 * WP-B3 Android side: builds the [RuleSnapshot] (battery like BatteryTool, screen/DND/ringer
 * via the system services, Wi-Fi via TRANSPORT_WIFI - any network, no location, headphones +
 * BT audio via AudioManager device listing, usage events via UsageStatsManager so the PURE
 * session computation runs here) and the rule firing runtime.
 *
 * Started/stopped by the wp:b3-rules ServiceHooks hook. Evaluated on a 2 s seam tick plus a
 * re-evaluation on relevant system broadcasts (same dynamic-receiver pattern as the B1
 * automation receiver). NO rule fires unless the rules tool is enabled (Settings.rulesEnabled,
 * the real tool_rules keep-alive key). The matrix-off action never pushes a dark frame: it
 * clears the runtime's own holds (none are registered) and calls TriggerService.update so the
 * service redraws from its own state.
 */
object RuleRuntime {

    private const val TAG = "RuleRuntime"
    private const val TICK_MS = 2000L
    private const val USAGE_WINDOW_MS = 6L * 60 * 60 * 1000
    private const val REASSERT_MS = 30_000L      // while-it-lasts design re-assert period

    private var appCtx: Context? = null
    private var handler: Handler? = null
    private var receiver: BroadcastReceiver? = null
    private val matched = HashMap<String, Boolean>()     // rule id -> previous match state
    private val lastDesignMs = HashMap<String, Long>()   // rule id -> last while-it-lasts assert

    private val ticker = object : Runnable {
        override fun run() {
            evaluate()
            handler?.postDelayed(this, TICK_MS)
        }
    }

    fun start(ctx: Context) {
        appCtx = ctx.applicationContext
        handler = Handler(Looper.getMainLooper())
        registerReceiver(ctx)
        handler?.post(ticker)
        MatrixController.log("$TAG started")
    }

    fun stop(ctx: Context) {
        handler?.removeCallbacks(ticker)
        receiver?.let { runCatching { ctx.unregisterReceiver(it) } }
        receiver = null
        // synchronous flag teardown: the service handler drains right after stop
        RuleStore.setAlertsQuiet(ctx, false)
        RuleStore.setPresetFrame(ctx, "")
        matched.clear()
        lastDesignMs.clear()
        handler = null
        appCtx = null
        MatrixController.log("$TAG stopped")
    }

    private fun registerReceiver(ctx: Context) {
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                handler?.post { evaluate() }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction("android.media.SCO_AUDIO_STATE_UPDATED")
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(BluetoothA2dpConnected())
        }
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                ctx, r, filter, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
            receiver = r
        }.onFailure { MatrixController.log("$TAG: register failed: ${it.message}") }
    }

    private fun BluetoothA2dpConnected() = "android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED"

    // ---- snapshot ----

    private fun snapshot(ctx: Context): RuleSnapshot {
        val now = runCatching { SystemClock.elapsedRealtime() }
            .getOrElse { System.currentTimeMillis() }
        val wall = runCatching { LocalDateTime.now() }.getOrNull()
        val nowMin = wall?.hour?.times(60)?.plus(wall.minute) ?: 0
        val day = wall?.dayOfWeek?.value ?: DayOfWeek.MONDAY.value

        val pm = ctx.getSystemService(PowerManager::class.java)
        val km = ctx.getSystemService(KeyguardManager::class.java)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val am = ctx.getSystemService(AudioManager::class.java)
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val screenOff = runCatching { pm?.isInteractive != true }.getOrDefault(false)
        val dnd = runCatching {
            val f = nm?.currentInterruptionFilter
            f != null && f != NotificationManager.INTERRUPTION_FILTER_ALL &&
                f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        }.getOrDefault(false)

        val asking = automationAsking(ctx)
        val usage = usageEvents(ctx)
        val appOpen = HashSet<String>()
        var lastResume = -1L
        var lastPause = -1L
        for (e in usage.sortedBy { it.tsMs }) {
            if (e.type == UsageSession.RESUMED) { appOpen.add(e.pkg); lastResume = e.tsMs }
            else { appOpen.remove(e.pkg); lastPause = e.tsMs }
        }
        val openNow = if (lastResume >= lastPause) appOpen else emptySet()

        return RuleSnapshot(
            nowMin = nowMin, dayOfWeek = day,
            screenOff = screenOff,
            keyguardLocked = runCatching { km?.isKeyguardLocked == true }.getOrDefault(false),
            faceDown = runCatching { GestureRuntime.faceDown() }.getOrDefault(false),
            dndOn = dnd,
            ringerMode = runCatching {
                when (am?.ringerMode) {
                    AudioManager.RINGER_MODE_VIBRATE -> 1
                    AudioManager.RINGER_MODE_SILENT -> 2
                    else -> 0
                }
            }.getOrDefault(0),
            batteryPct = runCatching {
                bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
            }.getOrNull() ?: 50,
            charging = runCatching {
                // same sticky-intent read as BatteryTool (BATTERY_STATUS is an extra, not a property)
                val i = ctx.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING
            }.getOrDefault(false),
            batterySaver = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false),
            headphones = audioDevices(am, intArrayOf(
                Adi.TYPE_WIRED_HEADSET, Adi.TYPE_WIRED_HEADPHONES, Adi.TYPE_USB_HEADSET)),
            btAudio = audioDevices(am, intArrayOf(Adi.TYPE_BLUETOOTH_A2DP)),
            wifi = onWifi(ctx),
            appOpen = openNow,
            usage = usage, usageNowMs = now,
            triggerPlaying = runCatching { AppMode.holdsActive() || AppMode.flashBusy() }.getOrDefault(false),
            appAsking = asking, // a B1 automation RUN event is live
        )
    }

    private fun audioDevices(am: AudioManager?, types: IntArray): Boolean = runCatching {
        am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.any { it.type in types } == true
    }.getOrDefault(false)

    private fun onWifi(ctx: Context): Boolean = runCatching {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        cm.allNetworks.any { n ->
            val caps = cm.getNetworkCapabilities(n)
            caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        }
    }.getOrDefault(false)

    /** UsageEvents -> pure events; without the PACKAGE_USAGE_STATS appops grant this is empty
     *  and every usage/app-open condition simply reads false (no crash, no prompt here). */
    private fun usageEvents(ctx: Context): List<UsageEvent> = runCatching {
        // PACKAGE_USAGE_STATS is an appops grant; without access queryEvents throws and the
        // runCatching below yields an empty list (every usage condition simply reads false)
        val usm = ctx.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val end = System.currentTimeMillis()
        val out = ArrayList<UsageEvent>()
        val ev = usm.queryEvents(end - USAGE_WINDOW_MS, end) ?: return emptyList()
        while (ev.hasNextEvent()) {
            val e = android.app.usage.UsageEvents.Event()
            if (!ev.getNextEvent(e)) break
            when (e.eventType) {
                android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED ->
                    out.add(UsageEvent(e.packageName ?: continue, UsageSession.RESUMED, e.timeStamp))
                android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED ->
                    out.add(UsageEvent(e.packageName ?: continue, UsageSession.PAUSED, e.timeStamp))
            }
        }
        out
    }.getOrDefault(emptyList())

    /** Another app asks: a B1 automation RUN event is live (the automation hold on the matrix). */
    private fun automationAsking(ctx: Context): Boolean = runCatching {
        Settings.toolEnabled(ctx, "automation") && AppMode.hasHold("automation:show")
    }.getOrDefault(false)

    // ---- evaluation + firing ----

    private fun evaluate() {
        val ctx = appCtx ?: return
        if (!Settings.rulesEnabled(ctx)) {
            if (matched.isNotEmpty() || RuleStore.alertsQuiet(ctx) || RuleStore.presetFrame(ctx).isNotEmpty()) {
                matched.clear(); lastDesignMs.clear()
                RuleStore.setAlertsQuiet(ctx, false)
                RuleStore.setPresetFrame(ctx, "")
                TriggerService.update(ctx)
            }
            return
        }
        val snap = snapshot(ctx)
        val quiet = ArrayList<String>()
        val frame = ArrayList<String>()
        for (rule in RuleStore.list(ctx)) {
            val m = Rules.ruleMatches(rule, snap)
            val was = matched[rule.id] == true
            matched[rule.id] = m
            if (!Rules.validate(rule).isNullOrBlank()) continue
            if (m && !was) fire(ctx, rule)
            if (m && rule.actions.any { it is RuleAction.ShowDesign && it.whileItLasts }) {
                val last = lastDesignMs[rule.id] ?: 0L
                val now = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
                if (now - last >= REASSERT_MS) {
                    lastDesignMs[rule.id] = now
                    rule.actions.filterIsInstance<RuleAction.ShowDesign>().forEach {
                        ActionExecutor.execute(ctx, Action.Design(it.name))
                    }
                }
            }
            if (m) {
                if (rule.actions.any { it is RuleAction.KeepAlertsQuiet }) quiet.add(rule.id)
                rule.actions.filterIsInstance<RuleAction.PresetFrame>().firstOrNull()?.let { frame.add(it.name) }
            }
        }
        RuleStore.setAlertsQuiet(ctx, quiet.isNotEmpty())
        RuleStore.setPresetFrame(ctx, frame.firstOrNull() ?: "")
    }

    /** Rising edge: run the rule's actions once. */
    private fun fire(ctx: Context, rule: Rule) {
        for (a in rule.actions) when (a) {
            is RuleAction.ShowDesign -> if (!a.whileItLasts) {
                // mirrors ActionExecutor's design:<name> path (SET AS ALWAYS-ON plumbing)
                ActionExecutor.execute(ctx, Action.Design(a.name))
            } else {
                // while-it-lasts asserts immediately, then re-asserts on the tick
                lastDesignMs[rule.id] = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
                ActionExecutor.execute(ctx, Action.Design(a.name))
            }
            is RuleAction.PresetFrame -> RuleStore.setPresetFrame(ctx, a.name) // STORED flag for WP-B10
            is RuleAction.MatrixOff -> matrixOff(ctx)
            is RuleAction.RunAction -> Actions.parse(a.action)?.let { ActionExecutor.execute(ctx, it) }
            is RuleAction.KeepAlertsQuiet -> { /* aggregated after the loop */ }
        }
    }

    /**
     * Turn the Matrix off: clear the runtime's OWN holds (the runtime registers none today,
     * the loop keeps the mechanism honest for future holds) and ask TriggerService to
     * re-evaluate. NEVER push a dark frame - releasing holds is the mechanism.
     */
    private fun matrixOff(ctx: Context) {
        runCatching { AppMode.hold("rules:preset", null) }
        TriggerService.update(ctx)
    }
}
