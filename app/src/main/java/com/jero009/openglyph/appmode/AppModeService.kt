package com.jero009.openglyph.appmode

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.matrix.bounce
import java.util.Locale

/** Spike: animates the matrix in app mode from a foreground service and measures the achieved frame rate. */
class AppModeService : Service() {
    private lateinit var handler: Handler
    private val thread = HandlerThread("AppMode").apply { start() }
    private var fps = 10
    private var t0 = 0L
    private var endAt = 0L
    private var sent = 0
    private var t = 0

    private val loop = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (now >= endAt) { report(); stopSelf(); return }
            MatrixController.showApp(bounce(MatrixController.matrixLength(), t++))
            sent++
            handler.postDelayed(this, (1000 / fps).toLong())
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        handler = Handler(thread.looper)
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Open Glyph spike", NotificationManager.IMPORTANCE_LOW))
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Open Glyph spike running")
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(this, 1, n, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        fps = intent?.getIntExtra("fps", 10) ?: 10
        val seconds = intent?.getIntExtra("seconds", 10) ?: 10
        handler.removeCallbacks(loop)
        t0 = SystemClock.elapsedRealtime()
        endAt = t0 + seconds * 1000L
        sent = 0
        MatrixController.log("service: target $fps fps for $seconds s")
        MatrixController.connect(this) { handler.post(loop) }
        return START_NOT_STICKY
    }

    private fun report() {
        val elapsed = (SystemClock.elapsedRealtime() - t0).coerceAtLeast(1)
        lastAchievedFps = sent * 1000.0 / elapsed
        MatrixController.log("service: $sent frames in $elapsed ms = ${String.format(Locale.US, "%.1f", lastAchievedFps!!)} fps (target $fps)")
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        MatrixController.closeApp()
        thread.quitSafely()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "spike"
        @Volatile var lastAchievedFps: Double? = null
    }
}
