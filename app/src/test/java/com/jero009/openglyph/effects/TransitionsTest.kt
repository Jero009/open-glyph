package com.jero009.openglyph.effects

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.hypot

/** Pure A-to-B transitions: exact endpoints, full-size frames, per-kind midpoint behaviour. */
class TransitionsTest {
    private val n = 13

    private fun dist(x: Int, y: Int): Float {
        val c = (n - 1) / 2.0f
        return hypot(x - c, y - c)
    }

    /** Synthetic lit ring (dark middle) - frame A of the PPM review pair. */
    private fun ring() = Frame(n * n) { i -> if (inCircle(n, i % n, i / n) && dist(i % n, i / n) >= 4f) 255 else 0 }

    /** Synthetic bright disc - frame B. Built here because wiring a real stored design into a JVM test needs the store. */
    private fun disc() = Frame(n * n) { i -> if (inCircle(n, i % n, i / n) && dist(i % n, i / n) <= 3f) 255 else 0 }

    private fun level(v: Int) = Frame(n * n) { i -> if (inCircle(n, i % n, i / n)) v else 0 }
    private fun at(f: Frame, x: Int, y: Int) = f[y * n + x]

    // ---- endpoints and size for all kinds ----

    @Test fun `t zero is exactly a and t one is exactly b for every kind`() {
        val a = ring(); val b = disc()
        for (k in TransitionKind.entries) {
            assertArrayEquals("t=0 $k", a, transition(a, b, n, 0f, k))
            assertArrayEquals("t=1 $k", b, transition(a, b, n, 1f, k))
        }
    }

    @Test fun `every kind produces full size frames across the timeline`() {
        val a = ring(); val b = disc()
        val ts = listOf(0f, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, 1f)
        for (k in TransitionKind.entries) for (t in ts) assertEquals("$k at $t", n * n, transition(a, b, n, t, k).size)
    }

    // ---- shared invariants ----

    @Test fun `every kind keeps the round mask dark across the timeline`() {
        val a = level(255); val b = level(255)        // full lit discs: any mask leak lights a corner
        for (k in TransitionKind.entries) for (t in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            val out = transition(a, b, n, t, k)
            for (i in out.indices) {
                if (!inCircle(n, i % n, i / n)) assertEquals("$k lit outside the mask at t=$t, dot $i", 0, out[i])
            }
        }
    }

    // ---- per-kind midpoints ----

    @Test fun `fade blends every dot linearly`() {
        val a = level(40); val b = level(220)
        val mid = transition(a, b, n, 0.5f, TransitionKind.Fade)
        for (i in a.indices) assertEquals(a[i] + Math.round((b[i] - a[i]) * 0.5f).toInt(), mid[i])
    }

    @Test fun `wipe reveals b from the left with a monotone edge`() {
        val a = level(100); val b = level(200)
        val mid = transition(a, b, n, 0.5f, TransitionKind.Wipe)
        assertEquals(200, at(mid, 0, 6))
        assertEquals(100, at(mid, n - 1, 6))
        for (y in 0 until n) for (x in 1 until n) {
            if (inCircle(n, x, y) && inCircle(n, x - 1, y) && at(mid, x, y) == 200) assertEquals("wipe regressed at $x,$y", 200, at(mid, x - 1, y))
        }
    }

    @Test fun `drop reveals b from the top with a monotone edge`() {
        val a = level(100); val b = level(200)
        val mid = transition(a, b, n, 0.5f, TransitionKind.Drop)
        assertEquals(200, at(mid, 6, 0))
        assertEquals(100, at(mid, 6, n - 1))
        for (y in 1 until n) for (x in 0 until n) {
            if (inCircle(n, x, y) && inCircle(n, x, y - 1) && at(mid, x, y) == 200) assertEquals("drop regressed at $x,$y", 200, at(mid, x, y - 1))
        }
    }

    @Test fun `dissolve is deterministic seeded and per dot monotone`() {
        val a = ring(); val b = disc()
        val s1 = transition(a, b, n, 0.4f, TransitionKind.Dissolve, seed = 7)
        assertArrayEquals("same seed same pattern", s1, transition(a, b, n, 0.4f, TransitionKind.Dissolve, seed = 7))
        assertFalse("seed changes the pattern", s1.contentEquals(transition(a, b, n, 0.4f, TransitionKind.Dissolve, seed = 8)))
        val early = transition(a, b, n, 0.2f, TransitionKind.Dissolve, seed = 7)
        val late = transition(a, b, n, 0.8f, TransitionKind.Dissolve, seed = 7)
        var switchedEarly = 0; var switchedLate = 0
        for (i in a.indices) {
            assertTrue("dot $i is neither a nor b (early)", early[i] == a[i] || early[i] == b[i])
            assertTrue("dot $i is neither a nor b (late)", late[i] == a[i] || late[i] == b[i])
            if (early[i] == b[i]) {
                switchedEarly++
                assertEquals("dot $i regressed", b[i], late[i])
            }
            if (late[i] == b[i]) switchedLate++
        }
        assertTrue("no progress at t=0.2 (switched=$switchedEarly)", switchedEarly in 1 until 137)
        assertTrue("stuck at t=0.8 (early=$switchedEarly late=$switchedLate)", switchedLate > switchedEarly)
    }

    @Test fun `scatter spreads the switch centre outward with jitter`() {
        val a = ring(); val b = disc()
        val mid = transition(a, b, n, 0.3f, TransitionKind.Scatter)
        assertEquals("centre switched first", at(b, 6, 6), at(mid, 6, 6))
        assertEquals("rim still a", at(a, 6, 0), at(mid, 6, 0))
        for (i in a.indices) assertTrue("dot $i is neither a nor b", mid[i] == a[i] || mid[i] == b[i])
    }

    @Test fun `iris grows a centered circle of b`() {
        val a = ring(); val b = disc()
        val mid = transition(a, b, n, 0.5f, TransitionKind.Iris)
        assertEquals("centre revealed", at(b, 6, 6), at(mid, 6, 6))
        assertEquals("rim still a", at(a, 6, 0), at(mid, 6, 0))
        val late = transition(a, b, n, 0.99f, TransitionKind.Iris)
        for (i in late.indices) if (inCircle(n, i % n, i / n)) assertEquals("iris missed $i", b[i], late[i])
    }

    @Test fun `slide pushes a out left as b enters from the right`() {
        val a = ring(); val b = disc()
        val mid = transition(a, b, n, 0.5f, TransitionKind.Slide)
        val shift = Math.round(0.5f * n)                                  // 7 columns on 13
        for (y in 0 until n) for (x in 0 until n) {
            if (!inCircle(n, x, y)) { assertEquals("slide lit outside the mask at $x,$y", 0, at(mid, x, y)); continue }
            val expected = if (x + shift < n) at(a, x + shift, y) else at(b, x + shift - n, y)
            assertEquals("slide at $x,$y", expected, at(mid, x, y))
        }
    }

    @Test fun `zoom shrinks a then grows b about the centre`() {
        val a = level(100); val b = level(200)
        val first = transition(a, b, n, 0.25f, TransitionKind.Zoom)       // a at scale 0.75
        assertTrue("first half only shows a", first.all { it == 0 || it == 100 })
        assertEquals(100, at(first, 6, 6))
        assertEquals("rim squeezed dark", 0, at(first, 6, 0))
        val second = transition(a, b, n, 0.75f, TransitionKind.Zoom)      // b at scale 0.75
        assertTrue("second half only shows b", second.all { it == 0 || it == 200 })
        assertEquals(200, at(second, 6, 6))
    }

    // ---- visual gate: PPM snapshots of ring -> disc at t=0.5 ----

    @Test fun `dumps midpoint PPM frames of ring to disc for review`() {
        val a = ring(); val b = disc()
        dump("transition_a_ring", a)
        dump("transition_b_disc", b)
        for (k in listOf(TransitionKind.Fade, TransitionKind.Wipe, TransitionKind.Iris, TransitionKind.Zoom)) {
            val mid = transition(a, b, n, 0.5f, k)
            dump("transition_${k.name.lowercase()}_mid", mid)
            assertEquals(n * n, mid.size)
        }
    }

    /** PPM snapshot for visual review (same format as the other frame dumps; convert with PIL on the PC). */
    private fun dump(name: String, f: IntArray) {
        val side = com.jero009.openglyph.matrix.sideOf(f)
        val dir = File("build/reports/frames").apply { mkdirs() }
        File(dir, "$name.ppm").writeText(buildString {
            append("P3\n$side $side\n255\n")
            f.forEach { v -> val g = v and 0xFF; append("$g $g $g\n") }
        })
    }
}
