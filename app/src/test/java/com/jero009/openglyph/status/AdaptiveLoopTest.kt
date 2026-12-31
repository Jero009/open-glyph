package com.jero009.openglyph.status

import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.designs.DesignKind
import com.jero009.openglyph.designs.Designs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/**
 * Sweep: the render loop rendered AND re-pushed the matrix every 100 ms even for a static AOD
 * design with nothing else going on. AdaptiveLoop picks the tick delay (100 ms for tools and
 * animated designs, 1000 ms idle for a static design, briefly fast after every invalidation)
 * and PushDedupe skips redundant SDK pushes by frame content, so clock designs still update
 * once a minute on the slow tick.
 */
class AdaptiveLoopTest {

    private fun design(frames: Int, durMs: Long = 100, render: (t: Int) -> Int) =
        Design("t", 0, 0, DesignKind.AMBIENT, frames = frames, frameDurMs = durMs) { _, t, _ ->
            intArrayOf(render(t))
        }

    private val now: LocalDateTime = LocalDateTime.of(2026, 12, 19, 10, 30, 0)

    // ---- delay selection ----

    @Test
    fun `tools active always keep the fast tick`() {
        assertEquals(AdaptiveLoop.FAST_MS,
            AdaptiveLoop.tickDelayMs(toolsActive = true, designUp = true, designStatic = true,
                msSinceInvalidation = Long.MAX_VALUE))
        // even with no design and a long-idle invalidation stamp
        assertEquals(AdaptiveLoop.FAST_MS,
            AdaptiveLoop.tickDelayMs(toolsActive = true, designUp = false, designStatic = false,
                msSinceInvalidation = Long.MAX_VALUE))
    }

    @Test
    fun `animated design keeps the fast tick`() {
        assertEquals(AdaptiveLoop.FAST_MS,
            AdaptiveLoop.tickDelayMs(toolsActive = false, designUp = true, designStatic = false,
                msSinceInvalidation = Long.MAX_VALUE))
    }

    @Test
    fun `static design with nothing else going on drops to the slow tick`() {
        assertEquals(AdaptiveLoop.SLOW_MS,
            AdaptiveLoop.tickDelayMs(toolsActive = false, designUp = true, designStatic = true,
                msSinceInvalidation = Long.MAX_VALUE))
    }

    @Test
    fun `volume tool keeps the fast tick even on a static idle design`() {
        // the volume poll rides the render loop: a backgrounded press must be caught within
        // one fast tick (the OS delays VOLUME_CHANGED_ACTION ~500 ms to backgrounded apps)
        assertEquals(AdaptiveLoop.FAST_MS,
            AdaptiveLoop.tickDelayMs(toolsActive = false, designUp = true, designStatic = true,
                msSinceInvalidation = Long.MAX_VALUE, volumeTool = true))
        assertEquals(AdaptiveLoop.FAST_MS,
            AdaptiveLoop.tickDelayMs(toolsActive = false, designUp = false, designStatic = false,
                msSinceInvalidation = Long.MAX_VALUE, volumeTool = true))
    }

    @Test
    fun `a recent invalidation keeps the fast tick so the next tick pushes immediately`() {
        assertEquals(AdaptiveLoop.FAST_MS,
            AdaptiveLoop.tickDelayMs(toolsActive = false, designUp = true, designStatic = true,
                msSinceInvalidation = 0L))
        assertEquals(AdaptiveLoop.FAST_MS,
            AdaptiveLoop.tickDelayMs(toolsActive = false, designUp = true, designStatic = true,
                msSinceInvalidation = AdaptiveLoop.SLOW_MS - 1))
        // after one full slow period the idle cadence resumes
        assertEquals(AdaptiveLoop.SLOW_MS,
            AdaptiveLoop.tickDelayMs(toolsActive = false, designUp = true, designStatic = true,
                msSinceInvalidation = AdaptiveLoop.SLOW_MS))
    }

    // ---- static vs animated probe ----

    @Test
    fun `single frame design is static at any moment`() {
        val d = design(frames = 1) { t -> t }
        for (e in longArrayOf(0, 100, 500, 950, 1000, 72543))
            assertTrue("elapsed=$e", AdaptiveLoop.isStaticDesign(d, 13, e, now))
    }

    @Test
    fun `animated design is not static`() {
        // 3 frames @100 ms: 1000 ms later playback sits on a different frame
        val d = design(frames = 3, durMs = 100) { t -> t }
        assertFalse(AdaptiveLoop.isStaticDesign(d, 13, 0, now))
        assertFalse(AdaptiveLoop.isStaticDesign(d, 13, 1000, now))
    }

    @Test
    fun `long frame durations probe static inside a frame window and animate across a boundary`() {
        // 3 frames @2500 ms: within the first 2.5 s the frame cannot change in 1 s, across the
        // 2.5 s boundary it does - the probe only drops the tick when the pixels truly hold
        val d = design(frames = 3, durMs = 2500) { t -> t }
        assertTrue(AdaptiveLoop.isStaticDesign(d, 13, 0, now))
        assertFalse(AdaptiveLoop.isStaticDesign(d, 13, 2000, now))
    }

    @Test
    fun `tick-independent designs such as clocks count as static`() {
        // frame ignores the tick, like a clock drawing from LocalDateTime: same `now` renders the
        // same frame at t and t+1000 - the minute change is caught by the dedupe on the slow tick
        val d = Design("clockish", 0, 0, DesignKind.CLOCK, frames = 1) { n, _, _ ->
            IntArray(n * n) { it }
        }
        assertTrue(AdaptiveLoop.isStaticDesign(d, 13, 0, now))
        assertTrue(AdaptiveLoop.isStaticDesign(d, 13, 500, now))
    }

    @Test
    fun `built-in designs classify correctly`() {
        val staticClock = Designs.byId("bold")!!
        val animatedHalo = Designs.byId("halo")!!
        assertTrue(AdaptiveLoop.isStaticDesign(staticClock, 13, 0, now))
        assertFalse(AdaptiveLoop.isStaticDesign(animatedHalo, 13, 0, now))
    }

    // ---- push dedupe ----

    @Test
    fun `first frame pushes, identical content misses, changed content hits`() {
        val p = PushDedupe()
        assertTrue(p.shouldPush(intArrayOf(1, 2, 3)))
        p.record(intArrayOf(1, 2, 3))
        assertFalse("content-equal frame is not re-pushed", p.shouldPush(intArrayOf(1, 2, 3)))
        assertTrue("changed minute/frame pushes", p.shouldPush(intArrayOf(1, 2, 4)))
        assertTrue("changed length pushes", p.shouldPush(intArrayOf(1, 2, 3, 4)))
    }

    @Test
    fun `invalidation pushes the same content again`() {
        val p = PushDedupe()
        p.record(intArrayOf(7, 7))
        assertFalse(p.shouldPush(intArrayOf(7, 7)))
        p.invalidate()
        assertTrue("after invalidation nothing stale sticks", p.shouldPush(intArrayOf(7, 7)))
    }

    @Test
    fun `record snapshots the content so later mutation of the array cannot corrupt the cache`() {
        val p = PushDedupe()
        val f = intArrayOf(1, 1)
        p.record(f)
        f[0] = 9
        assertFalse(p.shouldPush(intArrayOf(1, 1)))
        assertTrue(p.shouldPush(intArrayOf(9, 1)))
    }
}
