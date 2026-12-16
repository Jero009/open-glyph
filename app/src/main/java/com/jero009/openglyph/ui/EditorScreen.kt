package com.jero009.openglyph.ui

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.cleared
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.matrix.inverted
import com.jero009.openglyph.matrix.toggled

/** v2 matrix editor: draw a 13x13 glyph, save it as an always-on DESIGN or as an ICON. */
@Composable
fun EditorScreen(glyphId: String?, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefill = remember(glyphId) {
        glyphId?.let { id -> Settings.customGlyphs(ctx).firstOrNull { it.id == id } }
    }
    var grid by remember(glyphId) { mutableStateOf(prefill?.frame?.copyOf() ?: cleared()) }
    var name by remember(glyphId) { mutableStateOf(prefill?.name ?: "") }
    var undo by remember(glyphId) { mutableStateOf<Frame?>(null) }
    var saveOpen by remember { mutableStateOf(false) }

    fun mutate(next: Frame) { undo = grid; grid = next }
    fun save() {
        Settings.addCustomGlyph(ctx, name.trim().ifEmpty { "glyph" }, grid)
        Toast.makeText(ctx, R.string.ui_saved, Toast.LENGTH_SHORT).show()
        onBack()
    }

    Column(Modifier.fillMaxSize().background(Black).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.editor_kicker))
            GhostButton(stringResource(R.string.ui_back), onBack)
        }
        Text(stringResource(R.string.editor_hint), style = MaterialTheme.typography.bodySmall, color = Dim)

        EditorGrid(grid, Modifier.fillMaxWidth().aspectRatio(1f)) { x, y -> mutate(toggled(grid, 13, x, y)) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton(stringResource(R.string.editor_clear), { mutate(cleared()) }, Modifier.weight(1f))
            GhostButton(stringResource(R.string.tool_invert), { mutate(inverted(grid)) }, Modifier.weight(1f))
            GhostButton(stringResource(R.string.editor_undo), {
                undo?.let { grid = it; undo = null }
            }, Modifier.weight(1f))
        }
        PrimaryButton(stringResource(R.string.settings_save), { saveOpen = true }, Modifier.fillMaxWidth())
    }

    if (saveOpen) AlertDialog(
        onDismissRequest = { saveOpen = false },
        title = { Text(stringResource(R.string.editor_save_as), color = White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MatrixView(grid, 13, Modifier.height(80.dp).fillMaxWidth())
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.settings_name_hint), color = Dim) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = White, unfocusedTextColor = White, cursorColor = White,
                        focusedBorderColor = Dim, unfocusedBorderColor = Hairline))
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { saveOpen = false; save() }) {
                    Text(stringResource(R.string.editor_save_design).uppercase(), color = White)
                }
                TextButton(onClick = { saveOpen = false; save() }) {
                    Text(stringResource(R.string.editor_save_icon).uppercase(), color = White)
                }
            }
        },
        dismissButton = { TextButton(onClick = { saveOpen = false }) { Text(stringResource(R.string.settings_cancel).uppercase(), color = Dim) } },
        containerColor = Surface,
    )
}

/** Tappable round mirror of the grid: taps toggle 0 <-> 255, dots outside the circle are disabled. */
@Composable
private fun EditorGrid(grid: Frame, modifier: Modifier = Modifier, onToggle: (Int, Int) -> Unit) {
    val toggle by rememberUpdatedState(onToggle)
    Canvas(modifier.pointerInput(Unit) {
        detectTapGestures { off ->
            val cell = minOf(size.width, size.height) / 13f
            val x = (off.x / cell).toInt(); val y = (off.y / cell).toInt()
            if (x in 0 until 13 && y in 0 until 13) toggle(x, y)
        }
    }) {
        val cell = size.minDimension / 13f
        for (y in 0 until 13) for (x in 0 until 13) {
            val on = inCircle(13, x, y) && (grid.getOrNull(y * 13 + x) ?: 0) > 0
            drawCircle(
                color = Color.White,
                radius = cell * 0.42f,
                center = Offset(x * cell + cell / 2, y * cell + cell / 2),
                alpha = when {
                    on -> 1f
                    inCircle(13, x, y) -> 0.14f
                    else -> 0.06f              // disabled: outside the round window
                },
            )
        }
    }
}
