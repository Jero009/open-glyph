package com.jero009.openglyph.status

import android.content.Context
import android.os.Handler
import com.jero009.openglyph.matrix.MatrixController

/**
 * Integration seam for TriggerService (batch 0): work packages register their feature
 * start/stop here instead of editing TriggerService.kt. The service calls [start] as the LAST
 * statement of onCreate (after startForeground, so hooks see a fully started service) and
 * [stop] in onDestroy immediately BEFORE the handler is drained, so hooks can still use it
 * for cleanup posts.
 *
 * Convention for work packages: add EXACTLY ONE line inside [start] and the identical line
 * inside [stop], wrapped in `// wp:<name>` ... `// /wp:<name>` comments. startAll runs the
 * list in source order, stopAll in reverse, so teardown mirrors setup. A hook that throws is
 * logged via MatrixController.log and skipped: the remaining hooks still run and the service
 * never crashes from a hook failure.
 */
object ServiceHooks {

    /** One feature hook; params are opaque to the runner core. */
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
                log("hook ${h.name} stop failed: ${t.message}")
            }
        }
    }

    fun start(ctx: Context, handler: Handler) {
        val hooks = ArrayList<Hook<StartArgs, Context>>()
        // Example of the wp:<name> convention (keep this identical line pair in start and stop):
        // // wp:b1-automation
        // hooks.add(Hook("b1-automation", { a -> Automation.start(a.ctx, a.handler) }, { c -> Automation.stop(c) }))
        // // /wp:b1-automation
        startAll(hooks, StartArgs(ctx, handler), MatrixController::log)
    }

    fun stop(ctx: Context) {
        val hooks = ArrayList<Hook<StartArgs, Context>>()
        // Example of the wp:<name> convention (keep this identical line pair in start and stop):
        // // wp:b1-automation
        // hooks.add(Hook("b1-automation", { a -> Automation.start(a.ctx, a.handler) }, { c -> Automation.stop(c) }))
        // // /wp:b1-automation
        stopAll(hooks, ctx, MatrixController::log)
    }
}
