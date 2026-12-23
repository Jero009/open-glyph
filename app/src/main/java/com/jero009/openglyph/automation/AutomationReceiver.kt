package com.jero009.openglyph.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.data.frameIndexAt
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.designs.animationDelayMs
import com.jero009.openglyph.designs.frameIndexAt as designFrameIndexAt
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.text.PIXEL
import com.jero009.openglyph.text.compose
import java.time.LocalDateTime

/**
 * WP-B1 android side: a dynamically registered RECEIVER_EXPORTED broadcast receiver (Museum
 * 16.7: exists ONLY while TriggerService runs, via the batch-0 ServiceHooks seam - no
 * manifest entry, no new permission, still zero INTERNET) plus the runtime that executes
 * parsed commands through AppMode holds (never direct SDK). SHOW text renders via the
 * batch-1a text module (B6-M1).
 */
private const val HOLD_ID = "automation:show"

class AutomationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AutomationRuntime.onBroadcast(context, intent)
    }
}

object AutomationRuntime {

    private var receiver: AutomationReceiver? = null
    private lateinit var scheduler: ShowScheduler

    /** ServiceHooks start: register the receiver when the master switch is on. */
    fun start(ctx: Context) {
        scheduler = ShowScheduler(
            now = { System.currentTimeMillis() },
            onFinished = { tag ->
                AppMode.hold(HOLD_ID, null)
                sendFinished(ctx, "show", tag)
            },
        )
        if (!Settings.toolEnabled(ctx, TOOL_ID)) {
            MatrixController.log("automation: switch off, receiver not registered")
            return
        }
        val r = AutomationReceiver()
        val filter = IntentFilter().apply { addAction(ACTION_RUN); addAction(ACTION_SHOW) }
        runCatching {
            ContextCompat.registerReceiver(ctx, r, filter, ContextCompat.RECEIVER_EXPORTED)
            receiver = r
        }.onFailure { MatrixController.log("automation: register failed: ${it.message}") }
    }

    /** ServiceHooks stop: synchronous unregister + teardown (the handler drains right after). */
    fun stop(ctx: Context) {
        receiver?.let { runCatching { ctx.unregisterReceiver(it) } }
        receiver = null
        if (this::scheduler.isInitialized) scheduler.dropSilently()
        AppMode.hold(HOLD_ID, null)
    }

    fun onBroadcast(ctx: Context, intent: Intent) {
        val b = AutomationBroadcast(
            action = intent.action,
            dataUri = intent.dataString,
            key = intent.getStringExtra("key"),
            automation = intent.getStringExtra("automation"),
            stop = intent.getStringExtra("stop"),
            glyph = intent.getStringExtra("glyph"),
            design = intent.getStringExtra("design"),
            text = intent.getStringExtra("text"),
            seconds = intent.getIntExtra("seconds", -1).takeIf { it != -1 },
            loops = intent.getIntExtra("loops", -1).takeIf { it != -1 },
            tag = intent.getStringExtra("tag"),
        )
        val cmd = Automation.parse(b, enabled = Settings.toolEnabled(ctx, TOOL_ID)) ?: return
        if (!Automation.keyMatches(b.key, Settings.automationKey(ctx))) {
            Settings.recordAutomationWrongKey(ctx, System.currentTimeMillis())
            MatrixController.log("automation: wrong key")
            return
        }
        when (cmd) {
            is AutomationCommand.Run -> runEvent(ctx, cmd)
            is AutomationCommand.Show -> showCommand(ctx, cmd)
        }
    }

    // ---- command execution ----

    private fun runEvent(ctx: Context, cmd: AutomationCommand.Run) {
        val ev = AutomationEvents.find(Settings.automationEventsStore(ctx), cmd.name)
        if (cmd.stop) {
            if (scheduler.stop()) MatrixController.log("automation: stopped ${cmd.name}")
            return
        }
        if (ev == null) return
        val g = AutomationEvents.resolveGlyph(ev.glyphRef, Settings.visibleCustomGlyphs(ctx)) ?: return
        beginGlyph(g, whileItLasts = ev.whileItLasts, loops = 1, tag = "automation:${ev.name}")
    }

    private fun showCommand(ctx: Context, cmd: AutomationCommand.Show) {
        val ok = when {
            cmd.text != null -> {
                val f = compose(cmd.text, PIXEL, 13) ?: return sendFinishedNow(ctx, cmd.tag)
                scheduler.begin({ f }, lengthMs = cmd.seconds * 1000L, capMs = WHILE_IT_LASTS_CAP_MS, tag = cmd.tag)
            }
            cmd.glyph != null -> {
                val g = AutomationEvents.resolveGlyph(cmd.glyph, Settings.visibleCustomGlyphs(ctx))
                    ?: return sendFinishedNow(ctx, cmd.tag)
                beginGlyph(g, whileItLasts = false, loops = cmd.loops, tag = cmd.tag)
            }
            cmd.design != null -> {
                val d = Designs.byId(cmd.design) ?: return sendFinishedNow(ctx, cmd.tag)
                beginDesign(d, loops = cmd.loops, tag = cmd.tag)
            }
            else -> false
        }
        if (!ok) {
            // replaced by nothing: clear any active show silently, then FINISHED immediately
            scheduler.dropSilently()
            AppMode.hold(HOLD_ID, null)
            sendFinishedNow(ctx, cmd.tag)
        } else AppMode.hold(HOLD_ID) { scheduler.frame() }
    }

    private fun beginGlyph(g: com.jero009.openglyph.data.CustomGlyph, whileItLasts: Boolean, loops: Int, tag: String?): Boolean {
        val durs: List<Int> = List(g.frames.size) { i -> g.frameDurAt(i) }
        val cycle = durs.sum().toLong().coerceAtLeast(1)
        val length = if (whileItLasts) null else cycle * loops.coerceAtLeast(1)
        return scheduler.begin({ elapsed ->
            g.frames[frameIndexAt(elapsed, durs)]
        }, lengthMs = length, capMs = WHILE_IT_LASTS_CAP_MS, tag = tag)
    }

    private fun beginDesign(d: com.jero009.openglyph.designs.Design, loops: Int, tag: String?): Boolean {
        val durs = List(d.frames) { i -> animationDelayMs(d, i) }
        val cycle = durs.sum().coerceAtLeast(1)
        return scheduler.begin({ elapsed ->
            d.render(13, designFrameIndexAt(d, elapsed), LocalDateTime.now())
        }, lengthMs = cycle * loops.coerceAtLeast(1), capMs = WHILE_IT_LASTS_CAP_MS, tag = tag)
    }

    private fun sendFinishedNow(ctx: Context, tag: String?) = sendFinished(ctx, "show", tag)

    /** Outbound FINISHED (`kind: show|alert`, optional `tag`) to any listening app. */
    private fun sendFinished(ctx: Context, kind: String, tag: String?) {
        runCatching {
            val i = Intent(ACTION_FINISHED).putExtra("kind", kind)
            if (tag != null) i.putExtra("tag", tag)
            ctx.sendBroadcast(i)
        }
    }

    /**
     * Outbound TRIGGER behind the "tell other apps" switch (`event`: uppercase trigger id).
     * Sender shipped here; the call site lands with WP-B3 (the trigger engine owns firing,
     * and batch 0 forbids TriggerService edits for B1).
     */
    fun notifyTriggerFired(ctx: Context, triggerId: String) {
        if (!Settings.automationTellApps(ctx)) return
        runCatching {
            ctx.sendBroadcast(Intent(ACTION_TRIGGER).putExtra("event", triggerId.uppercase()))
        }
    }
}

/** Master switch id: stored as tool_automation, so anyToolEnabled picks it up with zero TriggerService edits. */
const val TOOL_ID = "automation"
