package com.jero009.openglyph.tools

import com.jero009.openglyph.data.VolumeStyle
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.tools.downloads.downloadDoneFrame
import com.jero009.openglyph.tools.downloads.downloadFrame
import com.jero009.openglyph.tools.downloads.parseProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadsTest {
    @Test fun parseProgressFromProgressBarExtras() {
        val extras = mapOf("android.progress" to 450, "android.progressMax" to 900L)
        assertEquals(50, parseProgress(extras, "Downloading"))
        assertEquals(100, parseProgress(mapOf("android.progress" to 7, "android.progressMax" to 7), "Downloading"))
        assertEquals(0, parseProgress(mapOf("android.progress" to 0, "android.progressMax" to 900), "Downloading"))
        // ProgressBar extras are authoritative even when the title also carries a percent
        assertEquals(33, parseProgress(mapOf("android.progress" to 1, "android.progressMax" to 3), "Downloading 7%"))
    }

    @Test fun parseProgressIgnoresIndeterminateAndBrokenExtras() {
        assertNull(parseProgress(mapOf("android.progress" to 450, "android.progressMax" to 900,
            "android.progressIndeterminate" to true), "Installing…"))
        assertNull(parseProgress(mapOf("android.progress" to 450, "android.progressMax" to 0), "Downloading"))
        assertNull(parseProgress(emptyMap<String, Any?>(), "Checking for updates"))
    }

    @Test fun parseProgressFromTitleAndTextPercent() {
        assertEquals(45, parseProgress(emptyMap<String, Any?>(), "Downloading… 45%"))
        assertEquals(100, parseProgress(emptyMap<String, Any?>(), "Downloading", "100% done"))
        assertNull(parseProgress(emptyMap<String, Any?>(), "Downloading 12.4 MB of 45 MB"))
        assertEquals(33, parseProgress(emptyMap<String, Any?>(), "Download (33%)"))
        assertEquals(80, parseProgress(emptyMap<String, Any?>(), "Installing 80%"))
    }

    @Test fun parseProgressIgnoresNonDownloadNotifications() {
        // no download-ish hint in title/text: never a download, even with progress extras or a percent
        assertNull(parseProgress(mapOf("android.progress" to 45, "android.progressMax" to 100), "Scanning file"))
        assertNull(parseProgress(emptyMap<String, Any?>(), "Battery at 45%"))
        assertNull(parseProgress(emptyMap<String, Any?>(), "Playing 45%", "Volume 100%"))
    }

    private fun lit(f: IntArray) = f.count { it > 0 }

    @Test fun ringFillsClockwise() {
        assertEquals(0, lit(downloadFrame(VolumeStyle.RING, 0)))
        assertTrue(lit(downloadFrame(VolumeStyle.RING, 50)) < lit(downloadFrame(VolumeStyle.RING, 75)))
        val full = downloadFrame(VolumeStyle.RING, 100)
        assertTrue(lit(full) >= 30)
        // filled from the top: first lit pixel is at the top of the circle
        val first = full.withIndex().first { it.value > 0 }
        assertTrue(first.index in 0..2 * 13 + 6)
    }

    @Test fun fillGrowsBottomUp() {
        val half = downloadFrame(VolumeStyle.FILL, 50)
        val full = downloadFrame(VolumeStyle.FILL, 100)
        assertTrue(lit(half) < lit(full))
        assertTrue("bottom row lit", half[12 * 13 + 6] > 0)
        assertEquals("top dark at 50%", 0, half[2 * 13 + 6])
        var circle = 0
        for (y in 0 until 13) for (x in 0 until 13) if (inCircle(13, x, y)) circle++
        assertEquals("full fill lights the whole circle", circle, lit(full))
    }

    @Test fun barGrowsOnTheMiddleRow() {
        val bar = downloadFrame(VolumeStyle.BAR, 50)
        assertEquals(255, bar[6 * 13 + 6]) // centre lit
        assertEquals(0, bar[5 * 13 + 3]) // single-row bar: row above is dark
        assertTrue(lit(bar) > 0)
        assertTrue(lit(downloadFrame(VolumeStyle.BAR, 25)) < lit(downloadFrame(VolumeStyle.BAR, 75)))
    }

    @Test fun numberShowsPercent() {
        val f = downloadFrame(VolumeStyle.NUMBER, 42)
        assertEquals(255, f[4 * 13 + 3]) // "4" top-left pixel
        assertEquals(255, f[4 * 13 + 7]) // "2" top-left pixel
        val hundred = downloadFrame(VolumeStyle.NUMBER, 100)
        assertTrue(lit(hundred) > 0)
        assertEquals("100 fits inside the circle", 0, hundred[4 * 13 + 12])
    }

    @Test fun doneFrameIsAFullRingWithCentreDot() {
        val f = downloadDoneFrame()
        assertEquals(255, f[6 * 13 + 6])
        assertTrue(lit(f) >= 31)
    }

    @Test fun framesStayInsideTheCircle() {
        for (style in VolumeStyle.entries) for (pct in listOf(0, 13, 50, 87, 100)) {
            val f = downloadFrame(style, pct)
            assertEquals(169, f.size)
            for (i in f.indices) if (f[i] > 0) assertTrue("$style $pct @${i % 13},${i / 13}", inCircle(13, i % 13, i / 13))
        }
    }

    @Test fun dumps() {
        for (style in VolumeStyle.entries) for (pct in listOf(25, 60, 90))
            dump("download_${style.name.lowercase()}_$pct", downloadFrame(style, pct))
        dump("download_done", downloadDoneFrame())
    }
}
