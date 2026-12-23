package com.jero009.openglyph.automation

import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.matrix.Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** WP-B1: named event store round-trip (name|glyphRef|W|O lines) and glyph resolution. */
class AutomationRoundtripTest {

    private fun glyph(id: String, name: String) =
        CustomGlyph(id, name, listOf(Frame(13)), frameDurMs = 200, frameDurMsList = null)

    @Test fun decode_encode_roundtrip() {
        val store = "Night|custom:moon|W\nDoorbell|custom:ring|O"
        val evs = AutomationEvents.decode(store)
        assertEquals(listOf(
            AutomationEvent("Night", "custom:moon", true),
            AutomationEvent("Doorbell", "custom:ring", false),
        ), evs)
        assertEquals(store, AutomationEvents.encode(evs))
    }

    @Test fun decode_skipsCorruptLines() {
        val evs = AutomationEvents.decode("good|custom:a|W\nbroken\n|noref|O\nok2|custom:b|X\nfine|custom:c|O")
        assertEquals(listOf(
            AutomationEvent("good", "custom:a", true),
            AutomationEvent("fine", "custom:c", false),
        ), evs)
    }

    @Test fun upsert_appendsNewName_andReplacesExisting() {
        val store = "Night|custom:moon|W\nDoorbell|custom:ring|O"
        val added = AutomationEvents.upsertEventOp(store, "moon", "custom:moon", true)!!
        assertEquals(3, AutomationEvents.decode(added).size)
        assertEquals(AutomationEvent("moon", "custom:moon", true), AutomationEvents.decode(added).last())
        val replaced = AutomationEvents.upsertEventOp(added, "Night", "custom:sun", false)!!
        assertEquals(3, AutomationEvents.decode(replaced).size)
        assertEquals(AutomationEvent("Night", "custom:sun", false), AutomationEvents.decode(replaced).last())
    }

    @Test fun upsert_rejectsBadNamesAndRefs() {
        val store = "Night|custom:moon|W"
        assertNull(AutomationEvents.upsertEventOp(store, "", "custom:x", true))
        assertNull(AutomationEvents.upsertEventOp(store, "bad|name", "custom:x", true))
        assertNull(AutomationEvents.upsertEventOp(store, "ok", "custom:x|y", true))
        assertNull(AutomationEvents.upsertEventOp(store, "ok", "", true))
    }

    @Test fun remove_byName_missingIsNoOp() {
        val store = "Night|custom:moon|W\nDoorbell|custom:ring|O"
        assertEquals("Doorbell|custom:ring|O", AutomationEvents.removeEventOp(store, "Night"))
        assertEquals(store, AutomationEvents.removeEventOp(store, "Nope"))
    }

    @Test fun find_byExactName() {
        val store = "Night|custom:moon|W"
        assertEquals(AutomationEvent("Night", "custom:moon", true), AutomationEvents.find(store, "Night"))
        assertNull(AutomationEvents.find(store, "night"))
        assertNull(AutomationEvents.find(store, "Doorbell"))
    }

    @Test fun resolveGlyph_matchesIdPrefixedBareAndName() {
        val glyphs = listOf(glyph("custom:moon", "moon"), glyph("custom:ring", "bell"))
        assertEquals("custom:moon", AutomationEvents.resolveGlyph("custom:moon", glyphs)!!.id)
        assertEquals("custom:moon", AutomationEvents.resolveGlyph("moon", glyphs)!!.id)
        assertEquals("custom:ring", AutomationEvents.resolveGlyph("bell", glyphs)!!.id)
        assertNull(AutomationEvents.resolveGlyph("sun", glyphs))
        assertNull(AutomationEvents.resolveGlyph(null, glyphs))
        assertNull(AutomationEvents.resolveGlyph("", glyphs))
    }
}
