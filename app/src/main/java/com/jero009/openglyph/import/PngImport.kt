package com.jero009.openglyph.import

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.matrix.inCircle

/** Turns an imported PNG into a 13x13 glyph frame: centre-crop, bilinear downscale, 50% threshold, round clip. */
object PngImport {
    fun fromUri(ctx: Context, uri: Uri, n: Int = 13): Frame? = runCatching {
        val res = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        res.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, n) }
        val bmp = res.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        if (bmp.width <= 0 || bmp.height <= 0) return null
        val side = minOf(bmp.width, bmp.height)
        if (side <= 0) return null
        val square = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
        val small = Bitmap.createScaledBitmap(square, n, n, true)   // bilinear filtering
        val px = IntArray(n * n)
        small.getPixels(px, 0, n, 0, 0, n, n)
        threshold(px, n)
    }.getOrNull()

    /** Largest power-of-two sample size whose decoded pixel area stays within n*n*64 (bounds extreme aspect ratios and huge files). */
    fun sampleSize(w: Int, h: Int, n: Int = 13): Int {
        var s = 1
        while (w.toLong() * h / (s.toLong() * s) > n.toLong() * n * 64) s *= 2
        return s
    }

    /** Pure part: ARGB pixels (n*n, row-major) to a frame — luminance threshold at 50%, clipped to the circle. JVM tested. */
    fun threshold(px: IntArray, n: Int = 13): Frame {
        val g = Grid(n)
        for (i in 0 until n * n) {
            val p = px[i]
            val a = (p ushr 24) and 0xFF
            val lum = ((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
            if (a > 127 && lum > 127) g.set(i % n, i / n, WHITE)
        }
        return g.frame()
    }
}
