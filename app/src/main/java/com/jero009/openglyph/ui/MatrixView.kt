package com.jero009.openglyph.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.matrix.sideOf
import kotlin.math.sqrt

/** On-screen mirror of a frame: lit dots in white by brightness, unlit dots as a faint grid. */
@Composable
fun MatrixView(frame: Frame?, size: Int = 13, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val n = frame?.let { sideOf(it) } ?: size
        val cell = this.size.minDimension / n
        // Round window: only LEDs inside the circle exist, so only those are drawn
        for (y in 0 until n) for (x in 0 until n) {
            if (!inCircle(n, x, y)) continue
            val v = frame?.getOrNull(y * n + x) ?: 0
            val on = v > 0 || v < 0                      // < 0 is 0xFFFFFFFF (ARGB white)
            drawCircle(
                color = Color.White,
                radius = cell * 0.42f,
                center = Offset(x * cell + cell / 2, y * cell + cell / 2),
                alpha = if (on) ((v and 0xFF) / 255f).coerceAtLeast(0.25f) else 0.10f,
            )
        }
    }
}
