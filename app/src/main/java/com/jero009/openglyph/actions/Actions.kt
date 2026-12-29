package com.jero009.openglyph.actions

/**
 * Pure action model (WP-B2): parse/serialize of the storage strings fired by triggers,
 * gestures and widgets. No Android types here - the executor maps to SDK calls.
 *
 * Ringer modes as plain ints (0/1/2) to keep this file JVM-pure:
 * 0 = AudioManager.RINGER_MODE_NORMAL, 1 = RINGER_MODE_VIBRATE, 2 = RINGER_MODE_SILENT.
 */
sealed interface Action {
    data object TorchToggle : Action
    data object TorchOn : Action
    data object TorchOff : Action
    data object DndToggle : Action
    data object DndOn : Action
    data object DndOff : Action
    data object RingerCycle : Action
    data object RingerNormal : Action
    data object RingerVibrate : Action
    data object RingerSilent : Action
    data object VolumeUp : Action
    data object VolumeDown : Action
    data object MediaToggle : Action
    data object MediaNext : Action
    data class App(val pkg: String) : Action
    data class Link(val url: String) : Action
    data class Timer(val seconds: Int) : Action
    data object BeatStart : Action
    data object BeatStop : Action
    data class Design(val name: String) : Action
}

object Actions {
    const val TIMER_MIN_S = 1
    const val TIMER_MAX_S = 3600

    /** Ringer cycle: normal -> vibrate -> silent -> normal. Unknown modes fall back to normal. */
    fun nextRinger(mode: Int): Int = when (mode) {
        0 -> 1
        1 -> 2
        2 -> 0
        else -> 0
    }

    /** Pure countdown tick: whole seconds remaining (elapsed rounded up), never below 0. */
    fun timerSecondsLeft(elapsedMs: Long, totalSeconds: Int): Int =
        (totalSeconds - (elapsedMs + 999) / 1000L).coerceAtLeast(0L).toInt()

    /** True exactly when the countdown has reached 0. */
    fun timerExpired(elapsedMs: Long, totalSeconds: Int): Boolean = elapsedMs >= totalSeconds * 1000L

    /** Parses a storage string. Unknown, empty or malformed input -> null, never throws. */
    fun parse(raw: String?): Action? {
        if (raw.isNullOrEmpty()) return null
        val (type, arg) = raw.split(":", limit = 2).let { if (it.size == 2) it[0] to it[1] else it[0] to null }
        return when (type) {
            "torch" -> when (arg) {
                null -> Action.TorchToggle
                "on" -> Action.TorchOn
                "off" -> Action.TorchOff
                else -> null
            }
            "dnd" -> when (arg) {
                "toggle" -> Action.DndToggle
                "on" -> Action.DndOn
                "off" -> Action.DndOff
                else -> null
            }
            "ringer" -> when (arg) {
                "cycle" -> Action.RingerCycle
                "normal" -> Action.RingerNormal
                "vibrate" -> Action.RingerVibrate
                "silent" -> Action.RingerSilent
                else -> null
            }
            "volume" -> when (arg) {
                "up" -> Action.VolumeUp
                "down" -> Action.VolumeDown
                else -> null
            }
            "media" -> when (arg) {
                "toggle" -> Action.MediaToggle
                "next" -> Action.MediaNext
                else -> null
            }
            "app" -> if (!arg.isNullOrEmpty()) Action.App(arg) else null
            "link" -> if (arg != null && (arg.startsWith("http://") || arg.startsWith("https://")))
                Action.Link(arg) else null
            "timer" -> arg?.toIntOrNull()
                ?.takeIf { it in TIMER_MIN_S..TIMER_MAX_S }
                ?.let { Action.Timer(it) }
            "beat" -> when (arg) {
                "start" -> Action.BeatStart
                "stop" -> Action.BeatStop
                else -> null
            }
            "design" -> if (!arg.isNullOrEmpty()) Action.Design(arg) else null
            else -> null
        }
    }

    fun serialize(action: Action): String = when (action) {
        Action.TorchToggle -> "torch"
        Action.TorchOn -> "torch:on"
        Action.TorchOff -> "torch:off"
        Action.DndToggle -> "dnd:toggle"
        Action.DndOn -> "dnd:on"
        Action.DndOff -> "dnd:off"
        Action.RingerCycle -> "ringer:cycle"
        Action.RingerNormal -> "ringer:normal"
        Action.RingerVibrate -> "ringer:vibrate"
        Action.RingerSilent -> "ringer:silent"
        Action.VolumeUp -> "volume:up"
        Action.VolumeDown -> "volume:down"
        Action.MediaToggle -> "media:toggle"
        Action.MediaNext -> "media:next"
        is Action.App -> "app:${action.pkg}"
        is Action.Link -> "link:${action.url}"
        is Action.Timer -> "timer:${action.seconds}"
        Action.BeatStart -> "beat:start"
        Action.BeatStop -> "beat:stop"
        is Action.Design -> "design:${action.name}"
    }
}

// wp:b2ui-picker: pure spec helpers for the ActionPicker sheet (no Android types).
object ActionPickerSpec {
    /** Timer stepper bounds + step per the approved b2 mockup (clamp 5..120 s, ±5 s). */
    const val TIMER_STEP_S = 5
    const val TIMER_STEP_MIN_S = 5
    const val TIMER_STEP_MAX_S = 120

    fun stepTimer(seconds: Int, delta: Int): Int =
        (seconds + delta).coerceIn(TIMER_STEP_MIN_S, TIMER_STEP_MAX_S)

    /** All listable actions in sheet order, grouped; null group = ungrouped parameterised tail. */
    val fixedActions: List<Pair<String?, Action>> = listOf(
        "torch" to Action.TorchOn, "torch" to Action.TorchOff, "torch" to Action.TorchToggle,
        "dnd" to Action.DndOn, "dnd" to Action.DndOff, "dnd" to Action.DndToggle,
        "ringer" to Action.RingerCycle, "ringer" to Action.RingerNormal,
        "ringer" to Action.RingerVibrate, "ringer" to Action.RingerSilent,
        "volume" to Action.VolumeUp, "volume" to Action.VolumeDown,
        "media" to Action.MediaToggle, "media" to Action.MediaNext,
        null to Action.BeatStart, null to Action.BeatStop,
    )

    /** Group keys for the parameterised rows, in sheet order. */
    val paramTypes: List<String> = listOf("app", "link", "timer", "design")
}
