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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.ui.Black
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

/** Configure activity for the 2x2 Glyph widget: design, invert, black/white panel. */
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
                        GlyphWidget.setOptions(this, id, it.first, it.second, it.third)
                        GlyphWidget.update(this)
                        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                        finish()
                    },
                    onCancel = { finish() })
            }
        }
    }
}

@Composable
private fun ConfigureScreen(id: Int, onSave: (Triple<String, Boolean, Boolean>) -> Unit, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    var design by remember { mutableStateOf(GlyphWidget.designId(ctx, id)) }
    var invert by remember { mutableStateOf(GlyphWidget.invert(ctx, id)) }
    var dark by remember { mutableStateOf(GlyphWidget.dark(ctx, id)) }
    val designs = Designs.all + Designs.customDesigns(ctx)

    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Kicker(stringResource(R.string.glyph_widget_label))
        Text(stringResource(R.string.glyph_widget_description), style = MaterialTheme.typography.headlineMedium, color = White)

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

        SwitchRow(stringResource(R.string.glyph_widget_invert), checked = invert, onChecked = { invert = it })
        Kicker(stringResource(R.string.tool_style))
        Segmented(listOf(stringResource(R.string.glyph_widget_dark), stringResource(R.string.glyph_widget_light)),
            if (dark) 0 else 1) { dark = it == 0 }

        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            PrimaryButton(stringResource(R.string.glyph_widget_save), {
                onSave(Triple(design, invert, dark))
            }, Modifier.weight(1f))
            GhostButton(stringResource(R.string.settings_cancel), { onCancel() }, Modifier.weight(1f))
        }
    }
}
