package com.jero009.openglyph.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.data.Settings.VolumePack

/** PACK chips row: one chip per pack (active inverted), tap switches, + creates a named pack and
 *  activates it, non-active chips carry a delete x with confirm. The step icons editors work on the
 *  active pack, so [onChanged] lets the caller re-read pack-scoped state. */
@Composable
fun PackChipsRow(ctx: Context, onChanged: () -> Unit = {}) {
    var refresh by remember { mutableIntStateOf(0) }
    val packs = remember(refresh) { Settings.volumePacks(ctx) }
    val active = remember(refresh) { Settings.volumeActivePackId(ctx) }
    var createOpen by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<VolumePack?>(null) }

    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        items(packs, key = { it.id }) { pack ->
            val isActive = pack.id == active
            val deleteCd = stringResource(R.string.cd_delete_pack)
            Row(Modifier.background(if (isActive) White else SurfaceHigh, PillShape)
                .clickable {
                    if (!isActive) { Settings.setVolumeActivePack(ctx, pack.id); refresh++; onChanged() }
                }
                .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(pack.name, style = MaterialTheme.typography.labelMedium,
                    color = if (isActive) Black else White)
                if (!isActive && packs.size > 1)
                    Text("x", style = MaterialTheme.typography.labelMedium, color = Dim,
                        modifier = Modifier.semantics { contentDescription = deleteCd }
                            .clickable { deleting = pack }.padding(2.dp))
            }
        }
        item {
            val addCd = stringResource(R.string.cd_add_pack)
            Text("+", style = MaterialTheme.typography.titleMedium, color = White,
                modifier = Modifier.background(SurfaceHigh, PillShape)
                    .semantics { contentDescription = addCd }
                    .clickable { createOpen = true }
                    .padding(horizontal = 12.dp, vertical = 4.dp))
        }
    }

    if (createOpen) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { createOpen = false },
            title = { Text(stringResource(R.string.pack_new), color = White) },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.pack_name_hint), color = Dim) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = White, unfocusedTextColor = White, cursorColor = White,
                        focusedBorderColor = Dim, unfocusedBorderColor = Hairline))
            },
            confirmButton = {
                TextButton(onClick = {
                    Settings.createVolumePack(ctx, name)
                    createOpen = false; refresh++; onChanged()
                }) { Text(stringResource(R.string.settings_save).uppercase(), color = White) }
            },
            dismissButton = {
                TextButton(onClick = { createOpen = false }) { Text(stringResource(R.string.settings_cancel).uppercase(), color = Dim) }
            },
            containerColor = Surface,
        )
    }

    deleting?.let { pack ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.pack_delete), color = White) },
            text = { Text(stringResource(R.string.pack_delete_confirm, pack.name),
                style = MaterialTheme.typography.bodyMedium, color = Dim) },
            confirmButton = {
                TextButton(onClick = {
                    Settings.deleteVolumePack(ctx, pack.id)
                    deleting = null; refresh++; onChanged()
                }) { Text(stringResource(R.string.settings_delete).uppercase(), color = SignalRed) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.settings_cancel).uppercase(), color = Dim) }
            },
            containerColor = Surface,
        )
    }
}

/** One volume bucket row: preview from the active pack, tap opens the step editor, reset clears. */
@Composable
fun StepIconRow(ctx: Context, bucket: Int, refresh: Int, onOpenEditor: (String) -> Unit, onReset: () -> Unit) {
    val icon = remember(bucket, refresh) { Settings.stepIcon(ctx, bucket) }
    NtRow(onClick = { onOpenEditor("step:$bucket") }) {
        MatrixView(icon, 13, Modifier.size(24.dp))
        MainLabel(bucket.toString(),
            stringResource(if (icon == null) R.string.tool_icon_auto else R.string.settings_edit))
        TextButton(onClick = onReset) {
            Text(stringResource(R.string.tool_icon_reset).uppercase(), color = Dim)
        }
    }
}

/** The VOLUME PACKS page: the pack manager (chips + create + delete) and the step icons of the
 *  active pack (rows 0..160 step 10). The volume tool detail shares [PackChipsRow] and [StepIconRow]. */
@Composable
fun PackManagerScreen(onOpenEditor: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.packs_title))
            GhostButton(stringResource(R.string.ui_back), onBack)
        }
        PageTitle(stringResource(R.string.packs_title))

        NtCard {
            Kicker(stringResource(R.string.pack_kicker))
            PackChipsRow(ctx) { refresh++ }
            Text(stringResource(R.string.pack_note), style = MaterialTheme.typography.bodySmall, color = Dim)
        }

        SectionHeader(stringResource(R.string.tool_step_icons))
        NtCard {
            Text(stringResource(R.string.tool_step_icons_hint),
                style = MaterialTheme.typography.bodySmall, color = Dim)
            (0..160 step 10).forEach { bucket ->
                StepIconRow(ctx, bucket, refresh, onOpenEditor,
                    onReset = { Settings.clearStepIcon(ctx, bucket); refresh++ })
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
