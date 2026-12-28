package com.jero009.openglyph.alerts

import com.jero009.openglyph.matrix.Grid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-B4a: pure AlertQueue FSM (injected clock, tick-driven). Covers essential priority +
 * rotation, newest-wins, 2 h waiting expiry, until-unlock (5 s when already on, unlock
 * observed otherwise), until-dismiss survives unlock, the 2 s post-arrival delay, both
 * stays-dark conditions, clear-clears-in-every-mode and the battery-saver rest frame.
 */
class AlertQueueTest {

    private var t = 0L

    private val fa = Grid(13).apply { set(6, 6) }.frame()
    private val fb = Grid(13).apply { set(3, 6) }.frame()

    private fun job(
        id: String,
        essential: Boolean = false,
        dur: AlertDuration = AlertDuration.Seconds(5),
        arrivedAt: Long,
    ) = AlertJob(id = id, essential = essential, frames = listOf(fa, fb), frameDurMs = 1000, duration = dur, arrivedAtMs = arrivedAt)

    private fun tick(
        q: AlertQueue,
        interactive: Boolean = false,
        locked: Boolean = true,
        dnd: Boolean = false,
        quiet: Boolean = false,
        saver: AlertSaver? = null,
    ) = q.tick(interactive, locked, dnd, quiet, saver)

    @Test
    fun `post arrival delay is 2s, then the seconds window ends`() {
        val q = AlertQueue(now = { t })
        q.post(job("a", arrivedAt = 0))
        assertNull(tick(q).frameFor(false))
        t = 1999
        assertNull(tick(q).frameFor(false))
        t = 2000
        val r = tick(q)
        assertNotNull(r.frameFor(false))
        assertEquals("a", r.normalId)
        t = 6999
        assertNotNull(tick(q).frameFor(false))
        t = 7000 // start was 2000, Seconds(5) -> end 7000
        val r2 = tick(q)
        assertNull(r2.frameFor(false))
        assertFalse(q.normalActive())
    }

    @Test
    fun `essential priority over normal, normal rotates back fresh after essential ends`() {
        val q = AlertQueue(now = { t })
        q.post(job("n1", arrivedAt = 0))
        t = 2000
        assertNotNull(tick(q).frameFor(false))
        q.post(job("e1", essential = true, arrivedAt = 2500))
        t = 4500 // essential starts (2500 + 2 s delay)
        val r = tick(q)
        assertNotNull(r.frameFor(true))
        assertNull(r.frameFor(false)) // essential is never covered by normal
        assertTrue(q.essentialActive())
        t = 9499
        assertNotNull(tick(q).frameFor(true))
        t = 9500 // essential end (4500 + 5 s)
        val r2 = tick(q)
        assertNull(r2.frameFor(true))
        assertFalse(q.essentialActive())
        assertEquals("n1", r2.normalId) // rotation: the waiting normal alert comes back
        assertNotNull(r2.frameFor(false)) // ...with a fresh window (essential overrode its dismiss timer)
    }

    @Test
    fun `newest normal wins and the displaced one returns after it ends`() {
        val q = AlertQueue(now = { t })
        q.post(job("a", dur = AlertDuration.Seconds(10), arrivedAt = 0))
        t = 2000
        assertEquals("a", tick(q).normalId)
        q.post(job("b", dur = AlertDuration.Seconds(10), arrivedAt = 3000))
        t = 5000
        val r = tick(q)
        assertEquals("b", r.normalId)
        assertNotNull(r.frameFor(false))
        t = 15000 // b end (5000 + 10 s)
        val r2 = tick(q)
        assertEquals("a", r2.normalId)
        assertNotNull(r2.frameFor(false))
        t = 25000 // a's fresh window over
        assertNull(tick(q).frameFor(false))
    }

    @Test
    fun `waiting alert self-expires after 2h, the active one does not`() {
        val q = AlertQueue(now = { t })
        q.post(job("a", dur = AlertDuration.UntilDismiss, arrivedAt = 0))
        t = 2000
        tick(q)
        q.post(job("b", dur = AlertDuration.UntilDismiss, arrivedAt = 3000))
        t = 5000
        tick(q)
        assertEquals(2, q.queued()) // b active, a waiting
        t = 3000 + 2L * 60 * 60 * 1000 + 60000 // past a's 2 h waiting TTL
        val r = tick(q)
        assertEquals("b", r.normalId) // the active until-dismiss alert is not TTL'd
        assertEquals(1, q.queued()) // a self-expired
        q.remove("b")
        assertNull(tick(q).frameFor(false))
        assertEquals(0, q.queued())
    }

    @Test
    fun `until-unlock when the screen is already on is a 5s window`() {
        val q = AlertQueue(now = { t }, staysDarkInUse = false)
        q.post(job("u", dur = AlertDuration.UntilUnlock, arrivedAt = 0))
        t = 1000
        assertNull(tick(q, interactive = true, locked = false).frameFor(false))
        t = 2000
        assertNotNull(tick(q, interactive = true, locked = false).frameFor(false))
        t = 6999
        assertNotNull(tick(q, interactive = true, locked = false).frameFor(false))
        t = 7000 // 5 s from display start
        val r = tick(q, interactive = true, locked = false)
        assertNull(r.frameFor(false))
        assertFalse(q.normalActive())
    }

    @Test
    fun `until-dismiss survives unlock`() {
        val q = AlertQueue(now = { t })
        q.post(job("d", dur = AlertDuration.UntilDismiss, arrivedAt = 0))
        t = 2000
        assertNotNull(tick(q, interactive = false, locked = true).frameFor(false))
        t = 3000
        // unlocked+in use: stays-dark suppresses rendering but the alert stays active
        val r = tick(q, interactive = true, locked = false)
        assertNull(r.frameFor(false))
        assertEquals("d", r.normalId)
        t = 4000
        assertNotNull(tick(q, interactive = false, locked = true).frameFor(false)) // survived
        // with the in-use stays-dark option off it renders straight through the unlock
        val q2 = AlertQueue(now = { t }, staysDarkInUse = false)
        q2.post(job("d2", dur = AlertDuration.UntilDismiss, arrivedAt = 0))
        t = 2000
        tick(q2)
        t = 3000
        assertNotNull(tick(q2, interactive = true, locked = false).frameFor(false))
    }

    @Test
    fun `until-unlock ends when the unlock is observed`() {
        val q = AlertQueue(now = { t }, staysDarkInUse = false)
        q.post(job("u2", dur = AlertDuration.UntilUnlock, arrivedAt = 0))
        t = 2000
        assertNotNull(tick(q, interactive = false, locked = true).frameFor(false))
        t = 3000
        val r = tick(q, interactive = true, locked = false)
        assertNull(r.frameFor(false))
        assertFalse(q.normalActive())
    }

    @Test
    fun `stays-dark - both conditions suppress rendering, jobs stay active`() {
        val q = AlertQueue(now = { t })
        q.post(job("s", dur = AlertDuration.UntilDismiss, arrivedAt = 0))
        t = 2000
        assertNotNull(tick(q).frameFor(false))
        t = 3000
        assertNull(tick(q, interactive = true, locked = false).frameFor(false)) // in use
        assertEquals("s", tick(q, interactive = true, locked = false).normalId) // still active
        t = 4000
        assertNull(tick(q, dnd = true).frameFor(false)) // dnd
        t = 5000
        assertNotNull(tick(q).frameFor(false))
        val q2 = AlertQueue(now = { t }, staysDarkInUse = false)
        q2.post(job("s2", dur = AlertDuration.UntilDismiss, arrivedAt = 0))
        t = 2000
        assertNotNull(tick(q2, interactive = true, locked = false).frameFor(false))
        val q3 = AlertQueue(now = { t }, staysDarkDnd = false)
        q3.post(job("s3", dur = AlertDuration.UntilDismiss, arrivedAt = 0))
        assertNotNull(tick(q3, dnd = true).frameFor(false))
    }

    @Test
    fun `keep alerts quiet silences normal only, essential is never silenced`() {
        val q = AlertQueue(now = { t })
        q.post(job("n", arrivedAt = 0))
        q.post(job("e", essential = true, arrivedAt = 100))
        t = 2100
        val r = tick(q, quiet = true)
        assertNotNull(r.frameFor(true))
        assertNull(r.frameFor(false))
        assertEquals("n", r.normalId) // silenced, not dropped
        assertTrue(q.essentialActive())
    }

    @Test
    fun `clearing the notification clears the glyph in every duration mode`() {
        val modes = listOf(
            AlertDuration.Seconds(5),
            AlertDuration.Loops(1),
            AlertDuration.UntilDismiss,
            AlertDuration.UntilUnlock,
        )
        for (dur in modes) {
            t = 0
            val q = AlertQueue(now = { t })
            val id = "x-$dur"
            q.post(job(id, dur = dur, arrivedAt = 0))
            t = 2000
            assertNotNull("mode $dur should render before clear", tick(q).frameFor(false))
            q.remove(id)
            val r = tick(q)
            assertNull("mode $dur must clear on removal", r.frameFor(false))
            assertFalse(q.normalActive())
            assertEquals(0, q.queued())
        }
    }

    @Test
    fun `battery saver rests on the picked frame after a few loops`() {
        val q = AlertQueue(now = { t })
        q.post(job("b", dur = AlertDuration.Seconds(10), arrivedAt = 0))
        val saver = AlertSaver(loops = 1, restFrame = 1) // cycle = 2 frames x 1000 ms
        t = 2500 // 500 ms into the first loop
        var r = tick(q, saver = saver)
        assertTrue(fa.contentEquals(r.frameFor(false)))
        t = 4600 // 2.6 s elapsed >= 1 loop -> rest frame
        r = tick(q, saver = saver)
        assertTrue(fb.contentEquals(r.frameFor(false)))
    }

    @Test
    fun `an alert arriving while in use waits and starts fresh when the screen goes off`() {
        val q = AlertQueue(now = { t })
        q.post(job("u", dur = AlertDuration.UntilUnlock, arrivedAt = 0))
        t = 3000 // past the 2 s delay, but the screen is in use: stays dark and must NOT start
        assertNull(tick(q, interactive = true, locked = false).frameFor(false))
        t = 20_000 // screen off later: starts now with the whole window ahead of it
        val r = tick(q, interactive = false, locked = true)
        assertNotNull(r.frameFor(false))
        assertEquals("u", r.normalId)
        t = 25_100 // the 5 s already-on window would have burned by now had it started at 3000
        assertNotNull(tick(q, interactive = false, locked = true).frameFor(false))
        t = 26_000 // unlock observed after the lock -> until-unlock ends
        assertNull(tick(q, interactive = true, locked = false).frameFor(false))
    }

    @Test
    fun `an alert arriving during DND waits and plays its full window after DND lifts`() {
        val q = AlertQueue(now = { t })
        q.post(job("d", dur = AlertDuration.Seconds(3), arrivedAt = 0))
        t = 5000
        assertNull(tick(q, dnd = true).frameFor(false)) // dark, not started yet
        t = 10_000 // DND off: starts now
        assertNotNull(tick(q, dnd = false).frameFor(false))
        t = 12_999
        assertNotNull(tick(q, dnd = false).frameFor(false))
        t = 13_000 // 3 s after the REAL start
        assertNull(tick(q, dnd = false).frameFor(false))
    }
}
