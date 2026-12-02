package com.ukkera.pos.database

import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Focused supporting tests. The production cold tests verify the native capture that supplies these cuts. */
class RuntimeHistoryColdReservationTimelineSupportingTest {
    @Test
    fun usesStrictCutWithConcurrentAndOpenClaims() = runTest {
        val memory = RuntimeHistoryColdMemory()
        val timeline = RuntimeHistoryColdReservationTimeline(memory)
        val a = DomainId.random()
        val b = DomainId.random()
        val c = DomainId.random()
        timeline.observeAllocation(a, 5)
        timeline.observeAllocation(b, 7)
        timeline.observeAllocation(c, 20)
        timeline.observeReservation(a, 5, 1, retainsStock = true)
        timeline.observeReservation(a, 8, 2, retainsStock = true)
        timeline.observeReservation(a, 9, 3, retainsStock = false)
        timeline.observeReservation(b, 7, 1, retainsStock = true)
        timeline.observeReservation(b, 12, 2, retainsStock = false)
        timeline.observeReservation(c, 20, 1, retainsStock = true)
        assertFalse(timeline.provesEmpty(13))
        timeline.seal()
        assertTrue(timeline.provesEmpty(5))
        assertFalse(timeline.provesEmpty(6))
        assertFalse(timeline.provesEmpty(9))
        assertFalse(timeline.provesEmpty(12))
        assertTrue(timeline.provesEmpty(13))
        assertTrue(timeline.provesEmpty(20))
        assertFalse(timeline.provesEmpty(21))
        timeline.withActiveOwners(9) { assertEquals(listOf(a, b), it) }
        timeline.withActiveOwners(10) { assertEquals(listOf(b), it) }
        timeline.withActiveOwners(21) { assertEquals(listOf(c), it) }
        timeline.clear()
        assertFalse(timeline.provesEmpty(13))
        assertEquals(0L, memory.retainedBytes)
    }

    @Test
    fun selectsOnlyActualOpenIntervalsFromManySettledOwnersAndFallsBackForCrowdedCuts() = runTest {
        val memory = RuntimeHistoryColdMemory()
        val timeline = RuntimeHistoryColdReservationTimeline(memory)
        val settled = List(128) { DomainId.random() }
        val concurrent = List(65) { DomainId.random() }
        for ((index, owner) in settled.withIndex().reversed()) {
            val start = 3L * index + 2L
            timeline.observeAllocation(owner, start)
            timeline.observeReservation(owner, start, 1, retainsStock = true)
            timeline.observeReservation(owner, start + 1L, 2, retainsStock = false)
        }
        for ((index, owner) in concurrent.withIndex()) {
            timeline.observeReservation(owner, 500L + index, 1, retainsStock = true)
            timeline.observeAllocation(owner, 500L + index)
            timeline.observeReservation(owner, 700L, 2, retainsStock = false)
        }
        timeline.seal()
        timeline.withActiveOwners(383) { assertEquals(emptyList(), it) }
        timeline.withActiveOwners(384) { assertEquals(listOf(settled.last()), it) }
        timeline.withActiveOwners(385) { assertEquals(emptyList(), it) }
        timeline.withActiveOwners(564) { assertEquals(concurrent.take(64), it) }
        timeline.withActiveOwners(565) { assertEquals(null, it) }
        timeline.withActiveOwners(701) { assertEquals(emptyList(), it) }
        timeline.clear()
        assertEquals(0L, memory.retainedBytes)
    }

    @Test
    fun unresolvedOwnerOrUnsupportedLifecycleCannotProveAbsence() {
        val memory = RuntimeHistoryColdMemory()
        val owner = DomainId.random()
        val orphan = RuntimeHistoryColdReservationTimeline(memory)
        orphan.observeAllocation(owner, 5)
        orphan.seal()
        assertFalse(orphan.provesEmpty(6))
        val lateOwner = RuntimeHistoryColdReservationTimeline(memory)
        lateOwner.observeAllocation(owner, 5)
        lateOwner.observeReservation(owner, 6, 1, retainsStock = true)
        lateOwner.seal()
        assertFalse(lateOwner.provesEmpty(5))
        val reopened = RuntimeHistoryColdReservationTimeline(memory)
        reopened.observeReservation(owner, 5, 1, retainsStock = true)
        reopened.observeReservation(owner, 6, 2, retainsStock = false)
        reopened.observeReservation(owner, 7, 3, retainsStock = true)
        reopened.seal()
        assertFalse(reopened.provesEmpty(7))
        assertEquals(0L, memory.retainedBytes)
    }
}
