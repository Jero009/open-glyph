package com.jero009.openglyph.aod

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Messenger
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.designs.animationDelayMs
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.status.TriggerService
import com.nothing.ketchum.GlyphToy
import java.time.LocalDateTime

/**
 * The single Open Glyph Always-On toy: renders the selected design (Designs.all or a custom glyph)
 * on bind and on every EVENT_AOD. Never edits settings; the widget and the app UI do that.
 *
 * Runs on the process-wide MatrixController connection. The controller re-arms the session for
 * toy frames on every push, so the toy and the status tools (app frames) can share one process.
 */
class AodGalleryToyService : Service() {
    private var tick = 0
    private val handler = Handler(Looper.getMainLooper())
    private val animator = object : Runnable {
        override fun run() {
            // each tick re-reads the design, so switching designs changes the cadence without a restart:
            // animated custom glyphs step at their own frameDurMs (store v4: each frame its own
            // duration), built-ins stay at 1 fps.
            // While the status service is up it owns the process session in app mode (it composes
            // the AOD design itself); the toy only pushes when no tools are running.
            val delay = if (!TriggerService.RUNNING) { tick++; render() } else 1000L
            handler.postDelayed(this, delay)
        }
    }

    private val messenger = Messenger(Handler(Looper.getMainLooper()) { msg ->
        val data = msg.data?.getString(GlyphToy.MSG_GLYPH_TOY_DATA)
        MatrixController.log("toy msg what=${msg.what} data=$data")
        if (msg.what == GlyphToy.MSG_GLYPH_TOY && data == GlyphToy.EVENT_AOD && !TriggerService.RUNNING) { tick++; render() }
        true
    })

    override fun onBind(intent: Intent?): IBinder {
        MatrixController.log("AOD toy bound")
        handler.post(animator)   // animator yields per tick while the status service owns the session
        if (!TriggerService.RUNNING) MatrixController.connect(applicationContext) { render() }
        return messenger.binder
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_REFRESH && !TriggerService.RUNNING) { tick++; render() }
        return START_NOT_STICKY
    }

    override fun onUnbind(intent: Intent?): Boolean {
        MatrixController.log("AOD toy unbound")
        handler.removeCallbacks(animator)
        return false
    }

    /** Pushes the current design frame; returns the delay for the next animation step. */
    private fun render(): Long {
        val ctx = applicationContext
        val now = LocalDateTime.now()
        // Day/night schedule: the effective design re-resolves on every tick, so crossing the
        // night window boundary switches the design without a restart.
        val d = Designs.resolve(ctx, Settings.effectiveAodDesignId(ctx, now.hour * 60 + now.minute))
        if (d == null) { MatrixController.log("toy render: no design resolved"); return 1000L }
        val n = MatrixController.matrixLength()
        val f = d.render(n, tick, now)   // clocks use now, ambient/seasonal/custom use tick
        MatrixController.log("toy render id=${d.id} n=$n lit=${f.count { it > 0 }}")
        MatrixController.showToy(f)
        // the wait that just started covers the frame just pushed: its own v4 duration when the
        // design carries a per-frame list, the uniform delay otherwise
        return animationDelayMs(d, tick)
    }

    companion object { const val ACTION_REFRESH = "com.jero009.openglyph.aod.ACTION_REFRESH" }
}
