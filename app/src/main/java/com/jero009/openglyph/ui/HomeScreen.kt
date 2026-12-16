package com.jero009.openglyph.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.matrix.inCircle

/** The v2.1-alpha2 home ("stacked together"): header + hero phone with the live matrix, then
 *  five kicker sections of compact cards - full-width banners and 2-column grids. */
@Composable
fun HomeScreen(
    onOpenDesign: (String) -> Unit,
    onOpenGallery: () -> Unit,
    onOpenTool: (String) -> Unit,
    onOpenGame: (String) -> Unit,
    onOpenEditor: () -> Unit,
    onOpenPacks: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val ctx = LocalContext.current
    val design = remember { Designs.resolve(ctx, Settings.aodDesignId(ctx)) ?: Designs.all.first() }
    val packName = remember {
        val active = Settings.volumeActivePackId(ctx)
        Settings.volumePacks(ctx).firstOrNull { it.id == active }?.name ?: "—"
    }
    val packSteps = remember { Settings.volumePackStepCount(ctx, Settings.volumeActivePackId(ctx)) }

    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.home_title),
                style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight(400)),
                color = White)
            Box(Modifier.background(Surface, PillShape).clickable(onClick = onOpenSettings).padding(9.dp)) {
                MatrixView(gearIcon(), 5, Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.height(12.dp))

        HeroPhone(design, Modifier.fillMaxWidth().height(300.dp)) {
            onOpenDesign(design.id)
        }

        HomeSections.all.forEach { s ->
            SectionHeader(stringResource(s.section.labelRes))
            when (s.section) {
                HomeSection.ALWAYSON -> BigCard(
                    icon = homeSectionIcon(HomeSection.ALWAYSON),
                    title = nameOf(design, ctx),
                    sub = stringResource(R.string.home_alwayson_sub),
                    onClick = onOpenGallery,
                    trailing = { DesignPreview(design, 40.dp) })
                HomeSection.TOOLS -> CardGrid(s.cards) { id ->
                    val tool = HomeSections.tool(id)!!
                    GridCard(homeToolIcon(id), stringResource(tool.nameRes),
                        stringResource(tool.summaryRes), Modifier.weight(1f)) { onOpenTool(id) }
                }
                HomeSection.TOYS -> CardGrid(s.cards) { id ->
                    val game = HomeSections.game(id)!!
                    GridCard(homeGameIcon(id), stringResource(game.nameRes),
                        stringResource(game.summaryRes), Modifier.weight(1f)) { onOpenGame(id) }
                }
                HomeSection.CREATE -> {
                    BigCard(homeSectionIcon(HomeSection.CREATE),
                        title = stringResource(R.string.home_create_draw),
                        sub = stringResource(R.string.home_create_sub), onClick = onOpenEditor)
                    Spacer(Modifier.height(12.dp))
                    GhostButton(stringResource(R.string.home_create_step_packs), onOpenPacks,
                        Modifier.fillMaxWidth())
                }
                HomeSection.PACKS -> BigCard(homeSectionIcon(HomeSection.PACKS),
                    title = packName,
                    sub = stringResource(R.string.home_packs_sub, packSteps), onClick = onOpenPacks)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** Kicker label of a home section. */
private val HomeSection.labelRes: Int
    get() = when (this) {
        HomeSection.ALWAYSON -> R.string.gallery_section_designs
        HomeSection.TOOLS -> R.string.gallery_section_tools
        HomeSection.TOYS -> R.string.gallery_section_games
        HomeSection.CREATE -> R.string.home_section_create
        HomeSection.PACKS -> R.string.home_section_packs
    }

/** Full-width banner card (NtCard-style, 24 dp corners): dot icon left, title + one-line sub,
 *  optional trailing slot; tap opens the page. */
@Composable
private fun BigCard(icon: Frame, title: String, sub: String, onClick: () -> Unit,
                    trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().background(Surface, BigCardShape)
        .clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        MatrixView(icon, 5, Modifier.size(32.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = White,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = Dim,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
        Text(">", style = MaterialTheme.typography.labelLarge, color = Dim)
    }
}

/** Compact grid tile: dot icon top-left, title + one-line sub, 12 dp inner rhythm. */
@Composable
private fun GridCard(icon: Frame, title: String, sub: String, modifier: Modifier = Modifier,
                     onClick: () -> Unit) {
    Column(modifier.heightIn(min = 112.dp).background(Surface, BigCardShape)
        .clickable(onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MatrixView(icon, 5, Modifier.size(28.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = White,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = Dim,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** 2-column grid of compact tiles: chunked rows, 12 dp gaps; an odd tail keeps its half width. */
@Composable
private fun CardGrid(cards: List<HomeCard>, tile: @Composable RowScope.(String) -> Unit) {
    cards.chunked(2).forEach { rowCards ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            rowCards.forEach { tile(it.id) }
            if (rowCards.size == 1) Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
    }
}

/** The hero: a drawn phone silhouette with the matrix circle inside. The current always-on design
 *  animates locally; while a service pushes a fresh frame, the live matrix mirrors instead. */
@Composable
private fun HeroPhone(design: Design, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    Box(modifier.clickable(onClick = onOpen), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = minOf(size.width, 260.dp.toPx())
            val left = (size.width - w) / 2
            drawRoundRect(Surface, Offset(left, 0f), Size(w, size.height), CornerRadius(32.dp.toPx()))
            drawRoundRect(Hairline, Offset(left, 0f), Size(w, size.height), CornerRadius(32.dp.toPx()),
                style = Stroke(1.dp.toPx()))
            drawCircle(Dim, 2.5f.dp.toPx(), Offset(left + w / 2, 14.dp.toPx()))   // camera dot
            // side button hints on the right edge
            drawRoundRect(Dim, Offset(left + w + 2.dp.toPx(), 56.dp.toPx()),
                Size(3.dp.toPx(), 36.dp.toPx()), CornerRadius(2.dp.toPx()))
            drawRoundRect(Dim, Offset(left + w + 2.dp.toPx(), 104.dp.toPx()),
                Size(3.dp.toPx(), 60.dp.toPx()), CornerRadius(2.dp.toPx()))
        }
        val live = MatrixController.live.value
        if (live != null && MatrixController.appRecentlyActive()) {
            MatrixView(live, 13, Modifier.size(185.dp).padding(top = 10.dp))
        } else {
            DesignPreview(design, 185.dp, Modifier.padding(top = 10.dp))
        }
    }
}

/** Home sections (the card order). */
internal enum class HomeSection { ALWAYSON, TOOLS, TOYS, CREATE, PACKS }

/** The visible-circle boundary pixels of an n*n grid (dot icons). */
private fun ringPixels(n: Int): List<Pair<Int, Int>> = buildList {
    for (y in 0 until n) for (x in 0 until n) if (inCircle(n, x, y)) {
        val edge = !inCircle(n, x - 1, y) || !inCircle(n, x + 1, y) || !inCircle(n, x, y - 1) || !inCircle(n, x, y + 1)
        if (edge) add(x to y)
    }
}

/** Pure (JVM tested): the 5x5 dot icon of a home section card. */
internal fun homeSectionIcon(section: HomeSection): Frame = Grid(5).apply {
    when (section) {
        HomeSection.ALWAYSON -> ringPixels(5).forEach { (x, y) -> set(x, y) }
        HomeSection.TOOLS -> {
            for (y in 0..4) set(2, y)
            for (x in 0..4) set(x, 2)
        }
        HomeSection.TOYS -> {
            set(1, 1); set(3, 1)                       // eyes
            set(1, 3); set(2, 3); set(3, 3)            // mouth
        }
        HomeSection.CREATE -> {
            set(0, 3); set(1, 2); set(2, 1); set(3, 0)   // pencil diagonal
            set(1, 3)                                     // heel
        }
        HomeSection.PACKS -> {
            set(1, 3); set(1, 4)
            set(2, 2); set(2, 3); set(2, 4)
            set(3, 1); set(3, 2); set(3, 3); set(3, 4)
        }
    }
}.frame()

/** Pure (JVM tested): the little gear in the header pill: ring + centre dot. */
internal fun gearIcon(): Frame = Grid(5).apply {
    ringPixels(5).forEach { (x, y) -> set(x, y) }
    set(2, 2)
}.frame()

private fun Grid.hCol(x: Int, y0: Int, y1: Int) { for (y in y0..y1) set(x, y) }
private fun Grid.hRow(x0: Int, x1: Int, y: Int) { for (x in x0..x1) set(x, y) }

/** Pure (JVM tested): the 5x5 dot icon of a TOOLS grid card (torch, battery, phone,
 *  speaker, mic, waveform, download, timer). Unknown ids fall back to the tools glyph. */
internal fun homeToolIcon(id: String): Frame = when (id) {
    "triggers" -> Grid(5).apply {
        hRow(1, 3, 0); hRow(1, 3, 1); hCol(2, 2, 4)                       // torch head + body
    }.frame()
    "battery" -> Grid(5).apply {
        hRow(0, 3, 1); set(0, 2); set(1, 2); set(3, 2); set(4, 2); hRow(0, 3, 3)
    }.frame()
    "calls" -> Grid(5).apply {                                          // old handset, diagonal
        set(1, 0); set(0, 1); set(1, 1); set(2, 2); set(3, 3); set(4, 3); set(3, 4)
    }.frame()
    "volume" -> Grid(5).apply {
        set(0, 1); set(1, 1); set(0, 2); set(1, 2); set(0, 3); set(1, 3)
        set(2, 0); set(2, 4); set(4, 2)                                // cone + one wave dot
    }.frame()
    "voice" -> Grid(5).apply {                                          // mic capsule + stand
        hRow(1, 3, 0); hRow(1, 3, 1); set(0, 2); set(4, 2); set(2, 3); hRow(1, 3, 4)
    }.frame()
    "visualizer" -> Grid(5).apply {
        set(0, 2); hCol(1, 1, 3); hCol(2, 0, 4); hCol(3, 1, 3); set(4, 2)
    }.frame()
    "downloads" -> Grid(5).apply {
        hCol(2, 0, 1); hRow(1, 3, 2); set(2, 3); hRow(0, 4, 4)            // arrow + tray
    }.frame()
    "pomodoro" -> Grid(5).apply {                                       // clock: ring + hands
        ringPixels(5).forEach { (x, y) -> set(x, y) }
        set(2, 2); set(2, 1); set(3, 2)
    }.frame()
    else -> homeSectionIcon(HomeSection.TOOLS)
}

/** Pure (JVM tested): the 5x5 dot icon of a TOYS grid card. Unknown ids fall back to the toys glyph. */
internal fun homeGameIcon(id: String): Frame = when (id) {
    "pong" -> Grid(5).apply {
        hCol(0, 1, 3); hCol(4, 1, 3); set(2, 2)                          // paddles + ball
    }.frame()
    "labyrinth" -> Grid(5).apply {
        for (y in 0..4) for (x in 0..4) if (x == 0 || x == 4 || y == 0 || y == 4) set(x, y)
        set(2, 1); set(1, 2); set(3, 2); set(2, 3)                     // inner walls
    }.frame()
    "hotpotato" -> Grid(5).apply {
        hRow(1, 3, 1); hRow(1, 3, 2); hRow(1, 3, 3); set(4, 0)            // bomb + fuse spark
    }.frame()
    "brick" -> Grid(5).apply {
        hRow(0, 4, 1); set(1, 2); set(3, 2); hRow(0, 4, 3)               // courses + joints
    }.frame()
    "asteroid" -> Grid(5).apply {
        set(2, 1); set(1, 2); set(2, 2); set(3, 2); set(1, 3); set(2, 3)
        set(4, 0); set(0, 4)                                           // debris
    }.frame()
    "reaction" -> Grid(5).apply {                                       // two arrows facing off
        set(0, 2); hCol(1, 1, 3); hCol(3, 1, 3); set(4, 2)
    }.frame()
    "coin" -> Grid(5).apply {
        for (y in 0..4) for (x in 0..4) if (inCircle(5, x, y)) set(x, y)   // solid disc
    }.frame()
    else -> homeSectionIcon(HomeSection.TOYS)
}
