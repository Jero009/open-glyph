package com.jero009.openglyph.status

import com.jero009.openglyph.data.VolumeStyle
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.0.2 STEPS volume style: the bucket glyph from the step pack composited with the BAR level
 *  dots (existing composite renderer); buckets without a saved glyph fall back to plain BAR. */
class StepsStyleTest {
    companion object {
        // bucket glyph away from the BAR dot row (centre row): a heart
        private val GLYPH = Frame(169) { i ->
            val x = i % 13; val y = i / 13
            if (y in 2..4 && (x in 3..4 || x in 8..9) || y == 5 && x in 2..10) WHITE else 0
        }
    }

    @Test fun stepsStyleKey_isSteps_andNotACustomStyleKey() {
        assertEquals("steps", STEPS_VOLUME_STYLE)
        assertNull(customStyleGlyphId(STEPS_VOLUME_STYLE))     // never treated as a shared-store style
    }

    @Test fun stepsFrame_showsOnlyTheDrawnGlyph_noLevelDotsOverIt() {
        val f = stepsVolumeFrame(GLYPH, 40)
        assertEquals(WHITE, f[2 * 13 + 3])                     // the glyph shows
        assertTrue("glyph kept its own pixels", f[3 * 13 + 4] > 0)
        val base = volumeFrame(VolumeStyle.BAR, 40, 100)
        // no BAR level dots on top: dots that are lit only in the BAR line and not in the glyph are gone
        for (i in base.indices) if (base[i] > 0 && GLYPH[i] == 0) assertEquals("stray level dot $i", 0, f[i])
        for (i in f.indices) if (f[i] > 0) assertTrue(inCircle(13, i % 13, i / 13))
    }

    @Test fun stepsFrame_emptyBucket_fallsBackToPlainBar() {
        val f = stepsVolumeFrame(null, 60)   // built-in ladder: grows with the bucket
        val lit = f.count { it > 0 }
        assertTrue("ladder lit ~51 dots at 60", lit in 45..57)
        for (i in f.indices) if (f[i] > 0) assertTrue(com.jero009.openglyph.matrix.inCircle(13, i % 13, i / 13))
    }

    @Test fun stepsFrame_level0_showsJustTheGlyph_noDots() {
        val f = stepsVolumeFrame(GLYPH, 0)
        assertTrue("glyph alone at level 0", f.contentEquals(GLYPH))
    }

    @Test fun stepsFrame_bucketResolution_matchesVolumeBucket() {
        // the receiver feeds stepsVolumeFrame(volumeBucket(level, max) -> pack glyph); sanity-check
        // the pair on the bucket boundaries
        assertEquals(0, volumeBucket(4, 100))
        assertEquals(10, volumeBucket(10, 100))
        assertEquals(100, volumeBucket(100, 100))
    }

    @Test fun dumps() {
        dump("volume_steps_0_fallback_bar", stepsVolumeFrame(null, 0))
        dump("volume_steps_30_glyph", stepsVolumeFrame(GLYPH, 30))
        dump("volume_steps_70_glyph", stepsVolumeFrame(GLYPH, 70))
        dump("volume_steps_100_glyph", stepsVolumeFrame(GLYPH, 100))
    }
}
