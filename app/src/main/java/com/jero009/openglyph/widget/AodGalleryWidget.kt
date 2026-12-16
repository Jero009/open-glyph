package com.jero009.openglyph.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.jero009.openglyph.R
import com.jero009.openglyph.aod.AodGalleryToyService
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Designs

/** 3x1 home-screen widget: design name, "n of m", previous/next. Moves the always-on selection. */
class AodGalleryWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, gm: AppWidgetManager, ids: IntArray) = update(ctx)

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        when (intent.action) {
            ACTION_PREV, ACTION_NEXT -> {
                // The receiver is exported: PREV/NEXT are only honoured when sent by this app
                // (our own PendingIntent broadcasts carry this app's identity as the sender).
                val sentFrom = intent.getSentFromPackage()
                if (sentFrom != null) {
                    if (sentFrom != ctx.packageName) return
                } else if (intent.`package` != null && intent.`package` != ctx.packageName) {
                    return
                }
                step(ctx, if (intent.action == ACTION_PREV) -1 else 1)
            }
        }
    }

    companion object {
        const val ACTION_PREV = "com.jero009.openglyph.widget.PREV"
        const val ACTION_NEXT = "com.jero009.openglyph.widget.NEXT"

        fun update(ctx: Context) {
            val list = Designs.all + Designs.customDesigns(ctx)
            val i = list.indexOfFirst { it.id == Settings.aodDesignId(ctx) }.coerceAtLeast(0)
            val name = if (list[i].nameRes != 0) ctx.getString(list[i].nameRes) else list[i].id.removePrefix("custom:")
            val views = RemoteViews(ctx.packageName, R.layout.widget_aod_gallery).apply {
                setTextViewText(R.id.widget_name, name)
                setTextViewText(R.id.widget_index, ctx.getString(R.string.design_count, i + 1, list.size))
                setOnClickPendingIntent(R.id.widget_prev, pi(ctx, ACTION_PREV, 1))
                setOnClickPendingIntent(R.id.widget_next, pi(ctx, ACTION_NEXT, 2))
            }
            AppWidgetManager.getInstance(ctx)
                .updateAppWidget(ComponentName(ctx, AodGalleryWidget::class.java), views)
        }

        private fun step(ctx: Context, d: Int) {
            val list = Designs.all + Designs.customDesigns(ctx)
            val i = list.indexOfFirst { it.id == Settings.aodDesignId(ctx) }.coerceAtLeast(0)
            Settings.setAodDesignId(ctx, list[(i + d + list.size) % list.size].id)
            update(ctx)
            // The toy is usually bound by the system already; if the app is in the background this is a no-op.
            runCatching { ctx.startService(Intent(ctx, AodGalleryToyService::class.java).setAction(AodGalleryToyService.ACTION_REFRESH)) }
        }

        private fun pi(ctx: Context, action: String, code: Int) =
            PendingIntent.getBroadcast(ctx, code, Intent(ctx, AodGalleryWidget::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
