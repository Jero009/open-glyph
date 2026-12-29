package com.jero009.openglyph.actions

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.session.MediaSessionManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import com.jero009.openglyph.tools.downloads.DownloadListenerService
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.text.PIXEL
import com.jero009.openglyph.text.compose
import com.jero009.openglyph.widget.AodGalleryWidget

/** Typed outcome of an action run: C2-8 forbids silent no-ops on missing DND policy access. */
sealed interface ActionResult {
    data object Ok : ActionResult
    data class Failed(val reason: String) : ActionResult
    data object NeedsPolicyAccess : ActionResult
}

/** Thin Android-side dispatcher for [Action]. Every SDK call sits inside runCatching. */
object ActionExecutor {
    private const val TIMER_HOLD = "action:timer"
    @Volatile private var torchOn = false   // read/written from trigger threads (audit B2)
    private val handler by lazy { Handler(Looper.getMainLooper()) }

    // A hold whose provider returns null is NOT removed from AppMode's map, so expiry
    // releases the hold explicitly and re-renders (never leaving a stale/dark frame).
    private val endTimer = Runnable {
        AppMode.hold(TIMER_HOLD, null)
        AppMode.render()
    }

    fun execute(ctx: Context, action: Action): ActionResult = runCatching { dispatch(ctx, action) }
        .getOrElse { ActionResult.Failed(it.message ?: "error") }

    private fun dispatch(ctx: Context, action: Action): ActionResult = when (action) {
        is Action.TorchToggle -> torch(ctx, !torchOn)
        is Action.TorchOn -> torch(ctx, true)
        is Action.TorchOff -> torch(ctx, false)
        is Action.DndToggle -> dnd(ctx, toggle = true)
        is Action.DndOn -> dnd(ctx, on = true)
        is Action.DndOff -> dnd(ctx, on = false)
        is Action.RingerCycle -> {
            val am = ctx.getSystemService(AudioManager::class.java)!!
            // pure modes: 0 normal, 1 vibrate, 2 silent (AudioManager: 2, 1, 0 respectively)
            val pure = when (am.ringerMode) {
                AudioManager.RINGER_MODE_NORMAL -> 0
                AudioManager.RINGER_MODE_VIBRATE -> 1
                else -> 2
            }
            ringer(ctx, Actions.nextRinger(pure))
        }
        is Action.RingerNormal -> ringer(ctx, 0)
        is Action.RingerVibrate -> ringer(ctx, 1)
        is Action.RingerSilent -> ringer(ctx, 2)
        is Action.VolumeUp -> volume(ctx, AudioManager.ADJUST_RAISE)
        is Action.VolumeDown -> volume(ctx, AudioManager.ADJUST_LOWER)
        is Action.MediaToggle -> media(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        is Action.MediaNext -> media(ctx, KeyEvent.KEYCODE_MEDIA_NEXT)
        is Action.App -> {
            val i = ctx.packageManager.getLaunchIntentForPackage(action.pkg)
                ?: return ActionResult.Failed("no launch intent for ${action.pkg}")
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
            ActionResult.Ok
        }
        is Action.Link -> {
            if (!action.url.startsWith("http://") && !action.url.startsWith("https://"))
                return ActionResult.Failed("non-http(s) link rejected")
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(action.url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ActionResult.Ok
        }
        is Action.Timer -> timer(action.seconds)
        is Action.BeatStart -> { MatrixController.log("beat:start ignored (WP-B9 not landed)"); ActionResult.Ok }
        is Action.BeatStop -> { MatrixController.log("beat:stop ignored (WP-B9 not landed)"); ActionResult.Ok }
        is Action.Design -> {
            // mirrors DesignDetailScreen's SET AS ALWAYS-ON
            Settings.setAodDesignId(ctx, action.name)
            AodGalleryWidget.update(ctx)
            runCatching {
                ctx.startService(Intent(ctx, com.jero009.openglyph.aod.AodGalleryToyService::class.java)
                    .setAction(com.jero009.openglyph.aod.AodGalleryToyService.ACTION_REFRESH))
            }
            ActionResult.Ok
        }
    }

    private fun torch(ctx: Context, on: Boolean): ActionResult {
        val cm = ctx.getSystemService(CameraManager::class.java)!!
        cm.setTorchMode(cm.cameraIdList.first(), on)
        torchOn = on
        return ActionResult.Ok
    }

    private fun dnd(ctx: Context, toggle: Boolean = false, on: Boolean = false): ActionResult {
        val nm = ctx.getSystemService(NotificationManager::class.java)!!
        if (!nm.isNotificationPolicyAccessGranted) return ActionResult.NeedsPolicyAccess
        val filter = when {
            toggle -> if (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL)
                NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
            on -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
            else -> NotificationManager.INTERRUPTION_FILTER_ALL
        }
        nm.setInterruptionFilter(filter)
        return ActionResult.Ok
    }

    private fun ringer(ctx: Context, pure: Int): ActionResult {
        val am = ctx.getSystemService(AudioManager::class.java)!!
        am.ringerMode = when (pure) {
            0 -> AudioManager.RINGER_MODE_NORMAL
            1 -> AudioManager.RINGER_MODE_VIBRATE
            else -> AudioManager.RINGER_MODE_SILENT
        }
        return ActionResult.Ok
    }

    private fun volume(ctx: Context, direction: Int): ActionResult {
        val am = ctx.getSystemService(AudioManager::class.java)!!
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return ActionResult.Ok
    }

    private fun media(ctx: Context, keyCode: Int): ActionResult {
        val msm = ctx.getSystemService(MediaSessionManager::class.java)!!
        // reuse the app's existing notification-listener grant (no second listener)
        val sessions = msm.getActiveSessions(ComponentName(ctx, DownloadListenerService::class.java))
        val down = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
        val up = KeyEvent(KeyEvent.ACTION_UP, keyCode)
        val sc = sessions.firstOrNull { it.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull()
        if (sc != null) {
            sc.dispatchMediaButtonEvent(down)
            sc.dispatchMediaButtonEvent(up)
        } else {
            // media-button KeyEvent fallback when no session is visible
            val am = ctx.getSystemService(AudioManager::class.java)!!
            am.dispatchMediaKeyEvent(down)
            am.dispatchMediaKeyEvent(up)
        }
        return ActionResult.Ok
    }

    private fun timer(seconds: Int): ActionResult {
        handler.removeCallbacks(endTimer)
        val startMs = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
        val n = MatrixController.matrixLength()
        AppMode.hold(TIMER_HOLD) {
            val elapsed = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L) - startMs
            if (Actions.timerExpired(elapsed, seconds)) null
            else compose(Actions.timerSecondsLeft(elapsed, seconds).toString(), PIXEL, n)
        }
        AppMode.render()
        handler.postDelayed(endTimer, seconds * 1000L)
        return ActionResult.Ok
    }
}
