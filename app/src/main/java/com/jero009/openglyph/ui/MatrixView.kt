package com.jero009.openglyph.ui

import android.graphics.BlurMaskFilter
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.matrix.sideOf

/** LED dot style: round dots (icons, previews) or rounded squares with visible gaps (hero lens). */
enum class LedShape { DOT, ROUNDED }

/** On-screen mirror of a frame, v2.13 contrast rule: a near-black window pane, unlit cells as a
 *  faint texture hint (8% white), lit cells pure white drawn ~13% larger than unlit with a soft
 *  low-alpha halo behind - the glyph must read instantly. [window=false] drops the pane (frame
 *  thumbnails that carry their own selected fill). [glow] keeps the hero lens's blurred halo and
 *  skips the pane (the lens sits on the phone artwork, home keeps its look). */
@Composable
fun MatrixView(frame: Frame?, size: Int = 13, modifier: Modifier = Modifier,
               ledShape: LedShape = LedShape.DOT, glow: Boolean = false,
               window: Boolean = true) {
    Canvas(modifier) {
        val n = frame?.let { sideOf(it) } ?: size
        val cell = this.size.minDimension / n
        var lit = 0
        var litSum = 0L
        for (i in 0 until n * n) {
            val v = frame?.getOrNull(i) ?: 0
            if (v != 0 && inCircle(n, i % n, i / n)) { lit++; litSum += (v and 0xFF) }
        }
        if (window) drawRoundRect(MatrixWindow,
            cornerRadius = CornerRadius(this.size.minDimension * 0.2f))
        if (glow && lit > 0) {
            val avg = (litSum / lit) / 255f
            val paint = androidx.compose.ui.graphics.Paint().apply {
                color = Color.White.copy(alpha = 0.02f + 0.06f * avg)
                asFrameworkPaint().maskFilter = BlurMaskFilter(cell * 2.4f, BlurMaskFilter.Blur.NORMAL)
            }
            val windowPath = Path().apply { addOval(Rect(0f, 0f, this@Canvas.size.width, this@Canvas.size.height)) }
            clipPath(windowPath) {
                drawIntoCanvas { it.drawCircle(Offset(this@Canvas.size.width / 2, this@Canvas.size.height / 2),
                    this@Canvas.size.minDimension / 2f * 0.96f, paint) }
            }
        }
        // Round window: only LEDs inside the circle exist, so only those are drawn
        for (y in 0 until n) for (x in 0 until n) {
            if (!inCircle(n, x, y)) continue
            val v = frame?.getOrNull(y * n + x) ?: 0
            val on = v > 0 || v < 0                      // < 0 is 0xFFFFFFFF (ARGB white)
            val a = if (on) ((v and 0xFF) / 255f).coerceAtLeast(0.25f) else 0.08f
            val c = Offset(x * cell + cell / 2, y * cell + cell / 2)
            if (on) {  // soft halo: a slightly larger low-alpha shape behind the lit cell
                when (ledShape) {
                    LedShape.DOT -> drawCircle(Color.White, cell * 0.62f, c, alpha = a * 0.18f)
                    LedShape.ROUNDED -> {
                        val h = cell * 1.02f
                        drawRoundRect(Color.White, c - Offset(h / 2, h / 2), Size(h, h),
                            CornerRadius(h * 0.32f), alpha = a * 0.18f)
                    }
                }
            }
            when (ledShape) {
                LedShape.DOT -> drawCircle(Color.White, cell * (if (on) 0.42f else 0.37f), c, alpha = a)
                LedShape.ROUNDED -> {
                    val s = cell * (if (on) 0.82f else 0.72f)
                    drawRoundRect(Color.White, c - Offset(s / 2, s / 2), Size(s, s),
                        CornerRadius(s * 0.32f), alpha = a)
                }
            }
        }
    }
}
