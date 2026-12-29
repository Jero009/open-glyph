package com.jero009.openglyph.aod

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Messenger
// wp:a8-floor
import android.content.Context
import android.os.BatteryManager
import com.jero009.openglyph.matrix.cleared
// /wp:a8-floor
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.designs.animationDelayMs
import com.jero009.openglyph.matrix.MatrixController
// wp:b10-presets
import com.jero009.openglyph.presets.BatteryFrame
// /wp:b10-presets
import com.jero009.openglyph.status.TriggerService
import com.nothing.ketchum.GlyphToy
import java.time.LocalDateTime

// wp:b5core-gestures (C2-9: ONE line - the gesture engine arms while the toy has the matrix)
@Volatile var toyActive = false
// /wp:b5core-gestures

/**
 * The single Open Glyph Always-On toy: renders the selected design (Designs.all or a custom glyph)
 * on bind and on every EVENT_AOD. Never edits settings; the widget and the app UI do that.
 *
 * Runs on the process-wide MatrixController connection. The controller re-arms the session for
 * toy frames on every push, so the toy and the status tools (app frames) can share one process.
 */
class AodGalleryToyService : Service() {
    private var tick = 0
    // wp:a8-floor
    private var floorTripped = false   // edge flag: the battery-floor trip/recovery logs fire once per transition
    // /wp:a8-floor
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
        // wp:a8-floor
        // WP-A8 battery floor: while the battery capacity is below the configured floor the toy
        // renders nothing (all-dark frame, the toy turn-off push) until the level recovers.
        // Re-checked every tick via the 1000 ms cadence below. Runs only in toy mode - render()
        // is never reached while a tool owns the session - so app-mode holds are never darkened.
        // An unknown capacity (read threw, or outside 1..100 like BatteryTool's validity guard)
        // never trips. Logs fire on the edges only: one line on trip, one on recovery.
        val floor = Settings.aodBatteryFloor(ctx)
        val capacity = runCatching {
            (ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager)
                ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: Int.MIN_VALUE
        }.getOrDefault(Int.MIN_VALUE)
        val forcedOff = capacity in 1..100 && aodForcedOff(floor, capacity)
        if (forcedOff && !floorTripped) MatrixController.log("aod floor trip: capacity=$capacity floor=$floor")
        if (!forcedOff && floorTripped) MatrixController.log("aod floor recovered: capacity=$capacity floor=$floor")
        floorTripped = forcedOff
        if (forcedOff) {
            MatrixController.showToy(cleared(MatrixController.matrixLength()))
            return 1000L
        }
        // wp:b10-presets: the BATTERY live design reads this process-wide cache (the render
        // lambda has no Context), refreshed on every toy tick - same capacity read as above.
        if (capacity in 1..100) BatteryFrame.cachedPercent = capacity
        // /wp:b10-presets
        // /wp:a8-floor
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
