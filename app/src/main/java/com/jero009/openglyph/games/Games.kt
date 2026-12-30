package com.jero009.openglyph.games

import com.jero009.openglyph.R
import com.jero009.openglyph.gestures.Sensitivity
import com.jero009.openglyph.matrix.Frame

/** Static description of a game for the gallery; the gameplay lives in the matching class in this package. */
class GameInfo(val id: String, val nameRes: Int, val summaryRes: Int, val controlsRes: Int)

/** What GameScreen needs from a game. Pure Kotlin: no Android types, unit tested on the JVM. */
interface Game {
    /** Advances the simulation by [dtMs] and renders the frame for the round 13x13 matrix. */
    fun step(dtMs: Long, tiltX: Float, tiltY: Float = 0f): Frame
    val over: Boolean get() = false
    fun status(): String = ""
    /** Screen tap on the mirror, [xFraction] 0..1 from the left (left/right halves for Reaction Duel). */
    fun onTap(xFraction: Float) {}
    /** Shake gesture, detected by [isShake] in GameScreen. */
    fun onShake() {}
}

object Games {
    val all = listOf(
        GameInfo("pong", R.string.game_pong_name, R.string.game_pong_summary, R.string.game_pong_controls),
        GameInfo("labyrinth", R.string.game_labyrinth_name, R.string.game_labyrinth_summary, R.string.game_labyrinth_controls),
        GameInfo("hotpotato", R.string.game_hotpotato_name, R.string.game_hotpotato_summary, R.string.game_hotpotato_controls),
        GameInfo("brick", R.string.game_brick_name, R.string.game_brick_summary, R.string.game_brick_controls),
        GameInfo("asteroid", R.string.game_asteroid_name, R.string.game_asteroid_summary, R.string.game_asteroid_controls),
        GameInfo("reaction", R.string.game_reaction_name, R.string.game_reaction_summary, R.string.game_reaction_controls),
        GameInfo("coin", R.string.game_coin_name, R.string.game_coin_summary, R.string.game_coin_controls),
    )

    fun byId(id: String): GameInfo? = all.firstOrNull { it.id == id }

    fun create(id: String): Game = when (id) {
        "pong" -> Pong()
        "labyrinth" -> Labyrinth()
        "hotpotato" -> HotPotato()
        "brick" -> Brick()
        "asteroid" -> Asteroid()
        "reaction" -> Reaction()
        else -> Coin()
    }
}

/** Absolute-magnitude (m/s^2) shake threshold for the game player, derived from the ONE
 *  stored sensitivity (`shake_sensitivity`). The gesture pipeline uses per-sample DELTA
 *  thresholds (15/10/7, ShakeDetector) - never pass those here (gravity ~9.8). */
fun gameShakeThreshold(s: Sensitivity): Float = when (s) {
    Sensitivity.FIRM -> 30f; Sensitivity.MEDIUM -> 25f; Sensitivity.GENTLE -> 20f
}

/** Shake = accelerometer magnitude above [threshold] m/s^2, at most one per [debounceMs]. */
fun isShake(magnitude: Float, lastShakeMs: Long, nowMs: Long, threshold: Float = 25f, debounceMs: Long = 600): Boolean =
    magnitude > threshold && nowMs - lastShakeMs >= debounceMs
