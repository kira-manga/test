package com.ukkera.pos.database

import com.ukkera.pos.security.NativeHistoryCheckpointCommitmentV3

import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.recovery.RecoveryResourceSelector
import com.ukkera.pos.security.NativeHistoryOriginalIntentV2
import com.ukkera.pos.security.NativeHistoryOriginalResourceV2
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.NativeHistoryResourceKindV2
import com.ukkera.pos.security.OriginalNativeHistorySnapshot
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedNativeHistoryWireV2
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId

/** A root and the exact installed state encoding and verification profile it commits to. */
internal data class RuntimeHistoryStateCheckpoint(val root: PayloadDigest, val rootBytes: Int, val profile: PayloadDigest) {
    init { historyCapacityV2(rootBytes in 1..RuntimeHistoryProfileV2.MAX_CHUNK_BYTES) }
}

/**
 * Header DATA. Complete A/D7/attempt references are checked against the original native cut.
 * Header DATA. Original request/actor/operation/resources reside in the bounded original
 * intent capsule, never a regenerated current command. The payload is ordered: packed mutable
 * row images, exact intent capsule, captured dependencies, captured decision facts. The last
 * two are bounded committed bytes, NOT an implemented authorization/eligibility codec here.
 * installationGenesisDigest refers to the preexisting installation/business genesis format,
 * not a digest of this containing header. First history event identity is its computed digest.
 * No timestamp purports to observe fsync or a final no-IO sample written back after sealing.
 */
internal data class RuntimeHistoryEventHeaderV2(
    val scope: String,
    val storageId: DomainId,
    val bindingDigest: PayloadDigest,
    val originalAllocationDigest: PayloadDigest,
    val definitionDigest: PayloadDigest,
    val installationAttemptId: DomainId,
    val installationAttemptSequence: Long,
    val installationGenesisDigest: PayloadDigest,
    val sequence: Long,
    val parentKind: Int,
    val parentSequence: Long,
    val parentDigest: PayloadDigest,
    val transactionId: DomainId,
    val assignmentId: DomainId,
    val purpose: RuntimeWritePurposeV2,
    val commandEpoch: Long,
    val commandSequence: Long,
    val commandDigest: PayloadDigest,
    val roleCommitment: PayloadDigest,
    val recoveryCommitment: PayloadDigest,
    val changeCount: Int,
    val chunkCount: Int,
    val imageBytes: Long,
    val intentBytes: Int,
    val intentDigest: PayloadDigest,
    val dependencyBytes: Int,
    val dependencyDigest: PayloadDigest,
    val factBytes: Int,
    val factDigest: PayloadDigest,
    val checkpoint: RuntimeHistoryStateCheckpoint? = null,
    val bodyDigest: PayloadDigest? = null,
) {
    init { requireShape() }
    fun requireShape() {
        historyShapeV2(checkpoint != null || bodyDigest == null)
        historyScopeV2(scope); historyParentV2(parentKind, parentSequence, sequence)
        historyShapeV2(installationAttemptSequence > 0)
        historyShapeV2(commandEpoch >= 0 && commandSequence >= 0 && changeCount >= 0 && chunkCount > 0 && imageBytes >= 0 &&
            intentBytes > 0 && dependencyBytes >= 0 && factBytes >= 0)
        historyCapacityV2(changeCount <= RuntimeHistoryProfileV2.MAX_CHANGES && chunkCount <= RuntimeHistoryProfileV2.MAX_EVENT_CHUNKS &&
            intentBytes <= RuntimeHistoryProfileV2.MAX_CAPSULE_BYTES && dependencyBytes <= RuntimeHistoryProfileV2.MAX_CAPSULE_BYTES &&
            factBytes <= RuntimeHistoryProfileV2.MAX_CAPSULE_BYTES)
        if (parentKind == RuntimeHistoryParentKindV2.ORIGINAL_ALLOCATION.tag) historyShapeV2(purpose == RuntimeWritePurposeV2.ORIGINAL_INSTALLATION)
        val payload = payloadBytes()
        historyShapeV2(chunkCount.toLong() == (payload + RuntimeHistoryProfileV2.MAX_CHUNK_BYTES - 1) / RuntimeHistoryProfileV2.MAX_CHUNK_BYTES)
    }
    fun payloadBytes(): Long {
        var bytes = historyAddV2(imageBytes, intentBytes.toLong(), RuntimeHistoryProfileV2.MAX_EVENT_BYTES)
        bytes = historyAddV2(bytes, dependencyBytes.toLong(), RuntimeHistoryProfileV2.MAX_EVENT_BYTES)
        return historyAddV2(bytes, factBytes.toLong(), RuntimeHistoryProfileV2.MAX_EVENT_BYTES)
    }
}

internal object RuntimeHistoryCodecV2 {
    private const val HEADER = "ukkera.runtime-history/event-header/v2"
    private const val CHECKPOINT_HEADER = "ukkera.runtime-history/event-header/v3"
    private const val CHECKPOINT_FORMAT = 3
    internal const val BODY_DIGEST_BYTES = 32
    private const val MUTATION = "ukkera.runtime-history/mutation/v2"
    private const val CHUNK = "ukkera.runtime-history/chunk/v2"
    private const val MAX_MUTATION_BYTES = 2_048

    fun encodeHeader(header: RuntimeHistoryEventHeaderV2): ByteArray {
        historyShapeV2((header.checkpoint == null) == (header.bodyDigest == null))
        return encodeHeader(header, includeBodyDigest = true)
    }

    fun encodeHeaderCommitment(header: RuntimeHistoryEventHeaderV2): ByteArray =
        encodeHeader(header, includeBodyDigest = false)

    private fun encodeHeader(header: RuntimeHistoryEventHeaderV2, includeBodyDigest: Boolean): ByteArray {
        header.requireShape()
        val out = HistoryBinaryWriterV2(RuntimeHistoryProfileV2.MAX_HEADER_BYTES)
        val checkpoint = header.checkpoint
        return try {
            out.text(if (checkpoint == null) HEADER else CHECKPOINT_HEADER, 64)
            out.int(if (checkpoint == null) RuntimeHistoryProfileV2.FORMAT else CHECKPOINT_FORMAT)
            out.text(RuntimeHistoryProfileV2.PROFILE, 64)
            out.text(header.scope, 110); out.id(header.storageId); out.digest(header.bindingDigest)
            out.digest(header.originalAllocationDigest); out.digest(header.definitionDigest)
            out.id(header.installationAttemptId); out.long(header.installationAttemptSequence); out.digest(header.installationGenesisDigest)
            out.long(header.sequence); out.int(header.parentKind); out.long(header.parentSequence); out.digest(header.parentDigest)
            out.id(header.transactionId); out.id(header.assignmentId); out.int(header.purpose.tag)
            out.long(header.commandEpoch); out.long(header.commandSequence); out.digest(header.commandDigest)
            out.digest(header.roleCommitment); out.digest(header.recoveryCommitment)
            out.int(header.changeCount); out.int(header.chunkCount); out.long(header.imageBytes)
            out.int(header.intentBytes); out.digest(header.intentDigest)
            out.int(header.dependencyBytes); out.digest(header.dependencyDigest); out.int(header.factBytes); out.digest(header.factDigest)
            if (checkpoint != null) {
                out.digest(checkpoint.root); out.int(checkpoint.rootBytes); out.digest(checkpoint.profile)
                if (includeBodyDigest) out.digest(checkNotNull(header.bodyDigest))
            }
            out.finish()
        } finally { out.clear() }
    }

    fun decodeHeader(bytes: ByteArray): RuntimeHistoryEventHeaderV2 {
        val input = HistoryBinaryReaderV2(bytes, RuntimeHistoryProfileV2.MAX_HEADER_BYTES)
        return try {
            val domain = input.text(64)
            historyShapeV2(domain == HEADER || domain == CHECKPOINT_HEADER)
            val hasCheckpoint = domain == CHECKPOINT_HEADER
            val format = if (hasCheckpoint) CHECKPOINT_FORMAT else RuntimeHistoryProfileV2.FORMAT
            historyShapeV2(input.int() == format && input.text(64) == RuntimeHistoryProfileV2.PROFILE)
            val header = RuntimeHistoryEventHeaderV2(input.text(110), input.id(), input.digest(), input.digest(), input.digest(), input.id(), input.long(), input.digest(),
                input.long(), input.int(), input.long(), input.digest(), input.id(), input.id(), RuntimeWritePurposeV2.fromTag(input.int()),
                input.long(), input.long(), input.digest(), input.digest(), input.digest(), input.int(), input.int(), input.long(),
                input.int(), input.digest(), input.int(), input.digest(), input.int(), input.digest(),
                if (hasCheckpoint) RuntimeHistoryStateCheckpoint(input.digest(), input.int(), input.digest()) else null,
                if (hasCheckpoint) input.digest() else null)
            input.end(); header
        } finally { input.clear() }
    }

    /** Validate a checkpoint witness against the caller's settled native head. Admission
     * still requires the native lifetime, schema, and installed checkpoint profile checks. */
    fun authenticateCheckpoint(row: RuntimeHistoryEventRowV2,
        settled: NativeHistoryRecordedHeadV2): RuntimeHistoryStateCheckpoint = authenticateCheckpoint(row, settled, row.checkedHeader())

    fun authenticateCheckpoint(row: RuntimeHistoryEventRowV2,
        original: OriginalNativeHistorySnapshot): RuntimeHistoryStateCheckpoint {
        val record = original.record
        val coordinates = record.allocation.coordinates
        val attempt = checkNotNull(record.attempt).facts
        val header = row.checkedHeader()
        historyShapeV2(record.pending == null && header.scope == coordinates.scope.storageKey() &&
            header.storageId == coordinates.storageInstanceId && header.bindingDigest == record.allocation.originalNativeBindingDigest &&
            header.originalAllocationDigest == record.allocation.digest && header.definitionDigest == record.definition?.definitionDigest &&
            header.installationAttemptId == attempt.issuedAttemptId && header.installationAttemptSequence == attempt.attemptSequence &&
            header.assignmentId == coordinates.assignmentId)
        return authenticateCheckpoint(row, checkNotNull(record.parent), header)
    }

    private fun authenticateCheckpoint(row: RuntimeHistoryEventRowV2, settled: NativeHistoryRecordedHeadV2,
        header: RuntimeHistoryEventHeaderV2): RuntimeHistoryStateCheckpoint {
        authenticateCheckpointEvent(row, settled.historyDigest, header)
        historyShapeV2(settled == NativeHistoryRecordedHeadV2(header.sequence, settled.historyDigest,
            header.installationGenesisDigest, header.commandEpoch, header.commandSequence, header.commandDigest,
            header.roleCommitment, header.recoveryCommitment))
        return checkNotNull(header.checkpoint)
    }

    fun authenticateCheckpointEvent(row: RuntimeHistoryEventRowV2, expectedDigest: PayloadDigest,
        header: RuntimeHistoryEventHeaderV2) {
        historyShapeV2(header.checkpoint != null && header.bodyDigest != null)
        val core = encodeHeaderCommitment(header)
        val digest = try { checkpointEventDigest(sha256(core), checkNotNull(header.bodyDigest), header, row.encodedBytes) }
        finally { core.fill(0) }
        historyShapeV2(digest.value == row.eventDigest && digest == expectedDigest)
    }

    internal fun checkpointEventDigest(headerDigest: PayloadDigest, bodyDigest: PayloadDigest,
        header: RuntimeHistoryEventHeaderV2, encodedBytes: Long): PayloadDigest =
        NativeHistoryCheckpointCommitmentV3.eventDigest(headerDigest, bodyDigest, encodedBytes, header.changeCount, header.chunkCount)

    fun encodeMutation(row: RuntimeHistoryRowVersionRowV2): ByteArray {
        row.requireShape() // Recheck Room ByteArrays at each consumption, not only construction.
        val out = HistoryBinaryWriterV2(MAX_MUTATION_BYTES)
        return try {
            out.text(MUTATION, 64); out.long(row.sequence); out.int(row.ordinal); out.int(row.tableTag)
            out.bytes(row.key, RuntimeHistoryProfileV2.MAX_KEY_BYTES); out.long(row.version)
            out.optionalLong(row.previousSequence); out.optionalInt(row.previousOrdinal); out.optionalLong(row.previousVersion)
            out.int(row.mutationKind); out.optionalLong(row.beforeRowId); out.optionalDigest(row.beforeDigest)
            out.optionalLong(row.afterRowId); out.optionalDigest(row.afterDigest); out.int(row.afterKind)
            out.optionalLong(row.imageOffset); out.optionalInt(row.imageBytes)
            out.finish()
        } finally { out.clear() }
    }

    fun decodeMutation(bytes: ByteArray): RuntimeHistoryRowVersionRowV2 {
        val input = HistoryBinaryReaderV2(bytes, MAX_MUTATION_BYTES)
        var key: ByteArray? = null
        try {
            historyShapeV2(input.text(64) == MUTATION)
            val sequence = input.long(); val ordinal = input.int(); val table = input.int()
            val ownedKey = input.bytes(RuntimeHistoryProfileV2.MAX_KEY_BYTES); key = ownedKey
            val row = RuntimeHistoryRowVersionRowV2(sequence, ordinal, table, ownedKey,
                input.long(), input.optionalLong(), input.optionalInt(), input.optionalLong(), input.int(), input.optionalLong(), input.optionalDigest(),
                input.optionalLong(), input.optionalDigest(), input.int(), input.optionalLong(), input.optionalInt())
            input.end(); key = null // Transfer only after the complete fixed frame.
            return row
        } finally { key?.fill(0); input.clear() }
    }

    /** Domain-separated bounded record. This calls the existing platform SHA-256, not a new primitive. */
    fun chunkDigest(sequence: Long, ordinal: Int, bytes: ByteArray): PayloadDigest {
        val record = chunkRecord(sequence, ordinal, bytes)
        return try { sha256(record) } finally { record.fill(0) }
    }

    internal fun chunkRecord(sequence: Long, ordinal: Int, bytes: ByteArray): ByteArray {
        historySequenceV2(sequence); historyShapeV2(ordinal >= 0 && bytes.isNotEmpty())
        historyCapacityV2(ordinal < RuntimeHistoryProfileV2.MAX_EVENT_CHUNKS && bytes.size <= RuntimeHistoryProfileV2.MAX_CHUNK_BYTES)
        val out = HistoryBinaryWriterV2(RuntimeHistoryProfileV2.MAX_CHUNK_BYTES + 128)
        return try {
            out.text(CHUNK, 64); out.long(sequence); out.int(ordinal); out.bytes(bytes, RuntimeHistoryProfileV2.MAX_CHUNK_BYTES)
            out.finish()
        } finally { out.clear() }
    }

    fun originalIntentBytes(intent: NativeHistoryOriginalIntentV2): ByteArray {
        RuntimeWritePurposeV2.fromTag(intent.purposeTag)
        return SelfOwnedNativeHistoryWireV2.encodeIntent(intent)
    }

    /** Stable data commitments, never current role/recovery admission by themselves. */
    fun roleCommitment(branch: BranchRow): PayloadDigest {
        val out = HistoryBinaryWriterV2(512)
        try {
            out.text("ukkera.runtime-history/role/v2", 64); out.text(branch.scope, 110)
            out.id(DomainId(branch.assignmentId)); out.id(DomainId(branch.deviceId)); out.long(branch.epoch)
            out.byte(if (branch.writable) 1 else 0)
            val bytes = out.finish()
            return try { sha256(bytes) } finally { bytes.fill(0) }
        } finally { out.clear() }
    }
    fun recoveryCommitment(branch: BranchRow): PayloadDigest {
        val raw = branch.recoveryJson.encodeToByteArray(throwOnInvalidSequence = true)
        try {
            historyCapacityV2(raw.size <= RuntimeHistoryProfileV2.MAX_ROW_BYTES)
            val out = HistoryBinaryWriterV2(512)
            try {
                out.text("ukkera.runtime-history/recovery/v2", 64); out.text(branch.scope, 110)
                out.long(raw.size.toLong()); out.digest(sha256(raw))
                val bytes = out.finish()
                return try { sha256(bytes) } finally { bytes.fill(0) }
            } finally { out.clear() }
        } finally { raw.fill(0) }
    }

    /** Source-fixed cross-module vocabulary; exhaustive mapping notices a future recovery kind. */
    fun originalResource(selector: RecoveryResourceSelector, preserveHold: Boolean, originalEvidenceDigest: PayloadDigest): NativeHistoryOriginalResourceV2 =
        when (selector) {
            RecoveryResourceSelector.WholeBranch -> NativeHistoryOriginalResourceV2(1, null, null, preserveHold, originalEvidenceDigest)
            is RecoveryResourceSelector.Kind -> NativeHistoryOriginalResourceV2(2, resourceKind(selector.kind), null, preserveHold, originalEvidenceDigest)
            is RecoveryResourceSelector.Resource -> NativeHistoryOriginalResourceV2(3, resourceKind(selector.resource.kind), selector.resource.resourceId,
                preserveHold, originalEvidenceDigest)
        }
    private fun resourceKind(kind: RecoveryResourceKind): NativeHistoryResourceKindV2 = when (kind) {
        RecoveryResourceKind.STOCK -> NativeHistoryResourceKindV2.STOCK
        RecoveryResourceKind.REFUND_ENTITLEMENT -> NativeHistoryResourceKindV2.REFUND_ENTITLEMENT
        RecoveryResourceKind.DEPOSIT_ENTITLEMENT -> NativeHistoryResourceKindV2.DEPOSIT_ENTITLEMENT
        RecoveryResourceKind.EXCHANGE_OFFSET -> NativeHistoryResourceKindV2.EXCHANGE_OFFSET
        RecoveryResourceKind.CASH_CUSTODY -> NativeHistoryResourceKindV2.CASH_CUSTODY
        RecoveryResourceKind.PO_ALLOWANCE -> NativeHistoryResourceKindV2.PO_ALLOWANCE
        RecoveryResourceKind.SUPPLIER_SETTLEMENT -> NativeHistoryResourceKindV2.SUPPLIER_SETTLEMENT
        RecoveryResourceKind.KITCHEN_CUSTODY -> NativeHistoryResourceKindV2.KITCHEN_CUSTODY
        RecoveryResourceKind.ORDER_CUSTODY -> NativeHistoryResourceKindV2.ORDER_CUSTODY
        RecoveryResourceKind.PURCHASE_CUSTODY -> NativeHistoryResourceKindV2.PURCHASE_CUSTODY
        RecoveryResourceKind.AUTHORIZATION -> NativeHistoryResourceKindV2.AUTHORIZATION
    }
}

/** Data-only hash result. Its public-to-module constructor/finish is not full-history proof. */
internal data class RuntimeHistoryEventCommitmentV2(
    val sequence: Long,
    val digest: PayloadDigest,
    val encodedBytes: Long,
    val bodyDigest: PayloadDigest? = null,
)

/**
 * Streaming commitment. At most one <=64KiB payload chunk
 * (plus bounded framing copies) is hashed at a time. Event bytes are charged as 4+header.size,
 * each 4+mutationRecord.size, and each 4+chunkRecord.size. Thus metadata is not a free bypass
 * around the 2GiB Long ceiling. Prefix chain = H(domain, previous, record kind/index/digest);
 * Finish binds total bytes/counts. Checkpoint events bind the header and body separately,
 * so its header can be authenticated against the native event digest without reading chunks.
 * It does not establish native authenticity, full SQL census, plaintext validity or admission.
 */
internal class RuntimeHistoryEventStreamV2(private val header: RuntimeHistoryEventHeaderV2) {
    private val checkpointHeaderDigest: PayloadDigest?
    private var state: PayloadDigest
    private var encodedBytes: Long
    private var changes = 0
    private var chunks = 0
    private var imageBytes = 0L
    private var finished = false
    init {
        val core = RuntimeHistoryCodecV2.encodeHeaderCommitment(header)
        try {
            val digest = sha256(core)
            val witnessBytes = if (header.checkpoint == null) 0 else RuntimeHistoryCodecV2.BODY_DIGEST_BYTES
            historyCapacityV2(witnessBytes <= RuntimeHistoryProfileV2.MAX_HEADER_BYTES - core.size)
            checkpointHeaderDigest = if (header.checkpoint == null) null else digest
            state = if (checkpointHeaderDigest == null) digest else checkpointBodyStart
            encodedBytes = 4L + core.size + witnessBytes
        } finally { core.fill(0) }
    }

    fun appendMutation(row: RuntimeHistoryRowVersionRowV2) {
        historyShapeV2(!finished && chunks == 0 && changes < header.changeCount && row.sequence == header.sequence && row.ordinal == changes)
        val record = RuntimeHistoryCodecV2.encodeMutation(row)
        try {
            val nextImageBytes = if (row.afterKind == RuntimeHistoryAfterKindV2.IMAGE.tag) {
                historyShapeV2(row.imageOffset == imageBytes)
                historyAddV2(imageBytes, requireNotNull(row.imageBytes).toLong(), header.imageBytes)
            } else imageBytes
            val nextBytes = historyAddV2(encodedBytes, 4L + record.size, RuntimeHistoryProfileV2.MAX_EVENT_BYTES)
            val nextState = chain(1, changes, sha256(record))
            imageBytes = nextImageBytes; encodedBytes = nextBytes; state = nextState; changes++
        } finally { record.fill(0) }
    }

    fun appendChunk(row: RuntimeHistoryChunkRowV2) {
        historyShapeV2(!finished && changes == header.changeCount && imageBytes == header.imageBytes &&
            chunks < header.chunkCount && row.sequence == header.sequence && row.ordinal == chunks)
        row.requireShape()
        val remaining = header.payloadBytes() - chunks.toLong() * RuntimeHistoryProfileV2.MAX_CHUNK_BYTES
        historyShapeV2(row.bytes.size.toLong() == minOf(remaining, RuntimeHistoryProfileV2.MAX_CHUNK_BYTES.toLong()))
        val record = RuntimeHistoryCodecV2.chunkRecord(row.sequence, row.ordinal, row.bytes)
        try {
            val digest = sha256(record)
            historyShapeV2(digest.value == row.digest)
            val nextBytes = historyAddV2(encodedBytes, 4L + record.size, RuntimeHistoryProfileV2.MAX_EVENT_BYTES)
            val nextState = chain(2, chunks, digest)
            encodedBytes = nextBytes; state = nextState; chunks++
        } finally { record.fill(0) }
    }

    fun finish(): RuntimeHistoryEventCommitmentV2 {
        historyShapeV2(!finished && changes == header.changeCount && chunks == header.chunkCount && imageBytes == header.imageBytes)
        val body = if (checkpointHeaderDigest == null) null else state
        header.bodyDigest?.let { historyShapeV2(it == body) }
        val digest = if (body == null) legacyDigest() else RuntimeHistoryCodecV2.checkpointEventDigest(
            checkNotNull(checkpointHeaderDigest), body, header, encodedBytes)
        finished = true
        return RuntimeHistoryEventCommitmentV2(header.sequence, digest, encodedBytes, body)
    }

    private fun legacyDigest(): PayloadDigest {
        val out = HistoryBinaryWriterV2(256)
        try {
            out.text("ukkera.runtime-history/event-finish/v2", 64); out.digest(state)
            out.long(encodedBytes); out.int(changes); out.int(chunks)
            val bytes = out.finish()
            return try { sha256(bytes) } finally { bytes.fill(0) }
        } finally { out.clear() }
    }

    private fun chain(kind: Int, ordinal: Int, digest: PayloadDigest): PayloadDigest {
        val out = HistoryBinaryWriterV2(256)
        try {
            val domain = if (checkpointHeaderDigest == null) "ukkera.runtime-history/event-link/v2"
                else "ukkera.runtime-history/event-link/v3"
            out.text(domain, 64); out.digest(state); out.int(kind); out.int(ordinal); out.digest(digest)
            val bytes = out.finish()
            return try { sha256(bytes) } finally { bytes.fill(0) }
        } finally { out.clear() }
    }
    fun clear() { finished = true } // No payload buffers survive an append or initialization.

    private companion object {
        val checkpointBodyStart = sha256("ukkera.runtime-history/event-body/v3".encodeToByteArray())
    }
}

/** Fixed big-endian integers and explicit length/presence framing, no varints/JSON/coercion. */
internal class HistoryBinaryWriterV2(private val maximum: Int) {
    init { historyShapeV2(maximum > 0); historyCapacityV2(maximum <= RuntimeHistoryProfileV2.MAX_ROW_BYTES) }
    private var buffer = ByteArray(minOf(maximum, 256))
    private var size = 0
    private fun reserve(count: Int) {
        historyShapeV2(count >= 0); historyCapacityV2(count <= maximum - size)
        val needed = size + count
        if (needed > buffer.size) {
            val old = buffer
            buffer = buffer.copyOf(maxOf(needed, minOf(maximum.toLong(), buffer.size.toLong() * 2).toInt()))
            old.fill(0)
        }
    }
    fun byte(value: Int) { historyShapeV2(value in 0..255); reserve(1); buffer[size++] = value.toByte() }
    fun int(value: Int) {
        reserve(4)
        buffer[size++] = (value ushr 24).toByte()
        buffer[size++] = (value ushr 16).toByte()
        buffer[size++] = (value ushr 8).toByte()
        buffer[size++] = value.toByte()
    }
    fun long(value: Long) {
        reserve(8)
        buffer[size++] = (value ushr 56).toByte()
        buffer[size++] = (value ushr 48).toByte()
        buffer[size++] = (value ushr 40).toByte()
        buffer[size++] = (value ushr 32).toByte()
        buffer[size++] = (value ushr 24).toByte()
        buffer[size++] = (value ushr 16).toByte()
        buffer[size++] = (value ushr 8).toByte()
        buffer[size++] = value.toByte()
    }
    fun bytes(value: ByteArray, limit: Int) {
        historyShapeV2(limit >= 0); historyCapacityV2(value.size <= limit && value.size <= maximum - size)
        historyCapacityV2(value.size <= maximum - size - 4)
        int(value.size); reserve(value.size); value.copyInto(buffer, size); size += value.size
    }
    fun text(value: String, limit: Int) {
        historyShapeV2(limit >= 0); historyCapacityV2(value.length <= limit)
        val len = value.length
        var ascii = true
        for (index in 0 until len) {
            val code = value[index].code
            historyShapeV2(code != 0)
            if (code > 0x7f) { ascii = false; break }
        }
        if (ascii) {
            historyCapacityV2(len <= maximum - size && len <= maximum - size - 4)
            int(len); reserve(len)
            for (index in 0 until len) buffer[size++] = value[index].code.toByte()
            return
        }
        historyShapeV2('\u0000' !in value)
        val encoded = try { value.encodeToByteArray(throwOnInvalidSequence = true) } catch (_: Exception) {
            throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        }
        try { bytes(encoded, limit) } finally { encoded.fill(0) }
    }
    fun id(value: DomainId) { text(value.value, 36) }
    fun digest(value: PayloadDigest) {
        reserve(32)
        val raw = value.value
        val nibbles = HEX_NIBBLES
        for (index in 0 until 32) {
            val hi = nibbles[raw[index * 2].code]
            val lo = nibbles[raw[index * 2 + 1].code]
            buffer[size++] = ((hi shl 4) or lo).toByte()
        }
    }
    fun optionalInt(value: Int?) { byte(if (value == null) 0 else 1); value?.let { int(it) } }
    fun optionalLong(value: Long?) { byte(if (value == null) 0 else 1); value?.let { long(it) } }
    fun optionalDigest(value: String?) { byte(if (value == null) 0 else 1); value?.let { digest(PayloadDigest(it)) } }
    fun finish(): ByteArray = buffer.copyOf(size).also { clear() }
    fun clear() { buffer.fill(0); size = 0 }

    private companion object {
        val HEX_NIBBLES = IntArray(128).apply {
            for (c in '0'..'9') this[c.code] = c - '0'
            for (c in 'a'..'f') this[c.code] = 10 + (c - 'a')
        }
    }
}

internal class HistoryBinaryReaderV2(input: ByteArray, maximum: Int) {
    init { historyShapeV2(maximum >= 0); historyCapacityV2(input.size <= maximum && maximum <= RuntimeHistoryProfileV2.MAX_ROW_BYTES) }
    private val buffer = input.copyOf()
    private var at = 0
    private fun need(count: Int) { historyShapeV2(count >= 0 && count <= buffer.size - at) }
    fun byte(): Int { need(1); return buffer[at++].toInt() and 255 }
    fun int(): Int {
        need(4)
        val value = ((buffer[at].toInt() and 0xff) shl 24) or
            ((buffer[at + 1].toInt() and 0xff) shl 16) or
            ((buffer[at + 2].toInt() and 0xff) shl 8) or
            (buffer[at + 3].toInt() and 0xff)
        at += 4
        return value
    }
    fun long(): Long {
        need(8)
        val value = ((buffer[at].toLong() and 0xffL) shl 56) or
            ((buffer[at + 1].toLong() and 0xffL) shl 48) or
            ((buffer[at + 2].toLong() and 0xffL) shl 40) or
            ((buffer[at + 3].toLong() and 0xffL) shl 32) or
            ((buffer[at + 4].toLong() and 0xffL) shl 24) or
            ((buffer[at + 5].toLong() and 0xffL) shl 16) or
            ((buffer[at + 6].toLong() and 0xffL) shl 8) or
            (buffer[at + 7].toLong() and 0xffL)
        at += 8
        return value
    }
    fun bytes(limit: Int): ByteArray {
        historyShapeV2(limit >= 0)
        val count = int(); historyShapeV2(count >= 0); historyCapacityV2(count <= limit); need(count)
        return buffer.copyOfRange(at, at + count).also { at += count }
    }
    fun skipBytes(limit: Int) {
        historyShapeV2(limit >= 0)
        val count = int(); historyShapeV2(count >= 0); historyCapacityV2(count <= limit); need(count)
        at += count
    }
    fun text(limit: Int): String {
        historyShapeV2(limit >= 0)
        val count = int(); historyShapeV2(count >= 0); historyCapacityV2(count <= limit); need(count)
        val start = at
        var ascii = true
        for (index in 0 until count) {
            val b = buffer[start + index].toInt()
            historyShapeV2(b != 0)
            if (b < 0) { ascii = false; break }
        }
        at += count
        if (ascii) return CharArray(count) { buffer[start + it].toInt().toChar() }.concatToString()
        val raw = buffer.copyOfRange(start, start + count)
        return try { historyUtf8V2(raw) } finally { raw.fill(0) }
    }
    fun id(): DomainId { val value = text(36); historyIdV2(value); return DomainId(value) }
    fun digest(): PayloadDigest {
        need(32)
        val chars = CharArray(64)
        var out = 0
        repeat(32) {
            val value = buffer[at++].toInt() and 0xff
            chars[out++] = HEX_CHARS[value ushr 4]
            chars[out++] = HEX_CHARS[value and 0x0f]
        }
        return PayloadDigest(chars.concatToString())
    }
    private fun present(): Boolean = when (byte()) { 0 -> false; 1 -> true; else -> throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED) }
    fun optionalInt(): Int? = if (present()) int() else null
    fun optionalLong(): Long? = if (present()) long() else null
    fun optionalDigest(): String? = if (present()) digest().value else null
    fun end() { historyShapeV2(at == buffer.size) }
    fun clear() { buffer.fill(0); at = buffer.size }

    private companion object {
        val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}
