package com.jero009.openglyph.widget

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.sideOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-B11 widget looks: pure renderer option matrix over the A9 renderDots pipeline.
 * LED colour (white/black/accent/custom), off-LEDs (black/dim/hidden), background
 * colour+alpha, corner roundness ticks, invert, brightness range. Backward compat:
 * the default looks must reproduce today's 2x2 render (white LEDs, dim off dots,
 * opaque black background, dim-style off dots, 0.42 corner, identity brightness).
 */
class WidgetLooksTest {

    private fun mixed(): Frame = Frame(169) { i ->
        val x = i % 13; val y = i / 13
        if (!com.jero009.openglyph.matrix.inCircle(13, x, y)) 0
        else if ((x + y) % 2 == 0) 255 else 0
    }

    // ---- brightness range ----

    @Test fun brightnessRange_identityAtDefault() {
        val f = mixed()
        val got = applyBrightnessRange(f, 0, 100)
        assertTrue(f.contentEquals(got))
    }

    @Test fun brightnessRange_zeroStaysOff() {
        val f = mixed()
        val got = applyBrightnessRange(f, 30, 100)
        for (i in f.indices) if (f[i] == 0) assertEquals(0, got[i])
    }

    @Test fun brightnessRange_fullMapsToMax() {
        val got = applyBrightnessRange(Frame(169) { 255 }, 30, 100)
        assertEquals(255, got[0])
    }

    @Test fun brightnessRange_scalesIntoTheBand() {
        // v=128 at 0..100 stays 128 (identity); at 30..100 lands mid-band
        val identity = applyBrightnessRange(Frame(169) { 128 }, 0, 100)
        assertEquals(128, identity[0])
        val band = applyBrightnessRange(Frame(169) { 128 }, 30, 100)
        // 30% + 70% * 128/255 = 65.1% -> ~166/255
        assertEquals(166.0, band[0].toDouble(), 1.5)
    }

    @Test fun brightnessRange_clampsHostileInputs() {
        val f = mixed()
        assertTrue(applyBrightnessRange(f, -5, 200).contentEquals(applyBrightnessRange(f, 0, 100)))
    }

    // ---- LED colour modes ----

    @Test fun ledColourModes_mapToDotOn() {
        assertEquals(0xFFFFFFFF.toInt(), looksToDotLook(WidgetLooks(ledMode = LedColorMode.WHITE)).dotOn)
        assertEquals(0xFF000000.toInt(), looksToDotLook(WidgetLooks(ledMode = LedColorMode.BLACK)).dotOn)
        assertEquals(B11_ACCENT, looksToDotLook(WidgetLooks(ledMode = LedColorMode.ACCENT)).dotOn)
        assertEquals(0xFF12_34_56.toInt(), looksToDotLook(WidgetLooks(ledMode = LedColorMode.CUSTOM, customLed = 0xFF123456.toInt())).dotOn)
    }

    @Test fun defaultLooks_reproduceTodaysRender() {
        val look = looksToDotLook(WidgetLooks())
        assertEquals(0xFFFFFFFF.toInt(), look.dotOn)
        assertEquals(0x14FFFFFF, look.dotOff)
        assertEquals(OffDotStyle.DIM, look.offDotStyle)
        assertEquals(0xFF000000.toInt(), look.background)
        assertEquals(0.42f, look.cornerRadiusFraction, 0.0001f)
        assertEquals(false, look.invert)
    }

    // ---- off-dot styles render through ----

    @Test fun offDotStyles_render() {
        val f = mixed()
        val dim = renderWidgetPixels(f, 64, WidgetLooks(offStyle = OffDotStyle.DIM))
        val hidden = renderWidgetPixels(f, 64, WidgetLooks(offStyle = OffDotStyle.HIDDEN))
        val black = renderWidgetPixels(f, 64, WidgetLooks(offStyle = OffDotStyle.BLACK))
        // an off in-circle cell centre: find one
        val n = sideOf(f)
        var offCell = -1
        outer@ for (y in 0 until n) for (x in 0 until n)
            if (com.jero009.openglyph.matrix.inCircle(n, x, y) && f[y * n + x] == 0 && (x + y) % 2 == 1) {
                offCell = y * n + x; break@outer
            }
        assertTrue(offCell >= 0)
        val cellF = 64f / n
        val centre = (((offCell / n) * cellF + cellF / 2).toInt()) * 64 +
            ((offCell % n) * cellF + cellF / 2).toInt()
        assertEquals(0xFF141414.toInt(), dim[centre])   // 0x14FFFFFF composited over opaque black
        assertEquals(0xFF000000.toInt(), black[centre])
        assertEquals(0xFF000000.toInt(), hidden[centre])   // background = black
    }

    // ---- background colour + alpha ----

    @Test fun backgroundColourAndAlpha_fillCorners() {
        val bg = 0x80_22_33_44.toInt()
        val px = renderWidgetPixels(mixed(), 64, WidgetLooks(background = 0xFF223344.toInt(), bgAlpha = 0x80))
        assertEquals(bg, px[0])   // corner is outside the round window: pure background
    }

    // ---- corner roundness ticks ----

    @Test fun cornerTicks_mapToKnownFractions() {
        assertEquals(0.30f, cornerFraction(0), 0.0001f)
        assertEquals(0.34f, cornerFraction(1), 0.0001f)
        assertEquals(0.38f, cornerFraction(2), 0.0001f)
        assertEquals(0.42f, cornerFraction(3), 0.0001f)
        assertEquals(0.42f, cornerFraction(9), 0.0001f)   // clamp
        assertEquals(0.30f, cornerFraction(-1), 0.0001f)
    }

    // ---- invert ----

    @Test fun invert_flipsLitLevels() {
        val f = Frame(169) { if (it % 3 == 0) 255 else 0 }
        val plain = renderWidgetPixels(f, 64, WidgetLooks())
        val inv = renderWidgetPixels(f, 64, WidgetLooks(invert = true))
        var differed = false
        for (i in plain.indices) if (plain[i] != inv[i]) { differed = true; break }
        assertTrue(differed)
    }

    // ---- audit Task 13b: legacy <id>_design/_invert/_dark keys migrate into the options JSON ----

    @Test fun legacyMigration_noKeys_noOp() {
        assertEquals(null, migratedOptions(design = null, invert = null, dark = null))
    }

    @Test fun legacyMigration_buildsTheLegacyRenderLooks() {
        // dark=true (the default): white LEDs, DIM off dots, opaque black bg; invert as stored
        val dark = migratedOptions(design = "classic", invert = true, dark = true)!!
        assertEquals("classic", dark.designId)
        assertEquals(legacyLooks(invert = true, dark = true), dark.looks)
        // dark=false: the light variant
        val light = migratedOptions(design = null, invert = false, dark = false)!!
        assertEquals(legacyLooks(invert = false, dark = false), light.looks)
    }

    @Test fun legacyMigration_onlyDesignKey_usesLegacyReadDefaults() {
        // a missing invert/dark key read as false/true on the legacy path: same defaults here
        val o = migratedOptions(design = "x", invert = null, dark = null)!!
        assertEquals("x", o.designId)
        assertEquals(legacyLooks(invert = false, dark = true), o.looks)
    }

    @Test fun legacyMigration_roundTripsThroughTheOptionsJson() {
        // write -> read must reproduce the legacy render looks and design unchanged
        val o = migratedOptions(design = "custom:x", invert = true, dark = true)!!
        val back = OptionsStore.decode(OptionsStore.encode(o))
        assertEquals(o, back)
        assertEquals(legacyLooks(invert = true, dark = true), back.looks)
        assertEquals("custom:x", back.designId)
    }
}
