package com.jero009.openglyph.text

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.matrix.inCircle

/** Scroll direction: L/R move the strip horizontally, U/D stack and move it vertically. */
enum class ScrollDir { L, R, U, D }

/**
 * Pure marquee: the text strip is rendered once, then the n*n round window samples it at
 * the offset reached after tMs. offset = tMs*speed/1000 dots, wrapping modulo the strip
 * length, so identical inputs always produce an identical frame. Lit dots are WHITE,
 * everything else stays 0, and only dots inside the round window are set.
 */
fun scroll(text: String, font: Font, dir: ScrollDir, speed: Int, tMs: Long, n: Int): Frame {
    val out = Frame(n * n)
    val off = ((tMs * speed) / 1000L).toInt()
    if (dir == ScrollDir.L || dir == ScrollDir.R) {
        val w = font.advance(text)
        if (w == 0) return out
        val strip = Frame(w * font.cellH)
        font.drawInto(strip, w, text, 0, 0)
        val y0 = (n - font.cellH) / 2
        for (y in 0 until n) {
            val sy = y - y0
            if (sy !in 0 until font.cellH) continue
            for (x in 0 until n) {
                if (!inCircle(n, x, y)) continue
                val sx = Math.floorMod(if (dir == ScrollDir.L) x + off else x - off, w)
                if (strip[sy * w + sx] != 0) out[y * n + x] = WHITE
            }
        }
    } else {
        // Vertical strip: one cellH+1 band per glyph (trailing gap mirrors advance's seam).
        // advance() counts columns, not rows, and under-allocates for the non-square cells.
        val h = text.count { it in font.glyphs } * (font.cellH + 1)
        if (h == 0) return out
        val strip = Frame(h * font.cellW)
        var y = 0
        for (c in text) {
            if (c !in font.glyphs) continue
            font.drawInto(strip, font.cellW, c.toString(), 0, y)
            y += font.cellH + 1
        }
        val x0 = (n - font.cellW) / 2
        for (y in 0 until n) {
            val sy = Math.floorMod(if (dir == ScrollDir.U) y + off else y - off, h)
            for (x in 0 until n) {
                if (!inCircle(n, x, y)) continue
                val sx = x - x0
                if (sx !in 0 until font.cellW) continue
                if (strip[sy * font.cellW + sx] != 0) out[y * n + x] = WHITE
            }
        }
    }
    return out
}
