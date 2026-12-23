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
