package com.jero009.openglyph.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.designs.animationDelayMs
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

    val designs = Designs.all.filter { matches(nameOf(it, ctx), q) }
    // charge-pack glyphs are managed on the TOOLS page and hidden here (2.6.1, like volume steps)
    val customsShown = customs.filter { matches(nameOf(it, ctx), q) && !Settings.isChargePackGlyphId(ctx, it.id) }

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

            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (q.isEmpty() && customs.isEmpty()) item(key = "gallery_empty") { GalleryEmptyState(onOpenEditor) }
                if (designs.isNotEmpty() || customsShown.isNotEmpty()) {
                    items(designs, key = { "d" + it.id }) { d -> DesignRow(d, ctx) { onOpenDesign(d.id) } }
                    items(customsShown, key = { it.id }) { d ->
                        DesignRow(d, ctx, onExport = { exportCustom(ctx, d) },
                            onExportMuseum = { exportMuseum(ctx, d) }) { onOpenDesign(d.id) }
                    }
                } else {
                    item { SectionHeader(stringResource(R.string.gallery_no_matches)) }
                }
                if (q.isEmpty()) {
                    item { SectionHeader(stringResource(R.string.gallery_section_widgets)) }
                    item {
                        NtCard { Text(stringResource(R.string.gallery_widgets_note), style = MaterialTheme.typography.bodySmall, color = Dim) }
                    }
                }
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
