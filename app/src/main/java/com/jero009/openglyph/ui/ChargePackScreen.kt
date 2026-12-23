package com.jero009.openglyph.ui

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.data.Settings.VolumePack

/** The CHARGING PACKS page (v2.6): pack chips + one row per battery percent bucket (0..100 step 10)
 *  of the active pack. A row opens the EDITOR prefilled from the nearest assigned bucket (volume
 *  step icons flow); PICK assigns an existing gallery glyph; an empty row falls back to the plain
 *  percent number when the phone is shaken while charging. v2.7: a PLUGGED IN / ON BATTERY switch
 *  aims the whole page at a second pack, so shakes on battery can play different animations
 *  (plug-in and shakes while charging keep reading the charging pack). */
@Composable
fun ChargePackScreen(onOpenChargeEditor: (bucket: Int, packId: String?) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var fine by remember { mutableStateOf(Settings.chargeFine(ctx)) }
    var unplugged by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.charge_packs_title))
            GhostButton(stringResource(R.string.ui_back), onBack)
        }
        PageTitle(stringResource(R.string.charge_packs_title))

        // The pack the page edits for the chosen cable state: the active (charging) pack, or the
        // unplugged pack with "" meaning "same as plugged" (the empty chip resets to that).
        val unpluggedId = Settings.chargeUnpluggedPackId(ctx)
        val activeId = if (unplugged) unpluggedId else Settings.chargeActivePackId(ctx)

        NtCard {
            Kicker(stringResource(R.string.pack_kicker))
            Segmented(listOf(stringResource(R.string.charge_mode_plugged), stringResource(R.string.charge_mode_unplugged)),
                if (unplugged) 1 else 0) { i ->
                unplugged = i == 1
                refresh++
            }
            ChargePackChipsRow(ctx, activeId, sameAsChargingChip = unplugged,
                onSelect = { id ->
                    if (unplugged) Settings.setChargeUnpluggedPack(ctx, id)
                    else Settings.setChargeActivePack(ctx, id)
                },
                onChanged = { refresh++ })
            // granularity: 10% steps (11 rows) or EVERY 1% (101 rows) - stored per app, keys per pack
            Segmented(listOf(stringResource(R.string.charge_mode_coarse), stringResource(R.string.charge_mode_fine)),
                if (fine) 1 else 0) { i ->
                fine = i == 1
                Settings.setChargeFine(ctx, fine)
                refresh++
            }
            Text(stringResource(R.string.charge_pack_hint),
                style = MaterialTheme.typography.bodySmall, color = Dim)
        }

        NtCard {
            var pickerBucket by remember { mutableStateOf<Int?>(null) }
            if (unplugged && activeId.isEmpty()) {
                // "same as plugged" selected: there are no separate slots to edit yet
                Text(stringResource(R.string.charge_unplugged_hint),
                    style = MaterialTheme.typography.bodySmall, color = Dim)
            } else {
                (0..100 step (if (fine) 1 else 10)).forEach { bucket ->
                    ChargeGlyphRow(ctx, activeId, bucket, refresh, fine,
                        onOpenEditor = { onOpenChargeEditor(bucket, activeId) },
                        onPick = { pickerBucket = bucket },
                        onReset = { Settings.clearChargeGlyphIn(ctx, activeId, bucket); refresh++ })
                }
            }
            pickerBucket?.let { bucket ->
                ChargeGlyphPicker(ctx,
                    onPick = { Settings.setChargeGlyphIn(ctx, activeId, bucket, it); pickerBucket = null; refresh++ },
                    onClose = { pickerBucket = null })
            }
        }

        // wp:a1-shake
        NtCard {
            var vibrate by remember { mutableStateOf(Settings.shakeVibrate(ctx)) }
            Kicker(stringResource(R.string.shake_settings_kicker))
            Segmented(listOf(
                stringResource(R.string.shake_sens_firm),
                stringResource(R.string.shake_sens_medium),
                stringResource(R.string.shake_sens_gentle),
            ), when (Settings.shakeSensitivityRaw(ctx)) { "firm" -> 0; "gentle" -> 2; else -> 1 }) { i ->
                Settings.setShakeSensitivityRaw(ctx, listOf("firm", "medium", "gentle")[i])
                refresh++
            }
            SwitchRow(stringResource(R.string.shake_vibrate), null,
                checked = vibrate, onChecked = {
                    Settings.setShakeVibrate(ctx, it)
                    vibrate = it
                })
            Text(stringResource(R.string.shake_settings_hint),
                style = MaterialTheme.typography.bodySmall, color = Dim)
        }
        // /wp:a1-shake
        Spacer(Modifier.height(16.dp))
    }
}

/** Pack chips for one cable state (v2.7): tap switches that state's pack, + creates, non-active
 *  chips carry delete x. [sameAsChargingChip] prepends the empty-id chip ("same as plugged"). */
@Composable
fun ChargePackChipsRow(ctx: Context, activeId: String, sameAsChargingChip: Boolean = false,
                       onSelect: (String) -> Unit, onChanged: () -> Unit = {}) {
    var refresh by remember { mutableIntStateOf(0) }
    val packs = remember(refresh) { Settings.chargePacks(ctx) }
    var createOpen by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<VolumePack?>(null) }

    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (sameAsChargingChip) item(key = "") {
            val isActive = activeId.isEmpty()
            Text(stringResource(R.string.charge_unplugged_same), style = MaterialTheme.typography.labelMedium,
                color = if (isActive) Black else White,
                modifier = Modifier.background(if (isActive) White else SurfaceHigh, PillShape)
                    .clickable(enabled = !isActive) { onSelect("") }
                    .padding(horizontal = 12.dp, vertical = 8.dp))
        }
        items(packs, key = { it.id }) { pack ->
            val isActive = pack.id == activeId
            val deleteCd = stringResource(R.string.cd_delete_pack)
            Row(Modifier.background(if (isActive) White else SurfaceHigh, PillShape)
                .clickable {
                    if (!isActive) { onSelect(pack.id); refresh++; onChanged() }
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
                    Settings.createChargePack(ctx, name)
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
                    Settings.deleteChargePack(ctx, pack.id)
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

/** Percent-range label for a bucket row. Coarse packs: buckets step by 10 and the top bucket is
 *  EXACTLY 100% (91-99% falls into the 90 bucket). Fine packs: every percent is its own row. */
internal fun chargeBucketLabel(bucket: Int, fine: Boolean = false): String =
    when {
        fine -> "$bucket%"
        bucket >= 100 -> "100%"
        else -> "$bucket-${bucket + 9}%"
    }

/** One percent bucket row: frame-0 preview of the assigned glyph. Tap opens the EDITOR (template
 *  from the nearest assigned bucket, like the volume step icons); PICK selects an existing gallery
 *  glyph instead; reset clears. [packId] is the pack the row edits (v2.7: the cable-state pick). */
@Composable
fun ChargeGlyphRow(ctx: Context, packId: String, bucket: Int, refresh: Int, fine: Boolean,
                   onOpenEditor: () -> Unit, onPick: () -> Unit, onReset: () -> Unit) {
    // the assigned glyph (or null for an empty slot) - re-read when the pack or picker changes
    val glyph = remember(packId, bucket, refresh, fine) { chargeGlyphFor(ctx, packId, bucket) }
    NtRow(onClick = onOpenEditor) {
        MatrixView(glyph?.frame, 13, Modifier.size(24.dp))
        MainLabel(chargeBucketLabel(bucket, fine),
            glyph?.name ?: stringResource(R.string.charge_row_default))
        TextButton(onClick = onPick) {
            Text(stringResource(R.string.charge_row_pick).uppercase(), color = Dim)
        }
        TextButton(onClick = onReset) {
            Text(stringResource(R.string.tool_icon_reset).uppercase(), color = Dim)
        }
    }
}

/** The saved gallery glyph assigned to a bucket in [packId]; null = empty slot. A reference whose
 *  glyph was deleted from the gallery reads as an empty slot (never crashes the shake). */
fun chargeGlyphFor(ctx: Context, packId: String, bucket: Int): CustomGlyph? {
    val id = Settings.chargeGlyphIdIn(ctx, packId, bucket)
    if (id.isEmpty()) return null
    return Settings.customGlyphs(ctx).firstOrNull { it.id == id }
}

/** The glyph picker: one row per saved gallery glyph (frame-0 preview), plus a None row. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChargeGlyphPicker(ctx: Context, onPick: (String) -> Unit, onClose: () -> Unit) {
    var refresh by remember { mutableIntStateOf(0) }
    val customs = remember(refresh) { Settings.customGlyphs(ctx) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.charge_picker_title), color = White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (customs.isEmpty())
                    Text(stringResource(R.string.tool_custom_styles_empty),
                        style = MaterialTheme.typography.bodySmall, color = Dim)
                customs.forEach { g ->
                    // long-press deletes the glyph: pack glyphs are hidden everywhere else (2.6.1),
                    // this picker is the only place that still lists (and can remove) them
                    NtRow(
                        modifier = Modifier.background(Color.Transparent, RoundedCornerShape(8.dp))
                            .combinedClickable(onClick = { onPick(g.id) }, onLongClick = {
                                Settings.deleteCustomGlyph(ctx, g.id)
                                refresh++
                            })) {
                        MatrixView(g.frame, 13, Modifier.size(32.dp))
                        MainLabel(g.name, stringResource(R.string.charge_picker_delete_hint))
                    }
                }
                NtRow(onClick = { onPick("") }) {
                    MainLabel(stringResource(R.string.charge_picker_none),
                        stringResource(R.string.tool_icon_reset))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.settings_cancel).uppercase(), color = Dim) }
        },
        containerColor = Surface,
    )
}
