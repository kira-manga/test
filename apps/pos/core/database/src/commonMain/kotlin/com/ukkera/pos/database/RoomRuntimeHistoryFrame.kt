package com.ukkera.pos.database

import androidx.room3.Transactor
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.TimeSource
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** One real IMMEDIATE frame. The private TEMP images are populated by native-owned triggers,
 * not declarations from handlers. Main capture, ordered images, typed keys and prior row tips
 * must agree before a child is signed. All buffers and SQL stay on this one borrowed loan. */
internal class RoomRuntimeHistoryFrame internal constructor(
    internal val owner: RoomRuntimeHistoryOwner,
    internal val connection: Transactor,
    internal val native: SelfOwnedNativeRoomFrame,
) {
    internal class VerifiedSettledAncestryPoint(
        val nativeLifetimeId: DomainId,
        val originalRecordDigest: PayloadDigest,
        val liveSettledHead: NativeHistoryRecordedHeadV2,
        val liveStateRootDigest: PayloadDigest,
        val verifiedIdentityDigests: List<PayloadDigest>,
    )

    private enum class Phase { NEW, BODY, PREPARING, PREPARED, FINISHED, CLOSED }

    internal val rootedBusinessReads: Boolean get() = owner.rootedBusinessReads
    private var phase = Phase.NEW
    // Wake hint only. The owner publishes it only after actual native COMMITTED
    // settlement; a receiver must still acquire its own fresh protected census.
    internal var containsAdmissionImage: Boolean = false
        private set
    // Set whenever any read/verification inside this frame detects SQLite/history integrity corruption,
    // even if TransactionView scrubs the outward exception to zero-leak Protected local record unavailable.
    internal var storageIntegrityViolation: Boolean = false
        private set
    internal fun recordStorageIntegrityViolation() {
        storageIntegrityViolation = true
    }
    internal lateinit var coroutineContext: CoroutineContext
        private set
    internal val originalParent: NativeHistoryRecordedHeadV2 get() = checkNotNull(native.original.record.parent)
    internal val originalBinding: SelfOwnedNativeOriginalBinding get() = native.original.nativeOriginalBinding
    internal val originalInstallationId: DomainId get() = native.original.record.allocation.coordinates.installationId
    internal val originalAuthority: AuthorityIdentity get() = native.original.record.allocation.coordinates.let {
        AuthorityIdentity(it.assignmentId, it.deviceId, checkNotNull(native.original.record.definition).definition.authorityEpoch)
    }
    internal val coordinates: SelfOwnedAllocationCoordinatesV1 = native.original.record.allocation.coordinates
    internal val scopeKey: String = coordinates.scope.storageKey()
    private val pointBranchProofs = RuntimeStateTreeCodecV1.PointBranchProofs()
    internal val checkpointPointNodes: RoomRuntimeHistoryStateNodes =
        RoomRuntimeHistoryStateNodes(connection, pointBranchProofs, frameCacheEnabled = true)

    internal var view: TransactionView? = null
    internal var writerActor: DomainId? = null
    internal var securityTransaction: RoomLocalSecurityTransaction? = null
    internal var nativeRecordedPaymentReader: TransactionView? = null
    internal var originalInvocation: NativeOriginalIntakeInvocation? = null
    internal var originalLease: NativeOriginalRetainedLease? = null
    internal var originalStore: AtomicMasterStore? = null
    internal var nativeOriginalSettlementCandidate: NativeOriginalSettlementCandidate? = null
    internal var zeroWritePrepared: Boolean = false
    internal var receiptMembershipDelta: RuntimeRetailCustomerReceiptMembershipDelta? = null
    internal var receiptMembershipChild: NativeHistoryRecordedHeadV2? = null
    internal var receiptMembershipCheckpointRoot: RuntimeStateTreeRootV1? = null
    private var receiptMembershipSelections: MutableList<RuntimeRetailCustomerReceiptMembershipSelection>? = mutableListOf()
    internal var entered: Boolean = false
        private set

    internal val io: RoomRuntimeHistoryPhysicalIo = RoomRuntimeHistoryPhysicalIo(this)
    internal val authVerifier: RoomRuntimeHistoryAuthVerifier = RoomRuntimeHistoryAuthVerifier(this)
    internal val checkpointReader: RoomRuntimeHistoryCheckpointReader = RoomRuntimeHistoryCheckpointReader(this)
    internal val ancestryVerifier: RoomRuntimeHistoryAncestryVerifier = RoomRuntimeHistoryAncestryVerifier(this)
    internal val captures: RoomRuntimeHistoryWriteCaptures = RoomRuntimeHistoryWriteCaptures(this)

    internal fun markAdmissionImage() { containsAdmissionImage = true }
    internal fun isFinishedPhase(): Boolean = phase == Phase.FINISHED

    internal suspend fun enterTransaction(context: CoroutineContext) {
        check(phase == Phase.NEW && !entered && connection.inTransaction())
        owner.requireFrame(this, connection)
        context.ensureActive()
        coroutineContext = context
        entered = true
        try {
            check(
                io.scalar("SELECT count(*) FROM runtime_history_write_frame_v2") == 0L &&
                    io.scalar("SELECT count(*) FROM runtime_history_capture_v2") == 0L,
            )
            io.requireEmptyImages()
            val parent = native.original.record.parent
            if (parent == null) check(io.scalar("SELECT count(*) FROM runtime_history_head_v2") == 0L)
            else {
                connection.usePrepared("SELECT sequence,eventDigest,commandEpoch,commandSequence,commandDigest FROM runtime_history_head_v2 WHERE singleton=1") {
                    check(
                        it.step() && it.getLong(0) == parent.historySequence && it.getText(1) == parent.historyDigest.value &&
                            it.getLong(2) == parent.commandEpoch && it.getLong(3) == parent.commandSequence &&
                            it.getText(4) == parent.commandDigest.value && !it.step(),
                    )
                }
                if (native.original.record.issuerAcknowledgement != null) {
                    val root = RuntimeHistoryStateValues.requireRoot(checkpointReader.readStateCheckpoint(parent))
                    val branch = io.readPhysicalRow(
                        RuntimeHistoryTableV2.BRANCH, "rowid",
                        " FROM main.branch_authority WHERE scope=?", listOf(coordinates.scope.storageKey()),
                    )
                    try {
                        val key = RuntimeHistoryRowCodecV2.key(branch)
                        try {
                            RuntimeHistoryStateValues.requirePhysicalRow(root, checkpointPointNodes, RuntimeHistoryTableV2.BRANCH, key, branch)
                        } finally { key.fill(0) }
                    } finally { branch.clear() }
                }
            }
            io.execute(
                "INSERT INTO runtime_history_write_frame_v2 VALUES(1,?,?,?,?,?,?,?,?)",
                listOf(
                    native.frameId.value, native.frameId.value, captures.purpose.tag, if (parent == null) 1 else 2,
                    parent?.historySequence ?: 0L, (parent?.historyDigest ?: native.original.record.allocation.digest).value,
                    (parent?.historySequence ?: 0L) + 1, captures.requestDigest.value,
                ),
            )
            phase = Phase.BODY
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            recordStorageIntegrityViolation()
            throw failure
        }
    }

    internal fun bindView(value: TransactionView, context: CoroutineContext, principal: LocalEmployeePrincipal) {
        body()
        check(view == null || view === value)
        check(context == coroutineContext)
        captures.requireNoAdminOrProvisioningSlot()
        check(principal.scope == coordinates.scope && (writerActor == null || writerActor == principal.actorId))
        view = value
        writerActor = principal.actorId
    }

    internal fun permitsReservationActor(actor: DomainId): Boolean =
        phase == Phase.BODY && view != null && originalInvocation == null && writerActor == actor

    internal suspend fun reservedOperation(operation: OperationId): FutureOperationReservation? {
        body()
        check(writerActor != null && originalInvocation == null)
        return checkNotNull(view).reservedOperation(operation)
    }

    internal fun bindSecurity(value: RoomLocalSecurityTransaction) {
        body()
        check(securityTransaction == null)
        securityTransaction = value
    }

    internal fun bindNativeOriginalView(
        store: AtomicMasterStore,
        invocation: NativeOriginalIntakeInvocation,
        lease: NativeOriginalRetainedLease,
        view: TransactionView,
    ) {
        body()
        captures.requireNoApprovalRetirement()
        captures.requireNoAdminOrProvisioningSlot()
        owner.requireNativeOriginal(store, invocation, lease)
        check(originalInvocation == null && this.view == null)
        originalStore = store
        originalInvocation = invocation
        originalLease = lease
        this.view = view
        captures.purpose = RuntimeWritePurposeV2.COMMAND_APPLY
        captures.requestId = invocation.invocationId
        captures.recordDependency(
            listOf(
                "native-original", invocation.invocationId.value, invocation.locator.clientAllocationId.value,
                sha256(lease.retained.certificate.bytes()).value, sha256(lease.retained.originalBody.bytes()).value,
            ),
        )
    }

    internal fun requireNativeOriginalBody(view: TransactionView, context: CoroutineContext) {
        check(phase in setOf(Phase.BODY, Phase.PREPARING, Phase.PREPARED, Phase.FINISHED))
        check(this.view === view && context == coroutineContext)
        owner.requireNativeOriginal(checkNotNull(originalStore), checkNotNull(originalInvocation), checkNotNull(originalLease))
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
        check(securityTransaction === value)
        prepareNative()
    }

    internal fun finishFromSecurity(value: RoomLocalSecurityTransaction) {
        check(securityTransaction === value)
        finishNow()
    }

    private suspend fun prepareNative() {
        try {
            prepareNativeBody()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (denied: PhysicalRecordingFinalDenied) {
            throw denied
        } catch (failure: Throwable) {
            recordStorageIntegrityViolation()
            throw failure
        }
    }

    private suspend fun prepareNativeBody() {
        body()
        check(connection.inTransaction())
        phase = Phase.PREPARING
        check(captures.slot !is FrameEvidenceSlot.InProgress)
        if (originalInvocation?.denied == true) throw PhysicalRecordingFinalDenied()
        val changes = io.scalar("SELECT count(*) FROM runtime_history_capture_v2")
        historyCapacityV2(changes in 0L..RuntimeHistoryProfileV2.MAX_CHANGES.toLong())
        if (changes == 0L) {
            io.requireEmptyImages()
            check(captures.finalDeadline == null)
            when (val active = captures.slot) {
                FrameEvidenceSlot.None -> Unit
                is FrameEvidenceSlot.Authentication.Completed -> check(active.evidence.images.isEmpty() && active.evidence.denial != null)
                else -> error("Unexpected write evidence for zero-change frame")
            }
            captures.approvalUseCapture?.let { check(it.images.isEmpty() && it.consumed == null && it.event == null && it.consumedAt == null) }
            io.execute("DELETE FROM runtime_history_write_frame_v2")
            zeroWritePrepared = true
            phase = Phase.PREPARED
            return
        }
        io.requireImageCensus()
        val branch = owner.database.facts().branch(scopeKey) ?: error("Original branch missing")
        val parent = native.original.record.parent
        check(branch.assignmentId == coordinates.assignmentId.value && branch.deviceId == coordinates.deviceId.value)
        val next = (parent?.historySequence ?: 0L) + 1
        historySequenceV2(next)
        val payload = io.PayloadWriter(next)
        var imageBytes = 0L
        val throttle = captures.throttleEvidence?.takeIf {
            captures.purpose == it.purpose && captures.actorId == it.actorId && captures.requestId == it.attemptId
        }
        val throttleChanges = throttle?.changed().orEmpty()
        val cursor = RoomRuntimeHistoryWriteCaptures.RowImageVerifyCursor(
            approvalUseImageAt = 0,
            throttleOnly = throttle != null && changes == throttleChanges.size.toLong() && changes in 1L..2L &&
                captures.slot is FrameEvidenceSlot.None && (captures.dependencyRows.isEmpty() || captures.approvalAttemptCompletion) &&
                originalInvocation == null && captures.approvalUseCapture == null,
        )
        val commandAuthorization = (captures.slot as? FrameEvidenceSlot.Command)?.capture?.evidence(
            native.original.recordDigest, changes.toInt(),
        )
        val receiptCapture = commandAuthorization?.takeIf {
            it.purposeTag == RuntimeWritePurposeV2.COMMAND_APPLY.tag &&
                CommandKey(it.commandName, it.commandVersion) == RuntimeRetailCustomerReceiptMembershipProfile.COMMAND
        }?.let {
            RuntimeRetailCustomerReceiptCapture(native.original, it, checkNotNull(owner.retailCustomerReceiptEventClassifier(this)))
        }
        val approvedCommand = commandAuthorization?.takeIf { it.actionApprovalId != null }?.let { command ->
            val bytes = RuntimeCommandAuthorizationEvidenceCodec.encode(command)
            try {
                RuntimeApprovedCommandEvidenceV1(
                    commandEvidence = bytes.decodeToString(throwOnInvalidSequence = true),
                    approvalUse = checkNotNull(captures.approvalUseCapture).evidence(command),
                ).also { it.validate() }
            } finally { bytes.fill(0) }
        }
        val nativeOriginal = (captures.slot as? FrameEvidenceSlot.NativeOriginal)?.capture?.evidence(
            native.original.recordDigest, changes.toInt(),
        )
        captures.verifyCapturedEvidence(changes, branch, commandAuthorization, approvedCommand, nativeOriginal)
        try {
            var ordinal = 0
            val stockChanges = owner.stockProjectionChanges(this)
            val permanence = owner.businessPermanence(this)
            val stateNodes = checkpointPointNodes
            val parentCheckpoint = parent?.let { checkpointReader.readStateCheckpoint(it) }
            val checkpoint = RuntimeHistoryStateWriter(stateNodes, parentCheckpoint, coordinates.scope, next)
            val deadlineArchive = owner.nativeDeadlineArchive?.takeIf {
                parent != null && parentCheckpoint != null && captures.operationId != null && approvedCommand == null &&
                    captures.approvalUseCapture == null && captures.slot !is FrameEvidenceSlot.SerialPublication &&
                    (captures.purpose == RuntimeWritePurposeV2.COMMAND_APPLY || captures.purpose == RuntimeWritePurposeV2.COMMAND_REJECT)
            }?.let { profile ->
                val settled = checkNotNull(parent)
                val parentRoot = RuntimeHistoryStateValues.requireRoot(checkNotNull(parentCheckpoint))
                RuntimeNativeDeadlineArchiveCutV1.prepare(
                    profile, next, settled, parentRoot, stateNodes,
                    RuntimeNativeDeadlineArchiveSource.of(native.original.record),
                ) { copiedAt ->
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
                            capturedRows += RuntimeHistoryCaptureRowV2(
                                s.getLong(0), s.getText(1), s.getLong(2).toInt(), s.getLong(3).toInt(),
                                s.optionalLong(4), s.optionalLong(5), s.optionalBlob(6), s.optionalBlob(7),
                                s.optionalLong(8), s.optionalBlob(9), s.optionalLong(10), s.optionalBlob(11),
                                s.optionalBlob(12), s.optionalLong(13), s.optionalBlob(14), s.optionalLong(15),
                            )
                        }
                    }
                    check(capturedRows.size.toLong() == changes - ordinal)
                    for (captured in capturedRows) {
                        check(captured.captureOrdinal == ordinal.toLong() + 1)
                        val table = RuntimeHistoryTableV2.fromTag(captured.tableTag)
                        touchedTables += table
                        val before = if (captured.beforeRowId != null) io.readImage(table, captured.captureOrdinal, 0) else null
                        val after = if (captured.afterRowId != null) io.readImage(table, captured.captureOrdinal, 1) else null
                        var key: ByteArray? = null
                        try {
                            check(before?.rowId == captured.beforeRowId && after?.rowId == captured.afterRowId && captured.frameId == native.frameId.value)
                            io.requireCapturedKeys(captured, before, after)
                            val selectedKey = RuntimeHistoryRowCodecV2.key(after ?: checkNotNull(before))
                            key = selectedKey
                            val approvalImage = captures.verifyRowImagesBeforeTip(
                                ordinal, table, captured, before, after, selectedKey, approvedCommand, throttleChanges, cursor,
                            )
                            before?.let { row ->
                                val actual = RuntimeHistoryRowCodecV2.key(row)
                                try { check(actual.contentEquals(selectedKey)) } finally { actual.fill(0) }
                            }
                            val prior = io.readTip(table, selectedKey)
                            captures.verifyPriorTipForSlot(ordinal, table, prior, approvalImage)
                            val beforeDigest = before?.let(RuntimeHistoryRowCodecV2::rowDigest)
                            val afterDigest = after?.let(RuntimeHistoryRowCodecV2::rowDigest)
                            if (before != null) check(prior != null && prior.tombstone == 0 && prior.targetRowId == before.rowId && prior.rowDigest == beforeDigest?.value)
                            else check(prior == null || prior.tombstone == 1)
                            if (before != null && (table == RuntimeHistoryTableV2.AGGREGATE || table == RuntimeHistoryTableV2.CLAIM)) {
                                permanence?.requireCapturedRewrite(before)
                            }
                            checkpoint.capture(selectedKey, before, after, beforeDigest, afterDigest)
                            if (RuntimeRetailCustomerReceiptCapture.isEventChange(table, before, after))
                                check(receiptCapture != null) { "Receipt EVENT writer unavailable" }
                            receiptCapture?.capture(table, captured.mutationKind, before, after, prior != null)
                            stockChanges.capture(table, captured.mutationKind, before, after)
                            val image = if (after != null && !table.immutable) RuntimeHistoryRowCodecV2.encode(after) else null
                            val version = RuntimeHistoryRowVersionRowV2(
                                next, ordinal, table.tag, selectedKey.copyOf(), (prior?.version ?: 0L) + 1,
                                prior?.sequence, prior?.ordinal, prior?.version, captured.mutationKind, before?.rowId, beforeDigest?.value,
                                after?.rowId, afterDigest?.value, when { after == null -> 3; table.immutable -> 2; else -> 1 },
                                if (image != null) imageBytes else null, image?.size,
                            )
                            versionsToInsert += version
                            try {
                                checkpoint.recordVersion(version)
                                checkpoint.recordTip(table, selectedKey, prior, version, after, afterDigest)
                                image?.let { payload.append(it); imageBytes = historyAddV2(imageBytes, it.size.toLong(), RuntimeHistoryProfileV2.MAX_EVENT_BYTES) }
                            } finally { image?.fill(0) }
                            val tombstone = if (after == null) 1 else 0
                            if (prior != null) {
                                io.execute(
                                    "UPDATE runtime_history_row_tip_v2 SET version=?,sequence=?,ordinal=?,tombstone=?,targetRowId=?,rowDigest=? WHERE tableTag=? AND `key`=?",
                                    listOf(version.version, next, ordinal, tombstone, after?.rowId, afterDigest?.value, table.tag, selectedKey),
                                )
                            } else {
                                io.execute(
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
                                    stmt.bindLong(1, version.sequence); stmt.bindLong(2, version.ordinal.toLong())
                                    stmt.bindLong(3, version.tableTag.toLong()); stmt.bindBlob(4, version.key)
                                    stmt.bindLong(5, version.version); stmt.bindHistory(6, version.previousSequence)
                                    stmt.bindHistory(7, version.previousOrdinal); stmt.bindHistory(8, version.previousVersion)
                                    stmt.bindLong(9, version.mutationKind.toLong()); stmt.bindHistory(10, version.beforeRowId)
                                    stmt.bindHistory(11, version.beforeDigest); stmt.bindHistory(12, version.afterRowId)
                                    stmt.bindHistory(13, version.afterDigest); stmt.bindLong(14, version.afterKind.toLong())
                                    stmt.bindHistory(15, version.imageOffset); stmt.bindHistory(16, version.imageBytes)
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
            if (approvedCommand != null) check(cursor.approvalUseImageAt == approvedCommand.approvalUse.images.size)
            receiptCapture?.complete(branch)?.let { delta ->
                val parentRoot = RuntimeHistoryStateValues.requireRoot(checkNotNull(parentCheckpoint))
                owner.requireRetailCustomerReceiptMembershipDelta(this, delta, parentRoot, stateNodes)
                checkpoint.recordReceiptMembership(delta)
                receiptMembershipDelta = delta
            }
            suspend fun persistPreparedChild() {
                val dependencies = captures.encodeDependencies(commandAuthorization, approvedCommand, cursor.throttleOnly, throttle)
                val facts = captures.encodeFacts(changes, commandAuthorization, approvedCommand, nativeOriginal, cursor.throttleOnly, throttle)
                try {
                    val originalIntent = NativeHistoryOriginalIntentV2(
                        captures.purpose.tag, captures.requestId, captures.requestDigest, captures.operationId, captures.actorId,
                        sha256(dependencies), sha256(facts), captures.resources,
                    )
                    val intent = RuntimeHistoryCodecV2.originalIntentBytes(originalIntent)
                    try {
                        if (captures.slot is FrameEvidenceSlot.DeviceRevocation.Completed ||
                            captures.slot is FrameEvidenceSlot.AdditionalDeviceRevocation.Completed)
                            historyCapacityV2(intent.size.toLong() + dependencies.size.toLong() + facts.size.toLong() <=
                                RuntimeHistoryProfileV2.MAX_CAPSULE_BYTES.toLong())
                        payload.append(intent); payload.append(dependencies); payload.append(facts); payload.finish()
                        val installationReceipt = (captures.slot as? FrameEvidenceSlot.Installation)?.receipt
                        val genesis = installationReceipt?.genesis ?: checkNotNull(parent).installationGenesisDigest
                        val attempt = checkNotNull(native.original.record.attempt)
                        val metadata = RuntimeHistoryEventHeaderV2(
                            scopeKey, coordinates.storageInstanceId, native.original.record.allocation.originalNativeBindingDigest,
                            native.original.record.allocation.digest, checkNotNull(native.original.record.definition).definitionDigest,
                            attempt.facts.issuedAttemptId, attempt.facts.attemptSequence, genesis, next, if (parent == null) 1 else 2,
                            parent?.historySequence ?: 0L, parent?.historyDigest ?: native.original.record.allocation.digest, native.frameId,
                            coordinates.assignmentId, captures.purpose, branch.epoch, branch.sequence, PayloadDigest(branch.journalHash),
                            RuntimeHistoryCodecV2.roleCommitment(branch), RuntimeHistoryCodecV2.recoveryCommitment(branch),
                            changes.toInt(), payload.chunks, imageBytes, intent.size, sha256(intent),
                            dependencies.size, sha256(dependencies), facts.size, sha256(facts),
                        )
                        if (captures.purpose == RuntimeWritePurposeV2.COMMAND_APPLY || captures.purpose == RuntimeWritePurposeV2.COMMAND_REJECT)
                            checkpoint.recordCommand(checkNotNull(captures.operationId), metadata)
                        deadlineArchive?.let { planned ->
                            val staged = TimeSource.Monotonic.markNow()
                            checkpoint.recordNativeDeadlineArchive(planned.changes)
                            try {
                                reportRetainedOriginalReadProfile(planned.report +
                                    " outcome=${planned.outcome.name} stageUs=${staged.elapsedNow().inWholeMicroseconds}")
                            } catch (_: Throwable) {}
                        }
                        val nextCheckpoint = checkpoint.finish()
                        val header = metadata.copy(checkpoint = nextCheckpoint)
                        try {
                            if (retainedOriginalReadProfileEnabled()) {
                                val record = native.original.record
                                reportRetainedOriginalReadProfile(
                                    "POS_NATIVE_DECISION_COUNTS deadline=${record.finalDeadlineDecisions.size} " +
                                        "protected=${record.protectedFinalDecisions.size} publications=${record.businessPublicationObservations.size}",
                                )
                            }
                        } catch (_: Throwable) {}
                        val stream = RuntimeHistoryEventStreamV2(header)
                        io.streamVersions(next, changes.toInt()) { row -> try { stream.appendMutation(row) } finally { row.key.fill(0) } }
                        io.streamChunks(next, payload.chunks) { chunk -> try { stream.appendChunk(chunk) } finally { chunk.bytes.fill(0) } }
                        val commitment = stream.finish()
                        val headerBytes = RuntimeHistoryCodecV2.encodeHeader(header.copy(bodyDigest = commitment.bodyDigest))
                        val ordinaryCommitEvidence = try {
                            val evidence = if (commandAuthorization != null && approvedCommand == null &&
                                originalInvocation == null && captures.finalDeadline == null && captures.businessPublications == null &&
                                captures.purpose == RuntimeWritePurposeV2.COMMAND_APPLY && captures.actorId == coordinates.firstActorId &&
                                commandAuthorization.authorization.deviceId == coordinates.deviceId &&
                                CommandKey(commandAuthorization.commandName, commandAuthorization.commandVersion) == StockStreamingCommandsV2.COLLECTION &&
                                supportsPendingOrderPermission(commandAuthorization.requirement.value().permission, reservation = true))
                                stageOrdinaryCommitEvidence(next, changes.toInt(), payload.chunks, sha256(headerBytes)) else null
                            io.execute(
                                "INSERT INTO runtime_history_event_v2 VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                                listOf(
                                    next, native.frameId.value, header.parentKind, header.parentSequence, header.parentDigest.value,
                                    commitment.digest.value, changes.toInt(), payload.chunks, header.payloadBytes(),
                                    commitment.encodedBytes, headerBytes,
                                ),
                            )
                            evidence
                        } finally { headerBytes.fill(0) }
                        val child = NativeHistoryRecordedHeadV2(
                            next, commitment.digest, genesis, branch.epoch, branch.sequence, PayloadDigest(branch.journalHash),
                            header.roleCommitment, header.recoveryCommitment,
                        )
                        if (parent != null) io.execute("DELETE FROM runtime_history_head_v2 WHERE singleton=1")
                        io.execute(
                            "INSERT INTO runtime_history_head_v2 VALUES(1,?,?,?,?,?,?,?,?,?,?,?,?)",
                            listOf(
                                scopeKey, RuntimeHistoryProfileV2.PROFILE, coordinates.storageInstanceId.value, header.bindingDigest.value,
                                genesis.value, next, commitment.digest.value, branch.epoch, branch.sequence, branch.journalHash,
                                header.roleCommitment.value, header.recoveryCommitment.value,
                            ),
                        )
                        io.execute("DELETE FROM runtime_history_capture_v2")
                        for (table in touchedTables) io.execute("DELETE FROM temp.`__rh_image_${table.tag}`")
                        io.execute("DELETE FROM runtime_history_write_frame_v2")
                        val first = installationReceipt?.let { receipt ->
                            SelfOwnedInstallationChild(
                                receipt,
                                LocalInstallationCompletedChildFactsV2(
                                    native.original.record.allocation.digest, header.definitionDigest, captures.requestId,
                                    header.installationAttemptId, header.installationAttemptSequence, genesis, receipt.digest,
                                    commitment.digest, Revision(branch.epoch),
                                ),
                            )
                        }
                        val terminalPublications = captures.businessPublications.takeIf {
                            captures.purpose in setOf(RuntimeWritePurposeV2.COMMAND_APPLY, RuntimeWritePurposeV2.COMMAND_REJECT) &&
                                captures.operationId != null
                        }
                        val serial = captures.slot as? FrameEvidenceSlot.SerialPublication.Completed
                        if (serial != null) {
                            owner.prepareNativeSerialChild(
                                this, child, serial.evidence.capsule(), serial.origin, serial.evidence.protectedFinalDeclaration(),
                            )
                        } else owner.prepareNativeChild(
                            this, child, originalIntent, first, captures.finalDeadline,
                            captures.protectedFinalDeclaration(commandAuthorization, approvedCommand),
                            terminalPublications, if (terminalPublications != null) dependencies else null, ordinaryCommitEvidence,
                        )
                        receiptMembershipChild = child
                        receiptMembershipCheckpointRoot = RuntimeHistoryStateValues.requireRoot(nextCheckpoint)
                        captures.onChildPrepared(header, originalIntent)
                    } finally { intent.fill(0) }
                } finally { dependencies.fill(0); facts.fill(0) }
            }
            persistPreparedChild()
        } finally { receiptCapture?.clear(); payload.clear() }
        phase = Phase.PREPARED
    }

    private fun finishNow() {
        check(phase == Phase.PREPARED)
        coroutineContext.ensureActive()
        if (originalInvocation?.denied == true) throw PhysicalRecordingFinalDenied()
        owner.finishNativeNow(this)
        phase = Phase.FINISHED
    }

    internal fun requireNormalOuterBody() { check(phase == Phase.FINISHED) }

    internal fun requireEmployeeCreationSettlement(
        settlement: SelfOwnedNativeRoomSettlement,
        receipt: LocalEmployeeCreationReceiptV1,
    ) {
        val completed = captures.slot as? FrameEvidenceSlot.EmployeeCreation.Completed
            ?: error("Employee creation evidence missing")
        requireCreationOriginalSettlement(
            settlement, receipt, completed.evidence.original(),
            checkNotNull(completed.preparedIntentDigest), completed.evidence.protectedFinalDeclaration(),
        )
    }

    internal fun requireEmployeeCreationCancellationSettlement(
        settlement: SelfOwnedNativeRoomSettlement,
        receipt: LocalEmployeeCreationReceiptV1,
    ) {
        val completed = captures.slot as? FrameEvidenceSlot.EmployeeCreationCancellation.Completed
            ?: error("Employee creation cancellation evidence missing")
        requireCreationOriginalSettlement(
            settlement, receipt, completed.evidence.original(),
            checkNotNull(completed.preparedIntentDigest), completed.evidence.protectedFinalDeclaration(),
        )
    }

    private fun requireCreationOriginalSettlement(
        settlement: SelfOwnedNativeRoomSettlement,
        receipt: LocalEmployeeCreationReceiptV1,
        original: LocalDelegatedEmployeeCreationV1,
        expectedIntentDigest: PayloadDigest,
        expectedDeclaration: NativeHistoryProtectedFinalDeclaration,
    ) {
        requireNormalOuterBody()
        check(
            receipt == LocalEmployeeCreationReceiptV1(
                original.scope, original.requestId, original.operatorId, original.actorId, original.contentDigest,
            ),
        )
        val child = checkNotNull(receiptMembershipChild)
        val parent = checkNotNull(native.original.record.parent)
        val settled = settlement.original
        check(
            captures.slot !is FrameEvidenceSlot.EmployeeCreation.InProgress &&
                captures.slot !is FrameEvidenceSlot.EmployeeCreationCancellation.InProgress &&
                captures.purpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION &&
                settlement.disposition == SelfOwnedNativeSqlDisposition.COMMITTED &&
                settled.lifetimeId == native.original.lifetimeId && settled.record.pending == null &&
                settled.record.allocation.digest == native.original.record.allocation.digest &&
                settled.record.parent == child && child.historySequence == parent.historySequence + 1 &&
                child.installationGenesisDigest == parent.installationGenesisDigest && child.commandEpoch == parent.commandEpoch &&
                child.commandSequence == parent.commandSequence && child.commandDigest == parent.commandDigest &&
                child.roleCommitment == parent.roleCommitment && child.recoveryCommitment == parent.recoveryCommitment,
        )
        val decision = checkNotNull(settled.record.protectedFinalDecisions.singleOrNull { it.child.historySequence == child.historySequence })
        check(
            decision.scope == coordinates.scope && decision.originalAllocationDigest == settled.record.allocation.digest &&
                decision.child == child && decision.originalIntentDigest == expectedIntentDigest &&
                decision.declaration == expectedDeclaration,
        )
    }

    internal fun retailCustomerReceiptMembershipCommit(settled: OriginalNativeHistorySnapshot): RuntimeRetailCustomerReceiptMembershipCommit? {
        val child = receiptMembershipChild
        if (phase != Phase.FINISHED || settled.record.pending != null ||
            settled.lifetimeId != native.original.lifetimeId ||
            settled.record.allocation.digest != native.original.record.allocation.digest ||
            settled.record.parent != (child ?: native.original.record.parent)) return null
        val installation = (captures.slot as? FrameEvidenceSlot.Installation)?.receipt
        if (installation != null) {
            val first = settled.record.firstChild ?: return null
            if (captures.purpose != RuntimeWritePurposeV2.ORIGINAL_INSTALLATION || native.original.record.parent != null ||
                child == null || child.historySequence != 1L || child.commandSequence != 0L ||
                settled.record.attempt?.phase != NativeHistoryAttemptPhaseV2.COMPLETED ||
                settled.record.receipt?.digest != installation.digest || first.receiptDigest != installation.digest ||
                first.originalAllocationDigest != native.original.record.allocation.digest ||
                first.definitionDigest != native.original.record.definition?.definitionDigest ||
                first.originalRequestId != captures.requestId || first.historyDigest != child.historyDigest ||
                first.installationGenesisDigest != child.installationGenesisDigest ||
                first.commandEpoch.value != child.commandEpoch || receiptMembershipDelta != null) return null
        }
        if (receiptMembershipDelta != null && child == null) return null
        val settledRoot = receiptMembershipCheckpointRoot
        if ((child != null) != (settledRoot != null)) return null
        return RuntimeRetailCustomerReceiptMembershipCommit(installation, receiptMembershipDelta, settledRoot)
    }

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
            val row = io.readPhysicalRow(table, "rowid", " FROM main.${table.sqlName} WHERE sequence=? AND ordinal=?", listOf(sequence, ordinal))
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
            val row = io.readPhysicalRow(table, "rowid", " FROM main.${table.sqlName} WHERE sequence=? AND ordinal=?", listOf(sequence, ordinal))
            try { chunks += RuntimeHistoryRowCodecV2.rowDigest(row) } finally { row.clear() }
        }
        return NativeOrdinaryCommitEvidenceV2(headerDigest, NativeOrdinaryCommitEvidenceV2.seal(versions, chunks, afterRows))
    }

    private suspend fun nativeDeadlineArchiveCopyParent(
        parent: NativeHistoryRecordedHeadV2,
        parentRoot: RuntimeStateTreeRootV1,
        nodes: RuntimeStateTreeNodeStoreV1,
        copiedAt: Long,
    ): NativeHistoryRecordedHeadV2 {
        historyShapeV2(copiedAt in 3L..parent.historySequence)
        val copyDigest = if (copiedAt == parent.historySequence) parent.historyDigest else {
            val point = RuntimeStateTreeV1.get(parentRoot, RuntimeHistoryStateValues.eventKey(copiedAt), nodes)
            historyShapeV2(point is RuntimeStateTreePointResultV1.Present)
            PayloadDigest(historyUtf8V2((point as RuntimeStateTreePointResultV1.Present).entry.unsafeValue()))
        }
        val copy = checkpointReader.authenticatedEventHeader(copiedAt, copyDigest)
        historyShapeV2(
            copy.parentKind == RuntimeHistoryParentKindV2.RECORDED_EVENT.tag && copy.parentSequence == copiedAt - 1L &&
                (copy.purpose == RuntimeWritePurposeV2.COMMAND_APPLY || copy.purpose == RuntimeWritePurposeV2.COMMAND_REJECT),
        )
        val pinned = checkpointReader.authenticatedEventHeader(copiedAt - 1L, copy.parentDigest)
        return NativeHistoryRecordedHeadV2(
            pinned.sequence, copy.parentDigest, pinned.installationGenesisDigest,
            pinned.commandEpoch, pinned.commandSequence, pinned.commandDigest, pinned.roleCommitment, pinned.recoveryCommitment,
        )
    }

    internal suspend fun retainRetailCustomerReceiptMembershipSelection(
        selection: RuntimeRetailCustomerReceiptMembershipSelection,
    ): List<RuntimeRetailCustomerReceiptEventLocator> {
        body()
        check(currentCoroutineContext() == coroutineContext && connection.inTransaction() && view != null && writerActor != null)
        val entries = selection.entries
        checkNotNull(receiptMembershipSelections).add(selection)
        return entries
    }

    internal fun earlierSourceHead(requested: RetainedCommandEvidence): NativeHistoryRecordedHeadV2? {
        body()
        return owner.earlierSourceHead(this, requested)
    }

    internal fun body() {
        check(phase == Phase.BODY)
        coroutineContext.ensureActive()
        owner.requireFrame(this, connection)
    }

    internal fun close() {
        phase = Phase.CLOSED
        captures.clear()
        checkpointReader.clearAll()
        checkpointPointNodes.clearFrameCache()
        pointBranchProofs.clear()
        val selections = receiptMembershipSelections
        receiptMembershipSelections = null
        if (selections != null) while (selections.isNotEmpty()) selections.removeAt(selections.lastIndex).close()
        view = null
        writerActor = null
        securityTransaction = null
        receiptMembershipDelta = null
        receiptMembershipChild = null
        receiptMembershipCheckpointRoot = null
        nativeOriginalSettlementCandidate = null
        zeroWritePrepared = false
    }

    internal suspend fun execute(sql: String, values: List<Any?> = emptyList()) = io.execute(sql, values)
    internal fun captureCommand(request: MutationRequest, principal: LocalEmployeePrincipal, digest: PayloadDigest, affected: Set<RecoveryResourceKey>, applied: Boolean, requirement: AuthorizationRequirement, authorization: AuthorizedAction, mustCommitBefore: UtcInstant?, foodCheckScalarRefusal: Boolean = false) = captures.captureCommand(request, principal, digest, affected, applied, requirement, authorization, mustCommitBefore, foodCheckScalarRefusal)
    internal fun captureSecurityPurpose(value: RuntimeWritePurposeV2, actor: DomainId? = null, request: DomainId? = null, contentDigest: PayloadDigest? = null) = captures.captureSecurityPurpose(value, actor, request, contentDigest)
    internal fun captureThrottle(evidence: RuntimeThrottleEvidenceV1) = captures.captureThrottle(evidence)
    internal fun captureApprovalAttempt() = captures.captureApprovalAttempt()
    internal fun beginApprovalIssuance(capture: RuntimeActionApprovalIssuanceCapture) = captures.beginApprovalIssuance(capture)
    internal fun completeApprovalIssuance(capture: RuntimeActionApprovalIssuanceCapture) = captures.completeApprovalIssuance(capture)
    internal fun requireApprovalRetirementHistory() = authVerifier.requireApprovalRetirementHistory()
    internal suspend fun verifySettledProtectedAuthRow(key: ProtectedLocalRecordKey, expected: LocalEnvelope?, requireGloballyUnmutated: Boolean) = authVerifier.verifySettledProtectedAuthRow(key, expected, requireGloballyUnmutated)
    internal suspend fun verifySettledProtectedAuthRows(selected: List<Pair<ProtectedLocalRecordKey, LocalEnvelope?>>, requireGloballyUnmutated: Boolean) = authVerifier.verifySettledProtectedAuthRows(selected, requireGloballyUnmutated)
    internal suspend fun verifyCurrentFrameProtectedAuthRow(key: ProtectedLocalRecordKey, expected: LocalEnvelope?) = authVerifier.verifyCurrentFrameProtectedAuthRow(key, expected)
    internal suspend fun requireProtectedMemberCount(table: RuntimeHistoryTableV2, maximum: Int, requireGloballyUnmutated: Boolean): Int = authVerifier.requireProtectedMemberCount(table, maximum, requireGloballyUnmutated)
    internal suspend fun verifySettledLoginActor(loginKey: PayloadDigest, actor: DomainId?) = authVerifier.verifySettledLoginActor(loginKey, actor)
    internal suspend fun verifyCurrentFrameLoginActor(loginKey: PayloadDigest, actor: DomainId?) = authVerifier.verifyCurrentFrameLoginActor(loginKey, actor)
    internal suspend fun unmutatedCommandAuthorizationReadCut(): NativeHistoryRecordedHeadV2 = authVerifier.unmutatedCommandAuthorizationReadCut()
    internal suspend fun unmutatedAuthenticationReadCut(caller: RoomLocalSecurityTransaction): NativeHistoryRecordedHeadV2 = authVerifier.unmutatedAuthenticationReadCut(caller)
    internal suspend fun retailCustomerReceiptEventMembership(caller: TransactionView, saleId: DomainId): List<RuntimeRetailCustomerReceiptEventLocator>? = checkpointReader.retailCustomerReceiptEventMembership(caller, saleId)
    internal suspend fun financialOriginalSources(caller: TransactionView, operationId: OperationId): RuntimeHistoricalFinancialSources? = checkpointReader.financialOriginalSources(caller, operationId)
    internal suspend fun recordedPaymentStock(caller: TransactionView, original: RetainedCommandEvidence, stockProducers: Map<AggregateKey, StreamedProducerIdentityV2>, interactiveStart: RecordedStartStockWritersV1?): RetainedCommandEvidence? = checkpointReader.recordedPaymentStock(caller, original, stockProducers, interactiveStart)
    internal suspend fun nativeRetailCaptureState(caller: TransactionView): RuntimeHistoryCheckoutState = checkpointReader.nativeOriginalCaptureState(caller, NativeOriginalDomain.RETAIL_PAYMENT_V3)
    internal suspend fun nativeOriginalCaptureState(caller: TransactionView, domain: NativeOriginalDomain): RuntimeHistoryCheckoutState = checkpointReader.nativeOriginalCaptureState(caller, domain)
    internal suspend fun stageFreshCohostImportSettlementCandidate(caller: TransactionView, projection: NativeOriginalProjection, provenance: NativeOriginalJournalProvenanceV1, retained: NativeOriginalRetained, semanticDigest: PayloadDigest, authority: AuthorityIdentity) = ancestryVerifier.stageFreshCohostImportSettlementCandidate(caller, projection, provenance, retained, semanticDigest, authority)
    internal suspend fun stageSameCutCohostAlreadyPresentCandidate(caller: TransactionView, projection: NativeOriginalProjection, existing: RetainedCommandEvidence, retained: NativeOriginalRetained, semanticDigest: PayloadDigest, authority: AuthorityIdentity) = ancestryVerifier.stageSameCutCohostAlreadyPresentCandidate(caller, projection, existing, retained, semanticDigest, authority)
    internal fun mintImportSettlementWitnessAfterOuter(settlement: SelfOwnedNativeRoomSettlement, beforeOriginal: OriginalNativeHistorySnapshot, bodyResult: NativeOriginalHistoryBodyResult, invocation: NativeOriginalIntakeInvocation, lease: NativeOriginalRetainedLease): NativeOriginalImportSettlementWitness? = ancestryVerifier.mintImportSettlementWitnessAfterOuter(settlement, beforeOriginal, bodyResult, invocation, lease)
    internal suspend fun recordedNativePaymentStock(caller: TransactionView, original: RetainedCommandEvidence, stockProducers: Map<AggregateKey, StreamedProducerIdentityV2>): RetainedCommandEvidence? = checkpointReader.recordedNativePaymentStock(caller, original, stockProducers)
    internal suspend fun cashConfigurationOriginalSources(caller: TransactionView, operationId: OperationId): RuntimeHistoricalCashConfigurationSources? = checkpointReader.cashConfigurationOriginalSources(caller, operationId)
    internal suspend fun <T> withLegacyBusinessSources(caller: TransactionView, rootOperationId: OperationId, use: suspend (RuntimeLegacyBusinessSourceGraph) -> T): T? = checkpointReader.withLegacyBusinessSources(caller, rootOperationId, use)
    internal suspend fun hasOriginalPurchaseApprovalDeadline(caller: TransactionView, operationId: OperationId, deadline: UtcInstant): Boolean = checkpointReader.hasOriginalPurchaseApprovalDeadline(caller, operationId, deadline)
    internal suspend fun <T> withCurrentLegacyBusinessSources(caller: TransactionView, key: AggregateKey, use: suspend (RuntimeCurrentLegacyBusinessSources) -> T): T? = checkpointReader.withCurrentLegacyBusinessSources(caller, key, use)
    internal suspend fun foodCheckRejectedOriginalSources(caller: TransactionView, operationId: OperationId): RuntimeHistoricalFoodCheckRejectedSources? = checkpointReader.foodCheckRejectedOriginalSources(caller, operationId)
    internal suspend fun foodTableAssignmentRejectedOriginalSources(caller: TransactionView, operationId: OperationId): RuntimeHistoricalFoodTableAssignmentRejectedSources? = checkpointReader.foodTableAssignmentRejectedOriginalSources(caller, operationId)
    internal suspend fun foodPaymentAlreadyAppliedOriginalSources(caller: TransactionView, operationId: OperationId): RuntimeHistoricalFoodPaymentAlreadyAppliedSources? = checkpointReader.foodPaymentAlreadyAppliedOriginalSources(caller, operationId)
    internal suspend fun foodPaymentValueMismatchOriginalSources(caller: TransactionView, operationId: OperationId): RuntimeHistoricalFoodPaymentValueMismatchSources? = checkpointReader.foodPaymentValueMismatchOriginalSources(caller, operationId)
    internal suspend fun checkoutState(caller: TransactionView): RuntimeHistoryCheckoutState? = checkpointReader.checkoutState(caller)
    internal suspend fun requireBusinessParentUnmutated(caller: TransactionView) = checkpointReader.requireBusinessParentUnmutated(caller)
    internal suspend fun verifySettledOperationAbsence(id: OperationId) = checkpointReader.verifySettledOperationAbsence(id)
    internal suspend fun verifySettledHistoricalKey(table: RuntimeHistoryTableV2, key: ByteArray): Boolean = checkpointReader.verifySettledHistoricalKey(table, key)
    internal suspend fun verifySettledReservationAggregate(caller: TransactionView, key: AggregateKey, row: StoredAggregate?) = checkpointReader.verifySettledReservationAggregate(caller, key, row)
    internal suspend fun verifySettledRetainedOriginal(caller: TransactionView, operationId: OperationId, original: RetainedOriginalV2?) = checkpointReader.verifySettledRetainedOriginal(caller, operationId, original)
    internal suspend fun requireClosedRejectedSourceRead(caller: TransactionView) = checkpointReader.requireClosedRejectedSourceRead(caller)
    internal suspend fun foodCheckHistoryHead(): RuntimeHistoryHeadRowV2 = io.foodCheckHistoryHead()
    internal suspend fun historicalSourcePrefixCensus(through: Long): RoomHistoricalSourcePrefixCensus = io.historicalSourcePrefixCensus(through)
    internal suspend fun foodCheckHistoryEvent(sequence: Long): RuntimeHistoryEventRowV2 = io.foodCheckHistoryEvent(sequence)
    internal suspend fun checkpointOriginalEvent(caller: TransactionView, operationId: OperationId): RuntimeHistorySelectedEventV2? = checkpointReader.checkpointOriginalEvent(caller, operationId)
    internal suspend fun checkpointEvent(caller: TransactionView, sequence: Long): RuntimeHistorySelectedEventV2 = checkpointReader.checkpointEvent(caller, sequence)
    internal suspend fun verifySettledOriginalAncestry(query: NativeOriginalSettledAncestryQuery, retailInterpreters: Map<NativeOriginalDomain, NativeOriginalImportInterpreter>): Pair<NativeOriginalSettledAncestryVerification.Reason?, VerifiedSettledAncestryPoint?> = ancestryVerifier.verifySettledOriginalAncestry(query, retailInterpreters)
    internal suspend fun foodCheckHistoryVersion(sequence: Long, ordinal: Int): RuntimeHistoryRowVersionRowV2 = io.foodCheckHistoryVersion(sequence, ordinal)
    internal suspend fun checkpointReceiptEvents(caller: TransactionView, saleId: DomainId): List<RuntimeRetailCustomerReceiptEventLocator>? = checkpointReader.checkpointReceiptEvents(caller, saleId)
    internal suspend fun checkpointJournalExistedThrough(caller: TransactionView, operationId: OperationId, through: Long): Boolean = checkpointReader.checkpointJournalExistedThrough(caller, operationId, through)
    internal suspend fun checkpointJournalSequence(caller: TransactionView, operationId: OperationId): Long? = checkpointReader.checkpointJournalSequence(caller, operationId)
    internal suspend fun <T : Any> withCheckpointAfterThrough(caller: TransactionView, table: RuntimeHistoryTableV2, key: ByteArray, through: Long, consume: (RuntimeHistoryRowViewV2) -> T): T? = checkpointReader.withCheckpointAfterThrough(caller, table, key, through, consume)
    internal suspend fun checkpointVersionThrough(caller: TransactionView, table: RuntimeHistoryTableV2, key: ByteArray, through: Long): RuntimeHistoryRowVersionRowV2? = checkpointReader.checkpointVersionThrough(caller, table, key, through)
    internal suspend fun checkpointSpan(caller: TransactionView, key: RuntimeStateTreeKeyV1): RuntimeHistoryStateSpanV1? = checkpointReader.checkpointSpan(caller, key)
    internal suspend fun checkpointAggregateIdsAfter(caller: TransactionView, kind: String, after: DomainId?, maximum: Int): Pair<List<DomainId>, Boolean> = checkpointReader.checkpointAggregateIdsAfter(caller, kind, after, maximum)
    internal suspend fun checkpointClaimKeysAfter(caller: TransactionView, namespace: String, prefix: String, after: String?, maximum: Int): Pair<List<String>, Boolean> = checkpointReader.checkpointClaimKeysAfter(caller, namespace, prefix, after, maximum)
    internal suspend fun foodCheckHistoryChunk(sequence: Long, ordinal: Int): RuntimeHistoryChunkRowV2 = checkpointReader.foodCheckHistoryChunk(sequence, ordinal)
    internal suspend fun foodCheckHistoryTip(table: RuntimeHistoryTableV2, key: ByteArray): RuntimeHistoryRowTipRowV2 = io.foodCheckHistoryTip(table, key)
    internal suspend fun foodCheckHistoryCurrentRow(table: RuntimeHistoryTableV2, rowId: Long): NativeHistoryPhysicalRowV2 = io.foodCheckHistoryCurrentRow(table, rowId)
    internal suspend fun foodCheckHistoryCensus(): RoomFoodCheckNativeCensus = io.foodCheckHistoryCensus()
    internal suspend fun approvalIssuanceOrigins(): List<RuntimeApprovalIssuanceOrigin> = authVerifier.approvalIssuanceOrigins()
    internal suspend fun verifyApprovalRetirementHistory(value: ProtectedLocalActionApproval, event: LocalAuthEvent?): Long? = authVerifier.verifyApprovalRetirementHistory(value, event)
    internal fun beginApprovalRetirement(capture: RuntimeActionApprovalRetirementCapture) = captures.beginApprovalRetirement(capture)
    internal fun requireApprovalRetirementEvent(event: LocalAuthEvent) = captures.requireApprovalRetirementEvent(event)
    internal fun completeApprovalRetirement(capture: RuntimeActionApprovalRetirementCapture) = captures.completeApprovalRetirement(capture)
    internal fun beginSerialPublication(capture: RuntimeSerialPublicationRequestCapture) = captures.beginSerialPublication(capture)
    internal fun completeSerialPublication(capture: RuntimeSerialPublicationRequestCapture) = captures.completeSerialPublication(capture)
    internal fun requireSerialPublicationEvent(event: LocalAuthEvent) = captures.requireSerialPublicationEvent(event)
    internal fun captureMasterLifecycleEvidence(transaction: RoomLocalSecurityTransaction, value: RuntimeMasterLifecycleEvidenceV1, principal: LocalEmployeePrincipal, authorization: AuthorizedAction, facts: RoomLocalAuthorizationFacts, observed: RoomLocalAuthorizationObservation) = captures.captureMasterLifecycleEvidence(transaction, value, principal, authorization, facts, observed)
    internal suspend fun serialPublicationOrigins(actor: DomainId): List<RuntimeSerialPublicationRequestEvidenceV1> = authVerifier.serialPublicationOrigins(actor)
    internal suspend fun readSerialPublicationRequest(id: DomainId): RuntimeSerialPublicationRequestEvidenceV1? = authVerifier.readSerialPublicationRequest(id)
    internal fun beginApprovalUse(capture: RuntimeActionApprovalUseCapture) = captures.beginApprovalUse(capture)
    internal fun beginAuthentication(capture: RuntimeAuthenticationCapture) = captures.beginAuthentication(capture)
    internal fun captureProtectedImage(binding: ProtectedLocalBinding, plaintext: ByteArray) = captures.captureProtectedImage(binding, plaintext)
    internal fun beginSessionRevocation(capture: RuntimeSessionRevocationHistoryCapture) = captures.beginSessionRevocation(capture)
    internal fun completeSessionRevocation(capture: RuntimeSessionRevocationHistoryCapture) = captures.completeSessionRevocation(capture)
    internal fun beginEmployeePolicyUpdate(capture: RuntimeEmployeePolicyUpdateCapture) = captures.beginEmployeePolicyUpdate(capture)
    internal fun completeEmployeePolicyUpdate(capture: RuntimeEmployeePolicyUpdateCapture) = captures.completeEmployeePolicyUpdate(capture)
    internal fun beginEmployeeCreationCancellation(capture: RuntimeEmployeeCreationCancellationCapture) = captures.beginEmployeeCreationCancellation(capture)
    internal fun completeEmployeeCreationCancellation(capture: RuntimeEmployeeCreationCancellationCapture) = captures.completeEmployeeCreationCancellation(capture)
    internal fun beginAdministrationCancellation(capture: RuntimeAdministrationCancellationCapture) = captures.beginAdministrationCancellation(capture)
    internal fun completeAdministrationCancellation(capture: RuntimeAdministrationCancellationCapture) = captures.completeAdministrationCancellation(capture)
    internal fun originalCohostDeviceRevocationOrigin(principal: LocalEmployeePrincipal, before: LocalDeviceAdmission): LocalDeviceAdmission? = captures.originalCohostDeviceRevocationOrigin(principal, before)
    internal fun isAdditionalDeviceRevocationCaptureCandidate(principal: LocalEmployeePrincipal, operatorBefore: LocalDeviceAdmission, targetBefore: LocalDeviceAdmission): Boolean = captures.isAdditionalDeviceRevocationCaptureCandidate(principal, operatorBefore, targetBefore)
    internal fun beginDeviceRevocation(capture: RuntimeDeviceRevocationCapture) = captures.beginDeviceRevocation(capture)
    internal fun completeDeviceRevocation(capture: RuntimeDeviceRevocationCapture) = captures.completeDeviceRevocation(capture)
    internal fun beginAdditionalDeviceRevocation(capture: RuntimeAdditionalDeviceRevocationCapture) = captures.beginAdditionalDeviceRevocation(capture)
    internal fun completeAdditionalDeviceRevocation(capture: RuntimeAdditionalDeviceRevocationCapture) = captures.completeAdditionalDeviceRevocation(capture)
    internal fun beginEmployeeCreation(capture: RuntimeDelegatedEmployeeCreationCapture) = captures.beginEmployeeCreation(capture)
    internal fun completeEmployeeCreation(capture: RuntimeDelegatedEmployeeCreationCapture) = captures.completeEmployeeCreation(capture)
    internal fun beginEmployeeProvisioning(capture: RuntimeEmployeeProvisioningCapture) = captures.beginEmployeeProvisioning(capture)
    internal fun completeEmployeeProvisioning(capture: RuntimeEmployeeProvisioningCapture) = captures.completeEmployeeProvisioning(capture)
    internal fun beginEmployeePolicyActivation(capture: RuntimeEmployeePolicyActivationCapture) = captures.beginEmployeePolicyActivation(capture)
    internal fun completeEmployeePolicyActivation(capture: RuntimeEmployeePolicyActivationCapture) = captures.completeEmployeePolicyActivation(capture)
    internal fun beginDeviceAdmission(capture: RuntimeDeviceAdmissionCapture) = captures.beginDeviceAdmission(capture)
    internal fun completeDeviceAdmission(capture: RuntimeDeviceAdmissionCapture) = captures.completeDeviceAdmission(capture)
    internal fun completeAuthentication(capture: RuntimeAuthenticationCapture, denial: SessionTransitionDenial?, access: LocalAccessIssuance?, refresh: LocalRefreshIssuance?) = captures.completeAuthentication(capture, denial, access, refresh)
    internal fun recordDependency(fields: List<String>) = captures.recordDependency(fields)
    internal fun recordAggregate(key: AggregateKey, value: StoredAggregate?) = captures.recordAggregate(key, value)
    internal fun recordClaim(key: ClaimKey, value: DomainId?) = captures.recordClaim(key, value)
    internal fun originalBusinessPublications(caller: TransactionView, context: CoroutineContext): NativeCompanyBusinessPublicationSnapshot? = captures.originalBusinessPublications(caller, context)
    internal fun captureInstallation(snapshot: LocalBranchInstallationSnapshotV2, receipt: LocalBranchInstallationReceiptV2) = captures.captureInstallation(snapshot, receipt)
    internal fun captureNativeOriginal(plan: NativeOriginalImportPlan, projection: NativeOriginalProjection, provenance: NativeOriginalJournalProvenanceV1) = captures.captureNativeOriginal(plan, projection, provenance)
    internal fun captureFinalDeadlineNow(operation: OperationId, digest: PayloadDigest, deadline: UtcInstant, finalWall: UtcInstant) = captures.captureFinalDeadlineNow(operation, digest, deadline, finalWall)
}
