package com.jero009.openglyph.ui

import com.jero009.openglyph.games.Games
import com.jero009.openglyph.tools.Tool
import com.jero009.openglyph.tools.Tools

/** Card width inside a home section: full-width banner or half-width grid tile. */
internal enum class HomeCardSpan { FULL, HALF }

/** One tappable card of the v2.1-alpha2 home: id drives the icon/sub/destination. */
internal data class HomeCard(val id: String, val span: HomeCardSpan)

/** One kicker section of the home stack with its compact cards; [secondary] renders
 *  as the smaller row under the section's main card (CREATE: step packs). */
internal data class HomeSectionModel(
    val section: HomeSection,
    val cards: List<HomeCard>,
    val secondary: List<HomeCard> = emptyList(),
)

/** Pure (JVM tested): the home card model. Tools/games mirror the registry order so the
 *  grid tiles always match the TOOLS/TOYS pages. */
internal object HomeSections {
    val all: List<HomeSectionModel> = listOf(
        HomeSectionModel(HomeSection.ALWAYSON, listOf(HomeCard("alwayson", HomeCardSpan.FULL))),
        HomeSectionModel(HomeSection.TOOLS, Tools.all.map { HomeCard(it.id, HomeCardSpan.HALF) }),
        HomeSectionModel(HomeSection.TOYS, Games.all.map { HomeCard(it.id, HomeCardSpan.HALF) }),
        HomeSectionModel(HomeSection.CREATE,
            listOf(HomeCard("create", HomeCardSpan.FULL)),
            listOf(HomeCard("step_packs", HomeCardSpan.FULL))),
        HomeSectionModel(HomeSection.PACKS, listOf(HomeCard("packs", HomeCardSpan.FULL))),
    )

    fun section(section: HomeSection): HomeSectionModel = all.first { it.section == section }

    /** The tool behind a TOOLS grid card, or null for the non-tool cards. */
    fun tool(id: String): Tool? = Tools.byId(id)

    /** The game behind a TOYS grid card, or null for the other cards. */
    fun game(id: String): com.jero009.openglyph.games.GameInfo? = Games.byId(id)
}
