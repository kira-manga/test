package com.ukkera.pos.security

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NativeHistoryFloorBatchSupportingTest {
    @Test fun mixedPayloadLimitsAreChargedAgainstTheActualTotal() {
        val cuts = LongArray(12) { it + 1L }
        val limits = IntArray(cuts.size) { if (it % 2 == 0) 512 * 1024 else 64 * 1024 }
        assertTrue(validNativeHistoryFloorCuts(cuts, limits))
        assertFalse(validNativeHistoryFloorCuts(cuts, IntArray(cuts.size) { 512 * 1024 }))
    }

    @Test fun everyCutNeedsOnePositiveAndBoundedPayloadLimit() {
        assertFalse(validNativeHistoryFloorCuts(longArrayOf(1, 2), intArrayOf(16)))
        assertFalse(validNativeHistoryFloorCuts(longArrayOf(0), intArrayOf(16)))
        assertFalse(validNativeHistoryFloorCuts(longArrayOf(1), intArrayOf(0)))
        assertFalse(validNativeHistoryFloorCuts(longArrayOf(1), intArrayOf(512 * 1024 + 1)))
    }
}
