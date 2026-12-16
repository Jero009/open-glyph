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
