package com.jero009.openglyph.beat

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.lyrics.LyricsStore
import com.jero009.openglyph.status.TriggerService
import com.jero009.openglyph.tools.visualizer.StepAside
import com.jero009.openglyph.ui.Black
import com.jero009.openglyph.ui.Dim
import com.jero009.openglyph.ui.GeistMono
import com.jero009.openglyph.ui.GhostButton
import com.jero009.openglyph.ui.Kicker
import com.jero009.openglyph.ui.MainLabel
import com.jero009.openglyph.ui.NavRow
import com.jero009.openglyph.ui.NtCard
import com.jero009.openglyph.ui.NtRow
import com.jero009.openglyph.ui.NtSwitch
import com.jero009.openglyph.ui.PrimaryButton
import com.jero009.openglyph.ui.Segmented
import com.jero009.openglyph.ui.SignalRed
import com.jero009.openglyph.ui.SliderRow
import com.jero009.openglyph.ui.Surface
import com.jero009.openglyph.ui.SurfaceHigh
import com.jero009.openglyph.ui.SwitchRow
import com.jero009.openglyph.ui.White

// wp:b9-beat
/**
 * WP-B9 BEAT screen (per the approved mockup ~/projects/open-glyph-design/b9-beat/mockup.md):
 * the THEME RULES list (up to 30, each with a switch; tapping a row opens the editor), PAUSE
 * HOLD, beat's OWN low-battery floor (5..100, not the A8 toy floor) and the BEAT SYNC toggle -
 * plus the HOSTED A5 step-aside rows and B8 lyrics folder/toggle, which REUSE the existing
 * Settings/LyricsStore symbols (no reimplementation). Reached from the Beat entry row inside
 * the visualizer tool detail (no new Tools grid tile).
 */
@Composable
fun BeatScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    BackHandler(onBack = onBack)
    var refresh by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<BeatRule?>(null) }

    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.beat_kicker))
            GhostButton(stringResource(R.string.ui_back), onBack)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.beat_title), style = MaterialTheme.typography.headlineMedium, color = White)
            // the visualizer is a live surface: a small red dot rides beside the title
            if (TriggerService.live.value) Spacer(Modifier.size(6.dp).background(SignalRed, CircleShape))
        }

        // ---- theme rules ----
        Kicker(stringResource(R.string.beat_rules_kicker))
        Text(stringResource(R.string.beat_rules_helper), style = MaterialTheme.typography.bodySmall, color = Dim)
        val rules = remember(refresh) { BeatStore.rules(ctx) }
        val glyphs = remember(refresh) { Settings.customGlyphs(ctx) }
        NtCard {
            if (rules.isEmpty()) Text(stringResource(R.string.beat_rules_empty),
                style = MaterialTheme.typography.bodySmall, color = Dim)
            rules.forEach { rule ->
                Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { editing = rule }) {
                        Text(rule.name, style = MaterialTheme.typography.bodyMedium, color = White,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(rule.summary { id -> glyphs.firstOrNull { it.id == id }?.name },
                            style = MaterialTheme.typography.labelSmall, fontFamily = GeistMono, color = Dim,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    var on by remember(rule.id, refresh) { mutableStateOf(rule.enabled) }
                    NtSwitch(checked = on, onCheckedChange = { v ->
                        on = v
                        BeatStore.upsertRule(ctx, rule.copy(enabled = v)); refresh++
                    })
                }
            }
            GhostButton(stringResource(R.string.beat_new_rule), {
                editing = BeatRule(newBeatRuleId(), "",
                    listOf(BeatCondition(BeatKind.APP, "")), BeatTheme(playing = ""))
            }, Modifier.fillMaxWidth())
            Text(stringResource(R.string.beat_rules_cap), style = MaterialTheme.typography.bodySmall, color = Dim)
        }

        // ---- pause hold ----
        Kicker(stringResource(R.string.beat_pause_kicker))
        Text(stringResource(R.string.beat_pause_helper), style = MaterialTheme.typography.bodySmall, color = Dim)
        val holds = BEAT_PAUSE_HOLDS_MS
        var holdSel by remember { mutableStateOf(holds.indexOf(BeatStore.pauseHoldMs(ctx))) }
        Segmented(listOf("OFF", "3 S", "10 S", "30 S", "1 MIN"), holdSel) { i ->
            holdSel = i
            BeatStore.setPauseHoldMs(ctx, holds[i])
        }

        // ---- low battery (beat's own tool-path floor) ----
        Kicker(stringResource(R.string.beat_battery_kicker))
        Text(stringResource(R.string.beat_battery_helper), style = MaterialTheme.typography.bodySmall, color = Dim)
        var floor by remember { mutableIntStateOf(BeatStore.lowBatteryFloor(ctx)) }
        NtCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                MainLabel(stringResource(R.string.beat_battery_floor))
                Text("$floor%", fontFamily = GeistMono, style = MaterialTheme.typography.labelMedium, color = Dim)
            }
            SliderRow(stringResource(R.string.beat_battery_floor), floor.toFloat(),
                BeatStore.LOW_BATTERY_MIN.toFloat()..BeatStore.LOW_BATTERY_MAX.toFloat(),
                steps = BeatStore.LOW_BATTERY_MAX - BeatStore.LOW_BATTERY_MIN - 1,
                valueText = "$floor%") { v ->
                floor = v.toInt(); BeatStore.setLowBatteryFloor(ctx, floor)
            }
            Text("5% / 100%", style = MaterialTheme.typography.labelSmall, color = Dim)
        }

        // ---- beat sync (off by default) ----
        var sync by remember { mutableStateOf(BeatStore.syncEnabled(ctx)) }
        SwitchRow(stringResource(R.string.beat_sync), stringResource(R.string.beat_sync_sub),
            checked = sync, onChecked = { v -> sync = v; BeatStore.setSyncEnabled(ctx, v) })

        // ---- hosted A5: step aside (reuses the existing Settings symbols) ----
        Kicker(stringResource(R.string.beat_stepaside_kicker))
        var saSel by remember { mutableStateOf(StepAside.VALID_STEP_ASIDE_S.indexOf(Settings.visStepAsideS(ctx))) }
        Segmented(StepAside.VALID_STEP_ASIDE_S.map { "$it S" }, saSel) { i ->
            saSel = i
            Settings.setVisStepAsideS(ctx, StepAside.VALID_STEP_ASIDE_S[i])
        }
        var alertsScope by remember { mutableStateOf(Settings.visStepAsideScope(ctx) == StepAside.SCOPE_CALLS_ALERTS) }
        SwitchRow(stringResource(R.string.beat_stepaside_alerts),
            checked = alertsScope, onChecked = { v ->
                alertsScope = v
                Settings.setVisStepAsideScope(ctx, if (v) StepAside.SCOPE_CALLS_ALERTS else StepAside.SCOPE_CALLS)
            })

        // ---- hosted B8: lyrics (reuses the existing LyricsStore symbols) ----
        Kicker(stringResource(R.string.beat_lyrics_kicker))
        var lyricsOn by remember { mutableStateOf(LyricsStore.enabled(ctx)) }
        SwitchRow(stringResource(R.string.beat_lyrics_toggle),
            checked = lyricsOn, onChecked = { v -> lyricsOn = v; LyricsStore.setEnabled(ctx, v) })
        val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.let { LyricsStore.setLrcDir(ctx, it.toString()); refresh++ }
        }
        NavRow(stringResource(R.string.beat_lyrics_folder), LyricsStore.lrcDir(ctx).ifEmpty { null },
            onClick = { folderPicker.launch(null) })
    }

    editing?.let { rule ->
        BeatRuleEditor(ctx, rule) { editing = null; refresh++ }
    }
}

/** A fresh rule id (timestamp-based; never contains a codec separator). */
internal fun newBeatRuleId(): String = "r" + System.currentTimeMillis().toString(36)

private fun designNameOf(id: String, glyphs: List<CustomGlyph>): String? =
    id.takeIf { it.isNotEmpty() }?.let { ref -> glyphs.firstOrNull { it.id == ref }?.name ?: "Deleted" }

// ---- rule / theme editor ----

/**
 * Full-page rule editor (b3 precedent): rule name, CONDITION rows (Kind + Match ONLY - the
 * integrator decision; OR within a kind = comma-separated Match values, AND across kinds;
 * add-condition ghost pill), THEME design pickers per state (Playing required; live-linked
 * glyph ids - the editor stores the ref, never a copy), SPEED ticks, on-the-beat pulse,
 * SAVE / DELETE.
 */
@Composable
fun BeatRuleEditor(ctx: Context, initial: BeatRule, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var name by remember { mutableStateOf(initial.name) }
    var conditions by remember { mutableStateOf(initial.conditions) }
    var playing by remember { mutableStateOf(initial.theme.playing) }
    var paused by remember { mutableStateOf(initial.theme.paused) }
    var nothing by remember { mutableStateOf(initial.theme.nothing) }
    var speed by remember { mutableIntStateOf(initial.theme.speed) }
    var pulse by remember { mutableStateOf(initial.theme.pulse) }
    val glyphs = remember { Settings.visibleCustomGlyphs(ctx) }
    var picking by remember { mutableStateOf<String?>(null) } // "kind:i" | "match:i" | "design:state"

    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.beat_editor_kicker))
            GhostButton(stringResource(R.string.ui_back), onClose)
            if (TriggerService.live.value) Kicker(stringResource(R.string.beat_live_tag), color = SignalRed)
        }
        Text(stringResource(R.string.beat_editor_title).uppercase(),
            style = MaterialTheme.typography.headlineMedium, color = White)

        // rule name
        Kicker(stringResource(R.string.beat_rule_kicker))
        OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = White, unfocusedTextColor = White, cursorColor = White))

        // condition rows (Kind + Match only)
        Kicker(stringResource(R.string.beat_condition_kicker))
        Text(stringResource(R.string.beat_condition_helper), style = MaterialTheme.typography.bodySmall, color = Dim)
        NtCard {
            conditions.forEachIndexed { i, c ->
                NtRow(onClick = { picking = "kind:$i" }) {
                    MainLabel(stringResource(R.string.beat_condition_kind), c.kind)
                }
                NtRow(onClick = { picking = "match:$i" }) {
                    MainLabel(stringResource(R.string.beat_condition_match),
                        c.match.ifEmpty { stringResource(R.string.beat_condition_match_empty) })
                }
            }
            GhostButton(stringResource(R.string.beat_condition_add), {
                val used = conditions.map { it.kind }.toSet()
                val kind = BeatKind.ALL.firstOrNull { it !in used } ?: BeatKind.APP
                conditions = conditions + BeatCondition(kind, "")
            }, Modifier.fillMaxWidth())
        }

        // theme designs per state (live-linked refs)
        Kicker(stringResource(R.string.beat_theme_kicker))
        Text(stringResource(R.string.beat_theme_helper), style = MaterialTheme.typography.bodySmall, color = Dim)
        NtCard {
            ThemeStateRow(stringResource(R.string.beat_state_playing), true, designNameOf(playing, glyphs)) { picking = "design:playing" }
            ThemeStateRow(stringResource(R.string.beat_state_paused), false, designNameOf(paused, glyphs)) { picking = "design:paused" }
            ThemeStateRow(stringResource(R.string.beat_state_nothing), false, designNameOf(nothing, glyphs)) { picking = "design:nothing" }
        }

        // speed
        Kicker(stringResource(R.string.beat_speed))
        Segmented((1..5).map { it.toString() }, speed - 1) { speed = it + 1 }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Kicker(stringResource(R.string.beat_speed_slow))
            Kicker(stringResource(R.string.beat_speed_fast))
        }
        SwitchRow(stringResource(R.string.beat_pulse), stringResource(R.string.beat_pulse_sub),
            checked = pulse, onChecked = { pulse = it })

        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(stringResource(R.string.beat_save), {
                val conds = conditions.filter { it.match.isNotBlank() }
                if (conds.isNotEmpty() && playing.isNotBlank()) {
                    BeatStore.upsertRule(ctx, initial.copy(
                        name = name.ifBlank { conds.first().match },
                        conditions = conds,
                        theme = BeatTheme(playing.trim(), paused.trim(), nothing.trim(), speed, pulse)))
                }
                onClose()
            }, Modifier.weight(1f))
            GhostButton(stringResource(R.string.beat_delete), {
                BeatStore.deleteRule(ctx, initial.id)
                onClose()
            }, Modifier.weight(1f))
        }
    }

    // pickers (not designed in the mockup: plain dialogs)
    picking?.let { what ->
        when {
            what.startsWith("kind:") -> {
                val i = what.removePrefix("kind:").toInt()
                ListDialog(stringResource(R.string.beat_condition_kind), BeatKind.ALL,
                    selected = conditions.getOrNull(i)?.kind) { picked ->
                    conditions = conditions.mapIndexed { j, c -> if (j == i) c.copy(kind = picked) else c }
                    picking = null
                }
            }
            what.startsWith("match:") -> {
                val i = what.removePrefix("match:").toInt()
                var match by remember(what) { mutableStateOf(conditions.getOrNull(i)?.match ?: "") }
                AlertDialog(onDismissRequest = { picking = null },
                    title = { Text(stringResource(R.string.beat_condition_match), color = White) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.beat_match_helper),
                                style = MaterialTheme.typography.bodySmall, color = Dim)
                            OutlinedTextField(value = match, onValueChange = { match = it }, singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = White, unfocusedTextColor = White, cursorColor = White))
                        }
                    },
                    confirmButton = { TextButton(onClick = {
                        conditions = conditions.mapIndexed { j, c -> if (j == i) c.copy(match = match) else c }
                        picking = null
                    }) { Text(stringResource(R.string.beat_save), color = White) } },
                    containerColor = Surface)
            }
            else -> {
                val state = what.removePrefix("design:")
                val current = when (state) { "playing" -> playing; "paused" -> paused; else -> nothing }
                val options = glyphs.map { it.name }
                ListDialog(stringResource(R.string.beat_pick_design), options,
                    selected = options.getOrNull(options.indexOf(designNameOf(current, glyphs)))) { picked ->
                    val id = glyphs.firstOrNull { it.name == picked }?.id ?: ""
                    when (state) { "playing" -> playing = id; "paused" -> paused = id; else -> nothing = id }
                    picking = null
                }
            }
        }
    }
}

@Composable
private fun ThemeStateRow(state: String, required: Boolean, design: String?, onClick: () -> Unit) {
    NtRow(onClick = onClick) {
        MainLabel(if (required) state + " - REQUIRED" else state,
            design ?: stringResource(R.string.beat_design_none))
        Kicker(">", color = Dim)
    }
}

@Composable
private fun ListDialog(title: String, options: List<String>, selected: String?, onPick: (String) -> Unit) {
    AlertDialog(onDismissRequest = { onPick(selected ?: "") },
        title = { Text(title, color = White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                options.forEach { opt ->
                    NtRow(onClick = { onPick(opt) },
                        modifier = Modifier.background(if (opt == selected) SurfaceHigh else Surface, RoundedCornerShape(8.dp))) {
                        MainLabel(opt)
                        if (opt == selected) Kicker("*", color = White)
                    }
                }
            }
        },
        confirmButton = {},
        containerColor = Surface)
}
// /wp:b9-beat
