package com.jero009.openglyph.matrix

import kotlin.math.sqrt

/** One Glyph Matrix frame: n*n brightness values, row-major from the top-left corner. 0 = off, 255 = full (Nothing's demo format). */
typealias Frame = IntArray

const val WHITE = 255

fun sideOf(frame: Frame): Int = sqrt(frame.size.toDouble()).toInt()

/** Drawing surface for one frame. Out-of-range pixels are ignored. */
class Grid(val n: Int) {
    val px = IntArray(n * n)
    fun set(x: Int, y: Int, v: Int = WHITE) {
        if (x in 0 until n && y in 0 until n) px[y * n + x] = v.coerceIn(0, WHITE)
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

/** Hour on the top row, minute on the bottom row, 3x5 digits, centred (7 wide). Fits 13 and 25. */
fun clockTwoLine(n: Int, hour: Int, minute: Int): Frame = Grid(n).apply {
    text("%02d".format(hour), (n - 7) / 2, 0)
    text("%02d".format(minute), (n - 7) / 2, n - 5)
}.frame()

/** Top row brightness 0..255 left to right; second row 0xFFFFFFFF. Separates "0-255" from "ARGB" on hardware. */
fun gradient(n: Int): Frame = Grid(n).apply {
    for (x in 0 until n) set(x, 0, 255 * x / (n - 1))
    for (x in 0 until n) px[n + x] = -1
}.frame()

/** Top row and left column lit: proves index 0 is top-left and the layout is row-major. */
fun cornerL(n: Int): Frame = Grid(n).apply { for (i in 0 until n) { set(i, 0); set(0, i) } }.frame()

/** One dot moving along the middle row: the fps test animation. */
fun bounce(n: Int, t: Int): Frame = Grid(n).apply { set(t % n, n / 2) }.frame()
