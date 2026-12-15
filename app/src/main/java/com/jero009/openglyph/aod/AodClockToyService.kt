package com.jero009.openglyph.aod

import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Messenger
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.matrix.clockTwoLine
import com.nothing.ketchum.GlyphMatrixManager
import com.nothing.ketchum.GlyphToy
import java.util.Calendar

/**
 * The single Open Glyph Always-On toy. The system binds it when the user picks it under
 * Settings > Glyph Interface > Flip to Glyph > Always-on Glyph Toy, then sends EVENT_AOD once a minute.
 */
class AodClockToyService : Service() {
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

    override fun onUnbind(intent: Intent?): Boolean {
        MatrixController.log("AOD toy unbound")
        gmm?.turnOff()
        gmm?.unInit()
        gmm = null
        return false
    }

    private fun render() {
        val c = Calendar.getInstance()
        val f = clockTwoLine(MatrixController.matrixLength(), c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
        runCatching { gmm?.setMatrixFrame(f) }.onFailure { MatrixController.log("setMatrixFrame failed: $it") }
    }
}
