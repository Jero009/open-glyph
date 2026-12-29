package com.jero009.openglyph.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// wp:b6m2-text: JVM tests for the text tool's pure mapping logic (TextStore.kt top-level
// helpers). The M1 core (Fonts/Scroll/TextFrame) keeps its own tests; these cover the
// new layer on top: post-substitution budget counting, direction/speed -> M1 parameter
// mapping, and the marquee-vs-scroll path decision.
class TextToolLogicTest {

    // ---- substitutedCount / overBudget (post-substitution budget semantics) ----

    @Test fun substitutedCount_countsAfterSubstitution() {
        // "GLYPH 12:34" with no words = literal length
        assertEquals(11, substitutedCount("GLYPH 12:34", "Ada", 42, "12:34"))
        // {time} expands to the HH:MM value passed in
        assertEquals(9, substitutedCount("Hey {time}", "Ada", 42, "12:34"))
        // %battery becomes "<n>%" (unit included); {sender} becomes the sender name
        assertEquals(2, substitutedCount("%battery", "Ada", 4, "12:34"))
        assertEquals(3, substitutedCount("{sender}", "Ada", 42, "12:34"))
        // unknown characters stay literal
        assertEquals(5, substitutedCount("a{b}c", "Ada", 42, "12:34"))
    }

    @Test fun overBudget_rejectsOnlyOverSixteenAfterSubstitution() {
        // 16 substituted chars exactly = fits (e.g. "%battery" x8 = 16)
        assertFalse(overBudget("%battery".repeat(8), "Ada", 4, "12:34"))
        // exactly 16: "{time}" (5) + 11 literals
        assertFalse(overBudget("{time}aaaaaaaaaaa", "Ada", 42, "12:34"))
        // 17 substituted chars = over
        assertTrue(overBudget("{time}aaaaaaaaaaaa", "Ada", 42, "12:34"))
        // a short template can overflow through the words
        assertTrue(overBudget("{sender}xx", "VeryLongSenderName", 42, "12:34"))
        // empty is fine
        assertFalse(overBudget("", "Ada", 42, "12:34"))
    }

    // ---- speed mapping (1..5 ticks -> Scroll.kt dots/second + frame interval) ----

    @Test fun speedMapping_spansTwoToTenDotsPerSecond() {
        assertEquals(2, speedDotsPerSec(1))
        assertEquals(6, speedDotsPerSec(3))
        assertEquals(10, speedDotsPerSec(5))
        // clamped outside 1..5
        assertEquals(2, speedDotsPerSec(0))
        assertEquals(10, speedDotsPerSec(9))
    }

    @Test fun previewTick_isAWholeFrameInterval() {
        assertEquals(500L, previewTickMs(1))
        assertEquals(100L, previewTickMs(5))
        assertTrue(previewTickMs(3) > 0)
    }

    // ---- direction segmented <-> ScrollDir mapping ----

    @Test fun directionMapping_roundTripsTheFourOptions() {
        assertEquals(ScrollDir.L, dirFor(0))
        assertEquals(ScrollDir.R, dirFor(1))
        assertEquals(ScrollDir.U, dirFor(2))
        assertEquals(ScrollDir.D, dirFor(3))
        // out-of-range index is clamped, never crashes
        assertEquals(ScrollDir.L, dirFor(-1))
        assertEquals(ScrollDir.D, dirFor(99))
        DIR_OPTIONS.forEachIndexed { ix, d -> assertEquals(ix, dirOptionIndex(d)) }
    }

    // ---- marquee-vs-scroll path decision ----

    @Test fun usesSdkMarquee_onlyForTheClassicRightToLeftDirection() {
        assertTrue(usesSdkMarquee(ScrollDir.L))
        assertFalse(usesSdkMarquee(ScrollDir.R))
        assertFalse(usesSdkMarquee(ScrollDir.U))
        assertFalse(usesSdkMarquee(ScrollDir.D))
    }

    @Test fun scroll_acceptsTheMappedSpeedLevels_inEveryDirection() {
        // the mapping output must be valid input for the M1 core, all 4 directions
        for (level in 1..5) {
            for (d in DIR_OPTIONS) {
                val f = scroll("HI", PIXEL, d, speedDotsPerSec(level), 500L, 13)
                assertEquals(169, f.size)
            }
        }
    }
}
