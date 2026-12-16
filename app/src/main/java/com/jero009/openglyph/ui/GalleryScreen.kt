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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.designs.animationDelayMs
import com.jero009.openglyph.games.Games
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.status.TriggerService
import com.jero009.openglyph.tools.Tool
import com.jero009.openglyph.tools.Tools
import kotlinx.coroutines.delay
import java.time.LocalDateTime

@Composable
fun GalleryScreen(
    onOpenDesign: (String) -> Unit,
    onOpenTool: (String) -> Unit,
    onOpenGame: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenEditor: () -> Unit,
) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    val q = query.trim()

    val designs = Designs.all.filter { matches(nameOf(it, ctx), q) }
    val customs = Designs.customDesigns(ctx).filter { matches(nameOf(it, ctx), q) }
    val tools = Tools.all.filter { matches(stringResource(it.nameRes), q) }
    val games = Games.all.filter { matches(stringResource(it.nameRes), q) }

    Column(Modifier.fillMaxSize().background(Black).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                PageTitle("OPEN GLYPH")
                Text(stringResource(R.string.gallery_tagline), style = MaterialTheme.typography.bodySmall, color = Dim)
            }
            GhostButton(stringResource(R.string.gallery_draw), onOpenEditor)
            GhostButton(stringResource(R.string.settings_title), onOpenSettings)
        }
        Spacer(Modifier.height(16.dp))

        NtCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                MatrixView(MatrixController.live.value, 13, Modifier.size(104.dp))
                Column {
                    Kicker(stringResource(R.string.gallery_live))
                    Text(MatrixController.lines.lastOrNull() ?: "—",
                        style = MaterialTheme.typography.bodySmall, color = Dim)
                }
            }
        }
        Spacer(Modifier.height(12.dp))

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
            if (designs.isNotEmpty() || customs.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.gallery_section_designs)) }
                items(designs, key = { "d" + it.id }) { d -> DesignRow(d, ctx) { onOpenDesign(d.id) } }
                items(customs, key = { it.id }) { d -> DesignRow(d, ctx) { onOpenDesign(d.id) } }
            }
            if (tools.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.gallery_section_tools)) }
                items(tools, key = { "t" + it.id }) { t -> ToolRow(t, ctx, onOpenTool) }
            }
            if (games.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.gallery_section_games)) }
                items(games, key = { "g" + it.id }) { g ->
                    NtRow(onClick = { onOpenGame(g.id) }) {
                        MainLabel(stringResource(g.nameRes), stringResource(g.summaryRes))
                        Text(">", style = MaterialTheme.typography.labelLarge, color = Dim)
                    }
                }
            }
            if (q.isEmpty()) {
                item { SectionHeader(stringResource(R.string.gallery_section_widgets)) }
                item {
                    NtCard { Text(stringResource(R.string.gallery_widgets_note), style = MaterialTheme.typography.bodySmall, color = Dim) }
                }
            }
            if (designs.isEmpty() && customs.isEmpty() && tools.isEmpty() && games.isEmpty())
                item { SectionHeader(stringResource(R.string.gallery_no_matches)) }
        }
        Spacer(Modifier.height(12.dp))
    }
}

private fun matches(name: String, query: String) = query.isEmpty() || name.contains(query, ignoreCase = true)

fun nameOf(d: Design, ctx: android.content.Context): String =
    if (d.nameRes != 0) ctx.getString(d.nameRes) else d.id.removePrefix("custom:")

/** Round preview: re-renders at the design's own cadence (built-ins 1 fps, animated customs their duration). */
@Composable
fun DesignPreview(design: Design, size: Dp, modifier: Modifier = Modifier) {
    var tick by remember(design.id) { mutableIntStateOf(0) }
    LaunchedEffect(design.id, design.frames, design.frameDurMs) { while (true) { delay(animationDelayMs(design)); tick++ } }
    val frame = remember(tick) { design.render(13, tick, LocalDateTime.now()) }
    Box(modifier.size(size)) { MatrixView(frame, 13, Modifier.fillMaxSize()) }
}

@Composable
private fun DesignRow(d: Design, ctx: android.content.Context, onClick: () -> Unit) {
    NtRow(onClick = onClick) {
        DesignPreview(d, 44.dp)
        MainLabel(nameOf(d, ctx), if (d.summaryRes != 0) stringResource(d.summaryRes) else stringResource(R.string.gallery_section_custom))
        Text(">", style = MaterialTheme.typography.labelLarge, color = Dim)
    }
}

@Composable
private fun ToolRow(tool: Tool, ctx: android.content.Context, onOpenTool: (String) -> Unit) {
    var checked by remember { mutableStateOf(Settings.toolEnabled(ctx, tool.id)) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) {
            checked = true; Settings.setToolEnabled(ctx, tool.id, true); TriggerService.update(ctx)
        }
    }
    NtRow(onClick = { onOpenTool(tool.id) }) {
        MainLabel(stringResource(tool.nameRes), stringResource(tool.summaryRes))
        NtSwitch(checked) { on ->
            if (on && tool.permissions.isNotEmpty()) permLauncher.launch(tool.permissions.toTypedArray())
            else { checked = on; Settings.setToolEnabled(ctx, tool.id, on); TriggerService.update(ctx) }
        }
    }
}
