package com.jero009.openglyph.achievements

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-B15 local achievements (JVM-pure): exact threshold crossings, clamped progress
 * fractions, the tolerant counter reader on corrupt input, and counter round-trips.
 * No android.* here: everything under test lives in the pure [Achievements] +
 * [AchievementStore] map-level ops.
 */
class AchievementsTest {

    // ---- thresholds are the integrator-approved values ----

    @Test
    fun thresholds_matchSpec() {
        assertEquals(300L, Counter.SHOW_MINUTES.threshold)
        assertEquals(100L, Counter.ALERT_FIRES.threshold)
        assertEquals(50L, Counter.SHAKES.threshold)
        assertEquals(10L, Counter.DESIGNS_CREATED.threshold)
        assertEquals(25L, Counter.PRESETS_SWITCHED.threshold)
    }

    @Test
    fun unlocked_crossesAtExactCount() {
        assertFalse(Achievements.unlocked(299L, 300L))
        assertTrue(Achievements.unlocked(300L, 300L))
        assertTrue(Achievements.unlocked(301L, 300L))
        assertFalse(Achievements.unlocked(99L, 100L))
        assertTrue(Achievements.unlocked(100L, 100L))
    }

    @Test
    fun progressFraction_isClampedForDisplay() {
        assertEquals(0.0, Achievements.progressFraction(0L, 300L), 1e-9)
        assertEquals(0.5, Achievements.progressFraction(150L, 300L), 1e-9)
        assertEquals(1.0, Achievements.progressFraction(300L, 300L), 1e-9)
        // over-threshold counters show a FULL bar (mockup: 31/25, bar full)
        assertEquals(1.0, Achievements.progressFraction(31L, 25L), 1e-9)
    }

    // ---- tolerant reader: corrupted counters read as 0, never crash ----

    @Test
    fun reader_corruptValuesReadAsZero() {
        val garbage = mapOf(
            AchievementStore.key(Counter.SHOW_MINUTES) to "not-a-number",
            AchievementStore.key(Counter.ALERT_FIRES) to null,
            AchievementStore.key(Counter.SHAKES) to listOf(1, 2),
        )
        assertEquals(0L, AchievementStore.readCounter(garbage, Counter.SHOW_MINUTES))
        assertEquals(0L, AchievementStore.readCounter(garbage, Counter.ALERT_FIRES))
        assertEquals(0L, AchievementStore.readCounter(garbage, Counter.SHAKES))
        assertEquals(0L, AchievementStore.readCounter(emptyMap(), Counter.DESIGNS_CREATED))
    }

    @Test
    fun reader_negativeClampsToZero_numericReads() {
        assertEquals(0L, AchievementStore.readCounter(
            mapOf(AchievementStore.key(Counter.SHAKES) to -5), Counter.SHAKES))
        assertEquals(7L, AchievementStore.readCounter(
            mapOf(AchievementStore.key(Counter.SHAKES) to 7), Counter.SHAKES))
        assertEquals(7L, AchievementStore.readCounter(
            mapOf(AchievementStore.key(Counter.SHAKES) to 7L), Counter.SHAKES))
    }

    // ---- pure bump ops round-trip ----

    @Test
    fun bumpOp_roundTrip() {
        var counters = AchievementStore.readCounters(emptyMap())
        counters = AchievementStore.bumpOp(counters, Counter.SHOW_MINUTES, 299)
        assertEquals(299L, counters[Counter.SHOW_MINUTES])
        counters = AchievementStore.bumpOp(counters, Counter.SHOW_MINUTES, 1)
        assertEquals(300L, counters[Counter.SHOW_MINUTES])   // exact crossing lands in the store
        assertTrue(Achievements.unlocked(counters[Counter.SHOW_MINUTES]!!,
            Counter.SHOW_MINUTES.threshold))
        counters = AchievementStore.bumpOp(counters, Counter.ALERT_FIRES, 1)
        assertEquals(mapOf(
            Counter.SHOW_MINUTES to 300L, Counter.ALERT_FIRES to 1L,
            Counter.SHAKES to 0L, Counter.DESIGNS_CREATED to 0L, Counter.PRESETS_SWITCHED to 0L,
        ), counters)
    }

    @Test
    fun bumpOp_ignoresNonPositiveAndSaturates() {
        val counters = AchievementStore.readCounters(emptyMap())
        assertEquals(0L, AchievementStore.bumpOp(counters, Counter.SHAKES, 0)[Counter.SHAKES])
        assertEquals(0L, AchievementStore.bumpOp(counters, Counter.SHAKES, -3)[Counter.SHAKES])
        assertEquals(Long.MAX_VALUE, AchievementStore.bumpOp(
            mapOf(Counter.SHAKES to Long.MAX_VALUE), Counter.SHAKES, 10)[Counter.SHAKES])
    }

    // ---- bonus design unlock mapping (shakes + presets unlock nothing yet) ----

    @Test
    fun bonusDesigns_unlockFromTheirCountersAtExactCounts() {
        assertFalse(Achievements.frostfallUnlocked(299L))
        assertTrue(Achievements.frostfallUnlocked(300L))
        assertFalse(Achievements.emberlineUnlocked(99L))
        assertTrue(Achievements.emberlineUnlocked(100L))
        assertFalse(Achievements.bloomwaveUnlocked(9L))
        assertTrue(Achievements.bloomwaveUnlocked(10L))
    }

    // ---- locked bonus designs stay out of the gallery/slot-picker lists (integrator fix) ----

    @Test
    fun lockedBonusIds_freshInstallLocksAllThree() {
        assertEquals(setOf("frostfall", "emberline", "bloomwave"),
            Achievements.lockedBonusIds(AchievementStore.readCounters(emptyMap())))
    }

    @Test
    fun lockedBonusIds_exactCrossingReleasesEach() {
        // frostfall unlocked at exactly 300, the other two still locked
        assertEquals(setOf("emberline", "bloomwave"),
            Achievements.lockedBonusIds(300L, 0L, 0L))
        assertEquals(setOf("frostfall", "bloomwave"),
            Achievements.lockedBonusIds(299L, 100L, 0L))
        assertEquals(emptySet<String>(), Achievements.lockedBonusIds(300L, 100L, 10L))
    }

    @Test
    fun browseListLockedFilter_lockedAbsent_presentOnceUnlocked() {
        val ids = com.jero009.openglyph.designs.Designs.all.map { it.id }
        val fresh = Achievements.withoutLockedBonus(ids, Achievements.lockedBonusIds(0L, 0L, 0L))
        assertFalse("frostfall" in fresh); assertFalse("emberline" in fresh); assertFalse("bloomwave" in fresh)
        // everything shipped before B15 is untouched
        assertTrue("snowman" in fresh); assertTrue("classic" in fresh)
        val all = Achievements.withoutLockedBonus(ids, Achievements.lockedBonusIds(300L, 100L, 10L))
        assertTrue("frostfall" in all); assertTrue("emberline" in all); assertTrue("bloomwave" in all)
        assertEquals(ids, all)
    }
}
