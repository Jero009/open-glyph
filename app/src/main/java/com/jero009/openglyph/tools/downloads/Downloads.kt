package com.jero009.openglyph.tools.downloads

import com.jero009.openglyph.data.VolumeStyle
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import com.jero009.openglyph.matrix.inCircle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Any of these words in the title/text mark a notification as a plausible download. */
private val downloadHint = Regex("download|install|update|sync|transfer|receiv", RegexOption.IGNORE_CASE)

/**
 * Progress percent 0..100 from a notification's extras and texts (ProgressBar extras, or a
 * percentage in the title/text like the Play Store's "45%"), or null when there is no progress.
 * Non-download notifications (no download-ish word in title/text) are ignored.
 */
fun parseProgress(extras: Map<String, Any?>, title: String?, text: String? = null): Int? {
    if (listOfNotNull(title, text).none { downloadHint.containsMatchIn(it) }) return null
    val progress = (extras["android.progress"] as? Number)?.toLong()
    val max = (extras["android.progressMax"] as? Number)?.toLong()
    if (extras["android.progressIndeterminate"] != true && progress != null && max != null && max > 0) {
        val pct = progress * 100 / max
        if (pct in 0..100) return pct.toInt()
    }
    for (s in listOfNotNull(title, text))
        for (m in Regex("(?<!\\d)(\\d{1,3})\\s?%").findAll(s)) {
            val v = m.groupValues[1].toInt()
            if (v in 0..100) return v
        }
    return null
}

/** Download progress frame in the configured style (RING, FILL = bottom-up, BAR, NUMBER). */
fun downloadFrame(style: VolumeStyle, percent: Int, n: Int = 13): Frame {
    val pct = percent.coerceIn(0, 100)
    val g = Grid(n)
    val mid = n / 2
    when (style) {
        VolumeStyle.RING -> {
            val lit = ceil(ring(n).size * pct / 100.0).toInt()
            for (i in 0 until lit) { val (x, y) = ring(n)[i]; g.set(x, y) }
        }
        VolumeStyle.FILL -> {
            var left = ceil(countInCircle(n) * pct / 100.0).toInt()
            for (y in n - 1 downTo 0) for (x in 0 until n) {
                if (left <= 0) return g.frame()
                if (inCircle(n, x, y)) { g.set(x, y); left-- }
            }
        }
        VolumeStyle.BAR -> {
            val w = (pct / 100.0 * (n - 2)).roundToInt()
            for (i in 0 until w) g.set(1 + i, mid)
        }
        VolumeStyle.NUMBER -> {
            if (pct >= 100) g.text("100", 1, 4)
            else g.text(String.format(Locale.US, "%02d", pct), 3, 4)
        }
    }
    return g.frame()
}

/** Completion tick: full ring with a bright centre dot. */
fun downloadDoneFrame(n: Int = 13): Frame {
    val g = Grid(n)
    for ((x, y) in ring(n)) g.set(x, y)
    g.set(n / 2, n / 2)
    return g.frame()
}

/** The visible circle boundary pixels, clockwise from the top (same visual language as the volume ring). */
private fun ring(n: Int): List<Pair<Int, Int>> {
    val c = (n - 1) / 2.0
    val px = mutableListOf<Pair<Double, Pair<Int, Int>>>()
    for (y in 0 until n) for (x in 0 until n) {
        if (!inCircle(n, x, y)) continue
        val edge = !inCircle(n, x - 1, y) || !inCircle(n, x + 1, y) || !inCircle(n, x, y - 1) || !inCircle(n, x, y + 1)
        if (edge) {
            var a = atan2(x - c, c - y)
            if (a < 0) a += 2 * PI
            px += a to (x to y)
        }
    }
    return px.sortedBy { it.first }.map { it.second }
}

private fun countInCircle(n: Int): Int {
    var k = 0
    for (y in 0 until n) for (x in 0 until n) if (inCircle(n, x, y)) k++
    return k
}
