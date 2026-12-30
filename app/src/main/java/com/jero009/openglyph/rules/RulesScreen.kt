package com.jero009.openglyph.rules

import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.actions.Action
import com.jero009.openglyph.actions.ActionPickerSheet
import com.jero009.openglyph.actions.ActionPickerRow
import com.jero009.openglyph.actions.Actions
import com.jero009.openglyph.data.Settings as GlyphSettings
import com.jero009.openglyph.status.TriggerService
import com.jero009.openglyph.ui.Black
import com.jero009.openglyph.ui.CardShape
import com.jero009.openglyph.ui.Dim
import com.jero009.openglyph.ui.GhostButton
import com.jero009.openglyph.ui.GeistMono
import com.jero009.openglyph.ui.Hairline
import com.jero009.openglyph.ui.Kicker
import com.jero009.openglyph.ui.MainLabel
import com.jero009.openglyph.ui.NtCard
import com.jero009.openglyph.ui.NtRow
import com.jero009.openglyph.ui.PillShape
import com.jero009.openglyph.ui.PrimaryButton
import com.jero009.openglyph.ui.Segmented
import com.jero009.openglyph.ui.SignalRed
import com.jero009.openglyph.ui.Surface
import com.jero009.openglyph.ui.SurfaceHigh
import com.jero009.openglyph.ui.SwitchRow
import com.jero009.openglyph.ui.TimeDialDialog
import com.jero009.openglyph.ui.White

/**
 * WP-B3 UI: the Rules screen per the approved b3-rules mockup, hosted on the rules tool
 * page like B4b/B5-ui host theirs (one when-branch in ToolDetailScreen, no route changes).
 * List = one flat row per rule (name + mono condition->action summary from RuleSummary,
 * built from the parsed rule JSON), helper line, PERMISSIONS grant rows, + NEW RULE pill.
 * Editor = in-page overlay: name field, condition rows that tap-expand to edit inline
 * (TimeWindow via the existing TimeDial + 7 day pills, battery steppers, segmented modes,
 * boolean switches, package fields), ADD CONDITION sheet (engine max 6), one ACTION
 * ActionPickerRow opening the rule-action sheet (design/frame/off/quiet + the B2 picker),
 * SAVE RULE (Rules.validate; toast on invalid) + DELETE ghost pill at the bottom.
 */

// wp:b3ui-rules

@Composable
fun RulesControls(ctx: Context) {
    var master by remember { mutableStateOf(GlyphSettings.rulesEnabled(ctx)) }
    var rules by remember { mutableStateOf(RuleStore.list(ctx)) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }  // null = list, "" = new
    var refresh by remember { mutableIntStateOf(0) }

    fun reload() { rules = RuleStore.list(ctx); refresh++ }

    val editing = editingId?.let { id -> rules.firstOrNull { it.id == id } }
    // a new rule (editingId "") is not in the store yet: build it once for the editor
    val newRule = remember { Rule(id = "", name = "", enabled = true,
        conditions = listOf(Condition.TimeWindow(22 * 60, 7 * 60, setOf(1, 2, 3, 4, 5))),
        actions = listOf(RuleAction.KeepAlertsQuiet)) }

    Box(Modifier.fillMaxSize()) {
        // NO own verticalScroll: the hosting ToolDetailScreen Column already scrolls and a
        // nested scroll container crashes with infinite-height constraints (2.11.1 fix).
        Column(Modifier.fillMaxSize()) {
            // Master switch: the real tool_rules keep-alive key.
            SwitchRow(stringResource(R.string.rules_master),
                stringResource(R.string.rules_master_sub),
                checked = master,
                onChecked = { on ->
                    master = on
                    GlyphSettings.setRulesEnabled(ctx, on)
                    TriggerService.update(ctx)
                })

            if (editingId != null) {
                RuleEditor(
                    ctx = ctx,
                    initial = editing ?: newRule,
                    isNew = editing == null,
                    onDone = { editingId = null; reload() },
                )
            } else {
                RulesList(ctx,
                    onOpen = { editingId = it },
                    onNew = { editingId = "" })
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ---- list ----

@Composable
private fun RulesList(ctx: Context, onOpen: (String) -> Unit, onNew: () -> Unit) {
    val rules = RuleStore.list(ctx)
    Kicker(stringResource(R.string.rules_kicker_custom), Modifier.padding(start = 4.dp))

    if (rules.isEmpty()) {
        NtCard {
            Text(stringResource(R.string.rules_empty),
                style = MaterialTheme.typography.bodyMedium, color = Dim)
        }
    } else {
        NtCard {
            rules.forEach { r ->
                NtRow(onClick = { onOpen(r.id) }) {
                    Column(Modifier.weight(1f)) {
                        Text(r.name.ifBlank { stringResource(R.string.rules_unnamed) },
                            style = MaterialTheme.typography.titleMedium, color = White)
                        Text(RuleSummary.summary(r),
                            style = MaterialTheme.typography.labelMedium, fontFamily = GeistMono,
                            color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (r.enabled) stringResource(R.string.rules_on)
                             else stringResource(R.string.rules_off),
                            style = MaterialTheme.typography.labelSmall, color = Dim)
                    }
                    Text(">", style = MaterialTheme.typography.labelLarge, color = Dim)
                }
            }
        }
    }

    Text(stringResource(R.string.rules_helper),
        style = MaterialTheme.typography.bodySmall, color = Dim,
        modifier = Modifier.padding(start = 4.dp))

    PermissionRows(
        showDnd = !policyAccessGranted(ctx),
        showUsage = false)

    PrimaryButton(stringResource(R.string.rules_new), onNew,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
}

// ---- permissions (C2-8 DND grant + usage access grant; the ONLY red on the screen) ----

@Composable
private fun GrantRow(label: String, sub: String, actionLabel: String, onClick: () -> Unit) =
    NtRow(onClick = onClick) {
        MainLabel(label, sub)
        Text(actionLabel, style = MaterialTheme.typography.labelLarge, color = SignalRed)
    }

@Composable
private fun PermissionRows(showDnd: Boolean, showUsage: Boolean) {
    val ctx = LocalContext.current
    if (!showDnd && !showUsage) return
    Kicker(stringResource(R.string.rules_kicker_perms), Modifier.padding(top = 12.dp, start = 4.dp))
    NtCard {
        if (showDnd) GrantRow(
            stringResource(R.string.rules_perm_dnd),
            stringResource(R.string.rules_perm_dnd_sub),
            stringResource(R.string.rules_grant)) {
            runCatching { ctx.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        if (showUsage) GrantRow(
            stringResource(R.string.rules_perm_usage),
            stringResource(R.string.rules_perm_usage_sub),
            stringResource(R.string.rules_grant)) {
            runCatching { ctx.startActivity(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}

/** Re-checks grant state on every ON_RESUME so the rows drop right after returning. */
@Composable
private fun rememberGrants(ctx: Context, hasUsageCondition: Boolean): Pair<Boolean, Boolean> {
    var grants by remember(hasUsageCondition) {
        mutableStateOf(policyAccessGranted(ctx) to (hasUsageCondition && usageAccessGranted(ctx)))
    }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner, hasUsageCondition) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, ev ->
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_RESUME)
                grants = policyAccessGranted(ctx) to (hasUsageCondition && usageAccessGranted(ctx))
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return grants
}

private fun policyAccessGranted(ctx: Context): Boolean = runCatching {
    ctx.getSystemService(NotificationManager::class.java)
        ?.isNotificationPolicyAccessGranted ?: false
}.getOrDefault(false)

private fun usageAccessGranted(ctx: Context): Boolean = runCatching {
    val ops = ctx.getSystemService(AppOpsManager::class.java)
    ops?.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) ==
        AppOpsManager.MODE_ALLOWED
}.getOrDefault(false)

// ---- editor ----

@Composable
private fun RuleEditor(ctx: Context, initial: Rule, isNew: Boolean, onDone: () -> Unit) {
    var rule by remember(initial.id) { mutableStateOf(initial) }
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var expanded by remember { mutableStateOf(-1) }               // expanded condition index
    var addOpen by remember { mutableStateOf(false) }
    var actionOpen by remember { mutableStateOf(false) }
    var b2Open by remember { mutableStateOf(false) }
    var dialFor by remember { mutableStateOf(-1 to false) }       // condition idx to isStart
    var error by remember { mutableStateOf<String?>(null) }

    val needsDnd = rule.conditions.any { it is Condition.Dnd }
    val needsUsage = rule.conditions.any {
        it is Condition.AppOpen || it is Condition.ScreenTimeNoBreak }
    val (dndMissing, usageMissing) = rememberGrants(ctx, needsUsage)

    fun setConditions(cs: List<Condition>) { rule = rule.copy(conditions = cs) }
    fun setCondition(i: Int, c: Condition) =
        setConditions(rule.conditions.toMutableList().also { it[i] = c })

    Column(Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(if (isNew) R.string.rules_kicker_new
                                  else R.string.rules_kicker_edit), color = White)
            GhostButton(stringResource(R.string.ui_back), onClick = { onDone() })
        }

        // NAME
        Kicker(stringResource(R.string.rules_kicker_name), Modifier.padding(start = 4.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it },
            placeholder = { Text(stringResource(R.string.rules_name_hint), color = Dim,
                style = MaterialTheme.typography.bodyMedium) },
            singleLine = true,
            textStyle = MaterialTheme.typography.labelMedium.copy(fontFamily = GeistMono, color = White),
            shape = PillShape, modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Hairline, unfocusedBorderColor = Hairline,
                focusedTextColor = White, unfocusedTextColor = White, cursorColor = White))

        // CONDITIONS
        Kicker(stringResource(R.string.rules_kicker_conditions), Modifier.padding(start = 4.dp))
        Text(stringResource(R.string.rules_conditions_helper),
            style = MaterialTheme.typography.bodySmall, color = Dim,
            modifier = Modifier.padding(start = 4.dp))
        NtCard {
            rule.conditions.forEachIndexed { i, c ->
                val open = expanded == i
                NtRow(onClick = { expanded = if (open) -1 else i }) {
                    MainLabel(conditionName(c))
                    Text(conditionValue(c), style = MaterialTheme.typography.labelMedium,
                        fontFamily = GeistMono, color = Dim, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(2f))
                    Text(if (open) "-" else ">", style = MaterialTheme.typography.labelLarge, color = Dim)
                }
                if (open) ConditionEditor(
                    c,
                    onChange = { nc -> setCondition(i, nc) },
                    onDial = { isStart -> dialFor = i to isStart },
                    onRemove = {
                        setConditions(rule.conditions.toMutableList().also { it.removeAt(i) })
                        expanded = -1
                    })
            }
            if (rule.conditions.size < Rules.MAX_CONDITIONS) {
                GhostButton(stringResource(R.string.rules_add_condition),
                    { addOpen = true }, modifier = Modifier.fillMaxWidth())
            } else {
                Text(stringResource(R.string.rules_max_conditions),
                    style = MaterialTheme.typography.bodySmall, color = Dim,
                    modifier = Modifier.padding(start = 4.dp))
            }
        }

        // ACTION (b2-picker closed-row pattern + rule-action extras)
        Kicker(stringResource(R.string.rules_kicker_action), Modifier.padding(start = 4.dp))
        NtCard {
            ActionPickerRow(stringResource(R.string.rules_action_row),
                (rule.actions.filterIsInstance<RuleAction.RunAction>().firstOrNull()?.action),
                onClick = { actionOpen = true })
            rule.actions.filterIsInstance<RuleAction.ShowDesign>().firstOrNull()?.let { d ->
                OutlinedTextField(
                    value = d.name, onValueChange = { n ->
                        rule = rule.copy(actions = listOf(RuleAction.ShowDesign(n, d.whileItLasts))) },
                    placeholder = { Text(stringResource(R.string.rules_design_hint), color = Dim,
                        style = MaterialTheme.typography.bodyMedium) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.labelMedium.copy(fontFamily = GeistMono, color = White),
                    shape = PillShape, modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Hairline, unfocusedBorderColor = Hairline,
                        focusedTextColor = White, unfocusedTextColor = White, cursorColor = White))
                SwitchRow(stringResource(R.string.rules_while_lasts),
                    checked = d.whileItLasts,
                    onChecked = { w ->
                        rule = rule.copy(actions = listOf(RuleAction.ShowDesign(d.name, w))) })
            }
            rule.actions.filterIsInstance<RuleAction.PresetFrame>().firstOrNull()?.let { f ->
                OutlinedTextField(
                    value = f.name, onValueChange = { n ->
                        rule = rule.copy(actions = listOf(RuleAction.PresetFrame(n))) },
                    placeholder = { Text(stringResource(R.string.rules_frame_hint), color = Dim,
                        style = MaterialTheme.typography.bodyMedium) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.labelMedium.copy(fontFamily = GeistMono, color = White),
                    shape = PillShape, modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Hairline, unfocusedBorderColor = Hairline,
                        focusedTextColor = White, unfocusedTextColor = White, cursorColor = White))
            }
        }

        // PERMISSIONS (only while the needed grant is missing)
        PermissionRows(showDnd = dndMissing && needsDnd, showUsage = usageMissing && needsUsage)

        if (error != null) {
            Text(error!!, style = MaterialTheme.typography.bodySmall, color = SignalRed,
                modifier = Modifier.padding(start = 4.dp))
        }

        // SAVE RULE + DELETE (delete = ghost text row at the editor bottom, integrator decision)
        PrimaryButton(stringResource(R.string.rules_save), {
            val toSave = rule.copy(id = rule.id.ifBlank { "r" + System.currentTimeMillis() },
                name = name.trim())
            val invalid = Rules.validate(toSave)
            when {
                invalid != null -> error = invalid
                toSave.actions.any { it is RuleAction.ShowDesign && it.name.isBlank() ||
                        it is RuleAction.PresetFrame && it.name.isBlank() } ->
                    error = ctx.getString(R.string.rules_err_action)
                else -> {
                    RuleStore.upsert(ctx, toSave)
                    onDone()
                }
            }
        }, modifier = Modifier.fillMaxWidth())
        if (!isNew) GhostButton(stringResource(R.string.rules_delete), {
            RuleStore.delete(ctx, rule.id)
            onDone()
        }, modifier = Modifier.fillMaxWidth())
    }

    // ADD CONDITION sheet
    if (addOpen) AddConditionSheet(rule.conditions, onDismiss = { addOpen = false }) { c ->
        setConditions(rule.conditions + c)
        expanded = rule.conditions.size
        addOpen = false
    }

    // ACTION sheet: rule-action extras + the B2 picker
    if (actionOpen) RuleActionSheet(rule.actions, onDismiss = { actionOpen = false },
        onPick = { a -> rule = rule.copy(actions = listOf(a)); actionOpen = false },
        onB2 = { actionOpen = false; b2Open = true })

    if (b2Open) ActionPickerSheet(
        visible = true,
        selected = rule.actions.filterIsInstance<RuleAction.RunAction>()
            .firstOrNull()?.let { Actions.parse(it.action) },
        onPick = { a: Action ->
            rule = rule.copy(actions = listOf(RuleAction.RunAction(Actions.serialize(a))))
            b2Open = false },
        onDismiss = { b2Open = false })

    // TIME WINDOW -> the existing TimeDial dialog (never a text-list time picker)
    val (dialIdx, dialIsStart) = dialFor
    if (dialIdx >= 0 && dialIdx < rule.conditions.size) {
        val tw = rule.conditions[dialIdx] as? Condition.TimeWindow
        if (tw != null) {
            val m = if (dialIsStart) tw.startMin else tw.endMin
            TimeDialDialog(
                title = stringResource(if (dialIsStart) R.string.rules_dial_from
                                       else R.string.rules_dial_to),
                initialHours = m / 60, initialMinutes = m % 60,
                onPick = { newMin ->
                    setCondition(dialIdx, if (dialIsStart) tw.copy(startMin = newMin)
                        else tw.copy(endMin = newMin))
                    dialFor = -1 to false
                },
                onClose = { dialFor = -1 to false })
        }
    }
}

// ---- inline condition editors ----

@Composable
private fun ConditionEditor(c: Condition, onChange: (Condition) -> Unit,
                            onDial: (isStart: Boolean) -> Unit, onRemove: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (c) {
            is Condition.TimeWindow -> {
                NtRow(onClick = { onDial(true) }) {
                    MainLabel(stringResource(R.string.rules_from))
                    Text(RuleSummary.hhmm(c.startMin), style = MaterialTheme.typography.labelMedium,
                        fontFamily = GeistMono, color = Dim)
                    Text(">", style = MaterialTheme.typography.labelLarge, color = Dim)
                }
                NtRow(onClick = { onDial(false) }) {
                    MainLabel(stringResource(R.string.rules_to))
                    Text(RuleSummary.hhmm(c.endMin), style = MaterialTheme.typography.labelMedium,
                        fontFamily = GeistMono, color = Dim)
                    Text(">", style = MaterialTheme.typography.labelLarge, color = Dim)
                }
                DayPills(c.days) { d -> onChange(c.copy(days = d)) }
            }
            is Condition.ScreenState -> Segmented(
                listOf(stringResource(R.string.rules_screen_off),
                    stringResource(R.string.rules_screen_locked),
                    stringResource(R.string.rules_screen_unlocked)),
                ScreenMode.entries.indexOf(c.mode)) { i -> onChange(c.copy(ScreenMode.entries[i])) }
            is Condition.RingerMode -> Segmented(
                listOf(stringResource(R.string.rules_ringer_normal),
                    stringResource(R.string.rules_ringer_vibrate),
                    stringResource(R.string.rules_ringer_silent)),
                listOf(0, 1, 2).indexOf(c.mode)) { i -> onChange(c.copy(listOf(0, 1, 2)[i])) }
            is Condition.BatteryUnder -> PctStepper(c.pct) { onChange(c.copy(it)) }
            is Condition.BatteryAbove -> PctStepper(c.pct) { onChange(c.copy(it)) }
            is Condition.AppOpen -> PackagesField(c.packages) { onChange(c.copy(it)) }
            is Condition.ScreenTimeNoBreak -> {
                PackagesField(c.packages) { onChange(c.copy(packages = it)) }
                PctStepper(c.minMinutes, label = stringResource(R.string.rules_min_minutes),
                    step = 5, lo = 1, hi = 480) { onChange(c.copy(minMinutes = it)) }
            }
            else -> SwitchRow(
                stringResource(
                    when (c) {
                        is Condition.Dnd -> R.string.rules_dnd
                        is Condition.Charging -> R.string.rules_charging_yes
                        is Condition.Headphones -> R.string.rules_headphones
                        is Condition.BtAudio -> R.string.rules_bt_audio
                        else -> R.string.rules_enabled_label
                    }),
                checked = when (c) {
                    is Condition.Dnd -> c.on
                    is Condition.Charging -> c.yes
                    is Condition.Headphones -> c.connected
                    is Condition.BtAudio -> c.connected
                    else -> true
                },
                onChecked = { on ->
                    onChange(
                        when (c) {
                            is Condition.Dnd -> c.copy(on = on)
                            is Condition.Charging -> c.copy(yes = on)
                            is Condition.Headphones -> c.copy(connected = on)
                            is Condition.BtAudio -> c.copy(connected = on)
                            else -> c
                        })
                })
        }
        Text(stringResource(R.string.rules_remove),
            style = MaterialTheme.typography.labelMedium, color = Dim,
            modifier = Modifier.padding(start = 4.dp).clickable(onClick = onRemove))
    }
}

/** 7 day pills (ISO 1=MON..7=SUN); all off = every day. */
@Composable
private fun DayPills(days: Set<Int>, onChange: (Set<Int>) -> Unit) {
    val labels = listOf("M", "T", "W", "T", "F", "S", "S")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, l ->
            val day = i + 1
            val on = days.contains(day)
            Box(Modifier.weight(1f)
                .background(if (on) White else SurfaceHigh, RoundedCornerShape(50))
                .clickable {
                    val next = days.toMutableSet()
                    if (on) next.remove(day) else next.add(day)
                    onChange(next)
                }
                .padding(vertical = 10.dp), Alignment.Center) {
                Text(l, style = MaterialTheme.typography.labelSmall,
                    color = if (on) Black else Dim)
            }
        }
    }
    Text(stringResource(R.string.rules_days_helper),
        style = MaterialTheme.typography.bodySmall, color = Dim,
        modifier = Modifier.padding(start = 4.dp))
}

/** − value + stepper, Geist Mono, 1..100 % (or a custom range for minutes). */
@Composable
private fun PctStepper(value: Int, label: String = stringResource(R.string.rules_pct),
                       step: Int = 5, lo: Int = 5, hi: Int = 100, onChange: (Int) -> Unit) =
    NtRow {
        MainLabel(label)
        StepGlyph("−") { onChange((value - step).coerceAtLeast(lo)) }
        Text("$value", style = MaterialTheme.typography.labelLarge, fontFamily = GeistMono, color = White)
        StepGlyph("+") { onChange((value + step).coerceAtMost(hi)) }
    }

@Composable
private fun StepGlyph(glyph: String, onClick: () -> Unit) =
    Box(Modifier.size(32.dp).background(Color.Transparent, PillShape)
        .border(1.dp, Hairline, PillShape).clickable(onClick = onClick), Alignment.Center) {
        Text(glyph, style = MaterialTheme.typography.titleMedium, color = Dim)
    }

@Composable
private fun PackagesField(packages: List<String>, onChange: (List<String>) -> Unit) {
    var text by remember(packages) { mutableStateOf(packages.joinToString(",")) }
    OutlinedTextField(
        value = text, onValueChange = {
            text = it
            val pkgs = it.split(',', ';').map { s -> s.trim() }.filter { s -> s.isNotEmpty() }
            if (pkgs.isNotEmpty()) onChange(pkgs)
        },
        placeholder = { Text(stringResource(R.string.rules_packages_hint), color = Dim,
            style = MaterialTheme.typography.bodyMedium) },
        singleLine = true,
        textStyle = MaterialTheme.typography.labelMedium.copy(fontFamily = GeistMono, color = White),
        shape = PillShape, modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Hairline, unfocusedBorderColor = Hairline,
            focusedTextColor = White, unfocusedTextColor = White, cursorColor = White))
}

// ---- sheets ----

private enum class AddType { TIME, SCREEN, FACEDOWN, DND, RINGER, BATU, BATA, CHG, SAVER, HP, BT, WIFI, APP, USE, TRIG, ASK }

@Composable
private fun addTypeLabel(t: AddType): String = stringResource(when (t) {
    AddType.TIME -> R.string.rules_cond_time
    AddType.SCREEN -> R.string.rules_cond_screen
    AddType.FACEDOWN -> R.string.rules_cond_facedown
    AddType.DND -> R.string.rules_cond_dnd
    AddType.RINGER -> R.string.rules_cond_ringer
    AddType.BATU -> R.string.rules_cond_bat_under
    AddType.BATA -> R.string.rules_cond_bat_above
    AddType.CHG -> R.string.rules_cond_charging
    AddType.SAVER -> R.string.rules_cond_saver
    AddType.HP -> R.string.rules_cond_headphones
    AddType.BT -> R.string.rules_cond_bt
    AddType.WIFI -> R.string.rules_cond_wifi
    AddType.APP -> R.string.rules_cond_app
    AddType.USE -> R.string.rules_cond_usetime
    AddType.TRIG -> R.string.rules_cond_trig
    AddType.ASK -> R.string.rules_cond_ask
})

private fun defaultCondition(t: AddType): Condition = when (t) {
    AddType.TIME -> Condition.TimeWindow(22 * 60, 7 * 60, emptySet())
    AddType.SCREEN -> Condition.ScreenState(ScreenMode.OFF)
    AddType.FACEDOWN -> Condition.FaceDown
    AddType.DND -> Condition.Dnd(true)
    AddType.RINGER -> Condition.RingerMode(2)
    AddType.BATU -> Condition.BatteryUnder(20)
    AddType.BATA -> Condition.BatteryAbove(80)
    AddType.CHG -> Condition.Charging(true)
    AddType.SAVER -> Condition.BatterySaver
    AddType.HP -> Condition.Headphones(true)
    AddType.BT -> Condition.BtAudio(true)
    AddType.WIFI -> Condition.OnWifi
    AddType.APP -> Condition.AppOpen(listOf("com.android.chrome"))
    AddType.USE -> Condition.ScreenTimeNoBreak(listOf("com.android.chrome"), 30, 1)
    AddType.TRIG -> Condition.TriggerPlaying
    AddType.ASK -> Condition.AppAsking
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddConditionSheet(existing: List<Condition>, onDismiss: () -> Unit,
                              onPick: (Condition) -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState,
        containerColor = Surface, scrimColor = Color.Black.copy(alpha = 0.6f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), dragHandle = null) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Kicker(stringResource(R.string.rules_add_condition),
                Modifier.padding(top = 20.dp, bottom = 8.dp))
            AddType.entries.forEach { t ->
                NtRow(onClick = { onPick(defaultCondition(t)) }) {
                    MainLabel(addTypeLabel(t))
                    Text(">", style = MaterialTheme.typography.labelLarge, color = Dim)
                }
            }
        }
    }
    // existing-condition types stay pickable; the engine ANDs and rejects >6 at validate.
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RuleActionSheet(current: List<RuleAction>, onDismiss: () -> Unit,
                            onPick: (RuleAction) -> Unit, onB2: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState,
        containerColor = Surface, scrimColor = Color.Black.copy(alpha = 0.6f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), dragHandle = null) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Kicker(stringResource(R.string.rules_kicker_action),
                Modifier.padding(top = 20.dp, bottom = 8.dp))
            val options: List<Pair<String, () -> Unit>> = listOf(
                stringResource(R.string.rules_act_design) to
                    { onPick(RuleAction.ShowDesign("", false)) },
                stringResource(R.string.rules_act_frame) to
                    { onPick(RuleAction.PresetFrame("")) },
                stringResource(R.string.rules_act_off) to { onPick(RuleAction.MatrixOff) },
                stringResource(R.string.rules_act_quiet) to { onPick(RuleAction.KeepAlertsQuiet) },
                stringResource(R.string.rules_act_b2) to onB2,
            )
            options.forEach { (label, act) ->
                val sel = when (label) {
                    stringResource(R.string.rules_act_off) -> current.any { it is RuleAction.MatrixOff }
                    stringResource(R.string.rules_act_quiet) -> current.any { it is RuleAction.KeepAlertsQuiet }
                    stringResource(R.string.rules_act_b2) -> current.any { it is RuleAction.RunAction }
                    stringResource(R.string.rules_act_design) -> current.any { it is RuleAction.ShowDesign }
                    else -> current.any { it is RuleAction.PresetFrame }
                }
                NtRow(onClick = act) {
                    MainLabel(label)
                    Text(if (sel) "✓" else ">", style = MaterialTheme.typography.labelLarge, color = Dim)
                }
            }
        }
    }
}

// ---- row labels for the editor (from the parsed condition, not per-row strings) ----

@Composable
private fun conditionName(c: Condition): String = stringResource(when (c) {
    is Condition.TimeWindow -> R.string.rules_cond_time
    is Condition.ScreenState -> R.string.rules_cond_screen
    is Condition.FaceDown -> R.string.rules_cond_facedown
    is Condition.Dnd -> R.string.rules_cond_dnd
    is Condition.RingerMode -> R.string.rules_cond_ringer
    is Condition.BatteryUnder -> R.string.rules_cond_bat_under
    is Condition.BatteryAbove -> R.string.rules_cond_bat_above
    is Condition.Charging -> R.string.rules_cond_charging
    is Condition.BatterySaver -> R.string.rules_cond_saver
    is Condition.Headphones -> R.string.rules_cond_headphones
    is Condition.BtAudio -> R.string.rules_cond_bt
    is Condition.OnWifi -> R.string.rules_cond_wifi
    is Condition.AppOpen -> R.string.rules_cond_app
    is Condition.ScreenTimeNoBreak -> R.string.rules_cond_usetime
    is Condition.TriggerPlaying -> R.string.rules_cond_trig
    is Condition.AppAsking -> R.string.rules_cond_ask
})

@Composable
private fun conditionValue(c: Condition): String = when (c) {
    is Condition.TimeWindow -> RuleSummary.conditionLabel(c)
    is Condition.ScreenState -> RuleSummary.conditionLabel(c)
    is Condition.Dnd -> if (c.on) stringResource(R.string.rules_on) else stringResource(R.string.rules_off)
    is Condition.Charging -> if (c.yes) stringResource(R.string.rules_yes) else stringResource(R.string.rules_no)
    is Condition.Headphones -> if (c.connected) stringResource(R.string.rules_yes) else stringResource(R.string.rules_no)
    is Condition.BtAudio -> if (c.connected) stringResource(R.string.rules_yes) else stringResource(R.string.rules_no)
    else -> RuleSummary.conditionLabel(c)
}

// /wp:b3ui-rules
