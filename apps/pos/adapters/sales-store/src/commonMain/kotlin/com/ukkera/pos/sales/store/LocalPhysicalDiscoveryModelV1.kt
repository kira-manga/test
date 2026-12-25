package com.ukkera.pos.sales.store

import com.ukkera.pos.database.NativeOriginalSettledAncestryProof
import com.ukkera.pos.database.NativeOriginalStableSettlementIdentity
import com.ukkera.pos.database.PhysicalArchiveAllocationRoot
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision

/**
 * Fixed bounded sizing for the O(1) durable cohost physical-journal discovery root.
 *
 * Worst-case encoded plaintext for 128 max-length active entries (~32 KiB) + 128 max-length
 * settled entries (~280 KiB) + 512-byte sealed-generation bitset (~1 KiB hex) + 64 bucket
 * manifest digests (~5.5 KiB) + header/anchor/watermarks (~2.5 KiB) is ~321 KiB, fitting strictly
 * inside [MAX_INDEX_PLAINTEXT_BYTES] (352 KiB) and [INDEX_SLOT_BYTES] (384 KiB).
 */
public object LocalPhysicalDiscoveryIndexFormatV1 {
    public const val FORMAT_VERSION: Int = 3
    public const val MAX_ACTIVE_ENTRIES: Int = LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES
    public const val MAX_RECENT_SETTLED_ENTRIES: Int = LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES
    public const val MAX_INDEX_PLAINTEXT_BYTES: Int = 360_448
    public const val INDEX_SLOT_BYTES: Int = 393_216
    public const val PROFILE: String = "ukkera.physical.discovery-index/v3"
    public val EMPTY_SEALED_CHAIN_DIGEST: PayloadDigest =
        sha256("ukkera.physical.discovery-settled-chain/v1:empty".encodeToByteArray())
    public val EMPTY_TIP_ENTRIES_DIGEST: PayloadDigest =
        sha256("ukkera.physical.discovery-tip-entries/v1:empty".encodeToByteArray())
}

/**
 * Monotonic active-side state of an allocation not settled as a positive KNOWN retail payment
 * import. Progresses strictly forward: ALLOCATED_PRE_START -> PENDING_IMPORT -> UNKNOWN_UNRESOLVED.
 */
public enum class LocalPhysicalDiscoveryActiveState {
    /** Admitted in master/client catalogues before Start certificate / capture publication. */
    ALLOCATED_PRE_START,
    /** Committed Start persisted and/or original evidence awaiting SQL import settlement. */
    PENDING_IMPORT,
    /** Sticky unresolved/ambiguous outcome; never downgrades and never settles into archive. */
    UNKNOWN_UNRESOLVED;

    public fun canAdvanceTo(next: LocalPhysicalDiscoveryActiveState): Boolean = next.ordinal >= this.ordinal
}

/** One bounded active/unresolved allocation entry in the durable discovery root. */
public data class LocalPhysicalDiscoveryActiveEntry(
    public val clientAllocationId: DomainId,
    public val masterAllocationId: DomainId,
    public val masterGeneration: Int,
    public val clientGeneration: Int,
    public val masterSlotIndex: Int,
    public val clientSlotIndex: Int,
    public val requirementDigest: PayloadDigest,
    public val state: LocalPhysicalDiscoveryActiveState,
    public val allocationKind: LocalPhysicalDiscoveryAllocationKind =
        LocalPhysicalDiscoveryAllocationKind.RETAIL_PAYMENT_V3,
) {
    init {
        require(clientAllocationId != masterAllocationId)
        require(masterGeneration in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS)
        require(clientGeneration in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS)
        require(masterSlotIndex in 0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES)
        require(clientSlotIndex in 0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES)
    }

    override fun toString(): String = "LocalPhysicalDiscoveryActiveEntryV1([REDACTED])"
}

/**
 * One canonical persisted positive IMPORT_SETTLED record backed by exact immutable original,
 * provenance and settled-event identity. Strictly distinct from terminal financial Apply/Finalize
 * and never deletes or hides the underlying physical journal file.
 */
public data class LocalPhysicalDiscoverySettledEntry(
    public val identity: NativeOriginalStableSettlementIdentity,
    public val masterGeneration: Int,
    public val clientGeneration: Int,
    public val recordedAtIndexGeneration: Long,
) {
    public val stableIdentityDigest: PayloadDigest get() = identity.stableIdentityDigest

    init {
        require(masterGeneration in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS)
        require(clientGeneration in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS)
        require(recordedAtIndexGeneration > 0L)
    }

    override fun toString(): String = "LocalPhysicalDiscoverySettledEntryV1([REDACTED])"
}

/**
 * Paired cohost catalogue tip watermark pinned inside every durable discovery root generation for
 * BOTH master and client writers. Includes exact tip-generation entry commitments so any unindexed
 * allocation on either writer immediately fails closed with CATALOGUE_WATERMARK_MISMATCH.
 */
public data class LocalPhysicalDiscoveryCatalogueWatermark(
    public val masterMaxGeneration: Int,
    public val masterTipRootDigest: PayloadDigest,
    public val clientMaxGeneration: Int,
    public val clientTipRootDigest: PayloadDigest,
    public val masterTipEntriesDigest: PayloadDigest =
        LocalPhysicalDiscoveryIndexFormatV1.EMPTY_TIP_ENTRIES_DIGEST,
    public val clientTipEntriesDigest: PayloadDigest =
        LocalPhysicalDiscoveryIndexFormatV1.EMPTY_TIP_ENTRIES_DIGEST,
) {
    init {
        require(masterMaxGeneration in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS)
        require(clientMaxGeneration in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS)
    }

    override fun toString(): String = "LocalPhysicalDiscoveryCatalogueWatermarkV1([REDACTED])"
}

/**
 * Explicit durable partial cut recorded ONLY after watched cold recovery proves that:
 * 1. Master already landed the exact planned [LocalPhysicalDiscoveryPendingAppendV1] receipt, AND
 * 2. Client durably installed its exact empty successor generation (`watermark.clientMaxGeneration + 1`)
 *    linking to `watermark.clientTipRootDigest`, with all 128 slots vacant and slot 0 at
 *    [clientSlot0VacantFrame].
 *
 * Keeps [LocalPhysicalDiscoveryRootV1.watermark] at the exact pre-append paired cut so Master and
 * Client ordering is never conflated, while pinning the exact empty Client successor until the
 * matching Client receipt lands.
 */
public data class LocalPhysicalDiscoveryPartialClientSuccessorV1 internal constructor(
    public val masterTipRootDigest: PayloadDigest,
    public val masterTipEntriesDigest: PayloadDigest,
    public val clientTipRootDigest: PayloadDigest,
    public val clientTipEntriesDigest: PayloadDigest,
    public val clientSlot0VacantFrame: PayloadDigest,
) {
    override fun toString(): String = "LocalPhysicalDiscoveryPartialClientSuccessorV1([REDACTED])"
}

/** The exact vacant slots reserved before a paired physical allocation. */
public data class LocalPhysicalDiscoveryPendingAppendV1 internal constructor(
    public val intentOperationId: OperationId,
    public val requirementDigest: PayloadDigest,
    public val masterAllocationId: DomainId,
    public val clientAllocationId: DomainId,
    public val masterSlot: Int,
    public val masterVacantFrame: PayloadDigest?,
    public val clientSlot: Int,
    public val clientVacantFrame: PayloadDigest?,
    public val kind: LocalPhysicalDiscoveryAllocationKind,
    public val partialClientSuccessor: LocalPhysicalDiscoveryPartialClientSuccessorV1? = null,
) {
    init {
        require(masterAllocationId != clientAllocationId)
        require(masterSlot in 0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES &&
            clientSlot in 0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES)
        require((masterVacantFrame != null || masterSlot == 0) && (clientVacantFrame != null || clientSlot == 0))
        require(partialClientSuccessor == null || (clientVacantFrame == null && clientSlot == 0))
    }

    internal fun withPartialClientSuccessor(
        value: LocalPhysicalDiscoveryPartialClientSuccessorV1,
    ): LocalPhysicalDiscoveryPendingAppendV1 {
        require(clientVacantFrame == null && clientSlot == 0 && partialClientSuccessor == null)
        return copy(partialClientSuccessor = value)
    }

    internal fun observedPartialWatermark(
        prior: LocalPhysicalDiscoveryCatalogueWatermark,
    ): LocalPhysicalDiscoveryCatalogueWatermark? {
        val partial = partialClientSuccessor ?: return null
        return LocalPhysicalDiscoveryCatalogueWatermark(
            masterMaxGeneration = prior.masterMaxGeneration + (if (masterVacantFrame == null) 1 else 0),
            masterTipRootDigest = partial.masterTipRootDigest,
            clientMaxGeneration = prior.clientMaxGeneration + 1,
            clientTipRootDigest = partial.clientTipRootDigest,
            masterTipEntriesDigest = partial.masterTipEntriesDigest,
            clientTipEntriesDigest = partial.clientTipEntriesDigest,
        )
    }

    internal fun matches(entry: LocalPhysicalDiscoveryActiveEntry, before: LocalPhysicalDiscoveryCatalogueWatermark): Boolean =
        entry.requirementDigest == requirementDigest && entry.allocationKind == kind &&
            entry.state == LocalPhysicalDiscoveryActiveState.ALLOCATED_PRE_START &&
            entry.masterAllocationId == masterAllocationId && entry.masterSlotIndex == masterSlot &&
            entry.clientAllocationId == clientAllocationId && entry.clientSlotIndex == clientSlot &&
            entry.masterGeneration == before.masterMaxGeneration + (if (masterVacantFrame == null) 1 else 0) &&
            entry.clientGeneration == before.clientMaxGeneration + (if (clientVacantFrame == null) 1 else 0)

    override fun toString(): String = "LocalPhysicalDiscoveryPendingAppendV1([REDACTED])"
}

/**
 * Canonical fixed-bound, deeply immutable durable cohost physical-journal discovery root.
 *
 * Size is strictly O(1) independent of lifetime historical allocations up to 524,288 allocations
 * (4,096 generations x 128 slots):
 * - At most 128 active/unresolved entries and 128 recent unsealed settled entries in Tier-1 root;
 * - 512-byte [sealedGenerationBitset] identifying every sealed closed generation in O(1);
 * - At most 64 [sealedBucketDigests] authenticating Tier-2 bucket manifests for O(1) point lookup;
 * - Monotonic [sealedSettledChainDigest] chaining every seal commit in commit order.
 *
 * Active and settled memberships are strictly disjoint, and every exposed list/map/array returns
 * fresh defensive copies so callers can never mutate internal state.
 */
public class LocalPhysicalDiscoveryRootV1(
    public val formatVersion: Int = LocalPhysicalDiscoveryIndexFormatV1.FORMAT_VERSION,
    public val indexGeneration: Long,
    public val scope: BranchScope,
    public val installationId: DomainId,
    public val installationGenesisDigest: PayloadDigest,
    public val authorityAssignmentId: DomainId,
    public val authorityDeviceId: DomainId,
    public val authorityEpoch: Revision,
    public val foundingActorId: DomainId,
    public val masterCatalogue: LocalPhysicalCatalogueBinding,
    public val clientCatalogue: LocalPhysicalCatalogueBinding,
    public val watermark: LocalPhysicalDiscoveryCatalogueWatermark,
    /** Monotonic anti-rollback native history cut pinned by the latest accepted witness. */
    public val anchorObservedHead: NativeHistoryRecordedHeadV2?,
    public val anchorObservedStateRootDigest: PayloadDigest?,
    activeEntries: List<LocalPhysicalDiscoveryActiveEntry>,
    recentSettled: List<LocalPhysicalDiscoverySettledEntry>,
    public val totalSettledCount: Long,
    public val sealedSettledGenerationWatermark: Int,
    public val sealedSettledChainDigest: PayloadDigest,
    sealedGenerationBitset: ByteArray = LocalPhysicalJournalFormatV2.emptySealedBitset(),
    sealedBucketDigests: Map<Int, PayloadDigest> = emptyMap(),
    public val sealedAllocationRoot: PhysicalArchiveAllocationRoot? = null,
    public val pendingAppend: LocalPhysicalDiscoveryPendingAppendV1? = null,
) {
    private val activeEntriesBacking: List<LocalPhysicalDiscoveryActiveEntry> = activeEntries.toList()
    private val recentSettledBacking: List<LocalPhysicalDiscoverySettledEntry> = recentSettled.toList()
    private val sealedBitsetBacking: ByteArray = sealedGenerationBitset.copyOf()
    private val sealedBucketsBacking: Map<Int, PayloadDigest> =
        sealedBucketDigests.entries.sortedBy { it.key }.associate { it.key to it.value }

    public val activeEntries: List<LocalPhysicalDiscoveryActiveEntry> get() = activeEntriesBacking.toList()
    public val recentSettled: List<LocalPhysicalDiscoverySettledEntry> get() = recentSettledBacking.toList()
    public val sealedBucketDigests: Map<Int, PayloadDigest> get() = LinkedHashMap(sealedBucketsBacking)
    public val sealedGenerationCount: Int = LocalPhysicalJournalFormatV2.sealedTotalCount(sealedBitsetBacking)

    public val activeSetDigest: PayloadDigest
    public val recentSettledDigest: PayloadDigest
    public val sealedRootDigest: PayloadDigest

    init {
        require(formatVersion == LocalPhysicalDiscoveryIndexFormatV1.FORMAT_VERSION)
        require(indexGeneration in 1L until Long.MAX_VALUE)
        require(masterCatalogue.role == LocalPhysicalSpoolRole.MASTER &&
            clientCatalogue.role == LocalPhysicalSpoolRole.CLIENT &&
            masterCatalogue.scope == scope && clientCatalogue.scope == scope &&
            masterCatalogue.installationId == installationId && clientCatalogue.installationId == installationId &&
            masterCatalogue.deviceId == authorityDeviceId && clientCatalogue.deviceId == authorityDeviceId &&
            masterCatalogue.catalogueId != clientCatalogue.catalogueId &&
            masterCatalogue.keyId == clientCatalogue.keyId)
        require((anchorObservedHead == null) == (anchorObservedStateRootDigest == null))
        anchorObservedHead?.let { head ->
            require(head.installationGenesisDigest == installationGenesisDigest &&
                head.commandEpoch == authorityEpoch.value)
        }
        require(activeEntriesBacking.size <= LocalPhysicalDiscoveryIndexFormatV1.MAX_ACTIVE_ENTRIES)
        require(recentSettledBacking.size <= LocalPhysicalDiscoveryIndexFormatV1.MAX_RECENT_SETTLED_ENTRIES)
        require(totalSettledCount >= recentSettledBacking.size.toLong())
        require(sealedBitsetBacking.size == LocalPhysicalJournalFormatV2.SEALED_BITSET_BYTES)
        val expectedPrefixWatermark = LocalPhysicalJournalFormatV2.contiguousPrefixWatermark(sealedBitsetBacking)
        require(sealedSettledGenerationWatermark == expectedPrefixWatermark)
        require(sealedSettledGenerationWatermark >= -1 &&
            sealedSettledGenerationWatermark <= watermark.clientMaxGeneration &&
            sealedSettledGenerationWatermark <= watermark.masterMaxGeneration)
        // Verify every set bit in sealedBitsetBacking is strictly closed on BOTH master and client
        // and that sealedBucketDigests matches the exact set of non-empty buckets.
        val expectedBuckets = mutableSetOf<Int>()
        for (gen in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS) {
            if (LocalPhysicalJournalFormatV2.isGenerationBitSet(sealedBitsetBacking, gen)) {
                require(gen < watermark.masterMaxGeneration && gen < watermark.clientMaxGeneration)
                expectedBuckets += LocalPhysicalJournalFormatV2.bucketOf(gen)
            }
        }
        require(sealedBucketsBacking.keys == expectedBuckets)
        if (sealedGenerationCount == 0) {
            require(sealedSettledChainDigest == LocalPhysicalDiscoveryIndexFormatV1.EMPTY_SEALED_CHAIN_DIGEST)
            require(sealedAllocationRoot == null || sealedAllocationRoot == PhysicalArchiveAllocationRoot.EMPTY)
        } else {
            require(anchorObservedHead != null && anchorObservedStateRootDigest != null)
            require(totalSettledCount >= recentSettledBacking.size.toLong() + sealedGenerationCount.toLong())
            require(sealedAllocationRoot == null || sealedAllocationRoot != PhysicalArchiveAllocationRoot.EMPTY)
        }
        if (recentSettledBacking.isNotEmpty() || totalSettledCount > 0L) {
            require(anchorObservedHead != null && anchorObservedStateRootDigest != null)
        }
        // Strict canonical sorting and uniqueness in activeEntries.
        require(activeEntriesBacking.zipWithNext().all { (a, b) -> a.clientAllocationId.value < b.clientAllocationId.value })
        val activeClients = activeEntriesBacking.map { it.clientAllocationId }.toSet()
        val activeMasters = activeEntriesBacking.map { it.masterAllocationId }.toSet()
        require(activeClients.size == activeEntriesBacking.size && activeMasters.size == activeEntriesBacking.size)
        for (entry in activeEntriesBacking) {
            require(entry.masterGeneration <= watermark.masterMaxGeneration &&
                entry.clientGeneration <= watermark.clientMaxGeneration)
            // Sealed generations may retain UNKNOWN_UNRESOLVED or unsealable non-retail-payment
            // obligations in activeEntries, never sealable ALLOCATED_PRE_START/PENDING_IMPORT.
            if (LocalPhysicalJournalFormatV2.isGenerationBitSet(sealedBitsetBacking, entry.clientGeneration) ||
                LocalPhysicalJournalFormatV2.isGenerationBitSet(sealedBitsetBacking, entry.masterGeneration)) {
                require(!entry.allocationKind.sealableWhenImportSettled ||
                    entry.state == LocalPhysicalDiscoveryActiveState.UNKNOWN_UNRESOLVED)
            }
        }
        // Strict canonical sorting, uniqueness and binding in recentSettled.
        require(recentSettledBacking.zipWithNext().all { (a, b) ->
            a.identity.clientSource.allocationId.value < b.identity.clientSource.allocationId.value
        })
        val settledClients = mutableSetOf<DomainId>()
        val settledMasters = mutableSetOf<DomainId>()
        val settledRecordings = mutableSetOf<OperationId>()
        val settledIntents = mutableSetOf<OperationId>()
        val settledDigests = mutableSetOf<PayloadDigest>()
        for (entry in recentSettledBacking) {
            val id = entry.identity
            require(!LocalPhysicalJournalFormatV2.isGenerationBitSet(sealedBitsetBacking, entry.clientGeneration))
            require(NativeOriginalStableSettlementIdentity.supportsDomain(id.domain) &&
                id.scope == scope &&
                id.installationId == installationId &&
                id.installationGenesisDigest == installationGenesisDigest &&
                id.authorityAssignmentId == authorityAssignmentId &&
                id.authorityDeviceId == authorityDeviceId &&
                id.authorityEpoch == authorityEpoch &&
                id.foundingActorId == foundingActorId &&
                id.masterSource.catalogueId == masterCatalogue.catalogueId &&
                id.masterSource.keyId == masterCatalogue.keyId &&
                id.clientSource.catalogueId == clientCatalogue.catalogueId &&
                id.clientSource.keyId == clientCatalogue.keyId &&
                entry.masterGeneration <= watermark.masterMaxGeneration &&
                entry.clientGeneration <= watermark.clientMaxGeneration &&
                entry.recordedAtIndexGeneration <= indexGeneration &&
                id.settledEventSequence <= requireNotNull(anchorObservedHead).historySequence &&
                id.retainedCommandSequence.value <= anchorObservedHead.commandSequence)
            require(settledClients.add(id.clientSource.allocationId) &&
                settledMasters.add(id.masterSource.allocationId) &&
                settledRecordings.add(id.recordingOperationId) &&
                settledIntents.add(id.intentOperationId) &&
                settledDigests.add(id.stableIdentityDigest))
        }
        // Strict disjointness between active/unresolved and settled memberships.
        require(activeClients.none { it in settledClients } && activeMasters.none { it in settledMasters })
        if (pendingAppend != null) {
            require(activeEntriesBacking.size < LocalPhysicalDiscoveryIndexFormatV1.MAX_ACTIVE_ENTRIES)
            require(pendingAppend.masterAllocationId !in activeMasters && pendingAppend.masterAllocationId !in settledMasters &&
                pendingAppend.clientAllocationId !in activeClients && pendingAppend.clientAllocationId !in settledClients)
            val max = LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS - 1
            require(pendingAppend.masterVacantFrame != null || watermark.masterMaxGeneration < max)
            require(pendingAppend.clientVacantFrame != null || watermark.clientMaxGeneration < max)
            pendingAppend.partialClientSuccessor?.let { partial ->
                require(pendingAppend.clientVacantFrame == null && pendingAppend.clientSlot == 0)
                require((partial.masterTipRootDigest == watermark.masterTipRootDigest) ==
                    (pendingAppend.masterVacantFrame != null))
                require(partial.masterTipEntriesDigest != watermark.masterTipEntriesDigest)
                require(partial.clientTipRootDigest != watermark.clientTipRootDigest)
                require(partial.clientTipEntriesDigest != watermark.clientTipEntriesDigest)
            }
        }

        activeSetDigest = sha256(LocalPhysicalDiscoveryIndexCodecV1.encodeActiveList(activeEntriesBacking))
        recentSettledDigest = sha256(LocalPhysicalDiscoveryIndexCodecV1.encodeSettledList(recentSettledBacking))
        val encoded = LocalPhysicalDiscoveryIndexCodecV1.encode(this)
        require(encoded.size <= LocalPhysicalDiscoveryIndexFormatV1.MAX_INDEX_PLAINTEXT_BYTES)
        sealedRootDigest = sha256(encoded)
    }

    public fun sealedGenerationBitsetCopy(): ByteArray = sealedBitsetBacking.copyOf()

    public fun isGenerationSealed(generation: Int): Boolean =
        LocalPhysicalJournalFormatV2.isGenerationBitSet(sealedBitsetBacking, generation)

    public fun sealedCountInBucket(bucket: Int): Int =
        LocalPhysicalJournalFormatV2.sealedCountInBucket(sealedBitsetBacking, bucket)

    public fun unsealedGenerationsUpTo(maxGeneration: Int): List<Int> {
        require(maxGeneration in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS)
        val out = mutableListOf<Int>()
        for (gen in 0..maxGeneration) {
            if (!LocalPhysicalJournalFormatV2.isGenerationBitSet(sealedBitsetBacking, gen)) {
                out += gen
            }
        }
        return out
    }

    internal fun withTransition(
        indexGeneration: Long = this.indexGeneration,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark = this.watermark,
        anchorObservedHead: NativeHistoryRecordedHeadV2? = this.anchorObservedHead,
        anchorObservedStateRootDigest: PayloadDigest? = this.anchorObservedStateRootDigest,
        activeEntries: List<LocalPhysicalDiscoveryActiveEntry> = this.activeEntriesBacking,
        recentSettled: List<LocalPhysicalDiscoverySettledEntry> = this.recentSettledBacking,
        totalSettledCount: Long = this.totalSettledCount,
        sealedSettledGenerationWatermark: Int = this.sealedSettledGenerationWatermark,
        sealedSettledChainDigest: PayloadDigest = this.sealedSettledChainDigest,
        sealedGenerationBitset: ByteArray = this.sealedBitsetBacking,
        sealedBucketDigests: Map<Int, PayloadDigest> = this.sealedBucketsBacking,
        sealedAllocationRoot: PhysicalArchiveAllocationRoot? = this.sealedAllocationRoot,
        pendingAppend: LocalPhysicalDiscoveryPendingAppendV1? = this.pendingAppend,
    ): LocalPhysicalDiscoveryRootV1 = LocalPhysicalDiscoveryRootV1(
        formatVersion = formatVersion,
        indexGeneration = indexGeneration,
        scope = scope,
        installationId = installationId,
        installationGenesisDigest = installationGenesisDigest,
        authorityAssignmentId = authorityAssignmentId,
        authorityDeviceId = authorityDeviceId,
        authorityEpoch = authorityEpoch,
        foundingActorId = foundingActorId,
        masterCatalogue = masterCatalogue,
        clientCatalogue = clientCatalogue,
        watermark = watermark,
        anchorObservedHead = anchorObservedHead,
        anchorObservedStateRootDigest = anchorObservedStateRootDigest,
        activeEntries = activeEntries,
        recentSettled = recentSettled,
        totalSettledCount = totalSettledCount,
        sealedSettledGenerationWatermark = sealedSettledGenerationWatermark,
        sealedSettledChainDigest = sealedSettledChainDigest,
        sealedGenerationBitset = sealedGenerationBitset,
        sealedBucketDigests = sealedBucketDigests,
        sealedAllocationRoot = sealedAllocationRoot,
        pendingAppend = pendingAppend,
    )

    override fun equals(other: Any?): Boolean = other is LocalPhysicalDiscoveryRootV1 &&
        formatVersion == other.formatVersion &&
        indexGeneration == other.indexGeneration &&
        scope == other.scope &&
        installationId == other.installationId &&
        installationGenesisDigest == other.installationGenesisDigest &&
        authorityAssignmentId == other.authorityAssignmentId &&
        authorityDeviceId == other.authorityDeviceId &&
        authorityEpoch == other.authorityEpoch &&
        foundingActorId == other.foundingActorId &&
        masterCatalogue == other.masterCatalogue &&
        clientCatalogue == other.clientCatalogue &&
        watermark == other.watermark &&
        anchorObservedHead == other.anchorObservedHead &&
        anchorObservedStateRootDigest == other.anchorObservedStateRootDigest &&
        activeEntriesBacking == other.activeEntriesBacking &&
        recentSettledBacking == other.recentSettledBacking &&
        totalSettledCount == other.totalSettledCount &&
        sealedSettledGenerationWatermark == other.sealedSettledGenerationWatermark &&
        sealedSettledChainDigest == other.sealedSettledChainDigest &&
        sealedBitsetBacking.contentEquals(other.sealedBitsetBacking) &&
        sealedBucketsBacking == other.sealedBucketsBacking &&
        sealedAllocationRoot == other.sealedAllocationRoot &&
        pendingAppend == other.pendingAppend

    override fun hashCode(): Int = sealedRootDigest.hashCode()

    override fun toString(): String = "LocalPhysicalDiscoveryRootV1([REDACTED])"
}

/** Explicit refusal causes for missing, corrupt, or unmatched durable discovery index loads/writes. */
public enum class LocalPhysicalDiscoveryRefusalReason {
    MISSING_INDEX,
    MISSING_ROOT_PIN,
    CORRUPT_CIPHERTEXT,
    CORRUPT_FORMAT,
    PIN_MISMATCH,
    DUPLICATE_OR_GAP_PIN,
    OWNER_BINDING_MISMATCH,
    CATALOGUE_WATERMARK_MISMATCH,
    HISTORY_GENESIS_MISMATCH,
    HISTORY_CUT_ROLLBACK,
    HISTORY_HEAD_MISMATCH,
    SETTLED_ANCESTRY_UNPROVEN,
    DISJOINTNESS_VIOLATION,
    BOUND_EXCEEDED,
    UNKNOWN_NOT_SETTLEABLE,
    GENERATION_NOT_SEALABLE,
    IO_OR_LOCK_UNAVAILABLE,
}

/** Explicit sealed outcome of loading/verifying the persisted discovery root on cold reopen. */
public sealed interface LocalPhysicalDiscoveryIndexLoad {
    public class Loaded(public val root: LocalPhysicalDiscoveryRootV1) : LocalPhysicalDiscoveryIndexLoad
    /**
     * Slot AEAD, parity pin, owner binding, and catalogue watermark matched on cold reopen, but
     * positive settled entries and archive lookups remain withheld until the live native history
     * owner issues a verified [NativeOriginalSettledAncestryProof] on this exact current owner.
     */
    public class PendingAncestryVerification(
        public val indexGeneration: Long,
        public val sealedRootDigest: PayloadDigest,
    ) : LocalPhysicalDiscoveryIndexLoad
    public class Missing(public val reason: LocalPhysicalDiscoveryRefusalReason) : LocalPhysicalDiscoveryIndexLoad
    public class Corrupt(public val reason: LocalPhysicalDiscoveryRefusalReason) : LocalPhysicalDiscoveryIndexLoad
    public class Unmatched private constructor(
        public val reason: LocalPhysicalDiscoveryRefusalReason,
        internal val cleanupUncertain: Boolean,
    ) : LocalPhysicalDiscoveryIndexLoad {
        public constructor(reason: LocalPhysicalDiscoveryRefusalReason) : this(reason, false)

        internal companion object {
            fun uncertainClose(reason: LocalPhysicalDiscoveryRefusalReason): Unmatched =
                Unmatched(reason, cleanupUncertain = true)
        }
    }
}

/** Explicit sealed outcome of persisting a monotonic discovery root transition. */
public sealed interface LocalPhysicalDiscoveryPersistResult {
    public class Persisted(public val root: LocalPhysicalDiscoveryRootV1) : LocalPhysicalDiscoveryPersistResult
    public class Refused(public val reason: LocalPhysicalDiscoveryRefusalReason) : LocalPhysicalDiscoveryPersistResult
}

/** Explicit sealed outcome of an archive-before-root closed-generation seal commit. */
public sealed interface LocalPhysicalDiscoverySealResult {
    public class Sealed(
        public val root: LocalPhysicalDiscoveryRootV1,
        public val segment: LocalPhysicalDiscoveryArchiveSegmentV1,
        public val manifest: LocalPhysicalDiscoveryBucketManifestV2,
        public val supersededManifestDeleted: Boolean,
    ) : LocalPhysicalDiscoverySealResult
    public class Refused(public val reason: LocalPhysicalDiscoveryRefusalReason) : LocalPhysicalDiscoverySealResult
}

internal enum class LocalPhysicalDiscoverySlot(val tag: String) {
    EVEN("slot-even-a"),
    ODD("slot-odd-b");

    companion object {
        fun forGeneration(generation: Long): LocalPhysicalDiscoverySlot =
            if ((generation and 1L) == 0L) EVEN else ODD
    }
}

/** One monotonic head pin stored outside the mutable A/B index files (e.g., OS secret-store parity slot). */
internal data class LocalPhysicalDiscoveryPinnedHead(
    val generation: Long,
    val sealedRootDigest: PayloadDigest,
) {
    init { require(generation in 1L until Long.MAX_VALUE) }
}

/** Native exclusive-locked A/B preallocated slot file backing. */
internal interface LocalPhysicalDiscoverySlotFiles {
    val cipher: PhysicalSpoolCipher
    fun slotIdentity(slot: LocalPhysicalDiscoverySlot): LocalPhysicalSpoolNativeIdentity
    fun readSlot(slot: LocalPhysicalDiscoverySlot): ByteArray?
    fun writeAndForceSlot(slot: LocalPhysicalDiscoverySlot, bytes: ByteArray): Boolean
    fun close(): LocalPhysicalSpoolClose
}

/**
 * Monotonic native root commitment port defeating data-key AEAD ciphertext replay.
 *
 * Uses a namespace strictly disjoint from physical journal data keys (`pinNamespaceDigest` is
 * bound into every slot's AEAD AAD). Writes use two parity slots (generation & 1): [pinNext]
 * writes the successor parity slot BEFORE [deleteSuperseded] removes the predecessor parity slot,
 * so crash at any boundary leaves either {g} or consecutive {g, g+1}.
 */
internal interface LocalPhysicalDiscoveryRootPin {
    val pinNamespaceDigest: PayloadDigest
    fun readPins(): List<LocalPhysicalDiscoveryPinnedHead>?
    fun pinNext(generation: Long, sealedRootDigest: PayloadDigest): Boolean
    fun deleteSuperseded(generation: Long, sealedRootDigest: PayloadDigest): Boolean
}
