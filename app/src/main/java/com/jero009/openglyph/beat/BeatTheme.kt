package com.jero009.openglyph.beat

import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.matrix.Frame

// wp:b9-beat
/**
 * WP-B9 theme layer (pure, JVM tested): playback state -> design-ref resolution and frame
 * rendering. Design refs are LIVE-LINKED glyph ids: [resolveThemeDesign] takes the CURRENT
 * glyph list, so editing the underlying glyph changes the theme with no copy. Paused/Nothing
 * designs are optional: a missing design STANDS DOWN (null / never a dark frame); Playing is
 * required (a rule whose Playing design is gone falls back via [BeatRules.resolve]).
 */
enum class BeatPlayback { PLAYING, PAUSED, NOTHING }

/** Pause hold: how long the paused look holds between tracks. Off = the paused look is skipped. */
const val BEAT_PAUSE_HOLD_OFF = 0L
const val BEAT_PAUSE_HOLD_DEFAULT_MS = 3000L
val BEAT_PAUSE_HOLDS_MS = listOf(0L, 3000L, 10000L, 30000L, 60000L)

/** Read-side clamp: a hostile store value falls back to the 3 s default. */
fun beatPauseHoldClamped(raw: Long): Long =
    if (raw in BEAT_PAUSE_HOLDS_MS) raw else BEAT_PAUSE_HOLD_DEFAULT_MS

/**
 * The 3 s blind gap between tracks: a skip changes the track instantly while the panel lags,
 * so for [BEAT_BLIND_GAP_MS] after a change the previous (playing) look keeps rendering and
 * the paused/nothing states never blank the matrix.
 */
const val BEAT_BLIND_GAP_MS = 3000L

class BeatTrackGap(private val gapMs: Long = BEAT_BLIND_GAP_MS) {
    private var lastTrack: String? = null
    private var until = 0L

    /** True while within [gapMs] after a track CHANGE (the caller keeps the playing look).
     *  The first sighting of a track never opens the gap; a continuing track lets it run out. */
    fun blind(track: String?, nowMs: Long): Boolean {
        if (track == null) return false
        if (track == lastTrack) return nowMs < until
        val changed = lastTrack != null
        lastTrack = track
        until = if (changed) nowMs + gapMs else 0L
        return changed
    }
}

/** The paused look shows for [holdMs] after playback pauses; Off never shows it. */
class BeatPauseHold(private val holdMs: Long) {
    fun pausedLook(elapsedPausedMs: Long): Boolean =
        holdMs > 0 && elapsedPausedMs in 0 until holdMs
}

/** The live-linked design for [state], or null (stand down / default look). */
fun resolveThemeDesign(theme: BeatTheme, state: BeatPlayback, glyphs: List<CustomGlyph>): CustomGlyph? {
    val ref = when (state) {
        BeatPlayback.PLAYING -> theme.playing
        BeatPlayback.PAUSED -> theme.paused
        BeatPlayback.NOTHING -> theme.nothing
    }.takeIf { it.isNotEmpty() } ?: return null
    return glyphs.firstOrNull { it.id == ref }
}

/** Dim level of the paused/nothing static look: their look, never full-dark, never animated. */
const val BEAT_IDLE_LEVEL = 60

/**
 * The frame for [state] from the live glyph [glyph], or null when there is none (stand down).
 * Playing: a multi-frame glyph cycles at its own duration divided by [speed]; a single-frame
 * glyph pulses at [pulseLevel] when beat sync detected a beat (null = full brightness).
 * Paused/Nothing: frame 0 dimmed to [BEAT_IDLE_LEVEL] - their look, never a dark frame.
 */
fun beatStateFrame(
    glyph: CustomGlyph?,
    state: BeatPlayback,
    elapsedMs: Long,
    speed: Int,
    pulseLevel: Int?,
): Frame? {
    if (glyph == null || glyph.frames.isEmpty()) return null
    val frames = glyph.frames
    if (state != BeatPlayback.PLAYING) {
        return frames[0].map { v -> if (v > 0) BEAT_IDLE_LEVEL else 0 }.toIntArray()
    }
    if (frames.size > 1) {
        val sp = speed.coerceIn(1, 5)
        var t = elapsedMs.coerceAtLeast(0)
        val index = if (glyph.frameDurMsList != null && glyph.frameDurMsList.size == frames.size) {
            // per-frame durations, scaled by speed, accumulated (same stepping as CustomGlyph.frameIndexAt)
            val durs = glyph.frameDurMsList.map { (it.toLong() / sp).coerceAtLeast(1) }
            t %= durs.sumOf { it }
            var i = 0
            while (t >= durs[i]) { t -= durs[i]; i++ }
            i
        } else {
            ((t / (glyph.frameDurMs.toLong().coerceAtLeast(1) / sp)).mod(frames.size)).toInt()
        }
        return frames[index].copyOf()
    }
    // single frame: pulse brightness with the beat level (floor keeps it visible)
    val level = (pulseLevel ?: 255).coerceIn(0, 255)
    return frames[0].map { v ->
        if (v > 0) maxOf(BEAT_PULSE_FLOOR, v * level / 255) else 0
    }.toIntArray()
}

/** Minimum brightness a beat-pulsing single frame keeps (same idea as the visualizer's floor). */
const val BEAT_PULSE_FLOOR = 20
// /wp:b9-beat
