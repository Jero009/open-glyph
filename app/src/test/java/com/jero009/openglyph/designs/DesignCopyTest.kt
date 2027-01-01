package com.jero009.openglyph.designs

import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.matrix.Grid
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.matrix.sideOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

/** Copy & Edit extraction: static designs copy frames verbatim, clocks snapshot 3 spread times. */
class DesignCopyTest {
    private val now = LocalDateTime.of(2026, 12, 15, 10, 42)   // a Tuesday

    @Test fun staticDesign_returnsItsSingleFrameVerbatim() {
        val d = Designs.byId("frostfall")!!
        val snap = designSnapshotFrames(d, 13, now)
        assertEquals(1, snap.size)
        assertTrue(snap[0].contentEquals(d.render(13, 0, now)))
    }

    @Test fun animatedAmbient_returnsEveryFrameVerbatim() {
        val d = Designs.byId("halo")!!
        val snap = designSnapshotFrames(d, 13, now)
        assertEquals(d.frames, snap.size)
        snap.forEachIndexed { t, f -> assertTrue("tick $t", f.contentEquals(d.render(13, t, now))) }
    }

    @Test fun clocks_returnThreeDistinctSnapshotFrames() {
        for (id in listOf("classic", "bold", "retro_lcd")) {
            val d = Designs.byId(id)!!
            val snap = designSnapshotFrames(d, 13, now)
            assertEquals("$id frame count", 3, snap.size)
            assertFalse("$id 0 vs 1", snap[0].contentEquals(snap[1]))
            assertFalse("$id 1 vs 2", snap[1].contentEquals(snap[2]))
            assertFalse("$id 0 vs 2", snap[0].contentEquals(snap[2]))
        }
    }

    @Test fun clockSnapshot_honoursTheSampleTimes() {
        val d = Designs.byId("bold")!!
        val snap = designSnapshotFrames(d, 13, now)
        assertTrue(snap[0].contentEquals(d.render(13, 0, LocalDateTime.of(2026, 1, 1, 10, 8))))
        assertTrue(snap[1].contentEquals(d.render(13, 0, LocalDateTime.of(2026, 1, 1, 12, 34))))
        assertTrue(snap[2].contentEquals(d.render(13, 0, LocalDateTime.of(2026, 1, 1, 18, 5))))
    }

    @Test fun customDesign_copiesEveryStoredFrameVerbatim() {
        val f0 = Grid(13).apply { set(6, 6) }.frame()
        val f1 = Grid(13).apply { set(4, 4); set(8, 8) }.frame()
        val d = Designs.customDesignOf(CustomGlyph("custom:demo", "demo", listOf(f0, f1), 500))
        val snap = designSnapshotFrames(d, 13, now)
        assertEquals(2, snap.size)
        assertTrue(snap[0].contentEquals(f0))
        assertTrue(snap[1].contentEquals(f1))
    }

    @Test fun everyBuiltInSnapshot_isAFullFrame_litPixelsInsideTheCircle() {
        for (d in Designs.all) for (f in designSnapshotFrames(d, 13, now)) {
            assertEquals("${d.id} size", 169, f.size)
            for (i in f.indices) if (f[i] > 0)
                assertTrue("${d.id} pixel $i outside the circle", inCircle(13, i % 13, i / 13))
        }
    }

    @Test fun copyName_appendsCopy_sanitizedWithSurvivingSuffix() {
        assertEquals("Classic copy", copyName("Classic"))
        assertEquals("ab copy", copyName("a|b"))
        assertEquals("Retro LCD copy", copyName("Retro LCD"))
        val long = copyName("twentyfourcharactername!!")
        assertTrue(long.length <= 24)
        assertTrue(long.endsWith(" copy"))
    }

    @Test fun copiedClockSnapshots_areDumpedToPpm() {
        val d = Designs.byId("classic")!!
        designSnapshotFrames(d, 13, now).forEachIndexed { i, f -> dump("design_copy_classic_snap$i", f) }
    }

    /** PPM snapshot for visual review (convert with PIL on the PC). */
    private fun dump(name: String, f: IntArray) {
        val n = sideOf(f)
        val dir = File("build/reports/frames").apply { mkdirs() }
        File(dir, "$name.ppm").writeText(buildString {
            append("P3\n$n $n\n255\n")
            f.forEach { v -> val g = v and 0xFF; append("$g $g $g\n") }
        })
    }
}
