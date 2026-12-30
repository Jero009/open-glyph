package com.jero009.openglyph.effects

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.matrix.sideOf
import kotlin.math.roundToInt

/** One entry of a styled hold's effect stack: display name plus a time-aware transform.
 *  [periodMs] (when the effect loops, e.g. breathe) lets StyledHold schedule wake-ups;
 *  elapsedMs is the time since the hold started. */
class EffectStep(val name: String, val periodMs: Long = 0, val apply: (Frame, Long) -> Frame)

/** Pure frame transforms for styled holds. Input frames are authored 0..255 and respect the
 *  round window (0 outside [inCircle]); every output is n*n, 0..255, and keeps that mask.
 *  Legitimately empty (all-dark) outputs are documented per effect. No android imports. */

/** Rotate by 90-degree clockwise steps (wraps mod 4; 0 steps returns a copy). */
fun rotate90(frame: Frame, quarterTurns: Int = 1): Frame {
    val n = sideOf(frame)
    var cur = frame.copyOf()
    repeat(((quarterTurns % 4) + 4) % 4) {
        val next = Frame(n * n)
        for (y in 0 until n) for (x in 0 until n) next[y * n + x] = cur[(n - 1 - x) * n + y]
        cur = next
    }
    return cur
}

/** 255 - v inside the round window; the mask itself stays dark.
 *  Empty output: inverting a fully lit disc is legitimately all dark. */
fun invert(frame: Frame): Frame {
    val n = sideOf(frame)
    return Frame(frame.size) { i -> if (inCircle(n, i % n, i / n)) WHITE - frame[i] else 0 }
}

/** Remap the authored 0..255 range into min..max inside the round window (mask stays dark).
 *  min > max inverts the remap (output stays coerced 0..255); a dark frame with min = 0 is the documented all-dark case. */
fun range(frame: Frame, min: Int, max: Int): Frame {
    val n = sideOf(frame)
    val span = max - min
    return Frame(frame.size) { i ->
        if (inCircle(n, i % n, i / n)) (min + Math.round(frame[i] * span / 255.0).toInt()).coerceIn(0, WHITE) else 0
    }
}

/** Multiply brightness by [factor] (1 = unchanged).
 *  Empty output: factor 0 is legitimately dark. */
fun brightness(frame: Frame, factor: Float): Frame =
    Frame(frame.size) { i -> (frame[i] * factor).roundToInt().coerceIn(0, WHITE) }

/** Push or pull away from mid grey ([factor] 1 = unchanged, 2 = hard, 0.5 = soft); the mask stays dark. */
fun contrast(frame: Frame, factor: Float): Frame {
    val n = sideOf(frame)
    return Frame(frame.size) { i ->
        if (inCircle(n, i % n, i / n)) ((frame[i] - 128) * factor + 128).roundToInt().coerceIn(0, WHITE) else 0
    }
}

/** Keep the left half and mirror it onto the right: symmetric about the vertical axis. */
fun mirror(frame: Frame): Frame {
    val n = sideOf(frame)
    return Frame(frame.size) { i -> frame[i - i % n + minOf(i % n, n - 1 - i % n)] }
}

/** Flip top-to-bottom: symmetric about the horizontal axis (editor ACTIONS tab). */
fun flipV(frame: Frame): Frame {
    val n = sideOf(frame)
    return Frame(frame.size) { i -> frame[(n - 1 - i / n) * n + i % n] }
}

/** Keep lit dots that have at least one unlit in-circle 4-neighbour; everything else off.
 *  Edge extraction: a solid shape's interior has no such neighbour and disappears, so the
 *  outline of a fully lit disc is legitimately all dark. */
fun outline(frame: Frame): Frame {
    val n = sideOf(frame)
    return Frame(frame.size) { i ->
        val x = i % n
        val y = i / n
        val onEdge = frame[i] > 0 && listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1).any { (dx, dy) ->
            val nx = x + dx
            val ny = y + dy
            inCircle(n, nx, ny) && frame[ny * n + nx] == 0
        }
        if (onEdge) frame[i] else 0
    }
}

/** Slow fade down/up loop: a triangle wave over [periodMs] (mid period is legitimately all
 *  dark, the documented dip). elapsedMs wraps by modulo; periodMs <= 1 (too small to loop) returns a copy. */
fun breathe(frame: Frame, periodMs: Long, elapsedMs: Long): Frame {
    if (periodMs <= 1) return frame.copyOf()
    val half = periodMs / 2
    val p = elapsedMs.mod(periodMs)
    val d = if (p < half) p else periodMs - p
    val level = (255 * (half - d) / half).toInt()
    return Frame(frame.size) { i -> frame[i] * level / WHITE }
}
