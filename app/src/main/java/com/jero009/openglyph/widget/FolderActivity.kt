package com.jero009.openglyph.widget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.ui.Black
import com.jero009.openglyph.ui.Dim
import com.jero009.openglyph.ui.GhostButton
import com.jero009.openglyph.ui.Hairline
import com.jero009.openglyph.ui.Kicker
import com.jero009.openglyph.ui.MainLabel
import com.jero009.openglyph.ui.NtCard
import com.jero009.openglyph.ui.OpenGlyphTheme
import com.jero009.openglyph.ui.Surface
import com.jero009.openglyph.ui.White

// wp:b11-widgets
// WP-B11 widget folder (FOLDER tap action): up to 12 app shortcuts per widget instance,
// opened OUTSIDE the widget grid, widget art as the cover, tap-outside closes.
// Store = FolderStore on the widget prefs (`glyph_widget`), PresetsStore pattern
// (pure encode/decode + tolerant reader, JVM tested).

/** One folder entry: launchable package + display label. Pure data. */
data class FolderShortcut(val pkg: String, val label: String)

object FolderStore {
    const val MAX = 12
    const val KEY = "wp:b11_folder"   // <id>_folder JSON array

    fun encode(shortcuts: List<FolderShortcut>): String {
        val safe = shortcuts.take(MAX).filter { it.pkg.isNotBlank() }
        return "[" + safe.joinToString(",") {
            "{\"p\":\"${jsonEsc(it.pkg)}\",\"l\":\"${jsonEsc(it.label)}\"}"
        } + "]"
    }

    /** Tolerant reader: malformed stores or hostile entries are dropped, never fatal. */
    fun decode(json: String): List<FolderShortcut> = runCatching {
        val out = mutableListOf<FolderShortcut>()
        var i = 0
        while (i < json.length && out.size < MAX) {
            val start = json.indexOf('{', i)
            if (start < 0) break
            val end = json.indexOf('}', start)
            if (end < 0) break
            val obj = json.substring(start, end)
            val p = field(obj, "p")
            val l = field(obj, "l") ?: p
            if (p != null && p.isNotBlank()) out.add(FolderShortcut(p, l ?: p))
            i = end + 1
        }
        out.toList()
    }.getOrDefault(emptyList())

    private fun field(obj: String, name: String): String? {
        val key = "\"$name\":\""
        val s = obj.indexOf(key)
        if (s < 0) return null
        val e = obj.indexOf('"', s + key.length)
        if (e <= s) return null
        return obj.substring(s + key.length, e)
    }

    private fun jsonEsc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")

    // ---- pure ops ----

    /** Add at the end; a full folder is returned unchanged (12 cap). */
    fun withAdd(shortcuts: List<FolderShortcut>, shortcut: FolderShortcut): List<FolderShortcut> =
        if (shortcuts.size >= MAX) shortcuts else shortcuts + shortcut

    /** Remove by index, clamped. */
    fun without(shortcuts: List<FolderShortcut>, index: Int): List<FolderShortcut> {
        val i = index.coerceIn(0, shortcuts.size - 1)
        if (shortcuts.isEmpty()) return shortcuts
        return shortcuts.filterIndexed { idx, _ -> idx != i }
    }

    // ---- Context accessors ----

    fun shortcuts(ctx: Context, widgetId: Int): List<FolderShortcut> =
        decode(runCatching { GlyphWidget.prefs(ctx).getString("${widgetId}_$KEY", "") ?: "" }.getOrDefault(""))

    fun setShortcuts(ctx: Context, widgetId: Int, shortcuts: List<FolderShortcut>) {
        runCatching { GlyphWidget.prefs(ctx).edit().putString("${widgetId}_$KEY", encode(shortcuts)).apply() }
    }
}

/**
 * The folder activity: translucent full-screen overlay with the widget's art as the cover
 * and a 3-column grid of up to 12 launcher shortcuts. Touch OUTSIDE the card finishes;
 * long-press a tile removes it; the 13th dashed ADD APP slot disappears at the cap.
 */
class FolderActivity : ComponentActivity() {
    companion object {
        const val EXTRA_WIDGET_ID = "widget_id"

        fun intent(ctx: android.content.Context, widgetId: Int) =
            Intent(ctx, FolderActivity::class.java).putExtra(EXTRA_WIDGET_ID, widgetId)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent?.extras?.getInt(EXTRA_WIDGET_ID, -1) ?: -1
        setContent {
            OpenGlyphTheme {
                FolderScreen(widgetId,
                    onOutside = { finish() },
                    onLaunch = { pkg ->
                        runCatching {
                            val pm = packageManager
                            val i = pm.getLaunchIntentForPackage(pkg)
                            if (i != null) {
                                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                startActivity(i)
                            }
                        }
                        finish()
                    })
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Tap-outside-to-close: a touch outside our content window closes the folder.
        if (event.action == MotionEvent.ACTION_OUTSIDE) { finish(); return true }
        return super.onTouchEvent(event)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderScreen(widgetId: Int, onOutside: () -> Unit, onLaunch: (String) -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    var shortcuts by remember { mutableStateOf(FolderStore.shortcuts(ctx, widgetId)) }
    var picker by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Black.copy(alpha = 0.75f)).padding(16.dp),
        verticalArrangement = Arrangement.Center) {
        NtCard(Modifier.fillMaxWidth()) {
            // Cover: the widget's own art
            val frame = runCatching { GlyphWidget.renderFrame(ctx, widgetId) }.getOrNull()
            if (frame != null) {
                val bmp: Bitmap = runCatching { GlyphWidget.bitmap(frame, false, true) }.getOrNull()
                    ?: GlyphWidget.bitmap(com.jero009.openglyph.matrix.Frame(169), false, true)
                Image(bmp.asImageBitmap(), contentDescription = null,
                    Modifier.fillMaxWidth().padding(bottom = 8.dp))
            }
            Text(ctx.getString(R.string.widget_folder_count, shortcuts.size), Modifier, Dim,
                style = MaterialTheme.typography.labelSmall)

            LazyVerticalGrid(columns = GridCells.Fixed(3),
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shortcuts) { s ->
                    Column(Modifier
                        .fillMaxWidth()
                        .combinedClickable(onClick = { onLaunch(s.pkg) }, onLongClick = {
                            shortcuts = FolderStore.without(shortcuts, shortcuts.indexOf(s))
                            FolderStore.setShortcuts(ctx, widgetId, shortcuts)
                        })
                        .background(Surface, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        val icon = runCatching { ctx.packageManager.getApplicationIcon(s.pkg) }.getOrNull()
                        if (icon != null) {
                            val bmp = runCatching {
                                val d = icon.current ?: icon
                                Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).also {
                                    val c = android.graphics.Canvas(it)
                                    d.setBounds(0, 0, 48, 48)
                                    d.draw(c)
                                }
                            }.getOrNull()
                            if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = s.label,
                                Modifier.size(36.dp))
                        }
                        Text(s.label, Modifier, White,
                            style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
                if (shortcuts.size < FolderStore.MAX) {
                    item {
                        Column(Modifier.fillMaxWidth().aspectRatio(1f)
                            .combinedClickable(onClick = { picker = true })
                            .border(1.dp, Hairline, RoundedCornerShape(12.dp)),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center) {
                            Text("+", style = MaterialTheme.typography.headlineMedium, color = Dim)
                            Text(stringResource(R.string.widget_folder_add), Modifier, Dim,
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            Text(stringResource(R.string.widget_folder_hint), Modifier.padding(top = 8.dp),
                Dim, style = MaterialTheme.typography.labelSmall)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                GhostButton(stringResource(R.string.settings_cancel), { activity?.finish() })
            }
        }
        Text(stringResource(R.string.widget_folder_outside),
            Modifier.fillMaxWidth().padding(top = 12.dp).align(Alignment.CenterHorizontally),
            color = Dim, style = MaterialTheme.typography.labelSmall)
    }

    if (picker) {
        var installed by remember { mutableStateOf(listOf<FolderShortcut>()) }
        runCatching {
            val pm = ctx.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            installed = pm.queryIntentActivities(intent, 0)
                .filter { it.activityInfo?.packageName != ctx.packageName }
                .map { FolderShortcut(it.activityInfo.packageName,
                    it.loadLabel(pm).toString()) }
                .distinctBy { it.pkg }
        }
        NtCard(Modifier.fillMaxWidth().padding(16.dp)) {
            Kicker(stringResource(R.string.widget_folder_pick))
            LazyVerticalGrid(columns = GridCells.Fixed(2),
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(installed.take(24)) { s ->
                    Box(Modifier.combinedClickable(onClick = {
                        shortcuts = FolderStore.withAdd(shortcuts, s)
                        FolderStore.setShortcuts(ctx, widgetId, shortcuts)
                        picker = false
                    }).background(Surface, RoundedCornerShape(8.dp)).padding(8.dp)) {
                        Text(s.label, Modifier, White, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
    }
}
// /wp:b11-widgets
