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
    )
}
