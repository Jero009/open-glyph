package com.jero009.openglyph.ui

import com.jero009.openglyph.import.PngImport
import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PngImportTest {
    private val n = 13
    private val argbWhite = 0xFFFFFFFF.toInt()

    private fun dump(name: String, f: IntArray) {
        val dir = java.io.File("build/reports/frames").apply { mkdirs() }
        java.io.File(dir, "$name.ppm").writeText(buildString {
            append("P3\n$n $n\n255\n")
            for (y in 0 until n) { for (x in 0 until n) append("${f[y * n + x]} "); append("\n") }
        })
    }

    @Test
    fun `sampleSize keeps the decoded pixel area bounded regardless of aspect ratio`() {
        assertEquals(1, PngImport.sampleSize(104, 104))            // exactly at the area cap
        assertEquals(2, PngImport.sampleSize(105, 105))            // just above it
        assertEquals(4, PngImport.sampleSize(300, 300))
        assertEquals(64, PngImport.sampleSize(4000, 4000))
        // extreme aspect ratio: area is what matters, not the min side (old rule left this at s=1)
        assertEquals(128, PngImport.sampleSize(200_000, 500))
    }

    @Test
    fun `threshold keeps lit pixels inside the circle only`() {
        val px = IntArray(n * n) { if (inCircle(n, it % n, it / n)) argbWhite else 0 }
        val f = PngImport.threshold(px)
        assertEquals(n * n, f.size)
        for (i in f.indices) {
            if (inCircle(n, i % n, i / n)) assertEquals(WHITE, f[i]) else assertEquals(0, f[i])
        }
    }

    @Test
    fun `threshold applies 50 percent luminance and alpha`() {
        val px = IntArray(n * n)
        px[6 * 13 + 6] = 0xFF000000.toInt()                       // fully transparent black: off
        px[6 * 13 + 5] = argbWhite                                // white: on
        px[6 * 13 + 7] = 0xFF7F7F7F.toInt()                       // 127: just below half: off
        px[6 * 13 + 8] = 0xFF808080.toInt()                       // 128: just above half: on
        px[5 * 13 + 6] = 0xFF000001.toInt()                       // 1% alpha: off
        val f = PngImport.threshold(px)
        assertEquals(0, f[6 * 13 + 6])
        assertEquals(WHITE, f[6 * 13 + 5])
        assertEquals(0, f[6 * 13 + 7])
        assertEquals(WHITE, f[6 * 13 + 8])
        assertEquals(0, f[5 * 13 + 6])
        dump("png_threshold", f)
    }

    @Test
    fun `a small heart shape survives the threshold`() {
        // 13x13 heart mask, row-major, drawn only inside the circle
        val heart = listOf(
            "             ",
            "  ..     ..  ",
            " ..##   ##.. ",
            "..#### ####..",
            "..#########..",
            "..#########..",
            "...#######...",
            "....#####....",
            ".....###.....",
            "......#......",
            "             ",
            "             ",
        )
        val px = IntArray(n * n) { i ->
            val x = i % n; val y = i / n
            if (y < heart.size && heart[y].getOrNull(x) == '#') argbWhite else 0
        }
        val f = PngImport.threshold(px)
        assertTrue(f.count { it == WHITE } > 20)
        for (i in f.indices) assertEquals(if (heart.getOrNull(i / n)?.getOrNull(i % n) == '#') WHITE else 0, f[i])
        dump("png_heart", f)
    }
}
