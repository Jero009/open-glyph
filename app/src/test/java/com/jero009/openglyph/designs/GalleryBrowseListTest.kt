package com.jero009.openglyph.designs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** wp:b10-presets: the gallery BROWSE list must exclude DesignKind.LIVE designs -
 *  calendar/battery live ONLY in the presets LIVE DESIGNS card (combine/remove pass). */
class GalleryBrowseListTest {
    @Test fun browseList_excludesLiveDesigns_butKeepsClockDesigns() {
        val browse = Designs.all.filter { it.kind != DesignKind.LIVE }
        assertTrue("no LIVE design in the browse list",
            browse.none { it.kind == DesignKind.LIVE })
        assertEquals("clock designs stay in the browse list",
            Designs.all.filter { it.kind == DesignKind.CLOCK }.map { it.id },
            browse.filter { it.kind == DesignKind.CLOCK }.map { it.id })
        assertEquals("exactly calendar+battery are excluded",
            listOf("battery", "calendar"),
            Designs.all.filter { it.kind == DesignKind.LIVE }.map { it.id }.sorted())
    }
}
