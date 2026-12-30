package com.jero009.openglyph.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
// wp:b10-presets
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
// /wp:b10-presets
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.data.GlyphParseResult
import com.jero009.openglyph.data.GLYPH_TYPE_DESIGN
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.data.glyphToJson
import com.jero009.openglyph.data.mergeGlyphsOp
import com.jero009.openglyph.data.parseGlyphJson
import com.jero009.openglyph.data.sanitizeFileName
import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.designs.DesignKind
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.designs.animationDelayMs
// wp:b10-presets
import com.jero009.openglyph.presets.PresetSlot
import com.jero009.openglyph.presets.Presets
import com.jero009.openglyph.presets.PresetsStore
import com.jero009.openglyph.ui.SignalRed
import com.jero009.openglyph.ui.SurfaceHigh
import com.jero009.openglyph.ui.CardShape
// /wp:b10-presets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/** The AOD page (v2.2): draw-new + step packs (the old CREATE entry) on top, then the
 *  design gallery - every built-in and saved design, with search. v2.3.3: IMPORT GLYPH
 *  (.glyph files) next to draw-new, an EXPORT action per custom design. */
@Composable
fun GalleryScreen(onOpenDesign: (String) -> Unit, onOpenEditor: () -> Unit,
                  onOpenPacks: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    var customs by remember { mutableStateOf(Designs.customDesigns(ctx)) }
    // wp:b12-editor: saves library sort row (preview-only - the saved order is never rewritten)
    var sortIx by remember { mutableIntStateOf(0) }   // 0 RECENT, 1 NAME, 2 FRAMES, 3 SIZE
    val sortedCustoms = remember(customs, sortIx, q) {
        when (sortIx) {
            1 -> customs.sortedBy { nameOf(it, ctx).lowercase() }
            2, 3 -> customs.sortedByDescending { it.frames }   // SIZE: frame count (open question 4)
            else -> customs
        }
    }
    // /wp:b12-editor
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    /** IMPORT GLYPH: system picker -> parse .glyph -> merge into the custom store (collision rename). */
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            val text = runCatching {
                ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { com.jero009.openglyph.data.readTextCapped(it) }
            }.getOrNull()
            // wp-a6: format sniff — a Museum file is JSON with "frames" but no "version" (the
            // .glyph format always carries "version")
            val isMuseum = text != null && text.trimStart().startsWith("{") &&
                text.contains("\"frames\"") && !text.contains("\"version\"")
            when (val r = text?.let { if (isMuseum) com.jero009.openglyph.data.museumJson(it) else parseGlyphJson(it) }
                ?: GlyphParseResult.Malformed) {
                is GlyphParseResult.Ok -> {
                    val (store, names) = mergeGlyphsOp(Settings.customGlyphStore(ctx), listOf(r.doc))
                    Settings.setCustomGlyphStore(ctx, store)
                    customs = Designs.customDesigns(ctx)
                    snackbar.showSnackbar(ctx.resources.getQuantityString(R.plurals.gallery_glyph_imported, names.size, names.size))
                }
                GlyphParseResult.TooNew -> snackbar.showSnackbar(ctx.getString(R.string.ui_import_too_new))
                GlyphParseResult.Malformed -> snackbar.showSnackbar(ctx.getString(
                    if (isMuseum) R.string.museum_import_bad else R.string.gallery_import_failed))
            }
        }
    }

    // wp:b10-presets: DesignKind.LIVE designs (calendar/battery) render in the list's LIVE
    // category below (Jernej: the presets card duplicated the list rows) - not in presets.
    val designs = Designs.all.filter { it.kind != DesignKind.LIVE &&
        // wp:b15-achievements: locked bonus designs are excluded until unlocked (exact
        // threshold crossing); the achievements screen is the reveal surface with dim placeholders
        it.id !in com.jero009.openglyph.achievements.Achievements
            .lockedBonusIds(Settings.achievementCounters(ctx)) &&
        // /wp:b15-achievements
        matches(nameOf(it, ctx), q) }
    // /wp:b10-presets
    // charge-pack glyphs are managed on the TOOLS page and hidden here (2.6.1, like volume steps)
    // wp:b12-editor: the sort row orders the PREVIEW only; the saved store order is untouched
    val customsShown = sortedCustoms.filter { matches(nameOf(it, ctx), q) && !Settings.isChargePackGlyphId(ctx, it.id) }
    // /wp:b12-editor

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(Black).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Kicker(stringResource(R.string.gallery_section_designs))
                GhostButton(stringResource(R.string.ui_back), onBack)
            }
            PageTitle(stringResource(R.string.gallery_section_designs))
            Spacer(Modifier.height(16.dp))

            NtCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(stringResource(R.string.home_create_draw), onOpenEditor, Modifier.weight(1f))
                    GhostButton(stringResource(R.string.gallery_import_glyph),
                        { importPicker.launch(GlyphShare.PICK_MIMES) }, Modifier.weight(1f))
                }
                NavRow(stringResource(R.string.tool_step_icons),
                    sub = stringResource(R.string.tool_step_icons_hint), onClick = onOpenPacks)
            }
            Text(stringResource(R.string.create_note), style = MaterialTheme.typography.bodySmall, color = Dim)
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.gallery_search), color = Dim) },
                singleLine = true,
                shape = PillShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = White, unfocusedTextColor = White, cursorColor = White,
                    focusedBorderColor = Dim, unfocusedBorderColor = Hairline,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            // wp:b12-editor: SORT segmented (RECENT/NAME/FRAMES/SIZE) + LOCAL-ONLY footer (mockup: saves-library)
            Kicker(stringResource(R.string.b12_sort_helper))
            Segmented(listOf(stringResource(R.string.b12_sort_recent), stringResource(R.string.b12_sort_name),
                stringResource(R.string.b12_sort_frames), stringResource(R.string.b12_sort_size)), sortIx) { sortIx = it }
            // /wp:b12-editor

            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // Jernej: the presets LIVE DESIGNS card duplicated the list rows - the live
                // designs are a small category at the end of the list now, keeping the one-tap
                // set-as-always-on; the search query filters them like every other row.
                val liveDesigns = Designs.all.filter { it.kind == DesignKind.LIVE && matches(nameOf(it, ctx), q) }
                if (q.isEmpty() && customs.isEmpty()) item(key = "gallery_empty") { GalleryEmptyState(onOpenEditor) }
                if (designs.isNotEmpty() || customsShown.isNotEmpty()) {
                    items(designs, key = { "d" + it.id }) { d -> DesignRow(d, ctx) { onOpenDesign(d.id) } }
                    items(customsShown, key = { it.id }) { d ->
                        DesignRow(d, ctx, onExport = { exportCustom(ctx, d) },
                            onExportMuseum = { exportMuseum(ctx, d) }) { onOpenDesign(d.id) }
                    }
                } else if (liveDesigns.isEmpty()) {
                    // "no matches" only when the live category found nothing either
                    item { SectionHeader(stringResource(R.string.gallery_no_matches)) }
                }
                if (liveDesigns.isNotEmpty()) {
                    item(key = "live_kicker") {
                        Column(Modifier.fillMaxWidth()) {
                            SectionHeader(stringResource(R.string.presets_live_header))
                            Text(stringResource(R.string.presets_live_footer),
                                style = MaterialTheme.typography.bodySmall, color = Dim)
                        }
                    }
                    items(liveDesigns, key = { "live" + it.id }) { d ->
                        LiveDesignRow(d, ctx,
                            sub = stringResource(liveSubRes(d.id)),
                            status = stringResource(liveStatusRes(d.id)),
                            ring = d.id == "calendar") {
                            applyLive(ctx, d.id, scope, snackbar)
                        }
                    }
                }
                // wp:b10-presets: the PRESETS section (12 slots + live designs card) when not searching
                if (q.isEmpty()) item(key = "presets_section") { PresetsSection(ctx, snackbar) }
                // /wp:b10-presets
                if (q.isEmpty()) {
                    item { SectionHeader(stringResource(R.string.gallery_section_widgets)) }
                    item {
                        NtCard { Text(stringResource(R.string.gallery_widgets_note), style = MaterialTheme.typography.bodySmall, color = Dim) }
                    }
                }
                // wp:b12-editor: LOCAL-ONLY footer - the Museum cloud saves are NOT ported (spec)
                item(key = "b12_local_only_footer") {
                    Text(stringResource(R.string.b12_local_only),
                        style = MaterialTheme.typography.labelSmall, color = Dim,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
                }
                // /wp:b12-editor
            }
            Spacer(Modifier.height(12.dp))
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

private fun matches(name: String, query: String) = query.isEmpty() || name.contains(query, ignoreCase = true)

/** Empty state: no custom designs yet - a dim centered prompt with a DRAW NEW suggestion. */
@Composable
private fun GalleryEmptyState(onOpenEditor: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.gallery_no_designs),
            style = MaterialTheme.typography.bodyMedium, color = Dim)
        GhostButton(stringResource(R.string.settings_draw_new), onOpenEditor)
    }
}

fun nameOf(d: Design, ctx: android.content.Context): String =
    if (d.nameRes != 0) ctx.getString(d.nameRes) else d.id.removePrefix("custom:")

/** One custom design as a .glyph file in the share sheet (Name.glyph, sanitized). */
private fun exportCustom(ctx: android.content.Context, d: Design) {
    val g = Settings.customGlyphs(ctx).firstOrNull { it.id == d.id } ?: return
    GlyphShare.share(ctx, sanitizeFileName(g.name) + ".glyph",
        glyphToJson(g.name, GLYPH_TYPE_DESIGN, g.frames, g.frameDurMs, g.frameDurMsList))
}

/** wp:a6: the same custom design as a Glyph Museum v4 JSON file (Name.json). */
private fun exportMuseum(ctx: android.content.Context, d: Design) {
    val g = Settings.customGlyphs(ctx).firstOrNull { it.id == d.id } ?: return
    GlyphShare.shareMuseumJson(ctx, g)
}

/** Round preview: re-renders at the design's own cadence (built-ins 1 fps, animated customs their duration). */
@Composable
fun DesignPreview(design: Design, size: Dp, modifier: Modifier = Modifier,
                  ledShape: LedShape = LedShape.DOT, glow: Boolean = false) {
    var tick by remember(design.id) { mutableIntStateOf(0) }
    LaunchedEffect(design.id, design.frames, design.frameDurMs) { while (true) { delay(animationDelayMs(design)); tick++ } }
    val frame = remember(tick) { design.render(13, tick, LocalDateTime.now()) }
    Box(modifier.size(size)) { MatrixView(frame, 13, Modifier.fillMaxSize(), ledShape, glow) }
}

@Composable
private fun DesignRow(d: Design, ctx: android.content.Context, onExport: (() -> Unit)? = null,
                      onExportMuseum: (() -> Unit)? = null, onClick: () -> Unit) {
    NtRow(onClick = onClick) {
        DesignPreview(d, 44.dp)
        MainLabel(nameOf(d, ctx), if (d.summaryRes != 0) stringResource(d.summaryRes) else stringResource(R.string.gallery_section_custom))
        if (onExport != null) Box {
            // wp:a6: the export pill opens a two-entry share menu (Glyph file / Museum JSON)
            var menu by remember { mutableStateOf(false) }
            TextButton(onClick = { menu = true }) {
                Text(stringResource(R.string.ui_export).uppercase(), style = MaterialTheme.typography.labelLarge, color = White)
            }
            androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stringResource(R.string.museum_export_glyph), color = White) },
                    onClick = { menu = false; onExport() })
                if (onExportMuseum != null) androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stringResource(R.string.museum_export), color = White) },
                    onClick = { menu = false; onExportMuseum() })
            }
        }
        Text(">", style = MaterialTheme.typography.labelLarge, color = Dim)
    }
}

// wp:b10-presets
// The PRESETS section (per the approved mockup): kicker + helper, YOUR SLOTS card with the
// 12-slot tile grid (filled = dot preview + name + effect/speed line; empty = dashed tile
// with +), the ACTIVE preset ring-marked red with the ALWAYS-ON tag, and one flat row per
// filled slot with SET AS ALWAYS-ON (or ● ACTIVE). The LIVE designs moved into the gallery
// list as a small category (Jernej: the card duplicated the list rows).
@Composable
private fun PresetsSection(ctx: android.content.Context, snackbar: SnackbarHostState) {
    var slots by remember { mutableStateOf(PresetsStore.slots(ctx)) }
    var active by remember { mutableStateOf(PresetsStore.activeIndex(ctx)) }
    var assignTo by remember { mutableStateOf(-1) }   // slot index awaiting a design assignment
    var manageSlot by remember { mutableStateOf(-1) } // filled slot showing its action dialog
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxWidth()) {
        SectionHeader(stringResource(R.string.presets_header))
        Text(stringResource(R.string.presets_helper), style = MaterialTheme.typography.bodySmall, color = Dim)

        NtCard(Modifier.padding(top = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Kicker(stringResource(R.string.presets_slots), color = White)
                Text(stringResource(R.string.presets_counter, slots.count { it != null }),
                    style = MaterialTheme.typography.labelSmall, color = Dim)
            }
            // 12 tiles: 4 rows of 3
            for (row in 0 until 4) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (col in 0 until 3) {
                        val i = row * 3 + col
                        PresetSlotTile(slots[i], i == active, Modifier.weight(1f)) {
                            manageSlot = if (slots[i] != null) i else -1
                            if (slots[i] == null) assignTo = i
                        }
                    }
                }
            }
            // one flat row per filled slot: the always-on action (mockup: grid for scanning, rows for actions)
            slots.forEachIndexed { i, slot ->
                if (slot == null) return@forEachIndexed
                NtRow(onClick = { manageSlot = i }) {
                    presetPreview(slot, 36.dp)
                    MainLabel(presetName(ctx, slot), presetSub(ctx, slot))
                    if (i == active) Text(stringResource(R.string.presets_active),
                        style = MaterialTheme.typography.labelSmall, color = Dim)
                    else TextButton(onClick = {
                        active = i
                        PresetsStore.setActiveIndex(ctx, i)
                        Presets.applyAlwaysOn(ctx, slot)
                        scope.launch { snackbar.showSnackbar(ctx.getString(R.string.presets_set_done)) }
                    }) { Text(stringResource(R.string.presets_set_always_on).uppercase(),
                        style = MaterialTheme.typography.labelSmall, color = SignalRed) }
                }
            }
        }
    }

    if (assignTo >= 0) AssignDesignDialog(ctx, assignTo, onDismiss = { assignTo = -1 }) { designId ->
        PresetsStore.setSlot(ctx, assignTo, PresetSlot(designId))
        slots = PresetsStore.slots(ctx)
        assignTo = -1
    }
    if (manageSlot >= 0) SlotActionsDialog(ctx, manageSlot, slots[manageSlot],
        onDismiss = { manageSlot = -1 },
        onAlwaysOn = {
            active = manageSlot
            PresetsStore.setActiveIndex(ctx, manageSlot)
            slots[manageSlot]?.let { Presets.applyAlwaysOn(ctx, it) }
            manageSlot = -1
        },
        onAssign = { assignTo = manageSlot; manageSlot = -1 },
        onClear = {
            PresetsStore.clearSlot(ctx, manageSlot)
            if (active == manageSlot) { PresetsStore.setActiveIndex(ctx, -1); active = -1 }
            slots = PresetsStore.slots(ctx)
            manageSlot = -1
        })
}

private fun applyLive(ctx: android.content.Context, designId: String, scope: kotlinx.coroutines.CoroutineScope,
                      snackbar: SnackbarHostState) {
    PresetsStore.setActiveIndex(ctx, -1)
    Presets.applyAlwaysOn(ctx, PresetSlot(designId))
    scope.launch { snackbar.showSnackbar(ctx.getString(R.string.presets_set_done)) }
}

/** The live category row's description (sub) and right-side status lines - the old
 *  presets card's per-design strings, reused verbatim for the list rows. */
private fun liveSubRes(id: String): Int = when (id) {
    "calendar" -> R.string.presets_live_calendar_sub
    "battery" -> R.string.presets_live_battery_sub
    else -> R.string.presets_live_clock_sub
}

private fun liveStatusRes(id: String): Int = when (id) {
    "calendar" -> R.string.presets_live_calendar_status
    "battery" -> R.string.presets_live_battery_status
    else -> R.string.presets_live_clock_status
}

/** The slot's frame through its effect stack, as a small round preview (A9 path, never hand-placed dots). */
@Composable
private fun presetPreview(slot: PresetSlot, size: Dp) {
    val d = Designs.byId(slot.designId)
    val frame = remember(slot) { d?.let { Presets.render(it, slot, 0, LocalDateTime.now()) } }
    Box(Modifier.size(size)) { MatrixView(frame, 13, Modifier.fillMaxSize()) }
}

private fun presetName(ctx: android.content.Context, slot: PresetSlot): String = presetDesignName(ctx, slot.designId)

private fun presetDesignName(ctx: android.content.Context, designId: String): String {
    val d = Designs.byId(designId)
    return if (d != null && d.nameRes != 0) ctx.getString(d.nameRes) else designId.removePrefix("custom:")
}

private fun presetSub(ctx: android.content.Context, slot: PresetSlot): String {
    val effects = slot.effectIds.ifEmpty { listOf("-") }.joinToString(" + ")
    val design = if (Designs.byId(slot.designId) != null) "" else ctx.getString(R.string.gallery_section_custom) + " · "
    return (design + effects.uppercase() + " · SPEED " + slot.speed)
}

/** One slot tile: filled = bordered square with preview + name; empty = dashed hairline + '+'. */
@Composable
private fun PresetSlotTile(slot: PresetSlot?, isActive: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val border = when {
        isActive -> Modifier.border(1.dp, SignalRed, CardShape)
        slot != null -> Modifier.border(1.dp, Hairline, CardShape)
        else -> Modifier.border(1.dp, Hairline, CardShape)   // mockup dashes are illustrative; app token hairline
    }
    Column(modifier
        .heightIn(min = 72.dp)
        .then(border)
        .background(if (slot != null) SurfaceHigh else androidx.compose.ui.graphics.Color.Transparent, CardShape)
        .clickable(onClick = onClick)
        .padding(6.dp),
        verticalArrangement = Arrangement.SpaceBetween) {
        if (slot == null) {
            Text("+", style = MaterialTheme.typography.titleLarge, color = Dim)
            Text(stringResource(R.string.presets_empty).uppercase(), style = MaterialTheme.typography.labelSmall, color = Dim)
        } else {
            presetPreview(slot, 32.dp)
            Text(presetName(androidx.compose.ui.platform.LocalContext.current, slot),
                style = MaterialTheme.typography.labelMedium, color = White, maxLines = 1)
            if (isActive) Text(stringResource(R.string.presets_tag_always_on).uppercase(),
                style = MaterialTheme.typography.labelSmall, color = SignalRed)
        }
    }
}

/** LIVE DESIGNS row: dot preview, name + status, optional tag/ring, tap = set as always-on. */
@Composable
private fun LiveDesignRow(d: Design?, ctx: android.content.Context, sub: String, status: String,
                          tag: String? = null, ring: Boolean = false, onSet: () -> Unit) {
    if (d == null) return
    NtRow(onClick = onSet) {
        Box(Modifier.border(1.dp, if (ring) SignalRed else Hairline, CardShape)) { DesignPreview(d, 44.dp) }
        MainLabel(nameOf(d, ctx), sub)
        Column(horizontalAlignment = Alignment.End) {
            Text(status, style = MaterialTheme.typography.labelSmall, color = Dim)
            if (tag != null) Text(tag.uppercase(), style = MaterialTheme.typography.labelSmall, color = Dim)
        }
    }
}

/** Design assignment: every built-in + custom design, into the tapped slot. */
@Composable
private fun AssignDesignDialog(ctx: android.content.Context, slotIndex: Int, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    // wp:b15-achievements: the slot picker hides locked bonus designs too (same rule as the
    // gallery browse list); they appear here only once their counter crossed the threshold
    val designs = remember {
        val locked = com.jero009.openglyph.achievements.Achievements
            .lockedBonusIds(com.jero009.openglyph.data.Settings.achievementCounters(ctx))
        (Designs.all + Designs.customDesigns(ctx)).filter { it.id !in locked }
    }
    // /wp:b15-achievements
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = {},
        title = { Text(stringResource(R.string.presets_assign_title, slotIndex + 1), color = White) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(designs, key = { it.id }) { d ->
                    NtRow(onClick = { onPick(d.id) }) {
                        DesignPreview(d, 36.dp)
                        MainLabel(nameOf(d, ctx), null)
                    }
                }
            }
        })
}

/** Filled-slot actions: set as always-on / re-assign / clear. */
@Composable
private fun SlotActionsDialog(ctx: android.content.Context, slotIndex: Int, slot: PresetSlot?,
                              onDismiss: () -> Unit, onAlwaysOn: () -> Unit, onAssign: () -> Unit, onClear: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = {},
        title = { Text(presetDesignName(ctx, slot?.designId ?: ""), color = White) },
        text = {
            Column {
                TextButton(onClick = onAlwaysOn) { Text(stringResource(R.string.presets_set_always_on).uppercase(), color = SignalRed) }
                TextButton(onClick = onAssign) { Text(stringResource(R.string.presets_assign).uppercase(), color = White) }
                TextButton(onClick = onClear) { Text(stringResource(R.string.presets_clear).uppercase(), color = Dim) }
            }
        })
}
// /wp:b10-presets
