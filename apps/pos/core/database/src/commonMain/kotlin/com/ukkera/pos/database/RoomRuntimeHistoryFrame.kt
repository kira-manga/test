package com.ukkera.pos.database

import com.ukkera.pos.security.NativeHistoryCheckpointCommitmentV3

import androidx.room3.Transactor
import androidx.sqlite.SQLiteStatement
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceSelector
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.time.TimeSource

private fun imageRowsExist(tables: List<RuntimeHistoryTableV2>): String =
    tables.joinToString(separator = " UNION ALL ", prefix = "EXISTS(", postfix = ")") {
        "SELECT 1 FROM temp.`__rh_image_${it.tag}`"
    }

private val anyImageRows = imageRowsExist(RuntimeHistoryTableV2.entries.filter { it.application })
private val emptyImageCensusSql = "SELECT $anyImageRows"

private val invalidImageCensusSql = RuntimeHistoryTableV2.entries.filter { it.application }
    .joinToString(separator = " UNION ALL ", prefix = "SELECT EXISTS(", postfix = ")", transform = ::invalidImageCensusArm)

private val boundedPhysicalRowSelections = RuntimeHistoryTableV2.entries.mapNotNull { table ->
    val columns = historyColumnsV2(table)
    if (columns.filter { it.type != RuntimeSqliteTypeV2.INTEGER }.sumOf { it.maximum } >
        NativeHistoryPhysicalReadProfileV2.MAX_ROW_BYTES) return@mapNotNull null
    table to columns.joinToString(",") { column ->
        val name = "`${column.name}`"
        val type = "typeof($name)"
        val expected = column.type.name.lowercase()
        if (column.type == RuntimeSqliteTypeV2.INTEGER) {
            "$type,NULL,CASE WHEN $type='$expected' THEN $name END"
        } else {
            val bytes = "CAST($name AS BLOB)"
            val length = "length($bytes)"
            "$type,$length,CASE WHEN $type='$expected' AND $length BETWEEN ${column.minimum} AND ${column.maximum} THEN $bytes END"
        }
    }
}.toMap()

private fun invalidImageCensusArm(table: RuntimeHistoryTableV2): String {
    val images = "temp.`__rh_image_${table.tag}`"
    val capture = "runtime_history_capture_v2"
    val ordinal = "i.`${NativeHistoryOwnedSqlV2.IMAGE_ORDINAL_COLUMN}`"
    val side = "i.`${NativeHistoryOwnedSqlV2.IMAGE_SIDE_COLUMN}`"
    val rowId = "i.`${NativeHistoryOwnedSqlV2.IMAGE_ROW_ID_COLUMN}`"
    return """
        SELECT 1 WHERE (SELECT count(*) FROM $images) != (
            SELECT COALESCE(sum((beforeRowId IS NOT NULL)+(afterRowId IS NOT NULL)),0)
            FROM $capture WHERE tableTag=${table.tag}
        ) OR EXISTS (
            SELECT 1 FROM $images AS i
            LEFT JOIN $capture AS c ON c.captureOrdinal=$ordinal AND c.tableTag=${table.tag}
            WHERE c.captureOrdinal IS NULL
                OR typeof($ordinal)!='integer' OR typeof($side)!='integer' OR typeof($rowId)!='integer'
                OR $side NOT IN (0,1)
                OR ($side=0 AND (c.beforeRowId IS NULL OR $rowId!=c.beforeRowId))
                OR ($side=1 AND (c.afterRowId IS NULL OR $rowId!=c.afterRowId))
        )
    """.trimIndent()
}

private val protectedAuthTables = listOf(
    RuntimeHistoryTableV2.ACCOUNT,
    RuntimeHistoryTableV2.POLICY,
    RuntimeHistoryTableV2.ADMISSION,
    RuntimeHistoryTableV2.ACCESS,
)
private const val frameInventory = "SELECT count(*), min(frameId)"
private const val frameFrom = " FROM main.runtime_history_write_frame_v2"
private const val frameInventorySql = "$frameInventory,0,0$frameFrom"
private val globallyUnmutatedAuthFrameSql = "$frameInventory," +
    "EXISTS(SELECT 1 FROM main.runtime_history_capture_v2),$anyImageRows$frameFrom"
private val unmutatedAuthTablesFrameSql = "$frameInventory," +
    "EXISTS(SELECT 1 FROM main.runtime_history_capture_v2 WHERE tableTag IN (" +
    protectedAuthTables.joinToString(",") { it.tag.toString() } + "))," +
    imageRowsExist(protectedAuthTables) + frameFrom

/** Every application table whose rows an ordinary business compare or retained pair reads
 * (including the derived stock index). A rooted commit-phase proof is against the frame's
 * unmutated parent root only, so none of these may hold a same-frame capture. */
private val commitPhaseBusinessTables = listOf(
    RuntimeHistoryTableV2.OPERATION,
    RuntimeHistoryTableV2.JOURNAL,
    RuntimeHistoryTableV2.JOURNAL_FRAGMENT,
    RuntimeHistoryTableV2.AGGREGATE,
    RuntimeHistoryTableV2.CLAIM,
    RuntimeHistoryTableV2.STOCK_POSITION,
    RuntimeHistoryTableV2.STOCK_ALLOCATION,
    RuntimeHistoryTableV2.STOCK_RESERVATION,
    RuntimeHistoryTableV2.STOCK_VALUE,
)

private val commitPhaseBusinessCaptureSql = "SELECT EXISTS(SELECT 1 FROM runtime_history_capture_v2 WHERE tableTag IN (" +
    commitPhaseBusinessTables.joinToString(",") { it.tag.toString() } + "))"

private val commitPhaseBusinessImageSql = commitPhaseBusinessTables
    .joinToString(separator = " UNION ALL ", prefix = "SELECT EXISTS(", postfix = ")") {
        "SELECT 1 FROM temp.`__rh_image_${it.tag}`"
    }

/** One real IMMEDIATE frame. The private TEMP images are populated by native-owned triggers,
 * not declarations from handlers. Main capture, ordered images, typed keys and prior row tips
 * must agree before a child is signed. All buffers and SQL stay on this one borrowed loan. */
internal class RoomRuntimeHistoryFrame internal constructor(
    private val owner: RoomRuntimeHistoryOwner,
    internal val connection: Transactor,
    internal val native: SelfOwnedNativeRoomFrame,
) {
    private enum class Phase { NEW, BODY, PREPARING, PREPARED, FINISHED, CLOSED }
    internal val rootedBusinessReads: Boolean get() = owner.rootedBusinessReads
    private var phase = Phase.NEW
    // Wake hint only. The owner publishes it only after actual native COMMITTED
    // settlement; a receiver must still acquire its own fresh protected census.
    internal var containsAdmissionImage: Boolean = false
        private set
    internal lateinit var coroutineContext: CoroutineContext
        private set
    internal val originalParent: NativeHistoryRecordedHeadV2 get() = checkNotNull(native.original.record.parent)
    internal val originalBinding: SelfOwnedNativeOriginalBinding get() = native.original.nativeOriginalBinding
    internal val originalInstallationId: DomainId get() = native.original.record.allocation.coordinates.installationId
    internal val originalAuthority: AuthorityIdentity get() = native.original.record.allocation.coordinates.let {
        AuthorityIdentity(it.assignmentId, it.deviceId, checkNotNull(native.original.record.definition).definition.authorityEpoch)
    }
    private val coordinates = native.original.record.allocation.coordinates
    private val scopeKey = coordinates.scope.storageKey()
    private val pointBranchProofs = RuntimeStateTreeCodecV1.PointBranchProofs()
    private val checkpointPointNodes = RoomRuntimeHistoryStateNodes(connection, pointBranchProofs, frameCacheEnabled = true)
    private var closedSourceReadDepth = 0
    private class CheckpointVersionKey(val tableTag: Int, val key: ByteArray) {
        override fun equals(other: Any?): Boolean =
            other is CheckpointVersionKey && tableTag == other.tableTag && key.contentEquals(other.key)
        override fun hashCode(): Int = 31 * tableTag + key.contentHashCode()
    }
    private class CachedLatestVersion(val storedKey: CheckpointVersionKey, val version: RuntimeHistoryRowVersionRowV2?)
    private data class ChunkKey(val sequence: Long, val ordinal: Int)
    private var cachedOriginalStateRoot: RuntimeStateTreeRootV1? = null
    private val cachedCheckpointEvents = linkedMapOf<Long, RuntimeHistorySelectedEventV2>()
    private val latestVersionByKey = linkedMapOf<CheckpointVersionKey, CachedLatestVersion>()
    private val cachedHistoryChunks = linkedMapOf<ChunkKey, RuntimeHistoryChunkRowV2>()
    private val recordedPaymentSharedCache = RoomClosedRejectedOriginalSources.SharedRecordedPaymentCache()

    private fun clearClosedSourceReadCaches() {
        cachedOriginalStateRoot = null
        cachedCheckpointEvents.clear()
        latestVersionByKey.forEach { (k, v) ->
            k.key.fill(0)
            v.version?.key?.fill(0)
        }
        latestVersionByKey.clear()
        cachedHistoryChunks.values.forEach { it.bytes.fill(0) }
        cachedHistoryChunks.clear()
        recordedPaymentSharedCache.clear()
    }

    private suspend fun checkpointStateRoot(): RuntimeStateTreeRootV1 {
        if (closedSourceReadDepth > 0) {
            cachedOriginalStateRoot?.let { return it }
            return RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(originalParent)).also {
                cachedOriginalStateRoot = it
            }
        }
        return RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(originalParent))
    }
    private var view: TransactionView? = null
    private var writerActor: DomainId? = null
    private var securityTransaction: RoomLocalSecurityTransaction? = null
    private var nativeRecordedPaymentReader: TransactionView? = null
    private var originalInvocation: NativeOriginalIntakeInvocation? = null
    private var originalLease: NativeOriginalRetainedLease? = null
    private var originalStore: AtomicMasterStore? = null
    private var requestId = native.frameId
    private var requestDigest = native.original.recordDigest
    private var operationId: DomainId? = null
    private var actorId: DomainId? = null
    private var purpose = RuntimeWritePurposeV2.PROVISIONING
    private var resources = emptyList<NativeHistoryOriginalResourceV2>()
    private val dependencyRows = mutableListOf<ByteArray>()
    private var dependencyBytes = 0L
    private var definitionBytes: ByteArray? = null
    private var factBytes: ByteArray? = null
    private var installationReceipt: LocalBranchInstallationReceiptV2? = null
    private var throttleEvidence: RuntimeThrottleEvidenceV1? = null
    private var authenticationCapture: RuntimeAuthenticationCapture? = null
    private var authenticationEvidence: RuntimeAuthenticationEvidenceV1? = null
    private var commandAuthorizationCapture: RuntimeCommandAuthorizationCapture? = null
    private var approvalAttemptCompletion = false
    private var approvalIssuanceCapture: RuntimeActionApprovalIssuanceCapture? = null
    private var approvalIssuanceEvidence: RuntimeActionApprovalIssuanceEvidenceV1? = null
    private var approvalRetirementCapture: RuntimeActionApprovalRetirementCapture? = null
    private var approvalRetirementEvidence: RuntimeActionApprovalRetirementEvidenceV1? = null
    private var serialPublicationCapture: RuntimeSerialPublicationRequestCapture? = null
    private var serialPublicationEvidence: RuntimeSerialPublicationRequestEvidenceV1? = null
    private var serialPublicationOrigin: NativeSerialPrivateRequestCapsuleV1? = null
    private var masterLifecycleEvidence: RuntimeMasterLifecycleEvidenceV1? = null
    private var approvalUseCapture: RuntimeActionApprovalUseCapture? = null
    private var sessionRevocationCapture: RuntimeSessionRevocationHistoryCapture? = null
    private var sessionRevocationEvidence: RuntimeSessionRevocationHistoryEvidence? = null
    private var employeePolicyUpdateCapture: RuntimeEmployeePolicyUpdateCapture? = null
    private var employeePolicyUpdateEvidence: RuntimeEmployeePolicyUpdateEvidenceV1? = null
    private var administrationCancellationCapture: RuntimeAdministrationCancellationCapture? = null
    private var administrationCancellationEvidence: RuntimeAdministrationCancellationEvidenceV1? = null
    private var employeeCreationCancellationCapture: RuntimeEmployeeCreationCancellationCapture? = null
    private var employeeCreationCancellationEvidence: RuntimeEmployeeCreationCancellationEvidenceV1? = null
    private var employeeCreationCancellationPreparedIntentDigest: PayloadDigest? = null
    private var deviceRevocationCapture: RuntimeDeviceRevocationCapture? = null
    private var deviceRevocationEvidence: RuntimeDeviceRevocationEvidenceV1? = null
    private var additionalDeviceRevocationCapture: RuntimeAdditionalDeviceRevocationCapture? = null
    private var additionalDeviceRevocationEvidence: RuntimeAdditionalDeviceRevocationEvidence? = null
    private var employeeCreationCapture: RuntimeDelegatedEmployeeCreationCapture? = null
    private var employeeCreationEvidence: RuntimeDelegatedEmployeeCreationEvidenceV1? = null
    private var employeeCreationPreparedIntentDigest: PayloadDigest? = null
    private var employeeProvisioningCapture: RuntimeEmployeeProvisioningCapture? = null
    private var employeeProvisioningEvidence: LocalEmployeeEnrollmentEffectEvidence? = null
    private var employeeProvisioningNative: NativeEmployeeProvisioningFrame? = null
    private var employeePolicyActivationCapture: RuntimeEmployeePolicyActivationCapture? = null
    private var employeePolicyActivationEvidence: LocalEmployeePolicyActivationEffectEvidence? = null
    private var employeePolicyActivationNative: NativeEmployeePolicyActivationFrame? = null
    private var deviceAdmissionCapture: RuntimeDeviceAdmissionCapture? = null
    private var deviceAdmissionEvidence: NativeDeviceAdmissionEffectProof? = null
    private var deviceAdmissionNative: NativeDeviceAdmissionFrame? = null
    private var nativeOriginalCapture: RuntimeNativeOriginalImportCapture? = null
    private var nativeOriginalSettlementCandidate: NativeOriginalSettlementCandidate? = null
    private var zeroWritePrepared = false
    private var finalDeadline: NativeHistoryFinalDeadlineDeclaration? = null
    private var finalDeadlineCaptured = false
    private var businessPublications: NativeCompanyBusinessPublicationObservation? = null
    private var authenticatedParentCheckpoint: RuntimeHistoryStateCheckpoint? = null
    private var receiptMembershipDelta: RuntimeRetailCustomerReceiptMembershipDelta? = null
    private var receiptMembershipChild: NativeHistoryRecordedHeadV2? = null
    private var receiptMembershipCheckpointRoot: RuntimeStateTreeRootV1? = null
    private var receiptMembershipSelections: MutableList<RuntimeRetailCustomerReceiptMembershipSelection>? = mutableListOf()
    private var entered = false

    internal suspend fun enterTransaction(context: CoroutineContext) {
        check(phase == Phase.NEW && !entered && connection.inTransaction())
        owner.requireFrame(this, connection)
        context.ensureActive(); coroutineContext = context; entered = true
        check(scalar("SELECT count(*) FROM runtime_history_write_frame_v2") == 0L &&
            scalar("SELECT count(*) FROM runtime_history_capture_v2") == 0L)
        requireEmptyImages()
        val parent = native.original.record.parent
        if (parent == null) check(scalar("SELECT count(*) FROM runtime_history_head_v2") == 0L)
        else {
            connection.usePrepared("SELECT sequence,eventDigest,commandEpoch,commandSequence,commandDigest FROM runtime_history_head_v2 WHERE singleton=1") {
                check(it.step() && it.getLong(0) == parent.historySequence && it.getText(1) == parent.historyDigest.value &&
                    it.getLong(2) == parent.commandEpoch && it.getLong(3) == parent.commandSequence && it.getText(4) == parent.commandDigest.value && !it.step())
            }
            if (native.original.record.issuerAcknowledgement != null) {
                // All current branch authority and recovery observations borrow this
                // SQLite transaction. Authenticate its actual starting row once.
                val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
                val branch = readPhysicalRow(RuntimeHistoryTableV2.BRANCH, "rowid",
                    " FROM main.branch_authority WHERE scope=?", listOf(coordinates.scope.storageKey()))
                try {
                    val key = RuntimeHistoryRowCodecV2.key(branch)
                    try {
                        RuntimeHistoryStateValues.requirePhysicalRow(root, checkpointPointNodes,
                            RuntimeHistoryTableV2.BRANCH, key, branch)
                    } finally { key.fill(0) }
                } finally { branch.clear() }
            }
        }
        // This frame row is removed before native pending/final sample. No persistent boundary
        // contains a writable frame, capture rows or TEMP-only evidence required for replay.
        execute("INSERT INTO runtime_history_write_frame_v2 VALUES(1,?,?,?,?,?,?,?,?)", listOf(native.frameId.value,
            native.frameId.value,purpose.tag,if (parent == null) 1 else 2,parent?.historySequence ?: 0L,
            (parent?.historyDigest ?: native.original.record.allocation.digest).value,(parent?.historySequence ?: 0L)+1,
            requestDigest.value))
        phase = Phase.BODY
    }
    internal fun bindView(value: TransactionView, context: CoroutineContext, principal: LocalEmployeePrincipal) {
        body(); check(view == null || view === value); check(context == coroutineContext)
        check(employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null && administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null)
        check(principal.scope==coordinates.scope && (writerActor==null || writerActor==principal.actorId))
        view = value; writerActor=principal.actorId
    }
    internal fun permitsReservationActor(actor: DomainId): Boolean =
        phase==Phase.BODY && view!=null && originalInvocation==null && writerActor==actor
    internal suspend fun reservedOperation(operation: OperationId): FutureOperationReservation? {
        body(); check(writerActor!=null && originalInvocation==null)
        // The original view performs storage-class/byte-count/hash preflight and records
        // the actual dependency; the immutable reservation codec checks every fixed field.
        return checkNotNull(view).reservedOperation(operation)
    }
    internal fun bindSecurity(value: RoomLocalSecurityTransaction) {
        body(); check(securityTransaction == null); securityTransaction = value
    }
    internal fun captureCommand(request: MutationRequest, principal: LocalEmployeePrincipal, digest: PayloadDigest,
        affected: Set<RecoveryResourceKey>, applied: Boolean, requirement: AuthorizationRequirement,
        authorization: AuthorizedAction, mustCommitBefore: UtcInstant?, foodCheckScalarRefusal: Boolean = false) {
        body(); requireNoApprovalRetirement(); check(principal.scope == coordinates.scope && writerActor == principal.actorId &&
            originalInvocation == null && commandAuthorizationCapture == null && finalDeadline == null && !finalDeadlineCaptured &&
            sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null)
        check(applied || mustCommitBefore == null)
        check(!foodCheckScalarRefusal || !applied && request.command == StockStreamingCommandsV2.FOOD)
        check(applied || request.command != StockStreamingCommandsV2.FOOD || foodCheckScalarRefusal)
        commandAuthorizationCapture = RuntimeCommandAuthorizationCapture.capture(request, principal, digest, requirement,
            authorization, checkNotNull(view).captureRuntimeCommandAuthorization(this, principal), applied)
        if (request.actionApprovalId != null) {
            val approval = checkNotNull(view).captureRuntimeApprovalUse(this, principal, applied)
            check(approvalUseCapture === approval && approval.issued.record.approvalId == request.actionApprovalId &&
                approval.issued.record.requirement == requirement && authorization.approverId == approval.approver.actorId)
        } else check(approvalUseCapture == null)
        requestId = DomainId(request.operationId.value); operationId = requestId; actorId = principal.actorId; requestDigest = digest
        purpose = if (applied) RuntimeWritePurposeV2.COMMAND_APPLY else RuntimeWritePurposeV2.COMMAND_REJECT
        finalDeadline = mustCommitBefore?.let { NativeHistoryFinalDeadlineDeclaration(requestId, checkNotNull(operationId), digest, it) }
        resources = affected.sortedWith(compareBy({ it.kind.name }, { it.resourceId.value })).map {
            RuntimeHistoryCodecV2.originalResource(RecoveryResourceSelector.Resource(it), true, digest)
        }
        recordDependency(listOf("command",request.command.name,request.command.version.toString(),principal.actorId.value,
            principal.authenticationId.value,principal.deviceId.value,principal.sessionId.value,principal.generation.value.toString(),digest.value))
        if (foodCheckScalarRefusal) {
            // Only the kernel's real closed FOOD rejection opt-in supplies this flag. The
            // existing dependency format distinguishes newly qualified refusals from old
            // incompatible originals; it supplies no source, employee or current authority.
            recordDependency(listOf(RuntimeHistoricalFoodCheckRejectionProfile.MARKER, request.operationId.value,
                digest.value, originalParent.historySequence.toString(), originalParent.historyDigest.value))
        }
    }
    internal fun captureSecurityPurpose(value: RuntimeWritePurposeV2, actor: DomainId? = null, request: DomainId? = null,
        contentDigest: PayloadDigest? = null) {
        body(); requireNoApprovalRetirement()
        check(sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null)
        check(authenticationCapture == null && (authenticationEvidence == null ||
            value == purpose && actor == actorId && request == requestId && contentDigest == null))
        if (throttleEvidence != null && value != purpose) {
            throttleEvidence = null
            requestDigest = native.original.recordDigest
        }
        purpose = value; actorId = actor; request?.let { requestId = it }
        contentDigest?.let { requestDigest = it }
    }
    internal fun captureThrottle(evidence: RuntimeThrottleEvidenceV1) {
        body(); requireNoApprovalRetirement(); check(throttleEvidence == null && evidence.scope == coordinates.scope && operationId == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null)
        evidence.validate()
        throttleEvidence = evidence
        purpose = evidence.purpose; actorId = evidence.actorId; requestId = evidence.attemptId
        val bytes = RuntimeThrottleEvidenceCodec.encode(evidence)
        try { requestDigest = sha256(bytes) } finally { bytes.fill(0) }
    }
    internal fun captureApprovalAttempt() {
        body(); requireNoApprovalRetirement(); check(!approvalAttemptCompletion && approvalIssuanceCapture == null && approvalIssuanceEvidence == null &&
            approvalUseCapture == null && commandAuthorizationCapture == null && originalInvocation == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null)
        val throttle = checkNotNull(throttleEvidence)
        check(throttle.outcome == CredentialAttemptOutcome.MATCH && throttle.denial == null)
        approvalAttemptCompletion = true
    }
    internal fun beginApprovalIssuance(capture: RuntimeActionApprovalIssuanceCapture) {
        body(); requireNoApprovalRetirement()
        check(approvalAttemptCompletion && securityTransaction != null && approvalIssuanceCapture == null &&
            approvalIssuanceEvidence == null && approvalUseCapture == null && operationId == null &&
            authenticationCapture == null && authenticationEvidence == null && commandAuthorizationCapture == null &&
            sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null &&
            employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null && originalInvocation == null &&
            capture.requestor.scope == coordinates.scope && capture.images.isEmpty())
        val throttle = checkNotNull(throttleEvidence)
        check(throttle.actorId == capture.approver.actorId && throttle.deviceId == capture.approver.deviceId &&
            throttle.dependencies.account == capture.approver.dependencies.account &&
            throttle.dependencies.policy == capture.approver.dependencies.policy &&
            throttle.dependencies.admission == capture.approver.dependencies.admission)
        approvalIssuanceCapture = capture
        purpose = RuntimeWritePurposeV2.APPROVAL_ISSUE; actorId = capture.requestor.actorId
        requestId = capture.approval.record.approvalId; requestDigest = checkNotNull(capture.approval.issueRequestDigest)
        resources = emptyList()
    }
    internal fun completeApprovalIssuance(capture: RuntimeActionApprovalIssuanceCapture) {
        body(); check(approvalIssuanceCapture === capture && approvalIssuanceEvidence == null)
        approvalIssuanceEvidence = capture.evidence(checkNotNull(throttleEvidence), native.original.recordDigest)
        approvalIssuanceCapture = null
    }
    /** Complete native startup admission and this owner's contiguous, serialized loans are
     * prerequisites even for a nullable tombstone read. A copied or omitted native tail cannot
     * acquire this actual frame; no point-query fallback manufactures an unused approval. */
    internal fun requireApprovalRetirementHistory() {
        body()
        check(owner.permitsHeldResults && view != null && writerActor != null && originalInvocation == null &&
            native.original.record.pending == null && native.original.record.receipt != null &&
            native.original.record.parent != null && native.original.record.parent == owner.originalRecord.record.parent &&
            native.original.record.allocation.digest == owner.originalRecord.record.allocation.digest)
    }

    /** Authenticate one current protected row or proved absence directly against this
     * actual native frame's settled checkpoint root.
     * Ties the exact native physical row to the DAO envelope used for AEAD opening. */
    internal suspend fun verifySettledProtectedAuthRow(
        key: ProtectedLocalRecordKey,
        expected: LocalEnvelope?,
        requireGloballyUnmutated: Boolean,
    ) {
        verifySettledProtectedAuthRows(listOf(key to expected), requireGloballyUnmutated)
    }

    /** The bounded selection is read from this writer and every physical row is checked
     * before any selected envelope can reach protected storage. */
    internal suspend fun verifySettledProtectedAuthRows(
        selected: List<Pair<ProtectedLocalRecordKey, LocalEnvelope?>>,
        requireGloballyUnmutated: Boolean,
    ) {
        historyShapeV2(selected.size in 1..4 && selected.map { it.first }.toSet().size == selected.size)
        val parent = requireSettledProtectedAuthLane(requireGloballyUnmutated)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        val commitments = selected.map { (key, envelope) ->
            readSettledProtectedAuthCommitment(key, envelope, requireGloballyUnmutated)
        }
        RuntimeHistoryStateValues.requireProtectedPhysicalRows(root, checkpointPointNodes, commitments)
        check(requireSettledProtectedAuthLane(requireGloballyUnmutated) == parent)
    }

    private suspend fun readSettledProtectedAuthCommitment(
        key: ProtectedLocalRecordKey,
        expected: LocalEnvelope?,
        requireGloballyUnmutated: Boolean,
    ): RuntimeHistoryStateValues.PhysicalRowCommitment {
        val table = RuntimeHistoryTableV2.entries.single { it.protectedTable == key.table }
        val idColumn = table.keyColumns[1]
        val dimension = (key as? ProtectedLocalRecordKey.Throttle)?.dimensionKey
        historyShapeV2(key.scope == coordinates.scope)
        // The borrowed command authorization lane admits writes outside its four tables.
        // Extra protected reads are enabled only on the stronger, pre-write loan.
        if (!requireGloballyUnmutated) {
            historyShapeV2(table == RuntimeHistoryTableV2.ACCOUNT || table == RuntimeHistoryTableV2.POLICY ||
                table == RuntimeHistoryTableV2.ADMISSION || table == RuntimeHistoryTableV2.ACCESS)
        }
        val packedKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(table, key.scope, key.recordId, dimension)
        val parameters = listOf(key.scope.storageKey(), key.recordId.value) + listOfNotNull(dimension)
        val selection = " FROM main.`${table.sqlName}` WHERE " + table.keyColumns.joinToString(" AND ") { "`$it`=?" }
        return try {
            if (expected == null) {
                requireZeroRows(selection, parameters)
                RuntimeHistoryStateValues.physicalRowCommitment(table, packedKey, null)
            } else {
                val physical = readPhysicalRow(table, "rowid", selection, parameters)
                try {
                    requirePhysicalMatchesEnvelope(table, idColumn, dimension, physical, expected)
                    RuntimeHistoryStateValues.physicalRowCommitment(table, packedKey, physical)
                } finally {
                    physical.clear()
                }
            }
        } finally {
            packedKey.fill(0)
        }
    }

    /** Authenticate one current protected row or absence AFTER same-frame writes on this
     * actual native writer transaction. Keys with no trigger capture in this frame are
     * verified directly against the native settled checkpoint root; keys mutated in this
     * frame must chain their first BEFORE image (or absence) to the settled root, preserve
     * ordered BEFORE/AFTER continuity across every same-frame capture, and match their
     * latest AFTER image (or tombstone) to the current SQL row and DAO envelope. */
    internal suspend fun verifyCurrentFrameProtectedAuthRow(
        key: ProtectedLocalRecordKey,
        expected: LocalEnvelope?,
    ) {
        val table = RuntimeHistoryTableV2.entries.singleOrNull { it.protectedTable == key.table }
            ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        val dimension = (key as? ProtectedLocalRecordKey.Throttle)?.dimensionKey
        historyShapeV2(
            table.application && table.protectedTable != null && key.scope == coordinates.scope &&
                (table == RuntimeHistoryTableV2.THROTTLE) == (dimension != null) &&
                table.keyColumns.size == (if (dimension == null) 2 else 3),
        )
        val idColumn = table.keyColumns[1]
        val parent = requireProtectedAuthFrameActive()
        val captureCountForTable = requireTableCaptureAndImageIntegrity(table, dimension)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        val nodes = RoomRuntimeHistoryStateNodes(connection)
        val packedKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(table, key.scope, key.recordId, dimension)
        val parameters = listOf(key.scope.storageKey(), key.recordId.value) + listOfNotNull(dimension)
        val selection = " FROM main.`${table.sqlName}` WHERE " + table.keyColumns.joinToString(" AND ") { "`$it`=?" }
        try {
            val ordinals = matchingCaptureOrdinals(table, key.scope, key.recordId, dimension)
            if (ordinals.isEmpty()) {
                if (expected == null) {
                    requireZeroRows(selection, parameters)
                    RuntimeHistoryStateValues.requirePhysicalRow(root, nodes, table, packedKey, null)
                } else {
                    val physical = readPhysicalRow(table, "rowid", selection, parameters)
                    try {
                        RuntimeHistoryStateValues.requirePhysicalRow(root, nodes, table, packedKey, physical)
                        requirePhysicalMatchesEnvelope(table, idColumn, dimension, physical, expected)
                    } finally {
                        physical.clear()
                    }
                }
            } else {
                var previousOrdinal = 0L
                var previousAfterExisted = false
                var previousAfterRowId: Long? = null
                var previousAfterDigest: PayloadDigest? = null
                for ((index, ordinal) in ordinals.withIndex()) {
                    currentCoroutineContext().ensureActive()
                    historyShapeV2(ordinal > previousOrdinal)
                    val captured = readCapture(ordinal)
                    historyShapeV2(
                        captured.captureOrdinal == ordinal &&
                            captured.frameId == native.frameId.value &&
                            captured.tableTag == table.tag,
                    )
                    val kind = RuntimeHistoryMutationKindV2.fromTag(captured.mutationKind)
                    var beforeImage: NativeHistoryPhysicalRowV2? = null
                    var afterImage: NativeHistoryPhysicalRowV2? = null
                    try {
                        val before = if (captured.beforeRowId != null) readImage(table, ordinal, 0).also { beforeImage = it } else null
                        val after = if (captured.afterRowId != null) readImage(table, ordinal, 1).also { afterImage = it } else null
                        historyShapeV2(before?.rowId == captured.beforeRowId && after?.rowId == captured.afterRowId)
                        requireCapturedKeys(captured, before, after)
                        before?.let {
                            val beforeKey = RuntimeHistoryRowCodecV2.key(it)
                            try { historyShapeV2(beforeKey.contentEquals(packedKey)) } finally { beforeKey.fill(0) }
                        }
                        after?.let {
                            val afterKey = RuntimeHistoryRowCodecV2.key(it)
                            try { historyShapeV2(afterKey.contentEquals(packedKey)) } finally { afterKey.fill(0) }
                        }
                        if (index == 0) {
                            RuntimeHistoryStateValues.requirePhysicalRow(root, nodes, table, packedKey, before)
                        } else if (!previousAfterExisted) {
                            historyShapeV2(kind == RuntimeHistoryMutationKindV2.INSERT && before == null && after != null)
                        } else {
                            historyShapeV2(
                                before != null && before.rowId == previousAfterRowId &&
                                    RuntimeHistoryRowCodecV2.rowDigest(before) == previousAfterDigest,
                            )
                        }
                        previousOrdinal = ordinal
                        previousAfterExisted = after != null
                        previousAfterRowId = after?.rowId
                        previousAfterDigest = after?.let(RuntimeHistoryRowCodecV2::rowDigest)
                        if (index == ordinals.lastIndex) {
                            if (after == null) {
                                historyShapeV2(expected == null)
                                requireZeroRows(selection, parameters)
                            } else {
                                val actualExpected = expected
                                    ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
                                val current = readPhysicalRow(table, "rowid", selection, parameters)
                                try {
                                    val currentKey = RuntimeHistoryRowCodecV2.key(current)
                                    try { historyShapeV2(currentKey.contentEquals(packedKey)) } finally { currentKey.fill(0) }
                                    historyShapeV2(
                                        current.table == table && current.rowId == after.rowId &&
                                            RuntimeHistoryRowCodecV2.rowDigest(current) == previousAfterDigest,
                                    )
                                    requirePhysicalMatchesEnvelope(table, idColumn, dimension, current, actualExpected)
                                } finally {
                                    current.clear()
                                }
                            }
                        }
                    } finally {
                        beforeImage?.clear()
                        afterImage?.clear()
                    }
                }
            }
        } finally {
            packedKey.fill(0)
        }
        check(requireProtectedAuthFrameActive() == parent)
        check(scalar("SELECT count(*) FROM runtime_history_capture_v2 WHERE tableTag=${table.tag}") == captureCountForTable)
    }

    private fun requirePhysicalMatchesEnvelope(
        table: RuntimeHistoryTableV2,
        idColumn: String,
        dimension: String?,
        physical: NativeHistoryPhysicalRowV2,
        expected: LocalEnvelope,
    ) {
        val row = RuntimeHistoryRowViewV2(physical)
        historyShapeV2(
            row.text("scope") == expected.scope &&
                row.text(idColumn) == expected.recordId &&
                expected.dimensionKey == dimension &&
                (dimension == null || row.text("dimensionKey") == dimension) &&
                expected.loginKey == (if (table == RuntimeHistoryTableV2.CONFIGURATION) row.text("loginKey") else null) &&
                row.int("schemaVersion") == expected.schemaVersion &&
                row.int("formatVersion") == expected.formatVersion &&
                row.text("algorithm") == expected.algorithm &&
                row.number("revision") == expected.revision &&
                row.text("keyId") == expected.keyId,
        )
        val nonce = row.bytes("nonce")
        try { historyShapeV2(nonce.contentEquals(expected.nonce)) } finally { nonce.fill(0) }
        val ciphertext = row.bytes("ciphertextAndTag")
        try { historyShapeV2(ciphertext.contentEquals(expected.ciphertextAndTag)) } finally { ciphertext.fill(0) }
    }

    private suspend fun requireZeroRows(selection: String, parameters: List<String>) {
        val count = connection.usePrepared("SELECT count(*)$selection") { statement ->
            parameters.forEachIndexed { index, value -> statement.bindText(index + 1, value) }
            check(statement.step() && statement.getColumnType(0) == 1)
            statement.getLong(0).also { check(!statement.step()) }
        }
        historyShapeV2(count == 0L)
    }

    private suspend fun requireTableCaptureAndImageIntegrity(
        table: RuntimeHistoryTableV2,
        dimension: String?,
    ): Long {
        val totalCaptures = scalar("SELECT count(*) FROM runtime_history_capture_v2")
        historyCapacityV2(totalCaptures <= RuntimeHistoryProfileV2.MAX_CHANGES)
        if (totalCaptures > 0L) {
            val validKinds = "${RuntimeHistoryMutationKindV2.INSERT.tag}," +
                "${RuntimeHistoryMutationKindV2.UPDATE.tag},${RuntimeHistoryMutationKindV2.DELETE.tag}"
            connection.usePrepared(
                "SELECT count(*) FROM runtime_history_capture_v2 WHERE typeof(captureOrdinal)!='integer' " +
                    "OR captureOrdinal<1 OR captureOrdinal>? OR typeof(frameId)!='text' OR frameId!=? " +
                    "OR typeof(tableTag)!='integer' OR typeof(mutationKind)!='integer' OR mutationKind NOT IN ($validKinds)",
            ) { statement ->
                statement.bindLong(1, totalCaptures)
                statement.bindText(2, native.frameId.value)
                check(statement.step() && statement.getColumnType(0) == 1 && statement.getLong(0) == 0L && !statement.step())
            }
        }
        val beforeKey3Check = if (dimension != null) {
            "typeof(beforeKey3Text)!='blob' OR beforeKey3Integer IS NOT NULL"
        } else {
            "beforeKey3Text IS NOT NULL OR beforeKey3Integer IS NOT NULL"
        }
        val afterKey3Check = if (dimension != null) {
            "typeof(afterKey3Text)!='blob' OR afterKey3Integer IS NOT NULL"
        } else {
            "afterKey3Text IS NOT NULL OR afterKey3Integer IS NOT NULL"
        }
        val malformedTableCaptures = scalar(
            "SELECT count(*) FROM runtime_history_capture_v2 WHERE tableTag=${table.tag} AND (" +
                "(beforeRowId IS NULL AND (beforeKey1 IS NOT NULL OR beforeKey2Text IS NOT NULL OR beforeKey2Integer IS NOT NULL OR beforeKey3Text IS NOT NULL OR beforeKey3Integer IS NOT NULL)) OR " +
                "(beforeRowId IS NOT NULL AND (typeof(beforeRowId)!='integer' OR typeof(beforeKey1)!='blob' OR typeof(beforeKey2Text)!='blob' OR beforeKey2Integer IS NOT NULL OR $beforeKey3Check)) OR " +
                "(afterRowId IS NULL AND (afterKey1 IS NOT NULL OR afterKey2Text IS NOT NULL OR afterKey2Integer IS NOT NULL OR afterKey3Text IS NOT NULL OR afterKey3Integer IS NOT NULL)) OR " +
                "(afterRowId IS NOT NULL AND (typeof(afterRowId)!='integer' OR typeof(afterKey1)!='blob' OR typeof(afterKey2Text)!='blob' OR afterKey2Integer IS NOT NULL OR $afterKey3Check)) OR " +
                "(mutationKind=${RuntimeHistoryMutationKindV2.INSERT.tag} AND (beforeRowId IS NOT NULL OR afterRowId IS NULL)) OR " +
                "(mutationKind=${RuntimeHistoryMutationKindV2.UPDATE.tag} AND (beforeRowId IS NULL OR afterRowId IS NULL OR beforeRowId!=afterRowId OR beforeKey1!=afterKey1 OR beforeKey2Text!=afterKey2Text OR beforeKey3Text IS NOT afterKey3Text)) OR " +
                "(mutationKind=${RuntimeHistoryMutationKindV2.DELETE.tag} AND (beforeRowId IS NULL OR afterRowId IS NOT NULL))" +
                (if (table.immutable) " OR mutationKind!=${RuntimeHistoryMutationKindV2.INSERT.tag}" else "") +
                ")",
        )
        historyShapeV2(malformedTableCaptures == 0L)
        val captureCountForTable = scalar("SELECT count(*) FROM runtime_history_capture_v2 WHERE tableTag=${table.tag}")
        val expectedImages = scalar(
            "SELECT COALESCE(sum((beforeRowId IS NOT NULL)+(afterRowId IS NOT NULL)),0) " +
                "FROM runtime_history_capture_v2 WHERE tableTag=${table.tag}",
        )
        val ordinalColumn = NativeHistoryOwnedSqlV2.IMAGE_ORDINAL_COLUMN
        val sideColumn = NativeHistoryOwnedSqlV2.IMAGE_SIDE_COLUMN
        val rowIdColumn = NativeHistoryOwnedSqlV2.IMAGE_ROW_ID_COLUMN
        historyShapeV2(scalar("SELECT count(*) FROM temp.`__rh_image_${table.tag}`") == expectedImages)
        historyShapeV2(
            scalar(
                "SELECT count(*) FROM temp.`__rh_image_${table.tag}` AS i " +
                    "LEFT JOIN runtime_history_capture_v2 AS c ON c.captureOrdinal=i.`$ordinalColumn` AND c.tableTag=${table.tag} " +
                    "WHERE c.captureOrdinal IS NULL OR typeof(i.`$ordinalColumn`)!='integer' OR typeof(i.`$sideColumn`)!='integer' OR typeof(i.`$rowIdColumn`)!='integer' " +
                    "OR i.`$sideColumn` NOT IN (0,1) OR (i.`$sideColumn`=0 AND (c.beforeRowId IS NULL OR i.`$rowIdColumn`!=c.beforeRowId)) " +
                    "OR (i.`$sideColumn`=1 AND (c.afterRowId IS NULL OR i.`$rowIdColumn`!=c.afterRowId))",
            ) == 0L,
        )
        return captureCountForTable
    }

    private suspend fun matchingCaptureOrdinals(
        table: RuntimeHistoryTableV2,
        scope: BranchScope,
        recordId: DomainId,
        dimension: String?,
    ): List<Long> {
        val scopeBytes = scope.storageKey().encodeToByteArray(throwOnInvalidSequence = true)
        val idBytes = recordId.value.encodeToByteArray(throwOnInvalidSequence = true)
        val dimensionBytes = dimension?.encodeToByteArray(throwOnInvalidSequence = true)
        return try {
            val sql = if (dimensionBytes != null) {
                "SELECT captureOrdinal FROM runtime_history_capture_v2 WHERE tableTag=? AND (" +
                    "(beforeKey1=? AND beforeKey2Text=? AND beforeKey3Text=?) OR " +
                    "(afterKey1=? AND afterKey2Text=? AND afterKey3Text=?)) ORDER BY captureOrdinal ASC"
            } else {
                "SELECT captureOrdinal FROM runtime_history_capture_v2 WHERE tableTag=? AND (" +
                    "(beforeKey1=? AND beforeKey2Text=? AND beforeKey3Text IS NULL) OR " +
                    "(afterKey1=? AND afterKey2Text=? AND afterKey3Text IS NULL)) ORDER BY captureOrdinal ASC"
            }
            connection.usePrepared(sql) { statement ->
                statement.bindLong(1, table.tag.toLong())
                if (dimensionBytes != null) {
                    statement.bindBlob(2, scopeBytes)
                    statement.bindBlob(3, idBytes)
                    statement.bindBlob(4, dimensionBytes)
                    statement.bindBlob(5, scopeBytes)
                    statement.bindBlob(6, idBytes)
                    statement.bindBlob(7, dimensionBytes)
                } else {
                    statement.bindBlob(2, scopeBytes)
                    statement.bindBlob(3, idBytes)
                    statement.bindBlob(4, scopeBytes)
                    statement.bindBlob(5, idBytes)
                }
                val ordinals = mutableListOf<Long>()
                while (statement.step()) {
                    historyShapeV2(statement.getColumnType(0) == 1)
                    ordinals += statement.getLong(0)
                    historyCapacityV2(ordinals.size <= RuntimeHistoryProfileV2.MAX_CHANGES)
                }
                ordinals
            }
        } finally {
            scopeBytes.fill(0)
            idBytes.fill(0)
            dimensionBytes?.fill(0)
        }
    }

    /** The enumeration separately authenticates each distinct SQL member. The rooted
     * cardinality then excludes omitted members, including at the final empty page. */
    internal suspend fun requireProtectedMemberCount(table: RuntimeHistoryTableV2, maximum: Int,
        requireGloballyUnmutated: Boolean): Int {
        historyShapeV2(maximum > 0 && RuntimeHistoryStateValues.tracksProtectedMembership(table))
        val parent = if (requireGloballyUnmutated) requireSettledProtectedAuthLane(true)
            else requireProtectedAuthFrameActive()
        val inserts = if (requireGloballyUnmutated) 0L else {
            requireTableCaptureAndImageIntegrity(table, dimension = null)
            val read = connection.usePrepared(
                "SELECT count(*) FROM runtime_history_capture_v2 WHERE tableTag=? AND " +
                    "(mutationKind=? OR (beforeKey1 IS NOT NULL AND beforeKey1!=CAST(? AS BLOB)) OR " +
                    "(afterKey1 IS NOT NULL AND afterKey1!=CAST(? AS BLOB)))",
            ) { statement ->
                statement.bindLong(1, table.tag.toLong())
                statement.bindLong(2, RuntimeHistoryMutationKindV2.DELETE.tag.toLong())
                statement.bindText(3, scopeKey)
                statement.bindText(4, scopeKey)
                check(statement.step() && statement.getColumnType(0) == 1)
                statement.getLong(0).also { check(!statement.step()) }
            }
            // No account/device enumeration consumes tombstones. A provisional deletion
            // cannot stand in for a rooted member omitted from the actual enumeration.
            historyShapeV2(read == 0L)
            scalar("SELECT count(*) FROM runtime_history_capture_v2 WHERE tableTag=${table.tag} " +
                "AND mutationKind=${RuntimeHistoryMutationKindV2.INSERT.tag}")
        }
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        val settled = RuntimeHistoryStateValues.protectedMemberCount(root, checkpointPointNodes, table)
        historyCapacityV2(settled <= maximum.toLong() && inserts <= maximum - settled)
        val expected = settled + inserts
        val actual = connection.usePrepared(
            "SELECT count(*) FROM (SELECT 1 FROM main.`${table.sqlName}` WHERE scope=? LIMIT ?)",
        ) { statement ->
            statement.bindText(1, scopeKey)
            statement.bindLong(2, maximum.toLong() + 1L)
            check(statement.step() && statement.getColumnType(0) == 1)
            statement.getLong(0).also { check(!statement.step()) }
        }
        historyShapeV2(actual == expected)
        check(requireProtectedAuthFrameActive() == parent)
        return expected.toInt()
    }

    internal suspend fun verifySettledLoginActor(loginKey: PayloadDigest, actor: DomainId?) {
        val parent = requireSettledProtectedAuthLane(requireGloballyUnmutated = true)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        requireLoginCardinality(loginKey, actor)
        RuntimeHistoryStateValues.requireLoginActor(root, checkpointPointNodes, loginKey, actor)
        check(requireSettledProtectedAuthLane(requireGloballyUnmutated = true) == parent)
    }

    /** The supported configuration writer inserts only. Check its same-frame login delta
     * against the rooted absence before the caller authenticates the selected configuration. */
    internal suspend fun verifyCurrentFrameLoginActor(loginKey: PayloadDigest, actor: DomainId?) {
        val parent = requireProtectedAuthFrameActive()
        val table = RuntimeHistoryTableV2.CONFIGURATION
        val captures = requireTableCaptureAndImageIntegrity(table, dimension = null)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        var settledActor = actor
        if (captures != 0L) {
            historyShapeV2(scalar("SELECT count(*) FROM runtime_history_capture_v2 WHERE tableTag=${table.tag} " +
                "AND mutationKind!=${RuntimeHistoryMutationKindV2.INSERT.tag}") == 0L)
            val ordinalColumn = NativeHistoryOwnedSqlV2.IMAGE_ORDINAL_COLUMN
            val ordinal = connection.usePrepared(
                "SELECT `$ordinalColumn` FROM temp.`__rh_image_${table.tag}` WHERE loginKey=? LIMIT 2",
            ) { statement ->
                statement.bindText(1, loginKey.value)
                if (!statement.step()) null else {
                    historyShapeV2(statement.getColumnType(0) == 1)
                    statement.getLong(0).also { historyShapeV2(!statement.step()) }
                }
            }
            if (ordinal != null) {
                val captured = readCapture(ordinal)
                val after = readImage(table, ordinal, 1)
                try {
                    requireCapturedKeys(captured, null, after)
                    val image = RuntimeHistoryRowViewV2(after)
                    historyShapeV2(captured.frameId == native.frameId.value && captured.tableTag == table.tag &&
                        captured.captureOrdinal == ordinal && captured.afterRowId == after.rowId &&
                        captured.beforeRowId == null && captured.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
                        image.text("scope") == scopeKey && image.text("loginKey") == loginKey.value &&
                        actor != null && image.text("actorId") == actor.value && image.number("revision") == 0L)
                    settledActor = null
                } finally {
                    after.clear()
                }
            }
        }
        requireLoginCardinality(loginKey, actor)
        RuntimeHistoryStateValues.requireLoginActor(root, checkpointPointNodes, loginKey, settledActor)
        check(requireProtectedAuthFrameActive() == parent)
    }

    private suspend fun requireLoginCardinality(loginKey: PayloadDigest, actor: DomainId?) {
        val table = RuntimeHistoryTableV2.CONFIGURATION
        val rows = connection.usePrepared(
            "SELECT count(*) FROM (SELECT 1 FROM main.`${table.sqlName}` WHERE scope=? AND loginKey=? LIMIT 2)",
        ) { statement ->
            statement.bindText(1, scopeKey)
            statement.bindText(2, loginKey.value)
            check(statement.step() && statement.getColumnType(0) == 1)
            statement.getLong(0).also { check(!statement.step()) }
        }
        historyShapeV2(rows == if (actor == null) 0L else 1L)
    }

    private suspend fun requireProtectedAuthFrameActive(
        inventorySql: String = frameInventorySql,
    ): NativeHistoryRecordedHeadV2 {
        // This proves a read from an active writer; it never registers or consumes an
        // approval or administration effect. Those typed captures own their own gates.
        body()
        val actual = currentCoroutineContext()
        actual.ensureActive()
        val retained = owner.originalRecord
        val parent = native.original.record.parent
        check(
            actual == coroutineContext && connection.inTransaction() && owner.permitsHeldResults &&
                parent != null && native.original.record.pending == null &&
                native.original.record.receipt != null && native.original.record.firstChild != null &&
                native.original.record.issuerAcknowledgement != null &&
                native.original.lifetimeId == retained.lifetimeId &&
                native.original.recordDigest == retained.recordDigest &&
                native.original.record.allocation.digest == retained.record.allocation.digest &&
                parent == retained.record.parent &&
                parent.commandEpoch == originalAuthority.epoch.value,
        )
        connection.usePrepared(inventorySql) { statement ->
            check(
                statement.step() && statement.getColumnType(0) == 1 && statement.getLong(0) == 1L &&
                    statement.getColumnType(1) == 3 && statement.getText(1) == native.frameId.value &&
                    statement.getColumnType(2) == 1 && statement.getLong(2) == 0L &&
                    statement.getColumnType(3) == 1 && statement.getLong(3) == 0L &&
                    !statement.step(),
            )
        }
        return parent
    }

    private suspend fun requireSettledProtectedAuthLane(requireGloballyUnmutated: Boolean): NativeHistoryRecordedHeadV2 =
        requireProtectedAuthFrameActive(
            if (requireGloballyUnmutated) globallyUnmutatedAuthFrameSql else unmutatedAuthTablesFrameSql,
        )

    internal suspend fun unmutatedCommandAuthorizationReadCut(): NativeHistoryRecordedHeadV2 {
        check(securityTransaction == null && originalInvocation == null && owner.operational)
        return requireSettledProtectedAuthLane(requireGloballyUnmutated = true)
    }

    internal suspend fun unmutatedAuthenticationReadCut(caller: RoomLocalSecurityTransaction): NativeHistoryRecordedHeadV2 {
        check(securityTransaction === caller && owner.operational)
        return requireSettledProtectedAuthLane(requireGloballyUnmutated = true)
    }

    /** Complete membership DATA at this exact unmutated original cut. Current authorization,
     * every selected aggregate and immutable paid-sale/original joins remain separate reads. */
    internal suspend fun retailCustomerReceiptEventMembership(caller: TransactionView,
        saleId: DomainId): List<RuntimeRetailCustomerReceiptEventLocator>? {
        body()
        val actual = currentCoroutineContext(); actual.ensureActive()
        check(actual == coroutineContext && connection.inTransaction() && view === caller &&
            writerActor != null && caller.scope == coordinates.scope)
        val retained = owner.originalRecord
        val parent = native.original.record.parent
        if (!owner.permitsHeldResults || parent == null || originalInvocation != null || originalLease != null ||
            originalStore != null || nativeOriginalCapture != null || commandAuthorizationCapture != null ||
            operationId != null || actorId != null || installationReceipt != null || definitionBytes != null || factBytes != null ||
            native.original.record.pending != null || native.original.record.receipt == null ||
            native.original.record.firstChild == null || native.original.record.issuerAcknowledgement == null ||
            native.original.lifetimeId != retained.lifetimeId || native.original.recordDigest != retained.recordDigest ||
            native.original.record.allocation.digest != retained.record.allocation.digest || parent != retained.record.parent ||
            parent.commandEpoch != originalAuthority.epoch.value) return null
        if (scalar("SELECT count(*) FROM runtime_history_capture_v2") != 0L ||
            scalar("SELECT count(*) FROM runtime_history_write_frame_v2") != 1L) return null
        requireEmptyImages()
        body(); check(currentCoroutineContext() == coroutineContext && view === caller)
        if (owner.retailCustomerReceiptEventClassifier(this) == null) return null
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        val rooted = RuntimeHistoryStateValues.readReceiptEvents(root, RoomRuntimeHistoryStateNodes(connection), saleId)
        currentCoroutineContext().ensureActive()
        body()
        val retainedAfterRead = owner.originalRecord
        if (currentCoroutineContext() != coroutineContext || view !== caller || !owner.permitsHeldResults ||
            owner.retailCustomerReceiptEventClassifier(this) == null ||
            native.original.lifetimeId != retainedAfterRead.lifetimeId ||
            native.original.recordDigest != retainedAfterRead.recordDigest ||
            native.original.record.allocation.digest != retainedAfterRead.record.allocation.digest ||
            parent != retainedAfterRead.record.parent) return null
        val verified = owner.verifyRetailCustomerReceiptEventMembership(this, saleId, root, rooted)
        currentCoroutineContext().ensureActive()
        body()
        val retainedAfterVerify = owner.originalRecord
        if (currentCoroutineContext() != coroutineContext || view !== caller || !owner.permitsHeldResults ||
            owner.retailCustomerReceiptEventClassifier(this) == null ||
            native.original.lifetimeId != retainedAfterVerify.lifetimeId ||
            native.original.recordDigest != retainedAfterVerify.recordDigest ||
            native.original.record.allocation.digest != retainedAfterVerify.record.allocation.digest ||
            parent != retainedAfterVerify.record.parent) return null
        return verified
    }

    /** The current frame, not the caller, retains each bounded selection reservation.
     * Delivered locator lists are immutable DATA; closing drops our loan without altering them. */
    internal suspend fun retainRetailCustomerReceiptMembershipSelection(
        selection: RuntimeRetailCustomerReceiptMembershipSelection): List<RuntimeRetailCustomerReceiptEventLocator> {
        body()
        check(currentCoroutineContext() == coroutineContext && connection.inTransaction() &&
            view != null && writerActor != null)
        val entries = selection.entries
        checkNotNull(receiptMembershipSelections).add(selection)
        return entries
    }

    /** Source-only native refusal read on this actual, still unmutated employee writer loan.
     * A complete original startup and serialized custody are necessary eligibility gates,
     * not a substitute for the full immutable tail/row/original authentication below. */
    internal suspend fun financialOriginalSources(caller: TransactionView,
        operationId: OperationId): RuntimeHistoricalFinancialSources? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(this, caller, operationId, activeLegacyReader)
        return try { reader.readFinancial() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            try { if (runtimeHistoryCaptureDiagnosticsEnabled()) reportRuntimeHistoryLoanFailure(failure) } catch (_: Throwable) { }
            null
        }
        finally { reader.clear(); requireClosedRejectedSourceRead(caller) }
    }

    internal suspend fun recordedPaymentStock(caller: TransactionView,
        original: RetainedCommandEvidence, stockProducers: Map<AggregateKey, StreamedProducerIdentityV2>,
        interactiveStart: RecordedStartStockWritersV1?): RetainedCommandEvidence? {
        requireClosedRejectedSourceRead(caller)
        if (nativeRecordedPaymentReader !== caller) check(owner.operational)
        val reader = RoomClosedRejectedOriginalSources(this, caller, original.operationId,
            sharedRecordedPaymentCache = recordedPaymentSharedCache)
        closedSourceReadDepth++
        return try { reader.readRecordedPaymentStock(original, stockProducers, interactiveStart) }
        finally {
            closedSourceReadDepth--
            reader.clear()
            requireClosedRejectedSourceRead(caller)
        }
    }

    /** Authenticate selected live retail Capture reads before the owner stages any write.
     * The same native ingress lease and denial checks own the cut and its delivery. */
    internal suspend fun nativeRetailCaptureState(caller: TransactionView): RuntimeHistoryCheckoutState =
        nativeOriginalCaptureState(caller, NativeOriginalDomain.RETAIL_PAYMENT_V3)

    internal suspend fun nativeOriginalCaptureState(
        caller: TransactionView,
        domain: NativeOriginalDomain,
    ): RuntimeHistoryCheckoutState {
        val parent = requireNativeOriginalCut(caller, domain)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        return RuntimeHistoryCheckoutState(root, checkpointPointNodes) {
            check(requireNativeOriginalCut(caller, domain) == parent)
        }
    }

    private suspend fun requireNativeOriginalCut(
        caller: TransactionView,
        domain: NativeOriginalDomain,
    ): NativeHistoryRecordedHeadV2 {
        requireNativeOriginalBody(caller, currentCoroutineContext())
        val retained = checkNotNull(originalLease).retained
        check(owner.operational && caller.scope == coordinates.scope && writerActor == null &&
            retained.command == domain.command && retained.domainProfile == domain.domainProfile &&
            nativeOriginalCapture == null && commandAuthorizationCapture == null &&
            operationId == null && actorId == null && finalDeadline == null && !finalDeadlineCaptured)
        val parent = requireProtectedAuthFrameActive()
        check(scalar("SELECT count(*) FROM runtime_history_capture_v2") == 0L)
        requireEmptyImages()
        return parent
    }

    /** Authenticate that the exact committed founding account and local device admission rows are
     * present in [root] without restricting the installation to a single account or device. */
    private suspend fun verifyRootedFoundingIdentityPresence(
        root: RuntimeStateTreeRootV1,
        nodes: RoomRuntimeHistoryStateNodes,
    ): Boolean {
        if (RuntimeHistoryStateValues.protectedMemberCount(root, nodes, RuntimeHistoryTableV2.ACCOUNT) < 1L ||
            RuntimeHistoryStateValues.protectedMemberCount(root, nodes, RuntimeHistoryTableV2.ADMISSION) < 1L) {
            return false
        }
        val foundingAccountKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(
            RuntimeHistoryTableV2.ACCOUNT, coordinates.scope, coordinates.firstActorId)
        val foundingAccountPresent = try {
            RuntimeStateTreeV1.get(root, RuntimeHistoryStateValues.physicalKey(foundingAccountKey), nodes) is
                RuntimeStateTreePointResultV1.Present
        } finally {
            foundingAccountKey.fill(0)
        }
        if (!foundingAccountPresent) return false
        val deviceAdmissionKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(
            RuntimeHistoryTableV2.ADMISSION, coordinates.scope, coordinates.deviceId)
        return try {
            RuntimeStateTreeV1.get(root, RuntimeHistoryStateValues.physicalKey(deviceAdmissionKey), nodes) is
                RuntimeStateTreePointResultV1.Present
        } finally {
            deviceAdmissionKey.fill(0)
        }
    }

    /** Authenticate the exact committed founding historical Start in [root] and bind its
     * certificate, source stamps, reservation fence, and assignment/epoch to this retained original.
     * Performs O(1) point reads only; never consults mutable current employee authorization state. */
    private suspend fun verifyRootedFoundingHistoricalStart(
        parent: NativeHistoryRecordedHeadV2,
        root: RuntimeStateTreeRootV1,
        nodes: RoomRuntimeHistoryStateNodes,
        domain: NativeOriginalDomain,
        historicalStart: NativeOriginalJournalProvenanceV1.HistoricalStart,
        recordingOperationId: OperationId,
        masterSource: NativeOriginalJournalProvenanceV1.Source,
        clientSource: NativeOriginalJournalProvenanceV1.Source,
        canonicalRequirement: StoredBytes,
        certificateBytes: StoredBytes,
        maxStartSequence: Long,
    ): Boolean {
        if (maxStartSequence !in 1L..parent.historySequence ||
            historicalStart.originalActorId != coordinates.firstActorId ||
            historicalStart.command != domain.command ||
            historicalStart.masterDeviceId != coordinates.deviceId ||
            historicalStart.assignmentId != coordinates.assignmentId ||
            historicalStart.epoch != owner.originalAuthority.epoch) {
            return false
        }
        val certificate = try {
            PhysicalCommittedStartProjectionV1.parse(certificateBytes)
        } catch (_: IllegalArgumentException) {
            return false
        }
        if (certificate.scope != coordinates.scope ||
            certificate.originalActorId != coordinates.firstActorId ||
            certificate.intentOperationId != historicalStart.intentOperationId ||
            certificate.command != domain.command ||
            certificate.intentSemanticDigest != historicalStart.intentSemanticDigest ||
            certificate.domainProfile != domain.domainProfile ||
            certificate.startKind != domain.startKind ||
            certificate.assignmentId != historicalStart.assignmentId ||
            certificate.masterDeviceId != coordinates.deviceId ||
            certificate.epoch != historicalStart.epoch ||
            certificate.sequence != historicalStart.sequence ||
            certificate.journalHash != historicalStart.journalHash ||
            certificate.resultDigest != historicalStart.resultDigest ||
            certificate.recordedAt != historicalStart.recordedAt ||
            certificate.requirementBytes != canonicalRequirement) {
            return false
        }
        val expectedSources = listOf(masterSource, clientSource)
        val stampByKey = certificate.sourceStamps.associateBy { it.key }
        if (stampByKey.size != 2) return false
        for (source in expectedSources) {
            val key = AggregateKey(PhysicalRecordingSourceProfileV1.KIND, source.allocationId)
            val stamp = stampByKey[key] ?: return false
            if (stamp.schema != PhysicalRecordingSourceProfileV1.SCHEMA ||
                stamp.generation != Revision(1) ||
                stamp.payloadDigest != source.sourcePayloadDigest) {
                return false
            }
        }
        val startOriginalProof = try {
            RuntimeStateTreeV1.get(root, RuntimeHistoryStateValues.originalKey(DomainId(historicalStart.intentOperationId.value)), nodes)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { null }
        val startOriginalEntry = (startOriginalProof as? RuntimeStateTreePointResultV1.Present)?.entry ?: return false
        val startJournalProof = try {
            RuntimeStateTreeV1.get(root, RuntimeHistoryStateValues.journalOperationKey(historicalStart.intentOperationId), nodes)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { null }
        val startJournalEntry = (startJournalProof as? RuntimeStateTreePointResultV1.Present)?.entry ?: return false
        val startOriginalReader = HistoryBinaryReaderV2(startOriginalEntry.unsafeValue(), RuntimeHistoryStateValues.ORIGINAL_VALUE_BYTES)
        val startHistSeq: Long
        val startEpoch: Long
        val startCmdSeq: Long
        val startJournalHash: PayloadDigest
        try {
            startHistSeq = startOriginalReader.long()
            startEpoch = startOriginalReader.long()
            startCmdSeq = startOriginalReader.long()
            startJournalHash = startOriginalReader.digest()
            startOriginalReader.digest()
            startOriginalReader.end()
        } catch (_: Exception) {
            return false
        } finally { startOriginalReader.clear() }
        val startJournalReader = HistoryBinaryReaderV2(startJournalEntry.unsafeValue(), 8)
        val startJournalHistSeq = try {
            startJournalReader.long().also { startJournalReader.end() }
        } catch (_: Exception) {
            return false
        } finally { startJournalReader.clear() }
        if (startHistSeq !in 1L..maxStartSequence ||
            startJournalHistSeq != startHistSeq ||
            startEpoch != historicalStart.epoch.value ||
            startCmdSeq != historicalStart.sequence.value ||
            startJournalHash != historicalStart.journalHash) {
            return false
        }
        val startEvent = try {
            authenticateSettledEventForAncestry(startHistSeq, parent, root, nodes)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { null } ?: return false
        val sh = startEvent.header
        val expectedStartOriginalValue = RuntimeHistoryStateValues.originalValue(sh)
        val startOriginalMatches = try {
            startOriginalEntry.unsafeValue().contentEquals(expectedStartOriginalValue)
        } finally { expectedStartOriginalValue.fill(0) }
        if (!startOriginalMatches ||
            sh.purpose != RuntimeWritePurposeV2.COMMAND_APPLY ||
            sh.scope != scopeKey ||
            sh.commandEpoch != historicalStart.epoch.value ||
            sh.commandSequence != historicalStart.sequence.value ||
            sh.commandDigest != historicalStart.journalHash ||
            sh.assignmentId != historicalStart.assignmentId) {
            return false
        }
        val start = try {
            readAuthenticatedSettledOriginalEvidence(
                historicalStart.intentOperationId, startEpoch, startCmdSeq, startJournalHash)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { null } ?: return false
        if (!start.committed ||
            start.nativeOriginalProvenance != null ||
            start.scope != coordinates.scope ||
            start.operationId != historicalStart.intentOperationId ||
            start.originalActorId != coordinates.firstActorId ||
            start.command != domain.command ||
            start.semanticDigest != historicalStart.intentSemanticDigest ||
            start.authenticationId != historicalStart.authenticationId ||
            start.policyRevision != historicalStart.policyRevision ||
            start.assignmentId != historicalStart.assignmentId ||
            start.authorityEpoch != historicalStart.epoch ||
            start.sequence != historicalStart.sequence ||
            start.journalHash != historicalStart.journalHash ||
            start.resultHash != historicalStart.resultDigest ||
            start.recordedAt != historicalStart.recordedAt) {
            return false
        }
        for (source in expectedSources) {
            val key = AggregateKey(PhysicalRecordingSourceProfileV1.KIND, source.allocationId)
            val written = start.aggregateWrites.singleOrNull { it.key == key } ?: return false
            if (written.storageGeneration != Revision(1) ||
                written.schema != PhysicalRecordingSourceProfileV1.SCHEMA ||
                written.payloadDigest != source.sourcePayloadDigest ||
                sha256(written.payload.bytes()) != source.sourcePayloadDigest) {
                return false
            }
        }
        if (start.aggregateWrites.singleOrNull { it.key == ReservedOperations.key(recordingOperationId) } == null) {
            return false
        }
        return true
    }

    /** Narrow founding-cohost retail (`RETAIL_PAYMENT_V3` or `RETAIL_REFUND_V3`) KNOWN check
     * against the settled parent root. Returns the verified parent head and state root only when
     * the installation has no pending native state, RUN role, completed attempt, and rooted
     * presence of the exact committed founding account and local device admission. */
    private suspend fun verifyFoundingCohostRetailWitnessCut(
        caller: TransactionView,
        projection: NativeOriginalProjection,
        authority: AuthorityIdentity,
    ): Pair<NativeHistoryRecordedHeadV2, RuntimeStateTreeRootV1>? {
        if (!NativeOriginalStableSettlementIdentity.supportsDomain(projection.domain) ||
            projection.evidenceKind != NativeOriginalEvidenceKind.KNOWN) return null
        val record = native.original.record
        if (record.pending != null || record.parent == null || record.firstChild == null ||
            record.receipt == null || record.issuerAcknowledgement == null ||
            record.roleIntent?.role != NativeHistoryDesiredRoleV2.RUN ||
            record.attempt?.phase != NativeHistoryAttemptPhaseV2.COMPLETED ||
            record.retiredAttempts.any { it.issuerRetirementDigest == null }) return null
        if (projection.scope != coordinates.scope ||
            projection.originalActorId != coordinates.firstActorId ||
            projection.masterSource.installationId != coordinates.installationId ||
            projection.clientSource.installationId != coordinates.installationId ||
            projection.masterSource.deviceId != coordinates.deviceId ||
            projection.clientSource.deviceId != coordinates.deviceId ||
            authority != originalAuthority) return null
        val parent = requireNativeOriginalCut(caller, projection.domain)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        val nodes = RoomRuntimeHistoryStateNodes(connection)
        if (!verifyRootedFoundingIdentityPresence(root, nodes)) return null
        check(requireNativeOriginalCut(caller, projection.domain) == parent)
        return parent to root
    }

    /** Stage a fresh founding-cohost KNOWN retail (`RETAIL_PAYMENT_V3` or `RETAIL_REFUND_V3`)
     * witness candidate before writes. Optional proof unavailability never fails or poisons a
     * valid intake; cancellation and mandatory denial still propagate. Nothing is exposed until
     * post-outer native settlement. */
    internal suspend fun stageFreshCohostImportSettlementCandidate(
        caller: TransactionView,
        projection: NativeOriginalProjection,
        provenance: NativeOriginalJournalProvenanceV1,
        retained: NativeOriginalRetained,
        semanticDigest: PayloadDigest,
        authority: AuthorityIdentity,
    ) {
        check(nativeOriginalSettlementCandidate == null)
        if (!NativeOriginalStableSettlementIdentity.supportsDomain(projection.domain)) return
        requireNativeOriginalCut(caller, projection.domain)
        try {
            val (parent, root) = verifyFoundingCohostRetailWitnessCut(caller, projection, authority) ?: return
            val bodyDigest = sha256(retained.originalBody.bytes())
            val certificateDigest = sha256(retained.certificate.bytes())
            val requirementDigest = sha256(retained.canonicalRequirement.bytes())
            if (provenance.scope != coordinates.scope ||
                provenance.historicalStart.originalActorId != coordinates.firstActorId ||
                provenance.historicalStart.intentOperationId != projection.intentOperationId ||
                provenance.nativeOriginal.recordingOperationId != projection.recordingOperationId ||
                provenance.nativeOriginal.originalBodyDigest != bodyDigest ||
                provenance.nativeOriginal.certificateDigest != certificateDigest ||
                provenance.nativeOriginal.requirementDigest != requirementDigest ||
                provenance.nativeOriginal.originalSemanticDigest != semanticDigest ||
                provenance.nativeOriginal.masterSource != projection.masterSource ||
                provenance.nativeOriginal.clientSource != projection.clientSource ||
                provenance.currentWriter.installationId != coordinates.installationId ||
                provenance.currentWriter.masterDeviceId != coordinates.deviceId ||
                provenance.currentWriter.assignmentId != authority.assignmentId ||
                provenance.currentWriter.epoch != authority.epoch) return
            val nodes = RoomRuntimeHistoryStateNodes(connection)
            if (!verifyRootedFoundingHistoricalStart(
                    parent = parent,
                    root = root,
                    nodes = nodes,
                    domain = projection.domain,
                    historicalStart = provenance.historicalStart,
                    recordingOperationId = projection.recordingOperationId,
                    masterSource = projection.masterSource,
                    clientSource = projection.clientSource,
                    canonicalRequirement = retained.canonicalRequirement,
                    certificateBytes = retained.certificate,
                    maxStartSequence = parent.historySequence,
                )) return
            check(requireNativeOriginalCut(caller, projection.domain) == parent)
            nativeOriginalSettlementCandidate = NativeOriginalSettlementCandidate.FreshImport(
                projection = projection,
                provenance = provenance,
                originalBodyDigest = bodyDigest,
                certificateDigest = certificateDigest,
                requirementDigest = requirementDigest,
                originalSemanticDigest = semanticDigest,
                foundingActorId = coordinates.firstActorId,
                authority = authority,
            )
        } catch (cancelled: CancellationException) {
            nativeOriginalSettlementCandidate = null
            throw cancelled
        } catch (denied: PhysicalRecordingFinalDenied) {
            nativeOriginalSettlementCandidate = null
            throw denied
        } catch (_: Exception) {
            nativeOriginalSettlementCandidate = null
        }
    }

    /** Root-authenticate an ALREADY_PRESENT founding-cohost KNOWN retail (`RETAIL_PAYMENT_V3` or
     * `RETAIL_REFUND_V3`) original and its selected native provenance against the current settled
     * state root. Never trusts a raw SQL row or reply cache alone. Optional proof
     * decline/unavailability leaves candidate null without altering or poisoning the real
     * ALREADY_PRESENT intake. */
    internal suspend fun stageSameCutCohostAlreadyPresentCandidate(
        caller: TransactionView,
        projection: NativeOriginalProjection,
        existing: RetainedCommandEvidence,
        retained: NativeOriginalRetained,
        semanticDigest: PayloadDigest,
        authority: AuthorityIdentity,
    ) {
        check(nativeOriginalSettlementCandidate == null)
        if (!NativeOriginalStableSettlementIdentity.supportsDomain(projection.domain)) return
        requireNativeOriginalCut(caller, projection.domain)
        try {
            val (parent, root) = verifyFoundingCohostRetailWitnessCut(caller, projection, authority) ?: return
            val provenance = existing.nativeOriginalProvenance ?: return
            val bodyDigest = sha256(retained.originalBody.bytes())
            val certificateDigest = sha256(retained.certificate.bytes())
            val requirementDigest = sha256(retained.canonicalRequirement.bytes())
            if (!existing.committed || existing.scope != coordinates.scope ||
                existing.operationId != projection.recordingOperationId ||
                existing.originalActorId != coordinates.firstActorId ||
                existing.command != projection.domain.command ||
                existing.normalized != retained.originalBody ||
                existing.semanticDigest != semanticDigest ||
                existing.assignmentId != authority.assignmentId ||
                existing.authorityEpoch != authority.epoch ||
                provenance.scope != coordinates.scope ||
                provenance.historicalStart.originalActorId != coordinates.firstActorId ||
                provenance.historicalStart.intentOperationId != projection.intentOperationId ||
                provenance.nativeOriginal.recordingOperationId != projection.recordingOperationId ||
                provenance.nativeOriginal.originalBodyDigest != bodyDigest ||
                provenance.nativeOriginal.certificateDigest != certificateDigest ||
                provenance.nativeOriginal.requirementDigest != requirementDigest ||
                provenance.nativeOriginal.originalSemanticDigest != semanticDigest ||
                provenance.nativeOriginal.masterSource != projection.masterSource ||
                provenance.nativeOriginal.clientSource != projection.clientSource ||
                provenance.currentWriter.installationId != coordinates.installationId ||
                provenance.currentWriter.masterDeviceId != coordinates.deviceId ||
                provenance.currentWriter.assignmentId != authority.assignmentId ||
                provenance.currentWriter.epoch != authority.epoch) return
            val nodes = RoomRuntimeHistoryStateNodes(connection)
            RuntimeHistoryStateValues.verifyRetainedOriginal(
                root = root,
                nodes = nodes,
                scope = coordinates.scope,
                maxHistorySequence = parent.historySequence,
                operationId = existing.operationId,
                original = RetainedOriginalV2.Legacy(existing),
            )
            val proof = RuntimeStateTreeV1.get(root, RuntimeHistoryStateValues.originalKey(DomainId(existing.operationId.value)), nodes)
                as? RuntimeStateTreePointResultV1.Present ?: return
            val reader = HistoryBinaryReaderV2(proof.entry.unsafeValue(), RuntimeHistoryStateValues.ORIGINAL_VALUE_BYTES)
            val eventSequence = try { reader.long() } finally { reader.clear() }
            val event = checkpointEvent(eventSequence, root, nodes)
            val header = event.header
            if (!proof.entry.unsafeValue().contentEquals(RuntimeHistoryStateValues.originalValue(header)) ||
                header.purpose != RuntimeWritePurposeV2.COMMAND_APPLY ||
                header.commandEpoch != existing.authorityEpoch.value ||
                header.commandSequence != existing.sequence.value ||
                header.commandDigest != existing.journalHash ||
                header.assignmentId != existing.assignmentId) return
            if (!verifyRootedFoundingHistoricalStart(
                    parent = parent,
                    root = root,
                    nodes = nodes,
                    domain = projection.domain,
                    historicalStart = provenance.historicalStart,
                    recordingOperationId = projection.recordingOperationId,
                    masterSource = projection.masterSource,
                    clientSource = projection.clientSource,
                    canonicalRequirement = retained.canonicalRequirement,
                    certificateBytes = retained.certificate,
                    maxStartSequence = header.sequence - 1L,
                )) return
            check(requireNativeOriginalCut(caller, projection.domain) == parent)
            nativeOriginalSettlementCandidate = NativeOriginalSettlementCandidate.SameCutAlreadyPresent(
                projection = projection,
                provenance = provenance,
                originalBodyDigest = bodyDigest,
                certificateDigest = certificateDigest,
                requirementDigest = requirementDigest,
                originalSemanticDigest = semanticDigest,
                foundingActorId = coordinates.firstActorId,
                authority = authority,
                retainedEventSequence = header.sequence,
                retainedEventDigest = event.digest,
                retainedJournalHash = existing.journalHash,
                retainedCommandSequence = existing.sequence,
                parentCutHead = parent,
                parentStateRootDigest = root.digest,
            )
        } catch (cancelled: CancellationException) {
            nativeOriginalSettlementCandidate = null
            throw cancelled
        } catch (denied: PhysicalRecordingFinalDenied) {
            nativeOriginalSettlementCandidate = null
            throw denied
        } catch (_: Exception) {
            nativeOriginalSettlementCandidate = null
        }
    }

    /**
     * Mints the opaque IMPORT_SETTLED witness ONLY inside the owning history owner after actual
     * durable post-outer settlement returns cleanly and strictly BEFORE [close] clears
     * [receiptMembershipChild] and [receiptMembershipCheckpointRoot].
     *
     * Strictly non-throwing after actual commit: any mismatch or out-of-scope cut returns null
     * without poisoning the writer or altering the committed outcome.
     *
     * On ALREADY_PRESENT, the real Room driver commits a zero-write IMMEDIATE SQLite transaction
     * with no prepared native child ([zeroWritePrepared] == true, [receiptMembershipChild] == null,
     * [nativeOriginalCapture] == null, same pre/post parent head and anchor recordDigest).
     */
    internal fun mintImportSettlementWitnessAfterOuter(
        settlement: SelfOwnedNativeRoomSettlement,
        beforeOriginal: OriginalNativeHistorySnapshot,
        bodyResult: NativeOriginalHistoryBodyResult,
        invocation: NativeOriginalIntakeInvocation,
        lease: NativeOriginalRetainedLease,
    ): NativeOriginalImportSettlementWitness? = try {
        val candidate = nativeOriginalSettlementCandidate
        val record = settlement.original.record
        val settledParent = record.parent
        if (candidate == null || settledParent == null || phase != Phase.FINISHED ||
            originalInvocation !== invocation || originalLease !== lease ||
            lease.invocation !== invocation || invocation.denied ||
            record.pending != null || record.firstChild == null || record.receipt == null ||
            record.issuerAcknowledgement == null ||
            record.roleIntent?.role != NativeHistoryDesiredRoleV2.RUN ||
            record.attempt?.phase != NativeHistoryAttemptPhaseV2.COMPLETED ||
            record.retiredAttempts.any { it.issuerRetirementDigest == null } ||
            settlement.original.lifetimeId != beforeOriginal.lifetimeId ||
            record.allocation.digest != beforeOriginal.record.allocation.digest) {
            null
        } else when (candidate) {
            is NativeOriginalSettlementCandidate.FreshImport -> {
                // receiptMembershipChild and receiptMembershipCheckpointRoot stay live until close().
                val child = receiptMembershipChild
                val settledRoot = receiptMembershipCheckpointRoot
                if (child == null || settledRoot == null || zeroWritePrepared ||
                    bodyResult != NativeOriginalHistoryBodyResult.IMPORTED ||
                    settlement.disposition != SelfOwnedNativeSqlDisposition.COMMITTED ||
                    nativeOriginalCapture == null || settledParent != child) {
                    null
                } else {
                    val stable = NativeOriginalStableSettlementIdentity(
                        domain = candidate.projection.domain,
                        scope = candidate.projection.scope,
                        installationId = coordinates.installationId,
                        installationGenesisDigest = settledParent.installationGenesisDigest,
                        authorityAssignmentId = candidate.authority.assignmentId,
                        authorityDeviceId = candidate.authority.deviceId,
                        authorityEpoch = candidate.authority.epoch,
                        foundingActorId = candidate.foundingActorId,
                        intentOperationId = candidate.projection.intentOperationId,
                        recordingOperationId = candidate.projection.recordingOperationId,
                        originalSemanticDigest = candidate.originalSemanticDigest,
                        originalBodyDigest = candidate.originalBodyDigest,
                        certificateDigest = candidate.certificateDigest,
                        requirementDigest = candidate.requirementDigest,
                        masterSource = candidate.projection.masterSource,
                        clientSource = candidate.projection.clientSource,
                        originalRuntimeParent = candidate.provenance.runtimeParent,
                        settledEventSequence = settledParent.historySequence,
                        settledEventDigest = settledParent.historyDigest,
                        retainedJournalHash = settledParent.commandDigest,
                        retainedCommandSequence = com.ukkera.pos.types.JournalSequence(settledParent.commandSequence),
                    )
                    NativeOriginalImportSettlementWitness(
                        ownerSource = invocation.source,
                        invocation = invocation,
                        lease = lease,
                        stage = NativeOriginalSettlementStage.IMPORT_SETTLED,
                        path = NativeOriginalSettlementPath.FRESH_IMPORT,
                        stableIdentity = stable,
                        provenance = candidate.provenance,
                        observedCutHead = settledParent,
                        observedCutStateRootDigest = settledRoot.digest,
                        storeIncarnationId = invocation.storeIncarnationId,
                        serviceIncarnationId = invocation.serviceIncarnationId,
                        invocationId = invocation.invocationId,
                        leaseId = lease.leaseId,
                    )
                }
            }
            is NativeOriginalSettlementCandidate.SameCutAlreadyPresent -> {
                // Genuine zero-write committed transaction: no captures/images, no prepared native child,
                // exact pre/post same parent head and anchor recordDigest, and root-authenticated entry.
                if (!zeroWritePrepared ||
                    bodyResult != NativeOriginalHistoryBodyResult.ALREADY_PRESENT ||
                    settlement.disposition != SelfOwnedNativeSqlDisposition.COMMITTED ||
                    nativeOriginalCapture != null ||
                    receiptMembershipChild != null ||
                    receiptMembershipCheckpointRoot != null ||
                    settlement.original.recordDigest != beforeOriginal.recordDigest ||
                    settledParent != candidate.parentCutHead ||
                    settledParent != beforeOriginal.record.parent) {
                    null
                } else {
                    val stable = NativeOriginalStableSettlementIdentity(
                        domain = candidate.projection.domain,
                        scope = candidate.projection.scope,
                        installationId = coordinates.installationId,
                        installationGenesisDigest = settledParent.installationGenesisDigest,
                        authorityAssignmentId = candidate.authority.assignmentId,
                        authorityDeviceId = candidate.authority.deviceId,
                        authorityEpoch = candidate.authority.epoch,
                        foundingActorId = candidate.foundingActorId,
                        intentOperationId = candidate.projection.intentOperationId,
                        recordingOperationId = candidate.projection.recordingOperationId,
                        originalSemanticDigest = candidate.originalSemanticDigest,
                        originalBodyDigest = candidate.originalBodyDigest,
                        certificateDigest = candidate.certificateDigest,
                        requirementDigest = candidate.requirementDigest,
                        masterSource = candidate.projection.masterSource,
                        clientSource = candidate.projection.clientSource,
                        originalRuntimeParent = candidate.provenance.runtimeParent,
                        settledEventSequence = candidate.retainedEventSequence,
                        settledEventDigest = candidate.retainedEventDigest,
                        retainedJournalHash = candidate.retainedJournalHash,
                        retainedCommandSequence = candidate.retainedCommandSequence,
                    )
                    NativeOriginalImportSettlementWitness(
                        ownerSource = invocation.source,
                        invocation = invocation,
                        lease = lease,
                        stage = NativeOriginalSettlementStage.IMPORT_SETTLED,
                        path = NativeOriginalSettlementPath.SAME_CUT_ALREADY_PRESENT,
                        stableIdentity = stable,
                        provenance = candidate.provenance,
                        observedCutHead = settledParent,
                        observedCutStateRootDigest = candidate.parentStateRootDigest,
                        storeIncarnationId = invocation.storeIncarnationId,
                        serviceIncarnationId = invocation.serviceIncarnationId,
                        invocationId = invocation.invocationId,
                        leaseId = lease.leaseId,
                    )
                }
            }
        }
    } catch (_: Exception) {
        // Optional post-commit witness minting must never throw into writerLoanLocked and poison the writer.
        null
    }

    /** Only the exact native ingress branch opens this read. No typed certificate,
     * mutable write, employee action, or second command can borrow the selector. */
    internal suspend fun recordedNativePaymentStock(
        caller: TransactionView,
        original: RetainedCommandEvidence,
        stockProducers: Map<AggregateKey, StreamedProducerIdentityV2>,
    ): RetainedCommandEvidence? {
        check(nativeRecordedPaymentReader == null && original.command == NativeOriginalDomain.RETAIL_PAYMENT_V3.command)
        val current = currentCoroutineContext()
        requireNativeOriginalBody(caller, current)
        if (!owner.operational) return null
        val lease = checkNotNull(originalLease)
        val certificate = PhysicalCommittedStartProjectionV1.parse(lease.retained.certificate)
        check(certificate.scope == original.scope && certificate.command == original.command &&
            certificate.intentOperationId == original.operationId && certificate.intentSemanticDigest == original.semanticDigest &&
            certificate.originalActorId == original.originalActorId && certificate.journalHash == original.journalHash &&
            certificate.assignmentId == original.assignmentId && certificate.epoch == original.authorityEpoch &&
            certificate.sequence == original.sequence && certificate.resultDigest == original.resultHash &&
            certificate.recordedAt == original.recordedAt)
        nativeRecordedPaymentReader = caller
        try {
            return recordedPaymentStock(caller, original, stockProducers, interactiveStart = null)
        } finally {
            nativeRecordedPaymentReader = null
        }
    }

    internal suspend fun cashConfigurationOriginalSources(caller: TransactionView,
        operationId: OperationId): RuntimeHistoricalCashConfigurationSources? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(this, caller, operationId, activeLegacyReader)
        return try { reader.readCashConfigurationAncestor() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            try { if (runtimeHistoryCaptureDiagnosticsEnabled()) reportRuntimeHistoryLoanFailure(failure) } catch (_: Throwable) { }
            null
        }
        finally { reader.clear(); requireClosedRejectedSourceRead(caller) }
    }

    // Only the exact frame's existing guarded legacy callback can lend its
    // complete native data to a nested selector. No typed proof is lent.
    private var activeLegacyReader: RoomClosedRejectedOriginalSources? = null

    internal suspend fun <T> withLegacyBusinessSources(caller: TransactionView, rootOperationId: OperationId,
        use: suspend (RuntimeLegacyBusinessSourceGraph) -> T): T? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(this, caller, rootOperationId)
        val loan = RuntimeLegacySourceLoan { requireClosedRejectedSourceRead(caller) }
        return try {
            loan.read {
                val graph = reader.legacyBusinessGraph(loan) ?: return@read null
                val previous = activeLegacyReader
                activeLegacyReader = reader
                try { use(graph) } finally { activeLegacyReader = previous }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            try { if (runtimeHistoryCaptureDiagnosticsEnabled()) reportRuntimeHistoryLoanFailure(failure) } catch (_: Throwable) { }
            null
        } finally { loan.close(); reader.clear(); requireClosedRejectedSourceRead(caller) }
    }

    internal suspend fun hasOriginalPurchaseApprovalDeadline(caller: TransactionView,
        operationId: OperationId, deadline: UtcInstant): Boolean {
        requireClosedRejectedSourceRead(caller)
        if (!owner.operational) return false
        val retained = (caller.originalForKernel(operationId) as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (!retained.committed || retained.code != "committed" || retained.nativeOriginalProvenance != null ||
            retained.operationId != operationId || retained.command != CommandKey("local.purchasing.order.approve", 1) ||
            retained.scope != coordinates.scope || retained.assignmentId != coordinates.assignmentId ||
            retained.authorityEpoch.value != originalParent.commandEpoch) return false
        val id = DomainId(operationId.value)
        val record = native.original.record
        val decision = record.finalDeadlineDecisions.singleOrNull { it.declaration.originalOperationId == id } ?: return false
        // This frame's native anchor has already authenticated this decision and
        // startup joined the whole history. Match it to the actual immutable SQL
        // original, never the query's time, a current aggregate, or a caller proof.
        val selected = decision.scope == coordinates.scope && decision.originalAllocationDigest == record.allocation.digest &&
            decision.child.installationGenesisDigest == originalParent.installationGenesisDigest &&
            decision.child.historySequence <= originalParent.historySequence &&
            (decision.child.historySequence < originalParent.historySequence || decision.child == originalParent) &&
            decision.child.commandEpoch == retained.authorityEpoch.value &&
            decision.child.commandSequence == retained.sequence.value && decision.child.commandDigest == retained.journalHash &&
            decision.declaration.originalRequestId == id && decision.declaration.originalRequestDigest == retained.semanticDigest &&
            decision.declaration.mustCommitBefore == deadline && decision.finalWall < deadline
        requireClosedRejectedSourceRead(caller)
        return selected
    }

    internal suspend fun <T> withCurrentLegacyBusinessSources(caller: TransactionView, key: AggregateKey,
        use: suspend (RuntimeCurrentLegacyBusinessSources) -> T): T? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(this, caller, null)
        val loan = RuntimeLegacySourceLoan { requireClosedRejectedSourceRead(caller) }
        return try {
            loan.read {
                val selected = reader.currentLegacyBusinessGraph(loan, key) ?: return@read null
                val previous = activeLegacyReader
                activeLegacyReader = reader
                try { use(selected) } finally { activeLegacyReader = previous }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            try { if (runtimeHistoryCaptureDiagnosticsEnabled()) reportRuntimeHistoryLoanFailure(failure) } catch (_: Throwable) { }
            null
        } finally { loan.close(); reader.clear(); requireClosedRejectedSourceRead(caller) }
    }

    internal suspend fun foodCheckRejectedOriginalSources(caller: TransactionView,
        operationId: OperationId): RuntimeHistoricalFoodCheckRejectedSources? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(this, caller, operationId)
        return try {
            reader.readFoodCheck()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }
        finally { reader.clear(); requireClosedRejectedSourceRead(caller) }
    }

    /** Separate closed table-refusal lane; no request-selected profile or FOOD marker.
     * Literal original ownership sources remain DATA pending the installed business join. */
    internal suspend fun foodTableAssignmentRejectedOriginalSources(caller: TransactionView,
        operationId: OperationId): RuntimeHistoricalFoodTableAssignmentRejectedSources? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(this, caller, operationId)
        return try {
            reader.readFoodTableAssignment()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }
        finally { reader.clear(); requireClosedRejectedSourceRead(caller) }
    }

    /** Separate ordinary payment-refusal selection over the shared bounded native traversal.
     * It supplies actual observed BEFORE literals only; no FOOD marker or financial grant. */
    internal suspend fun foodPaymentAlreadyAppliedOriginalSources(caller: TransactionView,
        operationId: OperationId): RuntimeHistoricalFoodPaymentAlreadyAppliedSources? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(this, caller, operationId)
        return try {
            reader.readFoodPaymentAlreadyApplied()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }
        finally { reader.clear(); requireClosedRejectedSourceRead(caller) }
    }

    internal suspend fun foodPaymentValueMismatchOriginalSources(caller: TransactionView,
        operationId: OperationId): RuntimeHistoricalFoodPaymentValueMismatchSources? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(this, caller, operationId)
        return try {
            reader.readFoodPaymentValueMismatch()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }
        finally { reader.clear(); requireClosedRejectedSourceRead(caller) }
    }

    internal suspend fun checkoutState(caller: TransactionView): RuntimeHistoryCheckoutState? {
        if (!owner.operational) return null
        body()
        if (originalInvocation != null || operationId != null || actorId != null ||
            commandAuthorizationCapture != null || finalDeadline != null) return null
        requireClosedRejectedSourceRead(caller)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(originalParent))
        return RuntimeHistoryCheckoutState(root, checkpointPointNodes) {
            // Approval preparation may register its evidence while the frame
            // still holds the parent cut and has made no SQL writes.
            requireSettledSourceRead(caller, allowPreparedApproval = true)
            check(owner.operational)
        }
    }

    /** Rooted commit-phase guard. A retained ordinary checkout state proves current SQLite
     * reads against [originalParent]'s root; that is exact only while this frame has captured no
     * business-table change. No staged same-frame root is composed: any such change refuses. */
    internal suspend fun requireBusinessParentUnmutated(caller: TransactionView) {
        body()
        check(owner.rootedBusinessReads && owner.operational && view === caller && writerActor != null &&
            caller.scope == coordinates.scope && originalInvocation == null && originalLease == null && originalStore == null)
        check(scalar(commitPhaseBusinessCaptureSql) == 0L)
        check(scalar(commitPhaseBusinessImageSql) == 0L)
    }

    /** Approval preparation can already have recorded unrelated protected throttle writes.
     * Only these immutable/insert-once business read lanes require their tables unmodified. */
    private suspend fun requireSettledBusinessPointCut(
        caller: TransactionView,
        tables: Set<RuntimeHistoryTableV2>,
    ): NativeHistoryRecordedHeadV2 {
        check(view === caller && writerActor != null && caller.scope == coordinates.scope &&
            originalInvocation == null && originalLease == null && originalStore == null)
        val parent = requireSettledProtectedAuthLane(requireGloballyUnmutated = false)
        val tags = tables.joinToString(",") { it.tag.toString() }
        check(scalar("SELECT EXISTS(SELECT 1 FROM runtime_history_capture_v2 WHERE tableTag IN ($tags))") == 0L)
        check(scalar(tables.joinToString(" UNION ALL ", "SELECT EXISTS(", ")") {
            "SELECT 1 FROM temp.`__rh_image_${it.tag}`"
        }) == 0L)
        return parent
    }

    internal suspend fun verifySettledOperationAbsence(id: OperationId) {
        val caller = checkNotNull(view)
        val tables = setOf(RuntimeHistoryTableV2.OPERATION, RuntimeHistoryTableV2.JOURNAL)
        val parent = requireSettledBusinessPointCut(caller, tables)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        RuntimeHistoryStateValues.verifyRetainedOriginal(root, checkpointPointNodes,
            coordinates.scope, parent.historySequence, id, null)
        check(requireSettledBusinessPointCut(caller, tables) == parent)
    }

    internal suspend fun verifySettledHistoricalKey(table: RuntimeHistoryTableV2, key: ByteArray): Boolean {
        check(table == RuntimeHistoryTableV2.OPERATION || table == RuntimeHistoryTableV2.AGGREGATE)
        val caller = checkNotNull(view)
        val tables = setOf(table)
        val parent = requireSettledBusinessPointCut(caller, tables)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        val tip = readTip(table, key)
        try {
            val state = RuntimeHistoryCheckoutState(root, checkpointPointNodes) {
                check(requireSettledBusinessPointCut(caller, tables) == parent)
            }
            state.requireRowTip(table, key, tip)
            state.requireCut()
            return tip != null
        } finally { tip?.key?.fill(0) }
    }

    internal suspend fun verifySettledReservationAggregate(
        caller: TransactionView,
        key: AggregateKey,
        row: StoredAggregate?,
    ) {
        check(key.kind == ReservedOperations.KIND)
        val tables = setOf(RuntimeHistoryTableV2.AGGREGATE)
        val parent = requireSettledBusinessPointCut(caller, tables)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        val state = RuntimeHistoryCheckoutState(root, checkpointPointNodes) {
            check(requireSettledBusinessPointCut(caller, tables) == parent)
        }
        state.requireAggregate(key, row)
        state.requireCut()
    }

    /** Authenticate one selected operation/journal pair (or proved both-absent result) against
     * this admitted native frame's unchanged settled checkpoint root. Supports both OPERATIONAL
     * and POLICY_HELD result recovery, with or without a stock codec installed. */
    internal suspend fun verifySettledRetainedOriginal(
        caller: TransactionView,
        operationId: OperationId,
        original: RetainedOriginalV2?,
    ) {
        body()
        // Installing frames have no admitted settled parent cut yet; requireFrame above already
        // refused UNKNOWN/CLOSED. Admitted OPERATIONAL and POLICY_HELD frames must verify.
        if (!owner.permitsHeldResults) return
        requireClosedRejectedSourceRead(caller)
        val parent = originalParent
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        RuntimeHistoryStateValues.verifyRetainedOriginal(
            root = root,
            nodes = checkpointPointNodes,
            scope = coordinates.scope,
            maxHistorySequence = parent.historySequence,
            operationId = operationId,
            original = original,
        )
        requireClosedRejectedSourceRead(caller)
        check(originalParent == parent)
    }

    internal suspend fun requireClosedRejectedSourceRead(caller: TransactionView) =
        requireSettledSourceRead(caller, allowPreparedApproval = false)

    private suspend fun requireSettledSourceRead(caller: TransactionView, allowPreparedApproval: Boolean) {
        body(); requireNoApprovalRetirement()
        val actual = currentCoroutineContext()
        actual.ensureActive()
        val retained = owner.originalRecord
        val nativeRead = nativeRecordedPaymentReader === caller
        if (nativeRead) {
            check(writerActor == null)
            requireNativeOriginalBody(caller, actual)
        } else check(writerActor != null && originalInvocation == null && originalLease == null && originalStore == null)
        val approval = approvalUseCapture
        val approvalUnmodified = approval == null || (allowPreparedApproval && !nativeRead &&
            approval.issued.record.requestorId == writerActor && approval.images.isEmpty() &&
            approval.consumed == null && approval.event == null && approval.consumedAt == null)
        check(actual == coroutineContext && connection.inTransaction() && view === caller &&
            caller.scope == coordinates.scope && owner.permitsHeldResults && native.original.record.pending == null &&
            native.original.record.receipt != null && native.original.record.issuerAcknowledgement != null &&
            native.original.record.firstChild != null && native.original.record.parent != null &&
            native.original.lifetimeId == retained.lifetimeId && native.original.recordDigest == retained.recordDigest &&
            native.original.record.allocation.digest == retained.record.allocation.digest &&
            native.original.record.parent == retained.record.parent && originalParent.commandEpoch == originalAuthority.epoch.value &&
            commandAuthorizationCapture == null && operationId == null && actorId == null &&
            authenticationCapture == null && authenticationEvidence == null && throttleEvidence == null &&
            approvalUnmodified && !approvalAttemptCompletion && approvalIssuanceCapture == null && approvalIssuanceEvidence == null &&
            sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null &&
            employeeProvisioningCapture == null && employeeProvisioningEvidence == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null &&
            employeePolicyActivationCapture == null && employeePolicyActivationEvidence == null && employeePolicyActivationNative == null &&
            deviceAdmissionCapture == null && deviceAdmissionEvidence == null && deviceAdmissionNative == null &&
            nativeOriginalCapture == null && installationReceipt == null && definitionBytes == null && factBytes == null &&
            finalDeadline == null && !finalDeadlineCaptured)
        if (closedSourceReadDepth == 0) {
            check(scalar("SELECT count(*) FROM runtime_history_capture_v2") == 0L &&
                scalar("SELECT count(*) FROM runtime_history_write_frame_v2") == 1L)
            requireEmptyImages()
        }
    }

    /** Closed fixed-table wrappers for the bounded native literal reader. The caller cannot
     * supply SQL, a table name, a column list or a historical point-query facade. */
    internal suspend fun foodCheckHistoryHead(): RuntimeHistoryHeadRowV2 =
        foodCheckFixedPhysical(RuntimeHistoryTableV2.HEAD, " FROM runtime_history_head_v2 WHERE singleton=1", emptyList()) { it.head() }
    internal fun earlierSourceHead(requested: RetainedCommandEvidence): NativeHistoryRecordedHeadV2? {
        body()
        return owner.earlierSourceHead(this, requested)
    }
    internal suspend fun historicalSourcePrefixCensus(through: Long): RoomHistoricalSourcePrefixCensus {
        body()
        check(currentCoroutineContext() == coroutineContext && through in 1 until originalParent.historySequence)
        return connection.usePrepared(
            "SELECT (SELECT count(*) FROM runtime_history_event_v2 WHERE sequence<=?)," +
                "(SELECT count(*) FROM runtime_history_row_version_v2 WHERE sequence<=?)," +
                "(SELECT count(*) FROM runtime_history_chunk_v2 WHERE sequence<=?)"
        ) { statement ->
            for (index in 1..3) statement.bindLong(index, through)
            check(statement.step())
            val counts = RoomHistoricalSourcePrefixCensus(statement.getLong(0), statement.getLong(1), statement.getLong(2))
            check(!statement.step())
            counts
        }
    }
    internal suspend fun foodCheckHistoryEvent(sequence: Long): RuntimeHistoryEventRowV2 =
        foodCheckFixedPhysical(RuntimeHistoryTableV2.EVENT, " FROM runtime_history_event_v2 WHERE sequence=?", listOf(sequence)) { it.event() }

    /** Select one original at the settled cut. The operation pointer and actual event must
     * both match the checkpoint before the capsule or literal writes can be read. */
    internal suspend fun checkpointOriginalEvent(caller: TransactionView,
        operationId: OperationId): RuntimeHistorySelectedEventV2? {
        requireClosedRejectedSourceRead(caller)
        val root = checkpointStateRoot()
        val proof = checkpointPointNodes.readPoint(root, RuntimeHistoryStateValues.originalKey(DomainId(operationId.value)))
        if (proof == RuntimeStateTreePointResultV1.Absent) {
            requireClosedRejectedSourceRead(caller)
            return null
        }
        val entry = (proof as RuntimeStateTreePointResultV1.Present).entry
        val selected = HistoryBinaryReaderV2(entry.unsafeValue(), RuntimeHistoryStateValues.ORIGINAL_VALUE_BYTES)
        val sequence = try { selected.long() } finally { selected.clear() }
        val event = checkpointEvent(sequence, root, checkpointPointNodes)
        historyShapeV2(entry.unsafeValue().contentEquals(RuntimeHistoryStateValues.originalValue(event.header)))
        requireClosedRejectedSourceRead(caller)
        return event
    }

    /** The settled root authenticates any one prior event without walking intervening events. */
    internal suspend fun checkpointEvent(caller: TransactionView, sequence: Long): RuntimeHistorySelectedEventV2 {
        requireClosedRejectedSourceRead(caller)
        if (closedSourceReadDepth > 0) {
            cachedCheckpointEvents.remove(sequence)?.let { cached ->
                cachedCheckpointEvents[sequence] = cached
                requireClosedRejectedSourceRead(caller)
                return cached
            }
        }
        val root = checkpointStateRoot()
        val event = checkpointEvent(sequence, root, checkpointPointNodes)
        if (closedSourceReadDepth > 0) {
            while (cachedCheckpointEvents.size >= 256) {
                cachedCheckpointEvents.remove(cachedCheckpointEvents.keys.first())
            }
            cachedCheckpointEvents[sequence] = event
        }
        requireClosedRejectedSourceRead(caller)
        return event
    }

    private suspend fun checkpointEvent(sequence: Long, root: RuntimeStateTreeRootV1,
        nodes: RoomRuntimeHistoryStateNodes): RuntimeHistorySelectedEventV2 {
        val parent = originalParent
        historyShapeV2(sequence in 1..parent.historySequence)
        val digest = if (sequence == parent.historySequence) parent.historyDigest else {
            val anchored = nodes.readPoint(root, RuntimeHistoryStateValues.eventKey(sequence))
                as? RuntimeStateTreePointResultV1.Present ?: error("Checkpoint event is missing")
            PayloadDigest(historyUtf8V2(anchored.entry.unsafeValue()))
        }
        val record = native.original.record
        val attempt = checkNotNull(record.attempt).facts
        val event = foodCheckHistoryEvent(sequence)
        try {
            val header = event.checkedHeader()
            RuntimeHistoryCodecV2.authenticateCheckpointEvent(event, digest, header)
            historyShapeV2(header.sequence == sequence && header.scope == scopeKey &&
                header.storageId == coordinates.storageInstanceId &&
                header.bindingDigest == record.allocation.originalNativeBindingDigest &&
                header.originalAllocationDigest == record.allocation.digest && header.definitionDigest == record.definition?.definitionDigest &&
                header.installationAttemptId == attempt.issuedAttemptId && header.installationAttemptSequence == attempt.attemptSequence &&
                header.assignmentId == coordinates.assignmentId && header.installationGenesisDigest == parent.installationGenesisDigest)
            return RuntimeHistorySelectedEventV2(header, digest, event.encodedBytes)
        } finally { event.header.fill(0) }
    }

    /**
     * Zero-write rooted verification of a persisted shadow discovery root's anchor head/state-root
     * and settled originals against this exact live settled checkpoint state tree (`HISTORY_EVENT`,
     * `RETAINED_ORIGINAL`, `JOURNAL_OPERATION`), the selected event's authenticated native-original
     * capsule (`RuntimeNativeOriginalImportEvidenceV1`), its rooted `operation_result` +
     * `journal_envelope`, and the registered domain interpreter's KNOWN physical projection.
     *
     * Independently reconstructs every immutable field of [NativeOriginalStableSettlementIdentity]
     * from authenticated native/capsule/retained sources rather than trusting the query's digest.
     * Performs zero history scans, zero SQL writes, and zero anchor mutations; preserves cancellation.
     */
    internal suspend fun verifySettledOriginalAncestry(
        query: NativeOriginalSettledAncestryQuery,
        retailInterpreters: Map<NativeOriginalDomain, NativeOriginalImportInterpreter>,
    ): Pair<NativeOriginalSettledAncestryVerification.Reason?, VerifiedSettledAncestryPoint?> {
        currentCoroutineContext().ensureActive()
        if (!owner.operational) return NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE to null
        val original = native.original
        val record = original.record
        val liveParent = record.parent
            ?: return NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE to null
        if (record.pending != null || record.issuerAcknowledgement == null ||
            record.firstChild == null || record.receipt == null ||
            record.roleIntent?.role != NativeHistoryDesiredRoleV2.RUN ||
            record.attempt?.phase != NativeHistoryAttemptPhaseV2.COMPLETED ||
            record.retiredAttempts.any { it.issuerRetirementDigest == null }) {
            return NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE to null
        }
        if (query.scope != coordinates.scope ||
            query.installationId != coordinates.installationId ||
            query.installationGenesisDigest != liveParent.installationGenesisDigest ||
            query.authorityAssignmentId != coordinates.assignmentId ||
            query.authorityDeviceId != coordinates.deviceId ||
            query.authorityEpoch != owner.originalAuthority.epoch ||
            query.foundingActorId != coordinates.firstActorId) {
            return NativeOriginalSettledAncestryVerification.Reason.GENESIS_OR_OWNER_MISMATCH to null
        }
        val anchor = query.anchorObservedHead
        if (liveParent.historySequence < anchor.historySequence) {
            return NativeOriginalSettledAncestryVerification.Reason.HISTORY_CUT_ROLLBACK to null
        }
        val liveRoot = try {
            RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(liveParent))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE to null
        }
        val nodes = RoomRuntimeHistoryStateNodes(connection)
        if (!verifyRootedFoundingIdentityPresence(liveRoot, nodes)) {
            return NativeOriginalSettledAncestryVerification.Reason.GENESIS_OR_OWNER_MISMATCH to null
        }
        // 1. Prove exact anchor head and checkpoint state root in the live settled chain.
        if (liveParent.historySequence == anchor.historySequence) {
            if (liveParent != anchor || liveRoot.digest != query.anchorObservedStateRootDigest) {
                return NativeOriginalSettledAncestryVerification.Reason.ANCHOR_HEAD_OR_ROOT_MISMATCH to null
            }
        } else {
            val anchorEvent = try {
                authenticateSettledEventForAncestry(anchor.historySequence, liveParent, liveRoot, nodes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
                ?: return NativeOriginalSettledAncestryVerification.Reason.ANCHOR_HEAD_OR_ROOT_MISMATCH to null
            val h = anchorEvent.header
            if (anchorEvent.digest != anchor.historyDigest ||
                h.sequence != anchor.historySequence ||
                h.installationGenesisDigest != anchor.installationGenesisDigest ||
                h.commandEpoch != anchor.commandEpoch ||
                h.commandSequence != anchor.commandSequence ||
                h.commandDigest != anchor.commandDigest ||
                h.roleCommitment != anchor.roleCommitment ||
                h.recoveryCommitment != anchor.recoveryCommitment ||
                h.checkpoint?.root != query.anchorObservedStateRootDigest) {
                return NativeOriginalSettledAncestryVerification.Reason.ANCHOR_HEAD_OR_ROOT_MISMATCH to null
            }
        }
        // 2. Prove every settled original identity via rooted RETAINED_ORIGINAL, JOURNAL_OPERATION,
        //    HISTORY_EVENT, selected-event authenticated native-original capsule, rooted committed
        //    operation_result + journal_envelope, KNOWN projection, and full identity reconstruction.
        val settled = query.settledIdentities.sortedBy { it.clientSource.allocationId.value }
        val verifiedDigests = ArrayList<PayloadDigest>(settled.size)
        for (id in settled) {
            currentCoroutineContext().ensureActive()
            if (!NativeOriginalStableSettlementIdentity.supportsDomain(id.domain) ||
                id.settledEventSequence > liveParent.historySequence ||
                id.retainedCommandSequence.value > liveParent.commandSequence) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            val interpreter = retailInterpreters[id.domain]
            if (interpreter == null || interpreter.domain != id.domain) {
                return NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE to null
            }
            val originalProof = try {
                RuntimeStateTreeV1.get(liveRoot, RuntimeHistoryStateValues.originalKey(DomainId(id.recordingOperationId.value)), nodes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
            val originalEntry = (originalProof as? RuntimeStateTreePointResultV1.Present)?.entry
                ?: return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            val journalProof = try {
                RuntimeStateTreeV1.get(liveRoot, RuntimeHistoryStateValues.journalOperationKey(id.recordingOperationId), nodes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
            val journalEntry = (journalProof as? RuntimeStateTreePointResultV1.Present)?.entry
                ?: return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            val originalReader = HistoryBinaryReaderV2(originalEntry.unsafeValue(), RuntimeHistoryStateValues.ORIGINAL_VALUE_BYTES)
            val originalHistSeq: Long
            val originalEpoch: Long
            val originalCmdSeq: Long
            val originalJournalHash: PayloadDigest
            try {
                originalHistSeq = originalReader.long()
                originalEpoch = originalReader.long()
                originalCmdSeq = originalReader.long()
                originalJournalHash = originalReader.digest()
                originalReader.digest()
                originalReader.end()
            } catch (_: Exception) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            } finally { originalReader.clear() }
            val journalReader = HistoryBinaryReaderV2(journalEntry.unsafeValue(), 8)
            val journalHistSeq = try {
                journalReader.long().also { journalReader.end() }
            } catch (_: Exception) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            } finally { journalReader.clear() }
            if (originalHistSeq != id.settledEventSequence ||
                journalHistSeq != id.settledEventSequence ||
                originalEpoch != id.authorityEpoch.value ||
                originalCmdSeq != id.retainedCommandSequence.value ||
                originalJournalHash != id.retainedJournalHash) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            val settledEvent = try {
                authenticateSettledEventForAncestry(id.settledEventSequence, liveParent, liveRoot, nodes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
                ?: return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            val eh = settledEvent.header
            val expectedOriginalValue = RuntimeHistoryStateValues.originalValue(eh)
            val originalValueMatches = try {
                originalEntry.unsafeValue().contentEquals(expectedOriginalValue)
            } finally { expectedOriginalValue.fill(0) }
            if (!originalValueMatches ||
                settledEvent.digest != id.settledEventDigest ||
                eh.purpose != RuntimeWritePurposeV2.COMMAND_APPLY ||
                eh.scope != scopeKey ||
                eh.commandEpoch != id.authorityEpoch.value ||
                eh.commandSequence != id.retainedCommandSequence.value ||
                eh.commandDigest != id.retainedJournalHash ||
                eh.parentSequence != id.originalRuntimeParent.sequence.value ||
                eh.parentDigest != id.originalRuntimeParent.frameHash) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            // Read and authenticate ONLY this single selected event's trailing capsule chunks.
            val (nativeIntent, imported) = try {
                readAuthenticatedNativeOriginalCapsule(eh)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
                ?: return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            val prov = imported.provenance
            if (nativeIntent.purposeTag != RuntimeWritePurposeV2.COMMAND_APPLY.tag ||
                nativeIntent.originalOperationId != DomainId(imported.producer.operationId.value) ||
                nativeIntent.originalRequestId != DomainId(imported.producer.operationId.value) ||
                nativeIntent.originalActorId != imported.producer.originalActorId ||
                nativeIntent.originalRequestDigest != imported.producer.semanticDigest ||
                imported.scope != coordinates.scope ||
                imported.producer.command != id.domain.command ||
                prov.nativeOriginal.domainProfile != id.domain.domainProfile ||
                prov.historicalStart.originalActorId != coordinates.firstActorId ||
                prov.currentWriter.installationId != coordinates.installationId ||
                prov.currentWriter.masterDeviceId != coordinates.deviceId ||
                prov.currentWriter.assignmentId != coordinates.assignmentId ||
                prov.currentWriter.epoch != owner.originalAuthority.epoch ||
                prov.runtimeParent.sequence.value != eh.parentSequence ||
                prov.runtimeParent.frameHash != eh.parentDigest) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            // Point-read rooted operation_result + journal_envelope and decode retained original body.
            val retained = try {
                readAuthenticatedSettledOriginalEvidence(id.recordingOperationId, originalEpoch, originalCmdSeq, originalJournalHash)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
                ?: return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            if (!retained.committed ||
                retained.scope != imported.scope ||
                retained.operationId != imported.producer.operationId ||
                retained.originalActorId != imported.producer.originalActorId ||
                retained.command != imported.producer.command ||
                retained.semanticDigest != imported.producer.semanticDigest ||
                retained.assignmentId != coordinates.assignmentId ||
                retained.authorityEpoch != owner.originalAuthority.epoch ||
                retained.sequence.value != eh.commandSequence ||
                retained.journalHash != eh.commandDigest ||
                retained.nativeOriginalProvenance != prov) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            val actualBodyDigest = sha256(retained.normalized.bytes())
            val actualSemanticDigest = semanticDigest(
                retained.scope, retained.originalActorId, retained.command, retained.normalized)
            val actualRequirementDigest = sha256(imported.canonicalRequirement.bytes())
            val actualCertificateDigest = sha256(imported.certificate.bytes())
            if (actualBodyDigest != prov.nativeOriginal.originalBodyDigest ||
                actualSemanticDigest != prov.nativeOriginal.originalSemanticDigest ||
                actualRequirementDigest != prov.nativeOriginal.requirementDigest ||
                actualCertificateDigest != prov.nativeOriginal.certificateDigest) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            // Prove KNOWN physical projection via the registered domain interpreter (refuse UNKNOWN).
            val evidenceKind = try {
                interpreter.classifySettledBody(
                    imported.canonicalRequirement, retained.normalized)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                NativeOriginalEvidenceKind.UNKNOWN
            }
            if (evidenceKind != NativeOriginalEvidenceKind.KNOWN) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            if (!verifyRootedFoundingHistoricalStart(
                    parent = liveParent,
                    root = liveRoot,
                    nodes = nodes,
                    domain = id.domain,
                    historicalStart = prov.historicalStart,
                    recordingOperationId = prov.nativeOriginal.recordingOperationId,
                    masterSource = prov.nativeOriginal.masterSource,
                    clientSource = prov.nativeOriginal.clientSource,
                    canonicalRequirement = imported.canonicalRequirement,
                    certificateBytes = imported.certificate,
                    maxStartSequence = eh.sequence - 1L,
                )) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            // Independently reconstruct NativeOriginalStableSettlementIdentity from authenticated
            // native/capsule/retained sources and require exact bit-for-bit equality with query.
            val reconstructed = try {
                NativeOriginalStableSettlementIdentity(
                    domain = id.domain,
                    scope = imported.scope,
                    installationId = prov.currentWriter.installationId,
                    installationGenesisDigest = liveParent.installationGenesisDigest,
                    authorityAssignmentId = prov.currentWriter.assignmentId,
                    authorityDeviceId = prov.currentWriter.masterDeviceId,
                    authorityEpoch = prov.currentWriter.epoch,
                    foundingActorId = prov.historicalStart.originalActorId,
                    intentOperationId = prov.historicalStart.intentOperationId,
                    recordingOperationId = prov.nativeOriginal.recordingOperationId,
                    originalSemanticDigest = actualSemanticDigest,
                    originalBodyDigest = actualBodyDigest,
                    certificateDigest = actualCertificateDigest,
                    requirementDigest = actualRequirementDigest,
                    masterSource = prov.nativeOriginal.masterSource,
                    clientSource = prov.nativeOriginal.clientSource,
                    originalRuntimeParent = prov.runtimeParent,
                    settledEventSequence = eh.sequence,
                    settledEventDigest = settledEvent.digest,
                    retainedJournalHash = retained.journalHash,
                    retainedCommandSequence = retained.sequence,
                )
            } catch (_: IllegalArgumentException) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            if (reconstructed != id || reconstructed.stableIdentityDigest != id.stableIdentityDigest) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            verifiedDigests += reconstructed.stableIdentityDigest
        }
        return null to VerifiedSettledAncestryPoint(
            nativeLifetimeId = original.lifetimeId,
            originalRecordDigest = original.recordDigest,
            liveSettledHead = liveParent,
            liveStateRootDigest = liveRoot.digest,
            verifiedIdentityDigests = verifiedDigests.toList(),
        )
    }

    internal class VerifiedSettledAncestryPoint(
        val nativeLifetimeId: DomainId,
        val originalRecordDigest: PayloadDigest,
        val liveSettledHead: NativeHistoryRecordedHeadV2,
        val liveStateRootDigest: PayloadDigest,
        val verifiedIdentityDigests: List<PayloadDigest>,
    )

    private suspend fun readAuthenticatedNativeOriginalCapsule(
        header: RuntimeHistoryEventHeaderV2,
    ): Pair<NativeHistoryOriginalIntentV2, RuntimeNativeOriginalImportEvidenceV1>? {
        val capsule = RuntimeHistoryCapsule(header, capsuleOnly = true)
        try {
            val first = (header.imageBytes / RuntimeHistoryProfileV2.MAX_CHUNK_BYTES).toInt()
            for (ordinal in first until header.chunkCount) {
                currentCoroutineContext().ensureActive()
                val chunk: RuntimeHistoryChunkRowV2 = connection.usePrepared<RuntimeHistoryChunkRowV2?>(
                    "SELECT typeof(digest),length(digest),digest,typeof(bytes),length(bytes),bytes " +
                        "FROM runtime_history_chunk_v2 WHERE sequence=? AND ordinal=?") { s ->
                    s.bindLong(1, header.sequence); s.bindLong(2, ordinal.toLong())
                    if (!s.step()) return@usePrepared null
                    check(s.getText(0) == "text" && s.getColumnType(1) == 1 && s.getLong(1) == 64L &&
                        s.getColumnType(2) == 3 && s.getText(3) == "blob" && s.getColumnType(4) == 1 &&
                        s.getLong(4) in 1L..RuntimeHistoryProfileV2.MAX_CHUNK_BYTES.toLong() && s.getColumnType(5) == 4)
                    val stored = s.getBlob(5)
                    val bytes = try {
                        check(stored.size.toLong() == s.getLong(4))
                        StorageBlobCompressionV1.decodeHistoryChunk(stored)
                    } catch (failure: Throwable) {
                        stored.fill(0); throw failure
                    }
                    if (bytes !== stored) stored.fill(0)
                    try {
                        val digest = s.getText(2)
                        check(RuntimeHistoryCodecV2.chunkDigest(header.sequence, ordinal, bytes).value == digest && !s.step())
                        RuntimeHistoryChunkRowV2(header.sequence, ordinal, digest, bytes)
                    } catch (failure: Throwable) { bytes.fill(0); throw failure }
                } ?: return null
                try { capsule.append(chunk) } finally { chunk.bytes.fill(0) }
            }
            val intent = capsule.finish()
            if (!RuntimeNativeOriginalImportEvidenceCodec.hasProfile(capsule.facts)) return null
            val evidence = RuntimeNativeOriginalImportEvidenceCodec.decode(capsule.facts)
            return intent to evidence
        } finally {
            capsule.clear()
        }
    }

    private suspend fun readAuthenticatedSettledOriginalEvidence(
        operationId: OperationId,
        expectedEpoch: Long,
        expectedSequence: Long,
        expectedJournalHash: PayloadDigest,
    ): RetainedCommandEvidence? {
        val opPhysical = readPhysicalRow(RuntimeHistoryTableV2.OPERATION, "rowid",
            " FROM main.operation_result WHERE scope=? AND operationId=?",
            listOf(scopeKey, operationId.value))
        val op = try { RuntimeHistoryRowViewV2(opPhysical).operation() } finally { opPhysical.clear() }
        try {
            if (op.epoch != expectedEpoch || op.sequence != expectedSequence) return null
            val journalPhysical = readPhysicalRow(RuntimeHistoryTableV2.JOURNAL, "rowid",
                " FROM main.journal_envelope WHERE scope=? AND epoch=? AND sequence=?",
                listOf(scopeKey, expectedEpoch, expectedSequence))
            val journal = try { RuntimeHistoryRowViewV2(journalPhysical).journal() } finally { journalPhysical.clear() }
            try {
                if (journal.operationId != operationId.value || journal.hash != expectedJournalHash.value) return null
                return decodeRetainedCommand(coordinates.scope, operationId, op, journal)
            } finally { journal.envelope.fill(0) }
        } finally { op.result.fill(0) }
    }

    private suspend fun authenticateSettledEventForAncestry(
        sequence: Long,
        parent: NativeHistoryRecordedHeadV2,
        root: RuntimeStateTreeRootV1,
        nodes: RoomRuntimeHistoryStateNodes,
    ): RuntimeHistorySelectedEventV2? {
        if (sequence !in 1L..parent.historySequence) return null
        val digest = if (sequence == parent.historySequence) parent.historyDigest else {
            val anchored = nodes.readPoint(root, RuntimeHistoryStateValues.eventKey(sequence))
                as? RuntimeStateTreePointResultV1.Present ?: return null
            PayloadDigest(historyUtf8V2(anchored.entry.unsafeValue()))
        }
        val record = native.original.record
        val attempt = record.attempt?.facts ?: return null
        val physical = readPhysicalRow(RuntimeHistoryTableV2.EVENT, "rowid",
            " FROM main.runtime_history_event_v2 WHERE sequence=?", listOf(sequence))
        try {
            val event = RuntimeHistoryRowViewV2(physical).event()
            try {
                val header = event.checkedHeader()
                RuntimeHistoryCodecV2.authenticateCheckpointEvent(event, digest, header)
                if (header.sequence != sequence || header.scope != scopeKey ||
                    header.storageId != coordinates.storageInstanceId ||
                    header.bindingDigest != record.allocation.originalNativeBindingDigest ||
                    header.originalAllocationDigest != record.allocation.digest ||
                    header.definitionDigest != record.definition?.definitionDigest ||
                    header.installationAttemptId != attempt.issuedAttemptId ||
                    header.installationAttemptSequence != attempt.attemptSequence ||
                    header.assignmentId != coordinates.assignmentId ||
                    header.installationGenesisDigest != parent.installationGenesisDigest) return null
                return RuntimeHistorySelectedEventV2(header, digest, event.encodedBytes)
            } finally { event.header.fill(0) }
        } finally { physical.clear() }
    }

    internal suspend fun foodCheckHistoryVersion(sequence: Long, ordinal: Int): RuntimeHistoryRowVersionRowV2 =
        foodCheckFixedPhysical(RuntimeHistoryTableV2.ROW_VERSION,
            " FROM runtime_history_row_version_v2 WHERE sequence=? AND ordinal=?", listOf(sequence, ordinal)) { it.version() }

    /** Exact immutable receipt keys for one sale, selected by the current settled root.
     * Historical callers still prove the selected version and its writer at their own cut. */
    internal suspend fun checkpointReceiptEvents(caller: TransactionView,
        saleId: DomainId): List<RuntimeRetailCustomerReceiptEventLocator>? {
        requireClosedRejectedSourceRead(caller)
        if (owner.retailCustomerReceiptEventClassifier(this) == null) return null
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(originalParent))
        val events = RuntimeHistoryStateValues.readReceiptEvents(root, RoomRuntimeHistoryStateNodes(connection), saleId)
        requireClosedRejectedSourceRead(caller)
        check(owner.retailCustomerReceiptEventClassifier(this) != null)
        return events
    }

    /** The immutable journal's authenticated alternate key proves earlier absence for a
     * future operation. Its native history position differs from its command sequence. */
    internal suspend fun checkpointJournalExistedThrough(caller: TransactionView, operationId: OperationId,
        through: Long): Boolean {
        historyShapeV2(through in 1..originalParent.historySequence)
        val sequence = checkpointJournalSequence(caller, operationId) ?: return false
        return sequence <= through
    }

    /** Native sequence of the only JOURNAL row for this operation at the settled cut. */
    internal suspend fun checkpointJournalSequence(caller: TransactionView, operationId: OperationId): Long? {
        requireClosedRejectedSourceRead(caller)
        val root = checkpointStateRoot()
        val proof = checkpointPointNodes.readPoint(root, RuntimeHistoryStateValues.journalOperationKey(operationId))
        val existed = when (proof) {
            RuntimeStateTreePointResultV1.Absent -> null
            is RuntimeStateTreePointResultV1.Present -> {
                val value = HistoryBinaryReaderV2(proof.entry.unsafeValue(), 8)
                try {
                    val sequence = value.long()
                    value.end()
                    historyShapeV2(sequence in 1..originalParent.historySequence)
                    sequence
                } finally { value.clear() }
            }
        }
        requireClosedRejectedSourceRead(caller)
        return existed
    }

    /** Select an aggregate/claim image at an exact historical cut. The ordered proof
     * authenticates the version pointer, and only its own image is read and verified. */
    internal suspend fun <T : Any> withCheckpointAfterThrough(caller: TransactionView, table: RuntimeHistoryTableV2,
        key: ByteArray, through: Long, consume: (RuntimeHistoryRowViewV2) -> T): T? {
        val version = checkpointVersionThrough(caller, table, key, through) ?: return null
        try {
            if (version.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag) return null
            val result = withHistoryAfter(version, scopeKey, consume)
            requireClosedRejectedSourceRead(caller)
            return result
        } finally { version.key.fill(0) }
    }

    internal suspend fun checkpointVersionThrough(caller: TransactionView, table: RuntimeHistoryTableV2,
        key: ByteArray, through: Long): RuntimeHistoryRowVersionRowV2? {
        requireClosedRejectedSourceRead(caller)
        historyShapeV2(RuntimeHistoryStateValues.hasVersions(table) && through in 1..originalParent.historySequence)
        RuntimeHistoryRowCodecV2.requireKey(table, key)
        val root = checkpointStateRoot()
        if (closedSourceReadDepth > 0) {
            val lookupKey = CheckpointVersionKey(table.tag, key)
            val cached = latestVersionByKey.remove(lookupKey)
            val latest = if (cached != null) {
                latestVersionByKey[cached.storedKey] = cached
                cached.version
            } else {
                val loaded = loadVerifiedCheckpointVersion(root, table, key, originalParent.historySequence)
                while (latestVersionByKey.size >= 1_024) {
                    val oldestKey = latestVersionByKey.keys.first()
                    latestVersionByKey.remove(oldestKey)?.let { evicted ->
                        oldestKey.key.fill(0)
                        evicted.version?.key?.fill(0)
                    }
                }
                val storedKey = CheckpointVersionKey(table.tag, key.copyOf())
                val stored = loaded?.copy(key = loaded.key.copyOf())
                latestVersionByKey[storedKey] = CachedLatestVersion(storedKey, stored)
                if (loaded == null) {
                    requireClosedRejectedSourceRead(caller)
                    return null
                }
                if (loaded.sequence <= through) {
                    requireClosedRejectedSourceRead(caller)
                    return loaded
                }
                loaded.key.fill(0)
                stored
            }
            if (latest == null) {
                requireClosedRejectedSourceRead(caller)
                return null
            }
            if (latest.sequence <= through) {
                requireClosedRejectedSourceRead(caller)
                return latest.copy(key = latest.key.copyOf())
            }
        }
        val version = loadVerifiedCheckpointVersion(root, table, key, through)
        requireClosedRejectedSourceRead(caller)
        return version
    }

    private suspend fun loadVerifiedCheckpointVersion(
        root: RuntimeStateTreeRootV1,
        table: RuntimeHistoryTableV2,
        key: ByteArray,
        through: Long,
    ): RuntimeHistoryRowVersionRowV2? {
        val selected = checkpointPointNodes.lastInRange(root, RuntimeHistoryStateValues.versionsThrough(key, through))
            ?: return null
        val position = RuntimeStateTreeKeyDecoderV1.decode(selected.key)
        historyShapeV2(position.namespace == RuntimeStateTreeNamespaceV1.HISTORICAL_VERSION && position.fields.size == 3)
        val sequence = (position.fields[1] as? RuntimeStateTreeKeyFieldV1.Int64)?.value ?: error("Checkpoint sequence missing")
        val ordinal = (position.fields[2] as? RuntimeStateTreeKeyFieldV1.Int64)?.value ?: error("Checkpoint ordinal missing")
        historyShapeV2(sequence in 1..through && ordinal in 0L until RuntimeHistoryProfileV2.MAX_CHANGES.toLong())
        val version = foodCheckHistoryVersion(sequence, ordinal.toInt())
        try {
            historyShapeV2(version.tableTag == table.tag && version.key.contentEquals(key) &&
                selected.key == RuntimeHistoryStateValues.versionKey(version.key, version.sequence, version.ordinal) &&
                selected.unsafeValue().contentEquals(RuntimeHistoryStateValues.versionValue(version)))
            return version
        } catch (failure: Throwable) {
            version.key.fill(0)
            throw failure
        }
    }
    /** Authenticated first-insert/last-delete span of one kind, namespace or table at the
     * settled cut. Null is authenticated absence: nothing of it was ever inserted. */
    internal suspend fun checkpointSpan(caller: TransactionView, key: RuntimeStateTreeKeyV1): RuntimeHistoryStateSpanV1? {
        requireClosedRejectedSourceRead(caller)
        val decoded = RuntimeStateTreeKeyDecoderV1.decode(key)
        historyShapeV2(decoded.fields.size == 1 && decoded.namespace in setOf(RuntimeStateTreeNamespaceV1.AGGREGATE_KIND_SPAN,
            RuntimeStateTreeNamespaceV1.CLAIM_NAMESPACE_SPAN, RuntimeStateTreeNamespaceV1.TABLE_SPAN))
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(originalParent))
        val span = when (val point = checkpointPointNodes.readPoint(root, key)) {
            RuntimeStateTreePointResultV1.Absent -> null
            is RuntimeStateTreePointResultV1.Present -> RuntimeHistoryStateValues.decodeSpan(point.entry.unsafeValue())
        }
        historyShapeV2(span == null || span.firstInsert <= originalParent.historySequence &&
            span.lastDelete <= originalParent.historySequence)
        requireClosedRejectedSourceRead(caller)
        return span
    }

    /** One bounded ascending batch of AGGREGATE ids of [kind] live at the settled cut,
     * strictly after [after]. This is parent-cut membership only; callers filter as-of. */
    internal suspend fun checkpointAggregateIdsAfter(caller: TransactionView, kind: String, after: DomainId?,
        maximum: Int): Pair<List<DomainId>, Boolean> {
        requireClosedRejectedSourceRead(caller)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(originalParent))
        val page = RuntimeHistoryStateValues.aggregateKeys(root, RoomRuntimeHistoryStateNodes(connection), kind, after, maximum)
        requireClosedRejectedSourceRead(caller)
        return page.keys.map { it.id } to (page.nextAfter != null)
    }

    /** One bounded ascending batch of CLAIM keys in [namespace] starting with [prefix], live at
     * the settled cut and strictly after [after] (which itself starts with [prefix]). */
    internal suspend fun checkpointClaimKeysAfter(caller: TransactionView, namespace: String, prefix: String,
        after: String?, maximum: Int): Pair<List<String>, Boolean> {
        requireClosedRejectedSourceRead(caller)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(originalParent))
        val page = RuntimeHistoryStateValues.claimKeys(root, RoomRuntimeHistoryStateNodes(connection), namespace, prefix, after, maximum)
        requireClosedRejectedSourceRead(caller)
        return page.entries.map { it.key.key } to (page.nextAfter != null)
    }

    internal suspend fun foodCheckHistoryChunk(sequence: Long, ordinal: Int): RuntimeHistoryChunkRowV2 {
        if (closedSourceReadDepth > 0) {
            val key = ChunkKey(sequence, ordinal)
            cachedHistoryChunks.remove(key)?.let { cached ->
                cachedHistoryChunks[key] = cached
                return cached.copy(bytes = cached.bytes.copyOf())
            }
            val loaded = foodCheckFixedPhysical(RuntimeHistoryTableV2.CHUNK,
                " FROM runtime_history_chunk_v2 WHERE sequence=? AND ordinal=?", listOf(sequence, ordinal)) { it.chunk() }
            while (cachedHistoryChunks.size >= 16) {
                val oldestKey = cachedHistoryChunks.keys.first()
                cachedHistoryChunks.remove(oldestKey)?.bytes?.fill(0)
            }
            cachedHistoryChunks[key] = loaded.copy(bytes = loaded.bytes.copyOf())
            return loaded
        }
        return foodCheckFixedPhysical(RuntimeHistoryTableV2.CHUNK,
            " FROM runtime_history_chunk_v2 WHERE sequence=? AND ordinal=?", listOf(sequence, ordinal)) { it.chunk() }
    }
    internal suspend fun foodCheckHistoryTip(table: RuntimeHistoryTableV2, key: ByteArray): RuntimeHistoryRowTipRowV2 {
        check(table.application)
        return foodCheckFixedPhysical(RuntimeHistoryTableV2.ROW_TIP,
            " FROM runtime_history_row_tip_v2 WHERE tableTag=? AND `key`=?", listOf(table.tag, key)) { it.tip() }
    }
    internal suspend fun foodCheckHistoryCurrentRow(table: RuntimeHistoryTableV2, rowId: Long): NativeHistoryPhysicalRowV2 {
        body(); check(currentCoroutineContext() == coroutineContext && table.application)
        // Table and columns derive only from the native registry and authenticated descriptor.
        return readPhysicalRow(table, "rowid", " FROM `${table.sqlName}` WHERE rowid=?", listOf(rowId))
    }
    internal suspend fun foodCheckHistoryCensus(): RoomFoodCheckNativeCensus {
        body(); check(currentCoroutineContext() == coroutineContext)
        return RoomFoodCheckNativeCensus(scalar("SELECT count(*) FROM runtime_history_head_v2"),
            scalar("SELECT count(*) FROM runtime_history_event_v2"), scalar("SELECT count(*) FROM runtime_history_row_version_v2"),
            scalar("SELECT count(*) FROM runtime_history_chunk_v2"), scalar("SELECT count(*) FROM runtime_history_row_tip_v2"),
            RuntimeHistoryTableV2.entries.filter { it.application }.associateWith { scalar("SELECT count(*) FROM `${it.sqlName}`") })
    }
    private suspend fun <T> foodCheckFixedPhysical(table: RuntimeHistoryTableV2, suffix: String, values: List<Any?>,
        decode: (RuntimeHistoryRowViewV2) -> T): T {
        body(); check(currentCoroutineContext() == coroutineContext)
        val physical = readPhysicalRow(table, "rowid", suffix, values)
        val row = RuntimeHistoryRowViewV2(physical)
        return try { decode(row) } finally { row.clear() }
    }

    /** Read from one SQLite cursor when the declared column bounds fit in a row.
     * SQLite suppresses invalid values and the full metadata preflight precedes
     * every payload getter. */
    private suspend fun readBoundedPhysicalRow(table: RuntimeHistoryTableV2, sql: String,
        values: List<Any?>): NativeHistoryPhysicalRowV2 {
        val columns = historyColumnsV2(table)
        val cells = mutableListOf<NativeHistoryPhysicalCellV2>()
        try {
            val observedRowId = connection.usePrepared(sql) { statement ->
                values.forEachIndexed { index, value -> statement.bindHistory(index + 1, value) }
                check(statement.step() && statement.getColumnType(0) == 1)
                val rowId = statement.getLong(0)
                val metadata = columns.mapIndexed { index, column ->
                    val at = 1 + index * 3
                    check(statement.getColumnType(at) == 3)
                    val type = statement.getText(at)
                    if (type == "null") {
                        check(column.nullable && statement.isNull(at + 1) && statement.isNull(at + 2))
                        NativeHistoryCellMetadataV2(column.name, RuntimeSqliteTypeV2.NULL, 0)
                    } else {
                        check(type == column.type.name.lowercase())
                        if (column.type == RuntimeSqliteTypeV2.INTEGER) {
                            check(statement.getColumnType(at + 2) == 1)
                            val number = statement.getLong(at + 2)
                            check(number in column.minimum..column.maximum)
                            NativeHistoryCellMetadataV2(column.name, column.type, 0, number)
                        } else {
                            check(statement.getColumnType(at + 1) == 1 && statement.getColumnType(at + 2) == 4)
                            val size = statement.getLong(at + 1)
                            check(size in column.minimum..column.maximum)
                            NativeHistoryCellMetadataV2(column.name, column.type, size)
                        }
                    }
                }
                metadata.forEachIndexed { index, expected ->
                    cells += when (expected.type) {
                        RuntimeSqliteTypeV2.NULL -> NativeHistoryPhysicalCellV2.Null
                        RuntimeSqliteTypeV2.INTEGER -> NativeHistoryPhysicalCellV2.Integer(checkNotNull(expected.integerValue))
                        else -> {
                            val bytes = statement.getBlob(3 + index * 3)
                            try {
                                check(bytes.size.toLong() == expected.byteCount)
                                if (expected.type == RuntimeSqliteTypeV2.TEXT) NativeHistoryPhysicalCellV2.Text(bytes)
                                else NativeHistoryPhysicalCellV2.Blob(bytes)
                            } finally { bytes.fill(0) }
                        }
                    }
                }
                check(!statement.step())
                rowId
            }
            return NativeHistoryPhysicalRowV2(table, observedRowId, cells).also { cells.clear() }
        } finally {
            cells.forEach { cell -> when (cell) {
                is NativeHistoryPhysicalCellV2.Text -> cell.clear()
                is NativeHistoryPhysicalCellV2.Blob -> cell.clear()
                else -> Unit
            } }
        }
    }
    /** Native decisions, not an empty SQL query, enumerate every issued approval. The
     * complete original startup census and this serialized before cut remain prerequisites. */
    internal suspend fun approvalIssuanceOrigins(): List<RuntimeApprovalIssuanceOrigin> {
        requireApprovalRetirementHistory()
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(originalParent))
        val nodes = RoomRuntimeHistoryStateNodes(connection)
        val state = RuntimeHistoryCheckoutState(root, nodes) { requireApprovalRetirementHistory() }
        val origins = mutableListOf<RuntimeApprovalIssuanceOrigin>()
        var retainedEvidenceBytes = 0L
        for (decision in native.original.record.protectedFinalDecisions) {
            val recorded = checkpointEvent(decision.child.historySequence, root, nodes)
            val header = recorded.header
            check(header.sequence <= originalParent.historySequence && header.scope == scopeKey &&
                header.storageId == coordinates.storageInstanceId && header.assignmentId == coordinates.assignmentId &&
                header.originalAllocationDigest == native.original.record.allocation.digest &&
                decision.scope == coordinates.scope && decision.originalAllocationDigest == native.original.record.allocation.digest &&
                decision.child == NativeHistoryRecordedHeadV2(header.sequence, recorded.digest, header.installationGenesisDigest,
                    header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment))
            val selected = readProtectedDecisionIntent(header, decision)
            if (selected.intent.purposeTag != RuntimeWritePurposeV2.APPROVAL_ISSUE.tag) continue
            check(header.changeCount == 4 && origins.size < RuntimeBusinessHistoryJoin.MAX_COMMANDS)
            val evidence = checkNotNull(selected.approvalIssuance)
            retainedEvidenceBytes = historyAddV2(retainedEvidenceBytes, header.factBytes.toLong() * 2L,
                RuntimeBusinessHistoryJoin.MAX_RETAINED_BYTES)
            val id = decision.declaration.originalRequestId
            val key = runtimeSecurityKey(RuntimeHistoryTableV2.APPROVAL, listOf(scopeKey, id.value))
            var tip: RuntimeHistoryRowTipRowV2? = null
            var row: NativeHistoryPhysicalRowV2? = null
            try {
                tip = readTip(RuntimeHistoryTableV2.APPROVAL, key)
                state.requireRowTip(RuntimeHistoryTableV2.APPROVAL, key, tip)
                val retained = checkNotNull(tip)
                check(retained.key.contentEquals(key) && retained.tombstone == 0 && retained.version in 1L..2L &&
                    retained.sequence in header.sequence..originalParent.historySequence && retained.targetRowId != null && retained.rowDigest != null)
                row = readPhysicalRow(RuntimeHistoryTableV2.APPROVAL, "rowid",
                    " FROM protected_local_action_approval WHERE scope=? AND approvalId=?", listOf(scopeKey, id.value))
                state.requirePhysicalRow(RuntimeHistoryTableV2.APPROVAL, key, row)
                check(row.rowId == retained.targetRowId && RuntimeHistoryRowCodecV2.rowDigest(row).value == retained.rowDigest)
                origins += RuntimeApprovalIssuanceOrigin(header.sequence, evidence)
            } finally { key.fill(0); tip?.key?.fill(0); row?.clear() }
        }
        check(origins.map { it.approvalId }.distinct().size == origins.size &&
            origins.map { it.historySequence }.distinct().size == origins.size &&
            scalar("SELECT count(*) FROM protected_local_action_approval") == origins.size.toLong() &&
            scalar("SELECT count(*) FROM runtime_history_row_tip_v2 WHERE tableTag=${RuntimeHistoryTableV2.APPROVAL.tag}") == origins.size.toLong())
        state.requireCut()
        return origins.sortedBy { it.historySequence }
    }
    /** Native immutable version/tip census must agree with the actual protected audit. This
     * includes the absent-row case: deletion of only the audit never makes the grant usable.
     * Full deletion of the tail is refused by original complete native startup admission. */
    internal suspend fun verifyApprovalRetirementHistory(value: ProtectedLocalActionApproval, event: LocalAuthEvent?): Long? {
        requireApprovalRetirementHistory()
        check(value.record.requirement.scope == coordinates.scope)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(originalParent))
        val nodes = RoomRuntimeHistoryStateNodes(connection)
        val state = RuntimeHistoryCheckoutState(root, nodes) { requireApprovalRetirementHistory() }
        val retirementId = actionApprovalRetirementId(coordinates.scope, value.record.approvalId)
        val originalApprovalDigest = runtimeApprovalDigest(value)
        val nativeRetirements = native.original.record.protectedFinalDecisions.filter {
            it.scope == coordinates.scope && it.declaration.originalRequestId == retirementId &&
                it.declaration.originalRequestDigest == originalApprovalDigest
        }
        val key = runtimeSecurityKey(RuntimeHistoryTableV2.AUTH_EVENT, listOf(scopeKey, retirementId.value))
        var tip: RuntimeHistoryRowTipRowV2? = null
        try {
            tip = readTip(RuntimeHistoryTableV2.AUTH_EVENT, key)
            state.requireRowTip(RuntimeHistoryTableV2.AUTH_EVENT, key, tip)
            val versions = connection.usePrepared("SELECT count(*) FROM runtime_history_row_version_v2 WHERE tableTag=? AND `key`=?") {
                it.bindLong(1, RuntimeHistoryTableV2.AUTH_EVENT.tag.toLong()); it.bindBlob(2, key)
                check(it.step() && it.getColumnType(0) == 1)
                it.getLong(0).also { _ -> check(!it.step()) }
            }
            val currentCapture = approvalRetirementCapture?.takeIf { it.approval.record.approvalId == value.record.approvalId }
            val currentEvidence = approvalRetirementEvidence?.takeIf { it.approvalId == value.record.approvalId }
            if (event == null) {
                check(tip == null && versions == 0L && nativeRetirements.isEmpty() && currentCapture == null && currentEvidence == null)
                state.requirePhysicalRow(RuntimeHistoryTableV2.AUTH_EVENT, key, null)
                state.requireCut()
                return null
            }
            requireActionApprovalRetirementEvent(value, event)
            val currentEvent = currentCapture?.event() ?: currentEvidence?.event()
            if (currentEvent != null) {
                // The only not-yet-recorded event permitted is this frame's exact one-audit
                // capture, already sealed through the actual owned protected writer.
                check(tip == null && versions == 0L && nativeRetirements.isEmpty() && sameActionApprovalRetirementEvent(currentEvent, event) &&
                    (currentCapture?.approval?.let(::runtimeApprovalDigest) ?: currentEvidence?.value()?.let(::runtimeApprovalDigest)) == originalApprovalDigest &&
                    scalar("SELECT count(*) FROM runtime_history_capture_v2") == 1L)
                val expected = currentCapture?.images?.singleOrNull() ?: currentEvidence?.images?.singleOrNull()
                    ?: error("Retirement image missing")
                check(expected == RuntimeApprovalImageV1.capture(ProtectedLocalRecordKey.AuthEvent(coordinates.scope,
                    retirementId), Revision(0), LocalAuthenticationCodec.encodeEvent(event)))
                val capture = readCapture(1L)
                var image: NativeHistoryPhysicalRowV2? = null
                var current: NativeHistoryPhysicalRowV2? = null
                try {
                    check(capture.frameId == native.frameId.value && capture.tableTag == RuntimeHistoryTableV2.AUTH_EVENT.tag &&
                        capture.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag && capture.beforeRowId == null && capture.afterRowId != null)
                    image = readImage(RuntimeHistoryTableV2.AUTH_EVENT, capture.captureOrdinal, 1)
                    requireCapturedKeys(capture, null, image)
                    val actualKey = RuntimeHistoryRowCodecV2.key(image)
                    try { check(actualKey.contentEquals(key)) } finally { actualKey.fill(0) }
                    current = readRetirementRow(retirementId)
                    check(current.rowId == capture.afterRowId && current.rowId == image.rowId &&
                        RuntimeHistoryRowCodecV2.rowDigest(current) == RuntimeHistoryRowCodecV2.rowDigest(image))
                } finally { image?.clear(); current?.clear(); clearCapture(capture) }
                state.requireCut()
                return null // Current tentative capture is not a reusable recorded-retirement origin.
            }
            val retained = checkNotNull(tip)
            check(versions == 1L && retained.tableTag == RuntimeHistoryTableV2.AUTH_EVENT.tag && retained.key.contentEquals(key) &&
                retained.version == 1L && retained.tombstone == 0 && retained.sequence in 2L..originalParent.historySequence &&
                retained.ordinal == 0 && retained.targetRowId != null && retained.rowDigest != null)
            val version = readVersion(retained.sequence, retained.ordinal)
            var current: NativeHistoryPhysicalRowV2? = null
            try {
                check(version.tableTag == RuntimeHistoryTableV2.AUTH_EVENT.tag && version.key.contentEquals(key) &&
                    version.version == 1L && version.previousSequence == null && version.previousOrdinal == null && version.previousVersion == null &&
                    version.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag && version.beforeRowId == null && version.beforeDigest == null &&
                    version.afterKind == RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag && version.imageOffset == null && version.imageBytes == null &&
                    version.afterRowId == retained.targetRowId && version.afterDigest == retained.rowDigest)
                val decision = native.original.record.protectedFinalDecisions.singleOrNull { it.child.historySequence == retained.sequence }
                    ?: error("Original retirement decision missing")
                check(nativeRetirements.singleOrNull() === decision)
                val recorded = checkpointEvent(retained.sequence, root, nodes)
                val header = recorded.header
                readProtectedDecisionIntent(header, decision)
                check(header.purpose == RuntimeWritePurposeV2.APPROVAL_RETIRE && header.changeCount == 1 &&
                    header.sequence == retained.sequence && header.scope == scopeKey && header.storageId == coordinates.storageInstanceId &&
                    header.originalAllocationDigest == native.original.record.allocation.digest && header.assignmentId == coordinates.assignmentId &&
                    decision.scope == coordinates.scope && decision.originalAllocationDigest == native.original.record.allocation.digest &&
                    decision.child == NativeHistoryRecordedHeadV2(header.sequence, recorded.digest, header.installationGenesisDigest,
                        header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment) &&
                    decision.declaration.originalRequestId == event.eventId && decision.declaration.originalRequestDigest == event.contentDigest &&
                    decision.declaration.actorId == event.operatorId && decision.declaration.sessionId == event.sessionId &&
                    decision.declaration.lastObservedAt == event.at)
                current = readRetirementRow(retirementId)
                state.requirePhysicalRow(RuntimeHistoryTableV2.AUTH_EVENT, key, current)
                check(current.rowId == retained.targetRowId && RuntimeHistoryRowCodecV2.rowDigest(current).value == retained.rowDigest)
            } finally { version.key.fill(0); current?.clear() }
            state.requireCut()
            return retained.sequence
        } finally { tip?.key?.fill(0); key.fill(0) }
    }
    internal fun beginApprovalRetirement(capture: RuntimeActionApprovalRetirementCapture) {
        requireApprovalRetirementHistory(); requireNoApprovalRetirement()
        check(securityTransaction != null && writerActor == capture.requestor.actorId &&
            capture.requestor.scope == coordinates.scope && capture.approval.record.requestorId == writerActor &&
            capture.images.isEmpty() && operationId == null && resources.isEmpty() &&
            !approvalAttemptCompletion && approvalIssuanceCapture == null && approvalIssuanceEvidence == null && approvalUseCapture == null &&
            throttleEvidence == null && authenticationCapture == null && authenticationEvidence == null && commandAuthorizationCapture == null &&
            sessionRevocationCapture == null && sessionRevocationEvidence == null && administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null && employeeProvisioningCapture == null && employeeProvisioningEvidence == null &&
            employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationCapture == null && deviceAdmissionCapture == null && employeePolicyActivationEvidence == null && deviceAdmissionEvidence == null && employeePolicyActivationNative == null && deviceAdmissionNative == null &&
            nativeOriginalCapture == null && installationReceipt == null && finalDeadline == null && !finalDeadlineCaptured &&
            definitionBytes == null && factBytes == null)
        val event = capture.event()
        requireActionApprovalRetirementEvent(capture.approval, event)
        approvalRetirementCapture = capture
        purpose = RuntimeWritePurposeV2.APPROVAL_RETIRE; actorId = capture.requestor.actorId
        requestId = event.eventId; requestDigest = runtimeApprovalDigest(capture.approval)
        resources = emptyList()
    }
    internal fun requireApprovalRetirementEvent(event: LocalAuthEvent) {
        requireApprovalRetirementHistory()
        val capture = checkNotNull(approvalRetirementCapture)
        check(approvalRetirementEvidence == null && capture.images.isEmpty() && sameActionApprovalRetirementEvent(capture.event(), event) &&
            event.eventId == requestId && event.contentDigest == requestDigest && purpose == RuntimeWritePurposeV2.APPROVAL_RETIRE)
        requireActionApprovalRetirementEvent(capture.approval, event)
    }
    internal fun completeApprovalRetirement(capture: RuntimeActionApprovalRetirementCapture) {
        requireApprovalRetirementHistory()
        check(approvalRetirementCapture === capture && approvalRetirementEvidence == null)
        approvalRetirementEvidence = capture.evidence(native.original.recordDigest, originalParent)
        approvalRetirementCapture = null; capture.images.clear()
    }
    internal fun beginSerialPublication(capture: RuntimeSerialPublicationRequestCapture) {
        requireApprovalRetirementHistory(); requireNoApprovalRetirement()
        check(securityTransaction != null && writerActor == capture.actorId && capture.scope == coordinates.scope &&
            capture.images.isEmpty() && operationId == null && resources.isEmpty() &&
            !approvalAttemptCompletion && approvalIssuanceCapture == null && approvalIssuanceEvidence == null && approvalUseCapture == null &&
            throttleEvidence == null && authenticationCapture == null && authenticationEvidence == null && commandAuthorizationCapture == null &&
            sessionRevocationCapture == null && sessionRevocationEvidence == null && administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null && employeeProvisioningCapture == null && employeeProvisioningEvidence == null &&
            employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationCapture == null && deviceAdmissionCapture == null && employeePolicyActivationEvidence == null && deviceAdmissionEvidence == null && employeePolicyActivationNative == null && deviceAdmissionNative == null &&
            nativeOriginalCapture == null && installationReceipt == null && finalDeadline == null && !finalDeadlineCaptured &&
            definitionBytes == null && factBytes == null)
        serialPublicationCapture = capture
        purpose = RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST
        actorId = capture.actorId; requestId = capture.requestId; requestDigest = capture.semanticDigest
    }
    internal fun completeSerialPublication(capture: RuntimeSerialPublicationRequestCapture) {
        body()
        check(serialPublicationCapture === capture && serialPublicationEvidence == null && serialPublicationOrigin == null)
        val evidence = capture.evidence()
        evidence.validate()
        check(evidence.matchesEvent(capture.event()) && evidence.images.size == 1)
        serialPublicationOrigin = capture.originCapsule()
        serialPublicationEvidence = evidence
        serialPublicationCapture = null
    }
    internal fun requireSerialPublicationEvent(event: LocalAuthEvent) {
        body()
        val capture = checkNotNull(serialPublicationCapture)
        check(serialPublicationEvidence == null && capture.images.isEmpty() &&
            purpose == RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST && event.eventId == requestId &&
            event.contentDigest == requestDigest)
        val expected = LocalAuthenticationCodec.encodeEvent(capture.event())
        try {
            val actual = LocalAuthenticationCodec.encodeEvent(event)
            try { check(actual.contentEquals(expected)) } finally { actual.fill(0) }
        } finally { expected.fill(0) }
    }

    /** Attach exact history evidence before the protected lifecycle event image is inserted. */
    internal fun captureMasterLifecycleEvidence(transaction: RoomLocalSecurityTransaction,
        value: RuntimeMasterLifecycleEvidenceV1, principal: LocalEmployeePrincipal,
        authorization: AuthorizedAction, facts: RoomLocalAuthorizationFacts,
        observed: RoomLocalAuthorizationObservation) {
        body(); requireNoApprovalRetirement()
        // Lifecycle uses its own protected security transaction, never a business TransactionView.
        // Bind the same transaction's verified employee/current facts and direct authorization
        // instead of requiring writerActor, which only bindView can establish.
        check(masterLifecycleEvidence == null && securityTransaction === transaction &&
            view == null && writerActor == null &&
            operationId == null && resources.isEmpty() && definitionBytes == null && factBytes == null &&
            authenticationCapture == null && authenticationEvidence == null && commandAuthorizationCapture == null &&
            sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null &&
            employeeProvisioningCapture == null && employeeProvisioningEvidence == null &&
            employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationCapture == null && deviceAdmissionCapture == null &&
            employeePolicyActivationEvidence == null && deviceAdmissionEvidence == null &&
            employeePolicyActivationNative == null && deviceAdmissionNative == null &&
            approvalIssuanceCapture == null && approvalIssuanceEvidence == null &&
            approvalRetirementCapture == null && approvalRetirementEvidence == null &&
            approvalUseCapture == null && throttleEvidence == null && nativeOriginalCapture == null &&
            serialPublicationCapture == null && serialPublicationEvidence == null && serialPublicationOrigin == null &&
            installationReceipt == null && originalInvocation == null && finalDeadline == null && !finalDeadlineCaptured)
        value.validate()
        val snapshot = RuntimeCommandAuthorizationSnapshotV1.capture(principal, facts, observed)
        val event = value.event()
        check(value.scope == coordinates.scope && value.installationId == coordinates.installationId &&
            value.coordinatesDigest == lifecycleCoordinatesDigest(coordinates) &&
            value.requestDigest == lifecycleRequestDigest(coordinates, LocalMasterLifecycleRequest(value.eventId, value.action)) &&
            snapshot.admissionRevision == principal.admissionRevision &&
            value.actorId == snapshot.actorId && value.sessionId == snapshot.sessionId &&
            value.deviceId == snapshot.deviceId && value.sessionGeneration == snapshot.generation &&
            value.accountRevision == snapshot.accountRevision && value.policyRevision == snapshot.policyRevision &&
            value.admissionRevision == snapshot.admissionRevision &&
            value.issuerContextId == snapshot.access.issuerContextId && value.at == snapshot.access.observedAt &&
            authorization.isBoundTo(runtimeLifecycleRequirement(value.scope, checkNotNull(event.lifecycle), event),
                principal.actorId) && authorization.principalKind == principal.kind &&
            authorization.authenticationId == principal.authenticationId && authorization.generation == principal.generation &&
            authorization.policyRevision == snapshot.policyRevision && authorization.approvalId == null)
        masterLifecycleEvidence = value
        purpose = RuntimeWritePurposeV2.ROLE_TRANSITION
        actorId = value.actorId
        requestId = value.eventId
        requestDigest = value.requestDigest
    }

    /** Enumerate only the current actor's actual retained origins, never ordinary SQL rows
     * or inferred native publications. Every selected capsule must pass its exact row join. */
    internal suspend fun serialPublicationOrigins(actor: DomainId): List<RuntimeSerialPublicationRequestEvidenceV1> {
        requireApprovalRetirementHistory(); requireNoApprovalRetirement()
        check(writerActor == actor)
        val origins = mutableListOf<RuntimeSerialPublicationRequestEvidenceV1>()
        var retainedBytes = 0L
        for (decision in native.original.record.protectedFinalDecisions) {
            if (decision.declaration.actorId != actor) continue
            val recorded = readRetirementHeader(decision.child.historySequence)
            val header = recorded.first
            check(header.sequence in 2L..originalParent.historySequence && header.scope == scopeKey &&
                header.storageId == coordinates.storageInstanceId && header.assignmentId == coordinates.assignmentId &&
                header.originalAllocationDigest == native.original.record.allocation.digest && decision.scope == coordinates.scope &&
                decision.originalAllocationDigest == native.original.record.allocation.digest &&
                decision.child == NativeHistoryRecordedHeadV2(header.sequence, recorded.second, header.installationGenesisDigest,
                    header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment))
            val classified = readProtectedDecisionIntent(header, decision)
            if (classified.intent.purposeTag != RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST.tag) continue
            val selected = checkNotNull(classified.serialPublication)
            if (selected.requestValue().operation != NativeSerialPrivatePublicationOperationV1.ORIGIN_PREPARE) continue
            retainedBytes = historyAddV2(retainedBytes, header.factBytes.toLong() * 2L, RuntimeBusinessHistoryJoin.MAX_RETAINED_BYTES)
            check(origins.size < CompanyBusinessPublicationProfileV1.MAXIMUM_PUBLICATIONS)
            val exact = checkNotNull(readSerialPublicationRequest(decision.declaration.originalRequestId))
            check(exact == selected && origins.none { it.requestValue().requestId == exact.requestValue().requestId })
            origins += exact
        }
        return origins.toList()
    }

    /** The actual retained native decision selects one bounded capsule. SQL absence alone
     * cannot make an old original fresh, and an orphan event is never an accepting fallback. */
    internal suspend fun readSerialPublicationRequest(id: DomainId): RuntimeSerialPublicationRequestEvidenceV1? {
        requireApprovalRetirementHistory()
        check(approvalRetirementCapture == null && approvalRetirementEvidence == null)
        val event = checkNotNull(securityTransaction).readAuthEvent(coordinates.scope, id)
        val matches = native.original.record.protectedFinalDecisions.filter { it.declaration.originalRequestId == id }
        check(matches.size <= 1)
        val key = runtimeSecurityKey(RuntimeHistoryTableV2.AUTH_EVENT, listOf(scopeKey, id.value))
        var tip: RuntimeHistoryRowTipRowV2? = null
        try {
            tip = readTip(RuntimeHistoryTableV2.AUTH_EVENT, key)
            val versions = connection.usePrepared("SELECT count(*) FROM runtime_history_row_version_v2 WHERE tableTag=? AND `key`=?") {
                it.bindLong(1, RuntimeHistoryTableV2.AUTH_EVENT.tag.toLong()); it.bindBlob(2, key)
                check(it.step()); it.getLong(0).also { _ -> check(!it.step()) }
            }
            val decision = matches.singleOrNull()
            if (decision == null) {
                check(event == null && tip == null && versions == 0L)
                return null
            }
            check(event != null)
            val retained = checkNotNull(tip)
            check(versions == 1L && retained.tableTag == RuntimeHistoryTableV2.AUTH_EVENT.tag && retained.key.contentEquals(key) &&
                retained.version == 1L && retained.tombstone == 0 && retained.sequence in 2L..originalParent.historySequence &&
                retained.ordinal == 0 && retained.targetRowId != null && retained.rowDigest != null)
            val recorded = readRetirementHeader(retained.sequence)
            val header = recorded.first
            check(header.purpose == RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST && header.changeCount == 1 &&
                header.sequence == retained.sequence && header.scope == scopeKey && header.storageId == coordinates.storageInstanceId &&
                header.originalAllocationDigest == native.original.record.allocation.digest && header.assignmentId == coordinates.assignmentId &&
                decision.scope == coordinates.scope && decision.originalAllocationDigest == native.original.record.allocation.digest &&
                decision.child == NativeHistoryRecordedHeadV2(header.sequence, recorded.second, header.installationGenesisDigest,
                    header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment))
            val selected = checkNotNull(readProtectedDecisionIntent(header, decision).serialPublication)
            check(selected.requestValue().requestId == id && selected.matchesEvent(event) &&
                selected.protectedFinalDeclaration() == decision.declaration)
            val version = readVersion(retained.sequence, 0)
            var current: NativeHistoryPhysicalRowV2? = null
            try {
                check(version.tableTag == RuntimeHistoryTableV2.AUTH_EVENT.tag && version.key.contentEquals(key) &&
                    version.version == 1L && version.previousSequence == null && version.previousOrdinal == null && version.previousVersion == null &&
                    version.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag && version.beforeRowId == null && version.beforeDigest == null &&
                    version.afterKind == RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag && version.imageOffset == null && version.imageBytes == null &&
                    version.afterRowId == retained.targetRowId && version.afterDigest == retained.rowDigest)
                current = readRetirementRow(id)
                check(current.rowId == retained.targetRowId && RuntimeHistoryRowCodecV2.rowDigest(current).value == retained.rowDigest)
            } finally { version.key.fill(0); current?.clear() }
            return selected
        } finally { tip?.key?.fill(0); key.fill(0) }
    }
    internal fun beginApprovalUse(capture: RuntimeActionApprovalUseCapture) {
        body(); requireNoApprovalRetirement(); check(view != null && writerActor == capture.issued.record.requestorId &&
            capture.issued.record.requirement.scope == coordinates.scope && approvalUseCapture == null &&
            approvalIssuanceCapture == null && approvalIssuanceEvidence == null && throttleEvidence == null &&
            authenticationCapture == null && authenticationEvidence == null && commandAuthorizationCapture == null &&
            sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null &&
            employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null && originalInvocation == null &&
            capture.images.isEmpty() && capture.consumed == null)
        approvalUseCapture = capture
    }
    internal fun beginAuthentication(capture: RuntimeAuthenticationCapture) {
        body(); requireNoApprovalRetirement(); check(authenticationCapture == null && authenticationEvidence == null && operationId == null &&
            capture.scope == coordinates.scope && originalInvocation == null &&
            sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null)
        if (capture.action == RuntimeAuthenticationActionV1.SIGN_IN) {
            val throttle = checkNotNull(throttleEvidence)
            check(throttle.outcome == CredentialAttemptOutcome.MATCH && throttle.denial == null &&
                throttle.actorId == capture.actorId && throttle.deviceId == capture.deviceId && throttle.dependencies == capture.dependencies)
        } else check(throttleEvidence == null)
        authenticationCapture = capture
        purpose = capture.action.purpose
        actorId = capture.actorId; requestId = capture.eventId
    }
    internal fun captureProtectedImage(binding: ProtectedLocalBinding, plaintext: ByteArray) {
        body()
        val authentication = authenticationCapture
        val revocation = sessionRevocationCapture
        val policyUpdate = employeePolicyUpdateCapture
        val employee = employeeProvisioningCapture
        val creation = employeeCreationCapture
        val policy = employeePolicyActivationCapture
        val admission = deviceAdmissionCapture
        val cancellation = administrationCancellationCapture
        val creationCancellation = employeeCreationCancellationCapture
        val device = deviceRevocationCapture
        val additionalDevice = additionalDeviceRevocationCapture
        val approvalIssue = approvalIssuanceCapture
        val approvalRetirement = approvalRetirementCapture
        val serialPublication = serialPublicationCapture
        val approvalUse = approvalUseCapture
        check(listOfNotNull(authentication, revocation, policyUpdate, employee, creation, policy, admission, cancellation, creationCancellation, device, additionalDevice,
            approvalIssue, approvalRetirement, approvalUse, serialPublication).size <= 1)
        if (authentication != null) {
            check(binding.key.scope == authentication.scope && authentication.images.size < RuntimeAuthenticationEvidenceV1.MAX_IMAGES)
            authentication.images += RuntimeAuthenticationImageV1.capture(binding, sha256(plaintext))
        } else if (revocation != null) {
            check(binding.key.scope == revocation.scope && revocation.images.size < RuntimeSessionRevocationHistoryEvidence.MAX_IMAGES)
            revocation.images += RuntimeAuthenticationImageV1.capture(binding, sha256(plaintext))
        } else if (policyUpdate != null) {
            policyUpdate.captureImage(binding, sha256(plaintext))
        } else if (cancellation != null) {
            check(binding.key == ProtectedLocalRecordKey.AuthEvent(cancellation.scope, cancellation.requestId) &&
                binding.revision == Revision(0) && cancellation.images.size < RuntimeAdministrationCancellationEvidenceV1.MAX_IMAGES)
            cancellation.images += RuntimeAuthenticationImageV1.capture(binding, sha256(plaintext))
        } else if (creationCancellation != null) {
            check(binding.key == ProtectedLocalRecordKey.AuthEvent(creationCancellation.scope, creationCancellation.requestId) &&
                binding.revision == Revision(0) && creationCancellation.images.size < RuntimeEmployeeCreationCancellationEvidenceV1.MAX_IMAGES)
            creationCancellation.images += RuntimeAuthenticationImageV1.capture(binding, sha256(plaintext))
        } else if (device != null) {
            check(binding.key.scope == device.scope && device.images.size < RuntimeDeviceRevocationEvidenceV1.MAX_IMAGES)
            device.images += RuntimeDeviceRevocationImageV1.capture(binding, sha256(plaintext))
        } else if (additionalDevice != null) {
            additionalDevice.captureImage(binding, sha256(plaintext))
        } else if (creation != null) {
            creation.captureImage(binding, sha256(plaintext))
        } else if (employee != null) {
            employee.captureImage(binding, sha256(plaintext))
        } else if (policy != null) {
            policy.captureImage(binding, sha256(plaintext))
        } else if (admission != null) {
            admission.captureImage(binding, sha256(plaintext))
        } else if (approvalIssue != null) {
            check(approvalIssue.images.size < 2)
            approvalIssue.images += RuntimeApprovalImageV1.capture(binding, sha256(plaintext))
        } else if (approvalRetirement != null) {
            check(binding.key == ProtectedLocalRecordKey.AuthEvent(coordinates.scope, approvalRetirement.event().eventId) &&
                binding.revision == Revision(0) && approvalRetirement.images.isEmpty())
            approvalRetirement.images += RuntimeApprovalImageV1.capture(binding, sha256(plaintext))
        } else if (approvalUse != null) {
            check(approvalUse.images.size < 2)
            approvalUse.images += RuntimeApprovalImageV1.capture(binding, sha256(plaintext))
        } else if (serialPublication != null) {
            check(binding.key == ProtectedLocalRecordKey.AuthEvent(coordinates.scope, serialPublication.requestId) &&
                binding.revision == Revision(0) && serialPublication.images.isEmpty())
            serialPublication.images += RuntimeApprovalImageV1.capture(binding, sha256(plaintext))
        }
        // Only actual participating protected sealing supplies these hashes. This borrows
        // the writer's buffer and neither retains nor clears plaintext/credential bytes.
        if (binding.key is ProtectedLocalRecordKey.Admission) containsAdmissionImage = true
    }
    internal fun beginSessionRevocation(capture: RuntimeSessionRevocationHistoryCapture) {
        body(); requireNoApprovalRetirement()
        check(securityTransaction != null && view == null && writerActor == null && originalInvocation == null &&
            operationId == null && authenticationCapture == null && authenticationEvidence == null &&
            commandAuthorizationCapture == null && nativeOriginalCapture == null && finalDeadline == null && !finalDeadlineCaptured &&
            employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null && employeeProvisioningCapture == null && employeeProvisioningEvidence == null &&
            throttleEvidence == null && installationReceipt == null && sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null &&
            definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && capture.images.isEmpty() &&
            capture.scope == coordinates.scope && purpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION &&
            actorId == capture.actorId && requestId == capture.requestId && requestDigest == capture.semanticDigest && resources.isEmpty())
        sessionRevocationCapture = capture
    }
    internal fun completeSessionRevocation(capture: RuntimeSessionRevocationHistoryCapture) {
        body()
        check(sessionRevocationCapture === capture && sessionRevocationEvidence == null)
        val evidence = capture.evidence()
        check(evidence.purpose == purpose && evidence.authorization.actorId == actorId &&
            evidence.command.requestId == requestId && evidence.semanticDigest == requestDigest)
        // The original command digest is NOT replaced by a facts digest. Preflight/event
        // observations only declare a window; native's final observation is separate.
        sessionRevocationEvidence = evidence; sessionRevocationCapture = null; capture.images.clear()
    }
    internal fun beginEmployeePolicyUpdate(capture: RuntimeEmployeePolicyUpdateCapture) {
        body(); requireNoApprovalRetirement()
        check(securityTransaction != null && view == null && writerActor == null && originalInvocation == null &&
            operationId == null && authenticationCapture == null && authenticationEvidence == null &&
            commandAuthorizationCapture == null && nativeOriginalCapture == null && finalDeadline == null && !finalDeadlineCaptured &&
            employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null && employeeProvisioningCapture == null && employeeProvisioningEvidence == null &&
            throttleEvidence == null && installationReceipt == null && sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            employeePolicyUpdateCapture == null && employeePolicyUpdateEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null &&
            definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && capture.images.isEmpty() &&
            capture.scope == coordinates.scope && purpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION &&
            actorId == capture.actorId && requestId == capture.requestId && requestDigest == capture.semanticDigest && resources.isEmpty())
        employeePolicyUpdateCapture = capture
    }
    internal fun completeEmployeePolicyUpdate(capture: RuntimeEmployeePolicyUpdateCapture) {
        body()
        check(employeePolicyUpdateCapture === capture && employeePolicyUpdateEvidence == null)
        val evidence = capture.evidence()
        check(evidence.purpose == purpose && evidence.authorization.actorId == actorId &&
            evidence.requestId == requestId && evidence.semanticDigest == requestDigest)
        employeePolicyUpdateEvidence = evidence; employeePolicyUpdateCapture = null; capture.images.clear()
    }
    internal fun beginEmployeeCreationCancellation(capture: RuntimeEmployeeCreationCancellationCapture) {
        body(); requireNoApprovalRetirement()
        check(securityTransaction != null && view == null && writerActor == null && originalInvocation == null &&
            operationId == null && authenticationCapture == null && authenticationEvidence == null &&
            commandAuthorizationCapture == null && nativeOriginalCapture == null && finalDeadline == null && !finalDeadlineCaptured &&
            employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null && employeeProvisioningCapture == null && employeeProvisioningEvidence == null &&
            employeePolicyActivationCapture == null && employeePolicyActivationEvidence == null &&
            deviceAdmissionCapture == null && deviceAdmissionEvidence == null &&
            approvalIssuanceCapture == null && approvalIssuanceEvidence == null && approvalUseCapture == null &&
            masterLifecycleEvidence == null &&
            throttleEvidence == null && installationReceipt == null && sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null &&
            definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && capture.images.isEmpty() &&
            capture.scope == coordinates.scope && purpose == capture.purpose && actorId == capture.actorId &&
            requestId == capture.requestId && requestDigest == capture.semanticDigest && resources.isEmpty())
        employeeCreationCancellationCapture = capture
    }
    internal fun completeEmployeeCreationCancellation(capture: RuntimeEmployeeCreationCancellationCapture) {
        body()
        check(employeeCreationCancellationCapture === capture && employeeCreationCancellationEvidence == null &&
            administrationCancellationCapture == null && administrationCancellationEvidence == null)
        val evidence = capture.evidence()
        val original = evidence.original()
        check(evidence.purpose == purpose && evidence.authorization.actorId == actorId &&
            original.requestId == requestId && original.contentDigest == requestDigest)
        employeeCreationCancellationEvidence = evidence
        employeeCreationCancellationCapture = null
        capture.images.clear()
    }
    internal fun beginAdministrationCancellation(capture: RuntimeAdministrationCancellationCapture) {
        body(); requireNoApprovalRetirement()
        check(securityTransaction != null && view == null && writerActor == null && originalInvocation == null &&
            operationId == null && authenticationCapture == null && authenticationEvidence == null &&
            commandAuthorizationCapture == null && nativeOriginalCapture == null && finalDeadline == null && !finalDeadlineCaptured &&
            employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null && employeeProvisioningCapture == null && employeeProvisioningEvidence == null &&
            throttleEvidence == null && installationReceipt == null && sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null &&
            definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && capture.images.isEmpty() &&
            capture.scope == coordinates.scope && purpose == capture.purpose && actorId == capture.actorId &&
            requestId == capture.requestId && requestDigest == capture.semanticDigest && resources.isEmpty())
        administrationCancellationCapture = capture
    }
    internal fun completeAdministrationCancellation(capture: RuntimeAdministrationCancellationCapture) {
        body()
        check(administrationCancellationCapture === capture && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null)
        val evidence = capture.evidence()
        check(evidence.purpose == purpose && evidence.authorization.actorId == actorId &&
            evidence.command.requestId == requestId && evidence.semanticDigest == requestDigest)
        // Keep the original intent digest and its actual observation. This one-audit lane
        // never changes a target or shares the old two-image revocation serializers.
        administrationCancellationEvidence = evidence; administrationCancellationCapture = null; capture.images.clear()
    }
    /** The native immutable C1 definition supplies the actual admission origin. Current
     * revoked/re-admitted census rows cannot be reversed into historical rights. This is
     * capture selection ONLY; the original actual authorization remains mandatory. */
    internal fun originalCohostDeviceRevocationOrigin(principal: LocalEmployeePrincipal,
        before: LocalDeviceAdmission): LocalDeviceAdmission? {
        body()
        if (principal.scope != coordinates.scope || principal.deviceId != coordinates.deviceId ||
            before.scope != coordinates.scope || before.deviceId != coordinates.deviceId ||
            !before.admitted || before.revision != Revision(0)) return null
        val origin = native.original.record.definition?.definition?.masterAdmission ?: return null
        val seed = native.original.record.receipt?.core?.seeds?.admission ?: return null
        if (deviceRevocationDigestV1(ProtectedLocalSecurityCodec.encodeAdmission(origin)) != seed ||
            deviceRevocationDigestV1(ProtectedLocalSecurityCodec.encodeAdmission(before)) != seed) return null
        return origin
    }
    /** Selects only an additional-device declaration grammar. The genuine immutable C1
     * binds the OPERATOR; the live target BEFORE is not a native admission origin. */
    internal fun isAdditionalDeviceRevocationCaptureCandidate(principal: LocalEmployeePrincipal,
        operatorBefore: LocalDeviceAdmission, targetBefore: LocalDeviceAdmission): Boolean {
        body()
        if (principal.scope != coordinates.scope || principal.deviceId != coordinates.deviceId ||
            operatorBefore.scope != coordinates.scope || operatorBefore.deviceId != principal.deviceId ||
            !operatorBefore.admitted || operatorBefore.revision != Revision(0) ||
            targetBefore.scope != coordinates.scope || targetBefore.deviceId == coordinates.deviceId ||
            !targetBefore.admitted || (targetBefore.revision.value != 0L &&
                (targetBefore.revision.value < 2L || targetBefore.revision.value % 2L != 0L || targetBefore.revision.value == Long.MAX_VALUE))) return false
        return matchesOriginalCohostAdmissionBefore(principal.deviceId,
            deviceRevocationDigestV1(ProtectedLocalSecurityCodec.encodeAdmission(operatorBefore)))
    }
    private fun matchesOriginalCohostAdmissionBefore(deviceId: DomainId, digest: PayloadDigest): Boolean {
        if (deviceId != coordinates.deviceId) return false
        val admission = native.original.record.definition?.definition?.masterAdmission ?: return false
        val seed = native.original.record.receipt?.core?.seeds?.admission ?: return false
        return admission.scope == coordinates.scope && admission.deviceId == coordinates.deviceId &&
            admission.admitted && admission.revision == Revision(0) && digest == seed &&
            deviceRevocationDigestV1(ProtectedLocalSecurityCodec.encodeAdmission(admission)) == seed
    }
    internal fun beginDeviceRevocation(capture: RuntimeDeviceRevocationCapture) {
        body(); requireNoApprovalRetirement()
        check(securityTransaction != null && view == null && writerActor == null && originalInvocation == null &&
            operationId == null && authenticationCapture == null && authenticationEvidence == null &&
            commandAuthorizationCapture == null && nativeOriginalCapture == null && finalDeadline == null && !finalDeadlineCaptured &&
            employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null && employeeProvisioningCapture == null && employeeProvisioningEvidence == null &&
            throttleEvidence == null && installationReceipt == null && sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null &&
            definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && capture.images.isEmpty() &&
            capture.scope == coordinates.scope && purpose == RuntimeWritePurposeV2.DEVICE_ADMINISTRATION &&
            actorId == capture.actorId && requestId == capture.requestId && requestDigest == capture.semanticDigest && resources.isEmpty())
        deviceRevocationCapture = capture
    }
    internal fun completeDeviceRevocation(capture: RuntimeDeviceRevocationCapture) {
        body()
        check(deviceRevocationCapture === capture && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null)
        val evidence = capture.evidence()
        check(evidence.purpose == purpose && evidence.authorization.actorId == actorId &&
            evidence.command.requestId == requestId && evidence.semanticDigest == requestDigest &&
            evidence.command.targetId == coordinates.deviceId)
        deviceRevocationEvidence = evidence; deviceRevocationCapture = null; capture.images.clear()
    }
    internal fun beginAdditionalDeviceRevocation(capture: RuntimeAdditionalDeviceRevocationCapture) {
        body(); requireNoApprovalRetirement()
        check(securityTransaction != null && view == null && writerActor == null && originalInvocation == null &&
            operationId == null && authenticationCapture == null && authenticationEvidence == null &&
            commandAuthorizationCapture == null && nativeOriginalCapture == null && finalDeadline == null && !finalDeadlineCaptured &&
            employeeProvisioningCapture == null && employeeProvisioningEvidence == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null &&
            employeePolicyActivationCapture == null && employeePolicyActivationEvidence == null && employeePolicyActivationNative == null &&
            deviceAdmissionCapture == null && deviceAdmissionEvidence == null && deviceAdmissionNative == null &&
            throttleEvidence == null && installationReceipt == null && sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null &&
            approvalIssuanceCapture == null && approvalIssuanceEvidence == null && approvalUseCapture == null && !approvalAttemptCompletion &&
            definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && capture.images.isEmpty() && resources.isEmpty() &&
            capture.scope == coordinates.scope && purpose == RuntimeWritePurposeV2.DEVICE_ADMINISTRATION &&
            actorId == capture.actorId && requestId == capture.requestId && requestDigest == capture.semanticDigest &&
            capture.expectedWrites in RuntimeDeviceRevocationEvidenceV2.MIN_IMAGES..RuntimeDeviceRevocationEvidenceV2.MAX_IMAGES &&
            capture.accountCount in 1..RuntimeDeviceRevocationEvidenceV2.MAX_ACCOUNTS &&
            capture.targetDeviceId != coordinates.deviceId &&
            matchesOriginalCohostAdmissionBefore(capture.operatorDeviceId, capture.operatorAdmissionBeforeDigest))
        additionalDeviceRevocationCapture = capture
    }
    internal fun completeAdditionalDeviceRevocation(capture: RuntimeAdditionalDeviceRevocationCapture) {
        body()
        check(additionalDeviceRevocationCapture === capture && additionalDeviceRevocationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null)
        val evidence = capture.evidence()
        check(evidence.purpose == purpose && evidence.authorization.scope == coordinates.scope &&
            evidence.authorization.actorId == actorId && evidence.command.requestId == requestId &&
            evidence.semanticDigest == requestDigest && evidence.command.targetId != coordinates.deviceId &&
            matchesOriginalCohostAdmissionBefore(evidence.authorization.deviceId, evidence.authorization.dependencies.admission))
        additionalDeviceRevocationEvidence = evidence; additionalDeviceRevocationCapture = null; capture.images.clear()
    }
    internal fun beginEmployeeCreation(capture: RuntimeDelegatedEmployeeCreationCapture) {
        body(); requireNoApprovalRetirement()
        check(securityTransaction != null && view == null && writerActor == null && originalInvocation == null &&
            operationId == null && purpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION &&
            capture.scope == coordinates.scope && actorId == capture.actorId && requestId == capture.requestId &&
            requestDigest == capture.semanticDigest && employeeCreationCapture == null && employeeCreationEvidence == null &&
            authenticationCapture == null && authenticationEvidence == null && commandAuthorizationCapture == null &&
            nativeOriginalCapture == null && finalDeadline == null && !finalDeadlineCaptured && throttleEvidence == null &&
            installationReceipt == null && masterLifecycleEvidence == null && sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null &&
            employeeProvisioningCapture == null && employeeProvisioningEvidence == null && employeeProvisioningNative == null &&
            employeePolicyActivationCapture == null && employeePolicyActivationEvidence == null && employeePolicyActivationNative == null &&
            deviceAdmissionCapture == null && deviceAdmissionEvidence == null && deviceAdmissionNative == null &&
            approvalIssuanceCapture == null && approvalIssuanceEvidence == null && approvalUseCapture == null &&
            serialPublicationCapture == null && serialPublicationEvidence == null && serialPublicationOrigin == null &&
            definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && resources.isEmpty())
        capture.requireReadyForSealing()
        employeeCreationCapture = capture
    }

    internal fun completeEmployeeCreation(capture: RuntimeDelegatedEmployeeCreationCapture) {
        body()
        check(employeeCreationCapture === capture && employeeCreationEvidence == null)
        val evidence = capture.evidence()
        val original = evidence.original()
        check(purpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION && operationId == null &&
            actorId == original.operatorId && requestId == original.requestId && requestDigest == original.contentDigest)
        employeeCreationEvidence = evidence
        employeeCreationCapture = null
    }

    internal fun beginEmployeeProvisioning(capture: RuntimeEmployeeProvisioningCapture) {
        body(); requireNoApprovalRetirement()
        check(securityTransaction != null && view == null && writerActor == null && originalInvocation == null &&
            operationId == null && actorId == null && requestId == native.frameId && requestDigest == native.original.recordDigest &&
            purpose == RuntimeWritePurposeV2.PROVISIONING && authenticationCapture == null && authenticationEvidence == null &&
            commandAuthorizationCapture == null && nativeOriginalCapture == null && finalDeadline == null && !finalDeadlineCaptured &&
            throttleEvidence == null && installationReceipt == null && sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null &&
            employeeProvisioningCapture == null && employeeProvisioningEvidence == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null &&
            definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && resources.isEmpty() && capture.images.isEmpty() &&
            capture.scope == coordinates.scope && capture.native.frameId == native.frameId &&
            capture.request.action == LocalProvisioningAction.PROVISION_ACCOUNT && capture.request.targetId != coordinates.firstActorId)
        employeeProvisioningCapture = capture; employeeProvisioningNative = capture.native
        // Provisioning is a company-head-issued action, not employee/first-actor authorship.
        // Preserve the ORIGINAL service-compatible request and digest, never this frame's ID.
        requestId = capture.request.requestId; requestDigest = capture.request.contentDigest
    }
    internal fun completeEmployeeProvisioning(capture: RuntimeEmployeeProvisioningCapture) {
        body()
        check(employeeProvisioningCapture === capture && employeeProvisioningNative === capture.native &&
            employeeProvisioningEvidence == null)
        val evidence = capture.evidence()
        check(purpose == RuntimeWritePurposeV2.PROVISIONING && actorId == null && operationId == null &&
            evidence.request.scope == coordinates.scope && evidence.request.requestId == requestId &&
            evidence.request.contentDigest == requestDigest)
        employeeProvisioningEvidence = evidence; employeeProvisioningCapture = null; capture.images.clear()
    }
    internal fun beginEmployeePolicyActivation(capture: RuntimeEmployeePolicyActivationCapture) {
        body(); requireNoApprovalRetirement()
        check(securityTransaction != null && view == null && writerActor == null && originalInvocation == null &&
            operationId == null && actorId == null && requestId == native.frameId && requestDigest == native.original.recordDigest &&
            purpose == RuntimeWritePurposeV2.PROVISIONING && authenticationCapture == null && authenticationEvidence == null &&
            commandAuthorizationCapture == null && nativeOriginalCapture == null && finalDeadline == null && !finalDeadlineCaptured &&
            throttleEvidence == null && installationReceipt == null && sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null &&
            employeeProvisioningCapture == null && employeeProvisioningEvidence == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null &&
            employeePolicyActivationCapture == null && deviceAdmissionCapture == null && employeePolicyActivationEvidence == null && deviceAdmissionEvidence == null && employeePolicyActivationNative == null && deviceAdmissionNative == null &&
            definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && resources.isEmpty() && capture.images.isEmpty() &&
            capture.scope == coordinates.scope && capture.native.frameId == native.frameId &&
            capture.request.action == LocalProvisioningAction.ACTIVATE_POLICY)
        employeePolicyActivationCapture = capture; employeePolicyActivationNative = capture.native
        // The named company head, not an employee/first-actor session, issued this action.
        requestId = capture.request.requestId; requestDigest = capture.request.contentDigest
    }
    internal fun completeEmployeePolicyActivation(capture: RuntimeEmployeePolicyActivationCapture) {
        body()
        check(employeePolicyActivationCapture === capture && employeePolicyActivationNative === capture.native &&
            employeePolicyActivationEvidence == null && deviceAdmissionEvidence == null)
        val evidence = capture.evidence()
        check(purpose == RuntimeWritePurposeV2.PROVISIONING && actorId == null && operationId == null &&
            evidence.request.scope == coordinates.scope && evidence.request.requestId == requestId &&
            evidence.request.contentDigest == requestDigest)
        employeePolicyActivationEvidence = evidence; employeePolicyActivationCapture = null; capture.images.clear()
    }
    internal fun beginDeviceAdmission(capture: RuntimeDeviceAdmissionCapture) {
        body(); requireNoApprovalRetirement()
        check(securityTransaction != null && view == null && writerActor == null && originalInvocation == null &&
            operationId == null && actorId == null && requestId == native.frameId && requestDigest == native.original.recordDigest &&
            purpose == RuntimeWritePurposeV2.PROVISIONING && authenticationCapture == null && authenticationEvidence == null &&
            commandAuthorizationCapture == null && nativeOriginalCapture == null && finalDeadline == null && !finalDeadlineCaptured &&
            approvalIssuanceCapture == null && approvalIssuanceEvidence == null && approvalUseCapture == null && !approvalAttemptCompletion &&
            serialPublicationCapture == null && serialPublicationEvidence == null && serialPublicationOrigin == null &&
            throttleEvidence == null && installationReceipt == null && sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null &&
            employeeProvisioningCapture == null && employeeProvisioningEvidence == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null &&
            employeePolicyActivationCapture == null && employeePolicyActivationEvidence == null && employeePolicyActivationNative == null &&
            deviceAdmissionCapture == null && deviceAdmissionEvidence == null && deviceAdmissionNative == null &&
            definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && resources.isEmpty() && capture.images.isEmpty() &&
            capture.scope == coordinates.scope && capture.native.frameId == native.frameId &&
            capture.request.action == LocalProvisioningAction.ADMIT_DEVICE && capture.request.targetId != coordinates.deviceId)
        deviceAdmissionCapture = capture; deviceAdmissionNative = capture.native
        // This is the original named-head ceremony, not employee/session authorship.
        requestId = capture.request.requestId; requestDigest = capture.request.contentDigest
    }
    internal fun completeDeviceAdmission(capture: RuntimeDeviceAdmissionCapture) {
        body()
        check(deviceAdmissionCapture === capture && deviceAdmissionNative === capture.native && deviceAdmissionEvidence == null)
        val evidence = capture.evidence()
        check(purpose == RuntimeWritePurposeV2.PROVISIONING && actorId == null && operationId == null &&
            evidence.request.scope == coordinates.scope && evidence.request.requestId == requestId &&
            evidence.request.contentDigest == requestDigest)
        deviceAdmissionEvidence = evidence; deviceAdmissionCapture = null; capture.images.clear()
    }
    internal fun completeAuthentication(capture: RuntimeAuthenticationCapture, denial: SessionTransitionDenial?,
        access: LocalAccessIssuance?, refresh: LocalRefreshIssuance?) {
        body(); check(authenticationCapture === capture && authenticationEvidence == null)
        val prefix = throttleEvidence?.changed().orEmpty().map { state -> RuntimeAuthenticationImageV1.capture(
            ProtectedLocalRecordKey.Throttle(state.key), state.revision, ProtectedLocalSecurityCodec.encodeThrottle(state)) }
        val evidence = RuntimeAuthenticationEvidenceV1(scope = capture.scope, actorId = capture.actorId,
            deviceId = capture.deviceId, eventId = capture.eventId, action = capture.action,
            issuerContextId = capture.at.issuerContextId, at = capture.at.moment, newSessionId = capture.newSessionId,
            previousSessionId = capture.previousSessionId, explicitDeviceMove = capture.explicitDeviceMove,
            dependencies = capture.dependencies, throttle = throttleEvidence, denial = denial,
            access = access?.let { RuntimeAuthenticationEvidenceV1.encoded(ProtectedLocalSecurityCodec.encodeIssuance(it)) },
            refresh = refresh?.let { RuntimeAuthenticationEvidenceV1.encoded(LocalAuthenticationCodec.encodeRefresh(it)) },
            images = prefix + capture.images)
        val bytes = RuntimeAuthenticationEvidenceCodec.encode(evidence)
        try { requestDigest = sha256(bytes) } finally { bytes.fill(0) }
        authenticationEvidence = evidence; authenticationCapture = null; capture.images.clear()
    }
    internal fun recordDependency(fields: List<String>) {
        body(); check(employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null && administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null)
        val encoded = frame(fields.map(String::encodeToByteArray))
        dependencyBytes = historyAddV2(dependencyBytes, encoded.size.toLong()+4, RuntimeHistoryProfileV2.MAX_CAPSULE_BYTES.toLong())
        dependencyRows += encoded
    }
    internal fun recordAggregate(key: AggregateKey, value: StoredAggregate?) = recordDependency(listOf("aggregate",key.kind,key.id.value,
        value?.revision?.value?.toString() ?: "absent",value?.schema ?: "",value?.digest?.value ?: ""))
    internal fun recordClaim(key: ClaimKey, value: DomainId?) = recordDependency(listOf("claim",key.namespace,key.key,value?.value ?: "absent"))

    private class LiteralDependency(private val wire: ByteArray) {
        override fun equals(other: Any?): Boolean = other is LiteralDependency && wire.contentEquals(other.wire)
        override fun hashCode(): Int = wire.contentHashCode()
    }

    private fun frameRetailRefundDependencies(): ByteArray {
        if (dependencyRows.size <= MAX_FRAMED_FIELDS) return frame(dependencyRows).also {
            if (retainedOriginalReadProfileEnabled())
                reportRetainedOriginalReadProfile("POS_REFUND_NATIVE_DEPENDENCY_BOUND before=${dependencyRows.size} after=${dependencyRows.size}")
        }
        val aggregate = frame(listOf("aggregate".encodeToByteArray()))
        val claim = frame(listOf("claim".encodeToByteArray()))
        val literalReads = HashSet<LiteralDependency>()
        // These two observation tags compare the literal row or claim at the same BEFORE
        // cut during replay. Collapse only complete byte-identical repeats, preserving the
        // first occurrence and every marker, conflicting observation and physical trace.
        val rows = dependencyRows.filter { row ->
            val literal = row.hasPrefix(aggregate) || row.hasPrefix(claim)
            !literal || literalReads.add(LiteralDependency(row))
        }
        return frame(rows).also {
            if (retainedOriginalReadProfileEnabled()) {
                reportRetainedOriginalReadProfile("POS_REFUND_NATIVE_DEPENDENCY_COMPACTION before=${dependencyRows.size} after=${rows.size}")
                reportRetainedOriginalReadProfile("POS_REFUND_NATIVE_DEPENDENCY_BOUND before=${dependencyRows.size} after=${rows.size}")
            }
        }
    }

    private fun ByteArray.hasPrefix(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    internal fun originalBusinessPublications(caller: TransactionView, context: CoroutineContext): NativeCompanyBusinessPublicationSnapshot? {
        body()
        context.ensureActive()
        check(context == coroutineContext && view === caller && writerActor != null && originalInvocation == null &&
            employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null)
        val observation = native.originalBusinessPublicationObservation ?: return null
        if (businessPublications == null) {
            check(observation.frameId == native.frameId && observation.originalAnchorDigest == native.original.recordDigest)
            recordDependency(observation.dependencyFields())
            businessPublications = observation
        } else check(businessPublications === observation)
        return observation.snapshot
    }
    internal fun captureInstallation(snapshot: LocalBranchInstallationSnapshotV2, receipt: LocalBranchInstallationReceiptV2) {
        body(); requireNoApprovalRetirement(); check(employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null && administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null &&
            native.original.record.parent == null && native.original.record.definition?.definitionDigest == snapshot.definitionDigest)
        purpose = RuntimeWritePurposeV2.ORIGINAL_INSTALLATION; requestId = snapshot.definition.originalRequestId
        requestDigest = snapshot.definitionDigest; actorId = null; operationId = null; resources = emptyList()
        definitionBytes = snapshot.copyWireBytes(); factBytes = LocalBranchInstallationCodecV2.encodeReceipt(receipt); installationReceipt = receipt
    }
    internal fun captureNativeOriginal(plan: NativeOriginalImportPlan, projection: NativeOriginalProjection,
        provenance: NativeOriginalJournalProvenanceV1) {
        body(); requireNoApprovalRetirement(); check(originalInvocation != null && nativeOriginalCapture == null && commandAuthorizationCapture == null && finalDeadline == null &&
            sessionRevocationCapture == null && sessionRevocationEvidence == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null)
        nativeOriginalCapture = RuntimeNativeOriginalImportCapture.capture(plan, projection,
            checkNotNull(originalInvocation), checkNotNull(originalLease), provenance)
        operationId=DomainId(plan.operationId.value); requestId=checkNotNull(operationId)
        actorId=plan.originalActorId; requestDigest=plan.semanticDigest
        resources=projection.resources.sortedWith(compareBy({ it.kind.name }, { it.resourceId.value })).map {
            RuntimeHistoryCodecV2.originalResource(RecoveryResourceSelector.Resource(it), true, plan.semanticDigest)
        }
    }
    internal fun bindNativeOriginalView(store: AtomicMasterStore, invocation: NativeOriginalIntakeInvocation,
        lease: NativeOriginalRetainedLease, view: TransactionView) {
        body(); requireNoApprovalRetirement(); owner.requireNativeOriginal(store,invocation,lease)
        check(originalInvocation == null && this.view == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null &&
            administrationCancellationCapture == null && employeeCreationCancellationCapture == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null &&
            deviceRevocationCapture == null && deviceRevocationEvidence == null &&
            additionalDeviceRevocationCapture == null && additionalDeviceRevocationEvidence == null)
        originalStore = store; originalInvocation = invocation; originalLease = lease; this.view = view
        purpose = RuntimeWritePurposeV2.COMMAND_APPLY; requestId = invocation.invocationId
        recordDependency(listOf("native-original",invocation.invocationId.value,invocation.locator.clientAllocationId.value,
            sha256(lease.retained.certificate.bytes()).value,sha256(lease.retained.originalBody.bytes()).value))
    }
    internal fun requireNativeOriginalBody(view: TransactionView, context: CoroutineContext) {
        check(phase in setOf(Phase.BODY,Phase.PREPARING,Phase.PREPARED,Phase.FINISHED))
        check(this.view === view && context == coroutineContext)
        owner.requireNativeOriginal(checkNotNull(originalStore),checkNotNull(originalInvocation),checkNotNull(originalLease))
        context.ensureActive()
        if (checkNotNull(originalInvocation).denied) throw PhysicalRecordingFinalDenied()
    }
    internal suspend fun prepareFromView(value: TransactionView) {
        check(view === value)
        if (securityTransaction == null) prepareNative()
    }
    internal fun finishFromView(value: TransactionView) {
        check(view === value)
        if (securityTransaction == null) finishNow()
    }
    internal suspend fun prepareFromSecurity(value: RoomLocalSecurityTransaction) {
        check(securityTransaction === value); prepareNative()
    }
    internal fun finishFromSecurity(value: RoomLocalSecurityTransaction) { check(securityTransaction === value); finishNow() }

    /** Only the original successful kernel final cut supplies this sample. No SQL, clock,
     * suspension or re-authorization occurs here, and no replay/read can mint a decision. */
    internal fun captureFinalDeadlineNow(operation: OperationId, digest: PayloadDigest, deadline: UtcInstant, finalWall: UtcInstant) {
        check(phase == Phase.FINISHED && commandAuthorizationCapture != null && originalInvocation == null &&
            purpose == RuntimeWritePurposeV2.COMMAND_APPLY && !finalDeadlineCaptured)
        val declaration = checkNotNull(finalDeadline)
        check(declaration.originalOperationId.value == operation.value && declaration.originalRequestId == requestId &&
            declaration.originalOperationId == operationId && declaration.originalRequestDigest == digest && digest == requestDigest &&
            declaration.mustCommitBefore == deadline && finalWall < deadline)
        owner.captureFinalDeadlineNow(this, finalWall)
        finalDeadlineCaptured = true
    }

    private suspend fun prepareNative() {
        body(); check(connection.inTransaction()); phase = Phase.PREPARING
        check(authenticationCapture == null && sessionRevocationCapture == null && administrationCancellationCapture == null && employeeCreationCancellationCapture == null &&
            deviceRevocationCapture == null && additionalDeviceRevocationCapture == null &&
            employeeCreationCapture == null &&
            employeeProvisioningCapture == null && employeePolicyActivationCapture == null && deviceAdmissionCapture == null &&
            approvalIssuanceCapture == null && approvalRetirementCapture == null && serialPublicationCapture == null)
        // Only unfinished captures are forbidden here. Lifecycle evidence is installed
        // synchronously after full validation, and its exact one-row decision is checked below.
        if (originalInvocation?.denied == true) throw PhysicalRecordingFinalDenied()
        val changes = scalar("SELECT count(*) FROM runtime_history_capture_v2")
        historyCapacityV2(changes in 0L..RuntimeHistoryProfileV2.MAX_CHANGES.toLong())
        if (changes == 0L) {
            // With no captured ordinals, the complete image crosswalk requires every image table to be empty.
            requireEmptyImages()
            check(commandAuthorizationCapture == null && nativeOriginalCapture == null && finalDeadline == null &&
                sessionRevocationEvidence == null && administrationCancellationEvidence == null && employeeCreationCancellationEvidence == null && deviceRevocationEvidence == null &&
                additionalDeviceRevocationEvidence == null &&
                employeeProvisioningEvidence == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null &&
                employeePolicyActivationEvidence == null && deviceAdmissionEvidence == null && approvalIssuanceCapture == null && approvalIssuanceEvidence == null &&
                approvalRetirementEvidence == null && serialPublicationEvidence == null && serialPublicationOrigin == null &&
                masterLifecycleEvidence == null)
            approvalUseCapture?.let { check(it.images.isEmpty() && it.consumed == null && it.event == null && it.consumedAt == null) }
            authenticationEvidence?.let { check(it.images.isEmpty() && it.denial != null) }
            execute("DELETE FROM runtime_history_write_frame_v2")
            zeroWritePrepared = true
            phase = Phase.PREPARED
            return // No fictitious child for a zero-write read.
        }
        requireImageCensus()
        val branch = owner.database.facts().branch(scopeKey) ?: error("Original branch missing")
        val parent = native.original.record.parent
        check(branch.assignmentId == coordinates.assignmentId.value && branch.deviceId == coordinates.deviceId.value)
        val next = (parent?.historySequence ?: 0L)+1
        historySequenceV2(next)
        // Mutable images stream into 64KiB chunks. No 256-retail/32x16-food operation is
        // hydrated as one event, capped by the old monolithic envelope or split into commits.
        val payload = PayloadWriter(next)
        var imageBytes = 0L
        val throttle = throttleEvidence?.takeIf { purpose == it.purpose && actorId == it.actorId && requestId == it.attemptId }
        val throttleChanges = throttle?.changed().orEmpty()
        var throttleOnly = throttle != null && changes == throttleChanges.size.toLong() && changes in 1L..2L &&
            definitionBytes == null && factBytes == null && (dependencyRows.isEmpty() || approvalAttemptCompletion) && originalInvocation == null &&
            approvalIssuanceEvidence == null && approvalRetirementEvidence == null && serialPublicationEvidence == null && approvalUseCapture == null
        val authentication = authenticationEvidence
        val sessionRevocation = sessionRevocationEvidence
        val employeePolicyUpdate = employeePolicyUpdateEvidence
        val administrationCancellation = administrationCancellationEvidence
        val employeeCreationCancellation = employeeCreationCancellationEvidence
        check(administrationCancellation == null || employeeCreationCancellation == null)
        val deviceRevocation = deviceRevocationEvidence
        val additionalDeviceRevocation = additionalDeviceRevocationEvidence
        check(deviceRevocation == null || additionalDeviceRevocation == null)
        val creation = employeeCreationEvidence
        val employeeProvisioning = employeeProvisioningEvidence
        val employeePolicyActivation = employeePolicyActivationEvidence
        val deviceAdmission = deviceAdmissionEvidence
        check(listOfNotNull(employeeProvisioning, employeePolicyActivation, deviceAdmission).size <= 1)
        check((deviceAdmission == null) == (deviceAdmissionNative == null))
        val commandAuthorization = commandAuthorizationCapture?.evidence(native.original.recordDigest, changes.toInt())
        val receiptCapture = commandAuthorization?.takeIf {
            it.purposeTag == RuntimeWritePurposeV2.COMMAND_APPLY.tag &&
                CommandKey(it.commandName, it.commandVersion) == RuntimeRetailCustomerReceiptMembershipProfile.COMMAND
        }?.let { RuntimeRetailCustomerReceiptCapture(native.original, it,
            checkNotNull(owner.retailCustomerReceiptEventClassifier(this))) }
        val approvalIssuance = approvalIssuanceEvidence
        val approvalRetirement = approvalRetirementEvidence
        val serialPublication = serialPublicationEvidence
        val masterLifecycle = masterLifecycleEvidence
        val approvedCommand = commandAuthorization?.takeIf { it.actionApprovalId != null }?.let { command ->
            val bytes = RuntimeCommandAuthorizationEvidenceCodec.encode(command)
            try { RuntimeApprovedCommandEvidenceV1(commandEvidence = bytes.decodeToString(throwOnInvalidSequence = true),
                approvalUse = checkNotNull(approvalUseCapture).evidence(command)).also { it.validate() } }
            finally { bytes.fill(0) }
        }
        val nativeOriginal = nativeOriginalCapture?.evidence(native.original.recordDigest, changes.toInt())
        // Keep evidence validation, row streaming and settlement preparation in separate compiled bodies.
        suspend fun verifyCapturedEvidence() {
            if (nativeOriginal != null) check(originalInvocation != null && commandAuthorization == null && authentication == null &&
                administrationCancellation == null && employeeCreationCancellation == null && deviceRevocation == null && additionalDeviceRevocation == null &&
                throttleEvidence == null && definitionBytes == null && factBytes == null && purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
                nativeOriginal.producer.operationId.value == operationId?.value && nativeOriginal.producer.originalActorId == actorId &&
                nativeOriginal.producer.semanticDigest == requestDigest)
            if (commandAuthorization != null) check(commandAuthorization.purposeTag == purpose.tag &&
                commandAuthorization.operationId.value == operationId?.value && commandAuthorization.operationId.value == requestId.value &&
                commandAuthorization.semanticDigest == requestDigest && commandAuthorization.authorization.actorId == actorId &&
                definitionBytes == null && factBytes == null && authentication == null && administrationCancellation == null && employeeCreationCancellation == null && deviceRevocation == null && additionalDeviceRevocation == null &&
                throttleEvidence == null && originalInvocation == null)
            if (approvalIssuance != null) check(purpose == RuntimeWritePurposeV2.APPROVAL_ISSUE &&
                approvalIssuance.requestor.actorId == actorId && approvalIssuance.approvalId == requestId &&
                approvalIssuance.value().issueRequestDigest == requestDigest && changes == 4L && operationId == null &&
                commandAuthorization == null && authentication == null && sessionRevocation == null &&
                administrationCancellation == null && employeeCreationCancellation == null && deviceRevocation == null && additionalDeviceRevocation == null && employeeProvisioning == null &&
                employeePolicyActivation == null && nativeOriginal == null && finalDeadline == null &&
                originalInvocation == null && definitionBytes == null && factBytes == null && resources.isEmpty())
            if (approvalRetirement != null) check(purpose == RuntimeWritePurposeV2.APPROVAL_RETIRE &&
                approvalRetirement.requestor.scope == coordinates.scope && approvalRetirement.requestor.actorId == actorId &&
                approvalRetirement.retirementId() == requestId && runtimeApprovalDigest(approvalRetirement.value()) == requestDigest &&
                approvalRetirement.nativeRecordDigest == native.original.recordDigest &&
                approvalRetirement.beforeHistorySequence == originalParent.historySequence && approvalRetirement.beforeHistoryDigest == originalParent.historyDigest &&
                approvalRetirement.beforeCommandEpoch.value == originalParent.commandEpoch &&
                approvalRetirement.beforeCommandSequence.value == originalParent.commandSequence && approvalRetirement.beforeCommandDigest == originalParent.commandDigest &&
                changes == 1L && operationId == null && resources.isEmpty() &&
                approvalIssuance == null && approvalUseCapture == null && !approvalAttemptCompletion && throttleEvidence == null &&
                commandAuthorization == null && authentication == null && sessionRevocation == null && administrationCancellation == null && employeeCreationCancellation == null && deviceRevocation == null && additionalDeviceRevocation == null &&
                employeeProvisioning == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivation == null && employeePolicyActivationNative == null && deviceAdmissionNative == null &&
                nativeOriginal == null && finalDeadline == null && originalInvocation == null && installationReceipt == null && definitionBytes == null && factBytes == null &&
                branch.epoch == originalParent.commandEpoch && branch.sequence == originalParent.commandSequence &&
                PayloadDigest(branch.journalHash) == originalParent.commandDigest &&
                RuntimeHistoryCodecV2.roleCommitment(branch) == originalParent.roleCommitment &&
                RuntimeHistoryCodecV2.recoveryCommitment(branch) == originalParent.recoveryCommitment)
            if (serialPublication != null) check(purpose == RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST &&
                serialPublication.requestValue().scope == coordinates.scope && serialPublication.authorization.actorId == actorId &&
                serialPublication.requestValue().requestId == requestId && serialPublication.semanticDigest == requestDigest &&
                serialPublicationOrigin != null && changes == 1L && operationId == null && resources.isEmpty() &&
                approvalIssuance == null && approvalRetirement == null && approvalUseCapture == null && !approvalAttemptCompletion && throttleEvidence == null &&
                commandAuthorization == null && authentication == null && sessionRevocation == null && administrationCancellation == null && employeeCreationCancellation == null && deviceRevocation == null && additionalDeviceRevocation == null &&
                employeeProvisioning == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivation == null && employeePolicyActivationNative == null && deviceAdmissionNative == null &&
                nativeOriginal == null && finalDeadline == null && originalInvocation == null && installationReceipt == null && definitionBytes == null && factBytes == null &&
                branch.epoch == originalParent.commandEpoch && branch.sequence == originalParent.commandSequence &&
                PayloadDigest(branch.journalHash) == originalParent.commandDigest &&
                RuntimeHistoryCodecV2.roleCommitment(branch) == originalParent.roleCommitment &&
                RuntimeHistoryCodecV2.recoveryCommitment(branch) == originalParent.recoveryCommitment)
            if (masterLifecycle != null) check(purpose == RuntimeWritePurposeV2.ROLE_TRANSITION &&
                masterLifecycle.scope == coordinates.scope && masterLifecycle.actorId == actorId &&
                masterLifecycle.eventId == requestId && masterLifecycle.requestDigest == requestDigest &&
                masterLifecycle.installationId == coordinates.installationId &&
                masterLifecycle.coordinatesDigest == lifecycleCoordinatesDigest(coordinates) &&
                changes == 1L && operationId == null && resources.isEmpty() && factBytes == null &&
                approvalIssuance == null && approvalRetirement == null && approvalUseCapture == null && !approvalAttemptCompletion &&
                throttleEvidence == null && serialPublication == null && serialPublicationOrigin == null &&
                commandAuthorization == null && authentication == null && sessionRevocation == null &&
                administrationCancellation == null && employeeCreationCancellation == null && deviceRevocation == null && additionalDeviceRevocation == null &&
                employeeProvisioning == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivation == null &&
                employeePolicyActivationNative == null && deviceAdmissionNative == null &&
                nativeOriginal == null && finalDeadline == null && originalInvocation == null && installationReceipt == null &&
                branch.epoch == originalParent.commandEpoch && branch.sequence == originalParent.commandSequence &&
                PayloadDigest(branch.journalHash) == originalParent.commandDigest &&
                RuntimeHistoryCodecV2.roleCommitment(branch) == originalParent.roleCommitment &&
                RuntimeHistoryCodecV2.recoveryCommitment(branch) == originalParent.recoveryCommitment)
            if (sessionRevocation != null) check(sessionRevocation.purpose == purpose &&
                sessionRevocation.authorization.scope == coordinates.scope && sessionRevocation.authorization.actorId == actorId &&
                sessionRevocation.command.requestId == requestId && sessionRevocation.semanticDigest == requestDigest &&
                changes == RuntimeSessionRevocationHistoryEvidence.MAX_IMAGES.toLong() &&
                definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && resources.isEmpty() &&
                operationId == null && authentication == null && employeePolicyUpdate == null && administrationCancellation == null && employeeCreationCancellation == null && deviceRevocation == null && additionalDeviceRevocation == null && throttleEvidence == null && commandAuthorization == null &&
                nativeOriginal == null && finalDeadline == null && originalInvocation == null)
            if (employeePolicyUpdate != null) check(employeePolicyUpdate.purpose == purpose &&
                employeePolicyUpdate.authorization.scope == coordinates.scope && employeePolicyUpdate.authorization.actorId == actorId &&
                employeePolicyUpdate.requestId == requestId && employeePolicyUpdate.semanticDigest == requestDigest &&
                changes == employeePolicyUpdate.images.size.toLong() &&
                definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && resources.isEmpty() &&
                operationId == null && authentication == null && sessionRevocation == null && administrationCancellation == null && employeeCreationCancellation == null && deviceRevocation == null && additionalDeviceRevocation == null && throttleEvidence == null && commandAuthorization == null &&
                nativeOriginal == null && finalDeadline == null && originalInvocation == null &&
                employeeProvisioning == null && employeeCreationCapture == null && employeeCreationEvidence == null &&
                employeeProvisioningNative == null && employeePolicyActivation == null && employeePolicyActivationNative == null &&
                deviceAdmission == null && deviceAdmissionNative == null && installationReceipt == null)
            if (administrationCancellation != null) check(administrationCancellation.purpose == purpose &&
                administrationCancellation.authorization.scope == coordinates.scope && administrationCancellation.authorization.actorId == actorId &&
                administrationCancellation.command.requestId == requestId && administrationCancellation.semanticDigest == requestDigest &&
                changes == RuntimeAdministrationCancellationEvidenceV1.MAX_IMAGES.toLong() &&
                definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && resources.isEmpty() &&
                operationId == null && authentication == null && sessionRevocation == null && deviceRevocation == null && additionalDeviceRevocation == null && throttleEvidence == null &&
                commandAuthorization == null && nativeOriginal == null && finalDeadline == null && originalInvocation == null &&
                employeeProvisioning == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null && installationReceipt == null)
            if (employeeCreationCancellation != null) check(employeeCreationCancellation.purpose == purpose &&
                employeeCreationCancellation.authorization.scope == coordinates.scope && employeeCreationCancellation.authorization.actorId == actorId &&
                employeeCreationCancellation.original().requestId == requestId && employeeCreationCancellation.original().contentDigest == requestDigest &&
                changes == RuntimeEmployeeCreationCancellationEvidenceV1.MAX_IMAGES.toLong() &&
                definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && resources.isEmpty() &&
                operationId == null && authentication == null && sessionRevocation == null && deviceRevocation == null && additionalDeviceRevocation == null && throttleEvidence == null &&
                commandAuthorization == null && nativeOriginal == null && finalDeadline == null && originalInvocation == null &&
                employeeProvisioning == null && employeeCreationCapture == null && employeeCreationEvidence == null &&
                employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null &&
                employeePolicyActivation == null && deviceAdmission == null && approvalIssuance == null && approvalRetirement == null &&
                serialPublication == null && masterLifecycle == null && approvedCommand == null && approvalUseCapture == null && installationReceipt == null)
            if (deviceRevocation != null) check(deviceRevocation.purpose == purpose &&
                deviceRevocation.authorization.scope == coordinates.scope && deviceRevocation.authorization.actorId == actorId &&
                deviceRevocation.command.targetId == coordinates.deviceId && deviceRevocation.command.requestId == requestId &&
                deviceRevocation.semanticDigest == requestDigest && changes == deviceRevocation.images.size.toLong() &&
                changes in RuntimeDeviceRevocationEvidenceV1.MIN_IMAGES.toLong()..RuntimeDeviceRevocationEvidenceV1.MAX_IMAGES.toLong() &&
                definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && resources.isEmpty() && operationId == null &&
                additionalDeviceRevocation == null && authentication == null && sessionRevocation == null && administrationCancellation == null && employeeCreationCancellation == null && throttleEvidence == null &&
                commandAuthorization == null && nativeOriginal == null && finalDeadline == null && originalInvocation == null &&
                employeeProvisioning == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivationNative == null && deviceAdmissionNative == null && installationReceipt == null)
            if (additionalDeviceRevocation != null) check(additionalDeviceRevocation.purpose == purpose &&
                additionalDeviceRevocation.authorization.scope == coordinates.scope && additionalDeviceRevocation.authorization.actorId == actorId &&
                additionalDeviceRevocation.command.targetId != coordinates.deviceId && additionalDeviceRevocation.command.requestId == requestId &&
                matchesOriginalCohostAdmissionBefore(additionalDeviceRevocation.authorization.deviceId,
                    additionalDeviceRevocation.authorization.dependencies.admission) &&
                additionalDeviceRevocation.semanticDigest == requestDigest && changes == additionalDeviceRevocation.images.size.toLong() &&
                changes in RuntimeDeviceRevocationEvidenceV2.MIN_IMAGES.toLong()..RuntimeDeviceRevocationEvidenceV2.MAX_IMAGES.toLong() &&
                definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && resources.isEmpty() && operationId == null &&
                deviceRevocation == null && authentication == null && sessionRevocation == null && administrationCancellation == null && employeeCreationCancellation == null && throttleEvidence == null &&
                commandAuthorization == null && nativeOriginal == null && finalDeadline == null && !finalDeadlineCaptured && originalInvocation == null &&
                employeeProvisioning == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null && employeePolicyActivation == null && employeePolicyActivationNative == null &&
                deviceAdmission == null && deviceAdmissionNative == null && installationReceipt == null &&
                approvalIssuance == null && approvalRetirement == null && approvalUseCapture == null && !approvalAttemptCompletion &&
                serialPublication == null && serialPublicationOrigin == null &&
                branch.epoch == originalParent.commandEpoch && branch.sequence == originalParent.commandSequence &&
                PayloadDigest(branch.journalHash) == originalParent.commandDigest &&
                RuntimeHistoryCodecV2.roleCommitment(branch) == originalParent.roleCommitment &&
                RuntimeHistoryCodecV2.recoveryCommitment(branch) == originalParent.recoveryCommitment)
            if (authentication != null) check(authentication.purpose == purpose && authentication.actorId == actorId && administrationCancellation == null && employeeCreationCancellation == null && deviceRevocation == null && additionalDeviceRevocation == null &&
                authentication.eventId == requestId && changes == authentication.images.size.toLong() &&
                definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && originalInvocation == null)
            if (creation != null) {
                val original = creation.original()
                creation.validateStructure()
                check(purpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION && actorId == original.operatorId &&
                    operationId == null && original.scope == coordinates.scope && requestId == original.requestId &&
                    requestDigest == original.contentDigest && changes == creation.images.size.toLong() &&
                    definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && resources.isEmpty() &&
                    authentication == null && sessionRevocation == null && administrationCancellation == null && employeeCreationCancellation == null &&
                    deviceRevocation == null && additionalDeviceRevocation == null && throttleEvidence == null &&
                    commandAuthorization == null && nativeOriginal == null && finalDeadline == null &&
                    originalInvocation == null && installationReceipt == null && employeeProvisioning == null &&
                    employeeProvisioningNative == null && employeePolicyActivation == null && employeePolicyActivationNative == null &&
                    deviceAdmission == null && deviceAdmissionNative == null && approvalIssuance == null &&
                    approvalRetirement == null && serialPublication == null && masterLifecycle == null && approvalUseCapture == null &&
                    branch.epoch == originalParent.commandEpoch && branch.sequence == originalParent.commandSequence &&
                    PayloadDigest(branch.journalHash) == originalParent.commandDigest &&
                    RuntimeHistoryCodecV2.roleCommitment(branch) == originalParent.roleCommitment &&
                    RuntimeHistoryCodecV2.recoveryCommitment(branch) == originalParent.recoveryCommitment)
            }
            if (employeeProvisioning != null) check(purpose == RuntimeWritePurposeV2.PROVISIONING && actorId == null && operationId == null &&
                employeeProvisioning.request.scope == coordinates.scope && employeeProvisioning.request.requestId == requestId &&
                employeeProvisioning.request.contentDigest == requestDigest && changes == employeeProvisioning.images.size.toLong() &&
                employeeProvisioningNative?.frameId == native.frameId && definitionBytes == null && factBytes == null &&
                dependencyRows.isEmpty() && resources.isEmpty() && authentication == null && sessionRevocation == null && administrationCancellation == null && employeeCreationCancellation == null && deviceRevocation == null && additionalDeviceRevocation == null && throttleEvidence == null &&
                commandAuthorization == null && nativeOriginal == null && finalDeadline == null && originalInvocation == null && installationReceipt == null &&
                employeePolicyActivation == null && employeePolicyActivationNative == null && deviceAdmissionNative == null)
            if (employeePolicyActivation != null) check(purpose == RuntimeWritePurposeV2.PROVISIONING && actorId == null && operationId == null &&
                employeePolicyActivation.request.scope == coordinates.scope && employeePolicyActivation.request.requestId == requestId &&
                employeePolicyActivation.request.contentDigest == requestDigest && changes == employeePolicyActivation.images.size.toLong() &&
                changes in 2L..3L && employeePolicyActivationNative?.frameId == native.frameId &&
                definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && resources.isEmpty() &&
                authentication == null && sessionRevocation == null && administrationCancellation == null && employeeCreationCancellation == null && deviceRevocation == null && additionalDeviceRevocation == null &&
                throttleEvidence == null && commandAuthorization == null && nativeOriginal == null && finalDeadline == null &&
                originalInvocation == null && installationReceipt == null && employeeProvisioning == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null)
            if (deviceAdmission != null) check(purpose == RuntimeWritePurposeV2.PROVISIONING && actorId == null && operationId == null &&
                deviceAdmission.request.action == LocalProvisioningAction.ADMIT_DEVICE &&
                deviceAdmission.request.scope == coordinates.scope && deviceAdmission.request.requestId == requestId &&
                deviceAdmission.request.contentDigest == requestDigest && changes == deviceAdmission.images.size.toLong() &&
                (when (deviceAdmission) {
                    is LocalDeviceAdmissionEffectEvidence -> changes in 3L..4098L
                    is LocalDeviceReadmissionEffectEvidenceV1 -> if (deviceAdmission.readmission.mode == LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL)
                        changes == 2L else changes in 3L..4098L
                }) && deviceAdmissionNative?.frameId == native.frameId &&
                definitionBytes == null && factBytes == null && dependencyRows.isEmpty() && resources.isEmpty() &&
                authentication == null && sessionRevocation == null && administrationCancellation == null && employeeCreationCancellation == null && deviceRevocation == null && additionalDeviceRevocation == null &&
                throttleEvidence == null && commandAuthorization == null && nativeOriginal == null && finalDeadline == null &&
                originalInvocation == null && installationReceipt == null && employeeProvisioning == null && employeeCreationCapture == null && employeeCreationEvidence == null && employeeProvisioningNative == null &&
                employeePolicyActivation == null && employeePolicyActivationNative == null &&
                approvalIssuance == null && approvalRetirement == null && approvalUseCapture == null && !approvalAttemptCompletion &&
                serialPublication == null && serialPublicationOrigin == null &&
                branch.epoch == originalParent.commandEpoch && branch.sequence == originalParent.commandSequence &&
                PayloadDigest(branch.journalHash) == originalParent.commandDigest &&
                RuntimeHistoryCodecV2.roleCommitment(branch) == originalParent.roleCommitment &&
                RuntimeHistoryCodecV2.recoveryCommitment(branch) == originalParent.recoveryCommitment)
        }
        verifyCapturedEvidence()
        try {
            var ordinal = 0
            var approvalUseImageAt = 0
            val stockChanges = owner.stockProjectionChanges(this)
            val permanence = owner.businessPermanence(this)
            val stateNodes = checkpointPointNodes
            val parentCheckpoint = parent?.let { readStateCheckpoint(it) }
            val checkpoint = RuntimeHistoryStateWriter(stateNodes, parentCheckpoint, coordinates.scope, next)
            // HELD qualification only. Read and verify against the parent root before this
            // writer mutates or reclaims anything; stage after every other parent-root read.
            val deadlineArchive = owner.nativeDeadlineArchive?.takeIf {
                parent != null && parentCheckpoint != null && operationId != null && approvedCommand == null &&
                    approvalUseCapture == null && serialPublication == null &&
                    (purpose == RuntimeWritePurposeV2.COMMAND_APPLY || purpose == RuntimeWritePurposeV2.COMMAND_REJECT)
            }?.let { profile ->
                val settled = checkNotNull(parent)
                val parentRoot = RuntimeHistoryStateValues.requireRoot(checkNotNull(parentCheckpoint))
                RuntimeNativeDeadlineArchiveCutV1.prepare(profile, next, settled, parentRoot, stateNodes,
                    RuntimeNativeDeadlineArchiveSource.of(native.original.record)) { copiedAt ->
                    nativeDeadlineArchiveCopyParent(settled, parentRoot, stateNodes, copiedAt)
                }
            }
            parent?.let { checkpoint.recordParent(it) }
            val touchedTables = mutableSetOf<RuntimeHistoryTableV2>()
            suspend fun persistCapturedRows() {
                if (ordinal.toLong() >= changes) return
                val capturedRows = ArrayList<RuntimeHistoryCaptureRowV2>((changes - ordinal).toInt().coerceAtLeast(1))
                val versionsToInsert = ArrayList<RuntimeHistoryRowVersionRowV2>((changes - ordinal).toInt().coerceAtLeast(1))
                try {
                    connection.usePrepared("SELECT * FROM runtime_history_capture_v2 WHERE captureOrdinal>? ORDER BY captureOrdinal ASC") { s ->
                        s.bindLong(1, ordinal.toLong())
                        while (s.step()) {
                            capturedRows += RuntimeHistoryCaptureRowV2(s.getLong(0), s.getText(1), s.getLong(2).toInt(), s.getLong(3).toInt(),
                                s.optionalLong(4), s.optionalLong(5), s.optionalBlob(6), s.optionalBlob(7),
                                s.optionalLong(8), s.optionalBlob(9), s.optionalLong(10), s.optionalBlob(11),
                                s.optionalBlob(12), s.optionalLong(13), s.optionalBlob(14), s.optionalLong(15))
                        }
                    }
                    check(capturedRows.size.toLong() == changes - ordinal)
                    for (captured in capturedRows) {
                        check(captured.captureOrdinal == ordinal.toLong() + 1)
                        val table = RuntimeHistoryTableV2.fromTag(captured.tableTag)
                        touchedTables += table
                        val before = if (captured.beforeRowId != null) readImage(table,captured.captureOrdinal,0) else null
                        val after = if (captured.afterRowId != null) readImage(table,captured.captureOrdinal,1) else null
                        var key: ByteArray? = null
                        try {
                        check(before?.rowId == captured.beforeRowId && after?.rowId == captured.afterRowId && captured.frameId == native.frameId.value)
                        requireCapturedKeys(captured,before,after)
                        val selectedKey = RuntimeHistoryRowCodecV2.key(after ?: checkNotNull(before)); key = selectedKey
                        val approvalImage = if (approvalIssuance != null && ordinal >= 2) approvalIssuance.images.getOrNull(ordinal - 2)
                            ?: error("Approval issuance image missing") else if (approvalRetirement != null)
                                approvalRetirement.images.getOrNull(ordinal) ?: error("Retirement image missing")
                            else if (serialPublication != null)
                                serialPublication.images.getOrNull(ordinal) ?: error("Serial requester image missing")
                            else if (approvedCommand != null && table.protectedTable != null)
                                approvedCommand.approvalUse.images.getOrNull(approvalUseImageAt++) ?: error("Unexpected protected approval mutation")
                            else null
                        if (approvalIssuance != null && ordinal < 2) {
                            val expected = approvalIssuance.throttle.changed()[ordinal]
                            val expectedKey = runtimeThrottleKey(expected.key)
                            try { check(table == RuntimeHistoryTableV2.THROTTLE && captured.mutationKind == RuntimeHistoryMutationKindV2.UPDATE.tag &&
                                expectedKey.contentEquals(selectedKey) && before != null && after != null &&
                                RuntimeHistoryRowViewV2(after).number("revision") == expected.revision.value) }
                            finally { expectedKey.fill(0) }
                        }
                        approvalImage?.let { expected ->
                            val expectedKey = expected.key(coordinates.scope)
                            try {
                                check(table == expected.table && captured.mutationKind == expected.mutation.tag && expectedKey.contentEquals(selectedKey) &&
                                    after != null && (before == null) == (expected.mutation == RuntimeHistoryMutationKindV2.INSERT))
                                val row = RuntimeHistoryRowViewV2(after)
                                check(row.number("revision") == expected.revision.value && row.number("schemaVersion") == 1L &&
                                    row.number("formatVersion") == 1L && row.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM &&
                                    row.text("keyId") == coordinates.storageKeyId.value)
                                if (before != null) check(RuntimeHistoryRowViewV2(before).number("revision") == 0L)
                            } finally { expectedKey.fill(0) }
                        }
                        employeePolicyUpdate?.images?.get(ordinal)?.let { expected ->
                            val expectedKey = expected.key(coordinates.scope)
                            try {
                                check(table == expected.table && captured.mutationKind == expected.mutation.tag &&
                                    expectedKey.contentEquals(selectedKey) && after != null &&
                                    (before == null) == (expected.mutation == RuntimeHistoryMutationKindV2.INSERT))
                                val row = RuntimeHistoryRowViewV2(after)
                                check(row.number("revision") == expected.revision.value && row.number("schemaVersion") == 1L &&
                                    row.number("formatVersion") == 1L && row.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM &&
                                    row.text("keyId") == coordinates.storageKeyId.value)
                            } finally { expectedKey.fill(0) }
                        }
                        (authentication?.images ?: sessionRevocation?.images ?: administrationCancellation?.images ?: employeeCreationCancellation?.images)?.get(ordinal)?.let { expected ->
                            val expectedKey = expected.key(coordinates.scope)
                            try { check(table == expected.table && captured.mutationKind == expected.mutation.tag &&
                                expectedKey.contentEquals(selectedKey) && after != null &&
                                (before == null) == (expected.mutation == RuntimeHistoryMutationKindV2.INSERT)) }
                            finally { expectedKey.fill(0) }
                        }
                        deviceRevocation?.let { evidence ->
                            val expected = evidence.images[ordinal]
                            val expectedKey = expected.key(coordinates.scope)
                            try {
                                check(table == expected.table && captured.mutationKind == expected.mutation.tag &&
                                    expectedKey.contentEquals(selectedKey) && after != null &&
                                    (before == null) == (expected.mutation == RuntimeHistoryMutationKindV2.INSERT))
                                val row = RuntimeHistoryRowViewV2(checkNotNull(after))
                                check(row.number("revision") == expected.revision.value && row.number("schemaVersion") == 1L &&
                                    row.number("formatVersion") == 1L && row.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM &&
                                    row.text("keyId") == coordinates.storageKeyId.value)
                                if (before != null) {
                                    val revision = if (table == RuntimeHistoryTableV2.ADMISSION) evidence.command.expectedRevision
                                        else evidence.accounts.single { it.actorId == expected.recordId }.accountRevision
                                    check(RuntimeHistoryRowViewV2(before).number("revision") == revision.value)
                                }
                            } finally { expectedKey.fill(0) }
                        }
                        additionalDeviceRevocation?.let { evidence ->
                            val expected = evidence.images[ordinal]
                            val expectedKey = expected.key(coordinates.scope)
                            try {
                                check(table == expected.table && captured.mutationKind == expected.mutation.tag &&
                                    expectedKey.contentEquals(selectedKey) && after != null &&
                                    (before == null) == (expected.mutation == RuntimeHistoryMutationKindV2.INSERT))
                                val row = RuntimeHistoryRowViewV2(checkNotNull(after))
                                check(row.number("revision") == expected.revision.value && row.number("schemaVersion") == 1L &&
                                    row.number("formatVersion") == 1L && row.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM &&
                                    row.text("keyId") == coordinates.storageKeyId.value)
                                if (before != null) {
                                    val revision = if (table == RuntimeHistoryTableV2.ADMISSION) evidence.command.expectedRevision
                                        else evidence.accounts.single { it.actorId == expected.recordId }.accountRevision
                                    check(RuntimeHistoryRowViewV2(before).number("revision") == revision.value)
                                }
                            } finally { expectedKey.fill(0) }
                        }
                        creation?.images?.get(ordinal)?.let { expected ->
                            val expectedKey = expected.key(coordinates.scope)
                            try {
                                check(table == expected.table && captured.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
                                    expectedKey.contentEquals(selectedKey) && before == null && after != null && captured.beforeRowId == null)
                                val row = RuntimeHistoryRowViewV2(checkNotNull(after))
                                check(row.number("revision") == 0L && row.number("schemaVersion") == 1L && row.number("formatVersion") == 1L &&
                                    row.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM && row.text("keyId") == coordinates.storageKeyId.value)
                            } finally { expectedKey.fill(0) }
                        }
                        employeeProvisioning?.images?.get(ordinal)?.let { expected ->
                            val expectedKey = expected.runtimeKey(coordinates.scope)
                            try {
                                check(table.protectedTable == expected.table && captured.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
                                    expectedKey.contentEquals(selectedKey) && before == null && after != null && captured.beforeRowId == null)
                                val row = RuntimeHistoryRowViewV2(checkNotNull(after))
                                check(row.number("revision") == 0L && row.number("schemaVersion") == 1L && row.number("formatVersion") == 1L &&
                                    row.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM && row.text("keyId") == coordinates.storageKeyId.value)
                            } finally { expectedKey.fill(0) }
                        }
                        deviceAdmission?.images?.get(ordinal)?.let { expected ->
                            val expectedKey = expected.runtimeDeviceAdmissionKey(coordinates.scope)
                            try {
                                when (val proof = checkNotNull(deviceAdmission)) {
                                    is LocalDeviceAdmissionEffectEvidence -> {
                                        check(table.protectedTable == expected.table && captured.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
                                            expectedKey.contentEquals(selectedKey) && before == null && after != null && captured.beforeRowId == null)
                                        check(RuntimeHistoryRowViewV2(checkNotNull(after)).number("revision") == 0L)
                                    }
                                    is LocalDeviceReadmissionEffectEvidenceV1 -> {
                                        check(table.protectedTable == expected.table && expectedKey.contentEquals(selectedKey) && after != null)
                                        when (expected.mutation) {
                                            LocalDeviceReadmissionMutationV1.INSERT -> check(expected.revision == Revision(0) &&
                                                captured.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag && before == null && captured.beforeRowId == null)
                                            LocalDeviceReadmissionMutationV1.UPDATE -> {
                                                val input = proof.readmission
                                                check(input.mode == LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL &&
                                                    expected.table == ProtectedLocalTable.ADMISSION && expected.revision == input.admission.revision &&
                                                    captured.mutationKind == RuntimeHistoryMutationKindV2.UPDATE.tag && before != null &&
                                                    captured.beforeRowId == before.rowId && before.rowId == checkNotNull(after).rowId)
                                                val prior = RuntimeHistoryRowViewV2(checkNotNull(before))
                                                check(prior.number("revision") == input.retiredAdmission.revision.value &&
                                                    prior.number("schemaVersion") == 1L && prior.number("formatVersion") == 1L &&
                                                    prior.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM &&
                                                    prior.text("keyId") == coordinates.storageKeyId.value)
                                                val declaredBefore = ProtectedLocalSecurityCodec.encodeAdmission(input.retiredAdmission)
                                                try { check(expected.beforeDigest == sha256(declaredBefore)) } finally { declaredBefore.fill(0) }
                                            }
                                        }
                                        check(RuntimeHistoryRowViewV2(checkNotNull(after)).number("revision") == expected.revision.value)
                                    }
                                }
                                val row = RuntimeHistoryRowViewV2(checkNotNull(after))
                                check(row.number("schemaVersion") == 1L && row.number("formatVersion") == 1L &&
                                    row.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM && row.text("keyId") == coordinates.storageKeyId.value)
                            } finally { expectedKey.fill(0) }
                        }
                        employeePolicyActivation?.images?.get(ordinal)?.let { expected ->
                            val expectedKey = expected.runtimePolicyKey(coordinates.scope)
                            try {
                                val insert = expected.table == ProtectedLocalTable.AUTH_EVENT
                                check(table.protectedTable == expected.table &&
                                    captured.mutationKind == (if (insert) RuntimeHistoryMutationKindV2.INSERT.tag else RuntimeHistoryMutationKindV2.UPDATE.tag) &&
                                    expectedKey.contentEquals(selectedKey) && after != null && (before == null) == insert)
                                val row = RuntimeHistoryRowViewV2(checkNotNull(after))
                                check(row.number("revision") == expected.revision.value && row.number("schemaVersion") == 1L &&
                                    row.number("formatVersion") == 1L && row.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM &&
                                    row.text("keyId") == coordinates.storageKeyId.value)
                                if (!insert) check(RuntimeHistoryRowViewV2(checkNotNull(before)).number("revision") == expected.revision.value - 1L)
                            } finally { expectedKey.fill(0) }
                        }
                        if (throttleOnly) {
                            val expectedKey = runtimeThrottleKey(throttleChanges[ordinal].key)
                            try { throttleOnly = table == RuntimeHistoryTableV2.THROTTLE &&
                                captured.mutationKind == RuntimeHistoryMutationKindV2.UPDATE.tag && expectedKey.contentEquals(selectedKey) }
                            finally { expectedKey.fill(0) }
                        }
                        before?.let { row -> val actual = RuntimeHistoryRowCodecV2.key(row); try { check(actual.contentEquals(selectedKey)) } finally { actual.fill(0) } }
                        val prior = readTip(table, selectedKey)
                        approvalImage?.let { expected ->
                            if (expected.mutation == RuntimeHistoryMutationKindV2.INSERT) check(prior == null)
                            else check(prior?.version == 1L)
                        }
                        val admissionUpdate = deviceAdmission?.images?.get(ordinal)?.takeIf {
                            it.mutation == LocalDeviceReadmissionMutationV1.UPDATE
                        }
                        if (employeeProvisioning != null || (deviceAdmission != null && admissionUpdate == null) || administrationCancellation != null || employeeCreationCancellation != null ||
                            (deviceRevocation != null || additionalDeviceRevocation != null || employeePolicyActivation != null) &&
                            table == RuntimeHistoryTableV2.AUTH_EVENT)
                            check(prior == null) // Never resurrect an old actor/event/throttle lineage.
                        admissionUpdate?.let { expected ->
                            check(table == RuntimeHistoryTableV2.ADMISSION && prior?.version == expected.revision.value &&
                                (deviceAdmission as? LocalDeviceReadmissionEffectEvidenceV1)?.readmission?.mode == LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL)
                        }
                        if (additionalDeviceRevocation != null && table == RuntimeHistoryTableV2.ADMISSION)
                            check(prior?.version == additionalDeviceRevocation.command.expectedRevision.value + 1L)
                        employeePolicyActivation?.images?.get(ordinal)?.let { expected ->
                            if (expected.table != ProtectedLocalTable.AUTH_EVENT) check(prior?.version == expected.revision.value)
                        }
                        val beforeDigest = before?.let(RuntimeHistoryRowCodecV2::rowDigest)
                        val afterDigest = after?.let(RuntimeHistoryRowCodecV2::rowDigest)
                        if (before != null) check(prior != null && prior.tombstone == 0 && prior.targetRowId == before.rowId && prior.rowDigest == beforeDigest?.value)
                        else check(prior == null || prior.tombstone == 1)
                        if (before != null && (table == RuntimeHistoryTableV2.AGGREGATE || table == RuntimeHistoryTableV2.CLAIM)) {
                            permanence?.requireCapturedRewrite(before)
                        }
                        checkpoint.capture(selectedKey, before, after, beforeDigest, afterDigest)
                        // Inspect EVERY actual captured EVENT change, including BEFORE-only
                        // deletion or a kind-changing image. No other writer can silently stale
                        // the complete membership cut; fresh immutable inserts require no prior.
                        if (RuntimeRetailCustomerReceiptCapture.isEventChange(table, before, after))
                            check(receiptCapture != null) { "Receipt EVENT writer unavailable" }
                        receiptCapture?.capture(table, captured.mutationKind, before, after, prior != null)
                        stockChanges.capture(table, captured.mutationKind, before, after)
                        val image = if (after != null && !table.immutable) RuntimeHistoryRowCodecV2.encode(after) else null
                        val version = RuntimeHistoryRowVersionRowV2(next,ordinal,table.tag,selectedKey.copyOf(),(prior?.version ?: 0L)+1,
                            prior?.sequence,prior?.ordinal,prior?.version,captured.mutationKind,before?.rowId,beforeDigest?.value,
                            after?.rowId,afterDigest?.value,when { after == null -> 3; table.immutable -> 2; else -> 1 },
                            if (image != null) imageBytes else null,image?.size)
                        versionsToInsert += version
                        try {
                            checkpoint.recordVersion(version)
                            checkpoint.recordTip(table, selectedKey, prior, version, after, afterDigest)
                            image?.let { payload.append(it); imageBytes = historyAddV2(imageBytes,it.size.toLong(),RuntimeHistoryProfileV2.MAX_EVENT_BYTES) }
                        }
                        finally { image?.fill(0) }
                        val tombstone = if (after == null) 1 else 0
                        if (prior != null) {
                            execute(
                                "UPDATE runtime_history_row_tip_v2 SET version=?,sequence=?,ordinal=?,tombstone=?,targetRowId=?,rowDigest=? WHERE tableTag=? AND `key`=?",
                                listOf(version.version, next, ordinal, tombstone, after?.rowId, afterDigest?.value, table.tag, selectedKey),
                            )
                        } else {
                            execute(
                                "INSERT INTO runtime_history_row_tip_v2 VALUES(?,?,?,?,?,?,?,?)",
                                listOf(table.tag, selectedKey, version.version, next, ordinal, tombstone, after?.rowId, afterDigest?.value),
                            )
                        }
                    } finally { key?.fill(0); before?.clear(); after?.clear(); clearCapture(captured) }
                    ordinal++
                    }
                    if (versionsToInsert.isNotEmpty()) {
                        connection.usePrepared("INSERT INTO runtime_history_row_version_v2 VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)") { stmt ->
                            for (version in versionsToInsert) {
                                try {
                                    stmt.bindLong(1, version.sequence)
                                    stmt.bindLong(2, version.ordinal.toLong())
                                    stmt.bindLong(3, version.tableTag.toLong())
                                    stmt.bindBlob(4, version.key)
                                    stmt.bindLong(5, version.version)
                                    stmt.bindHistory(6, version.previousSequence)
                                    stmt.bindHistory(7, version.previousOrdinal)
                                    stmt.bindHistory(8, version.previousVersion)
                                    stmt.bindLong(9, version.mutationKind.toLong())
                                    stmt.bindHistory(10, version.beforeRowId)
                                    stmt.bindHistory(11, version.beforeDigest)
                                    stmt.bindHistory(12, version.afterRowId)
                                    stmt.bindHistory(13, version.afterDigest)
                                    stmt.bindLong(14, version.afterKind.toLong())
                                    stmt.bindHistory(15, version.imageOffset)
                                    stmt.bindHistory(16, version.imageBytes)
                                    check(!stmt.step())
                                } finally { stmt.reset(); stmt.clearBindings() }
                            }
                        }
                    }
                } finally {
                    for (row in capturedRows) clearCapture(row)
                    for (version in versionsToInsert) version.key.fill(0)
                }
            }
            persistCapturedRows()
            stockChanges.requireComplete()
            if (approvedCommand != null) check(approvalUseImageAt == approvedCommand.approvalUse.images.size)
            receiptCapture?.complete(branch)?.let { delta ->
                val parentRoot = RuntimeHistoryStateValues.requireRoot(checkNotNull(parentCheckpoint))
                owner.requireRetailCustomerReceiptMembershipDelta(this, delta, parentRoot, stateNodes)
                checkpoint.recordReceiptMembership(delta)
                receiptMembershipDelta = delta
            }
            suspend fun persistPreparedChild() {
                val dependencies = if (creation != null) RuntimeDelegatedEmployeeCreationWireV1.dependencies(creation)
                    else if (employeeProvisioning != null) localEmployeeEnrollmentDependenciesV1(employeeProvisioning)
                    else if (employeePolicyActivation != null) localEmployeePolicyActivationDependenciesV1(employeePolicyActivation)
                    else if (deviceAdmission != null) localNativeDeviceAdmissionDependencies(deviceAdmission)
                    else if (sessionRevocation != null) sessionRevocation.dependencies()
                    else if (employeePolicyUpdate != null) RuntimeEmployeePolicyUpdateEvidenceCodec.dependencies(employeePolicyUpdate)
                    else if (employeeCreationCancellation != null) RuntimeEmployeeCreationCancellationWireV1.dependencies(employeeCreationCancellation)
                    else if (administrationCancellation != null) RuntimeAdministrationCancellationEvidenceCodec.dependencies(administrationCancellation)
                    else if (deviceRevocation != null) RuntimeDeviceRevocationEvidenceCodec.dependencies(deviceRevocation)
                    else if (additionalDeviceRevocation != null) RuntimeAdditionalDeviceRevocationCodec.dependencies(additionalDeviceRevocation)
                    else if (authentication != null) RuntimeAuthenticationEvidenceCodec.dependencies(authentication)
                    else if (approvalIssuance != null) RuntimeActionApprovalEvidenceCodec.dependencies(approvalIssuance)
                    else if (approvalRetirement != null) RuntimeActionApprovalRetirementEvidenceCodec.dependencies(approvalRetirement)
                    else if (serialPublication != null) RuntimeSerialPublicationRequestEvidenceCodec.dependencies(serialPublication)
                    else if (throttleOnly) RuntimeThrottleEvidenceCodec.dependencies(checkNotNull(throttle))
                    else if (purpose == RuntimeWritePurposeV2.COMMAND_APPLY && approvedCommand == null && definitionBytes == null &&
                        commandAuthorization?.let { CommandKey(it.commandName, it.commandVersion) == NativeOriginalDomain.RETAIL_REFUND_V3.command } == true)
                        frameRetailRefundDependencies()
                    else definitionBytes?.copyOf() ?: frame(dependencyRows)
                val facts = if (creation != null) RuntimeDelegatedEmployeeCreationWireV1.encode(creation)
                    else if (employeeProvisioning != null) employeeProvisioning.copyWireBytes()
                    else if (employeePolicyActivation != null) employeePolicyActivation.copyWireBytes()
                    else if (deviceAdmission != null) deviceAdmission.copyWireBytes()
                    else if (sessionRevocation != null) sessionRevocation.encode()
                    else if (employeePolicyUpdate != null) RuntimeEmployeePolicyUpdateEvidenceCodec.encode(employeePolicyUpdate)
                    else if (employeeCreationCancellation != null) RuntimeEmployeeCreationCancellationWireV1.encode(employeeCreationCancellation)
                    else if (administrationCancellation != null) RuntimeAdministrationCancellationEvidenceCodec.encode(administrationCancellation)
                    else if (deviceRevocation != null) RuntimeDeviceRevocationEvidenceCodec.encode(deviceRevocation)
                    else if (additionalDeviceRevocation != null) RuntimeAdditionalDeviceRevocationCodec.encode(additionalDeviceRevocation)
                    else if (authentication != null) RuntimeAuthenticationEvidenceCodec.encode(authentication)
                    else if (approvalIssuance != null) RuntimeActionApprovalEvidenceCodec.encode(approvalIssuance)
                    else if (approvalRetirement != null) RuntimeActionApprovalRetirementEvidenceCodec.encode(approvalRetirement)
                    else if (serialPublication != null) RuntimeSerialPublicationRequestEvidenceCodec.encode(serialPublication)
                    else if (masterLifecycle != null) RuntimeMasterLifecycleEvidenceCodec.encode(masterLifecycle)
                    else if (throttleOnly) RuntimeThrottleEvidenceCodec.encode(checkNotNull(throttle))
                    else if (approvedCommand != null) RuntimeActionApprovalEvidenceCodec.encode(approvedCommand)
                    else if (commandAuthorization != null) RuntimeCommandAuthorizationEvidenceCodec.encode(commandAuthorization)
                    else if (nativeOriginal != null) RuntimeNativeOriginalImportEvidenceCodec.encode(nativeOriginal)
                    else factBytes?.copyOf() ?: frame(listOf("ukkera.runtime-history/owned-decision/v1",purpose.tag.toString(),
                    requestId.value,actorId?.value ?: "",native.original.recordDigest.value,changes.toString()).map(String::encodeToByteArray))
                try {
                    val originalIntent = NativeHistoryOriginalIntentV2(purpose.tag,requestId,requestDigest,operationId,actorId,
                        sha256(dependencies),sha256(facts),resources)
                    val intent = RuntimeHistoryCodecV2.originalIntentBytes(originalIntent)
                    try {
                        if (deviceRevocation != null || additionalDeviceRevocation != null)
                            historyCapacityV2(intent.size.toLong() + dependencies.size.toLong() + facts.size.toLong() <=
                                RuntimeHistoryProfileV2.MAX_CAPSULE_BYTES.toLong())
                        payload.append(intent); payload.append(dependencies); payload.append(facts); payload.finish()
                        val genesis = installationReceipt?.genesis ?: checkNotNull(parent).installationGenesisDigest
                        val attempt = checkNotNull(native.original.record.attempt)
                        val metadata = RuntimeHistoryEventHeaderV2(scopeKey,coordinates.storageInstanceId,
                            native.original.record.allocation.originalNativeBindingDigest,native.original.record.allocation.digest,
                            checkNotNull(native.original.record.definition).definitionDigest,attempt.facts.issuedAttemptId,
                            attempt.facts.attemptSequence,genesis,next,if (parent == null) 1 else 2,
                            parent?.historySequence ?: 0L,parent?.historyDigest ?: native.original.record.allocation.digest,native.frameId,coordinates.assignmentId,
                            purpose,branch.epoch,branch.sequence,PayloadDigest(branch.journalHash),RuntimeHistoryCodecV2.roleCommitment(branch),
                            RuntimeHistoryCodecV2.recoveryCommitment(branch),changes.toInt(),payload.chunks,imageBytes,intent.size,sha256(intent),
                            dependencies.size,sha256(dependencies),facts.size,sha256(facts))
                        if (purpose == RuntimeWritePurposeV2.COMMAND_APPLY || purpose == RuntimeWritePurposeV2.COMMAND_REJECT)
                            checkpoint.recordCommand(checkNotNull(operationId), metadata)
                        deadlineArchive?.let { planned ->
                            val staged = TimeSource.Monotonic.markNow()
                            checkpoint.recordNativeDeadlineArchive(planned.changes)
                            try {
                                reportRetainedOriginalReadProfile(planned.report +
                                    " outcome=${planned.outcome.name} stageUs=${staged.elapsedNow().inWholeMicroseconds}")
                            } catch (_: Throwable) { /* Qualification output cannot change native preparation. */ }
                        }
                        val nextCheckpoint = checkpoint.finish()
                        val header = metadata.copy(checkpoint = nextCheckpoint)
                        try {
                            if (retainedOriginalReadProfileEnabled()) {
                                val record = native.original.record
                                reportRetainedOriginalReadProfile(
                                    "POS_NATIVE_DECISION_COUNTS deadline=${record.finalDeadlineDecisions.size} " +
                                        "protected=${record.protectedFinalDecisions.size} publications=${record.businessPublicationObservations.size}")
                            }
                        } catch (_: Throwable) { /* Opt-in profiling cannot change native settlement. */ }
                        val stream = RuntimeHistoryEventStreamV2(header)
                        streamVersions(next, changes.toInt()) { row ->
                            try { stream.appendMutation(row) } finally { row.key.fill(0) }
                        }
                        streamChunks(next, payload.chunks) { chunk ->
                            try { stream.appendChunk(chunk) } finally { chunk.bytes.fill(0) }
                        }
                        val commitment = stream.finish()
                        val headerBytes = RuntimeHistoryCodecV2.encodeHeader(header.copy(bodyDigest = commitment.bodyDigest))
                        val ordinaryCommitEvidence = try {
                            val evidence = if (commandAuthorization != null && approvedCommand == null &&
                                originalInvocation == null && finalDeadline == null && businessPublications == null &&
                                purpose == RuntimeWritePurposeV2.COMMAND_APPLY && actorId == coordinates.firstActorId &&
                                commandAuthorization.authorization.deviceId == coordinates.deviceId &&
                                CommandKey(commandAuthorization.commandName, commandAuthorization.commandVersion) == StockStreamingCommandsV2.COLLECTION &&
                                // Normal Begin may retain the same physical witness, but its
                                // settlement requires the independently audited pending child.
                                supportsPendingOrderPermission(commandAuthorization.requirement.value().permission,
                                    reservation = true))
                                stageOrdinaryCommitEvidence(next, changes.toInt(), payload.chunks, sha256(headerBytes)) else null
                            execute("INSERT INTO runtime_history_event_v2 VALUES(?,?,?,?,?,?,?,?,?,?,?)",listOf(next,native.frameId.value,
                                header.parentKind,header.parentSequence,header.parentDigest.value,commitment.digest.value,changes.toInt(),payload.chunks,
                                header.payloadBytes(),commitment.encodedBytes,headerBytes))
                            evidence
                        } finally { headerBytes.fill(0) }
                        val child = NativeHistoryRecordedHeadV2(next,commitment.digest,genesis,branch.epoch,branch.sequence,PayloadDigest(branch.journalHash),
                            header.roleCommitment,header.recoveryCommitment)
                        if (parent != null) execute("DELETE FROM runtime_history_head_v2 WHERE singleton=1")
                        execute("INSERT INTO runtime_history_head_v2 VALUES(1,?,?,?,?,?,?,?,?,?,?,?,?)",listOf(scopeKey,RuntimeHistoryProfileV2.PROFILE,
                            coordinates.storageInstanceId.value,header.bindingDigest.value,genesis.value,next,commitment.digest.value,branch.epoch,
                            branch.sequence,branch.journalHash,header.roleCommitment.value,header.recoveryCommitment.value))
                        // Close the SQL capture completely before native preparation. A later application
                        // write is rejected by the fixed installed guard, even if somebody catches it.
                        execute("DELETE FROM runtime_history_capture_v2")
                        for (table in touchedTables) execute("DELETE FROM temp.`__rh_image_${table.tag}`")
                        execute("DELETE FROM runtime_history_write_frame_v2")
                        val first = installationReceipt?.let { receipt -> SelfOwnedInstallationChild(receipt, LocalInstallationCompletedChildFactsV2(
                            native.original.record.allocation.digest,header.definitionDigest,requestId,header.installationAttemptId,
                            header.installationAttemptSequence,genesis,receipt.digest,commitment.digest,Revision(branch.epoch))) }
                        // A preparation-only approval has no business original. Native publication
                        // observation proofs belong solely to the real terminal command lanes 2/3.
                        val terminalPublications = businessPublications.takeIf {
                            purpose in setOf(RuntimeWritePurposeV2.COMMAND_APPLY, RuntimeWritePurposeV2.COMMAND_REJECT) && operationId != null
                        }
                        if (serialPublication != null) {
                            owner.prepareNativeSerialChild(this, child, serialPublication.capsule(), checkNotNull(serialPublicationOrigin),
                                serialPublication.protectedFinalDeclaration())
                        } else owner.prepareNativeChild(this,child,originalIntent,first,finalDeadline,
                            creation?.protectedFinalDeclaration() ?: sessionRevocation?.protectedFinalDeclaration() ?:
                                employeePolicyUpdate?.protectedFinalDeclaration() ?:
                                administrationCancellation?.protectedFinalDeclaration() ?: employeeCreationCancellation?.protectedFinalDeclaration() ?:
                                deviceRevocation?.protectedFinalDeclaration() ?: additionalDeviceRevocation?.protectedFinalDeclaration() ?:
                                approvalIssuance?.protectedFinalDeclaration() ?:
                                approvalRetirement?.protectedFinalDeclaration() ?:
                                approvedCommand?.approvalUse?.protectedFinalDeclaration(checkNotNull(commandAuthorization)), terminalPublications,
                            if (terminalPublications != null) dependencies else null, ordinaryCommitEvidence)
                        receiptMembershipChild = child // Only after actual native preparation returned.
                        receiptMembershipCheckpointRoot = RuntimeHistoryStateValues.requireRoot(nextCheckpoint)
                        if (creation != null) employeeCreationPreparedIntentDigest = header.intentDigest
                        if (employeeCreationCancellation != null) employeeCreationCancellationPreparedIntentDigest = header.intentDigest
                        if (employeeProvisioning != null) checkNotNull(employeeProvisioningNative)
                            .retainOriginalPreparedEffect(originalIntent, employeeProvisioning)
                        if (employeePolicyActivation != null) checkNotNull(employeePolicyActivationNative)
                            .retainOriginalPreparedEffect(originalIntent, employeePolicyActivation)
                        when (deviceAdmission) {
                            is LocalDeviceAdmissionEffectEvidence -> checkNotNull(deviceAdmissionNative)
                                .retainOriginalPreparedEffect(originalIntent, deviceAdmission)
                            is LocalDeviceReadmissionEffectEvidenceV1 -> checkNotNull(deviceAdmissionNative)
                                .retainOriginalPreparedReadmissionEffect(originalIntent, deviceAdmission)
                            null -> Unit
                        }
                    } finally { intent.fill(0) }
                } finally { dependencies.fill(0); facts.fill(0) }
            }
            persistPreparedChild()
        } finally { receiptCapture?.clear(); payload.clear() }
        phase = Phase.PREPARED
    }
    private fun finishNow() {
        check(phase == Phase.PREPARED); coroutineContext.ensureActive()
        if (originalInvocation?.denied == true) throw PhysicalRecordingFinalDenied()
        owner.finishNativeNow(this); phase = Phase.FINISHED
    }
    internal fun requireNormalOuterBody() { check(phase == Phase.FINISHED) }
    /** Called only by the original owner, after the native OUTER settlement returned and
     * before this frame closes. A calculated DATA receipt cannot prove COMMIT or a child. */
    internal fun requireEmployeeCreationSettlement(settlement: SelfOwnedNativeRoomSettlement,
        receipt: LocalEmployeeCreationReceiptV1) {
        val evidence = checkNotNull(employeeCreationEvidence)
        requireCreationOriginalSettlement(settlement, receipt, evidence.original(),
            checkNotNull(employeeCreationPreparedIntentDigest), evidence.protectedFinalDeclaration())
    }

    internal fun requireEmployeeCreationCancellationSettlement(settlement: SelfOwnedNativeRoomSettlement,
        receipt: LocalEmployeeCreationReceiptV1) {
        val evidence = checkNotNull(employeeCreationCancellationEvidence)
        requireCreationOriginalSettlement(settlement, receipt, evidence.original(),
            checkNotNull(employeeCreationCancellationPreparedIntentDigest), evidence.protectedFinalDeclaration())
    }

    /** The actual owner supplies this SAME frame's OUTER settlement before it closes.
     * A receipt, a callback return or an apparently matching current row is insufficient. */
    private fun requireCreationOriginalSettlement(settlement: SelfOwnedNativeRoomSettlement,
        receipt: LocalEmployeeCreationReceiptV1, original: LocalDelegatedEmployeeCreationV1,
        expectedIntentDigest: PayloadDigest, expectedDeclaration: NativeHistoryProtectedFinalDeclaration) {
        requireNormalOuterBody()
        check(receipt == LocalEmployeeCreationReceiptV1(original.scope, original.requestId, original.operatorId,
            original.actorId, original.contentDigest))
        val child = checkNotNull(receiptMembershipChild)
        val parent = checkNotNull(native.original.record.parent)
        val settled = settlement.original
        check(employeeCreationCapture == null && employeeCreationCancellationCapture == null && purpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION &&
            settlement.disposition == SelfOwnedNativeSqlDisposition.COMMITTED &&
            settled.lifetimeId == native.original.lifetimeId && settled.record.pending == null &&
            settled.record.allocation.digest == native.original.record.allocation.digest &&
            settled.record.parent == child && child.historySequence == parent.historySequence + 1 &&
            child.installationGenesisDigest == parent.installationGenesisDigest && child.commandEpoch == parent.commandEpoch &&
            child.commandSequence == parent.commandSequence && child.commandDigest == parent.commandDigest &&
            child.roleCommitment == parent.roleCommitment && child.recoveryCommitment == parent.recoveryCommitment)
        val decision = checkNotNull(settled.record.protectedFinalDecisions.singleOrNull {
            it.child.historySequence == child.historySequence
        })
        check(decision.scope == coordinates.scope && decision.originalAllocationDigest == settled.record.allocation.digest &&
            decision.child == child && decision.originalIntentDigest == expectedIntentDigest &&
            decision.declaration == expectedDeclaration)
    }

    /** Only the owner invokes this after real native COMMITTED plus normal outer return.
     * A copied parent, unfinished frame or mismatched settled child returns unavailable. */
    internal fun retailCustomerReceiptMembershipCommit(settled: OriginalNativeHistorySnapshot): RuntimeRetailCustomerReceiptMembershipCommit? {
        val child = receiptMembershipChild
        if (phase != Phase.FINISHED || settled.record.pending != null ||
            settled.lifetimeId != native.original.lifetimeId ||
            settled.record.allocation.digest != native.original.record.allocation.digest ||
            settled.record.parent != (child ?: native.original.record.parent)) return null
        val installation = installationReceipt
        if (installation != null) {
            val first = settled.record.firstChild ?: return null
            if (purpose != RuntimeWritePurposeV2.ORIGINAL_INSTALLATION || native.original.record.parent != null ||
                child == null || child.historySequence != 1L || child.commandSequence != 0L ||
                settled.record.attempt?.phase != NativeHistoryAttemptPhaseV2.COMPLETED ||
                settled.record.receipt?.digest != installation.digest || first.receiptDigest != installation.digest ||
                first.originalAllocationDigest != native.original.record.allocation.digest ||
                first.definitionDigest != native.original.record.definition?.definitionDigest ||
                first.originalRequestId != requestId || first.historyDigest != child.historyDigest ||
                first.installationGenesisDigest != child.installationGenesisDigest ||
                first.commandEpoch.value != child.commandEpoch || receiptMembershipDelta != null) return null
        }
        if (receiptMembershipDelta != null && child == null) return null
        val settledRoot = receiptMembershipCheckpointRoot
        if ((child != null) != (settledRoot != null)) return null
        return RuntimeRetailCustomerReceiptMembershipCommit(installation, receiptMembershipDelta, settledRoot)
    }
    internal fun close() {
        phase = Phase.CLOSED; dependencyRows.forEach { it.fill(0) }; dependencyRows.clear()
        clearClosedSourceReadCaches()
        checkpointPointNodes.clearFrameCache()
        pointBranchProofs.clear()
        // All actual DATA IO has returned under the owner loan before this synchronous close.
        // Do not retain a grown selection container on a closed frame.
        val selections = receiptMembershipSelections; receiptMembershipSelections = null
        if (selections != null) while (selections.isNotEmpty()) selections.removeAt(selections.lastIndex).close()
        definitionBytes?.fill(0); definitionBytes=null; factBytes?.fill(0); factBytes=null
        view=null; writerActor=null; securityTransaction=null
        businessPublications=null
        authenticatedParentCheckpoint=null
        receiptMembershipDelta=null; receiptMembershipChild=null; receiptMembershipCheckpointRoot=null
        throttleEvidence=null
        authenticationCapture?.images?.clear(); authenticationCapture=null; authenticationEvidence=null
        commandAuthorizationCapture=null
        approvalAttemptCompletion=false
        approvalIssuanceCapture?.images?.clear(); approvalIssuanceCapture=null; approvalIssuanceEvidence=null
        approvalRetirementCapture?.images?.clear(); approvalRetirementCapture=null; approvalRetirementEvidence=null
        serialPublicationCapture?.images?.clear(); serialPublicationCapture=null; serialPublicationEvidence=null; serialPublicationOrigin=null
        approvalUseCapture?.images?.clear(); approvalUseCapture=null
        sessionRevocationCapture?.images?.clear(); sessionRevocationCapture=null; sessionRevocationEvidence=null
        employeePolicyUpdateCapture?.images?.clear(); employeePolicyUpdateCapture=null; employeePolicyUpdateEvidence=null
        administrationCancellationCapture?.images?.clear(); administrationCancellationCapture=null; administrationCancellationEvidence=null
        employeeCreationCancellationCapture?.images?.clear(); employeeCreationCancellationCapture=null
        employeeCreationCancellationEvidence=null; employeeCreationCancellationPreparedIntentDigest=null
        deviceRevocationCapture?.images?.clear(); deviceRevocationCapture=null; deviceRevocationEvidence=null
        additionalDeviceRevocationCapture?.images?.clear(); additionalDeviceRevocationCapture=null; additionalDeviceRevocationEvidence=null
        employeeCreationCapture?.clear(); employeeCreationCapture=null; employeeCreationEvidence=null; employeeCreationPreparedIntentDigest=null
        employeeProvisioningCapture?.images?.clear(); employeeProvisioningCapture=null; employeeProvisioningEvidence=null; employeeProvisioningNative=null
        employeePolicyActivationCapture?.images?.clear(); employeePolicyActivationCapture=null; employeePolicyActivationEvidence=null; employeePolicyActivationNative=null
        deviceAdmissionCapture?.images?.clear(); deviceAdmissionCapture=null; deviceAdmissionEvidence=null; deviceAdmissionNative=null
        nativeOriginalCapture=null
        nativeOriginalSettlementCandidate=null
        zeroWritePrepared=false
        finalDeadline=null; finalDeadlineCaptured=false
    }
    private fun requireNoApprovalRetirement() { check(employeeCreationCapture == null && employeeCreationEvidence == null &&
        employeeCreationCancellationCapture == null && employeeCreationCancellationEvidence == null &&
        approvalRetirementCapture == null && approvalRetirementEvidence == null &&
        serialPublicationCapture == null && serialPublicationEvidence == null && serialPublicationOrigin == null) }
    private fun body() { check(phase == Phase.BODY); coroutineContext.ensureActive(); owner.requireFrame(this,connection) }
    private suspend fun scalar(sql: String): Long = connection.usePrepared(sql) { check(it.step()); it.getLong(0) }
    internal suspend fun execute(sql: String, values: List<Any?> = emptyList()) {
        check(closedSourceReadDepth == 0)
        clearClosedSourceReadCaches()
        checkpointPointNodes.clearFrameCache()
        connection.usePrepared(sql) { statement -> values.forEachIndexed { index,value -> statement.bindHistory(index+1,value) }; check(!statement.step()) }
    }
    /** When the actual capture table is empty, each owned image table must be empty.
     * Verify the entire set each time with one fixed query. */
    private suspend fun requireEmptyImages() { check(scalar(emptyImageCensusSql) == 0L) }

    /** The full per-table image inventory is checked, including tables with no captures.
     * Unique (ordinal,side) in the native-owned spool plus exact one-row reads below make
     * these counts a crosswalk, not a count-only completeness claim. */
    private suspend fun requireImageCensus() { check(scalar(invalidImageCensusSql) == 0L) }

    /** Evidence lookup remains bounded to an ordinary order's selected new physical rows.
     * Larger and non-single-after-image events use the existing recovery hold. */
    private suspend fun stageOrdinaryCommitEvidence(
        sequence: Long,
        mutationCount: Int,
        chunkCount: Int,
        headerDigest: PayloadDigest,
    ): NativeOrdinaryCommitEvidenceV2? {
        if (mutationCount !in 1..NativeHistoryWitnessedPendingChild.MAX_VERSIONS ||
            chunkCount !in 1..NativeHistoryWitnessedPendingChild.MAX_CHUNKS) return null

        val versions = ArrayList<PayloadDigest>(mutationCount)
        val chunks = ArrayList<PayloadDigest>(chunkCount)
        val afterRows = ArrayList<PayloadDigest>(mutationCount)
        val identified = mutableSetOf<Pair<Int, Long>>()
        for (ordinal in 0 until mutationCount) {
            val table = RuntimeHistoryTableV2.ROW_VERSION
            val row = readPhysicalRow(table, "rowid", " FROM main.${table.sqlName} WHERE sequence=? AND ordinal=?",
                listOf(sequence, ordinal))
            try {
                val decoded = RuntimeHistoryRowViewV2(row).version()
                try {
                    val id = decoded.afterRowId ?: return null
                    if (!identified.add(decoded.tableTag to id)) return null
                    afterRows += PayloadDigest(checkNotNull(decoded.afterDigest))
                    versions += RuntimeHistoryRowCodecV2.rowDigest(row)
                } finally { decoded.key.fill(0) }
            } finally { row.clear() }
        }
        for (ordinal in 0 until chunkCount) {
            val table = RuntimeHistoryTableV2.CHUNK
            val row = readPhysicalRow(table, "rowid", " FROM main.${table.sqlName} WHERE sequence=? AND ordinal=?",
                listOf(sequence, ordinal))
            try { chunks += RuntimeHistoryRowCodecV2.rowDigest(row) } finally { row.clear() }
        }
        return NativeOrdinaryCommitEvidenceV2(headerDigest, NativeOrdinaryCommitEvidenceV2.seal(versions, chunks, afterRows))
    }

    private suspend fun readImage(table: RuntimeHistoryTableV2, ordinal: Long, side: Int): NativeHistoryPhysicalRowV2 =
        readPhysicalRow(table, "`${NativeHistoryOwnedSqlV2.IMAGE_ROW_ID_COLUMN}`",
            " FROM temp.`__rh_image_${table.tag}` WHERE `${NativeHistoryOwnedSqlV2.IMAGE_ORDINAL_COLUMN}`=? AND `${NativeHistoryOwnedSqlV2.IMAGE_SIDE_COLUMN}`=?", listOf(ordinal, side))
    private suspend fun readRetirementRow(retirementId: DomainId): NativeHistoryPhysicalRowV2 =
        readPhysicalRow(RuntimeHistoryTableV2.AUTH_EVENT, "rowid", " FROM protected_local_auth_event WHERE scope=? AND eventId=?",
            listOf(scopeKey, retirementId.value))
    /** Private source-fixed selections share the exact native column/type/size preflight. */
    private suspend fun readPhysicalRow(table: RuntimeHistoryTableV2, rowIdColumn: String, suffix: String, values: List<Any?>): NativeHistoryPhysicalRowV2 {
        boundedPhysicalRowSelections[table]?.let { selection ->
            return readBoundedPhysicalRow(table, "SELECT $rowIdColumn,$selection$suffix", values)
        }
        val columns=historyColumnsV2(table)
        // No TEXT/BLOB getter is invoked until the complete row's scalar lengths and types
        // pass the source-fixed cell/row capacities. SQLite NULL is storage type5, wire tag0.
        val metadata=connection.usePrepared("SELECT $rowIdColumn,"+columns.joinToString(",") {
            "typeof(`${it.name}`),length(CAST(`${it.name}` AS BLOB)),CASE WHEN typeof(`${it.name}`)='integer' THEN `${it.name}` ELSE NULL END"
        }+suffix) { statement ->
            values.forEachIndexed { index, value -> statement.bindHistory(index + 1, value) }; check(statement.step())
            check(statement.getColumnType(0)==1)
            val rid=statement.getLong(0)
            var total=0L
            val cells=columns.mapIndexed { index,column ->
                val at=1+index*3
                check(statement.getColumnType(at)==3)
                val type=when(statement.getText(at)) {
                    "null" -> RuntimeSqliteTypeV2.NULL; "integer" -> RuntimeSqliteTypeV2.INTEGER
                    "text" -> RuntimeSqliteTypeV2.TEXT; "blob" -> RuntimeSqliteTypeV2.BLOB
                    else -> error("Unexpected original image storage class")
                }
                when(type) {
                    RuntimeSqliteTypeV2.NULL -> {
                        check(column.nullable && statement.isNull(at+1) && statement.isNull(at+2))
                        NativeHistoryCellMetadataV2(column.name,type,0)
                    }
                    RuntimeSqliteTypeV2.INTEGER -> {
                        check(column.type==type && statement.getColumnType(at+2)==1)
                        val value=statement.getLong(at+2); check(value in column.minimum..column.maximum)
                        NativeHistoryCellMetadataV2(column.name,type,0,value)
                    }
                    else -> {
                        check(column.type==type && statement.getColumnType(at+1)==1)
                        val bytes=statement.getLong(at+1)
                        check(bytes in column.minimum..column.maximum && bytes<=NativeHistoryPhysicalReadProfileV2.MAX_CELL_BYTES)
                        total=historyAddV2(total,bytes,NativeHistoryPhysicalReadProfileV2.MAX_ROW_BYTES)
                        NativeHistoryCellMetadataV2(column.name,type,bytes)
                    }
                }
            }
            check(!statement.step()); rid to cells
        }
        val cells=mutableListOf<NativeHistoryPhysicalCellV2>()
        try {
            connection.usePrepared("SELECT $rowIdColumn,"+columns.joinToString(",") { column ->
                val name="`${column.name}`"
                "typeof($name),"+if(column.type in setOf(RuntimeSqliteTypeV2.TEXT,RuntimeSqliteTypeV2.BLOB)) "CAST($name AS BLOB)" else name
            }+suffix) { statement ->
                values.forEachIndexed { index, value -> statement.bindHistory(index + 1, value) }; check(statement.step())
                check(statement.getColumnType(0)==1 && statement.getLong(0)==metadata.first)
                metadata.second.forEachIndexed { index,expected ->
                    val at=1+index*2; check(statement.getText(at)==expected.type.name.lowercase())
                    cells+=when(expected.type) {
                        RuntimeSqliteTypeV2.NULL -> { check(statement.isNull(at+1)); NativeHistoryPhysicalCellV2.Null }
                        RuntimeSqliteTypeV2.INTEGER -> {
                            check(statement.getColumnType(at+1)==1 && statement.getLong(at+1)==expected.integerValue)
                            NativeHistoryPhysicalCellV2.Integer(checkNotNull(expected.integerValue))
                        }
                        else -> {
                            check(statement.getColumnType(at+1)==4)
                            val bytes=statement.getBlob(at+1)
                            try {
                                check(bytes.size.toLong()==expected.byteCount)
                                if(expected.type==RuntimeSqliteTypeV2.TEXT) NativeHistoryPhysicalCellV2.Text(bytes)
                                else NativeHistoryPhysicalCellV2.Blob(bytes)
                            } finally { bytes.fill(0) }
                        }
                    }
                }
                check(!statement.step())
            }
            return NativeHistoryPhysicalRowV2(table,metadata.first,cells).also { cells.clear() }
        } finally { cells.forEach { cell -> when(cell) {
            is NativeHistoryPhysicalCellV2.Text -> cell.clear(); is NativeHistoryPhysicalCellV2.Blob -> cell.clear(); else -> Unit
        } } }
    }
    private fun requireCapturedKeys(capture: RuntimeHistoryCaptureRowV2,before: NativeHistoryPhysicalRowV2?,after: NativeHistoryPhysicalRowV2?) {
        capture.requireShape()
        for ((row,isAfter) in listOf(before to false,after to true)) {
            if(row==null) continue
            val columns=historyColumnsV2(row.table)
            for ((index,name) in row.table.keyColumns.withIndex()) {
                val cell=row.cells[columns.indexOfFirst { it.name==name }]
                val text=if(isAfter) when(index) { 0 -> capture.afterKey1; 1 -> capture.afterKey2Text; else -> capture.afterKey3Text }
                    else when(index) { 0 -> capture.beforeKey1; 1 -> capture.beforeKey2Text; else -> capture.beforeKey3Text }
                val integer=if(isAfter) when(index) { 1 -> capture.afterKey2Integer; 2 -> capture.afterKey3Integer; else -> null }
                    else when(index) { 1 -> capture.beforeKey2Integer; 2 -> capture.beforeKey3Integer; else -> null }
                when(cell) {
                    is NativeHistoryPhysicalCellV2.Text -> {
                        val bytes=cell.bytes()
                        try { check(integer==null && text!=null && bytes.contentEquals(text)) } finally { bytes.fill(0) }
                    }
                    is NativeHistoryPhysicalCellV2.Integer -> check(text==null && integer==cell.value)
                    else -> error("Original key storage class changed")
                }
            }
        }
    }
    private suspend fun readCapture(ordinal: Long): RuntimeHistoryCaptureRowV2 = connection.usePrepared(
        "SELECT * FROM runtime_history_capture_v2 WHERE captureOrdinal=?") { s ->
        s.bindLong(1,ordinal); check(s.step())
        RuntimeHistoryCaptureRowV2(s.getLong(0),s.getText(1),s.getLong(2).toInt(),s.getLong(3).toInt(),s.optionalLong(4),s.optionalLong(5),
            s.optionalBlob(6),s.optionalBlob(7),s.optionalLong(8),s.optionalBlob(9),s.optionalLong(10),s.optionalBlob(11),s.optionalBlob(12),
            s.optionalLong(13),s.optionalBlob(14),s.optionalLong(15)).also { check(!s.step()) }
    }
    private suspend fun readTip(table: RuntimeHistoryTableV2,key: ByteArray): RuntimeHistoryRowTipRowV2? = connection.usePrepared(
        "SELECT * FROM runtime_history_row_tip_v2 WHERE tableTag=? AND `key`=?") { s ->
        s.bindLong(1,table.tag.toLong()); s.bindBlob(2,key)
        if (!s.step()) null else RuntimeHistoryRowTipRowV2(s.getLong(0).toInt(),s.getBlob(1),s.getLong(2),s.getLong(3),s.getLong(4).toInt(),
            s.getLong(5).toInt(),s.optionalLong(6),s.optionalText(7)).also { check(!s.step()) }
    }

    /** Rebuild the deadline archive copy cut's parent from native-pinned history only: the
     * settled native head or this root's recorded event digest pins event [copiedAt], whose
     * authenticated header pins its parent event, whose authenticated header gives every head field. */
    private suspend fun nativeDeadlineArchiveCopyParent(parent: NativeHistoryRecordedHeadV2, parentRoot: RuntimeStateTreeRootV1,
        nodes: RuntimeStateTreeNodeStoreV1, copiedAt: Long): NativeHistoryRecordedHeadV2 {
        historyShapeV2(copiedAt in 3L..parent.historySequence)
        val copyDigest = if (copiedAt == parent.historySequence) parent.historyDigest else {
            val point = RuntimeStateTreeV1.get(parentRoot, RuntimeHistoryStateValues.eventKey(copiedAt), nodes)
            historyShapeV2(point is RuntimeStateTreePointResultV1.Present)
            PayloadDigest(historyUtf8V2((point as RuntimeStateTreePointResultV1.Present).entry.unsafeValue()))
        }
        val copy = authenticatedEventHeader(copiedAt, copyDigest)
        historyShapeV2(copy.parentKind == RuntimeHistoryParentKindV2.RECORDED_EVENT.tag && copy.parentSequence == copiedAt - 1L &&
            (copy.purpose == RuntimeWritePurposeV2.COMMAND_APPLY || copy.purpose == RuntimeWritePurposeV2.COMMAND_REJECT))
        val pinned = authenticatedEventHeader(copiedAt - 1L, copy.parentDigest)
        return NativeHistoryRecordedHeadV2(pinned.sequence, copy.parentDigest, pinned.installationGenesisDigest,
            pinned.commandEpoch, pinned.commandSequence, pinned.commandDigest, pinned.roleCommitment, pinned.recoveryCommitment)
    }

    private suspend fun authenticatedEventHeader(sequence: Long, digest: PayloadDigest): RuntimeHistoryEventHeaderV2 {
        val physical = readPhysicalRow(RuntimeHistoryTableV2.EVENT, "rowid",
            " FROM main.runtime_history_event_v2 WHERE sequence=?", listOf(sequence))
        try {
            val event = RuntimeHistoryRowViewV2(physical).event()
            try {
                val header = event.checkedHeader()
                RuntimeHistoryCodecV2.authenticateCheckpointEvent(event, digest, header)
                val selectedRoot = NativeHistoryCheckpointCommitmentV3.requirePinnedRoot(
                    digest, event.header, event.encodedBytes, header.changeCount, header.chunkCount)
                historyShapeV2(header.checkpoint == RuntimeHistoryStateCheckpoint(
                    selectedRoot.digest, selectedRoot.byteLength, selectedRoot.profile))
                historyShapeV2(header.sequence == sequence && header.scope == scopeKey &&
                    header.storageId == coordinates.storageInstanceId && header.assignmentId == coordinates.assignmentId &&
                    header.originalAllocationDigest == native.original.record.allocation.digest)
                return header
            } finally { event.header.fill(0) }
        } finally { physical.clear() }
    }

    private suspend fun readStateCheckpoint(parent: NativeHistoryRecordedHeadV2): RuntimeHistoryStateCheckpoint {
        historyShapeV2(native.original.record.parent == parent)
        if (entered) {
            coroutineContext.ensureActive()
            owner.requireFrame(this, connection)
            historyShapeV2(connection.inTransaction())
            // The historical parent event is fixed for this writer transaction.
            // Each caller still authenticates its actual rows against this root.
            authenticatedParentCheckpoint?.let { return it }
        }
        // The rolled-back ancestry reader authenticates the event directly
        // without entering the writer transaction or populating its cache.
        val physical = readPhysicalRow(RuntimeHistoryTableV2.EVENT, "rowid",
            " FROM main.runtime_history_event_v2 WHERE sequence=?", listOf(parent.historySequence))
        try {
            val event = RuntimeHistoryRowViewV2(physical).event()
            try {
                return RuntimeHistoryCodecV2.authenticateCheckpoint(event, native.original)
                    .also { if (entered) authenticatedParentCheckpoint = it }
            }
            finally { event.header.fill(0) }
        } finally { physical.clear() }
    }

    private suspend fun readRetirementHeader(sequence: Long): Pair<RuntimeHistoryEventHeaderV2, PayloadDigest> = connection.usePrepared(
        "SELECT typeof(header),length(header),header,typeof(eventDigest),length(eventDigest),eventDigest FROM runtime_history_event_v2 WHERE sequence=?") { s ->
        s.bindLong(1, sequence); check(s.step())
        check(s.getText(0) == "blob" && s.getColumnType(1) == 1 &&
            s.getLong(1) in 1L..RuntimeHistoryProfileV2.MAX_HEADER_BYTES.toLong() && s.getColumnType(2) == 4 &&
            s.getText(3) == "text" && s.getColumnType(4) == 1 && s.getLong(4) == 64L && s.getColumnType(5) == 3)
        val bytes = s.getBlob(2)
        try {
            check(bytes.size.toLong() == s.getLong(1))
            (RuntimeHistoryCodecV2.decodeHeader(bytes) to PayloadDigest(s.getText(5))).also { check(!s.step()) }
        } finally { bytes.fill(0) }
    }
    /** Classify a native final decision using its actual bounded canonical intent, not
     * an SQL purpose or a copied event-digest string. This also binds the dependencies
     * and facts whose digests are inside that native-protected original intent. */
    private class ProtectedDecisionIntent(val intent: NativeHistoryOriginalIntentV2,
        val approvalIssuance: RuntimeActionApprovalIssuanceEvidenceV1?,
        val serialPublication: RuntimeSerialPublicationRequestEvidenceV1?)

    private suspend fun readProtectedDecisionIntent(header: RuntimeHistoryEventHeaderV2,
        decision: NativeHistoryProtectedFinalDecision): ProtectedDecisionIntent {
        val capsule = RuntimeHistoryCapsule(header, capsuleOnly = true)
        try {
            val first = (header.imageBytes / RuntimeHistoryProfileV2.MAX_CHUNK_BYTES).toInt()
            for (ordinal in first until header.chunkCount) {
                val chunk = connection.usePrepared(
                    "SELECT typeof(digest),length(digest),digest,typeof(bytes),length(bytes),bytes " +
                        "FROM runtime_history_chunk_v2 WHERE sequence=? AND ordinal=?") { s ->
                    s.bindLong(1, header.sequence); s.bindLong(2, ordinal.toLong()); check(s.step())
                    check(s.getText(0) == "text" && s.getColumnType(1) == 1 && s.getLong(1) == 64L &&
                        s.getColumnType(2) == 3 && s.getText(3) == "blob" && s.getColumnType(4) == 1 &&
                        s.getLong(4) in 1L..RuntimeHistoryProfileV2.MAX_CHUNK_BYTES.toLong() && s.getColumnType(5) == 4)
                    val stored = s.getBlob(5)
                    val bytes = try {
                        check(stored.size.toLong() == s.getLong(4))
                        StorageBlobCompressionV1.decodeHistoryChunk(stored)
                    } catch (failure: Throwable) {
                        stored.fill(0); throw failure
                    }
                    if (bytes !== stored) stored.fill(0)
                    try {
                        val digest = s.getText(2)
                        check(RuntimeHistoryCodecV2.chunkDigest(header.sequence, ordinal, bytes).value == digest && !s.step())
                        RuntimeHistoryChunkRowV2(header.sequence, ordinal, digest, bytes)
                    } catch (failure: Throwable) { bytes.fill(0); throw failure }
                }
                try { capsule.append(chunk) } finally { chunk.bytes.fill(0) }
            }
            val intent = capsule.finish()
            check(sha256(capsule.intent) == decision.originalIntentDigest &&
                intent.originalRequestId == decision.declaration.originalRequestId &&
                intent.originalRequestDigest == decision.declaration.originalRequestDigest &&
                intent.originalActorId == decision.declaration.actorId)
            val issuance = if (intent.purposeTag == RuntimeWritePurposeV2.APPROVAL_ISSUE.tag) {
                check(RuntimeActionApprovalEvidenceCodec.hasIssuanceProfile(capsule.facts))
                val evidence = RuntimeActionApprovalEvidenceCodec.decodeIssuance(capsule.facts)
                check(header.sequence > 1 && header.purpose == RuntimeWritePurposeV2.APPROVAL_ISSUE && header.changeCount == 4 &&
                    evidence.requestor.scope == coordinates.scope && intent.originalRequestId == evidence.approvalId &&
                    intent.originalActorId == evidence.requestor.actorId && intent.originalOperationId == null && intent.resources.isEmpty() &&
                    intent.originalRequestDigest == evidence.value().issueRequestDigest && decision.declaration == evidence.protectedFinalDeclaration())
                val dependencies = RuntimeActionApprovalEvidenceCodec.dependencies(evidence)
                try { check(dependencies.contentEquals(capsule.dependencies)) } finally { dependencies.fill(0) }
                evidence
            } else null
            val serial = if (intent.purposeTag == RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST.tag) {
                val evidence = RuntimeSerialPublicationRequestEvidenceCodec.decode(capsule.facts)
                val request = evidence.requestValue()
                check(header.sequence > 1 && header.purpose == RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST && header.changeCount == 1 &&
                    request.scope == coordinates.scope && request.originalAllocationDigest == native.original.record.allocation.digest &&
                    intent.originalRequestId == request.requestId && intent.originalActorId == evidence.authorization.actorId &&
                    intent.originalOperationId == null && intent.resources.isEmpty() && intent.originalRequestDigest == evidence.semanticDigest &&
                    decision.declaration == evidence.protectedFinalDeclaration())
                val dependencies = RuntimeSerialPublicationRequestEvidenceCodec.dependencies(evidence)
                try { check(dependencies.contentEquals(capsule.dependencies)) } finally { dependencies.fill(0) }
                evidence
            } else null
            return ProtectedDecisionIntent(intent, issuance, serial)
        } finally { capsule.clear() }
    }
    private suspend fun insertVersion(v: RuntimeHistoryRowVersionRowV2) = execute(
        "INSERT INTO runtime_history_row_version_v2 VALUES("+List(16) { "?" }.joinToString(",")+")",listOf(v.sequence,v.ordinal,v.tableTag,
            v.key,v.version,v.previousSequence,v.previousOrdinal,v.previousVersion,v.mutationKind,v.beforeRowId,v.beforeDigest,
            v.afterRowId,v.afterDigest,v.afterKind,v.imageOffset,v.imageBytes))
    private suspend fun readVersion(sequence: Long,ordinal: Int): RuntimeHistoryRowVersionRowV2 = connection.usePrepared(
        "SELECT * FROM runtime_history_row_version_v2 WHERE sequence=? AND ordinal=?") { s ->
        s.bindLong(1,sequence); s.bindLong(2,ordinal.toLong()); check(s.step())
        RuntimeHistoryRowVersionRowV2(s.getLong(0),s.getLong(1).toInt(),s.getLong(2).toInt(),s.getBlob(3),s.getLong(4),s.optionalLong(5),
            s.optionalInt(6),s.optionalLong(7),s.getLong(8).toInt(),s.optionalLong(9),s.optionalText(10),s.optionalLong(11),s.optionalText(12),
            s.getLong(13).toInt(),s.optionalLong(14),s.optionalInt(15)).also { check(!s.step()) }
    }
    private suspend fun streamVersions(sequence: Long, expectedCount: Int,
        consume: (RuntimeHistoryRowVersionRowV2) -> Unit) = connection.usePrepared(
        "SELECT * FROM runtime_history_row_version_v2 WHERE sequence=? ORDER BY ordinal ASC") { s ->
        s.bindLong(1, sequence)
        var at = 0
        while (s.step()) {
            check(at < expectedCount)
            val row = RuntimeHistoryRowVersionRowV2(s.getLong(0), s.getLong(1).toInt(), s.getLong(2).toInt(), s.getBlob(3),
                s.getLong(4), s.optionalLong(5), s.optionalInt(6), s.optionalLong(7), s.getLong(8).toInt(),
                s.optionalLong(9), s.optionalText(10), s.optionalLong(11), s.optionalText(12), s.getLong(13).toInt(),
                s.optionalLong(14), s.optionalInt(15))
            check(row.sequence == sequence && row.ordinal == at)
            consume(row)
            at++
        }
        check(at == expectedCount)
    }
    private suspend fun streamChunks(sequence: Long, expectedCount: Int,
        consume: (RuntimeHistoryChunkRowV2) -> Unit) = connection.usePrepared(
        "SELECT ordinal,digest,bytes FROM runtime_history_chunk_v2 WHERE sequence=? ORDER BY ordinal ASC") { s ->
        s.bindLong(1, sequence)
        var at = 0
        while (s.step()) {
            check(at < expectedCount)
            val ordinal = s.getLong(0).toInt()
            check(ordinal == at)
            val stored = s.getBlob(2)
            val plain = try {
                StorageBlobCompressionV1.decodeHistoryChunk(stored)
            } catch (failure: Throwable) {
                stored.fill(0); throw failure
            }
            if (plain !== stored) stored.fill(0)
            consume(RuntimeHistoryChunkRowV2(sequence, ordinal, s.getText(1), plain))
            at++
        }
        check(at == expectedCount)
    }
    private inner class PayloadWriter(private val sequence: Long) {
        private val bytes=ByteArray(RuntimeHistoryProfileV2.MAX_CHUNK_BYTES)
        private var used=0
        var chunks=0; private set
        private var total=0L
        suspend fun append(value: ByteArray) {
            total=historyAddV2(total,value.size.toLong(),RuntimeHistoryProfileV2.MAX_EVENT_BYTES)
            var at=0
            while (at<value.size) {
                val length=minOf(bytes.size-used,value.size-at); value.copyInto(bytes,used,at,at+length); used+=length; at+=length
                if (used==bytes.size) flush()
            }
        }
        private suspend fun flush() {
            historyCapacityV2(chunks<RuntimeHistoryProfileV2.MAX_EVENT_CHUNKS)
            val value=bytes.copyOf(used)
            val stored=StorageBlobCompressionV1.encodeIfSmaller(value, 64)
            try { execute("INSERT INTO runtime_history_chunk_v2 VALUES(?,?,?,?)",listOf(sequence,chunks,
                RuntimeHistoryCodecV2.chunkDigest(sequence,chunks,value).value,stored)) }
            finally { if (stored !== value) stored.fill(0); value.fill(0); bytes.fill(0); used=0 }
            chunks++
        }
        suspend fun finish() { if (used>0) flush(); check(chunks>0) }
        fun clear() { bytes.fill(0) }
    }
}

private fun SQLiteStatement.bindHistory(index: Int,value: Any?) { when(value) {
    null -> bindNull(index); is String -> bindText(index,value); is Long -> bindLong(index,value)
    is Int -> bindLong(index,value.toLong()); is ByteArray -> bindBlob(index,value); else -> error("Unsupported history scalar")
} }
private fun SQLiteStatement.optionalLong(column: Int): Long? = if (isNull(column)) null else getLong(column)
private fun SQLiteStatement.optionalInt(column: Int): Int? = optionalLong(column)?.toInt()
private fun SQLiteStatement.optionalText(column: Int): String? = if (isNull(column)) null else getText(column)
private fun SQLiteStatement.optionalBlob(column: Int): ByteArray? = if (isNull(column)) null else getBlob(column)
private fun clearCapture(c: RuntimeHistoryCaptureRowV2) { listOf(c.beforeKey1,c.beforeKey2Text,c.beforeKey3Text,c.afterKey1,c.afterKey2Text,c.afterKey3Text).forEach { it?.fill(0) } }
