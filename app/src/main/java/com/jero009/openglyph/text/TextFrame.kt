package com.jero009.openglyph.text

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.inCircle

/**
 * Static compose is for short labels (clock, battery, sender), so it caps at 16 chars:
 * anything longer must scroll, and the cap keeps the render bounded. The cap is on
 * input length rather than drawn width on purpose: the caller chooses what to show,
 * compose centres what fits and clips the rest to the round window.
 */
const val MAX_STATIC_CHARS = 16

/** Text centred in the round n*n window, or null when there is nothing to show:
 *  empty input, over-cap input, or input that renders no lit dot at all. */
fun compose(text: String, font: Font, n: Int): Frame? {
    if (text.isEmpty() || text.length > MAX_STATIC_CHARS) return null
    val k = text.count { it in font.glyphs }
    if (k == 0) return null
    val gap = 1
    val w = k * (font.cellW + gap) - gap
    val x0 = (n - w) / 2
    val y0 = (n - font.cellH) / 2
    val f = Frame(n * n)
    font.drawInto(f, n, text, x0, y0, gap)
    for (i in f.indices) if (!inCircle(n, i % n, i / n)) f[i] = 0
    return if (f.any { it != 0 }) f else null
}

/**
 * Fill a text template: {sender} becomes the sender name, %battery the battery percent
 * with a percent sign (the unit is part of the placeholder), {time} the HH:MM 24h string
 * the caller passes in. One pass: values are inserted verbatim, placeholders inside a
 * substituted value are not replaced again. An empty result returns null.
 */
fun substitute(template: String, sender: String, batteryPercent: Int, time: String): String? =
    Regex("\\{sender\\}|%battery|\\{time\\}").replace(template) { m ->
        when (m.value) {
            "{sender}" -> sender
            "%battery" -> "$batteryPercent%"
            else -> time
        }
    }.ifEmpty { null }
