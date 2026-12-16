package com.jero009.openglyph.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import com.jero009.openglyph.tools.Tool
import com.jero009.openglyph.tools.Tools
import kotlin.math.roundToInt

@Composable
fun ToolDetailScreen(id: String, onOpenDesign: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val tool = remember(id) { Tools.byId(id)!! }
    var enabled by remember(id) { mutableStateOf(Settings.toolEnabled(ctx, id)) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        enabled = true; Settings.setToolEnabled(ctx, id, true); TriggerService.update(ctx)
    }
    fun setEnabled(on: Boolean) { enabled = on; Settings.setToolEnabled(ctx, id, on); TriggerService.update(ctx) }

    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.tool_kicker))
            GhostButton(stringResource(R.string.ui_back), onBack)
        }
        Text(stringResource(tool.nameRes), style = MaterialTheme.typography.headlineMedium, color = White)
        Text(stringResource(tool.summaryRes), style = MaterialTheme.typography.bodyMedium, color = Dim)

        SwitchRow(stringResource(R.string.ui_enabled),
            checked = enabled,
            onChecked = { on ->
                if (on && tool.permissions.isNotEmpty()) permLauncher.launch(tool.permissions.toTypedArray())
                else setEnabled(on)
            })

        when (id) {
            StatusTools.TRIGGERS -> TriggersControls(ctx)
            StatusTools.VOLUME -> VolumeControls(ctx)
            "downloads" -> DownloadsControls(ctx)
            "visualizer" -> VisualizerControls(ctx)
            "pomodoro" -> PomodoroControls(ctx)
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ---- triggers ----

@Composable
private fun TriggersControls(ctx: Context) {
    var expanded by remember { mutableStateOf<String?>(null) }
    SectionHeader(stringResource(R.string.tool_triggers))
    TriggerIcons.ids.forEach { tid ->
        val open = expanded == tid
        val mode = Settings.triggerMode(ctx, tid)
        val icon = Settings.triggerIcon(ctx, tid)
        NtRow(onClick = { expanded = if (open) null else tid }) {
            MatrixView(TriggerIcons.frame(tid), 13, Modifier.size(32.dp))
            MainLabel(triggerName(tid),
                stringResource(if (mode == TriggerMode.FLASH) R.string.tool_mode_flash else R.string.tool_mode_hold)
                + " · "
                + (if (icon == "auto") stringResource(R.string.tool_icon_auto)
                   else Settings.customGlyphs(ctx).firstOrNull { it.id == icon }?.name ?: stringResource(R.string.tool_icon_auto)))
            Kicker(if (open) "-" else "+", color = White)
        }
        if (open) TriggerControls(ctx, tid)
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
    else -> stringResource(R.string.trigger_charging)
}

@Composable
private fun TriggerControls(ctx: Context, tid: String) {
    val customs = Settings.customGlyphs(ctx)
    var pickerOpen by remember { mutableStateOf(false) }
    val mode = Settings.triggerMode(ctx, tid)
    val icon = Settings.triggerIcon(ctx, tid)

    NtCard {
        Kicker(stringResource(R.string.tool_mode))
        Segmented(listOf(stringResource(R.string.tool_mode_flash), stringResource(R.string.tool_mode_hold)),
            if (mode == TriggerMode.FLASH) 0 else 1) { i ->
            Settings.setTriggerMode(ctx, tid, if (i == 0) TriggerMode.FLASH else TriggerMode.HOLD)
        }
        NtRow(onClick = { pickerOpen = true }) {
            MainLabel(stringResource(R.string.tool_icon))
            Text(if (icon == "auto") stringResource(R.string.tool_icon_auto)
                 else customs.firstOrNull { it.id == icon }?.name ?: stringResource(R.string.tool_icon_auto),
                style = MaterialTheme.typography.labelMedium, color = White)
        }
        SwitchRow(stringResource(R.string.tool_invert),
            checked = Settings.triggerInvert(ctx, tid), onChecked = { Settings.setTriggerInvert(ctx, tid, it) })
    }
    if (pickerOpen) IconPicker(ctx, tid, customs) { pickerOpen = false }
}

@Composable
private fun IconPicker(ctx: Context, tid: String, customs: List<com.jero009.openglyph.data.CustomGlyph>, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.tool_icon), color = White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { Settings.setTriggerIcon(ctx, tid, "auto"); onClose() }) {
                    Text(stringResource(R.string.tool_icon_auto), color = White)
                }
                customs.forEach { g ->
                    TextButton(onClick = { Settings.setTriggerIcon(ctx, tid, g.id); onClose() }) {
                        Text(g.name, color = White)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.settings_cancel), color = Dim) } },
        containerColor = com.jero009.openglyph.ui.Surface,
    )
}

// ---- volume ----

@Composable
private fun VolumeControls(ctx: Context) {
    val style = Settings.volumeStyle(ctx)
    val seconds = Settings.volumeSeconds(ctx)
    SectionHeader(stringResource(R.string.tool_volume))
    NtCard {
        Kicker(stringResource(R.string.tool_style))
        Segmented(listOf("BAR", "RING", "NUMBER"), style.ordinal.coerceAtMost(2)) { i ->
            Settings.setVolumeStyle(ctx, VolumeStyle.entries[i])
        }
        SliderRow(stringResource(R.string.ui_show_for), seconds.toFloat(), 1f..5f, steps = 3,
            valueText = stringResource(R.string.tool_seconds, seconds)) {
            Settings.setVolumeSeconds(ctx, it.roundToInt())
        }
        Text(stringResource(R.string.tool_volume_note), style = MaterialTheme.typography.bodySmall, color = Dim)
        GhostButton(stringResource(R.string.tool_open_sound_settings), {
            runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)) }
        }, Modifier.fillMaxWidth())
    }
}

// ---- downloads ----

@Composable
private fun DownloadsControls(ctx: Context) {
    val style = Settings.downloadStyle(ctx)
    SectionHeader(stringResource(R.string.tool_downloads))
    NtCard {
        Kicker(stringResource(R.string.tool_style))
        val options = listOf("RING", "FILL", "BAR", "NUMBER")
        Segmented(options, options.indexOf(style.name)) { i ->
            Settings.setDownloadStyle(ctx, VolumeStyle.valueOf(options[i]))
        }
    }
}

// ---- visualizer ----

@Composable
private fun VisualizerControls(ctx: Context) {
    val styles = listOf("bars", "eq", "pulse", "radial", "wave")
    val style = Settings.visualizerStyle(ctx)
    SectionHeader(stringResource(R.string.tool_visualizer))
    NtCard {
        Kicker(stringResource(R.string.tool_style))
        Segmented(styles.map { it.uppercase() }, styles.indexOf(style).coerceAtLeast(0)) { i ->
            Settings.setVisualizerStyle(ctx, styles[i])
        }
        Spacer(Modifier.height(4.dp))
        val capture = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            if (res.resultCode == Activity.RESULT_OK && res.data != null)
                if (!VisualizerBridge.start(ctx, res.resultCode, res.data!!))
                    Toast.makeText(ctx, R.string.ui_unavailable, Toast.LENGTH_SHORT).show()
        }
        PrimaryButton(stringResource(R.string.tool_visualizer_start), {
            runCatching {
                val mpm = ctx.getSystemService(MediaProjectionManager::class.java)!!
                capture.launch(mpm.createScreenCaptureIntent())
            }
        }, Modifier.fillMaxWidth())
        val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && !VisualizerBridge.startMic(ctx))
                Toast.makeText(ctx, R.string.ui_unavailable, Toast.LENGTH_SHORT).show()
        }
        GhostButton(stringResource(R.string.tool_visualizer_mic), {
            mic.launch(android.Manifest.permission.RECORD_AUDIO)
        }, Modifier.fillMaxWidth())
    }
}

/** The VisualizerService ships with the media work package; reached by name until it merges. */
object VisualizerBridge {
    fun start(ctx: Context, resultCode: Int, data: Intent): Boolean = runCatching {
        Class.forName("com.jero009.openglyph.tools.visualizer.VisualizerService")
            .getMethod("start", Context::class.java, Int::class.javaPrimitiveType, Intent::class.java)
            .invoke(null, ctx, resultCode, data)
        true
    }.getOrDefault(false)

    fun startMic(ctx: Context): Boolean = runCatching {
        Class.forName("com.jero009.openglyph.tools.visualizer.VisualizerService")
            .getMethod("startMic", Context::class.java).invoke(null, ctx)
        true
    }.getOrDefault(false)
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
            GhostButton(stringResource(R.string.tool_sound_preview), { previewSound(sound) })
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
                    if (running) PomodoroBridge.call(ctx, "start") else PomodoroBridge.call(ctx, "pause")
                }, Modifier.weight(1f))
            GhostButton(stringResource(R.string.tool_pomodoro_reset), {
                running = false; phaseWork = true; remaining = work * 60
                PomodoroBridge.call(ctx, "reset")
            }, Modifier.weight(1f))
        }
    }
}

private fun previewSound(n: Int) = runCatching {
    val tones = intArrayOf(
        ToneGenerator.TONE_PROP_BEEP, ToneGenerator.TONE_PROP_BEEP2, ToneGenerator.TONE_CDMA_PIP,
        ToneGenerator.TONE_SUP_CONFIRM, ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD,
        ToneGenerator.TONE_SUP_ERROR, ToneGenerator.TONE_PROP_ACK)
    val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
    tg.startTone(tones[(n - 1) % tones.size], 300)
    Handler(Looper.getMainLooper()).postDelayed({ tg.release() }, 500)
}

/** PomodoroService ships with the media work package; reached by name until it merges. */
object PomodoroBridge {
    fun call(ctx: Context, method: String): Boolean = runCatching {
        Class.forName("com.jero009.openglyph.tools.pomodoro.PomodoroService")
            .getMethod(method, Context::class.java).invoke(null, ctx)
        true
    }.getOrDefault(false)
}
