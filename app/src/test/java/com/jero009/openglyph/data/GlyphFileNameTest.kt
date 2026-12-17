package com.jero009.openglyph.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** v2.3.3: share-sheet filenames from glyph names must stay one clean path segment. */
class GlyphFileNameTest {
    @Test fun stripsSeparatorsAndReservedChars() {
        assertEquals("abcdefghij", sanitizeFileName("a/b\\c:d*e?f\"g<h>i|j"))
        assertEquals("ab", sanitizeFileName("a\nb"))
    }

    @Test fun keepsUnicodeAndSpaces() {
        assertEquals("Herz ♥ 12", sanitizeFileName("Herz ♥ 12"))
        assertEquals("café", sanitizeFileName("café"))
    }

    @Test fun trimsAndCapsLengthAt48() {
        assertEquals(48, sanitizeFileName("x".repeat(60)).length)
        assertEquals("x".repeat(48), sanitizeFileName("x".repeat(60)))
        assertEquals("heart", sanitizeFileName("  heart  "))
    }

    @Test fun dropsTrailingDots_windowsHygiene() {
        assertEquals("glyph", sanitizeFileName("glyph..."))
        assertEquals("my design", sanitizeFileName(" my design . "))
    }

    @Test fun neverEmpty() {
        assertEquals("glyph", sanitizeFileName(""))
        assertEquals("glyph", sanitizeFileName(" | / . "))
        assertEquals("glyph", sanitizeFileName("   "))
    }
}
