package com.jero009.openglyph.status

import android.content.Context
import android.media.AudioManager
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid

/** Voice tool: a 5-bar meter while any app records audio. */
object VoiceMeter {
    private var held = false
    private var t = 0

    fun tick(ctx: Context) {
        if (!Settings.toolEnabled(ctx, StatusTools.VOICE)) {
            if (held) { held = false; AppMode.hold("voice", null) }
            return
        }
        val active = ctx.getSystemService(AudioManager::class.java)?.activeRecordingConfigurations?.isNotEmpty() == true
        if (active) {
            if (!held || !AppMode.hasHold("voice")) {
                held = true
                AppMode.hold("voice") { meter(t++) }
            }
        } else if (held) {
            held = false
            AppMode.hold("voice", null)
        }
    }
}

/** Five bars mirrored around the middle row, heights cycling deterministically with the tick. */
fun meter(t: Int, n: Int = 13): Frame {
    val g = Grid(n)
    val heights = intArrayOf(2, 4, 1, 5, 3)
    for (i in 0 until 5) {
        val h = heights[(((i + t) % 5) + 5) % 5]
        for (k in 1..h) { g.set(4 + i, 6 - k); g.set(4 + i, 6 + k) }
    }
    return g.frame()
}
