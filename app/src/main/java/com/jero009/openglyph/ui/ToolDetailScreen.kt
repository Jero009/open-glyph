package com.jero009.openglyph.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.media.projection.MediaProjectionManager
import android.media.session.MediaSessionManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.data.TriggerMode
import com.jero009.openglyph.data.VolumeStyle
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.status.StatusTools
import com.jero009.openglyph.status.TriggerIcons
import com.jero009.openglyph.status.TriggerService
import com.jero009.openglyph.status.STEPS_VOLUME_STYLE
import com.jero009.openglyph.status.customStyleKey
import com.jero009.openglyph.tools.Tool
import com.jero009.openglyph.tools.Tools
import com.jero009.openglyph.tools.downloads.DownloadListenerService
import com.jero009.openglyph.tools.pomodoro.PomodoroService
import com.jero009.openglyph.tools.visualizer.VisualizerService
import com.jero009.openglyph.tools.visualizer.playingPackage
import kotlin.math.roundToInt

@Composable
fun ToolDetailScreen(id: String, onOpenDesign: (String) -> Unit, onOpenEditor: (String) -> Unit,
                     onOpenChargePacks: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val tool = remember(id) { Tools.byId(id)!! }
    var enabled by remember(id) { mutableStateOf(Settings.toolEnabled(ctx, id)) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) {
            enabled = true; Settings.setToolEnabled(ctx, id, true); TriggerService.update(ctx)
        }
    }
    fun setEnabled(on: Boolean) {
        enabled = on; Settings.setToolEnabled(ctx, id, on); TriggerService.update(ctx)
        // v2.3.4 default no-mic: enabling the visualizer starts the dance right away - no
        // capture consent needed, the run follows the media session synthetically.
        if (on && id == "visualizer" && Settings.musicNoMic(ctx)) VisualizerService.startSynthetic(ctx)
    }

    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.tool_kicker))
            GhostButton(stringResource(R.string.ui_back), onBack)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(tool.nameRes), style = MaterialTheme.typography.headlineMedium, color = White,
                modifier = Modifier.weight(1f))
            if (TriggerService.live.value) RunningTag()
        }
        Text(stringResource(tool.summaryRes), style = MaterialTheme.typography.bodyMedium, color = Dim)

        SwitchRow(stringResource(R.string.ui_enabled),
            checked = enabled,
            onChecked = { on ->
                if (on && tool.permissions.isNotEmpty()) permLauncher.launch(tool.permissions.toTypedArray())
                else setEnabled(on)
            })

        when (id) {
            StatusTools.TRIGGERS -> TriggersControls(ctx, onOpenEditor)
            StatusTools.VOLUME -> VolumeControls(ctx, onOpenEditor)
            StatusTools.BATTERY -> BatteryControls(ctx, onOpenChargePacks)
            "downloads" -> DownloadsControls(ctx)
            "alerts" -> com.jero009.openglyph.alerts.AlertsControls(ctx) // wp:b4b-alerts-ui
            "gestures" -> com.jero009.openglyph.gestures.GestureControls(ctx) // wp:b5ui-gestures
            "rules" -> com.jero009.openglyph.rules.RulesControls(ctx) // wp:b3ui-rules
            // wp:b6m2-text
            "text" -> com.jero009.openglyph.text.TextControls(ctx)
            // /wp:b6m2-text
            "visualizer" -> VisualizerControls(ctx, onOpenEditor)
            "pomodoro" -> PomodoroControls(ctx)
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ---- triggers ----

/** Live tag next to the tool title: a 6 dp accent dot + RUNNING kicker while the service is up. */
@Composable
private fun RunningTag() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(6.dp).background(SurfaceAccent, CircleShape))
        Text(stringResource(R.string.ui_running).uppercase(),
            style = MaterialTheme.typography.labelSmall, color = Dim)
    }
}

@Composable
private fun TriggersControls(ctx: Context, onOpenEditor: (String) -> Unit) {
    var expanded by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    SectionHeader(stringResource(R.string.tool_triggers))
    TriggerIcons.ids.forEach { tid ->
        val open = expanded == tid
        val mode = if (tid == "torch") TriggerMode.HOLD else Settings.triggerMode(ctx, tid)
        val icon = Settings.triggerIcon(ctx, tid)
        // wp:a2-charging: charging's row subtitle knows the third mode
        val modeLabel = if (tid == "charging") when (Settings.chargingModeRaw(ctx)) {
            "HOLD" -> stringResource(R.string.tool_mode_hold)
            "UNTIL_UNPLUG" -> stringResource(R.string.tool_mode_until)
            else -> stringResource(R.string.tool_mode_flash)
        } else stringResource(if (mode == TriggerMode.FLASH) R.string.tool_mode_flash else R.string.tool_mode_hold)
        NtRow(onClick = { expanded = if (open) null else tid }) {
            MatrixView(TriggerIcons.resolve(ctx, tid), 13, Modifier.size(32.dp))
            MainLabel(triggerName(tid),
                modeLabel
                + " · "
                + (if (icon == TriggerIcons.AUTO) stringResource(R.string.tool_icon_auto)
                   else Settings.customGlyphs(ctx).firstOrNull { it.id == icon }?.name ?: stringResource(R.string.tool_icon_auto)))
            Kicker(if (open) "-" else "+", color = White)
        }
        if (open) TriggerControls(ctx, tid, onOpenEditor, onChanged = { refresh++ })
    }
}

@Composable
private fun triggerName(tid: String): String = when (tid) {
    "torch" -> stringResource(R.string.trigger_torch)
    "dnd" -> stringResource(R.string.trigger_dnd)
    "ringer" -> stringResource(R.string.trigger_ringer)
    "wifi" -> stringResource(R.string.trigger_wifi)
    "bluetooth" -> stringResource(R.string.trigger_bluetooth)
    "hotspot" -> stringResource(R.string.trigger_hotspot)
    "airplane" -> stringResource(R.string.trigger_airplane)
    "data" -> stringResource(R.string.trigger_data)
    "battery_low" -> stringResource(R.string.trigger_battery_low)
    "alarm" -> stringResource(R.string.trigger_alarm)
    // wp:a3-triggers
    "unlock" -> stringResource(R.string.trigger_unlock)
    "lock" -> stringResource(R.string.trigger_lock)
    "camera" -> stringResource(R.string.trigger_camera)
    "incall" -> stringResource(R.string.trigger_incall)
    "shake" -> stringResource(R.string.trigger_shake)
    // /wp:a3-triggers
    else -> stringResource(R.string.trigger_charging)
}

@Composable
private fun TriggerControls(ctx: Context, tid: String, onOpenEditor: (String) -> Unit, onChanged: () -> Unit) {
    val customs = Settings.visibleCustomGlyphs(ctx)
    var pickerOpen by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(Settings.triggerMode(ctx, tid)) }
    var icon by remember { mutableStateOf(Settings.triggerIcon(ctx, tid)) }
    var invert by remember { mutableStateOf(Settings.triggerInvert(ctx, tid)) }

    NtCard {
        // torch is always a hold in v2.0.1: no FLASH/HOLD picker for it
        if (tid != "torch") {
            Kicker(stringResource(R.string.tool_mode))
            if (tid == "charging") {
                // wp:a2-charging: three modes for charging (FLASH counts each plug-in,
                // HOLD re-holds, UNTIL_UNPLUG holds the glyph until the cable comes out)
                var rawMode by remember { mutableStateOf(Settings.chargingModeRaw(ctx)) }
                Segmented(listOf(
                    stringResource(R.string.tool_mode_flash),
                    stringResource(R.string.tool_mode_hold),
                    stringResource(R.string.tool_mode_until),
                ), when (rawMode) { "HOLD" -> 1; "UNTIL_UNPLUG" -> 2; else -> 0 }) { i ->
                    rawMode = listOf("FLASH", "HOLD", "UNTIL_UNPLUG")[i]
                    Settings.setChargingModeRaw(ctx, rawMode); onChanged()
                }
                var ring by remember { mutableStateOf(Settings.chargingRing(ctx)) }
                SwitchRow(stringResource(R.string.charging_ring),
                    stringResource(R.string.charging_ring_hint),
                    checked = ring, onChecked = { ring = it; Settings.setChargingRing(ctx, it) })
            } else {
                Segmented(listOf(stringResource(R.string.tool_mode_flash), stringResource(R.string.tool_mode_hold)),
                    if (mode == TriggerMode.FLASH) 0 else 1) { i ->
                    mode = if (i == 0) TriggerMode.FLASH else TriggerMode.HOLD
                    Settings.setTriggerMode(ctx, tid, mode); onChanged()
                }
            }
        }
        NtRow(onClick = { pickerOpen = true }) {
            MainLabel(stringResource(R.string.tool_icon))
            Text(if (icon == TriggerIcons.AUTO) stringResource(R.string.tool_icon_auto)
                 else customs.firstOrNull { it.id == icon }?.name ?: stringResource(R.string.tool_icon_auto),
                style = MaterialTheme.typography.labelMedium, color = White)
        }
        SwitchRow(stringResource(R.string.tool_invert),
            checked = invert, onChecked = { invert = it; Settings.setTriggerInvert(ctx, tid, it) })
    }
    if (pickerOpen) IconPicker(ctx, tid, customs, onOpenEditor,
        onPick = { picked -> icon = picked; Settings.setTriggerIcon(ctx, tid, picked); onChanged() },
        onClose = { pickerOpen = false })
}

/** Icon picker: the built-in icon (reset), every saved custom glyph, and DRAW NEW. */
@Composable
private fun IconPicker(ctx: Context, tid: String, customs: List<com.jero009.openglyph.data.CustomGlyph>,
                       onOpenEditor: (String) -> Unit, onPick: (String) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.tool_icon), color = White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                NtRow(onClick = { onPick(TriggerIcons.AUTO); onClose() }) {
                    MatrixView(TriggerIcons.frame(tid), 13, Modifier.size(32.dp))
                    MainLabel(stringResource(R.string.tool_icon_auto), stringResource(R.string.tool_icon_reset))
                }
                customs.forEach { g ->
                    NtRow(onClick = { onPick(g.id); onClose() }) {
                        MatrixView(g.frame, 13, Modifier.size(32.dp))
                        MainLabel(g.name)
                    }
                }
                NtRow(onClick = { onOpenEditor("new"); onClose() }) {
                    MainLabel(stringResource(R.string.settings_draw_new))
                    Kicker("+", color = White)
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.settings_cancel), color = Dim) } },
        containerColor = com.jero009.openglyph.ui.Surface,
    )
}

// ---- volume ----

/** Charging pack pointer + wattage toggle inside the BATTERY tool: the pack editor lives on the
 *  Tools page; the wattage readout has its own switch (v2.6). */
@Composable
private fun BatteryControls(ctx: Context, onOpenChargePacks: () -> Unit) {
    NtCard {
        var wattage by remember { mutableStateOf(Settings.wattageEnabled(ctx)) }
        SwitchRow(stringResource(R.string.tool_battery_wattage),
            checked = wattage,
            onChecked = { on -> wattage = on; Settings.setWattageEnabled(ctx, on) })
        Text(stringResource(R.string.tool_battery_wattage_sub),
            style = MaterialTheme.typography.bodySmall, color = Dim)
        // v2.6.1: the plug-in moment belongs to the pack by default, but it is switchable
        var plugFlash by remember { mutableStateOf(Settings.plugFlashEnabled(ctx)) }
        SwitchRow(stringResource(R.string.tool_battery_plugflash),
            checked = plugFlash,
            onChecked = { on -> plugFlash = on; Settings.setPlugFlashEnabled(ctx, on) })
        Text(stringResource(R.string.tool_battery_plugflash_sub),
            style = MaterialTheme.typography.bodySmall, color = Dim)
    }
    NtCard {
        NtRow(onClick = onOpenChargePacks) {
            MainLabel(stringResource(R.string.charge_packs_title),
                stringResource(R.string.charge_pack_link_sub))
            Kicker(">", color = White)
        }
    }
}

@Composable
private fun VolumeControls(ctx: Context, onOpenEditor: (String) -> Unit) {
    var style by remember { mutableStateOf(Settings.volumeStyleRaw(ctx)) }
    var seconds by remember { mutableIntStateOf(Settings.volumeSeconds(ctx)) }
    var stepsOpen by remember { mutableStateOf(false) }
    val customs = remember { Settings.visibleCustomGlyphs(ctx) }
    SectionHeader(stringResource(R.string.tool_volume))
    NtCard {
        Kicker(stringResource(R.string.tool_style))
        // BAR / RING / NUM / STEPS (v2.0.2): four compact pills; STEPS renders the step icon pack
        val pills = listOf("BAR", "RING", "NUM", "STEPS")
        val selected = when (style) { "BAR" -> 0; "RING" -> 1; "NUMBER" -> 2; STEPS_VOLUME_STYLE -> 3; else -> -1 }
        Segmented(pills, selected) { i ->
            style = if (i == 3) STEPS_VOLUME_STYLE else VolumeStyle.entries[i].name
            Settings.setVolumeStyle(ctx, style)
        }
        // v2.1 packs: the chips row manages packs; the STEP ICONS picker below edits the active pack
        Kicker(stringResource(R.string.pack_kicker))
        PackChipsRow(ctx)
        Kicker(stringResource(R.string.tool_custom_styles))
        if (customs.isEmpty()) Text(stringResource(R.string.tool_custom_styles_empty),
            style = MaterialTheme.typography.bodySmall, color = Dim)
        customs.forEach { g ->
            val selected = style == customStyleKey(g.id)
            NtRow(onClick = { style = customStyleKey(g.id); Settings.setVolumeStyle(ctx, style) },
                modifier = Modifier.background(if (selected) SurfaceHigh else Color.Transparent, RoundedCornerShape(8.dp))) {
                MatrixView(g.frame, 13, Modifier.size(32.dp))
                MainLabel(g.name)
                if (selected) Kicker("●", color = White)
            }
        }
        NtRow(onClick = { style = VolumeStyle.BAR.name; Settings.setVolumeStyle(ctx, style) }) {
            MainLabel(stringResource(R.string.tool_icon_auto), stringResource(R.string.tool_icon_reset))
        }
        SliderRow(stringResource(R.string.ui_show_for), seconds.toFloat(), 1f..10f, steps = 8,
            valueText = stringResource(R.string.tool_seconds, seconds)) {
            seconds = it.roundToInt(); Settings.setVolumeSeconds(ctx, seconds)
        }
        // wp:a4-volhold
        // 2 s hold after the LAST volume event (Museum 16.6); OFF keeps the show-for window only.
        // The selection lives in remember-ed state updated INSIDE the callback - reading the
        // saved Settings value into a plain val compiles but the pills never move.
        var holdOn by remember { mutableStateOf(Settings.volumeHoldMs(ctx) != 0) }
        Kicker(stringResource(R.string.tool_volume_hold))
        Segmented(listOf(stringResource(R.string.rules_off), stringResource(R.string.tool_volume_hold_2s)),
            if (holdOn) 1 else 0) { i ->
            holdOn = i == 1
            Settings.setVolumeHoldMs(ctx, if (i == 1) 2000 else 0)
        }
        Text(stringResource(R.string.tool_volume_hold_sub), style = MaterialTheme.typography.bodySmall, color = Dim)
        // /wp:a4-volhold
        NtRow(onClick = { stepsOpen = true }) {
            MainLabel(stringResource(R.string.tool_step_icons), stringResource(R.string.tool_step_icons_hint))
            Kicker("+", color = White)
        }
        Text(stringResource(R.string.tool_volume_note), style = MaterialTheme.typography.bodySmall, color = Dim)
        GhostButton(stringResource(R.string.tool_open_sound_settings), {
            runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)) }
        }, Modifier.fillMaxWidth())
    }
    if (stepsOpen) StepIconsPicker(ctx, onOpenEditor) { stepsOpen = false }
}

/** STEP ICONS: one row per volume bucket (0..160 step 10) of the ACTIVE pack. Preview comes from the
 *  active pack; a row opens the editor at "step:<bucket>" (saving overwrites that bucket), reset
 *  clears the pack slot. */
@Composable
private fun StepIconsPicker(ctx: Context, onOpenEditor: (String) -> Unit, onClose: () -> Unit) {
    var refresh by remember { mutableIntStateOf(0) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.tool_step_icons), color = White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.tool_step_icons_hint),
                    style = MaterialTheme.typography.bodySmall, color = Dim)
                (0..160 step 10).forEach { bucket ->
                    StepIconRow(ctx, bucket, refresh, onOpenEditor = { onOpenEditor(it); onClose() },
                        onReset = { Settings.clearStepIcon(ctx, bucket); refresh++ })
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.settings_cancel).uppercase(), color = Dim) } },
        containerColor = com.jero009.openglyph.ui.Surface,
    )
}

// ---- downloads ----

@Composable
private fun DownloadsControls(ctx: Context) {
    var style by remember { mutableStateOf(Settings.downloadStyle(ctx)) }
    SectionHeader(stringResource(R.string.tool_downloads))
    NtCard {
        Kicker(stringResource(R.string.tool_style))
        val options = listOf("RING", "FILL", "BAR", "NUMBER")
        Segmented(options, options.indexOf(style.name)) { i ->
            style = VolumeStyle.valueOf(options[i])
            Settings.setDownloadStyle(ctx, style)
        }
    }
}

// ---- visualizer ----

/** App label from the package manager; falls back to the raw package name. */
private fun appLabel(ctx: Context, pkg: String): String = runCatching {
    ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault(pkg)

@Composable
private fun VisualizerControls(ctx: Context, onOpenEditor: (String) -> Unit) {
    val styles = listOf("bars", "eq", "pulse", "radial", "wave")
    var style by remember { mutableStateOf(Settings.visualizerStyle(ctx)) }
    var include by remember { mutableStateOf(Settings.musicIncludeApps(ctx)) }
    var noMic by remember { mutableStateOf(Settings.musicNoMic(ctx)) }
    var sessions by remember { mutableStateOf(emptyList<Pair<String, Int>>()) }
    // re-read per recomposition: returning from the editor refreshes the glyph picker
    val customs = Settings.visibleCustomGlyphs(ctx)
    SectionHeader(stringResource(R.string.tool_visualizer))
    NtCard {
        Kicker(stringResource(R.string.tool_style))
        // custom:<glyphId> selects no built-in pill; the glyph rows below carry the selection dot
        Segmented(styles.map { it.uppercase() }, styles.indexOf(style)) { i ->
            style = styles[i]
            Settings.setVisualizerStyle(ctx, style)
        }
        // v2.3.1 no-mic mode (v2.3.4 default): never capture, follow the media session synthetically
        SwitchRow(stringResource(R.string.media_visualizer_no_mic), checked = noMic, onChecked = { on ->
            noMic = on
            Settings.setMusicNoMic(ctx, on)
            // back to no-mic: restart as a specialUse run so a mic run re-declares its type
            // and the recorder is released
            if (on && Settings.toolEnabled(ctx, "visualizer")) VisualizerService.startSynthetic(ctx)
        })
        if (noMic) Text(stringResource(R.string.media_visualizer_no_mic_hint),
            style = MaterialTheme.typography.bodySmall, color = Dim)
        Kicker(stringResource(R.string.media_visualizer_custom_glyphs))
        if (customs.isEmpty()) Text(stringResource(R.string.media_visualizer_custom_empty),
            style = MaterialTheme.typography.bodySmall, color = Dim)
        customs.forEach { g ->
            val selected = style == customStyleKey(g.id)
            NtRow(onClick = { style = customStyleKey(g.id); Settings.setVisualizerStyle(ctx, style) },
                modifier = Modifier.background(if (selected) SurfaceHigh else Color.Transparent, RoundedCornerShape(8.dp))) {
                MatrixView(g.frame, 13, Modifier.size(32.dp))
                MainLabel(g.name, stringResource(R.string.media_visualizer_custom_hint))
                if (selected) Kicker("●", color = White)
            }
        }
        NtRow(onClick = { onOpenEditor("new") }) {
            MainLabel(stringResource(R.string.settings_draw_new))
            Kicker("+", color = White)
        }
        // wp:b9-beat
        // WP-B9: the Beat entry row INSIDE the visualizer tool branch (no new Tools grid tile);
        // opens the full-page BeatScreen (rules, pause hold, beat's own battery floor, beat
        // sync, hosted A5 step-aside + B8 lyrics rows).
        var beatOpen by remember { mutableStateOf(false) }
        NtRow(onClick = { beatOpen = true }) {
            MainLabel(stringResource(R.string.media_visualizer_beat),
                stringResource(R.string.media_visualizer_beat_sub))
            Kicker(">", color = White)
        }
        if (beatOpen) com.jero009.openglyph.beat.BeatScreen(onBack = { beatOpen = false })
        // /wp:b9-beat
        // app awareness: what is playing right now, and which apps may drive the visualizer
        val listenerOn = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
        LaunchedEffect(listenerOn) {
            while (true) {
                sessions = runCatching {
                    val msm = ctx.getSystemService(MediaSessionManager::class.java)
                    msm?.getActiveSessions(ComponentName(ctx, DownloadListenerService::class.java))
                        ?.map { it.packageName to (it.playbackState?.state ?: 0) } ?: emptyList()
                }.getOrDefault(emptyList())
                kotlinx.coroutines.delay(1000)
            }
        }
        Kicker(stringResource(R.string.media_visualizer_playing))
        val playing = playingPackage(sessions)
        Text(playing?.let { pkg -> "${appLabel(ctx, pkg)} · $pkg" }
            ?: if (listenerOn) stringResource(R.string.media_visualizer_playing_none)
               else "No access - grant notification access below to detect the playing app",
            style = MaterialTheme.typography.bodySmall, color = if (playing != null) White else Dim)
        Kicker(stringResource(R.string.media_visualizer_include))
        NtRow(onClick = { include = emptySet(); Settings.setMusicIncludeApps(ctx, include) },
            modifier = Modifier.background(if (include.isEmpty()) SurfaceHigh else Color.Transparent, RoundedCornerShape(8.dp))) {
            MainLabel(stringResource(R.string.media_visualizer_all_apps))
            if (include.isEmpty()) Kicker("●", color = White)
        }
        val candidates = (sessions.map { it.first } +
            com.jero009.openglyph.tools.visualizer.mediaAppCandidates(ctx.packageManager, ctx.packageName).map { it.first } +
            include).distinct()
        candidates.forEach { pkg ->
            val on = pkg in include
            NtRow(onClick = { include = if (on) include - pkg else include + pkg; Settings.setMusicIncludeApps(ctx, include) },
                modifier = Modifier.background(if (on) SurfaceHigh else Color.Transparent, RoundedCornerShape(8.dp))) {
                MainLabel(appLabel(ctx, pkg), pkg)
                if (on) Kicker("●", color = White)
            }
        }
        if (!listenerOn) GhostButton(stringResource(R.string.media_visualizer_listener_settings), {
            runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(4.dp))
        if (noMic) {
            // v2.3.4 default: the dance is already running with any playing app (enable the
            // tool or tap Start without capture); the mic stays optional for real audio.
            Text("Runs automatically while any app is playing · the microphone is optional for real audio precision",
                style = MaterialTheme.typography.bodySmall, color = Dim)
            GhostButton(stringResource(R.string.media_visualizer_start_synth), {
                VisualizerService.startSynthetic(ctx)
            }, Modifier.fillMaxWidth())
            // mic opt-in (v2.3.4): one tap requests RECORD_AUDIO, stores the mic choice and
            // restarts the run with the microphone FGS type
            val micOptIn = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                if (granted) {
                    noMic = false
                    Settings.setMusicNoMic(ctx, false)
                    VisualizerService.startMic(ctx)
                }
            }
            GhostButton(stringResource(R.string.tool_visualizer_mic), {
                micOptIn.launch(android.Manifest.permission.RECORD_AUDIO)
            }, Modifier.fillMaxWidth())
        } else {
            val capture = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
                if (res.resultCode == Activity.RESULT_OK && res.data != null) {
                    VisualizerService.start(ctx, res.resultCode, res.data!!)
                }
            }
            PrimaryButton(stringResource(R.string.tool_visualizer_start), {
                runCatching {
                    val mpm = ctx.getSystemService(MediaProjectionManager::class.java)!!
                    capture.launch(mpm.createScreenCaptureIntent())
                }
            }, Modifier.fillMaxWidth())
            val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                if (granted) VisualizerService.startMic(ctx)
            }
            GhostButton(stringResource(R.string.tool_visualizer_mic), {
                mic.launch(android.Manifest.permission.RECORD_AUDIO)
            }, Modifier.fillMaxWidth())
        }
    }
}

// ---- pomodoro ----

@Composable
private fun PomodoroControls(ctx: Context) {
    var work by remember { mutableIntStateOf(Settings.pomodoroWork(ctx)) }
    var brk by remember { mutableIntStateOf(Settings.pomodoroBreak(ctx)) }
    var sound by remember { mutableIntStateOf(Settings.pomodoroSound(ctx)) }
    var running by remember { mutableStateOf(false) }
    var phaseWork by remember { mutableStateOf(true) }
    var remaining by remember { mutableIntStateOf(work * 60) }

    LaunchedEffect(running) {
        while (running) {
            kotlinx.coroutines.delay(1000)
            if (remaining > 1) remaining--
            else { phaseWork = !phaseWork; remaining = (if (phaseWork) work else brk) * 60 }
        }
    }

    SectionHeader(stringResource(R.string.tool_pomodoro))
    NtCard {
        SliderRow(stringResource(R.string.tool_pomodoro_work), work.toFloat(), 5f..90f, steps = 16,
            valueText = stringResource(R.string.tool_minutes, work)) {
            work = it.roundToInt(); Settings.setPomodoro(ctx, work, brk)
        }
        SliderRow(stringResource(R.string.tool_pomodoro_break), brk.toFloat(), 1f..30f, steps = 28,
            valueText = stringResource(R.string.tool_minutes, brk)) {
            brk = it.roundToInt(); Settings.setPomodoro(ctx, work, brk)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kicker(stringResource(R.string.tool_sound), Modifier.weight(1f))
            GhostButton(stringResource(R.string.tool_sound_preview), { previewSound(ctx, sound) })
        }
        Segmented((1..7).map { it.toString() }, sound - 1) { sound = it + 1; Settings.setPomodoroSound(ctx, it + 1) }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kicker(stringResource(if (phaseWork) R.string.tool_pomodoro_phase_work else R.string.tool_pomodoro_phase_break))
            Spacer(Modifier.weight(1f))
            Text("%d:%02d".format(remaining / 60, remaining % 60),
                fontFamily = GeistMono, fontSize = 40.sp, fontWeight = FontWeight.Medium, color = White)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(
                stringResource(if (running) R.string.tool_pomodoro_pause else R.string.tool_pomodoro_start),
                {
                    running = !running
                    if (running) PomodoroService.start(ctx) else PomodoroService.pause(ctx)
                }, Modifier.weight(1f))
            GhostButton(stringResource(R.string.tool_pomodoro_reset), {
                running = false; phaseWork = true; remaining = work * 60
                PomodoroService.reset(ctx)
            }, Modifier.weight(1f))
        }
    }
}

private fun previewSound(ctx: Context, n: Int) = runCatching {
    val resId = ctx.resources.getIdentifier("sound$n", "raw", ctx.packageName)
    if (resId != 0) {
        val p = MediaPlayer.create(ctx, resId) ?: return@runCatching
        p.setOnCompletionListener { it.release() }
        p.start()
    } else {
        val tones = intArrayOf(
            ToneGenerator.TONE_PROP_BEEP, ToneGenerator.TONE_PROP_BEEP2, ToneGenerator.TONE_CDMA_PIP,
            ToneGenerator.TONE_SUP_CONFIRM, ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD,
            ToneGenerator.TONE_SUP_ERROR, ToneGenerator.TONE_PROP_ACK)
        val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
        tg.startTone(tones[(n - 1) % tones.size], 300)
        Handler(Looper.getMainLooper()).postDelayed({ tg.release() }, 500)
    }
}

