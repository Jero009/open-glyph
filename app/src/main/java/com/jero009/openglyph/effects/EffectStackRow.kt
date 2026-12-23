package com.jero009.openglyph.effects

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.ui.Dim
import com.jero009.openglyph.ui.GhostButton
import com.jero009.openglyph.ui.Kicker
import com.jero009.openglyph.ui.MainLabel
import com.jero009.openglyph.ui.NtRow

/** Ordered effect stack rows for a styled hold: drag handle "=", effect name, remove "x",
 *  plus the add button. No screen hosts it yet (WP-B7 groundwork). */
@Composable
fun EffectStackRow(
    effects: List<EffectStep>,
    onRemove: (Int) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        if (effects.isEmpty()) {
            Kicker(stringResource(R.string.effects_empty), Modifier.padding(top = 4.dp, bottom = 4.dp))
        }
        effects.forEachIndexed { i, step ->
            NtRow {
                Text("=", style = MaterialTheme.typography.titleMedium, color = Dim)
                MainLabel(step.name)
                Text("x", style = MaterialTheme.typography.titleMedium, color = Dim,
                    modifier = Modifier.clickable { onRemove(i) }.padding(horizontal = 12.dp, vertical = 8.dp))
            }
        }
        GhostButton(stringResource(R.string.effects_add), onAdd, Modifier.padding(top = 8.dp))
    }
}
