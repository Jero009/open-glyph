package com.jero009.openglyph.data

import com.jero009.openglyph.data.Settings.VolumePack
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.frameOf
import com.jero009.openglyph.matrix.hexOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.3.3: the .glyphbackup JSON codec, the merge semantics and the settings allowlist (pure). */
class GlyphBackupTest {
    companion object {
        private fun dot(v: Int): Frame = Frame(169) { if (it == 6 * 13 + 6) v else 0 }
        private val F0 = dot(255); private val F1 = dot(128)
    }

    private fun doc(name: String, type: String = "design") =
        GlyphDoc(name, type, listOf(F0, F1), 300)

    // ---- codec ----

    @Test fun backup_roundTripsGlyphsPacksSettings() {
        val data = BackupData(
            glyphs = listOf(doc("heart ♥"), GlyphDoc("dot", "icon", listOf(F0), 200)),
            packs = listOf(BackupPack("Default", "Default", true, mapOf(40 to hexOf(F0), 100 to hexOf(F1))),
                BackupPack("Night", "Night", false, emptyMap())),
            settings = mapOf("tool_torch" to "true", "volume_style" to "custom:anim"),
        )
        val r = parseBackupJson(backupToJson(data.glyphs, data.packs, data.settings))
        assertTrue(r is BackupParseResult.Ok)
        val parsed = (r as BackupParseResult.Ok).data
        assertEquals(2, parsed.glyphs.size)
        assertEquals("heart ♥", parsed.glyphs[0].name)
        assertEquals("design", parsed.glyphs[0].type)
        assertEquals(300, parsed.glyphs[0].frameDurMs)
        assertTrue(parsed.glyphs[0].frames[0].contentEquals(F0))
        assertTrue(parsed.glyphs[0].frames[1].contentEquals(F1))
        assertEquals("icon", parsed.glyphs[1].type)
        assertEquals(2, parsed.packs.size)
        assertEquals("Default", parsed.packs[0].id)
        assertTrue(parsed.packs[0].active)
        assertEquals(mapOf(40 to hexOf(F0).lowercase(), 100 to hexOf(F1).lowercase()), parsed.packs[0].steps)
        assertEquals("Night", parsed.packs[1].id)
        assertTrue(!parsed.packs[1].active)
        assertEquals(data.settings, parsed.settings)
    }

    @Test fun backup_writerEmitsThePlannedShape() {
        val json = backupToJson(listOf(doc("a")), emptyList(), emptyMap())
        assertTrue(json.startsWith("{\"version\":1,\"glyphs\":["))
        assertTrue(json.contains("\"volumePacks\":[]"))
        assertTrue(json.contains("\"settings\":{}"))
        val withPack = backupToJson(emptyList(), listOf(BackupPack("p", "p", true, mapOf(0 to hexOf(F0)))), emptyMap())
        assertTrue(withPack.contains("\"id\":\"p\",\"name\":\"p\",\"active\":true,\"steps\":{\"0\":"))
    }

    @Test fun backup_parseTooNewAndMalformed() {
        val good = backupToJson(emptyList(), emptyList(), emptyMap())
        assertEquals(BackupParseResult.TooNew, parseBackupJson(good.replace("\"version\":1", "\"version\":2")))
        assertEquals(BackupParseResult.Malformed, parseBackupJson("nope"))
        assertEquals(BackupParseResult.Malformed, parseBackupJson("{}"))
        assertEquals(BackupParseResult.Malformed, parseBackupJson("{\"glyphs\":[]}"))
        assertEquals(BackupParseResult.Malformed, parseBackupJson("{\"version\":0}"))
    }

    @Test fun backup_missingSections_readAsEmpty() {
        val r = parseBackupJson("{\"version\":1}")
        assertTrue(r is BackupParseResult.Ok)
        assertEquals(0, (r as BackupParseResult.Ok).data.glyphs.size)
        assertEquals(0, r.data.packs.size)
        assertEquals(0, r.data.settings.size)
    }

    @Test fun backup_corruptEntries_areSkipped_notFatal() {
        val goodGlyph = "{\"type\":\"design\",\"name\":\"ok\",\"frames\":[{\"durMs\":200,\"hex\":\"${hexOf(F0)}\"}]}"
        val badGlyph = "{\"type\":\"design\",\"name\":\"bad\",\"frames\":[{\"durMs\":200,\"hex\":\"zz\"}]}"
        val goodPack = "{\"id\":\"p\",\"name\":\"p\",\"active\":false,\"steps\":{}}"
        val badPack = "{\"id\":\"p|broken\",\"name\":\"p\",\"active\":false,\"steps\":{}}"
        val badHexPack = "{\"id\":\"q\",\"name\":\"q\",\"active\":false,\"steps\":{\"10\":\"zz\"}}"
        val json = "{\"version\":1,\"glyphs\":[$badGlyph,$goodGlyph]," +
            "\"volumePacks\":[$badPack,$badHexPack,$goodPack]," +
            "\"settings\":{\"a\":\"1\",\"weird\":[1,2],\"b\":true,\"c\":12.5,\"d\":null}}"
        val r = parseBackupJson(json)
        assertTrue(r is BackupParseResult.Ok)
        val data = (r as BackupParseResult.Ok).data
        assertEquals(listOf("ok"), data.glyphs.map { it.name })
        assertEquals(listOf("p"), data.packs.map { it.id })
        assertEquals(mapOf("a" to "1", "b" to "true", "c" to "12.5"), data.settings)
    }

    @Test fun backup_settingsAcceptScalars_ofEveryKind() {
        val json = "{\"version\":1,\"glyphs\":[],\"volumePacks\":[]," +
            "\"settings\":{\"i\":42,\"neg\":-7,\"b\":false,\"s\":\"x\"}}"
        val data = (parseBackupJson(json) as BackupParseResult.Ok).data
        assertEquals(mapOf("i" to "42", "neg" to "-7", "b" to "false", "s" to "x"), data.settings)
    }

    // ---- settings allowlist ----

    @Test fun allowlist_coversThePlannedKeys() {
        assertTrue(isBackupSettingKey("aod_design"))
        assertTrue(isBackupSettingKey("volume_style"))
        assertFalse(isBackupSettingKey("brightness"))   // brightness died in 2.6.1: old backups ignore it
        assertTrue(isBackupSettingKey("tool_torch"))
        assertTrue(isBackupSettingKey("trigger_mode_torch"))
        assertTrue(isBackupSettingKey("trigger_invert_torch"))
        assertTrue(isBackupSettingKey("icon:torch"))
        assertTrue(!isBackupSettingKey("custom_glyphs"))
        assertTrue(!isBackupSettingKey("volume_packs"))
        assertTrue(!isBackupSettingKey("volume_active_pack"))
        assertTrue(!isBackupSettingKey("onboarding_done"))
        assertTrue(!isBackupSettingKey("music_include_apps"))
        assertTrue(!isBackupSettingKey("password"))
    }

    @Test fun exportSettingsMap_normalizesTypes_andDropsNonAllowlisted() {
        val all: Map<String, *> = mapOf(
            "aod_design" to "classic",
            "volume_style" to "BAR",
            "volume_seconds" to 2,
            "download_style" to "RING",
            "visualizer_style" to "bars",
            "music_no_mic" to true,
            "pomodoro_sound" to 3,
            "pomodoro_work" to 25,
            "pomodoro_break" to 5,
            "tool_torch" to true,
            "tool_fan" to false,
            "trigger_mode_torch" to "HOLD",
            "trigger_invert_torch" to false,
            "icon:torch" to "auto",
            "custom_glyphs" to "heart|xx",
            "volume_packs" to "Default|Default",
            "volume_active_pack" to "Default",
            "onboarding_done" to true,
            "music_include_apps" to setOf("com.example"),
        )
        val exported = exportSettingsMap(all)
        assertEquals(mapOf(
            "aod_design" to "classic", "volume_style" to "BAR",
            "volume_seconds" to "2", "download_style" to "RING", "visualizer_style" to "bars",
            "music_no_mic" to "true", "pomodoro_sound" to "3", "pomodoro_work" to "25",
            "pomodoro_break" to "5", "tool_torch" to "true", "tool_fan" to "false",
            "trigger_mode_torch" to "HOLD", "trigger_invert_torch" to "false", "icon:torch" to "auto",
        ), exported)
    }

    // ---- glyph merge semantics ----

    @Test fun mergeGlyphs_collisionsAppendCounterSuffix() {
        val heart = frameOf(TestBits.HEART)
        val store = Settings.upsertGlyph("", "heart", heart)
        val (merged, names) = mergeGlyphsOp(store, listOf(doc("heart"), doc("heart"), doc("dot")))
        val glyphs = Settings.decodeGlyphStore(merged)
        assertEquals(listOf("heart", "heart (2)", "heart (3)", "dot"), glyphs.map { it.name })
        assertEquals(listOf("heart (2)", "heart (3)", "dot"), names)
        assertEquals(listOf("custom:heart", "custom:heart (2)", "custom:heart (3)", "custom:dot"), glyphs.map { it.id })
    }

    @Test fun mergeGlyphs_intoEmptyStore_keepsNames_sanitized() {
        val (merged, names) = mergeGlyphsOp("", listOf(doc("a|b\nc"), doc("dot")))
        assertEquals(listOf("abc", "dot"), names)
        assertEquals(listOf("abc", "dot"), Settings.decodeGlyphStore(merged).map { it.name })
    }

    @Test fun mergeGlyphs_carriesFramesAndDuration() {
        val (merged, _) = mergeGlyphsOp("", listOf(doc("anim")))
        val g = Settings.decodeGlyphStore(merged).single()
        assertEquals(2, g.frames.size)
        assertEquals(300, g.frameDurMs)
        assertTrue(g.frames[1].contentEquals(F1))
    }

    @Test fun mergeGlyphs_suffixWalksPastExistingVariants() {
        val store = Settings.upsertGlyph(Settings.upsertGlyph("", "x", frameOf(TestBits.HEART)), "x (2)", frameOf(TestBits.DOT))
        val (merged, names) = mergeGlyphsOp(store, listOf(doc("x")))
        assertEquals("x (3)", names.single())
        assertEquals(listOf("x", "x (2)", "x (3)"), Settings.decodeGlyphStore(merged).map { it.name })
    }

    // ---- pack merge semantics ----

    @Test fun mergePacks_newIdsAppended_knownIdsKeepLocalPack() {
        val (registry, newPacks) = mergePacksOp("Default|Default", listOf(
            BackupPack("Default", "Default", true, mapOf(0 to hexOf(F0))),   // exists: skipped
            BackupPack("Night", "Night", false, mapOf(10 to hexOf(F1))),     // new
        ))
        assertEquals("Default|Default\nNight|Night", registry)
        assertEquals(listOf("Night"), newPacks.map { it.id })
        assertEquals(mapOf(10 to hexOf(F1).lowercase()), newPacks.single().steps)
    }

    @Test fun mergePacks_sanitizesIdsAndNames_emptyIdSkipped() {
        val (registry, newPacks) = mergePacksOp("", listOf(
            BackupPack("My|Pack\n", "Night|Mode", false, emptyMap()),
            BackupPack(" | ", "x", false, emptyMap()),
        ))
        assertEquals(VolumePack("MyPack", "NightMode"), Settings.decodePacks(registry).single())
        assertEquals("MyPack", newPacks.single().id)
    }

    @Test fun mergedActivePack_fileWinsOnlyWhenTheIdSurvivesTheMerge() {
        assertEquals("Night", mergedActivePack("Default", "Night", listOf("Default", "Night")))
        assertEquals("Default", mergedActivePack("Default", "Gone", listOf("Default")))
        assertEquals("Default", mergedActivePack("Default", null, listOf("Default")))
        assertEquals("", mergedActivePack("", "Night", listOf()))   // nothing merged, nothing active
    }
}

/** Shared 13x13 bit frames for the data tests. */
internal object TestBits {
    val HEART = listOf(
        ".............", ".............", "...11...11...", "..1111.1111..", "..111111111..",
        "..111111111..", "...1111111...", "....11111....", ".....111.....", "......1......",
        ".............", ".............", ".............",
    ).joinToString("")
    val DOT = HEART.mapIndexed { i, c -> if (i == 6 * 13 + 6) '1' else '0' }.joinToString("")
}
