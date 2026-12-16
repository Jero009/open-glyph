package com.jero009.openglyph.aod

import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Messenger
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.matrix.MatrixController
import com.nothing.ketchum.GlyphMatrixManager
import com.nothing.ketchum.GlyphToy
import java.time.LocalDateTime
import java.util.Calendar

/**
 * The single Open Glyph Always-On toy: renders the selected design (Designs.all or a custom glyph)
 * on bind and on every EVENT_AOD. Never edits settings; the widget and the app UI do that.
 *
 * Owns its OWN GlyphMatrixManager instance (fresh init + register per bind, unInit on unbind) -
 * the v0.1 pattern proven to coexist with the status service. The toy session and the app-mode
 * session must not share one manager: while the AOD toy is bound, frames pushed through an
 * app-mode session are suppressed by Nothing's system, and vice versa.
 */
class AodGalleryToyService : Service() {
    private var toy: GlyphMatrixManager? = null

    private val messenger = Messenger(Handler(Looper.getMainLooper()) { msg ->
        val data = msg.data?.getString(GlyphToy.MSG_GLYPH_TOY_DATA)
        MatrixController.log("toy msg what=${msg.what} data=$data")
        if (msg.what == GlyphToy.MSG_GLYPH_TOY && data == GlyphToy.EVENT_AOD) render()
        true
    })

    override fun onBind(intent: Intent?): IBinder {
        MatrixController.log("AOD toy bound")
        val dev = MatrixController.device()
        toy = GlyphMatrixManager.getInstance(applicationContext)?.also { m ->
            m.init(object : GlyphMatrixManager.Callback {
                override fun onServiceConnected(name: ComponentName) {
                    MatrixController.log("AOD toy register($dev)=${dev?.let { m.register(it) }}")
                    render()
                }
                override fun onServiceDisconnected(name: ComponentName) {}
            })
        }
        return messenger.binder
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_REFRESH) render()
        return START_NOT_STICKY
    }

    override fun onUnbind(intent: Intent?): Boolean {
        MatrixController.log("AOD toy unbound")
        toy?.turnOff()
        toy?.unInit()
        toy = null
        return false
    }

    private fun render() {
        val ctx = applicationContext
        val d = Designs.resolve(ctx, Settings.aodDesignId(ctx))
        if (d == null) { MatrixController.log("toy render: no design resolved"); return }
        val n = MatrixController.matrixLength()
        val c = Calendar.getInstance()
        val f = d.render(n, c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE), LocalDateTime.now())
        MatrixController.log("toy render id=${d.id} n=$n lit=${f.count { it > 0 }} toy=${toy != null}")
        MatrixController.live.value = f   // gallery LIVE mirror
        runCatching { toy?.setMatrixFrame(f) }
            .onSuccess { MatrixController.log("toy setMatrixFrame ok") }
            .onFailure { MatrixController.log("toy setMatrixFrame failed: $it") }
    }

    companion object { const val ACTION_REFRESH = "com.jero009.openglyph.aod.ACTION_REFRESH" }
}
