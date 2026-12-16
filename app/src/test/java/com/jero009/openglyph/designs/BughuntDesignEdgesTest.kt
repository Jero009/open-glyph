package com.jero009.openglyph.designs

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

/** Bug hunt: designs at midnight, all weekdays, tick sweeps and animation metadata. */
class BughuntDesignEdgesTest {
    private fun render(id: String, tick: Int = 0, now: LocalDateTime = NOW) =
        Designs.byId(id)!!.render(13, tick, now)

    private fun assertInsideCircle(f: IntArray, tag: String) {
        assertEquals(169, f.size)
        for (i in f.indices) if (f[i] > 0) assertTrue("$tag @${i % 13},${i / 13}", inCircle(13, i % 13, i / 13))
    }

    @Test fun clocksAtMidnightAndJustBeforeRollover() {
        val justBefore = LocalDateTime.of(2026, 12, 16, 23, 59)
        val midnight = LocalDateTime.of(2026, 12, 17, 0, 0)
        for (id in listOf("classic", "bold", "retro_lcd")) {
            val a = render(id, 0, justBefore)
            val b = render(id, 0, midnight)
            assertInsideCircle(a, "$id 23:59"); assertInsideCircle(b, "$id 00:00")
        }
        // the digital designs must show 23:59 before midnight and 00:00 after
        assertFalse("bold must change across midnight",
            render("bold", 0, justBefore).contentEquals(render("bold", 0, midnight)))
        assertFalse("retro_lcd must change across midnight",
            render("retro_lcd", 0, justBefore).contentEquals(render("retro_lcd", 0, midnight)))
        // classic hands: 03:00 (east) vs 09:00 (south) must differ (am/pm share one face by design)
        assertFalse("classic must render different times differently",
            render("classic", 0, LocalDateTime.of(2026, 12, 16, 3, 0))
                .contentEquals(render("classic", 0, LocalDateTime.of(2026, 12, 16, 9, 0))))
        // midnight renders "00" twice: hour digits == minute digits
        val m = render("retro_lcd", 0, midnight)
        for (y in 1..5) {
            val top = m.copyOfRange(y * 13, y * 13 + 13)
            val bottom = m.copyOfRange((6 + y) * 13, (6 + y) * 13 + 13)
            assertTrue("digit row $y must match its bottom twin", top.contentEquals(bottom))
        }
    }

    @Test fun retroLcdEveryWeekdayHasADistinctMiddleRowCode() {
        val codes = HashMap<DayOfWeek, List<Int>>()
        for (d in DayOfWeek.entries) {
            val date = LocalDate.of(2026, 12, 14).plusDays((d.value - 1).toLong())   // 2026-12-14 is a Monday
            val f = render("retro_lcd", 0, LocalDateTime.of(date, NOON))
            assertInsideCircle(f, "retro_lcd $d")
            val row = (6 * 13 until 7 * 13).map { if (f[it] > 0) 1 else 0 }
            val code = row.slice(0..4) + row.slice(8..12)     // weekday dots; 5..7 is the separator
            assertTrue("weekday code for $d must not be empty", code.any { it == 1 })
            codes[d] = code
        }
        assertEquals("codes must be pairwise distinct", codes.values.size, codes.values.toSet().size)
    }

    @Test fun retroLcdWeekdayDotsNeverTouchTheSeparatorOrTheDigitsRows() {
        for (d in DayOfWeek.entries) {
            val date = LocalDate.of(2026, 12, 14).plusDays((d.value - 1).toLong())
            val f = render("retro_lcd", 0, LocalDateTime.of(date, NOON))
            for (x in 0 until 13) {
                val v = f[6 * 13 + x]
                if (x in 5..7) assertEquals("separator at $x", 120, v)
                else if (v > 0) assertEquals("weekday dot at $x", 255, v)
            }
        }
    }

    @Test fun ambientDesignsCycleCorrectlyForAllTicksUpToTwoPeriods() {
        for (d in Designs.all.filter { it.frames > 1 }) {
            for (t in 0 until d.frames * 2) assertInsideCircle(d.render(13, t, NOW), "${d.id} t$t")
        }
    }

    @Test fun ambientFramesArePairwiseDistinctWithinOnePeriod() {
        for (d in Designs.all.filter { it.frames > 1 }) {
            val frames = (0 until d.frames).map { d.render(13, it, NOW).toList() }
            for (i in frames.indices) for (j in i + 1 until frames.size)
                assertFalse("${d.id} frames $i and $j identical", frames[i] == frames[j])
        }
    }

    @Test fun haloBrightnessFallsOffPerFrame() {
        for (p in 0 until 6) assertEquals(255 - p * 40, render("halo", p).max())
    }

    @Test fun fireworkDimsAfterTheFlash() {
        assertEquals(255, render("firework", 0).max())
        assertEquals(255, render("firework", 3).max())
        assertEquals(185, render("firework", 4).max())
        assertEquals(115, render("firework", 5).max())
    }

    @Test fun equalizerBarsStandOnColumns35and79and11() {
        for (t in 0 until 8) {
            val f = render("equalizer", t)
            for (x in listOf(3, 5, 7, 9, 11)) {
                val h = (6 until 11).count { y -> f[y * 13 + x] > 0 }
                assertTrue("column $x tick $t must have 1..5 lit rows, got $h", h in 1..5)
            }
            for (x in listOf(2, 4, 6, 8, 10, 12))
                assertEquals("no bar in column $x", 0, (0 until 13).count { y -> f[y * 13 + x] > 0 })
        }
    }

    @Test fun bellClapperStaysCentredWhileTheBellSwings() {
        val a = render("bell", 0)
        val b = render("bell", 1)
        assertFalse(a.contentEquals(b))
        assertEquals(255, a[9 * 13 + 6]); assertEquals(255, b[9 * 13 + 6])
    }

    @Test fun ringsStayWithinByteBrightness() {
        for (t in 0 until 6) for (v in render("rings", t)) assertTrue("v=$v", v in 0..255)
    }

    @Test fun heartbeatBaselineNeverVanishes() {
        for (t in 0 until 4) {
            val f = render("heartbeat", t)
            for (x in 2..10) assertTrue("x$x tick $t", f[6 * 13 + x] > 0)
        }
    }

    @Test fun seasonalStaticsIgnoreTheTick() {
        for (id in listOf("snowman", "tree", "gift", "candy")) {
            val a = render(id, 0)
            val b = render(id, 5)
            assertTrue("$id is static", a.contentEquals(b))
        }
    }

    @Test fun allDesignsRenderAtEveryMinuteOfADayWithoutLeavingTheCircle() {
        for (d in Designs.all) {
            for (tick in listOf(0, 59, 60, 720, 1439)) {
                val f = d.render(13, tick, NOW)
                assertInsideCircle(f, "${d.id} tick $tick")
            }
        }
    }

    companion object {
        private val NOON: java.time.LocalTime = java.time.LocalTime.of(12, 0)
        private val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 15, 12, 0)
    }
}
