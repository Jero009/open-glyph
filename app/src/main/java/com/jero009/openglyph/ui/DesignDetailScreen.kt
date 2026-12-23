package com.jero009.openglyph.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.designs.animationDelayMs
import com.jero009.openglyph.aod.AodGalleryToyService
import com.jero009.openglyph.widget.AodGalleryWidget
import java.time.LocalDateTime

@Composable
fun DesignDetailScreen(id: String, onSelect: (String) -> Unit, onEditCopy: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val designs = Designs.all + Designs.customDesigns(ctx)
    val i = designs.indexOfFirst { it.id == id }.coerceAtLeast(0)
    val d = designs[i]
    var saved by remember { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.design_kicker))
            GhostButton(stringResource(R.string.ui_back), onBack)
        }
        BigPreview(d)
        Text(nameOf(d, ctx), style = MaterialTheme.typography.headlineMedium, color = White)
        if (d.summaryRes != 0)
            Text(stringResource(d.summaryRes), style = MaterialTheme.typography.bodyMedium, color = Dim,
                modifier = Modifier.padding(horizontal = 12.dp))

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GhostButton("<", { onSelect(designs[(i - 1 + designs.size) % designs.size].id) })
            Text(stringResource(R.string.design_count, i + 1, designs.size),
                style = MaterialTheme.typography.labelMedium, color = White)
            GhostButton(">", { onSelect(designs[(i + 1) % designs.size].id) })
        }

        PrimaryButton(stringResource(R.string.design_set_aod), {
            Settings.setAodDesignId(ctx, d.id)
            AodGalleryWidget.update(ctx)
            // push the new design to the glyph immediately instead of waiting for the next AOD tick
            runCatching { ctx.startService(Intent(ctx, AodGalleryToyService::class.java).setAction(AodGalleryToyService.ACTION_REFRESH)) }
            saved++
            Toast.makeText(ctx, ctx.getString(R.string.ui_saved), Toast.LENGTH_SHORT).show()
        }, Modifier.fillMaxWidth())
        if (saved > 0) Kicker(stringResource(R.string.design_now_aod, nameOf(d, ctx)), color = White)
        // v2.3.5: COPY & EDIT - the editor prefills from this design's frames; saving makes a new "<name> copy"
        GhostButton(stringResource(R.string.design_copy_edit), { onEditCopy(d.id) }, Modifier.fillMaxWidth())

        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(designs, key = { it.id }) { other ->
                val on = other.id == d.id
                DesignPreview(other, 52.dp,
                    Modifier.background(Black, RoundedCornerShape(50))
                        .border(1.dp, if (on) White else Hairline, RoundedCornerShape(50))
                        .clickable { onSelect(other.id) })
            }
        }

        // wp:a8-floor
        // WP-A8 battery floor: one Segmented row, OFF/10/20/30. The selection lives in
        // mutableIntStateOf and updates inside the callback - reading the saved Settings
        // value into a plain val compiles but the pills never move.
        NtCard {
            Kicker(stringResource(R.string.design_floor_title), color = White)
            Text(stringResource(R.string.design_floor_sub), style = MaterialTheme.typography.bodySmall, color = Dim)
            val floorChoices = listOf(0, 10, 20, 30)
            val floorOptions = listOf(stringResource(R.string.design_floor_off), "10", "20", "30")
            var floor by remember { mutableIntStateOf(Settings.aodBatteryFloor(ctx)) }
            Segmented(floorOptions, floorChoices.indexOf(floor)) { i ->
                floor = floorChoices[i]
                Settings.setAodBatteryFloor(ctx, floor)
            }
        }
        // /wp:a8-floor
        NtCard {
            Text(stringResource(R.string.design_hint), style = MaterialTheme.typography.bodySmall, color = Dim)
            GhostButton(stringResource(R.string.design_open_glyph_settings), { openGlyphSettings(ctx) }, Modifier.fillMaxWidth())
            GhostButton(stringResource(R.string.design_open_toy_manager), { openToyManager(ctx) }, Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Large preview of the detail screen; animated at the design's own cadence. */
@Composable
private fun BigPreview(d: Design) {
    var tick by remember(d.id) { mutableIntStateOf(0) }
    LaunchedEffect(d.id, d.frames, d.frameDurMs) { while (true) { kotlinx.coroutines.delay(animationDelayMs(d)); tick++ } }
    val frame = remember(tick) { d.render(13, tick, LocalDateTime.now()) }
    androidx.compose.foundation.layout.Box(Modifier.padding(vertical = 8.dp)) {
        MatrixView(frame, 13, Modifier.size(280.dp))
    }
}

/** Glyph Interface settings, with the app details page as a fallback. */
fun openGlyphSettings(ctx: Context) {
    val ok = runCatching {
        ctx.startActivity(Intent().setComponent(
            ComponentName("com.android.settings", "com.android.settings.Settings\$GlyphInterfaceSettingsActivity")))
    }.isSuccess || runCatching {
        ctx.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", ctx.packageName, null)))
    }.isSuccess
    if (!ok) Toast.makeText(ctx, ctx.getString(R.string.ui_unavailable), Toast.LENGTH_SHORT).show()
}

/** Nothing's third-party toy manager; only exists on Glyph devices. */
fun openToyManager(ctx: Context) = runCatching {
    ctx.startActivity(Intent().setComponent(
        ComponentName("com.nothing.thirdparty", "com.nothing.thirdparty.matrix.toys.manager.ToysManagerActivity")))
}.onFailure {
    Toast.makeText(ctx, ctx.getString(R.string.ui_unavailable), Toast.LENGTH_SHORT).show()
}
