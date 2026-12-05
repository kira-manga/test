package com.ukkera.pos.app.files

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Regressions for #448: Android document picker recovery on ActivityNotFoundException vs tombstone isolation. */
class LocalDocumentPickerSlotTest {
    private class FakePickerRequest(val hostId: String)

    @Test
    fun definitiveNoHandlerReleasesSlotSoNextLaunchSucceeds() {
        val slot = LocalDocumentPickerSlot<FakePickerRequest>()
        val first = FakePickerRequest("activity-1")
        val second = FakePickerRequest("activity-1")

        assertTrue(slot.tryReserve(first))
        assertFalse(slot.tryReserve(second), "Occupied slot must refuse concurrent reservation (BUSY)")

        // Definitive no-handler refusal releases only the failed request.
        assertFalse(slot.releaseDefinitiveNoHandler(second))
        assertTrue(slot.releaseDefinitiveNoHandler(first))
        assertNull(slot.current())

        // Subsequent launch in the same process reserves and completes cleanly.
        assertTrue(slot.tryReserve(second))
        assertSame(second, slot.current())
        assertTrue(slot.releaseCompleted(second))
        assertNull(slot.current())
    }

    @Test
    fun ambiguousFailureRetainsTombstoneIsolatingRetiredActivityLateResult() {
        val slot = LocalDocumentPickerSlot<FakePickerRequest>()
        val retired = FakePickerRequest("retired-activity")
        val next = FakePickerRequest("new-activity")

        assertTrue(slot.tryReserve(retired))
        // Ambiguous launch exception does NOT call releaseDefinitiveNoHandler; tombstone stays occupied.
        assertFalse(slot.tryReserve(next), "Tombstone must block overlapping reservation until settled")
        assertSame(retired, slot.current())

        // Unrelated request cannot clear the retired Activity's tombstone.
        assertFalse(slot.releaseCompleted(next))
        assertSame(retired, slot.current())

        // Late result for the retired Activity settles only its own tombstone, never satisfying 'next'.
        assertTrue(slot.releaseCompleted(retired))
        assertNull(slot.current())
        assertTrue(slot.tryReserve(next))
        assertSame(next, slot.current())
    }
}
