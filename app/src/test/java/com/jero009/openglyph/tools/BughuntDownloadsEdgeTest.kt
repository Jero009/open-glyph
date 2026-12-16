package com.jero009.openglyph.tools

import com.jero009.openglyph.data.VolumeStyle
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.tools.downloads.downloadDoneFrame
import com.jero009.openglyph.tools.downloads.downloadFrame
import com.jero009.openglyph.tools.downloads.parseProgress
import kotlin.math.ceil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bug hunt: parseProgress + downloadFrame edge cases. */
class BughuntDownloadsEdgeTest {
    private fun circleCount(n: Int = 13): Int {
        var k = 0
        for (y in 0 until n) for (x in 0 until n) if (inCircle(n, x, y)) k++
        return k
    }

    private fun lit(f: IntArray) = f.count { it > 0 }

    // ---- parseProgress ----

    @Test fun hintIsCaseInsensitiveAndMayLiveInEitherString() {
        assertEquals(45, parseProgress(emptyMap<String, Any?>(), "INSTALLING 45%"))
        assertEquals(45, parseProgress(emptyMap<String, Any?>(), "45%", "Downloading…"))
        assertEquals(45, parseProgress(emptyMap<String, Any?>(), null, "receiving 45%"))
    }

    @Test fun percentWithASpaceBeforeTheSign() {
        assertEquals(45, parseProgress(emptyMap<String, Any?>(), "Downloading 45 %"))
    }

    @Test fun progressAboveMaxIsRejectedRatherThanTrusted() {
        assertNull(parseProgress(mapOf("android.progress" to 150, "android.progressMax" to 100), "Downloading"))
        assertNull(parseProgress(mapOf("android.progress" to -5, "android.progressMax" to 100), "Downloading"))
        assertNull(parseProgress(mapOf("android.progress" to 50, "android.progressMax" to -1), "Downloading"))
    }

    @Test fun progressWithoutMaxFallsBackToPercentText() {
        assertEquals(30, parseProgress(mapOf("android.progress" to 450), "Downloading", "30% done"))
    }

    @Test fun fractionalNumberExtrasAreAccepted() {
        assertEquals(50, parseProgress(mapOf("android.progress" to 450.7, "android.progressMax" to 900.9), "Downloading"))
    }

    @Test fun `over hundred percent strings are ignored instead of parsing garbage`() {
        assertNull("1000% must not parse as 0", parseProgress(emptyMap<String, Any?>(), "Downloading 1000%"))
        assertNull(parseProgress(emptyMap<String, Any?>(), "Downloading 187%"))
    }

    @Test fun emptyTitleAndTextAreIgnored() {
        assertNull(parseProgress(mapOf("android.progress" to 5, "android.progressMax" to 10), null, null))
    }

    // ---- downloadFrame ----

    @Test fun ringAtOnePercentLightsExactlyTheTopPixel() {
        val f = downloadFrame(VolumeStyle.RING, 1)
        assertEquals(1, lit(f))
        assertTrue("first lit pixel is the top-centre edge pixel", f[0 * 13 + 6] > 0)
    }

    @Test fun ringCountMatchesCeilOfShare() {
        val ring = downloadFrame(VolumeStyle.RING, 100).count { it > 0 }
        for (pct in listOf(1, 13, 50, 87, 99))
            assertEquals("pct $pct", ceil(ring * pct / 100.0).toInt(), lit(downloadFrame(VolumeStyle.RING, pct)))
    }

    @Test fun fillAtOnePercentLightsOnlyBottomPixels() {
        val f = downloadFrame(VolumeStyle.FILL, 1)
        assertEquals(ceil(circleCount() * 1 / 100.0).toInt(), lit(f))
        assertTrue("bottom row lit (leftmost in-circle pixel)", f[12 * 13 + 4] > 0)
        assertEquals("top dark", 0, f[2 * 13 + 6])
    }

    @Test fun fillAtZeroIsEmptyAndAtHundredFillsTheCircle() {
        assertEquals(0, lit(downloadFrame(VolumeStyle.FILL, 0)))
        assertEquals(circleCount(), lit(downloadFrame(VolumeStyle.FILL, 100)))
    }

    @Test fun barAtZeroIsEmptyAndAtHundredSpansElevenPixels() {
        assertEquals(0, lit(downloadFrame(VolumeStyle.BAR, 0)))
        assertEquals(11, lit(downloadFrame(VolumeStyle.BAR, 100)))
    }

    @Test fun numberShowsLeadingZeroAtOnePercent() {
        val f = downloadFrame(VolumeStyle.NUMBER, 1)
        assertTrue(f[4 * 13 + 3] > 0)   // "0" top-left corner
        assertTrue(f[4 * 13 + 8] > 0)   // "1" top stroke at x=8
    }

    @Test fun percentIsClampedToZeroToHundred() {
        assertTrue(downloadFrame(VolumeStyle.RING, -5).all { it == 0 })
        assertTrue(downloadFrame(VolumeStyle.RING, 150).contentEquals(downloadFrame(VolumeStyle.RING, 100)))
        assertTrue(downloadFrame(VolumeStyle.NUMBER, -5).contentEquals(downloadFrame(VolumeStyle.NUMBER, 0)))
        assertTrue(downloadFrame(VolumeStyle.NUMBER, 150).contentEquals(downloadFrame(VolumeStyle.NUMBER, 100)))
    }

    @Test fun doneFrameIsFullRingPlusCentreDot() {
        val f = downloadDoneFrame()
        assertEquals(downloadFrame(VolumeStyle.RING, 100).count { it > 0 } + 1, lit(f))
        assertEquals(255, f[6 * 13 + 6])
    }
}
