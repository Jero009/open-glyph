package com.jero009.openglyph.effects

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.inCircle
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Kinds of pure A-to-B frame transition. t 0..1: 0 is exactly A, 1 exactly B. */
enum class TransitionKind { Fade, Dissolve, Slide, Wipe, Drop, Scatter, Iris, Zoom }

/** Deterministic 0..255 per-dot hash (fmix32-style integer mixing, no kotlin.random). */
internal fun dotHash(seed: Int, i: Int): Int {
    var h = i + seed * 1013904223
    h = h xor (h ushr 16)
    h *= 0x85EBCA6B.toInt()
    h = h xor (h ushr 13)
    h *= 0xC2B2AE35.toInt()
    h = h xor (h ushr 16)
    return h ushr 24
}

/**
 * Pure transition between two conforming n*n frames (authored 0..255, 0 outside the round
 * window); the output is n*n and conforms too. Deterministic: no kotlin.random, [seed] steers
 * the per-dot patterns of Dissolve and Scatter. t is clamped; 0 returns A, 1 returns B exactly.
 */
fun transition(a: Frame, b: Frame, n: Int, t: Float, kind: TransitionKind, seed: Int = 0): Frame {
    if (t <= 0f) return a.copyOf()
    if (t >= 1f) return b.copyOf()
    val c = (n - 1) / 2.0f
    return when (kind) {
        TransitionKind.Fade -> Frame(n * n) { i -> a[i] + Math.round((b[i] - a[i]) * t).toInt() }
        TransitionKind.Dissolve ->
            Frame(n * n) { i -> if (dotHash(seed, i) < (t * 256).toInt()) b[i] else a[i] }
        TransitionKind.Slide -> {
            val shift = (t * n).roundToInt()
            Frame(n * n) { i ->
                if (!inCircle(n, i % n, i / n)) 0
                else {
                    val s = i % n + shift
                    if (s < n) a[i + shift] else b[i + shift - n]
                }
            }
        }
        TransitionKind.Wipe -> {
            val edge = (t * n).roundToInt()
            Frame(n * n) { i -> if (i % n < edge) b[i] else a[i] }
        }
        TransitionKind.Drop -> {
            val edge = (t * n).roundToInt()
            Frame(n * n) { i -> if (i / n < edge) b[i] else a[i] }
        }
        TransitionKind.Scatter -> {
            val maxD = n / 2.0f + 1f
            Frame(n * n) { i ->
                val d = hypot(i % n - c, i / n - c) / maxD
                val at = d * 0.85f + dotHash(seed, i) / 255f * 0.15f
                if (t >= at) b[i] else a[i]
            }
        }
        TransitionKind.Iris -> {
            val r = t * (n / 2.0f + 1f)
            Frame(n * n) { i -> if (hypot(i % n - c, i / n - c) <= r) b[i] else a[i] }
        }
        TransitionKind.Zoom -> {
            val s = if (t <= 0.5f) 1f - t else t          // a shrinks into the centre, then b grows out
            val src = if (t <= 0.5f) a else b
            Frame(n * n) { i ->
                val sx = (c + (i % n - c) / s).roundToInt()
                val sy = (c + (i / n - c) / s).roundToInt()
                if (sx in 0 until n && sy in 0 until n) src[sy * n + sx] else 0
            }
        }
    }
}
