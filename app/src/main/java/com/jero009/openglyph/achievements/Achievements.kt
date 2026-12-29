package com.jero009.openglyph.achievements

/**
 * WP-B15 local achievements - the PURE half (thresholds + progress; JVM tested, no android.*).
 * Persistence lives in [AchievementStore]; the UI in AchievementScreen only renders derived
 * state. LOCAL-ONLY: counters count local usage, thresholds unlock the three bundled bonus
 * designs, nothing here touches network/purchases and NOTHING already shipped becomes gated.
 */

/** One local counter with its integrator-approved threshold (exact crossing unlocks). */
enum class Counter(val threshold: Long) {
    SHOW_MINUTES(300),        // visualizer run minutes
    ALERT_FIRES(100),         // B4 alert jobs posted
    SHAKES(50),               // ChargeShake fires (tracked; unlocks nothing yet)
    DESIGNS_CREATED(10),      // editor saves
    PRESETS_SWITCHED(25),     // Presets.applyAlwaysOn (tracked; unlocks nothing yet)
}

object Achievements {
    /** Exact-crossing unlock: a counter is unlocked from the threshold value itself on. */
    fun unlocked(value: Long, threshold: Long): Boolean = value >= threshold

    /** Display progress 0.0..1.0, clamped so over-threshold counters show a FULL bar. */
    fun progressFraction(value: Long, threshold: Long): Double =
        if (threshold <= 0) 1.0 else (value.toDouble() / threshold).coerceIn(0.0, 1.0)

    // ---- the three bundled bonus designs, one per counter (shakes/presets unlock nothing yet) ----
    const val FROSTFALL_ID = "frostfall"   // <- 300 show minutes
    const val EMBERLINE_ID = "emberline"   // <- 100 alert fires
    const val BLOOMWAVE_ID = "bloomwave"   // <- 10 designs created

    fun frostfallUnlocked(showMinutes: Long) = unlocked(showMinutes, Counter.SHOW_MINUTES.threshold)
    fun emberlineUnlocked(alertFires: Long) = unlocked(alertFires, Counter.ALERT_FIRES.threshold)
    fun bloomwaveUnlocked(designsCreated: Long) = unlocked(designsCreated, Counter.DESIGNS_CREATED.threshold)

    /** Pure (JVM tested): the bonus design ids still LOCKED at these counter values. The gallery
     *  browse list and the presets slot picker exclude exactly these (the achievements screen is
     *  the reveal surface); everything else - including everything shipped before B15 - stays. */
    fun lockedBonusIds(showMinutes: Long, alertFires: Long, designsCreated: Long): Set<String> {
        val locked = LinkedHashSet<String>()
        if (!frostfallUnlocked(showMinutes)) locked += FROSTFALL_ID
        if (!emberlineUnlocked(alertFires)) locked += EMBERLINE_ID
        if (!bloomwaveUnlocked(designsCreated)) locked += BLOOMWAVE_ID
        return locked
    }

    /** Pure (JVM tested): convenience for [Map]-keyed counters (AchievementStore.counters shape). */
    fun lockedBonusIds(counters: Map<Counter, Long>): Set<String> =
        lockedBonusIds(counters[Counter.SHOW_MINUTES] ?: 0L, counters[Counter.ALERT_FIRES] ?: 0L,
            counters[Counter.DESIGNS_CREATED] ?: 0L)

    /** Pure (JVM tested): ids minus the locked bonus designs, order preserved. */
    fun withoutLockedBonus(ids: List<String>, locked: Set<String>): List<String> =
        ids.filter { it !in locked }
}
