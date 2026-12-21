package com.jero009.openglyph.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Crash breadcrumb guards: the persisted line is compact, newline-free, capped, carries the
 *  top exception and the ROOT cause's top 3 frames (anonymous inner classes stripped). */
class CrashLogTest {

    private fun throwable(vararg frames: StackTraceElement, cause: Throwable? = null): Throwable {
        val t = RuntimeException("boom", cause)
        t.stackTrace = frames
        return t
    }

    private fun frame(cls: String, method: String = "run", file: String = "TriggerService.kt", line: Int = 1) =
        StackTraceElement(cls, method, file, line)

    @Test fun lineCarriesTimestampThreadAndTopException() {
        val line = CrashLog.crashLine(1766336400000, "main", IllegalStateException("boom"))
        assertTrue(line.startsWith("crash@1766336400000 "))
        assertTrue("thread name present", line.contains(" main "))
        assertTrue("exception class + message present", line.contains("java.lang.IllegalStateException: boom"))
    }

    @Test fun framesComeFromTheRootCause_cappedAtTopThree() {
        val root = throwable(
            frame("com.jero009.openglyph.status.TriggerService", "renderLoop", "TriggerService.kt", 123),
            frame("com.jero009.openglyph.status.TriggerService", "access\$000"),
            frame("android.os.Handler", "handleCallback", "Handler.java", 938),
            frame("android.os.Looper", "loopOnce", "Looper.java", 201),
            frame("java.lang.Thread", "run", "Thread.java", 1012),
        )
        val line = CrashLog.crashLine(1, "main", RuntimeException("wrapper", root))
        assertTrue(line.contains("TriggerService.renderLoop(TriggerService.kt:123)"))
        assertTrue(line.contains("Handler.handleCallback"))
        assertFalse("4th frame of the root cause is capped away", line.contains("Looper.loopOnce"))
        assertTrue("overflow counted", line.trimEnd().endsWith("| 2 more"))
    }

    @Test fun anonymousInnerClassSuffixesStripToEllipsis() {
        val line = CrashLog.crashLine(1, "main", throwable(
            frame("com.jero009.openglyph.status.TriggerService\$1", "renderLoop"),
            frame("com.jero009.openglyph.status.TriggerService\$1\$2", "access\$000"),
        ))
        assertTrue(line.contains("TriggerService….renderLoop"))
        assertFalse("no raw \$N suffix survives", line.contains("\$1"))
        assertTrue(line.contains("TriggerService….access"))
    }

    @Test fun lineNeverContainsANewline_evenWhenTheMessageDoes() {
        val line = CrashLog.crashLine(1, "main\nthread?", IllegalStateException("one\ntwo\rthree"))
        assertFalse(line.contains('\n'))
        assertFalse(line.contains('\r'))
        assertTrue(line.contains("one two three"))
    }

    @Test fun lineCappedAt300Chars_withTruncationMark() {
        val line = CrashLog.crashLine(1, "main", IllegalStateException("x".repeat(1000)))
        assertEquals(300, line.length)
        assertTrue(line.endsWith("…"))
    }

    @Test fun deepCauseChainWalksToTheRootWithoutHanging() {
        var t: Throwable = throwable(frame("com.jero009.openglyph.status.Root", "run"))
        repeat(15) { t = RuntimeException("wrapper$it", t) }   // 15-deep wrapper chain
        val line = CrashLog.crashLine(1, "main", t)
        assertTrue("root's frame shows, wrappers skipped", line.contains("Root.run"))
    }

    @Test fun mutualCauseCycleTerminatesInsteadOfHanging() {
        val a = RuntimeException("outer")
        val b = RuntimeException("inner")
        a.initCause(b); b.initCause(a)   // legal Java: a mutual cause cycle is constructible
        val line = CrashLog.crashLine(1, "main", a)
        assertFalse(line.contains('\n'))
        assertTrue(line.contains("java.lang.RuntimeException: outer"))
    }
}
