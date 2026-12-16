package com.jero009.openglyph.games

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Bug hunt: Coin toss timing and rendering edges. */
class BughuntCoinEdgeTest {
    @Test fun zeroDtKeepsTheCoinInTheAir() {
        val c = Coin(Random(1))
        c.flip()
        c.step(0, 0f, 0f)
        assertTrue(c.tossing)
        assertEquals(0f, c.tossT, 1e-6f)
        assertNull(c.result)
    }

    @Test fun enormousDtLandsTheCoinInOneStep() {
        val c = Coin(Random(2))
        c.flip()
        c.step(1_000_000, 0f, 0f)
        assertFalse(c.tossing)
        assertTrue(c.result == 'H' || c.result == 'T')
    }

    @Test fun tossCompletesExactlyAt640ms() {
        val c = Coin(Random(3))
        c.flip()
        c.step(639, 0f, 0f)
        assertTrue(c.tossing)
        c.step(1, 0f, 0f)
        assertFalse(c.tossing)
        assertTrue(c.result != null)
    }

    @Test fun tossWidthIndexStaysInBoundsForEveryDt() {
        for (dt in listOf(1L, 7L, 13L, 80L, 640L)) {
            val c = Coin(Random(4))
            c.flip()
            var guard = 0
            while (c.tossing && guard++ < 1000) {
                val f = c.step(dt, 0f, 0f)
                for (i in f.indices) if (f[i] > 0) assertTrue("dt $dt", inCircle(13, i % 13, i / 13))
            }
            assertTrue(guard <= 640)
        }
    }

    @Test fun resultLetterSurvivesFurtherStepsAndBlocksRefilterUntilFlipped() {
        val c = Coin(Random(5))
        c.flip()
        while (c.tossing) c.step(100, 0f, 0f)
        val shown = c.result!!
        repeat(10) { c.step(100, 0f, 0f) }
        assertEquals(shown, c.result)
        c.flip()
        assertNull("new toss clears the old result", c.result)
        assertTrue(c.tossing)
    }

    @Test fun idleSpinWrapsEvery32Steps() {
        val c = Coin(Random(6))
        val first = c.step(0, 0f, 0f)         // tick 1
        repeat(30) { c.step(0, 0f, 0f) }
        val wrapped = c.step(0, 0f, 0f)       // tick 32
        assertTrue(first.contentEquals(wrapped))
    }

    @Test fun lettersRenderFullyInsideTheCircle() {
        val c = Coin(Random(7))
        for (r in listOf('H', 'T')) {
            c.result = r
            val f = c.step(0, 0f, 0f)
            assertTrue("letter $r too sparse: ${f.count { it > 0 }}", f.count { it > 0 } >= 7)
            for (i in f.indices) if (f[i] > 0) assertTrue(inCircle(13, i % 13, i / 13))
        }
    }
}
