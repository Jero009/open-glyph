package com.jero009.openglyph.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.designs.Designs
import androidx.compose.foundation.Image
import com.jero009.openglyph.ui.Black
import com.jero009.openglyph.ui.Dim
import com.jero009.openglyph.ui.DesignPreview
import com.jero009.openglyph.ui.GhostButton
import com.jero009.openglyph.ui.Hairline
import com.jero009.openglyph.ui.Kicker
import com.jero009.openglyph.ui.MainLabel
import com.jero009.openglyph.ui.NtCard
import com.jero009.openglyph.ui.NtRow
import com.jero009.openglyph.ui.OpenGlyphTheme
import com.jero009.openglyph.ui.PrimaryButton
import com.jero009.openglyph.ui.Segmented
import com.jero009.openglyph.ui.SwitchRow
import com.jero009.openglyph.ui.White
import com.jero009.openglyph.ui.nameOf

/** Configure activity for the Glyph art widget (fully resizable 1x1..4x4):
 * design + LOOKS (LED colour, off-LEDs, background, roundness, invert, brightness range)
 * + ANIMATION (Always / On tap / Never) + TAP ACTION (incl. folder). */
class GlyphWidgetConfigure : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        setContent {
            OpenGlyphTheme {
                ConfigureScreen(id,
                    onSave = {
                        GlyphWidget.setFullOptions(this, id, it)
                        GlyphWidget.update(this)
                        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                        finish()
                    },
                    onCancel = { finish() })
            }
        }
    }
}

private fun cycle(ordinal: Int, size: Int): Int = (ordinal + 1) % size

@Composable
private fun ConfigureScreen(id: Int, onSave: (Options) -> Unit, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    val legacy = OptionsStore.read(ctx, id)
    var design by remember { mutableStateOf(GlyphWidget.currentDesignId(ctx, id)) }
    var looks by remember { mutableStateOf(legacy?.looks ?: GlyphWidget.looksFor(ctx, id)) }
    var anim by remember { mutableStateOf(legacy?.anim ?: AnimMode.ALWAYS) }
    var restFrame by remember { mutableStateOf(legacy?.restFrame ?: 0) }
    var action by remember { mutableStateOf(legacy?.action ?: TapAction.NEXT_DESIGN) }
    var target by remember { mutableStateOf(legacy?.target ?: "") }
    val designs = Designs.all + Designs.customDesigns(ctx)

    // Live preview: the ACTUAL design's current frame through the real looks options.
    val preview = remember(design, looks, anim, restFrame) {
        val d = Designs.resolve(ctx, design) ?: Designs.all.first()
        val now = java.time.LocalDateTime.now()
        val tick = GlyphWidget.animTick(anim, now.hour * 60 + now.minute, restFrame)
        d.render(13, tick, now)
    }

    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Kicker(stringResource(R.string.widget_cfg_kicker))
        Text(stringResource(R.string.glyph_widget_label),
            style = MaterialTheme.typography.headlineMedium, color = White)
        Text(stringResource(R.string.widget_cfg_resize_hint),
            style = MaterialTheme.typography.labelSmall)

        // PREVIEW (live renderer surface, honours LOOKS; invert flips it live)
        NtCard {
            Kicker(stringResource(R.string.widget_cfg_preview))
            Image(GlyphWidget.bitmap(preview, looks).asImageBitmap(), contentDescription = null,
                Modifier.fillMaxWidth().padding(vertical = 8.dp))
        }

        // DESIGN
        NtCard {
            Kicker(stringResource(R.string.glyph_widget_design))
            designs.forEach { d ->
                NtRow(onClick = { design = d.id }) {
                    DesignPreview(d, 40.dp,
                        Modifier.border(1.dp, if (design == d.id) White else Hairline, RoundedCornerShape(50)))
                    MainLabel(nameOf(d, ctx))
                }
            }
        }

        // LOOKS
        NtCard {
            Kicker(stringResource(R.string.widget_cfg_looks))
            NtRow(onClick = { looks = looks.copy(ledMode = LedColorMode.entries[cycle(looks.ledMode.ordinal, LedColorMode.entries.size)]) }) {
                MainLabel(stringResource(R.string.widget_looks_led))
                Text(ledName(looks.ledMode), style = MaterialTheme.typography.labelSmall, color = White)
            }
            if (looks.ledMode == LedColorMode.CUSTOM) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0xFFFFFFFF, 0xFFD71921, 0xFF6FCF97, 0xFF56CCF2, 0xFFF2994A).forEach { c ->
                        Box2(Modifier.size(28.dp).background(androidx.compose.ui.graphics.Color(c))
                            .border(1.dp, if (looks.customLed == c.toInt()) White else Hairline, RoundedCornerShape(50))
                            .clickable { looks = looks.copy(ledMode = LedColorMode.CUSTOM, customLed = c.toInt()) })
                    }
                }
            }
            NtRow(onClick = { looks = looks.copy(offStyle = OffDotStyle.entries[cycle(looks.offStyle.ordinal, OffDotStyle.entries.size)]) }) {
                MainLabel(stringResource(R.string.widget_looks_off))
                Text(offName(looks.offStyle), style = MaterialTheme.typography.labelSmall, color = White)
            }
            NtRow(onClick = { looks = looks.copy(bgAlpha = cycle255(looks.bgAlpha)) }) {
                MainLabel(stringResource(R.string.widget_looks_bg))
                Text(ctx.getString(R.string.widget_looks_bg_value,
                    hex(looks.background), looks.bgAlpha * 100 / 255),
                    style = MaterialTheme.typography.labelSmall, color = White)
            }
            NtRow(onClick = { looks = looks.copy(background = cycle(looks.background, 2)) }) {
                MainLabel(stringResource(R.string.widget_looks_bg_colour))
                Text(if (looks.background == 0) stringResource(R.string.widget_looks_black)
                else stringResource(R.string.widget_looks_white),
                    style = MaterialTheme.typography.labelSmall, color = White)
            }
            NtRow(onClick = { looks = looks.copy(cornerTick = cycle(looks.cornerTick, 4)) }) {
                MainLabel(stringResource(R.string.widget_looks_corner))
                Text("● ● ● ●".let { marks -> marks.take(looks.cornerTick + 1).ifBlank { "·" } },
                    style = MaterialTheme.typography.labelSmall, color = White)
            }
            SwitchRow(stringResource(R.string.widget_looks_invert),
                sub = stringResource(R.string.widget_looks_invert_sub),
                checked = looks.invert, onChecked = { looks = looks.copy(invert = it) })
            StepperRow(stringResource(R.string.widget_looks_bmin), looks.brightnessMin) {
                looks = looks.copy(brightnessMin = it.coerceIn(0, looks.brightnessMax)) }
            StepperRow(stringResource(R.string.widget_looks_bmax), looks.brightnessMax) {
                looks = looks.copy(brightnessMax = it.coerceIn(looks.brightnessMin, 100)) }
        }

        // ANIMATION
        NtCard {
            Kicker(stringResource(R.string.widget_cfg_animation))
            Segmented(listOf(
                stringResource(R.string.widget_anim_always),
                stringResource(R.string.widget_anim_tap),
                stringResource(R.string.widget_anim_never)), anim.ordinal) {
                anim = AnimMode.entries[it]
            }
            if (anim == AnimMode.NEVER) {
                StepperRow(stringResource(R.string.widget_anim_rest_frame), restFrame) {
                    restFrame = it.coerceAtLeast(0) }
            }
        }

        // TAP ACTION
        NtCard {
            Kicker(stringResource(R.string.widget_cfg_action))
            Segmented(listOf(
                stringResource(R.string.widget_action_next),
                stringResource(R.string.widget_action_aod),
                stringResource(R.string.widget_action_folder)), action.ordinal.coerceIn(0, 2).let {
                // segmented shows the 3 widget-local actions; app/link/none below
                when (action) {
                    TapAction.NEXT_DESIGN -> 0
                    TapAction.SEND_ALWAYS_ON -> 1
                    TapAction.FOLDER -> 2
                    else -> -1
                }
            }) {
                action = when (it) {
                    0 -> TapAction.NEXT_DESIGN
                    1 -> TapAction.SEND_ALWAYS_ON
                    else -> TapAction.FOLDER
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Segmented(listOf(stringResource(R.string.widget_action_none),
                    stringResource(R.string.widget_action_app),
                    stringResource(R.string.widget_action_link)),
                    when (action) {
                        TapAction.NONE -> 0
                        TapAction.OPEN_APP -> 1
                        TapAction.OPEN_LINK -> 2
                        else -> -1
                    }, Modifier.weight(1f)) {
                    action = when (it) {
                        0 -> TapAction.NONE
                        1 -> TapAction.OPEN_APP
                        else -> TapAction.OPEN_LINK
                    }
                }
            }
            if (action == TapAction.OPEN_APP || action == TapAction.OPEN_LINK) {
                Text(stringResource(if (action == TapAction.OPEN_APP)
                    R.string.widget_action_app_hint else R.string.widget_action_link_hint),
                    style = MaterialTheme.typography.labelSmall, color = White)
                androidx.compose.material3.OutlinedTextField(
                    value = target, onValueChange = { target = it },
                    Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.labelSmall, singleLine = true)
            }
            if (action == TapAction.FOLDER) {
                NtRow(onClick = { ctx.startActivity(FolderActivity.intent(ctx, id)) }) {
                    MainLabel(stringResource(R.string.widget_folder))
                    Text(ctx.getString(R.string.widget_folder_count,
                        FolderStore.shortcuts(ctx, id).size),
                        style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // ROTATION (WP-B11: pack schedule via JobScheduler / USER_PRESENT, Settings accessors)
        NtCard {
            Kicker(stringResource(R.string.widget_cfg_rotation))
            var mode by remember { mutableStateOf(com.jero009.openglyph.data.Settings.widgetRotationMode(ctx, id)) }
            var pack by remember { mutableStateOf(com.jero009.openglyph.data.Settings.widgetRotationPack(ctx, id)) }
            SwitchRow(stringResource(R.string.widget_rotation_enabled),
                sub = stringResource(R.string.widget_rotation_enabled_sub),
                checked = mode != RotationSchedule.MODE_OFF,
                onChecked = { on ->
                    mode = if (on) RotationSchedule.MODE_HOURLY else RotationSchedule.MODE_OFF
                    com.jero009.openglyph.data.Settings.setWidgetRotationMode(ctx, id, mode)
                })
            if (pack.isEmpty()) {
                NtRow(onClick = {
                    pack = designs.map { it.id }
                    com.jero009.openglyph.data.Settings.setWidgetRotationPack(ctx, id, pack)
                }) {
                    MainLabel(stringResource(R.string.widget_rotation_pack))
                    Text(stringResource(R.string.widget_rotation_pack_empty),
                        style = MaterialTheme.typography.labelSmall, color = White)
                }
            } else {
                NtRow(onClick = {}) {
                    MainLabel(stringResource(R.string.widget_rotation_pack))
                    Text(ctx.getString(R.string.widget_rotation_pack_count, pack.size),
                        style = MaterialTheme.typography.labelSmall, color = White)
                }
            }
            if (mode != RotationSchedule.MODE_OFF) {
                Segmented(listOf(
                    stringResource(R.string.widget_rotation_hourly),
                    stringResource(R.string.widget_rotation_daily),
                    stringResource(R.string.widget_rotation_unlock)),
                    when (mode) {
                        RotationSchedule.MODE_HOURLY -> 0
                        RotationSchedule.MODE_DAILY -> 1
                        else -> 2
                    }) {
                    mode = when (it) {
                        0 -> RotationSchedule.MODE_HOURLY
                        1 -> RotationSchedule.MODE_DAILY
                        else -> RotationSchedule.MODE_UNLOCK
                    }
                    com.jero009.openglyph.data.Settings.setWidgetRotationMode(ctx, id, mode)
                }
                // NEXT CHANGE: next design of the pack + the next boundary (or "next unlock").
                val nextId = com.jero009.openglyph.data.Settings.widgetRotationNextDesign(ctx, id)
                val nextDesign = nextId?.let { Designs.resolve(ctx, it) }
                NtRow(onClick = {}) {
                    MainLabel(stringResource(R.string.widget_rotation_next))
                    if (nextDesign != null) {
                        Text(nameOf(nextDesign, ctx),
                            style = MaterialTheme.typography.labelSmall, color = White)
                    }
                }
                if (nextDesign != null) {
                    val frame = remember(nextId) { nextDesign.render(13, 0, java.time.LocalDateTime.now()) }
                    Image(GlyphWidget.bitmap(frame, looks).asImageBitmap(), contentDescription = null,
                        Modifier.size(96.dp).align(Alignment.CenterHorizontally).padding(vertical = 4.dp))
                }
                val at = if (mode == RotationSchedule.MODE_UNLOCK) {
                    stringResource(R.string.widget_rotation_at_unlock)
                } else {
                    val nowMs = System.currentTimeMillis()
                    val nextMs = RotationSchedule.nextBoundaryMs(mode, nowMs,
                        RotationSchedule.zoneOffsetSeconds(nowMs))
                    java.time.Instant.ofEpochMilli(nextMs).atZone(java.time.ZoneId.systemDefault())
                        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
                }
                NtRow(onClick = {}) {
                    MainLabel(stringResource(R.string.widget_rotation_at))
                    Text(at, style = MaterialTheme.typography.labelSmall, color = White)
                }
            }
            Text(stringResource(R.string.widget_rotation_system),
                Modifier.fillMaxWidth().padding(top = 4.dp),
                color = Dim, style = MaterialTheme.typography.labelSmall)
        }

        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            PrimaryButton(stringResource(R.string.glyph_widget_save), {
                onSave(Options(design, looks, anim, restFrame, action, target))
            }, Modifier.weight(1f))
            GhostButton(stringResource(R.string.settings_cancel), { onCancel() }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Box2(modifier: Modifier) = androidx.compose.foundation.layout.Box(modifier)

@Composable
private fun StepperRow(label: String, value: Int, onSet: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        MainLabel(label)
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("−", Modifier.clickable { onSet(value - 5) }, color = White)
            Text("$value", color = White, style = MaterialTheme.typography.labelSmall)
            Text("+", Modifier.clickable { onSet(value + 5) }, color = White)
        }
    }
}

private fun cycle255(v: Int): Int {
    val steps = intArrayOf(0, 64, 128, 191, 255)
    val i = steps.indexOf(v).let { if (it < 0) 0 else it }
    return steps[(i + 1) % steps.size]
}


private fun ledName(m: LedColorMode): String = when (m) {
    LedColorMode.WHITE -> "WHITE"; LedColorMode.BLACK -> "BLACK"
    LedColorMode.ACCENT -> "ACCENT"; LedColorMode.CUSTOM -> "CUSTOM"
}

private fun offName(s: OffDotStyle): String = when (s) {
    OffDotStyle.BLACK -> "BLACK"; OffDotStyle.DIM -> "DIM"; OffDotStyle.HIDDEN -> "HIDDEN"
}

private fun hex(rgb: Int): String = "%06X".format(rgb and 0xFFFFFF)
