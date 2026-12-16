package com.jero009.openglyph.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Hero float motion: the pure phase -> offset mapping (also drives the dump rasterizer). */
class HeroFloatTest {
    @Test fun floatOffset_sineLoop_topToBottom() {
        assertEquals(-6f, heroFloatOffsetDp(0f), 1e-3f)     // starts at the top of the travel
        assertEquals(0f, heroFloatOffsetDp(0.25f), 1e-3f)   // middle
        assertEquals(6f, heroFloatOffsetDp(0.5f), 1e-3f)    // bottom
        assertEquals(-6f, heroFloatOffsetDp(1f), 1e-3f)     // wraps
        assertEquals(-6f, heroFloatOffsetDp(2f), 1e-3f)     // any integer phase wraps
        assertEquals(4.854f, heroFloatOffsetDp(0.4f), 1e-2f) // ease-in-out shape
    }

    @Test fun parallaxOffsets_aThirdOfTravel_oppositePhase() {
        assertEquals(2f, heroParallaxOffsetDp(0f), 1e-3f)    // phone top -> circle counter-moves down
        assertEquals(0f, heroParallaxOffsetDp(0.25f), 1e-3f)
        assertEquals(-2f, heroParallaxOffsetDp(0.5f), 1e-3f) // phone bottom -> circle counter-up
        for (t in listOf(0f, 0.1f, 0.33f, 0.5f, 0.77f, 1f)) {
            assertEquals(-heroFloatOffsetDp(t) / 3f, heroParallaxOffsetDp(t), 1e-4f)
        }
    }
}
