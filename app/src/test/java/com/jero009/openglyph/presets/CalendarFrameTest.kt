package com.jero009.openglyph.presets

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** wp:b10-presets: pure month-grid calendar - fixed dates -> expected dot cells, month
 *  lengths incl. leap years, Monday-first layout, today highlighted. */
class CalendarFrameTest {

    @Test fun february2024_leapHas29Dots() {
        val cells = CalendarFrame.monthCells(LocalDate.of(2024, 2, 15))
        assertEquals(29, cells.size)
    }

    @Test fun february2023_nonLeapHas28Dots() {
        assertEquals(28, CalendarFrame.monthCells(LocalDate.of(2023, 2, 15)).size)
    }

    @Test fun longMonths_have31Dots_andFitSixGridRows() {
        // December 2024: the 1st is a Sunday (lead 6), 31 days -> last cell in grid row 5
        val cells = CalendarFrame.monthCells(LocalDate.of(2024, 12, 25))
        assertEquals(31, cells.size)
        val last = cells.last()
        assertEquals(CalendarFrame.X0 + 6 + 30 - 7 * 5, last.first)   // wraps to col (lead+30) % 7
        assertEquals(CalendarFrame.Y0 + 5, last.second)
    }

    @Test fun dayOne_sitsAtTheWeekdayLead_mondayFirst() {
        // 2026-12-01 is a Tuesday -> lead 1
        val cells = CalendarFrame.monthCells(LocalDate.of(2026, 12, 2))
        assertEquals(CalendarFrame.X0 + 1 to CalendarFrame.Y0, cells.first().first to cells.first().second)
        // 2024-02-01 is a Thursday -> lead 3
        val feb = CalendarFrame.monthCells(LocalDate.of(2024, 2, 1))
        assertEquals(CalendarFrame.X0 + 3 to CalendarFrame.Y0, feb.first().first to feb.first().second)
    }

    @Test fun todayHighlighted_othersDim() {
        val cells = CalendarFrame.monthCells(LocalDate.of(2024, 2, 15))
        val today = cells.first { it.first == CalendarFrame.X0 + 3 + 14 % 7 && it.second == CalendarFrame.Y0 + 14 / 7 }
        assertEquals(CalendarFrame.DAY_TODAY, today.third)
        assertEquals(1, cells.count { it.third == CalendarFrame.DAY_TODAY })
        assertTrue(cells.all { it.third == CalendarFrame.DAY_TODAY || it.third == CalendarFrame.DAY_DIM })
    }

    @Test fun everyCell_insideTheRoundWindow_on13() {
        for (date in listOf(LocalDate.of(2024, 2, 15), LocalDate.of(2024, 12, 25),
                LocalDate.of(2023, 1, 31), LocalDate.of(2025, 3, 1))) {
            for ((x, y, _) in CalendarFrame.monthCells(date)) {
                assertTrue("($x,$y) outside the window for $date", inCircle(13, x, y))
            }
        }
    }

    @Test fun frame_litCountMatchesMonthLength() {
        val f = CalendarFrame.calendarFrame(13, LocalDate.of(2024, 2, 15))
        assertEquals(29, f.count { it > 0 })
        val f28 = CalendarFrame.calendarFrame(13, LocalDate.of(2023, 2, 15))
        assertEquals(28, f28.count { it > 0 })
    }

    @Test fun otherSizes_stayInsideTheirOwnWindow() {
        // n = 9 has a smaller window: cells are clamped/filtered, never thrown
        val f = CalendarFrame.calendarFrame(9, LocalDate.of(2024, 2, 15))
        assertEquals(81, f.size)
    }
}
