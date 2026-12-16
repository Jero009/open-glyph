package com.jero009.openglyph.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.games.Games
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.Grid
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.tools.Tools

/** The v2.1 home: header + hero phone with the live matrix, then five section cards into the pages. */
@Composable
fun HomeScreen(
    onOpenDesign: (String) -> Unit,
    onOpenGallery: () -> Unit,
    onOpenTools: () -> Unit,
    onOpenToys: () -> Unit,
    onOpenCreate: () -> Unit,
    onOpenPacks: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val ctx = LocalContext.current
    val design = remember { Designs.resolve(ctx, Settings.aodDesignId(ctx)) ?: Designs.all.first() }
    val enabledTools = remember { Tools.all.count { Settings.toolEnabled(ctx, it.id) } }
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

        SectionHeader(stringResource(R.string.gallery_section_designs))
        SectionCard(homeSectionIcon(HomeSection.ALWAYSON),
            title = stringResource(R.string.gallery_section_designs),
            sub = stringResource(R.string.home_alwayson_sub, nameOf(design, ctx)),
            onClick = onOpenGallery,
            preview = { DesignPreview(design, 40.dp) })

        SectionHeader(stringResource(R.string.gallery_section_tools))
        SectionCard(homeSectionIcon(HomeSection.TOOLS),
            title = stringResource(R.string.gallery_section_tools),
            sub = stringResource(R.string.home_tools_sub, enabledTools, Tools.all.size),
            onClick = onOpenTools)

        SectionHeader(stringResource(R.string.gallery_section_games))
        SectionCard(homeSectionIcon(HomeSection.TOYS),
            title = stringResource(R.string.gallery_section_games),
            sub = stringResource(R.string.home_toys_sub, Games.all.size),
            onClick = onOpenToys)

        SectionHeader(stringResource(R.string.home_section_create))
        SectionCard(homeSectionIcon(HomeSection.CREATE),
            title = stringResource(R.string.home_section_create),
            sub = stringResource(R.string.home_create_sub),
            onClick = onOpenCreate)

        SectionHeader(stringResource(R.string.home_section_packs))
        SectionCard(homeSectionIcon(HomeSection.PACKS),
            title = stringResource(R.string.home_section_packs),
            sub = stringResource(R.string.home_packs_sub, packName, packSteps),
            onClick = onOpenPacks)
        Spacer(Modifier.height(24.dp))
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

/** Big rounded card: dot icon + title + one-line subtitle (+ optional live preview), tap opens the page. */
@Composable
private fun SectionCard(icon: Frame, title: String, sub: String, onClick: () -> Unit,
                        preview: (@Composable () -> Unit)? = null) {
    NtCard(Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            MatrixView(icon, 5, Modifier.size(36.dp))
            Column(Modifier.weight(1f)) {
                Text(title.uppercase(), style = MaterialTheme.typography.titleLarge, color = White)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = Dim)
            }
            preview?.invoke()
            Text(">", style = MaterialTheme.typography.labelLarge, color = Dim)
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
            set(0, 4); set(1, 3); set(2, 2); set(3, 1); set(4, 0)   // pencil diagonal
            set(1, 4)                                   // heel
        }
        HomeSection.PACKS -> {
            set(0, 4)
            set(1, 3); set(1, 4)
            set(2, 2); set(2, 3); set(2, 4)
            set(3, 1); set(3, 2); set(3, 3)
        }
    }
}.frame()

/** Pure (JVM tested): the little gear in the header pill: ring + centre dot. */
internal fun gearIcon(): Frame = Grid(5).apply {
    ringPixels(5).forEach { (x, y) -> set(x, y) }
    set(2, 2)
}.frame()
