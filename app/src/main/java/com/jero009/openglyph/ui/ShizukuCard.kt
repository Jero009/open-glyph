package com.jero009.openglyph.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Arrangement
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.shizuku.ShizukuTool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Shizuku/Shevery card on the SETTINGS page: status + permission + a glyph-settings dump into
 *  a copyable dialog. Nothing's Charging meter keeps re-enabling itself; the dump carries its
 *  setting key back for the kill switch (next version). */
@Composable
fun ShizukuCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by ShizukuTool.state
    var dumpOpen by remember { mutableStateOf(false) }
    var dumpText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    NtCard {
        Kicker(stringResource(R.string.shizuku_kicker), color = White)
        val status = when {
            !st.binderAlive -> stringResource(R.string.shizuku_not_running)
            !st.permitted -> stringResource(R.string.shizuku_needs_permission)
            else -> stringResource(R.string.shizuku_ready)
        }
        Text(status, style = MaterialTheme.typography.bodySmall, color = Dim)
        if (st.binderAlive && !st.permitted) {
            GhostButton(stringResource(R.string.shizuku_grant), { ShizukuTool.requestPermission() },
                Modifier.fillMaxWidth())
        }
        if (st.permitted) {
            var pin by remember { mutableStateOf(Settings.chargingMeterPin(ctx)) }
            SwitchRow(stringResource(R.string.shizuku_pin_meter),
                sub = stringResource(R.string.shizuku_pin_meter_sub),
                checked = pin,
                onChecked = { on ->
                    pin = on
                    Settings.setChargingMeterPin(ctx, on)
                    busy = true
                    scope.launch(Dispatchers.IO) {
                        val out = if (on) ShizukuTool.pinChargingAnimationsOff()
                        else ShizukuTool.restoreChargingAnimations()
                        MatrixController.log("charging meter pin " +
                            (if (on) "ON" else "OFF (restored to enabled)") + ": ${out?.takeLast(40) ?: "shizuku unreachable"}")
                        busy = false
                    }
                })
            GhostButton(stringResource(R.string.shizuku_dump), {
                busy = true
                scope.launch(Dispatchers.IO) {
                    val dump = ShizukuTool.settingsDump()
                    val filtered = ShizukuTool.filterGlyphSettings(dump.orEmpty())
                    dumpText = if (filtered.isEmpty()) ctx.getString(R.string.shizuku_dump_empty)
                    else filtered.joinToString("\n")
                    MatrixController.log("shizuku dump: ${filtered.size} glyph-related lines")
                    busy = false
                    dumpOpen = true
                }
            }, Modifier.fillMaxWidth(), enabled = !busy)
        } else {
            Text(stringResource(R.string.shizuku_hint),
                style = MaterialTheme.typography.bodySmall, color = Dim)
        }
    }
    if (dumpOpen) AlertDialog(
        onDismissRequest = { dumpOpen = false },
        title = { Text(stringResource(R.string.shizuku_dump_title), color = White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(dumpText, style = MaterialTheme.typography.bodySmall, color = White)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("glyph settings", dumpText))
                dumpOpen = false
            }) { Text(stringResource(R.string.shizuku_copy).uppercase(), color = White) }
        },
        dismissButton = {
            TextButton(onClick = { dumpOpen = false }) { Text(stringResource(R.string.settings_cancel).uppercase(), color = Dim) }
        },
        containerColor = Surface,
    )
}
