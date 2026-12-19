package com.jero009.openglyph.data

import android.content.SharedPreferences
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.hexOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bug hunt for 2.5.0 (everything shipped after the 2.4.9 sweep): store v4 edges and the
 *  backup/restore round trip.
 *
 *  RED 1: a v4 glyph (per-frame GIF timing, the 2.4.9 headline feature) is exported to
 *  `.glyph`/`.glyphbackup` with ONE duration for every frame - the reader folds the first
 *  frame's durMs, so restore turns a [100,250,2000] GIF glyph into uniform playback.
 *  The backup frame objects each carry their own durMs, so the format can carry the list.
 *
 *  RED 2: the backup restore path writes INT settings raw ([applySetting] putInt) while the
 *  setters clamp (volume_seconds 1..10, brightness 20..255, pomodoro ranges). A corrupt or
 *  hostile backup with volume_seconds = 999999999 then drives `volumeSeconds() * 1000L`
 *  into AppMode.flash unchecked. */
class Bughunt25StoreBackupTest {
    companion object {
        private fun dot(v: Int): Frame = Frame(169) { if (it == 6 * 13 + 6) v else 0 }
        private val F0 = dot(255); private val F1 = dot(128); private val F2 = dot(40)
        private val H0 = hexOf(F0); private val H1 = hexOf(F1); private val H2 = hexOf(F2)
    }

    /** Capturing editor so the pure applySetting path is JVM-testable without a Context. */
    private class FakeEditor : SharedPreferences.Editor {
        val ints = LinkedHashMap<String, Int>()
        val bools = LinkedHashMap<String, Boolean>()
        val strings = LinkedHashMap<String, String>()
        override fun putString(key: String, value: String?): SharedPreferences.Editor { strings[key] = value ?: ""; return this }
        override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = this
        override fun putInt(key: String, value: Int): SharedPreferences.Editor { ints[key] = value; return this }
        override fun putLong(key: String, value: Long): SharedPreferences.Editor = this
        override fun putFloat(key: String, value: Float): SharedPreferences.Editor = this
        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor { bools[key] = value; return this }
        override fun remove(key: String): SharedPreferences.Editor = this
        override fun clear(): SharedPreferences.Editor = this
        override fun commit(): Boolean = true
        override fun apply() {}
    }

    // ---- RED: v4 per-frame durations do not survive the backup round trip ----

    @Test fun backupWriter_emitsPerFrameDurations_forV4Glyphs() {
        val g = Settings.decodeGlyphLine("gif|100,250,2000|$H0|$H1|$H2")!!
        assertEquals(listOf(100, 250, 2000), g.frameDurMsList)
        val json = backupToJson(listOf(GlyphDoc("gif", "design", g.frames, g.frameDurMs, g.frameDurMsList)), emptyList(), emptyMap())
        assertTrue("every frame exported with the same durMs: $json", json.contains("\"durMs\":250"))
        assertTrue("every frame exported with the same durMs: $json", json.contains("\"durMs\":2000"))
        // and a v4 glyph converts to its export doc with the list intact (the one-token ui/ adoption)
        assertEquals(g.frameDurMsList, com.jero009.openglyph.data.glyphDocOf(g).frameDurMsList)
    }

    @Test fun restore_ofDistinctDurMs_keepsPerFramePlayback() {
        val json = "{\"version\":1,\"glyphs\":[{\"type\":\"design\",\"name\":\"gif\",\"frames\":[" +
            "{\"durMs\":100,\"hex\":\"$H0\"},{\"durMs\":250,\"hex\":\"$H1\"},{\"durMs\":2000,\"hex\":\"$H2\"}]}]," +
            "\"volumePacks\":[],\"settings\":{}}"
        val data = (parseBackupJson(json) as BackupParseResult.Ok).data
        val (store, _) = mergeGlyphsOp("", data.glyphs)
        val g = Settings.decodeGlyphStore(store).single()
        assertEquals("per-frame list must survive the round trip", listOf(100, 250, 2000), g.frameDurMsList)
        assertEquals(1, g.frameIndexAt(150))    // 100..350 ms is frame 1
        assertEquals(2, g.frameIndexAt(400))    // 350..2350 ms is frame 2
    }

    @Test fun restore_uniformDurations_stayUniform_andInStoreRange() {
        val json = "{\"version\":1,\"glyphs\":[{\"type\":\"design\",\"name\":\"a\",\"frames\":[" +
            "{\"durMs\":300,\"hex\":\"$H0\"},{\"durMs\":300,\"hex\":\"$H1\"}]}]," +
            "\"volumePacks\":[],\"settings\":{}}"
        val data = (parseBackupJson(json) as BackupParseResult.Ok).data
        assertEquals(300, data.glyphs.single().frameDurMs)
        val (store, _) = mergeGlyphsOp("", data.glyphs)
        val g = Settings.decodeGlyphStore(store).single()
        assertNull("all-equal durations are the uniform v3 case", g.frameDurMsList)
        assertEquals(300, g.frameDurMs)
    }

    // ---- RED: restore writes int settings raw, the setters clamp ----

    @Test fun restore_clampsVolumeSeconds_toTheSliderRange() {
        val e = FakeEditor()
        applySetting(e, "volume_seconds", "9999")
        assertEquals(10, e.ints["volume_seconds"])
        applySetting(e, "volume_seconds", "0")
        assertEquals(1, e.ints["volume_seconds"])
    }

    @Test fun restore_clampsBrightness_toTheSettersRange() {
        val e = FakeEditor()
        applySetting(e, "brightness", "9999")
        assertEquals(255, e.ints["brightness"])
        applySetting(e, "brightness", "-3")
        assertEquals(20, e.ints["brightness"])
    }

    @Test fun restore_clampsPomodoroNumbers_toTheirSettersRanges() {
        val e = FakeEditor()
        applySetting(e, "pomodoro_sound", "999"); assertEquals(7, e.ints["pomodoro_sound"])
        applySetting(e, "pomodoro_sound", "0"); assertEquals(1, e.ints["pomodoro_sound"])
        applySetting(e, "pomodoro_work", "-5"); assertEquals(1, e.ints["pomodoro_work"])
        applySetting(e, "pomodoro_work", "5000"); assertEquals(120, e.ints["pomodoro_work"])
        applySetting(e, "pomodoro_break", "0"); assertEquals(1, e.ints["pomodoro_break"])
    }

    @Test fun restore_nonIntGarbage_neverWrites() {
        val e = FakeEditor()
        applySetting(e, "volume_seconds", "abc")
        applySetting(e, "brightness", "1.5")
        assertTrue(e.ints.isEmpty())
    }

    // ---- attacked edges that must hold (regression guards while touching the store) ----

    @Test fun v4_durations_beyondTheClamp_andDegenerateLists_fallBackSafely() {
        // clamp edges: 19 -> 20, 2001 -> 2000, 0 and negatives -> 20
        assertEquals(listOf(20, 2000), Settings.decodeGlyphLine("anim|19,2001|$H0|$H1")!!.frameDurMsList)
        assertEquals(listOf(20, 20), Settings.decodeGlyphLine("anim|0,-5|$H0|$H1")!!.frameDurMsList)
        // trailing comma / empty entries: nothing parseable per position -> uniform fallback
        val trailing = Settings.decodeGlyphLine("anim|100,250,|$H0|$H1")!!
        assertNull(trailing.frameDurMsList)
        assertEquals(175, trailing.frameDurMs)
        val empty = Settings.decodeGlyphLine("anim|,|$H0|$H1")!!
        assertNull(empty.frameDurMsList)
        assertEquals(200, empty.frameDurMs)
        // more durations than frames -> uniform mean of the parseable entries
        val extra = Settings.decodeGlyphLine("anim|100,200,300|$H0|$H1")!!
        assertNull(extra.frameDurMsList)
        assertEquals(200, extra.frameDurMs)
        // single frame, no comma: the plain v3 uniform line
        assertEquals(100, Settings.decodeGlyphLine("anim|100|$H0")!!.frameDurMs)
    }

    @Test fun singleGlyphFile_roundTripsPerFrameDurations() {
        val g = Settings.decodeGlyphLine("gif|100,250,2000|$H0|$H1|$H2")!!
        val json = glyphToJson("gif", "design", g.frames, g.frameDurMs, g.frameDurMsList)
        val doc = (parseGlyphJson(json) as GlyphParseResult.Ok).doc
        assertEquals(listOf(100, 250, 2000), doc.frameDurMsList)
        assertEquals(783, doc.frameDurMs)   // uniform mean, same as the store decode
        val (store, _) = mergeGlyphsOp("", listOf(doc))
        val back = Settings.decodeGlyphStore(store).single()
        assertEquals(listOf(100, 250, 2000), back.frameDurMsList)
        assertTrue(back.frames[2].contentEquals(F2))
    }

    @Test fun mixedV3V4Store_backupMergeNeverCrashes_andKeepsUniformGlyphs() {
        val store = "heart|111\nanim|200|$H0|$H1\ngif|100,250,2000|$H0|$H1|$H2"
        val glyphs = Settings.decodeGlyphStore(store)
        assertEquals(3, glyphs.size)
        val json = backupToJson(glyphs.map { GlyphDoc(it.name, "design", it.frames, it.frameDurMs) }, emptyList(), emptyMap())
        val data = (parseBackupJson(json) as BackupParseResult.Ok).data
        assertEquals(3, data.glyphs.size)
        assertEquals(listOf("heart", "anim", "gif"), data.glyphs.map { it.name })
    }

    @Test fun merge_duplicateNamesAfterSanitize_getUniqueSuffixes() {
        val heart = com.jero009.openglyph.matrix.frameOf(TestBits.HEART)
        val doc = GlyphDoc("a|b|c", "design", listOf(heart), 200)
        val (merged, names) = mergeGlyphsOp("", listOf(doc, doc))
        assertEquals(listOf("abc", "abc (2)"), names)
        assertEquals(listOf("abc", "abc (2)"), Settings.decodeGlyphStore(merged).map { it.name })
    }

    @Test fun unicodeAndEmptyNames_stayUsable() {
        val heart = com.jero009.openglyph.matrix.frameOf(TestBits.HEART)
        val (merged, names) = mergeGlyphsOp("", listOf(GlyphDoc("♥ anim!", "design", listOf(heart), 200), GlyphDoc("|", "design", listOf(heart), 200)))
        assertEquals(listOf("♥ anim!", "glyph"), names)
        assertEquals(names, Settings.decodeGlyphStore(merged).map { it.name })
    }

    @Test fun sanitizeFileName_edges() {
        assertEquals("glyph", sanitizeFileName(""))
        assertEquals("glyph", sanitizeFileName("???"))
        assertEquals("glyph", sanitizeFileName("..."))
        assertTrue(sanitizeFileName("a".repeat(100)).length <= 48)
        assertEquals("héllo♥", sanitizeFileName("héllo♥"))
        assertEquals("no dots end", sanitizeFileName("no dots end.."))
    }
}
