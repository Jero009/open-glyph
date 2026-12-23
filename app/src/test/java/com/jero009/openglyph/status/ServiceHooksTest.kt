package com.jero009.openglyph.status

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch 0 seam: the android-free runner core of [ServiceHooks]. Later work packages register
 * their feature start/stop hooks through it instead of editing TriggerService.kt; starts run
 * in registration order, stops in reverse so teardown mirrors setup, and one throwing hook is
 * logged and skipped without blocking the others or crashing the service. The typed wrappers
 * (ServiceHooks.start/stop) need real Context/Handler, which unit tests cannot mock, so the
 * tests drive the generic runner with opaque param types only.
 */
class ServiceHooksTest {

    private fun hook(
        name: String,
        onStart: () -> Unit = {},
        onStop: () -> Unit = {},
    ) = ServiceHooks.Hook<Any, Any>(name, { onStart() }, { onStop() })

    @Test
    fun `start runs hooks in registration order, stop runs them in reverse`() {
        val calls = ArrayList<String>()
        val hooks = listOf(
            hook("1", { calls.add("start1") }, { calls.add("stop1") }),
            hook("2", { calls.add("start2") }, { calls.add("stop2") }),
            hook("3", { calls.add("start3") }, { calls.add("stop3") }),
        )
        val log = ArrayList<String>()
        ServiceHooks.startAll(hooks, args = Any(), log = { log.add(it) })
        assertEquals(listOf("start1", "start2", "start3"), calls)
        assertTrue("no failures expected", log.isEmpty())
        ServiceHooks.stopAll(hooks, args = Any(), log = { log.add(it) })
        assertEquals(listOf("start1", "start2", "start3", "stop3", "stop2", "stop1"), calls)
    }

    @Test
    fun `a hook throwing in onStart is logged and skipped, hooks 2 and 3 still run`() {
        val calls = ArrayList<String>()
        val hooks = listOf(
            hook("boom", { throw IllegalStateException("kaboom") }),
            hook("2", { calls.add("start2") }),
            hook("3", { calls.add("start3") }),
        )
        val log = ArrayList<String>()
        ServiceHooks.startAll(hooks, args = Any(), log = { log.add(it) })
        assertEquals(listOf("start2", "start3"), calls)
        assertEquals(listOf("hook boom start failed: kaboom"), log)
    }

    @Test
    fun `a hook throwing in onStop is logged and skipped, the remaining stops still run`() {
        val calls = ArrayList<String>()
        val hooks = listOf(
            hook("1", onStop = { calls.add("stop1") }),
            hook("boom", onStop = { throw IllegalStateException("kaboom") }),
            hook("3", onStop = { calls.add("stop3") }),
        )
        val log = ArrayList<String>()
        ServiceHooks.stopAll(hooks, args = Any(), log = { log.add(it) })
        // reverse order: stop3 first, boom is skipped and logged, stop1 still runs
        assertEquals(listOf("stop3", "stop1"), calls)
        assertEquals(listOf("hook boom stop failed: kaboom"), log)
    }

    @Test
    fun `the runner forwards the typed wrapper's params as opaque values`() {
        // The typed wrapper passes StartArgs(ctx, handler) to onStart and the Context to onStop;
        // the core only forwards them, so any param types must work.
        data class Ctx(val id: Int)
        data class Hdl(val id: Int)
        data class Args(val ctx: Ctx, val handler: Hdl)
        val seen = ArrayList<String>()
        val hooks = listOf(
            ServiceHooks.Hook<Args, Ctx>(
                "a",
                { p -> seen.add("start ctx=${p.ctx.id} handler=${p.handler.id}") },
                { c -> seen.add("stop ctx=${c.id}") },
            )
        )
        ServiceHooks.startAll(hooks, Args(Ctx(7), Hdl(9)), {})
        ServiceHooks.stopAll(hooks, Ctx(7), {})
        assertEquals(listOf("start ctx=7 handler=9", "stop ctx=7"), seen)
    }

    @Test
    fun `a hook throwing in both onStart and onStop has both failures isolated and logged`() {
        val calls = ArrayList<String>()
        val hooks = listOf(
            hook("1", { calls.add("start1") }, { calls.add("stop1") }),
            hook("boom", { throw IllegalStateException("boomStart") }, { throw IllegalStateException("boomStop") }),
            hook("3", { calls.add("start3") }, { calls.add("stop3") }),
        )
        val log = ArrayList<String>()
        ServiceHooks.startAll(hooks, args = Any(), log = { log.add(it) })
        ServiceHooks.stopAll(hooks, args = Any(), log = { log.add(it) })
        // both neighbours run despite the throwing hook, in order / reverse order
        assertEquals(listOf("start1", "start3", "stop3", "stop1"), calls)
        assertEquals(
            listOf("hook boom start failed: boomStart", "hook boom stop failed: boomStop"),
            log,
        )
    }

    @Test
    fun `onStop is invoked even after the hook's onStart threw`() {
        // stopAll does not know whether a start succeeded: the hook stays in the list, so its
        // onStop runs regardless. This pins the "onStop must be safe without onStart" rule.
        val calls = ArrayList<String>()
        val hooks = listOf(
            hook("boom", { throw IllegalStateException("kaboom") }, { calls.add("stopBoom") }),
        )
        ServiceHooks.startAll(hooks, args = Any(), log = {})
        ServiceHooks.stopAll(hooks, args = Any(), log = {})
        assertEquals(listOf("stopBoom"), calls)
    }
}
