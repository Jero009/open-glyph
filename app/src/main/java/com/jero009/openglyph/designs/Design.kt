package com.jero009.openglyph.designs

import android.content.Context
import com.jero009.openglyph.R
import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.matrix.clockTwoLine
// wp:b10-presets
import com.jero009.openglyph.presets.BatteryFrame
import com.jero009.openglyph.presets.CalendarFrame
// /wp:b10-presets
import java.time.DayOfWeek
import java.time.LocalDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

// wp:b10-presets: DesignKind.LIVE extension - the WP-B10 live frame types (CALENDAR/BATTERY) join the clock.
enum class DesignKind { CLOCK, AMBIENT, SEASONAL, LIVE }
// /wp:b10-presets

/** One always-on design: a pure frame function. `tick` drives animations (AOD toy uses the minute of day). */
class Design(val id: String, val nameRes: Int, val summaryRes: Int, val kind: DesignKind,
             val frames: Int = 1, val frameDurMs: Long = 1000,
             val frameDurMsList: List<Long>? = null,
             val render: (n: Int, tick: Int, now: LocalDateTime) -> Frame)

/** How long one animation step lasts: animated custom glyphs at their own cadence, everything else at 1 fps. */
fun animationDelayMs(d: Design): Long = if (d.frames > 1) d.frameDurMs.coerceIn(50, 10000) else 1000

/** Store v4: per-frame durations - each frame shows for its own duration, wrapping by index. */
fun animationDelayMs(d: Design, frameIndex: Int): Long =
    d.frameDurMsList?.getOrNull(frameIndex.mod(d.frameDurMsList.size))?.coerceIn(50, 10000)
        ?: animationDelayMs(d)

/** Pure playback mapping: the frame shown at [tick], always in 0 until [frames] (also for negative ticks). */
fun frameIndex(tick: Int, frames: Int): Int = if (frames <= 0) 0 else ((tick % frames) + frames) % frames

/** Sweep: the frame an animated design shows [elapsedMs] into playback, paced exactly by
 *  [animationDelayMs] in wall time - the same frame sequence no matter how often the render
 *  loop polls (the loop used to advance one frame per tick, so dropping it to 100 ms sped
 *  every animated design up 2.5x). Single-frame designs always map to 0.
 *  Store v4: a matching frameDurMsList accumulates per-frame durations (each clamped exactly
 *  like [animationDelayMs] handles it) instead of striding at the uniform mean. */
fun frameIndexAt(d: Design, elapsedMs: Long): Int {
    if (d.frames <= 1) return 0
    val list = d.frameDurMsList
    if (list != null && list.size == d.frames) {
        val durs = IntArray(d.frames) { animationDelayMs(d, it).toInt() }
        var t = elapsedMs.coerceAtLeast(0).mod(durs.sumOf { it.toLong() })
        for (i in durs.indices) { t -= durs[i]; if (t < 0) return i }
        return durs.size - 1
    }
    return frameIndex((elapsedMs / animationDelayMs(d).coerceAtLeast(1)).toInt(), d.frames)
}

object Designs {
    val all = listOf(
        Design("classic", R.string.design_classic, R.string.design_classic_s, DesignKind.CLOCK) { n, _, now -> classic(n, now) },
        Design("bold", R.string.design_bold, R.string.design_bold_s, DesignKind.CLOCK) { n, _, now -> clockTwoLine(n, now.hour, now.minute) },
        Design("retro_lcd", R.string.design_retro_lcd, R.string.design_retro_lcd_s, DesignKind.CLOCK) { n, _, now -> retroLcd(n, now) },
        Design("halo", R.string.design_halo, R.string.design_halo_s, DesignKind.AMBIENT, frames = 6) { n, t, _ -> halo(n, t) },
        Design("dive", R.string.design_dive, R.string.design_dive_s, DesignKind.AMBIENT, frames = 8) { n, t, _ -> dive(n, t) },
        Design("rings", R.string.design_rings, R.string.design_rings_s, DesignKind.AMBIENT, frames = 6) { n, t, _ -> rings(n, t) },
        Design("equalizer", R.string.design_equalizer, R.string.design_equalizer_s, DesignKind.AMBIENT, frames = 8) { n, t, _ -> equalizer(n, t) },
        Design("heartbeat", R.string.design_heartbeat, R.string.design_heartbeat_s, DesignKind.AMBIENT, frames = 4) { n, t, _ -> heartbeat(n, t) },
        Design("snowflake", R.string.design_snowflake, R.string.design_snowflake_s, DesignKind.AMBIENT, frames = 4) { n, t, _ -> snowflake(n, t) },
        Design("snowman", R.string.design_snowman, R.string.design_snowman_s, DesignKind.SEASONAL) { n, _, _ -> snowman(n) },
        Design("tree", R.string.design_tree, R.string.design_tree_s, DesignKind.SEASONAL) { n, _, _ -> tree(n) },
        Design("gift", R.string.design_gift, R.string.design_gift_s, DesignKind.SEASONAL) { n, _, _ -> gift(n) },
        Design("firework", R.string.design_firework, R.string.design_firework_s, DesignKind.SEASONAL, frames = 6) { n, t, _ -> firework(n, t) },
        Design("candy", R.string.design_candy, R.string.design_candy_s, DesignKind.SEASONAL) { n, _, _ -> candy(n) },
        Design("bell", R.string.design_bell, R.string.design_bell_s, DesignKind.SEASONAL, frames = 2) { n, t, _ -> bell(n, t) },
        Design("gammaramp", R.string.design_gammaramp, R.string.design_gammaramp_s, DesignKind.AMBIENT,
            frames = 11, frameDurMs = 300) { n, t, _ -> gammaRamp(n, t) },
        Design("gammacolumns", R.string.design_gammacolumns, R.string.design_gammacolumns_s, DesignKind.AMBIENT) { n, _, _ -> gammaColumns(n) },
        // wp:b10-presets: the two new live kinds - pure renderers delegating to presets/ frames.
        // Clock behaviour above is untouched; battery percent comes from the toy-refreshed cache.
        Design("calendar", R.string.design_calendar, R.string.design_calendar_s, DesignKind.LIVE) { n, _, now -> CalendarFrame.calendarFrame(n, now.toLocalDate()) },
        Design("battery", R.string.design_battery, R.string.design_battery_s, DesignKind.LIVE) { n, _, _ -> BatteryFrame.batteryFrame(n, BatteryFrame.livePercent()) },
        // /wp:b10-presets
        // wp:b15-achievements: the three bundled seasonal BONUS designs (our own original dot
        // patterns, DesignKind.SEASONAL). They ship bundled; unlock STATUS is communicated on
        // the achievements screen only - nothing already bundled here becomes gated.
        Design("frostfall", R.string.design_frostfall, R.string.design_frostfall_s, DesignKind.SEASONAL) { n, _, _ -> frostfall(n) },
        Design("emberline", R.string.design_emberline, R.string.design_emberline_s, DesignKind.SEASONAL) { n, _, _ -> emberline(n) },
        Design("bloomwave", R.string.design_bloomwave, R.string.design_bloomwave_s, DesignKind.SEASONAL) { n, _, _ -> bloomwave(n) },
        // /wp:b15-achievements
    )

    fun byId(id: String): Design? = all.firstOrNull { it.id == id }

    /** One saved glyph as an animated design: renders frame `tick % frames` at the glyph's own duration. */
    fun customDesignOf(g: CustomGlyph): Design = Design(g.id, 0, 0, DesignKind.AMBIENT,
        frames = g.frames.size, frameDurMs = g.frameDurMs.toLong(),
        frameDurMsList = g.frameDurMsList?.map { it.toLong() }) { n, tick, _ ->
        if (n != 13) Frame(n * n) else g.frames[frameIndex(tick, g.frames.size)].copyOf()
    }

    /** Custom glyphs as designs; ids are `custom:<name>` (as stored by Settings). */
    fun customDesigns(ctx: Context): List<Design> = Settings.customGlyphs(ctx).map { customDesignOf(it) }

    /** A design by built-in id or custom glyph id; falls back to `classic`. */
    fun resolve(ctx: Context, id: String): Design? =
        byId(id) ?: customDesigns(ctx).firstOrNull { it.id == id } ?: byId("classic")
}

private fun frame(n: Int, draw: Grid.() -> Unit): Frame = Grid(n).apply(draw).frame()

// ---- Gamma ramp (2.6.10 test design): the whole round window at ONE brightness, stepping
// 255 -> 0 over 11 frames - lets the actual panel be judged against the app preview: every
// step should be VISIBLE as a distinct brightness on the matrix the way it is on screen.
private fun gammaRamp(n: Int, tick: Int): Frame {
    val idx = frameIndex(tick, 11)
    val level = 255 - idx * 26   // 255, 229, 203, ... 0 (11 steps, ~equal gaps)
    return frame(n) {
        if (level > 0) for (y in 0 until n) for (x in 0 until n) set(x, y, level)
    }
}

// 2.6.13: STATIC variant - each of the 13 columns at its own brightness, all visible
// SIMULTANEOUSLY. The authored values are the INVERSE of the display gamma spread over the
// panel's visible range (255..60), so after applyDisplayGamma every column lands on an evenly
// spaced VISIBLE step - no columns vanish into the panel's black floor.
private val GAMMA_COLUMN_LEVELS = intArrayOf(255, 248, 240, 231, 223, 214, 205, 195, 184, 173, 161, 147, 132)
private fun gammaColumns(n: Int): Frame = frame(n) {
    for (x in 0 until n) {
        val level = GAMMA_COLUMN_LEVELS[x.coerceIn(0, GAMMA_COLUMN_LEVELS.size - 1)]
        if (level > 0) for (y in 0 until n) set(x, y, level)
    }
}

// ---- Clocks ----

private fun classic(n: Int, now: LocalDateTime): Frame = frame(n) {
    val c = n / 2
    for (h in 0 until 12) {   // 12 tick marks on the circle
        val a = Math.toRadians(h * 30.0 - 90.0)
        set((c + cos(a) * (n / 2.0 - 0.5)).roundToInt(), (c + sin(a) * (n / 2.0 - 0.5)).roundToInt(), 120)
    }
    set(c, c)
    val ma = Math.toRadians(now.minute * 6.0 - 90.0)   // minute hand, 4 px
    for (i in 1..4) set((c + cos(ma) * i).roundToInt(), (c + sin(ma) * i).roundToInt())
    val ha = Math.toRadians((now.hour % 12 + now.minute / 60.0) * 30.0 - 90.0)   // hour hand, 3 px
    for (i in 1..3) set((c + cos(ha) * i).roundToInt(), (c + sin(ha) * i).roundToInt())
}

/** Weekday as a unique 5-bit dot code per letter, on the middle row ends (the row is fully in circle). */
private val WEEKDAY = mapOf(
    'M' to "10110", 'O' to "01101", 'T' to "11010", 'U' to "00111", 'W' to "11100",
    'E' to "01011", 'H' to "10011", 'F' to "11001", 'R' to "01110", 'S' to "10101", 'A' to "00110",
)
private val DAY_PAIRS = mapOf(
    DayOfWeek.MONDAY to "MO", DayOfWeek.TUESDAY to "TU", DayOfWeek.WEDNESDAY to "WE",
    DayOfWeek.THURSDAY to "TH", DayOfWeek.FRIDAY to "FR", DayOfWeek.SATURDAY to "SA", DayOfWeek.SUNDAY to "SU",
)

private fun retroLcd(n: Int, now: LocalDateTime): Frame = frame(n) {
    text("%02d".format(now.hour), (n - 7) / 2, 1)
    text("%02d".format(now.minute), (n - 7) / 2, n - 6)
    val mid = n / 2
    for (x in mid - 1..mid + 1) set(x, mid, 120)   // 1 px separator line, dimmed to not merge with digits
    val pair = DAY_PAIRS[now.dayOfWeek]!!
    for ((li, letter) in pair.withIndex())
        for (j in 0 until 5) if (WEEKDAY[letter]!![j] == '1') set(li * (n - 5) + j, mid)
}

// ---- Ambient ----

private fun halo(n: Int, tick: Int): Frame = frame(n) {
    val p = tick % 6
    val r = 1.5 + p
    val v = 255 - p * 40
    for (y in 0 until n) for (x in 0 until n)
        if (abs(hypot(x - n / 2.0, y - n / 2.0) - r) < 0.6) set(x, y, v)
}

private fun dive(n: Int, tick: Int): Frame = frame(n) {
    val p = tick % 8
    val y = 3 + p                      // sinks 3..10
    val x = 5 + (p / 2) % 2            // gentle sway
    set(x, y)
    set(x - 1, y, 180); set(x + 1, y, 180); set(x, y + 1, 140)
    for (k in 0..2) {                  // bubbles rising ahead of the diver
        val by = 10 - ((tick + k * 3) % 9)
        if (by < y) set(4 + k * 2, by, 110 + k * 40)
    }
}

private fun rings(n: Int, tick: Int): Frame = frame(n) {
    val p = tick % 6
    for (r in 2..5) {
        val v = (120 + 135 * cos(2 * PI * (r * 2 + p) / 6)).roundToInt()
        for (y in 0 until n) for (x in 0 until n)
            if (abs(hypot(x - n / 2.0, y - n / 2.0) - r) < 0.6) set(x, y, v)
    }
}

private val EQUALIZER = listOf(
    intArrayOf(3, 1, 4, 2, 5), intArrayOf(4, 2, 5, 3, 4), intArrayOf(5, 3, 3, 4, 3), intArrayOf(4, 4, 2, 5, 2),
    intArrayOf(3, 5, 1, 4, 1), intArrayOf(2, 4, 2, 3, 2), intArrayOf(1, 3, 3, 2, 3), intArrayOf(2, 2, 4, 1, 4),
)

private fun equalizer(n: Int, tick: Int): Frame = frame(n) {
    val hs = EQUALIZER[tick % EQUALIZER.size]
    for ((i, x) in listOf(3, 5, 7, 9, 11).withIndex())
        for (k in 0 until hs[i]) set(x, n / 2 + 4 - k)
}

private fun heartbeat(n: Int, tick: Int): Frame = frame(n) {
    val p = tick % 4
    for (x in 2..n - 3) {
        val ph = (x - 2 + p * 3) % 12
        set(x, n / 2, if (ph in 3..6) WHITE else 120)
        when (ph) {
            3 -> set(x, n / 2 - 1)
            4 -> { set(x, n / 2 - 3); set(x, n / 2 - 2); set(x, n / 2 - 1) }
            5 -> set(x, n / 2 + 1)
            6 -> { set(x, n / 2 + 1); set(x, n / 2 + 2) }
        }
    }
}

private fun snowflake(n: Int, tick: Int): Frame = frame(n) {
    val c = n / 2.0
    for (k in 0 until 6) {
        val a = Math.toRadians(k * 60.0 - 90.0)
        for (len in 2..5) {
            val v = if ((len + tick) % 4 == 0) WHITE else 150 + ((tick + len) % 3) * 50
            set((c + cos(a) * len).roundToInt(), (c + sin(a) * len).roundToInt(), v)
        }
        val tx = c + cos(a) * 5; val ty = c + sin(a) * 5   // tip branches
        for (s in listOf(-60.0, 60.0)) {
            val b = a + Math.toRadians(s)
            set((tx + cos(b) * 0.9).roundToInt(), (ty + sin(b) * 0.9).roundToInt(), 180)
        }
    }
    set(n / 2, n / 2, 200)
}

// ---- Seasonal ----

private fun disc(g: Grid, cx: Int, cy: Int, r: Double) {
    for (y in (cy - r.toInt() - 1)..(cy + r.toInt() + 1)) for (x in (cx - r.toInt() - 1)..(cx + r.toInt() + 1))
        if (hypot((x - cx).toDouble(), (y - cy).toDouble()) <= r) g.set(x, y)
}

private fun snowman(n: Int): Frame = frame(n) {
    disc(this, n / 2, 4, 1.4)     // head
    disc(this, n / 2, 8, 2.4)     // body
    set(3, 7, 150); set(n - 4, 7, 150)   // stick arms
}

private fun tree(n: Int): Frame = frame(n) {
    val c = n / 2
    set(c, 2)                     // star
    val tiers = listOf(3 to (c..c), 4 to (c - 1..c + 1), 5 to (c - 1..c + 1),
        6 to (c - 2..c + 2), 7 to (c - 2..c + 2), 8 to (c - 3..c + 3))
    for ((y, xs) in tiers) for (x in xs) set(x, y, if (x == xs.first || x == xs.last) WHITE else 150)
    for (y in 9..10) for (x in c - 1..c + 1) set(x, y, 120)   // trunk
}

private fun gift(n: Int): Frame = frame(n) {
    val c = n / 2
    set(c - 1, 4); set(c + 1, 4); set(c, 5)   // bow
    for (y in 6..7) for (x in 2..n - 3) set(x, y)             // lid
    for (y in 8..10) for (x in 2..n - 3) {                    // box
        if (x == 2 || x == n - 3 || y == 10 || x == c) set(x, y)
    }
}

private fun firework(n: Int, tick: Int): Frame = frame(n) {
    val p = tick % 6
    val v = if (p < 4) WHITE else 255 - (p - 3) * 70
    val c = n / 2.0
    for (k in 0 until 8) {
        val a = Math.toRadians(k * 45.0)
        for (len in 2..(2 + p).coerceAtMost(6))
            set((c + cos(a) * len).roundToInt(), (c + sin(a) * len).roundToInt(), v)
    }
    if (p == 0) set(n / 2, n / 2)
}

private fun candy(n: Int): Frame = frame(n) {
    val path = listOf(4 to 4, 4 to 3, 5 to 3, 5 to 2, 6 to 2, 7 to 2, 8 to 2, 9 to 2) +
        (3..10).flatMap { y -> listOf(8 to y, 9 to y) }
    path.forEachIndexed { i, (x, y) -> set(x, y, if (i % 3 == 2) 90 else WHITE) }   // stripes
}

private fun bell(n: Int, tick: Int): Frame = frame(n) {
    val dx = tick % 2
    val cells = listOf(6 to 3,
        5 to 4, 6 to 4, 7 to 4,
        4 to 5, 5 to 5, 6 to 5, 7 to 5, 8 to 5,
        4 to 6, 5 to 6, 6 to 6, 7 to 6, 8 to 6,
        3 to 7, 4 to 7, 5 to 7, 6 to 7, 7 to 7, 8 to 7, 9 to 7,
        3 to 8, 5 to 8, 7 to 8, 9 to 8)
    for ((x, y) in cells) set(x + dx, y)
    set(6, 9)   // clapper stays centred while the bell swings
}

// wp:b15-achievements: the bonus-design renderers - original dot art (no copied patterns).
// Frostfall: three staggered snow columns drifting down onto a ground line (winter).
private fun frostfall(n: Int): Frame = frame(n) {
    val flakes = listOf(3 to 3, 6 to 5, 9 to 2, 4 to 8, 8 to 9, 2 to 6, 10 to 7)
    for ((x, y) in flakes) set(x, y)
    set(5, 4, 170); set(7, 3, 170); set(3, 10, 170)   // lighter, mid-air flakes
    for (x in 2..n - 3) set(x, n - 2, 120)            // settled ground line
}

// Emberline: sparks rising off a bed of embers along the bottom, brightest at the core.
private fun emberline(n: Int): Frame = frame(n) {
    for (x in 3..n - 4) set(x, n - 3, if (x in 5..7) WHITE else 150)
    set(5, n - 6, 200); set(7, n - 5, 170); set(6, n - 8, 140)   // rising sparks
    set(4, n - 5, 110); set(8, n - 7, 110)                        // fading side sparks
}

// Bloomwave: a centred bloom - four petals at 90 deg with an inner and outer echo ring.
private fun bloomwave(n: Int): Frame = frame(n) {
    val c = n / 2
    for (k in 0 until 4) {
        val a = Math.toRadians(k * 90.0 + 45.0)
        for (len in 2..4) set((c + cos(a) * len).roundToInt(), (c + sin(a) * len).roundToInt(),
            if (len == 4) 170 else WHITE)
    }
    set(c, c); set(c, c - 1); set(c - 1, c); set(c + 1, c); set(c, c + 1)   // core
    for (k in 0 until 4) {   // outer echo petals, dimmer
        val a = Math.toRadians(k * 90.0)
        set((c + cos(a) * 5).roundToInt(), (c + sin(a) * 5).roundToInt(), 120)
    }
}
// /wp:b15-achievements
