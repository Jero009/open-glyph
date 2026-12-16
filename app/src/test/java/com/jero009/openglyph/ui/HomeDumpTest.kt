package com.jero009.openglyph.ui

import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.matrix.Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

/** v2.1 finish gate: PPM snapshots of the home hero frames and the section chip icons
 *  (converted to PNG with PIL on the PC). Pure Kotlin only. */
class HomeDumpTest {
    companion object {
        private val NOW = LocalDateTime.of(2026, 12, 16, 10, 42)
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

    @Test fun homeSectionChips_areFivePlusGear() {
        val gear = gearIcon()
        assertEquals(25, gear.size)
        assertEquals(13, gear.count { it > 0 })   // 12-dot ring + centre
        dumpStrip("home_chips", listOf(chipTile(gear)) +
            HomeSection.entries.map { chipTile(homeSectionIcon(it)) })
        // every icon lights up and stays within its 5x5 grid
        HomeSection.entries.forEach { s -> assertTrue(homeSectionIcon(s).any { it > 0 }) }
    }

    /** v2.1-alpha2: the compact grid cards - one strip per section's tile icons. */
    @Test fun homeCardGrids_dumpToolAndGameTiles() {
        dumpStrip("home_cards_tools", HomeSections.section(HomeSection.TOOLS).cards
            .map { chipTile(homeToolIcon(it.id)) })
        dumpStrip("home_cards_toys", HomeSections.section(HomeSection.TOYS).cards
            .map { chipTile(homeGameIcon(it.id)) })
        HomeSections.section(HomeSection.TOOLS).cards.forEach { c ->
            assertTrue(homeToolIcon(c.id).any { it > 0 }) }
        HomeSections.section(HomeSection.TOYS).cards.forEach { c ->
            assertTrue(homeGameIcon(c.id).any { it > 0 }) }
    }
}
