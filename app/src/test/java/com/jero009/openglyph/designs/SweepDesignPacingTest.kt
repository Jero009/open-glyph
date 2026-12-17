package com.jero009.openglyph.designs

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

/**
 * Sweep: the render loop now ticks at 100 ms (was 250). A design's frame sequence must be
 * paced by its own frameDurMs in wall time - exact and identical no matter how often the
 * loop polls - instead of advancing one frame per loop tick.
 */
class SweepDesignPacingTest {

    private fun solid(v: Int, n: Int = 13) = com.jero009.openglyph.matrix.Frame(n * n) { v }

    /** Frames identifiable by brightness. */
    private fun design(frames: Int, frameDurMs: Long, id: String = "sweep") =
        Design(id, 0, 0, DesignKind.AMBIENT, frames = frames, frameDurMs = frameDurMs) { _, tick, _ ->
            solid(tick % frames)
        }

    @Test
    fun `custom design advances one frame per its own frameDurMs regardless of poll rate`() {
        val d = design(frames = 3, frameDurMs = 200)   // 200 ms per frame
        // polled every 100 ms (the render loop cadence)
        val polled = (0..6).map { t -> frameIndexAt(d, t * 100L) }
        assertEquals(listOf(0, 0, 1, 1, 2, 2, 0), polled)
        // polled every 66 ms (visualizer-like cadence) hits the same frames at the same wall times
        val fast = (0..4).map { t -> frameIndexAt(d, t * 66L) }
        assertEquals(listOf(0, 0, 0, 0, 1), fast)   // 66,132,198 ms still frame 0; 264 ms -> frame 1
    }

    @Test
    fun `faster than the loop is exact too`() {
        val d = design(frames = 4, frameDurMs = 50)    // two loop ticks per frame advance x2 steps
        assertEquals(0, frameIndexAt(d, 0))
        assertEquals(2, frameIndexAt(d, 100))
        assertEquals(3, frameIndexAt(d, 150))
        assertEquals(0, frameIndexAt(d, 200))          // wrapped
    }

    @Test
    fun `built-in ambient designs stay at their declared 1 fps`() {
        val halo = Designs.byId("halo")!!
        assertEquals(1000L, animationDelayMs(halo))
        assertEquals(0, frameIndexAt(halo, 0))
        assertEquals(0, frameIndexAt(halo, 999))
        assertEquals(1, frameIndexAt(halo, 1000))
        assertEquals(5, frameIndexAt(halo, 5500))
        assertEquals(0, frameIndexAt(halo, 6000))
    }

    @Test
    fun `single frame designs ignore the tick entirely`() {
        val d = design(frames = 1, frameDurMs = 100)
        assertEquals(0, frameIndexAt(d, 0))
        assertEquals(0, frameIndexAt(d, 123456))
    }

    @Test
    fun `render loop consumption - design frames change only when the design's duration elapsed`() {
        // The exact scenario the service runs: poll every 100 ms, index from one anchor.
        val d = Designs.customDesignOf(
            com.jero009.openglyph.data.CustomGlyph("custom:sweep", "sweep",
                listOf(solid(10), solid(20), solid(30)), 300))
        val anchor = 0L
        val shown = (1..8).map { frameIndexAt(d, anchor + it * 100L) }
        // 300 ms per frame: 3 ticks per frame at the 100 ms loop
        assertEquals(listOf(0, 0, 1, 1, 1, 2, 2, 2), shown)
        assertEquals(30, d.render(13, shown.last(), LocalDateTime.now()).first())
    }
}
