package com.jero009.openglyph.achievements

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.ui.Black
import com.jero009.openglyph.ui.Dim
import com.jero009.openglyph.ui.GhostButton
import com.jero009.openglyph.ui.Hairline
import com.jero009.openglyph.ui.Kicker
import com.jero009.openglyph.ui.NtCard
import com.jero009.openglyph.ui.PageTitle
import com.jero009.openglyph.ui.SignalRed
import com.jero009.openglyph.ui.White
import java.time.LocalDateTime
import kotlin.math.max

/**
 * WP-B15 achievements screen (mockup: b15-achievements, integrator APPROVED). Two cards:
 * PROGRESS (the five local counters, current/threshold + clamped bar) and BONUS DESIGNS
 * (Frostfall/Emberline/Bloomwave, the actual bundled design's first frame downsampled to a
 * 5x5 dot thumbnail - a LOCKED design renders an all-dim grid and never its art). One red
 * semantic ("unlocked") per the accent budget. LOCAL-ONLY footer; no network affordances.
 * Pure render: every value comes from [AchievementStore.counters] + [Achievements].
 */

/** Pure (JVM-testable): 13x13 frame -> 5x5 dot brightness (block max, so lit dots survive). */
internal fun downsample5(frame: IntArray, n: Int): IntArray {
    val out = IntArray(25)
    for (ty in 0 until 5) for (tx in 0 until 5) {
        var v = 0
        for (y in ty * n / 5 until (ty + 1) * n / 5) for (x in tx * n / 5 until (tx + 1) * n / 5)
            v = max(v, frame.getOrElse(y * n + x) { 0 })
        out[ty * 5 + tx] = v.coerceIn(0, WHITE)
    }
    return out
}

@Composable
fun AchievementScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val counters = remember { AchievementStore.counters(ctx) }
    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Column {
                Kicker(stringResource(R.string.ach_kicker))
                PageTitle(stringResource(R.string.ach_title))
            }
            GhostButton(stringResource(R.string.ui_back), onBack)
        }

        Kicker(stringResource(R.string.ach_progress_kicker))
        Text(stringResource(R.string.ach_progress_helper),
            style = MaterialTheme.typography.bodySmall, color = Dim)
        NtCard {
            Counter.entries.forEach { c -> AchievementRow(c, counters[c] ?: 0L) }
        }

        Kicker(stringResource(R.string.ach_bonus_kicker))
        Text(stringResource(R.string.ach_bonus_helper),
            style = MaterialTheme.typography.bodySmall, color = Dim)
        NtCard {
            BonusDesignRow(Designs.byId(Achievements.FROSTFALL_ID),
                stringResource(R.string.ach_unlocks_at_show_min, 300),
                Achievements.frostfallUnlocked(counters[Counter.SHOW_MINUTES] ?: 0L))
            BonusDesignRow(Designs.byId(Achievements.EMBERLINE_ID),
                stringResource(R.string.ach_unlocks_at_alert_fires, 100),
                Achievements.emberlineUnlocked(counters[Counter.ALERT_FIRES] ?: 0L))
            BonusDesignRow(Designs.byId(Achievements.BLOOMWAVE_ID),
                stringResource(R.string.ach_unlocks_at_designs, 10),
                Achievements.bloomwaveUnlocked(counters[Counter.DESIGNS_CREATED] ?: 0L))
        }

        Text(stringResource(R.string.ach_footer).uppercase(),
            style = MaterialTheme.typography.labelSmall, color = Dim)
    }
}

@Composable
private fun AchievementRow(c: Counter, value: Long) {
    val threshold = c.threshold
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(counterLabel(c)), style = MaterialTheme.typography.bodyMedium, color = White)
            Text("${value.coerceAtMost(999999L)} / $threshold",
                style = MaterialTheme.typography.labelMedium, color = Dim)
        }
        Box(Modifier.fillMaxWidth().height(4.dp).background(Hairline)) {
            val f = Achievements.progressFraction(value, threshold).toFloat()
            Box(Modifier.fillMaxWidth(f).height(4.dp).background(White))
        }
    }
}

private fun counterLabel(c: Counter): Int = when (c) {
    Counter.SHOW_MINUTES -> R.string.ach_counter_show_min
    Counter.ALERT_FIRES -> R.string.ach_counter_alert_fires
    Counter.SHAKES -> R.string.ach_counter_shakes
    Counter.DESIGNS_CREATED -> R.string.ach_counter_designs
    Counter.PRESETS_SWITCHED -> R.string.ach_counter_presets
}

/** One bonus design row: 5x5 dot thumbnail (the design's first frame, or all-dim when locked). */
@Composable
private fun BonusDesignRow(design: Design?, thresholdLine: String, unlocked: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val grid = remember(design?.id, unlocked) {
            if (design == null || !unlocked) IntArray(25)
            else downsample5(design.render(13, 0, LocalDateTime.now()), 13)
        }
        Canvas(Modifier.size(48.dp)) {
            val step = size.width / 5f
            val r = step * 0.32f
            for (y in 0 until 5) for (x in 0 until 5) {
                val v = grid[y * 5 + x]
                val color = if (v == 0) Hairline else White.copy(alpha = 0.35f + 0.65f * v / WHITE)
                drawCircle(color, r, Offset(x * step + step / 2f, y * step + step / 2f))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(design?.nameRes ?: R.string.ach_title),
                style = MaterialTheme.typography.bodyMedium, color = if (unlocked) White else Dim)
            Text(thresholdLine.uppercase(), style = MaterialTheme.typography.labelSmall, color = Dim)
        }
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.background(if (unlocked) White else Black,
                RoundedCornerShape(50)).border(1.dp, Hairline, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp)) {
            if (unlocked) Box(Modifier.size(6.dp).background(SignalRed, RoundedCornerShape(50)))
            Text(stringResource(if (unlocked) R.string.ach_tag_unlocked else R.string.ach_tag_locked).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = if (unlocked) Black else Dim)
        }
    }
}
