package com.jero009.openglyph.tools.visualizer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.status.TriggerService

/** Music visualizer on the Glyph: captures system audio (or the mic) and renders 8 Goertzel bands at 15 fps. */
class VisualizerService : Service() {
    private lateinit var handler: Handler
    private val thread = HandlerThread("Visualizer").apply { start() }
    private var record: AudioRecord? = null
    private var projection: MediaProjection? = null
    private var lastFrame: Frame? = null
    private var tick = 0
    private var looping = false
    private val samples = ShortArray(WINDOW)

    private val loop = object : Runnable {
        override fun run() {
            if (!Settings.toolEnabled(this@VisualizerService, "visualizer")) { stopSelf(); return }
            val rec = record
            if (rec != null) runCatching { rec.read(samples, 0, samples.size, AudioRecord.READ_BLOCKING) }
            tick++
            val f = visualizerFrame(Settings.visualizerStyle(this@VisualizerService), bands(samples), tick)
            lastFrame = f
            AppMode.hold("visualizer", null)
            AppMode.hold("visualizer") { lastFrame }
            MatrixController.showApp(f)
            handler.postDelayed(this, 1000L / FPS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        handler = Handler(thread.looper)
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Open Glyph", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        val mic = action == ACTION_MIC
        if (mic && ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) { stopSelf(); return START_NOT_STICKY }
        if (action != null) {
            // The FGS type must match the capture kind: mic without projection consent, projection otherwise.
            startForeground(ID, note(), if (mic) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            else ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        }
        val started = when (action) {
            ACTION_MIC -> startMic()
            null -> false
            else -> startCapture()
        }
        if (started) {
            if (!looping) {
                looping = true
                handler.post(loop)
            }
        } else if (!looping) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    /** System audio capture via the user-approved MediaProjection consent result. */
    private fun startCapture(): Boolean = runCatching {
        val code = pendingResultCode
        val data = pendingData ?: return false
        val pm = getSystemService(MediaProjectionManager::class.java) ?: return false
        val p = pm.getMediaProjection(code, data) ?: return false
        pendingData = null
        projection = p
        p.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, handler)
        val capture = AudioPlaybackCaptureConfiguration.Builder(p)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        record = audioRecordBuilder().setAudioPlaybackCaptureConfig(capture).build()?.also { it.startRecording() }
        MatrixController.log("visualizer: system audio capture")
        true
    }.getOrDefault(false)

    /** Mic fallback after RECORD_AUDIO. */
    private fun startMic(): Boolean = runCatching {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) return false
        record = audioRecordBuilder()
            .setAudioSource(android.media.MediaRecorder.AudioSource.MIC).build()?.also { it.startRecording() }
        MatrixController.log("visualizer: microphone capture")
        true
    }.getOrDefault(false)

    private fun audioRecordBuilder() = AudioRecord.Builder()
        .setAudioFormat(
            AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
        .setBufferSizeInBytes(WINDOW * 2 * 4)

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        looping = false
        runCatching { record?.stop(); record?.release() }
        record = null
        runCatching { projection?.stop() }
        projection = null
        AppMode.hold("visualizer", null)
        MatrixController.closeApp()
        TriggerService.update(this)
        thread.quitSafely()
        super.onDestroy()
    }

    private fun note(): Notification {
        val stop = PendingIntent.getService(this, 3,
            Intent(this, VisualizerService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(getString(R.string.media_visualizer_notification))
            .setOngoing(true)
            .addAction(0, getString(R.string.media_visualizer_stop), stop)
            .build()
    }

    companion object {
        const val CHANNEL = "open_glyph"
        const val ID = 3
        const val ACTION_PROJECTION = "com.jero009.openglyph.visualizer.PROJECTION"
        const val ACTION_MIC = "com.jero009.openglyph.visualizer.MIC"
        const val ACTION_STOP = "com.jero009.openglyph.visualizer.STOP"
        const val RATE = 22050
        const val FPS = 15
        const val WINDOW = 2048 // ~93 ms at 22.05 kHz

        private var pendingResultCode = 0
        private var pendingData: Intent? = null

        /** The UI obtains [resultCode]/[data] with MediaProjectionConfig + rememberLauncherForActivityResult. */
        fun start(ctx: Context, resultCode: Int, data: Intent) {
            pendingResultCode = resultCode
            pendingData = data
            ContextCompat.startForegroundService(ctx, Intent(ctx, VisualizerService::class.java).setAction(ACTION_PROJECTION))
        }

        fun startMic(ctx: Context) =
            ContextCompat.startForegroundService(ctx, Intent(ctx, VisualizerService::class.java).setAction(ACTION_MIC))
    }
}
