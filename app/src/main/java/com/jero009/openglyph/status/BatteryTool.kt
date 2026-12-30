package com.jero009.openglyph.status

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.shizuku.ShizukuTool
import java.util.Locale
import kotlin.math.abs

/** Battery tool: percent flash on charge start, wattage hold while charging, battery_low flash per 5% drop below 15. */
object BatteryTool {
    private var charging = false
    private var lastLevel = 100
    private var pinTicks = 0   // charging ticks since the last Charging-meter pin (re-assert every 30)
    private var plugAtMs = 0L  // elapsedRealtime of the last plug-in: the wattage readout window anchor

    fun tick(ctx: Context) {
        if (!Settings.toolEnabled(ctx, StatusTools.BATTERY)) {
            if (charging) { charging = false; AppMode.hold("battery", null) }
            ChargeShake.stop(ctx)   // the shake sensor is a battery-tool feature: disarmed with it
            return
        }
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val intent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val cap = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: Int.MIN_VALUE
        val level = if (cap in 1..100) cap else lastLevel
        if (cap in 1..100) {
            if (charging && level <= 15 && Settings.toolEnabled(ctx, StatusTools.TRIGGERS) && level / 5 < lastLevel / 5)
                AppMode.flash(TriggerIcons.frame("battery_low"), 1500)
            lastLevel = level
        }
        val nowCharging = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING
        // 2.6.1: charging transitions re-arm the push path - the system plug/unplug animations can
        // tear the SDK session down BETWEEN our pushes; without this the dedupe cache believes the
        // last frame is still on the matrix, skips every push (no failure -> no self-heal) and the
        // glyph goes dark with the AOD flashing back once before it (Jernej's unplug report).
        // MUST run before `charging = nowCharging`: the comparison needs the PREVIOUS state.
        if (nowCharging != charging) {
            MatrixController.resetHealBudget()   // new transition = fresh self-heal budget
            Thread { MatrixController.rebuildAppSession() }.start()   // zombie sessions need a rebuild, not a push
        }
        // v2.6.1: plug-in playback is switchable - off = the charging pack answers the shake only.
        // audit Task 2: the pack/percent flash fires ONLY when the Triggers charging row does
        // not own the plug-in moment (plugInOwner == PACK_OR_PERCENT).
        if (nowCharging && !charging &&
            plugInOwner(Settings.toolEnabled(ctx, StatusTools.TRIGGERS), Settings.plugFlashEnabled(ctx)) == PlugInOwner.PACK_OR_PERCENT &&
            percentFlashAllowed(AppMode.flashBusy())) {
            // v2.6.1: the charging pack owns the plug-in moment - pack glyph (or loop) for the
            // bucket, the plain percent number only when the slot is empty
            val now = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
            if (!ChargeShake.playPackGlyph(ctx, level, now, charging = true)) AppMode.flash(percentFrame(level), 2000)
        }
        charging = nowCharging
        // the shake sensor runs while the tool is on, charging or not; the wake lock follows the cable
        ChargeShake.sync(ctx, charging)
        // the Charging meter pin is re-asserted on plug-in and every 30 s while charging: Nothing
        // keeps re-enabling it, and this flips it back through Shizuku (background - shell round trip)
        if (charging && Settings.chargingMeterPin(ctx)) {
            pinTicks++
            if (pinTicks == 1 || pinTicks % 30 == 0) Thread { ShizukuTool.pinChargingAnimationsOff() }.start()
        } else pinTicks = 0
        val uA = bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Long.MIN_VALUE
        val mV = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)?.toLong() ?: Long.MIN_VALUE
        // 2.6.1: the wattage readout is a TIMED post-plug-in readout, not a full-charge hold - a
        // continuous hold starved the AOD design for the whole charging session (Jernej: "fix the
        // aod disappearing when charging"). ~5 s after plug-in the design takes the matrix back.
        if (nowCharging && !charging) plugAtMs = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
        val showWatts = charging && Settings.wattageEnabled(ctx) &&
            runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L) - plugAtMs < WATTAGE_SHOW_MS
        if (!showWatts) AppMode.hold("battery", null)
        else if (uA != Long.MIN_VALUE && mV > 0)
            AppMode.hold("battery") { wattageFrame(abs(mV) * abs(uA) / 1.0e9, (uA / 1000).toInt()) }
    }
}

/** How long the wattage readout holds the matrix after plug-in before the AOD design resumes. */
const val WATTAGE_SHOW_MS = 5000L

/** Sweep: ownership of the plug-in moment. Plugging the charger fires the charging trigger's
 *  icon flash AND the battery tool's percent flash; when both landed the later one ate the
 *  whole window and the charging icon never showed. Pure rule (JVM tested): the battery
 *  percent flash only fires when the flash slot is free - the event flash wins, and the
 *  wattage hold resumes after it ends (re-registered by the next tick while charging). */
internal fun percentFlashAllowed(flashBusy: Boolean): Boolean = !flashBusy

/** Two 3x5 digits, centred ("100" spans 11 columns, centred at x=1). */
fun percentFrame(percent: Int, n: Int = 13): Frame =
    Grid(n).apply {
        val p = percent.coerceIn(0, 100)
        if (p >= 100) text("100", (n - 11) / 2, (n - 5) / 2)
        else text(String.format(Locale.US, "%02d", p), (n - 7) / 2, (n - 5) / 2)
    }.frame()

/** Watts centred on top (one decimal below 10, none above so it always fits), mA (or A) centred below, arrow dot for direction. */
fun wattageFrame(watts: Double, mA: Int, n: Int = 13): Frame {
    val g = Grid(n)
    val w = String.format(Locale.US, if (watts >= 10) "%.0f" else "%.1f", watts)
    g.text(w, (n - widthOf(w)) / 2, 1)
    val a = if (abs(mA) >= 1000) String.format(Locale.US, "%.1fA", abs(mA) / 1000.0) else abs(mA).toString()
    g.text(a, (n - widthOf(a)) / 2, 7)
    g.set(n / 2, if (mA >= 0) 6 else 12)
    return g.frame()
}

private fun widthOf(s: String) = s.sumOf { if (it == '.') 1 else 3 }

private fun drawW(g: Grid, x0: Int, y0: Int) {
    for (r in 0 until 5) for (c in 0 until 3) if ("101101101101111"[r * 3 + c] == '1') g.set(x0 + c, y0 + r)
}
