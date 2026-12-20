package com.jero009.openglyph.matrix

import kotlin.math.sqrt
import kotlin.math.roundToInt

/** One Glyph Matrix frame: n*n brightness values, row-major from the top-left corner. 0 = off, 255 = full (Nothing's demo format). */
typealias Frame = IntArray

const val WHITE = 255

fun sideOf(frame: Frame): Int = sqrt(frame.size.toDouble()).toInt()

/**
 * The Glyph Matrix is a square LED grid behind a round window: corner LEDs are never visible.
 * A pixel is visible when its centre lies inside the circle through the middle of the edge rows.
 * On 13x13 that leaves the central 9x9 (x and y in 2..10) as the fully safe zone for designs.
 */
fun inCircle(n: Int, x: Int, y: Int): Boolean {
    if (x !in 0 until n || y !in 0 until n) return false
    val c = (n - 1) / 2.0
    val dx = x - c
    val dy = y - c
    return dx * dx + dy * dy <= (n / 2.0) * (n / 2.0)
}

/** Drawing surface for one frame. Pixels outside the round matrix window or the grid are ignored. */
class Grid(val n: Int) {
    val px = IntArray(n * n)
    fun set(x: Int, y: Int, v: Int = WHITE) {
        if (inCircle(n, x, y)) px[y * n + x] = v.coerceIn(0, WHITE)
    }
    fun frame(): Frame = px

    /** 3x5 dot font. `gap` pixels between glyphs; ' ' is 2 wide, ':' is 1 wide. */
    fun text(s: String, x0: Int, y0: Int, gap: Int = 1, v: Int = WHITE) {
        var x = x0
        for (c in s) {
            val g = FONT[c] ?: continue
            for (r in g.indices) for (col in g[r].indices) if (g[r][col] == '1') set(x + col, y0 + r, v)
            x += g[0].length + gap
        }
    }
}

private val FONT = mapOf(
    '0' to listOf("111", "101", "101", "101", "111"),
    '1' to listOf("010", "110", "010", "010", "111"),
    '2' to listOf("111", "001", "111", "100", "111"),
    '3' to listOf("111", "001", "011", "001", "111"),
    '4' to listOf("101", "101", "111", "001", "001"),
    '5' to listOf("111", "100", "111", "001", "111"),
    '6' to listOf("111", "100", "111", "101", "111"),
    '7' to listOf("111", "001", "001", "001", "001"),
    '8' to listOf("111", "101", "111", "101", "111"),
    '9' to listOf("111", "101", "111", "001", "111"),
    ' ' to listOf("00", "00", "00", "00", "00"),
    ':' to listOf("0", "1", "0", "1", "0"),
)

/** Hour on top, minute below, 3x5 digits, centred (7 wide). Rows chosen to stay inside the round window on 13. */
fun clockTwoLine(n: Int, hour: Int, minute: Int): Frame = Grid(n).apply {
    text("%02d".format(hour), (n - 7) / 2, 1)
    text("%02d".format(minute), (n - 7) / 2, n - 6)
}.frame()

/** Middle row brightness 0..255 left to right; row below 0xFFFFFFFF. Separates "0-255" from "ARGB" on hardware. */
fun gradient(n: Int): Frame = Grid(n).apply {
    val mid = n / 2
    for (x in 0 until n) set(x, mid, 255 * x / (n - 1))
    for (x in 0 until n) px[(mid + 1) * n + x] = -1
}.frame()

/** One dot moving along the middle row: the fps test animation. */
fun bounce(n: Int, t: Int): Frame = Grid(n).apply { set(t % n, n / 2) }.frame()

/** Panel facts (Jernej's Gamma Columns photo, 2.6.13): the Glyph panel compresses brightness
 *  AND has a visibility floor - authored values under ~60 render completely black, and 100-255
 *  compress together. The display pipeline therefore (1) applies a gamma that spreads mid-tones
 *  apart, then (2) lifts anything that would land below the visibility floor up to it. Result:
 *  every non-zero dot is VISIBLE, and shading differences survive on hardware. */
const val DISPLAY_GAMMA = 2.2

/** Post-gamma values at or below this render black on the panel - they are lifted to it. */
const val DISPLAY_FLOOR = 60

/** Pure (JVM tested): display curve v -> gamma spread -> visibility-floor lift.
 *  255 stays 255; 0 stays off; everything else lands in 60..255. */
/** HARDWARE FACT (Nothing-Developer-Programme/GlyphMatrix-Developer-Kit issue #8, official
 *  answer): the raw frame array passed to setMatrixFrame/setAppMatrixFrame takes 12-bit-ish
 *  levels with an official maximum of 2047 - NOT 0-255. Pushing 0-255 draws in the bottom
 *  eighth of the panel's range: full dots looked dim and 100-vs-255 was indistinguishable
 *  (Jernej: "255 and 100 are too similar on the actual glyph"). Frames are authored 0-255 and
 *  scaled x8 into the real range here, once, at push time. */
const val HARDWARE_MAX_LEVEL = 2047

/** Pure (JVM tested): authored 0-255 brightness -> hardware 0-2047 levels, linear, so the
 *  on-panel ratios match the app preview and a full dot is actual full brightness. */
fun toHardwareLevels(frame: Frame): Frame = Frame(frame.size) { i ->
    val v = frame[i]
    when {
        v < 0 -> HARDWARE_MAX_LEVEL        // ARGB white marker = full
        v == 0 -> 0
        else -> (v * 8).coerceAtMost(HARDWARE_MAX_LEVEL)
    }
}
