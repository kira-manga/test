package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

internal class PhysicalArchiveAllocationIndexSupportingTest {
    private val index = PhysicalArchiveAllocationIndex

    @Test
    fun stagedGenerationKeepsBothRootsReadableUntilThePinAdvances(): Unit = runBlocking {
        val bytes = mutableMapOf<PayloadDigest, StoredBytes>()
        val nodes = PhysicalArchiveAllocationNodes { bytes[it]?.copyBytes() }
        val first = allocation(0)
        val second = allocation(1)
        val initial = index.appendClosedGeneration(PhysicalArchiveAllocationRoot.EMPTY, nodes, 0, listOf(first))
        bytes.putAll(initial.writes)
        val advanced = index.appendClosedGeneration(initial.root, nodes, 1, listOf(second))
        bytes.putAll(advanced.writes)
        assertNull(index.find(initial.root, nodes, PhysicalArchiveAllocationSide.MASTER, second.masterId))
        assertEquals(first, index.find(initial.root, nodes, PhysicalArchiveAllocationSide.MASTER, first.masterId))
        assertEquals(first, index.find(advanced.root, nodes, PhysicalArchiveAllocationSide.CLIENT, first.clientId))
        assertEquals(second, index.find(advanced.root, nodes, PhysicalArchiveAllocationSide.CLIENT, second.clientId))
        advanced.obsolete.forEach { bytes.remove(it) }
        assertEquals(first, index.find(advanced.root, nodes, PhysicalArchiveAllocationSide.MASTER, first.masterId))
    }

    @Test
    fun retainedIdCannotBeInsertedAgainAndMissingNodesCannotProveAbsence(): Unit = runBlocking {
        val bytes = mutableMapOf<PayloadDigest, StoredBytes>()
        val nodes = PhysicalArchiveAllocationNodes { bytes[it]?.copyBytes() }
        val first = allocation(0)
        val initial = index.appendClosedGeneration(PhysicalArchiveAllocationRoot.EMPTY, nodes, 0, listOf(first))
        bytes.putAll(initial.writes)
        assertFailsWith<RuntimeStateTreeRejectedV1> {
            index.appendClosedGeneration(initial.root, nodes, 1, listOf(first.copy(generation = 1)))
        }
        bytes.remove(initial.root.digest)
        assertFailsWith<RuntimeStateTreeRejectedV1> {
            index.find(initial.root, nodes, PhysicalArchiveAllocationSide.CLIENT, DomainId.random())
        }
    }

    private fun allocation(generation: Int): PhysicalArchiveAllocation =
        PhysicalArchiveAllocation(DomainId.random(), 0, DomainId.random(), 0, generation, sha256(byteArrayOf(1)))
}
