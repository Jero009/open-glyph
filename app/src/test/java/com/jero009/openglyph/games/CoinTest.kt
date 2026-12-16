package com.jero009.openglyph.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CoinTest {
    @Test fun flipAnimatesThenShowsHeadsOrTails() {
        val c = Coin(Random(9))
        c.flip()
        assertTrue(c.tossing)
        var guard = 0
        while (c.tossing && guard++ < 20) c.step(100, 0f)
        assertTrue(c.result == 'H' || c.result == 'T')
        assertTrue(guard in 6..9)   // 640 ms toss at 100 ms steps
    }

    @Test fun tapAndShakeBothFlip() {
        val a = Coin(Random(1))
        a.onTap(0.3f)
        assertTrue(a.tossing)
        val b = Coin(Random(2))
        b.onShake()
        assertTrue(b.tossing)
    }

    @Test fun idleCoinSpinsThroughDistinctFrames() {
        val c = Coin(Random(1))
        val seen = HashSet<String>()
        repeat(40) { seen.add(c.step(100, 0f).toList().toString()) }
        assertTrue("idle spin has several frames", seen.size >= 3)
    }

    @Test fun headsAndTailsLettersRender() {
        val c = Coin(Random(1))
        c.result = 'H'
        val h = c.step(0, 0f)
        assertEquals(255, h[4 * 13 + 5])   // left stroke of H
        assertEquals(255, h[6 * 13 + 6])   // crossbar of H
        dumpPpm("coin_heads", h)
        c.result = 'T'
        val t = c.step(0, 0f)
        assertEquals(255, t[4 * 13 + 6])   // T top centre
        assertEquals(255, t[8 * 13 + 6])   // T stem bottom
        dumpPpm("coin_tails", t)
    }
}
