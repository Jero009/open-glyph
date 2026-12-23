package com.jero009.openglyph.effects

import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Styled hold state machine (fake clock + fake scheduler) and the AppMode glue contract. */
class StyledHoldTest {
    private val n = 13
    private var nowMs = 50_000L
    private val scheduled = mutableListOf<Long>()
    private val sched: (Long) -> Unit = { scheduled.add(it) }
    private val disc = Frame(n * n) { i -> if (inCircle(n, i % n, i / n)) 255 else 0 }
    private val dark = Frame(n * n)

    private fun hold(
        inMs: Long = 400, outMs: Long = 400,
        steps: List<EffectStep> = emptyList(),
        base: () -> Frame? = { disc.copyOf() },
    ) = StyledHold("b7-test", n, base, steps, inMs, outMs, TransitionKind.Fade, { nowMs })

    // ---- pure state machine ----

    @Test fun `in transition blends dark to styled then holds unchanged`() {
        val h = hold()
        h.start(sched)
        nowMs += 100
        assertTrue(transition(dark, disc, n, 0.25f, TransitionKind.Fade).contentEquals(h.frame()))
        nowMs += 300
        assertTrue(disc.contentEquals(h.frame()))
        nowMs += 5_000
        assertTrue(disc.contentEquals(h.frame()))
        assertTrue("start schedules the in end", scheduled.contains(400))
    }

    @Test fun `out transition ends in a released slot`() {
        val h = hold()
        h.start(sched)
        nowMs += 1_000
        h.stop(sched)
        nowMs += 200
        assertTrue(transition(disc, dark, n, 0.5f, TransitionKind.Fade).contentEquals(h.frame()))
        nowMs += 200
        assertNull(h.frame())
        assertTrue("stop schedules the out end", scheduled.contains(400))
    }

    @Test fun `zero out time releases immediately on stop`() {
        val h = hold(outMs = 0)
        h.start(sched)
        nowMs += 1_000
        h.stop(sched)
        assertNull(h.frame())
    }

    @Test fun `a null base never holds a frame`() {
        val h = hold(base = { null })
        h.start(sched)
        nowMs += 200
        assertNull(h.frame())
        nowMs += 1_000
        assertNull(h.frame())
    }

    @Test fun `effect stack applies in order`() {
        val steps = listOf(
            EffectStep("Invert") { f, _ -> invert(f) },
            EffectStep("Range") { f, _ -> range(f, 60, 200) })
        val h = hold(inMs = 0, steps = steps)
        h.start(sched)
        nowMs += 100
        // invert first puts the disc interior at 0, then range lifts it to 60; reversed order would give 55
        assertEquals(60, h.frame()!![6 * n + 6])
    }

    @Test fun `breathe step dips dark mid period and restores after a full period`() {
        val steps = listOf(EffectStep("Breathe", periodMs = 1000) { f, e -> breathe(f, 1000, e) })
        val h = hold(inMs = 400, steps = steps)
        h.start(sched)
        nowMs += 400                                       // in done, breathe at p=400: level 51
        assertEquals(51, h.frame()!![6 * n + 6])
        nowMs += 100                                       // elapsed 500: mid period
        assertTrue(h.frame()!!.all { it == 0 })
        nowMs += 500                                       // elapsed 1000: wrapped to full
        assertTrue(disc.contentEquals(h.frame()))
        assertTrue("start schedules the breathe boundary", scheduled.contains(1000))
    }

    // ---- AppMode glue (schedule injected, Handler default never touched) ----

    @Test fun `attach unregisters the app slot when an effect throws`() {
        AppMode.clear()
        val boom = EffectStep("Boom") { _, _ -> throw IllegalStateException("effect blew up") }
        val h = hold(inMs = 0, steps = listOf(boom))
        StyledHolds.attach(h, sched)
        assertTrue(AppMode.hasHold("b7-test"))
        AppMode.render()
        assertFalse("throwing hold must unregister itself", AppMode.hasHold("b7-test"))
        AppMode.clear()
    }

    @Test fun `detach plays the out transition then the slot unregisters`() {
        AppMode.clear()
        val h = hold(inMs = 0, outMs = 400)
        StyledHolds.attach(h, sched)
        StyledHolds.detach(h, sched)
        assertTrue("still animating out", AppMode.hasHold("b7-test"))
        AppMode.render()
        nowMs += 400
        AppMode.render()                                   // provider sees done and unregisters
        assertFalse(AppMode.hasHold("b7-test"))
        AppMode.clear()
    }
}
