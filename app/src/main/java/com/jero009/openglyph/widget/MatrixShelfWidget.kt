package com.jero009.openglyph.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.widget.RemoteViews
import com.jero009.openglyph.R
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.presets.PresetSlot
import com.jero009.openglyph.presets.Presets
import com.jero009.openglyph.presets.PresetsStore

// wp:b10-presets
// WP-B10 AOD shelf widget (resizable 1x4..4x4): rows of preset chips + the current AOD pick.
// A chip tap writes `aod_design` via the one-tap always-on path (Presets.applyAlwaysOn ->
// Settings.setAodDesignId + the existing ACTION_REFRESH) and fires updateAll - the A9
// pattern, never a second TOY service. The active preset's chip carries a red ring drawn
// into its bitmap (pure shelfChipPixels, JVM tested). Layout: one row of chips when the
// widget is a single cell tall (1x4), a 2x2 chip grid otherwise.

/** SignalRed #D71921 as ARGB (pure constant so tests need no resources). */
const val SHELF_RED = 0xFFD71921.toInt()

/** Pixels treated as background in [shelfChipPixels] assertions. */
const val SHELF_BG = 0x00000000

/** One chip's bitmap pixels: the A9 dot render, plus a 1 px red border when [active]. Pure. */
fun shelfChipPixels(frame: Frame, sizePx: Int, active: Boolean): IntArray {
    val look = DotLook(
        dotOn = 0xFFFFFFFF.toInt(), dotOff = 0x1AFFFFFF, background = SHELF_BG,
        offDotStyle = OffDotStyle.DIM, invert = false, cornerRadiusFraction = 0.42f, gapFraction = 0.12f)
    val px = renderDots(frame, sizePx, look)
    if (active && sizePx > 0) {
        for (x in 0 until sizePx) {
            px[x] = SHELF_RED
            px[(sizePx - 1) * sizePx + x] = SHELF_RED
        }
        for (y in 0 until sizePx) {
            px[y * sizePx] = SHELF_RED
            px[y * sizePx + sizePx - 1] = SHELF_RED
        }
    }
    return px
}

fun chipToBitmap(frame: Frame, sizePx: Int, active: Boolean): Bitmap =
    toBitmap(shelfChipPixels(frame, sizePx, active), sizePx)

/** Row (single-strip) layout when the widget is one launcher cell tall; 2x2 chip grid otherwise. */
fun usesRowLayout(cols: Int, rows: Int): Boolean = rows <= 1

/** The first four filled slots as (slotIndex, slot) pairs, in slot order - chip taps map back. */
fun chipSlots(slots: List<PresetSlot?>): List<Pair<Int, PresetSlot>> =
    slots.withIndex().filter { it.value != null }.take(4).map { (i, s) -> i to s!! }

class MatrixShelfWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, gm: AppWidgetManager, ids: IntArray) = updateAll(ctx)

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        when (intent.action) {
            ACTION_APPLY -> {
                // Exported receiver: only our own PendingIntents (package-targeted) may switch.
                if (intent.`package` != ctx.packageName) return
                val index = intent.getIntExtra(EXTRA_INDEX, -1)
                val slot = PresetsStore.slots(ctx).getOrNull(index) ?: return
                Presets.applyAlwaysOn(ctx, slot)
                PresetsStore.setActiveIndex(ctx, index)
                updateAll(ctx)
            }
        }
    }

    companion object {
        const val ACTION_APPLY = "com.jero009.openglyph.widget.SHELF_APPLY"
        const val EXTRA_INDEX = "index"
        const val CHIP_PX = 26

        fun updateAll(ctx: Context) {
            val gm = AppWidgetManager.getInstance(ctx)
            val ids = gm.getAppWidgetIds(ComponentName(ctx, MatrixShelfWidget::class.java))
            for (id in ids) gm.updateAppWidget(id, viewsFor(ctx, gm, id))
        }

        fun viewsFor(ctx: Context, gm: AppWidgetManager, id: Int): RemoteViews {
            val row = usesRowLayout(cols = 4, rows = rowsOf(gm, id))
            val views = RemoteViews(ctx.packageName, if (row) R.layout.widget_shelf_row else R.layout.widget_shelf_square)
            val slots = PresetsStore.slots(ctx)
            val active = PresetsStore.activeIndex(ctx)
            val chips = chipSlots(slots)
            val shown = List(4) { chips.getOrNull(it) }
            for (i in 0..3) {
                val chip = shown[i]
                val img = chipImgId(i)
                val label = chipNameId(i)
                if (chip == null) {
                    views.setViewVisibility(img, android.view.View.INVISIBLE)
                    views.setViewVisibility(label, android.view.View.INVISIBLE)
                    continue
                }
                val design = Designs.resolve(ctx, chip.second.designId)
                val frame = if (design != null) Presets.render(design, chip.second, 0, java.time.LocalDateTime.now()) else Frame(169)
                views.setImageViewBitmap(img, chipToBitmap(frame, CHIP_PX, chip.first == active))
                views.setTextViewText(label, chipName(ctx, chip.second.designId))
                views.setViewVisibility(img, android.view.View.VISIBLE)
                views.setViewVisibility(label, android.view.View.VISIBLE)
                views.setOnClickPendingIntent(img, applyPi(ctx, chip.first))
                views.setOnClickPendingIntent(label, applyPi(ctx, chip.first))
            }
            val aod = Designs.resolve(ctx, com.jero009.openglyph.data.Settings.aodDesignId(ctx))
            val aodName = if (aod == null) "" else if (aod.nameRes != 0) ctx.getString(aod.nameRes) else aod.id.removePrefix("custom:")
            views.setTextViewText(R.id.shelf_aod, ctx.getString(R.string.widget_shelf_aod, aodName))
            return views
        }

        private fun rowsOf(gm: AppWidgetManager, id: Int): Int {
            val o: Bundle = gm.getAppWidgetOptions(id)
            val maxH = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110)
            return if (maxH <= 180) 1 else 2
        }

        fun chipName(ctx: Context, designId: String): String {
            val d = Designs.byId(designId)
            return if (d != null && d.nameRes != 0) ctx.getString(d.nameRes) else designId.removePrefix("custom:")
        }

        private fun chipImgId(i: Int) = when (i) {
            0 -> R.id.shelf_img0; 1 -> R.id.shelf_img1; 2 -> R.id.shelf_img2; else -> R.id.shelf_img3
        }

        private fun chipNameId(i: Int) = when (i) {
            0 -> R.id.shelf_name0; 1 -> R.id.shelf_name1; 2 -> R.id.shelf_name2; else -> R.id.shelf_name3
        }

        private fun applyPi(ctx: Context, slotIndex: Int) =
            PendingIntent.getBroadcast(ctx, 10 + slotIndex,
                Intent(ctx, MatrixShelfWidget::class.java).setAction(ACTION_APPLY)
                    .putExtra(EXTRA_INDEX, slotIndex).setPackage(ctx.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
// /wp:b10-presets
