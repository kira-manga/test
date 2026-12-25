package com.ukkera.pos.database

import com.ukkera.pos.security.NativeHistoryCheckpointCommitmentV3
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Checkpoint state reads, settled-cut verification, historical/rejected-source readers,
 * and closed-source per-frame caches for [RoomRuntimeHistoryFrame].
 */
internal class RoomRuntimeHistoryCheckpointReader(
    private val frame: RoomRuntimeHistoryFrame,
) {
    internal var closedSourceReadDepth: Int = 0
        private set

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

    // Only the exact frame's existing guarded legacy callback can lend its
    // complete native data to a nested selector. No typed proof is lent.
    private var activeLegacyReader: RoomClosedRejectedOriginalSources? = null
    private var authenticatedParentCheckpoint: RuntimeHistoryStateCheckpoint? = null

    internal fun clearClosedSourceReadCaches() {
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

    internal fun clearAll() {
        clearClosedSourceReadCaches()
        authenticatedParentCheckpoint = null
        activeLegacyReader = null
    }

    private suspend fun checkpointStateRoot(): RuntimeStateTreeRootV1 {
        if (closedSourceReadDepth > 0) {
            cachedOriginalStateRoot?.let { return it }
            return RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(frame.originalParent)).also {
                cachedOriginalStateRoot = it
            }
        }
        return RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(frame.originalParent))
    }

    internal suspend fun readStateCheckpoint(parent: NativeHistoryRecordedHeadV2): RuntimeHistoryStateCheckpoint {
        historyShapeV2(frame.native.original.record.parent == parent)
        if (frame.entered) {
            frame.coroutineContext.ensureActive()
            frame.owner.requireFrame(frame, frame.connection)
            historyShapeV2(frame.connection.inTransaction())
            // The historical parent event is fixed for this writer transaction.
            // Each caller still authenticates its actual rows against this root.
            authenticatedParentCheckpoint?.let { return it }
        }
        // The rolled-back ancestry reader authenticates the event directly
        // without entering the writer transaction or populating its cache.
        val physical = frame.io.readPhysicalRow(
            RuntimeHistoryTableV2.EVENT,
            "rowid",
            " FROM main.runtime_history_event_v2 WHERE sequence=?",
            listOf(parent.historySequence),
        )
        try {
            val event = RuntimeHistoryRowViewV2(physical).event()
            try {
                return RuntimeHistoryCodecV2.authenticateCheckpoint(event, frame.native.original)
                    .also { if (frame.entered) authenticatedParentCheckpoint = it }
            } finally {
                event.header.fill(0)
            }
        } finally {
            physical.clear()
        }
    }

    internal suspend fun authenticatedEventHeader(sequence: Long, digest: PayloadDigest): RuntimeHistoryEventHeaderV2 {
        val physical = frame.io.readPhysicalRow(
            RuntimeHistoryTableV2.EVENT,
            "rowid",
            " FROM main.runtime_history_event_v2 WHERE sequence=?",
            listOf(sequence),
        )
        try {
            val event = RuntimeHistoryRowViewV2(physical).event()
            try {
                val header = event.checkedHeader()
                RuntimeHistoryCodecV2.authenticateCheckpointEvent(event, digest, header)
                val selectedRoot = NativeHistoryCheckpointCommitmentV3.requirePinnedRoot(
                    digest, event.header, event.encodedBytes, header.changeCount, header.chunkCount,
                )
                historyShapeV2(
                    header.checkpoint == RuntimeHistoryStateCheckpoint(
                        selectedRoot.digest, selectedRoot.byteLength, selectedRoot.profile,
                    ),
                )
                historyShapeV2(
                    header.sequence == sequence && header.scope == frame.scopeKey &&
                        header.storageId == frame.coordinates.storageInstanceId &&
                        header.assignmentId == frame.coordinates.assignmentId &&
                        header.originalAllocationDigest == frame.native.original.record.allocation.digest,
                )
                return header
            } finally {
                event.header.fill(0)
            }
        } finally {
            physical.clear()
        }
    }

    internal suspend fun retailCustomerReceiptEventMembership(
        caller: TransactionView,
        saleId: DomainId,
    ): List<RuntimeRetailCustomerReceiptEventLocator>? {
        frame.body()
        val actual = currentCoroutineContext()
        actual.ensureActive()
        check(
            actual == frame.coroutineContext && frame.connection.inTransaction() && frame.view === caller &&
                frame.writerActor != null && caller.scope == frame.coordinates.scope,
        )
        val retained = frame.owner.originalRecord
        val parent = frame.native.original.record.parent
        if (!frame.owner.permitsHeldResults || parent == null || frame.originalInvocation != null ||
            frame.originalLease != null || frame.originalStore != null ||
            frame.captures.slot !is FrameEvidenceSlot.None ||
            frame.captures.operationId != null || frame.captures.actorId != null ||
            frame.native.original.record.pending != null || frame.native.original.record.receipt == null ||
            frame.native.original.record.firstChild == null || frame.native.original.record.issuerAcknowledgement == null ||
            frame.native.original.lifetimeId != retained.lifetimeId || frame.native.original.recordDigest != retained.recordDigest ||
            frame.native.original.record.allocation.digest != retained.record.allocation.digest || parent != retained.record.parent ||
            parent.commandEpoch != frame.originalAuthority.epoch.value) return null
        if (frame.io.scalar("SELECT count(*) FROM runtime_history_capture_v2") != 0L ||
            frame.io.scalar("SELECT count(*) FROM runtime_history_write_frame_v2") != 1L) return null
        frame.io.requireEmptyImages()
        frame.body()
        check(currentCoroutineContext() == frame.coroutineContext && frame.view === caller)
        if (frame.owner.retailCustomerReceiptEventClassifier(frame) == null) return null
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        val rooted = RuntimeHistoryStateValues.readReceiptEvents(root, RoomRuntimeHistoryStateNodes(frame.connection), saleId)
        currentCoroutineContext().ensureActive()
        frame.body()
        val retainedAfterRead = frame.owner.originalRecord
        if (currentCoroutineContext() != frame.coroutineContext || frame.view !== caller || !frame.owner.permitsHeldResults ||
            frame.owner.retailCustomerReceiptEventClassifier(frame) == null ||
            frame.native.original.lifetimeId != retainedAfterRead.lifetimeId ||
            frame.native.original.recordDigest != retainedAfterRead.recordDigest ||
            frame.native.original.record.allocation.digest != retainedAfterRead.record.allocation.digest ||
            parent != retainedAfterRead.record.parent) return null
        val verified = frame.owner.verifyRetailCustomerReceiptEventMembership(frame, saleId, root, rooted)
        currentCoroutineContext().ensureActive()
        frame.body()
        val retainedAfterVerify = frame.owner.originalRecord
        if (currentCoroutineContext() != frame.coroutineContext || frame.view !== caller || !frame.owner.permitsHeldResults ||
            frame.owner.retailCustomerReceiptEventClassifier(frame) == null ||
            frame.native.original.lifetimeId != retainedAfterVerify.lifetimeId ||
            frame.native.original.recordDigest != retainedAfterVerify.recordDigest ||
            frame.native.original.record.allocation.digest != retainedAfterVerify.record.allocation.digest ||
            parent != retainedAfterVerify.record.parent) return null
        return verified
    }

    internal suspend fun financialOriginalSources(
        caller: TransactionView,
        operationId: OperationId,
    ): RuntimeHistoricalFinancialSources? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(frame, caller, operationId, activeLegacyReader)
        return try {
            reader.readFinancial()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            try { if (runtimeHistoryCaptureDiagnosticsEnabled()) reportRuntimeHistoryLoanFailure(failure) } catch (_: Throwable) {}
            null
        } finally {
            reader.clear()
            requireClosedRejectedSourceRead(caller)
        }
    }

    internal suspend fun recordedPaymentStock(
        caller: TransactionView,
        original: RetainedCommandEvidence,
        stockProducers: Map<AggregateKey, StreamedProducerIdentityV2>,
        interactiveStart: RecordedStartStockWritersV1?,
    ): RetainedCommandEvidence? {
        requireClosedRejectedSourceRead(caller)
        if (frame.nativeRecordedPaymentReader !== caller) check(frame.owner.operational)
        val reader = RoomClosedRejectedOriginalSources(
            frame, caller, original.operationId,
            sharedRecordedPaymentCache = recordedPaymentSharedCache,
        )
        closedSourceReadDepth++
        return try {
            reader.readRecordedPaymentStock(original, stockProducers, interactiveStart)
        } finally {
            closedSourceReadDepth--
            reader.clear()
            requireClosedRejectedSourceRead(caller)
        }
    }

    internal suspend fun nativeOriginalCaptureState(
        caller: TransactionView,
        domain: NativeOriginalDomain,
    ): RuntimeHistoryCheckoutState {
        val parent = requireNativeOriginalCut(caller, domain)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        return RuntimeHistoryCheckoutState(root, frame.checkpointPointNodes) {
            check(requireNativeOriginalCut(caller, domain) == parent)
        }
    }

    internal suspend fun requireNativeOriginalCut(
        caller: TransactionView,
        domain: NativeOriginalDomain,
    ): NativeHistoryRecordedHeadV2 {
        frame.requireNativeOriginalBody(caller, currentCoroutineContext())
        val retained = checkNotNull(frame.originalLease).retained
        check(
            frame.owner.operational && caller.scope == frame.coordinates.scope && frame.writerActor == null &&
                retained.command == domain.command && retained.domainProfile == domain.domainProfile &&
                frame.captures.slot !is FrameEvidenceSlot.NativeOriginal &&
                frame.captures.slot !is FrameEvidenceSlot.Command &&
                frame.captures.operationId == null && frame.captures.actorId == null &&
                frame.captures.finalDeadline == null && !frame.captures.finalDeadlineCaptured,
        )
        val parent = frame.authVerifier.requireProtectedAuthFrameActive()
        check(frame.io.scalar("SELECT count(*) FROM runtime_history_capture_v2") == 0L)
        frame.io.requireEmptyImages()
        return parent
    }

    internal suspend fun recordedNativePaymentStock(
        caller: TransactionView,
        original: RetainedCommandEvidence,
        stockProducers: Map<AggregateKey, StreamedProducerIdentityV2>,
    ): RetainedCommandEvidence? {
        check(frame.nativeRecordedPaymentReader == null && original.command == NativeOriginalDomain.RETAIL_PAYMENT_V3.command)
        val current = currentCoroutineContext()
        frame.requireNativeOriginalBody(caller, current)
        if (!frame.owner.operational) return null
        val lease = checkNotNull(frame.originalLease)
        val certificate = PhysicalCommittedStartProjectionV1.parse(lease.retained.certificate)
        check(
            certificate.scope == original.scope && certificate.command == original.command &&
                certificate.intentOperationId == original.operationId && certificate.intentSemanticDigest == original.semanticDigest &&
                certificate.originalActorId == original.originalActorId && certificate.journalHash == original.journalHash &&
                certificate.assignmentId == original.assignmentId && certificate.epoch == original.authorityEpoch &&
                certificate.sequence == original.sequence && certificate.resultDigest == original.resultHash &&
                certificate.recordedAt == original.recordedAt,
        )
        frame.nativeRecordedPaymentReader = caller
        try {
            return recordedPaymentStock(caller, original, stockProducers, interactiveStart = null)
        } finally {
            frame.nativeRecordedPaymentReader = null
        }
    }

    internal suspend fun cashConfigurationOriginalSources(
        caller: TransactionView,
        operationId: OperationId,
    ): RuntimeHistoricalCashConfigurationSources? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(frame, caller, operationId, activeLegacyReader)
        return try {
            reader.readCashConfigurationAncestor()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            try { if (runtimeHistoryCaptureDiagnosticsEnabled()) reportRuntimeHistoryLoanFailure(failure) } catch (_: Throwable) {}
            null
        } finally {
            reader.clear()
            requireClosedRejectedSourceRead(caller)
        }
    }

    internal suspend fun <T> withLegacyBusinessSources(
        caller: TransactionView,
        rootOperationId: OperationId,
        use: suspend (RuntimeLegacyBusinessSourceGraph) -> T,
    ): T? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(frame, caller, rootOperationId)
        val loan = RuntimeLegacySourceLoan { requireClosedRejectedSourceRead(caller) }
        return try {
            loan.read {
                val graph = reader.legacyBusinessGraph(loan) ?: return@read null
                val previous = activeLegacyReader
                activeLegacyReader = reader
                try { use(graph) } finally { activeLegacyReader = previous }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            try { if (runtimeHistoryCaptureDiagnosticsEnabled()) reportRuntimeHistoryLoanFailure(failure) } catch (_: Throwable) {}
            null
        } finally {
            loan.close()
            reader.clear()
            requireClosedRejectedSourceRead(caller)
        }
    }

    internal suspend fun hasOriginalPurchaseApprovalDeadline(
        caller: TransactionView,
        operationId: OperationId,
        deadline: UtcInstant,
    ): Boolean {
        requireClosedRejectedSourceRead(caller)
        if (!frame.owner.operational) return false
        val retained = (caller.originalForKernel(operationId) as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (!retained.committed || retained.code != "committed" || retained.nativeOriginalProvenance != null ||
            retained.operationId != operationId || retained.command != CommandKey("local.purchasing.order.approve", 1) ||
            retained.scope != frame.coordinates.scope || retained.assignmentId != frame.coordinates.assignmentId ||
            retained.authorityEpoch.value != frame.originalParent.commandEpoch) return false
        val id = DomainId(operationId.value)
        val record = frame.native.original.record
        val decision = record.finalDeadlineDecisions.singleOrNull { it.declaration.originalOperationId == id } ?: return false
        val selected = decision.scope == frame.coordinates.scope && decision.originalAllocationDigest == record.allocation.digest &&
            decision.child.installationGenesisDigest == frame.originalParent.installationGenesisDigest &&
            decision.child.historySequence <= frame.originalParent.historySequence &&
            (decision.child.historySequence < frame.originalParent.historySequence || decision.child == frame.originalParent) &&
            decision.child.commandEpoch == retained.authorityEpoch.value &&
            decision.child.commandSequence == retained.sequence.value && decision.child.commandDigest == retained.journalHash &&
            decision.declaration.originalRequestId == id && decision.declaration.originalRequestDigest == retained.semanticDigest &&
            decision.declaration.mustCommitBefore == deadline && decision.finalWall < deadline
        requireClosedRejectedSourceRead(caller)
        return selected
    }

    internal suspend fun <T> withCurrentLegacyBusinessSources(
        caller: TransactionView,
        key: AggregateKey,
        use: suspend (RuntimeCurrentLegacyBusinessSources) -> T,
    ): T? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(frame, caller, null)
        val loan = RuntimeLegacySourceLoan { requireClosedRejectedSourceRead(caller) }
        return try {
            loan.read {
                val selected = reader.currentLegacyBusinessGraph(loan, key) ?: return@read null
                val previous = activeLegacyReader
                activeLegacyReader = reader
                try { use(selected) } finally { activeLegacyReader = previous }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            try { if (runtimeHistoryCaptureDiagnosticsEnabled()) reportRuntimeHistoryLoanFailure(failure) } catch (_: Throwable) {}
            null
        } finally {
            loan.close()
            reader.clear()
            requireClosedRejectedSourceRead(caller)
        }
    }

    internal suspend fun foodCheckRejectedOriginalSources(
        caller: TransactionView,
        operationId: OperationId,
    ): RuntimeHistoricalFoodCheckRejectedSources? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(frame, caller, operationId)
        return try {
            reader.readFoodCheck()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } finally {
            reader.clear()
            requireClosedRejectedSourceRead(caller)
        }
    }

    internal suspend fun foodTableAssignmentRejectedOriginalSources(
        caller: TransactionView,
        operationId: OperationId,
    ): RuntimeHistoricalFoodTableAssignmentRejectedSources? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(frame, caller, operationId)
        return try {
            reader.readFoodTableAssignment()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } finally {
            reader.clear()
            requireClosedRejectedSourceRead(caller)
        }
    }

    internal suspend fun foodPaymentAlreadyAppliedOriginalSources(
        caller: TransactionView,
        operationId: OperationId,
    ): RuntimeHistoricalFoodPaymentAlreadyAppliedSources? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(frame, caller, operationId)
        return try {
            reader.readFoodPaymentAlreadyApplied()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } finally {
            reader.clear()
            requireClosedRejectedSourceRead(caller)
        }
    }

    internal suspend fun foodPaymentValueMismatchOriginalSources(
        caller: TransactionView,
        operationId: OperationId,
    ): RuntimeHistoricalFoodPaymentValueMismatchSources? {
        requireClosedRejectedSourceRead(caller)
        val reader = RoomClosedRejectedOriginalSources(frame, caller, operationId)
        return try {
            reader.readFoodPaymentValueMismatch()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } finally {
            reader.clear()
            requireClosedRejectedSourceRead(caller)
        }
    }

    internal suspend fun checkoutState(caller: TransactionView): RuntimeHistoryCheckoutState? {
        if (!frame.owner.operational) return null
        frame.body()
        if (frame.originalInvocation != null || frame.captures.operationId != null || frame.captures.actorId != null ||
            frame.captures.slot is FrameEvidenceSlot.Command || frame.captures.finalDeadline != null) return null
        requireClosedRejectedSourceRead(caller)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(frame.originalParent))
        return RuntimeHistoryCheckoutState(root, frame.checkpointPointNodes) {
            requireSettledSourceRead(caller, allowPreparedApproval = true)
            check(frame.owner.operational)
        }
    }

    internal suspend fun requireBusinessParentUnmutated(caller: TransactionView) {
        frame.body()
        check(
            frame.owner.rootedBusinessReads && frame.owner.operational && frame.view === caller &&
                frame.writerActor != null && caller.scope == frame.coordinates.scope &&
                frame.originalInvocation == null && frame.originalLease == null && frame.originalStore == null,
        )
        check(frame.io.scalar(commitPhaseBusinessCaptureSql) == 0L)
        check(frame.io.scalar(commitPhaseBusinessImageSql) == 0L)
    }

    private suspend fun requireSettledBusinessPointCut(
        caller: TransactionView,
        tables: Set<RuntimeHistoryTableV2>,
    ): NativeHistoryRecordedHeadV2 {
        check(
            frame.view === caller && frame.writerActor != null && caller.scope == frame.coordinates.scope &&
                frame.originalInvocation == null && frame.originalLease == null && frame.originalStore == null,
        )
        val parent = frame.authVerifier.requireSettledProtectedAuthLane(requireGloballyUnmutated = false)
        val tags = tables.joinToString(",") { it.tag.toString() }
        check(frame.io.scalar("SELECT EXISTS(SELECT 1 FROM runtime_history_capture_v2 WHERE tableTag IN ($tags))") == 0L)
        check(
            frame.io.scalar(
                tables.joinToString(" UNION ALL ", "SELECT EXISTS(", ")") {
                    "SELECT 1 FROM temp.`__rh_image_${it.tag}`"
                },
            ) == 0L,
        )
        return parent
    }

    internal suspend fun verifySettledOperationAbsence(id: OperationId) {
        val caller = checkNotNull(frame.view)
        val tables = setOf(RuntimeHistoryTableV2.OPERATION, RuntimeHistoryTableV2.JOURNAL)
        val parent = requireSettledBusinessPointCut(caller, tables)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        RuntimeHistoryStateValues.verifyRetainedOriginal(
            root, frame.checkpointPointNodes, frame.coordinates.scope, parent.historySequence, id, null,
        )
        check(requireSettledBusinessPointCut(caller, tables) == parent)
    }

    internal suspend fun verifySettledHistoricalKey(table: RuntimeHistoryTableV2, key: ByteArray): Boolean {
        check(table == RuntimeHistoryTableV2.OPERATION || table == RuntimeHistoryTableV2.AGGREGATE)
        val caller = checkNotNull(frame.view)
        val tables = setOf(table)
        val parent = requireSettledBusinessPointCut(caller, tables)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        val tip = frame.io.readTip(table, key)
        try {
            val state = RuntimeHistoryCheckoutState(root, frame.checkpointPointNodes) {
                check(requireSettledBusinessPointCut(caller, tables) == parent)
            }
            state.requireRowTip(table, key, tip)
            state.requireCut()
            return tip != null
        } finally {
            tip?.key?.fill(0)
        }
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
        val state = RuntimeHistoryCheckoutState(root, frame.checkpointPointNodes) {
            check(requireSettledBusinessPointCut(caller, tables) == parent)
        }
        state.requireAggregate(key, row)
        state.requireCut()
    }

    internal suspend fun verifySettledRetainedOriginal(
        caller: TransactionView,
        operationId: OperationId,
        original: RetainedOriginalV2?,
    ) {
        frame.body()
        if (!frame.owner.permitsHeldResults) return
        requireClosedRejectedSourceRead(caller)
        val parent = frame.originalParent
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(parent))
        RuntimeHistoryStateValues.verifyRetainedOriginal(
            root = root,
            nodes = frame.checkpointPointNodes,
            scope = frame.coordinates.scope,
            maxHistorySequence = parent.historySequence,
            operationId = operationId,
            original = original,
        )
        requireClosedRejectedSourceRead(caller)
        check(frame.originalParent == parent)
    }

    internal suspend fun requireClosedRejectedSourceRead(caller: TransactionView) =
        requireSettledSourceRead(caller, allowPreparedApproval = false)

    private suspend fun requireSettledSourceRead(caller: TransactionView, allowPreparedApproval: Boolean) {
        frame.body()
        frame.captures.requireNoApprovalRetirement()
        val actual = currentCoroutineContext()
        actual.ensureActive()
        val retained = frame.owner.originalRecord
        val nativeRead = frame.nativeRecordedPaymentReader === caller
        if (nativeRead) {
            check(frame.writerActor == null)
            frame.requireNativeOriginalBody(caller, actual)
        } else check(frame.writerActor != null && frame.originalInvocation == null && frame.originalLease == null && frame.originalStore == null)
        val approval = frame.captures.approvalUseCapture
        val approvalUnmodified = approval == null || (allowPreparedApproval && !nativeRead &&
            approval.issued.record.requestorId == frame.writerActor && approval.images.isEmpty() &&
            approval.consumed == null && approval.event == null && approval.consumedAt == null)
        check(
            actual == frame.coroutineContext && frame.connection.inTransaction() && frame.view === caller &&
                caller.scope == frame.coordinates.scope && frame.owner.permitsHeldResults &&
                frame.native.original.record.pending == null && frame.native.original.record.receipt != null &&
                frame.native.original.record.issuerAcknowledgement != null &&
                frame.native.original.record.firstChild != null && frame.native.original.record.parent != null &&
                frame.native.original.lifetimeId == retained.lifetimeId && frame.native.original.recordDigest == retained.recordDigest &&
                frame.native.original.record.allocation.digest == retained.record.allocation.digest &&
                frame.native.original.record.parent == retained.record.parent &&
                frame.originalParent.commandEpoch == frame.originalAuthority.epoch.value &&
                frame.captures.slot is FrameEvidenceSlot.None &&
                frame.captures.operationId == null && frame.captures.actorId == null &&
                frame.captures.throttleEvidence == null && approvalUnmodified && !frame.captures.approvalAttemptCompletion &&
                frame.captures.finalDeadline == null && !frame.captures.finalDeadlineCaptured,
        )
        if (closedSourceReadDepth == 0) {
            check(
                frame.io.scalar("SELECT count(*) FROM runtime_history_capture_v2") == 0L &&
                    frame.io.scalar("SELECT count(*) FROM runtime_history_write_frame_v2") == 1L,
            )
            frame.io.requireEmptyImages()
        }
    }

    internal suspend fun checkpointOriginalEvent(
        caller: TransactionView,
        operationId: OperationId,
    ): RuntimeHistorySelectedEventV2? {
        requireClosedRejectedSourceRead(caller)
        val root = checkpointStateRoot()
        val proof = frame.checkpointPointNodes.readPoint(root, RuntimeHistoryStateValues.originalKey(DomainId(operationId.value)))
        if (proof == RuntimeStateTreePointResultV1.Absent) {
            requireClosedRejectedSourceRead(caller)
            return null
        }
        val entry = (proof as RuntimeStateTreePointResultV1.Present).entry
        val selected = HistoryBinaryReaderV2(entry.unsafeValue(), RuntimeHistoryStateValues.ORIGINAL_VALUE_BYTES)
        val sequence = try { selected.long() } finally { selected.clear() }
        val event = checkpointEventInternal(sequence, root, frame.checkpointPointNodes)
        historyShapeV2(entry.unsafeValue().contentEquals(RuntimeHistoryStateValues.originalValue(event.header)))
        requireClosedRejectedSourceRead(caller)
        return event
    }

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
        val event = checkpointEventInternal(sequence, root, frame.checkpointPointNodes)
        if (closedSourceReadDepth > 0) {
            while (cachedCheckpointEvents.size >= 256) {
                cachedCheckpointEvents.remove(cachedCheckpointEvents.keys.first())
            }
            cachedCheckpointEvents[sequence] = event
        }
        requireClosedRejectedSourceRead(caller)
        return event
    }

    internal suspend fun checkpointEventInternal(
        sequence: Long,
        root: RuntimeStateTreeRootV1,
        nodes: RoomRuntimeHistoryStateNodes,
    ): RuntimeHistorySelectedEventV2 {
        val parent = frame.originalParent
        historyShapeV2(sequence in 1..parent.historySequence)
        val digest = if (sequence == parent.historySequence) parent.historyDigest else {
            val anchored = nodes.readPoint(root, RuntimeHistoryStateValues.eventKey(sequence))
                as? RuntimeStateTreePointResultV1.Present ?: error("Checkpoint event is missing")
            PayloadDigest(historyUtf8V2(anchored.entry.unsafeValue()))
        }
        val record = frame.native.original.record
        val attempt = checkNotNull(record.attempt).facts
        val event = frame.io.foodCheckHistoryEvent(sequence)
        try {
            val header = event.checkedHeader()
            RuntimeHistoryCodecV2.authenticateCheckpointEvent(event, digest, header)
            historyShapeV2(
                header.sequence == sequence && header.scope == frame.scopeKey &&
                    header.storageId == frame.coordinates.storageInstanceId &&
                    header.bindingDigest == record.allocation.originalNativeBindingDigest &&
                    header.originalAllocationDigest == record.allocation.digest &&
                    header.definitionDigest == record.definition?.definitionDigest &&
                    header.installationAttemptId == attempt.issuedAttemptId &&
                    header.installationAttemptSequence == attempt.attemptSequence &&
                    header.assignmentId == frame.coordinates.assignmentId &&
                    header.installationGenesisDigest == parent.installationGenesisDigest,
            )
            return RuntimeHistorySelectedEventV2(header, digest, event.encodedBytes)
        } finally {
            event.header.fill(0)
        }
    }

    internal suspend fun checkpointReceiptEvents(
        caller: TransactionView,
        saleId: DomainId,
    ): List<RuntimeRetailCustomerReceiptEventLocator>? {
        requireClosedRejectedSourceRead(caller)
        if (frame.owner.retailCustomerReceiptEventClassifier(frame) == null) return null
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(frame.originalParent))
        val events = RuntimeHistoryStateValues.readReceiptEvents(root, RoomRuntimeHistoryStateNodes(frame.connection), saleId)
        requireClosedRejectedSourceRead(caller)
        check(frame.owner.retailCustomerReceiptEventClassifier(frame) != null)
        return events
    }

    internal suspend fun checkpointJournalExistedThrough(
        caller: TransactionView,
        operationId: OperationId,
        through: Long,
    ): Boolean {
        historyShapeV2(through in 1..frame.originalParent.historySequence)
        val sequence = checkpointJournalSequence(caller, operationId) ?: return false
        return sequence <= through
    }

    internal suspend fun checkpointJournalSequence(caller: TransactionView, operationId: OperationId): Long? {
        requireClosedRejectedSourceRead(caller)
        val root = checkpointStateRoot()
        val proof = frame.checkpointPointNodes.readPoint(root, RuntimeHistoryStateValues.journalOperationKey(operationId))
        val existed = when (proof) {
            RuntimeStateTreePointResultV1.Absent -> null
            is RuntimeStateTreePointResultV1.Present -> {
                val value = HistoryBinaryReaderV2(proof.entry.unsafeValue(), 8)
                try {
                    val sequence = value.long()
                    value.end()
                    historyShapeV2(sequence in 1..frame.originalParent.historySequence)
                    sequence
                } finally {
                    value.clear()
                }
            }
        }
        requireClosedRejectedSourceRead(caller)
        return existed
    }

    internal suspend fun <T : Any> withCheckpointAfterThrough(
        caller: TransactionView,
        table: RuntimeHistoryTableV2,
        key: ByteArray,
        through: Long,
        consume: (RuntimeHistoryRowViewV2) -> T,
    ): T? {
        val version = checkpointVersionThrough(caller, table, key, through) ?: return null
        try {
            if (version.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag) return null
            val result = frame.withHistoryAfter(version, frame.scopeKey, consume)
            requireClosedRejectedSourceRead(caller)
            return result
        } finally {
            version.key.fill(0)
        }
    }

    internal suspend fun checkpointVersionThrough(
        caller: TransactionView,
        table: RuntimeHistoryTableV2,
        key: ByteArray,
        through: Long,
    ): RuntimeHistoryRowVersionRowV2? {
        requireClosedRejectedSourceRead(caller)
        historyShapeV2(RuntimeHistoryStateValues.hasVersions(table) && through in 1..frame.originalParent.historySequence)
        RuntimeHistoryRowCodecV2.requireKey(table, key)
        val root = checkpointStateRoot()
        if (closedSourceReadDepth > 0) {
            val lookupKey = CheckpointVersionKey(table.tag, key)
            val cached = latestVersionByKey.remove(lookupKey)
            val latest = if (cached != null) {
                latestVersionByKey[cached.storedKey] = cached
                cached.version
            } else {
                val loaded = loadVerifiedCheckpointVersion(root, table, key, frame.originalParent.historySequence)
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
        val selected = frame.checkpointPointNodes.lastInRange(root, RuntimeHistoryStateValues.versionsThrough(key, through))
            ?: return null
        val position = RuntimeStateTreeKeyDecoderV1.decode(selected.key)
        historyShapeV2(position.namespace == RuntimeStateTreeNamespaceV1.HISTORICAL_VERSION && position.fields.size == 3)
        val sequence = (position.fields[1] as? RuntimeStateTreeKeyFieldV1.Int64)?.value ?: error("Checkpoint sequence missing")
        val ordinal = (position.fields[2] as? RuntimeStateTreeKeyFieldV1.Int64)?.value ?: error("Checkpoint ordinal missing")
        historyShapeV2(sequence in 1..through && ordinal in 0L until RuntimeHistoryProfileV2.MAX_CHANGES.toLong())
        val version = frame.io.foodCheckHistoryVersion(sequence, ordinal.toInt())
        try {
            historyShapeV2(
                version.tableTag == table.tag && version.key.contentEquals(key) &&
                    selected.key == RuntimeHistoryStateValues.versionKey(version.key, version.sequence, version.ordinal) &&
                    selected.unsafeValue().contentEquals(RuntimeHistoryStateValues.versionValue(version)),
            )
            return version
        } catch (failure: Throwable) {
            version.key.fill(0)
            throw failure
        }
    }

    internal suspend fun checkpointSpan(caller: TransactionView, key: RuntimeStateTreeKeyV1): RuntimeHistoryStateSpanV1? {
        requireClosedRejectedSourceRead(caller)
        val decoded = RuntimeStateTreeKeyDecoderV1.decode(key)
        historyShapeV2(
            decoded.fields.size == 1 && decoded.namespace in setOf(
                RuntimeStateTreeNamespaceV1.AGGREGATE_KIND_SPAN,
                RuntimeStateTreeNamespaceV1.CLAIM_NAMESPACE_SPAN,
                RuntimeStateTreeNamespaceV1.TABLE_SPAN,
            ),
        )
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(frame.originalParent))
        val span = when (val point = frame.checkpointPointNodes.readPoint(root, key)) {
            RuntimeStateTreePointResultV1.Absent -> null
            is RuntimeStateTreePointResultV1.Present -> RuntimeHistoryStateValues.decodeSpan(point.entry.unsafeValue())
        }
        historyShapeV2(
            span == null || span.firstInsert <= frame.originalParent.historySequence &&
                span.lastDelete <= frame.originalParent.historySequence,
        )
        requireClosedRejectedSourceRead(caller)
        return span
    }

    internal suspend fun checkpointAggregateIdsAfter(
        caller: TransactionView,
        kind: String,
        after: DomainId?,
        maximum: Int,
    ): Pair<List<DomainId>, Boolean> {
        requireClosedRejectedSourceRead(caller)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(frame.originalParent))
        val page = RuntimeHistoryStateValues.aggregateKeys(root, RoomRuntimeHistoryStateNodes(frame.connection), kind, after, maximum)
        requireClosedRejectedSourceRead(caller)
        return page.keys.map { it.id } to (page.nextAfter != null)
    }

    internal suspend fun checkpointClaimKeysAfter(
        caller: TransactionView,
        namespace: String,
        prefix: String,
        after: String?,
        maximum: Int,
    ): Pair<List<String>, Boolean> {
        requireClosedRejectedSourceRead(caller)
        val root = RuntimeHistoryStateValues.requireRoot(readStateCheckpoint(frame.originalParent))
        val page = RuntimeHistoryStateValues.claimKeys(root, RoomRuntimeHistoryStateNodes(frame.connection), namespace, prefix, after, maximum)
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
            val loaded = frame.io.foodCheckFixedPhysical(
                RuntimeHistoryTableV2.CHUNK,
                " FROM runtime_history_chunk_v2 WHERE sequence=? AND ordinal=?",
                listOf(sequence, ordinal),
            ) { it.chunk() }
            while (cachedHistoryChunks.size >= 16) {
                val oldestKey = cachedHistoryChunks.keys.first()
                cachedHistoryChunks.remove(oldestKey)?.bytes?.fill(0)
            }
            cachedHistoryChunks[key] = loaded.copy(bytes = loaded.bytes.copyOf())
            return loaded
        }
        return frame.io.foodCheckFixedPhysical(
            RuntimeHistoryTableV2.CHUNK,
            " FROM runtime_history_chunk_v2 WHERE sequence=? AND ordinal=?",
            listOf(sequence, ordinal),
        ) { it.chunk() }
    }
}
