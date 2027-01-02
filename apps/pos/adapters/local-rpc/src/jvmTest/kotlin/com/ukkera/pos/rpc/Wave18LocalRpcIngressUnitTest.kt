package com.ukkera.pos.rpc

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Wave 18 unit tests for non-destructive [BoundedResourceSlotMap] retention used by
 * `verifiedChangesCuts` and `verifiedBusinessSuccesses` across P2pKit's multi-callback
 * authorization lifecycle (retention + wire send + Status/Duplicate, evicted on Receipt/Cancel/LRU).
 */
class Wave18LocalRpcIngressUnitTest {
    @Test
    fun boundedResourceSlotMapGetIsNonDestructiveAndEvictsOnRemoveOrLruCap() = runTest {
        val slots = BoundedResourceSlotMap<String>(maxEntries = 3)
        slots.put("res-1", "cut-1")
        slots.put("res-2", "cut-2")

        // Multiple reads (e.g., retention + wire send + Status/Duplicate) must preserve entry.
        assertEquals("cut-1", slots.get("res-1"))
        assertEquals("cut-1", slots.get("res-1"))
        assertEquals("cut-2", slots.get("res-2"))

        // Explicit eviction (Receipt/Cancel/historyGeneration mismatch) removes only target entry.
        assertEquals("cut-2", slots.remove("res-2"))
        assertNull(slots.get("res-2"))
        assertEquals("cut-1", slots.get("res-1"))

        // Filling beyond maxEntries evicts the oldest entry.
        slots.put("res-3", "cut-3")
        slots.put("res-4", "cut-4")
        slots.put("res-5", "cut-5")
        assertNull(slots.get("res-1"))
        assertEquals("cut-3", slots.get("res-3"))
        assertEquals("cut-4", slots.get("res-4"))
        assertEquals("cut-5", slots.get("res-5"))
    }
}
