package com.jero009.openglyph.status

import com.jero009.openglyph.data.TriggerMode
import org.junit.Assert.assertEquals
import org.junit.Test

/** v2.0.1 torch HOLD semantics: hold while on, clear on off - regardless of the stored FLASH/HOLD mode. */
class TorchDispatchTest {
    @Test fun holdWhileOn() {
        for (mode in TriggerMode.entries) {
            assertEquals(TorchAction.HOLD_ON, torchDispatch(mode, was = null, now = true))  // first sample, torch already on
            assertEquals(TorchAction.HOLD_ON, torchDispatch(mode, was = false, now = true)) // the change to on
            assertEquals(TorchAction.HOLD_ON, torchDispatch(mode, was = true, now = true))  // re-sample stays a hold
        }
    }

    @Test fun clearOnOff() {
        for (mode in TriggerMode.entries) {
            assertEquals(TorchAction.HOLD_CLEAR, torchDispatch(mode, was = true, now = false))
        }
    }

    @Test fun offStaysOff_withoutAStaleHold() {
        assertEquals(TorchAction.NONE, torchDispatch(TriggerMode.FLASH, was = null, now = false))
        assertEquals(TorchAction.NONE, torchDispatch(TriggerMode.HOLD, was = false, now = false))
    }

    @Test fun storedModeIsIgnored_flashAndHoldDispatchIdentically() {
        TriggerMode.entries.forEach { mode ->
            listOf(true to true, false to true, true to false, false to false, null to true, null to false)
                .forEach { (was, now) ->
                    assertEquals(
                        "mode $mode was=$was now=$now differs",
                        torchDispatch(TriggerMode.entries.first(), was, now),
                        torchDispatch(mode, was, now))
                }
        }
    }
}
