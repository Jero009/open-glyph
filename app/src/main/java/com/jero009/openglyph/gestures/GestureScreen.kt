package com.jero009.openglyph.gestures

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.actions.ActionPicker
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.status.TriggerService
import com.jero009.openglyph.ui.Black
import com.jero009.openglyph.ui.Dim
import com.jero009.openglyph.ui.GhostButton
import com.jero009.openglyph.ui.Kicker
import com.jero009.openglyph.ui.NtCard
import com.jero009.openglyph.ui.Segmented
import com.jero009.openglyph.ui.SwitchRow

/**
 * WP-B5 UI: the Gesture bindings screen per the approved b5-gestures mockup, hosted on the
 * gestures tool page like B4b hosts AlertsControls (one when-branch in ToolDetailScreen, no
 * route changes). Everything is existing components: master SwitchRow (tool_gestures),
 * sensitivity Segmented + behaviour SwitchRows over GestureStore, one ActionPicker row per
 * GestureEvent (pick persists the B2 action string via GestureStore).
 *
 * Museum parity notes: the ringing-knock behaviour is constant in the engine (one faint knock
 * accepted while a timer rings - KnockFsm.timerRinging), so it ships as a FAINT_KNOCK binding
 * row, not a switch (mockup open question 1, parity option).
 */

// wp:b5ui-gestures
@Composable
fun GestureControls(ctx: Context) {
    GestureStore.migrateSensitivity(ctx)   // audit Task 3: legacy wp:b5_sensitivity -> shake_sensitivity
    var master by remember { mutableStateOf(Settings.gesturesEnabled(ctx)) }
    var sensitivity by remember { mutableStateOf(GestureStore.sensitivityRaw(ctx)) }
    var vibrate by remember { mutableStateOf(GestureStore.vibrate(ctx)) }
    var screenOn by remember { mutableStateOf(GestureStore.withScreenOn(ctx)) }
    // bump to re-read the six bindings after a pick
    var refresh by remember { mutableStateOf(0) }

    // NO own verticalScroll here: the hosting ToolDetailScreen Column already scrolls and a
    // nested scroll container crashes with infinite-height constraints (2.11.1 fix).
    Box(Modifier.fillMaxSize().background(Black)) {
        Column(Modifier.fillMaxSize().padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {

            // Master switch: the real tool key tool_gestures (the D9 keep-alive).
            SwitchRow(stringResource(R.string.gestures_master),
                stringResource(R.string.gestures_master_sub),
                checked = master,
                onChecked = { on ->
                    master = on
                    Settings.setToolEnabled(ctx, "gestures", on)
                    TriggerService.update(ctx)
                })

            // SENSITIVITY
            NtCard {
                Kicker(stringResource(R.string.gestures_sensitivity))
                Segmented(
                    listOf(stringResource(R.string.gestures_firm),
                        stringResource(R.string.gestures_medium),
                        stringResource(R.string.gestures_gentle)),
                    listOf("firm", "medium", "gentle").indexOf(sensitivity).coerceAtLeast(0),
                ) { i ->
                    sensitivity = listOf("firm", "medium", "gentle")[i]
                    GestureStore.setSensitivityRaw(ctx, sensitivity)
                }
            }

            // Behaviour switches
            NtCard {
                SwitchRow(stringResource(R.string.gestures_vibrate),
                    checked = vibrate,
                    onChecked = { vibrate = it; GestureStore.setVibrate(ctx, it) })
                SwitchRow(stringResource(R.string.gestures_screen_on),
                    stringResource(R.string.gestures_screen_on_sub),
                    checked = screenOn,
                    onChecked = { screenOn = it; GestureStore.setWithScreenOn(ctx, it) })
            }

            // BINDINGS: one ActionPicker row per gesture event; onPick persists via GestureStore.
            // Audit Task 4: every event defaults to UNSET; the sheet's "Not bound" entry unbinds.
            Kicker(stringResource(R.string.gestures_bindings), Modifier.padding(start = 4.dp))
            NtCard {
                GestureEvent.entries.forEach { ev ->
                    var binding by remember(ev.key, refresh) { mutableStateOf(GestureStore.binding(ctx, ev)) }
                    ActionPicker(
                        label = gestureLabel(ev),
                        action = binding,
                        noneLabel = stringResource(R.string.gestures_unbound),
                        onClear = {
                            GestureStore.setBinding(ctx, ev, null)
                            binding = GestureStore.binding(ctx, ev)
                            refresh++
                        },
                        onPick = { picked ->
                            GestureStore.setBinding(ctx, ev, picked)
                            binding = GestureStore.binding(ctx, ev)
                            refresh++
                        })
                }
            }

            Text(stringResource(R.string.gestures_helper),
                style = MaterialTheme.typography.bodySmall, color = Dim,
                modifier = Modifier.padding(start = 4.dp))

            GhostButton(stringResource(R.string.gestures_view_log),
                { copyGestureLog(ctx) }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** The per-event row label; FAINT_KNOCK is the ringing single knock (the Museum shake slot). */
@Composable
private fun gestureLabel(ev: GestureEvent): String = when (ev) {
    GestureEvent.DOUBLE_KNOCK -> stringResource(R.string.gesture_double_knock)
    GestureEvent.TRIPLE_KNOCK -> stringResource(R.string.gesture_triple_knock)
    GestureEvent.TILT -> stringResource(R.string.gesture_tilt)
    GestureEvent.PICKUP -> stringResource(R.string.gesture_pickup)
    GestureEvent.FACE_DOWN -> stringResource(R.string.gesture_face_down)
    GestureEvent.FAINT_KNOCK -> stringResource(R.string.gesture_faint_knock)
}

/** A10 debug: copy the gesture CSV (behind the GestureStore.debugCsv toggle) to the clipboard. */
private fun copyGestureLog(ctx: Context) {
    val text = runCatching {
        if (GestureStore.debugCsv(ctx)) GestureLog.csvFile?.takeIf { it.exists() }?.readText() else null
    }.getOrNull().orEmpty()
    if (text.isBlank()) {
        Toast.makeText(ctx, R.string.gestures_log_none, Toast.LENGTH_SHORT).show()
        return
    }
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("gest", text))
    Toast.makeText(ctx, R.string.gestures_log_copied, Toast.LENGTH_SHORT).show()
}
// /wp:b5ui-gestures
