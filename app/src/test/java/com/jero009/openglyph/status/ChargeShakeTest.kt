package com.jero009.openglyph.status

import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.ui.chargeBucketLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.6 charging shake percent pack: bucketing, shake detection math, one-cycle playback, keys. */
class ChargeShakeTest {
    companion object {
        private fun glyphOf(frames: Int, durs: List<Int>? = null, uniformMs: Int = 200) =
            CustomGlyph("custom:t", "t", List(frames) { i -> IntArray(169) { i } }, uniformMs, durs)
    }

    // ---- chargeBucket: percent -> 0..100 step 10 ----

    @Test fun chargeBucket_floorsToStepsOf10() {
        assertEquals(0, chargeBucket(0))
        assertEquals(0, chargeBucket(7))
        assertEquals(10, chargeBucket(10))
        assertEquals(10, chargeBucket(15))
        assertEquals(50, chargeBucket(55))
        assertEquals(90, chargeBucket(95))
        assertEquals(100, chargeBucket(100))
    }

    @Test fun chargeBucket_hostileValuesCoerce() {
        assertEquals(0, chargeBucket(-3))
        assertEquals(0, chargeBucket(Int.MIN_VALUE / 10))
        assertEquals(100, chargeBucket(130))
        assertEquals(100, chargeBucket(Int.MAX_VALUE / 10))
    }

    // ---- shakeDetected: threshold + refractory window ----

    @Test fun shakeDetection_needsPeakAboveThreshold() {
        assertTrue(shakeDetected(20f, 0L, 2000L))
        assertTrue(shakeDetected(15.1f, 0L, 2000L))
        assertFalse(shakeDetected(15f, 0L, 2000L))     // exactly at threshold: not a shake
        assertFalse(shakeDetected(10f, 0L, 2000L))     // pocket wiggle on the cable
    }

    @Test fun shakeDetection_respectsTheRefractoryWindow() {
        assertFalse(shakeDetected(30f, 1000L, 2000L))  // second spike inside 1.5 s window
        assertTrue(shakeDetected(30f, 1000L, 2600L))   // after the window a new shake fires
        assertTrue(shakeDetected(30f, 0L, 1500L))      // exactly at the window edge fires
    }

    // ---- shakeFlashMs: static 2 s, animated one full cycle capped ----

    @Test fun flashDuration_nullAndSingleFrameAreStatic2s() {
        assertEquals(2000L, shakeFlashMs(null))
        assertEquals(2000L, shakeFlashMs(glyphOf(1, uniformMs = 1000)))
        assertEquals(2000L, shakeFlashMs(glyphOf(1, durs = listOf(2000))))
    }

    @Test fun flashDuration_animatedGlyphPlaysItsOwnCycle() {
        assertEquals(600L, shakeFlashMs(glyphOf(3, durs = listOf(100, 200, 300))))
        assertEquals(400L, shakeFlashMs(glyphOf(2, uniformMs = 200)))
    }

    @Test fun flashDuration_perFrameDurationsClamp_thenTotalCaps() {
        // each frame clamps to 20..2000 before summing: a 1 ms or 9999 ms frame cannot skew the cycle
        assertEquals(2020L, shakeFlashMs(glyphOf(2, durs = listOf(1, 9999))))
        // 9 frames x 2000 ms = 18000 -> capped at 15000
        assertEquals(15000L, shakeFlashMs(glyphOf(9, durs = List(9) { 2000 })))
    }

    // ---- shakeFrameIndex: cumulative walk, -1 after the cycle ----

    @Test fun frameIndex_singleFrameAlwaysZero() {
        val g = glyphOf(1)
        assertEquals(0, shakeFrameIndex(g, 0L))
        assertEquals(0, shakeFrameIndex(g, 99999L))
    }

    @Test fun frameIndex_walksCumulativeDurations() {
        val g = glyphOf(3, durs = listOf(100, 200, 300))
        assertEquals(0, shakeFrameIndex(g, 0L))
        assertEquals(0, shakeFrameIndex(g, 99L))
        assertEquals(1, shakeFrameIndex(g, 100L))
        assertEquals(1, shakeFrameIndex(g, 299L))
        assertEquals(2, shakeFrameIndex(g, 300L))
        assertEquals(2, shakeFrameIndex(g, 599L))
        assertEquals(-1, shakeFrameIndex(g, 600L))
        assertEquals(-1, shakeFrameIndex(g, 5000L))
    }

    @Test fun frameIndex_clampsMatchFlashDuration() {
        // the walk must use the same per-frame clamp as shakeFlashMs or the hold releases early/late
        val g = glyphOf(2, durs = listOf(1, 9999))
        assertEquals(2020L, shakeFlashMs(g))
        assertEquals(0, shakeFrameIndex(g, 19L))
        assertEquals(1, shakeFrameIndex(g, 20L))
        assertEquals(-1, shakeFrameIndex(g, 2020L))
    }

    // ---- uniform-duration glyphs walk at frameDurMs ----

    @Test fun frameIndex_uniformDurations() {
        val g = glyphOf(3, uniformMs = 200)
        assertEquals(0, shakeFrameIndex(g, 199L))
        assertEquals(1, shakeFrameIndex(g, 200L))
        assertEquals(2, shakeFrameIndex(g, 400L))
        assertEquals(-1, shakeFrameIndex(g, 600L))
    }

    // ---- row labels: bucket 100 is exactly 100%, not 100-110% ----

    @Test fun bucketLabels_topBucketIsExactly100() {
        assertEquals("0-9%", chargeBucketLabel(0))
        assertEquals("40-49%", chargeBucketLabel(40))
        assertEquals("90-99%", chargeBucketLabel(90))
        assertEquals("100%", chargeBucketLabel(100))
    }

    // ---- storage keys: chargeicon_<pack>_<bucket> ----

    @Test fun packChargeIconKey_coercesTheBucketTo0to100Step10() {
        assertEquals("chargeicon_Default_0", Settings.packChargeIconKey("Default", 0))
        assertEquals("chargeicon_Numbers_40", Settings.packChargeIconKey("Numbers", 44))
        assertEquals("chargeicon_Numbers_50", Settings.packChargeIconKey("Numbers", 55))
        assertEquals("chargeicon_Numbers_100", Settings.packChargeIconKey("Numbers", 100))
        assertEquals("chargeicon_Numbers_0", Settings.packChargeIconKey("Numbers", -5))
        assertEquals("chargeicon_Numbers_100", Settings.packChargeIconKey("Numbers", 170))
    }

    @Test fun parseChargeIconKey_onlyAcceptsPackScopedKeys() {
        assertEquals("Default" to 40, Settings.parseChargeIconKey("chargeicon_Default_40"))
        assertEquals("My_Pack" to 100, Settings.parseChargeIconKey("chargeicon_My_Pack_160"))  // coerced
        assertNull(Settings.parseChargeIconKey("chargeicon_40"))            // no pack segment
        assertNull(Settings.parseChargeIconKey("chargeicon_junk"))
        assertNull(Settings.parseChargeIconKey("stepicon_Default_40"))      // volume domain
        assertNull(Settings.parseChargeIconKey("custom_glyphs"))
    }
}
