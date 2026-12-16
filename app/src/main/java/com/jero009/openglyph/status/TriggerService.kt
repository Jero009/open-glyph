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
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.MatrixController

/** The one background service: renders flashes and holds on the Glyph matrix for every enabled status tool. */
class TriggerService : Service() {
    private lateinit var handler: Handler
    private val thread = HandlerThread("Trigger").apply { start() }
    private var tools = false

    private val renderLoop = object : Runnable {
        override fun run() { AppMode.render(); handler.postDelayed(this, 250) }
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
        thread.quitSafely()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "open_glyph"
        const val ID = 1

        /** Starts the service when any tool or hold needs the matrix, stops it otherwise. UI and boot receiver call this. */
        fun update(ctx: Context) {
            if (Settings.anyToolEnabled(ctx) || AppMode.holdsActive())
                ContextCompat.startForegroundService(ctx, Intent(ctx, TriggerService::class.java))
            else ctx.stopService(Intent(ctx, TriggerService::class.java))
        }
    }
}

/** Restarts the service after boot when a tool is enabled. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) TriggerService.update(context)
    }
}
