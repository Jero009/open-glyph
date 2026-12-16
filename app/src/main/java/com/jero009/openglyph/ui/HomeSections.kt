package com.jero009.openglyph.ui

import com.jero009.openglyph.games.Games
import com.jero009.openglyph.tools.Tool
import com.jero009.openglyph.tools.Tools

/** Card width on a home panel page: full-width banner or half-width grid tile. */
internal enum class HomeCardSpan { FULL, HALF }

/** One tappable card on a panel page: id drives the icon/sub/destination. */
internal data class HomeCard(val id: String, val span: HomeCardSpan)

/** The three home panels; each opens its own page. */
internal enum class HomeSection { AOD, TOOLS, TOYS }

/** Pure (JVM tested): the v2.2-alpha2 home — three big panels on home, the item grids
 *  on one page per panel. Tools/games mirror the registry order so the page grids
 *  always match. */
internal object HomeSections {
    /** The home panels, top to bottom. */
    val panels: List<HomeSection> = listOf(HomeSection.AOD, HomeSection.TOOLS, HomeSection.TOYS)

    /** Enabled-tool count for the TOOLS panel subtitle. */
    val toolCount: Int = Tools.all.size

    /** Games count for the TOYS panel subtitle. */
    val gameCount: Int = Games.all.size

    /** The AOD page opens with the CREATE entry folded in: one full-width draw-new card. */
    val aodPageCards: List<HomeCard> = listOf(HomeCard("draw_new", HomeCardSpan.FULL))

    /** The TOOLS page: the 8 tool tiles, then the volume packs banner. */
    val toolsPageCards: List<HomeCard> =
        Tools.all.map { HomeCard(it.id, HomeCardSpan.HALF) } + HomeCard("packs", HomeCardSpan.FULL)

    /** The TOYS page: the 7 game tiles. */
    val toysPageCards: List<HomeCard> = Games.all.map { HomeCard(it.id, HomeCardSpan.HALF) }

    /** The tool behind a TOOLS grid card, or null for the packs banner. */
    fun tool(id: String): Tool? = Tools.byId(id)

    /** The game behind a TOYS grid card, or null for the other cards. */
    fun game(id: String): com.jero009.openglyph.games.GameInfo? = Games.byId(id)
}
