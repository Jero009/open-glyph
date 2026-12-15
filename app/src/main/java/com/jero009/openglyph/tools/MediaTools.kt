package com.jero009.openglyph.tools

import com.jero009.openglyph.R

/** Tools owned by the media module: visualizer, downloads, pomodoro. Behaviours live in tools/. */
object MediaTools {
    val all = listOf(
        Tool("visualizer", R.string.tool_visualizer, R.string.tool_visualizer_summary, listOf(android.Manifest.permission.RECORD_AUDIO)),
        Tool("downloads", R.string.tool_downloads, R.string.tool_downloads_summary),
        Tool("pomodoro", R.string.tool_pomodoro, R.string.tool_pomodoro_summary),
    )
}
