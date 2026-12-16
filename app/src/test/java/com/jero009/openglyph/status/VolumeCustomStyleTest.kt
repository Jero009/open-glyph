package com.jero009.openglyph.status

import com.jero009.openglyph.data.VolumeStyle
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.0.1 custom volume indicators: style key roundtrip, resolution and the deleted-glyph BAR fallback. */
class VolumeCustomStyleTest {
    companion object {
        // stand-in custom glyph: a heart away from the BAR dot row
        private val GLYPH = Frame(169) { i ->
            val x = i % 13; val y = i / 13
            if (y in 2..4 && (x in 3..4 || x in 8..9) || y == 5 && x in 2..10) WHITE else 0
        }
    }

    @Test fun styleKey_roundtrips_throughGlyphId() {
        val key = customStyleKey("custom:heart")
        assertTrue(key.startsWith(CUSTOM_STYLE_PREFIX))
        assertEquals("custom:heart", customStyleGlyphId(key))
    }

    @Test fun namedStyles_areNotCustom() {
        assertNull(customStyleGlyphId("BAR"))
        assertNull(customStyleGlyphId("RING"))
        assertNull(customStyleGlyphId("NUMBER"))
        assertNull(customStyleGlyphId("FILL"))
        assertNull(customStyleGlyphId(CUSTOM_STYLE_PREFIX)) // "custom:" alone carries no glyph id
    }

    @Test fun customStyle_resolvesToBarBase_plusTheGlyph() {
        val (style, base) = resolveVolumeStyle(customStyleKey("custom:heart"), GLYPH)
        assertEquals(VolumeStyle.BAR, style)
        assertTrue(base!!.contentEquals(GLYPH))
    }

    @Test fun deletedGlyph_fallsBackToPlainBar() {
        val (style, base) = resolveVolumeStyle(customStyleKey("custom:deleted"), null)
        assertEquals(VolumeStyle.BAR, style)
        assertEquals(null, base)
        // rendering the fallback is exactly the default BAR frame, glyph-free
        assertTrue(volumeFrame(style, 40, 100).contentEquals(volumeFrame(VolumeStyle.BAR, 40, 100)))
    }

    @Test fun namedStyleStrings_passThroughUnchanged() {
        assertEquals(VolumeStyle.RING to null, resolveVolumeStyle("RING", GLYPH))
        assertEquals(VolumeStyle.NUMBER to null, resolveVolumeStyle("NUMBER", GLYPH))
        assertEquals(VolumeStyle.BAR to null, resolveVolumeStyle("nonsense", GLYPH)) // unknown -> BAR
    }

    @Test fun composite_showsGlyphAndLevelDots_dotsWin() {
        val f = volumeFrame(VolumeStyle.BAR, 40, 100, step = GLYPH)
        for (i in f.indices) if (GLYPH[i] > 0 && f[i] == 0) assertEquals("glyph pixel $i lost", true, false)
        val base = volumeFrame(VolumeStyle.BAR, 40, 100)
        for (i in base.indices) if (base[i] > 0) assertEquals("dot $i overwritten", base[i], f[i])
        for (i in f.indices) if (f[i] > 0) assertTrue(inCircle(13, i % 13, i / 13))
    }

    @Test fun dumps() {
        dump("volume_custom_0", volumeFrame(VolumeStyle.BAR, 0, 100, step = GLYPH))
        dump("volume_custom_40", volumeFrame(VolumeStyle.BAR, 40, 100, step = GLYPH))
        dump("volume_custom_100", volumeFrame(VolumeStyle.BAR, 100, 100, step = GLYPH))
        dump("volume_custom_deleted_falls_back_to_bar", volumeFrame(VolumeStyle.BAR, 40, 100))
    }
}
