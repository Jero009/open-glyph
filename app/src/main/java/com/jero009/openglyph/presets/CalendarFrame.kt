package com.jero009.openglyph.presets

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import java.time.LocalDate

// wp:b10-presets
// WP-B10 calendar live design: the month as a grid of dim dots with today bright. Pure
// geometry (JVM tested against fixed dates incl. leap months); the 13x13 frame keeps every
// cell inside the round window. n != 13 simply clips cells through Grid.set's mask.

object CalendarFrame {
    const val DAY_DIM = 110
    const val DAY_TODAY = 255
    const val X0 = 3        // first weekday column on 13x13 (cols 3..9, the safe zone)
    const val Y0 = 2        // first week row (rows 2..7 - a 31-day late-starting month needs 6 rows)

    /** (x, y, brightness) per day, Monday-first 7-column grid; the last cell is today (bright). */
    fun monthCells(date: LocalDate): List<Triple<Int, Int, Int>> {
        val lead = date.withDayOfMonth(1).dayOfWeek.value - 1   // Monday = 0, of the MONTH's 1st
        val days = date.lengthOfMonth()
        return (1..days).map { d ->
            val idx = lead + d - 1
            Triple(X0 + idx % 7, Y0 + idx / 7, if (d == date.dayOfMonth) DAY_TODAY else DAY_DIM)
        }
    }

    fun calendarFrame(n: Int, date: LocalDate): Frame = Grid(n).apply {
        for ((x, y, v) in monthCells(date)) set(x, y, v)
    }.frame()
}
// /wp:b10-presets
