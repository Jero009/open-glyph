package com.jero009.openglyph.data

import android.content.Context
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The persisted last-crash breadcrumb: the default uncaught-exception handler writes ONE compact
 * line into the settings prefs; the next launch drains it into the (in-memory) diagnostics ring,
 * so a crash leaves evidence behind instead of dying with the process.
 */
object CrashLog {
    internal const val MAX_LEN = 300
    private const val PREFS = "open_glyph"
    private const val KEY = "crash_breadcrumb"
    private val installed = AtomicBoolean(false)

    /** Pure (JVM tested): "crash@<ms> <thread> <Class>: <message> at <frame1> at <frame2> at
     *  <frame3> | <n> more". Frames are the top 3 of the ROOT cause's stack (anonymous-inner
     *  "$1" suffixes stripped to "…"). Never contains a newline; capped at [MAX_LEN] chars
     *  ('…' marks a truncation). */
    fun crashLine(timeMs: Long, thread: String, throwable: Throwable): String {
        val root = rootCauseOf(throwable)
        val sb = StringBuilder("crash@").append(timeMs).append(' ').append(clean(thread)).append(' ')
            .append(clean(throwable.javaClass.name)).append(": ").append(clean(throwable.message ?: ""))
        val frames = root.stackTrace
        frames.take(3).forEach { f -> sb.append(" at ").append(frameText(f)) }
        if (frames.size > 3) sb.append(" | ").append(frames.size - 3).append(" more")
        return sb.toString().let { if (it.length <= MAX_LEN) it else it.take(MAX_LEN - 1) + "…" }
    }

    /** Installs the process-wide handler once (idempotent): write the breadcrumb, then ALWAYS
     *  delegate to the previous handler - the write must never delay or swallow the crash. */
    fun install(ctx: Context) {
        if (!installed.compareAndSet(false, true)) return
        val appCtx = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                // commit(), never apply(): the process dies right after this write, and an
                // async write can be lost. One small string, so the synchronous cost is nil.
                appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY, crashLine(System.currentTimeMillis(), t.name, e)).commit()
            }
            previous?.uncaughtException(t, e)
        }
    }

    /** Reads and clears the persisted breadcrumb; null when the previous run did not crash. */
    fun drain(ctx: Context): String? {
        val prefs = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val line = prefs.getString(KEY, null) ?: return null
        prefs.edit().remove(KEY).apply()
        return line
    }

    /** Ends at the deepest cause; stops where a cause CYCLE closes, because mutual causation
     *  (x.initCause(y); y.initCause(x)) is legal Java and would otherwise hang the death-moment
     *  handler forever. Throwable equality is identity, so a plain HashSet is the visited set. */
    private fun rootCauseOf(t: Throwable): Throwable {
        val seen = HashSet<Throwable>()
        var cur = t
        while (cur.cause != null && seen.add(cur)) cur = cur.cause!!
        return cur
    }

    private fun clean(s: String): String = s.replace(Regex("[\\r\\n\\t]"), " ")

    /** "TriggerService$1.renderLoop(TriggerService.kt:123)" style frame, anonymous suffixes -> "…". */
    private fun frameText(f: StackTraceElement): String {
        val cls = f.className.substringAfterLast('.').replace(Regex("(\\$\\d+)+$"), "…")
        return "$cls.${f.methodName}(${f.fileName}:${f.lineNumber})"
    }
}
