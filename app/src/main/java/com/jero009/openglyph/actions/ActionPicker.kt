package com.jero009.openglyph.actions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.ui.Dim
import com.jero009.openglyph.ui.GeistMono
import com.jero009.openglyph.ui.Hairline
import com.jero009.openglyph.ui.Kicker
import com.jero009.openglyph.ui.MainLabel
import com.jero009.openglyph.ui.NtRow
import com.jero009.openglyph.ui.PillShape
import com.jero009.openglyph.ui.Surface
import com.jero009.openglyph.ui.White

/**
 * WP-B2 UI: reusable action picker — a NavRow-shaped closed row plus the ACTION bottom
 * sheet with the grouped action list and per-type inline params, per the approved
 * b2-picker mockup. Produces the same storage strings Actions.kt parses.
 * No wiring into screens here (B3/B5/B10/B11 do that).
 */

/** Closed row state: host label, current action value in mono dim, trailing chevron.
 *  [noneLabel] overrides the "None" text for unset values (gestures uses "Not bound"). */
@Composable
fun ActionPickerRow(label: String, action: String?, modifier: Modifier = Modifier, noneLabel: String? = null, onClick: () -> Unit) {
    val parsed = Actions.parse(action)
    NtRow(modifier, onClick = onClick) {
        MainLabel(label)
        Text(
            if (parsed == null) noneLabel ?: stringResource(R.string.action_none) else actionLabel(parsed),
            style = MaterialTheme.typography.labelMedium,
            fontFamily = GeistMono,
            color = Dim,
        )
        Text(">", style = MaterialTheme.typography.labelLarge, color = Dim)
    }
}

/** Display label for any action, including the parameterised types. */
@Composable
fun actionLabel(action: Action): String = when (action) {
    Action.TorchOn -> stringResource(R.string.action_torch_on)
    Action.TorchOff -> stringResource(R.string.action_torch_off)
    Action.TorchToggle -> stringResource(R.string.action_torch)
    Action.DndOn -> stringResource(R.string.action_dnd_on)
    Action.DndOff -> stringResource(R.string.action_dnd_off)
    Action.DndToggle -> stringResource(R.string.action_dnd_toggle)
    Action.RingerCycle -> stringResource(R.string.action_ringer_cycle)
    Action.RingerNormal -> stringResource(R.string.action_ringer_normal)
    Action.RingerVibrate -> stringResource(R.string.action_ringer_vibrate)
    Action.RingerSilent -> stringResource(R.string.action_ringer_silent)
    Action.VolumeUp -> stringResource(R.string.action_volume_up)
    Action.VolumeDown -> stringResource(R.string.action_volume_down)
    Action.MediaToggle -> stringResource(R.string.action_media_toggle)
    Action.MediaNext -> stringResource(R.string.action_media_next)
    Action.BeatStart -> stringResource(R.string.action_beat_start)
    Action.BeatStop -> stringResource(R.string.action_beat_stop)
    is Action.App -> stringResource(R.string.action_app)
    is Action.Link -> stringResource(R.string.action_link)
    is Action.Timer -> stringResource(R.string.action_timer_value, action.seconds)
    is Action.Design -> stringResource(R.string.action_design_value, action.name)
}

/** Self-contained picker: row + sheet; calls back with the chosen storage string.
 *  [onClear] (audit Task 4) prepends a "Not bound" variant row that unsets the binding. */
@Composable
fun ActionPicker(label: String, action: String?, modifier: Modifier = Modifier, noneLabel: String? = null, onClear: (() -> Unit)? = null, onPick: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    ActionPickerRow(label, action, modifier, noneLabel) { open = true }
    if (open) ActionPickerSheet(
        visible = true,
        selected = Actions.parse(action),
        onClear = onClear?.let { clear -> { clear(); open = false } },
        onPick = { onPick(Actions.serialize(it)); open = false },
        onDismiss = { open = false },
    )
}

/**
 * The ACTION bottom sheet: ~70% height, #1A1A1A surface, 24 dp top radius, drag handle,
 * kicker ACTION + close X, flat hairline dividers, grouped list, inline params.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionPickerSheet(
    visible: Boolean,
    selected: Action?,
    modifier: Modifier = Modifier,
    onPick: (Action) -> Unit = {},
    onDismiss: () -> Unit = {},
    onClear: (() -> Unit)? = null,
) {
    if (!visible) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Surface,
        scrimColor = Color.Black.copy(alpha = 0.6f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = { SheetDragHandle() },
        modifier = modifier,
    ) {
        Column(
            Modifier.fillMaxHeight(0.7f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // Kicker ACTION + close X.
            NtRow(Modifier.padding(top = 4.dp)) {
                Kicker(stringResource(R.string.action_sheet_kicker))
                Text("✕", style = MaterialTheme.typography.titleMedium, color = Dim,
                    modifier = Modifier.clickable(onClick = onDismiss))
            }
            var lastGroup: String? = null
            // audit Task 4: the explicit "Not bound" entry unsets the binding
            if (onClear != null) {
                val cleared = selected == null
                VariantRow(stringResource(R.string.gestures_unbound), cleared) { onClear() }
            }
            ActionPickerSpec.fixedActions.forEach { (group, action) ->
                if (group != lastGroup) {
                    GroupKicker(
                        stringResource(
                            when (group) {
                                "torch" -> R.string.action_group_torch
                                "dnd" -> R.string.action_group_dnd
                                "ringer" -> R.string.action_group_ringer
                                "volume" -> R.string.action_group_volume
                                else -> R.string.action_group_media
                            }
                        ),
                        Modifier.padding(top = if (lastGroup == null) 0.dp else 18.dp),
                    )
                    lastGroup = group
                }
                VariantRow(actionLabel(action), action == selected) { onPick(action) }
            }
            InlineParams(selected, onPick)
            Box(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SheetDragHandle() {
    Box(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp), Alignment.Center) {
        Box(Modifier.size(width = 40.dp, height = 4.dp).background(Dim, PillShape))
    }
}

@Composable
private fun GroupKicker(text: String, modifier: Modifier = Modifier) =
    Kicker(text, modifier.padding(bottom = 6.dp))

/** Flat list row; the selected variant renders as the inverted white pill. */
@Composable
private fun VariantRow(label: String, selected: Boolean, onClick: () -> Unit) =
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) White else Color.Transparent, PillShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            color = if (selected) Color.Black else White,
            modifier = Modifier.weight(1f),
        )
        if (selected) Text("✓", style = MaterialTheme.typography.titleMedium, color = Color.Black)
    }

/** Ungrouped parameterised tail: Open app / Open link / Matrix timer / Design. */
@Composable
private fun InlineParams(selected: Action?, onPick: (Action) -> Unit) {
    var appPkg by remember(selected) { mutableStateOf((selected as? Action.App)?.pkg ?: "") }
    var linkUrl by remember(selected) { mutableStateOf((selected as? Action.Link)?.url ?: "https://") }
    var designName by remember(selected) { mutableStateOf((selected as? Action.Design)?.name ?: "") }
    var timerS by remember(selected) {
        mutableStateOf((selected as? Action.Timer)?.seconds?.coerceIn(
            ActionPickerSpec.TIMER_STEP_MIN_S, ActionPickerSpec.TIMER_STEP_MAX_S)
            ?: 15)
    }

    GroupKicker(stringResource(R.string.action_group_params), Modifier.padding(top = 24.dp))

    ParamNav(stringResource(R.string.action_app), appPkg.ifBlank { null }) {
        if (appPkg.isNotBlank()) onPick(Action.App(appPkg.trim()))
    }
    OutlinedTextField(
        value = appPkg, onValueChange = { appPkg = it },
        placeholder = { Text(stringResource(R.string.action_app_hint), color = Dim, style = MaterialTheme.typography.bodyMedium) },
        singleLine = true, textStyle = MaterialTheme.typography.labelMedium.copy(fontFamily = GeistMono, color = White),
        shape = PillShape, modifier = Modifier.fillMaxWidth(),
        colors = HairlineField,
    )

    ParamNav(stringResource(R.string.action_link), linkUrl.takeIf { Actions.parse("link:$it") != null }) {
        if (Actions.parse("link:$linkUrl") != null) onPick(Action.Link(linkUrl.trim()))
    }
    OutlinedTextField(
        value = linkUrl, onValueChange = { linkUrl = it },
        placeholder = { Text(stringResource(R.string.action_link_hint), color = Dim, style = MaterialTheme.typography.bodyMedium) },
        singleLine = true, textStyle = MaterialTheme.typography.labelMedium.copy(fontFamily = GeistMono, color = White),
        shape = PillShape, modifier = Modifier.fillMaxWidth(),
        colors = HairlineField,
    )

    // Matrix timer: inline stepper − value +, Geist Mono, ±5 s, clamp 5..120.
    NtRow(onClick = { onPick(Action.Timer(timerS)) }) {
        MainLabel(stringResource(R.string.action_timer))
        StepButton("−") { timerS = ActionPickerSpec.stepTimer(timerS, -ActionPickerSpec.TIMER_STEP_S) }
        Text("$timerS s", style = MaterialTheme.typography.labelLarge, fontFamily = GeistMono, color = White)
        StepButton("+") { timerS = ActionPickerSpec.stepTimer(timerS, ActionPickerSpec.TIMER_STEP_S) }
    }

    ParamNav(stringResource(R.string.action_design), designName.ifBlank { null }) {
        if (designName.isNotBlank()) onPick(Action.Design(designName.trim()))
    }
    OutlinedTextField(
        value = designName, onValueChange = { designName = it },
        placeholder = { Text(stringResource(R.string.action_design_hint), color = Dim, style = MaterialTheme.typography.bodyMedium) },
        singleLine = true, textStyle = MaterialTheme.typography.labelMedium.copy(fontFamily = GeistMono, color = White),
        shape = PillShape, modifier = Modifier.fillMaxWidth(),
        colors = HairlineField,
    )
}

/** Parameterised nav row: label + current param value (mono dim) + tap to commit. */
@Composable
private fun ParamNav(label: String, value: String?, onClick: () -> Unit) =
    NtRow(onClick = onClick) {
        MainLabel(label)
        Text(value ?: "—", style = MaterialTheme.typography.labelMedium, fontFamily = GeistMono, color = Dim)
        Text(">", style = MaterialTheme.typography.labelLarge, color = Dim)
    }

/** 32 dp hairline circle stepper button (− / +). */
@Composable
private fun RowScope.StepButton(glyph: String, onClick: () -> Unit) =
    Box(
        Modifier.size(32.dp).background(Color.Transparent, PillShape)
            .clickable(onClick = onClick),
        Alignment.Center,
    ) {
        Text(glyph, style = MaterialTheme.typography.titleMedium, color = Dim)
        Box(Modifier.size(32.dp).border(1.dp, Hairline, PillShape))
    }

private val HairlineField @Composable get() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Hairline, unfocusedBorderColor = Hairline, disabledBorderColor = Hairline,
    focusedTextColor = White, unfocusedTextColor = White, cursorColor = White,
)

// Review note: the private @Preview host was dropped — ui-tooling isn't on this
// module's compile classpath; review via the b2-picker mockup PNGs instead.
