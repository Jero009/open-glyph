package com.jero009.openglyph.matrix

/** v2 matrix editor core: pure 13x13 grid ops, every mutation clipped to the round window. */

/** Parses the store-format bits (169 '0'/'1' chars, row-major) into a frame; other chars are dark. */
fun frameOf(bits: String, n: Int = 13): Frame = Frame(n * n) { if (bits.getOrNull(it) == '1') WHITE else 0 }

/** Store-format bits: '1' where the frame is brighter than 50%. */
fun bitsOf(f: Frame): String = buildString { for (i in 0 until f.size) append(if ((f.getOrNull(i) ?: 0) > 127) '1' else '0') }

private val HEX = "0123456789abcdef"

/** v3 store-format frame field: two hex digits per dot, so brush brightness (0..255) round-trips exactly. */
fun hexOf(f: Frame): String = buildString { for (i in 0 until f.size) { val v = (f.getOrNull(i) ?: 0) and 0xFF; append(HEX[v ushr 4]); append(HEX[v and 0xF]) } }

/** Parses a v3 hex frame field (2 hex digits per dot); shorter strings pad with dark dots. */
fun frameOfHex(hex: String, n: Int = 13): Frame = Frame(n * n) { i ->
    val hi = hex.getOrNull(i * 2)?.let { HEX.indexOf(it) } ?: -1
    val lo = hex.getOrNull(i * 2 + 1)?.let { HEX.indexOf(it) } ?: -1
    if (hi < 0 || lo < 0) 0 else (hi shl 4) or lo
}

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

/** Pure (JVM tested): scale EVERY frame so the BRIGHTEST dot across all of them hits 255 -
 *  shading ratios survive, so a glyph painted at a low editor brush brightness becomes full
 *  without redrawing. Already-full glyphs and empty frames pass through untouched. */
fun normalizeToFull(frames: List<Frame>): List<Frame> {
    val max = frames.maxOfOrNull { f -> f.maxOfOrNull { it and 0xFF } ?: 0 } ?: 0
    if (max >= WHITE || max <= 0) return frames
    return frames.map { f -> Frame(f.size) { i -> val v = f[i]; if (v <= 0) v else (v * WHITE / max).coerceAtMost(WHITE) } }
}
