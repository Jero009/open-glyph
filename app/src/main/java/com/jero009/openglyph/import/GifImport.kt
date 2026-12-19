package com.jero009.openglyph.import

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Movie
import android.graphics.Paint
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.inCircle
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * GIF -> animated glyph. The pure half (structure scan, area-average downsample, brightness map,
 * duration clamps) is JVM tested; the android half ([Movie] frame extraction) runs on device.
 *
 * Decoding: the GIF's block structure is scanned directly for the frame count and per-frame
 * delays (android.graphics.Movie exposes neither), then Movie renders every frame at its
 * cumulative time into one ARGB bitmap - successive delta frames composite onto it, which is
 * the standard Movie decode loop. ImageDecoder cannot extract animated frames, so Movie is the
 * only pixel path; it still works on minSdk 34 (deprecated, not removed).
 */
class GifImport {

    sealed interface Result {
        /** Every frame converted plus the per-frame durations (clamped) and their sum. */
        data class Ok(val frames: List<Frame>, val durationsMs: List<Int>, val totalMs: Int) : Result
        /** The GIF has more frames than the editor can play. */
        data class TooManyFrames(val count: Int) : Result
        data object Failed : Result
    }

    fun decode(bytes: ByteArray): Result {
        val info = parseGif(bytes) ?: return Result.Failed
        if (info.frameCount < 1) return Result.Failed
        if (info.frameCount > MAX_FRAMES) return Result.TooManyFrames(info.frameCount)
        val movie = runCatching { Movie.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
            ?: return Result.Failed
        val w = movie.width(); val h = movie.height()
        if (w <= 0 || h <= 0) return Result.Failed

        val durations = IntArray(info.frameCount) { frameDurationMs(info, it) }
        val total = durations.sum()
        // Movie setTime must follow MOVIE's own schedule: cumulative RAW delays (clamped values
        // can land in the previous frame's window, e.g. a 3 s frame clamped to 2 s rendered the
        // next frame with the current one's pixels). Playback durations stay clamped.
        val times = renderScheduleMs(info.delaysMs, info.frameCount)

        // One shared bitmap: frames are drawn in order so delta frames composite correctly.
        val scale = min(1.0, MAX_DECODE_SIDE.toDouble() / max(w, h))
        val bw = max(1, (w * scale).roundToInt()); val bh = max(1, (h * scale).roundToInt())
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val frames = ArrayList<Frame>(info.frameCount)
        for (k in 0 until info.frameCount) {
            val drew = runCatching { movie.setTime(times[k]); movie.draw(canvas, 0f, 0f, paint) }.isSuccess
            if (!drew) { bmp.recycle(); return Result.Failed }
            val px = IntArray(bw * bh)
            bmp.getPixels(px, 0, bw, 0, 0, bw, bh)
            frames += toFrame(areaAverageDownsample(px, bw, bh))
        }
        bmp.recycle()
        return Result.Ok(frames, durations.toList(), total)
    }

    companion object {
        /** The editor (and the Glyph Museum store format) plays at most this many frames. */
        const val MAX_FRAMES = 24

        /** Per-frame duration range for imported GIFs: at most one LED refresh per 20 ms, nothing longer than 2 s. */
        const val MIN_FRAME_MS = 20
        const val MAX_FRAME_MS = 2000

        /** The custom-glyph store clamps its single frame duration to 50..10000 on decode. */
        const val STORE_MIN_FRAME_MS = 50

        /** Source frames are rendered at most this big before downsampling (bounds decode memory). */
        private const val MAX_DECODE_SIDE = 256

        /** Pure (JVM tested): luminance 0..255 -> LED brightness 0..255 (linear, clamped; the matrix is monochrome). */
        fun gifPixelToBrightness(luminance: Int): Int = luminance.coerceIn(0, 255)

        /** Pure (JVM tested): imported frame durations stay in 20..2000 ms. */
        fun clampFrameMs(ms: Int): Int = ms.coerceIn(MIN_FRAME_MS, MAX_FRAME_MS)

        /**
         * Pure (JVM tested): one uniform FRAME TIME for the editor and store (the store format carries
         * a single duration for all frames): the mean of the GIF's per-frame durations, clamped to
         * what the store can play back. Empty input falls back to the editor default.
         */
        fun averageFrameTime(durationsMs: List<Int>): Int = when {
            durationsMs.isEmpty() -> 200
            else -> (durationsMs.sum().toDouble() / durationsMs.size).roundToInt()
                .coerceIn(STORE_MIN_FRAME_MS, MAX_FRAME_MS)
        }

        /**
         * Pure (JVM tested): ARGB source pixels (w*h, row-major) -> n*n luminance 0..255 by area-average
         * downsampling. Each output cell averages the exact source rectangle it covers (cells always
         * cover at least one source pixel, so tiny GIFs still fill the grid); alpha composites over black.
         */
        fun areaAverageDownsample(px: IntArray, w: Int, h: Int, n: Int = 13): IntArray {
            val out = IntArray(n * n)
            if (w <= 0 || h <= 0) return out
            for (cy in 0 until n) for (cx in 0 until n) {
                val x0 = min(cx * w / n, w - 1)
                val y0 = min(cy * h / n, h - 1)
                val x1 = min(max((cx + 1) * w / n, x0 + 1), w)
                val y1 = min(max((cy + 1) * h / n, y0 + 1), h)
                var sum = 0L; var count = 0
                for (y in y0 until y1) for (x in x0 until x1) {
                    val p = px[y * w + x]
                    val a = (p ushr 24) and 0xFF
                    val lum = ((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
                    sum += lum.toLong() * a
                    count++
                }
                out[cy * n + cx] = (sum / (count.toLong() * 255)).toInt().coerceIn(0, 255)
            }
            return out
        }

        /** Pure (JVM tested): n*n luminance -> a frame; brightness inside the round window, dark corners. */
        fun toFrame(luminance: IntArray, n: Int = 13): Frame = Frame(n * n) { i ->
            if (inCircle(n, i % n, i / n)) gifPixelToBrightness(luminance.getOrElse(i) { 0 }) else 0
        }

        /** The GIF structure scan result: frame count plus the raw delay of every Graphic Control Extension. */
        data class GifInfo(val frameCount: Int, val delaysMs: List<Int>)

        /**
         * Pure (JVM tested): walks the GIF block structure (header, logical screen descriptor, global
         * colour table, extensions, image descriptors) without decoding pixels, collecting the frame
         * count and each frame's delay. Null on anything that is not a GIF87a/89a stream.
         */
        fun parseGif(bytes: ByteArray): GifInfo? {
            if (bytes.size < 14) return null
            val header = String(bytes, 0, 6, Charsets.US_ASCII)
            if (header != "GIF87a" && header != "GIF89a") return null
            val c = GifCursor(bytes).apply { i = 6 }
            if (!c.skip(4)) return null                       // logical screen width + height (unused)
            val packed = c.u8() ?: return null
            if (!c.skip(2)) return null                       // background colour index, aspect ratio
            if (packed and 0x80 != 0 && !c.skip(3 * (1 shl ((packed and 0x07) + 1)))) return null   // global colour table
            val delays = ArrayList<Int>()
            var frames = 0
            while (true) {
                when (c.u8() ?: return null) {
                    0x3B -> return GifInfo(frames, delays)    // trailer
                    0x21 -> {                                 // extension block
                        when (c.u8() ?: return null) {
                            0xF9 -> {                         // graphic control: the per-frame delay
                                if (c.u8() != 4) return null  // sub-block size, always 4
                                if (!c.skip(1)) return null   // packed (disposal, transparency)
                                val raw = c.u16() ?: return null
                                if (!c.skip(1)) return null   // transparent colour index
                                if (!c.subBlocks()) return null
                                delays += gifDelayMs(raw)
                            }
                            else -> if (!c.subBlocks()) return null   // comment / plain text / application
                        }
                    }
                    0x2C -> {                                 // image descriptor = one frame
                        if (!c.skip(8)) return null           // left, top, width, height
                        val p = c.u8() ?: return null
                        if (p and 0x80 != 0 && !c.skip(3 * (1 shl ((p and 0x07) + 1)))) return null   // local colour table
                        if (c.u8() == null) return null       // LZW minimum code size
                        if (!c.subBlocks()) return null       // LZW data
                        frames++
                    }
                    else -> return null                       // unknown block: not a stream we trust
                }
            }
        }

        /** Pure (JVM tested): a raw Graphic Control Extension delay (1/100 s units) in ms. Raw 0 and 1
         *  mean "as fast as possible"; every real renderer plays those at ~100 ms, so we do too. */
        internal fun gifDelayMs(raw: Int): Int = if (raw <= 1) 100 else raw * 10

        /** Pure (JVM tested): frame [k]'s playable duration - its parsed delay, or the 100 ms fallback
         *  for frames without a Graphic Control Extension, clamped to 20..2000 ms. */
        fun frameDurationMs(info: GifInfo, k: Int): Int = clampFrameMs(info.delaysMs.getOrNull(k) ?: 100)

        /** Pure (JVM tested): cumulative Movie render start times, frame [frameCount] of them, from the
         *  RAW delays (only the raw<=1 -> 100 ms rule applied, NOT the 20..2000 playback clamp) - the
         *  schedule [android.graphics.Movie] plays by, so setTime(start[k]) always shows frame k's
         *  pixels. Missing entries fall back to 100 ms. */
        fun renderScheduleMs(delaysMs: List<Int>, frameCount: Int = delaysMs.size): IntArray {
            val out = IntArray(frameCount)
            var t = 0L
            for (k in 0 until frameCount) { out[k] = t.toInt(); t += (delaysMs.getOrNull(k) ?: 100).toLong().coerceAtLeast(1) }
            return out
        }
    }
}

/** Byte cursor with checked reads; every accessor returns null on a truncated stream. */
private class GifCursor(val b: ByteArray) {
    var i = 0
    fun u8(): Int? = b.getOrNull(i++)?.toInt()?.and(0xFF)
    fun u16(): Int? { val lo = u8() ?: return null; val hi = u8() ?: return null; return lo or (hi shl 8) }
    fun skip(n: Int): Boolean { if (n < 0 || i + n > b.size) return false; i += n; return true }

    /** Consumes Data Sub-Blocks up to (and including) the 0x00 terminator. */
    fun subBlocks(): Boolean {
        while (true) {
            val n = u8() ?: return false
            if (n == 0) return true
            if (!skip(n)) return false
        }
    }
}
