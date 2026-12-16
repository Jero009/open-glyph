package com.jero009.openglyph.aod

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Messenger
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.MatrixController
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
            // ambient designs animate at 1 fps; yield while a tool owns the matrix
            if (!AppMode.holdsActive()) { tick++; render() }
            handler.postDelayed(this, 1000)
        }
    }

    private val messenger = Messenger(Handler(Looper.getMainLooper()) { msg ->
        val data = msg.data?.getString(GlyphToy.MSG_GLYPH_TOY_DATA)
        MatrixController.log("toy msg what=${msg.what} data=$data")
        if (msg.what == GlyphToy.MSG_GLYPH_TOY && data == GlyphToy.EVENT_AOD) { tick++; render() }
        true
    })

    override fun onBind(intent: Intent?): IBinder {
        MatrixController.log("AOD toy bound")
        handler.post(animator)
        MatrixController.connect(applicationContext) { render() }
        return messenger.binder
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_REFRESH) { tick++; render() }
        return START_NOT_STICKY
    }

    override fun onUnbind(intent: Intent?): Boolean {
        MatrixController.log("AOD toy unbound")
        handler.removeCallbacks(animator)
        return false
    }

    private fun render() {
        val ctx = applicationContext
        val d = Designs.resolve(ctx, Settings.aodDesignId(ctx))
        if (d == null) { MatrixController.log("toy render: no design resolved"); return }
        val n = MatrixController.matrixLength()
        val f = d.render(n, tick, LocalDateTime.now())   // clocks use now, ambient/seasonal use tick
        MatrixController.log("toy render id=${d.id} n=$n lit=${f.count { it > 0 }}")
        MatrixController.showToy(f)
    }

    companion object { const val ACTION_REFRESH = "com.jero009.openglyph.aod.ACTION_REFRESH" }
}
