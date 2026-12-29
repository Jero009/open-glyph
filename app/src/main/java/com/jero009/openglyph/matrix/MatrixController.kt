package com.jero009.openglyph.matrix

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import com.jero009.openglyph.status.PushDedupe
import android.os.Handler
import android.os.Looper
// wp:b6m2-text (WP-B6-M2 SDK marquee imports - see the append block at the bottom)
import android.util.Range
import com.nothing.ketchum.GlyphMatrixFrame
import com.nothing.ketchum.GlyphMatrixFrameWithMarquee
import com.nothing.ketchum.GlyphMatrixObject
// /wp:b6m2-text
import com.nothing.ketchum.Common
import com.nothing.ketchum.Glyph
import com.nothing.ketchum.GlyphMatrixManager

/** Process-wide wrapper around Nothing's GlyphMatrixManager, shared by the screen and the foreground service. */
object MatrixController {
    private var gmm: GlyphMatrixManager? = null
    private var ready = false
    private var armed: String? = null          // which frame API the session is armed for
    private var appCtx: Context? = null
    private var pendingPush: (() -> Unit)? = null   // frame to push once the rebuilt session is up
    private var rebuilding = false                  // a session rebuild is in flight
    private var lastAppPushAt = 0L                  // elapsedRealtime of the last app-mode push
    private var lastInvalidatedAtMs = 0L            // elapsedRealtime of the last dedupe-cache drop
    private val pushDedupe = PushDedupe()           // last frame actually accepted by the SDK
    private var healCount = 0                       // consecutive push failures -> re-arm attempts
    private var lastHealAt = 0L                     // elapsedRealtime of the last re-arm attempt

    /** elapsedRealtime of the last extended-scale volume event; classic duplicates within 1 s are dropped. */
    var lastExtendedAtMs = 0L
    private fun nowMs(): Long = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
    val lines = mutableStateListOf<String>()          // UI log
    var live = mutableStateOf<Frame?>(null)           // last frame sent by the service, mirrored on screen

    fun device(): String? = runCatching {
        when {
            Common.is25111p() -> Glyph.DEVICE_25111p
            Common.is23112() -> Glyph.DEVICE_23112
            else -> null
        }
    }.getOrNull()

    fun matrixLength(): Int = if (device() == null) 13 else Common.getDeviceMatrixLength()

    fun log(s: String) {
        Log.i("OpenGlyph", s)
        // timestamp prefix (seconds since process start, one decimal): a Diagnostics paste shows
        // the exact latency chain - event -> push failed -> re-arm -> resumed - without guessing
        val t = nowMs() / 100.0
        lines.add("[%8.1fs] %s".format(t, s))
        if (lines.size > 200) lines.removeAt(0)
    }

    /** Binds the Glyph service once. onReady fires after a successful register. Safe to call repeatedly. */
    fun connect(context: Context, onReady: (() -> Unit)? = null) {
        val dev = device() ?: run { log("unsupported device: ${Build.MODEL}"); return }
        if (appCtx == null) appCtx = context.applicationContext
        if (rebuilding) { pendingPush = onReady; return }
        if (ready && armed != null) { onReady?.invoke(); return }
        val m = GlyphMatrixManager.getInstance(context.applicationContext)
            ?: run { log("GlyphMatrixManager unavailable"); return }
        gmm = m
        m.init(object : GlyphMatrixManager.Callback {
            override fun onServiceConnected(name: ComponentName) {
                ready = m.register(dev)
                armed = if (ready) "app" else null   // register() opens the app-mode session
                log("service connected, register($dev)=$ready")
                pendingPush?.invoke(); pendingPush = null
            }
            override fun onServiceDisconnected(name: ComponentName) { ready = false; armed = null; invalidateAppPush(); log("service disconnected") }
        })
    }

    /**
     * One process owns one display slot, and the first registration fixes its mode: toy frames
     * (setMatrixFrame) and app frames (setAppMatrixFrame) cannot share one session. When a push
     * needs the other mode, rebuild the session fresh in that mode, then push.
     */
    private fun arm(mode: String, push: () -> Unit) {
        if (rebuilding) { pendingPush = push; return }   // one rebuild at a time; latest frame wins
        if (armed == mode && ready) { push(); return }
        val ctx = appCtx ?: return
        val dev = device() ?: return
        pendingPush = push
        rebuilding = true
        invalidateAppPush()   // re-registration resets the display slot - the queued push must go out even if content-equal
        runCatching { gmm?.unInit() }
        val m = GlyphMatrixManager.getInstance(ctx) ?: run { rebuilding = false; return }
        gmm = m
        ready = false
        m.init(object : GlyphMatrixManager.Callback {
            override fun onServiceConnected(name: ComponentName) {
                ready = runCatching { m.register(dev) }.getOrDefault(false)
                armed = if (ready) mode else null
                rebuilding = false
                log("re-armed $mode ready=$ready")
                pendingPush?.invoke(); pendingPush = null
            }
            override fun onServiceDisconnected(name: ComponentName) { ready = false; invalidateAppPush(); log("service disconnected") }
        })
    }

    fun showToy(frame: Frame) {
        val f = toHardwareLevels(frame)
        fun payload() {
            runCatching { gmm?.setMatrixFrame(f) }
                .onSuccess { log("toy setMatrixFrame ok") }
                .onFailure { sdkFailed("toy", ::payload, it) }
        }
        arm("toy", ::payload)
    }

    /**
     * A failed SDK write means the session died under us (another glyph SDK consumer like
     * Snapchat can tear it down, or the service dropped it): without a rebuild every later
     * push fails the same way and the matrix looks dead. Tear the session down and re-arm in
     * the same mode, then retry the exact frame. Rate-limited: max 3 attempts per 30 s window
     * so a permanently hostile slot cannot turn into a rebuild loop (a success resets the count).
     */
    private fun sdkFailed(mode: String, retry: () -> Unit, err: Throwable) {
        val now = nowMs()
        log("$mode push failed: $err -> re-arming session")
        if (now - lastHealAt > 30_000L) healCount = 0   // a quiet window resets the failure budget
        if (healCount >= 3) {
            log("re-arm skipped: too many failures in the window")
        } else {
            healCount++
            lastHealAt = now
            runCatching { gmm?.unInit() }
            ready = false
            armed = null
            rebuilding = false
            invalidateAppPush()
            arm(mode, retry)
        }
    }

    internal fun healAllowed(nowMs: Long, lastHealAtMs: Long, count: Int,
                             windowMs: Long, maxHeals: Int): Boolean {
        val c = if (nowMs - lastHealAtMs > windowMs) 0 else count   // quiet window resets the budget
        return c < maxHeals
    }

    /**
     * Pushes an app-mode frame, skipping redundant SDK writes: the matrix keeps the last frame,
     * so a content-equal frame (static AOD design at a 1000 ms tick, unchanged hold) is not sent
     * again. The dedupe cache is only valid while the app session is still armed with exactly
     * the recorded frame on the slot - closeApp, session rebuilds and disconnects invalidate it.
     */
    fun showApp(frame: Frame) {
        live.value = frame   // the hero preview mirrors the AUTHORED frame; only the SDK write is scaled
        val f = toHardwareLevels(frame)
        lastAppPushAt = nowMs()   // kept truthful even when the write is deduped: the app IS drawing
        if (!pushDedupe.shouldPush(f)) return
        fun payload() {
            runCatching { gmm?.setAppMatrixFrame(f) }
                .onSuccess { pushDedupe.record(f); healCount = 0 }
                .onFailure { sdkFailed("app", ::payload, it) }
        }
        arm("app", ::payload)
    }

    /** Drops the push-dedupe cache: the next app frame goes to the SDK even if content-equal
     *  to the last one (hold/toy transitions, closeApp, session rebuild). Never leaves the
     *  display slot showing content the cache wrongly believes is already there. */
    fun invalidateAppPush() {
        pushDedupe.invalidate()
        lastInvalidatedAtMs = nowMs()
    }

    /** Fresh failure budget: a charging plug/unplug transition starts a new system-animation
     *  cycle that can kill the session repeatedly; without this, heal attempts carried over
     *  from the previous transition could exhaust the 3-per-30 s cap and leave the glyph dark. */
    fun resetHealBudget() {
        healCount = 0
        lastHealAt = 0
    }

    /** Full session teardown + re-arm in app mode - the PROACTIVE version of the failure heal.
     *  After charging transitions the session can go zombie: pushes "succeed" into a slot the
     *  system AOD pipeline owns, the user sees dark, and only a rebuild (which opening the app
     *  also triggers) re-registers and brings the pixels back. */
    fun rebuildAppSession() {
        log("rebuilding app session (charging transition)")
        runCatching { gmm?.unInit() }
        ready = false
        armed = null
        rebuilding = false
        invalidateAppPush()
        arm("app") { }
    }

    /** ms since the last cache invalidation (Long.MAX_VALUE when never) - the service keeps the
     *  fast tick briefly after an invalidation so the changed frame is pushed without waiting
     *  a full slow tick. */
    fun msSinceAppInvalidation(nowMs: Long): Long =
        if (lastInvalidatedAtMs == 0L) Long.MAX_VALUE else nowMs - lastInvalidatedAtMs

    /** True while tools or flashes own the matrix (plus a cooldown) - the AOD toy must yield. */
    fun appRecentlyActive(): Boolean =
        AppMode.holdsActive() || AppMode.flashBusy() || nowMs() - lastAppPushAt < 4000

    fun closeApp() {
        live.value = null
        invalidateAppPush()   // the slot is (about to be) dark - the returning design must push, not dedupe-skip
        runCatching { gmm?.closeAppMatrix() }.onFailure { log("closeAppMatrix failed: $it") }
    }

    // wp:b6m2-text (WP-B6-M2 SDK marquee push path - the ONLY lines this WP adds here)
    //
    // Call shape pinned from app/libs/glyph-matrix-sdk-2.0.aar by javap -c -p on
    // GlyphMatrixFrameWithMarquee (SDK 2.0):
    //   GlyphMatrixFrame.Builder()
    //     .addMid(GlyphMatrixObject.Builder()
    //       .setText(text, brightness, android.util.Range(lower, upper)).build())
    //     .buildWithMarquee(context, Handler, durationMs, stepPx, listener)
    //   -> GlyphMatrixFrameWithMarquee; frame.startMarquee() self-ticks on the Handler
    //   (postDelayed(mTickRunnable, mDuration)) and calls listener.onFrameUpdate(int[])
    //   each step; frame.stopMarquee() cancels the ticker. The listener's int[] is already
    //   hardware-space, so it is forwarded to gmm.setMatrixFrame(int[]) (toy path) as-is.
    // The animator scrolls a text band HORIZONTALLY in one direction only
    // (TextMarqueeConfig.delta drives positionX; vertical only for marqueeType FORCE in
    // setupTextMarqueeConfig) and renders with the SDK's own font, so it fits exactly the
    // classic right-to-left marquee (ScrollDir.L, TextScreen's usesSdkMarquee decision);
    // R/U/D and app mode fall back to the M1 Scroll compositing (TextScreen push loop).
    // NOTE (plan D8): Museum's richer animator is not in SDK 2.0 - this path is the plain
    // single-band text marquee only.
    private var textMarqueeFrame: GlyphMatrixFrameWithMarquee? = null

    /** Push a scrolling text via the SDK marquee frame type (toy path). */
    fun showTextMarquee(text: String) {
        val ctx = appCtx ?: return
        if (device() == null) return
        fun payload() {
            val handler = Handler(Looper.getMainLooper())
            val obj = GlyphMatrixObject.Builder()
                .setText(text, 200, Range(0, 12)).build()
            val f = GlyphMatrixFrame.Builder().addMid(obj).buildWithMarquee(ctx, handler, 150, 1,
                GlyphMatrixFrameWithMarquee.OnDataUpdateListener { frame ->
                    if (AppMode.holdsActive()) return@OnDataUpdateListener   // a tool/flash owns the slot
                    runCatching { gmm?.setMatrixFrame(frame) }
                })
            textMarqueeFrame = f
            runCatching {
                gmm?.setMatrixFrame(f.render())   // first frame immediately, ticker takes over
                f.startMarquee()
                log("text marquee started: $text")
            }.onFailure { log("text marquee failed: $it") }
        }
        arm("toy", ::payload)
    }

    /** Stop the marquee ticker (tool disabled, path switch, screen left). */
    fun stopTextMarquee() {
        textMarqueeFrame?.let { runCatching { it.stopMarquee() } }
        textMarqueeFrame = null
    }
    // /wp:b6m2-text
}
