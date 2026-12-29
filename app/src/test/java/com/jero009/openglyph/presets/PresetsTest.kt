package com.jero009.openglyph.presets

import com.jero009.openglyph.designs.DesignKind
import com.jero009.openglyph.designs.Designs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** wp:b10-presets: the 12-slot preset store round-trip, slot ops and the pure preset render
 *  path (design frames through the named B7 effect stack) - all JVM-pure. */
class PresetsTest {

    // ---- encode / decode round trip ----

    @Test fun roundTrip_allTwelveSlots() {
        val slots = List<PresetSlot?>(12) { i -> if (i % 3 == 0) null else PresetSlot("d$i", listOf("rotate", "breathe"), 1 + i % 5) }
        assertEquals(slots, PresetsStore.decode(PresetsStore.encode(slots)))
    }

    @Test fun encode_isSparseJson_nullEntriesSurvive() {
        val slots = MutableList<PresetSlot?>(12) { null }.also { it[2] = PresetSlot("classic", emptyList(), 1) }
        val json = PresetsStore.encode(slots)
        assertTrue(json.contains("["))
        assertTrue(json.contains("null"))
        assertTrue(json.contains("\"d\":\"classic\""))
        assertEquals(slots, PresetsStore.decode(json))
    }

    @Test fun decode_padsShortOrEmptyStoreToTwelve() {
        assertEquals(12, PresetsStore.decode("").size)
        assertEquals(12, PresetsStore.decode("garbage {not json").size)
        assertTrue(PresetsStore.decode("").all { it == null })
    }

    @Test fun decode_truncatesOverlongStore() {
        val json = PresetsStore.encode(List(15) { PresetSlot("d$it") })
        assertEquals(12, PresetsStore.decode(json).size)
    }

    @Test fun decode_skipsMalformedElement_keepsTheRest() {
        val good = PresetsStore.encode(MutableList<PresetSlot?>(12) { null }.also { it[0] = PresetSlot("rain", listOf("mirror"), 2) })
        // splice a broken element in place of slot 5
        val broken = good.dropLast(1).dropLast(1) + "{\"d\":" + good.takeLast(2)
        val slots = PresetsStore.decode(broken)
        assertEquals(12, slots.size)
        assertEquals("rain", slots[0]?.designId)
    }

    // ---- pure slot ops (the Context accessors delegate to these) ----

    @Test fun withSlot_replacesIndex_andPadsToTwelve() {
        val slots = PresetsStore.withSlot(emptyList(), 4, PresetSlot("bold", listOf("invert"), 3))
        assertEquals(12, slots.size)
        assertNull(slots[3])
        assertEquals(PresetSlot("bold", listOf("invert"), 3), slots[4])
        val updated = PresetsStore.withSlot(slots, 4, PresetSlot("rings"))
        assertEquals(PresetSlot("rings"), updated[4])
        assertEquals(12, updated.size)
    }

    @Test fun withoutSlot_clearsOnlyTheTarget() {
        val slots = PresetsStore.withSlot(emptyList(), 1, PresetSlot("a")).let { PresetsStore.withSlot(it, 2, PresetSlot("b")) }
        val cleared = PresetsStore.withoutSlot(slots, 1)
        assertNull(cleared[1])
        assertEquals(PresetSlot("b"), cleared[2])
    }

    // ---- effect stack + speed (pure) ----

    @Test fun effectSteps_knownIdsOnly_inOrder() {
        val steps = Presets.effectSteps(listOf("rotate", "nope", "mirror"))
        assertEquals(listOf("rotate", "mirror"), steps.map { it.name })
        assertTrue(Presets.effectSteps(emptyList()).isEmpty())
    }

    @Test fun applyEffects_identityWhenNoSteps() {
        val f = Designs.byId("rings")!!.render(13, 1, LocalDateTime.now())
        assertTrue(f.contentEquals(Presets.applyEffects(f, emptyList(), 0)))
    }

    @Test fun render_appliesTheStack_onTopOfTheDesign() {
        val design = Designs.byId("classic")!!
        val slot = PresetSlot("classic", listOf("invert"), 1)
        val plain = design.render(13, 0, LocalDateTime.of(2026, 12, 29, 10, 30))
        val withStack = Presets.render(design, slot, 0, LocalDateTime.of(2026, 12, 29, 10, 30))
        // invert flips lit <-> unlit inside the round window
        val diff = plain.withIndex().count { (i, v) -> v != withStack[i] }
        assertTrue("stack must change the frame", diff > 0)
    }

    @Test fun speed_scalesThePlaybackDelay_oneToFive() {
        assertEquals(1000L, Presets.frameDelayMs(1))
        assertEquals(500L, Presets.frameDelayMs(2))
        assertEquals(200L, Presets.frameDelayMs(5))
        assertEquals("out of range clamps", 1000L, Presets.frameDelayMs(0))
        assertEquals(200L, Presets.frameDelayMs(9))
    }

    // ---- the new live kinds exist beside the clock ----

    @Test fun liveKinds_registeredAsDesigns() {
        assertEquals("calendar", Designs.byId("calendar")?.id)
        assertEquals(DesignKind.LIVE, Designs.byId("calendar")?.kind)
        assertEquals(DesignKind.LIVE, Designs.byId("battery")?.kind)
        // the existing clock designs are untouched
        assertEquals(DesignKind.CLOCK, Designs.byId("classic")?.kind)
    }
}
