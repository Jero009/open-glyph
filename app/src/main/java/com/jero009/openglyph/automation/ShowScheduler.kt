package com.jero009.openglyph.automation

import com.jero009.openglyph.matrix.Frame

/**
 * WP-B1 SHOW/RUN window state machine, pure: an injected clock and a finished-callback make
 * plain JVM tests possible (Museum 16.7 semantics). The caller supplies an elapsed-driven
 * frame provider (returns null when its own playback cycle ends); this class owns the replace
 * rule (a second SHOW replaces the first and the replaced one sends NO finished broadcast),
 * the immediate FINISHED for a show with nothing to draw, the tag echo, and the cap.
 */
class ShowScheduler(
    private val now: () -> Long,
    private val onFinished: (tag: String?) -> Unit,
) {
    private var provider: ((elapsedMs: Long) -> Frame?)? = null
    private var startedAtMs: Long = 0
    private var endAtMs: Long = Long.MAX_VALUE
    private var tag: String? = null
    private var done = true

    val showing: Boolean get() = !done

    /**
     * Begin (or replace) a show. Returns false when [provider] has nothing to draw at
     * elapsed 0 - the caller treats that as "SHOW with nothing to draw" and broadcasts
     * FINISHED itself immediately (a replaced show sends nothing; an empty one does).
     */
    fun begin(provider: (elapsedMs: Long) -> Frame?, lengthMs: Long?, capMs: Long, tag: String?): Boolean {
        val first = runCatching { provider(0L) }.getOrNull() ?: return false
        this.provider = provider
        this.tag = tag
        startedAtMs = now()
        done = false
        val length = lengthMs?.coerceAtLeast(1) ?: Long.MAX_VALUE
        val cap = capMs.coerceAtLeast(1)
        endAtMs = startedAtMs + minOf(length, cap)
        return true
    }

    /** Current frame, or null when nothing is showing. Ends the show (with FINISHED) on cap
     *  expiry or when the provider's cycle is over. */
    fun frame(): Frame? {
        if (done) return null
        val t = now()
        if (t >= endAtMs) { finish(); return null }
        val f = runCatching { provider?.invoke(t - startedAtMs) }.getOrNull()
        if (f == null) finish()
        return f
    }

    /** Stop the active show now, broadcasting FINISHED. True when something was stopped. */
    fun stop(): Boolean {
        if (done) return false
        finish()
        return true
    }

    /** Drop any active show WITHOUT a FINISHED broadcast (service teardown). */
    fun dropSilently() {
        provider = null
        tag = null
        done = true
        endAtMs = Long.MAX_VALUE
    }

    private fun finish() {
        val t = tag
        provider = null
        tag = null
        done = true
        endAtMs = Long.MAX_VALUE
        onFinished(t)
    }
}
