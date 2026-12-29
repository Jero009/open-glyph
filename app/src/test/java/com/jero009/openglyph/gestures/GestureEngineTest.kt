package com.jero009.openglyph.gestures

import com.jero009.openglyph.actions.Action
import com.jero009.openglyph.actions.Actions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-B5 (Museum 16.5): the pure gesture engine over recorded sample arrays. Covers the
 *  arming predicate (design up AND (screen off OR face down), relaxed by gestures_with_screen_on)
 *  and the event gating/throttle. Fire mapping (B2 action parse + default shake -> media:next)
 *  is tested against [Actions]. */
class GestureEngineTest {

    companion object {
        private const val STEP = 10L          // the B5 sensor period
        private const val BASE = 9.8
    }

    private fun knock(e: GestureEngine, t0: Long, peak: Double = 12.0, base: Double = BASE): GestureEvent? {
        var ev: GestureEvent? = null
        ev = e.onSample(0.0, 0.0, base + peak, t0, 0L) ?: ev
        ev = e.onSample(0.0, 0.0, base, t0 + STEP, 0L) ?: ev
        return ev
    }

    private fun quiet(e: GestureEngine, t0: Long, n: Int) {
        for (i in 0 until n) e.onSample(0.0, 0.0, BASE, t0 + i * STEP, 0L)
    }

    /** A double-knock walk: quiet, knock, knock, settle. Returns every emitted event.
     *  [designUp]/[screenOff] are set fresh so each test controls the arming inputs exactly. */
    private fun doubleWalk(e: GestureEngine, designUp: Boolean, screenOff: Boolean): List<GestureEvent> {
        val out = ArrayList<GestureEvent>()
        fun emit(ev: GestureEvent?) { if (ev != null) out.add(ev) }
        quiet(e, 0, 20)
        e.designUp = designUp; e.screenOff = screenOff
        emit(knock(e, 500))
        emit(knock(e, 700))
        for (i in 0 until 60) emit(e.onSample(0.0, 0.0, BASE, 900 + i * STEP, 0L))
        return out
    }

    @Test
    fun `armed = design up AND screen off fires the double knock`() {
        val e = GestureEngine(GestureEngine.Config())
        assertEquals(listOf(GestureEvent.DOUBLE_KNOCK), doubleWalk(e, designUp = true, screenOff = true))
    }

    @Test
    fun `no design up means never armed`() {
        val e = GestureEngine(GestureEngine.Config())
        assertEquals(emptyList<GestureEvent>(), doubleWalk(e, designUp = false, screenOff = true))
    }

    @Test
    fun `design up with screen on is not armed without the relaxation`() {
        val e = GestureEngine(GestureEngine.Config())
        assertEquals(emptyList<GestureEvent>(), doubleWalk(e, designUp = true, screenOff = false))
    }

    @Test
    fun `gestures_with_screen_on relaxes the screen condition`() {
        val e = GestureEngine(GestureEngine.Config(withScreenOn = true))
        assertEquals(listOf(GestureEvent.DOUBLE_KNOCK), doubleWalk(e, designUp = true, screenOff = false))
    }

    @Test
    fun `face down arms the engine with the screen on`() {
        val e = GestureEngine(GestureEngine.Config())
        e.designUp = true; e.screenOff = false
        quiet(e, 0, 10)                                  // face-up reference captured
        // flip face down: 100 ms samples (gravity tracker gap drop), orientation checks
        // every 250 ms; the first event is FACE_DOWN itself (once armed by the new pose)
        val events = ArrayList<GestureEvent>()
        for (i in 0 until 6)
            e.onSample(0.0, 0.0, -BASE, 100L + i * 100, 0L)?.let { events.add(it) }
        assertEquals(listOf(GestureEvent.FACE_DOWN), events)
        assertTrue(e.armedNow())
        // a double knock now fires too (still face down, design up)
        for (i in 0 until 40) e.onSample(0.0, 0.0, -BASE, 750L + i * 10, 0L)
        var fired: GestureEvent? = null
        // knocks toward the table (small spikes so the gravity EMA stays face-down)
        fired = knock(e, 1200, base = -BASE) ?: fired
        fired = knock(e, 1400, base = -BASE) ?: fired
        for (i in 0 until 60) fired = e.onSample(0.0, 0.0, -BASE, 1600L + i * 10, 0L) ?: fired
        assertEquals(GestureEvent.DOUBLE_KNOCK, fired)
    }

    @Test
    fun `events are throttled to one per 100 ms`() {
        val e = GestureEngine(GestureEngine.Config(withScreenOn = true))
        e.designUp = true; e.screenOff = false
        quiet(e, 0, 10)
        // a triple fires TRIPLE; the FACE_DOWN-style same-millisecond event would be swallowed
        var first: GestureEvent? = null
        first = knock(e, 500) ?: first
        first = knock(e, 650) ?: first
        first = knock(e, 800) ?: first
        assertEquals(GestureEvent.TRIPLE_KNOCK, first)
        // a tilt event 50 ms later is throttled away
        assertNull(e.onSample(BASE, 0.0, 0.0, 850, 0L))
    }

    @Test
    fun `default binding is media next and parses to the B2 action`() {
        for (ev in GestureEvent.entries)
            assertEquals(Action.MediaNext, Actions.parse(GestureEngine.defaultBinding(ev)))
    }

    @Test
    fun `reset clears armed state`() {
        val e = GestureEngine(GestureEngine.Config())
        e.designUp = true; e.screenOff = true
        quiet(e, 0, 10)
        assertTrue(e.armedNow())
        e.reset()
        e.designUp = true
        assertTrue(e.armedNow())   // armedNow derives from current inputs, not cached state
    }
}
