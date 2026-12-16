package com.jero009.openglyph.ui

import com.jero009.openglyph.games.Games
import com.jero009.openglyph.tools.Tools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.1-alpha2 home layout ("stacked together"): five sections of compact cards.
 *  Pure model, no Android types. */
class HomeSectionsTest {

    @Test fun homeSections_areFiveInTheStackedOrder() {
        assertEquals(
            listOf(HomeSection.ALWAYSON, HomeSection.TOOLS, HomeSection.TOYS, HomeSection.CREATE, HomeSection.PACKS),
            HomeSections.all.map { it.section })
    }

    @Test fun alwaysOnIsOneFullWidthCard() {
        val s = HomeSections.all.first { it.section == HomeSection.ALWAYSON }
        assertEquals(listOf(HomeCardSpan.FULL), s.cards.map { it.span })
        assertEquals(listOf("alwayson"), s.cards.map { it.id })
        assertTrue(s.secondary.isEmpty())
    }

    @Test fun toolsIsEightHalfWidthCardsInRegistryOrder() {
        val s = HomeSections.all.first { it.section == HomeSection.TOOLS }
        assertEquals(listOf(
            "triggers", "battery", "calls", "volume", "voice", "visualizer", "downloads", "pomodoro"),
            s.cards.map { it.id })
        assertEquals(Tools.all.map { it.id }, s.cards.map { it.id })
        s.cards.forEach { assertEquals(HomeCardSpan.HALF, it.span) }
        assertTrue(s.secondary.isEmpty())
    }

    @Test fun toysIsSevenHalfWidthCardsInRegistryOrder() {
        val s = HomeSections.all.first { it.section == HomeSection.TOYS }
        assertEquals(Games.all.map { it.id }, s.cards.map { it.id })
        s.cards.forEach { assertEquals(HomeCardSpan.HALF, it.span) }
        assertTrue(s.secondary.isEmpty())
    }

    @Test fun createIsFullWidthCardPlusStepPacksSecondary() {
        val s = HomeSections.all.first { it.section == HomeSection.CREATE }
        assertEquals(listOf("create"), s.cards.map { it.id })
        assertEquals(HomeCardSpan.FULL, s.cards.single().span)
        assertEquals(listOf("step_packs"), s.secondary.map { it.id })
    }

    @Test fun packsIsOneFullWidthCard() {
        val s = HomeSections.all.first { it.section == HomeSection.PACKS }
        assertEquals(listOf("packs"), s.cards.map { it.id })
        assertEquals(HomeCardSpan.FULL, s.cards.single().span)
        assertTrue(s.secondary.isEmpty())
    }
}
