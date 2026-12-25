package com.ukkera.pos.sales.store

import com.ukkera.pos.database.NativeOriginalDomain
import com.ukkera.pos.database.NativeOriginalJournalProvenanceV1
import com.ukkera.pos.database.NativeOriginalStableSettlementIdentity
import com.ukkera.pos.database.PhysicalArchiveAllocationRoot
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision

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
