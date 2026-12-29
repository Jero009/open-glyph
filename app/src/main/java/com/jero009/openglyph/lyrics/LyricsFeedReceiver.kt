package com.jero009.openglyph.lyrics

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.jero009.openglyph.matrix.MatrixController

// wp:b8-lyrics
// WP-B8 local broadcast feed: thin exported manifest receiver for action
// com.jero009.openglyph.action.LYRICS_FEED with Museum-compatible extras (`lines`,
// `lyrics`, `offsetMs`, `payload`, `track`, `type` incl. `wordTimed`, `clear`). The feed
// path bypasses the .lrc FILE loading entirely (files are WP-B9's picker); the payload
// still goes through the pure parser. Third-party pushers must work: every extra shape is
// tolerated. Gated by the master switch (LyricsStore.enabled): a broadcast while disabled
// is ignored and logged. The sending package is logged on every delivery via a guarded
// chain (Intent.setPackage is optional for pushers; BroadcastReceiver.getSentFromPackage
// is API 34+ and not in this compile jar, so it is reached reflectively).
class LyricsFeedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val enabled = runCatching { LyricsStore.enabled(context) }.getOrDefault(false)
        if (!enabled) {
            MatrixController.log("lyrics: feed ignored, master switch off")
            return
        }
        val sender = senderPackage(intent)
        MatrixController.log("lyrics: feed from $sender")
        if (intent.getBooleanExtra("clear", false)) {
            LyricsStore.clearFeed(context)
            MatrixController.log("lyrics: feed cleared by $sender")
            return
        }
        val lrc = buildLrc(intent)
        if (lrc.isNullOrBlank()) {
            MatrixController.log("lyrics: feed from $sender had no lines/lyrics/payload")
            return
        }
        val track = intent.getStringExtra("track")
        val offset = runCatching { intent.getLongExtra("offsetMs", 0L) }.getOrDefault(0L)
            .takeIf { it != 0L } ?: runCatching { intent.getIntExtra("offsetMs", 0).toLong() }.getOrDefault(0L)
        val wordTimed = intent.getStringExtra("type") == TYPE_WORD_TIMED
        LyricsStore.saveFeed(
            context, lrc, track, offset, wordTimed, sender,
            atElapsedMs = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L),
        )
        MatrixController.log("lyrics: feed stored from $sender (track=$track wordTimed=$wordTimed)")
    }

    /** lrc text from `lyrics` / `payload`; a `lines` array/string gets synthetic timestamps. */
    private fun buildLrc(intent: Intent): String? {
        val lyrics = intent.getStringExtra("lyrics") ?: intent.getStringExtra("payload")
        val lines: String? = lyrics ?: runCatching {
            intent.getStringArrayExtra("lines")?.joinToString("\n")
        }.getOrNull() ?: runCatching { intent.getStringExtra("lines") }.getOrNull()
        val raw = lines?.trim().takeUnless { it.isNullOrEmpty() } ?: return null
        // already timed .lrc passes through; plain lines get synthetic stepping timestamps
        return if (LrcParser.LINE_TS.containsMatchIn(raw)) raw else LrcParser.synthLrc(raw.lines())
    }

    /**
     * Sender identification, guarded (SAFE API only): prefer an explicit intent package,
     * then the API 34+ BroadcastReceiver.getSentFromPackage()/getSentFromUid() reached
     * reflectively (absent from this android-36 compile jar), else "unknown".
     */
    private fun senderPackage(intent: Intent): String {
        intent.getPackage()?.let { return it }
        val viaReflection = runCatching {
            val m = BroadcastReceiver::class.java.getMethod("getSentFromPackage")
            (m.invoke(this) as? String)?.takeIf { it.isNotEmpty() }
        }.getOrNull() ?: runCatching {
            val m = BroadcastReceiver::class.java.getMethod("getSentFromUid")
            val uid = m.invoke(this) as? Int
            if (uid != null && uid >= 0) "uid:$uid" else null
        }.getOrNull()
        return viaReflection ?: "unknown"
    }

    companion object {
        const val ACTION = "com.jero009.openglyph.action.LYRICS_FEED"
        const val TYPE_WORD_TIMED = "wordTimed"
    }
}
// /wp:b8-lyrics
