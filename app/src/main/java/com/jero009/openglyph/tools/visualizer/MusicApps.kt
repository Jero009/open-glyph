package com.jero009.openglyph.tools.visualizer

import android.media.session.PlaybackState

/** PlaybackState code this build treats as "this app is playing right now". */
const val PLAYBACK_STATE_PLAYING = PlaybackState.STATE_PLAYING

/**
 * Pure app awareness for the music visualizer (JVM tested).
 * [sessions] are (packageName, playbackState) pairs in MediaSessionManager priority order
 * (most important first); [playingPackage] picks the app that is actually playing.
 */
fun playingPackage(sessions: List<Pair<String, Int>>): String? =
    sessions.firstOrNull { it.second == PLAYBACK_STATE_PLAYING }?.first

/**
 * The include allowlist gate: an empty list means "All apps" (always render, legacy behaviour);
 * a non-empty list renders only while the detected playing package is on it.
 */
fun appIncluded(include: Set<String>, pkg: String?): Boolean =
    include.isEmpty() || (pkg != null && pkg in include)

/**
 * Include gate used by the service: when detection is UNKNOWN (no notification-listener access,
 * [sessionsKnown] false) the allowlist cannot be evaluated, so it must NOT block rendering -
 * the visualizer runs and the filter activates only once access makes detection real.
 */
fun includedOrUnknown(sessionsKnown: Boolean, include: Set<String>, pkg: String?): Boolean =
    !sessionsKnown || appIncluded(include, pkg)

/**
 * Installed apps that can play music: apps with a CATEGORY_APP_MUSIC launcher activity plus
 * apps exposing a MediaBrowserService. Used to populate the include picker even when
 * notification access is missing (no live sessions to enumerate). Self is excluded.
 */
fun mediaAppCandidates(pm: android.content.pm.PackageManager, self: String): List<Pair<String, String>> {
    val out = LinkedHashMap<String, String>()
    runCatching {
        for (ri in pm.queryIntentActivities(
            android.content.Intent(android.content.Intent.CATEGORY_APP_MUSIC).setAction(android.content.Intent.ACTION_MAIN),
            android.content.pm.PackageManager.MATCH_ALL)) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg != self) out[pkg] = ri.loadLabel(pm).toString()
        }
    }
    runCatching {
        for (si in pm.queryIntentServices(
            android.content.Intent("android.media.browse.MediaBrowserService"),
            android.content.pm.PackageManager.MATCH_ALL)) {
            val pkg = si.serviceInfo?.packageName ?: continue
            if (pkg != self && !out.containsKey(pkg)) out[pkg] = si.loadLabel(pm).toString()
        }
    }
    return out.entries.map { it.key to it.value }
}
