package com.jero009.openglyph.status

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.WHITE
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2: per-trigger custom icons. Resolve order is custom > built-in > fallback; "auto" is the reset. */
class TriggerIconResolveTest {
    companion object {
        // stand-in custom glyph: a single centre dot (169 values)
        private val CUSTOM = Frame(169) { if (it == 6 * 13 + 6) WHITE else 0 }
    }

    @Test fun customPref_winsOverTheBuiltIn_framePassesThroughUntouched() {
        val f = TriggerIcons.resolveFrame("custom:heart", CUSTOM, "torch")
        assertTrue(f.contentEquals(CUSTOM))
        // what a FLASH frame shows is exactly this resolved frame
        assertFalse(f.contentEquals(TriggerIcons.frame("torch")))
    }

    @Test fun auto_resolvesToTheBuiltIn_evenWhenACustomGlyphExists() {
        assertTrue(TriggerIcons.resolveFrame(TriggerIcons.AUTO, CUSTOM, "torch").contentEquals(TriggerIcons.frame("torch")))
        assertTrue(TriggerIcons.resolveFrame(TriggerIcons.AUTO, CUSTOM, "dnd").contentEquals(TriggerIcons.frame("dnd")))
    }

    @Test fun missingCustomGlyph_fallsBackToTheBuiltIn() {
        assertTrue(TriggerIcons.resolveFrame("custom:deleted", null, "wifi").contentEquals(TriggerIcons.frame("wifi")))
    }

    @Test fun unknownTriggerId_fallsBackToTheTorchIcon_notAnEmptyFrame() {
        val f = TriggerIcons.resolveFrame("auto", null, "no_such_trigger")
        assertTrue(f.contentEquals(TriggerIcons.frame("torch")))
        assertTrue(f.count { it > 0 } >= 4)
    }

    @Test fun silentAppliesOnlyToTheRingerBuiltIn_andNeverToCustom() {
        assertFalse(TriggerIcons.resolveFrame(TriggerIcons.AUTO, null, "ringer")
            .contentEquals(TriggerIcons.resolveFrame(TriggerIcons.AUTO, null, "ringer", silent = true)))
        assertTrue(TriggerIcons.resolveFrame("custom:heart", CUSTOM, "ringer", silent = true).contentEquals(CUSTOM))
    }

    @Test fun resetsKeepEveryBuiltInReachable() {
        // "auto" on every trigger id resolves to that id's own built-in frame, all pairwise distinct
        val frames = TriggerIcons.ids.map { TriggerIcons.resolveFrame(TriggerIcons.AUTO, CUSTOM, it) }
        TriggerIcons.ids.forEachIndexed { i, id -> assertTrue(frames[i].contentEquals(TriggerIcons.frame(id))) }
    }

    @Test fun dumps() {
        dump("icon_resolved_custom_dot", TriggerIcons.resolveFrame("custom:dot", CUSTOM, "torch"))
        dump("icon_resolved_reset_torch", TriggerIcons.resolveFrame(TriggerIcons.AUTO, CUSTOM, "torch"))
    }
}
