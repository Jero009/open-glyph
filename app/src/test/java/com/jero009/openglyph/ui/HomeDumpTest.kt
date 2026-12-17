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

    /** v2.4.1: the hero is the traced Phone (4a) Pro image with the glyph ring composited
     *  over the camera island. A pure-JVM software raster (2 px per dp) mirrors HeroPhone's
     *  layout via HeroGeom and proves two designs light different LEDs on it. */
    @Test fun homeHero_dumpsTheImageLayout() {
        val g = HeroGeom(276f, 300f)
        val r0 = heroRaster(g, Designs.byId("classic")!!.render(13, 0, NOW))
        val r1 = heroRaster(g, Designs.byId("halo")!!.render(13, 3, NOW))
        assertFalse(r0.contentEquals(r1))
        assertTrue(r0.any { it > 100 })                       // lit LEDs inside the ring
        dumpRaster("home_hero_classic", (g.w * SCALE).toInt(), (g.h * SCALE).toInt(), r0)
        dumpRaster("home_hero_halo", (g.w * SCALE).toInt(), (g.h * SCALE).toInt(), r1)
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

    /** RGB ints (0xRRGGBB) of the hero: the traced body image is mirrored as flat shapes
     *  (silver body, dark camera island), then the glyph ring and its LED matrix on top. */
    private fun heroRaster(g: HeroGeom, frame: Frame): IntArray {
        val w = (g.w * SCALE).toInt(); val h = (g.h * SCALE).toInt()
        val px = IntArray(w * h)
        val islandT = g.bodyTop + g.bodyH * 0.026f
        val islandH = g.bodyH * 0.30f
        for (iy in 0 until h) {
            val fy = (iy + 0.5f) / SCALE
            for (ix in 0 until w) {
                val fx = (ix + 0.5f) / SCALE
                var v = 0
                if (inRR(fx, fy, g.bodyLeft, g.bodyTop, g.bodyW, g.bodyH, 40f)) v = 90
                if (inRR(fx, fy, g.bodyLeft + 12f, islandT, g.bodyW - 24f, islandH, 55f)) v = 34
                val gd = hypot((fx - g.glyphCX).toDouble(), (fy - g.glyphCY).toDouble())
                if (gd <= g.ledR) {                                  // dark glass window on the plateau disc
                    v = 10
                    val side = g.ledR * 2 * 0.95f
                    val x0 = g.glyphCX - side / 2; val y0 = g.glyphCY - side / 2
                    val cell = side / 13
                    val gx = ((fx - x0) / cell).toInt(); val gy = ((fy - y0) / cell).toInt()
                    if (gx in 0..12 && gy in 0..12 && inCircle(13, gx, gy)) {
                        val dcx = x0 + gx * cell + cell / 2; val dcy = y0 + gy * cell + cell / 2
                        val led = cell * 0.84f
                        if (abs(fx - dcx) <= led / 2 && abs(fy - dcy) <= led / 2) {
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
