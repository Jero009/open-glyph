package com.jero009.openglyph.widget

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.presets.PresetSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** wp:b10-presets: the shelf widget's pure bitmap layout - chip pixels (dot preview + the
 *  active red ring), row-vs-square layout choice, and which slots become chips. */
class MatrixShelfWidgetTest {

    private fun litCentre(): Frame = Frame(169) { i -> if (i == 6 * 13 + 6) 255 else 0 }

    @Test fun chipPixels_litDotsVisible_onBlack() {
        val px = shelfChipPixels(litCentre(), 13, active = false)
        assertEquals(13 * 13, px.size)
        assertTrue("centre dot renders lit", px[6 * 13 + 6] != SHELF_BG)
    }

    @Test fun chipPixels_activeCarriesTheRedRing_inactiveDoesNot() {
        val on = shelfChipPixels(litCentre(), 13, active = true)
        val off = shelfChipPixels(litCentre(), 13, active = false)
        // full border band is SignalRed when active
        for (x in 0 until 13) {
            assertEquals(SHELF_RED, on[x])                       // top edge
            assertEquals(SHELF_RED, on[12 * 13 + x])             // bottom edge
        }
        assertEquals("inactive border stays background", SHELF_BG, off[0])
    }

    @Test fun chipPixels_otherSizes_keepTheRingProportional() {
        val px = shelfChipPixels(litCentre(), 26, active = true)
        assertEquals(SHELF_RED, px[0])
        assertEquals(SHELF_RED, px[25 * 26 + 25])
    }

    @Test fun rowLayout_whenTheWidgetIsOneCellTall() {
        assertTrue(usesRowLayout(cols = 4, rows = 1))
        assertTrue(usesRowLayout(cols = 2, rows = 1))
        assertEquals(false, usesRowLayout(cols = 2, rows = 2))
        assertEquals(false, usesRowLayout(cols = 3, rows = 3))
    }

    @Test fun chipSlots_firstFourFilledSlotsWithTheirIndices() {
        val s1 = PresetSlot("classic", emptyList(), 1)
        val s2 = PresetSlot("rings", listOf("rotate"), 3)
        val s3 = PresetSlot("custom:heart", listOf("mirror"), 2)
        val slots = MutableList<PresetSlot?>(12) { null }.also { it[1] = s1; it[3] = s2; it[4] = s3 }
        assertEquals(listOf(1 to s1, 3 to s2, 4 to s3), chipSlots(slots))
        assertTrue(chipSlots(List<PresetSlot?>(12) { null }).isEmpty())
        // more than four filled slots -> exactly the first four, in slot order
        val many = List(12) { PresetSlot("d$it") }
        assertEquals(4, chipSlots(many).size)
        assertEquals(listOf(0, 1, 2, 3), chipSlots(many).map { it.first })
    }
}
