package com.jero009.openglyph.import

import com.jero009.openglyph.import.GifImport.Companion.frameDurationMs
import com.jero009.openglyph.import.GifImport.Companion.parseGif
import com.jero009.openglyph.import.GifImport.Companion.renderScheduleMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bug hunt fix guard (2.5.0): the Movie render schedule must follow the GIF's OWN cumulative
 *  delays - only the raw<=1 -> 100 ms rule, NOT the 20..2000 playback clamp. The clamped
 *  cumulative times landed setTime() inside the PREVIOUS frame's window whenever a delay was
 *  clamped down (e.g. a 3 s frame clamped to 2 s rendered the NEXT frame with the current
 *  frame's pixels), and skipped tiny frames upward. Playback durations stay clamped. */
class Bughunt25GifScheduleTest {
    private fun gif(vararg blocks: ByteArray): ByteArray =
        "GIF89a".toByteArray() + blocks.reduce { a, b -> a + b }
    private fun lsd(): ByteArray = byteArrayOf(2, 0, 2, 0, 0x00, 0, 0)
    private fun gce(delayRaw: Int): ByteArray = byteArrayOf(0x21, 0xF9.toByte(), 4, 0x01, delayRaw.toByte(), (delayRaw shr 8).toByte(), 0, 0)
    private fun image(): ByteArray =
        byteArrayOf(0x2C, 0, 0, 0, 0, 2, 0, 2, 0, 0x00, 2, 0x02, 0x02, 0x02, 0)

    @Test fun schedule_isUnclamped_cumulativeRawDelays() {
        // raw 300 = 3000 ms (playback clamps to 2000), raw 5 = 50 ms
        assertTrue(renderScheduleMs(listOf(3000, 50, 100)).contentEquals(intArrayOf(0, 3000, 3050)))
    }

    @Test fun schedule_frameCount_canDifferFromDelaysSize() {
        // fewer delays than frames: missing GCE -> 100 ms fallback
        assertTrue(renderScheduleMs(listOf(200), 3).contentEquals(intArrayOf(0, 200, 300)))
        // more GCEs than images: only frameCount starts are produced
        assertEquals(2, renderScheduleMs(listOf(50, 60, 70), 2).size)
    }

    @Test fun schedule_neverNegative_andStartsAtZero() {
        val s = renderScheduleMs(listOf(20, 2000, 100))
        assertEquals(0, s[0])
        assertTrue((0 until s.size - 1).all { s[it] < s[it + 1] })
    }

    @Test fun realGif_scheduleMatchesRawDelays_whilePlaybackStaysClamped() {
        val bytes = gif(lsd(), gce(0), image(), gce(300), image(), gce(5), image(), byteArrayOf(0x3B))
        val info = parseGif(bytes)!!
        assertEquals(3, info.frameCount)
        assertTrue(renderScheduleMs(info.delaysMs, info.frameCount).contentEquals(intArrayOf(0, 100, 3100)))
        // playback durations still clamp into 20..2000 ms
        assertEquals(listOf(100, 2000, 50), (0 until 3).map { frameDurationMs(info, it) })
    }
}
