package com.jero009.openglyph.status

import com.jero009.openglyph.R
import com.jero009.openglyph.tools.Tool

/** Tools owned by the status module (one foreground service): triggers, battery, calls, volume, voice. */
object StatusTools {
    const val TRIGGERS = "triggers"
    const val BATTERY = "battery"
    const val CALLS = "calls"
    const val VOLUME = "volume"
    const val VOICE = "voice"

    val all = listOf(
        Tool(TRIGGERS, R.string.tool_triggers, R.string.tool_triggers_summary, listOf(android.Manifest.permission.READ_PHONE_STATE)),
        Tool(BATTERY, R.string.tool_battery, R.string.tool_battery_summary),
        Tool(CALLS, R.string.tool_calls, R.string.tool_calls_summary, listOf(android.Manifest.permission.READ_PHONE_STATE)),
        Tool(VOLUME, R.string.tool_volume, R.string.tool_volume_summary),
        Tool(VOICE, R.string.tool_voice, R.string.tool_voice_summary),
    )
}
