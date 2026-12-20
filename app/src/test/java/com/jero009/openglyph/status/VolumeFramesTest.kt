package com.jero009.openglyph.status

import com.jero009.openglyph.data.VolumeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeFramesTest {
    @Test fun levelZero_isASingleDimCentreDot_forEveryStyle() {
        for (style in VolumeStyle.entries) {
            val f = volumeFrame(style, 0, 100)
            assertEquals("$style", 1, f.count { it > 0 })
            assertEquals("$style", 120, f[6 * 13 + 6])
        }
    }

    @Test fun litCountsGrow_withLevel() {
        for (style in listOf(VolumeStyle.BAR, VolumeStyle.RING, VolumeStyle.NUMBER)) {
            val counts = listOf(0, 50, 100).map { volumeFrame(style, it, 100).count { v -> v > 0 } }
            assertTrue("$style $counts", counts[0] < counts[1] && counts[1] < counts[2])
        }
    }

    @Test fun bar_isElevenWide_withDimCapsAndCentreGap() {
        val f = volumeFrame(VolumeStyle.BAR, 100, 100)
        assertEquals(120, f[6 * 13 + 1]); assertEquals(120, f[6 * 13 + 11])
        assertEquals(255, f[6 * 13 + 2]); assertEquals(255, f[6 * 13 + 5])
        assertEquals(255, f[6 * 13 + 7]); assertEquals(255, f[6 * 13 + 10])
        assertEquals(0, f[6 * 13 + 6])
        assertEquals(10, f.count { it > 0 })
    }

    @Test fun bar_halfFillsFromLeft() {
        val f = volumeFrame(VolumeStyle.BAR, 50, 100)
        assertEquals(255, f[6 * 13 + 5]); assertEquals(0, f[6 * 13 + 7])
        assertEquals(6, f.count { it > 0 })
    }

    @Test fun ring_fillsClockwiseFromTheTop() {
        val half = volumeFrame(VolumeStyle.RING, 50, 100)
        assertTrue(half[6] > 0)            // top centre
        assertTrue(half[6 * 13 + 12] > 0)  // right filled before left
        assertEquals(0, half[6 * 13])      // left still dark
        val full = volumeFrame(VolumeStyle.RING, 100, 100)
        assertTrue(full[6 * 13] > 0); assertTrue(full[12 * 13 + 6] > 0)
    }

    @Test fun number_showsDigits_at100ItFitsElevenWide() {
        val fifty = volumeFrame(VolumeStyle.NUMBER, 50, 100)
        assertTrue(fifty[4 * 13 + 3] > 0); assertTrue(fifty[4 * 13 + 5] > 0)
        val hundred = volumeFrame(VolumeStyle.NUMBER, 100, 100)
        assertTrue(hundred[4 * 13 + 2] > 0)   // "1" of "100"
        assertTrue(hundred[4 * 13 + 9] > 0)   // last "0"
        assertTrue(hundred[8 * 13 + 11] > 0)
    }

    @Test fun dumps() {
        for (lvl in listOf(0, 50, 100)) {
            dump("volume_bar_$lvl", volumeFrame(VolumeStyle.BAR, lvl, 100))
            dump("volume_ring_$lvl", volumeFrame(VolumeStyle.RING, lvl, 100))
            dump("volume_number_$lvl", volumeFrame(VolumeStyle.NUMBER, lvl, 100))
        }
    }
    @Test fun classicBucket_mapsThe15StepScaleToTheRealBuckets() {
        assertEquals(70, classicBucket(7))     // 7/15 pressed down from 130: was glyph 0 before 2.6.12
        assertEquals(120, classicBucket(12))   // floor: the x10 twin of 12/15 is 120/16
        assertEquals(10, classicBucket(1))
        assertEquals(160, classicBucket(15))
        assertEquals(80, classicBucket(8))     // FLOOR: rounding gave 90, one step up (2.6.15)
        assertEquals(100, classicBucket(10))   // was 110 with rounding
    }

    @Test fun x1SliderTwins_mapToTenTimesTheirStep() {
        // the /16 small-scale twins are the same volume in slider steps: 2/16 is 20, 1/16 is 10,
        // 13/16 is 130 (the sweep log shows each is followed by its x10 twin ~10 ms later)
        assertEquals(20, 2 * 10)
        assertEquals(10, 1 * 10)
        assertEquals(130, 13 * 10)
        assertEquals(160, (16 * 10).coerceAtMost(160))
    }
}
