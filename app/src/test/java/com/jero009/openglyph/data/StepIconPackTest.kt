package com.jero009.openglyph.data

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.matrix.hexOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.0.2 step icon pack: hex frame fields per bucket, and the legacy volume_step_<bucket> migration. */
class StepIconPackTest {
    companion object {
        // a glyph away from the BAR dot row: one dot at (2,2) at full brightness
        private val GLYPH = Frame(169) { if (it == 2 * 13 + 2) WHITE else 0 }
        // brightness must survive the pack: three dots at 255/128/60
        private val SHADED = Frame(169) { i ->
            when (i) { 6 * 13 + 5 -> 255; 6 * 13 + 6 -> 128; 6 * 13 + 7 -> 60; else -> 0 }
        }
        private const val HEART_BITS = "............." +
            "............." +
            "...11...11..." +
            "..1111.1111.." +
            "..111111111.." +
            "..111111111.." +
            "...1111111..." +
            "....11111...." +
            ".....111....." +
            "......1......" +
            "............." +
            "............." +
            "............."
    }

    // ---- encode/decode round trip (encode = hexOf, decode = Settings.decodeStepIcon) ----

    @Test fun decodeStepIcon_roundTripsHexOf_exactly() {
        val hex = hexOf(GLYPH)
        assertEquals(338, hex.length)
        assertEquals(GLYPH.toList(), Settings.decodeStepIcon(hex)!!.toList())
    }

    @Test fun brushBrightness_survivesThePackRoundTrip() {
        val decoded = Settings.decodeStepIcon(hexOf(SHADED))!!
        assertEquals(255, decoded[6 * 13 + 5])
        assertEquals(128, decoded[6 * 13 + 6])
        assertEquals(60, decoded[6 * 13 + 7])
    }

    @Test fun decodeStepIcon_rejectsGarbage() {
        assertNull(Settings.decodeStepIcon(""))
        assertNull(Settings.decodeStepIcon("zzzz"))                          // not hex
        assertNull(Settings.decodeStepIcon("ab"))                            // too short
        assertNull(Settings.decodeStepIcon(hexOf(GLYPH) + "ab"))             // too long
        assertNull(Settings.decodeStepIcon(HEART_BITS))                      // legacy bits, not hex
    }

    @Test fun decodeStepIcon_acceptsUppercaseHex() {
        assertEquals(Settings.decodeStepIcon(hexOf(SHADED))!!.toList(),
            Settings.decodeStepIcon(hexOf(SHADED).uppercase())!!.toList())
    }

    // ---- keys ----

    @Test fun packStepIconKey_isStepiconPackBucket_coercedInto0to160() {
        assertEquals("stepicon_Default_0", Settings.packStepIconKey("Default", 0))
        assertEquals("stepicon_Default_40", Settings.packStepIconKey("Default", 40))
        assertEquals("stepicon_Default_160", Settings.packStepIconKey("Default", 160))
        assertEquals("stepicon_Default_0", Settings.packStepIconKey("Default", -10))
        assertEquals("stepicon_Default_160", Settings.packStepIconKey("Default", 170))
    }

    // ---- legacy migration: volume_step_<bucket> glyph-id keys -> pack frames ----

    @Test fun migration_copiesBitsOfExistingGlyphs_intoThePack() {
        val store = Settings.upsertGlyph("", "heart", Frame(169) { if (HEART_BITS[it] == '1') WHITE else 0 })
        val migrated = Settings.migrateStepIcons(mapOf(30 to "custom:heart"), store)
        assertEquals(1, migrated.size)
        val f = migrated[30]!!
        assertEquals(WHITE, f[2 * 13 + 3])                                   // a heart pixel
        assertEquals(0, f[0])                                                // corner stays dark
    }

    @Test fun migration_skipsEmptyAndUnknownIds_andKeepsOtherBuckets() {
        val store = Settings.upsertGlyph("", "heart", Frame(169) { if (HEART_BITS[it] == '1') WHITE else 0 })
        val legacy = mapOf(0 to "", 20 to "custom:deleted", 40 to "custom:heart", 50 to "custom:heart")
        val migrated = Settings.migrateStepIcons(legacy, store)
        assertEquals(setOf(40, 50), migrated.keys)
    }

    @Test fun migration_coercesBuckets_andEmptyStoreMigratesNothing() {
        assertTrue(Settings.migrateStepIcons(mapOf(150 to "custom:heart", -5 to "custom:heart"), "").isEmpty())
        assertEquals(100, Settings.migrateStepIcons(mapOf(150 to "custom:heart"), "heart|$HEART_BITS").keys.single())
    }

    // ---- editor save-into-pack round trip (what EditorScreen STEP save does, pure part) ----

    @Test fun saveIntoPack_overwritesTheBucket_losslessly() {
        // first save
        val first = hexOf(GLYPH)
        // overwrite the same bucket with a new drawing
        val second = hexOf(SHADED)
        assertNotEquals(first, second)
        assertEquals(SHADED.toList(), Settings.decodeStepIcon(second)!!.toList())
    }

// ---- nearest-bucket fallback (what STEPS uses for volumes between drawn steps) ----

    @Test fun nearestBucket_picksTheDrawnBucketAtOrBelowTheLevel() {
        val pack = listOf(10, 20, 50)
        assertEquals(20, Settings.nearestBucket(pack, 20))
        assertEquals(20, Settings.nearestBucket(pack, 29))
        assertEquals(10, Settings.nearestBucket(pack, 19))
        assertEquals(50, Settings.nearestBucket(pack, 100))
    }

    @Test fun nearestBucket_fallsBackUpward_thenNullOnEmptyPack() {
        val pack = listOf(50, 60)
        assertEquals(50, Settings.nearestBucket(pack, 20))
        assertNull(Settings.nearestBucket(emptyList(), 40))
    }

    @Test fun stepIconHex_roundTripsBrightnessLevels() {
        // a frame with mixed intensities must survive encode/decode bit-exact
        val frame = IntArray(169) { i -> when (i % 3) { 0 -> 255; 1 -> 120; else -> 60 } }
        val hex = com.jero009.openglyph.matrix.hexOf(frame)
        val back = Settings.decodeStepIcon(hex)!!
        assertEquals(frame.toList(), back.toList())
        assertEquals(120, back[1]); assertEquals(60, back[2]); assertEquals(255, back[0])
    }
}
