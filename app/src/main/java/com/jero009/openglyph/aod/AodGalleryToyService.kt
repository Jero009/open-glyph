package com.jero009.openglyph.aod

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Messenger
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.matrix.MatrixController
import com.nothing.ketchum.GlyphToy
import java.time.LocalDateTime
import java.util.Calendar

/**
 * The single Open Glyph Always-On toy: renders the selected design (Designs.all or a custom glyph)
 * on bind and on every EVENT_AOD. Never edits settings; the widget and the app UI do that.
 *
 * Uses the process-wide MatrixController connection (one GlyphMatrixManager per app): a second
 * init/register here clobbers the connection the status service and the app screen hold, and the
 * SDK's last-init-wins behaviour leaves every frame push dead.
 */
class AodGalleryToyService : Service() {
    private val messenger = Messenger(Handler(Looper.getMainLooper()) { msg ->
        val data = msg.data?.getString(GlyphToy.MSG_GLYPH_TOY_DATA)
        MatrixController.log("toy msg what=${msg.what} data=$data")
        if (msg.what == GlyphToy.MSG_GLYPH_TOY && data == GlyphToy.EVENT_AOD) render()
        true
    })

    override fun onBind(intent: Intent?): IBinder {
        MatrixController.log("AOD toy bound")
        MatrixController.connect(applicationContext) { render() }
        return messenger.binder
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_REFRESH) MatrixController.connect(applicationContext) { render() }
        return START_NOT_STICKY
    }

    override fun onUnbind(intent: Intent?): Boolean {
        // No turnOff()/unInit(): the manager is shared with the app and the status service.
        MatrixController.log("AOD toy unbound")
        return false
    }

    private fun render() {
        val ctx = applicationContext
        val d = Designs.resolve(ctx, Settings.aodDesignId(ctx))
        if (d == null) { MatrixController.log("toy render: no design resolved"); return }
        val n = MatrixController.matrixLength()
        val c = Calendar.getInstance()
        val f = d.render(n, c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE), LocalDateTime.now())
        MatrixController.log("toy render id=${d.id} n=$n lit=${f.count { it > 0 }}")
        MatrixController.showToy(f)
    }

    companion object { const val ACTION_REFRESH = "com.jero009.openglyph.aod.ACTION_REFRESH" }
}
