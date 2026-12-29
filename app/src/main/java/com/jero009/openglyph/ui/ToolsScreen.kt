package com.jero009.openglyph.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.Frame // wp:b5core-gestures
import com.jero009.openglyph.matrix.Grid // wp:b5core-gestures

/** The TOOLS page (v2.2): the 8 tool cards in a 2-column grid, the volume packs and charging
 *  packs banners at the bottom; a tool card opens its detail (the enable switch lives there). */
@Composable
fun ToolsScreen(onOpenTool: (String) -> Unit, onOpenPacks: () -> Unit, onOpenChargePacks: () -> Unit,
                onBack: () -> Unit) {
    val ctx = LocalContext.current
    val packName = remember {
        val active = Settings.volumeActivePackId(ctx)
        Settings.volumePacks(ctx).firstOrNull { it.id == active }?.name ?: "—"
    }
    val packSteps = remember { Settings.volumePackStepCount(ctx, Settings.volumeActivePackId(ctx)) }
    val chargePackName = remember {
        val active = Settings.chargeActivePackId(ctx)
        Settings.chargePacks(ctx).firstOrNull { it.id == active }?.name ?: "—"
    }
    val chargeGlyphs = remember { Settings.chargePackGlyphCount(ctx, Settings.chargeActivePackId(ctx)) }

    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.gallery_section_tools))
            GhostButton(stringResource(R.string.ui_back), onBack)
        }
        PageTitle(stringResource(R.string.gallery_section_tools))
        Spacer(Modifier.height(16.dp))

        CardGrid(HomeSections.toolsPageCards.filter { it.span == HomeCardSpan.HALF }) { id ->
            val tool = HomeSections.tool(id)!!
            GridCard(homeToolIcon(id), stringResource(tool.nameRes),
                stringResource(tool.summaryRes), Modifier.weight(1f)) { onOpenTool(id) }
        }
        BigCard(homePacksIcon(),
            title = stringResource(R.string.packs_title),
            sub = "$packName · " + stringResource(R.string.home_packs_sub, packSteps),
            onClick = onOpenPacks)
        BigCard(homePacksIcon(),
            title = stringResource(R.string.charge_packs_title),
            sub = "$chargePackName · " + stringResource(R.string.home_charge_packs_sub, chargeGlyphs),
            onClick = onOpenChargePacks)
        // wp:b5core-gestures
        // The Gestures card per the approved tools-card mockup (~/projects/open-glyph-design/
        // b5-gestures/tools-card.html): X dot icon, "Knock · tilt · pick-up · shake" sub.
        // Stub link for now - GestureScreen (bindings) is a later WP.
        BigCard(homeGesturesIcon(),
            title = stringResource(R.string.gestures_card_title),
            sub = stringResource(R.string.gestures_card_sub),
            onClick = { /* stub until GestureScreen lands */ })
        // /wp:b5core-gestures
        Spacer(Modifier.height(24.dp))
    }
}

/** WP-B5: the 5x5 X of the gestures card (the approved tools-card mockup dot pattern). */
internal fun homeGesturesIcon(): Frame = Grid(5).apply {
    for (i in 0..4) { set(i, i); set(i, 4 - i) }
}.frame()
