package com.jero009.openglyph.ui

import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.hypot

/** v2.2 finish gate: PPM snapshots of the home panels and the three panel pages
 *  (converted to PNG with PIL on the PC). Pure Kotlin only. */
class HomeDumpTest {
    companion object {
        private val NOW = LocalDateTime.of(2026, 12, 16, 10, 42)
        private const val SCALE = 2f   // hero raster px per dp
    }

    private fun dump(name: String, f: Frame) {
        val n = com.jero009.openglyph.matrix.sideOf(f)
        val dir = File("build/reports/frames").apply { mkdirs() }
        File(dir, "$name.ppm").writeText(buildString {
            append("P3\n$n $n\n255\n")
            f.forEach { v -> val g = v and 0xFF; append("$g $g $g\n") }
        })
    }

    /** The section chip icons side by side as 9x9 tiles (icon on a #1A1A1A chip), 2 px apart. */
    private fun dumpStrip(name: String, tiles: List<Frame>) {
        val n = 9
        val gap = 2
        val w = tiles.size * n + (tiles.size - 1) * gap
        val dir = File("build/reports/frames").apply { mkdirs() }
        File(dir, "$name.ppm").writeText(buildString {
            append("P3\n$w $n\n255\n")
            for (y in 0 until n) for (x in 0 until w) {
                val inTileX = x % (n + gap)
                val v = if (inTileX < n) tiles[x / (n + gap)][y * n + inTileX] else 0
                append("${v and 0xFF} ${v and 0xFF} ${v and 0xFF}\n")
            }
        })
    }

    private fun chipTile(icon: Frame): Frame {
        val tile = Frame(9 * 9) { 26 }   // Surface #1A1A1A
        for (y in 0 until 5) for (x in 0 until 5) tile[(y + 2) * 9 + x + 2] = icon[y * 5 + x]
        return tile
    }

    @Test fun homeHero_framesRender() {
        val classic = Designs.byId("classic")!!.render(13, 0, NOW)
        assertEquals(169, classic.size)
        assertTrue(classic.any { it > 0 })
        dump("home_hero_classic", classic)
        val halo = Designs.byId("halo")!!.render(13, 3, NOW)
        dump("home_hero_halo", halo)
    }

    /** v2.2-alpha3: the hero painting can't animate in a PPM, so three static frames of the
     *  floating phone at loop phases t = 0, T/4, T/2 prove the offsets: the body travels while
     *  the glyph circle counter-moves (its LEDs land on different pixels in each frame).
     *  A pure-JVM software raster (2 px per dp) mirrors HeroPhone's layout via HeroGeom. */
    @Test fun homeHeroFloat_dumpsThreeLoopPhases() {
        assertEquals(-6f, heroFloatOffsetDp(0f), 1e-3f)
        assertEquals(0f, heroFloatOffsetDp(0.25f), 1e-3f)
        assertEquals(6f, heroFloatOffsetDp(0.5f), 1e-3f)
        assertEquals(2f, heroParallaxOffsetDp(0f), 1e-3f)
        assertEquals(-2f, heroParallaxOffsetDp(0.5f), 1e-3f)
        val frame = Designs.byId("classic")!!.render(13, 0, NOW)
        val g = HeroGeom(276f, 300f)
        val w = (g.w * SCALE).toInt(); val h = (g.h * SCALE).toInt()
        val t0 = heroRaster(g, frame)
        val t25 = heroRaster(g, frame, phase = 0.25f)
        val t50 = heroRaster(g, frame, phase = 0.5f)
        assertFalse(t0.contentEquals(t25))
        assertFalse(t0.contentEquals(t50))
        dumpRaster("home_hero_float_t00", w, h, t0)
        dumpRaster("home_hero_float_t025", w, h, t25)
        dumpRaster("home_hero_float_t05", w, h, t50)
    }

    /** v2.2: the three home panels (gear header pill first), then the 13x13 design
     *  preview that the AOD panel renders on the card. */
    @Test fun homePanels_dumpGearPlusThreePanels() {
        val gear = gearIcon()
        assertEquals(25, gear.size)
        assertEquals(13, gear.count { it > 0 })   // 12-dot ring + centre
        dumpStrip("home_panels", listOf(chipTile(gear)) +
            HomeSections.panels.map { chipTile(homeSectionIcon(it)) })
        HomeSections.panels.forEach { s -> assertTrue(homeSectionIcon(s).any { it > 0 }) }
        dump("home_panel_aod_preview", Designs.byId("classic")!!.render(13, 0, NOW))
    }

    /** v2.2: one strip per panel page - the cards that live there. */
    @Test fun aodPage_dumpsTheDrawNewCard() {
        assertEquals(1, HomeSections.aodPageCards.size)
        dumpStrip("page_aod", HomeSections.aodPageCards.map { chipTile(homeDrawIcon()) })
        assertTrue(homeDrawIcon().any { it > 0 })
    }

    @Test fun toolsPage_dumpsEightToolsPlusThePacksBanner() {
        dumpStrip("page_tools", HomeSections.toolsPageCards.map { c ->
            chipTile(if (c.id == "packs") homePacksIcon() else homeToolIcon(c.id))
        })
        HomeSections.toolsPageCards.forEach { c ->
            assertTrue((if (c.id == "packs") homePacksIcon() else homeToolIcon(c.id)).any { it > 0 }) }
    }

    @Test fun toysPage_dumpsTheSevenGameTiles() {
        dumpStrip("page_toys", HomeSections.toysPageCards.map { chipTile(homeGameIcon(it.id)) })
        HomeSections.toysPageCards.forEach { c ->
            assertTrue(homeGameIcon(c.id).any { it > 0 }) }
    }

    // ---- hero float rasterizer (pure JVM mirror of the HeroPhone canvas) ----

    

    private fun inRR(fx: Float, fy: Float, x: Float, y: Float, rw: Float, rh: Float, r: Float) =
        run {
            val rx = maxOf(x + r - fx, fx - (x + rw - r), 0f)
            val ry = maxOf(y + r - fy, fy - (y + rh - r), 0f)
            rx * rx + ry * ry <= r * r
        }

    private fun lensShade(base: Int, fx: Float, fy: Float, cx: Float, cy: Float, r: Float): Int {
        val d = hypot((fx - cx).toDouble(), (fy - cy).toDouble())
        if (d > r) return base
        if (hypot((fx - cx + r * 0.32).toDouble(), (fy - cy + r * 0.35).toDouble()) <= r * 0.10) return 235
        return when {
            d > r - 0.8 -> 70                                        // rim highlight
            d > r * 0.72 -> 8                                        // barrel
            else -> (14 + 36.0 * (1 - d / (r * 0.72))).toInt().coerceAtMost(50)   // glass
        }
    }

    /** RGB ints (0xRRGGBB) of the hero at [phase]: body + island at the float offset, glyph
     *  circle and its LED matrix at float + parallax. */
    private fun heroRaster(g: HeroGeom, frame: Frame, phase: Float = 0f): IntArray {
        val w = (g.w * SCALE).toInt(); val h = (g.h * SCALE).toInt()
        val bodyDy = heroFloatOffsetDp(phase) * SCALE
        val glyphDy = (heroFloatOffsetDp(phase) + heroParallaxOffsetDp(phase)) * SCALE
        val px = IntArray(w * h)
        for (iy in 0 until h) {
            val fy = (iy + 0.5f) / SCALE
            val yb = fy - bodyDy / SCALE
            val yg = fy - glyphDy / SCALE
            for (ix in 0 until w) {
                val fx = (ix + 0.5f) / SCALE
                var v = 0
                if (inRR(fx, yb, g.bodyLeft, g.bodyTop, g.bodyW, g.bodyH, g.bodyR)) v = 22
                if (inRR(fx, yb, g.islandL, g.islandT, g.islandW, g.islandH, g.islandR)) v = 36
                if (inRR(fx, yb, g.islandL + g.plateInset, g.islandT + g.plateInset,
                        g.islandW - 2 * g.plateInset, g.islandH - 2 * g.plateInset, g.plateR)) v = 18
                val screws = listOf(g.islandL + g.plateInset + 10f to g.islandT + g.plateInset + 10f,
                    g.islandL + g.islandW - g.plateInset - 10f to g.islandT + g.plateInset + 10f,
                    g.islandL + g.plateInset + 10f to g.islandT + g.islandH - g.plateInset - 10f,
                    g.islandL + g.islandW - g.plateInset - 10f to g.islandT + g.islandH - g.plateInset - 10f)
                screws.forEach { (sx, sy) ->
                    if (hypot((fx - sx).toDouble(), (yb - sy).toDouble()) <= 1.8) v = 60
                }
                if (inRR(fx, yb, g.modL, g.modT, g.modW, g.modH, g.modR)) v = 30
                v = lensShade(v, fx, yb, g.lensCX, g.lensCY, g.lensR)
                v = lensShade(v, fx, yb, g.lensACX, g.lensACY, g.lens2R)
                v = lensShade(v, fx, yb, g.lensBCX, g.lensBCY, g.lens2R)
                if (hypot((fx - g.flashCX).toDouble(), (yb - g.flashCY).toDouble()) <= g.flashR) v = 96
                val gd = hypot((fx - g.glyphCX).toDouble(), (yg - g.glyphCY).toDouble())
                if (gd <= g.glyphR) {
                    v = if (gd > g.glyphR - 1.2f) 60 else 10        // rim / glass base
                    val side = g.ledR * 2 * 0.95f
                    val x0 = g.glyphCX - side / 2; val y0 = g.glyphCY - side / 2
                    val cell = side / 13
                    val gx = ((fx - x0) / cell).toInt(); val gy = ((yg - y0) / cell).toInt()
                    if (gx in 0..12 && gy in 0..12 && inCircle(13, gx, gy)) {
                        val dcx = x0 + gx * cell + cell / 2; val dcy = y0 + gy * cell + cell / 2
                        val led = cell * 0.84f
                        if (abs(fx - dcx) <= led / 2 && abs(yg - dcy) <= led / 2) {
                            val b = frame[gy * 13 + gx] and 0xFF
                            if (b > 0) v = 40 + b * 215 / 255
                            else if (v == 10) v = 26                // faint backdrop dot on the glass
                        }
                    }
                }
                px[iy * w + ix] = v
            }
        }
        return px
    }

    private fun dumpRaster(name: String, w: Int, h: Int, px: IntArray) {
        val dir = File("build/reports/frames").apply { mkdirs() }
        File(dir, "$name.ppm").writeText(buildString {
            append("P3\n$w $h\n255\n")
            for (i in 0 until w * h) {
                val v = px[i]
                val warm = if (v == 96) 1 else 0     // the flash dot renders warm
                append("$v ${v * (100 - warm * 12) / 100} ${v * (100 - warm * 34) / 100}\n")
            }
        })
    }
}
