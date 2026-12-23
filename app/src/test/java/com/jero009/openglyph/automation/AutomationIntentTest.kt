package com.jero009.openglyph.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-B1: pure broadcast parse - action dispatch, clamps, refusals, switch-off drop. */
class AutomationIntentTest {

    private fun b(
        action: String? = ACTION_SHOW,
        dataUri: String? = null,
        key: String? = "k",
        automation: String? = null,
        stop: String? = null,
        glyph: String? = null,
        design: String? = null,
        text: String? = null,
        seconds: Int? = null,
        loops: Int? = null,
        tag: String? = null,
    ) = AutomationBroadcast(action, dataUri, key, automation, stop, glyph, design, text, seconds, loops, tag)

    // ---- RUN ----

    @Test fun run_parsesNameCaseInsensitivePrefix() {
        val cmd = Automation.parse(b(action = ACTION_RUN, automation = "AUTOMATION:Doorbell"), enabled = true)
        assertEquals(AutomationCommand.Run("doorbell", stop = false), cmd)
    }

    @Test fun run_bareNameRefused() {
        assertNull(Automation.parse(b(action = ACTION_RUN, automation = "doorbell"), enabled = true))
    }

    @Test fun run_emptyNameRefused() {
        assertNull(Automation.parse(b(action = ACTION_RUN, automation = "automation:"), enabled = true))
    }

    @Test fun run_stopCoercion() {
        assertEquals(AutomationCommand.Run("x", stop = true),
            Automation.parse(b(action = ACTION_RUN, automation = "automation:x", stop = "1"), enabled = true))
        assertEquals(AutomationCommand.Run("x", stop = true),
            Automation.parse(b(action = ACTION_RUN, automation = "automation:x", stop = "True"), enabled = true))
        assertEquals(AutomationCommand.Run("x", stop = false),
            Automation.parse(b(action = ACTION_RUN, automation = "automation:x", stop = "0"), enabled = true))
    }

    // ---- SHOW ----

    @Test fun show_glyph() {
        val cmd = Automation.parse(b(glyph = "moon"), enabled = true)
        assertEquals(AutomationCommand.Show("moon", null, null, seconds = 5, loops = 1, tag = null), cmd)
    }

    @Test fun show_design() {
        val cmd = Automation.parse(b(design = "halo"), enabled = true)
        assertEquals(AutomationCommand.Show(null, "halo", null, seconds = 5, loops = 1, tag = null), cmd)
    }

    @Test fun show_text() {
        val cmd = Automation.parse(b(text = "hi"), enabled = true)
        assertEquals(AutomationCommand.Show(null, null, "hi", seconds = 5, loops = 1, tag = null), cmd)
    }

    @Test fun show_twoSourcesRefused() {
        assertNull(Automation.parse(b(glyph = "moon", design = "halo"), enabled = true))
        assertNull(Automation.parse(b(text = "hi", glyph = "moon"), enabled = true))
    }

    @Test fun show_noSourceRefused() {
        assertNull(Automation.parse(b(), enabled = true))
    }

    @Test fun show_secondsAndLoopsClamped() {
        val lo = Automation.parse(b(glyph = "m", seconds = 0, loops = 0), enabled = true)
            as AutomationCommand.Show
        assertEquals(1, lo.seconds); assertEquals(1, lo.loops)
        val hi = Automation.parse(b(glyph = "m", seconds = 999, loops = 999), enabled = true)
            as AutomationCommand.Show
        assertEquals(60, hi.seconds); assertEquals(30, hi.loops)
    }

    @Test fun show_secondsWinsWhenPresent_loopsOtherwise() {
        val s = Automation.parse(b(glyph = "m", seconds = 10, loops = 5), enabled = true) as AutomationCommand.Show
        assertEquals(10, s.seconds)
        val l = Automation.parse(b(glyph = "m", loops = 5), enabled = true) as AutomationCommand.Show
        assertEquals(5, l.loops); assertEquals(5, l.seconds)
    }

    @Test fun show_longTextTruncatedTo16() {
        val cmd = Automation.parse(b(text = "1234567890123456789"), enabled = true) as AutomationCommand.Show
        assertEquals(16, cmd.text!!.length)
    }

    @Test fun show_tagKept() {
        val cmd = Automation.parse(b(glyph = "m", tag = "doorbell"), enabled = true) as AutomationCommand.Show
        assertEquals("doorbell", cmd.tag)
    }

    // ---- refusals ----

    @Test fun dataUriRejected() {
        assertNull(Automation.parse(b(glyph = "m", dataUri = "content://x"), enabled = true))
    }

    @Test fun switchOffDropped() {
        assertNull(Automation.parse(b(glyph = "m"), enabled = false))
        assertNull(Automation.parse(b(action = ACTION_RUN, automation = "automation:x"), enabled = false))
    }

    @Test fun unknownActionRefused() {
        assertNull(Automation.parse(b(action = "com.other.THINGS"), enabled = true))
        assertNull(Automation.parse(b(action = null), enabled = true))
    }

    @Test fun finishedActionIsNotInbound() {
        assertNull(Automation.parse(b(action = ACTION_FINISHED, glyph = "m"), enabled = true))
    }

    @Test fun blankExtrasTreatedAsAbsent() {
        assertNull(Automation.parse(b(glyph = "  "), enabled = true))
    }
}
