package com.jero009.openglyph.ui

import com.jero009.openglyph.games.Games
import com.jero009.openglyph.tools.Tools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.2-alpha2 home ("three big panels"): home = AOD/TOOLS/TOYS panels; the item grids
 *  live on one page per panel. Pure model, no Android types. */
class HomeSectionsTest {

    @Test fun homePanels_areExactlyThreeInTheOrder() {
        assertEquals(listOf(HomeSection.AOD, HomeSection.TOOLS, HomeSection.TOYS), HomeSections.panels)
    }

    @Test fun counts_matchTheRegistries() {
        // wp:b4b-alerts-ui: the alerts tool is the 9th entry in the registry
        // wp:b5ui-gestures: the gestures tool is the 10th entry in the registry
        // wp:b3ui-rules: the rules tool is the 11th entry in the registry
        // wp:b6m2-text: the text tool is the 12th entry in the registry
        // audit Task 5: the Calls tool is removed (the Triggers incall row is the one surface)
        // audit Task 6: the Voice tool is removed (duplicates the OS mic-in-use indicator)
        assertEquals(10, HomeSections.toolCount)
        assertEquals(10, Tools.all.size)
        assertEquals(HomeSections.toolCount, Tools.all.size)
        assertEquals(7, HomeSections.gameCount)
        assertEquals(7, Games.all.size)
    }

    @Test fun aodPage_leadsWithOneFullWidthDrawNewCard() {
        assertEquals(listOf("draw_new"), HomeSections.aodPageCards.map { it.id })
        assertEquals(HomeCardSpan.FULL, HomeSections.aodPageCards.single().span)
    }

    @Test fun toolsPage_isHalfWidthCardsPlusThePacksBanner() {
        assertEquals(Tools.all.map { it.id } + "packs", HomeSections.toolsPageCards.map { it.id })
        HomeSections.toolsPageCards.dropLast(1).forEach { assertEquals(HomeCardSpan.HALF, it.span) }
        assertEquals(HomeCardSpan.FULL, HomeSections.toolsPageCards.last().span)
        assertEquals("packs", HomeSections.toolsPageCards.last().id)
    }

    @Test fun toysPage_isSevenHalfWidthCardsInRegistryOrder() {
        assertEquals(Games.all.map { it.id }, HomeSections.toysPageCards.map { it.id })
        HomeSections.toysPageCards.forEach { assertEquals(HomeCardSpan.HALF, it.span) }
    }

    @Test fun toolAndGameLookups_resolveFromThePageCards() {
        HomeSections.toolsPageCards.dropLast(1).forEach { assertTrue(HomeSections.tool(it.id) != null) }
        assertTrue(HomeSections.tool("packs") == null)
        HomeSections.toysPageCards.forEach { assertTrue(HomeSections.game(it.id) != null) }
    }
}
