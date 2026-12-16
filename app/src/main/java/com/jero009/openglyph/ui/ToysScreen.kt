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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.jero009.openglyph.games.Games

/** The TOYS page (v2.1): the games list. */
@Composable
fun ToysScreen(onOpenGame: (String) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Black).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.gallery_section_games))
            GhostButton(stringResource(R.string.ui_back), onBack)
        }
        PageTitle(stringResource(R.string.gallery_section_games))
        Spacer(Modifier.height(16.dp))

        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(Games.all, key = { "g" + it.id }) { g ->
                NtRow(onClick = { onOpenGame(g.id) }) {
                    MainLabel(stringResource(g.nameRes), stringResource(g.summaryRes))
                    Text(">", style = MaterialTheme.typography.labelLarge, color = Dim)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/** The CREATE page (v2.1): draw a new glyph or manage the volume step packs. */
@Composable
fun CreateScreen(onOpenEditor: () -> Unit, onOpenPacks: () -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.home_section_create))
            GhostButton(stringResource(R.string.ui_back), onBack)
        }
        PageTitle(stringResource(R.string.home_section_create))
        NtCard {
            PrimaryButton(stringResource(R.string.gallery_draw), onOpenEditor, Modifier.fillMaxWidth())
            NavRow(stringResource(R.string.tool_step_icons),
                sub = stringResource(R.string.tool_step_icons_hint), onClick = onOpenPacks)
        }
        Text(stringResource(R.string.create_note), style = MaterialTheme.typography.bodySmall, color = Dim)
        Spacer(Modifier.height(16.dp))
    }
}
