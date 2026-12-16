package com.jero009.openglyph.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.widget.RemoteViews
import com.jero009.openglyph.R
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.matrix.Frame
import java.time.LocalDateTime

/**
 * 2x2 home widget: one design (or custom glyph) as a round dot bitmap.
 * Per-instance options live in the "glyph_widget" prefs: <id>_design, <id>_invert, <id>_dark.
 */
class GlyphWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, gm: AppWidgetManager, ids: IntArray) = update(ctx)

    override fun onAppWidgetOptionsChanged(ctx: Context, gm: AppWidgetManager, id: Int, newOptions: Bundle?) = update(ctx)

    companion object {
        const val ACTION_UPDATE = "com.jero009.openglyph.glyphwidget.UPDATE"
        private const val PREFS = "glyph_widget"

        fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        fun designId(ctx: Context, id: Int): String = prefs(ctx).getString("${id}_design", null) ?: Settings.aodDesignId(ctx)
        fun invert(ctx: Context, id: Int): Boolean = prefs(ctx).getBoolean("${id}_invert", false)
        fun dark(ctx: Context, id: Int): Boolean = prefs(ctx).getBoolean("${id}_dark", true)

        fun setOptions(ctx: Context, id: Int, design: String, invert: Boolean, dark: Boolean) =
            prefs(ctx).edit().putString("${id}_design", design).putBoolean("${id}_invert", invert)
                .putBoolean("${id}_dark", dark).apply()

        /** Renders every widget instance; called by the system, the configure activity and after settings changes. */
        fun update(ctx: Context) {
            val gm = AppWidgetManager.getInstance(ctx) ?: return
            val ids = gm.getAppWidgetIds(ComponentName(ctx, GlyphWidget::class.java))
            for (id in ids) {
                val d = Designs.resolve(ctx, designId(ctx, id)) ?: Designs.all.first()
                val frame = d.render(13, LocalDateTime.now().let { it.hour * 60 + it.minute }, LocalDateTime.now())
                val views = RemoteViews(ctx.packageName, R.layout.widget_glyph).apply {
                    setImageViewBitmap(R.id.widget_glyph_view, bitmap(frame, invert(ctx, id), dark(ctx, id)))
                    setOnClickPendingIntent(R.id.widget_glyph_view, openApp(ctx))
                }
                gm.updateAppWidget(id, views)
            }
        }

        /** 256x256 round dot rendering: lit dots by brightness, faint unlit grid, black or white panel. */
        fun bitmap(frame: Frame, invert: Boolean, dark: Boolean): Bitmap {
            val f = if (invert) com.jero009.openglyph.status.invert(frame) else frame
            val size = 256
            val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            c.drawColor(if (dark) Color.BLACK else Color.WHITE)
            val n = com.jero009.openglyph.matrix.sideOf(f)
            val cell = size.toFloat() / n
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            for (y in 0 until n) for (x in 0 until n) {
                if (!com.jero009.openglyph.matrix.inCircle(n, x, y)) continue
                var v = f[y * n + x]
                val on = v > 0 || v < 0                 // < 0 is ARGB white
                if (v < 0) v = 255
                paint.color = when {
                    !on -> if (dark) 0x14FFFFFF else 0x14000000
                    dark -> Color.rgb(v and 0xFF, v and 0xFF, v and 0xFF)
                    else -> Color.rgb(255 - (v and 0xFF), 255 - (v and 0xFF), 255 - (v and 0xFF))
                }
                c.drawCircle(x * cell + cell / 2, y * cell + cell / 2, cell * 0.42f, paint)
            }
            return b
        }

        private fun openApp(ctx: Context) = PendingIntent.getActivity(ctx, 0,
            Intent(ctx, com.jero009.openglyph.ui.MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
