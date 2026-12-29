package com.jero009.openglyph.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.matrix.inCircle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.jero009.openglyph.tools.Tools

/** The home: header, then the phone hero pinned behind - its top half visible, bottom half
 *  hidden under the section tiles - and the three sections in a grid (AOD | Tools, Toys
 *  full-width). Tiles scroll over the phone and hide it under. */
@Composable
fun HomeScreen(
    onOpenDesign: (String) -> Unit,
    onOpenAod: () -> Unit,
    onOpenTools: () -> Unit,
    onOpenToys: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val ctx = LocalContext.current
    // Resume freshness: the hero design and the tool count are prefs reads, so they re-run
    // on every ON_RESUME - an AOD Gallery widget prev/next or any external pref change
    // shows without recreating the activity (was: plain remember, stale after backgrounding).
    val resumeTick = remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) resumeTick.intValue++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val design = remember(resumeTick.intValue) { Designs.resolve(ctx, Settings.aodDesignId(ctx)) ?: Designs.all.first() }
    val toolsOn = remember(resumeTick.intValue) { Tools.all.count { Settings.toolEnabled(ctx, it.id) } }

    Column(Modifier.fillMaxSize().background(Black).statusBarsPadding().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.home_title),
                style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight(400)),
                color = White)
            val cdSettings = stringResource(R.string.cd_settings)
            Box(Modifier.background(Surface, PillShape)
                .semantics { contentDescription = cdSettings }
                .clickable(onClick = onOpenSettings).padding(9.dp)) {
                MatrixView(gearIcon(), 5, Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.height(12.dp))

        // Phone hero pinned and oversized: only its top half shows above the tiles. The tiles
        // scroll OVER the phone and hide it under; the tail spacer gives the short list range.
        BoxWithConstraints(Modifier.weight(1f).clipToBounds()) {
            val heroH = maxHeight
            val scroll = rememberScrollState()
            HeroPhone(design, Modifier.fillMaxSize()) { onOpenDesign(design.id) }
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                Spacer(Modifier.height(heroH * 0.52f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GridCard(homeSectionIcon(HomeSection.AOD),
                        title = stringResource(R.string.home_panel_aod),
                        sub = nameOf(design, ctx),
                        onClick = onOpenAod, modifier = Modifier.weight(1f))
                    GridCard(homeSectionIcon(HomeSection.TOOLS),
                        title = stringResource(R.string.home_panel_tools),
                        sub = stringResource(R.string.home_panel_tools_sub, toolsOn, HomeSections.toolCount),
                        onClick = onOpenTools, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                BigCard(homeSectionIcon(HomeSection.TOYS),
                    title = stringResource(R.string.home_panel_toys),
                    sub = stringResource(R.string.home_panel_toys_sub, HomeSections.gameCount),
                    onClick = onOpenToys)
                Spacer(Modifier.height(500.dp))
            }
        }
    }
}

/** Full-width banner card (NtCard-style, 24 dp corners): dot icon left, title + one-line sub,
 *  optional trailing slot; tap opens the page. */
@Composable
internal fun BigCard(icon: Frame, title: String, sub: String, onClick: () -> Unit,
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
internal fun GridCard(icon: Frame, title: String, sub: String, modifier: Modifier = Modifier,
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
internal fun CardGrid(cards: List<HomeCard>, tile: @Composable RowScope.(String) -> Unit) {
    cards.chunked(2).forEach { rowCards ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            rowCards.forEach { tile(it.id) }
            if (rowCards.size == 1) Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
    }
}

/** The hero: a realistic phone back (see HeroPhone.kt) with the glyph matrix circle inside. */

/** The visible-circle boundary pixels of an n*n grid (dot icons). */
private fun ringPixels(n: Int): List<Pair<Int, Int>> = buildList {
    for (y in 0 until n) for (x in 0 until n) if (inCircle(n, x, y)) {
        val edge = !inCircle(n, x - 1, y) || !inCircle(n, x + 1, y) || !inCircle(n, x, y - 1) || !inCircle(n, x, y + 1)
        if (edge) add(x to y)
    }
}

/** Pure (JVM tested): the 5x5 dot icon of a home panel. */
internal fun homeSectionIcon(section: HomeSection): Frame = Grid(5).apply {
    when (section) {
        HomeSection.AOD -> ringPixels(5).forEach { (x, y) -> set(x, y) }
        HomeSection.TOOLS -> {
            for (y in 0..4) set(2, y)
            for (x in 0..4) set(x, 2)
        }
        HomeSection.TOYS -> {
            set(1, 1); set(3, 1)                       // eyes
            set(1, 3); set(2, 3); set(3, 3)            // mouth
        }
    }
}.frame()

/** Pure (JVM tested): the pencil of the draw-new card (the CREATE entry, folded into the AOD page). */
internal fun homeDrawIcon(): Frame = Grid(5).apply {
    set(0, 3); set(1, 2); set(2, 1); set(3, 0)   // pencil diagonal
    set(1, 3)                                     // heel
}.frame()

/** Pure (JVM tested): the bar chart of the volume packs banner (bottom of the TOOLS page). */
internal fun homePacksIcon(): Frame = Grid(5).apply {
    set(1, 3); set(1, 4)
    set(2, 2); set(2, 3); set(2, 4)
    set(3, 1); set(3, 2); set(3, 3); set(3, 4)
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
    "alerts" -> Grid(5).apply {                                         // wp:b4b-alerts-ui bell: dome + clapper
        hRow(1, 3, 1); hRow(0, 4, 2); set(1, 3); set(3, 3); set(2, 4)
    }.frame()
    "gestures" -> homeGesturesIcon()                                    // wp:b5ui-gestures: the card X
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
