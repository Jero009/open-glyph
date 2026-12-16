package com.jero009.openglyph.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.status.TriggerService
import com.jero009.openglyph.tools.Tool
import com.jero009.openglyph.tools.Tools

/** The TOOLS page (v2.1): every tool with its enable switch; a row opens the tool detail. */
@Composable
fun ToolsScreen(onOpenTool: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().background(Black).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.gallery_section_tools))
            GhostButton(stringResource(R.string.ui_back), onBack)
        }
        PageTitle(stringResource(R.string.gallery_section_tools))
        Spacer(Modifier.height(16.dp))

        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(Tools.all, key = { "t" + it.id }) { t -> ToolRow(t, ctx, onOpenTool) }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ToolRow(tool: Tool, ctx: Context, onOpenTool: (String) -> Unit) {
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
