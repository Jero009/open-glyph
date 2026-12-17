package com.jero009.openglyph.status

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Sweep: Triggers.animIcon advanced one frame per render-loop poll - at the new 100 ms loop
 * rate animated trigger icons ran 2.5x their frameDurMs and the animPos map never reset when
 * a glyph was reassigned or deleted (stale index). FramePacer advances strictly in order,
 * exactly one step per frameDurMs in wall time, no matter the poll cadence, and restarts at
 * frame 0 when the assigned glyph changes.
 */
class SweepFramePacerTest {

    @Test
    fun `advances exactly one frame per frameDurMs regardless of poll rate`() {
        val p = FramePacer()
        // 3 frames @200 ms polled every 100 ms (the render loop cadence)
        assertEquals(listOf(0, 0, 1, 1, 2, 2, 0),
            (0..6).map { t -> p.next("wifi", "g", 3, 200, t * 100L) })
    }

    @Test
    fun `polling faster than the duration still steps in order`() {
        val p = FramePacer()
        // 2 frames @500 ms polled every 66 ms - in-order, never shuffled; frame 1 first at 500 ms
        val times = listOf(0L, 66, 132, 198, 264, 330, 396, 462, 500)
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 0, 1),
            times.map { t -> p.next("dnd", "g", 2, 500, t) })
    }

    @Test
    fun `polling slower than the duration is exact too`() {
        val p = FramePacer()
        // 3 frames @50 ms polled every 100 ms - two steps per poll
        assertEquals(listOf(0, 2, 1, 0),
            (0..3).map { t -> p.next("torch", "g", 3, 50, t * 100L) })
    }

    @Test
    fun `gap keeps wall-time position instead of skipping ahead`() {
        val p = FramePacer()
        assertEquals(0, p.next("wifi", "g", 4, 100, 0))
        assertEquals(1, p.next("wifi", "g", 4, 100, 100))
        assertEquals(2, p.next("wifi", "g", 4, 100, 200))
        // stalled 800 ms: advances by the elapsed wall time, ordered (2+8 wraps to 2)
        assertEquals(2, p.next("wifi", "g", 4, 100, 1000))
        // a back-in-time sample (clock skew) holds position instead of rewinding
        assertEquals(2, p.next("wifi", "g", 4, 100, 900))
    }

    @Test
    fun `reassigning a different glyph resets the sequence to frame 0`() {
        val p = FramePacer()
        assertEquals(0, p.next("wifi", "custom:a", 3, 100, 0))
        assertEquals(1, p.next("wifi", "custom:a", 3, 100, 100))
        assertEquals(2, p.next("wifi", "custom:a", 3, 100, 200))
        assertEquals(0, p.next("wifi", "custom:b", 3, 100, 300))   // reassigned: restart
    }

    @Test
    fun `re-created glyph with a new frame count is always in bounds`() {
        val p = FramePacer()
        assertEquals(0, p.next("wifi", "custom:a", 5, 100, 0))
        assertEquals(1, p.next("wifi", "custom:a", 5, 100, 100))
        assertEquals(2, p.next("wifi", "custom:a", 5, 100, 200))
        // same id, edited to fewer frames: index wraps into range, never out of bounds
        assertEquals(0, p.next("wifi", "custom:a", 2, 100, 100))
    }

    @Test
    fun `glyph removed resets the trigger's animation state`() {
        val p = FramePacer()
        assertEquals(0, p.next("wifi", "custom:a", 3, 100, 0))
        assertEquals(1, p.next("wifi", "custom:a", 3, 100, 100))
        p.reset("wifi")
        assertEquals(0, p.next("wifi", "custom:a", 3, 100, 100))
    }

    @Test
    fun `stop clears every animation state`() {
        val p = FramePacer()
        p.next("wifi", "custom:a", 3, 100, 0)
        assertEquals(1, p.next("wifi", "custom:a", 3, 100, 100))
        p.next("torch", "custom:b", 3, 100, 0)
        assertEquals(1, p.next("torch", "custom:b", 3, 100, 100))
        p.clear()
        assertEquals(0, p.next("wifi", "custom:a", 3, 100, 100))
    }

    @Test
    fun `degenerate inputs stay safe`() {
        val p = FramePacer()
        assertEquals(0, p.next("x", "g", 0, 100, 0))
        assertEquals(0, p.next("x", "g", 3, 0, 0))       // zero duration never divides by zero
        assertEquals(0, p.next("x", "g", 1, 100, 500))   // static
    }
}
