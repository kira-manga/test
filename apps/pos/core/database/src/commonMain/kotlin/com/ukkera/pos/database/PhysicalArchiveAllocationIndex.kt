package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.DomainId

/** A root selected by the physical archive's authenticated monotonic pin. */
public data class PhysicalArchiveAllocationRoot(
    public val digest: PayloadDigest,
    public val byteLength: Int,
) {
    init {
        RuntimeStateTreeRootV1(digest, byteLength)
    }

    public companion object {
        public val EMPTY: PhysicalArchiveAllocationRoot = RuntimeStateTreeRootV1.EMPTY.let {
            PhysicalArchiveAllocationRoot(it.digest, it.byteLength)
        }
    }
}

public enum class PhysicalArchiveAllocationSide { MASTER, CLIENT }

/** The two catalogue locations of one independently settled physical original. */
public data class PhysicalArchiveAllocation(
    public val masterId: DomainId,
    public val masterSlot: Int,
    public val clientId: DomainId,
    public val clientSlot: Int,
    public val generation: Int,
    public val requirementDigest: PayloadDigest,
) {
    init {
        require(masterId != clientId && masterSlot in 0..127 && clientSlot in 0..127 && generation in 0..4095)
    }

    override fun toString(): String = "PhysicalArchiveAllocation([REDACTED])"
}

/** Untrusted, content-addressed storage. A missing selected node is a proof failure. */
public fun interface PhysicalArchiveAllocationNodes {
    public suspend fun read(digest: PayloadDigest): ByteArray?
}

/** Verify sealed IDs without opening unrelated physical catalogue generations. */
public object PhysicalArchiveAllocationIndex {
    private const val KEY_NAMESPACE = 0x78
    private const val VALUE_DOMAIN = "ukkera.physical-archive/allocation/v1"
    private const val MAX_VALUE_BYTES = 192

    public class Advance internal constructor(
        public val root: PhysicalArchiveAllocationRoot,
        private val stagedNodes: Map<PayloadDigest, StoredBytes>,
        private val supersededNodes: Set<PayloadDigest>,
    ) {
        public val writes: Map<PayloadDigest, StoredBytes> get() = stagedNodes.toMap()
        public val obsolete: Set<PayloadDigest> get() = supersededNodes.toSet()
    }

    /** Null is authenticated absence. Damaged paths and a missing opposite-side entry refuse. */
    public suspend fun find(
        root: PhysicalArchiveAllocationRoot,
        nodes: PhysicalArchiveAllocationNodes,
        side: PhysicalArchiveAllocationSide,
        id: DomainId,
    ): PhysicalArchiveAllocation? {
        val store = StagingStore(nodes)
        val pinned = RuntimeStateTreeRootV1(root.digest, root.byteLength)
        val value = read(pinned, store, side, id) ?: return null
        check(read(pinned, store, PhysicalArchiveAllocationSide.MASTER, value.masterId) == value &&
            read(pinned, store, PhysicalArchiveAllocationSide.CLIENT, value.clientId) == value)
        return value
    }

    /** Stage insert-once pairs from one closed generation against the prior pinned root.
     * Force the new nodes before advancing the pin. Reclaim obsolete nodes only after that advance. */
    public suspend fun appendClosedGeneration(
        previous: PhysicalArchiveAllocationRoot,
        nodes: PhysicalArchiveAllocationNodes,
        generation: Int,
        allocations: List<PhysicalArchiveAllocation>,
    ): Advance {
        require(allocations.size in 1..128 && allocations.all { it.generation == generation })
        require(allocations.map { it.masterSlot }.distinct().size == allocations.size &&
            allocations.map { it.clientSlot }.distinct().size == allocations.size)
        val store = StagingStore(nodes)
        val mutations = allocations.flatMap { allocation ->
            val value = encode(allocation)
            try {
                listOf(
                    RuntimeStateTreeMutationV1.Put.insert(key(PhysicalArchiveAllocationSide.MASTER, allocation.masterId), value),
                    RuntimeStateTreeMutationV1.Put.insert(key(PhysicalArchiveAllocationSide.CLIENT, allocation.clientId), value),
                )
            } finally { value.fill(0) }
        }
        val next = RuntimeStateTreeV1.applyMutations(
            RuntimeStateTreeRootV1(previous.digest, previous.byteLength), mutations, store,
        ).newRoot
        return Advance(PhysicalArchiveAllocationRoot(next.digest, next.byteLength), store.writes.toMap(), store.obsolete.toSet())
    }

    private fun key(side: PhysicalArchiveAllocationSide, id: DomainId): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(KEY_NAMESPACE) {
            int32(if (side == PhysicalArchiveAllocationSide.MASTER) 1 else 2)
            text(id.value)
        }

    private fun encode(value: PhysicalArchiveAllocation): ByteArray =
        HistoryBinaryWriterV2(MAX_VALUE_BYTES).run {
            text(VALUE_DOMAIN, 64)
            id(value.masterId)
            int(value.masterSlot)
            id(value.clientId)
            int(value.clientSlot)
            int(value.generation)
            digest(value.requirementDigest)
            finish()
        }

    private suspend fun read(
        root: RuntimeStateTreeRootV1,
        store: StagingStore,
        side: PhysicalArchiveAllocationSide,
        id: DomainId,
    ): PhysicalArchiveAllocation? = when (val point = RuntimeStateTreeV1.get(root, key(side, id), store)) {
        RuntimeStateTreePointResultV1.Absent -> null
        is RuntimeStateTreePointResultV1.Present -> {
            val bytes = point.entry.copyValue()
            try {
                val reader = HistoryBinaryReaderV2(bytes, MAX_VALUE_BYTES)
                try {
                    check(reader.text(64) == VALUE_DOMAIN)
                    val record = PhysicalArchiveAllocation(reader.id(), reader.int(), reader.id(), reader.int(), reader.int(), reader.digest())
                    reader.end()
                    check((if (side == PhysicalArchiveAllocationSide.MASTER) record.masterId else record.clientId) == id)
                    record
                } finally { reader.clear() }
            } finally { bytes.fill(0) }
        }
    }

    private class StagingStore(private val nodes: PhysicalArchiveAllocationNodes) : RuntimeStateTreeNodeStoreV1 {
        val writes = linkedMapOf<PayloadDigest, StoredBytes>()
        val obsolete = linkedSetOf<PayloadDigest>()

        override suspend fun readNode(digest: PayloadDigest): ByteArray? =
            writes[digest]?.copyBytes() ?: nodes.read(digest)

        override suspend fun putNode(digest: PayloadDigest, bytes: ByteArray) {
            writes[digest] = StoredBytes(bytes)
        }

        override suspend fun removeNode(digest: PayloadDigest) {
            obsolete.add(digest)
        }
    }
}
