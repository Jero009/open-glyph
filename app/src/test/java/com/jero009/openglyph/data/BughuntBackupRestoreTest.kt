package com.jero009.openglyph.data

import com.jero009.openglyph.matrix.hexOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bug hunt (v2.3.5): restoring a backup on a fresh install. The bootstrap always registers a
 *  local "Default" pack, so [mergePacksOp] classified the file's Default pack as "known" and
 *  silently dropped its drawn step icons — the primary restore scenario lost data. The restore
 *  must adopt step icons for known-id packs that have NO locally drawn glyphs (and never
 *  overwrite locally drawn ones). */
class BughuntBackupRestoreTest {
    private val hex = hexOf(com.jero009.openglyph.matrix.frameOf(TestBits.HEART))

    private fun pack(id: String, active: Boolean = false, vararg buckets: Int) =
        BackupPack(id, id, active, buckets.associate { it to hex })

    @Test fun freshInstall_adoptsStepsOfTheKnownButLocallyEmptyDefaultPack() {
        // merged registry after the bootstrap: "Default" is known, nothing drawn locally yet
        val (registry, _) = mergePacksOp("Default|Default", listOf(pack("Default", true, 40, 100)))
        assertEquals(listOf("Default"), Settings.decodePacks(registry).map { it.id })   // registry unchanged

        val adopt = adoptablePackSteps(listOf(pack("Default", true, 40, 100)),
            knownIds = setOf("Default"), drawnIds = emptySet())
        assertEquals(listOf("Default"), adopt.map { it.id })
        assertEquals(setOf(40, 100), adopt.single().steps.keys)
    }

    @Test fun locallyDrawnPacksKeepTheirGlyphs_theFileNeverOverwrites() {
        val adopt = adoptablePackSteps(listOf(pack("Default", true, 40)),
            knownIds = setOf("Default"), drawnIds = setOf("Default"))
        assertTrue(adopt.isEmpty())
    }

    @Test fun unknownAndNewPacksAreHandledByMergePacksOp_notByTheAdoptPass() {
        val adopt = adoptablePackSteps(listOf(pack("Night"), pack("Default", false, 40)),
            knownIds = setOf("Default"), drawnIds = emptySet())
        assertEquals(listOf("Default"), adopt.map { it.id })
    }

    @Test fun adoptPass_skipsPackEntriesWithoutSteps() {
        val adopt = adoptablePackSteps(listOf(BackupPack("Default", "Default", true, emptyMap())),
            knownIds = setOf("Default"), drawnIds = emptySet())
        assertTrue(adopt.isEmpty())
    }

    @Test fun adoptPass_sanitizesIdsLikeTheMerge_does() {
        val adopt = adoptablePackSteps(listOf(pack("Default|evil")), knownIds = setOf("Default"), drawnIds = emptySet())
        assertTrue(adopt.isEmpty())   // "Default|evil" sanitizes to "Defaultevil", unknown -> not adoptable
    }
}
