package com.jero009.openglyph.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GamesRegistryTest {
    @Test fun registryListsAllSevenGames() {
        assertEquals(listOf("pong", "labyrinth", "hotpotato", "brick", "asteroid", "reaction", "coin"), Games.all.map { it.id })
        for (g in Games.all) {
            assertTrue(g.nameRes != 0)
            assertTrue(g.summaryRes != 0)
            assertTrue(g.controlsRes != 0)
            assertNotNull(Games.byId(g.id))
        }
    }

    @Test fun createReturnsTheMatchingGame() {
        assertTrue(Games.create("pong") is Pong)
        assertTrue(Games.create("labyrinth") is Labyrinth)
        assertTrue(Games.create("hotpotato") is HotPotato)
        assertTrue(Games.create("brick") is Brick)
        assertTrue(Games.create("asteroid") is Asteroid)
        assertTrue(Games.create("reaction") is Reaction)
        assertTrue(Games.create("coin") is Coin)
    }
}
