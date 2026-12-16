package com.jero009.openglyph.matrix

/** v2 matrix editor core: pure 13x13 grid ops, every mutation clipped to the round window. */

/** Parses the store-format bits (169 '0'/'1' chars, row-major) into a frame; other chars are dark. */
fun frameOf(bits: String, n: Int = 13): Frame = Frame(n * n) { if (bits.getOrNull(it) == '1') WHITE else 0 }

/** Store-format bits: '1' where the frame is brighter than 50%. */
fun bitsOf(f: Frame): String = buildString { for (i in 0 until f.size) append(if ((f.getOrNull(i) ?: 0) > 127) '1' else '0') }

/** An empty n*n frame (the editor starts here). */
fun cleared(n: Int = 13): Frame = Frame(n * n)

/** Toggles one dot 0 <-> 255; taps outside the round window are ignored. */
fun toggled(f: Frame, n: Int, x: Int, y: Int): Frame {
    val g = f.copyOf()
    if (!inCircle(n, x, y)) return g
    val i = y * n + x
    g[i] = if ((g.getOrNull(i) ?: 0) > 0) 0 else WHITE
    return g
}

/** 0 <-> 255 inside the circle; pixels outside the round window stay dark. */
fun inverted(f: Frame): Frame {
    val n = sideOf(f)
    return Frame(f.size) { i ->
        if (!inCircle(n, i % n, i / n)) 0
        else if ((f.getOrNull(i) ?: 0) > 0) 0 else WHITE
    }
}
