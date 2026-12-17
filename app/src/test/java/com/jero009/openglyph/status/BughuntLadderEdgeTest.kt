package com.jero009.openglyph.status

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bug hunt (v2.3.5): builtInLadderFrame edge buckets. The KDoc contract promises "distinct for
 *  every bucket; bucket 0 is a single dim centre dot" — the code lit the first circle pixel of
 *  the top row at full brightness instead. */
class BughuntLadderEdgeTest {
    private fun lit(f: IntArray) = f.withIndex().filter { it.value > 0 }

    @Test fun bucket0_rendersTheDocumentedDimCentreDot() {
        val f = builtInLadderFrame(0)
        val litDots = lit(f)
        assertEquals("one dot", 1, litDots.size)
        assertEquals("dim, not full white", 120, litDots[0].value)
        assertEquals("centre of the window", 6 * 13 + 6, litDots[0].index)
    }

    @Test fun negativeBucket_behavesLikeBucket0() {
        assertTrue(builtInLadderFrame(-5).contentEquals(builtInLadderFrame(0)))
    }

    @Test fun bucket160_fillsTheWholeVisibleWindow() {
        val f = builtInLadderFrame(160)
        val cells = (0 until 169).count { inCircle(13, it % 13, it / 13) }
        assertEquals(cells, f.count { it > 0 })
    }

    @Test fun ladder_isDistinctAndMonotonicBetweenBuckets() {
        var last = -1
        for (bucket in listOf(10, 20, 40, 80, 120, 160)) {
            val c = builtInLadderFrame(bucket).count { it > 0 }
            assertTrue("bucket $bucket ($c) must exceed $last", c > last)
            last = c
        }
    }
}
