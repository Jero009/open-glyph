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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R

/** The TOYS page (v2.2): the 7 game cards in a 2-column grid; a card starts the game directly. */
@Composable
fun ToysScreen(onOpenGame: (String) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.gallery_section_games))
            GhostButton(stringResource(R.string.ui_back), onBack)
        }
        PageTitle(stringResource(R.string.gallery_section_games))
        Spacer(Modifier.height(16.dp))

        CardGrid(HomeSections.toysPageCards) { id ->
            val game = HomeSections.game(id)!!
            GridCard(homeGameIcon(id), stringResource(game.nameRes),
                stringResource(game.summaryRes), Modifier.weight(1f)) { onOpenGame(id) }
        }
        Spacer(Modifier.height(24.dp))
    }
}
