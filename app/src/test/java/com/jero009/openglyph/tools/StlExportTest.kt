package com.jero009.openglyph.tools

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.tools.ExportStl.StlGeometry
import com.jero009.openglyph.tools.ExportStl.StlMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP-B12 STL export: pure geometry writer, 2x2 frames (JVM only). */
class StlExportTest {
    companion object {
        // A 2x2 "matrix": two frames, all four dots lit in frame 1, one dot in frame 2.
        fun frame2x2(): Frame = Frame(4) { 255 }
        fun frame2x2One(): Frame = Frame(4) { if (it == 0) 255 else 0 }
        val GEO = StlGeometry(baseHeightMm = 3.0, pixelHeightMm = 2.0, pixelSizeMm = 2.5)
    }

    @Test fun everyLitDotIsTenTriangles_bottomOpenOnTheBase() {
        // one dot prism sitting on the base: 4 side quads (8) + top (2), no bottom
        assertEquals(10, ExportStl.dotTriangles)
        val stl = ExportStl.stlFor(listOf(frame2x2One()), StlMode.RAISED, GEO, 2)
        assertEquals(10, stl.split("facet normal").size - 1)
    }

    @Test fun triangleCount_sumsLitDotsAcrossFrames() {
        assertEquals(4 * 10, ExportStl.triangleCount(listOf(frame2x2()), StlMode.RAISED, GEO, 2))
        assertEquals((4 + 1) * 10, ExportStl.triangleCount(listOf(frame2x2(), frame2x2One()), StlMode.RAISED, GEO, 2))
    }

    @Test fun perFrameObjects_inOneFile() {
        val stl = ExportStl.stlFor(listOf(frame2x2(), frame2x2One()), StlMode.RAISED, GEO, 2)
        assertEquals(2, Regex("(?m)^solid frame").findAll(stl).count())
        assertEquals(2, Regex("(?m)^endsolid frame").findAll(stl).count())
    }

    @Test fun unitsAreMillimetres_inVertexCoordinates() {
        // base height 3.0 mm: every z vertex is >= 0 and the base top sits at 3.0
        val stl = ExportStl.stlFor(listOf(frame2x2One()), StlMode.RAISED, GEO, 2)
        val zs = Regex("vertex ([\\d.eE+-]+) ([\\d.eE+-]+) ([\\d.eE+-]+)").findAll(stl)
            .map { it.groupValues[3].toDouble() }.toList()
        assertTrue(zs.isNotEmpty())
        assertTrue(zs.all { it >= 0.0 })
        assertTrue(zs.any { it == 3.0 })             // base top plane
        assertTrue(zs.any { it == 5.0 })             // 3.0 + 2.0 pixel height
    }

    @Test fun cutout_writesTheSameTopology_belowTheBaseTop() {
        val stl = ExportStl.stlFor(listOf(frame2x2One()), StlMode.CUTOUT, GEO, 2)
        assertEquals(10, stl.split("facet normal").size - 1)
        val zs = Regex("vertex ([\\d.eE+-]+) ([\\d.eE+-]+) ([\\d.eE+-]+)").findAll(stl)
            .map { it.groupValues[3].toDouble() }.toList()
        assertTrue(zs.any { it == 3.0 })             // recess starts at the base top
        assertTrue(zs.any { it == 1.0 })             // carve down to 3.0 - 2.0
    }

    @Test fun subMmWarning_firesBelow1_2mmFeatures() {
        assertNull(ExportStl.subMmWarning(GEO))
        assertTrue(ExportStl.subMmWarning(StlGeometry(3.0, 1.0, 2.5))!!.contains("1.2"))
        assertTrue(ExportStl.subMmWarning(StlGeometry(3.0, 2.0, 1.1)) != null)
    }

    @Test fun darkDotsProduceNoGeometry() {
        val dark = Frame(4)
        assertEquals(0, ExportStl.triangleCount(listOf(dark), StlMode.RAISED, GEO, 2))
    }
}
