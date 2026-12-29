package com.jero009.openglyph.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.jero009.openglyph.R
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// Pure dial math (JVM-testable): 00:00 at TOP, clockwise. 24 h ring = 15 deg/h,
// 60-tick minute ring = 6 deg/min.

/** Angle of minute [m] (0..59) on the 60-tick ring, degrees clockwise from top. */
fun angleOf(minutesOfHour: Int): Int = minutesOfHour * 6

/** Angle of hour [h] (0..23) on the 24-hour ring, degrees clockwise from top. */
fun angleOfHour(h: Int): Int = h * 15

/** Nearest minute for a clockwise-from-top angle, snapped to [snap] steps; 60 wraps to 0. */
fun minuteForAngle(deg: Double, snap: Int = 5): Int {
    val norm = (deg % 360.0 + 360.0) % 360.0
    val m = (norm / 6.0).roundToInt()
    val snapped = (m.toDouble() / snap).roundToInt() * snap
    return ((snapped % 60) + 60) % 60
}

/** Nearest hour (0..23) for a clockwise-from-top angle; 24 wraps to 0. */
fun hourForAngle(deg: Double): Int {
    val norm = (deg % 360.0 + 360.0) % 360.0
    return ((norm / 15.0).roundToInt()) % 24
}

/** Major tick (full ink, taller) every 5th tick of the 60-tick ring. */
fun tickMajor(i: Int): Boolean = i % 5 == 0

/** Clockwise-from-top angle (deg) of a pointer position relative to the box centre, or -1
 *  at the EXACT centre (dx = dy = 0): atan2(+0, -0.0) is 180 there and would jump the
 *  value to 12:00 / :30 on a tap on the big digits (audit A1). */
private fun pointerAngle(pos: Offset, size: IntSize): Double {
    val dx = (pos.x - size.width / 2f).toDouble()
    val dy = (pos.y - size.height / 2f).toDouble()
    if (dx == 0.0 && dy == 0.0) return -1.0
    return (Math.toDegrees(atan2(dx, -dy)) + 360.0) % 360.0
}

private fun ringPoint(cx: Float, cy: Float, r: Float, deg: Float) =
    Offset(cx + r * sin(Math.toRadians(deg.toDouble())).toFloat(),
        cy - r * cos(Math.toRadians(deg.toDouble())).toFloat())

/** Nothing Glyph Timer dial: 60-tick ring, SignalRed handle dot, Doto HH:MM centre.
 *  [editing] 0 = hours (15 deg steps), 1 = minutes ([snapMinutes] steps). Drag/tap on the
 *  ring re-angles the dot; never touches the other field. No animation on the dot. */
@Composable
fun TimeDial(hours: Int, minutes: Int, editing: Int,
             onChange: (hours: Int, minutes: Int) -> Unit,
             modifier: Modifier = Modifier, snapMinutes: Int = 5, hourMarks: Int = 24) {
    fun apply(pos: Offset, size: IntSize) {
        val deg = pointerAngle(pos, size)
        if (deg < 0) return
        if (editing == 0) onChange(hourForAngle(deg), minutes)
        else onChange(hours, minuteForAngle(deg, snapMinutes))
    }
    // TalkBack: the dial exposes its value; the SET TIME pill is a plain button (audit A2)
    Box(modifier.size(280.dp).semantics { contentDescription = "%02d:%02d".format(hours, minutes) },
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()
            .pointerInput(editing, snapMinutes) {
                detectDragGestures { change, _ ->
                    change.consume()
                    apply(change.position, size)
                }
            }
            .pointerInput(editing, snapMinutes) {
                detectTapGestures { pos -> apply(pos, size) }
            }
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val r = minOf(cx, cy) - 10.dp.toPx()
            val major = 16.dp.toPx()
            val minor = 12.dp.toPx()
            for (i in 0 until 60) {
                val deg = angleOf(i).toFloat()
                val len = if (tickMajor(i)) major else minor
                val color = if (tickMajor(i)) White else Dim
                drawLine(color, ringPoint(cx, cy, r - len, deg), ringPoint(cx, cy, r, deg),
                    strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
            }
            val dotDeg = if (editing == 0) angleOfHour(hours % hourMarks).toFloat()
            else angleOf(minutes).toFloat()
            drawCircle(SignalRed, radius = 10.dp.toPx(), center = ringPoint(cx, cy, r, dotDeg))
        }
        Text("%02d:%02d".format(hours, minutes),
            style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
            color = White, textAlign = TextAlign.Center)
    }
}

/** Modal dial time picker (Nothing Glyph Timer style): surface card, hairline border,
 *  no shadow; Kicker title, TimeDial, HOURS/MINUTES segmented pill, SET TIME pill.
 *  Outside tap / back dismisses via [onClose]. */
@Composable
fun TimeDialDialog(title: String, initialHours: Int, initialMinutes: Int,
                   onPick: (minutes: Int) -> Unit, onClose: () -> Unit) {
    var hours by remember { mutableIntStateOf(initialHours) }
    var minutes by remember { mutableIntStateOf(initialMinutes) }
    var editing by remember { mutableIntStateOf(0) }
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(Surface, CardShape)
                .border(1.dp, Hairline, CardShape)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Kicker(title, Modifier.padding(bottom = 16.dp), color = White)
            TimeDial(hours, minutes, editing, onChange = { h, m -> hours = h; minutes = m })
            Segmented(
                listOf(stringResource(R.string.dial_hours), stringResource(R.string.dial_minutes)),
                selected = editing,
                modifier = Modifier.padding(top = 20.dp, bottom = 12.dp),
                onSelect = { editing = it },
            )
            Button(
                onClick = { onPick(hours * 60 + minutes) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = PillShape,
                colors = ButtonDefaults.buttonColors(containerColor = White, contentColor = Black),
            ) {
                Text(stringResource(R.string.dial_set), style = MaterialTheme.typography.labelLarge)
            }
            Text(stringResource(R.string.dial_helper),
                style = MaterialTheme.typography.bodySmall, color = Dim,
                modifier = Modifier.padding(top = 8.dp))
        }
    }
}
