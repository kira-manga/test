package com.ukkera.pos.database

import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.types.OperationId
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Self-authored supporting footprint checks. No native admission is simulated here. */
class PhysicalInstructionDependenciesSupportingTest {
    @Test fun keepsExactOriginalAndMutableDependenciesAboveTheFormerCount() {
        val trace = PhysicalInstructionReadTrace()
        val ids = (0 until 768).map(::operation) + listOf(
            OperationId("80000000-0000-0000-0000-000000000000"),
            OperationId("00000000-0000-0000-8000-000000000000"),
            OperationId("ffffffff-ffff-ffff-ffff-ffffffffffff"),
        )
        for (id in ids.asReversed()) {
            trace.add(PhysicalReadDependency.Retained(id))
            trace.add(PhysicalReadDependency.Retained(id))
        }
        val claim = PhysicalReadDependency.Claim(ClaimKey("stock", "selected"))
        val range = PhysicalReadDependency.Range("stock")
        val resource = RecoveryResourceKey(RecoveryResourceKind.STOCK, testId(927))
        trace.add(claim)
        trace.add(range)
        val result = trace.freeze(setOf(resource))
        for (id in ids) assertTrue(result.intersects(setOf(PhysicalReadDependency.Retained(id))))
        assertTrue(result.intersects(setOf(claim)))
        assertTrue(result.intersects(setOf(range)))
        assertTrue(result.usesResources(setOf(resource)))
        assertFalse(result.intersects(setOf(PhysicalReadDependency.Retained(operation(769)), PhysicalReadDependency.Range("other"))))
        assertFalse(result.usesResources(setOf(resource.copy(resourceId = testId(928)))))
        assertTrue(trace.readyForFinalization())
    }

    @Test fun presentOriginalsLeaveRoomForAbsentAndMutableDependencies() {
        val trace = PhysicalInstructionReadTrace()
        val retainedCount = PhysicalInstructionDependencies.MAX_RETAINED_IDS + 1
        for (index in 0 until retainedCount) trace.addPresentRetained(operation(index))
        val absent = PhysicalReadDependency.Retained(operation(retainedCount))
        val claim = PhysicalReadDependency.Claim(ClaimKey("stock", "selected"))
        trace.add(absent)
        trace.add(claim)
        val result = trace.freeze(emptySet())
        assertTrue(result.intersects(setOf(absent)))
        assertTrue(result.intersects(setOf(claim)))
        assertFalse(result.intersects(setOf(PhysicalReadDependency.Retained(operation(retainedCount - 1)))))
        assertTrue(trace.readyForFinalization())
    }

    @Test fun exceedingEitherBoundPoisonsTheExactTrace() {
        val retained = PhysicalInstructionReadTrace()
        val limit = PhysicalInstructionDependencies.MAX_RETAINED_IDS
        for (index in 0 until limit) retained.add(PhysicalReadDependency.Retained(operation(index)))
        retained.add(PhysicalReadDependency.Retained(operation(0)))
        assertFailsWith<PhysicalRecordingFinalDenied> { retained.add(PhysicalReadDependency.Retained(operation(limit))) }
        assertFailsWith<PhysicalRecordingFinalDenied> { retained.freeze(emptySet()) }
        assertFalse(retained.readyForFinalization())

        val mutable = PhysicalInstructionReadTrace()
        val mutableLimit = PhysicalInstructionPublicationRegistry.MAX_DEPENDENCIES
        for (index in 0 until mutableLimit) mutable.add(PhysicalReadDependency.Range("stock-$index"))
        assertFailsWith<PhysicalRecordingFinalDenied> { mutable.add(PhysicalReadDependency.Range("stock-overflow")) }
        assertFailsWith<PhysicalRecordingFinalDenied> { mutable.freeze(emptySet()) }
        assertFalse(mutable.readyForFinalization())
    }

    private fun operation(index: Int): OperationId =
        OperationId("00000000-0000-4000-8000-" + index.toString(16).padStart(12, '0'))
}
