package com.jero009.openglyph.effects

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** Pure frame transforms: geometry, value ranges, round mask, documented empty cases. */
class EffectsTest {
    private val n = 13

    private fun dist(x: Int, y: Int): Float {
        val c = (n - 1) / 2.0f
        return hypot(x - c, y - c)
    }

    private fun disc() = Frame(n * n) { i -> if (inCircle(n, i % n, i / n)) 255 else 0 }
    private fun ring() = Frame(n * n) { i -> if (inCircle(n, i % n, i / n) && dist(i % n, i / n) >= 4f) 255 else 0 }
    private fun leftHalf() = Frame(n * n) { i -> val x = i % n; if (inCircle(n, x, i / n) && x <= (n - 1) / 2) 255 else 0 }
    private fun dot(x: Int, y: Int, v: Int = 200) = Frame(n * n) { i -> if (i == y * n + x) v else 0 }
    private fun at(f: Frame, x: Int, y: Int) = f[y * n + x]

    // ---- rotate90 ----

    @Test fun `rotate90 moves a dot clockwise and four steps restore`() {
        val f = dot(4, 2)
        val r1 = rotate90(f, 1)
        assertEquals(200, at(r1, n - 1 - 2, 4))
        assertEquals(0, at(r1, 4, 2))
        val full = (1..4).fold(f) { cur, _ -> rotate90(cur, 1) }
        assertTrue(full.contentEquals(f))
        assertTrue(rotate90(f, 0).contentEquals(f))
        assertTrue(rotate90(f, 5).contentEquals(rotate90(f, 1)))
        assertTrue(rotate90(f, -1).contentEquals(rotate90(f, 3)))
    }

    // ---- flipV ----

    @Test fun `flipV mirrors rows and twice restores`() {
        val f = dot(4, 2)
        val f1 = flipV(f)
        assertEquals(200, at(f1, 4, n - 1 - 2))
        assertEquals(0, at(f1, 4, 2))
        assertTrue(flipV(flipV(f)).contentEquals(f))
        val g = Frame(n * n) { i -> if (inCircle(n, i % n, i / n)) 90 + (i % 60) else 0 }
        for (y in 0 until n) for (x in 0 until n) {
            if (inCircle(n, x, y)) assertEquals(at(g, x, y), at(flipV(g), x, n - 1 - y))
        }
    }

    // ---- invert ----

    @Test fun `invert flips inside the circle and keeps the mask dark`() {
        val g = Frame(n * n) { i -> if (inCircle(n, i % n, i / n)) 90 + (i % 60) else 0 }
        val out = invert(g)
        for (i in g.indices) {
            if (inCircle(n, i % n, i / n)) assertEquals(255 - g[i], out[i]) else assertEquals(0, out[i])
        }
        assertTrue("inverting a fully lit disc is legitimately all dark (documented)", invert(disc()).all { it == 0 })
    }

    // ---- range ----

    @Test fun `range remaps the endpoints and mid grey`() {
        val g = Frame(n * n) { i -> if (inCircle(n, i % n, i / n)) if (i % 2 == 0) 255 else 0 else 0 }
        val out = range(g, 60, 200)
        for (i in g.indices) {
            if (!inCircle(n, i % n, i / n)) assertEquals(0, out[i])
            else assertEquals(if (i % 2 == 0) 200 else 60, out[i])
        }
        val mid = range(Frame(n * n) { i -> if (inCircle(n, i % n, i / n)) 128 else 0 }, 60, 200)
        assertEquals(60 + Math.round(128 * (200 - 60) / 255.0).toInt(), at(mid, 6, 6))
    }

    // ---- brightness ----

    @Test fun `brightness scales and clamps`() {
        val g = Frame(n * n) { i -> if (inCircle(n, i % n, i / n)) if (i % 2 == 0) 100 else 200 else 0 }
        assertEquals(50, at(brightness(g, 0.5f), 6, 6))      // i=84 even -> 100
        assertEquals(200, at(brightness(g, 2f), 6, 6))
        assertEquals(255, at(brightness(g, 2f), 6, 7))       // i=97 odd -> 200*2 clamped
    }

    // ---- contrast ----

    @Test fun `contrast pushes and pulls around mid grey`() {
        val g = Frame(n * n) { i -> if (inCircle(n, i % n, i / n)) listOf(128, 192, 64)[i % 3] else 0 }
        val hard = contrast(g, 2f)
        assertEquals(128, at(hard, 6, 6))                    // i=84 -> 128 stays
        assertEquals(255, at(hard, 6, 7))                    // i=85 -> (192-128)*2+128 clamped
        assertEquals(0, at(hard, 6, 8))                      // i=86 -> (64-128)*2+128 -> 0
        assertEquals(160, at(contrast(g, 0.5f), 6, 7))       // (192-128)*0.5+128
    }

    @Test fun `contrast below one keeps the mask dark`() {
        val g = Frame(n * n) { i -> if (inCircle(n, i % n, i / n)) (i * 91 + 17) % 256 else 0 }
        for (f in listOf(0.5f, 0f)) {
            val out = contrast(g, f)
            for (i in out.indices) if (!inCircle(n, i % n, i / n)) assertEquals("factor $f dot $i", 0, out[i])
        }
    }

    // ---- mirror ----

    @Test fun `mirror keeps the left half and reflects it to the right`() {
        val f = Frame(n * n) { i -> if (inCircle(n, i % n, i / n)) (i * 37) % 256 else 0 }
        val m = mirror(f)
        for (y in 0 until n) for (x in 0 until n) {
            assertEquals("row $y symmetric", at(m, n - 1 - x, y), at(m, x, y))
            if (x <= (n - 1) / 2) assertEquals("left half kept at $x,$y", at(f, x, y), at(m, x, y))
        }
    }

    // ---- outline ----

    @Test fun `outline keeps dots beside an unlit in-circle neighbour and clears the interior`() {
        val holed = Frame(n * n) { i -> if (inCircle(n, i % n, i / n) && dist(i % n, i / n) > 1.5f) 255 else 0 }
        val out = outline(holed)
        assertEquals(0, at(out, 6, 6))                       // hole centre stays dark
        assertEquals(255, at(out, 8, 6))                     // hole rim: neighbour at dist 1 is unlit
        assertEquals(0, at(out, 11, 6))                      // outer field: all in-circle neighbours lit
        assertTrue("solid disc has no edges: documented empty case", outline(disc()).all { it == 0 })
    }

    @Test fun `outline keeps a lone dot`() {
        val out = outline(dot(6, 6))
        assertEquals(200, at(out, 6, 6))
        assertEquals(1, out.count { it > 0 })
    }

    // ---- breathe ----

    @Test fun `breathe fades down and up over its period and wraps`() {
        val f = disc()
        assertTrue(breathe(f, 1000, 0).contentEquals(f))
        assertTrue("mid period is the documented dark dip", breathe(f, 1000, 500).all { it == 0 })
        assertEquals(127, at(breathe(f, 1000, 250), 6, 6))
        assertEquals(127, at(breathe(f, 1000, 750), 6, 6))
        assertTrue(breathe(f, 1000, 1250).contentEquals(breathe(f, 1000, 250)))
        assertTrue("degenerate period stays lit", breathe(f, 0, 123).contentEquals(f))
        assertTrue("period 1 has no visible cycle and must not divide by zero", breathe(f, 1, 123).contentEquals(f))
    }

    // ---- shared invariants ----

    @Test fun `every transform keeps size, the 0 to 255 range and the round mask`() {
        val srcs = listOf(
            disc(), ring(), leftHalf(),
            Frame(n * n) { i -> if (inCircle(n, i % n, i / n)) (i * 91 + 17) % 256 else 0 })
        val outs = srcs.flatMap { f ->
            listOf(rotate90(f, 1), rotate90(f, 3), invert(f), range(f, 60, 200), brightness(f, 1.4f),
                contrast(f, 1.6f), contrast(f, 0.5f), contrast(f, 0f), mirror(f), outline(f), breathe(f, 1000, 300))
        }
        for (o in outs) {
            assertEquals(n * n, o.size)
            for (i in o.indices) {
                assertTrue("value ${o[i]} out of range at $i", o[i] in 0..255)
                if (!inCircle(n, i % n, i / n)) assertEquals(0, o[i])
            }
        }
    }
}
