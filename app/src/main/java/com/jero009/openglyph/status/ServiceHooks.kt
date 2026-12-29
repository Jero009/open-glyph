package com.jero009.openglyph.status

import android.content.Context
import android.os.Handler
import com.jero009.openglyph.alerts.Alerts
import com.jero009.openglyph.automation.AutomationRuntime
import com.jero009.openglyph.gestures.GestureRuntime // wp:b5core-gestures
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.rules.RuleRuntime // wp:b3-rules

/**
 * Integration seam for TriggerService (batch 0): work packages register their feature
 * start/stop here instead of editing TriggerService.kt. The service calls [start] as the LAST
 * statement of onCreate (after startForeground, so hooks see a fully started service; onStart
 * may still run BEFORE the matrix session is connected and before Triggers.start, so never
 * call the SDK directly, go through AppMode, and do not depend on tool state being started)
 * and [stop] in onDestroy immediately BEFORE the handler is drained, so hooks stop FIRST,
 * while the service's own tools and state are still live. Never rely on handler posts made
 * during stop executing: the handler is drained on the next line, so do synchronous cleanup.
 *
 * Convention for work packages: append EXACTLY ONE Hook line inside [buildHooks], wrapped in
 * `// wp:<name>` ... `// /wp:<name>` comments; never edit [start] or [stop]. startAll runs the
 * list in source order, stopAll in reverse, so teardown mirrors setup. A hook that throws is
 * logged via MatrixController.log and skipped: the remaining hooks still run and the service
 * never crashes from a hook failure.
 */
object ServiceHooks {

    /**
     * One feature hook; params are opaque to the runner core. onStop is called even if onStart
     * never ran or threw, so it must be safe without onStart: verify, clean up, return.
     */
    internal class Hook<P, S>(
        val name: String,
        val onStart: (P) -> Unit,
        val onStop: (S) -> Unit,
    )

    /** Start-side arguments passed to every hook's onStart: the service and its handler. */
    internal class StartArgs(val ctx: Context, val handler: Handler)

    /**
     * Ordered, exception-isolated runner core: android-free so plain JVM unit tests can
     * exercise it with opaque param types. Starts run in list order; a throwing hook is
     * logged via [log] and the remaining hooks still run.
     */
    internal fun <P, S> startAll(hooks: List<Hook<P, S>>, args: P, log: (String) -> Unit) {
        for (h in hooks) {
            try {
                h.onStart(args)
            } catch (t: Throwable) {
                if (t is InterruptedException) Thread.currentThread().interrupt()
                log("hook ${h.name} start failed: ${t.message}")
            }
        }
    }

    /** Stops run in reverse list order so teardown mirrors setup; isolation as in [startAll]. */
    internal fun <P, S> stopAll(hooks: List<Hook<P, S>>, args: S, log: (String) -> Unit) {
        for (i in hooks.indices.reversed()) {
            val h = hooks[i]
            try {
                h.onStop(args)
            } catch (t: Throwable) {
                if (t is InterruptedException) Thread.currentThread().interrupt()
                log("hook ${h.name} stop failed: ${t.message}")
            }
        }
    }

    /** The single hook list: work packages append here, never into [start] or [stop]. */
    private fun buildHooks(): List<Hook<StartArgs, Context>> {
        val hooks = ArrayList<Hook<StartArgs, Context>>()
        // Example of the wp:<name> convention (keep this commented example line; wp blocks go
        // here, one Hook line each, in this one place only):
        // // wp:b1-automation
        // hooks.add(Hook("b1-automation", { a -> Automation.start(a.ctx, a.handler) }, { c -> Automation.stop(c) }))
        // // /wp:b1-automation
        // wp:b1-automation
        hooks.add(Hook("b1-automation", { a -> AutomationRuntime.start(a.ctx) }, { c -> AutomationRuntime.stop(c) }))
        // /wp:b1-automation
        // wp:b4a-alerts
        hooks.add(Hook("b4a-alerts", { a -> Alerts.start(a.ctx) }, { c -> Alerts.stop(c) }))
        // /wp:b4a-alerts
        // wp:b5core-gestures
        hooks.add(Hook("b5core-gestures", { a -> GestureRuntime.start(a.ctx) }, { c -> GestureRuntime.stop(c) }))
        // /wp:b5core-gestures
        // wp:b3-rules
        hooks.add(Hook("b3-rules", { a -> RuleRuntime.start(a.ctx) }, { c -> RuleRuntime.stop(c) }))
        // /wp:b3-rules
        // wp:b15-achievements
        hooks.add(Hook("b15-achievements", { a -> com.jero009.openglyph.achievements.AchievementStore.onServiceStart(a.ctx) },
            { c -> com.jero009.openglyph.achievements.AchievementStore.onServiceStop(c) }))
        // /wp:b15-achievements
        return hooks
    }

    fun start(ctx: Context, handler: Handler) = startAll(buildHooks(), StartArgs(ctx, handler), MatrixController::log)

    fun stop(ctx: Context) = stopAll(buildHooks(), ctx, MatrixController::log)
}
