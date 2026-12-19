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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.matrix.MatrixController

private val GlyphGlass = Color(0xFF050507)

/** Layout of the hero: the traced Phone (4a) Pro back (res/drawable-nodpi/hero_phone_4a.png,
 *  856x1839). The real Glyph Matrix is the dark disc in the camera plateau's centre-right -
 *  measured in the asset at centre (0.699, 0.139) of the body, radius 0.176 of the body
 *  width - and the live matrix window sits exactly on it (a hair inset). Pure (JVM tested). */
internal class HeroGeom(w: Float, h: Float) {
    val w = w
    val h = h
    // Oversized on purpose: only the TOP HALF of the phone shows above the home tiles; the
    // body ends just under them (no gray re-appearing below the Toys card).
    val bodyH = h * 0.72f
    val bodyW = minOf(w - 24f, bodyH * (856f / 1839f))
    val bodyLeft = (w - bodyW) / 2f
    val bodyTop = 8f

    val glyphCX = bodyLeft + bodyW * 0.699f
    val glyphCY = bodyTop + bodyH * 0.139f
    val ledR = bodyW * 0.164f             // just inside the traced matrix disc (0.176)
}

/** The hero: the traced Phone (4a) Pro back image with the live matrix on the real Glyph
 *  Matrix disc (plateau centre-right). While a service pushes a fresh frame, the live
 *  matrix mirrors instead. Tap opens the design detail. */
@Composable
internal fun HeroPhone(design: Design, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    BoxWithConstraints(modifier.clickable(onClick = onOpen)) {
        val g = remember(maxWidth, maxHeight) { HeroGeom(maxWidth.value, maxHeight.value) }
        Box(Modifier.fillMaxSize()) {
            Image(painterResource(R.drawable.hero_phone_4a), contentDescription = stringResource(R.string.cd_hero_phone),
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

/** A faint glass rim so the LED window reads as recessed in the plateau's matrix disc. */
private fun DrawScope.drawGlyphHousing(g: HeroGeom) {
    val c = Offset(g.glyphCX.dp.toPx(), g.glyphCY.dp.toPx()); val r = g.ledR.dp.toPx()
    drawCircle(Color.White.copy(alpha = 0.10f), r, c, style = Stroke(1f.dp.toPx()))
}
