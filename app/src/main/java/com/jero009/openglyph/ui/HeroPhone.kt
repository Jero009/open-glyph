package com.jero009.openglyph.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.matrix.MatrixController
import kotlin.math.PI
import kotlin.math.cos

/** Motion of the hero float: a slow ease-in-out sine loop (Glyph Toy hero bob), pauses for free
 *  while the app is backgrounded because the Compose frame clock stops with the window. */
internal object HeroFloat {
    const val periodMs = 7000
    const val travelDp = 12f       // total vertical travel of the phone
    const val parallaxDiv = 3f     // the glyph circle counter-travels by travel / parallaxDiv
}

/** Pure (JVM tested): float offset of the whole phone in dp at loop phase [t] (0..1, wraps).
 *  Cosine loop: -6 dp (top) at t=0, 0 at t=0.25, +6 dp (bottom) at t=0.5 - sinusoidal velocity. */
internal fun heroFloatOffsetDp(t: Float): Float =
    -(HeroFloat.travelDp / 2f) * cos((2.0 * PI * t).toFloat())

/** Pure (JVM tested): the glyph circle counter-moves by a third of the travel, opposite phase. */
internal fun heroParallaxOffsetDp(t: Float): Float = -heroFloatOffsetDp(t) / HeroFloat.parallaxDiv

private val GlyphGlass = Color(0xFF050507)

/** Layout of the hero phone back in dp (pure: the dump rasterizer re-uses the numbers).
 *  All coords are relative to the hero box: body centred, camera island across the top
 *  (big lens top-left, twin-lens oval module + flash below, glyph matrix circle top-right). */
internal class HeroGeom(w: Float, h: Float) {
    val w = w
    val h = h
    val bodyW = minOf(w, 260f)
    val bodyLeft = (w - bodyW) / 2f
    val bodyH = minOf(h, 272f)
    val bodyTop = (h - bodyH) / 2f
    val bodyR = 36f

    val islandL = bodyLeft + 12f
    val islandT = bodyTop + 20f
    val islandW = bodyW - 24f
    val islandH = 164f
    val islandR = 30f
    val plateInset = 6f
    val plateR = islandR - plateInset

    val lensCX = islandL + 56f
    val lensCY = islandT + 58f
    val lensR = 36f

    val modL = islandL + 18f
    val modT = islandT + 110f
    val modW = 84f
    val modH = 46f
    val modR = 23f
    val lens2R = 13f
    val lensACX = modL + 21f
    val lensACY = modT + 23f
    val lensBCX = modL + 63f
    val lensBCY = modT + 23f

    val flashCX = islandL + 114f
    val flashCY = modT + 20f
    val flashR = 5f

    val glyphCX = islandL + islandW - 78f
    val glyphCY = islandT + 72f
    val glyphR = 62f
    val ledR = 50f
}

/** The hero: a realistic phone BACK - charcoal body with a soft edge light, camera island with
 *  glass lenses and specular dots, and the glyph matrix circle (top right) where the currently
 *  selected AOD design animates. While a service pushes a fresh frame, the live matrix mirrors
 *  instead. The phone floats slowly; the glyph circle counter-moves (parallax). Tap opens the
 *  design detail. */
@Composable
internal fun HeroPhone(design: Design, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val phase by rememberInfiniteTransition(label = "heroFloat").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(HeroFloat.periodMs, easing = LinearEasing)),
        label = "heroPhase")
    BoxWithConstraints(modifier.clickable(onClick = onOpen)) {
        val g = remember(maxWidth, maxHeight) { HeroGeom(maxWidth.value, maxHeight.value) }
        Box(Modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxSize()) {
                val bodyOff = heroFloatOffsetDp(phase).dp.toPx()
                translate(bodyOff) { drawPhoneBack(g) }
                translate(bodyOff + heroParallaxOffsetDp(phase).dp.toPx()) { drawGlyphHousing(g) }
            }
            val content = (2 * g.ledR).dp
            Box(Modifier.offset((g.glyphCX - g.ledR).dp, (g.glyphCY - g.ledR).dp)
                .graphicsLayer { translationY =
                    (heroFloatOffsetDp(phase) + heroParallaxOffsetDp(phase)).dp.toPx() }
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

private fun DrawScope.px(v: Float) = v.dp.toPx()
private fun DrawScope.px(v: Int) = v.dp.toPx()

private fun DrawScope.drawPhoneBack(g: HeroGeom) {
    val bl = px(g.bodyLeft); val bt = px(g.bodyTop)
    val bw = px(g.bodyW); val bh = px(g.bodyH); val br = px(g.bodyR)
    // charcoal body + soft edge light (top brighter, fading down)
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF19191C), Color(0xFF0B0B0D)), bt, bt + bh),
        Offset(bl, bt), Size(bw, bh), CornerRadius(br))
    drawRoundRect(Brush.verticalGradient(listOf(White.copy(alpha = 0.16f), White.copy(alpha = 0.02f)), bt, bt + bh),
        Offset(bl, bt), Size(bw, bh), CornerRadius(br), style = Stroke(px(1.4f)))
    // side buttons on the right edge
    drawRoundRect(Color(0xFF2A2A2E), Offset(bl + bw + px(2), bt + px(56)),
        Size(px(3), px(36)), CornerRadius(px(2)))
    drawRoundRect(Color(0xFF2A2A2E), Offset(bl + bw + px(2), bt + px(104)),
        Size(px(3), px(60)), CornerRadius(px(2)))
    drawIsland(g)
}

private fun DrawScope.drawIsland(g: HeroGeom) {
    val il = px(g.islandL); val it = px(g.islandT)
    val iw = px(g.islandW); val ih = px(g.islandH); val ir = px(g.islandR)
    // island panel, slightly lighter, with a thin light rim
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF232327), Color(0xFF161619)), it, it + ih),
        Offset(il, it), Size(iw, ih), CornerRadius(ir))
    drawRoundRect(White.copy(alpha = 0.10f), Offset(il, it), Size(iw, ih), CornerRadius(ir),
        style = Stroke(px(1f)))
    // inner glass plate with a top edge highlight
    val pl = il + px(g.plateInset); val pt = it + px(g.plateInset)
    val pw = iw - 2 * px(g.plateInset); val ph = ih - 2 * px(g.plateInset); val pr = px(g.plateR)
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF121215), Color(0xFF0A0A0C)), pt, pt + ph),
        Offset(pl, pt), Size(pw, ph), CornerRadius(pr))
    drawLine(Brush.horizontalGradient(listOf(Color.Transparent, White.copy(alpha = 0.18f), Color.Transparent)),
        Offset(pl + pw * 0.2f, pt + px(1.2f)), Offset(pl + pw * 0.8f, pt + px(1.2f)), px(1.2f))
    // tiny screws in the plate corners
    listOf(Offset(pl + px(10), pt + px(10)), Offset(pl + pw - px(10), pt + px(10)),
        Offset(pl + px(10), pt + ph - px(10)), Offset(pl + pw - px(10), pt + ph - px(10))).forEach { c ->
        drawCircle(Color(0xFF3A3A3F), px(1.8f), c)
        drawCircle(White.copy(alpha = 0.25f), px(0.7f), c + Offset(-px(0.6f), -px(0.6f)))
    }
    // big lens, oval twin module, flash
    drawLens(px(g.lensCX), px(g.lensCY), px(g.lensR))
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF26262A), Color(0xFF151518)),
            px(g.modT), px(g.modT + g.modH)),
        Offset(px(g.modL), px(g.modT)), Size(px(g.modW), px(g.modH)), CornerRadius(px(g.modR)))
    drawRoundRect(White.copy(alpha = 0.10f), Offset(px(g.modL), px(g.modT)),
        Size(px(g.modW), px(g.modH)), CornerRadius(px(g.modR)), style = Stroke(px(0.8f)))
    drawLens(px(g.lensACX), px(g.lensACY), px(g.lens2R))
    drawLens(px(g.lensBCX), px(g.lensBCY), px(g.lens2R))
    val fc = Offset(px(g.flashCX), px(g.flashCY)); val fr = px(g.flashR)
    drawCircle(Color(0xFF35352F), fr, fc)
    drawCircle(Color(0xFF54524A), fr * 0.55f, fc - Offset(px(0.8f), px(0.8f)))
    drawCircle(White.copy(alpha = 0.35f), fr * 0.22f, fc - Offset(px(1.4f), px(1.4f)))
}

/** One camera lens: dark barrel ring, inner glass radial, bright specular dot, arc reflection. */
private fun DrawScope.drawLens(cx: Float, cy: Float, r: Float) {
    val c = Offset(cx, cy)
    drawCircle(Color(0xFF08080A), r, c)
    drawCircle(White.copy(alpha = 0.12f), r, c, style = Stroke(px(0.8f)))
    drawCircle(Color(0xFF1C1C20), r - px(1.6f), c)
    drawCircle(Black.copy(alpha = 0.6f), r - px(1.6f), c, style = Stroke(px(0.6f)))
    drawCircle(Brush.radialGradient(listOf(Color(0xFF2E2E34), Color(0xFF0C0C0F)), c, r - px(3f)),
        r - px(3f), c)
    drawCircle(White.copy(alpha = 0.7f), r * 0.10f, Offset(cx - r * 0.32f, cy - r * 0.35f))
    drawCircle(White.copy(alpha = 0.25f), r * 0.05f, Offset(cx + r * 0.28f, cy + r * 0.30f))
    drawArc(White.copy(alpha = 0.22f), -150f, 55f, false,
        Offset(cx - r + px(2.2f), cy - r + px(2.2f)), Size(2 * r - px(4.4f), 2 * r - px(4.4f)),
        style = Stroke(px(1.1f), cap = StrokeCap.Round))
}

/** The glyph matrix housing: dark glass circle + rim, the LED window sits inside (HeroPhone overlay). */
private fun DrawScope.drawGlyphHousing(g: HeroGeom) {
    val c = Offset(px(g.glyphCX), px(g.glyphCY)); val r = px(g.glyphR)
    drawCircle(Brush.radialGradient(listOf(Color(0xFF101013), Color(0xFF040405)), c, r), r, c)
    drawCircle(White.copy(alpha = 0.14f), r, c, style = Stroke(px(1.2f)))
    drawArc(White.copy(alpha = 0.30f), -155f, 60f, false,
        Offset(c.x - r + px(1.6f), c.y - r + px(1.6f)), Size(2 * r - px(3.2f), 2 * r - px(3.2f)),
        style = Stroke(px(1.4f), cap = StrokeCap.Round))
}
