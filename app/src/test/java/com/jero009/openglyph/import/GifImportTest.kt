package com.jero009.openglyph.import

import com.jero009.openglyph.import.GifImport.Companion.areaAverageDownsample
import com.jero009.openglyph.import.GifImport.Companion.averageFrameTime
import com.jero009.openglyph.import.GifImport.Companion.clampFrameMs
import com.jero009.openglyph.import.GifImport.Companion.frameDurationMs
import com.jero009.openglyph.import.GifImport.Companion.gifPixelToBrightness
import com.jero009.openglyph.import.GifImport.Companion.parseGif
import com.jero009.openglyph.import.GifImport.Companion.toFrame
import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.math.hypot

/** GIF import pure parts: structure scan, area-average downsample, brightness map, duration clamps. */
class GifImportTest {
    private val n = 13

    // ---- brightness map + duration clamps ----

    @Test fun `gifPixelToBrightness maps luminance 1 to 1 and clamps`() {
        assertEquals(0, gifPixelToBrightness(0))
        assertEquals(127, gifPixelToBrightness(127))
        assertEquals(255, gifPixelToBrightness(255))
        assertEquals(0, gifPixelToBrightness(-1))
        assertEquals(255, gifPixelToBrightness(256))
    }

    @Test fun `clampFrameMs keeps 20 to 2000 ms`() {
        assertEquals(20, clampFrameMs(19))
        assertEquals(20, clampFrameMs(20))
        assertEquals(500, clampFrameMs(500))
        assertEquals(2000, clampFrameMs(2000))
        assertEquals(2000, clampFrameMs(2001))
    }

    @Test fun `averageFrameTime is the mean clamped to the store playable range`() {
        assertEquals(100, averageFrameTime(listOf(50, 150)))
        assertEquals(80, averageFrameTime(listOf(80, 80, 80)))
        assertEquals(50, averageFrameTime(listOf(20)))            // store cannot play below 50
        assertEquals(2000, averageFrameTime(listOf(2000, 2000)))
        assertEquals(200, averageFrameTime(emptyList()))          // editor default
    }

    // ---- area-average downsample ----

    @Test fun `areaAverageDownsample is an exact box average`() {
        val w = 4; val h = 4
        val px = IntArray(w * h) { i -> if (i % w < 2) 0xFFFFFFFF.toInt() else 0xFF000000.toInt() }
        val lum = areaAverageDownsample(px, w, h, n = 4)
        assertEquals(255, lum[0]); assertEquals(255, lum[4])      // white left half
        assertEquals(0, lum[3]); assertEquals(0, lum[7])          // black right half
    }

    @Test fun `areaAverageDownsample averages colour and alpha over black`() {
        val px = intArrayOf(0xFFFFFFFF.toInt(), 0x80FFFFFF.toInt(), 0, 0xFF000000.toInt())
        val lum = areaAverageDownsample(px, 4, 1, n = 2)
        assertEquals(191, lum[0])                                  // opaque white + 50 percent-alpha white over two pixels
        assertEquals(0, lum[1])                                    // transparent + black
    }

    @Test fun `areaAverageDownsample covers whole cells even for tiny sources`() {
        val lum = areaAverageDownsample(intArrayOf(0xFFFFFFFF.toInt()), 1, 1, n = 4)
        assertEquals(16, lum.size)
        assertTrue("1x1 source must light every cell: ${lum.toList()}", lum.all { it == 255 })
    }

    @Test fun `areaAverageDownsample survives degenerate sizes`() {
        assertEquals(169, areaAverageDownsample(IntArray(0), 0, 0).size)
    }

    // ---- toFrame: round window clip ----

    @Test fun `toFrame keeps brightness inside the circle and dark corners`() {
        val f = toFrame(IntArray(n * n) { 128 })
        assertEquals(128, f[6 * n + 6])
        for (i in f.indices) {
            if (inCircle(n, i % n, i / n)) assertEquals(128, f[i]) else assertEquals(0, f[i])
        }
    }

    @Test fun `toFrame maps luminance through gifPixelToBrightness`() {
        val f = toFrame(IntArray(n * n) { if (it == 6 * n + 6) 999 else -5 })
        assertEquals(255, f[6 * n + 6])
        assertEquals(0, f[0])                                      // corner: clipped even before the clamp
    }

    // ---- GIF structure scan ----

    private fun gif(vararg blocks: ByteArray): ByteArray =
        "GIF89a".toByteArray() + blocks.reduce { a, b -> a + b }

    private fun lsd(): ByteArray = byteArrayOf(2, 0, 2, 0, 0x00, 0, 0)   // 2x2 screen, no global colour table

    private fun gce(delayRaw: Int): ByteArray = byteArrayOf(0x21, 0xF9.toByte(), 4, 0x01, delayRaw.toByte(), 0, 0, 0)

    private fun image(): ByteArray =
        byteArrayOf(0x2C, 0, 0, 0, 0, 2, 0, 2, 0, 0x00, 2, 0x02, 0x02, 0x02, 0)  // 2x2 at 0,0, LZW min 2, sub-block (size 2) + terminator

    private fun netscape(): ByteArray =                                    // application extension, must be skipped
        byteArrayOf(0x21, 0xFF.toByte(), 11) + "NETSCAPE2.0".toByteArray() +
            byteArrayOf(3, 1, 0, 0, 0)

    @Test fun `parseGif counts frames and delays through extensions`() {
        val bytes = gif(lsd(), netscape(),
            byteArrayOf(0x21, 0xFE.toByte(), 3, 'a'.code.toByte(), 'b'.code.toByte(), 'c'.code.toByte(), 0),   // comment
            gce(5), image(),     // raw 5 = 50 ms
            gce(0), image(),     // raw 0 -> the 100 ms "as fast as possible" rule
            gce(250), image(),   // raw 250 = 2500 ms, clamped on read via frameDurationMs
            byteArrayOf(0x3B))
        val info = parseGif(bytes)!!
        assertEquals(3, info.frameCount)
        assertEquals(listOf(50, 100, 2500), info.delaysMs)
        assertEquals(50, frameDurationMs(info, 0))
        assertEquals(100, frameDurationMs(info, 1))
        assertEquals(2000, frameDurationMs(info, 2))               // clamp 20..2000
    }

    @Test fun `parseGif survives frames without a GCE with a 100 ms fallback`() {
        val bytes = gif(lsd(), gce(20), image(), image(), byteArrayOf(0x3B))   // frame 2 has no GCE
        val info = parseGif(bytes)!!
        assertEquals(2, info.frameCount)
        assertEquals(listOf(200), info.delaysMs)
        assertEquals(200, frameDurationMs(info, 0))
        assertEquals(100, frameDurationMs(info, 1))
    }

    @Test fun `parseGif counts far past the editor cap`() {
        val blocks = Array(30) { gce(10) + image() }
        val bytes = gif(lsd(), *blocks, byteArrayOf(0x3B))
        val info = parseGif(bytes)!!
        assertEquals(30, info.frameCount)
        assertTrue(info.frameCount > GifImport.MAX_FRAMES)         // the UI turns this into the error dialog
    }

    @Test fun `parseGif rejects non GIF and truncated streams`() {
        assertNull(parseGif(ByteArray(0)))
        assertNull(parseGif("JFIF something".toByteArray()))
        assertNull(parseGif("GIF89a".toByteArray()))               // header only
        assertNull(parseGif(gif(lsd(), byteArrayOf(0x2C))))        // truncated image descriptor
        assertNull(parseGif(gif(lsd(), gce(5), image())))          // missing trailer
        assertNull(parseGif(gif(lsd(), byteArrayOf(0x99.toByte()), byteArrayOf(0x3B))))   // unknown block
    }

    // ---- visual gate: pure conversion of a synthetic animation, PPM snapshots ----

    @Test fun `dumps a pure synthetic conversion as PPM frames`() {
        // 26x26 ARGB source: a bright disc sweeping left -> right over a dim gradient, 3 phases,
        // 2x supersampled exactly like a real GIF decode would be.
        for (phase in 0 until 3) {
            val w = 26; val h = 26
            val px = IntArray(w * h) { i ->
                val x = i % w; val y = i / w
                val cx = 5 + phase * 8
                val inside = hypot((x - cx).toDouble(), (y - 13).toDouble()) <= 6.0
                val bg = 40 + 6 * y
                if (!inside) argb(255, bg, bg, bg) else argb(255, 255, 255, 255)
            }
            val f = toFrame(areaAverageDownsample(px, w, h))
            dump("gif_frame_$phase", f)
            assertTrue(f.count { it > 0 } > 20)
        }
    }

    /** Optional live check against the PIL-written test GIF (tools/make_test_gif.py): the pure
     *  structure scan must see every frame with playable durations. Skipped when /tmp/test.gif is absent. */
    @Test fun `real test gif if present parses into playable frames`() {
        val file = File("/tmp/test.gif")
        assumeTrue("generate /tmp/test.gif with tools/make_test_gif.py for this check", file.exists())
        val bytes = file.readBytes()
        val info = parseGif(bytes)
        assertTrue(info != null)
        val i = info!!
        assertTrue("frame count ${i.frameCount} must be within the editor cap", i.frameCount in 1..GifImport.MAX_FRAMES)
        assertEquals(i.frameCount, i.delaysMs.size)
        for (k in 0 until i.frameCount) {
            val d = frameDurationMs(i, k)
            assertTrue("duration $d out of range at frame $k", d in GifImport.MIN_FRAME_MS..GifImport.MAX_FRAME_MS)
        }
    }

    private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b

    /** PPM snapshot for visual review (same format as the other frame dumps; convert with PIL on the PC). */
    private fun dump(name: String, f: IntArray) {
        val n = com.jero009.openglyph.matrix.sideOf(f)
        val dir = File("build/reports/frames").apply { mkdirs() }
        File(dir, "$name.ppm").writeText(buildString {
            append("P3\n$n $n\n255\n")
            f.forEach { v -> val g = v and 0xFF; append("$g $g $g\n") }
        })
    }
}
