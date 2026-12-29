package com.jero009.openglyph.text

import android.content.Context
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.ui.Black
import com.jero009.openglyph.ui.Dim
import com.jero009.openglyph.ui.GeistMono
import com.jero009.openglyph.ui.Hairline
import com.jero009.openglyph.ui.Kicker
import com.jero009.openglyph.ui.PillShape
import com.jero009.openglyph.ui.Segmented
import com.jero009.openglyph.ui.SignalRed
import com.jero009.openglyph.ui.SurfaceHigh
import com.jero009.openglyph.ui.SwitchRow
import com.jero009.openglyph.ui.White
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// wp:b6m2-text
// WP-B6-M2 text tool screen per the approved b6-text mockup, hosted from ToolDetailScreen
// ("text" when-branch). Consumes the M1 pure core (Fonts/Scroll/TextFrame) - the preview
// composes M1 frames on every state change; the on-matrix push goes through
// MatrixController only (SDK marquee for the L direction behind the enable switch, M1
// scroll loop otherwise; app-mode style fallback is the same scroll compositing).

/** The dynamic-word insert chips, in mockup order; tap appends the word to the template. */
val TEXT_CHIPS = listOf("{sender}", "%battery", "{time}")

/** Current battery percent, 100 when the property is unavailable (no crash, no guess). */
fun batteryPct(ctx: Context): Int = runCatching {
    val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    val v = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    if (v in 1..100) v else 100
}.getOrDefault(100)

/** HH:MM 24h clock string for the {time} word (the M1 substitution value). */
fun clockHHMM(): String = SimpleDateFormat("HH:mm", Locale.US).format(Date())

/**
 * The shared 13x13 dot-matrix live preview (MatrixPreview from the mockup): dim dots at
 * 10% white, lit dots full white, rendered straight from an M1 Frame. Plain composable so
 * B1/B4 SHOW-text UIs can reuse it later; no per-screen rendering.
 */
@Composable
fun MatrixPreview(frame: Frame?, n: Int = 13, modifier: Modifier = Modifier) {
    Box(modifier
        .aspectRatio(1f)
        .background(Black, RoundedCornerShape(16.dp))
        .border(1.dp, Hairline, RoundedCornerShape(16.dp))) {
        Canvas(Modifier.fillMaxSize().padding(10.dp)) {
            val cell = size.width / n
            for (y in 0 until n) for (x in 0 until n) {
                val lit = frame != null && frame[y * n + x] > 0
                drawCircle(
                    color = if (lit) White else White.copy(alpha = 0.10f),
                    radius = cell * 0.32f,
                    center = Offset((x + 0.5f) * cell, (y + 0.5f) * cell))
            }
        }
    }
}

@Composable
fun TextControls(ctx: Context) {
    var text by remember { mutableStateOf(TextStore.text(ctx)) }
    var fontIx by remember { mutableStateOf(if (TextStore.fontIsDot(ctx)) 1 else 0) }
    var dirIx by remember { mutableStateOf(dirOptionIndex(TextStore.dir(ctx))) }
    var speed by remember { mutableStateOf(TextStore.speed(ctx)) }
    var enabled by remember { mutableStateOf(TextStore.enabled(ctx)) }
    var lastChip by remember { mutableStateOf<Int?>(null) }
    var preview by remember { mutableStateOf<Frame?>(null) }

    val font = if (fontIx == 1) DOT else PIXEL
    val dir = dirFor(dirIx)

    fun render(template: String): String? = substitute(template, TEXT_CHIPS[0], batteryPct(ctx), clockHHMM())

    fun setTemplate(v: String) {
        // The budget is POST-substitution (M1 TextFrame cap): reject input that would
        // overflow once {sender}/%battery/{time} are filled in.
        if (!overBudget(v, TEXT_CHIPS[0], batteryPct(ctx), clockHHMM())) {
            text = v
            TextStore.setText(ctx, v)
        }
    }

    fun insertChip(ix: Int) = setTemplate(text + TEXT_CHIPS[ix])

    // LIVE PREVIEW: compose M1 frames from the current state on every change.
    LaunchedEffect(text, fontIx, dirIx, speed) {
        val n = MatrixController.matrixLength()
        var t = 0L
        while (true) {
            val s = render(text)
            preview = if (s == null) null else scroll(s, font, dir, speedDotsPerSec(speed), t, n)
            val tick = previewTickMs(speed)
            delay(tick)
            t += tick
        }
    }

    DisposableEffect(Unit) { onDispose { MatrixController.stopTextMarquee() } }

    // ON-MATRIX PUSH (behind the enable switch, like the other tools): SDK marquee when
    // the path fits (L direction), the M1 scroll loop through showToy otherwise.
    LaunchedEffect(enabled, text, fontIx, dirIx, speed) {
        MatrixController.stopTextMarquee()
        if (!enabled) return@LaunchedEffect
        val n = MatrixController.matrixLength()
        var pushed = ""
        var t = 0L
        while (true) {
            val s = render(text)
            if (s == null) {
                MatrixController.stopTextMarquee()
            } else if (usesSdkMarquee(dir)) {
                if (s != pushed) { MatrixController.showTextMarquee(s); pushed = s }
            } else {
                MatrixController.showToy(scroll(s, font, dir, speedDotsPerSec(speed), t, n))
                t += previewTickMs(speed)
            }
            delay(500L)
        }
    }

    // TOOL ENABLED (mockup bottom switch row): own wp:b6m2_ key, not data/Settings.kt.
    SwitchRow(stringResource(R.string.text_tool_enabled),
        stringResource(R.string.text_tool_enabled_sub),
        checked = enabled,
        onChecked = { on -> enabled = on; TextStore.setEnabled(ctx, on) })

    // TEXT
    Kicker(stringResource(R.string.text_kicker_text), Modifier.padding(start = 4.dp), color = White)
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = ::setTemplate,
            placeholder = { Text(stringResource(R.string.text_field_hint), color = Dim,
                style = MaterialTheme.typography.bodyMedium) },
            singleLine = true,
            textStyle = MaterialTheme.typography.labelMedium.copy(fontFamily = GeistMono, color = White),
            shape = PillShape,
            modifier = Modifier.weight(1f),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Hairline, unfocusedBorderColor = Hairline,
                focusedTextColor = White, unfocusedTextColor = White, cursorColor = White))
        Spacer(Modifier.height(8.dp))
        Text("%d/16".format(substitutedCount(text, TEXT_CHIPS[0], batteryPct(ctx), clockHHMM())),
            style = MaterialTheme.typography.labelMedium, fontFamily = GeistMono,
            color = if (overBudget(text, TEXT_CHIPS[0], batteryPct(ctx), clockHHMM())) SignalRed else Dim,
            modifier = Modifier.padding(start = 8.dp))
    }
    Text(stringResource(R.string.text_dynamic_helper),
        style = MaterialTheme.typography.bodySmall, color = Dim,
        modifier = Modifier.padding(start = 4.dp))
    // DYNAMIC WORD CHIPS: the last-inserted chip carries the red border (accent budget).
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TEXT_CHIPS.forEachIndexed { ix, chip ->
            val bg = if (lastChip == ix) SurfaceHigh else Color.Transparent
            Text(chip.uppercase(Locale.US),
                style = MaterialTheme.typography.labelMedium, fontFamily = GeistMono,
                color = if (lastChip == ix) White else Dim,
                modifier = Modifier
                    .background(bg, PillShape)
                    .border(1.dp, if (lastChip == ix) SignalRed else Hairline, PillShape)
                    .clickable { lastChip = ix; insertChip(ix) }
                    .padding(horizontal = 12.dp, vertical = 6.dp))
        }
    }

    // FONT
    Kicker(stringResource(R.string.text_kicker_font), Modifier.padding(start = 4.dp), color = White)
    Segmented(listOf(stringResource(R.string.text_font_pixel), stringResource(R.string.text_font_dot)),
        selected = fontIx) { ix -> fontIx = ix; TextStore.setFontIsDot(ctx, ix == 1) }
    Text(stringResource(R.string.text_font_helper),
        style = MaterialTheme.typography.bodySmall, color = Dim,
        modifier = Modifier.padding(start = 4.dp))

    // DIRECTION
    Kicker(stringResource(R.string.text_kicker_direction), Modifier.padding(start = 4.dp), color = White)
    Segmented(listOf(
        stringResource(R.string.text_dir_lr), stringResource(R.string.text_dir_rl),
        stringResource(R.string.text_dir_tb), stringResource(R.string.text_dir_bt)),
        selected = dirIx) { ix -> dirIx = ix; TextStore.setDir(ctx, dirFor(ix)) }

    // SPEED: 5 discrete ticks feeding Scroll.kt's speed parameter.
    Kicker(stringResource(R.string.text_kicker_speed), Modifier.padding(start = 4.dp), color = White)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.text_speed_slow),
            style = MaterialTheme.typography.labelSmall, color = Dim)
        Segmented((1..5).map { it.toString() }, selected = speed - 1, modifier = Modifier.weight(1f)) {
            ix -> speed = ix + 1; TextStore.setSpeed(ctx, ix + 1) }
        Text(stringResource(R.string.text_speed_fast),
            style = MaterialTheme.typography.labelSmall, color = Dim)
    }
    Text("%d dots/s".format(speedDotsPerSec(speed)),
        style = MaterialTheme.typography.labelMedium, fontFamily = GeistMono, color = Dim,
        modifier = Modifier.padding(start = 4.dp))

    // LIVE PREVIEW + MARQUEE status line (red dot = the live path indicator).
    Kicker(stringResource(R.string.text_kicker_preview), Modifier.padding(start = 4.dp), color = White)
    MatrixPreview(preview, modifier = Modifier.fillMaxWidth())
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.height(8.dp).aspectRatio(1f).background(SignalRed, PillShape))
        Text(
            if (usesSdkMarquee(dir)) stringResource(R.string.text_status_marquee, speedDotsPerSec(speed))
            else stringResource(R.string.text_status_scroll, speedDotsPerSec(speed)),
            style = MaterialTheme.typography.labelMedium, fontFamily = GeistMono, color = Dim,
            modifier = Modifier.padding(start = 6.dp))
    }
}
// /wp:b6m2-text
