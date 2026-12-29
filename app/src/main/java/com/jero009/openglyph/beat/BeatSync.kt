package com.jero009.openglyph.beat

// wp:b9-beat
/**
 * WP-B9 on-the-beat detector (pure, JVM tested, no Android types): spectral energy flux over
 * the visualizer's existing band magnitudes (the 8 Goertzel levels, 15 fps ticks on the
 * 22050 Hz capture path). A beat = a flux spike above the sliding window's mean + [k] sigma
 * AND an absolute floor, with a refractory so one onset fires once. Stationary audio (steady
 * music or noise) has near-zero flux and never fires.
 */
class BeatSync(
    private val windowSize: Int = BEAT_FLUX_WINDOW,
    private val sensitivity: Double = BEAT_FLUX_SENSITIVITY,
    private val minFlux: Double = BEAT_MIN_FLUX,
    private val refractoryTicks: Int = BEAT_REFRACTORY_TICKS,
) {
    private var prev: IntArray? = null
    private val fluxHistory = ArrayDeque<Double>()
    private var sinceBeat = Int.MAX_VALUE

    /** Beat flags detected so far (diagnostics/tests). */
    var beats: Int = 0
        private set

    /** Feeds one tick's [VIS_BANDS] band levels 0..255; true on a beat onset this tick. */
    fun feed(levels: IntArray): Boolean {
        if (sinceBeat != Int.MAX_VALUE) sinceBeat++ // MAX = no beat yet: don't overflow negative
        val prevLevels = prev
        prev = levels.copyOf()
        if (prevLevels == null || prevLevels.size != levels.size) return false
        var flux = 0.0
        for (i in levels.indices) {
            val d = levels[i] - prevLevels[i]
            if (d > 0) flux += d // energy flux: rises only
        }
        // adaptive threshold from the sliding flux window
        val n = fluxHistory.size
        val mean = if (n == 0) 0.0 else fluxHistory.sum() / n
        val variance = if (n == 0) 0.0 else fluxHistory.sumOf { (it - mean) * (it - mean) } / n
        val threshold = maxOf(minFlux, mean + sensitivity * kotlin.math.sqrt(variance))
        val isBeat = flux >= threshold
        fluxHistory.addLast(flux)
        if (fluxHistory.size > windowSize) fluxHistory.removeFirst()
        if (isBeat && sinceBeat >= refractoryTicks) {
            sinceBeat = 0
            beats++
            return true
        }
        return false
    }

    /** Drops the learned statistics (capture restart). */
    fun reset() {
        prev = null
        fluxHistory.clear()
        sinceBeat = Int.MAX_VALUE
        beats = 0
    }
}

/** Sliding flux window (ticks): ~2 s of history at the visualizer's 15 fps. */
const val BEAT_FLUX_WINDOW = 30

/** A beat = flux above mean + this many sigmas of the sliding window. */
const val BEAT_FLUX_SENSITIVITY = 1.6

/** Absolute flux floor: silence-to-silence and tiny wobbles never beat. */
const val BEAT_MIN_FLUX = 40.0

/** Refractory in ticks (~200 ms at 15 fps): one onset fires once. */
const val BEAT_REFRACTORY_TICKS = 3
// /wp:b9-beat
