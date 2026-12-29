package com.jero009.openglyph.import

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.inCircle

/**
 * WP-B12 EMOJI IMPORT: render one emoji (or any short text glyph) to a bitmap, downsample to
 * the matrix and tone-map (threshold / dither). LOCAL-ONLY, pure tone path shared with
 * [VideoImport]; the bitmap render is device-only.
 */
object EmojiImport {

    const val MIN_THRESHOLD_PCT = 1
    const val MAX_THRESHOLD_PCT = 100

    /**
     * Device-only: renders [emoji] centred into a square bitmap, then luminance ->
     * 13x13 frame via the shared tone mapping. Returns empty when nothing rendered.
     */
    fun decodeFrame(emoji: String, thresholdPct: Int, dither: Boolean): List<Frame> {
        val text = emoji.trim()
        if (text.isEmpty()) return emptyList()
        val side = 128
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(android.graphics.Color.BLACK)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = side * 0.8f
            textAlign = Paint.Align.CENTER
        }
        // Shrink to fit: very wide emoji sequences overflow at the initial size.
        val w = paint.measureText(text)
        if (w > side * 0.95f) paint.textSize *= side * 0.95f / w
        val fm = paint.fontMetrics
        val baseline = side / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(text, side / 2f, baseline, paint)
        val px = IntArray(side * side)
        bmp.getPixels(px, 0, side, 0, 0, side, side)
        bmp.recycle()
        val lum = GifImport.areaAverageDownsample(px, side, side)
        return listOf(Frame(lum.size) { i ->
            if (inCircle(13, i % 13, i / 13)) VideoImport.toneMap(lum[i], thresholdPct, dither, i % 13, i / 13) else 0
        })
    }
}
