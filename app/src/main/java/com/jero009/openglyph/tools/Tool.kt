package com.jero009.openglyph.tools

import androidx.annotation.StringRes

/**
 * A switchable feature that draws in app mode (background service) or runs in-app.
 * `permissions` are Android permissions requested when the user first enables the tool.
 */
data class Tool(
    val id: String,
    @StringRes val nameRes: Int,
    @StringRes val summaryRes: Int,
    val permissions: List<String> = emptyList(),
)

/** Every tool the gallery shows under TOOLS. Order = display order. */
object Tools {
    val all: List<Tool> get() = com.jero009.openglyph.status.StatusTools.all + MediaTools.all
    fun byId(id: String): Tool? = all.firstOrNull { it.id == id }
}
