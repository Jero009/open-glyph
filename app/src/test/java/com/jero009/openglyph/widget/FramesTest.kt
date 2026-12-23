package com.jero009.openglyph.widget

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.clockTwoLine
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.matrix.sideOf
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * WP-A9 identity test: [referencePixels] is the OLD GlyphWidget.bitmap Canvas loop
 * transcribed 1:1 for the JVM (same per-cell colour rules and dot geometry; the Canvas
 * AA drawCircle is replaced by the agreed 8x8 supersampled coverage and source-over
 * blend). renderDots must be ARGB-identical to it on every pixel.
 */
class FramesTest {

    // ---- identity against the old loop ----

    @Test fun renderDots_isArgbIdenticalToTheOldCanvasLoop() {
        val frames = listOf("clock" to clockTwoLine(13, 10, 42), "sparse" to sparse(), "full" to full())
        for ((name, frame) in frames)
            for (dark in listOf(true, false))
                for (invert in listOf(true, false))
                    for (size in listOf(256, 97))
                        assertIdentical(name, frame, size, dark, invert)
    }

    private fun assertIdentical(name: String, frame: Frame, sizePx: Int, dark: Boolean, invert: Boolean) {
        val got = renderDots(frame, sizePx, widgetLook(dark, invert))
        val want = referencePixels(frame, sizePx, dark, invert)
        assertEquals("size", want.size, got.size)
        for (i in want.indices)
            if (want[i] != got[i]) {
                assertEquals("$name ${sizePx}px dark=$dark invert=$invert pixel ${i % sizePx},${i / sizePx}",
                    hex(want[i]), hex(got[i]))
                return
            }
    }

    /** The OLD GlyphWidget.bitmap, Canvas calls replaced by the per-pixel pipeline. */
    private fun referencePixels(frame: Frame, sizePx: Int, dark: Boolean, invert: Boolean): IntArray {
        val f = if (invert) com.jero009.openglyph.status.invert(frame) else frame
        val n = sideOf(frame)
        val cell = sizePx.toFloat() / n
        val bg = if (dark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        val out = IntArray(sizePx * sizePx)
        out.fill(bg)
        for (y in 0 until n) for (x in 0 until n) {
            if (!inCircle(n, x, y)) continue
            var v = f[y * n + x]
            val on = v > 0 || v < 0                 // < 0 is ARGB white
            if (v < 0) v = 255
            val color = when {
                !on -> if (dark) 0x14FFFFFF else 0x14000000
                dark -> rgb(v and 0xFF, v and 0xFF, v and 0xFF)
                else -> rgb(255 - (v and 0xFF), 255 - (v and 0xFF), 255 - (v and 0xFF))
            }
            blitCircle(out, sizePx, x * cell + cell / 2, y * cell + cell / 2, cell * 0.42f, color)
        }
        return out
    }

    private fun rgb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun blitCircle(out: IntArray, sizePx: Int, cx: Float, cy: Float, r: Float, color: Int) {
        val x0 = (cx - r).toInt().coerceIn(0, sizePx)
        val x1 = ((cx + r).toInt() + 1).coerceIn(0, sizePx)
        val y0 = (cy - r).toInt().coerceIn(0, sizePx)
        val y1 = ((cy + r).toInt() + 1).coerceIn(0, sizePx)
        for (py in y0 until y1) for (px in x0 until x1) {
            val cov = circleCoverage(px + 0.5f, py + 0.5f, cx, cy, r)
            if (cov == 0) continue
            out[py * sizePx + px] = blendOver(out[py * sizePx + px], color, cov)
        }
    }

    private fun circleCoverage(cx: Float, cy: Float, dotX: Float, dotY: Float, r: Float): Int {
        val r2 = r * r
        var hit = 0
        for (sy in 0 until 8) {
            val y = cy + (sy + 0.5f) / 8 - 0.5f
            for (sx in 0 until 8) {
                val x = cx + (sx + 0.5f) / 8 - 0.5f
                val dx = x - dotX
                val dy = y - dotY
                if (dx * dx + dy * dy <= r2) hit++
            }
        }
        return hit * 255 / 64
    }

    private fun blendOver(dst: Int, src: Int, cov: Int): Int {
        val sa = ((src ushr 24) * cov) / 255
        if (sa == 0) return dst
        val da = dst ushr 24
        val outA = sa + da * (255 - sa) / 255
        var out = outA shl 24
        for (shift in intArrayOf(16, 8, 0)) {
            val outP = ((src shr shift and 0xFF) * sa + (dst shr shift and 0xFF) * da / 255 * (255 - sa)) / 255
            out = out or ((outP * 255 / outA) shl shift)
        }
        return out
    }

    // ---- colour / alpha / style / invert / geometry cases ----

    /** One 1x1 grid cell rendered at 64px (dot centre 32,32, radius 26.88). */
    private fun dotPixel(frame: Frame, look: DotLook, x: Int = 31, y: Int = 31): Int =
        renderDots(frame, 64, look)[y * 64 + x]

    private fun darkLook(invert: Boolean = false, gap: Float = 0f, radius: Float = 0.42f) = DotLook(
        dotOn = 0xFFFFFFFF.toInt(), dotOff = 0x14FFFFFF, background = 0xFF000000.toInt(),
        offDotStyle = OffDotStyle.DIM, invert = invert, cornerRadiusFraction = radius, gapFraction = gap)

    private fun lightLook() = DotLook(
        dotOn = 0xFF000000.toInt(), dotOff = 0x14000000, background = 0xFFFFFFFF.toInt(),
        offDotStyle = OffDotStyle.DIM, invert = false, cornerRadiusFraction = 0.42f, gapFraction = 0f)

    @Test fun litDots_shadeByBrightness() {
        assertEquals("0xFF808080", hex(dotPixel(intArrayOf(128), darkLook())))
        assertEquals("0xFFFFFFFF", hex(dotPixel(intArrayOf(255), darkLook())))
        assertEquals("0xFF010101", hex(dotPixel(intArrayOf(1), darkLook())))
        assertEquals("0xFF7F7F7F", hex(dotPixel(intArrayOf(128), lightLook())))
        assertEquals("0xFF000000", hex(dotPixel(intArrayOf(255), lightLook())))
    }

    @Test fun argbWhiteMarker_isFullBrightness() {
        assertEquals("0xFFFFFFFF", hex(dotPixel(intArrayOf(-1), darkLook())))
        assertEquals("0xFF000000", hex(dotPixel(intArrayOf(-1), lightLook())))
    }

    @Test fun unlitDimDots_compositeOpaqueOverTheBackground() {
        assertEquals("0xFF141414", hex(dotPixel(intArrayOf(0), darkLook())))
        assertEquals("0xFFEBEBEB", hex(dotPixel(intArrayOf(0), lightLook())))
    }

    @Test fun offDotStyles_blackDimHidden() {
        val bg = 0xFF101010.toInt()
        fun look(style: OffDotStyle) = DotLook(
            dotOn = 0xFFFFFFFF.toInt(), dotOff = 0x14FFFFFF, background = bg,
            offDotStyle = style, invert = false, cornerRadiusFraction = 0.42f, gapFraction = 0f)
        assertEquals("0xFF222222", hex(dotPixel(intArrayOf(0), look(OffDotStyle.DIM))))
        assertEquals("0xFF000000", hex(dotPixel(intArrayOf(0), look(OffDotStyle.BLACK))))
        assertEquals("0xFF101010", hex(dotPixel(intArrayOf(0), look(OffDotStyle.HIDDEN))))
        assertEquals("lit dots still drawn when hidden",
            "0xFFFFFFFF", hex(dotPixel(intArrayOf(255), look(OffDotStyle.HIDDEN))))
    }

    @Test fun invert_flipsLitAndBackgroundDots() {
        assertEquals("lit 100 -> 155", "0xFF9B9B9B", hex(dotPixel(intArrayOf(100), darkLook(invert = true))))
        assertEquals("background disc lights at 60", "0xFF3C3C3C", hex(dotPixel(intArrayOf(0), darkLook(invert = true))))
        assertEquals("no invert keeps 100", "0xFF646464", hex(dotPixel(intArrayOf(100), darkLook())))
    }

    @Test fun dotsOutsideTheRoundWindow_stayBackground() {
        val px = renderDots(sparse(), 256, darkLook())
        val bg = "0xFF000000"
        assertEquals("corner cell 0,0 pixel", bg, hex(px[9 * 256 + 9]))
        assertEquals("corner cell 12,12 pixel", bg, hex(px[255 * 256 + 255]))
        for (x in 0 until 256) assertEquals("bitmap top row", bg, hex(px[x]))
        for (x in 0 until 256) assertEquals("bitmap bottom row", bg, hex(px[255 * 256 + x]))
    }

    @Test fun gapFraction_shrinksDots() {
        // Pixel 8,31 (distance 23.5 from the dot centre) is fully inside the gap-0 dot
        // and fully outside the gap-0.1 dot (radius 21.50).
        assertEquals("gap 0 draws the dot", "0xFFFFFFFF", hex(dotPixel(intArrayOf(255), darkLook(), x = 8)))
        assertEquals("gap 0.1 leaves background", "0xFF000000",
            hex(dotPixel(intArrayOf(255), darkLook(gap = 0.1f), x = 8)))
    }

    @Test fun cornerRadiusFraction_scalesDots() {
        assertEquals("0.42 covers pixel 8,31", "0xFFFFFFFF", hex(dotPixel(intArrayOf(255), darkLook(radius = 0.42f), x = 8)))
        assertEquals("0.35 leaves pixel 8,31 background", "0xFF000000",
            hex(dotPixel(intArrayOf(255), darkLook(radius = 0.35f), x = 8)))
    }

    // ---- fixtures ----

    /** Clock-ish, sparse (mixed brightness + ARGB marker + lit corner cells) and full frames. */
    private fun sparse(): Frame = IntArray(13 * 13).also {
        it[6 * 13 + 6] = 255      // centre
        it[3 * 13 + 4] = 100      // mid brightness
        it[9 * 13 + 9] = 1        // barely lit
        it[5 * 13 + 8] = -1       // ARGB-white marker
        it[0] = 255               // outside the round window
        it[12 * 13 + 12] = 255    // opposite corner, also outside
    }

    private fun full(): Frame = IntArray(13 * 13) { 255 }

    /** The widget's own look mapping, spelled out here as the frozen contract. */
    private fun widgetLook(dark: Boolean, invert: Boolean): DotLook = if (dark) DotLook(
        dotOn = 0xFFFFFFFF.toInt(), dotOff = 0x14FFFFFF, background = 0xFF000000.toInt(),
        offDotStyle = OffDotStyle.DIM, invert = invert, cornerRadiusFraction = 0.42f, gapFraction = 0f)
    else DotLook(
        dotOn = 0xFF000000.toInt(), dotOff = 0x14000000, background = 0xFFFFFFFF.toInt(),
        offDotStyle = OffDotStyle.DIM, invert = invert, cornerRadiusFraction = 0.42f, gapFraction = 0f)

    private fun hex(v: Int): String = "0x%08X".format(v)
}
