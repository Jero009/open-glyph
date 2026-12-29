package com.jero009.openglyph.tools

import com.jero009.openglyph.matrix.Frame
import kotlin.math.sqrt

/**
 * WP-B12: pure STL geometry writer for 3D printing (ASCII, millimetre units). JVM tested by
 * StlExportTest - no Android types, no I/O; the caller owns the file write and share sheet.
 *
 * Every frame exports as its own named solid ("frame_1", "frame_2", ...) inside one file.
 * Each LIT dot (brightness > 0) is a square prism sitting on the base slab's top plane:
 * 4 side quads (8 triangles) + a top face (2 triangles), no bottom (it lies on the base) =
 * 10 triangles per dot. RAISED pushes prisms up from the base top; CUTOUT carves the same
 * prisms DOWN into the base (same topology, mirrored z) - a boolean-free approximation the
 * slicer handles as recessed walls.
 */
object ExportStl {

    enum class StlMode { RAISED, CUTOUT }

    /** All geometry sizes in millimetres (the mockup's GEOMETRY rows). */
    data class StlGeometry(val baseHeightMm: Double, val pixelHeightMm: Double, val pixelSizeMm: Double)

    /** Triangles per lit dot: 4 sides x 2 + top 2, bottom open on the base. */
    const val dotTriangles = 10

    /** Features smaller than this are unreliable on most FDM printers (the mockup's warning). */
    const val MIN_FEATURE_MM = 1.2

    /** Pure: the sub-1.2 mm warning text, or null when every feature prints reliably. */
    fun subMmWarning(geo: StlGeometry): String? =
        if (geo.pixelHeightMm < MIN_FEATURE_MM || geo.pixelSizeMm < MIN_FEATURE_MM)
            "Sub-1.2 mm features may not print reliably on most FDM printers." else null

    /** Pure: total triangle count for the export (lit dots x [dotTriangles], all frames). */
    fun triangleCount(frames: List<Frame>, mode: StlMode, geo: StlGeometry, n: Int): Int =
        frames.sumOf { f -> litDots(f).size } * dotTriangles

    /** Pure: the full ASCII STL - one solid per frame, millimetre vertex coordinates. */
    fun stlFor(frames: List<Frame>, mode: StlMode, geo: StlGeometry, n: Int): String = buildString {
        for ((idx, f) in frames.withIndex()) {
            append("solid frame_${idx + 1}\n")
            for (i in litDots(f)) {
                val x = i % n; val y = i / n
                val x0 = x * geo.pixelSizeMm; val x1 = x0 + geo.pixelSizeMm
                val y0 = y * geo.pixelSizeMm; val y1 = y0 + geo.pixelSizeMm
                val baseTop = geo.baseHeightMm
                val dotTop = if (mode == StlMode.RAISED) baseTop + geo.pixelHeightMm
                             else baseTop - geo.pixelHeightMm
                // sides (bottom edge on the base top plane, no bottom face)
                quad(this, x0, y0, x1, y1, baseTop, dotTop)
                // top face (two triangles)
                val top = dotTop
                facet(this, 0.0, 0.0, 1.0, x0, y0, top, x1, y0, top, x1, y1, top)
                facet(this, 0.0, 0.0, 1.0, x0, y0, top, x1, y1, top, x0, y1, top)
            }
            append("endsolid frame_${idx + 1}\n")
        }
    }

    /** Lit dot indices (brightness > 0). */
    private fun litDots(f: Frame): List<Int> = (0 until f.size).filter { (f.getOrNull(it) ?: 0) > 0 }

    // ---- ASCII STL emission (facet -> 3 vertex lines) ----

    private fun quad(out: StringBuilder, x0: Double, y0: Double, x1: Double, y1: Double,
                     zLow: Double, zHigh: Double) {
        val sides = listOf(
            listOf(x0 to y0, x1 to y0), listOf(x1 to y0, x1 to y1),
            listOf(x1 to y1, x0 to y1), listOf(x0 to y1, x0 to y0))
        for ((p, q) in sides) {
            val ex = q.first - p.first; val ey = q.second - p.second
            val len = sqrt(ex * ex + ey * ey)
            facet(out, ey / len, -ex / len, 0.0, p.first, p.second, zLow, q.first, q.second, zLow,
                q.first, q.second, zHigh)
            facet(out, ey / len, -ex / len, 0.0, p.first, p.second, zLow, q.first, q.second, zHigh,
                p.first, p.second, zHigh)
        }
    }

    private fun facet(out: StringBuilder, nx: Double, ny: Double, nz: Double,
                      ax: Double, ay: Double, az: Double,
                      bx: Double, by: Double, bz: Double,
                      cx: Double, cy: Double, cz: Double) {
        out.append("  facet normal ").append(fmt(nx)).append(' ').append(fmt(ny)).append(' ')
            .append(fmt(nz)).append('\n')
        out.append("    outer loop\n")
        for ((x, y, z) in listOf(Triple(ax, ay, az), Triple(bx, by, bz), Triple(cx, cy, cz))) {
            out.append("      vertex ").append(fmt(x)).append(' ').append(fmt(y)).append(' ')
                .append(fmt(z)).append('\n')
        }
        out.append("    endloop\n  endfacet\n")
    }

    private fun fmt(v: Double): String =
        if (v == v.toLong().toDouble()) "${v.toLong()}.0" else v.toString()
}
