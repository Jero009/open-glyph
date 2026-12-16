package com.jero009.openglyph.status

import com.jero009.openglyph.data.VolumeStyle
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2 volume step icons: bucket mapping (11 buckets, step 10) and the glyph + level-dots composite. */
class VolumeStepTest {
    companion object {
        // stand-in step glyph: one dot at (2,2), away from the BAR row
        private val GLYPH = Frame(169) { if (it == 2 * 13 + 2) WHITE else 0 }
    }

    @Test fun bucketMapping_floorToStepsOf10() {
        assertEquals(0, volumeBucket(0, 100))
        assertEquals(0, volumeBucket(5, 100))
        assertEquals(10, volumeBucket(10, 100))
        assertEquals(10, volumeBucket(15, 100))
        assertEquals(50, volumeBucket(50, 100))
        assertEquals(50, volumeBucket(55, 100))
        assertEquals(90, volumeBucket(95, 100))
        assertEquals(100, volumeBucket(100, 100))
    }

    @Test fun bucketMapping_directSliderNumber_cappedAt160() {
        assertEquals(160, volumeBucket(160, 16)) // slider number is the bucket, capped at 160
        assertEquals(120, volumeBucket(120, 16))
        assertEquals(100, volumeBucket(100, 16))
        assertEquals(20, volumeBucket(20, 16))
        assertEquals(10, volumeBucket(10, 16))
        assertEquals(10, volumeBucket(15, 15))   // classic duplicate reports the same slider number
        assertEquals(0, volumeBucket(9, 15))
        assertEquals(0, volumeBucket(0, 15))
        assertEquals(100, volumeBucket(100, 100))
        assertEquals(0, volumeBucket(-3, 100))
        assertEquals(50, volumeBucket(50, 0))
    }

    @Test fun withoutStepGlyph_theLevelBarIsUnchanged() {
        val a = volumeFrame(VolumeStyle.BAR, 40, 100)
        val b = volumeFrame(VolumeStyle.BAR, 40, 100, step = null)
        assertTrue(a.contentEquals(b))
        assertEquals(0, volumeFrame(VolumeStyle.BAR, 40, 100).count { it > 0 } - volumeFrame(VolumeStyle.BAR, 40, 100).count { it > 0 })
    }

    @Test fun stepGlyph_isRenderedBesideTheLevelDots_dotsWin() {
        val base = volumeFrame(VolumeStyle.BAR, 40, 100)
        val f = volumeFrame(VolumeStyle.BAR, 40, 100, step = GLYPH)
        assertEquals(WHITE, f[2 * 13 + 2])                       // the glyph shows
        for (i in base.indices) if (base[i] > 0) assertEquals("dot $i overwritten", base[i], f[i])
        // the frame stays inside the circle
        for (i in f.indices) if (f[i] > 0) assertTrue(inCircle(13, i % 13, i / 13))
    }

    @Test fun stepGlyph_atLevel0_keepsTheDimCentreDot() {
        val f = volumeFrame(VolumeStyle.BAR, 0, 100, step = GLYPH)
        assertEquals(WHITE, f[2 * 13 + 2])
        assertEquals(120, f[6 * 13 + 6])
    }

    @Test fun stepGlyph_outsideCirclePixelsAreDropped() {
        val corner = Frame(169) { if (it == 0) WHITE else 0 }
        val f = volumeFrame(VolumeStyle.BAR, 40, 100, step = corner)
        assertEquals(0, f[0])
    }

    @Test fun dumps() {
        val heart = Frame(169) { i ->
            val x = i % 13; val y = i / 13
            if (y in 2..4 && (x in 3..4 || x in 8..9) || y == 5 && x in 2..10) WHITE else 0
        }
        dump("volume_bar_40_default", volumeFrame(VolumeStyle.BAR, 40, 100))
        dump("volume_bar_40_step_glyph", volumeFrame(VolumeStyle.BAR, 40, 100, step = heart))
        dump("volume_ring_60_step_glyph", volumeFrame(VolumeStyle.RING, 60, 100, step = heart))
        dump("volume_level0_step_glyph", volumeFrame(VolumeStyle.BAR, 0, 100, step = heart))
    }
}
