package com.jero009.openglyph.alerts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-B4a: pure AlertMatcher. Tabs OR within themselves, filled tabs AND across, exceptions
 * veto everything; only the NEWEST message of a chat notification reaches the matcher, so it
 * stays stateless.
 */
class AlertMatcherTest {

    private fun snap(
        pkg: String? = null,
        ch: String? = null,
        conv: String? = null,
        label: String? = null,
        title: String? = null,
        text: String? = null,
    ) = AlertSnapshot(pkg, ch, conv, label, title, text)

    @Test
    fun `apps tab matches with OR between entries`() {
        val rules = AlertRules(apps = listOf("com.a", "com.b"))
        assertTrue(AlertMatcher.matches(rules, snap(pkg = "com.a")))
        assertTrue(AlertMatcher.matches(rules, snap(pkg = "com.b")))
        assertFalse(AlertMatcher.matches(rules, snap(pkg = "com.c")))
    }

    @Test
    fun `filled tabs combine with AND`() {
        val rules = AlertRules(apps = listOf("com.a"), keywords = listOf("hi"))
        assertFalse(AlertMatcher.matches(rules, snap(pkg = "com.a", text = "hello")))
        assertFalse(AlertMatcher.matches(rules, snap(pkg = "com.z", text = "big hi")))
        assertTrue(AlertMatcher.matches(rules, snap(pkg = "com.a", text = "big hi")))
    }

    @Test
    fun `channel narrowing - bare entry matches any channel, pkg|channel matches exactly`() {
        val narrowed = AlertRules(apps = listOf("com.a|ch1"))
        assertFalse(AlertMatcher.matches(narrowed, snap(pkg = "com.a", ch = "ch2")))
        assertTrue(AlertMatcher.matches(narrowed, snap(pkg = "com.a", ch = "ch1")))
        assertFalse(AlertMatcher.matches(narrowed, snap(pkg = "com.a")))
        val bare = AlertRules(apps = listOf("com.a"))
        assertTrue(AlertMatcher.matches(bare, snap(pkg = "com.a", ch = "whatever")))
        assertTrue(AlertMatcher.matches(bare, snap(pkg = "com.a")))
    }

    @Test
    fun `conversation tab matches by conversation id or label`() {
        val byId = AlertRules(conversations = listOf("conv-9"))
        assertTrue(AlertMatcher.matches(byId, snap(conv = "conv-9")))
        assertFalse(AlertMatcher.matches(byId, snap(conv = "conv-8")))
        val byLabel = AlertRules(conversations = listOf("Mom"))
        assertTrue(AlertMatcher.matches(byLabel, snap(label = "Mom")))
        assertTrue(AlertMatcher.matches(byLabel, snap(label = "mom"))) // label match is case-insensitive
        assertFalse(AlertMatcher.matches(byLabel, snap(label = "Boss")))
    }

    @Test
    fun `keywords are case-insensitive over title and text`() {
        val rules = AlertRules(keywords = listOf("urgent"))
        assertTrue(AlertMatcher.matches(rules, snap(title = "URGENT: pay up")))
        assertTrue(AlertMatcher.matches(rules, snap(text = "so Urgent now")))
        assertFalse(AlertMatcher.matches(rules, snap(title = "news", text = "nothing")))
    }

    @Test
    fun `contacts match by case-insensitive name substring, no permission needed`() {
        val rules = AlertRules(contacts = listOf("mom"))
        assertTrue(AlertMatcher.matches(rules, snap(title = "Mom <3")))
        assertFalse(AlertMatcher.matches(rules, snap(title = "Boss")))
    }

    @Test
    fun `exception - whole app except one channel`() {
        val rules = AlertRules(apps = listOf("com.a"), exceptChannels = listOf("com.a|silent"))
        assertTrue(AlertMatcher.matches(rules, snap(pkg = "com.a", ch = "ch1")))
        assertFalse(AlertMatcher.matches(rules, snap(pkg = "com.a", ch = "silent")))
    }

    @Test
    fun `exception - whole app except one conversation`() {
        val rules = AlertRules(apps = listOf("com.a"), exceptConversations = listOf("conv-9"))
        assertTrue(AlertMatcher.matches(rules, snap(pkg = "com.a", conv = "other")))
        assertFalse(AlertMatcher.matches(rules, snap(pkg = "com.a", conv = "conv-9")))
    }

    @Test
    fun `no tabs filled matches nothing`() {
        assertFalse(AlertMatcher.matches(AlertRules(), snap(pkg = "com.a", title = "anything")))
    }

    @Test
    fun `rules encode-decode roundtrip`() {
        val rules = AlertRules(
            apps = listOf("com.a", "com.a|ch1"),
            conversations = listOf("c1"),
            contacts = listOf("Mom"),
            keywords = listOf("kw one"),
            exceptChannels = listOf("com.a|silent"),
            exceptConversations = listOf("c9"),
        )
        assertEquals(rules, AlertMatcher.decodeRules(rules.encode()))
        assertEquals(AlertRules(), AlertMatcher.decodeRules(null))
        assertEquals(AlertRules(), AlertMatcher.decodeRules("J:junk\nno-colon"))
    }

    @Test
    fun `contacts tab matches a phone or email found in the message text`() {
        val rules = AlertRules(contacts = listOf("ana@example.com", "+386 40"))
        assertTrue(AlertMatcher.matches(rules, snap(pkg = "com.sms", title = "Ana", text = "Mail from ana@example.com")))
        assertTrue(AlertMatcher.matches(rules, snap(pkg = "com.sms", title = "New number", text = "Missed call from +386 40 123 456")))
        assertFalse(AlertMatcher.matches(rules, snap(pkg = "com.sms", title = "Borut", text = "hey")))
    }
}
