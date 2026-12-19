package com.jero009.openglyph.status

import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.import.GifImport
import com.jero009.openglyph.import.GifImport.Companion.frameDurationMs
import com.jero009.openglyph.import.GifImport.Companion.parseGif
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bug hunt for 2.5.0: volume bucket mapping edges, STEPS ladder, GIF duration edges, and the
 *  v4 frameDurAt helpers (guards over the 2.4.11 volume work). */
class Bughunt25VolumeEdgesTest {
    private fun gif(vararg blocks: ByteArray): ByteArray =
        "GIF89a".toByteArray() + blocks.reduce { a, b -> a + b }
    private fun lsd(): ByteArray = byteArrayOf(2, 0, 2, 0, 0x00, 0, 0)
    private fun gce(delayRaw: Int): ByteArray = byteArrayOf(0x21, 0xF9.toByte(), 4, 0x01, delayRaw.toByte(), (delayRaw shr 8).toByte(), 0, 0)
    private fun image(): ByteArray =
        byteArrayOf(0x2C, 0, 0, 0, 0, 2, 0, 2, 0, 0x00, 2, 0x02, 0x02, 0x02, 0)

    // ---- volume bucket mapping: the slider number IS the bucket, 0..160 step 10 ----

    @Test fun volumeBucket_atTheEdges() {
        assertEquals(0, volumeBucket(0, 16))
        assertEquals(0, volumeBucket(9, 16))
        assertEquals(10, volumeBucket(10, 16))
        assertEquals(160, volumeBucket(160, 16))
        assertEquals(160, volumeBucket(170, 16))     // beyond the cap
        assertEquals(160, volumeBucket(1000, 16))
        assertEquals(0, volumeBucket(-5, 16))        // hostile level (receiver guards < 0 first)
        assertEquals(50, volumeBucket(50, 0))        // max <= 0 must not divide by zero
    }

    @Test fun stepsLadder_everyBucketIsDistinct_andZeroIsOneDimDot() {
        val f0 = builtInLadderFrame(0)
        assertEquals(1, f0.count { it > 0 }); assertEquals(120, f0[6 * 13 + 6])
        val frames = (0..160 step 10).map { builtInLadderFrame(it) }
        assertEquals(17, frames.size)
        assertEquals(17, frames.map { it.count { v -> v > 0 } }.toSet().size)
        val inCircleCells = (0 until 169).count { inCircle(13, it % 13, it / 13) }
        assertEquals(inCircleCells, frames.last().count { it > 0 })   // bucket 160 fills the visible circle
    }

    @Test fun stepsVolumeFrame_nullIconFallsBackToTheLadder() {
        assertTrue(stepsVolumeFrame(null, 60).contentEquals(builtInLadderFrame(60)))
        val icon = Frame(169) { if (it == 2 * 13 + 2) 255 else 0 }
        assertTrue(stepsVolumeFrame(icon, 60).contentEquals(icon))
    }

    // ---- v4 frameDurAt helpers ----

    @Test fun frameDurAt_outOfRange_andClampEdges() {
        val g = CustomGlyph("custom:x", "x", listOf(Frame(169), Frame(169), Frame(169)), 300, listOf(20, 2000, 5))
        assertEquals(20, g.frameDurAt(0))
        assertEquals(2000, g.frameDurAt(1))
        assertEquals(5, g.frameDurAt(2))
        assertEquals(300, g.frameDurAt(3))      // out of range -> uniform
        assertEquals(300, g.frameDurAt(-7))     // negative index -> uniform
    }

    // ---- GIF duration edges: zero / huge / missing GCEs ----

    @Test fun gifDurations_zeroNegativeHuge_andMissing() {
        val bytes = gif(lsd(), gce(0), image(), gce(250), image(), gce(2), image(), byteArrayOf(0x3B))
        val info = parseGif(bytes)!!
        assertEquals(3, info.frameCount)
        assertEquals(100, frameDurationMs(info, 0))     // raw 0: as-fast-as-possible rule
        assertEquals(2000, frameDurationMs(info, 1))    // raw 250 -> 2500, clamped
        assertEquals(20, frameDurationMs(info, 2))      // raw 2 -> 20 ms floor
        assertEquals(100, frameDurationMs(info, 99))    // missing GCE fallback
        assertEquals(listOf(100, 2000, 20), GifImport.Companion.clampFrameMs(100).let { listOf(frameDurationMs(info, 0), frameDurationMs(info, 1), frameDurationMs(info, 2)) })
    }

    @Test fun gifAverageFrameTime_edges() {
        assertEquals(200, GifImport.averageFrameTime(emptyList()))
        assertEquals(2000, GifImport.averageFrameTime(listOf(2000, 2000, 2000)))
        assertEquals(50, GifImport.averageFrameTime(listOf(20, 20)))
    }
}
