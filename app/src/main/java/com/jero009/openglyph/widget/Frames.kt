package com.jero009.openglyph.widget

import android.graphics.Bitmap
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.matrix.sideOf

/** How unlit in-circle dots are drawn: solid black, faint [DotLook.dotOff], or not at all. */
enum class OffDotStyle { BLACK, DIM, HIDDEN }

/**
 * The look of a rendered frame.
 * [dotOn]/[dotOff]/[background] are ARGB colours; lit dots are shaded from the background
 * toward [dotOn] by the cell's brightness, unlit dots follow [offDotStyle].
 * Dots are circles of radius cell * [cornerRadiusFraction], inset by [gapFraction] per cell.
 */
data class DotLook(
    val dotOn: Int,
    val dotOff: Int,
    val background: Int,
    val offDotStyle: OffDotStyle,
    val invert: Boolean,
    val cornerRadiusFraction: Float,
    val gapFraction: Float,
)

private const val SS = 8   // supersamples per pixel axis for circle coverage

/**
 * Renders [frame] (n*n brightness values, 0 = off, < 0 = ARGB-white marker) into
 * [sizePx] * [sizePx] ARGB pixels. Pure geometry, no android.graphics, JVM tested.
 */
fun renderDots(frame: Frame, sizePx: Int, look: DotLook): IntArray {
    val n = sideOf(frame)
    if (n <= 0 || sizePx <= 0) return IntArray(0)
    val f = if (look.invert) com.jero009.openglyph.status.invert(frame) else frame
    val cell = sizePx.toFloat() / n
    val px = IntArray(sizePx * sizePx)
    px.fill(look.background)

    // Per-cell dot colour; cells left at `background` draw nothing (outside the round
    // window, or unlit with OffDotStyle.HIDDEN). Same per-cell rules as the old
    // GlyphWidget.bitmap Canvas loop.
    val cellColor = IntArray(n * n)
    cellColor.fill(look.background)
    for (y in 0 until n) for (x in 0 until n) {
        if (!inCircle(n, x, y)) continue
        var v = f[y * n + x]
        val on = v > 0 || v < 0                 // < 0 is ARGB white
        if (v < 0) v = 255
        cellColor[y * n + x] = when {
            !on -> when (look.offDotStyle) {
                OffDotStyle.DIM -> look.dotOff
                OffDotStyle.BLACK -> 0xFF000000.toInt()
                OffDotStyle.HIDDEN -> look.background
            }
            else -> shade(look.background, look.dotOn, v and 0xFF)
        }
    }

    val r = cell * look.cornerRadiusFraction * (1f - 2f * look.gapFraction)
    if (r <= 0f) return px
    for (py in 0 until sizePx) {
        val row = ((py + 0.5f) / cell).toInt()
        for (x in 0 until sizePx) {
            val col = ((x + 0.5f) / cell).toInt()
            if (row >= n || col >= n) continue
            val color = cellColor[row * n + col]
            if (color == look.background) continue
            val cov = coverage(x + 0.5f, py + 0.5f, col * cell + cell / 2f, row * cell + cell / 2f, r)
            if (cov == 0) continue
            px[py * sizePx + x] = over(px[py * sizePx + x], color, cov)
        }
    }
    return px
}

/** Wraps ARGB pixels into a square bitmap. The only android.graphics touch in the pipeline. */
fun toBitmap(px: IntArray, sizePx: Int): Bitmap =
    Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).also {
        it.setPixels(px, 0, sizePx, 0, 0, sizePx, sizePx)
    }

/** Lit dot colour: [dotOn] mixed from [bg] by brightness v/255, per channel, integer exact. */
private fun shade(bg: Int, dotOn: Int, v: Int): Int {
    var out = 0
    for (shift in intArrayOf(24, 16, 8, 0)) {
        val b = (bg shr shift) and 0xFF
        val d = (dotOn shr shift) and 0xFF
        out = out or ((b + (d - b) * v / 255) shl shift)
    }
    return out
}

/** Source-over compositing of [src] over [dst] with pixel coverage cov/255, straight alpha. */
private fun over(dst: Int, src: Int, cov: Int): Int {
    val sa = ((src ushr 24) * cov) / 255
    if (sa == 0) return dst
    val da = dst ushr 24
    val outA = sa + da * (255 - sa) / 255
    var out = outA shl 24
    for (shift in intArrayOf(16, 8, 0)) {
        val s = (src shr shift) and 0xFF
        val d = (dst shr shift) and 0xFF
        val outP = (s * sa + d * da / 255 * (255 - sa)) / 255
        out = out or ((outP * 255 / outA) shl shift)
    }
    return out
}

/** Fraction of the pixel at (cx, cy) inside the circle, scaled 0..255, SS x SS supersampled. */
private fun coverage(cx: Float, cy: Float, dotX: Float, dotY: Float, r: Float): Int {
    val r2 = r * r
    var hit = 0
    for (sy in 0 until SS) {
        val y = cy + (sy + 0.5f) / SS - 0.5f
        for (sx in 0 until SS) {
            val x = cx + (sx + 0.5f) / SS - 0.5f
            val dx = x - dotX
            val dy = y - dotY
            if (dx * dx + dy * dy <= r2) hit++
        }
    }
    return hit * 255 / (SS * SS)
}

// wp:b11-widgets
// WP-B11 art-widget looks: pure option layer over the A9 renderer (no android.graphics).
// Defaults reproduce the pre-B11 2x2 render exactly (white LEDs, 0x14FFFFFF off dots,
// DIM off style, opaque black background, 0.42 corner, invert off, identity brightness).
// SignalRed accent matches the app's #D71921 token (B10 shelf's SHELF_RED).

/** The single app accent as ARGB - LED "accent" colour mode. */
const val B11_ACCENT = 0xFFD71921.toInt()

/** LED colour modes for the art widget. */
enum class LedColorMode { WHITE, BLACK, ACCENT, CUSTOM }

/** Corner roundness ticks (discrete 0..3): 0.30 / 0.34 / 0.38 / 0.42. Tick 3 = today's render. */
fun cornerFraction(tick: Int): Float = (0.30f + 0.04f * tick.coerceIn(0, 3))

/**
 * The art widget's look options. Stored per widget instance; [WidgetLooks] defaults are
 * byte-identical to the legacy 2x2 render so existing instances keep their look.
 */
data class WidgetLooks(
    val ledMode: LedColorMode = LedColorMode.WHITE,
    val customLed: Int = 0xFFFFFFFF.toInt(),
    val offStyle: OffDotStyle = OffDotStyle.DIM,
    val background: Int = 0xFF000000.toInt(),   // RGB (alpha comes from [bgAlpha])
    val bgAlpha: Int = 0xFF,                    // 0..255
    val cornerTick: Int = 3,
    val invert: Boolean = false,
    val brightnessMin: Int = 0,                 // percent 0..100
    val brightnessMax: Int = 100,               // percent 0..100, >= min
)

/** Maps the option set onto the A9 [DotLook]. Pure. */
fun looksToDotLook(looks: WidgetLooks): DotLook {
    val dotOn = when (looks.ledMode) {
        LedColorMode.WHITE -> 0xFFFFFFFF.toInt()
        LedColorMode.BLACK -> 0xFF000000.toInt()
        LedColorMode.ACCENT -> B11_ACCENT
        LedColorMode.CUSTOM -> looks.customLed
    }
    return DotLook(
        dotOn = dotOn,
        dotOff = if (looks.offStyle == OffDotStyle.DIM) 0x14FFFFFF else 0,
        background = ((looks.bgAlpha.coerceIn(0, 255)) shl 24) or (looks.background and 0xFFFFFF),
        offDotStyle = looks.offStyle,
        invert = looks.invert,
        cornerRadiusFraction = cornerFraction(looks.cornerTick),
        gapFraction = 0f,
    )
}

/**
 * Brightness range: authored 0..255 values land inside [minPct]..[maxPct] percent of full.
 * 0 stays 0 (an off LED never lights); 0..100 is the identity (backward-compat default).
 * Hostile inputs clamp; negatives/near-255 marker values (v < 0 is an ARGB marker) pass through.
 */
fun applyBrightnessRange(frame: Frame, minPct: Int, maxPct: Int): Frame {
    val min = minPct.coerceIn(0, 100)
    val max = maxPct.coerceIn(min, 100)
    if (min == 0 && max == 100) return frame
    return Frame(frame.size) { v ->
        val a = frame[v]
        if (a <= 0) a
        else {
            val lo = min * 255 / 100
            val hi = max * 255 / 100
            lo + (hi - lo) * (a and 0xFF) / 255
        }
    }
}

/** Full widget pixel render: brightness range, then the A9 dot pipeline. Pure. */
fun renderWidgetPixels(frame: Frame, sizePx: Int, looks: WidgetLooks): IntArray =
    renderDots(applyBrightnessRange(frame, looks.brightnessMin, looks.brightnessMax), sizePx, looksToDotLook(looks))
// /wp:b11-widgets
