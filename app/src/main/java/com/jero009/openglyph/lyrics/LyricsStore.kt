package com.jero009.openglyph.lyrics

import android.content.Context

// wp:b8-lyrics
// WP-B8 lyrics persistence on the shared 'open_glyph' prefs, own wp:b8_ keys - nothing new
// in data/Settings.kt (same pattern as TextStore's wp:b6m2_ keys). Holds the master switch
// (default OFF), the .lrc folder path the WP-B9 UI will wire a picker to, and the currently
// active broadcast feed state (the raw lrc-shaped payload + timing base), so the
// VisualizerService hook can rebuild the renderer without re-receiving a broadcast.

object LyricsStore {
    private const val KEY_ENABLED = "wp:b8_enabled"          // master switch, default off
    private const val KEY_LRC_DIR = "wp:b8_lrc_dir"          // .lrc folder path (WP-B9 UI)
    private const val KEY_FEED_LRC = "wp:b8_feed_lrc"        // active feed payload (lrc text)
    private const val KEY_FEED_TRACK = "wp:b8_feed_track"    // feed's track name
    private const val KEY_FEED_AT = "wp:b8_feed_at_ms"       // elapsedRealtime at delivery
    private const val KEY_FEED_OFFSET = "wp:b8_feed_offset_ms"
    private const val KEY_FEED_WORD_TIMED = "wp:b8_feed_word_timed" // type == wordTimed
    private const val KEY_FEED_SENDER = "wp:b8_feed_sender"

    private fun p(ctx: Context) = ctx.getSharedPreferences("open_glyph", Context.MODE_PRIVATE)

    fun enabled(ctx: Context): Boolean = runCatching { p(ctx).getBoolean(KEY_ENABLED, false) }.getOrDefault(false)

    fun setEnabled(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean(KEY_ENABLED, v).apply()

    fun lrcDir(ctx: Context): String = p(ctx).getString(KEY_LRC_DIR, "") ?: ""

    fun setLrcDir(ctx: Context, v: String) = p(ctx).edit().putString(KEY_LRC_DIR, v).apply()

    /** Stores a delivered feed. [atElapsedMs] is the SystemClock.elapsedRealtime() delivery base. */
    fun saveFeed(ctx: Context, lrc: String, track: String?, offsetMs: Long, wordTimed: Boolean, sender: String, atElapsedMs: Long) {
        p(ctx).edit()
            .putString(KEY_FEED_LRC, lrc)
            .putString(KEY_FEED_TRACK, track ?: "")
            .putLong(KEY_FEED_AT, atElapsedMs)
            .putLong(KEY_FEED_OFFSET, offsetMs)
            .putBoolean(KEY_FEED_WORD_TIMED, wordTimed)
            .putString(KEY_FEED_SENDER, sender)
            .apply()
    }

    /** The raw feed payload, or null when no feed is active (cleared / never received). */
    fun feedLrc(ctx: Context): String? = p(ctx).getString(KEY_FEED_LRC, null)?.takeIf { it.isNotEmpty() }

    fun feedTrack(ctx: Context): String? = p(ctx).getString(KEY_FEED_TRACK, null)?.takeIf { it.isNotEmpty() }

    /** elapsedRealtime ms the feed was delivered at; -1 when no feed is active. */
    fun feedAtMs(ctx: Context): Long = p(ctx).getLong(KEY_FEED_AT, -1L)

    fun feedOffsetMs(ctx: Context): Long = p(ctx).getLong(KEY_FEED_OFFSET, 0L)

    fun feedWordTimed(ctx: Context): Boolean = p(ctx).getBoolean(KEY_FEED_WORD_TIMED, false)

    fun feedSender(ctx: Context): String? = p(ctx).getString(KEY_FEED_SENDER, null)?.takeIf { it.isNotEmpty() }

    /** `clear` broadcast (or track change): drops the active feed, the visualizer returns. */
    fun clearFeed(ctx: Context) {
        p(ctx).edit().remove(KEY_FEED_LRC).remove(KEY_FEED_TRACK).remove(KEY_FEED_AT)
            .remove(KEY_FEED_OFFSET).remove(KEY_FEED_WORD_TIMED).remove(KEY_FEED_SENDER).apply()
    }
}
// /wp:b8-lyrics
