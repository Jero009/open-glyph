package com.jero009.openglyph.ui

import com.jero009.openglyph.games.Games
import com.jero009.openglyph.matrix.sideOf
import com.jero009.openglyph.tools.Tools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The 5x5 dot icons of the home TOOLS/TOYS grid cards: every icon lights up inside its grid. */
class HomeIconsTest {

    @Test fun toolIcons_lightWithinFiveByFive() {
        Tools.all.forEach { t ->
            val f = homeToolIcon(t.id)
            assertEquals(25, f.size)
            assertEquals(5, sideOf(f))
            assertTrue("no lit pixels for " + t.id, f.any { it > 0 })
        }
    }

    @Test fun gameIcons_lightWithinFiveByFive() {
        Games.all.forEach { g ->
            val f = homeGameIcon(g.id)
            assertEquals(25, f.size)
            assertEquals(5, sideOf(f))
            assertTrue("no lit pixels for " + g.id, f.any { it > 0 })
        }
    }

    @Test fun sectionAndCardIcons_areDistinctEnough() {
        // coin (solid disc) must differ from the AOD ring, pomodoro clock from the gear
        assertTrue(homeGameIcon("coin").count { it > 0 } > homeSectionIcon(HomeSection.AOD).count { it > 0 })
        assertTrue(!homeToolIcon("pomodoro").contentEquals(gearIcon()))
    }

    @Test fun drawAndPacksIcons_lightWithinFiveByFive() {
        listOf(homeDrawIcon(), homePacksIcon()).forEach {
            assertEquals(25, it.size)
            assertEquals(5, sideOf(it))
            assertTrue(it.any { v -> v > 0 })
        }
    }

    @Test fun unknownIds_fallBackToTheSectionGlyph() {
        assertTrue(homeToolIcon("???").contentEquals(homeSectionIcon(HomeSection.TOOLS)))
        assertTrue(homeGameIcon("???").contentEquals(homeSectionIcon(HomeSection.TOYS)))
    }
}
