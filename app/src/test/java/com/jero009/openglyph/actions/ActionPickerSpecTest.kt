package com.jero009.openglyph.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure spec helpers added for the WP-B2 ActionPicker sheet (wp:b2ui-picker). */
class ActionPickerSpecTest {
    @Test
    fun stepTimer_clampsToMockupBounds() {
        assertEquals(5, ActionPickerSpec.stepTimer(15, -10))
        assertEquals(120, ActionPickerSpec.stepTimer(115, 5))
        assertEquals(120, ActionPickerSpec.stepTimer(115, 500))
        assertEquals(15, ActionPickerSpec.stepTimer(10, 5))
    }

    @Test
    fun stepTimer_insideBoundsStepsByFive() {
        assertEquals(20, ActionPickerSpec.stepTimer(15, 5))
        assertEquals(10, ActionPickerSpec.stepTimer(15, -5))
    }

    @Test
    fun fixedActions_serializeRoundTripAndStayParseable() {
        assertTrue(ActionPickerSpec.fixedActions.size == 16)
        // group keys only ever torch/dnd/ringer/volume/media/null
        val allowed = setOf("torch", "dnd", "ringer", "volume", "media", null)
        ActionPickerSpec.fixedActions.forEach { (group, action) ->
            assertTrue(allowed.contains(group))
            val s = Actions.serialize(action)
            assertEquals(action, Actions.parse(s))
        }
    }

    @Test
    fun paramTypes_matchParseablePrefixes() {
        assertEquals(listOf("app", "link", "timer", "design"), ActionPickerSpec.paramTypes)
        ActionPickerSpec.paramTypes.forEach { type -> assertNull(Actions.parse("$type:")) }
    }
}
