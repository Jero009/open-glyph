package com.jero009.openglyph.status

import android.content.Context
import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import kotlin.math.abs
import kotlin.math.sqrt

/** Built-in 13x13 icons for the status triggers plus the dim/invert filters (pure Kotlin). */
object TriggerIcons {
    val ids = listOf("torch", "dnd", "ringer", "wifi", "bluetooth", "hotspot", "airplane", "data", "battery_low", "alarm", "charging",
        // wp:a3-triggers
        // wp:fix-shake: "shake" left the row list (the Battery tool owns shake playback);
        // its built-in frame below is kept as an icon resource.
        "unlock", "lock", "camera", "incall"
        // /wp:a3-triggers
    )

    /** Settings value meaning "use the built-in icon" (also the reset value). */
    const val AUTO = "auto"

    /** Resolved icon for a trigger: the custom glyph stored under Settings key "icon:<id>" first, else the built-in. */
    fun resolve(ctx: Context, id: String, silent: Boolean = false): Frame {
        val pref = Settings.triggerIcon(ctx, id)
        val custom = if (pref != AUTO) Settings.customGlyphs(ctx).firstOrNull { it.id == pref }?.frame else null
        return resolveFrame(pref, custom, id, silent)
    }

    /** Time-based frame for an assigned custom glyph (pure, JVM tested): multi-frame glyphs
     *  (imported GIFs) cycle at their stored duration; single-frame glyphs stay put. */
    fun frameAt(g: CustomGlyph, nowMs: Long): Frame {
        val n = g.frames.size
        val dur = g.frameDurMs.coerceAtLeast(1)
        return g.frames[((nowMs / dur).mod(n))].copyOf()
    }

    /** The assigned multi-frame glyph for a trigger, or null (AUTO, missing, single-frame). */
    fun assignedMulti(ctx: Context, id: String): CustomGlyph? {
        val pref = Settings.triggerIcon(ctx, id)
        val g = if (pref != AUTO) Settings.customGlyphs(ctx).firstOrNull { it.id == pref } else null
        return if (g != null && g.frames.size > 1) g else null
    }

    /** Pure resolve order (JVM tested): custom > built-in > fallback (the torch icon for unknown ids). */
    fun resolveFrame(pref: String, custom: Frame?, id: String, silent: Boolean = false): Frame =
        if (pref != AUTO && custom != null) custom.copyOf()
        else frame(if (ids.contains(id)) id else "torch", silent)

    fun frame(id: String, silent: Boolean = false): Frame {
        val g = Grid(13)
        when (id) {
            "torch" -> {
                row(g, 5, 7, 1)
                row(g, 3, 9, 2)
                row(g, 4, 8, 3)
                for (y in 4..8) row(g, 5, 7, y)
                row(g, 4, 8, 9)
            }
            "dnd" -> for (y in 2..10) for (x in 2..10) {
                val a = (x - 6.0) * (x - 6.0) + (y - 6.0) * (y - 6.0)
                val b = (x - 7.5) * (x - 7.5) + (y - 4.5) * (y - 4.5)
                if (a <= 16 && b >= 16) g.set(x, y)
            }
            "ringer" -> {
                g.set(6, 3)
                row(g, 5, 7, 4); row(g, 4, 8, 5); row(g, 4, 8, 6)
                row(g, 3, 9, 7); row(g, 2, 10, 8)
                g.set(6, 9)
                if (silent) line(g, 2, 3, 10, 9)
            }
            "wifi" -> {
                g.set(6, 9)
                arc(g, 6.0, 9.0, 3.2); arc(g, 6.0, 9.0, 5.4)
            }
            "bluetooth" -> {
                line(g, 6, 2, 6, 11)
                line(g, 6, 2, 9, 5)
                line(g, 9, 5, 6, 8)
                line(g, 9, 5, 6, 11)
            }
            "hotspot" -> {
                g.set(6, 6); g.set(6, 7)
                ring(g, 6.0, 6.5, 2.8); ring(g, 6.0, 6.5, 4.6)
            }
            "airplane" -> {
                g.set(6, 2)
                for (y in 3..9) g.set(6, y)
                row(g, 2, 10, 5)
                row(g, 4, 8, 8)
            }
            "data" -> for ((i, h) in listOf(2, 3, 4, 5).withIndex())
                for (y in 10 - h..9) g.set(3 + i * 2, y)
            "battery_low" -> {
                row(g, 5, 7, 4)
                row(g, 4, 8, 5); row(g, 4, 8, 9)
                for (y in 5..9) { g.set(4, y); g.set(8, y) }
            }
            "alarm" -> {
                ring(g, 6.0, 6.0, 3.85)
                g.set(3, 2); g.set(9, 2); g.set(3, 10); g.set(9, 10)
                g.set(6, 4); g.set(6, 5); g.set(7, 6); g.set(8, 6)
            }
            "charging" -> {
                line(g, 7, 3, 5, 7)
                line(g, 5, 7, 7, 7)
                line(g, 7, 7, 5, 10)
            }
            // wp:a3-triggers
            "unlock" -> {   // open shackle: the right leg lifts clear of the body
                line(g, 4, 4, 4, 6)
                line(g, 4, 4, 6, 2); line(g, 6, 2, 8, 4); line(g, 8, 4, 8, 5)
                row(g, 4, 8, 7); row(g, 4, 8, 10)
                for (y in 8..9) { g.set(4, y); g.set(8, y) }
                g.set(6, 8)
            }
            "lock" -> {     // closed padlock: both shackle legs meet the body
                line(g, 4, 4, 4, 6)
                line(g, 4, 4, 6, 2); line(g, 6, 2, 8, 4); line(g, 8, 4, 8, 6)
                row(g, 4, 8, 7); row(g, 4, 8, 10)
                for (y in 8..9) { g.set(4, y); g.set(8, y) }
                g.set(6, 8); g.set(6, 9)
            }
            "camera" -> {   // body + viewfinder bump + lens ring and dot
                row(g, 3, 9, 5); row(g, 3, 9, 9)
                for (y in 6..8) { g.set(3, y); g.set(9, y) }
                row(g, 5, 7, 4)
                ring(g, 6.0, 7.0, 1.6); g.set(6, 7)
            }
            "incall" -> {   // handset: earpiece and mouthpiece with a diagonal band
                line(g, 3, 2, 2, 5)
                line(g, 10, 7, 9, 10)
                line(g, 4, 3, 9, 8)
                line(g, 3, 4, 8, 9)
            }
            "shake" -> {    // dot with motion arcs above
                g.set(6, 8)
                arc(g, 6.0, 8.0, 2.4)
                arc(g, 6.0, 8.0, 4.4)
            }
            // /wp:a3-triggers
        }
        return g.frame()
    }
}

/** HOLD-mode frame: every lit pixel at brightness [v]. */
/** Dimmed trigger icon: SCALES each lit pixel toward [v] so relative intensity survives
 *  (GIF glyphs on triggers showed one flat level - Jernej). Off pixels stay off. */
fun dim(f: Frame, v: Int = 120): Frame = Frame(f.size) { f[it] * v / 255 }

/** Inverted trigger icon: lit pixels darken, the background disc lights up at 60. */
fun invert(f: Frame): Frame = Frame(f.size) { if (f[it] > 0) 255 - f[it] else 60 }

private fun row(g: Grid, x0: Int, x1: Int, y: Int) { for (x in x0..x1) g.set(x, y) }

private fun line(g: Grid, x0: Int, y0: Int, x1: Int, y1: Int) {
    var x = x0; var y = y0
    val dx = abs(x1 - x0); val dy = -abs(y1 - y0)
    val sx = if (x0 < x1) 1 else -1; val sy = if (y0 < y1) 1 else -1
    var err = dx + dy
    while (true) {
        g.set(x, y)
        if (x == x1 && y == y1) break
        val e2 = 2 * err
        if (e2 >= dy) { err += dy; x += sx }
        if (e2 <= dx) { err += dx; y += sy }
    }
}

private fun arc(g: Grid, cx: Double, cy: Double, r: Double) {
    for (y in 0 until 13) for (x in 0 until 13) {
        val d = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
        if (abs(d - r) <= 0.55 && abs(x - cx) <= cy - y) g.set(x, y)
    }
}

private fun ring(g: Grid, cx: Double, cy: Double, r: Double) {
    for (y in 0 until 13) for (x in 0 until 13) {
        val d = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
        if (abs(d - r) <= 0.55) g.set(x, y)
    }
}
