package com.ukkera.pos.sales.store

import com.ukkera.pos.database.NativeOriginalDomain
import com.ukkera.pos.database.NativeOriginalImportSettlementWitness
import com.ukkera.pos.database.NativeOriginalJournalProvenanceV1
import com.ukkera.pos.database.NativeOriginalSettledAncestryProof
import com.ukkera.pos.database.NativeOriginalSettledAncestryQuery
import com.ukkera.pos.database.NativeOriginalSettledAncestryVerification
import com.ukkera.pos.database.NativeOriginalSettlementStage
import com.ukkera.pos.database.NativeOriginalStableSettlementIdentity
import com.ukkera.pos.database.PhysicalArchiveAllocation
import com.ukkera.pos.database.PhysicalArchiveAllocationIndex
import com.ukkera.pos.database.PhysicalArchiveAllocationRoot
import com.ukkera.pos.database.PhysicalArchiveAllocationSide
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.coroutines.cancellation.CancellationException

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

/** Canonical binary encoder/decoder and domain-separated AAD builder for [LocalPhysicalDiscoveryRootV1]. */
internal object LocalPhysicalDiscoveryIndexCodecV1 {
    fun aad(
        master: LocalPhysicalCatalogueBinding,
        client: LocalPhysicalCatalogueBinding,
        slot: LocalPhysicalDiscoverySlot,
        native: LocalPhysicalSpoolNativeIdentity,
        pinNamespaceDigest: PayloadDigest,
    ): ByteArray = journalFrame(listOf(
        journalText(LocalPhysicalDiscoveryIndexFormatV1.PROFILE),
        journalOwnerBytes(master),
        journalOwnerBytes(client),
        journalText(slot.tag),
        journalNativeBytes(native),
        journalText(pinNamespaceDigest.value),
    ), LocalPhysicalJournalFormatV1.MAX_HEADER_BYTES)

    fun packSlot(cipher: PhysicalSpoolCipher, aad: ByteArray, plaintext: ByteArray): ByteArray {
        require(plaintext.size in 1..LocalPhysicalDiscoveryIndexFormatV1.MAX_INDEX_PLAINTEXT_BYTES)
        val envelope = cipher.seal(plaintext, aad)
        try {
            require(envelope.size in (PHYSICAL_SPOOL_ENVELOPE_BYTES + 1)..(LocalPhysicalDiscoveryIndexFormatV1.INDEX_SLOT_BYTES - 4))
            val out = ByteArray(LocalPhysicalDiscoveryIndexFormatV1.INDEX_SLOT_BYTES)
            journalPutInt(out, 0, envelope.size)
            envelope.copyInto(out, 4)
            return out
        } finally { envelope.fill(0) }
    }

    fun unpackSlot(cipher: PhysicalSpoolCipher, aad: ByteArray, slotBytes: ByteArray): ByteArray {
        require(slotBytes.size == LocalPhysicalDiscoveryIndexFormatV1.INDEX_SLOT_BYTES)
        val length = journalInt(slotBytes, 0)
        require(length in (PHYSICAL_SPOOL_ENVELOPE_BYTES + 1)..(LocalPhysicalDiscoveryIndexFormatV1.INDEX_SLOT_BYTES - 4))
        for (i in (4 + length) until slotBytes.size) require(slotBytes[i] == 0.toByte())
        val envelope = slotBytes.copyOfRange(4, 4 + length)
        return try { cipher.open(envelope, aad) } finally { envelope.fill(0) }
    }

    fun encode(root: LocalPhysicalDiscoveryRootV1): ByteArray = journalFrame(listOf(
        journalText(LocalPhysicalDiscoveryIndexFormatV1.PROFILE),
        journalText(root.formatVersion.toString()),
        journalText(root.indexGeneration.toString()),
        journalText(root.scope.organizationId.value),
        journalText(root.scope.companyId.value),
        journalText(root.scope.branchId.value),
        journalText(root.installationId.value),
        journalText(root.installationGenesisDigest.value),
        journalText(root.authorityAssignmentId.value),
        journalText(root.authorityDeviceId.value),
        journalText(root.authorityEpoch.value.toString()),
        journalText(root.foundingActorId.value),
        journalOwnerBytes(root.masterCatalogue),
        journalOwnerBytes(root.clientCatalogue),
        encodeWatermark(root.watermark),
        root.anchorObservedHead?.let(::encodeHead) ?: ByteArray(0),
        root.anchorObservedStateRootDigest?.let { journalText(it.value) } ?: ByteArray(0),
        encodeActiveList(root.activeEntries),
        encodeSettledList(root.recentSettled),
        journalText(root.totalSettledCount.toString()),
        journalText(root.sealedSettledGenerationWatermark.toString()),
        journalText(root.sealedSettledChainDigest.value),
        journalText(LocalPhysicalJournalFormatV2.hexEncodeBitset(root.sealedGenerationBitsetCopy())),
        encodeBucketDigests(root.sealedBucketDigests),
        root.sealedAllocationRoot?.let { allocationRoot ->
            journalFrame(listOf(journalText(allocationRoot.digest.value), journalText(allocationRoot.byteLength.toString())))
        } ?: ByteArray(0),
        root.pendingAppend?.let(::encodePendingAppend) ?: ByteArray(0),
    ), LocalPhysicalDiscoveryIndexFormatV1.MAX_INDEX_PLAINTEXT_BYTES)

    fun decode(bytes: ByteArray): LocalPhysicalDiscoveryRootV1 {
        require(bytes.size in 1..LocalPhysicalDiscoveryIndexFormatV1.MAX_INDEX_PLAINTEXT_BYTES)
        val fields = journalFields(bytes, 26, LocalPhysicalDiscoveryIndexFormatV1.MAX_INDEX_PLAINTEXT_BYTES)
        require(journalString(fields[0]) == LocalPhysicalDiscoveryIndexFormatV1.PROFILE)
        val formatVersion = journalNonnegativeInt(journalString(fields[1]))
        val indexGeneration = parsePositiveLong(journalString(fields[2]))
        val scope = BranchScope(DomainId(journalString(fields[3])), DomainId(journalString(fields[4])), DomainId(journalString(fields[5])))
        val installationId = DomainId(journalString(fields[6]))
        val genesis = PayloadDigest(journalString(fields[7]))
        val assignmentId = DomainId(journalString(fields[8]))
        val deviceId = DomainId(journalString(fields[9]))
        val epoch = Revision(parseNonnegativeLong(journalString(fields[10])))
        val foundingActorId = DomainId(journalString(fields[11]))
        val master = journalReadOwner(fields[12])
        val client = journalReadOwner(fields[13])
        val watermark = decodeWatermark(fields[14])
        val anchorHead = if (fields[15].isEmpty()) null else decodeHead(fields[15])
        val anchorStateRoot = if (fields[16].isEmpty()) null else PayloadDigest(journalString(fields[16]))
        val active = decodeActiveList(fields[17])
        val settled = decodeSettledList(fields[18])
        val totalSettled = parseNonnegativeLong(journalString(fields[19]))
        val sealedWatermark = parseSignedInt(journalString(fields[20]))
        val sealedChainDigest = PayloadDigest(journalString(fields[21]))
        val sealedBitset = LocalPhysicalJournalFormatV2.hexDecodeBitset(journalString(fields[22]))
        val sealedBuckets = decodeBucketDigests(fields[23])
        val allocationRoot = fields[24].takeIf { it.isNotEmpty() }?.let {
            val encoded = journalFields(it, 2)
            PhysicalArchiveAllocationRoot(PayloadDigest(journalString(encoded[0])), journalNonnegativeInt(journalString(encoded[1])))
        }
        val decoded = LocalPhysicalDiscoveryRootV1(
            formatVersion = formatVersion,
            indexGeneration = indexGeneration,
            scope = scope,
            installationId = installationId,
            installationGenesisDigest = genesis,
            authorityAssignmentId = assignmentId,
            authorityDeviceId = deviceId,
            authorityEpoch = epoch,
            foundingActorId = foundingActorId,
            masterCatalogue = master,
            clientCatalogue = client,
            watermark = watermark,
            anchorObservedHead = anchorHead,
            anchorObservedStateRootDigest = anchorStateRoot,
            activeEntries = active,
            recentSettled = settled,
            totalSettledCount = totalSettled,
            sealedSettledGenerationWatermark = sealedWatermark,
            sealedSettledChainDigest = sealedChainDigest,
            sealedGenerationBitset = sealedBitset,
            sealedBucketDigests = sealedBuckets,
            sealedAllocationRoot = allocationRoot,
            pendingAppend = fields[25].takeIf { it.isNotEmpty() }?.let(::decodePendingAppend),
        )
        // Strict canonical round-trip check.
        require(encode(decoded).contentEquals(bytes))
        return decoded
    }

    fun encodeActiveList(entries: List<LocalPhysicalDiscoveryActiveEntry>): ByteArray =
        encodeRawList(entries.map(::encodeActiveEntry))

    private fun encodePendingAppend(value: LocalPhysicalDiscoveryPendingAppendV1): ByteArray {
        val fields = mutableListOf(
            journalText(value.intentOperationId.value),
            journalText(value.requirementDigest.value),
            journalText(value.masterAllocationId.value),
            journalText(value.clientAllocationId.value),
            journalText(value.masterSlot.toString()),
            value.masterVacantFrame?.let { journalText(it.value) } ?: ByteArray(0),
            journalText(value.clientSlot.toString()),
            value.clientVacantFrame?.let { journalText(it.value) } ?: ByteArray(0),
            journalText(value.kind.name),
        )
        value.partialClientSuccessor?.let { partial ->
            fields += journalText(partial.masterTipRootDigest.value)
            fields += journalText(partial.masterTipEntriesDigest.value)
            fields += journalText(partial.clientTipRootDigest.value)
            fields += journalText(partial.clientTipEntriesDigest.value)
            fields += journalText(partial.clientSlot0VacantFrame.value)
        }
        return journalFrame(fields)
    }

    private fun decodePendingAppend(wire: ByteArray): LocalPhysicalDiscoveryPendingAppendV1 {
        require(wire.size >= 4)
        val count = journalInt(wire, 0)
        require(count == 9 || count == 14)
        val fields = journalFields(wire, count)
        val partial = if (count == 14) {
            LocalPhysicalDiscoveryPartialClientSuccessorV1(
                masterTipRootDigest = PayloadDigest(journalString(fields[9])),
                masterTipEntriesDigest = PayloadDigest(journalString(fields[10])),
                clientTipRootDigest = PayloadDigest(journalString(fields[11])),
                clientTipEntriesDigest = PayloadDigest(journalString(fields[12])),
                clientSlot0VacantFrame = PayloadDigest(journalString(fields[13])),
            )
        } else null
        return LocalPhysicalDiscoveryPendingAppendV1(
            intentOperationId = OperationId(journalString(fields[0])),
            requirementDigest = PayloadDigest(journalString(fields[1])),
            masterAllocationId = DomainId(journalString(fields[2])),
            clientAllocationId = DomainId(journalString(fields[3])),
            masterSlot = journalNonnegativeInt(journalString(fields[4])),
            masterVacantFrame = fields[5].takeIf { it.isNotEmpty() }?.let { PayloadDigest(journalString(it)) },
            clientSlot = journalNonnegativeInt(journalString(fields[6])),
            clientVacantFrame = fields[7].takeIf { it.isNotEmpty() }?.let { PayloadDigest(journalString(it)) },
            kind = LocalPhysicalDiscoveryAllocationKind.valueOf(journalString(fields[8])),
            partialClientSuccessor = partial,
        ).also { require(encodePendingAppend(it).contentEquals(wire)) }
    }

    fun encodeSettledList(entries: List<LocalPhysicalDiscoverySettledEntry>): ByteArray =
        encodeRawList(entries.map(::encodeSettledEntry))

    private fun encodeBucketDigests(buckets: Map<Int, PayloadDigest>): ByteArray =
        encodeRawList(buckets.entries.sortedBy { it.key }.map { (bucket, digest) ->
            journalFrame(listOf(
                journalText(bucket.toString()),
                journalText(digest.value),
            ))
        })

    private fun decodeBucketDigests(bytes: ByteArray): Map<Int, PayloadDigest> {
        val items = decodeRawList(bytes, LocalPhysicalJournalFormatV2.MAX_ARCHIVE_BUCKETS)
        val out = LinkedHashMap<Int, PayloadDigest>(items.size)
        var lastBucket = -1
        for (item in items) {
            val f = journalFields(item, 2)
            val bucket = journalNonnegativeInt(journalString(f[0]))
            require(bucket in 0 until LocalPhysicalJournalFormatV2.MAX_ARCHIVE_BUCKETS && bucket > lastBucket)
            lastBucket = bucket
            out[bucket] = PayloadDigest(journalString(f[1]))
        }
        return out
    }

    private fun encodeWatermark(value: LocalPhysicalDiscoveryCatalogueWatermark): ByteArray = journalFrame(listOf(
        journalText(value.masterMaxGeneration.toString()),
        journalText(value.masterTipRootDigest.value),
        journalText(value.clientMaxGeneration.toString()),
        journalText(value.clientTipRootDigest.value),
        journalText(value.masterTipEntriesDigest.value),
        journalText(value.clientTipEntriesDigest.value),
    ))

    private fun decodeWatermark(bytes: ByteArray): LocalPhysicalDiscoveryCatalogueWatermark {
        val f = journalFields(bytes, 6)
        return LocalPhysicalDiscoveryCatalogueWatermark(
            masterMaxGeneration = journalNonnegativeInt(journalString(f[0])),
            masterTipRootDigest = PayloadDigest(journalString(f[1])),
            clientMaxGeneration = journalNonnegativeInt(journalString(f[2])),
            clientTipRootDigest = PayloadDigest(journalString(f[3])),
            masterTipEntriesDigest = PayloadDigest(journalString(f[4])),
            clientTipEntriesDigest = PayloadDigest(journalString(f[5])),
        )
    }

    private fun encodeHead(head: NativeHistoryRecordedHeadV2): ByteArray = journalFrame(listOf(
        journalText(head.historySequence.toString()),
        journalText(head.historyDigest.value),
        journalText(head.installationGenesisDigest.value),
        journalText(head.commandEpoch.toString()),
        journalText(head.commandSequence.toString()),
        journalText(head.commandDigest.value),
        journalText(head.roleCommitment.value),
        journalText(head.recoveryCommitment.value),
    ))

    private fun decodeHead(bytes: ByteArray): NativeHistoryRecordedHeadV2 {
        val f = journalFields(bytes, 8)
        return NativeHistoryRecordedHeadV2(
            historySequence = parsePositiveLong(journalString(f[0])),
            historyDigest = PayloadDigest(journalString(f[1])),
            installationGenesisDigest = PayloadDigest(journalString(f[2])),
            commandEpoch = parseNonnegativeLong(journalString(f[3])),
            commandSequence = parseNonnegativeLong(journalString(f[4])),
            commandDigest = PayloadDigest(journalString(f[5])),
            roleCommitment = PayloadDigest(journalString(f[6])),
            recoveryCommitment = PayloadDigest(journalString(f[7])),
        )
    }

    private fun encodeActiveEntry(entry: LocalPhysicalDiscoveryActiveEntry): ByteArray = journalFrame(listOf(
        journalText(entry.clientAllocationId.value),
        journalText(entry.masterAllocationId.value),
        journalText(entry.masterGeneration.toString()),
        journalText(entry.clientGeneration.toString()),
        journalText(entry.masterSlotIndex.toString()),
        journalText(entry.clientSlotIndex.toString()),
        journalText(entry.requirementDigest.value),
        journalText(entry.state.name),
        journalText(entry.allocationKind.name),
    ))

    private fun decodeActiveList(bytes: ByteArray): List<LocalPhysicalDiscoveryActiveEntry> =
        decodeRawList(bytes, LocalPhysicalDiscoveryIndexFormatV1.MAX_ACTIVE_ENTRIES).map { item ->
            val f = journalFields(item, 9)
            LocalPhysicalDiscoveryActiveEntry(
                clientAllocationId = DomainId(journalString(f[0])),
                masterAllocationId = DomainId(journalString(f[1])),
                masterGeneration = journalNonnegativeInt(journalString(f[2])),
                clientGeneration = journalNonnegativeInt(journalString(f[3])),
                masterSlotIndex = journalNonnegativeInt(journalString(f[4])),
                clientSlotIndex = journalNonnegativeInt(journalString(f[5])),
                requirementDigest = PayloadDigest(journalString(f[6])),
                state = LocalPhysicalDiscoveryActiveState.valueOf(journalString(f[7])),
                allocationKind = LocalPhysicalDiscoveryAllocationKind.valueOf(journalString(f[8])),
            )
        }

    private fun encodeSource(source: NativeOriginalJournalProvenanceV1.Source): ByteArray = journalFrame(listOf(
        journalText(source.role.name),
        journalText(source.installationId.value),
        journalText(source.deviceId.value),
        journalText(source.catalogueId.value),
        journalText(source.keyId.value),
        journalText(source.allocationId.value),
        journalText(source.nativeSlotIndex.toString()),
        journalText(source.sourcePayloadDigest.value),
        journalText(source.headerDigest.value),
        journalText(source.allocationDigest.value),
        journalText(source.nativeIdentityDigest.value),
    ))

    private fun decodeSource(bytes: ByteArray): NativeOriginalJournalProvenanceV1.Source {
        val f = journalFields(bytes, 11)
        return NativeOriginalJournalProvenanceV1.Source(
            role = NativeOriginalJournalProvenanceV1.SourceRole.valueOf(journalString(f[0])),
            installationId = DomainId(journalString(f[1])),
            deviceId = DomainId(journalString(f[2])),
            catalogueId = DomainId(journalString(f[3])),
            keyId = DomainId(journalString(f[4])),
            allocationId = DomainId(journalString(f[5])),
            nativeSlotIndex = journalNonnegativeInt(journalString(f[6])),
            sourcePayloadDigest = PayloadDigest(journalString(f[7])),
            headerDigest = PayloadDigest(journalString(f[8])),
            allocationDigest = PayloadDigest(journalString(f[9])),
            nativeIdentityDigest = PayloadDigest(journalString(f[10])),
        )
    }

    private fun encodeSettledEntry(entry: LocalPhysicalDiscoverySettledEntry): ByteArray {
        val id = entry.identity
        return journalFrame(listOf(
            journalText(id.domain.name),
            journalText(id.scope.organizationId.value),
            journalText(id.scope.companyId.value),
            journalText(id.scope.branchId.value),
            journalText(id.installationId.value),
            journalText(id.installationGenesisDigest.value),
            journalText(id.authorityAssignmentId.value),
            journalText(id.authorityDeviceId.value),
            journalText(id.authorityEpoch.value.toString()),
            journalText(id.foundingActorId.value),
            journalText(id.intentOperationId.value),
            journalText(id.recordingOperationId.value),
            journalText(id.originalSemanticDigest.value),
            journalText(id.originalBodyDigest.value),
            journalText(id.certificateDigest.value),
            journalText(id.requirementDigest.value),
            encodeSource(id.masterSource),
            encodeSource(id.clientSource),
            journalText(id.originalRuntimeParent.sequence.value.toString()),
            journalText(id.originalRuntimeParent.frameHash.value),
            journalText(id.settledEventSequence.toString()),
            journalText(id.settledEventDigest.value),
            journalText(id.retainedJournalHash.value),
            journalText(id.retainedCommandSequence.value.toString()),
            journalText(id.stableIdentityDigest.value),
            journalText(entry.masterGeneration.toString()),
            journalText(entry.clientGeneration.toString()),
            journalText(entry.recordedAtIndexGeneration.toString()),
        ), LocalPhysicalDiscoveryIndexFormatV1.MAX_INDEX_PLAINTEXT_BYTES)
    }

    internal fun decodeSettledList(bytes: ByteArray): List<LocalPhysicalDiscoverySettledEntry> =
        decodeRawList(bytes, LocalPhysicalDiscoveryIndexFormatV1.MAX_RECENT_SETTLED_ENTRIES).map { item ->
            val f = journalFields(item, 28)
            val id = NativeOriginalStableSettlementIdentity(
                domain = NativeOriginalDomain.valueOf(journalString(f[0])),
                scope = BranchScope(DomainId(journalString(f[1])), DomainId(journalString(f[2])), DomainId(journalString(f[3]))),
                installationId = DomainId(journalString(f[4])),
                installationGenesisDigest = PayloadDigest(journalString(f[5])),
                authorityAssignmentId = DomainId(journalString(f[6])),
                authorityDeviceId = DomainId(journalString(f[7])),
                authorityEpoch = Revision(parseNonnegativeLong(journalString(f[8]))),
                foundingActorId = DomainId(journalString(f[9])),
                intentOperationId = OperationId(journalString(f[10])),
                recordingOperationId = OperationId(journalString(f[11])),
                originalSemanticDigest = PayloadDigest(journalString(f[12])),
                originalBodyDigest = PayloadDigest(journalString(f[13])),
                certificateDigest = PayloadDigest(journalString(f[14])),
                requirementDigest = PayloadDigest(journalString(f[15])),
                masterSource = decodeSource(f[16]),
                clientSource = decodeSource(f[17]),
                originalRuntimeParent = NativeOriginalJournalProvenanceV1.RuntimeParent(
                    JournalSequence(parsePositiveLong(journalString(f[18]))),
                    PayloadDigest(journalString(f[19])),
                ),
                settledEventSequence = parsePositiveLong(journalString(f[20])),
                settledEventDigest = PayloadDigest(journalString(f[21])),
                retainedJournalHash = PayloadDigest(journalString(f[22])),
                retainedCommandSequence = JournalSequence(parsePositiveLong(journalString(f[23]))),
            )
            require(id.stableIdentityDigest == PayloadDigest(journalString(f[24])))
            LocalPhysicalDiscoverySettledEntry(
                identity = id,
                masterGeneration = journalNonnegativeInt(journalString(f[25])),
                clientGeneration = journalNonnegativeInt(journalString(f[26])),
                recordedAtIndexGeneration = parsePositiveLong(journalString(f[27])),
            )
        }

    internal fun encodeRawList(items: List<ByteArray>): ByteArray {
        val total = 4L + items.sumOf { 4L + it.size }
        require(total <= LocalPhysicalDiscoveryIndexFormatV1.MAX_INDEX_PLAINTEXT_BYTES)
        val out = ByteArray(total.toInt())
        journalPutInt(out, 0, items.size)
        var offset = 4
        for (item in items) {
            journalPutInt(out, offset, item.size)
            item.copyInto(out, offset + 4)
            offset += 4 + item.size
        }
        return out
    }

    internal fun decodeRawList(bytes: ByteArray, maxItems: Int): List<ByteArray> {
        require(bytes.size >= 4)
        val count = journalInt(bytes, 0)
        require(count in 0..maxItems)
        var offset = 4
        val result = ArrayList<ByteArray>(count)
        repeat(count) {
            require(offset + 4 <= bytes.size)
            val size = journalInt(bytes, offset)
            require(size in 0..(bytes.size - offset - 4))
            result += bytes.copyOfRange(offset + 4, offset + 4 + size)
            offset += 4 + size
        }
        require(offset == bytes.size)
        return result
    }

    private fun parseNonnegativeLong(value: String): Long =
        value.toLong().also { require(it >= 0L && it.toString() == value) }

    private fun parsePositiveLong(value: String): Long =
        value.toLong().also { require(it > 0L && it.toString() == value) }

    private fun parseSignedInt(value: String): Int =
        value.toInt().also { require(it >= -1 && it.toString() == value) }
}

/**
 * Sole-writer durable discovery index & archive-before-root store for one paired cohost installation.
 *
 * Crash & rollback contract:
 * - Ordinary root transition:
 *   1. Write & force inactive A/B slot (`generation + 1`). Crash here leaves prior pin & slot intact.
 *   2. Pin `(generation + 1, digest)` in the disjoint monotonic parity root pin BEFORE removing `generation`.
 *      Crash here leaves consecutive pins `{g, g+1}`; cold reopen selects `g+1`, verifies its A/B slot
 *      hash & AEAD against `digest(g+1)`, and deletes `g` only after verification succeeds (never falling
 *      back to `g` if `g+1` is missing/corrupt!).
 *   3. Delete superseded parity pin `g`.
 * - Closed-generation archive-before-root transition ([sealClosedGeneration]):
 *   1. `CREATE_NEW` + force immutable Tier-2 archive segment (`archive-gGGGGGG-v2.enc`), idempotent
 *      ONLY if an orphan on disk verifies byte-for-byte identical under AEAD + AAD + canonical decode.
 *   2. `CREATE_NEW` + force next immutable Tier-2 bucket manifest (`bucket-bBBB-sSS-v2.enc`), never
 *      overwriting the predecessor manifest `s(SS-1)`.
 *   3. Write & force inactive A/B root + advance monotonic parity pin + delete superseded parity pin.
 *   4. ONLY AFTER step 3 commits durably: delete ONLY the superseded derived bucket manifest
 *      `s(SS-1)`. Never deletes any archive segment or original physical evidence file.
 *
 * Cold-reopen settled-ancestry gate:
 * Whenever a cold-reopened root contains settled entries, sealed archive generations, or a pinned
 * anchor head, it starts in [pendingAncestryVerification] (`lookupSettledImport`, `lookupArchivedSettled`,
 * and `verifiedRootOrNull()` return null/refused) until the live native history provider issues an
 * opaque [NativeOriginalSettledAncestryProof] bound to the exact same current owner lifetime.
 */
internal class LocalPhysicalDiscoveryIndexStore private constructor(
    private val files: LocalPhysicalDiscoverySlotFiles,
    private val rootPin: LocalPhysicalDiscoveryRootPin,
    private val archiveStore: LocalPhysicalDiscoveryArchiveStore?,
    initialRoot: LocalPhysicalDiscoveryRootV1,
    private val expectedOwnerToken: Any?,
    private val liveOwnerCheck: (() -> Boolean)?,
    initialPendingAncestry: Boolean,
    initialPendingWatermark: Boolean = false,
) {
    private var currentRoot: LocalPhysicalDiscoveryRootV1 = initialRoot
    private var closed = false
    private var uncertain = false
    private var closeResult: LocalPhysicalSpoolClose? = null
    private var pendingAncestryVerification: Boolean = initialPendingAncestry
    private var pendingWatermarkVerification: Boolean = initialPendingWatermark
    private var verifiedAncestryProof: NativeOriginalSettledAncestryProof? = null

    val root: LocalPhysicalDiscoveryRootV1 get() = currentRoot
    val isUncertain: Boolean get() = uncertain
    val needsAncestryVerification: Boolean get() = !closed && !uncertain && pendingAncestryVerification
    val needsWatermarkVerification: Boolean get() = !closed && !uncertain && pendingWatermarkVerification
    val ancestryProof: NativeOriginalSettledAncestryProof? get() = verifiedAncestryProof
    private var partialMasterWatermark: LocalPhysicalDiscoveryCatalogueWatermark? = null

    internal fun isVerifiedPartialMasterAppend(
        selected: LocalPhysicalDiscoveryRootV1,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
    ): Boolean = hasVerifiedAuthority() && currentRoot === selected && selected.pendingAppend != null &&
        partialMasterWatermark == watermark

    /**
     * The attached cold loan verified the allocated Master and either the Client's original vacancy
     * or (when [clientEmptySuccessorSlot0Frame] is provided) Client's provably empty successor
     * generation (`watermark.clientMaxGeneration + 1`). When rebasing an empty Client successor, the
     * old paired watermark stays untouched and an explicit durable partial cut is pinned until the
     * matching Client receipt lands.
     */
    internal fun retainRecoveredMasterAppend(
        before: LocalPhysicalDiscoveryRootV1,
        actual: LocalPhysicalDiscoveryCatalogueWatermark,
        clientEmptySuccessorSlot0Frame: PayloadDigest? = null,
    ): LocalPhysicalDiscoveryIndexLoad {
        val pending = checkNotNull(before.pendingAppend)
        val prior = before.watermark
        check(!closed && !uncertain && !pendingAncestryVerification && pendingWatermarkVerification &&
            currentRoot === before && actual != prior &&
            actual.masterMaxGeneration == prior.masterMaxGeneration + (if (pending.masterVacantFrame == null) 1 else 0) &&
            (actual.masterTipRootDigest == prior.masterTipRootDigest) == (pending.masterVacantFrame != null) &&
            actual.masterTipEntriesDigest != prior.masterTipEntriesDigest)
        val existingPartial = pending.partialClientSuccessor
        if (existingPartial != null) {
            check(clientEmptySuccessorSlot0Frame == null && actual == pending.observedPartialWatermark(prior))
            partialMasterWatermark = actual
            pendingWatermarkVerification = false
            return LocalPhysicalDiscoveryIndexLoad.Loaded(before)
        }
        if (clientEmptySuccessorSlot0Frame == null) {
            check(actual.clientMaxGeneration == prior.clientMaxGeneration &&
                actual.clientTipRootDigest == prior.clientTipRootDigest &&
                actual.clientTipEntriesDigest == prior.clientTipEntriesDigest)
            partialMasterWatermark = actual
            pendingWatermarkVerification = false
            return LocalPhysicalDiscoveryIndexLoad.Loaded(before)
        }
        check(pending.clientVacantFrame == null && pending.clientSlot == 0 &&
            actual.clientMaxGeneration == prior.clientMaxGeneration + 1 &&
            actual.clientTipRootDigest != prior.clientTipRootDigest &&
            actual.clientTipEntriesDigest != prior.clientTipEntriesDigest)
        val rebased = pending.withPartialClientSuccessor(
            LocalPhysicalDiscoveryPartialClientSuccessorV1(
                masterTipRootDigest = actual.masterTipRootDigest,
                masterTipEntriesDigest = actual.masterTipEntriesDigest,
                clientTipRootDigest = actual.clientTipRootDigest,
                clientTipEntriesDigest = actual.clientTipEntriesDigest,
                clientSlot0VacantFrame = clientEmptySuccessorSlot0Frame,
            ),
        )
        val next = before.withTransition(
            indexGeneration = before.indexGeneration + 1L,
            pendingAppend = rebased,
        )
        return when (val persisted = persistTransition(next)) {
            is LocalPhysicalDiscoveryPersistResult.Persisted -> {
                partialMasterWatermark = actual
                pendingWatermarkVerification = false
                LocalPhysicalDiscoveryIndexLoad.Loaded(persisted.root)
            }
            is LocalPhysicalDiscoveryPersistResult.Refused -> LocalPhysicalDiscoveryIndexLoad.Unmatched(persisted.reason)
        }
    }

    /**
     * Completes Phase-2 exact master+client catalogue watermark verification for a preflight-opened
     * store. Authority remains strictly withheld until BOTH live settled ancestry AND exact master
     * + client catalogue watermarks match; any drift marks the store uncertain and fails closed.
     */
    fun confirmCatalogueWatermark(
        currentWatermark: LocalPhysicalDiscoveryCatalogueWatermark,
    ): LocalPhysicalDiscoveryIndexLoad {
        if (closed || uncertain) {
            return LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        }
        if (currentRoot.watermark != currentWatermark) {
            uncertain = true
            verifiedAncestryProof = null
            return LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        pendingWatermarkVerification = false
        return if (pendingAncestryVerification) {
            LocalPhysicalDiscoveryIndexLoad.PendingAncestryVerification(
                currentRoot.indexGeneration, currentRoot.sealedRootDigest)
        } else {
            LocalPhysicalDiscoveryIndexLoad.Loaded(currentRoot)
        }
    }

    /** Used after the watched cold verifier closes both planned slot and journal observations. */
    internal fun finishRecoveredAppend(
        before: LocalPhysicalDiscoveryRootV1,
        actualWatermark: LocalPhysicalDiscoveryCatalogueWatermark,
        entry: LocalPhysicalDiscoveryActiveEntry?,
    ): LocalPhysicalDiscoveryIndexLoad {
        val pending = checkNotNull(before.pendingAppend)
        check(!closed && !uncertain && !pendingAncestryVerification && pendingWatermarkVerification &&
            currentRoot === before)
        val prior = before.watermark
        val partial = pending.partialClientSuccessor
        if (partial != null) {
            // Master already durably landed and Client's empty successor was pinned: recovery may
            // never clear pendingAppend with entry == null, and a landed pair must match the exact
            // pinned Master tip and Client successor root.
            check(entry != null &&
                actualWatermark.masterTipRootDigest == partial.masterTipRootDigest &&
                actualWatermark.masterTipEntriesDigest == partial.masterTipEntriesDigest &&
                actualWatermark.clientTipRootDigest == partial.clientTipRootDigest &&
                actualWatermark.clientTipEntriesDigest != partial.clientTipEntriesDigest)
        }
        // A watched read can find the Master successor fully installed and empty. Its
        // preceding catalogue and every journal slot were checked before this transition.
        val emptyMasterSuccessor = partial == null && pending.masterVacantFrame == null &&
            actualWatermark.masterMaxGeneration == prior.masterMaxGeneration + 1 &&
            actualWatermark.masterTipRootDigest != prior.masterTipRootDigest &&
            actualWatermark.masterTipEntriesDigest != prior.masterTipEntriesDigest &&
            actualWatermark.clientMaxGeneration == prior.clientMaxGeneration &&
            actualWatermark.clientTipRootDigest == prior.clientTipRootDigest &&
            actualWatermark.clientTipEntriesDigest == prior.clientTipEntriesDigest
        check(if (entry == null) actualWatermark == prior || emptyMasterSuccessor else
            pending.matches(entry, prior) &&
                actualWatermark.masterMaxGeneration == entry.masterGeneration &&
                actualWatermark.clientMaxGeneration == entry.clientGeneration &&
                (actualWatermark.masterTipRootDigest == before.watermark.masterTipRootDigest) ==
                    (pending.masterVacantFrame != null) &&
                (actualWatermark.clientTipRootDigest == before.watermark.clientTipRootDigest) ==
                    (pending.clientVacantFrame != null))
        val entries = if (entry == null) before.activeEntries else
            (before.activeEntries + entry).sortedBy { it.clientAllocationId.value }
        val next = before.withTransition(indexGeneration = before.indexGeneration + 1L, watermark = actualWatermark,
            activeEntries = entries, pendingAppend = null)
        return when (val persisted = persistTransition(next)) {
            is LocalPhysicalDiscoveryPersistResult.Persisted -> {
                pendingWatermarkVerification = false
                LocalPhysicalDiscoveryIndexLoad.Loaded(persisted.root)
            }
            is LocalPhysicalDiscoveryPersistResult.Refused -> LocalPhysicalDiscoveryIndexLoad.Unmatched(persisted.reason)
        }
    }

    fun verifiedRootOrNull(): LocalPhysicalDiscoveryRootV1? {
        if (!hasVerifiedAuthority()) return null
        return currentRoot
    }

    /** Plans which catalogue files can be deferred. Positive operational authority still
     * requires an exact watermark match after the active catalogues have been opened. */
    fun preflightSealedGenerationDescriptors(): Map<Int, LocalPhysicalDiscoverySealedGenerationDescriptor>? {
        if (!hasVerifiedAncestry()) return null
        val root = currentRoot
        if (root.sealedGenerationCount == 0) return emptyMap()
        val archive = archiveStore ?: return null
        val authority = AuthorityIdentity(root.authorityAssignmentId, root.authorityDeviceId, root.authorityEpoch)
        val descriptors = linkedMapOf<Int, LocalPhysicalDiscoverySealedGenerationDescriptor>()
        for ((bucket, digest) in root.sealedBucketDigests) {
            val (manifest, _) = archive.readAndVerifyBucketManifest(
                bucket = bucket,
                sealedCount = root.sealedCountInBucket(bucket),
                expectedManifestDigest = digest,
                expectedScope = root.scope,
                expectedInstallationId = root.installationId,
                expectedGenesisDigest = root.installationGenesisDigest,
                expectedAuthority = authority,
                expectedFoundingActorId = root.foundingActorId,
                expectedMaster = root.masterCatalogue,
                expectedClient = root.clientCatalogue,
            )
            for (descriptor in (manifest ?: return null).descriptors) {
                if (!root.isGenerationSealed(descriptor.generation) ||
                    descriptors.put(descriptor.generation, descriptor) != null) return null
            }
        }
        return descriptors.takeIf { it.size == root.sealedGenerationCount && hasVerifiedAncestry() && currentRoot === root }
    }

    /**
     * Exposes a canonical persisted positive IMPORT_SETTLED record from the hot Tier-1 window ONLY
     * when the store is open, certain, live-owner current, and (after cold reopen) backed by a
     * provider-issued [NativeOriginalSettledAncestryProof] on this exact owner lifetime.
     */
    fun lookupSettledImport(clientAllocationId: DomainId): LocalPhysicalDiscoverySettledEntry? {
        if (!hasVerifiedAuthority()) return null
        return currentRoot.recentSettled.singleOrNull { it.identity.clientSource.allocationId == clientAllocationId }
    }

    /**
     * O(1) point-rehydration lookup inside a sealed Tier-2 generation: reads ONLY the single
     * root-pinned bucket manifest and the single descriptor-pinned archive segment. Never bypasses
     * the monotonic parity pin or live settled-ancestry proof gate.
     */
    fun lookupArchivedSettled(
        generation: Int,
        clientAllocationId: DomainId,
    ): LocalPhysicalDiscoveryArchiveLookupResult {
        if (!hasVerifiedAuthority()) {
            return LocalPhysicalDiscoveryArchiveLookupResult.Unmatched(
                if (pendingAncestryVerification) LocalPhysicalDiscoveryRefusalReason.SETTLED_ANCESTRY_UNPROVEN
                else LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE,
            )
        }
        val archive = archiveStore
            ?: return LocalPhysicalDiscoveryArchiveLookupResult.Missing(LocalPhysicalDiscoveryRefusalReason.MISSING_INDEX)
        return LocalPhysicalDiscoveryGenerationSealer.lookupArchivedSettled(
            verifiedRoot = currentRoot,
            archive = archive,
            generation = generation,
            clientAllocationId = clientAllocationId,
        )
    }

    fun lookupActive(clientAllocationId: DomainId): LocalPhysicalDiscoveryActiveEntry? {
        if (!hasVerifiedAuthority()) return null
        return currentRoot.activeEntries.singleOrNull { it.clientAllocationId == clientAllocationId }
    }

    /** Only an active exact-cut reader may use a sealed allocation point. */
    suspend fun lookupSealedAllocation(
        root: LocalPhysicalDiscoveryRootV1,
        side: PhysicalArchiveAllocationSide,
        id: DomainId,
    ): PhysicalArchiveAllocation? {
        check(hasVerifiedAuthority() && currentRoot === root)
        val allocationRoot = checkNotNull(root.sealedAllocationRoot)
        val archive = checkNotNull(archiveStore)
        check(archive.supportsAllocationNodes)
        val selected = PhysicalArchiveAllocationIndex.find(allocationRoot, archive.allocationNodes(root), side, id)
        check(hasVerifiedAuthority() && currentRoot === root)
        selected?.let { check(root.isGenerationSealed(it.generation)) }
        return selected
    }

    class SealedAllocationAbsence private constructor(
        private val index: LocalPhysicalDiscoveryIndexStore,
        private val root: LocalPhysicalDiscoveryRootV1,
        private val catalogue: LocalPhysicalAllocationCatalogue,
        private val id: DomainId,
    ) {
        fun requireCurrent(catalogue: LocalPhysicalAllocationCatalogue, id: DomainId) {
            check(this.catalogue === catalogue && this.id == id && index.verifiedRootOrNull() === root)
        }

        fun afterReservation(reserved: LocalPhysicalDiscoveryRootV1): SealedAllocationAbsence {
            val pending = checkNotNull(reserved.pendingAppend)
            val reservedId = when (catalogue.binding) {
                reserved.masterCatalogue -> pending.masterAllocationId
                reserved.clientCatalogue -> pending.clientAllocationId
                else -> error("physical.discovery.catalogue_owner")
            }
            check(index.verifiedRootOrNull() === reserved && id == reservedId &&
                reserved.sealedAllocationRoot == root.sealedAllocationRoot && reserved.watermark == root.watermark &&
                (reserved === root || reserved.indexGeneration == root.indexGeneration + 1L))
            return SealedAllocationAbsence(index, reserved, catalogue, id)
        }

        companion object {
            suspend fun prove(
                index: LocalPhysicalDiscoveryIndexStore,
                root: LocalPhysicalDiscoveryRootV1,
                catalogue: LocalPhysicalAllocationCatalogue,
                id: DomainId,
            ): SealedAllocationAbsence? {
                val side = when (catalogue.binding) {
                    root.masterCatalogue -> PhysicalArchiveAllocationSide.MASTER
                    root.clientCatalogue -> PhysicalArchiveAllocationSide.CLIENT
                    else -> error("physical.discovery.catalogue_owner")
                }
                if (index.lookupSealedAllocation(root, side, id) != null) return null
                return SealedAllocationAbsence(index, root, catalogue, id)
            }
        }
    }

    /** Builds the bounded query for the live native history provider on cold reopen. */
    fun buildAncestryQuery(): NativeOriginalSettledAncestryQuery? {
        if (closed || uncertain || !pendingAncestryVerification) return null
        val r = currentRoot
        val anchor = r.anchorObservedHead ?: return null
        val anchorRoot = r.anchorObservedStateRootDigest ?: return null
        return try {
            NativeOriginalSettledAncestryQuery(
                scope = r.scope,
                installationId = r.installationId,
                installationGenesisDigest = r.installationGenesisDigest,
                authorityAssignmentId = r.authorityAssignmentId,
                authorityDeviceId = r.authorityDeviceId,
                authorityEpoch = r.authorityEpoch,
                foundingActorId = r.foundingActorId,
                anchorObservedHead = anchor,
                anchorObservedStateRootDigest = anchorRoot,
                settledIdentities = r.recentSettled.map { it.identity },
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * Applies the opaque provider-issued [NativeOriginalSettledAncestryVerification] at the exact
     * same current owner lifetime. Refuses any missing, mismatched, rolled-back, wrong-advanced-head,
     * or foreign-owner proof without ever exposing persisted settled entries or archive authority.
     */
    fun applyAncestryVerification(
        verification: NativeOriginalSettledAncestryVerification,
        ownerToken: Any,
    ): LocalPhysicalDiscoveryIndexLoad {
        if (closed || uncertain || !pendingAncestryVerification) {
            return LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        }
        if (expectedOwnerToken != null && expectedOwnerToken !== ownerToken) {
            uncertain = true
            verifiedAncestryProof = null
            return LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.OWNER_BINDING_MISMATCH)
        }
        when (verification) {
            is NativeOriginalSettledAncestryVerification.Refused -> {
                uncertain = true
                verifiedAncestryProof = null
                return LocalPhysicalDiscoveryIndexLoad.Unmatched(mapAncestryRefusal(verification.reason))
            }
            is NativeOriginalSettledAncestryVerification.Verified -> {
                val proof = verification.proof
                val r = currentRoot
                val expectedIdentitiesDigest = NativeOriginalSettledAncestryQuery.settledIdentitiesDigest(
                    r.recentSettled.map { it.identity })
                if (!proof.belongsToCurrentOwner(ownerToken) ||
                    proof.scope != r.scope ||
                    proof.installationId != r.installationId ||
                    proof.installationGenesisDigest != r.installationGenesisDigest ||
                    proof.authorityAssignmentId != r.authorityAssignmentId ||
                    proof.authorityDeviceId != r.authorityDeviceId ||
                    proof.authorityEpoch != r.authorityEpoch ||
                    proof.foundingActorId != r.foundingActorId ||
                    proof.verifiedAnchorHead != r.anchorObservedHead ||
                    proof.verifiedAnchorStateRootDigest != r.anchorObservedStateRootDigest ||
                    proof.verifiedIdentitiesDigest != expectedIdentitiesDigest ||
                    proof.verifiedIdentityDigests.size != r.recentSettled.size) {
                    uncertain = true
                    verifiedAncestryProof = null
                    return LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.SETTLED_ANCESTRY_UNPROVEN)
                }
                verifiedAncestryProof = proof
                pendingAncestryVerification = false
                return LocalPhysicalDiscoveryIndexLoad.Loaded(r)
            }
        }
    }

    /**
     * Authoritative pre-publication / pre-capture active registration across all domains.
     * Enforces monotonic state transitions (`ALLOCATED_PRE_START -> PENDING_IMPORT -> UNKNOWN_UNRESOLVED`),
     * immutable `allocationKind`, strict disjointness, and bounded capacity.
     */
    internal fun reserveAppend(
        entry: LocalPhysicalDiscoveryPendingAppendV1,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
    ): LocalPhysicalDiscoveryPersistResult {
        if (!hasVerifiedAuthority() || closed || uncertain) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        }
        val prev = currentRoot
        if (prev.watermark != watermark || (prev.pendingAppend != null && prev.pendingAppend != entry)) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        if (prev.pendingAppend == entry) return LocalPhysicalDiscoveryPersistResult.Persisted(prev)
        if (entry.partialClientSuccessor != null) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        if (prev.activeEntries.size >= LocalPhysicalDiscoveryIndexFormatV1.MAX_ACTIVE_ENTRIES) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
        }
        val reserved = try {
            prev.withTransition(indexGeneration = prev.indexGeneration + 1L, pendingAppend = entry)
        } catch (_: IllegalArgumentException) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
        }
        return persistTransition(reserved)
    }

    fun recordActiveAllocation(
        entry: LocalPhysicalDiscoveryActiveEntry,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
    ): LocalPhysicalDiscoveryPersistResult = recordActiveAllocation(entry, watermark, null)

    internal fun recordActiveAllocation(
        entry: LocalPhysicalDiscoveryActiveEntry,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
        precedingWatermark: LocalPhysicalDiscoveryCatalogueWatermark?,
        reservedAppend: LocalPhysicalDiscoveryPendingAppendV1? = null,
    ): LocalPhysicalDiscoveryPersistResult {
        if (closed || uncertain) return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        if (pendingWatermarkVerification) return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        if (pendingAncestryVerification) return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.SETTLED_ANCESTRY_UNPROVEN)
        val prev = currentRoot
        if (prev.pendingAppend != reservedAppend ||
            (reservedAppend != null && !reservedAppend.matches(entry, prev.watermark))) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        reservedAppend?.partialClientSuccessor?.let { partial ->
            if (watermark.masterMaxGeneration != entry.masterGeneration ||
                watermark.masterTipRootDigest != partial.masterTipRootDigest ||
                watermark.masterTipEntriesDigest != partial.masterTipEntriesDigest ||
                watermark.clientMaxGeneration != entry.clientGeneration ||
                watermark.clientTipRootDigest != partial.clientTipRootDigest ||
                watermark.clientTipEntriesDigest == partial.clientTipEntriesDigest) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
            }
        }
        if (precedingWatermark != null && (prev.watermark != precedingWatermark ||
                (entry.state != LocalPhysicalDiscoveryActiveState.ALLOCATED_PRE_START && watermark != precedingWatermark))) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        if (watermark.masterMaxGeneration < prev.watermark.masterMaxGeneration ||
            watermark.clientMaxGeneration < prev.watermark.clientMaxGeneration) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        if (prev.recentSettled.any {
                it.identity.clientSource.allocationId == entry.clientAllocationId ||
                    it.identity.masterSource.allocationId == entry.masterAllocationId
            }) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
        }
        if ((prev.isGenerationSealed(entry.clientGeneration) || prev.isGenerationSealed(entry.masterGeneration)) &&
            entry.allocationKind.sealableWhenImportSettled &&
            entry.state != LocalPhysicalDiscoveryActiveState.UNKNOWN_UNRESOLVED) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
        }
        val existing = prev.activeEntries.singleOrNull { it.clientAllocationId == entry.clientAllocationId }
        if (existing != null) {
            return if (existing == entry && prev.watermark == watermark) LocalPhysicalDiscoveryPersistResult.Persisted(prev)
            else if (existing.masterAllocationId != entry.masterAllocationId ||
                existing.requirementDigest != entry.requirementDigest ||
                existing.masterGeneration != entry.masterGeneration ||
                existing.clientGeneration != entry.clientGeneration ||
                existing.masterSlotIndex != entry.masterSlotIndex ||
                existing.clientSlotIndex != entry.clientSlotIndex ||
                existing.allocationKind != entry.allocationKind) {
                LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
            } else {
                // Monotonic progression only: ALLOCATED_PRE_START -> PENDING_IMPORT -> UNKNOWN_UNRESOLVED.
                if (!existing.state.canAdvanceTo(entry.state)) {
                    return LocalPhysicalDiscoveryPersistResult.Refused(
                        if (existing.state == LocalPhysicalDiscoveryActiveState.UNKNOWN_UNRESOLVED)
                            LocalPhysicalDiscoveryRefusalReason.UNKNOWN_NOT_SETTLEABLE
                        else LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION,
                    )
                }
                val nextActive = (prev.activeEntries.filterNot { it.clientAllocationId == entry.clientAllocationId } + entry)
                    .sortedBy { it.clientAllocationId.value }
                val candidate = try {
                    prev.withTransition(
                        indexGeneration = prev.indexGeneration + 1L,
                        watermark = watermark,
                        activeEntries = nextActive,
                    )
                } catch (_: IllegalArgumentException) {
                    return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
                }
                persistTransition(candidate)
            }
        }
        if (prev.activeEntries.any { it.masterAllocationId == entry.masterAllocationId }) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
        }
        if (prev.activeEntries.size >= LocalPhysicalDiscoveryIndexFormatV1.MAX_ACTIVE_ENTRIES) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
        }
        val nextActive = (prev.activeEntries + entry).sortedBy { it.clientAllocationId.value }
        val candidate = try {
            prev.withTransition(
                indexGeneration = prev.indexGeneration + 1L,
                watermark = watermark,
                activeEntries = nextActive,
                pendingAppend = null,
            )
        } catch (_: IllegalArgumentException) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
        }
        return persistTransition(candidate).also {
            if (it is LocalPhysicalDiscoveryPersistResult.Persisted) partialMasterWatermark = null
        }
    }

    /**
     * Persists a positive IMPORT_SETTLED record from an opaque root-authenticated witness.
     * Moves the exact retail-payment allocation out of [activeEntries] (refusing UNKNOWN_UNRESOLVED
     * and non-retail-payment kinds) into [recentSettled] with monotonic anti-rollback cut advancement.
     */
    fun recordImportSettled(
        witness: NativeOriginalImportSettlementWitness,
        masterGeneration: Int,
        clientGeneration: Int,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
    ): LocalPhysicalDiscoveryPersistResult = recordImportSettled(witness, masterGeneration, clientGeneration, watermark,
        requireActiveAtCurrentWatermark = false)

    internal fun recordImportSettled(
        witness: NativeOriginalImportSettlementWitness,
        masterGeneration: Int,
        clientGeneration: Int,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
        requireActiveAtCurrentWatermark: Boolean,
    ): LocalPhysicalDiscoveryPersistResult {
        if (closed || uncertain) return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        if (pendingWatermarkVerification) return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        if (pendingAncestryVerification) return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.SETTLED_ANCESTRY_UNPROVEN)
        val prev = currentRoot
        if (prev.pendingAppend != null || (requireActiveAtCurrentWatermark && prev.watermark != watermark)) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        val stable = witness.stableIdentity
        if (witness.stage != NativeOriginalSettlementStage.IMPORT_SETTLED ||
            !NativeOriginalStableSettlementIdentity.supportsDomain(stable.domain) ||
            stable.scope != prev.scope ||
            stable.installationId != prev.installationId ||
            stable.installationGenesisDigest != prev.installationGenesisDigest ||
            stable.authorityAssignmentId != prev.authorityAssignmentId ||
            stable.authorityDeviceId != prev.authorityDeviceId ||
            stable.authorityEpoch != prev.authorityEpoch ||
            stable.foundingActorId != prev.foundingActorId ||
            stable.masterSource.catalogueId != prev.masterCatalogue.catalogueId ||
            stable.masterSource.keyId != prev.masterCatalogue.keyId ||
            stable.clientSource.catalogueId != prev.clientCatalogue.catalogueId ||
            stable.clientSource.keyId != prev.clientCatalogue.keyId) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.OWNER_BINDING_MISMATCH)
        }
        if (watermark.masterMaxGeneration < prev.watermark.masterMaxGeneration ||
            watermark.clientMaxGeneration < prev.watermark.clientMaxGeneration ||
            masterGeneration > watermark.masterMaxGeneration ||
            clientGeneration > watermark.clientMaxGeneration) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        if (prev.isGenerationSealed(clientGeneration)) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
        }
        val observedHead = witness.observedCutHead
        val observedRoot = witness.observedCutStateRootDigest
        if (observedHead.installationGenesisDigest != prev.installationGenesisDigest) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.HISTORY_GENESIS_MISMATCH)
        }
        prev.anchorObservedHead?.let { priorAnchor ->
            if (observedHead.historySequence < priorAnchor.historySequence) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.HISTORY_CUT_ROLLBACK)
            }
            if (observedHead.historySequence == priorAnchor.historySequence &&
                (observedHead != priorAnchor || observedRoot != prev.anchorObservedStateRootDigest)) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.HISTORY_HEAD_MISMATCH)
            }
        }
        val clientId = stable.clientSource.allocationId
        val masterId = stable.masterSource.allocationId
        val activeMatch = prev.activeEntries.singleOrNull { it.clientAllocationId == clientId }
        if (activeMatch != null) {
            if (activeMatch.state == LocalPhysicalDiscoveryActiveState.UNKNOWN_UNRESOLVED ||
                !activeMatch.allocationKind.sealableWhenImportSettled) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.UNKNOWN_NOT_SETTLEABLE)
            }
            if (!activeMatch.allocationKind.matchesSettledDomain(stable.domain) ||
                activeMatch.masterAllocationId != masterId ||
                activeMatch.requirementDigest != stable.requirementDigest ||
                activeMatch.masterGeneration != masterGeneration ||
                activeMatch.clientGeneration != clientGeneration ||
                activeMatch.masterSlotIndex != stable.masterSource.nativeSlotIndex ||
                activeMatch.clientSlotIndex != stable.clientSource.nativeSlotIndex) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
            }
        }
        val existingSettled = prev.recentSettled.singleOrNull { it.identity.clientSource.allocationId == clientId }
        if (existingSettled != null) {
            return if (existingSettled.identity == stable &&
                existingSettled.stableIdentityDigest == stable.stableIdentityDigest &&
                existingSettled.masterGeneration == masterGeneration &&
                existingSettled.clientGeneration == clientGeneration) {
                if (prev.anchorObservedHead == observedHead && prev.anchorObservedStateRootDigest == observedRoot &&
                    prev.watermark == watermark) {
                    LocalPhysicalDiscoveryPersistResult.Persisted(prev)
                } else {
                    val candidate = try {
                        prev.withTransition(
                            indexGeneration = prev.indexGeneration + 1L,
                            watermark = watermark,
                            anchorObservedHead = observedHead,
                            anchorObservedStateRootDigest = observedRoot,
                        )
                    } catch (_: IllegalArgumentException) {
                        return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
                    }
                    persistTransition(candidate)
                }
            } else {
                LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
            }
        }
        if (requireActiveAtCurrentWatermark && activeMatch == null) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
        }
        if (prev.recentSettled.any {
                it.identity.masterSource.allocationId == masterId ||
                    it.identity.recordingOperationId == stable.recordingOperationId ||
                    it.identity.intentOperationId == stable.intentOperationId ||
                    it.stableIdentityDigest == stable.stableIdentityDigest
            }) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
        }
        if (prev.recentSettled.size >= LocalPhysicalDiscoveryIndexFormatV1.MAX_RECENT_SETTLED_ENTRIES) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
        }
        val nextGen = prev.indexGeneration + 1L
        val settledEntry = LocalPhysicalDiscoverySettledEntry(
            identity = stable,
            masterGeneration = masterGeneration,
            clientGeneration = clientGeneration,
            recordedAtIndexGeneration = nextGen,
        )
        val nextActive = prev.activeEntries.filterNot { it.clientAllocationId == clientId }
        val nextSettled = (prev.recentSettled + settledEntry).sortedBy { it.identity.clientSource.allocationId.value }
        val candidate = try {
            prev.withTransition(
                indexGeneration = nextGen,
                watermark = watermark,
                anchorObservedHead = observedHead,
                anchorObservedStateRootDigest = observedRoot,
                activeEntries = nextActive,
                recentSettled = nextSettled,
                totalSettledCount = prev.totalSettledCount + 1L,
            )
        } catch (_: IllegalArgumentException) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
        }
        return persistTransition(candidate)
    }

    /**
     * Genuine archive-before-root commit primitive for one closed catalogue generation [generation].
     *
     * Requires BOTH master and client writers to have closed [generation] (strictly below current
     * watermark max generations), exact 128-slot master & client accounting (`settled + retained
     * unsealable active == 128`), and zero sealable `ALLOCATED_PRE_START` / `PENDING_IMPORT`
     * entries remaining in [generation].
     *
     * Commit order:
     * 1. Write & force immutable Tier-2 archive segment (`CREATE_NEW`, authenticated-idempotent on orphan).
     * 2. Write & force next immutable Tier-2 bucket manifest (`s(prevCount + 1)`).
     * 3. Write & force inactive Tier-1 A/B root + monotonic parity `pinNext` + `deleteSuperseded`.
     * 4. ONLY AFTER step 3 succeeds durably: delete ONLY the superseded derived bucket manifest
     *    `s(prevCount)`. Original physical files and archive segments are NEVER deleted.
     */
    suspend fun sealClosedGeneration(
        generation: Int,
        masterGenerationRootDigest: PayloadDigest,
        clientGenerationRootDigest: PayloadDigest,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
    ): LocalPhysicalDiscoverySealResult {
        if (generation !in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.GENERATION_NOT_SEALABLE)
        }
        if (closed || uncertain) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        }
        if (pendingAncestryVerification) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.SETTLED_ANCESTRY_UNPROVEN)
        }
        if (!hasVerifiedAuthority()) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.OWNER_BINDING_MISMATCH)
        }
        val archive = archiveStore
            ?: return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        val previous = currentRoot
        if (previous.pendingAppend != null) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        val advance = if (archive.supportsAllocationNodes && !previous.isGenerationSealed(generation) &&
            (previous.sealedAllocationRoot != null || previous.sealedGenerationCount == 0)) {
            val allocations = previous.recentSettled.filter { it.masterGeneration == generation && it.clientGeneration == generation }
                .map {
                    val identity = it.identity
                    PhysicalArchiveAllocation(
                        identity.masterSource.allocationId, identity.masterSource.nativeSlotIndex,
                        identity.clientSource.allocationId, identity.clientSource.nativeSlotIndex, generation, identity.requirementDigest,
                    )
                }
            if (allocations.isEmpty()) return LocalPhysicalDiscoverySealResult.Refused(
                LocalPhysicalDiscoveryRefusalReason.GENERATION_NOT_SEALABLE)
            try {
                PhysicalArchiveAllocationIndex.appendClosedGeneration(
                    previous.sealedAllocationRoot ?: PhysicalArchiveAllocationRoot.EMPTY, archive.allocationNodes(previous),
                    generation, allocations,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                uncertain = true
                return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT)
            }
        } else null
        check(currentRoot === previous)
        return LocalPhysicalDiscoveryGenerationSealer.sealWithAllocationRoot(
            currentRoot = previous,
            archive = archive,
            generation = generation,
            masterGenerationRootDigest = masterGenerationRootDigest,
            clientGenerationRootDigest = clientGenerationRootDigest,
            watermark = watermark,
            onCorruptOrMismatch = { uncertain = true },
            nextAllocationRoot = advance?.root ?: previous.sealedAllocationRoot,
            persistRoot = { next ->
                val forced = if (advance == null) true else try {
                    archive.forceAllocationNodes(previous, advance)
                } catch (_: Exception) {
                    false
                }
                if (forced && currentRoot === previous && hasVerifiedAuthority()) persistTransition(next)
                else LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            },
        )
    }

    private fun hasVerifiedAuthority(): Boolean = !pendingWatermarkVerification && hasVerifiedAncestry()

    private fun hasVerifiedAncestry(): Boolean {
        if (closed || uncertain || pendingAncestryVerification) return false
        if (!liveOwnerStillCurrent()) return false
        val proof = verifiedAncestryProof
        if (proof != null) {
            val expected = expectedOwnerToken ?: return false
            if (!proof.belongsToCurrentOwner(expected)) return false
        }
        return true
    }

    private fun liveOwnerStillCurrent(): Boolean = liveOwnerCheck?.invoke() != false

    private fun persistTransition(next: LocalPhysicalDiscoveryRootV1): LocalPhysicalDiscoveryPersistResult {
        val prev = currentRoot
        val nextSlot = LocalPhysicalDiscoverySlot.forGeneration(next.indexGeneration)
        val aad = LocalPhysicalDiscoveryIndexCodecV1.aad(
            next.masterCatalogue, next.clientCatalogue, nextSlot, files.slotIdentity(nextSlot), rootPin.pinNamespaceDigest)
        val plaintext = LocalPhysicalDiscoveryIndexCodecV1.encode(next)
        val packed = try {
            LocalPhysicalDiscoveryIndexCodecV1.packSlot(files.cipher, aad, plaintext)
        } catch (_: Exception) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
        } finally { plaintext.fill(0) }
        try {
            // Step 1: write & force inactive A/B slot BEFORE updating monotonic parity root pin.
            if (!files.writeAndForceSlot(nextSlot, packed)) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            // Step 2: write successor parity pin BEFORE removing predecessor parity pin.
            if (!rootPin.pinNext(next.indexGeneration, next.sealedRootDigest)) {
                uncertain = true
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            // Step 3: remove superseded parity pin (crash before here leaves consecutive {g, g+1} recoverable).
            if (!rootPin.deleteSuperseded(prev.indexGeneration, prev.sealedRootDigest)) {
                uncertain = true
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            currentRoot = next
            return LocalPhysicalDiscoveryPersistResult.Persisted(next)
        } finally { packed.fill(0) }
    }

    fun close(): LocalPhysicalSpoolClose {
        closeResult?.let { return it }
        closed = true
        val result = try { files.close() } catch (_: Exception) { LocalPhysicalSpoolClose.HELD }
        verifiedAncestryProof = null
        if (result != LocalPhysicalSpoolClose.CLOSED) uncertain = true
        return result.also { closeResult = it }
    }

    private fun mapAncestryRefusal(reason: NativeOriginalSettledAncestryVerification.Reason): LocalPhysicalDiscoveryRefusalReason =
        when (reason) {
            NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE ->
                LocalPhysicalDiscoveryRefusalReason.OWNER_BINDING_MISMATCH
            NativeOriginalSettledAncestryVerification.Reason.GENESIS_OR_OWNER_MISMATCH ->
                LocalPhysicalDiscoveryRefusalReason.HISTORY_GENESIS_MISMATCH
            NativeOriginalSettledAncestryVerification.Reason.HISTORY_CUT_ROLLBACK ->
                LocalPhysicalDiscoveryRefusalReason.HISTORY_CUT_ROLLBACK
            NativeOriginalSettledAncestryVerification.Reason.ANCHOR_HEAD_OR_ROOT_MISMATCH ->
                LocalPhysicalDiscoveryRefusalReason.HISTORY_HEAD_MISMATCH
            NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN ->
                LocalPhysicalDiscoveryRefusalReason.SETTLED_ANCESTRY_UNPROVEN
            NativeOriginalSettledAncestryVerification.Reason.CAPACITY_OR_FORMAT_REJECTED ->
                LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT
        }

    companion object {
        fun createInitial(
            files: LocalPhysicalDiscoverySlotFiles,
            rootPin: LocalPhysicalDiscoveryRootPin,
            scope: BranchScope,
            installationId: DomainId,
            installationGenesisDigest: PayloadDigest,
            authority: AuthorityIdentity,
            foundingActorId: DomainId,
            masterCatalogue: LocalPhysicalCatalogueBinding,
            clientCatalogue: LocalPhysicalCatalogueBinding,
            watermark: LocalPhysicalDiscoveryCatalogueWatermark,
            expectedOwnerToken: Any? = null,
            liveOwnerCheck: (() -> Boolean)? = null,
            archiveStore: LocalPhysicalDiscoveryArchiveStore? = null,
        ): Pair<LocalPhysicalDiscoveryIndexStore?, LocalPhysicalDiscoveryPersistResult> {
            val pins = rootPin.readPins()
                ?: return null to LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            if (pins.isNotEmpty()) {
                return null to LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DUPLICATE_OR_GAP_PIN)
            }
            val initial = LocalPhysicalDiscoveryRootV1(
                indexGeneration = 1L,
                scope = scope,
                installationId = installationId,
                installationGenesisDigest = installationGenesisDigest,
                authorityAssignmentId = authority.assignmentId,
                authorityDeviceId = authority.deviceId,
                authorityEpoch = authority.epoch,
                foundingActorId = foundingActorId,
                masterCatalogue = masterCatalogue,
                clientCatalogue = clientCatalogue,
                watermark = watermark,
                anchorObservedHead = null,
                anchorObservedStateRootDigest = null,
                activeEntries = emptyList(),
                recentSettled = emptyList(),
                totalSettledCount = 0L,
                sealedSettledGenerationWatermark = -1,
                sealedSettledChainDigest = LocalPhysicalDiscoveryIndexFormatV1.EMPTY_SEALED_CHAIN_DIGEST,
            )
            val slot = LocalPhysicalDiscoverySlot.forGeneration(initial.indexGeneration)
            val aad = LocalPhysicalDiscoveryIndexCodecV1.aad(
                masterCatalogue, clientCatalogue, slot, files.slotIdentity(slot), rootPin.pinNamespaceDigest)
            val plaintext = LocalPhysicalDiscoveryIndexCodecV1.encode(initial)
            val packed = try {
                LocalPhysicalDiscoveryIndexCodecV1.packSlot(files.cipher, aad, plaintext)
            } finally { plaintext.fill(0) }
            try {
                if (!files.writeAndForceSlot(slot, packed)) {
                    return null to LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
                }
                if (!rootPin.pinNext(initial.indexGeneration, initial.sealedRootDigest)) {
                    return null to LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
                }
                val store = LocalPhysicalDiscoveryIndexStore(
                    files = files,
                    rootPin = rootPin,
                    archiveStore = archiveStore,
                    initialRoot = initial,
                    expectedOwnerToken = expectedOwnerToken,
                    liveOwnerCheck = liveOwnerCheck,
                    initialPendingAncestry = false,
                )
                return store to LocalPhysicalDiscoveryPersistResult.Persisted(initial)
            } finally { packed.fill(0) }
        }

        /**
         * Cold reopen & strict verification in O(1) independent of historical allocations.
         * Reads ONLY the disjoint monotonic parity root pin and the single pinned A/B slot.
         *
         * Whenever the decoded root contains any settled entry, sealed archive generation, or
         * pinned anchor head, the returned store starts in
         * [LocalPhysicalDiscoveryIndexLoad.PendingAncestryVerification] and withholds all settled
         * and archive results until [applyAncestryVerification] succeeds with an opaque
         * provider-issued [NativeOriginalSettledAncestryProof] at the exact same current owner.
         */
        fun openExisting(
            files: LocalPhysicalDiscoverySlotFiles,
            rootPin: LocalPhysicalDiscoveryRootPin,
            expectedScope: BranchScope,
            expectedInstallationId: DomainId,
            expectedGenesisDigest: PayloadDigest,
            expectedAuthority: AuthorityIdentity,
            expectedFoundingActorId: DomainId,
            expectedMaster: LocalPhysicalCatalogueBinding,
            expectedClient: LocalPhysicalCatalogueBinding,
            currentWatermark: LocalPhysicalDiscoveryCatalogueWatermark?,
            expectedOwnerToken: Any? = null,
            liveOwnerCheck: (() -> Boolean)? = null,
            archiveStore: LocalPhysicalDiscoveryArchiveStore? = null,
        ): Pair<LocalPhysicalDiscoveryIndexStore?, LocalPhysicalDiscoveryIndexLoad> {
            val pins = rootPin.readPins()
                ?: return null to LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            if (pins.isEmpty()) {
                return null to LocalPhysicalDiscoveryIndexLoad.Missing(LocalPhysicalDiscoveryRefusalReason.MISSING_ROOT_PIN)
            }
            val sorted = pins.sortedBy { it.generation }
            if (sorted.size > 2 || (sorted.size == 2 && sorted[1].generation != sorted[0].generation + 1L)) {
                return null to LocalPhysicalDiscoveryIndexLoad.Corrupt(LocalPhysicalDiscoveryRefusalReason.DUPLICATE_OR_GAP_PIN)
            }
            val highest = sorted.last()
            val slot = LocalPhysicalDiscoverySlot.forGeneration(highest.generation)
            val raw = files.readSlot(slot)
                ?: return null to LocalPhysicalDiscoveryIndexLoad.Missing(LocalPhysicalDiscoveryRefusalReason.MISSING_INDEX)
            val aad = LocalPhysicalDiscoveryIndexCodecV1.aad(
                expectedMaster, expectedClient, slot, files.slotIdentity(slot), rootPin.pinNamespaceDigest)
            val plaintext = try {
                LocalPhysicalDiscoveryIndexCodecV1.unpackSlot(files.cipher, aad, raw)
            } catch (_: Exception) {
                return null to LocalPhysicalDiscoveryIndexLoad.Corrupt(LocalPhysicalDiscoveryRefusalReason.CORRUPT_CIPHERTEXT)
            } finally { raw.fill(0) }
            val decoded = try {
                LocalPhysicalDiscoveryIndexCodecV1.decode(plaintext)
            } catch (_: Exception) {
                return null to LocalPhysicalDiscoveryIndexLoad.Corrupt(LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT)
            } finally { plaintext.fill(0) }
            if (decoded.indexGeneration != highest.generation || decoded.sealedRootDigest != highest.sealedRootDigest) {
                return null to LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.PIN_MISMATCH)
            }
            if (decoded.scope != expectedScope ||
                decoded.installationId != expectedInstallationId ||
                decoded.authorityAssignmentId != expectedAuthority.assignmentId ||
                decoded.authorityDeviceId != expectedAuthority.deviceId ||
                decoded.authorityEpoch != expectedAuthority.epoch ||
                decoded.foundingActorId != expectedFoundingActorId ||
                decoded.masterCatalogue != expectedMaster ||
                decoded.clientCatalogue != expectedClient) {
                return null to LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.OWNER_BINDING_MISMATCH)
            }
            if (decoded.installationGenesisDigest != expectedGenesisDigest) {
                return null to LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.HISTORY_GENESIS_MISMATCH)
            }
            // Pin must match exact current catalogue generation, tip root digest, AND tip entries
            // commitment for BOTH master and client writers; if deferred to Phase 2 preflight,
            // authority remains withheld until confirmCatalogueWatermark(watermark) succeeds.
            if (currentWatermark != null && decoded.watermark != currentWatermark) {
                return null to LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
            }
            // Clean up superseded parity pin ONLY after the higher generation slot verified completely.
            if (sorted.size == 2) {
                val superseded = sorted[0]
                if (!rootPin.deleteSuperseded(superseded.generation, superseded.sealedRootDigest)) {
                    return null to LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
                }
            }
            val requiresAncestry = decoded.anchorObservedHead != null ||
                decoded.recentSettled.isNotEmpty() ||
                decoded.sealedGenerationCount > 0
            val store = LocalPhysicalDiscoveryIndexStore(
                files = files,
                rootPin = rootPin,
                archiveStore = archiveStore,
                initialRoot = decoded,
                expectedOwnerToken = expectedOwnerToken,
                liveOwnerCheck = liveOwnerCheck,
                initialPendingAncestry = requiresAncestry,
                initialPendingWatermark = currentWatermark == null,
            )
            val load = if (requiresAncestry) {
                LocalPhysicalDiscoveryIndexLoad.PendingAncestryVerification(
                    decoded.indexGeneration, decoded.sealedRootDigest)
            } else {
                LocalPhysicalDiscoveryIndexLoad.Loaded(decoded)
            }
            return store to load
        }
    }
}
