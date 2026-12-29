package com.jero009.openglyph.import

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.inCircle

/**
 * WP-B12 VIDEO IMPORT: sample a video with [MediaMetadataRetriever], resample to the chosen
 * frame count and map tones (threshold / ordered dither). LOCAL-ONLY: everything happens
 * on-device from the picked Uri, nothing is uploaded, no INTERNET permission.
 *
 * Pure halves ([resampleLuminance], [toneMap], [bayer4]) are JVM-testable; the retriever
 * path runs on device only (never on the JVM test classpath).
 */
object VideoImport {

    /** Frame-count slider range (the mockup's FRAMES slider 1..60, capped by the editor store). */
    const val MIN_FRAMES = 1
    const val MAX_FRAMES = 24

    /** Threshold slider range in percent. */
    const val MIN_THRESHOLD_PCT = 1
    const val MAX_THRESHOLD_PCT = 100

    /** Pure: pick [count] evenly spaced frames out of the sampled source (nearest index). */
    fun resampleLuminance(src: List<IntArray>, count: Int): List<IntArray> {
        if (src.isEmpty() || count <= 0) return emptyList()
        if (src.size == count || count >= src.size) return src.take(count)
        return (0 until count).map { k -> src[k * src.size / count] }
    }

    /** Pure: the 4x4 ordered (Bayer) threshold matrix, 0..15. */
    fun bayer4(x: Int, y: Int): Int {
        val m = intArrayOf(
             0,  8,  2, 10,
            12,  4, 14,  6,
             3, 11,  1,  9,
            15,  7, 13,  5)
        return m[(y % 4) * 4 + (x % 4)]
    }

    /**
     * Pure: one luminance 0..255 -> LED brightness 0..255.
     * THRESHOLD: hard cut at thresholdPct%. DITHER: 4x4 ordered dither - the pixel compares
     * against a per-cell threshold spread across [thresholdPct]% +- 8 levels, giving shades.
     */
    fun toneMap(luminance: Int, thresholdPct: Int, dither: Boolean, x: Int, y: Int): Int {
        val thr = (255 * thresholdPct) / 100
        return if (!dither) {
            if (luminance >= thr) 255 else 0
        } else {
            val t = (thr - 8) + (bayer4(x, y) * 16 / 15)   // spread ~+-8 around the cut
            if (luminance >= t.coerceIn(0, 255)) 255 else 0
        }
    }

    /**
     * Device-only: samples the video into [targetFrames] luminance grids (area-averaged to
     * 13x13, same downsampler as GIF import), then tone-maps them into frames.
     * Runs off the main thread; returns empty on any decode failure.
     */
    fun decodeFrames(ctx: android.content.Context, uri: Uri, targetFrames: Int,
                     thresholdPct: Int, dither: Boolean): List<Frame> {
        val retriever = MediaMetadataRetriever()
        val frames = ArrayList<Frame>()
        try {
            retriever.setDataSource(ctx, uri)
            val durationMs = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (durationMs <= 0) return emptyList()
            val count = targetFrames.coerceIn(MIN_FRAMES, MAX_FRAMES)
            val luminance = ArrayList<IntArray>(count)
            for (k in 0 until count) {
                val atUs = durationMs * 1000 * k / count
                val bmp: Bitmap = retriever.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: continue
                val px = IntArray(bmp.width * bmp.height)
                bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                luminance.add(GifImport.areaAverageDownsample(px, bmp.width, bmp.height))
                bmp.recycle()
            }
            for (lum in resampleLuminance(luminance, count)) {
                frames.add(Frame(lum.size) { i ->
                    if (inCircle(13, i % 13, i / 13)) toneMap(lum[i], thresholdPct, dither, i % 13, i / 13) else 0
                })
            }
        } catch (_: Exception) {
            return emptyList()
        } finally {
            runCatching { retriever.release() }
        }
        return frames
    }
}
