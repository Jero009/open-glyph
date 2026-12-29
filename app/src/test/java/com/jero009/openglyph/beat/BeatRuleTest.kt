package com.jero009.openglyph.beat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-B9 rule engine (pure): specificity album > artist > app, OR within one kind
 * (comma-separated match values), AND across kinds, list-order tie break (higher wins),
 * the 30-rule cap, disabled rules and the deleted-theme fallback.
 */
class BeatRuleTest {

    private fun cond(kind: String, match: String) = BeatCondition(kind, match)
    private fun theme(playing: String = "rain") = BeatTheme(playing = playing)

    // ---- matching: OR within a kind, AND across kinds ----

    @Test
    fun `comma separated match values are OR within one kind`() {
        val r = BeatRule("r1", "r", listOf(cond(BeatKind.APP, "spotify, vlc")), theme())
        assertTrue(r.matches(app = "com.spotify.music", artist = null, album = null))
        assertTrue(r.matches(app = "org.vlc", artist = null, album = null))
        assertFalse(r.matches(app = "com.radio.app", artist = null, album = null))
        assertFalse(r.matches(app = null, artist = null, album = null))
    }

    @Test
    fun `match is case insensitive`() {
        val r = BeatRule("r1", "r", listOf(cond(BeatKind.ARTIST, "Radiohead")), theme())
        assertTrue(r.matches(app = null, artist = "radiohead", album = null))
    }

    @Test
    fun `kinds combine with AND`() {
        val r = BeatRule("r1", "r", listOf(
            cond(BeatKind.APP, "spotify"), cond(BeatKind.ARTIST, "radiohead")), theme())
        assertTrue(r.matches(app = "com.spotify", artist = "Radiohead", album = null))
        // app matches, artist does not: the rule does not fire
        assertFalse(r.matches(app = "com.spotify", artist = "kalapatch", album = null))
    }

    @Test
    fun `album matches album metadata only`() {
        val r = BeatRule("r1", "r", listOf(cond(BeatKind.ALBUM, "ok computer")), theme())
        assertTrue(r.matches(app = null, artist = null, album = "OK Computer"))
        assertFalse(r.matches(app = null, artist = "ok computer", album = null))
    }

    // ---- specificity album > artist > app, ties by list order (higher wins) ----

    @Test
    fun `album rule beats artist rule beats app rule`() {
        val app = BeatRule("app", "app", listOf(cond(BeatKind.APP, "spotify")), theme("fromApp"))
        val artist = BeatRule("art", "art", listOf(cond(BeatKind.ARTIST, "radiohead")), theme("fromArtist"))
        val album = BeatRule("alb", "alb", listOf(cond(BeatKind.ALBUM, "ok computer")), theme("fromAlbum"))
        val rules = listOf(app, artist, album)
        assertEquals("fromAlbum", BeatRules.resolve(rules, "com.spotify", "radiohead", "ok computer") { true }?.playing)
        assertEquals("fromArtist", BeatRules.resolve(rules, "com.spotify", "radiohead", "other") { true }?.playing)
        assertEquals("fromApp", BeatRules.resolve(rules, "com.spotify", "nobody", "other") { true }?.playing)
    }

    @Test
    fun `equal specificity later rule in list wins`() {
        val a = BeatRule("a", "a", listOf(cond(BeatKind.APP, "spotify")), theme("first"))
        val b = BeatRule("b", "b", listOf(cond(BeatKind.APP, "spotify")), theme("second"))
        assertEquals("second", BeatRules.resolve(listOf(a, b), "com.spotify", null, null) { true }?.playing)
        assertEquals("first", BeatRules.resolve(listOf(b, a), "com.spotify", null, null) { true }?.playing)
    }

    @Test
    fun `more matching kinds is more specific`() {
        val broad = BeatRule("b", "b", listOf(cond(BeatKind.APP, "spotify")), theme("broad"))
        val narrow = BeatRule("n", "n", listOf(
            cond(BeatKind.APP, "spotify"), cond(BeatKind.ARTIST, "radiohead")), theme("narrow"))
        assertEquals("narrow", BeatRules.resolve(
            listOf(broad, narrow), "com.spotify", "radiohead", null) { true }?.playing)
    }

    // ---- disabled rules and deleted-theme fallback ----

    @Test
    fun `disabled rules never fire`() {
        val off = BeatRule("a", "a", listOf(cond(BeatKind.APP, "spotify")), theme("x"), enabled = false)
        assertNull(BeatRules.resolve(listOf(off), "com.spotify", null, null) { true })
    }

    @Test
    fun `rule whose playing design was deleted falls back to the default look`() {
        val r = BeatRule("a", "a", listOf(cond(BeatKind.APP, "spotify")), theme("gone"))
        assertNull(BeatRules.resolve(listOf(r), "com.spotify", null, null) { false })
    }

    @Test
    fun `a deleted theme loses to an existing one regardless of order`() {
        val first = BeatRule("a", "a", listOf(cond(BeatKind.APP, "spotify")), theme("gone"))
        val second = BeatRule("b", "b", listOf(cond(BeatKind.APP, "spotify")), theme("alive"))
        // first is later in the list (tie winner) but its design is gone -> falls to the alive one
        assertEquals("alive", BeatRules.resolve(listOf(second, first), "com.spotify", null, null) {
            it == "alive"
        }?.playing)
    }

    // ---- 30-rule cap ----

    @Test
    fun `upsert caps the list at 30 rules`() {
        var rules = emptyList<BeatRule>()
        for (i in 0 until 40) {
            rules = BeatRules.upsert(rules, BeatRule("r$i", "n$i", listOf(cond(BeatKind.APP, "x")), theme()))
        }
        assertEquals(BEAT_MAX_RULES, rules.size)
        assertEquals("r39", rules.last().id) // the newest additions survived, the oldest dropped
    }

    @Test
    fun `upsert replaces an existing rule without counting against the cap`() {
        var rules = emptyList<BeatRule>()
        for (i in 0 until 30) rules = BeatRules.upsert(rules, BeatRule("r$i", "n$i", emptyList(), theme()))
        rules = BeatRules.upsert(rules, rules.first().copy(name = "edited"))
        assertEquals(BEAT_MAX_RULES, rules.size)
        assertEquals("edited", rules.first { it.id == "r0" }.name)
    }

    // ---- summary (list row text comes from the parsed rule, never hardcoded) ----

    @Test
    fun `summary renders kind, match and the resolved design name`() {
        val r = BeatRule("a", "Spotify", listOf(cond(BeatKind.APP, "spotify")), theme("rain"))
        assertEquals("APP: spotify → rain", r.summary { it })
    }

    @Test
    fun `summary of a deleted design says Deleted`() {
        val r = BeatRule("a", "Spotify", listOf(cond(BeatKind.APP, "spotify")), theme("gone"))
        assertTrue(r.summary { null }.endsWith("Deleted"))
    }

    // ---- line codec (wp:b9_ store payload), tolerant of corrupt lines ----

    @Test
    fun `codec round trip keeps every field`() {
        val r = BeatRule("id1", "Radio;head", listOf(
            cond(BeatKind.APP, "spotify,vlc"), cond(BeatKind.ALBUM, "ok computer")),
            BeatTheme(playing = "p1", paused = "p2", nothing = "p3", speed = 4, pulse = true),
            enabled = false)
        val back = BeatRules.decodeAll("junk line\n" + BeatRules.encodeAll(listOf(r)) + "\n\nmore junk")
        assertEquals(listOf(r), back)
    }

    @Test
    fun `decode of a null or empty store is empty`() {
        assertTrue(BeatRules.decodeAll(null).isEmpty())
        assertTrue(BeatRules.decodeAll("").isEmpty())
    }
}
