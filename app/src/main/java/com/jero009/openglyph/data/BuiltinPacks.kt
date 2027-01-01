package com.jero009.openglyph.data

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

// Built-in pack content (v2.16): pure dot art for the packs seeded once into the normal stores
// (Settings.seedBuiltinPacks). Everything here is JVM-testable and must READ as a level: the lit
// area grows with the bucket, every frame is non-empty, and Grid.set keeps every dot in the
// round window. Volume art keys off the bucket directly (0..160 step 10); charge art is one
// static glyph per percent bucket whose slot glyph is named "[pack] [bucket]" ("Bolt 40").

object BuiltinPacks {
    /** Seeded volume packs, in chip order. */
    val volumePackIds = listOf("Hearts", "Moon", "Flame")

    /** Seeded charge packs, in chip order. */
    val chargePackIds = listOf("Bolt", "Heart", "Drop")

    /** One volume level glyph: [bucket] 0..160 in steps of 10. */
    fun volumeFrame(packId: String, bucket: Int): Frame = when (packId) {
        "Hearts" -> heartFrame(bucket)
        "Moon" -> moonFrame(bucket)
        "Flame" -> flameFrame(bucket)
        else -> error("unknown built-in volume pack $packId")
    }

    /** The custom glyph name of one charge percent bucket ("Bolt 40"). */
    fun chargeGlyphName(packId: String, bucket: Int): String = when (packId) {
        "Bolt" -> "Bolt $bucket"
        "Heart" -> "Heart $bucket"
        "Drop" -> "Drop $bucket"
        else -> error("unknown built-in charge pack $packId")
    }

    /** One charge percent glyph frame: [bucket] 0..100 in steps of 10. */
    fun chargeFrame(packId: String, bucket: Int): Frame = when (packId) {
        "Bolt" -> fillFrame(BOLT_MASK, bucket)
        "Heart" -> fillFrame(heartCells(FULL_HEART_SCALE), bucket)
        "Drop" -> fillFrame(dropMask(), bucket)
        else -> error("unknown built-in charge pack $packId")
    }

    // ---- Hearts: one heart that grows with the level ----

    private const val FULL_HEART_SCALE = 4.6

    /** Heart mask cells: the classic curve (u^2+v^2-1)^3 - u^2*v^3 <= 0 sampled on the grid. */
    private fun heartCells(scale: Double): List<Pair<Int, Int>> {
        val cells = mutableListOf<Pair<Int, Int>>()
        for (y in 0 until 13) for (x in 0 until 13) {
            val u = (x - 6.0) / scale
            val v = (6.5 - y) / scale   // flip y so the lobes point up
            val a = u * u + v * v - 1
            if (a * a * a - u * u * v * v * v <= 0) cells += x to y
        }
        return cells
    }

    private fun heartFrame(bucket: Int): Frame {
        val t = (bucket / 10) / 17.0
        val g = Grid(13)
        val v = (150 + t * 105).roundToInt()
        for ((x, y) in heartCells(2.0 + t * 3.2)) g.set(x, y, v)
        return g.frame()
    }

    // ---- Moon: the shadow slides away and the disc waxes with the level ----

    private fun moonFrame(bucket: Int): Frame {
        val t = (bucket / 10) / 17.0
        val g = Grid(13)
        val ox = -14.0 * t   // shadow disc slides away to the left: new moon -> full moon
        for (y in 0 until 13) for (x in 0 until 13) {
            val d = hypot((x - 6).toDouble(), (y - 6).toDouble())
            if (d > 5.1) continue
            val shadowed = hypot(x - 6.0 - ox, (y - 6).toDouble()) <= 4.9
            g.set(x, y, when {
                !shadowed -> 230
                d > 4.3 -> 70             // dim rim keeps the full silhouette readable
                else -> 0
            })
        }
        return g.frame()
    }

    // ---- Flame: an ember that grows into a tall flame ----

    private fun flameFrame(bucket: Int): Frame {
        val i = bucket / 10
        val h = 1 + (i * 6 / 17)          // 1..7 rows tall
        val g = Grid(13)
        for (k in 0 until h) {
            val y = 10 - k
            val half = ((h - k - 1) / 2).coerceAtMost(3)
            val lean = if (k > h / 2) 1 else 0   // the tip leans right: reads as flame, not tree
            val v = 255 - k * 12
            for (x in (6 - half + lean)..(6 + half + lean)) g.set(x, y, v)
        }
        return g.frame()
    }

    // ---- Charge fill-style glyphs: dim outline, white below the rising fill line ----

    /** Lightning bolt: a thick descending diagonal that notches back right and continues down. */
    private val BOLT_MASK = listOf(
        7 to 2, 8 to 2,
        6 to 3, 7 to 3, 8 to 3,
        5 to 4, 6 to 4, 7 to 4,
        4 to 5, 5 to 5, 6 to 5,
        5 to 6, 6 to 6, 7 to 6, 8 to 6,   // the notch: the bolt steps back right here
        4 to 7, 5 to 7, 6 to 7,
        3 to 8, 4 to 8, 5 to 8,
        3 to 9, 4 to 9,
        3 to 10,
    )

    /** Droplet: a disc with a point on top. */
    private fun dropMask(): List<Pair<Int, Int>> {
        val cells = mutableListOf<Pair<Int, Int>>()
        for (y in 0 until 13) for (x in 0 until 13) {
            if (hypot((x - 6).toDouble(), (y - 8).toDouble()) <= 3.4) cells += x to y
        }
        return cells + listOf(6 to 3, 6 to 4)
    }

    /** Fill-style glyph for [bucket] (0..100): mask cells dim (80), the part below the fill line
     *  white. Bucket 0 lights only the bottom sliver, bucket 100 lights the whole shape. */
    private fun fillFrame(mask: List<Pair<Int, Int>>, bucket: Int): Frame {
        val g = Grid(13)
        val f = (bucket / 100.0).coerceIn(0.0, 1.0)
        val minY = mask.minOf { it.second }
        val maxY = mask.maxOf { it.second }
        val line = maxY - f * (maxY - minY)
        for ((x, y) in mask) g.set(x, y, if (y >= line - 1e-9) 255 else 80)
        return g.frame()
    }
}
