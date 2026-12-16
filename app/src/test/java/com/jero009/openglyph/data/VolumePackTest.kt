package com.jero009.openglyph.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.1 volume packs: registry store, active pack fallback, per-pack step icon keys, first-read bootstrap. */
class VolumePackTest {
    companion object {
        private fun packs(vararg ids: String) = ids.map { Settings.VolumePack(it, it) }
    }

    // ---- registry encode/decode (lines id|name) ----

    @Test fun packRegistry_roundTripsThroughTheStore() {
        val packs = listOf(Settings.VolumePack("Default", "Default"), Settings.VolumePack("numbers", "Numbers"))
        assertEquals(packs, Settings.decodePacks(Settings.encodePacks(packs)))
    }

    @Test fun decodePacks_skipsCorruptLines_andKeepsOrder() {
        val decoded = Settings.decodePacks("Default|Default\nno-pipe-line\n|noname\nnumbers|Numbers\n")
        assertEquals(listOf("Default", "numbers"), decoded.map { it.id })
        assertEquals("Numbers", decoded[1].name)
    }

    @Test fun sanitizePackName_stripsPipesAndLineBreaks_andTrims() {
        assertEquals("MyPack", Settings.sanitizePackName(" My|Pack\n "))
        assertEquals("", Settings.sanitizePackName("||"))
        assertEquals(24, Settings.sanitizePackName("a".repeat(99)).length)
    }

    // ---- create: unique sanitized id, appended, activates (activation is the caller's move) ----

    @Test fun uniquePackId_suffixesCollisions() {
        assertEquals("shapes", Settings.uniquePackId(listOf("Default"), "shapes"))
        assertEquals("shapes_2", Settings.uniquePackId(listOf("Default", "shapes"), "shapes"))
        assertEquals("shapes_3", Settings.uniquePackId(listOf("shapes", "shapes_2"), "shapes"))
    }

    @Test fun createPack_appendsToTheRegistry_andIgnoresEmptyNames() {
        val created = Settings.createPackOp(Settings.encodePacks(packs("Default")), "Shapes")!!
        assertEquals(Settings.VolumePack("Shapes", "Shapes"), created.second)
        assertEquals(listOf("Default", "Shapes"), Settings.decodePacks(created.first).map { it.id })
        assertNull(Settings.createPackOp(Settings.encodePacks(packs("Default")), " | "))
    }

    // ---- delete: only non-active packs from the UI; the op still falls back when the active one goes ----

    @Test fun deletePack_removesTheLine_andKeepsActiveWhenAnotherPackIsDeleted() {
        val store = Settings.encodePacks(packs("Default", "shapes", "numbers"))
        val (after, active) = Settings.deletePackOp(store, "shapes", "Default")
        assertEquals(listOf("Default", "numbers"), Settings.decodePacks(after).map { it.id })
        assertEquals("Default", active)
    }

    @Test fun deletePack_activeFallsBackToTheFirstRemainingPack() {
        val store = Settings.encodePacks(packs("Default", "shapes", "numbers"))
        val (after, active) = Settings.deletePackOp(store, "Default", "Default")
        assertEquals(listOf("shapes", "numbers"), Settings.decodePacks(after).map { it.id })
        assertEquals("shapes", active)
    }

    @Test fun deletePack_lastPackLeavesNoActive() {
        val (after, active) = Settings.deletePackOp(Settings.encodePacks(packs("Default")), "Default", "Default")
        assertEquals("", after)
        assertNull(active)
    }

    // ---- round trip: create -> switch -> delete with fallback ----

    @Test fun createSwitchDelete_roundTrip() {
        var store = Settings.encodePacks(packs("Default"))
        var active = "Default"
        val (store2, created) = Settings.createPackOp(store, "Numbers")!!
        store = store2; active = created.id
        assertEquals("Numbers", active)
        // switch back to Default
        active = "Default"
        // delete the active pack -> fallback to the first remaining
        val (store3, active3) = Settings.deletePackOp(store, "Default", active)
        assertEquals("Numbers", active3)
        assertEquals(listOf("Numbers"), Settings.decodePacks(store3).map { it.id })
    }

    // ---- per-pack step icon keys: stepicon_<pack>_<bucket> ----

    @Test fun packStepIconKey_coercesTheBucketInto0to160() {
        assertEquals("stepicon_Default_0", Settings.packStepIconKey("Default", 0))
        assertEquals("stepicon_Numbers_40", Settings.packStepIconKey("Numbers", 40))
        assertEquals("stepicon_Numbers_160", Settings.packStepIconKey("Numbers", 160))
        assertEquals("stepicon_Numbers_0", Settings.packStepIconKey("Numbers", -10))
        assertEquals("stepicon_Numbers_160", Settings.packStepIconKey("Numbers", 170))
    }

    @Test fun parseStepIconKey_distinguishesLegacyGlobalKeysFromPackKeys() {
        assertEquals(null to 40, Settings.parseStepIconKey("stepicon_40"))                  // v2.0 global key
        assertEquals("Default" to 40, Settings.parseStepIconKey("stepicon_Default_40"))     // v2.1 pack key
        assertEquals("My_Pack" to 160, Settings.parseStepIconKey("stepicon_My_Pack_160"))   // underscored pack id
        assertNull(Settings.parseStepIconKey("stepicon_junk"))
        assertNull(Settings.parseStepIconKey("volume_step_40"))
        assertNull(Settings.parseStepIconKey("custom_glyphs"))
    }

    // ---- first-read bootstrap: global stepicon_<bucket> keys move into the "Default" pack ----

    @Test fun bootstrapMigration_createsTheDefaultRegistry_andMovesGlobalKeys() {
        val prefs = mapOf(
            "stepicon_0" to "00ff",
            "stepicon_160" to "aa55",
            "volume_step_30" to "custom:heart",     // legacy glyph id: migrates lazily into the ACTIVE pack, not here
            "custom_glyphs" to "heart|200|ff",
            "brightness" to 200,
        )
        val (store, moves) = Settings.bootstrapPackMigration(prefs)
        assertEquals(listOf(Settings.VolumePack("Default", "Default")), Settings.decodePacks(store))
        assertEquals(listOf("stepicon_0" to "stepicon_Default_0", "stepicon_160" to "stepicon_Default_160"), moves)
    }

    @Test fun bootstrapMigration_ignoresPackKeysAndNonStepKeys() {
        val (store, moves) = Settings.bootstrapPackMigration(
            mapOf("stepicon_Default_40" to "ff", "stepicon_junk" to "x"))
        assertEquals(listOf(Settings.VolumePack("Default", "Default")), Settings.decodePacks(store))
        assertTrue(moves.isEmpty())
    }

    @Test fun bootstrapMigration_emptyPrefsStillBootstrapsDefault() {
        val (store, moves) = Settings.bootstrapPackMigration(emptyMap<String, Any>())
        assertEquals(listOf("Default"), Settings.decodePacks(store).map { it.id })
        assertTrue(moves.isEmpty())
    }
}
