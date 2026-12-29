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

    // ---- shake detection: replaced in WP-A1 by gestures/ShakePipeline (see gestures/ tests) ----

    // ---- shakeFlashMs: static 2 s, animated one full cycle capped ----

    @Test fun flashDuration_nullAndSingleFrameAreStatic4s() {
        assertEquals(4000L, shakeFlashMs(null))
        assertEquals(4000L, shakeFlashMs(glyphOf(1, uniformMs = 1000)))
        assertEquals(4000L, shakeFlashMs(glyphOf(1, durs = listOf(2000))))
    }

    @Test fun flashDuration_animatedGlyphPlaysItsOwnCycle_orLoopsTo4s() {
        assertEquals(4000L, shakeFlashMs(glyphOf(3, durs = listOf(100, 200, 300))))  // 600 ms cycle -> loops to 4 s
        assertEquals(4000L, shakeFlashMs(glyphOf(2, uniformMs = 200)))               // 400 ms cycle -> loops to 4 s
        // store v4 caps frames at 2000 ms: 2000+2000+1000 = 5000 >= 4 s plays once
        assertEquals(5000L, shakeFlashMs(glyphOf(3, durs = listOf(2000, 2000, 1000))))
    }

    @Test fun flashDuration_perFrameDurationsClamp_thenTotalCaps() {
        // each frame clamps to 20..2000 before summing: a 1 ms or 9999 ms frame cannot skew the cycle
        assertEquals(4000L, shakeFlashMs(glyphOf(2, durs = listOf(1, 9999))))        // 20+2000=2020 -> loops to 4 s
        // 9 frames x 2000 ms = 18000 -> capped at 15000
        assertEquals(15000L, shakeFlashMs(glyphOf(9, durs = List(9) { 2000 })))
    }

    // ---- shakeFrameIndex: cumulative walk, -1 after the cycle ----

    @Test fun frameIndex_singleFrameAlwaysZero() {
        val g = glyphOf(1)
        assertEquals(0, shakeFrameIndex(g, 0L))
        assertEquals(0, shakeFrameIndex(g, 99999L))
    }

    @Test fun frameIndex_walksCumulativeDurations_thenLoopsBelow4s() {
        val g = glyphOf(3, durs = listOf(100, 200, 300))   // 600 ms cycle, loops to 4 s
        assertEquals(0, shakeFrameIndex(g, 0L))
        assertEquals(0, shakeFrameIndex(g, 99L))
        assertEquals(1, shakeFrameIndex(g, 100L))
        assertEquals(1, shakeFrameIndex(g, 299L))
        assertEquals(2, shakeFrameIndex(g, 300L))
        assertEquals(2, shakeFrameIndex(g, 599L))
        assertEquals(0, shakeFrameIndex(g, 600L))          // loops: cycle restarts
        assertEquals(1, shakeFrameIndex(g, 700L))
        assertEquals(0, shakeFrameIndex(g, 3600L))         // 3600 % 600 = 0 -> first frame, inside 4 s
        assertEquals(2, shakeFrameIndex(g, 3999L))         // last frame right before the 4 s release
        assertEquals(-1, shakeFrameIndex(g, 4000L))        // window over, release
    }

    @Test fun frameIndex_singlePassWhenCycleReaches4s() {
        val g = glyphOf(3, durs = listOf(2000, 2000, 1000)) // 5000 ms >= 4 s: plays ONCE, no loop
        assertEquals(0, shakeFrameIndex(g, 1999L))
        assertEquals(1, shakeFrameIndex(g, 2000L))
        assertEquals(2, shakeFrameIndex(g, 4000L))
        assertEquals(2, shakeFrameIndex(g, 4999L))
        assertEquals(-1, shakeFrameIndex(g, 5000L))
        assertEquals(-1, shakeFrameIndex(g, 9000L))        // no wraparound past the single pass
    }

    @Test fun frameIndex_clampsMatchFlashDuration() {
        // the walk must use the same per-frame clamp as shakeFlashMs or the hold releases early/late
        val g = glyphOf(2, durs = listOf(1, 9999))         // clamped 20+2000 = 2020 < 4 s -> loops
        assertEquals(4000L, shakeFlashMs(g))
        assertEquals(0, shakeFrameIndex(g, 19L))
        assertEquals(1, shakeFrameIndex(g, 20L))
        assertEquals(0, shakeFrameIndex(g, 2020L))         // wrapped to the first frame
        assertEquals(-1, shakeFrameIndex(g, 4000L))
    }

    // ---- uniform-duration glyphs walk at frameDurMs ----

    @Test fun frameIndex_uniformDurations() {
        val g = glyphOf(3, uniformMs = 200)                // 600 ms cycle -> loops to 4 s
        assertEquals(0, shakeFrameIndex(g, 199L))
        assertEquals(1, shakeFrameIndex(g, 200L))
        assertEquals(2, shakeFrameIndex(g, 400L))
        assertEquals(0, shakeFrameIndex(g, 600L))
        assertEquals(-1, shakeFrameIndex(g, 4000L))
    }

    // ---- chargeBucket fine mode: every percent its own bucket ----

    @Test fun chargeBucket_fineModeUsesTheExactPercent() {
        assertEquals(44, chargeBucket(44, fine = true))
        assertEquals(7, chargeBucket(7, fine = true))
        assertEquals(0, chargeBucket(0, fine = true))
        assertEquals(100, chargeBucket(100, fine = true))
        assertEquals(100, chargeBucket(130, fine = true))
        assertEquals(0, chargeBucket(-3, fine = true))
        // coarse default unchanged
        assertEquals(50, chargeBucket(55))
    }

    // ---- row labels: bucket 100 is exactly 100%, not 100-110% ----

    @Test fun bucketLabels_topBucketIsExactly100() {
        assertEquals("0-9%", chargeBucketLabel(0))
        assertEquals("40-49%", chargeBucketLabel(40))
        assertEquals("90-99%", chargeBucketLabel(90))
        assertEquals("100%", chargeBucketLabel(100))
    }

    @Test fun bucketLabels_fineModeLabelsEachPercent() {
        assertEquals("0%", chargeBucketLabel(0, fine = true))
        assertEquals("44%", chargeBucketLabel(44, fine = true))
        assertEquals("100%", chargeBucketLabel(100, fine = true))
    }

    // ---- storage keys: chargeicon_<pack>_<bucket> (bucket stored EXACTLY as asked: the mode
    // decides the granularity - coarse callers pass multiples of 10, fine callers any 0..100) ----

    @Test fun packChargeIconKey_clampsTheBucketTo0to100() {
        assertEquals("chargeicon_Default_0", Settings.packChargeIconKey("Default", 0))
        assertEquals("chargeicon_Numbers_44", Settings.packChargeIconKey("Numbers", 44))
        assertEquals("chargeicon_Numbers_40", Settings.packChargeIconKey("Numbers", 40))
        assertEquals("chargeicon_Numbers_100", Settings.packChargeIconKey("Numbers", 100))
        assertEquals("chargeicon_Numbers_0", Settings.packChargeIconKey("Numbers", -5))
        assertEquals("chargeicon_Numbers_100", Settings.packChargeIconKey("Numbers", 170))
    }

    @Test fun parseChargeIconKey_onlyAcceptsPackScopedKeys() {
        assertEquals("Default" to 40, Settings.parseChargeIconKey("chargeicon_Default_40"))
        assertEquals("My_Pack" to 44, Settings.parseChargeIconKey("chargeicon_My_Pack_44"))   // fine bucket
        assertEquals("My_Pack" to 100, Settings.parseChargeIconKey("chargeicon_My_Pack_160")) // clamped
        assertNull(Settings.parseChargeIconKey("chargeicon_40"))            // no pack segment
        assertNull(Settings.parseChargeIconKey("chargeicon_junk"))
        assertNull(Settings.parseChargeIconKey("stepicon_Default_40"))      // volume domain
        assertNull(Settings.parseChargeIconKey("custom_glyphs"))
    }
    @Test fun isFacingDown_faceDownOnly() {
        assertTrue(isFacingDown(0.3f, -0.5f, -9.7f))    // face down on a table
        assertTrue(isFacingDown(2f, -2f, -7f))          // slightly tilted, still face down
        assertFalse(isFacingDown(-1f, 1f, 9.6f))        // face UP on a table - must NOT fire (2.6.4)
        assertFalse(isFacingDown(0f, 0f, 9.8f))         // face up, flat
        assertFalse(isFacingDown(0f, 0f, 0f))           // standing upright (no gravity on z)
        assertFalse(isFacingDown(9.6f, 0f, -0.5f))      // on its side
        assertFalse(isFacingDown(0f, 8f, -3f))          // leaning on an edge
    }

    @Test fun chargeIconRefToGlyphId_stripsPrefixOnly() {
        assertEquals("80", Settings.chargeIconRefToGlyphId("custom:80"))
        assertNull(Settings.chargeIconRefToGlyphId("custom:"))
        assertNull(Settings.chargeIconRefToGlyphId(""))
        assertNull(Settings.chargeIconRefToGlyphId("builtin:full"))
    }

    // ---- WP-fix-shake: an empty bucket must NOT degrade to the plain percent number ----

    @Test fun playbackBucket_fullPack_neverFallsBackToTheNumber() {
        // every coarse bucket drawn: every level resolves to its own bucket, never null
        val drawn = (0..100 step 10).toList()
        for (level in 1..100) {
            val b = playbackBucket(drawn, chargeBucket(level))
            assertTrue("level $level fell back to the number", b != null)
            assertEquals(chargeBucket(level), b)
        }
        // fine mode: every percent drawn, every level hits its own bucket
        val fine = (0..100).toList()
        for (level in 1..100)
            assertEquals(level, playbackBucket(fine, chargeBucket(level, fine = true)))
        assertEquals(100, playbackBucket(fine, chargeBucket(130, fine = true)))
    }

    @Test fun playbackBucket_sparsePack_playsNearestDrawnBucket() {
        val drawn = listOf(0, 60)
        // coarse: level 30 -> bucket 30, nearest drawn at or below is 0
        assertEquals(0, playbackBucket(drawn, chargeBucket(30)))
        // coarse: level 95 -> bucket 90, nearest at or below is 60
        assertEquals(60, playbackBucket(drawn, chargeBucket(95)))
        // above the last drawn bucket (bucket 100): clamps to the highest drawn
        assertEquals(60, playbackBucket(drawn, chargeBucket(100)))
        // below every drawn bucket: the lowest drawn one (40)
        assertEquals(40, playbackBucket(listOf(40, 80), chargeBucket(20)))
        // a completely empty pack still falls back to the number (null)
        assertNull(playbackBucket(emptyList(), 50))
    }
}
