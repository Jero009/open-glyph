package com.jero009.openglyph.alerts

/**
 * WP-B4a pure matcher (no Android types). The caller passes a snapshot of the NEWEST message
 * of a chat notification, so the matcher is stateless. Match tabs: Apps (package + optional
 * channelId narrowing), Conversations (conversationId or label), Contacts (name/phone/email
 * substring - matching itself needs no permission), Keywords (title or text, case-insensitive).
 * Within a tab OR; across filled tabs AND; exceptions veto everything.
 */

/** Pure snapshot of one notification (already reduced to its newest message). */
data class AlertSnapshot(
    val pkg: String?,
    val channelId: String?,
    val conversationId: String?,
    val conversationLabel: String?,
    val title: String?,
    val text: String?,
)

data class AlertRules(
    /** "pkg" or "pkg|channelId" entries. */
    val apps: List<String> = emptyList(),
    /** conversation ids or labels. */
    val conversations: List<String> = emptyList(),
    /** contact name/phone/email substrings, matched case-insensitively. */
    val contacts: List<String> = emptyList(),
    /** substrings matched case-insensitively against title or text. */
    val keywords: List<String> = emptyList(),
    /** exception entries "pkg|channelId": the whole app matches except these channels. */
    val exceptChannels: List<String> = emptyList(),
    /** exception conversation ids/labels: matched notifications are excluded. */
    val exceptConversations: List<String> = emptyList(),
) {
    fun encode(): String = buildString {
        for (e in apps) append("A:$e\n")
        for (e in conversations) append("C:$e\n")
        for (e in contacts) append("N:$e\n")
        for (e in keywords) append("K:$e\n")
        for (e in exceptChannels) append("X:$e\n")
        for (e in exceptConversations) append("Y:$e\n")
    }
}

object AlertMatcher {

    /** One-line match entry point; false when nothing is configured. */
    fun matches(rules: AlertRules, s: AlertSnapshot): Boolean {
        val chan = s.pkg?.let { p -> "$p|${s.channelId}" }
        if (rules.exceptChannels.isNotEmpty() && chan != null &&
            rules.exceptChannels.any { it.equals(chan, ignoreCase = true) }
        ) return false
        if (rules.exceptConversations.isNotEmpty() &&
            (rules.exceptConversations.any { it.equals(s.conversationId, true) } ||
                rules.exceptConversations.any { it.equals(s.conversationLabel, true) })
        ) return false

        var filled = 0
        var all = true
        if (rules.apps.isNotEmpty()) {
            filled++
            if (!appsMatch(rules.apps, s.pkg, s.channelId)) all = false
        }
        if (rules.conversations.isNotEmpty()) {
            filled++
            if (!conversationsMatch(rules.conversations, s.conversationId, s.conversationLabel)) all = false
        }
        if (rules.contacts.isNotEmpty()) {
            filled++
            if (!containsAny(rules.contacts, listOf(s.title, s.conversationLabel, s.text))) all = false
        }
        if (rules.keywords.isNotEmpty()) {
            filled++
            if (!containsAny(rules.keywords, listOf(s.title, s.text))) all = false
        }
        return filled > 0 && all
    }

    /** Apps tab: "pkg" matches any channel; "pkg|channel" narrows to exactly that channel. */
    fun appsMatch(entries: List<String>, pkg: String?, channelId: String?): Boolean {
        if (pkg == null) return false
        return entries.any { e ->
            val pipe = e.indexOf('|')
            if (pipe < 0) e.equals(pkg, ignoreCase = true)
            else e.substring(0, pipe).equals(pkg, true) && e.substring(pipe + 1).equals(channelId, true)
        }
    }

    /** Conversations tab: conversationId equality or case-insensitive label equality. */
    fun conversationsMatch(entries: List<String>, conversationId: String?, label: String?): Boolean =
        entries.any { it.equals(conversationId, true) || it.equals(label, true) }

    /** Case-insensitive substring match against any of the candidate strings. */
    fun containsAny(entries: List<String>, candidates: List<String?>): Boolean =
        entries.any { e -> candidates.any { c -> c?.contains(e, ignoreCase = true) == true } }

    /** Parses an [AlertRules.encode] store; unknown lines are dropped. */
    fun decodeRules(raw: String?): AlertRules {
        val apps = ArrayList<String>(); val convs = ArrayList<String>(); val contacts = ArrayList<String>()
        val keywords = ArrayList<String>(); val xChan = ArrayList<String>(); val yConv = ArrayList<String>()
        for (line in raw.orEmpty().lines()) {
            val i = line.indexOf(':')
            if (i <= 0) continue
            val v = line.substring(i + 1)
            when (line.substring(0, i)) {
                "A" -> apps.add(v); "C" -> convs.add(v); "N" -> contacts.add(v)
                "K" -> keywords.add(v); "X" -> xChan.add(v); "Y" -> yConv.add(v)
            }
        }
        return AlertRules(apps, convs, contacts, keywords, xChan, yConv)
    }
}
