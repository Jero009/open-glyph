package com.jero009.openglyph.automation

import java.security.MessageDigest
import kotlin.random.Random

/**
 * WP-B1 pure layer: broadcast parse + key check + wrong-key counter. Android-free so plain
 * JVM tests exercise everything; the receiver maps an Intent into [AutomationBroadcast] and
 * the runtime executes the parsed [AutomationCommand] via AppMode (never direct SDK).
 */

/** Actions, exactly as the plan specifies (two inbound, two outbound). */
const val ACTION_RUN = "com.jero009.openglyph.action.RUN"
const val ACTION_SHOW = "com.jero009.openglyph.action.SHOW"
const val ACTION_FINISHED = "com.jero009.openglyph.action.FINISHED"
const val ACTION_TRIGGER = "com.jero009.openglyph.action.TRIGGER"

/** Wrong-key attempts expire after this window (Museum 16.7). */
const val WRONG_KEY_WINDOW_MS: Long = 7L * 24 * 60 * 60 * 1000

/** While-it-lasts playback cap (Museum 16.7: 10 minutes). */
const val WHILE_IT_LASTS_CAP_MS: Long = 10L * 60 * 1000

const val KEY_LENGTH = 32

/** SHOW text caps at 16 chars (the static compose cap); longer input is truncated at parse. */
const val AUTOMATION_MAX_TEXT_CHARS = 16

/** Everything the receiver read off one broadcast; pure snapshot, no android types. */
data class AutomationBroadcast(
    val action: String?,
    val dataUri: String?,
    val key: String?,
    val automation: String?,
    val stop: String?,
    val glyph: String?,
    val design: String?,
    val text: String?,
    val seconds: Int?,
    val loops: Int?,
    val tag: String?,
)

sealed class AutomationCommand {
    /** RUN automation:<name>; [stop] ends the named event instead of playing it. */
    data class Run(val name: String, val stop: Boolean) : AutomationCommand()

    /** SHOW one thing; exactly one of glyph/design/text is set (text already <= 16 chars). */
    data class Show(
        val glyph: String?,
        val design: String?,
        val text: String?,
        val seconds: Int,
        val loops: Int,
        val tag: String?,
    ) : AutomationCommand()
}

object Automation {

    /** [KEY_LENGTH] chars from [chars], from the caller's Random (injectable for tests). */
    fun generateKey(random: Random = Random.Default): String =
        (1..KEY_LENGTH).map { chars[random.nextInt(chars.length)] }.joinToString("")

    val chars: String = ('A'..'Z').joinToString("") + ('a'..'z').joinToString("") + ('0'..'9').joinToString("")

    /**
     * Pure parse: null = refused (unknown action, non-empty data URI, master switch off,
     * missing/empty payloads). SHOW keeps `seconds` only when the extra was present so the
     * runtime can honour loops instead; seconds wins when both are present.
     */
    fun parse(b: AutomationBroadcast, enabled: Boolean): AutomationCommand? {
        if (!enabled) return null
        if (!b.dataUri.isNullOrEmpty()) return null
        return when (b.action) {
            ACTION_RUN -> {
                // "automation:<name>", prefix match case-insensitive; a bare name is refused.
                val raw = b.automation?.takeIf { it.isNotBlank() } ?: return null
                val stripped = if (raw.length >= 11 && raw.substring(0, 11).equals("automation:", true)) {
                    raw.substring(11)
                } else null
                AutomationCommand.Run(
                    stripped?.takeIf { it.isNotBlank() }?.lowercase() ?: return null,
                    stopFlag(b.stop),
                )
            }
            ACTION_SHOW -> {
                val glyph = b.glyph?.takeIf { it.isNotBlank() }
                val design = b.design?.takeIf { it.isNotBlank() }
                val text = b.text?.takeIf { it.isNotBlank() }?.take(AUTOMATION_MAX_TEXT_CHARS)
                val set = listOfNotNull(glyph, design, text)
                if (set.size != 1) return null
                AutomationCommand.Show(
                    glyph, design, text,
                    seconds = b.seconds?.coerceIn(1, 60) ?: 5,
                    loops = b.loops?.coerceIn(1, 30) ?: 1,
                    tag = b.tag,
                )
            }
            else -> null
        }
    }

    /** stop extra coercion: "true"/"1" (case-insensitive) mean stop, anything else does not. */
    fun stopFlag(raw: String?): Boolean =
        raw != null && (raw.equals("true", true) || raw == "1")

    /** Constant-time key compare wrapper; either side null/empty never matches. */
    fun keyMatches(input: String?, stored: String?): Boolean {
        if (input.isNullOrEmpty() || stored.isNullOrEmpty()) return false
        return MessageDigest.isEqual(input.toByteArray(), stored.toByteArray())
    }

    /** Purge to the 7-day window, then append [nowMs]. Pure; storage stays a timestamp list. */
    fun recordWrongKey(nowMs: Long, timestamps: List<Long>): List<Long> =
        purgeWrongKeys(nowMs, timestamps) + nowMs

    /** Drop entries older than the window. Pure. */
    fun purgeWrongKeys(nowMs: Long, timestamps: List<Long>): List<Long> =
        timestamps.filter { it > nowMs - WRONG_KEY_WINDOW_MS }

    /** How many wrong-key attempts are inside the window right now. Pure. */
    fun wrongKeyCount(nowMs: Long, timestamps: List<Long>): Int =
        purgeWrongKeys(nowMs, timestamps).size
}
