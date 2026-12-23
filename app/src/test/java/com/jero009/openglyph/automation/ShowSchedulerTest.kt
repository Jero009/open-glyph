package com.jero009.openglyph.automation

import com.jero009.openglyph.matrix.frameOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-B1: SHOW/RUN window semantics - replace rule, immediate FINISHED on empty, tag echo, cap. */
class ShowSchedulerTest {

    private class Clock(var t: Long)
    private class Log { val fins = mutableListOf<String?>() }

    private fun scheduler(clock: Clock, log: Log) =
        ShowScheduler(now = { clock.t }, onFinished = { tag -> log.fins.add(tag) })

    @Test fun begin_falseWhenProviderHasNothingToDraw() {
        val clock = Clock(0); val log = Log(); val s = scheduler(clock, log)
        assertFalse(s.begin({ _ -> null }, lengthMs = 1000, capMs = WHILE_IT_LASTS_CAP_MS, tag = "t"))
        assertFalse(s.showing)
    }

    @Test fun frame_beforeEnd_returnsFrame_afterEnd_sendsFinishedWithTag() {
        val clock = Clock(0); val log = Log(); val s = scheduler(clock, log)
        val f = frameOf("1".repeat(169))
        assertTrue(s.begin({ _ -> f }, lengthMs = 1000, capMs = WHILE_IT_LASTS_CAP_MS, tag = "door"))
        assertEquals(f, s.frame())
        clock.t = 999
        assertEquals(f, s.frame())
        clock.t = 1000
        assertNull(s.frame())
        assertEquals(listOf<String?>("door"), log.fins)
    }

    @Test fun secondShow_replacesFirst_replacedSendsNothing() {
        val clock = Clock(0); val log = Log(); val s = scheduler(clock, log)
        val a = frameOf("1".repeat(169)); val c = frameOf("0".repeat(168) + "1")
        assertTrue(s.begin({ _ -> a }, lengthMs = 5000, capMs = WHILE_IT_LASTS_CAP_MS, tag = "first"))
        assertTrue(s.begin({ _ -> c }, lengthMs = 5000, capMs = WHILE_IT_LASTS_CAP_MS, tag = "second"))
        clock.t = 6000 // past BOTH original windows: only the active (second) may finish
        assertNull(s.frame())
        assertEquals(listOf<String?>("second"), log.fins)
    }

    @Test fun providerCycleEnd_finishesWithTag() {
        val clock = Clock(0); val log = Log(); val s = scheduler(clock, log)
        val f = frameOf("1".repeat(169))
        var calls = 0
        assertTrue(s.begin({ _ -> (calls++).let { if (it == 0) f else null } },
            lengthMs = null, capMs = WHILE_IT_LASTS_CAP_MS, tag = "cycle"))
        // begin's first-frame probe consumes call 1 (returns f); frame() gets call 2 -> null
        // -> the show ends and FINISHED echoes the tag
        assertNull(s.frame())
        assertEquals(listOf<String?>("cycle"), log.fins)
    }

    @Test fun whileItLasts_capAtTenMinutes() {
        val clock = Clock(0); val log = Log(); val s = scheduler(clock, log)
        val f = frameOf("1".repeat(169))
        assertTrue(s.begin({ _ -> f }, lengthMs = null, capMs = WHILE_IT_LASTS_CAP_MS, tag = null))
        clock.t = WHILE_IT_LASTS_CAP_MS - 1
        assertEquals(f, s.frame())
        clock.t = WHILE_IT_LASTS_CAP_MS
        assertNull(s.frame())
        assertEquals(1, log.fins.size)
    }

    @Test fun stop_broadcastsOnce_andStopWhenIdleIsFalse() {
        val clock = Clock(0); val log = Log(); val s = scheduler(clock, log)
        assertFalse(s.stop())
        val f = frameOf("1".repeat(169))
        assertTrue(s.begin({ _ -> f }, lengthMs = 1000, capMs = WHILE_IT_LASTS_CAP_MS, tag = "x"))
        assertTrue(s.stop())
        assertFalse(s.showing)
        assertFalse(s.stop())
        assertEquals(listOf<String?>("x"), log.fins)
    }

    @Test fun dropSilently_noBroadcast() {
        val clock = Clock(0); val log = Log(); val s = scheduler(clock, log)
        val f = frameOf("1".repeat(169))
        s.begin({ _ -> f }, lengthMs = 1000, capMs = WHILE_IT_LASTS_CAP_MS, tag = "x")
        s.dropSilently()
        assertFalse(s.showing)
        assertTrue(log.fins.isEmpty())
    }
}
