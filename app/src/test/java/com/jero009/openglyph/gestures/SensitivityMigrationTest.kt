package com.jero009.openglyph.gestures

import com.jero009.openglyph.games.gameShakeThreshold
import org.junit.Assert.assertEquals
import org.junit.Test

/** Audit Task 3: ONE stored sensitivity (`shake_sensitivity`). The games player maps it to
 *  absolute-magnitude thresholds (30/25/20 - a DIFFERENT scale from the per-sample delta
 *  thresholds 15/10/7 the gesture pipeline uses; never pass those to a magnitude check,
 *  gravity ~9.8 would fire constantly). The legacy `wp:b5_sensitivity` key migrates forward:
 *  copy when the shared key is absent; when both exist the shared key wins (deterministic,
 *  no silent drop); nothing stored is a no-op. */
class SensitivityMigrationTest {

    @Test fun gameShakeThreshold_mapsTheThreeSensitivities() {
        assertEquals(30f, gameShakeThreshold(Sensitivity.FIRM), 1e-6f)
        assertEquals(25f, gameShakeThreshold(Sensitivity.MEDIUM), 1e-6f)
        assertEquals(20f, gameShakeThreshold(Sensitivity.GENTLE), 1e-6f)
    }

    @Test fun migration_b5Set_shakeAbsent_copiesForward() {
        assertEquals("gentle", migratedSensitivity(b5 = "gentle", shake = null))
        assertEquals("firm", migratedSensitivity(b5 = "firm", shake = null))
        assertEquals("medium", migratedSensitivity(b5 = "medium", shake = null))
    }

    @Test fun migration_bothSet_sharedKeyWins_b5Dropped() {
        // the shared key already has a value: nothing to copy (the caller removes b5)
        assertEquals(null, migratedSensitivity(b5 = "firm", shake = "gentle"))
        assertEquals(null, migratedSensitivity(b5 = "medium", shake = "medium"))
    }

    @Test fun migration_nothingStored_noOp() {
        assertEquals(null, migratedSensitivity(b5 = null, shake = null))
    }
}
