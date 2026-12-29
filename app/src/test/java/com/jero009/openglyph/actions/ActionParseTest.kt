package com.jero009.openglyph.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActionParseTest {
    private fun rt(s: String) {
        val a = Actions.parse(s)
        assertEquals(s, Actions.serialize(requireNotNull(a)))
    }

    @Test
    fun roundTripEveryStorageString() {
        rt("torch"); rt("torch:on"); rt("torch:off")
        rt("dnd:toggle"); rt("dnd:on"); rt("dnd:off")
        rt("ringer:cycle"); rt("ringer:normal"); rt("ringer:vibrate"); rt("ringer:silent")
        rt("volume:up"); rt("volume:down")
        rt("media:toggle"); rt("media:next")
        rt("app:com.example.app")
        rt("link:https://example.com"); rt("link:http://example.com/x")
        rt("timer:90"); rt("timer:1"); rt("timer:3600")
        rt("beat:start"); rt("beat:stop")
        rt("design:classic")
    }

    @Test
    fun hostileStringsParseToNull() {
        assertNull(Actions.parse(""))
        assertNull(Actions.parse("   "))
        assertNull(Actions.parse("link:ftp://x"))
        assertNull(Actions.parse("link:javascript:x"))
        assertNull(Actions.parse("timer:abc"))
        assertNull(Actions.parse("timer:0"))
        assertNull(Actions.parse("timer:999999"))
        assertNull(Actions.parse("app:"))
        assertNull(Actions.parse("design:"))
        assertNull(Actions.parse("nonsense"))
        assertNull(Actions.parse("torch:maybe"))
    }

    @Test
    fun typedActionsSerialize() {
        assertEquals("torch", Actions.serialize(Action.TorchToggle))
        assertEquals("timer:90", Actions.serialize(Action.Timer(90)))
        assertEquals("app:com.example.app", Actions.serialize(Action.App("com.example.app")))
        assertEquals("link:https://example.com", Actions.serialize(Action.Link("https://example.com")))
        assertEquals("design:classic", Actions.serialize(Action.Design("classic")))
    }
}
