package com.jero009.openglyph.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** S10 regression: glyph names must not break the "name|bits" store format. */
class GlyphNameSanitizeTest {
    @Test fun stripsPipeAndLineBreaksAndTrims() {
        assertEquals("ab  cd", Settings.sanitizeGlyphName(" ab | cd\r\n"))
        assertEquals("abc", Settings.sanitizeGlyphName("abc"))
        assertEquals("ab", Settings.sanitizeGlyphName("a\nb"))
        assertEquals("", Settings.sanitizeGlyphName(" | \n"))
    }

    @Test fun capsLengthAt24() {
        assertEquals(24, Settings.sanitizeGlyphName("x".repeat(40)).length)
        assertEquals("n".repeat(24), Settings.sanitizeGlyphName("n".repeat(24) + "|safe"))
    }
}
