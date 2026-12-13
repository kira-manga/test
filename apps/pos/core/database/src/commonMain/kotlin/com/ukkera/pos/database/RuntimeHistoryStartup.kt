package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.time.TimeSource

/** Original startup decisions over the actual native custody: rollback-pager recovery,
 * complete typed original traversal, actual read close/native reobservation, then admission
 * for the native adapter's one Room pool. No missing-file recreation, schema migration,
 * pending-guess or supplied health callback. An already native-settled C1 missing only its
 * issuer ACK has a separate explicit completion route after the full scan. A retained pending
 * original C1 is irreversibly fenced BEFORE the pager/read and may be positively classified
 * only by that complete original scan. Neither path admits Room before ACK or promotes
 * reconciliation into RUN. Ready retains the original closed-scan admission; it does not
 * acquire a native driver, open Room or replace the original custody. */
internal object RuntimeHistoryStartup {
    sealed interface Selection {
        class Allocation(val original: OriginalNativeHistorySnapshot): Selection
        class Ready(val admission: RoomOriginalHistoryAdmission): Selection
        class AcknowledgementPending(val original: OriginalNativeHistorySnapshot): Selection
        class Held(
            val holds: Set<RuntimeHistoryReadHold>,
            val heldFinitePurchaseApprovalSource: RuntimeHistoryHeldSourceSnapshot? = null,
        ): Selection
    }

    suspend fun select(custody: SelfOwnedNativeHistoryCustody,
        producer: RuntimeHistoryBusinessProducer? = null, stockCodec: StockCanonicalProjectionV2? = null): Selection {
        val observed = custody.snapshotOriginal()
        val record = observed.record
        // Recover an eligible pending order before taking the normal authoritative audit.
        val original = if (record.pending?.ordinarySubmission in setOf(NativeOrdinaryRoomSubmission.RESERVED,
                NativeOrdinaryRoomSubmission.SUBMISSION_ALLOWED) &&
            record.nativeDatabase != null && record.parent != null && record.firstChild != null &&
            record.receipt != null && record.issuerAcknowledgement != null &&
            record.attempt?.phase == NativeHistoryAttemptPhaseV2.COMPLETED &&
            record.roleIntent?.role == NativeHistoryDesiredRoleV2.RUN &&
            record.retiredAttempts.all { it.issuerRetirementDigest != null }) {
            recoverNormalPendingOrder(custody, observed, producer, stockCodec) ?: return unresolvedOriginal()
        } else observed
        if(original.record.nativeDatabase==null) {
            check(original.record.parent==null && original.record.pending==null && original.record.attempt==null)
            return Selection.Allocation(original)
        }
        val pendingOriginal = original.record.parent == null && original.record.firstChild == null && original.record.receipt == null &&
            original.record.pending?.child?.historySequence == 1L &&
            original.record.attempt?.phase in setOf(NativeHistoryAttemptPhaseV2.NATIVE_PENDING, NativeHistoryAttemptPhaseV2.RETIRING) &&
            original.record.retiredAttempts.all { it.issuerRetirementDigest != null }
        // Before-submission/missing-file/rolled-back and unjoined later histories remain held.
        // The one positive extension is the EXACT already-retained native pending original C1.
        if(!pendingOriginal && (original.record.firstChild==null || original.record.receipt==null))
            return Selection.Held(setOf(RuntimeHistoryReadHold.ORIGINAL_INSTALLATION_NATIVE_COMPLETION_UNRESOLVED))
        val initialAndroidReopen = original.nativeOriginalBinding is SelfOwnedNativeBindingV1 &&
            original.record.parent?.commandSequence == 0L && original.record.pending == null &&
            original.record.issuerAcknowledgement != null
        // Pager recovery already completes and reobserves its actual native close.
        // For initial Android reopen, finish it before the watched typed scan.
        if (initialAndroidReopen) custody.recoverOriginalRollbackPager()
        var projection: RuntimeRetailCustomerReceiptMembershipBuilder? = null
        var read: SelfOwnedNativeHistoryReadSession? = null
        var closeStarted = false

        suspend fun <T> withStartupCleanup(inWatchedRoom: Boolean, block: suspend () -> T): T = try {
            block()
        } catch (failure: Throwable) {
            try { reportRuntimeHistoryLoanFailure(failure) }
            catch (_: Throwable) { /* Diagnostics cannot change mandatory denial/cleanup. */ }
            withContext(NonCancellable) {
                // The independent DATA handles must park before an original read close.
                // A finished build park is never repeated; a prepare attempt has its own
                // cleanup park. The native lifetime retains final artifact/key disposal.
                try { projection?.abort(inWatchedRoom = inWatchedRoom) } catch (cleanup: Throwable) {
                    if (cleanup !== failure) failure.addSuppressed(cleanup)
                }
                val unfinished=read
                if(unfinished!=null && !closeStarted) {
                    closeStarted=true
                    try { unfinished.closeOriginalRead() } catch (cleanup: Throwable) {
                        if (cleanup !== failure) failure.addSuppressed(cleanup)
                    }
                }
                try { custody.denyDataUse() } catch (cleanup: Throwable) {
                    if (cleanup !== failure) failure.addSuppressed(cleanup)
                }
            }
            throw failure
        }

        suspend fun discard() {
            // The native owner must drain this invocation before terminal custody close.
            custody.denyDataUse()
            projection?.abort(inWatchedRoom = true)
        }

        suspend fun readClosedAudit(): ClosedAudit {
            if (pendingOriginal) custody.fenceOriginalPendingInstallation()
            if (!initialAndroidReopen) custody.recoverOriginalRollbackPager()
            val session=custody.openOriginalReadOnly(); read=session
            if (initialAndroidReopen) {
                check(session.original.lifetimeId == original.lifetimeId &&
                    session.original.recordDigest == original.recordDigest &&
                    session.original.record.nativeDatabase == original.record.nativeDatabase)
            }
            val classifier = producer?.retailCustomerReceiptEventClassifier
            // A scan before issuer ACK can recover C1 but cannot admit Room. The native
            // lifetime permits one index construction, reserved for the fresh post-ACK scan.
            val factory: (suspend (RuntimeHistoryColdMemory) -> RuntimeRetailCustomerReceiptMembershipBuilder)? =
                if (!pendingOriginal && session.original.record.issuerAcknowledgement != null &&
                    classifier != null && stockCodec != null) { memory ->
                    RuntimeRetailCustomerReceiptMembershipBuilder.create(custody, session, classifier, memory)
                        .also { projection = it }
                } else null
            val scanStarted = if (retainedOriginalReadProfileEnabled()) TimeSource.Monotonic.markNow() else null
            val selected=if(pendingOriginal) RuntimeHistoryScanner.scanFencedPendingOriginal(session)
                else RuntimeHistoryScanner.scanOriginal(session, producer, stockCodec, factory)
            val heldOnlyFiniteApprovalUnavailable = !pendingOriginal &&
                selected.holds == setOf(RuntimeHistoryReadHold.FINITE_PURCHASE_APPROVAL_FINAL_DECISION_UNAVAILABLE)
            if (!pendingOriginal && (selected.holds.isEmpty() || heldOnlyFiniteApprovalUnavailable)) {
                val scanNanos = scanStarted?.elapsedNow()?.inWholeNanoseconds
                val checkpointStarted = scanStarted?.let { TimeSource.Monotonic.markNow() }
                val initial = session.readInitialCheckpoint()
                try {
                    val (root, nodes) = requireSettledCheckpoint(session, initial)
                    historyShapeV2(
                        RuntimeHistoryStateValues.protectedMemberCount(root, nodes, RuntimeHistoryTableV2.ACCOUNT) == selected.accountCount &&
                            RuntimeHistoryStateValues.protectedMemberCount(root, nodes, RuntimeHistoryTableV2.ADMISSION) == selected.admissionCount,
                    )
                    if (selected.holds.isEmpty()) {
                        selected.retailCustomerReceiptCrosswalk?.verifyAgainstSettledCheckpoint(session, root, nodes)
                    }
                } finally { initial?.clear() }
                if (checkpointStarted != null) try {
                    val events = checkNotNull(session.original.record.parent).historySequence
                    reportRetainedOriginalReadProfile("POS_CHECKPOINT_REOPEN events=$events " +
                        "audit_ns=$scanNanos boundary_ns=${checkpointStarted.elapsedNow().inWholeNanoseconds}")
                } catch (_: Throwable) { /* Observation cannot affect admission. */ }
            }
            closeStarted=true
            val closed=withContext(NonCancellable) { session.closeOriginalRead() }
            read = null
            return ClosedAudit(session.original, selected, closed)
        }

        suspend fun settle(audit: ClosedAudit): Selection {
            val selected = audit.selection
            val after=custody.reobserveAfterActualClose(audit.close)
            check(after.recordDigest==audit.original.recordDigest && after.lifetimeId==audit.original.lifetimeId &&
                after.record.nativeDatabase==audit.original.record.nativeDatabase)
            return if(pendingOriginal && selected.holds == setOf(
                    RuntimeHistoryReadHold.ORIGINAL_INSTALLATION_NATIVE_COMPLETION_UNRESOLVED,
                    RuntimeHistoryReadHold.ORIGINAL_INSTALLATION_ISSUER_TERMINAL_JOIN_UNRESOLVED)) {
                check(selected.recordDigest == after.recordDigest && after.record.pending?.child?.historySequence == 1L &&
                    after.record.attempt?.phase == NativeHistoryAttemptPhaseV2.RETIRING)
                val settled=custody.settleOriginalPendingInstallation(after,SelfOwnedInstallationChild(selected.receipt,selected.firstChild))
                // Native settlement only; ACK remains explicit. No SQL replay or RUN grant.
                Selection.AcknowledgementPending(settled)
            } else if(selected.holds == setOf(RuntimeHistoryReadHold.ORIGINAL_INSTALLATION_ISSUER_TERMINAL_JOIN_UNRESOLVED) &&
                after.record.issuerAcknowledgement == null && after.record.pending == null &&
                after.record.parent?.historySequence == 1L &&
                after.record.attempt?.phase == NativeHistoryAttemptPhaseV2.COMPLETED &&
                after.record.retiredAttempts.all { it.issuerRetirementDigest != null }) {
                // The full scanner, not receipt/count/metadata shortcuts, established all
                // C1 seed/lineage/relationship semantics. Native still owns the exact
                // post-close capability and must independently check its retained COMMIT.
                check(selected.recordDigest == after.recordDigest &&
                    selected.receipt.digest == after.record.receipt?.digest &&
                    selected.receipt.genesis == after.record.receipt?.genesis)
                custody.prepareOriginalAcknowledgementRecovery(after)
                Selection.AcknowledgementPending(after)
            } else if(selected.holds.isNotEmpty()) {
                custody.completeOriginalReadDelivery(after)
                val heldSource = selected.heldFinitePurchaseApprovalSource?.takeIf {
                    selected.holds == setOf(RuntimeHistoryReadHold.FINITE_PURCHASE_APPROVAL_FINAL_DECISION_UNAVAILABLE) &&
                        it.originalRecordDigest == after.recordDigest &&
                        after.record.issuerAcknowledgement != null &&
                        after.record.roleIntent?.role == NativeHistoryDesiredRoleV2.RUN
                }
                Selection.Held(selected.holds, heldSource)
            } else {
                // Reopen only the independently owned DATA after the genuine original
                // read-close/reobservation. This is not a promotion of source scratch.
                val membership = selected.retailCustomerReceiptMembership
                membership?.index?.prepareAfterClosedRead(custody, after)
                val admission=RoomOriginalHistoryAdmission.afterClosedScan(selected,after)
                custody.admitOriginalRoomAfterClosedRead(after, membership?.index?.nativeData)
                Selection.Ready(admission)
            }
        }

        // Each bounded native read/workspace batch and each bounded receipt-membership
        // operation gets its own fixed 30s native watchdog instead of sharing one
        // cumulative deadline across arbitrarily many historical sales. No SQLite handle
        // crosses this boundary; settle reobserves the exact actual close and completes
        // every authority check inside a watched Room invocation before returning admission.
        val audit = withStartupCleanup(inWatchedRoom = false) { readClosedAudit() }
        return try {
            custody.runRoomWork(block = { withStartupCleanup(inWatchedRoom = true) { settle(audit) } }, discard = { discard() })
        } catch (failure: Throwable) {
            // Also cover cancellation between the closed read and watched settlement.
            withContext(NonCancellable) {
                try { custody.denyDataUse() } catch (cleanup: Throwable) {
                    if (cleanup !== failure) failure.addSuppressed(cleanup)
                }
            }
            throw failure
        }
    }

    private class ClosedAudit(
        val original: OriginalNativeHistorySnapshot,
        val selection: RuntimeHistoryReadSelection,
        val close: SelfOwnedNativeHistoryReadClosed,
    )

    /**
     * HELD internal settled-checkpoint retail cashier preview startup, reachable only from the
     * separately named preview Master entry; [select] remains the regular full-audit default.
     * Before admission it requires an existing, native-settled, issuer-acknowledged original with
     * a COMPLETED attempt, every retirement digested and the RUN role intent. The native owner may
     * first resolve its reserved ordinary order or settle its exact witnessed child. Other pending
     * kinds, unacknowledged installations and non-RUN roles stay held. The
     * installed receipt classifier and stock codec are required. Admission is ONLY
     * [RuntimeHistoryCheckpointLedgerVerifier.admitSettledCheckpointForRetailCashierPreview]:
     * the bounded checkpoint read, exact verification, actual watched close and all-ledger native
     * reobservation. A failure there propagates; there is no full-audit or raw fallback.
     */
    suspend fun selectSettledCheckpointRetailCashierPreview(custody: SelfOwnedNativeHistoryCustody,
        producer: RuntimeHistoryBusinessProducer?, stockCodec: StockCanonicalProjectionV2?): Selection {
        val original = custody.snapshotOriginal()
        val record = original.record
        if (record.nativeDatabase == null || record.parent == null || record.firstChild == null ||
            record.receipt == null || record.attempt?.phase != NativeHistoryAttemptPhaseV2.COMPLETED ||
            !record.retiredAttempts.all { it.issuerRetirementDigest != null })
            return Selection.Held(setOf(RuntimeHistoryReadHold.ORIGINAL_INSTALLATION_NATIVE_COMPLETION_UNRESOLVED))
        if (record.issuerAcknowledgement == null)
            return Selection.Held(setOf(RuntimeHistoryReadHold.ORIGINAL_INSTALLATION_ISSUER_TERMINAL_JOIN_UNRESOLVED))
        // STOP/UNKNOWN/absent role intent: not preview-eligible. No read hold is claimed.
        if (record.roleIntent?.role != NativeHistoryDesiredRoleV2.RUN) return Selection.Held(emptySet())
        val classifier = producer?.retailCustomerReceiptEventClassifier
        if (classifier == null || stockCodec == null)
            return Selection.Held(setOf(RuntimeHistoryReadHold.STOCK_CANONICAL_CODEC_AND_ORIGINAL_PRODUCER_UNJOINED))
        if (record.pending != null && recoverOrdinaryPendingChild(custody, original, reservation = true) == null)
            return unresolvedOriginal()
        val (verified, admission) =
            RuntimeHistoryCheckpointLedgerVerifier.admitSettledCheckpointForRetailCashierPreview(custody, classifier)
        check(admission.retailCashierPreview && admission.permitsOperationalOpen && admission.checkpointAdmitted &&
            verified.receiptMembership != null && admission.original.recordDigest == verified.originalRecordDigest)
        return Selection.Ready(admission)
    }

    /**
     * Explicit O(1) settled-checkpoint operational startup for clean, settled, issuer-acknowledged
     * RUN stores with an installed receipt classifier and stock codec (#681 / #280).
     *
     * Verifies schema, branch_authority, zero stray sequence tails, OS-signed RuntimeStateTreeRootV1,
     * all four external company ledgers, and receipt membership root in O(1), admitting Room with
     * `rootedBusinessReads = true` and `retailCashierPreview = false`. Any schema, boundary, root,
     * company-ledger, or receipt-membership violation fails closed immediately; uninitialized stores
     * (`commandSequence == 0` / missing stock activation), pending/unacknowledged states, and stores
     * with purchasing-order history (for #279 FPH-010 held-source classification) fall back cleanly
     * to the full audited [select] route.
     */
    suspend fun selectSettledCheckpointOperational(custody: SelfOwnedNativeHistoryCustody,
        producer: RuntimeHistoryBusinessProducer?, stockCodec: StockCanonicalProjectionV2?): Selection {
        val observed = custody.snapshotOriginal()
        val record = observed.record
        val original = if (record.pending?.ordinarySubmission in setOf(NativeOrdinaryRoomSubmission.RESERVED,
                NativeOrdinaryRoomSubmission.SUBMISSION_ALLOWED) &&
            record.nativeDatabase != null && record.parent != null && record.firstChild != null &&
            record.receipt != null && record.issuerAcknowledgement != null &&
            record.attempt?.phase == NativeHistoryAttemptPhaseV2.COMPLETED &&
            record.roleIntent?.role == NativeHistoryDesiredRoleV2.RUN &&
            record.retiredAttempts.all { it.issuerRetirementDigest != null }) {
            recoverNormalPendingOrder(custody, observed, producer, stockCodec) ?: return unresolvedOriginal()
        } else observed
        val operationalClassifier = producer?.retailCustomerReceiptEventClassifier
        val settledOperationalEligible = original.record.nativeDatabase != null &&
            original.record.pending == null &&
            (original.record.parent?.commandSequence ?: 0L) > 0L &&
            original.record.firstChild != null &&
            original.record.receipt != null &&
            original.record.issuerAcknowledgement != null &&
            original.record.attempt?.phase == NativeHistoryAttemptPhaseV2.COMPLETED &&
            original.record.retiredAttempts.all { it.issuerRetirementDigest != null } &&
            original.record.roleIntent?.role == NativeHistoryDesiredRoleV2.RUN &&
            operationalClassifier != null &&
            stockCodec != null
        if (settledOperationalEligible) {
            val checkpointAdmitted = RuntimeHistoryCheckpointLedgerVerifier.tryAdmitSettledCheckpointForOperational(
                custody,
                checkNotNull(operationalClassifier),
            )
            if (checkpointAdmitted != null) {
                val (verified, admission) = checkpointAdmitted
                check(!admission.retailCashierPreview && admission.permitsOperationalOpen &&
                    admission.checkpointAdmitted && verified.receiptMembership != null &&
                    admission.original.recordDigest == verified.originalRecordDigest)
                return Selection.Ready(admission)
            }
        }
        return select(custody, producer, stockCodec)
    }

    private fun unresolvedOriginal() =
        Selection.Held(setOf(RuntimeHistoryReadHold.ORIGINAL_INSTALLATION_NATIVE_COMPLETION_UNRESOLVED))

    private suspend fun recoverNormalPendingOrder(
        custody: SelfOwnedNativeHistoryCustody,
        original: OriginalNativeHistorySnapshot,
        producer: RuntimeHistoryBusinessProducer?,
        stockCodec: StockCanonicalProjectionV2?,
    ): OriginalNativeHistorySnapshot? {
        val pending = checkNotNull(original.record.pending)
        if (pending.ordinarySubmission != NativeOrdinaryRoomSubmission.SUBMISSION_ALLOWED)
            return recoverOrdinaryPendingChild(custody, original, reservation = false)
        val witnessed = selectWitnessedPendingOrder(custody) ?: return null
        historyShapeV2(witnessed.recordDigest == original.recordDigest && witnessed.child == pending.child)
        if (witnessed.action == SecurityAction.ORDER_CREATE)
            return recoverOrdinaryPendingChild(custody, original, reservation = false)
        if (witnessed.action != SecurityAction.COLLECTION_BEGIN || producer == null || stockCodec == null) return null
        val audited = RuntimeAuditedPendingBegin.verify(custody, original, witnessed, producer, stockCodec) ?: return null
        val recovered = settleWitnessedPendingOrder(custody, reservation = false, auditedBegin = audited) ?: return null
        historyShapeV2(recovered.record.pending == null && recovered.record.parent == pending.child)
        return recovered
    }

    private suspend fun recoverOrdinaryPendingChild(
        custody: SelfOwnedNativeHistoryCustody,
        original: OriginalNativeHistorySnapshot,
        reservation: Boolean,
    ): OriginalNativeHistorySnapshot? {
        val pending = checkNotNull(original.record.pending)
        val recovered = when (pending.ordinarySubmission) {
            NativeOrdinaryRoomSubmission.RESERVED -> custody.abandonUnsubmittedOrdinaryRoomChild()
            NativeOrdinaryRoomSubmission.SUBMISSION_ALLOWED -> settleWitnessedPendingOrder(custody, reservation)
            NativeOrdinaryRoomSubmission.UNSUPPORTED -> null
        } ?: return null
        val expectedParent = if (pending.ordinarySubmission == NativeOrdinaryRoomSubmission.RESERVED)
            original.record.parent else pending.child
        historyShapeV2(recovered.record.pending == null && recovered.record.parent == expectedParent)
        return recovered
    }

    suspend fun requireFirstRoomOpen(custody: SelfOwnedNativeHistoryCustody) {
        val original=custody.snapshotOriginal()
        check(original.record.nativeDatabase==null && original.record.parent==null && original.record.pending==null &&
            original.record.attempt?.phase==NativeHistoryAttemptPhaseV2.SQL_SUBMISSION_ARMED)
    }

    internal suspend fun verifySettledCheckpoint(
        session: SelfOwnedNativeHistoryCheckpointReadSession,
    ): Pair<RuntimeStateTreeRootV1, RuntimeStateTreeNodeStoreV1> = verifySettledCheckpoint(
        original = session.original,
        readSettledEvent = session::readSettledCheckpointEvent,
        readInstallationEvent = session::readCheckpointInstallationEvent,
        readBoundary = session::readSettledCheckpointBoundary,
        readNode = session::readCheckpointNode,
    )

    internal suspend fun requireSettledCheckpoint(
        session: SelfOwnedNativeHistoryReadSession,
        initial: NativeHistoryInitialCheckpointRead? = null,
    ): Pair<RuntimeStateTreeRootV1, RuntimeStateTreeNodeStoreV1> {
        val prefetched = initial?.nodes
        val readNode: suspend (PayloadDigest, Int, ByteArray) -> ByteArray =
            if (prefetched == null) session::readCheckpointNode
            else { digest, length, location -> prefetched.read(digest, length, location) }
        return verifySettledCheckpoint(
            original = session.original,
            readSettledEvent = { initial?.settledEvent ?: session.readSettledCheckpointEvent() },
            readInstallationEvent = { initial?.installationEvent ?: session.readCheckpointInstallationEvent() },
            readBoundary = { initial?.boundary ?: session.readSettledCheckpointBoundary() },
            readNode = readNode,
        )
    }

    private suspend fun verifySettledCheckpoint(
        original: OriginalNativeHistorySnapshot,
        readSettledEvent: suspend () -> NativeHistoryPhysicalRowV2,
        readInstallationEvent: suspend () -> NativeHistoryPhysicalRowV2,
        readBoundary: suspend () -> NativeHistoryCheckpointBoundaryV1,
        readNode: suspend (PayloadDigest, Int, ByteArray) -> ByteArray,
    ): Pair<RuntimeStateTreeRootV1, RuntimeStateTreeNodeStoreV1> {
        val physical = readSettledEvent()
        val root = try {
            val event = RuntimeHistoryRowViewV2(physical).event()
            try { RuntimeHistoryStateValues.requireRoot(RuntimeHistoryCodecV2.authenticateCheckpoint(event, original)) }
            finally { event.header.fill(0) }
        } finally { physical.clear() }
        val ref = checkNotNull(root.nodeRefOrNull())
        val bytes = readNode(ref.digest, ref.byteLength, StateTreeNodeLocationV1.root())
        try { RuntimeStateTreeCodecV1.decodeAndVerify(ref, bytes) }
        finally { bytes.fill(0) }
        val nodes = requireCheckpointBoundary(original, root, readInstallationEvent, readBoundary, readNode)
        return root to nodes
    }

    private suspend fun requireCheckpointInstallation(
        original: OriginalNativeHistorySnapshot,
        root: RuntimeStateTreeRootV1,
        nodes: RuntimeStateTreeNodeStoreV1,
        readInstallationEvent: suspend () -> NativeHistoryPhysicalRowV2,
    ) {
        val record = original.record
        val first = checkNotNull(record.firstChild)
        val parent = checkNotNull(record.parent)
        val attempt = checkNotNull(record.attempt).facts
        val coordinates = record.allocation.coordinates
        if (parent.historySequence == 1L) historyShapeV2(first.historyDigest == parent.historyDigest)
        else {
            val proof = RuntimeStateTreeV1.get(root, RuntimeHistoryStateValues.eventKey(1L), nodes)
            historyShapeV2(proof is RuntimeStateTreePointResultV1.Present &&
                historyUtf8V2(proof.entry.unsafeValue()) == first.historyDigest.value)
        }
        val physical = readInstallationEvent()
        try {
            val row = RuntimeHistoryRowViewV2(physical).event()
            try {
                val header = row.checkedHeader()
                RuntimeHistoryCodecV2.authenticateCheckpointEvent(row, first.historyDigest, header)
                historyShapeV2(header.sequence == 1L &&
                    header.parentKind == RuntimeHistoryParentKindV2.ORIGINAL_ALLOCATION.tag &&
                    header.parentSequence == 0L && header.parentDigest == record.allocation.digest &&
                    header.purpose == RuntimeWritePurposeV2.ORIGINAL_INSTALLATION && header.changeCount == 8 &&
                    header.scope == coordinates.scope.storageKey() && header.storageId == coordinates.storageInstanceId &&
                    header.bindingDigest == record.allocation.originalNativeBindingDigest &&
                    header.originalAllocationDigest == first.originalAllocationDigest &&
                    header.definitionDigest == first.definitionDigest &&
                    header.installationAttemptId == attempt.issuedAttemptId && header.installationAttemptSequence == attempt.attemptSequence &&
                    header.assignmentId == coordinates.assignmentId &&
                    header.installationGenesisDigest == parent.installationGenesisDigest &&
                    header.installationGenesisDigest == first.installationGenesisDigest &&
                    header.commandSequence == 0L && header.commandEpoch == first.commandEpoch.value &&
                    header.commandDigest == first.installationGenesisDigest)
            } finally { row.header.fill(0) }
        } finally { physical.clear() }
    }

    private suspend fun requireCheckpointBoundary(
        original: OriginalNativeHistorySnapshot,
        root: RuntimeStateTreeRootV1,
        readInstallationEvent: suspend () -> NativeHistoryPhysicalRowV2,
        readBoundary: suspend () -> NativeHistoryCheckpointBoundaryV1,
        readNode: suspend (PayloadDigest, Int, ByteArray) -> ByteArray,
    ): RuntimeStateTreeNodeStoreV1 {
        val record = original.record
        val parent = checkNotNull(record.parent)
        val coordinates = record.allocation.coordinates
        val scope = coordinates.scope.storageKey()
        val boundary = readBoundary()
        try {
            val rows = boundary.rows
            historyShapeV2(rows.size == 4)
            val head = RuntimeHistoryRowViewV2(rows[0]).head()
            historyShapeV2(head.scope == scope && head.storageId == coordinates.storageInstanceId.value &&
                head.bindingDigest == record.allocation.originalNativeBindingDigest.value &&
                head.installationGenesisDigest == parent.installationGenesisDigest.value && head.sequence == parent.historySequence &&
                head.eventDigest == parent.historyDigest.value && head.commandEpoch == parent.commandEpoch &&
                head.commandSequence == parent.commandSequence && head.commandDigest == parent.commandDigest.value &&
                head.roleCommitment == parent.roleCommitment.value && head.recoveryCommitment == parent.recoveryCommitment.value)
            val branch = RuntimeHistoryRowViewV2(rows[1]).branch()
            historyShapeV2(branch.scope == scope && branch.assignmentId == coordinates.assignmentId.value &&
                branch.deviceId == coordinates.deviceId.value && branch.epoch == parent.commandEpoch &&
                branch.sequence == parent.commandSequence && branch.journalHash == parent.commandDigest.value &&
                RuntimeHistoryCodecV2.roleCommitment(branch) == parent.roleCommitment &&
                RuntimeHistoryCodecV2.recoveryCommitment(branch) == parent.recoveryCommitment)
            val device = RuntimeHistoryRowViewV2(rows[2])
            historyShapeV2(device.table == RuntimeHistoryTableV2.ADMISSION && device.text("scope") == scope &&
                device.text("deviceId") == coordinates.deviceId.value)
            val deviceBinding = ProtectedLocalBinding(
                ProtectedLocalRecordKey.Admission(coordinates.scope, coordinates.deviceId),
                Revision(device.number("revision")),
            )
            val openedAdmission = boundary.copyCohostAdmissionPlaintext()
            try { historyShapeV2(ProtectedLocalSecurityCodec.decodeAdmission(deviceBinding, openedAdmission).admitted) }
            finally { openedAdmission.fill(0) }
            val installation = RuntimeHistoryRowViewV2(rows[3])
            historyShapeV2(installation.table == RuntimeHistoryTableV2.AUTH_EVENT &&
                installation.text("scope") == scope && installation.text("eventId") == coordinates.installationId.value &&
                installation.number("revision") == 0L)
            val receipt = checkNotNull(record.receipt)
            val firstChild = checkNotNull(record.firstChild)
            historyShapeV2(receipt.digest == firstChild.receiptDigest && receipt.genesis == parent.installationGenesisDigest)
            val expectedReceipt = LocalBranchInstallationCodecV2.encodeEvent(receipt)
            try { historyShapeV2(sha256(expectedReceipt) == boundary.installationEventPlaintextDigest) }
            finally { expectedReceipt.fill(0) }
            val nodes = NativeRuntimeCheckpointNodes(readNode)
            for (index in 1 until rows.size) {
                val physical = rows[index]
                val rawKey = RuntimeHistoryRowCodecV2.key(physical)
                try { RuntimeHistoryStateValues.requirePhysicalRow(root, nodes, physical.table, rawKey, physical) }
                finally { rawKey.fill(0) }
            }
            requireCheckpointInstallation(original, root, nodes, readInstallationEvent)
            return nodes
        } finally { boundary.clear() }
    }
}
