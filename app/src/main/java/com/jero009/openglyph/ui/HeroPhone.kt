package com.jero009.openglyph.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.matrix.MatrixController

private val GlyphGlass = Color(0xFF050507)

/** Layout of the hero: the traced Phone (4a) Pro back (res/drawable-nodpi/hero_phone_4a.png,
 *  856x1839) with the glyph matrix ring composited over the camera island, where the real
 *  glyph sits. Pure (JVM tested): the dump rasterizer mirrors these numbers. The island
 *  centre measured from the source vector is (0.50, 0.177) of the body. */
internal class HeroGeom(w: Float, h: Float) {
    val w = w
    val h = h
    val bodyW = minOf(w, 250f)
    val bodyH = bodyW * (1839f / 856f)
    val bodyLeft = (w - bodyW) / 2f
    val bodyTop = 24f                     // the phone rises from behind the scrolling cards

    val glyphCX = bodyLeft + bodyW * 0.50f
    val glyphCY = bodyTop + bodyH * 0.205f
    val glyphR = bodyW * 0.365f           // the ring sits on the camera island, inside the body
    val ledR = glyphR * 0.82f
}

/** The hero: the traced Phone (4a) Pro back image with the glyph matrix ring composited
 *  over the camera island, where the currently selected AOD design animates. While a
 *  service pushes a fresh frame, the live matrix mirrors instead. Tap opens the design
 *  detail. */
@Composable
internal fun HeroPhone(design: Design, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    BoxWithConstraints(modifier.clickable(onClick = onOpen)) {
        val g = remember(maxWidth, maxHeight) { HeroGeom(maxWidth.value, maxHeight.value) }
        Box(Modifier.fillMaxSize()) {
            Image(painterResource(R.drawable.hero_phone_4a), contentDescription = null,
                Modifier.offset(g.bodyLeft.dp, g.bodyTop.dp).size(g.bodyW.dp, g.bodyH.dp),
                contentScale = ContentScale.FillBounds)
            Canvas(Modifier.fillMaxSize()) { drawGlyphHousing(g) }
            val content = (2 * g.ledR).dp
            Box(Modifier.offset((g.glyphCX - g.ledR).dp, (g.glyphCY - g.ledR).dp)
                .size(content).clip(CircleShape).background(GlyphGlass)) {
                val live = MatrixController.live.value
                if (live != null && MatrixController.appRecentlyActive()) {
                    MatrixView(live, 13, Modifier.fillMaxSize(), LedShape.ROUNDED, glow = true)
                } else {
                    DesignPreview(design, content, Modifier, LedShape.ROUNDED, glow = true)
                }
            }
        }
    }
}

/** The glyph matrix housing: dark glass circle + rim, the LED window sits inside (HeroPhone overlay). */
private fun DrawScope.drawGlyphHousing(g: HeroGeom) {
    val c = Offset(g.glyphCX.dp.toPx(), g.glyphCY.dp.toPx()); val r = g.glyphR.dp.toPx()
    drawCircle(Brush.radialGradient(listOf(Color(0xFF101013), Color(0xFF040405)), c, r), r, c)
    drawCircle(Color.White.copy(alpha = 0.14f), r, c, style = Stroke(1.2.dp.toPx()))
    drawArc(Color.White.copy(alpha = 0.30f), -155f, 60f, false,
        Offset(c.x - r + 1.6f.dp.toPx(), c.y - r + 1.6f.dp.toPx()),
        Size(2 * r - 3.2f.dp.toPx(), 2 * r - 3.2f.dp.toPx()),
        style = Stroke(1.4f.dp.toPx(), cap = StrokeCap.Round))
}
