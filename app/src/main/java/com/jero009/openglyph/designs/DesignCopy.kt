package com.jero009.openglyph.designs

import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.Frame
import java.time.LocalDateTime

/** Spread time samples (10:08, 12:34, 18:05) for snapshotting time-driven designs (clocks):
 *  three distinct moments so a copied clock becomes a plausible static animation. */
private val SNAPSHOT_TIMES = listOf(
    LocalDateTime.of(2026, 1, 1, 10, 8),
    LocalDateTime.of(2026, 1, 1, 12, 34),
    LocalDateTime.of(2026, 1, 1, 18, 5),
)

/** Pure Copy & Edit extraction (v2.3.5): static-frame designs copy ALL frames verbatim (tick
 *  0 until [Design.frames] at [now]); time-driven designs (clocks) ignore the tick and render 3
 *  snapshot frames at [SNAPSHOT_TIMES]. Custom glyphs must use the default n = 13 (their store
 *  only re-renders real frames at 13x13). */
fun designSnapshotFrames(d: Design, n: Int = 13, now: LocalDateTime): List<Frame> =
    if (d.kind == DesignKind.CLOCK) SNAPSHOT_TIMES.map { d.render(n, 0, it) }
    else (0 until d.frames).map { d.render(n, it, now) }

/** The default name of a copied design: "<original> copy" (sanitized, suffix always survives). */
fun copyName(original: String): String = Settings.sanitizeGlyphName(original).take(18) + " copy"
