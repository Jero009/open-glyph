package com.jero009.openglyph.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jero009.openglyph.R
import com.jero009.openglyph.automation.Automation
import com.jero009.openglyph.automation.AutomationEvents
import com.jero009.openglyph.data.BackupData
import com.jero009.openglyph.data.BackupPack
import com.jero009.openglyph.data.BackupParseResult
import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.data.GLYPH_TYPE_DESIGN
import com.jero009.openglyph.data.GlyphDoc
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.data.backupToJson
import com.jero009.openglyph.data.glyphDocOf
import com.jero009.openglyph.data.parseBackupJson
import com.jero009.openglyph.data.sanitizeFileName
import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.import.PngImport
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.matrix.hexOf
import com.jero009.openglyph.status.TriggerService
import java.time.LocalDateTime
import kotlin.math.roundToInt

// The battery-exemption request is the documented way to let a background-service app start
// foreground services from the background (Nothing OS blocks the restart otherwise); the
// store-policy concern behind the lint check does not apply to a GitHub-released tool whose
// core function is rendering in the background.
@android.annotation.SuppressLint("BatteryLife")
@Composable
fun SettingsScreen(onOpenDesign: (String) -> Unit, onOpenTool: (String) -> Unit,
                  onOpenEditor: (String) -> Unit, onOpenAchievements: () -> Unit = {}) {
    val ctx = LocalContext.current
    var customs by remember { mutableStateOf(Settings.visibleCustomGlyphs(ctx)) }
    var pending by remember { mutableStateOf<Frame?>(null) }
    var name by remember { mutableStateOf("") }
    var backup by remember { mutableStateOf<BackupData?>(null) }

    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.settings_title))
            Text("OPEN GLYPH", style = MaterialTheme.typography.labelLarge, color = Dim)
        }
        PageTitle(stringResource(R.string.settings_title))

        SectionHeader(stringResource(R.string.settings_title))
        val aod = Designs.resolve(ctx, Settings.aodDesignId(ctx)) ?: Designs.all.first()
        NavRow(stringResource(R.string.settings_aod_glyph),
            value = if (aod.nameRes != 0) stringResource(aod.nameRes) else aod.id.removePrefix("custom:"),
            onClick = { onOpenDesign(Settings.aodDesignId(ctx)) })
        NavRow(stringResource(R.string.settings_volume), onClick = { onOpenTool("volume") })
        NavRow(stringResource(R.string.settings_pomodoro), onClick = { onOpenTool("pomodoro") })
        // wp:b15-achievements: the achievements entry row (local counters + bonus designs)
        NavRow(stringResource(R.string.ach_entry), sub = stringResource(R.string.ach_entry_sub),
            onClick = onOpenAchievements)
        // /wp:b15-achievements
        NightScheduleCard(ctx)
        AutomationCard(ctx)

        // Nothing OS stops idle background apps and can block their sticky restarts unless the
        // app is exempted. Battery exemption is Android's documented exemption for background
        // service starts (one tap on the system dialog); autostart is Nothing's own switch on
        // the app page. Re-read on every resume so the card updates after the dialog.
        var resumes by remember { mutableIntStateOf(0) }
        val owner = LocalLifecycleOwner.current
        DisposableEffect(owner) {
            val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) resumes++ }
            owner.lifecycle.addObserver(obs)
            onDispose { owner.lifecycle.removeObserver(obs) }
        }
        val unrestricted = remember(resumes) {
            ctx.getSystemService(android.os.PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(ctx.packageName) == true
        }
        NtCard {
            Kicker(stringResource(R.string.settings_restart_title), color = White)
            Text(stringResource(R.string.settings_restart_hint),
                style = MaterialTheme.typography.bodySmall, color = Dim)
            Text(stringResource(if (unrestricted) R.string.settings_restart_battery_unrestricted
                else R.string.settings_restart_battery_optimized),
                style = MaterialTheme.typography.labelMedium, color = if (unrestricted) SurfaceAccent else Dim)
            if (!unrestricted) GhostButton(stringResource(R.string.settings_restart_battery), {
                runCatching {
                    ctx.startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.fromParts("package", ctx.packageName, null)))
                }
            }, Modifier.fillMaxWidth())
            GhostButton(stringResource(R.string.settings_restart_open), {
                runCatching {
                    ctx.startActivity(Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", ctx.packageName, null)))
                }
            }, Modifier.fillMaxWidth())
        }

        SectionHeader(stringResource(R.string.settings_custom_glyphs))
        NtCard {
            val import = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                if (uri != null) {
                    val f = PngImport.fromUri(ctx, uri)
                    if (f == null) Toast.makeText(ctx, R.string.ui_import_failed, Toast.LENGTH_SHORT).show()
                    else { name = ""; pending = f }
                }
            }
            PrimaryButton(stringResource(R.string.settings_import_png), { import.launch("image/*") }, Modifier.fillMaxWidth())
            GhostButton(stringResource(R.string.settings_draw_new), { onOpenEditor("new") }, Modifier.fillMaxWidth())
            if (customs.isEmpty())
                Text(stringResource(R.string.settings_no_custom), style = MaterialTheme.typography.bodySmall, color = Dim)
            customs.forEach { g ->
                NtRow {
                    MatrixView(g.frame, 13, Modifier.padding(vertical = 4.dp).height(36.dp))
                    MainLabel(g.name)
                    TextButton(onClick = { onOpenEditor(g.id) }) {
                        Text(stringResource(R.string.settings_edit).uppercase(), color = White)
                    }
                    TextButton(onClick = {
                        Settings.deleteCustomGlyph(ctx, g.id)
                        customs = Settings.visibleCustomGlyphs(ctx)
                    }) { Text(stringResource(R.string.settings_delete).uppercase(), color = SignalRed) }
                }
            }
        }

        ShizukuCard()

        SectionHeader(stringResource(R.string.settings_backup))
        NtCard {
            val importBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    val text = runCatching {
                        ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { com.jero009.openglyph.data.readTextCapped(it) }
                    }.getOrNull()
                    when (val r = text?.let(::parseBackupJson) ?: BackupParseResult.Malformed) {
                        is BackupParseResult.Ok -> backup = r.data
                        BackupParseResult.TooNew -> Toast.makeText(ctx, R.string.ui_import_too_new, Toast.LENGTH_SHORT).show()
                        BackupParseResult.Malformed -> Toast.makeText(ctx, R.string.backup_import_failed, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            Text(stringResource(R.string.settings_backup_hint), style = MaterialTheme.typography.bodySmall, color = Dim)
            PrimaryButton(stringResource(R.string.settings_backup_export), {
                val active = Settings.volumeActivePackId(ctx)
                val json = backupToJson(
                    Settings.visibleCustomGlyphs(ctx).map { g -> glyphDocOf(g) },
                    Settings.volumePacks(ctx).map { pack ->
                        BackupPack(pack.id, pack.name, pack.id == active,
                            Settings.packStepIcons(ctx, pack.id).mapValues { (_, f) -> hexOf(f) })
                    },
                    Settings.backupSettings(ctx))
                GlyphShare.share(ctx, sanitizeFileName("open-glyph-backup") + ".glyphbackup", json)
            }, Modifier.fillMaxWidth())
            GhostButton(stringResource(R.string.settings_backup_import), { importBackup.launch(GlyphShare.PICK_MIMES) }, Modifier.fillMaxWidth())
        }

        SectionHeader("DIAGNOSTICS")
        NtCard {
            val clipboard = LocalClipboardManager.current
            val log = MatrixController.lines.takeLast(30).joinToString("\n")
            // quick state lines before the raw log
            Text("VERSION: ${version(ctx)}", style = MaterialTheme.typography.labelMedium, color = White)
            Text("SERVICE: ${if (TriggerService.live.value) "running" else "stopped"}",
                style = MaterialTheme.typography.labelMedium,
                color = if (TriggerService.live.value) SurfaceAccent else Dim)
            Text("BATTERY: ${if (unrestricted) "unrestricted" else "optimized"}",
                style = MaterialTheme.typography.labelMedium, color = if (unrestricted) SurfaceAccent else Dim)
            Text("HOLDS: ${AppMode.holdsCount()}", style = MaterialTheme.typography.labelMedium, color = White)
            if (MatrixController.lines.isEmpty())
                Text("no log lines yet — select the toy, flip face down, come back", style = MaterialTheme.typography.bodySmall, color = Dim)
            SelectionContainer {
                Column {
                    MatrixController.lines.takeLast(30).forEach { line ->
                        Text(line, style = MaterialTheme.typography.bodySmall, color = Dim)
                    }
                }
            }
            if (MatrixController.lines.isNotEmpty())
                GhostButton("COPY LOG", { clipboard.setText(AnnotatedString(log)) })
        }

        SectionHeader(stringResource(R.string.settings_about))
        NtCard {
            Text(stringResource(R.string.settings_about_body, version(ctx)), style = MaterialTheme.typography.bodySmall, color = White)
            Text(stringResource(R.string.settings_about_eula), style = MaterialTheme.typography.bodySmall, color = Dim)
        }
        Spacer(Modifier.height(16.dp))
    }

    pending?.let { frame ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.settings_name_hint), color = White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MatrixView(frame, 13, Modifier.height(80.dp).fillMaxWidth())
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
                        placeholder = { Text(stringResource(R.string.settings_name_hint), color = Dim) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = White, unfocusedTextColor = White, cursorColor = White,
                            focusedBorderColor = Dim, unfocusedBorderColor = Hairline))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    Settings.addCustomGlyph(ctx, name.trim().ifEmpty { "glyph" }, frame)
                    customs = Settings.visibleCustomGlyphs(ctx)
                    pending = null
                }) { Text(stringResource(R.string.settings_save).uppercase(), color = White) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(stringResource(R.string.settings_cancel).uppercase(), color = Dim) }
            },
            containerColor = Surface,
        )
    }
    backup?.let { b ->
        AlertDialog(
            onDismissRequest = { backup = null },
            title = { Text(stringResource(R.string.backup_import_title), color = White) },
            text = { Text(stringResource(R.string.backup_import_confirm, b.glyphs.size, b.packs.size), color = Dim) },
            confirmButton = {
                TextButton(onClick = {
                    val (g, p) = Settings.applyBackup(ctx, b)
                    customs = Settings.visibleCustomGlyphs(ctx)
                    backup = null
                    Toast.makeText(ctx, ctx.getString(R.string.backup_restored, g, p), Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.ui_import).uppercase(), color = White) }
            },
            dismissButton = { TextButton(onClick = { backup = null }) { Text(stringResource(R.string.settings_cancel).uppercase(), color = Dim) } },
            containerColor = Surface,
        )
    }
}

private fun version(ctx: android.content.Context): String = runCatching {
    ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
}.getOrDefault("?")

/** Day/night AOD schedule (2.6.21): toggle, night design picker, 30-minute start/end pickers.
 *  Inert until the toggle is on AND a night design is picked (blank id = feature off). */
@Composable
private fun NightScheduleCard(ctx: android.content.Context) {
    var on by remember { mutableStateOf(Settings.nightSchedule(ctx)) }
    var night by remember { mutableStateOf(Settings.nightDesignId(ctx)) }
    var window by remember { mutableStateOf(Settings.nightStartMin(ctx) to Settings.nightEndMin(ctx)) }
    var designOpen by remember { mutableStateOf(false) }
    var timePick by remember { mutableIntStateOf(-1) }   // 0 = start, 1 = end, -1 = closed
    val designs = Designs.all + Designs.customDesigns(ctx)

    NtCard {
        SwitchRow(stringResource(R.string.settings_night_schedule),
            sub = stringResource(R.string.settings_night_hint),
            checked = on, onChecked = { v -> on = v; Settings.setNightSchedule(ctx, v) })
        if (on) {
            NtRow(onClick = { designOpen = true }) {
                val picked = designs.firstOrNull { it.id == night }
                MainLabel(stringResource(R.string.settings_night_design),
                    if (picked != null) {
                        if (picked.nameRes != 0) stringResource(picked.nameRes) else picked.id.removePrefix("custom:")
                    } else stringResource(R.string.settings_night_design_none))
                Kicker(">", color = White)
            }
            NtRow(onClick = { timePick = 0 }) {
                MainLabel(stringResource(R.string.settings_night_from), clockLabel(window.first))
                Kicker(">", color = White)
            }
            NtRow(onClick = { timePick = 1 }) {
                MainLabel(stringResource(R.string.settings_night_until), clockLabel(window.second))
                Kicker(">", color = White)
            }
        }
    }
    if (designOpen) DesignPickDialog(designs, night,
        onPick = { id -> night = id; Settings.setNightDesignId(ctx, id); designOpen = false },
        onClose = { designOpen = false })
    if (timePick >= 0) TimePickDialog(timePick, current = if (timePick == 0) window.first else window.second,
        onPick = { m ->
            window = if (timePick == 0) m to window.second else window.first to m
            Settings.setNightWindow(ctx, window.first, window.second)
            timePick = -1
        },
        onClose = { timePick = -1 })
}

private fun clockLabel(min: Int): String = "%02d:%02d".format(min / 60, min % 60)

/** The night design picker: every built-in design and custom glyph, same pattern as the
 *  trigger icon picker. */
@Composable
private fun DesignPickDialog(designs: List<Design>, current: String,
                             onPick: (String) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.settings_night_design), color = White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                designs.forEach { d ->
                    NtRow(onClick = { onPick(d.id) }) {
                        MatrixView(d.render(13, 0, LocalDateTime.now()), 13, Modifier.size(32.dp))
                        MainLabel(if (d.nameRes != 0) stringResource(d.nameRes) else d.id.removePrefix("custom:"),
                            if (d.id == current) stringResource(R.string.settings_night_design_current) else null)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.settings_cancel), color = Dim) } },
        containerColor = Surface,
    )
}

/** Start/end time picker at 5-minute granularity: Nothing Glyph Timer dial dialog. */
@Composable
private fun TimePickDialog(which: Int, current: Int, onPick: (Int) -> Unit, onClose: () -> Unit) {
    TimeDialDialog(
        title = stringResource(if (which == 0) R.string.settings_night_from else R.string.settings_night_until),
        initialHours = current / 60,           // the dial opens on the row's current time (mockup)
        initialMinutes = current % 60,
        onPick = onPick,
        onClose = onClose,
    )
}

// wp:b1-automation
/** One card owning the whole automation surface (Museum 16.7): master switch, tell-apps
 *  switch, key display (tap to copy, hold to regenerate), 7-day wrong-key count, and the
 *  named event list (name, glyph, once/while-it-lasts) RUN commands play. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun AutomationCard(ctx: android.content.Context) {
    var enabled by remember { mutableStateOf(Settings.toolEnabled(ctx, TOOL_ID_AUTOMATION)) }
    var tellApps by remember { mutableStateOf(Settings.automationTellApps(ctx)) }
    var key by remember { mutableStateOf(Settings.automationKey(ctx)) }
    var store by remember { mutableStateOf(Settings.automationEventsStore(ctx)) }
    var customs by remember { mutableStateOf(Settings.visibleCustomGlyphs(ctx)) }
    var wrongKeys by remember { mutableStateOf(Automation.wrongKeyCount(System.currentTimeMillis(), Settings.automationWrongKeys(ctx))) }
    var newName by remember { mutableStateOf("") }
    var newRef by remember { mutableStateOf<String?>(null) }
    var newWhile by remember { mutableStateOf(true) }
    var glyphMenu by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    fun refresh() {
        store = Settings.automationEventsStore(ctx)
        customs = Settings.visibleCustomGlyphs(ctx)
        wrongKeys = Automation.wrongKeyCount(System.currentTimeMillis(), Settings.automationWrongKeys(ctx))
    }

    SectionHeader(stringResource(R.string.automation_title))
    NtCard {
        SwitchRow(stringResource(R.string.automation_enable), stringResource(R.string.automation_hint),
            checked = enabled, onChecked = {
                Settings.setToolEnabled(ctx, TOOL_ID_AUTOMATION, it)
                enabled = it
            })
        SwitchRow(stringResource(R.string.automation_tell_apps), stringResource(R.string.automation_tell_apps_hint),
            checked = tellApps, onChecked = {
                Settings.setAutomationTellApps(ctx, it)
                tellApps = it
            })

        Kicker(stringResource(R.string.automation_key_label))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(key, style = MaterialTheme.typography.labelMedium, color = White,
                modifier = Modifier.weight(1f).combinedClickable(
                    onClick = {
                        clipboard.setText(AnnotatedString(key))
                        Toast.makeText(ctx, R.string.automation_copied, Toast.LENGTH_SHORT).show()
                    },
                    onLongClick = { key = Settings.regenerateAutomationKey(ctx) },
                ))
            TextButton(onClick = { key = Settings.regenerateAutomationKey(ctx) }) {
                Text(stringResource(R.string.automation_regenerate).uppercase(), color = Dim)
            }
        }
        Text(stringResource(R.string.automation_wrong_keys, wrongKeys),
            style = MaterialTheme.typography.bodySmall, color = Dim)

        Kicker(stringResource(R.string.automation_events))
        val events = AutomationEvents.decode(store)
        if (events.isEmpty()) {
            Text(stringResource(R.string.automation_events_empty),
                style = MaterialTheme.typography.bodySmall, color = Dim)
        }
        events.forEach { ev ->
            NtRow {
                MainLabel(ev.name)
                Text(ev.glyphRef.removePrefix("custom:") + if (ev.whileItLasts) "  W" else "  O",
                    style = MaterialTheme.typography.labelSmall, color = Dim,
                    modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    Settings.setAutomationEventsStore(ctx, AutomationEvents.removeEventOp(store, ev.name))
                    refresh()
                }) { Text(stringResource(R.string.automation_delete).uppercase(), color = SignalRed) }
            }
        }

        OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true,
            label = { Text(stringResource(R.string.automation_event_name_hint)) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = White, unfocusedBorderColor = Hairline,
                focusedTextColor = White, unfocusedTextColor = White, cursorColor = White),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        NtRow(onClick = { glyphMenu = true }) {
            MainLabel(newRef?.removePrefix("custom:") ?: stringResource(R.string.automation_event_glyph))
        }
        androidx.compose.material3.DropdownMenu(expanded = glyphMenu, onDismissRequest = { glyphMenu = false }) {
            customs.forEach { g ->
                androidx.compose.material3.DropdownMenuItem(text = { Text(g.name, color = White) },
                    onClick = { newRef = g.id; glyphMenu = false })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { newWhile = true }) {
                Text(stringResource(R.string.automation_event_while).uppercase(),
                    color = if (newWhile) White else Dim)
            }
            TextButton(onClick = { newWhile = false }) {
                Text(stringResource(R.string.automation_event_once).uppercase(),
                    color = if (!newWhile) White else Dim)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                val ref = newRef ?: return@TextButton
                val next = AutomationEvents.upsertEventOp(store, newName.trim(), ref, newWhile)
                    ?: return@TextButton
                Settings.setAutomationEventsStore(ctx, next)
                newName = ""
                refresh()
            }) { Text(stringResource(R.string.automation_event_add).uppercase(), color = White) }
        }
    }
}

/** Master switch id: stored as tool_automation, so anyToolEnabled keeps TriggerService alive unchanged. */
private const val TOOL_ID_AUTOMATION = "automation"
// /wp:b1-automation
