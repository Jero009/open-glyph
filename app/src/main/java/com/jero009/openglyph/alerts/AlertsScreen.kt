package com.jero009.openglyph.alerts

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.ui.Black
import com.jero009.openglyph.ui.DestructiveButton
import com.jero009.openglyph.ui.Dim
import com.jero009.openglyph.ui.GhostButton
import com.jero009.openglyph.ui.Hairline
import com.jero009.openglyph.ui.Kicker
import com.jero009.openglyph.ui.MainLabel
import com.jero009.openglyph.ui.NavRow
import com.jero009.openglyph.ui.NtCard
import com.jero009.openglyph.ui.NtRow
import com.jero009.openglyph.ui.NtSwitch
import com.jero009.openglyph.ui.PrimaryButton
import com.jero009.openglyph.ui.SectionHeader
import com.jero009.openglyph.ui.Segmented
import com.jero009.openglyph.ui.SignalRed
import com.jero009.openglyph.ui.SliderRow
import com.jero009.openglyph.ui.Surface
import com.jero009.openglyph.ui.SurfaceHigh
import com.jero009.openglyph.ui.SwitchRow
import com.jero009.openglyph.ui.White

/**
 * WP-B4b: the Alerts UI over the B4a core. AlertsControls lives on the tool page (global
 * alert settings + the rules link); the rule list and editor open as full-screen overlays
 * inside the page (no navigation graph change). Compose state is ALWAYS mutableStateOf
 * updated inside the callbacks - a plain val read from the store never moves the UI.
 */

@Composable
fun AlertsControls(ctx: Context) {
    var showRules by remember { mutableStateOf(false) }
    var darkInUse by remember { mutableStateOf(AlertStore.staysDarkInUse(ctx)) }
    var darkDnd by remember { mutableStateOf(AlertStore.staysDarkDnd(ctx)) }
    var quiet by remember { mutableStateOf(AlertStore.keepQuiet(ctx)) }
    var saver by remember { mutableStateOf(AlertStore.batterySaver(ctx)) }
    Box {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            NtCard {
                SwitchRow(stringResource(R.string.alerts_stays_dark_in_use),
                    checked = darkInUse, onChecked = { darkInUse = it; AlertStore.setStaysDarkInUse(ctx, it) })
                SwitchRow(stringResource(R.string.alerts_stays_dark_dnd),
                    checked = darkDnd, onChecked = { darkDnd = it; AlertStore.setStaysDarkDnd(ctx, it) })
                SwitchRow(stringResource(R.string.alerts_keep_quiet),
                    stringResource(R.string.alerts_keep_quiet_sub),
                    checked = quiet, onChecked = { quiet = it; AlertStore.setKeepQuiet(ctx, it) })
                SwitchRow(stringResource(R.string.alerts_battery_saver),
                    stringResource(R.string.alerts_battery_saver_sub),
                    checked = saver, onChecked = { saver = it; AlertStore.setBatterySaver(ctx, it) })
            }
            NtCard {
                NavRow(stringResource(R.string.alerts_rules), sub = stringResource(R.string.alerts_rules_sub),
                    onClick = { showRules = true })
            }
        }
        if (showRules) AlertsScreen(ctx, onClose = { showRules = false })
    }
}

// ---- rule list (overlay) ----

@Composable
fun AlertsScreen(ctx: Context, onClose: () -> Unit) {
    var rules by remember { mutableStateOf(AlertRuleStore.list(ctx)) }
    var editing by remember { mutableStateOf<AlertRuleDef?>(null) }
    var creating by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Black)) {
        // NO own verticalScroll: the hosting ToolDetailScreen Column already scrolls and a
        // nested scroll container crashes with infinite-height constraints (2.11.1 fix class).
        Column(Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Kicker(stringResource(R.string.alerts_tool_name))
                GhostButton(stringResource(R.string.ui_back), onClose)
            }
            var master by remember { mutableStateOf(Settings.toolEnabled(ctx, AlertStore.TOOL_ID_ALERTS)) }
            SwitchRow(stringResource(R.string.alerts_tool_name),
                stringResource(R.string.alerts_tool_summary),
                checked = master,
                onChecked = { master = it; Settings.setToolEnabled(ctx, AlertStore.TOOL_ID_ALERTS, it) })

            Row(verticalAlignment = Alignment.CenterVertically) {
                Kicker(stringResource(R.string.alerts_rules), Modifier.weight(1f))
                TextButton(onClick = { creating = true }) {
                    Text(stringResource(R.string.alerts_new_rule).uppercase(), color = Dim)
                }
            }
            if (rules.isEmpty()) {
                Text(stringResource(R.string.alerts_empty),
                    style = MaterialTheme.typography.bodyMedium, color = White)
                Text(stringResource(R.string.alerts_empty_hint),
                    style = MaterialTheme.typography.bodySmall, color = Dim)
            } else {
                rules.forEach { rule ->
                    var enabled by remember(rule.id, rule.enabled) { mutableStateOf(rule.enabled) }
                    NtCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(4.dp).height(40.dp)
                                .background(if (rule.essential) SignalRed else androidx.compose.ui.graphics.Color.Transparent))
                            NtRow(onClick = { editing = rule }, modifier = Modifier.weight(1f)) {
                                MainLabel(rule.name, ruleSummary(ctx, rule))
                            }
                            NtSwitch(enabled, onCheckedChange = {
                                enabled = it
                                val next = rule.copy(enabled = it)
                                AlertRuleStore.upsert(ctx, next)
                                rules = AlertRuleStore.list(ctx)
                            })
                        }
                    }
                }
                Text(stringResource(R.string.alerts_match_hint),
                    style = MaterialTheme.typography.bodySmall, color = Dim)
            }
            Spacer(Modifier.height(4.dp))
            PrimaryButton(stringResource(R.string.alerts_new_rule), { creating = true }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
        }
    }
    if (creating) AlertRuleEditor(ctx, null, onCloseEditor = { creating = false },
        onChanged = { rules = AlertRuleStore.list(ctx) })
    editing?.let { rule ->
        AlertRuleEditor(ctx, rule, onCloseEditor = { editing = null },
            onChanged = { rules = AlertRuleStore.list(ctx) })
    }
}

/** List subtitle: match summary + duration, e.g. "WhatsApp · 10 s". */
@Composable
private fun ruleSummary(ctx: Context, rule: AlertRuleDef): String {
    val m = rule.match
    val parts = ArrayList<String>()
    if (m.apps.isNotEmpty()) parts.add(m.apps.take(2).joinToString(", ") { appLabel(ctx, it.substringBefore('|')) }
        + if (m.apps.size > 2) " +${m.apps.size - 2}" else "")
    if (m.conversations.isNotEmpty()) parts.add(stringResource(R.string.alerts_match_chats) + " ${m.conversations.size}")
    if (m.contacts.isNotEmpty()) parts.add(stringResource(R.string.alerts_match_contacts) + " ${m.contacts.size}")
    if (m.keywords.isNotEmpty()) parts.add(stringResource(R.string.alerts_match_keywords) + " ${m.keywords.size}")
    parts.add(durationLabel(rule))
    return parts.filter { it.isNotBlank() }.joinToString(" · ")
}

private fun appLabel(ctx: Context, pkg: String): String = runCatching {
    ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault(pkg)

@Composable
private fun durationLabel(rule: AlertRuleDef): String = when (rule.durationRaw) {
    "LOOPS" -> stringResource(R.string.alerts_loops_val, rule.durationValue)
    "UNTIL_DISMISS" -> stringResource(R.string.alerts_until_dismiss)
    "UNTIL_UNLOCK" -> stringResource(R.string.alerts_until_unlock)
    else -> stringResource(R.string.alerts_seconds_val, rule.durationValue)
}

// ---- rule editor (overlay) ----

@Composable
fun AlertRuleEditor(ctx: Context, existing: AlertRuleDef?, onCloseEditor: () -> Unit, onChanged: () -> Unit) {
    val isNew = existing == null
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var essential by remember { mutableStateOf(existing?.essential ?: false) }
    var source by remember { mutableStateOf(existing?.source ?: "GLYPH") }
    var glyphRef by remember { mutableStateOf(existing?.glyphRef ?: "") }
    var text by remember { mutableStateOf(existing?.text ?: "") }
    var useSender by remember { mutableStateOf(existing?.useSenderName ?: true) }
    var apps by remember { mutableStateOf(existing?.match?.apps ?: emptyList()) }
    var chats by remember { mutableStateOf(existing?.match?.conversations ?: emptyList()) }
    var contacts by remember { mutableStateOf(existing?.match?.contacts ?: emptyList()) }
    var keywords by remember { mutableStateOf(existing?.match?.keywords ?: emptyList()) }
    var durRaw by remember { mutableStateOf(existing?.durationRaw ?: "SECONDS") }
    var durVal by remember { mutableIntStateOf(existing?.durationValue ?: 10) }
    var speed by remember { mutableStateOf(existing?.speed ?: 1.0f) }
    var loop by remember { mutableStateOf(existing?.loop ?: "FORWARD") }
    var tab by remember { mutableIntStateOf(0) }
    var glyphMenu by remember { mutableStateOf(false) }
    var presetMenu by remember { mutableStateOf(false) }
    var appDialog by remember { mutableStateOf(false) }

    val customs = Settings.visibleCustomGlyphs(ctx)

    fun build(): AlertRuleDef? {
        val trimmed = name.trim().ifBlank { return null }
        return AlertRuleDef(
            id = existing?.id ?: "rule_" + System.currentTimeMillis().toString(36),
            name = trimmed, enabled = existing?.enabled ?: true, essential = essential,
            source = source, glyphRef = glyphRef, text = text.trim(), useSenderName = useSender,
            match = AlertRules(apps, chats, contacts, keywords),
            durationRaw = durRaw, durationValue = durVal,
            speed = speed.coerceIn(0.5f, 2.0f), loop = loop,
        )
    }

    Box(Modifier.fillMaxSize().background(Black)) {
        // NO own verticalScroll: nested scroll inside the hosting ToolDetailScreen Column
        // crashes with infinite-height constraints (2.11.1 fix class).
        Column(Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Kicker(stringResource(R.string.alerts_rule))
                GhostButton(stringResource(R.string.ui_back), onCloseEditor)
            }

            // DESIGN
            Kicker(stringResource(R.string.alerts_design))
            Segmented(listOf(stringResource(R.string.alerts_source_glyph),
                stringResource(R.string.alerts_source_preset), stringResource(R.string.alerts_source_text)),
                listOf("GLYPH", "PRESET", "TEXT").indexOf(source)) { i -> source = listOf("GLYPH", "PRESET", "TEXT")[i] }
            when (source) {
                "PRESET" -> {
                    Box {
                        NtRow(onClick = { presetMenu = true }) {
                            MainLabel(Designs.all.firstOrNull { it.id == glyphRef }?.let { stringResource(it.nameRes) }
                                ?: stringResource(R.string.alerts_pick_preset))
                        }
                        androidx.compose.material3.DropdownMenu(expanded = presetMenu, onDismissRequest = { presetMenu = false }) {
                            Designs.all.forEach { d ->
                                androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(d.nameRes), color = White) },
                                    onClick = { glyphRef = d.id; presetMenu = false })
                            }
                        }
                    }
                }
                "TEXT" -> {
                    OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true,
                        label = { Text(stringResource(R.string.alerts_text_hint)) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = White, unfocusedBorderColor = Hairline,
                            focusedTextColor = White, unfocusedTextColor = White, cursorColor = White),
                        modifier = Modifier.fillMaxWidth())
                    SwitchRow(stringResource(R.string.alerts_use_sender),
                        stringResource(R.string.alerts_use_sender_hint),
                        checked = useSender, onChecked = { useSender = it })
                }
                else -> {
                    Box {
                        NtRow(onClick = { glyphMenu = true }) {
                            MainLabel(customs.firstOrNull { it.id == glyphRef.removePrefix("custom:") }?.name
                                ?: stringResource(R.string.alerts_pick_glyph))
                        }
                        androidx.compose.material3.DropdownMenu(expanded = glyphMenu, onDismissRequest = { glyphMenu = false }) {
                            customs.forEach { g ->
                                androidx.compose.material3.DropdownMenuItem(text = { Text(g.name, color = White) },
                                    onClick = { glyphRef = "custom:" + g.id; glyphMenu = false })
                            }
                        }
                    }
                }
            }

            // MATCH
            Kicker(stringResource(R.string.alerts_match))
            Segmented(listOf(stringResource(R.string.alerts_match_apps), stringResource(R.string.alerts_match_chats),
                stringResource(R.string.alerts_match_contacts), stringResource(R.string.alerts_match_keywords)), tab) { tab = it }
            when (tab) {
                0 -> EntriesTab(apps, { apps = it }, { appDialog = true },
                    addLabel = stringResource(R.string.alerts_add_app)) { appLabel(ctx, it) }
                1 -> TextEntriesTab(chats, { chats = it }, stringResource(R.string.alerts_add_chat))
                2 -> ContactsTab(ctx, contacts, { contacts = it })
                else -> TextEntriesTab(keywords, { keywords = it }, stringResource(R.string.alerts_add_keyword))
            }

            // BEHAVIOUR
            Kicker(stringResource(R.string.alerts_behaviour))
            Kicker(stringResource(R.string.alerts_duration))
            val durOptions = listOf(stringResource(R.string.alerts_duration_seconds),
                stringResource(R.string.alerts_duration_loops), stringResource(R.string.alerts_until_dismiss),
                stringResource(R.string.alerts_until_unlock))
            Segmented(durOptions, listOf("SECONDS", "LOOPS", "UNTIL_DISMISS", "UNTIL_UNLOCK").indexOf(durRaw)) { i ->
                durRaw = listOf("SECONDS", "LOOPS", "UNTIL_DISMISS", "UNTIL_UNLOCK")[i]
                durVal = if (durRaw == "LOOPS") durVal.coerceIn(1, 30) else durVal.coerceIn(1, 60)
            }
            when (durRaw) {
                "SECONDS" -> SliderRow(stringResource(R.string.alerts_duration), durVal.toFloat(), 1f..60f, steps = 59,
                    valueText = stringResource(R.string.alerts_seconds_val, durVal)) {
                    durVal = it.toInt().coerceIn(1, 60)
                }
                "LOOPS" -> SliderRow(stringResource(R.string.alerts_duration), durVal.toFloat(), 1f..30f, steps = 29,
                    valueText = stringResource(R.string.alerts_loops_val, durVal)) {
                    durVal = it.toInt().coerceIn(1, 30)
                }
                else -> Text(stringResource(R.string.alerts_duration_until_hint),
                    style = MaterialTheme.typography.bodySmall, color = Dim)
            }
            SwitchRow(stringResource(R.string.alerts_essential), stringResource(R.string.alerts_essential_sub),
                checked = essential, onChecked = { essential = it })

            // STYLE
            Kicker(stringResource(R.string.alerts_style))
            SliderRow(stringResource(R.string.alerts_speed), speed, 0.5f..2.0f, steps = 5,
                valueText = "%.1fx".format(speed)) { speed = (it * 10).toInt() / 10f }
            Kicker(stringResource(R.string.alerts_loop))
            Segmented(listOf(stringResource(R.string.alerts_loop_forward), stringResource(R.string.alerts_loop_reverse),
                stringResource(R.string.alerts_loop_pingpong)),
                listOf("FORWARD", "REVERSE", "PINGPONG").indexOf(loop)) { i -> loop = listOf("FORWARD", "REVERSE", "PINGPONG")[i] }

            Spacer(Modifier.height(4.dp))
            PrimaryButton(stringResource(R.string.alerts_save), {
                val r = build() ?: return@PrimaryButton
                AlertRuleStore.upsert(ctx, r)
                onChanged(); onCloseEditor()
            }, Modifier.fillMaxWidth())
            if (!isNew) DestructiveButton(stringResource(R.string.alerts_delete), {
                AlertRuleStore.delete(ctx, existing!!.id)
                onChanged(); onCloseEditor()
            }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
        }
    }

    if (appDialog) AppPickerDialog(ctx, apps, onToggle = { pkg ->
        apps = if (pkg in apps) apps - pkg else apps + pkg
    }, onClose = { appDialog = false })
}

// ---- match tabs ----

/** APPS tab: chip rows for the selected apps + an ADD APP pill opening the launcher list. */
@Composable
private fun EntriesTab(entries: List<String>, set: (List<String>) -> Unit, onAdd: () -> Unit,
                       addLabel: String, label: (String) -> String) {
    entries.forEach { e ->
        NtRow(onClick = { set(entries - e) }) {
            MainLabel(label(e), stringResource(R.string.alerts_tap_remove))
            Kicker("-", color = Dim)
        }
    }
    GhostButton(addLabel, onAdd, Modifier.fillMaxWidth())
}

/** CHATS / KEYWORDS tab: chip rows + a text field that adds an entry. */
@Composable
private fun TextEntriesTab(entries: List<String>, set: (List<String>) -> Unit, addLabel: String) {
    entries.forEach { e ->
        NtRow(onClick = { set(entries - e) }) {
            MainLabel(e, stringResource(R.string.alerts_tap_remove))
            Kicker("-", color = Dim)
        }
    }
    var buf by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = buf, onValueChange = { buf = it }, singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = White, unfocusedBorderColor = Hairline,
                focusedTextColor = White, unfocusedTextColor = White, cursorColor = White),
            modifier = Modifier.weight(1f))
        TextButton(onClick = { val v = buf.trim(); if (v.isNotEmpty()) { set(entries + v); buf = "" } }) {
            Text(addLabel.uppercase(), color = White)
        }
    }
}

/** CONTACTS tab: chip rows + the contact picker; a grant row when READ_CONTACTS is missing. */
@Composable
private fun ContactsTab(ctx: Context, entries: List<String>, set: (List<String>) -> Unit) {
    entries.forEach { e ->
        NtRow(onClick = { set(entries - e) }) {
            MainLabel(e, stringResource(R.string.alerts_tap_remove))
            Kicker("-", color = Dim)
        }
    }
    val granted = androidx.core.content.ContextCompat.checkSelfPermission(
        ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        uri?.let { contactName(ctx, it)?.let { n -> set(entries + n) } }
    }
    if (granted) {
        GhostButton(stringResource(R.string.alerts_add_contact), { pick.launch(null) }, Modifier.fillMaxWidth())
    } else {
        val grant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            // the pick row above becomes live once granted; recomposition re-reads the permission
        }
        GhostButton(stringResource(R.string.alerts_grant_contacts),
            { grant.launch(Manifest.permission.READ_CONTACTS) }, Modifier.fillMaxWidth())
    }
}

private fun contactName(ctx: Context, uri: Uri): String? = runCatching {
    ctx.contentResolver.query(uri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()

/** ADD APP: launcher-activity list via PackageManager, multi-select. */
@Composable
private fun AppPickerDialog(ctx: Context, selected: List<String>, onToggle: (String) -> Unit, onClose: () -> Unit) {
    val apps = remember {
        runCatching {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            ctx.packageManager.queryIntentActivities(intent, 0).mapNotNull { ri ->
                val pkg = ri.activityInfo?.applicationInfo?.packageName ?: return@mapNotNull null
                if (pkg == ctx.packageName) null else pkg to ri.loadLabel(ctx.packageManager).toString()
            }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
        }.getOrDefault(emptyList())
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.alerts_add_app), color = White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                apps.forEach { (pkg, label) ->
                    val on = pkg in selected
                    NtRow(onClick = { onToggle(pkg) },
                        modifier = Modifier.background(if (on) SurfaceHigh else androidx.compose.ui.graphics.Color.Transparent)) {
                        MainLabel(label, pkg)
                        if (on) Kicker("●", color = White)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.ui_back), color = Dim) } },
        containerColor = Surface,
    )
}
