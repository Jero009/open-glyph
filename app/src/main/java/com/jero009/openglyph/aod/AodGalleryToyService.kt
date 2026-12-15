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
 */
class AodGalleryToyService : Service() {
    private var gmm: GlyphMatrixManager? = null

    private val messenger = Messenger(Handler(Looper.getMainLooper()) { msg ->
        if (msg.what == GlyphToy.MSG_GLYPH_TOY && msg.data?.getString(GlyphToy.MSG_GLYPH_TOY_DATA) == GlyphToy.EVENT_AOD) render()
        true
    })

    override fun onBind(intent: Intent?): IBinder {
        MatrixController.log("AOD toy bound")
        val dev = MatrixController.device()
        gmm = GlyphMatrixManager.getInstance(applicationContext)?.also { m ->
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
        gmm?.turnOff()
        gmm?.unInit()
        gmm = null
        return false
    }

    private fun render() {
        val ctx = applicationContext
        val d = Designs.resolve(ctx, Settings.aodDesignId(ctx)) ?: return
        val c = Calendar.getInstance()
        val f = d.render(MatrixController.matrixLength(), c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE), LocalDateTime.now())
        runCatching { gmm?.setMatrixFrame(f) }.onFailure { MatrixController.log("setMatrixFrame failed: $it") }
    }

    companion object { const val ACTION_REFRESH = "com.jero009.openglyph.aod.ACTION_REFRESH" }
}
