package com.ukkera.pos.database

import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.NativeHistoryWitnessedPendingChild
import com.ukkera.pos.security.NativeHistoryWitnessedPendingStateNodes
import com.ukkera.pos.security.OriginalNativeHistorySnapshot
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.sha256
import com.ukkera.pos.security.SelfOwnedNativeHistoryCustody
import com.ukkera.pos.security.SelfOwnedNativeHistoryWireV2
import com.ukkera.pos.security.StateTreePointProofResultV1
import com.ukkera.pos.security.StateTreePointProofV1
import com.ukkera.pos.types.OperationId

/** Exact ordinary order writer permissions that can be checked with a bounded committed body. */
internal fun supportsPendingOrderPermission(permission: Permission, reservation: Boolean): Boolean =
    permission.verb == PermissionVerb.PERFORM &&
        (permission.action == SecurityAction.ORDER_CREATE ||
            (reservation && permission.action == SecurityAction.COLLECTION_BEGIN))

/** Diagnostic data about one witnessed and authenticated event body from a pending writer. */
internal class RuntimeHistoryPendingOrderSelection(
    val child: NativeHistoryRecordedHeadV2,
    val mutationCount: Int,
    val payloadBytes: Long,
    val verifiedCurrentRows: Int,
    val verifiedCheckpointPoints: Int,
    val recordDigest: PayloadDigest,
    val action: SecurityAction,
)

/** Point proofs use the locked pager cut. Full body verification and delivery follow actual
 * pager close and native reobservation. The selection carries diagnostic data. */
internal suspend fun selectWitnessedPendingOrder(custody: SelfOwnedNativeHistoryCustody): RuntimeHistoryPendingOrderSelection? {
    var verifiedPoints = 0
    val selected = custody.readWitnessedPendingOrdinaryRoomChild { data, nodes ->
        verifiedPoints = requireWitnessedPendingCheckpoint(data, nodes)
    } ?: return null
    return try { verifyWitnessedPendingOrder(selected, verifiedPoints, reservation = true) } finally { selected.clear() }
}

/** Positive recovery is limited to the witnessed committed order. A known exact parent
 * without the child is ambiguous and remains pending. No startup admission is selected here. */
internal suspend fun settleWitnessedPendingOrder(
    custody: SelfOwnedNativeHistoryCustody,
    reservation: Boolean,
    auditedBegin: RuntimeAuditedPendingBegin? = null,
): OriginalNativeHistorySnapshot? {
    var verifiedPoints = 0
    return custody.settleWitnessedPendingOrdinaryRoomChild(
        verifyState = { data, nodes -> verifiedPoints = requireWitnessedPendingCheckpoint(data, nodes) },
        verifyClosedBody = { data ->
            val selected = verifyWitnessedPendingOrder(data, verifiedPoints, reservation || auditedBegin != null)
            auditedBegin?.requireExact(data.original, selected)
        },
    )
}

private fun requireWitnessedPendingCheckpoint(
    selected: NativeHistoryWitnessedPendingChild,
    nodes: NativeHistoryWitnessedPendingStateNodes,
): Int {
    val original = selected.original
    val pending = checkNotNull(original.record.pending)
    val parent = checkNotNull(original.record.parent)
    val child = RuntimeHistoryRowViewV2(selected.childEvent).event()
    val header = try { requirePendingBoundary(child, pending.child, original) } finally { child.header.fill(0) }
    val root = RuntimeHistoryStateValues.requireRoot(checkNotNull(header.checkpoint))
    val id = checkNotNull(pending.originalIntent.originalOperationId)
    val current = selected.currentRows.map(::RuntimeHistoryRowViewV2)
    val versions = selected.versions
    historyShapeV2(header.changeCount == current.size && current.size == versions.size)

    var checkedPoints = 0
    fun required(key: RuntimeStateTreeKeyV1, expected: ByteArray) {
        val bytes = key.copyBytes()
        try {
            val point = StateTreePointProofV1.readLocated(root.digest, root.byteLength, bytes, nodes::readNode)
            historyShapeV2(point is StateTreePointProofResultV1.Present && point.valueEquals(expected))
            checkedPoints++
        } finally {
            bytes.fill(0)
            expected.fill(0)
        }
    }

    required(RuntimeHistoryStateValues.eventKey(parent.historySequence), parent.historyDigest.value.encodeToByteArray())
    required(RuntimeHistoryStateValues.originalKey(id), RuntimeHistoryStateValues.originalValue(header))
    val journalSequence = HistoryBinaryWriterV2(8)
    try {
        journalSequence.long(header.sequence)
        required(RuntimeHistoryStateValues.journalOperationKey(OperationId(id.value)), journalSequence.finish())
    } finally { journalSequence.clear() }

    for ((ordinal, physical) in versions.withIndex()) {
        val version = RuntimeHistoryRowViewV2(physical).version()
        try {
            val row = current[ordinal]
            requireHistoryAfterRow(version, row, header.scope)
            required(RuntimeHistoryStateValues.capturedKey(row, version.key),
                RuntimeHistoryStateValues.capturedValue(row, PayloadDigest(checkNotNull(version.afterDigest)), header.scope))
            val tip = RuntimeHistoryRowTipRowV2(version.tableTag, version.key, version.version, version.sequence,
                version.ordinal, 0, version.afterRowId, version.afterDigest)
            required(RuntimeHistoryStateValues.rowTipKey(row.table, version.key), RuntimeHistoryStateValues.rowTipValue(tip))
            if (RuntimeHistoryStateValues.hasVersions(row.table)) {
                required(RuntimeHistoryStateValues.versionKey(version.key, version.sequence, version.ordinal),
                    RuntimeHistoryStateValues.versionValue(version))
            }
        } finally { version.key.fill(0) }
    }
    return checkedPoints
}

private fun verifyWitnessedPendingOrder(
    selected: NativeHistoryWitnessedPendingChild,
    verifiedCheckpointPoints: Int,
    reservation: Boolean,
): RuntimeHistoryPendingOrderSelection {
    val original = selected.original
    val parent = checkNotNull(original.record.parent)
    val pending = checkNotNull(original.record.pending)
    val parentRow = RuntimeHistoryRowViewV2(selected.parentEvent).event()
    try { requirePendingBoundary(parentRow, parent, original) }
    finally { parentRow.header.fill(0) }
    val child = pending.child
    val row = RuntimeHistoryRowViewV2(selected.childEvent).event()
    val header = try { requirePendingBoundary(row, child, original) }
    finally { row.header.fill(0) }
    val versions = selected.versions
    val chunks = selected.chunks
    val current = selected.currentRows.map(::RuntimeHistoryRowViewV2)
    historyShapeV2(header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
        header.parentSequence == parent.historySequence && header.parentDigest == parent.historyDigest &&
        header.changeCount == versions.size && header.chunkCount == chunks.size && current.size == versions.size)
    historyCapacityV2(versions.size in 1..NativeHistoryWitnessedPendingChild.MAX_VERSIONS &&
        chunks.size in 1..NativeHistoryWitnessedPendingChild.MAX_CHUNKS)
    val stream = RuntimeHistoryEventStreamV2(header)
    val capsule = RuntimeHistoryCapsule(header)
    try {
        for ((ordinal, physical) in versions.withIndex()) {
            val version = RuntimeHistoryRowViewV2(physical).version()
            try {
                stream.appendMutation(version)
                requireHistoryAfterRow(version, current[ordinal], header.scope)
            } finally { version.key.fill(0) }
        }
        for (physical in chunks) {
            val chunk = RuntimeHistoryRowViewV2(physical).chunk()
            try {
                stream.appendChunk(chunk)
                capsule.append(chunk)
            } finally { chunk.bytes.fill(0) }
        }
        val verified = stream.finish()
        historyShapeV2(verified.digest == child.historyDigest && verified.encodedBytes == row.encodedBytes)
        val intent = capsule.finish()
        val expectedIntent = SelfOwnedNativeHistoryWireV2.encodeIntent(pending.originalIntent)
        try { historyShapeV2(capsule.intent.contentEquals(expectedIntent)) }
        finally { expectedIntent.fill(0) }
        val command = RuntimeCommandAuthorizationEvidenceCodec.decode(capsule.facts)
        val coordinates = original.record.allocation.coordinates
        historyShapeV2(CommandKey(command.commandName, command.commandVersion) == StockStreamingCommandsV2.COLLECTION &&
            command.actionApprovalId == null && command.operationId.value == intent.originalOperationId?.value &&
            command.authorization.actorId == coordinates.firstActorId && command.authorization.deviceId == coordinates.deviceId &&
            supportsPendingOrderPermission(command.requirement.value().permission, reservation))
        requirePendingOrderRecords(current, command, header, parent, child)
        historyShapeV2(verifiedCheckpointPoints >= current.size * 2 + 3)
        return RuntimeHistoryPendingOrderSelection(child, versions.size, header.payloadBytes(),
            current.size, verifiedCheckpointPoints, original.recordDigest, command.requirement.value().permission.action)
    } finally {
        capsule.clear()
        stream.clear()
    }
}

private fun requirePendingOrderRecords(
    current: List<RuntimeHistoryRowViewV2>,
    command: RuntimeCommandAuthorizationEvidenceV1,
    header: RuntimeHistoryEventHeaderV2,
    parent: NativeHistoryRecordedHeadV2,
    child: NativeHistoryRecordedHeadV2,
) {
    val authorization = command.authorization
    val id = command.operationId.value
    val branch = current.single { it.table == RuntimeHistoryTableV2.BRANCH }.branch()
    historyShapeV2(branch.writable && branch.deviceId == authorization.deviceId.value &&
        branch.assignmentId == header.assignmentId.value && branch.epoch == child.commandEpoch &&
        branch.sequence == child.commandSequence && branch.journalHash == child.commandDigest.value &&
        RuntimeHistoryCodecV2.roleCommitment(branch) == child.roleCommitment &&
        RuntimeHistoryCodecV2.recoveryCommitment(branch) == child.recoveryCommitment)
    val operation = current.single { it.table == RuntimeHistoryTableV2.OPERATION }.operation()
    try {
        historyShapeV2(operation.operationId == id && operation.actorId == authorization.actorId.value &&
            operation.command == command.commandName && operation.commandVersion == command.commandVersion &&
            operation.digest == command.semanticDigest.value && operation.outcome == "committed" &&
            operation.authenticationId == authorization.sessionId.value &&
            operation.policyRevision == authorization.policyRevision.value && operation.epoch == child.commandEpoch &&
            operation.sequence == child.commandSequence && operation.resultHash == sha256(operation.result).value)
        val journal = current.single { it.table == RuntimeHistoryTableV2.JOURNAL }.journal()
        try {
            historyShapeV2(journal.operationId == id && journal.sequence == operation.sequence && journal.epoch == operation.epoch &&
                journal.assignmentId == header.assignmentId.value && journal.previousHash == parent.commandDigest.value &&
                journal.hash == child.commandDigest.value && journal.hash == sha256(journal.envelope).value)
        } finally { journal.envelope.fill(0) }
        val audit = current.single { it.table == RuntimeHistoryTableV2.AUDIT }.audit()
        historyShapeV2(audit.operationId == id && audit.kind == "command.committed" && audit.originalActorId == operation.actorId && audit.actorId == operation.actorId &&
            audit.policyRevision == operation.policyRevision && audit.recordedAt == operation.committedAt &&
            audit.digest == command.semanticDigest.value)
        val outbox = current.single { it.table == RuntimeHistoryTableV2.OUTBOX }.outbox()
        try {
            historyShapeV2(outbox.operationId == id && outbox.ordinal == 0 && outbox.kind == "journal.upload" &&
                outbox.bodyHash == sha256(outbox.body).value)
        } finally { outbox.body.fill(0) }
    } finally { operation.result.fill(0) }
}

private fun requirePendingBoundary(
    row: RuntimeHistoryEventRowV2,
    expected: NativeHistoryRecordedHeadV2,
    original: OriginalNativeHistorySnapshot,
): RuntimeHistoryEventHeaderV2 {
    RuntimeHistoryStateValues.requireRoot(RuntimeHistoryCodecV2.authenticateCheckpoint(row, expected))
    val header = row.checkedHeader()
    val allocation = original.record.allocation
    val coordinates = allocation.coordinates
    val attempt = checkNotNull(original.record.attempt).facts
    historyShapeV2(header.scope == coordinates.scope.storageKey() &&
        header.storageId == coordinates.storageInstanceId && header.bindingDigest == allocation.originalNativeBindingDigest &&
        header.originalAllocationDigest == allocation.digest && header.definitionDigest == original.record.definition?.definitionDigest &&
        header.installationAttemptId == attempt.issuedAttemptId && header.installationAttemptSequence == attempt.attemptSequence &&
        header.assignmentId == coordinates.assignmentId)
    return header
}
