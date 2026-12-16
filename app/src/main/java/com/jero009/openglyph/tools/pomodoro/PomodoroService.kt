package com.jero009.openglyph.tools.pomodoro

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.status.TriggerService
import java.util.Locale

/** Foreground pomodoro: minutes on the Glyph, Pause/Reset actions, sound + vibration at each phase end. */
class PomodoroService : Service() {
    private lateinit var handler: Handler
    private val thread = HandlerThread("Pomodoro").apply { start() }
    private lateinit var logic: PomodoroLogic
    private var ticks = 0
    private var looping = false
    private var nextTickReal = 0L
    private var track: AudioTrack? = null

    private val loop = object : Runnable {
        override fun run() {
            if (!logic.running) { looping = false; nextTickReal = 0; return }   // paused: no ticking, no prefs/notification churn
            val now = SystemClock.elapsedRealtime()
            if (nextTickReal == 0L) nextTickReal = now + 1000L
            val seconds = dueSeconds(now, nextTickReal)
            if (seconds <= 0) { handler.postDelayed(this, nextTickReal - now); return }
            nextTickReal += seconds * 1000L
            ticks++
            val ended = logic.tick(seconds)
            save()
            if (ended) {
                AppMode.flash(phaseFlashFrame(logic.phase, logic.minutesOf(logic.phase)), 2000)
                MatrixController.log("pomodoro: ${logic.phase.name.lowercase()} ${if (logic.finished) "finished" else "started"}")
                play(logic.sound)
                vibrate()
            }
            AppMode.hold("pomodoro", null) // remove+put to stay above holds registered earlier
            AppMode.hold("pomodoro") { pomodoroFrame(logic.minutes(), logic.phase, ticks) }
            notifyProgress()
            if (logic.finished) {
                looping = false
                AppMode.hold("pomodoro", null)
                TriggerService.update(this@PomodoroService)
                stopSelf()
                return
            }
            handler.postDelayed(this, (nextTickReal - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        handler = Handler(thread.looper)
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Open Glyph", NotificationManager.IMPORTANCE_LOW))
        logic = load()
        startForeground(ID, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RESET -> {
                logic.reset(); save()
                AppMode.hold("pomodoro", null)
                TriggerService.update(this)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                if (logic.running) logic.pause() else logic.start()
                save(); notifyProgress()
                if (logic.running && !looping) {
                    looping = true
                    nextTickReal = 0
                    handler.post(loop)
                }
                return START_STICKY
            }
        }
        MatrixController.connect(this)
        TriggerService.update(this)
        if (!looping) {
            looping = true
            nextTickReal = 0
            logic.start()
            handler.post(loop)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        runCatching { track?.stop(); track?.release() }
        AppMode.hold("pomodoro", null)
        MatrixController.closeApp()
        thread.quitSafely()
        super.onDestroy()
    }

    private fun note(): Notification {
        val state = when {
            logic.finished -> getString(R.string.media_pomodoro_done)
            !logic.running -> getString(R.string.media_pomodoro_paused)
            logic.phase == PomodoroPhase.WORK -> getString(R.string.media_pomodoro_work)
            else -> getString(R.string.media_pomodoro_break)
        }
        val time = String.format(Locale.US, "%02d:%02d", logic.remaining / 60, logic.remaining % 60)
        val pause = PendingIntent.getService(this, 1,
            Intent(this, PomodoroService::class.java).setAction(ACTION_PAUSE), PendingIntent.FLAG_IMMUTABLE)
        val reset = PendingIntent.getService(this, 2,
            Intent(this, PomodoroService::class.java).setAction(ACTION_RESET), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_recent_history)
            .setContentTitle(getString(R.string.media_pomodoro_notification))
            .setContentText("$state $time")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, getString(if (logic.running) R.string.media_pomodoro_pause else R.string.media_pomodoro_resume), pause)
            .addAction(0, getString(R.string.media_pomodoro_reset), reset)
            .build()
    }

    private fun notifyProgress() {
        getSystemService(NotificationManager::class.java)?.notify(ID, note())
    }

    /** Plays res/raw/sound1..7.wav (22.05 kHz mono 16-bit, standard 44-byte header) via AudioTrack. */
    private fun play(n: Int) {
        runCatching {
            val id = resources.getIdentifier("sound${n.coerceIn(1, 7)}", "raw", packageName)
            if (id == 0) return
            val wav = resources.openRawResource(id).use { it.readBytes() }
            val pcm = wav.copyOfRange(44, wav.size)
            val t = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(
                    AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(22050)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size)
                .build()
            runCatching { track?.stop(); track?.release() }
            track = t
            t.write(pcm, 0, pcm.size)
            t.play()
            handler.postDelayed({ runCatching { t.stop(); t.release() } }, pcm.size / 2L * 1000 / 22050 + 300)
        }
    }

    private fun vibrate() {
        runCatching { getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(300, VibrationEffect.DEFAULT_AMPLITUDE)) }
    }

    private fun p() = getSharedPreferences("pomodoro", MODE_PRIVATE)

    private fun save() {
        p().edit().putInt("phase", logic.phase.ordinal).putInt("remaining", logic.remaining).putInt("cycles", logic.cycles)
            .putBoolean("running", logic.running).putBoolean("finished", logic.finished).putInt("sound", logic.sound).apply()
    }

    private fun load(): PomodoroLogic {
        val l = PomodoroLogic(Settings.pomodoroWork(this), Settings.pomodoroBreak(this), Settings.pomodoroSound(this))
        val sp = p()
        if (sp.contains("remaining")) {
            l.phase = PomodoroPhase.entries.getOrElse(sp.getInt("phase", 0)) { PomodoroPhase.WORK }
            l.remaining = sp.getInt("remaining", l.workSec)
            l.cycles = sp.getInt("cycles", 0)
            l.running = sp.getBoolean("running", false)
            l.finished = sp.getBoolean("finished", false)
        }
        return l
    }

    companion object {
        const val CHANNEL = "open_glyph"
        const val ID = 2
        const val ACTION_PAUSE = "com.jero009.openglyph.pomodoro.PAUSE"
        const val ACTION_RESET = "com.jero009.openglyph.pomodoro.RESET"

        /** Whole seconds that have come due by [now] against the anchored [nextTickReal] (0 while still early). */
        internal fun dueSeconds(now: Long, nextTickReal: Long): Int =
            if (now < nextTickReal) 0 else ((now - nextTickReal) / 1000L).toInt() + 1

        fun start(ctx: Context) = ContextCompat.startForegroundService(ctx, Intent(ctx, PomodoroService::class.java))
        fun pause(ctx: Context) = ctx.startService(Intent(ctx, PomodoroService::class.java).setAction(ACTION_PAUSE))
        fun reset(ctx: Context) = ctx.startService(Intent(ctx, PomodoroService::class.java).setAction(ACTION_RESET))
    }
}
