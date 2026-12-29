package com.jero009.openglyph.tools

import com.jero009.openglyph.R

/** Tools owned by the media module: visualizer, downloads, pomodoro. Behaviours live in tools/. */
object MediaTools {
    // v2.3.1: no RECORD_AUDIO on the visualizer tool - enabling it must never request the mic
    // (no-mic mode promise). The mic capture button requests the permission on demand instead.
    val all = listOf(
        Tool("visualizer", R.string.tool_visualizer, R.string.tool_visualizer_summary),
        Tool("downloads", R.string.tool_downloads, R.string.tool_downloads_summary),
        Tool("pomodoro", R.string.tool_pomodoro, R.string.tool_pomodoro_summary),
        // wp:b4b-alerts-ui: the B4b alerts tool (behaviour in alerts/, UI via ToolDetailScreen)
        Tool("alerts", R.string.alerts_tool_name, R.string.alerts_tool_summary),
        // wp:b5ui-gestures: the B5 gestures tool (engine in gestures/, UI via ToolDetailScreen).
        // The Tools page ALSO carries the Gestures BigCard (wp:b5core-gestures) that opens it.
        Tool("gestures", R.string.gestures_card_title, R.string.gestures_card_sub),
        // /wp:b5ui-gestures
        // wp:b3ui-rules: the B3 rules tool (engine in rules/, UI via ToolDetailScreen).
        // SOLE entry point - the Tools grid tile comes from this registry entry, no BigCard.
        Tool("rules", R.string.rules_tool_name, R.string.rules_tool_desc),
        // /wp:b3ui-rules
        // wp:b6m2-text: the B6 text tool (M1 core in text/, UI via ToolDetailScreen).
        // SOLE entry point - the Tools grid tile comes from this registry entry, no BigCard.
        Tool("text", R.string.text_tool_name, R.string.text_tool_summary),
        // /wp:b6m2-text
    )
}
