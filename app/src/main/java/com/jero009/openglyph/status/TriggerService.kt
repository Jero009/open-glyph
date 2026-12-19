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

    private val renderLoop = object : Runnable {
        override fun run() {
            // flash > holds > selected AOD design (animated designs step at their own frameDurMs,
            // paced in wall time - exact regardless of this loop's rate)
            val toolFrame = AppMode.render()
            if (!toolFrame && !AppMode.owned()) {
                val d = Designs.resolve(this@TriggerService, Settings.aodDesignId(this@TriggerService))
                if (d != null) {
                    val nowMs = SystemClock.elapsedRealtime()
                    if (designAnchorMs == 0L) designAnchorMs = nowMs
                    MatrixController.showApp(d.render(MatrixController.matrixLength(),
                        frameIndexAt(d, nowMs - designAnchorMs), LocalDateTime.now()))
                }
            }
            handler.postDelayed(this, 100)
        }
    }
    private val secondLoop = object : Runnable {
        override fun run() {
            Triggers.tick(this@TriggerService)
            BatteryTool.tick(this@TriggerService)
            CallStatus.tick(this@TriggerService)
            handler.postDelayed(this, 1000)
        }
    }
    private val voiceLoop = object : Runnable {
        override fun run() { VoiceMeter.tick(this@TriggerService); handler.postDelayed(this, 500) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        handler = Handler(thread.looper)
        RUNNING = true
        live.value = true
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Open Glyph", NotificationManager.IMPORTANCE_LOW))
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle(getString(R.string.status_notification_title))
            .setOngoing(true)
            .build()
        startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!tools) {
            tools = true
            MatrixController.connect(this)
            Triggers.start(this, handler)
            BatteryTool.tick(this)
            handler.post(renderLoop); handler.post(secondLoop); handler.post(voiceLoop)
        }
        // Also on re-enables while the service is already up: both starts are guarded (no double
        // registration) and re-read the state they mirror, so a still-active state re-registers at once.
        CallStatus.start(this)
        VolumeIndicator.start(this)
        // Nothing needs the matrix (e.g. START_STICKY restart after all tools were disabled): do not idle forever.
        if (!Settings.anyToolEnabled(this) && !AppMode.holdsActive()) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        Triggers.stop(this)
        CallStatus.stop(this)
        VolumeIndicator.stop(this)
        AppMode.clear()
        MatrixController.closeApp()
        RUNNING = false
        live.value = false
        thread.quitSafely()
        super.onDestroy()
    }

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
