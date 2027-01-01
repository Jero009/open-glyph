package com.jero009.openglyph.ui

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Uppercase kicker label: Geist Mono 12 sp, 0.16 em tracking, dim ink - kickers and numerals only. */
@Composable
fun Kicker(text: String, modifier: Modifier = Modifier, color: Color = Dim) =
    Text(text.uppercase(), style = MaterialTheme.typography.labelLarge.copy(fontFamily = GeistMono),
        color = color, modifier = modifier)

/** Light haptic tick through the view's haptic feedback path (2.15.2). Respects the system
 *  touch-feedback setting and needs no VIBRATE permission; no-ops where unsupported. */
internal fun View.hapticTick(kind: Int = HapticFeedbackConstants.KEYBOARD_TAP) =
    performHapticFeedback(kind)

/** clickable + a haptic tick first: drop-in for Modifier.clickable on tap targets. */
internal fun Modifier.tickable(enabled: Boolean = true, onClickLabel: String? = null,
                               onClick: () -> Unit): Modifier = composed {
    val view = LocalView.current
    clickable(enabled = enabled, onClickLabel = onClickLabel) { view.hapticTick(); onClick() }
}

/** Page title: Geist sentence case, medium weight (v2.13: never uppercase, never mono). */
@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.headlineMedium, modifier = modifier)

/** Grouped card: surface #1A1A1A on black, 8 dp radius, borderless. */
@Composable
fun NtCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().background(Surface, CardShape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content)

/** Primary button: solid white fill, black ink, pill. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val view = LocalView.current
    Button(onClick = { view.hapticTick(); onClick() }, modifier.heightIn(min = 46.dp), enabled = enabled,
        shape = PillShape,
        colors = ButtonDefaults.buttonColors(containerColor = White, contentColor = Black, disabledContainerColor = SurfaceHigh, disabledContentColor = Dim)) {
        Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

/** Ghost button: flat SurfaceHigh pill, dim ink (v2.13: no borders anywhere). */
@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val view = LocalView.current
    Button(onClick = { view.hapticTick(); onClick() }, modifier.heightIn(min = 46.dp), enabled = enabled,
        shape = PillShape,
        colors = ButtonDefaults.buttonColors(containerColor = SurfaceHigh, contentColor = White,
            disabledContainerColor = SurfaceHigh, disabledContentColor = Dim)) {
        Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, color = Dim, textAlign = TextAlign.Center)
    }
}

@Composable
fun DestructiveButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val view = LocalView.current
    Button(onClick = { view.hapticTick(); onClick() }, modifier.heightIn(min = 46.dp), shape = PillShape,
        colors = ButtonDefaults.buttonColors(containerColor = SignalRed, contentColor = White)) {
        Text(text.uppercase(), style = MaterialTheme.typography.labelLarge)
    }
}

/** Uppercase section header row between groups. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) =
    Kicker(text, modifier.padding(top = 20.dp, start = 4.dp, bottom = 2.dp))

/** List row: 44 dp min height, optional sub line; whole row clickable. */
@Composable
fun NtRow(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) =
    Row(modifier.fillMaxWidth().heightIn(min = 44.dp)
        .then(if (onClick != null) Modifier.tickable(onClick = onClick) else Modifier)
        .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content)

@Composable
fun RowScope.MainLabel(label: String, sub: String? = null) = Column(Modifier.weight(1f)) {
    Text(label, style = MaterialTheme.typography.titleMedium, color = White)
    if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = Dim)
}

/** Switch in the Nothing inversion: white track, black knob when on; borderless when off. */
@Composable
fun NtSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val view = LocalView.current
    Switch(checked, { view.hapticTick(HapticFeedbackConstants.CONTEXT_CLICK); onCheckedChange(it) },
        colors = SwitchDefaults.colors(
            checkedTrackColor = White, checkedThumbColor = Black, checkedBorderColor = White,
            uncheckedTrackColor = SurfaceHigh, uncheckedThumbColor = Dim,
            uncheckedBorderColor = androidx.compose.ui.graphics.Color.Transparent))
}

/** Row with a switch; row click toggles too. */
@Composable
fun SwitchRow(label: String, sub: String? = null, checked: Boolean, onChecked: (Boolean) -> Unit, modifier: Modifier = Modifier) =
    NtRow(modifier) {
        MainLabel(label, sub)
        NtSwitch(checked, onChecked)
    }

/** Row that navigates somewhere: label, optional current value, tap target. */
@Composable
fun NavRow(label: String, value: String? = null, sub: String? = null, onClick: () -> Unit, modifier: Modifier = Modifier) =
    NtRow(modifier, onClick = onClick) {
        MainLabel(label, sub)
        if (value != null) Text(value, style = MaterialTheme.typography.labelMedium, color = Dim)
        Text(">", style = MaterialTheme.typography.labelLarge, color = Dim)
    }

/** Nothing segmented control: one dark track holds all slots; the selected slot is a solid
 *  white thumb pill that SLIDES to the new slot on selection (280 ms, FastOutSlowIn); the
 *  labels only recolor (v2.13 redesign, mockup: sliding segment). */
@Composable
fun Segmented(options: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth().background(Surface, RoundedCornerShape(50)).padding(4.dp)) {
        val gap = 4.dp
        val slot = (maxWidth - gap * (options.size - 1)) / options.size
        val thumbX by animateDpAsState((slot + gap) * selected,
            tween(280, easing = FastOutSlowInEasing), label = "segment-thumb")
        Box(Modifier.offset(x = thumbX).width(slot).height(36.dp).background(White, RoundedCornerShape(50)))
        Row(Modifier.height(36.dp), verticalAlignment = Alignment.CenterVertically) {
            options.forEachIndexed { i, o ->
                Box(Modifier.width(slot), contentAlignment = Alignment.Center) {
                    Text(o.uppercase(), style = MaterialTheme.typography.labelSmall,
                        color = if (i == selected) Black else Dim,
                        modifier = Modifier.tickable { onSelect(i) }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        textAlign = TextAlign.Center, maxLines = 1)
                }
            }
        }
    }
}

/** Value chip: Geist Mono digits in a SurfaceHigh pill (slider values, frame durations). */
@Composable
fun Chip(text: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) =
    Text(text, style = MaterialTheme.typography.labelMedium, color = White,
        modifier = modifier.background(SurfaceHigh, PillShape)
            .then(if (onClick != null) Modifier.tickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 4.dp))

/** Labelled slider with the value in a chip. */
@Composable
fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String,
              modifier: Modifier = Modifier, steps: Int = 0, onChange: (Float) -> Unit) =
    Column(modifier.fillMaxWidth()) {
        NtRow(Modifier.padding(vertical = 0.dp)) {
            MainLabel(label)
            Chip(valueText)
        }
        Slider(value, onChange, valueRange = range, steps = steps, modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(
                thumbColor = White, activeTrackColor = White, inactiveTrackColor = SurfaceHigh))
    }
