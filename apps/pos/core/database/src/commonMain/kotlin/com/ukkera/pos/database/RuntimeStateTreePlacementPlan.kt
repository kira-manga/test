package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.StateTreeNodeLocationV1

/** Plans changes to incoming edges using only the branches changed by the Merkle mutation. */
internal class RuntimeStateTreePlacementPlan {
    internal class Location(val bytes: ByteArray) {
        override fun equals(other: Any?): Boolean = other is Location && bytes.contentEquals(other.bytes)
        override fun hashCode(): Int = bytes.contentHashCode()
    }

    internal data class Edit(
        val location: Location,
        val before: RuntimeStateTreeNodeRefV1?,
        val after: RuntimeStateTreeNodeRefV1?,
        val encoded: RuntimeStateTreeEncodedNodeV1?,
        val source: Location?,
    )

    private class Branch(
        val prefix: ByteArray,
        val splitNibble: Int,
        val slots: Array<RuntimeStateTreeNodeRefV1?>,
    )

    private val oldBranches = mutableMapOf<PayloadDigest, Branch>()
    private val newBranches = mutableMapOf<PayloadDigest, Branch>()

    fun recordOldBranch(digest: PayloadDigest, node: RuntimeStateTreeNodeV1.Branch) {
        oldBranches[digest] = Branch(node.unsafePrefixBytes(), node.splitNibble, node.copySlots())
    }

    fun recordNewBranch(
        digest: PayloadDigest,
        prefix: ByteArray,
        splitNibble: Int,
        slots: Array<RuntimeStateTreeNodeRefV1?>,
    ) {
        newBranches[digest] = Branch(prefix, splitNibble, slots.copyOf())
    }

    fun edits(expectedRoot: RuntimeStateTreeRootV1, plan: RuntimeStateTreeV1.MutationPlanStep.Ready): List<Edit> {
        val writes = plan.writes.associateBy { it.digest }
        val oldEdges = edges(expectedRoot, plan.deletes, oldBranches)
        val newEdges = edges(plan.result.newRoot, writes.keys, newBranches)
        val previousLocations = oldEdges.entries.associate { (location, ref) -> ref.digest to location }
        stateTreeShapeV1(previousLocations.size == oldEdges.size)
        return buildList {
            for ((location, next) in newEdges) {
                val previous = oldEdges[location]
                if (previous == next) continue
                val encoded = writes[next.digest]
                // A subtree can survive a split or collapse with its digest intact, while
                // its incoming edge changes. Its children keep their existing addresses.
                val source = if (encoded == null) {
                    checkNotNull(previousLocations[next.digest])
                } else null
                add(Edit(location, previous, next, encoded, source))
            }
            for ((location, previous) in oldEdges) {
                if (location !in newEdges) add(Edit(location, previous, null, null, null))
            }
        }
    }

    private fun edges(
        root: RuntimeStateTreeRootV1,
        changed: Collection<PayloadDigest>,
        branches: Map<PayloadDigest, Branch>,
    ): Map<Location, RuntimeStateTreeNodeRefV1> = buildMap {
        root.nodeRefOrNull()?.let { put(Location(StateTreeNodeLocationV1.root()), it) }
        for (digest in changed) {
            val branch = branches[digest] ?: continue
            for ((direction, ref) in branch.slots.withIndex()) {
                if (ref == null) continue
                val location = Location(StateTreeNodeLocationV1.child(branch.prefix, branch.splitNibble, direction))
                stateTreeShapeV1(put(location, ref) == null)
            }
        }
    }
}

internal fun runtimeStateTreeNodeLocation(parent: RuntimeStateTreeNodeV1.Branch?, direction: Int): ByteArray =
    if (parent == null) StateTreeNodeLocationV1.root()
    else StateTreeNodeLocationV1.child(parent.unsafePrefixBytes(), parent.splitNibble, direction)

internal class NativeRuntimeCheckpointNodes(
    private val read: suspend (PayloadDigest, Int, ByteArray) -> ByteArray,
) : RuntimeStateTreeNodeStoreV1 {
    override suspend fun readLocatedNode(
        ref: RuntimeStateTreeNodeRefV1,
        parent: RuntimeStateTreeNodeV1.Branch?,
        direction: Int,
    ): ByteArray = read(ref.digest, ref.byteLength, runtimeStateTreeNodeLocation(parent, direction))

    override suspend fun readNode(digest: PayloadDigest): ByteArray = error("Checkpoint location required")
    override suspend fun putNode(digest: PayloadDigest, bytes: ByteArray): Unit = error("Read-only checkpoint")
    override suspend fun removeNode(digest: PayloadDigest): Unit = error("Read-only checkpoint")
}
