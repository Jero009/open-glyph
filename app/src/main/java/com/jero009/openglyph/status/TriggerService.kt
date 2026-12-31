package com.jero009.openglyph.status

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.designs.frameIndexAt
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.matrix.sideOf
import com.jero009.openglyph.shizuku.ShizukuTool
import java.time.LocalDateTime

/**
 * The one background service: renders flashes and holds on the Glyph matrix for every enabled
 * status tool, plus the selected AOD design whenever nothing else is showing.
 *
 * While this service is up it owns the process's Glyph session in app mode (RUNNING = true and
 * the AOD toy animator yields); when all tools are disabled it stops and the toy session takes
 * the matrix back. Tool frames and the design are composed in one render loop, so they never
 * fight over the session.
 */
class TriggerService : Service() {
    private lateinit var handler: Handler
    private val thread = HandlerThread("Trigger").apply { start() }
    private var tools = false
    private var designAnchorMs = 0L   // elapsedRealtime the design playback is paced from
    private var designId = ""         // selected AOD design; a change re-anchors playback and invalidates the push cache
    private var holdsWereActive = false
    private var wasOwned = false
    private var designWasUp = false   // diagnostics: the loop logs the tick the design comes back
    private var lastForcedMs = 0L     // last anti-zombie forced design refresh (see FORCED_REFRESH_MS)
    private val loopEpoch = java.util.concurrent.atomic.AtomicLong()

    /** While the AOD design is up, force one real SDK write per this interval: a push swallowed
     *  by the system charge animation poisons the dedupe cache and leaves the panel dark with no
     *  failure to heal from (2.6.5). 30 s bounds the dark time at one forced-write cycle. */
    private val FORCED_REFRESH_MS = 30_000L

    /** Re-posts the render loop for an immediate tick: at the 1000 ms idle cadence a hold
     *  appearing/disappearing, a flash or a toy taking the matrix must show at once, not after
     *  a full slow period. Wired into AppMode.onFrameNudge. */
    private fun wakeRenderLoop() {
        loopEpoch.incrementAndGet()
        handler.removeCallbacks(renderLoop)
        handler.post(renderLoop)
    }

    private val renderLoop = object : Runnable {
        override fun run() {
            val startEpoch = loopEpoch.get()
            // flash > holds > selected AOD design (animated designs step at their own frameDurMs,
            // paced in wall time - exact regardless of this loop's rate)
            val holds = AppMode.holdsActive()
            val owned = AppMode.owned()
            // wp:volpoll: read once per tick; also forces the fast tick below so a press is
            // caught within one 100 ms pass even with the app closed
            val volumeTool = Settings.toolEnabled(this@TriggerService, StatusTools.VOLUME)
            // Holds appearing/disappearing or the toy taking the matrix invalidate the dedupe
            // cache, so nothing stale can stick (the nudge guarantees this tick runs right after).
            if (holds != holdsWereActive || owned != wasOwned) {
                holdsWereActive = holds; wasOwned = owned
                MatrixController.invalidateAppPush()
            }
            val toolFrame = AppMode.render()
            var designUp = false
            var designStatic = false
            if (!toolFrame && !owned) {
                val id = runCatching { Settings.aodDesignId(this@TriggerService) }.getOrDefault(designId)
                if (id != designId) {   // selected design changed: re-anchor playback, force the next push
                    designId = id
                    designAnchorMs = 0L
                    MatrixController.invalidateAppPush()
                }
                val d = Designs.resolve(this@TriggerService, id)
                if (d != null) {
                    if (!designWasUp) {
                        MatrixController.log("design resumed")   // diagnostics: tools let go, clock is back
                        // 2.6.5: a push swallowed by the system charge animation poisons the dedupe
                        // cache ("already on the matrix" while the panel is dark) - forcing a real
                        // write on every resume surfaces a dead session to the self-heal
                        MatrixController.invalidateAppPush()
                    }
                    designUp = true
                    val nowMs = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
                    // anti-zombie heartbeat: while the design is up, force ONE real write per 30 s
                    // so a silently-swallowed push can never leave the panel dark for longer
                    if (nowMs - lastForcedMs > FORCED_REFRESH_MS) {
                        MatrixController.invalidateAppPush()
                        lastForcedMs = nowMs
                    }
                    if (designAnchorMs == 0L) designAnchorMs = nowMs
                    val now = LocalDateTime.now()
                    // MatrixController skips the SDK write when the frame is content-equal to the
                    // one already on the matrix (static design at the slow tick, clocks included)
                    var frame = d.render(MatrixController.matrixLength(),
                        frameIndexAt(d, nowMs - designAnchorMs), now)
                    // wp:a2-charging: optional battery ring composited onto the design while charging
                    if (Settings.chargingRing(this@TriggerService)) {
                        val (charging, fraction) = batteryRingState(this@TriggerService)
                        if (charging) frame = chargingRingFrame(frame, fraction, sideOf(frame))
                    }
                    MatrixController.showApp(frame)
                    designStatic = runCatching {
                        AdaptiveLoop.isStaticDesign(d, MatrixController.matrixLength(),
                            nowMs - designAnchorMs, now)
                    }.getOrDefault(false)
                }
            }
            // Adaptive cadence: 100 ms whenever tools (flash/holds), the toy or an animated design
            // can change the matrix frame-by-frame; 1000 ms for a static AOD design - briefly 100 ms
            // after every invalidation so the changed frame is pushed on the very next tick.
            // wp:volpoll: sample STREAM_MUSIC on the tick; the broadcast alone arrives ~500 ms
            // late while the app is backgrounded (A069P measurement, 13.341 -> 13.852)
            if (volumeTool) VolumeIndicator.poll(this@TriggerService)
            designWasUp = designUp
            val delay = AdaptiveLoop.tickDelayMs(
                toolsActive = holds || toolFrame || owned || AppMode.flashBusy(),
                volumeTool = volumeTool,
                designUp = designUp,
                designStatic = designStatic,
                msSinceInvalidation = MatrixController.msSinceAppInvalidation(
                    runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)))
            // A nudge re-posting us mid-run makes this CAS fail: its callback is already queued and
            // adding our delayed copy on top would double the cadence forever.
            if (loopEpoch.compareAndSet(startEpoch, startEpoch + 1)) handler.postDelayed(this, delay)
        }
    }
    private val secondLoop = object : Runnable {
        override fun run() {
            Triggers.tick(this@TriggerService)
            BatteryTool.tick(this@TriggerService)
            handler.postDelayed(this, 1000)
        }
    }
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        handler = Handler(thread.looper)
        RUNNING = true
        live.value = true
        ShizukuTool.init(packageName)   // the charging-meter pin needs the state even with the app UI closed
        // Holds appearing/disappearing, flashes and toy ownership wake this loop for an immediate
        // tick even at the 1000 ms idle cadence.
        AppMode.onFrameNudge = { wakeRenderLoop() }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Open Glyph", NotificationManager.IMPORTANCE_LOW))
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle(getString(R.string.status_notification_title))
            .setOngoing(true)
            .build()
        startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        // Batch 0 seam: feature hooks run last so they see a fully started service.
        ServiceHooks.start(this, handler)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!tools) {
            tools = true
            MatrixController.connect(this)
            Triggers.start(this, handler)
            BatteryTool.tick(this)
            handler.post(renderLoop); handler.post(secondLoop)
        }
        // Also on re-enables while the service is already up: both starts are guarded (no double
        // registration) and re-read the state they mirror, so a still-active state re-registers at once.
        VolumeIndicator.start(this)
        // Nothing needs the matrix (e.g. START_STICKY restart after all tools were disabled): do not idle forever.
        if (!Settings.anyToolEnabled(this) && !AppMode.holdsActive()) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        AppMode.onFrameNudge = null   // before removing callbacks: a nudge must not re-post during teardown
        // Batch 0 seam: feature hooks stop first, while the service's own tools and state are
        // still live and before the handler is drained; do synchronous cleanup (never rely on
        // handler posts made during stop executing, they are erased by the drain below).
        ServiceHooks.stop(this)
        handler.removeCallbacksAndMessages(null)
        Triggers.stop(this)
        VolumeIndicator.stop(this)
        ChargeShake.stop(this)   // kills the wake lock and sensor listener with the service
        AppMode.clear()
        MatrixController.closeApp()
        RUNNING = false
        live.value = false
        thread.quitSafely()
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swipe-away kills the process with no START_STICKY restart on Nothing OS; the alarm
        // fires from the background, where a foreground-service start is allowed.
        val tools = runCatching { Settings.anyToolEnabled(this) }.getOrDefault(false)
        if (taskRemovedShouldReArm(tools, AppMode.holdsActive())) scheduleBootRetry(this)
        super.onTaskRemoved(rootIntent)
    }

    // wp:a2-charging
    /** Charging state + battery fraction for the optional ring: one sticky ACTION_BATTERY_CHANGED
     *  read per design-up tick (cheap, no receiver). */
    private fun batteryRingState(ctx: Context): Pair<Boolean, Double> {
        val intent = ctx.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return false to 0.0
        val status = intent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
        val charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
            status == android.os.BatteryManager.BATTERY_STATUS_FULL
        val level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1)
        val fraction = if (level >= 0 && scale > 0) level.toDouble() / scale else 0.0
        return charging to fraction
    }
    // /wp:a2-charging

    companion object {
        /** True while this service renders app frames - the AOD toy yields while it is up. */
        @Volatile var RUNNING = false

        /** Compose-friendly mirror of [RUNNING]: screens observe this for the live dot. */
        val live = mutableStateOf(false)
        const val CHANNEL = "open_glyph"
        const val ID = 1

        /** Starts the service when any tool or hold needs the matrix, stops it otherwise.
         *  Sweep: the prefs read is guarded - on a direct-boot (locked storage) delivery or a
         *  storage hiccup a throw here would crash the boot receiver instead of just skipping
         *  the start (2.4.8 only guarded the startForegroundService side).
         *  A boot start that Nothing OS bans (FGS-start restriction) no longer dies with the
         *  log line: ONE AlarmManager retry fires ~15 s later via [BootReceiver] - alarms fire
         *  from the background where a direct start would be banned again. The retry delivery
         *  itself never re-schedules ([bootRetryNeeded]), so a persistent ban retries once. */
        fun update(ctx: Context) { update(ctx, isRetry = false) }

        internal fun update(ctx: Context, isRetry: Boolean) {
            val needsMatrix = runCatching { Settings.anyToolEnabled(ctx) }.getOrDefault(false) || AppMode.holdsActive()
            if (needsMatrix) {
                val started = runCatching {
                    ContextCompat.startForegroundService(ctx, Intent(ctx, TriggerService::class.java))
                }.isSuccess
                if (started) MatrixController.log("boot start ok")
                if (bootRetryNeeded(started, isRetry)) {
                    scheduleBootRetry(ctx)
                    MatrixController.log("boot start blocked, retry scheduled")
                }
            }
            else runCatching { ctx.stopService(Intent(ctx, TriggerService::class.java)) }
        }

        /** One retry ~15 s later, fired from the background where alarms are allowed to start the service. */
        private fun scheduleBootRetry(ctx: Context) {
            runCatching {
                val alarm = ctx.getSystemService(android.app.AlarmManager::class.java) ?: return
                val pi = android.app.PendingIntent.getBroadcast(
                    ctx, BOOT_RETRY_REQUEST, Intent(ctx, BootReceiver::class.java).setAction(ACTION_BOOT_RETRY),
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
                alarm.setAndAllowWhileIdle(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L) + BOOT_RETRY_DELAY_MS, pi)
            }
        }

        const val ACTION_BOOT_RETRY = "com.jero009.openglyph.action.BOOT_RETRY"
        internal const val BOOT_RETRY_DELAY_MS = 15_000L
        internal const val BOOT_RETRY_REQUEST = 2001

        /** Pure (JVM tested): a banned immediate boot start schedules exactly one alarm retry -
         *  never when the start succeeded, never from the retry delivery itself (no loop). */
        internal fun bootRetryNeeded(started: Boolean, isRetryDelivery: Boolean): Boolean =
            !started && !isRetryDelivery

        /** Pure (JVM tested): a task removal (swipe from recents) re-arms through the same
         *  alarm whenever anything still needs the matrix - an enabled tool or a live hold. */
        internal fun taskRemovedShouldReArm(anyToolEnabled: Boolean, holdsActive: Boolean): Boolean =
            anyToolEnabled || holdsActive
    }
}

/** Pure restart-hook set (JVM tested): exactly the boot/update actions wired in the manifest. */
internal fun restartAction(action: String?): Boolean = when (action) {
    Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_LOCKED_BOOT_COMPLETED,
    "android.intent.action.QUICKBOOT_POWERON", Intent.ACTION_MY_PACKAGE_REPLACED -> true
    else -> false
}

/** Restarts the service after boot or an app update when a tool is enabled. Some OEM skins
 *  (Nothing OS included) restrict boot-time service starts, so every hook we can get is wired:
 *  direct boot, quick boot, and package-replaced. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            TriggerService.ACTION_BOOT_RETRY -> TriggerService.update(context, isRetry = true)   // banned boot start: the alarm's one retry
            else -> if (restartAction(intent.action)) TriggerService.update(context)
        }
    }
}
