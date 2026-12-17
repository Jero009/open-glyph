package com.jero009.openglyph.tools.visualizer

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import com.jero009.openglyph.matrix.WHITE
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

const val VIS_BANDS = 8

/** Minimum brightness a single-frame custom glyph keeps while pulsing (never fully disappears). */
const val CUSTOM_PULSE_FLOOR = 20

/** Goertzel magnitude of [freq] Hz over the sample window (shorts, -32768..32767). */
fun goertzel(samples: ShortArray, freq: Int, sampleRate: Int): Double {
    if (samples.isEmpty()) return 0.0
    val k = (freq.toDouble() * samples.size / sampleRate).roundToInt().coerceIn(1, samples.size / 2)
    val w = 2.0 * PI * k / samples.size
    val coeff = 2.0 * cos(w)
    var s1 = 0.0
    var s2 = 0.0
    for (x in samples) {
        val s0 = x + coeff * s1 - s2
        s2 = s1
        s1 = s0
    }
    return sqrt(s1 * s1 + s2 * s2 - coeff * s1 * s2)
}

/** Brightness 0..255 for a band magnitude: dB scale mapped so quiet room noise stays dark. */
fun level(magnitude: Double): Int {
    if (magnitude <= 1.0) return 0
    val db = 20.0 * log10(magnitude)
    return ((db - 40.0) / 60.0 * 255.0).roundToInt().coerceIn(0, 255)
}

/** [VIS_BANDS] Goertzel bins spread linearly 80 Hz to 4 kHz, each mapped to 0..255. */
fun bands(samples: ShortArray, sampleRate: Int = 22050): IntArray =
    IntArray(VIS_BANDS) { i -> level(goertzel(samples, 80 + (4000 - 80) * i / (VIS_BANDS - 1), sampleRate)) }

/**
 * One visualizer frame in the configured style ("bars", "eq", "pulse", "radial", "wave").
 * [levels] are the 8 band levels 0..255; [tick] animates the wave. Everything is clipped to the circle.
 */
fun visualizerFrame(style: String, levels: IntArray, tick: Int = 0, n: Int = 13): Frame {
    val g = Grid(n)
    val mid = n / 2
    val c = (n - 1) / 2.0
    val lv = { i: Int -> levels.getOrElse(i) { 0 }.coerceIn(0, 255) }
    val cols = (2..9).toList() // 8 bar columns across the safe zone
    when (style) {
        "eq" -> for (i in 0 until VIS_BANDS) {
            val h = (lv(i) / 255.0 * 4.0).roundToInt()
            for (d in 0..h) { g.set(cols[i], mid - d); g.set(cols[i], mid + d) }
        }
        "pulse" -> {
            val r = 2.0 + lv(0) / 255.0 * 3.0
            for (a in 0 until 60) {
                val t = 2 * PI * a / 60
                g.set((c + r * cos(t)).roundToInt(), (c + r * sin(t)).roundToInt())
            }
        }
        "radial" -> for (i in 0 until VIS_BANDS) {
            val t = 2 * PI * i / VIS_BANDS - PI / 2
            val len = 1 + (lv(i) / 255.0 * 5.0).roundToInt()
            for (d in 1..len) g.set((c + d * cos(t)).roundToInt(), (c + d * sin(t)).roundToInt())
        }
        "wave" -> for (x in 0 until n) {
            val a = (lv(x * VIS_BANDS / n) / 255.0 * 4.0 * (0.75 + 0.25 * sin(2 * PI * (x / 4.0) + tick * PI / 5))).roundToInt()
            if (a == 0) g.set(x, mid, 120) else { g.set(x, mid - a); g.set(x, mid + a) }
        }
        else -> for (i in 0 until VIS_BANDS) { // "bars": rising from the middle row
            val h = (lv(i) / 255.0 * 5.0).roundToInt()
            for (d in 1..h) g.set(cols[i], mid - d + 1)
        }
    }
    return g.frame()
}

/** The frame index picked by an audio [level] 0..255 across [count] frames (round(level/255*(count-1))). */
fun customFrameIndex(count: Int, level: Int): Int =
    if (count <= 1) 0
    else (level.coerceIn(0, 255) / 255.0 * (count - 1)).roundToInt().coerceIn(0, count - 1)

/**
 * The "custom" visualizer style: a drawn glyph that dances to the music. A multi-frame glyph picks
 * its frame by the overall band [level]; a single-frame glyph pulses in brightness with a floor of
 * [CUSTOM_PULSE_FLOOR] on lit pixels. Null when [frames] is empty (deleted glyph -> caller idles).
 */
fun customFrame(frames: List<Frame>, level: Int, n: Int = 13): Frame? {
    if (frames.isEmpty()) return null
    val f = frames[customFrameIndex(frames.size, level)].let { if (it.size == n * n) it else IntArray(n * n) }
    if (frames.size > 1) return f.copyOf()
    val lv = level.coerceIn(0, 255)
    return IntArray(f.size) { i ->
        val v = f[i].coerceIn(0, WHITE)
        if (v > 0) maxOf(CUSTOM_PULSE_FLOOR, v * lv / 255) else 0
    }
}

// ---- v2.3.4 rolling-peak normalization: real mic levels rarely reach the top of 0..255 ----

/** The rolling peak never decays below this: after silence a medium level still sweeps high. */
const val PEAK_FLOOR = 64.0

/** Multiplicative peak decay per 15 fps tick (~26 %/s): the scale follows quieter passages. */
const val PEAK_DECAY_PER_TICK = 0.98

/**
 * Rolling-peak normalizer for the custom glyph level under mic capture (v2.3.4): real band
 * levels sit in the bottom of 0..255, so an 8-frame glyph froze on its first frames. The level
 * is scaled against the loudest recent level: the peak jumps to any new maximum, decays
 * exponentially per tick ([decayPerTick]) and never falls below [floor]. [update] feeds one raw
 * 0..255 level and returns the normalized 0..255 level. Pure + JVM tested; deterministic in the
 * tick sequence (the service resets it when the recorder reopens).
 */
class PeakNormalizer(
    private val floor: Double = PEAK_FLOOR,
    private val decayPerTick: Double = PEAK_DECAY_PER_TICK,
) {
    /** The current rolling peak (>= [floor]); readable for tests. */
    var peak: Double = floor
        private set

    /** Feeds one raw 0..255 band level; returns the level scaled against the rolling peak. */
    fun update(level: Int): Int {
        val lv = level.coerceIn(0, 255).toDouble()
        peak = maxOf(lv, peak * decayPerTick, floor)
        return (lv / peak * 255.0).roundToInt().coerceIn(0, 255)
    }

    /** Drops the learned peak (capture restart: fresh statistics). */
    fun reset() { peak = floor }
}

// ---- v2.3.1 no-mic mode: synthetic frames driven by the media session, not the audio ----

/** Brightness period of the no-mic single-frame pulse (one sine cycle, floor..full). */
const val NO_MIC_PULSE_MS = 600L

/** Frame duration fallback for cycling a multi-frame glyph without a stored duration. */
const val NO_MIC_DEFAULT_FRAME_MS = 250L

/** Peak band level of the synthetic playback envelope: lively but gentle (never full-white). */
const val NO_MIC_SYNTHETIC_MAX = 150

/** Static band level while paused: built-ins show a dim idle instead of going fully dark. */
const val NO_MIC_PAUSED_LEVEL = 48

/**
 * Gentle synthetic band envelope for no-mic playback: [VIS_BANDS] sine bands, each at a slightly
 * different rate and phase so the pattern breathes without matching the actual audio. Pure and
 * deterministic in [tick] (frames at [fps]); every level stays within [max].
 */
fun syntheticLevels(tick: Int, fps: Int = 15, max: Int = NO_MIC_SYNTHETIC_MAX): IntArray =
    IntArray(VIS_BANDS) { i ->
        val s = 0.5 - 0.5 * cos(2.0 * PI * tick / fps * (1.0 + 0.13 * i) + i * 0.9)
        (s * max).roundToInt().coerceIn(0, 255)
    }

/** The paused band pattern for built-in styles: constant dim levels, never animating. */
fun syntheticPausedLevels(level: Int = NO_MIC_PAUSED_LEVEL): IntArray =
    IntArray(VIS_BANDS) { level.coerceIn(0, 255) }

/** Frame index at [elapsedMs] for a multi-frame glyph cycling at [frameDurMs] (no-mic playback). */
fun noMicFrameIndex(count: Int, elapsedMs: Long, frameDurMs: Long = NO_MIC_DEFAULT_FRAME_MS): Int =
    if (count <= 1) 0
    else (elapsedMs.coerceAtLeast(0) / frameDurMs.coerceAtLeast(1) % count).toInt()

/** Brightness [CUSTOM_PULSE_FLOOR]..255 of the no-mic single-frame pulse: one sine over [periodMs]. */
fun noMicPulseLevel(elapsedMs: Long, periodMs: Long = NO_MIC_PULSE_MS): Int {
    val s = 0.5 - 0.5 * cos(2.0 * PI * elapsedMs.coerceAtLeast(0) / periodMs.coerceAtLeast(1))
    return (CUSTOM_PULSE_FLOOR + (255 - CUSTOM_PULSE_FLOOR) * s).roundToInt().coerceIn(0, 255)
}

/**
 * The "custom" style without a mic: a multi-frame glyph cycles at its own [frameDurMs] (250 ms
 * default); a single-frame glyph pulses brightness over [NO_MIC_PULSE_MS]. Paused ([playing]
 * false) -> static frame at level 0. Null when [frames] is empty (deleted glyph -> caller idles).
 */
fun customNoMicFrame(
    frames: List<Frame>, elapsedMs: Long, frameDurMs: Long = NO_MIC_DEFAULT_FRAME_MS,
    playing: Boolean = true, n: Int = 13,
): Frame? {
    if (frames.isEmpty()) return null
    if (!playing) return customFrame(frames, 0, n)
    return if (frames.size > 1) {
        frames[noMicFrameIndex(frames.size, elapsedMs, frameDurMs)].let { if (it.size == n * n) it else IntArray(n * n) }.copyOf()
    } else {
        customFrame(frames, noMicPulseLevel(elapsedMs), n)
    }
}
