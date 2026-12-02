package com.ukkera.pos.sales.store

import com.ukkera.pos.database.PhysicalArchiveAllocationIndex
import com.ukkera.pos.database.PhysicalArchiveAllocationNodes
import com.ukkera.pos.database.PhysicalArchiveAllocationRoot
import com.ukkera.pos.database.NativeOriginalStableSettlementIdentity
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision

/**
 * Separable Tier-2 immutable sealed generation archive + 64-bucket manifest format for scaling
 * durable O(1) positive settled-identity lookups beyond the Tier-1 root's 128-entry hot window
 * across up to [LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS] generations (524,288
 * allocations per cohost catalogue pair).
 *
 * Never deletes, clears, or hides original physical catalogues or journals, and never removes or
 * suppresses any UNKNOWN_UNRESOLVED, refund, food, or supplier allocation. Every unsealable slot
 * in a sealed generation stays in Tier-1 `activeEntries` and is explicitly recorded in
 * [LocalPhysicalDiscoveryArchiveSegmentV1.retainedActiveSlots] so all 128 slots remain accounted.
 */
public object LocalPhysicalDiscoveryArchiveFormatV1 {
    public const val FORMAT_VERSION: Int = 1
    public const val BUCKET_MANIFEST_FORMAT_VERSION: Int = 2
    public const val MAX_SEGMENT_ENTRIES: Int = LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES
    public const val MAX_ARCHIVE_PLAINTEXT_BYTES: Int = 319_488
    public const val ARCHIVE_SLOT_BYTES: Int = 360_448
    public const val MAX_BUCKET_MANIFEST_PLAINTEXT_BYTES: Int = 28_672
    public const val BUCKET_MANIFEST_SLOT_BYTES: Int = 32_768
    public const val PROFILE: String = "ukkera.physical.discovery-archive-segment/v1"
    public const val BUCKET_MANIFEST_PROFILE: String = "ukkera.physical.discovery-bucket-manifest/v2"

    /** Tamper-evident hash chain linking sealed generation commits in monotonic commit order. */
    public fun nextSealedChainDigest(
        previousChainDigest: PayloadDigest,
        generation: Int,
        segmentDigest: PayloadDigest,
    ): PayloadDigest {
        require(generation in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS)
        val framed = journalFrame(listOf(
            journalText("ukkera.physical.discovery-settled-chain/v1:link"),
            journalText(previousChainDigest.value),
            journalText(generation.toString()),
            journalText(segmentDigest.value),
        ), LocalPhysicalJournalFormatV1.MAX_HEADER_BYTES)
        return try { sha256(framed) } finally { framed.fill(0) }
    }
}

/**
 * Explicit accounting record for an unsealable (UNKNOWN_UNRESOLVED, refund, food, or supplier)
 * slot within an archived closed generation. The actual obligation remains live in Tier-1
 * `activeEntries` and is never omitted from discovery.
 */
public data class LocalPhysicalDiscoveryRetainedSlotRef(
    public val clientAllocationId: DomainId,
    public val masterAllocationId: DomainId,
    public val masterSlotIndex: Int,
    public val clientSlotIndex: Int,
    public val allocationKind: LocalPhysicalDiscoveryAllocationKind,
) {
    init {
        require(clientAllocationId != masterAllocationId)
        require(masterSlotIndex in 0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES)
        require(clientSlotIndex in 0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES)
    }

    override fun toString(): String = "LocalPhysicalDiscoveryRetainedSlotRefV1([REDACTED])"
}

/**
 * One deeply immutable Tier-2 sealed archive segment covering one closed catalogue generation `G`.
 *
 * Crash-safe archive-before-root commit order (never orphans trust, never loses settled entries,
 * and never deletes original physical evidence):
 * 1. Write & force immutable segment file (`CREATE_NEW` + fsync + bucket dir fsync).
 * 2. Write & force next immutable bucket manifest `s(prevCount + 1)` (`CREATE_NEW` + fsync).
 * 3. Write & force inactive Tier-1 A/B root setting bit `G`, updating `sealedBucketDigests[bucket]`,
 *    advancing `sealedSettledChainDigest`, and moving `G`'s settled entries out of `recentSettled`
 *    while preserving every active/unresolved entry.
 * 4. `rootPin.pinNext(idxGen + 1, nextRoot.sealedRootDigest)` BEFORE deleting old parity pin.
 * 5. `rootPin.deleteSuperseded(idxGen, prevRoot.sealedRootDigest)`.
 * 6. Only after steps 4-5 commit durably: delete ONLY the superseded derived bucket manifest
 *    `s(prevCount)` inside the owner's private archive bucket directory.
 */
public class LocalPhysicalDiscoveryArchiveSegmentV1(
    public val formatVersion: Int = LocalPhysicalDiscoveryArchiveFormatV1.FORMAT_VERSION,
    public val generation: Int,
    public val scope: BranchScope,
    public val installationId: DomainId,
    public val installationGenesisDigest: PayloadDigest,
    public val authorityAssignmentId: DomainId,
    public val authorityDeviceId: DomainId,
    public val authorityEpoch: Revision,
    public val foundingActorId: DomainId,
    public val masterCatalogue: LocalPhysicalCatalogueBinding,
    public val clientCatalogue: LocalPhysicalCatalogueBinding,
    public val previousSealedChainDigest: PayloadDigest,
    entries: List<LocalPhysicalDiscoverySettledEntry>,
    retainedActiveSlots: List<LocalPhysicalDiscoveryRetainedSlotRef> = emptyList(),
) {
    private val entriesBacking: List<LocalPhysicalDiscoverySettledEntry> = entries.toList()
    private val retainedSlotsBacking: List<LocalPhysicalDiscoveryRetainedSlotRef> = retainedActiveSlots.toList()

    public val entries: List<LocalPhysicalDiscoverySettledEntry> get() = entriesBacking.toList()
    public val retainedActiveSlots: List<LocalPhysicalDiscoveryRetainedSlotRef> get() = retainedSlotsBacking.toList()

    public val entriesDigest: PayloadDigest
    public val segmentDigest: PayloadDigest
    public val nextSealedChainDigest: PayloadDigest

    init {
        require(formatVersion == LocalPhysicalDiscoveryArchiveFormatV1.FORMAT_VERSION)
        require(generation in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS)
        require(masterCatalogue.role == LocalPhysicalSpoolRole.MASTER &&
            clientCatalogue.role == LocalPhysicalSpoolRole.CLIENT &&
            masterCatalogue.scope == scope && clientCatalogue.scope == scope &&
            masterCatalogue.installationId == installationId && clientCatalogue.installationId == installationId &&
            masterCatalogue.deviceId == authorityDeviceId && clientCatalogue.deviceId == authorityDeviceId &&
            masterCatalogue.catalogueId != clientCatalogue.catalogueId &&
            masterCatalogue.keyId == clientCatalogue.keyId)
        require(entriesBacking.size in 1..LocalPhysicalDiscoveryArchiveFormatV1.MAX_SEGMENT_ENTRIES)
        require(entriesBacking.size + retainedSlotsBacking.size <= LocalPhysicalDiscoveryArchiveFormatV1.MAX_SEGMENT_ENTRIES)
        require(entriesBacking.zipWithNext().all { (a, b) ->
            a.identity.clientSource.allocationId.value < b.identity.clientSource.allocationId.value
        })
        require(retainedSlotsBacking.zipWithNext().all { (a, b) ->
            a.clientAllocationId.value < b.clientAllocationId.value
        })
        val clients = mutableSetOf<DomainId>()
        val masters = mutableSetOf<DomainId>()
        val clientSlots = mutableSetOf<Int>()
        val recordings = mutableSetOf<OperationId>()
        val intents = mutableSetOf<OperationId>()
        val digests = mutableSetOf<PayloadDigest>()
        for (entry in entriesBacking) {
            val id = entry.identity
            require(entry.clientGeneration == generation &&
                entry.masterGeneration <= generation &&
                NativeOriginalStableSettlementIdentity.supportsDomain(id.domain) &&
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
                id.clientSource.keyId == clientCatalogue.keyId)
            require(clients.add(id.clientSource.allocationId) &&
                masters.add(id.masterSource.allocationId) &&
                clientSlots.add(id.clientSource.nativeSlotIndex) &&
                recordings.add(id.recordingOperationId) &&
                intents.add(id.intentOperationId) &&
                digests.add(id.stableIdentityDigest))
        }
        for (retained in retainedSlotsBacking) {
            require(clients.add(retained.clientAllocationId) &&
                masters.add(retained.masterAllocationId) &&
                clientSlots.add(retained.clientSlotIndex))
        }
        entriesDigest = sha256(LocalPhysicalDiscoveryIndexCodecV1.encodeSettledList(entriesBacking))
        val encoded = LocalPhysicalDiscoveryArchiveCodecV1.encode(this)
        require(encoded.size <= LocalPhysicalDiscoveryArchiveFormatV1.MAX_ARCHIVE_PLAINTEXT_BYTES)
        segmentDigest = sha256(encoded)
        nextSealedChainDigest = LocalPhysicalDiscoveryArchiveFormatV1.nextSealedChainDigest(
            previousSealedChainDigest, generation, segmentDigest)
    }

    public fun findByClientAllocation(clientAllocationId: DomainId): LocalPhysicalDiscoverySettledEntry? =
        entriesBacking.singleOrNull { it.identity.clientSource.allocationId == clientAllocationId }

    override fun equals(other: Any?): Boolean = other is LocalPhysicalDiscoveryArchiveSegmentV1 &&
        formatVersion == other.formatVersion &&
        generation == other.generation &&
        scope == other.scope &&
        installationId == other.installationId &&
        installationGenesisDigest == other.installationGenesisDigest &&
        authorityAssignmentId == other.authorityAssignmentId &&
        authorityDeviceId == other.authorityDeviceId &&
        authorityEpoch == other.authorityEpoch &&
        foundingActorId == other.foundingActorId &&
        masterCatalogue == other.masterCatalogue &&
        clientCatalogue == other.clientCatalogue &&
        previousSealedChainDigest == other.previousSealedChainDigest &&
        entriesBacking == other.entriesBacking &&
        retainedSlotsBacking == other.retainedSlotsBacking

    override fun hashCode(): Int = segmentDigest.hashCode()

    override fun toString(): String = "LocalPhysicalDiscoveryArchiveSegmentV1([REDACTED])"
}

/** One authenticated sealed-generation entry inside a Tier-2 bucket manifest. */
public data class LocalPhysicalDiscoverySealedGenerationDescriptor(
    public val generation: Int,
    public val segmentDigest: PayloadDigest,
    public val previousSealedChainDigest: PayloadDigest,
    public val nextSealedChainDigest: PayloadDigest,
    public val settledCount: Int,
    public val retainedActiveCount: Int,
    public val masterGenerationRootDigest: PayloadDigest,
    public val clientGenerationRootDigest: PayloadDigest,
    public val maxSettledEventSequence: Long,
) {
    init {
        require(generation in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS)
        require(settledCount in 1..LocalPhysicalDiscoveryArchiveFormatV1.MAX_SEGMENT_ENTRIES)
        require(retainedActiveCount in 0 until LocalPhysicalDiscoveryArchiveFormatV1.MAX_SEGMENT_ENTRIES)
        require(settledCount + retainedActiveCount == LocalPhysicalDiscoveryArchiveFormatV1.MAX_SEGMENT_ENTRIES)
        require(maxSettledEventSequence > 0L)
        require(nextSealedChainDigest == LocalPhysicalDiscoveryArchiveFormatV1.nextSealedChainDigest(
            previousSealedChainDigest, generation, segmentDigest))
    }

    override fun toString(): String = "LocalPhysicalDiscoverySealedGenerationDescriptorV2([REDACTED])"
}

/**
 * Immutable Tier-2 bucket manifest binding up to 64 sealed generation segment digests inside one
 * bucket (`bucketIndex * 64 .. bucketIndex * 64 + 63`). Root pins only [manifestDigest] per
 * non-empty bucket (at most 64 digests in Tier-1 root), giving O(1) point rehydration across
 * 524,288 allocations without linear chain walking.
 */
public class LocalPhysicalDiscoveryBucketManifestV2(
    public val formatVersion: Int = LocalPhysicalDiscoveryArchiveFormatV1.BUCKET_MANIFEST_FORMAT_VERSION,
    public val bucketIndex: Int,
    public val scope: BranchScope,
    public val installationId: DomainId,
    public val installationGenesisDigest: PayloadDigest,
    public val authorityAssignmentId: DomainId,
    public val authorityDeviceId: DomainId,
    public val authorityEpoch: Revision,
    public val foundingActorId: DomainId,
    public val masterCatalogue: LocalPhysicalCatalogueBinding,
    public val clientCatalogue: LocalPhysicalCatalogueBinding,
    descriptors: List<LocalPhysicalDiscoverySealedGenerationDescriptor>,
) {
    private val descriptorsBacking: List<LocalPhysicalDiscoverySealedGenerationDescriptor> = descriptors.toList()
    public val descriptors: List<LocalPhysicalDiscoverySealedGenerationDescriptor> get() = descriptorsBacking.toList()
    public val sealedCount: Int get() = descriptorsBacking.size
    public val manifestDigest: PayloadDigest

    init {
        require(formatVersion == LocalPhysicalDiscoveryArchiveFormatV1.BUCKET_MANIFEST_FORMAT_VERSION)
        require(bucketIndex in 0 until LocalPhysicalJournalFormatV2.MAX_ARCHIVE_BUCKETS)
        require(masterCatalogue.role == LocalPhysicalSpoolRole.MASTER &&
            clientCatalogue.role == LocalPhysicalSpoolRole.CLIENT &&
            masterCatalogue.scope == scope && clientCatalogue.scope == scope &&
            masterCatalogue.installationId == installationId && clientCatalogue.installationId == installationId &&
            masterCatalogue.deviceId == authorityDeviceId && clientCatalogue.deviceId == authorityDeviceId &&
            masterCatalogue.catalogueId != clientCatalogue.catalogueId &&
            masterCatalogue.keyId == clientCatalogue.keyId)
        require(descriptorsBacking.size in 1..LocalPhysicalJournalFormatV2.ARCHIVE_BUCKET_GENERATIONS)
        require(descriptorsBacking.zipWithNext().all { (a, b) -> a.generation < b.generation })
        val minGen = bucketIndex * LocalPhysicalJournalFormatV2.ARCHIVE_BUCKET_GENERATIONS
        val maxGen = minGen + LocalPhysicalJournalFormatV2.ARCHIVE_BUCKET_GENERATIONS - 1
        for (descriptor in descriptorsBacking) {
            require(descriptor.generation in minGen..maxGen)
        }
        val encoded = LocalPhysicalDiscoveryBucketManifestCodecV2.encode(this)
        require(encoded.size <= LocalPhysicalDiscoveryArchiveFormatV1.MAX_BUCKET_MANIFEST_PLAINTEXT_BYTES)
        manifestDigest = sha256(encoded)
    }

    public fun findDescriptor(generation: Int): LocalPhysicalDiscoverySealedGenerationDescriptor? =
        descriptorsBacking.singleOrNull { it.generation == generation }

    override fun equals(other: Any?): Boolean = other is LocalPhysicalDiscoveryBucketManifestV2 &&
        formatVersion == other.formatVersion &&
        bucketIndex == other.bucketIndex &&
        scope == other.scope &&
        installationId == other.installationId &&
        installationGenesisDigest == other.installationGenesisDigest &&
        authorityAssignmentId == other.authorityAssignmentId &&
        authorityDeviceId == other.authorityDeviceId &&
        authorityEpoch == other.authorityEpoch &&
        foundingActorId == other.foundingActorId &&
        masterCatalogue == other.masterCatalogue &&
        clientCatalogue == other.clientCatalogue &&
        descriptorsBacking == other.descriptorsBacking

    override fun hashCode(): Int = manifestDigest.hashCode()

    override fun toString(): String = "LocalPhysicalDiscoveryBucketManifestV2([REDACTED])"
}

/** Explicit sealed outcome of an O(1) Tier-2 archive segment point-lookup. */
public sealed interface LocalPhysicalDiscoveryArchiveLookupResult {
    public class Found(
        public val entry: LocalPhysicalDiscoverySettledEntry,
        public val segmentDigest: PayloadDigest,
    ) : LocalPhysicalDiscoveryArchiveLookupResult
    public data object NotInSegment : LocalPhysicalDiscoveryArchiveLookupResult
    public class Missing(public val reason: LocalPhysicalDiscoveryRefusalReason) : LocalPhysicalDiscoveryArchiveLookupResult
    public class Corrupt(public val reason: LocalPhysicalDiscoveryRefusalReason) : LocalPhysicalDiscoveryArchiveLookupResult
    public class Unmatched(public val reason: LocalPhysicalDiscoveryRefusalReason) : LocalPhysicalDiscoveryArchiveLookupResult
}

/** Explicit exclusive-create result for immutable archive segments and derived bucket manifests. */
internal enum class LocalPhysicalDiscoveryArchiveCreateOutcome {
    CREATED,
    ALREADY_EXISTS,
    FAILED,
}

/** Native exclusive/immutable file port for Tier-2 generation archive segments and bucket manifests. */
internal interface LocalPhysicalDiscoveryArchiveFiles {
    val cipher: PhysicalSpoolCipher
    fun segmentIdentity(generation: Int): LocalPhysicalSpoolNativeIdentity?
    fun readSegment(generation: Int): ByteArray?
    fun createAndForceSegment(generation: Int, bytes: ByteArray): LocalPhysicalDiscoveryArchiveCreateOutcome
    fun bucketManifestIdentity(bucket: Int, sealedCount: Int): LocalPhysicalSpoolNativeIdentity?
    fun readBucketManifest(bucket: Int, sealedCount: Int): ByteArray?
    fun createAndForceBucketManifest(bucket: Int, sealedCount: Int, bytes: ByteArray): LocalPhysicalDiscoveryArchiveCreateOutcome
    /** Deletes ONLY a superseded derived bucket manifest AFTER the successor root pin is durable. */
    fun deleteSupersededBucketManifest(bucket: Int, supersededSealedCount: Int): Boolean
    val supportsAllocationNodes: Boolean get() = false
    fun readAllocationNode(digest: PayloadDigest): ByteArray? = null
    fun createAndForceAllocationNode(digest: PayloadDigest, bytes: ByteArray): LocalPhysicalDiscoveryArchiveCreateOutcome =
        LocalPhysicalDiscoveryArchiveCreateOutcome.FAILED
    fun forceAllocationNode(digest: PayloadDigest): Boolean = false
}

/** Canonical binary encoder/decoder and AEAD packer for [LocalPhysicalDiscoveryArchiveSegmentV1]. */
internal object LocalPhysicalDiscoveryArchiveCodecV1 {
    fun aad(
        master: LocalPhysicalCatalogueBinding,
        client: LocalPhysicalCatalogueBinding,
        generation: Int,
        native: LocalPhysicalSpoolNativeIdentity,
        pinNamespaceDigest: PayloadDigest,
    ): ByteArray = journalFrame(listOf(
        journalText(LocalPhysicalDiscoveryArchiveFormatV1.PROFILE),
        journalOwnerBytes(master),
        journalOwnerBytes(client),
        journalText(generation.toString()),
        journalNativeBytes(native),
        journalText(pinNamespaceDigest.value),
    ), LocalPhysicalJournalFormatV1.MAX_HEADER_BYTES)

    fun packSegment(cipher: PhysicalSpoolCipher, aad: ByteArray, plaintext: ByteArray): ByteArray {
        require(plaintext.size in 1..LocalPhysicalDiscoveryArchiveFormatV1.MAX_ARCHIVE_PLAINTEXT_BYTES)
        val envelope = cipher.seal(plaintext, aad)
        try {
            require(envelope.size in (PHYSICAL_SPOOL_ENVELOPE_BYTES + 1)..(LocalPhysicalDiscoveryArchiveFormatV1.ARCHIVE_SLOT_BYTES - 4))
            val out = ByteArray(LocalPhysicalDiscoveryArchiveFormatV1.ARCHIVE_SLOT_BYTES)
            journalPutInt(out, 0, envelope.size)
            envelope.copyInto(out, 4)
            return out
        } finally { envelope.fill(0) }
    }

    fun unpackSegment(cipher: PhysicalSpoolCipher, aad: ByteArray, slotBytes: ByteArray): ByteArray {
        require(slotBytes.size == LocalPhysicalDiscoveryArchiveFormatV1.ARCHIVE_SLOT_BYTES)
        val length = journalInt(slotBytes, 0)
        require(length in (PHYSICAL_SPOOL_ENVELOPE_BYTES + 1)..(LocalPhysicalDiscoveryArchiveFormatV1.ARCHIVE_SLOT_BYTES - 4))
        for (i in (4 + length) until slotBytes.size) require(slotBytes[i] == 0.toByte())
        val envelope = slotBytes.copyOfRange(4, 4 + length)
        return try { cipher.open(envelope, aad) } finally { envelope.fill(0) }
    }

    fun encode(segment: LocalPhysicalDiscoveryArchiveSegmentV1): ByteArray = journalFrame(listOf(
        journalText(LocalPhysicalDiscoveryArchiveFormatV1.PROFILE),
        journalText(segment.formatVersion.toString()),
        journalText(segment.generation.toString()),
        journalText(segment.scope.organizationId.value),
        journalText(segment.scope.companyId.value),
        journalText(segment.scope.branchId.value),
        journalText(segment.installationId.value),
        journalText(segment.installationGenesisDigest.value),
        journalText(segment.authorityAssignmentId.value),
        journalText(segment.authorityDeviceId.value),
        journalText(segment.authorityEpoch.value.toString()),
        journalText(segment.foundingActorId.value),
        journalOwnerBytes(segment.masterCatalogue),
        journalOwnerBytes(segment.clientCatalogue),
        journalText(segment.previousSealedChainDigest.value),
        LocalPhysicalDiscoveryIndexCodecV1.encodeSettledList(segment.entries),
        encodeRetainedSlots(segment.retainedActiveSlots),
    ), LocalPhysicalDiscoveryArchiveFormatV1.MAX_ARCHIVE_PLAINTEXT_BYTES)

    fun decode(bytes: ByteArray): LocalPhysicalDiscoveryArchiveSegmentV1 {
        require(bytes.size in 1..LocalPhysicalDiscoveryArchiveFormatV1.MAX_ARCHIVE_PLAINTEXT_BYTES)
        val f = journalFields(bytes, 17, LocalPhysicalDiscoveryArchiveFormatV1.MAX_ARCHIVE_PLAINTEXT_BYTES)
        require(journalString(f[0]) == LocalPhysicalDiscoveryArchiveFormatV1.PROFILE)
        val formatVersion = journalNonnegativeInt(journalString(f[1]))
        val generation = journalNonnegativeInt(journalString(f[2]))
        val scope = BranchScope(DomainId(journalString(f[3])), DomainId(journalString(f[4])), DomainId(journalString(f[5])))
        val installationId = DomainId(journalString(f[6]))
        val genesis = PayloadDigest(journalString(f[7]))
        val assignmentId = DomainId(journalString(f[8]))
        val deviceId = DomainId(journalString(f[9]))
        val epochStr = journalString(f[10])
        val epoch = Revision(epochStr.toLong().also { require(it >= 0L && it.toString() == epochStr) })
        val foundingActorId = DomainId(journalString(f[11]))
        val master = journalReadOwner(f[12])
        val client = journalReadOwner(f[13])
        val previousChainDigest = PayloadDigest(journalString(f[14]))
        val entries = LocalPhysicalDiscoveryIndexCodecV1.decodeSettledList(f[15])
        val retainedSlots = decodeRetainedSlots(f[16])
        val decoded = LocalPhysicalDiscoveryArchiveSegmentV1(
            formatVersion = formatVersion,
            generation = generation,
            scope = scope,
            installationId = installationId,
            installationGenesisDigest = genesis,
            authorityAssignmentId = assignmentId,
            authorityDeviceId = deviceId,
            authorityEpoch = epoch,
            foundingActorId = foundingActorId,
            masterCatalogue = master,
            clientCatalogue = client,
            previousSealedChainDigest = previousChainDigest,
            entries = entries,
            retainedActiveSlots = retainedSlots,
        )
        require(encode(decoded).contentEquals(bytes))
        return decoded
    }

    private fun encodeRetainedSlots(slots: List<LocalPhysicalDiscoveryRetainedSlotRef>): ByteArray =
        LocalPhysicalDiscoveryIndexCodecV1.encodeRawList(slots.map { slot ->
            journalFrame(listOf(
                journalText(slot.clientAllocationId.value),
                journalText(slot.masterAllocationId.value),
                journalText(slot.masterSlotIndex.toString()),
                journalText(slot.clientSlotIndex.toString()),
                journalText(slot.allocationKind.name),
            ))
        })

    private fun decodeRetainedSlots(bytes: ByteArray): List<LocalPhysicalDiscoveryRetainedSlotRef> =
        LocalPhysicalDiscoveryIndexCodecV1.decodeRawList(bytes, LocalPhysicalDiscoveryArchiveFormatV1.MAX_SEGMENT_ENTRIES).map { item ->
            val f = journalFields(item, 5)
            LocalPhysicalDiscoveryRetainedSlotRef(
                clientAllocationId = DomainId(journalString(f[0])),
                masterAllocationId = DomainId(journalString(f[1])),
                masterSlotIndex = journalNonnegativeInt(journalString(f[2])),
                clientSlotIndex = journalNonnegativeInt(journalString(f[3])),
                allocationKind = LocalPhysicalDiscoveryAllocationKind.valueOf(journalString(f[4])),
            )
        }
}

/** Canonical binary encoder/decoder and AEAD packer for [LocalPhysicalDiscoveryBucketManifestV2]. */
internal object LocalPhysicalDiscoveryBucketManifestCodecV2 {
    fun aad(
        master: LocalPhysicalCatalogueBinding,
        client: LocalPhysicalCatalogueBinding,
        bucket: Int,
        sealedCount: Int,
        native: LocalPhysicalSpoolNativeIdentity,
        pinNamespaceDigest: PayloadDigest,
    ): ByteArray = journalFrame(listOf(
        journalText(LocalPhysicalDiscoveryArchiveFormatV1.BUCKET_MANIFEST_PROFILE),
        journalOwnerBytes(master),
        journalOwnerBytes(client),
        journalText(bucket.toString()),
        journalText(sealedCount.toString()),
        journalNativeBytes(native),
        journalText(pinNamespaceDigest.value),
    ), LocalPhysicalJournalFormatV1.MAX_HEADER_BYTES)

    fun packManifest(cipher: PhysicalSpoolCipher, aad: ByteArray, plaintext: ByteArray): ByteArray {
        require(plaintext.size in 1..LocalPhysicalDiscoveryArchiveFormatV1.MAX_BUCKET_MANIFEST_PLAINTEXT_BYTES)
        val envelope = cipher.seal(plaintext, aad)
        try {
            require(envelope.size in (PHYSICAL_SPOOL_ENVELOPE_BYTES + 1)..(LocalPhysicalDiscoveryArchiveFormatV1.BUCKET_MANIFEST_SLOT_BYTES - 4))
            val out = ByteArray(LocalPhysicalDiscoveryArchiveFormatV1.BUCKET_MANIFEST_SLOT_BYTES)
            journalPutInt(out, 0, envelope.size)
            envelope.copyInto(out, 4)
            return out
        } finally { envelope.fill(0) }
    }

    fun unpackManifest(cipher: PhysicalSpoolCipher, aad: ByteArray, slotBytes: ByteArray): ByteArray {
        require(slotBytes.size == LocalPhysicalDiscoveryArchiveFormatV1.BUCKET_MANIFEST_SLOT_BYTES)
        val length = journalInt(slotBytes, 0)
        require(length in (PHYSICAL_SPOOL_ENVELOPE_BYTES + 1)..(LocalPhysicalDiscoveryArchiveFormatV1.BUCKET_MANIFEST_SLOT_BYTES - 4))
        for (i in (4 + length) until slotBytes.size) require(slotBytes[i] == 0.toByte())
        val envelope = slotBytes.copyOfRange(4, 4 + length)
        return try { cipher.open(envelope, aad) } finally { envelope.fill(0) }
    }

    fun encode(manifest: LocalPhysicalDiscoveryBucketManifestV2): ByteArray = journalFrame(listOf(
        journalText(LocalPhysicalDiscoveryArchiveFormatV1.BUCKET_MANIFEST_PROFILE),
        journalText(manifest.formatVersion.toString()),
        journalText(manifest.bucketIndex.toString()),
        journalText(manifest.scope.organizationId.value),
        journalText(manifest.scope.companyId.value),
        journalText(manifest.scope.branchId.value),
        journalText(manifest.installationId.value),
        journalText(manifest.installationGenesisDigest.value),
        journalText(manifest.authorityAssignmentId.value),
        journalText(manifest.authorityDeviceId.value),
        journalText(manifest.authorityEpoch.value.toString()),
        journalText(manifest.foundingActorId.value),
        journalOwnerBytes(manifest.masterCatalogue),
        journalOwnerBytes(manifest.clientCatalogue),
        encodeDescriptors(manifest.descriptors),
    ), LocalPhysicalDiscoveryArchiveFormatV1.MAX_BUCKET_MANIFEST_PLAINTEXT_BYTES)

    fun decode(bytes: ByteArray): LocalPhysicalDiscoveryBucketManifestV2 {
        require(bytes.size in 1..LocalPhysicalDiscoveryArchiveFormatV1.MAX_BUCKET_MANIFEST_PLAINTEXT_BYTES)
        val f = journalFields(bytes, 15, LocalPhysicalDiscoveryArchiveFormatV1.MAX_BUCKET_MANIFEST_PLAINTEXT_BYTES)
        require(journalString(f[0]) == LocalPhysicalDiscoveryArchiveFormatV1.BUCKET_MANIFEST_PROFILE)
        val formatVersion = journalNonnegativeInt(journalString(f[1]))
        val bucketIndex = journalNonnegativeInt(journalString(f[2]))
        val scope = BranchScope(DomainId(journalString(f[3])), DomainId(journalString(f[4])), DomainId(journalString(f[5])))
        val installationId = DomainId(journalString(f[6]))
        val genesis = PayloadDigest(journalString(f[7]))
        val assignmentId = DomainId(journalString(f[8]))
        val deviceId = DomainId(journalString(f[9]))
        val epochStr = journalString(f[10])
        val epoch = Revision(epochStr.toLong().also { require(it >= 0L && it.toString() == epochStr) })
        val foundingActorId = DomainId(journalString(f[11]))
        val master = journalReadOwner(f[12])
        val client = journalReadOwner(f[13])
        val descriptors = decodeDescriptors(f[14])
        val decoded = LocalPhysicalDiscoveryBucketManifestV2(
            formatVersion = formatVersion,
            bucketIndex = bucketIndex,
            scope = scope,
            installationId = installationId,
            installationGenesisDigest = genesis,
            authorityAssignmentId = assignmentId,
            authorityDeviceId = deviceId,
            authorityEpoch = epoch,
            foundingActorId = foundingActorId,
            masterCatalogue = master,
            clientCatalogue = client,
            descriptors = descriptors,
        )
        require(encode(decoded).contentEquals(bytes))
        return decoded
    }

    private fun encodeDescriptors(descriptors: List<LocalPhysicalDiscoverySealedGenerationDescriptor>): ByteArray =
        LocalPhysicalDiscoveryIndexCodecV1.encodeRawList(descriptors.map { d ->
            journalFrame(listOf(
                journalText(d.generation.toString()),
                journalText(d.segmentDigest.value),
                journalText(d.previousSealedChainDigest.value),
                journalText(d.nextSealedChainDigest.value),
                journalText(d.settledCount.toString()),
                journalText(d.retainedActiveCount.toString()),
                journalText(d.masterGenerationRootDigest.value),
                journalText(d.clientGenerationRootDigest.value),
                journalText(d.maxSettledEventSequence.toString()),
            ))
        })

    private fun decodeDescriptors(bytes: ByteArray): List<LocalPhysicalDiscoverySealedGenerationDescriptor> =
        LocalPhysicalDiscoveryIndexCodecV1.decodeRawList(bytes, LocalPhysicalJournalFormatV2.ARCHIVE_BUCKET_GENERATIONS).map { item ->
            val f = journalFields(item, 9)
            val seqStr = journalString(f[8])
            LocalPhysicalDiscoverySealedGenerationDescriptor(
                generation = journalNonnegativeInt(journalString(f[0])),
                segmentDigest = PayloadDigest(journalString(f[1])),
                previousSealedChainDigest = PayloadDigest(journalString(f[2])),
                nextSealedChainDigest = PayloadDigest(journalString(f[3])),
                settledCount = journalPositiveInt(journalString(f[4])),
                retainedActiveCount = journalNonnegativeInt(journalString(f[5])),
                masterGenerationRootDigest = PayloadDigest(journalString(f[6])),
                clientGenerationRootDigest = PayloadDigest(journalString(f[7])),
                maxSettledEventSequence = seqStr.toLong().also { require(it > 0L && it.toString() == seqStr) },
            )
        }
}

/**
 * O(1) point-lookup & archive-before-root sealing engine for Tier-2 immutable generation archive
 * segments and bucket manifests.
 */
internal class LocalPhysicalDiscoveryArchiveStore(
    private val files: LocalPhysicalDiscoveryArchiveFiles,
    private val pinNamespaceDigest: PayloadDigest,
) {
    val supportsAllocationNodes: Boolean get() = files.supportsAllocationNodes

    fun allocationNodes(root: LocalPhysicalDiscoveryRootV1): PhysicalArchiveAllocationNodes =
        PhysicalArchiveAllocationNodes { digest -> readAllocationNode(root, digest) }

    private fun readAllocationNode(root: LocalPhysicalDiscoveryRootV1, digest: PayloadDigest): ByteArray? {
        val sealed = files.readAllocationNode(digest) ?: return null
        val aad = allocationNodeAad(root, digest)
        return try {
            files.cipher.open(sealed, aad).also { node ->
                if (node.size !in 1..65_536 || sha256(node) != digest) {
                    node.fill(0)
                    error("physical.discovery.allocation_node")
                }
            }
        } finally { sealed.fill(0); aad.fill(0) }
    }

    fun forceAllocationNodes(
        root: LocalPhysicalDiscoveryRootV1,
        advance: PhysicalArchiveAllocationIndex.Advance,
    ): Boolean {
        for ((digest, bytes) in advance.writes) {
            val plain = bytes.copyBytes()
            val aad = allocationNodeAad(root, digest)
            try {
                val sealed = files.cipher.seal(plain, aad)
                val written = try { files.createAndForceAllocationNode(digest, sealed) }
                    finally { sealed.fill(0) }
                when (written) {
                    LocalPhysicalDiscoveryArchiveCreateOutcome.CREATED -> Unit
                    LocalPhysicalDiscoveryArchiveCreateOutcome.FAILED -> return false
                    LocalPhysicalDiscoveryArchiveCreateOutcome.ALREADY_EXISTS -> {
                        val existing = readAllocationNode(root, digest) ?: return false
                        try {
                            if (!plain.contentEquals(existing) || !files.forceAllocationNode(digest)) return false
                        } finally { existing.fill(0) }
                    }
                }
            } finally { plain.fill(0); aad.fill(0) }
        }
        return true
    }

    private fun allocationNodeAad(root: LocalPhysicalDiscoveryRootV1, digest: PayloadDigest): ByteArray =
        journalFrame(listOf(
            journalText("ukkera.physical.discovery-allocation-node/v1"),
            journalOwnerBytes(root.masterCatalogue), journalOwnerBytes(root.clientCatalogue),
            journalText(root.installationGenesisDigest.value), journalText(root.authorityAssignmentId.value),
            journalText(root.authorityEpoch.value.toString()), journalText(pinNamespaceDigest.value), journalText(digest.value),
        ), LocalPhysicalJournalFormatV1.MAX_HEADER_BYTES)

    /** Strict CREATE_NEW segment seal (fails if already present). */
    fun sealGenerationSegment(segment: LocalPhysicalDiscoveryArchiveSegmentV1): LocalPhysicalDiscoveryRefusalReason? {
        val identity = files.segmentIdentity(segment.generation)
            ?: return LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE
        val aad = LocalPhysicalDiscoveryArchiveCodecV1.aad(
            segment.masterCatalogue, segment.clientCatalogue, segment.generation, identity, pinNamespaceDigest)
        val plaintext = LocalPhysicalDiscoveryArchiveCodecV1.encode(segment)
        val packed = try {
            LocalPhysicalDiscoveryArchiveCodecV1.packSegment(files.cipher, aad, plaintext)
        } catch (_: Exception) {
            return LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED
        } finally { plaintext.fill(0) }
        return try {
            when (files.createAndForceSegment(segment.generation, packed)) {
                LocalPhysicalDiscoveryArchiveCreateOutcome.CREATED -> null
                LocalPhysicalDiscoveryArchiveCreateOutcome.ALREADY_EXISTS,
                LocalPhysicalDiscoveryArchiveCreateOutcome.FAILED ->
                    LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE
            }
        } finally { packed.fill(0) }
    }

    /**
     * Crash-safe archive-before-root segment persistence.
     * Creates and fsyncs the immutable segment via CREATE_NEW. If an orphan from an interrupted
     * pre-pin attempt already exists on disk, reads and authenticates it strictly against AEAD,
     * AAD, canonical encoding, and exact [segment]; proceeds ONLY on exact match, never overwriting
     * or deleting any mismatched/corrupt file.
     */
    fun writeOrVerifyIdempotentSegment(
        segment: LocalPhysicalDiscoveryArchiveSegmentV1,
    ): LocalPhysicalDiscoveryRefusalReason? {
        val identity = files.segmentIdentity(segment.generation)
            ?: return LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE
        val aad = LocalPhysicalDiscoveryArchiveCodecV1.aad(
            segment.masterCatalogue, segment.clientCatalogue, segment.generation, identity, pinNamespaceDigest)
        val plaintext = LocalPhysicalDiscoveryArchiveCodecV1.encode(segment)
        val packed = try {
            LocalPhysicalDiscoveryArchiveCodecV1.packSegment(files.cipher, aad, plaintext)
        } catch (_: Exception) {
            return LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED
        } finally { plaintext.fill(0) }
        val outcome = try {
            files.createAndForceSegment(segment.generation, packed)
        } finally { packed.fill(0) }
        return when (outcome) {
            LocalPhysicalDiscoveryArchiveCreateOutcome.CREATED -> null
            LocalPhysicalDiscoveryArchiveCreateOutcome.FAILED ->
                LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE
            LocalPhysicalDiscoveryArchiveCreateOutcome.ALREADY_EXISTS -> {
                val existing = readAndVerifySegment(
                    generation = segment.generation,
                    expectedSegmentDigest = segment.segmentDigest,
                    expectedScope = segment.scope,
                    expectedInstallationId = segment.installationId,
                    expectedGenesisDigest = segment.installationGenesisDigest,
                    expectedAuthority = AuthorityIdentity(
                        segment.authorityAssignmentId, segment.authorityDeviceId, segment.authorityEpoch),
                    expectedFoundingActorId = segment.foundingActorId,
                    expectedMaster = segment.masterCatalogue,
                    expectedClient = segment.clientCatalogue,
                )
                val decoded = existing.first ?: return existing.second ?: LocalPhysicalDiscoveryRefusalReason.PIN_MISMATCH
                if (decoded == segment && decoded.segmentDigest == segment.segmentDigest) null
                else LocalPhysicalDiscoveryRefusalReason.PIN_MISMATCH
            }
        }
    }

    /**
     * Crash-safe bucket-manifest persistence BEFORE Tier-1 root update. Never overwrites a prior
     * manifest; idempotent ONLY if an orphan at the exact target `(bucket, sealedCount)` verifies
     * byte-for-byte identical under AEAD + AAD + canonical decode.
     */
    fun writeOrVerifyIdempotentBucketManifest(
        manifest: LocalPhysicalDiscoveryBucketManifestV2,
    ): LocalPhysicalDiscoveryRefusalReason? {
        val identity = files.bucketManifestIdentity(manifest.bucketIndex, manifest.sealedCount)
            ?: return LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE
        val aad = LocalPhysicalDiscoveryBucketManifestCodecV2.aad(
            manifest.masterCatalogue, manifest.clientCatalogue,
            manifest.bucketIndex, manifest.sealedCount, identity, pinNamespaceDigest)
        val plaintext = LocalPhysicalDiscoveryBucketManifestCodecV2.encode(manifest)
        val packed = try {
            LocalPhysicalDiscoveryBucketManifestCodecV2.packManifest(files.cipher, aad, plaintext)
        } catch (_: Exception) {
            return LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED
        } finally { plaintext.fill(0) }
        val outcome = try {
            files.createAndForceBucketManifest(manifest.bucketIndex, manifest.sealedCount, packed)
        } finally { packed.fill(0) }
        return when (outcome) {
            LocalPhysicalDiscoveryArchiveCreateOutcome.CREATED -> null
            LocalPhysicalDiscoveryArchiveCreateOutcome.FAILED ->
                LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE
            LocalPhysicalDiscoveryArchiveCreateOutcome.ALREADY_EXISTS -> {
                val existing = readAndVerifyBucketManifest(
                    bucket = manifest.bucketIndex,
                    sealedCount = manifest.sealedCount,
                    expectedManifestDigest = manifest.manifestDigest,
                    expectedScope = manifest.scope,
                    expectedInstallationId = manifest.installationId,
                    expectedGenesisDigest = manifest.installationGenesisDigest,
                    expectedAuthority = AuthorityIdentity(
                        manifest.authorityAssignmentId, manifest.authorityDeviceId, manifest.authorityEpoch),
                    expectedFoundingActorId = manifest.foundingActorId,
                    expectedMaster = manifest.masterCatalogue,
                    expectedClient = manifest.clientCatalogue,
                )
                val decoded = existing.first ?: return existing.second ?: LocalPhysicalDiscoveryRefusalReason.PIN_MISMATCH
                if (decoded == manifest && decoded.manifestDigest == manifest.manifestDigest) null
                else LocalPhysicalDiscoveryRefusalReason.PIN_MISMATCH
            }
        }
    }

    fun readAndVerifyBucketManifest(
        bucket: Int,
        sealedCount: Int,
        expectedManifestDigest: PayloadDigest,
        expectedScope: BranchScope,
        expectedInstallationId: DomainId,
        expectedGenesisDigest: PayloadDigest,
        expectedAuthority: AuthorityIdentity,
        expectedFoundingActorId: DomainId,
        expectedMaster: LocalPhysicalCatalogueBinding,
        expectedClient: LocalPhysicalCatalogueBinding,
    ): Pair<LocalPhysicalDiscoveryBucketManifestV2?, LocalPhysicalDiscoveryRefusalReason?> {
        if (bucket !in 0 until LocalPhysicalJournalFormatV2.MAX_ARCHIVE_BUCKETS ||
            sealedCount !in 1..LocalPhysicalJournalFormatV2.ARCHIVE_BUCKET_GENERATIONS) {
            return null to LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT
        }
        val identity = files.bucketManifestIdentity(bucket, sealedCount)
            ?: return null to LocalPhysicalDiscoveryRefusalReason.MISSING_INDEX
        val raw = files.readBucketManifest(bucket, sealedCount)
            ?: return null to LocalPhysicalDiscoveryRefusalReason.MISSING_INDEX
        val aad = LocalPhysicalDiscoveryBucketManifestCodecV2.aad(
            expectedMaster, expectedClient, bucket, sealedCount, identity, pinNamespaceDigest)
        val plaintext = try {
            LocalPhysicalDiscoveryBucketManifestCodecV2.unpackManifest(files.cipher, aad, raw)
        } catch (_: Exception) {
            return null to LocalPhysicalDiscoveryRefusalReason.CORRUPT_CIPHERTEXT
        } finally { raw.fill(0) }
        val decoded = try {
            LocalPhysicalDiscoveryBucketManifestCodecV2.decode(plaintext)
        } catch (_: Exception) {
            return null to LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT
        } finally { plaintext.fill(0) }
        if (decoded.bucketIndex != bucket || decoded.sealedCount != sealedCount ||
            decoded.manifestDigest != expectedManifestDigest) {
            return null to LocalPhysicalDiscoveryRefusalReason.PIN_MISMATCH
        }
        if (decoded.scope != expectedScope ||
            decoded.installationId != expectedInstallationId ||
            decoded.authorityAssignmentId != expectedAuthority.assignmentId ||
            decoded.authorityDeviceId != expectedAuthority.deviceId ||
            decoded.authorityEpoch != expectedAuthority.epoch ||
            decoded.foundingActorId != expectedFoundingActorId ||
            decoded.masterCatalogue != expectedMaster ||
            decoded.clientCatalogue != expectedClient) {
            return null to LocalPhysicalDiscoveryRefusalReason.OWNER_BINDING_MISMATCH
        }
        if (decoded.installationGenesisDigest != expectedGenesisDigest) {
            return null to LocalPhysicalDiscoveryRefusalReason.HISTORY_GENESIS_MISMATCH
        }
        return decoded to null
    }

    /** Deletes ONLY a superseded derived bucket manifest after the successor root pin is durable. */
    fun deleteSupersededBucketManifest(bucket: Int, supersededSealedCount: Int): Boolean =
        files.deleteSupersededBucketManifest(bucket, supersededSealedCount)

    fun readAndVerifySegment(
        generation: Int,
        expectedSegmentDigest: PayloadDigest,
        expectedScope: BranchScope,
        expectedInstallationId: DomainId,
        expectedGenesisDigest: PayloadDigest,
        expectedAuthority: AuthorityIdentity,
        expectedFoundingActorId: DomainId,
        expectedMaster: LocalPhysicalCatalogueBinding,
        expectedClient: LocalPhysicalCatalogueBinding,
    ): Pair<LocalPhysicalDiscoveryArchiveSegmentV1?, LocalPhysicalDiscoveryRefusalReason?> {
        if (generation !in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS) {
            return null to LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT
        }
        val identity = files.segmentIdentity(generation)
            ?: return null to LocalPhysicalDiscoveryRefusalReason.MISSING_INDEX
        val raw = files.readSegment(generation)
            ?: return null to LocalPhysicalDiscoveryRefusalReason.MISSING_INDEX
        val aad = LocalPhysicalDiscoveryArchiveCodecV1.aad(
            expectedMaster, expectedClient, generation, identity, pinNamespaceDigest)
        val plaintext = try {
            LocalPhysicalDiscoveryArchiveCodecV1.unpackSegment(files.cipher, aad, raw)
        } catch (_: Exception) {
            return null to LocalPhysicalDiscoveryRefusalReason.CORRUPT_CIPHERTEXT
        } finally { raw.fill(0) }
        val decoded = try {
            LocalPhysicalDiscoveryArchiveCodecV1.decode(plaintext)
        } catch (_: Exception) {
            return null to LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT
        } finally { plaintext.fill(0) }
        if (decoded.generation != generation || decoded.segmentDigest != expectedSegmentDigest) {
            return null to LocalPhysicalDiscoveryRefusalReason.PIN_MISMATCH
        }
        if (decoded.scope != expectedScope ||
            decoded.installationId != expectedInstallationId ||
            decoded.authorityAssignmentId != expectedAuthority.assignmentId ||
            decoded.authorityDeviceId != expectedAuthority.deviceId ||
            decoded.authorityEpoch != expectedAuthority.epoch ||
            decoded.foundingActorId != expectedFoundingActorId ||
            decoded.masterCatalogue != expectedMaster ||
            decoded.clientCatalogue != expectedClient) {
            return null to LocalPhysicalDiscoveryRefusalReason.OWNER_BINDING_MISMATCH
        }
        if (decoded.installationGenesisDigest != expectedGenesisDigest) {
            return null to LocalPhysicalDiscoveryRefusalReason.HISTORY_GENESIS_MISMATCH
        }
        return decoded to null
    }

    fun lookupSettledInGeneration(
        generation: Int,
        expectedSegmentDigest: PayloadDigest,
        expectedScope: BranchScope,
        expectedInstallationId: DomainId,
        expectedGenesisDigest: PayloadDigest,
        expectedAuthority: AuthorityIdentity,
        expectedFoundingActorId: DomainId,
        expectedMaster: LocalPhysicalCatalogueBinding,
        expectedClient: LocalPhysicalCatalogueBinding,
        clientAllocationId: DomainId,
    ): LocalPhysicalDiscoveryArchiveLookupResult {
        val (decoded, failure) = readAndVerifySegment(
            generation = generation,
            expectedSegmentDigest = expectedSegmentDigest,
            expectedScope = expectedScope,
            expectedInstallationId = expectedInstallationId,
            expectedGenesisDigest = expectedGenesisDigest,
            expectedAuthority = expectedAuthority,
            expectedFoundingActorId = expectedFoundingActorId,
            expectedMaster = expectedMaster,
            expectedClient = expectedClient,
        )
        if (decoded == null) {
            val reason = failure ?: LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT
            return when (reason) {
                LocalPhysicalDiscoveryRefusalReason.MISSING_INDEX ->
                    LocalPhysicalDiscoveryArchiveLookupResult.Missing(reason)
                LocalPhysicalDiscoveryRefusalReason.CORRUPT_CIPHERTEXT,
                LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT ->
                    LocalPhysicalDiscoveryArchiveLookupResult.Corrupt(reason)
                else -> LocalPhysicalDiscoveryArchiveLookupResult.Unmatched(reason)
            }
        }
        val found = decoded.findByClientAllocation(clientAllocationId)
            ?: return LocalPhysicalDiscoveryArchiveLookupResult.NotInSegment
        return LocalPhysicalDiscoveryArchiveLookupResult.Found(found, decoded.segmentDigest)
    }
}

/**
 * Pure archive-before-root closed-generation sealing & O(1) point-lookup state machine.
 *
 * Enforces strict crash-safe commit ordering:
 * 1. Force immutable Tier-2 archive segment (`CREATE_NEW`, authenticated-idempotent on orphan);
 * 2. Force next immutable Tier-2 bucket manifest `s(prevCount + 1)` (`CREATE_NEW`, never overwriting);
 * 3. Persist Tier-1 A/B root + monotonic parity pin via [persistRoot];
 * 4. ONLY AFTER step 3 commits durably: delete ONLY superseded derived bucket manifest `s(prevCount)`.
 *
 * Never deletes archive segments or original physical evidence files; never suppresses active,
 * UNKNOWN_UNRESOLVED, refund, food, or supplier entries.
 */
internal object LocalPhysicalDiscoveryGenerationSealer {
    fun seal(
        currentRoot: LocalPhysicalDiscoveryRootV1,
        archive: LocalPhysicalDiscoveryArchiveStore,
        generation: Int,
        masterGenerationRootDigest: PayloadDigest,
        clientGenerationRootDigest: PayloadDigest,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
        onCorruptOrMismatch: () -> Unit,
        persistRoot: (LocalPhysicalDiscoveryRootV1) -> LocalPhysicalDiscoveryPersistResult,
    ): LocalPhysicalDiscoverySealResult = sealWithAllocationRoot(
        currentRoot, archive, generation, masterGenerationRootDigest, clientGenerationRootDigest, watermark,
        onCorruptOrMismatch, currentRoot.sealedAllocationRoot, persistRoot,
    )

    fun sealWithAllocationRoot(
        currentRoot: LocalPhysicalDiscoveryRootV1,
        archive: LocalPhysicalDiscoveryArchiveStore,
        generation: Int,
        masterGenerationRootDigest: PayloadDigest,
        clientGenerationRootDigest: PayloadDigest,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
        onCorruptOrMismatch: () -> Unit,
        nextAllocationRoot: PhysicalArchiveAllocationRoot?,
        persistRoot: (LocalPhysicalDiscoveryRootV1) -> LocalPhysicalDiscoveryPersistResult,
    ): LocalPhysicalDiscoverySealResult {
        if (generation !in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.GENERATION_NOT_SEALABLE)
        }
        if (currentRoot.isGenerationSealed(generation)) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.GENERATION_NOT_SEALABLE)
        }
        if (watermark.masterMaxGeneration < currentRoot.watermark.masterMaxGeneration ||
            watermark.clientMaxGeneration < currentRoot.watermark.clientMaxGeneration) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        if (generation >= watermark.masterMaxGeneration || generation >= watermark.clientMaxGeneration) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.GENERATION_NOT_SEALABLE)
        }
        if (currentRoot.anchorObservedHead == null || currentRoot.anchorObservedStateRootDigest == null) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.SETTLED_ANCESTRY_UNPROVEN)
        }
        val settledInGen = currentRoot.recentSettled
            .filter { it.clientGeneration == generation || it.masterGeneration == generation }
            .sortedBy { it.identity.clientSource.allocationId.value }
        val activeInGen = currentRoot.activeEntries
            .filter { it.clientGeneration == generation || it.masterGeneration == generation }
            .sortedBy { it.clientAllocationId.value }
        if (settledInGen.isEmpty()) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.GENERATION_NOT_SEALABLE)
        }
        if (activeInGen.any {
                it.allocationKind.sealableWhenImportSettled &&
                    it.state != LocalPhysicalDiscoveryActiveState.UNKNOWN_UNRESOLVED
            }) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.GENERATION_NOT_SEALABLE)
        }
        if (settledInGen.any { it.clientGeneration != generation || it.masterGeneration != generation } ||
            activeInGen.any { it.clientGeneration != generation || it.masterGeneration != generation }) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.GENERATION_NOT_SEALABLE)
        }
        if (settledInGen.size + activeInGen.size != LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.GENERATION_NOT_SEALABLE)
        }
        val clientSlots = mutableSetOf<Int>()
        val masterSlots = mutableSetOf<Int>()
        for (s in settledInGen) {
            if (!clientSlots.add(s.identity.clientSource.nativeSlotIndex) ||
                !masterSlots.add(s.identity.masterSource.nativeSlotIndex)) {
                return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
            }
        }
        for (a in activeInGen) {
            if (!clientSlots.add(a.clientSlotIndex) || !masterSlots.add(a.masterSlotIndex)) {
                return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
            }
        }
        if (clientSlots.size != LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES ||
            masterSlots.size != LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.GENERATION_NOT_SEALABLE)
        }

        val retainedSlots = activeInGen.map { entry ->
            LocalPhysicalDiscoveryRetainedSlotRef(
                clientAllocationId = entry.clientAllocationId,
                masterAllocationId = entry.masterAllocationId,
                masterSlotIndex = entry.masterSlotIndex,
                clientSlotIndex = entry.clientSlotIndex,
                allocationKind = entry.allocationKind,
            )
        }
        val segment = try {
            LocalPhysicalDiscoveryArchiveSegmentV1(
                generation = generation,
                scope = currentRoot.scope,
                installationId = currentRoot.installationId,
                installationGenesisDigest = currentRoot.installationGenesisDigest,
                authorityAssignmentId = currentRoot.authorityAssignmentId,
                authorityDeviceId = currentRoot.authorityDeviceId,
                authorityEpoch = currentRoot.authorityEpoch,
                foundingActorId = currentRoot.foundingActorId,
                masterCatalogue = currentRoot.masterCatalogue,
                clientCatalogue = currentRoot.clientCatalogue,
                previousSealedChainDigest = currentRoot.sealedSettledChainDigest,
                entries = settledInGen,
                retainedActiveSlots = retainedSlots,
            )
        } catch (_: IllegalArgumentException) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
        }

        val bucket = LocalPhysicalJournalFormatV2.bucketOf(generation)
        val prevBucketCount = currentRoot.sealedCountInBucket(bucket)
        val authority = AuthorityIdentity(
            currentRoot.authorityAssignmentId, currentRoot.authorityDeviceId, currentRoot.authorityEpoch)
        val priorDescriptors = if (prevBucketCount == 0) {
            emptyList()
        } else {
            val expectedPrevManifestDigest = currentRoot.sealedBucketDigests[bucket]
                ?: return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT)
            val (priorManifest, err) = archive.readAndVerifyBucketManifest(
                bucket = bucket,
                sealedCount = prevBucketCount,
                expectedManifestDigest = expectedPrevManifestDigest,
                expectedScope = currentRoot.scope,
                expectedInstallationId = currentRoot.installationId,
                expectedGenesisDigest = currentRoot.installationGenesisDigest,
                expectedAuthority = authority,
                expectedFoundingActorId = currentRoot.foundingActorId,
                expectedMaster = currentRoot.masterCatalogue,
                expectedClient = currentRoot.clientCatalogue,
            )
            if (priorManifest == null) {
                return LocalPhysicalDiscoverySealResult.Refused(err ?: LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT)
            }
            priorManifest.descriptors
        }
        val descriptor = LocalPhysicalDiscoverySealedGenerationDescriptor(
            generation = generation,
            segmentDigest = segment.segmentDigest,
            previousSealedChainDigest = segment.previousSealedChainDigest,
            nextSealedChainDigest = segment.nextSealedChainDigest,
            settledCount = settledInGen.size,
            retainedActiveCount = retainedSlots.size,
            masterGenerationRootDigest = masterGenerationRootDigest,
            clientGenerationRootDigest = clientGenerationRootDigest,
            maxSettledEventSequence = settledInGen.maxOf { it.identity.settledEventSequence },
        )
        val nextManifest = try {
            LocalPhysicalDiscoveryBucketManifestV2(
                bucketIndex = bucket,
                scope = currentRoot.scope,
                installationId = currentRoot.installationId,
                installationGenesisDigest = currentRoot.installationGenesisDigest,
                authorityAssignmentId = currentRoot.authorityAssignmentId,
                authorityDeviceId = currentRoot.authorityDeviceId,
                authorityEpoch = currentRoot.authorityEpoch,
                foundingActorId = currentRoot.foundingActorId,
                masterCatalogue = currentRoot.masterCatalogue,
                clientCatalogue = currentRoot.clientCatalogue,
                descriptors = (priorDescriptors + descriptor).sortedBy { it.generation },
            )
        } catch (_: IllegalArgumentException) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
        }

        val nextBitset = LocalPhysicalJournalFormatV2.withGenerationBitSet(currentRoot.sealedGenerationBitsetCopy(), generation)
        val nextWatermarkPrefix = LocalPhysicalJournalFormatV2.contiguousPrefixWatermark(nextBitset)
        val nextBucketDigests = currentRoot.sealedBucketDigests.toMutableMap().apply {
            this[bucket] = nextManifest.manifestDigest
        }
        val remainingSettled = currentRoot.recentSettled.filterNot { it.clientGeneration == generation }
        val nextRoot = try {
            currentRoot.withTransition(
                indexGeneration = currentRoot.indexGeneration + 1L,
                watermark = watermark,
                activeEntries = currentRoot.activeEntries,
                recentSettled = remainingSettled,
                totalSettledCount = currentRoot.totalSettledCount,
                sealedSettledGenerationWatermark = nextWatermarkPrefix,
                sealedSettledChainDigest = segment.nextSealedChainDigest,
                sealedGenerationBitset = nextBitset,
                sealedBucketDigests = nextBucketDigests,
                sealedAllocationRoot = nextAllocationRoot,
            )
        } catch (_: IllegalArgumentException) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
        }

        // Step 1: Force immutable Tier-2 archive segment BEFORE manifest or root update.
        archive.writeOrVerifyIdempotentSegment(segment)?.let { refusal ->
            if (refusal == LocalPhysicalDiscoveryRefusalReason.CORRUPT_CIPHERTEXT ||
                refusal == LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT ||
                refusal == LocalPhysicalDiscoveryRefusalReason.PIN_MISMATCH) {
                onCorruptOrMismatch()
            }
            return LocalPhysicalDiscoverySealResult.Refused(refusal)
        }
        // Step 2: Force next immutable Tier-2 bucket manifest BEFORE Tier-1 root or parity pin.
        archive.writeOrVerifyIdempotentBucketManifest(nextManifest)?.let { refusal ->
            if (refusal == LocalPhysicalDiscoveryRefusalReason.CORRUPT_CIPHERTEXT ||
                refusal == LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT ||
                refusal == LocalPhysicalDiscoveryRefusalReason.PIN_MISMATCH) {
                onCorruptOrMismatch()
            }
            return LocalPhysicalDiscoverySealResult.Refused(refusal)
        }
        // Step 3: Write & force inactive Tier-1 A/B root + monotonic parity pinNext + deleteSuperseded.
        val persisted = persistRoot(nextRoot)
        if (persisted !is LocalPhysicalDiscoveryPersistResult.Persisted) {
            val reason = (persisted as LocalPhysicalDiscoveryPersistResult.Refused).reason
            return LocalPhysicalDiscoverySealResult.Refused(reason)
        }
        // Step 4: ONLY AFTER step 3 commits durably: delete ONLY superseded derived bucket manifest.
        val supersededDeleted = if (prevBucketCount > 0) {
            archive.deleteSupersededBucketManifest(bucket, prevBucketCount)
        } else {
            false
        }
        return LocalPhysicalDiscoverySealResult.Sealed(
            root = persisted.root,
            segment = segment,
            manifest = nextManifest,
            supersededManifestDeleted = supersededDeleted,
        )
    }

    fun lookupArchivedSettled(
        verifiedRoot: LocalPhysicalDiscoveryRootV1,
        archive: LocalPhysicalDiscoveryArchiveStore,
        generation: Int,
        clientAllocationId: DomainId,
    ): LocalPhysicalDiscoveryArchiveLookupResult {
        if (generation !in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS ||
            !verifiedRoot.isGenerationSealed(generation)) {
            return LocalPhysicalDiscoveryArchiveLookupResult.NotInSegment
        }
        val bucket = LocalPhysicalJournalFormatV2.bucketOf(generation)
        val expectedManifestDigest = verifiedRoot.sealedBucketDigests[bucket]
            ?: return LocalPhysicalDiscoveryArchiveLookupResult.Corrupt(LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT)
        val sealedCount = verifiedRoot.sealedCountInBucket(bucket)
        val authority = AuthorityIdentity(
            verifiedRoot.authorityAssignmentId, verifiedRoot.authorityDeviceId, verifiedRoot.authorityEpoch)
        val (manifest, manifestErr) = archive.readAndVerifyBucketManifest(
            bucket = bucket,
            sealedCount = sealedCount,
            expectedManifestDigest = expectedManifestDigest,
            expectedScope = verifiedRoot.scope,
            expectedInstallationId = verifiedRoot.installationId,
            expectedGenesisDigest = verifiedRoot.installationGenesisDigest,
            expectedAuthority = authority,
            expectedFoundingActorId = verifiedRoot.foundingActorId,
            expectedMaster = verifiedRoot.masterCatalogue,
            expectedClient = verifiedRoot.clientCatalogue,
        )
        if (manifest == null) {
            val reason = manifestErr ?: LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT
            return when (reason) {
                LocalPhysicalDiscoveryRefusalReason.MISSING_INDEX ->
                    LocalPhysicalDiscoveryArchiveLookupResult.Missing(reason)
                LocalPhysicalDiscoveryRefusalReason.CORRUPT_CIPHERTEXT,
                LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT ->
                    LocalPhysicalDiscoveryArchiveLookupResult.Corrupt(reason)
                else -> LocalPhysicalDiscoveryArchiveLookupResult.Unmatched(reason)
            }
        }
        val descriptor = manifest.findDescriptor(generation)
            ?: return LocalPhysicalDiscoveryArchiveLookupResult.Corrupt(LocalPhysicalDiscoveryRefusalReason.PIN_MISMATCH)
        return archive.lookupSettledInGeneration(
            generation = generation,
            expectedSegmentDigest = descriptor.segmentDigest,
            expectedScope = verifiedRoot.scope,
            expectedInstallationId = verifiedRoot.installationId,
            expectedGenesisDigest = verifiedRoot.installationGenesisDigest,
            expectedAuthority = authority,
            expectedFoundingActorId = verifiedRoot.foundingActorId,
            expectedMaster = verifiedRoot.masterCatalogue,
            expectedClient = verifiedRoot.clientCatalogue,
            clientAllocationId = clientAllocationId,
        )
    }
}
