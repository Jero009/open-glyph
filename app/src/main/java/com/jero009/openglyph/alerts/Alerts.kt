package com.jero009.openglyph.alerts

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.service.notification.StatusBarNotification
import com.jero009.openglyph.automation.AutomationEvents
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.matrix.bounce
import com.jero009.openglyph.status.TriggerService

/**
 * WP-B4a Android glue for the notification listener. Holds use the id prefix `alert:` for
 * normal and `alert:e:` for essential alerts and render ONLY via AppMode.hold + AppMode.render
 * (never the SDK). Nothing renders while a stays-dark condition holds: the hold is RELEASED
 * (AppMode.hold(id, null)), never pushed a dark frame. Clearing the notification clears the
 * hold in every duration mode (via the queue's remove). C2-3: [alertActive] and
 * [essentialAlertActive] are consumed later by A5 and B3.
 */
object Alerts {

    private const val HOLD_NORMAL = "alert:active"
    private const val HOLD_ESSENTIAL = "alert:e:active"
    private const val WATCHDOG_MS = 1000L
    private const val DEFAULT_FRAME_MS = 400L

    private var appCtx: Context? = null
    private var queue: AlertQueue? = null
    private val main = Handler(Looper.getMainLooper())
    private val releasePending = HashSet<String>()
    private val watchdog = object : Runnable {
        override fun run() {
            val ctx = appCtx ?: return
            val q = queue ?: return
            if (!q.anyQueued()) return // stay stopped until the next post
            syncHolds(ctx) // re-register a hold once stays-dark lifts etc.
            main.postDelayed(this, WATCHDOG_MS)
        }
    }

    /** C2-3: true while a normal alert is active (shown or suppressed by stays-dark/quiet). */
    fun alertActive(): Boolean = queue?.normalActive() ?: false

    /** C2-3: true while an essential alert is active. */
    fun essentialAlertActive(): Boolean = queue?.essentialActive() ?: false

    /** ServiceHooks start (mirrors AutomationRuntime). */
    fun start(ctx: Context) {
        val app = ctx.applicationContext
        appCtx = app
        queue = AlertQueue(
            now = { runCatching { System.currentTimeMillis() }.getOrDefault(0L) },
            staysDarkInUse = AlertStore.staysDarkInUse(app),
            staysDarkDnd = AlertStore.staysDarkDnd(app),
        )
        MatrixController.log("alerts: started")
    }

    /** ServiceHooks stop: synchronous teardown (the handler drains right after). */
    fun stop(ctx: Context) {
        main.removeCallbacks(watchdog)
        releasePending.clear()
        queue?.clearAll()
        queue = null
        AppMode.hold(HOLD_NORMAL, null)
        AppMode.hold(HOLD_ESSENTIAL, null)
        appCtx = null
        MatrixController.log("alerts: stopped")
    }

    /** Delegated from DownloadListenerService.onNotificationPosted (C2-4). */
    fun onPosted(sbn: StatusBarNotification?) {
        val ctx = appCtx ?: return
        val q = queue ?: return
        if (!Settings.toolEnabled(ctx, AlertStore.TOOL_ID_ALERTS)) {
            // tool toggled off mid-alert: the queue and both holds must not keep playing (audit 6)
            if (q.anyQueued()) clearAll()
            return
        }
        if (sbn == null || sbn.isOngoing || sbn.notification == null) return
        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (sbn.packageName == ctx.packageName) return
        val key = sbn.key ?: return
        // wp:b3-rules
        if (com.jero009.openglyph.rules.Rules.suppressNormal(
                quietNow(ctx),
                sbn.notification.priority >= Notification.PRIORITY_HIGH)) return
        // /wp:b3-rules
        val snap = snapshot(sbn)
        // wp:b4b-alerts-ui: per-rule resolution first (the simulated extra bypasses the
        // matcher); an EMPTY rule list keeps the legacy B4a path below exactly as it was
        val rule = AlertRuleStore.pickRule(AlertRuleStore.list(ctx), snap,
            sbn.notification.extras?.getString("com.jero009.openglyph.extra.SIMULATED_ALERT_ID"))
        if (rule != null) {
            val (frames, frameDurMs, dur) = ruleJobParts(ctx, rule, snap) ?: return
            q.post(
                AlertJob(
                    id = key, essential = rule.essential || sbn.notification.priority >= Notification.PRIORITY_HIGH,
                    frames = frames, frameDurMs = frameDurMs,
                    duration = dur, arrivedAtMs = System.currentTimeMillis(),
                )
            )
        } else {
            if (!AlertMatcher.matches(AlertStore.rules(ctx), snap)) return
            val (frames, frameDurMs) = resolveFrames(ctx) ?: return
            val essential = sbn.notification.priority >= Notification.PRIORITY_HIGH
            q.post(
                AlertJob(
                    id = key, essential = essential, frames = frames, frameDurMs = frameDurMs,
                    duration = duration(ctx), arrivedAtMs = System.currentTimeMillis(),
                )
            )
        }
        // wp:b15-achievements: a job was posted in either branch - count one alert fire
        com.jero009.openglyph.achievements.AchievementStore.record(ctx,
            com.jero009.openglyph.achievements.Counter.ALERT_FIRES)
        // /wp:b15-achievements
        syncHolds(ctx)
        main.removeCallbacks(watchdog)
        main.postDelayed(watchdog, WATCHDOG_MS)
    }

    /** Delegated from DownloadListenerService.onNotificationRemoved (C2-4). */
    fun onRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        queue?.remove(key) // clears the glyph in every duration mode
    }

    /** Delegated from DownloadListenerService.onListenerDisconnected (C2-4). */
    fun clearAll() {
        queue?.clearAll()
        releasePending.clear()
        AppMode.hold(HOLD_NORMAL, null)
        AppMode.hold(HOLD_ESSENTIAL, null)
        appCtx?.let { TriggerService.update(it) }
    }

    // ---- hold wiring ----

    /** Register the tier holds that currently have something to show. */
    private fun syncHolds(ctx: Context) {
        val q = queue ?: return
        if (q.essentialActive() && !AppMode.hasHold(HOLD_ESSENTIAL)) {
            AppMode.hold(HOLD_ESSENTIAL) { frameFor(ctx, essential = true) }
            TriggerService.update(ctx)
        }
        if (q.normalActive() && !AppMode.hasHold(HOLD_NORMAL)) {
            AppMode.hold(HOLD_NORMAL) { frameFor(ctx, essential = false) }
            TriggerService.update(ctx)
        }
    }

    /** Provider body: one queue tick per render pass, null means release (never a dark frame). */
    private fun frameFor(ctx: Context, essential: Boolean): Frame? {
        val q = queue ?: return null
        val res = q.tick(
            isInteractive = isInteractive(ctx),
            isKeyguardLocked = keyguardLocked(ctx),
            dndOn = dndOn(ctx),
            quiet = quietNow(ctx),
            saver = saver(ctx),
        )
        val f = res.frameFor(essential)
        if (f == null) scheduleRelease(ctx, essential)
        return f
    }

    /** Release the hold OUTSIDE the render pass (a provider must never call AppMode.hold). */
    private fun scheduleRelease(ctx: Context, essential: Boolean) {
        val id = if (essential) HOLD_ESSENTIAL else HOLD_NORMAL
        if (!releasePending.add(id)) return
        main.post {
            releasePending.remove(id)
            val q = queue
            val still = q?.tick(
                isInteractive = isInteractive(ctx),
                isKeyguardLocked = keyguardLocked(ctx),
                dndOn = dndOn(ctx),
                quiet = quietNow(ctx),
                saver = saver(ctx),
            )?.frameFor(essential) != null
            if (!still) {
                AppMode.hold(id, null)
                // the covered tier (normal under an essential, or vice versa) must be
                // re-registered in the same pass, not one watchdog tick later (audit 3)
                syncHolds(ctx)
                TriggerService.update(ctx)
            }
        }
    }

    // ---- notification -> snapshot/job ----

    private fun snapshot(sbn: StatusBarNotification): AlertSnapshot {
        val e = sbn.notification.extras
        val title = e?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = (e?.getCharSequence(Notification.EXTRA_TEXT) ?: e?.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString()
        val label = (e?.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: title)?.toString()
        return AlertSnapshot(
            pkg = sbn.packageName,
            channelId = sbn.notification.channelId,
            conversationId = sbn.notification.shortcutId?.takeIf { it.isNotBlank() },
            conversationLabel = label,
            title = title,
            text = text,
        )
    }

    /** Frames from the configured glyph, falling back to a default pulse. */
    private fun resolveFrames(ctx: Context): Pair<List<Frame>, Long>? {
        val ref = AlertStore.glyphRef(ctx)
        if (ref.isNotBlank()) {
            val g = AutomationEvents.resolveGlyph(ref, Settings.visibleCustomGlyphs(ctx))
            if (g != null && g.frames.isNotEmpty()) {
                return Pair(g.frames.toList(), g.frameDurAt(0).toLong().coerceAtLeast(1))
            }
        }
        return Pair((0 until 13).map { bounce(13, it) }, DEFAULT_FRAME_MS)
    }

    /** wp:b4b-alerts-ui: frames/duration from a picked RULE. GLYPH -> the custom glyph's frames
     *  (as resolveFrames does for a ref), PRESET -> the built-in design at 13x13, TEXT ->
     *  scrolling text of the rule text or the notification's sender name. frameDurMs is scaled
     *  by 1/speed; the stored loop field is a later WP's effect. */
    private fun ruleJobParts(ctx: Context, rule: AlertRuleDef, snap: AlertSnapshot): Triple<List<Frame>, Long, AlertDuration>? {
        val frames: List<Frame>
        val baseMs: Long
        when (rule.source) {
            "PRESET" -> {
                val d = com.jero009.openglyph.designs.Designs.byId(rule.glyphRef) ?: return null
                val now = runCatching { java.time.LocalDateTime.now() }.getOrDefault(java.time.LocalDateTime.MIN)
                frames = (0 until d.frames).map { d.render(13, it, now) }
                baseMs = com.jero009.openglyph.designs.animationDelayMs(d, 0)
            }
            "TEXT" -> {
                val t = (if (rule.useSenderName) snap.conversationLabel ?: snap.title else null)
                    ?: rule.text
                if (t.isBlank()) return null
                frames = (0 until 8).map { i ->
                    com.jero009.openglyph.text.scroll(
                        t, com.jero009.openglyph.text.PIXEL, com.jero009.openglyph.text.ScrollDir.L,
                        (rule.speed.coerceIn(0.5f, 2.0f) * 20).toInt().coerceAtLeast(10), i * 250L, 13)
                }
                baseMs = 250L
            }
            else -> { // GLYPH
                val g = AutomationEvents.resolveGlyph(rule.glyphRef, Settings.visibleCustomGlyphs(ctx))
                if (g == null || g.frames.isEmpty()) return null
                frames = g.frames.toList()
                baseMs = g.frameDurAt(0).toLong().coerceAtLeast(1)
            }
        }
        val dur = when (rule.durationRaw) {
            "LOOPS" -> AlertDuration.Loops(rule.durationValue.coerceIn(1, 30))
            "UNTIL_DISMISS" -> AlertDuration.UntilDismiss
            "UNTIL_UNLOCK" -> AlertDuration.UntilUnlock
            else -> AlertDuration.Seconds(rule.durationValue.coerceIn(1, 60))
        }
        val scaled = (baseMs / rule.speed.coerceIn(0.5f, 2.0f)).toLong().coerceAtLeast(20)
        return Triple(frames, scaled, dur)
    }

    private fun duration(ctx: Context): AlertDuration = when (AlertStore.durationModeRaw(ctx)) {
        "LOOPS" -> AlertDuration.Loops(AlertStore.loops(ctx))
        "UNTIL_DISMISS" -> AlertDuration.UntilDismiss
        "UNTIL_UNLOCK" -> AlertDuration.UntilUnlock
        else -> AlertDuration.Seconds(AlertStore.seconds(ctx))
    }

    private fun saver(ctx: Context): AlertSaver? =
        if (AlertStore.batterySaver(ctx)) AlertSaver(AlertStore.saverLoops(ctx), AlertStore.saverRestFrame(ctx)) else null

    /** ONE quiet decision (audit Task 1): the user's standing switch (`alert_keep_quiet`)
     *  OR the Rules engine's transient quiet state (`wp:b3_alerts_quiet`). */
    private fun quietNow(ctx: Context) =
        com.jero009.openglyph.rules.Rules.quietOr(
            AlertStore.keepQuiet(ctx),
            com.jero009.openglyph.rules.RuleStore.alertsQuiet(ctx),
        )

    // ---- environment flags (pure functions of these in the queue) ----

    private fun isInteractive(ctx: Context): Boolean =
        runCatching { (ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isInteractive ?: false }
            .getOrDefault(false)

    private fun keyguardLocked(ctx: Context): Boolean =
        runCatching { (ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isKeyguardLocked ?: false }
            .getOrDefault(false)

    private fun dndOn(ctx: Context): Boolean = runCatching {
        val filter = (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.currentInterruptionFilter
            ?: NotificationManager.INTERRUPTION_FILTER_ALL
        filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }.getOrDefault(false)
}
