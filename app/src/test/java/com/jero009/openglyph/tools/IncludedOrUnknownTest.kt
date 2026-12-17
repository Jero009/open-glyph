package com.jero009.openglyph.tools.visualizer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IncludedOrUnknownTest {
    private val allow = setOf("com.spotify.music")

    @Test fun unknownDetection_bypassesTheAllowlist() {
        assertTrue(includedOrUnknown(sessionsKnown = false, include = allow, pkg = null))
    }
    @Test fun knownDetection_emptyList_includesEverything() {
        assertTrue(includedOrUnknown(true, emptySet(), null))
        assertTrue(includedOrUnknown(true, emptySet(), "com.yt.music"))
    }
    @Test fun knownDetection_filtersByPackage() {
        assertTrue(includedOrUnknown(true, allow, "com.spotify.music"))
        assertFalse(includedOrUnknown(true, allow, "com.yt.music"))
    }
}
