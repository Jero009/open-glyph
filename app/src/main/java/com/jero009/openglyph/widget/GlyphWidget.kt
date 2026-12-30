package com.jero009.openglyph.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.RemoteViews
import com.jero009.openglyph.R
import com.jero009.openglyph.aod.AodGalleryToyService
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.matrix.Frame
import java.time.LocalDateTime

// wp:b11-widgets: option model moved to top level (configure screen reads it directly).
    /** Animation modes: Always / On tap (plays once) / Never (rests on [restFrame]). */
    enum class AnimMode(val id: String) { ALWAYS("always"), ON_TAP("tap"), NEVER("never") }

    /** Tap actions: next design, open app, open link, send frame to always-on, folder, none. */
    enum class TapAction(val id: String) {
        NEXT_DESIGN("next"), OPEN_APP("app"), OPEN_LINK("link"),
        SEND_ALWAYS_ON("aod"), FOLDER("folder"), NONE("none")
    }

    /** Full per-instance option set, stored as one tolerant JSON string per widget id. */
    data class Options(
        val designId: String? = null,
        val looks: WidgetLooks = WidgetLooks(),
        val anim: AnimMode = AnimMode.ALWAYS,
        val restFrame: Int = 0,
        val action: TapAction = TapAction.NONE,
        val target: String = "",   // package for OPEN_APP, url for OPEN_LINK
    )

    object OptionsStore {
        const val KEY = "wp:b11_options"   // <id>_options

        fun encode(o: Options): String {
            val l = o.looks
            val parts = mutableListOf<String>()
            o.designId?.let { parts.add("\"d\":\"${esc(it)}\"") }
            parts.add("\"lm\":\"${l.ledMode.name.lowercase()}\"")
            if (l.ledMode == LedColorMode.CUSTOM) parts.add("\"lc\":${l.customLed}")
            parts.add("\"of\":\"${l.offStyle.name.lowercase()}\"")
            parts.add("\"bg\":${l.background and 0xFFFFFF}")
            parts.add("\"ba\":${l.bgAlpha.coerceIn(0, 255)}")
            parts.add("\"ct\":${l.cornerTick.coerceIn(0, 3)}")
            if (l.invert) parts.add("\"iv\":1")
            parts.add("\"bmin\":${l.brightnessMin.coerceIn(0, 100)}")
            parts.add("\"bmax\":${l.brightnessMax.coerceIn(0, 100)}")
            parts.add("\"an\":\"${o.anim.id}\"")
            parts.add("\"rf\":${o.restFrame.coerceAtLeast(0)}")
            parts.add("\"ta\":\"${o.action.id}\"")
            if (o.target.isNotBlank()) parts.add("\"tg\":\"${esc(o.target)}\"")
            return "{" + parts.joinToString(",") + "}"
        }

        /** Tolerant reader: malformed or partial JSON falls back to the defaults. */
        fun decode(json: String): Options = runCatching {
            var o = Options()
            fun s(k: String): String? = Regex("\"$k\":\"([^\"]*)\"").find(json)?.groupValues?.get(1)
            fun n(k: String): Int? = Regex("\"$k\":(-?[0-9]+)").find(json)?.groupValues?.get(1)?.toIntOrNull()
            o = o.copy(designId = s("d")?.takeIf { it.isNotBlank() })
            val lm = s("lm")
            val ledMode = LedColorMode.entries.firstOrNull { it.name.lowercase() == lm }
            val custom = n("lc") ?: 0xFFFFFFFF.toInt()
            o = if (ledMode != null) o.copy(looks = o.looks.copy(ledMode = ledMode,
                customLed = if (ledMode == LedColorMode.CUSTOM && n("lc") != null) custom else o.looks.customLed)) else o
            val of = s("of")
            if (of != null) OffDotStyle.entries.firstOrNull { it.name.lowercase() == of }
                ?.let { o = o.copy(looks = o.looks.copy(offStyle = it)) }
            n("bg")?.let { o = o.copy(looks = o.looks.copy(background = 0xFF000000.toInt() or (it and 0xFFFFFF))) }
            n("ba")?.let { o = o.copy(looks = o.looks.copy(bgAlpha = it.coerceIn(0, 255))) }
            n("ct")?.let { o = o.copy(looks = o.looks.copy(cornerTick = it.coerceIn(0, 3))) }
            if (n("iv") == 1) o = o.copy(looks = o.looks.copy(invert = true))
            n("bmin")?.let { o = o.copy(looks = o.looks.copy(brightnessMin = it.coerceIn(0, 100))) }
            n("bmax")?.let { o = o.copy(looks = o.looks.copy(brightnessMax = it.coerceIn(0, 100))) }
            AnimMode.entries.firstOrNull { it.id == s("an") }?.let { o = o.copy(anim = it) }
            n("rf")?.let { o = o.copy(restFrame = it.coerceAtLeast(0)) }
            TapAction.entries.firstOrNull { it.id == s("ta") }?.let { o = o.copy(action = it) }
            o = o.copy(target = s("tg") ?: "")
            o
        }.getOrDefault(Options())

        private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")

        fun read(ctx: Context, id: Int): Options? =
            if (GlyphWidget.prefs(ctx).getString("${id}_$KEY", null) == null) null
            else decode(GlyphWidget.prefs(ctx).getString("${id}_$KEY", "") ?: "")

        fun write(ctx: Context, id: Int, o: Options) =
            GlyphWidget.prefs(ctx).edit().putString("${id}_$KEY", encode(o)).apply()
    }
// /wp:b11-widgets-model

/** Pure (JVM tested): the looks a legacy-key instance rendered before the 13b migration
 *  (the exact translation the deleted fallback arm used; dark default = true). The
 *  background stores the opaque-alpha form (the OptionsStore decode convention); the
 *  renderer masks it off and re-applies [WidgetLooks.bgAlpha], so the render is identical. */
fun legacyLooks(invert: Boolean, dark: Boolean): WidgetLooks = WidgetLooks(
    ledMode = if (dark) LedColorMode.WHITE else LedColorMode.BLACK,
    offStyle = OffDotStyle.DIM,
    background = 0xFF000000.toInt() or (if (dark) 0x000000 else 0xFFFFFF),
    bgAlpha = 0xFF,
    invert = invert,
)

/** Pure migration decision (JVM tested, audit Task 13b): the Options a legacy-key instance
 *  migrates into (null = no legacy key present: nothing to write). Missing keys reproduce
 *  the legacy read defaults (invert=false, dark=true); the migrated render is identical. */
fun migratedOptions(design: String?, invert: Boolean?, dark: Boolean?): Options? {
    if (design == null && invert == null && dark == null) return null
    return Options(
        designId = design,
        looks = legacyLooks(invert ?: false, dark ?: true),
        anim = AnimMode.ALWAYS,
        action = TapAction.NONE,
    )
}

/**
 * 2x2 home widget: one design (or custom glyph) as a round dot bitmap. Per-instance options
 * live in the "glyph_widget" prefs as one wp:b11 options JSON per id; pre-B11 instances
 * migrate their legacy <id>_design/_invert/_dark keys on the first update (no second path).
 */
class GlyphWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, gm: AppWidgetManager, ids: IntArray) = update(ctx)

    override fun onAppWidgetOptionsChanged(ctx: Context, gm: AppWidgetManager, id: Int, newOptions: Bundle?) = update(ctx)

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        // wp:b11-widgets: rotation jobs MUST cancel (and their store entries clear) on removal.
        for (id in appWidgetIds) RotationJobs.onWidgetRemoved(context, id)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        // wp:b11-widgets: tap actions + the on-tap animation, only our own package-targeted
        // broadcasts (the exported-receiver guard is the MatrixShelfWidget pattern).
        when (intent.action) {
            ACTION_TAP -> {
                if (intent.`package` != ctx.packageName) return
                val id = intent.getIntExtra(EXTRA_WIDGET_ID, -1)
                if (id < 0) return
                runCatching { tap(ctx, id) }
            }
        }
    }

    companion object {
        const val ACTION_UPDATE = "com.jero009.openglyph.glyphwidget.UPDATE"
        const val ACTION_TAP = "com.jero009.openglyph.widget.GLYPH_TAP"
        const val EXTRA_WIDGET_ID = "widget_id"
        private const val PREFS = "glyph_widget"

        fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        // ---- wp:b11-widgets: the art-widget option layer ----
        // Audit Task 13b: pre-B11 instances migrate their legacy <id>_design/_invert/_dark
        // keys into the options JSON on the first update, then the legacy keys are removed -
        // ONE code path for widget options remains. The migrated Options reproduce the old
        // render exactly (legacyLooks: white LEDs, DIM off dots, opaque black panel).

        /** The design id the widget shows now: rotation pack position, else options, else the AOD design. */
        fun currentDesignId(ctx: Context, id: Int): String =
            RotationStore.currentDesignId(ctx, id)
                ?: OptionsStore.read(ctx, id)?.designId
                ?: Settings.aodDesignId(ctx)

        /** Pure frame pick for the animation mode. NEVER rests on [restFrame]. */
        fun animTick(mode: AnimMode, tick: Int, restFrame: Int): Int =
            when (mode) {
                AnimMode.NEVER -> restFrame
                else -> tick
            }

        /** The active looks for an instance (post-migration: always from the options JSON;
         *  defaults reproduce the legacy dark render byte for byte). */
        fun looksFor(ctx: Context, id: Int): WidgetLooks =
            OptionsStore.read(ctx, id)?.looks ?: WidgetLooks()

        private fun optionsFor(ctx: Context, id: Int): Options =
            OptionsStore.read(ctx, id) ?: Options(
                designId = null,
                anim = AnimMode.ALWAYS,
                action = TapAction.NONE,
            )

        /** Audit Task 13b: one-time copy-forward for pre-B11 instances: legacy keys -> options
         *  JSON (identical render), then the legacy keys are removed. Runs before any render. */
        private fun migrateLegacyKeys(ctx: Context, id: Int) {
            if (OptionsStore.read(ctx, id) != null) return
            val p = prefs(ctx)
            val design = p.getString("${id}_design", null)
            val invert = if (p.contains("${id}_invert")) p.getBoolean("${id}_invert", false) else null
            val dark = if (p.contains("${id}_dark")) p.getBoolean("${id}_dark", true) else null
            val o = migratedOptions(design, invert, dark) ?: return
            OptionsStore.write(ctx, id, o)
            p.edit().remove("${id}_design").remove("${id}_invert").remove("${id}_dark").apply()
        }

        /** Renders the widget's current design frame (for the folder cover and previews). */
        fun renderFrame(ctx: Context, id: Int): Frame {
            val d = Designs.resolve(ctx, currentDesignId(ctx, id)) ?: Designs.all.first()
            val now = LocalDateTime.now()
            val o = optionsFor(ctx, id)
            return d.render(13, animTick(o.anim, frameTick(now), o.restFrame), now)
        }

        private fun frameTick(now: LocalDateTime): Int = now.hour * 60 + now.minute

        /** Renders every widget instance; called by the system, the configure activity and after settings changes. */
        fun update(ctx: Context) {
            val gm = AppWidgetManager.getInstance(ctx) ?: return
            val ids = gm.getAppWidgetIds(ComponentName(ctx, GlyphWidget::class.java))
            for (id in ids) {
                migrateLegacyKeys(ctx, id)   // audit Task 13b: legacy keys -> options JSON, once
                val frame = runCatching { renderFrame(ctx, id) }
                    .getOrDefault(Frame(169))
                val views = RemoteViews(ctx.packageName, R.layout.widget_glyph).apply {
                    setImageViewBitmap(R.id.widget_glyph_view, bitmap(frame, looksFor(ctx, id)))
                    setOnClickPendingIntent(R.id.widget_glyph_view, clickPi(ctx, id))
                }
                gm.updateAppWidget(id, views)
            }
        }

        /** Tap handling: the ON_TAP animation plays once; NEXT_DESIGN/aod/folder run their action. */
        fun tap(ctx: Context, id: Int) {
            val o = optionsFor(ctx, id)
            when (o.action) {
                TapAction.NEXT_DESIGN -> {
                    // Rotate the pack when there is one, else walk the whole design list.
                    if (RotationStore.pack(ctx, id).isEmpty()) {
                        val all = Designs.all.map { it.id } + Designs.customDesigns(ctx).map { it.id }
                        val cur = currentDesignId(ctx, id)
                        val next = all.getOrNull((all.indexOf(cur) + 1).mod(all.size.coerceAtLeast(1))) ?: all.first()
                        OptionsStore.write(ctx, id, o.copy(designId = next))
                    } else {
                        RotationStore.advance(ctx, id)
                    }
                    update(ctx)
                }
                TapAction.SEND_ALWAYS_ON -> {
                    val d = currentDesignId(ctx, id)
                    Settings.setAodDesignId(ctx, d)
                    runCatching {
                        ctx.startService(Intent(ctx, AodGalleryToyService::class.java)
                            .setAction(AodGalleryToyService.ACTION_REFRESH))
                    }
                }
                TapAction.FOLDER -> runCatching {
                    ctx.startActivity(FolderActivity.intent(ctx, id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                TapAction.OPEN_APP, TapAction.OPEN_LINK, TapAction.NONE -> {
                    // Direct pending-intent actions fire without the broadcast; ON_TAP animation below.
                }
            }
            // ON_TAP: play the animation once (a few bitmap refreshes, ~1 s), then rest.
            if (o.anim == AnimMode.ON_TAP) playOnce(ctx, id)
        }

        private val handler by lazy { Handler(Looper.getMainLooper()) }

        /** Plays one animation cycle in the widget bitmap via staggered RemoteViews updates. */
        private fun playOnce(ctx: Context, id: Int) {
            val o = optionsFor(ctx, id)
            val d = Designs.resolve(ctx, currentDesignId(ctx, id)) ?: return
            val frames = d.frames.coerceAtLeast(1)
            val shown = frames.coerceAtMost(8)
            for (i in 0 until shown) {
                val fi = i
                handler.postDelayed({
                    runCatching {
                        val now = LocalDateTime.now()
                        val frame = d.render(13, fi, now)
                        val gm = AppWidgetManager.getInstance(ctx) ?: return@runCatching
                        val views = RemoteViews(ctx.packageName, R.layout.widget_glyph)
                        views.setImageViewBitmap(R.id.widget_glyph_view, bitmap(frame, looksFor(ctx, id)))
                        gm.updateAppWidget(id, views)
                        if (fi == shown - 1) {   // rest back on the resting frame
                            val rest = d.render(13, animTick(o.anim, frameTick(now), o.restFrame), now)
                            val rv2 = RemoteViews(ctx.packageName, R.layout.widget_glyph)
                            rv2.setImageViewBitmap(R.id.widget_glyph_view, bitmap(rest, looksFor(ctx, id)))
                            gm.updateAppWidget(id, rv2)
                        }
                    }
                }, i * 140L)
            }
        }

        private fun clickPi(ctx: Context, id: Int): PendingIntent? {
            val o = optionsFor(ctx, id)
            return when (o.action) {
                TapAction.NONE -> null
                TapAction.OPEN_APP -> runCatching {
                    val i = ctx.packageManager.getLaunchIntentForPackage(o.target) ?: return null
                    PendingIntent.getActivity(ctx, id,
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                }.getOrNull()
                TapAction.OPEN_LINK -> runCatching {
                    val i = Intent(Intent.ACTION_VIEW, Uri.parse(o.target))
                    PendingIntent.getActivity(ctx, id, i,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                }.getOrNull()
                else -> PendingIntent.getBroadcast(ctx, id,
                    Intent(ctx, GlyphWidget::class.java).setAction(ACTION_TAP)
                        .putExtra(EXTRA_WIDGET_ID, id).setPackage(ctx.packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }
        }

        /** 256x256 round dot rendering honouring the full looks option set. */
        fun bitmap(frame: Frame, looks: WidgetLooks): Bitmap =
            toBitmap(renderWidgetPixels(frame, 256, looks), 256)

        /** Legacy-signature render kept for the old configure flow and the shelf (A9 parity). */
        fun bitmap(frame: Frame, invert: Boolean, dark: Boolean): Bitmap {
            val look = if (dark) DotLook(
                dotOn = 0xFFFFFFFF.toInt(), dotOff = 0x14FFFFFF, background = 0xFF000000.toInt(),
                offDotStyle = OffDotStyle.DIM, invert = invert, cornerRadiusFraction = 0.42f, gapFraction = 0f)
            else DotLook(
                dotOn = 0xFF000000.toInt(), dotOff = 0x14000000, background = 0xFFFFFFFF.toInt(),
                offDotStyle = OffDotStyle.DIM, invert = invert, cornerRadiusFraction = 0.42f, gapFraction = 0f)
            return toBitmap(renderDots(frame, 256, look), 256)
        }

        private fun openApp(ctx: Context) = PendingIntent.getActivity(ctx, 0,
            Intent(ctx, com.jero009.openglyph.ui.MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        // wp:b11-widgets: configure-save entry point for the upgraded option set.
        fun setFullOptions(ctx: Context, id: Int, o: Options) {
            OptionsStore.write(ctx, id, o)
            RotationJobs.schedule(ctx, id)
        }
    }
}
