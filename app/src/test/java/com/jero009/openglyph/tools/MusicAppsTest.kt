package com.jero009.openglyph.tools

import com.jero009.openglyph.tools.visualizer.PLAYBACK_STATE_PLAYING
import com.jero009.openglyph.tools.visualizer.appIncluded
import com.jero009.openglyph.tools.visualizer.playingPackage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** App awareness: which app plays, and whether the include allowlist lets it render. */
class MusicAppsTest {
    private fun playing(pkg: String) = pkg to PLAYBACK_STATE_PLAYING
    private fun paused(pkg: String) = pkg to 2

    @Test fun playingPackagePicksTheFirstPlayingSession() {
        assertNull(playingPackage(emptyList()))
        assertNull(playingPackage(listOf(paused("com.spotify.music"), paused("com.google.android.apps.youtube.music"))))
        assertEquals("com.spotify.music", playingPackage(listOf(paused("a"), playing("com.spotify.music"), playing("b"))))
        // priority order wins among simultaneous players
        assertEquals("com.spotify.music", playingPackage(listOf(playing("com.spotify.music"), playing("b"))))
    }

    @Test fun emptyIncludeListAllowsEveryApp() {
        assertTrue(appIncluded(emptySet(), "com.spotify.music"))
        assertTrue(appIncluded(emptySet(), null))   // no app detected: legacy behaviour, still renders
    }

    @Test fun nonEmptyIncludeListRequiresAPackageMatch() {
        val include = setOf("com.spotify.music", "com.google.android.apps.youtube.music")
        assertTrue(appIncluded(include, "com.spotify.music"))
        assertFalse(appIncluded(include, "com.sec.android.app.music"))
        assertFalse(appIncluded(include, null))   // nothing playing -> idle
    }
}
