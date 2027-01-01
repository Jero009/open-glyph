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

// wp:b12-editor
// WP-B12 editor upgrades, pure halves (JVM tested by EditorSelectTest / OnionTest / PlaybackTest):
// selection flood fills (connected shape / same-brightness tone) with move/copy, the onion-skin
// composite and the preview-only playback modes (Decisions D4 - nothing here touches the store).

/** Selection tool: PAINT is the default canvas mode (a tap paints the brush/eraser stroke),
 *  SELECT makes a flood-fill selection, MOVE / COPY shift the live selection with the D-pad. */
enum class SelectionMode { PAINT, SELECT, MOVE, COPY }

/** Preview playback mode (Decisions D4: preview-only, never persisted into the glyph store). */
enum class PlaybackMode { LOOP, ONCE, PING_PONG, REVERSE }

/** Preview cadence derives from the doc's own per-frame durations (audit D6): the saved
 *  glyph ALWAYS plays at its frame times; the slider is a scrub-speed control only. */
fun previewFpsFor(durationsMs: List<Long>): Int {
    if (durationsMs.isEmpty()) return 12
    val avg = durationsMs.average()
    return (1000.0 / avg).toInt().coerceIn(1, 30)
}

/** Flood fill #1 - CONNECTED SHAPE: every dot reachable from the seed through 4-neighbours of
 *  the seed's exact brightness. A seed outside the round window selects nothing. */
fun floodShape(f: Frame, n: Int, x: Int, y: Int): Set<Int> {
    if (x !in 0 until n || y !in 0 until n || !inCircle(n, x, y)) return emptySet()
    val seed = y * n + x
    val tone = f.getOrNull(seed) ?: 0
    val seen = HashSet<Int>(); val stack = ArrayDeque(listOf(seed)); val out = HashSet<Int>()
    while (stack.isNotEmpty()) {
        val i = stack.removeLast()
        if (!seen.add(i)) continue
        val v = f.getOrNull(i) ?: 0
        if (v != tone) continue
        out.add(i)
        val cx = i % n; val cy = i / n
        for ((nx, ny) in listOf(cx to cy - 1, cx to cy + 1, cx - 1 to cy, cx + 1 to cy)) {
            if (nx in 0 until n && ny in 0 until n && inCircle(n, nx, ny)) {
                val j = ny * n + nx
                if (j !in seen) stack.addLast(j)
            }
        }
    }
    return out
}

/** Flood fill #2 - SAME-BRIGHTNESS TONE: every visible dot in the whole frame matching the
 *  seed's brightness, connected or not. Seeds outside the round window select nothing. */
fun floodTone(f: Frame, n: Int, x: Int, y: Int): Set<Int> {
    if (x !in 0 until n || y !in 0 until n || !inCircle(n, x, y)) return emptySet()
    val tone = f.getOrNull(y * n + x) ?: 0
    return (0 until n * n).filter { inCircle(n, it % n, it / n) && (f.getOrNull(it) ?: 0) == tone }.toSet()
}

/** Pure: the selected dots whose MOVE/COPY destination falls outside the round window - the
 *  editor warns before dropping them (the mockup's outside-drop warning). */
fun droppedOutside(sel: Set<Int>, n: Int, dx: Int, dy: Int): Set<Int> =
    sel.filter { i ->
        val x = i % n + dx; val y = i / n + dy
        x !in 0 until n || y !in 0 until n || !inCircle(n, x, y)
    }.toSet()

private fun shiftDots(f: Frame, n: Int, sel: Set<Int>, dx: Int, dy: Int, clearSource: Boolean): Frame {
    val g = if (clearSource) f.copyOf() else f.copyOf()   // copy source keeps its pixels on COPY
    if (clearSource) for (i in sel) g[i] = 0
    for (i in sel) {
        val x = i % n + dx; val y = i / n + dy
        if (x in 0 until n && y in 0 until n && inCircle(n, x, y)) g[y * n + x] = f.getOrNull(i) ?: 0
    }
    return g
}

/** MOVE: selected pixels travel by (dx, dy); dots landing outside the round window are dropped
 *  (call [droppedOutside] first to warn). Source dots clear. */
fun moved(f: Frame, n: Int, sel: Set<Int>, dx: Int, dy: Int): Frame = shiftDots(f, n, sel, dx, dy, clearSource = true)

/** COPY: the selection is pasted at the offset; the source stays untouched. */
fun copied(f: Frame, n: Int, sel: Set<Int>, dx: Int, dy: Int): Frame = shiftDots(f, n, sel, dx, dy, clearSource = false)

/** Onion-skin composite: the [count] previous / next frames ride as ghosts under
 *  [frame], each dimmed to opacityPct% per step of distance (20% at distance 1, 10% at 2),
 *  max-composited so a ghost never dims the current drawing. Pure (OnionTest). */
fun onionComposite(frames: List<Frame>, frame: Int, count: Int, opacityPct: Int, n: Int = 13): Frame {
    if (frames.isEmpty()) return cleared(n)
    val cur = frames[frame.coerceIn(frames.indices)]
    if (count <= 0 || opacityPct <= 0) return cur.copyOf()
    val out = cur.copyOf()
    for (k in 1..count) {
        for (j in listOf(frame - k, frame + k)) {
            if (j !in frames.indices) continue
            val src = frames[j]
            for (i in 0 until minOf(out.size, src.size)) {
                if (!inCircle(n, i % n, i / n)) continue
                val ghost = ((src[i] and 0xFF) * opacityPct) / (100 * k)
                out[i] = maxOf(out[i], ghost)
            }
        }
    }
    return out
}

/** Pure: which frame index tick [t] shows in [mode] over [count] frames.
 *  LOOP wraps forever; ONCE stops on the last frame; PING-PONG walks down and back
 *  (period 2*count-2); REVERSE plays backwards and wraps. Preview-only (D4). */
fun playbackOf(mode: PlaybackMode, count: Int, t: Int): Int {
    if (count <= 1) return 0
    return when (mode) {
        PlaybackMode.LOOP -> t.mod(count)
        PlaybackMode.ONCE -> t.coerceAtMost(count - 1)
        PlaybackMode.PING_PONG -> {
            val period = 2 * count - 2
            val p = t.mod(period)
            if (p < count) p else period - p
        }
        PlaybackMode.REVERSE -> (count - 1) - t.mod(count)
    }
}
// /wp:b12-editor
