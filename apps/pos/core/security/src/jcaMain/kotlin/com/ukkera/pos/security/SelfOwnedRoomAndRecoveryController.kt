package com.ukkera.pos.security

import java.util.concurrent.atomic.AtomicBoolean
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

/**
 * Room driver lifecycle, rollback pager recovery, pending ordinary child witness/settlement,
 * Room frame brackets, backup capture, closed-read/checkpoint admission, pending-installation
 * fencing/settlement, and receipt-membership custody for [AndroidSelfOwnedInstallationLifetime].
 * Shares the lifetime's single [AndroidSelfOwnedInstallationLifetime.ownerToken],
 * [AndroidSelfOwnedInstallationLifetime.work], and [AndroidSelfOwnedInstallationLifetime.historyDeliveryGate].
 */
internal class SelfOwnedRoomAndRecoveryController : SelfOwnedOriginalRoomCloseOwner {
    private lateinit var owner: AndroidSelfOwnedInstallationLifetime
    internal fun attach(lifetime: AndroidSelfOwnedInstallationLifetime) { check(!::owner.isInitialized); owner = lifetime }

    internal var roomDriver: AndroidSelfOwnedRoomDriver? = null
    private class OriginalRoomOpen(val driver: AndroidSelfOwnedRoomDriver, val invocation: Any)
    private var originalRoomOpen: OriginalRoomOpen? = null
    internal var roomFrame: SelfOwnedNativeRoomFrame? = null
    internal var historyPager: AndroidSelfOwnedHistoryReadStorage.RollbackPager? = null
    internal var historyPagerClose: AndroidSelfOwnedHistoryReadStorage.ActualPagerClose? = null
    internal var receiptMembershipData: SelfOwnedReceiptMembershipStore? = null
    internal var receiptMembershipDataHandle: SelfOwnedNativeReceiptMembershipData? = null
    internal var receiptMembershipConstructionEntered: Boolean = false
    private var receiptMembershipInstallationSettlement: SelfOwnedNativeRoomSettlement? = null
    internal var admittedRoomRead: OriginalNativeHistorySnapshot? = null
    internal var admittedCheckpointRoomRead: SelfOwnedNativeCheckpointReadDelivery? = null
    private val checkpointRoomAdmissionHeld = AtomicBoolean(false)
    // True only for the separately named settled-checkpoint retail cashier preview custody.
    private val checkpointRoomRetailCashierPreview = AtomicBoolean(false)

    internal fun isOriginalRoomOpenDriver(driver: AndroidSelfOwnedRoomDriver): Boolean = originalRoomOpen?.driver === driver
    /** Cashier-preview custody carries no approved, governance, serial or backup native lane. */
    internal fun requireNotRetailCashierPreview() { if (checkpointRoomRetailCashierPreview.get()) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE) }
    internal fun clearAdmissionsAndDenyReceiptUnderGate() { admittedRoomRead = null; admittedCheckpointRoomRead = null; receiptMembershipData?.denyUseNoIo() }
    internal fun closeRoomDriverNative() { roomDriver?.closeNative(); roomDriver = null }
    internal fun closeReceiptMembershipDataBeforeHistoryStorageNative() { receiptMembershipData?.closeNative() }
    internal fun clearReceiptMembershipStateNative() { receiptMembershipData = null; receiptMembershipDataHandle = null; receiptMembershipInstallationSettlement = null }
    internal fun closeHistoryPagerNative() { historyPager?.closeNative(); historyPager = null; historyPagerClose = null }

    internal suspend fun openReceiptMembershipData(session: SelfOwnedNativeHistoryReadSession): SelfOwnedNativeReceiptMembershipData =
        receiptMembershipOperation {
            val storage = checkNotNull(owner.historyRead.historyStorage)
            val identity = storage.receiptMembershipReadIdentityNative(session)
            check(!receiptMembershipConstructionEntered && receiptMembershipData == null && receiptMembershipDataHandle == null)
            registerReceiptMembershipDataNative(identity)
        }

    internal suspend fun prepareReceiptMembershipDataAfterClosedRead(
        afterClose: OriginalNativeHistorySnapshot,
        data: SelfOwnedNativeReceiptMembershipData,
    ) {
        receiptMembershipOperation {
            val candidate = checkNotNull(receiptMembershipData)
            val read = owner.historyRead
            synchronized(owner.historyDeliveryGate) {
                check(!owner.dataUseDeniedNoIo() && read.historyDelivery === afterClose && afterClose.ownerIdentity === owner.ownerToken &&
                    read.checkpointHistoryDelivery == null && admittedCheckpointRoomRead == null &&
                    read.historyReceiptMembershipDelivery === data && receiptMembershipDataHandle === data && data.controller === candidate &&
                    read.historyStorage == null && read.historyClose == null && read.checkpointHistoryClose == null && roomDriver == null)
            }
            candidate.reopenAfterClosedReadNative()
        }
    }

    internal suspend fun openEmptyReceiptMembershipDataAfterCommittedInstallation(
        settlement: SelfOwnedNativeRoomSettlement,
    ): SelfOwnedNativeReceiptMembershipData = receiptMembershipOperation {
        val read = owner.historyRead
        check(settlement === receiptMembershipInstallationSettlement &&
            settlement.disposition == SelfOwnedNativeSqlDisposition.COMMITTED && settlement.original.ownerIdentity === owner.ownerToken &&
            settlement.original.record.pending == null && settlement.original.record.parent?.historySequence == 1L &&
            settlement.original.record.receipt != null && settlement.original.record.firstChild != null &&
            roomFrame == null && read.historyStorage == null && read.historyClose == null && read.checkpointHistoryClose == null &&
            !receiptMembershipConstructionEntered && receiptMembershipData == null && receiptMembershipDataHandle == null)
        requireNotNull(owner.historyAnchor).requireSameOriginalCut(settlement.original)
        try { registerReceiptMembershipDataNative(null) } finally { receiptMembershipInstallationSettlement = null }
    }

    private fun registerReceiptMembershipDataNative(identity: Any?): SelfOwnedNativeReceiptMembershipData {
        receiptMembershipConstructionEntered = true
        val candidate = owner.platform.receiptMembership(owner, owner.work, requireNotNull(owner.environment), identity)
        val handle = SelfOwnedNativeReceiptMembershipData(candidate)
        // The complete partial owner and exact delivered facade are retained before keys/files.
        receiptMembershipData = candidate; receiptMembershipDataHandle = handle
        candidate.openNative()
        return handle
    }

    private suspend fun <T> receiptMembershipOperation(body: () -> T): T {
        val token = owner.work.roomToken(currentCoroutineContext())
            ?: throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        owner.work.requireWatchedRoom(token); owner.work.requireActive()
        return try { owner.historyOperation(body = body) }
        catch (failure: Throwable) {
            // Park known handles under the SAME watched Room deadline after one-way denial.
            withContext(NonCancellable) {
                try { receiptMembershipData?.park() }
                catch (cleanup: Throwable) { if (cleanup !== failure) failure.addSuppressed(cleanup) }
            }
            owner.denyDataUse(); owner.requestHistoryLifetimeClose()
            throw failure
        }
    }

    internal fun requireReceiptMembershipDataNative(candidate: SelfOwnedReceiptMembershipStore) {
        check(owner.historyClaimed.get() && receiptMembershipData === candidate && receiptMembershipDataHandle?.controller === candidate)
        val state = candidate.stateNative; val read = owner.historyRead
        val readIdentity = if (state == SelfOwnedReceiptMembershipState.OPENING || state == SelfOwnedReceiptMembershipState.BUILDING)
            candidate.readIdentityNative else null
        if (readIdentity == null) {
            requireNotNull(owner.environment).requireExistingOriginalObservation(); owner.requireDataNative()
        } else checkNotNull(read.historyStorage).requireReceiptMembershipReadNative(readIdentity)
        when (state) {
            SelfOwnedReceiptMembershipState.OPENING, SelfOwnedReceiptMembershipState.BUILDING ->
                if (readIdentity == null) check(state == SelfOwnedReceiptMembershipState.OPENING &&
                    receiptMembershipInstallationSettlement != null && roomDriver != null && roomFrame == null)
            SelfOwnedReceiptMembershipState.REOPENING, SelfOwnedReceiptMembershipState.PREPARED -> synchronized(owner.historyDeliveryGate) {
                check(!owner.dataUseDeniedNoIo() && read.historyDelivery != null && read.historyReceiptMembershipDelivery === receiptMembershipDataHandle &&
                    candidate.readIdentityNative != null && read.historyStorage == null && read.historyClose == null &&
                    read.checkpointHistoryClose == null && roomDriver == null)
            }
            SelfOwnedReceiptMembershipState.ACTIVE ->
                check(roomDriver != null && originalRoomOpen?.driver === roomDriver && candidate.readIdentityNative == null)
            else -> selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        }
        owner.work.requireActive()
    }

    internal fun requireReceiptMembershipDataCleanupNative(candidate: SelfOwnedReceiptMembershipStore, token: Any) {
        // Cleanup reuses the admitted deadline even after one-way denial; no new data work.
        check(receiptMembershipData === candidate && receiptMembershipDataHandle?.controller === candidate)
        owner.work.requireWatchedRoom(token)
    }

    internal fun requireReceiptMembershipParkedBeforeOriginalClose(storage: AndroidSelfOwnedHistoryReadStorage, identity: Any) {
        check(owner.historyRead.historyStorage === storage)
        val candidate = receiptMembershipData ?: return
        if (candidate.stateNative == SelfOwnedReceiptMembershipState.CLOSED) return
        try {
            check(candidate.belongsToReadNative(identity))
            candidate.requireActuallyParkedNative()
        } catch (failure: Throwable) {
            owner.denyDataUse(); owner.requestHistoryLifetimeClose()
            throw failure
        }
    }

    /** Retain the real paired-pager resource BEFORE its first original pin or SQLite open. */
    internal fun retainHistoryRollbackPagerNative(candidate: AndroidSelfOwnedHistoryReadStorage.RollbackPager) {
        requireNotNull(owner.environment).requireExistingOriginalObservation(); owner.requireDataNative()
        val read = owner.historyRead
        check(owner.historyClaimed.get() && read.historyStorage == null && historyPager == null && historyPagerClose == null &&
            synchronized(owner.historyDeliveryGate) {
                read.historyDelivery == null && read.checkpointHistoryDelivery == null &&
                    admittedRoomRead == null && admittedCheckpointRoomRead == null
            })
        candidate.requireOriginalCustody(owner, owner.work, requireNotNull(owner.environment), requireNotNull(owner.namespace),
            requireNotNull(requireNotNull(owner.historyAnchor).snapshotOriginal().record.nativeDatabase))
        historyPager = candidate
    }

    internal fun historyRollbackPagerActuallyClosedNative(
        candidate: AndroidSelfOwnedHistoryReadStorage.RollbackPager,
        close: AndroidSelfOwnedHistoryReadStorage.ActualPagerClose,
    ) {
        check(historyPager === candidate && historyPagerClose == null)
        close.requireOriginalPager(candidate)
        historyPagerClose = close
    }

    internal suspend fun requireUnborrowedRoomEntry(): Unit = owner.work.requireUnborrowedRoomEntry()
    internal suspend fun <T> runRoomWork(block: suspend () -> T, discard: suspend (T) -> Unit): T = owner.work.runRoom(block, discard)

    internal suspend fun openRoomDriver(): AndroidSelfOwnedRoomDriver = owner.historyOperation {
        val read = owner.historyRead
        check(roomDriver == null && read.historyStorage == null && read.historyClose == null &&
            read.checkpointHistoryClose == null && historyPager == null)
        val (admittedFull, admittedCheckpoint) = synchronized(owner.historyDeliveryGate) {
            check(!owner.dataUseDeniedNoIo() && read.historyDelivery == null && read.checkpointHistoryDelivery == null)
            val full = admittedRoomRead; val checkpoint = admittedCheckpointRoomRead
            check(!(full != null && checkpoint != null))
            admittedRoomRead = null; admittedCheckpointRoomRead = null
            full to checkpoint
        }
        val anchor = requireNotNull(owner.historyAnchor)
        val original = if (admittedCheckpoint != null) {
            check(admittedCheckpoint.ownerIdentity === owner.ownerToken && admittedCheckpoint.consumed && receiptMembershipData == null)
            val current = anchor.requireSameOriginalCut(admittedCheckpoint.original)
            val record = current.record
            check(record.nativeDatabase != null && record.pending == null && record.parent != null &&
                record.firstChild != null && record.receipt != null && record.issuerAcknowledgement != null &&
                record.attempt?.phase == NativeHistoryAttemptPhaseV2.COMPLETED &&
                record.retiredAttempts.all { it.issuerRetirementDigest != null })
            current
        } else {
            val current = anchor.snapshotOriginal()
            val record = current.record
            check(record.pending == null)
            if (record.nativeDatabase != null) anchor.requireSameOriginalCut(admittedFull ?: error("Original room admission required"))
            else check(admittedFull == null && record.parent == null && record.attempt?.phase == NativeHistoryAttemptPhaseV2.SQL_SUBMISSION_ARMED)
            current
        }
        val path = requireNotNull(owner.namespace).prepareRoomDatabaseFile(original.record)
        AndroidSelfOwnedRoomDriver(owner, owner.work, requireNotNull(owner.namespace), anchor, path).also {
            val preview = admittedCheckpoint?.retailCashierPreview == true
            val operational = admittedCheckpoint?.operational == true
            check(!(preview && operational))
            checkpointRoomAdmissionHeld.set(admittedCheckpoint != null && !preview && !operational)
            checkpointRoomRetailCashierPreview.set(preview)
            roomDriver = it
        }
    }

    internal suspend fun finishRoomOpen(driver: AndroidSelfOwnedRoomDriver) {
        check(roomDriver === driver && roomFrame == null && originalRoomOpen == null)
        owner.work.roomCoroutines.drainBeforeNative()
        owner.historyOperation {
            driver.finishOriginalRoomOpen()
            originalRoomOpen = OriginalRoomOpen(driver, owner.work.roomCoroutines.currentNativeInvocation())
        }
    }

    internal fun retainOriginalRoomClose(databaseIdentity: Any, closeActualRoom: () -> Unit) {
        val original = checkNotNull(originalRoomOpen)
        check(owner.historyClaimed.get() && !owner.dataUseDeniedNoIo() && !owner.nativeCloseStarted &&
            roomDriver === original.driver && roomFrame == null && owner.historyRead.historyStorage == null && historyPager == null &&
            owner.work.roomCoroutines.currentNativeInvocation() === original.invocation)
        // Only the private original constructor at THIS completed real driver-open cut can register database::close.
        owner.work.retainOriginalRoomClose(owner, original.driver, databaseIdentity, closeActualRoom)
    }

    override fun requireOriginalRoomCloseOwner(driver: Any) {
        // Denial is expected here; check only the original retained resource identities.
        check(roomDriver === driver && originalRoomOpen?.driver === driver && !owner.actuallyClosed.get() && !owner.nativeCloseStarted)
    }

    internal suspend fun prepareActualRoomClose() {
        try { owner.work.requireNoRetainedOriginalRoomClose(); owner.work.roomCoroutines.prepareActualRoomClose() }
        catch (failure: Throwable) { owner.work.roomCoroutines.fault(); throw failure }
    }

    internal suspend fun recoverOriginalRollbackPager(): Unit = owner.historyOperation {
        recoverRollbackPagerNative(requireNotNull(owner.historyAnchor).snapshotOriginal())
    }

    internal suspend fun observePendingOrdinaryRoomSqlCut(): NativeHistoryPendingRoomSqlCut = owner.historyOperation {
        checkNotNull(recoverRollbackPagerNative(requireOrdinaryPendingProbe(), observePending = true).observedPendingCut)
    }

    internal suspend fun readWitnessedPendingOrdinaryRoomChild(
        verifyState: (NativeHistoryWitnessedPendingChild, NativeHistoryWitnessedPendingStateNodes) -> Unit,
    ): NativeHistoryWitnessedPendingChild? =
        owner.historyOperation<NativeHistoryWitnessedPendingChild?>(dispose = { value -> value?.clear() }) {
            val original = requireOrdinaryPendingProbe()
            recoverRollbackPagerNative(original)
            recoverRollbackPagerNative(original, observePending = true, verifyPendingState = verifyState, stablePendingRead = true).witnessedChild
        }

    internal suspend fun settleWitnessedPendingOrdinaryRoomChild(
        verifyState: (NativeHistoryWitnessedPendingChild, NativeHistoryWitnessedPendingStateNodes) -> Unit,
        verifyClosedBody: (NativeHistoryWitnessedPendingChild) -> Unit,
    ): OriginalNativeHistorySnapshot? = owner.historyOperation {
        val original = requireOrdinaryPendingProbe()
        if (!original.record.isOrdinaryCommitWitnessCut()) return@historyOperation null
        recoverRollbackPagerNative(original)
        val closed = recoverRollbackPagerNative(original, observePending = true, verifyPendingState = verifyState,
            stablePendingRead = true, verifyClosedBody = verifyClosedBody)
        val selected = closed.witnessedChild ?: return@historyOperation null
        try {
            owner.requireDataNative()
            val child = closed.consumeWitnessedPendingChild(original)
            requireNotNull(owner.historyAnchor).settleWitnessedOrdinaryRoomChild(original, child)
        } finally { selected.clear() }
    }

    internal suspend fun abandonUnsubmittedOrdinaryRoomChild(): OriginalNativeHistorySnapshot? = owner.historyOperation {
        val original = requireOrdinaryPendingProbe()
        if (!original.record.isOrdinaryCommitWitnessCut() ||
            original.record.pending?.ordinarySubmission != NativeOrdinaryRoomSubmission.RESERVED) return@historyOperation null
        recoverRollbackPagerNative(original)
        val closed = recoverRollbackPagerNative(original, observePending = true, stablePendingRead = true,
            verifyPendingState = { _, _ -> selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE) })
        try {
            owner.requireDataNative()
            closed.consumeUnsubmittedParent(original)
            requireNotNull(owner.historyAnchor).abandonUnsubmittedOrdinaryRoomChild(original)
        } finally { closed.witnessedChild?.clear() }
    }

    private fun requireOrdinaryPendingProbe(): OriginalNativeHistorySnapshot {
        val original = requireNotNull(owner.historyAnchor).snapshotOriginal()
        val record = original.record
        val parent = record.parent ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        val pending = record.pending ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        val intent = pending.originalIntent
        if (record.firstChild == null || record.receipt == null || record.issuerAcknowledgement == null ||
            record.attempt?.phase != NativeHistoryAttemptPhaseV2.COMPLETED ||
            record.retiredAttempts.any { it.issuerRetirementDigest == null } ||
            intent.purposeTag !in 2..3 || intent.originalOperationId != intent.originalRequestId ||
            intent.originalActorId == null ||
            pending.finalDeadline != null || pending.protectedFinal != null || pending.businessPublications != null ||
            pending.child.historySequence != parent.historySequence + 1 ||
            pending.child.commandEpoch != parent.commandEpoch ||
            pending.child.commandSequence != parent.commandSequence + 1
        ) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        return original
    }

    internal fun requirePendingOrdinaryCommitWitnessNative(
        original: OriginalNativeHistorySnapshot,
        sequence: Long,
        headerDigest: PayloadDigest,
        bytes: ByteArray,
    ): PayloadDigest {
        owner.requireDataNative()
        check(roomDriver == null && roomFrame == null && historyPager != null)
        return requireNotNull(owner.historyAnchor).requireOrdinaryCommitWitness(original, sequence, headerDigest, bytes)
    }

    private fun recoverRollbackPagerNative(
        original: OriginalNativeHistorySnapshot,
        observePending: Boolean = false,
        verifyPendingState: ((NativeHistoryWitnessedPendingChild, NativeHistoryWitnessedPendingStateNodes) -> Unit)? = null,
        stablePendingRead: Boolean = false,
        verifyClosedBody: ((NativeHistoryWitnessedPendingChild) -> Unit)? = null,
    ): AndroidSelfOwnedHistoryReadStorage.ActualPagerClose {
        val read = owner.historyRead
        check(roomDriver == null && roomFrame == null && read.historyStorage == null &&
            read.historyClose == null && read.checkpointHistoryClose == null && historyPager == null)
        val binding = requireNotNull(original.record.nativeDatabase)
        val pager = AndroidSelfOwnedHistoryReadStorage.RollbackPager.retainedCandidate(
            owner, owner.work, requireNotNull(owner.environment), requireNotNull(owner.namespace), binding)
        val close = pager.recoverAndCloseNative(original.takeIf { observePending }, verifyPendingState, stablePendingRead, verifyClosedBody)
        try {
            check(historyPager === pager && historyPagerClose === close)
            close.requireOriginalPager(pager)
            requireNotNull(owner.historyAnchor).requireSameOriginalCut(original)
            historyPager = null; historyPagerClose = null
            return close
        } catch (failure: Throwable) { close.witnessedChild?.clear(); throw failure }
    }

    internal suspend fun beginRoomFrame(): SelfOwnedNativeRoomFrame = beginRoomFrameForOperation(null)
    internal suspend fun beginReadOnlyRoomFrame(): SelfOwnedNativeRoomFrame = beginRoomFrameForOperation(null, readOnly = true)
    internal suspend fun beginApprovedCommandRoomFrame(operationId: DomainId): SelfOwnedNativeRoomFrame = beginRoomFrameForOperation(operationId)

    /** Between frames only, under this native exclusion; the anchor must be unchanged across the copy. */
    internal suspend fun captureBackupSnapshot(destinationPath: String): SelfOwnedNativeBackupCapture {
        requireNotRetailCashierPreview()
        owner.work.roomCoroutines.drainBeforeNative()
        val capture = owner.historyOperation {
            check(roomFrame == null && owner.historyRead.historyStorage == null && historyPager == null)
            val anchor = requireNotNull(owner.historyAnchor)
            val original = anchor.snapshotOriginal()
            check(original.record.pending == null && original.record.nativeDatabase != null)
            val (version, identity) = requireNotNull(roomDriver).captureBackupInto(destinationPath)
            val after = anchor.snapshotOriginal()
            check(after.recordDigest == original.recordDigest && after.record.generation == original.record.generation && after.record.pending == null)
            SelfOwnedNativeBackupCapture(original.record.generation, original.recordDigest, identity, version)
        }
        owner.work.roomCoroutines.resumeQueriesAfterNative()
        return capture
    }

    private suspend fun beginRoomFrameForOperation(approvedOperationId: DomainId?, readOnly: Boolean = false): SelfOwnedNativeRoomFrame {
        if (checkpointRoomAdmissionHeld.get()) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        if (approvedOperationId != null) { check(!readOnly); requireNotRetailCashierPreview() }
        owner.work.roomCoroutines.drainBeforeNative()
        val frame = owner.runHistoryTask(readOnly = readOnly) {
            requireNotNull(owner.namespace).withContinuityBracket {
                if (approvedOperationId != null) owner.requireDataNative()
                check(owner.historyClaimed.get())
                check(roomFrame == null && owner.historyRead.historyStorage == null && historyPager == null)
                val original = requireNotNull(owner.historyAnchor).snapshotOriginal()
                check(original.record.pending == null && original.record.nativeDatabase != null)
                // Actual canonical anchor bytes + pending/final-decision reservation before driver attach/BEGIN.
                try {
                    if (approvedOperationId == null) NativeHistoryFinalDecisionCapacity.requireBeforeRoomSubmission(original)
                    else NativeHistoryFinalDecisionCapacity.requireBeforeApprovedRoomSubmission(original)
                } catch (_: IllegalArgumentException) { selfOwnedFail(SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED) }
                // Read-only frames forbid preparing/committing any Room child and skip write-only business publication capture.
                SelfOwnedNativeRoomFrame(owner.ownerToken, AndroidP256Primitives.newId(), original, approvedOperationId, readOnly = readOnly).also {
                    if (!readOnly) it.pendingBusinessPublicationSnapshot =
                        owner.businessPublicationsDelegate.captureOriginalBusinessPublicationSnapshotNative(original)
                    requireNotNull(roomDriver).attach(it); roomFrame = it
                }
            }
        }
        owner.work.roomCoroutines.resumeQueriesAfterNative()
        return frame
    }

    internal suspend fun prepareRoomChild(
        frame: SelfOwnedNativeRoomFrame,
        child: NativeHistoryRecordedHeadV2,
        intent: NativeHistoryOriginalIntentV2,
        installation: SelfOwnedInstallationChild?,
        finalDeadline: NativeHistoryFinalDeadlineDeclaration?,
        protectedFinal: NativeHistoryProtectedFinalDeclaration?,
        businessPublications: NativeCompanyBusinessPublicationObservation?,
        businessPublicationDependencies: ByteArray?,
        ordinaryCommitEvidence: NativeOrdinaryCommitEvidenceV2?,
    ) {
        when (val result = owner.work.run {
            if (businessPublicationDependencies != null && businessPublicationDependencies.size > SelfOwnedNativeHistoryWireV2.MAX_CAPSULE_BYTES)
                selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
            val dependencies = businessPublicationDependencies?.copyOf()
            object : AndroidOwnedTask<Unit> {
                override fun execute() {
                    requireNotNull(owner.namespace).withContinuityBracket {
                        requireNotNull(owner.environment).requireExistingOriginalObservation()
                        if (owner.dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
                        check(owner.historyClaimed.get())
                        if (intent.purposeTag == NativeSerialPrivatePublicationRequestCodecV1.PURPOSE_TAG)
                            selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
                        if (checkpointRoomRetailCashierPreview.get() && (intent.purposeTag !in 2..9 ||
                            installation != null || protectedFinal != null || businessPublications != null || dependencies != null))
                            selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
                        check(roomFrame === frame)
                        if (frame.readOnly) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
                        val driver = requireNotNull(roomDriver); driver.requireAttached(frame)
                        val anchor = requireNotNull(owner.historyAnchor)
                        // Anchor reobserves the complete original journal and keys before retaining the child.
                        val prepared = anchor.retainRoomChild(frame, child, intent, installation, finalDeadline, protectedFinal,
                            businessPublications, dependencies, ordinaryCommitEvidence)
                        if (ordinaryCommitEvidence != null && prepared.record.isOrdinaryCommitWitnessCut()) {
                            val witness = anchor.prepareOrdinaryCommitWitness(frame, prepared, ordinaryCommitEvidence)
                            try { driver.retainOrdinaryCommitWitness(frame, witness) }
                            catch (failure: Throwable) { witness.clear(); throw failure }
                        }
                        owner.requireDataNative()
                    }
                }
                override fun discard(value: Unit) = Unit
                override fun clearInputs() { dependencies?.fill(0) }
            }
        }) {
            is AndroidOwnedResult.Value -> Unit
            is AndroidOwnedResult.Unavailable -> throw NativeHistoryUnavailable(result.reason)
        }
    }

    internal fun captureRoomFinalDeadlineNow(frame: SelfOwnedNativeRoomFrame, finalWall: UtcInstant) {
        check(roomFrame === frame && frame.ownerIdentity === owner.ownerToken && !frame.consumed && frame.finalized &&
            frame.nativeBegan && frame.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN && frame.finalDeadlineDecision == null)
        val declaration = checkNotNull(frame.finalDeadline)
        frame.finalDeadlineDecision = NativeHistoryFinalDeadlineDecision(
            frame.original.record.allocation.coordinates.scope, frame.original.record.allocation.digest,
            checkNotNull(frame.preparedChild), checkNotNull(frame.preparedIntentDigest), declaration, finalWall)
    }

    internal fun finishRoomFrameNow(frame: SelfOwnedNativeRoomFrame) {
        check(roomFrame === frame && frame.ownerIdentity === owner.ownerToken && !frame.consumed && !frame.finalized &&
            frame.nativeBegan && frame.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN)
        owner.work.requireActive()
        if (owner.dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        val sample = requireNotNull(owner.nativeSecurity).observeNativeOnly() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        if (frame.original.record.parent == null) {
            val attempt = requireNotNull(frame.original.record.attempt)
            check(owner.newCeremoniesAllowedNoIo() && sample.issuerContextId == attempt.facts.issuerContextId &&
                sample.moment.bootId == attempt.facts.monotonicBootId && sample.moment.elapsedMillis < attempt.facts.deadlineElapsedMillis)
        }
        frame.protectedFinal?.let { declaration ->
            check(frame.protectedFinalDecision == null && frame.original.record.parent != null)
            if (frame.finalDeadline != null) check(frame.approvedOperationId == declaration.originalRequestId)
            val observed = LocalAuthenticationObservation(sample.issuerContextId, sample.moment)
            declaration.requireObservation(observed)
            frame.protectedFinalDecision = NativeHistoryProtectedFinalDecision(
                frame.original.record.allocation.coordinates.scope, frame.original.record.allocation.digest,
                checkNotNull(frame.preparedChild), checkNotNull(frame.preparedIntentDigest), declaration, observed)
        }
        val custody = owner.employeeAndDeviceCustody
        custody.employeeEnrollmentsNative?.finishNativeNow(frame, sample)
        custody.employeePolicyActivationsNative?.finishNativeNow(frame, sample)
        custody.deviceAdmissionsNative?.finishNativeNow(frame, sample)
        frame.finalized = true
    }

    internal suspend fun settleRoomFrameAfterOuter(frame: SelfOwnedNativeRoomFrame): SelfOwnedNativeRoomSettlement {
        // Drain Room refreshAsync children/NonCancellable tails before raw SQL or native settlement.
        owner.work.roomCoroutines.drainBeforeNative()
        val body: () -> SelfOwnedNativeRoomSettlement = {
            requireNotNull(owner.namespace).withContinuityBracket {
                check(owner.historyClaimed.get())
                check(roomFrame === frame)
                requireNotNull(roomDriver).requireAttached(frame)
                requireNotNull(roomDriver).releaseAfterOuter(frame)
                val result = requireNotNull(owner.historyAnchor).settleRoomAfterActualOuter(frame)
                if (frame.readOnly) {
                    check(frame.preparedChild == null && frame.installationChild == null &&
                        result.original.record.pending == null && result.original.record.parent == frame.original.record.parent)
                }
                val custody = owner.employeeAndDeviceCustody
                custody.employeeEnrollmentsNative?.settleAfterActualOuter(frame, result)
                custody.employeePolicyActivationsNative?.settleAfterActualOuter(frame, result)
                custody.deviceAdmissionsNative?.settleAfterActualOuter(frame, result)
                roomFrame = null
                receiptMembershipInstallationSettlement = if (result.disposition == SelfOwnedNativeSqlDisposition.COMMITTED &&
                    frame.installationChild != null && frame.original.record.parent == null && frame.preparedChild?.historySequence == 1L &&
                    result.original.record.pending == null && result.original.record.parent == frame.preparedChild) result else null
                result
            }
        }
        return if (frame.readOnly || frame.isCleanUnmutated) owner.settleReadOnlyRoomTask(body = body) else owner.historyOperation(body = body)
    }

    internal fun retainUnknownRoomFrame(frame: SelfOwnedNativeRoomFrame) {
        check(roomFrame === frame && frame.ownerIdentity === owner.ownerToken)
        owner.denyDataUse(); owner.work.nativeClosureUnknown()
    }

    internal fun admitOriginalRoomAfterClosedRead(afterClose: OriginalNativeHistorySnapshot): Unit =
        admitOriginalRoomAfterClosedRead(afterClose, null)

    internal fun admitOriginalRoomAfterClosedRead(
        afterClose: OriginalNativeHistorySnapshot,
        data: SelfOwnedNativeReceiptMembershipData?,
    ) {
        val read = owner.historyRead
        synchronized(owner.historyDeliveryGate) {
            owner.work.requireActive()
            check(!owner.dataUseDeniedNoIo() && read.historyDelivery === afterClose && afterClose.ownerIdentity === owner.ownerToken &&
                read.checkpointHistoryDelivery == null && admittedRoomRead == null && admittedCheckpointRoomRead == null &&
                roomDriver == null && read.historyStorage == null && historyPager == null && afterClose.record.pending == null &&
                afterClose.record.parent != null && afterClose.record.issuerAcknowledgement != null)
            check(read.historyReceiptMembershipDelivery === data)
            val receiptData = if (data != null) checkNotNull(receiptMembershipData).also { candidate ->
                check(receiptMembershipDataHandle === data && data.controller === candidate)
                candidate.requirePreparedForDeliveryNoIo()
            } else null
            admitLedgerSelectionsUnderGate(afterClose, read.historyEmployeeDelivery, read.historyPolicyDelivery,
                read.historyBusinessPublicationDelivery, read.historyDeviceAdmissionDelivery)
            receiptData?.activatePreparedNoIo()
            read.clearDeliveriesUnderGate(abandonReceipt = false, retireCheckpoint = false)
            admittedRoomRead = afterClose
        }
    }

    internal fun admitOriginalRoomAfterSettledCheckpointRead(delivery: SelfOwnedNativeCheckpointReadDelivery): Unit =
        admitSettledCheckpointRoomRead(delivery, retailCashierPreview = false, operational = false)

    // Separately named HELD lane: same consumed delivery and all-ledger admission, plus RUN role intent.
    internal fun admitOriginalRoomAfterSettledCheckpointReadForRetailCashierPreview(
        delivery: SelfOwnedNativeCheckpointReadDelivery,
    ): Unit = admitSettledCheckpointRoomRead(delivery, retailCashierPreview = true, operational = false)

    internal fun admitOriginalRoomAfterSettledCheckpointReadForOperational(
        delivery: SelfOwnedNativeCheckpointReadDelivery,
    ): Unit = admitSettledCheckpointRoomRead(delivery, retailCashierPreview = false, operational = true)

    private fun admitSettledCheckpointRoomRead(
        delivery: SelfOwnedNativeCheckpointReadDelivery,
        retailCashierPreview: Boolean,
        operational: Boolean,
    ) {
        check(!(retailCashierPreview && operational))
        val read = owner.historyRead
        synchronized(owner.historyDeliveryGate) {
            owner.work.requireActive()
            val afterClose = delivery.original; val record = afterClose.record
            check(!owner.dataUseDeniedNoIo() && read.checkpointHistoryDelivery === delivery && !delivery.consumed &&
                delivery.ownerIdentity === owner.ownerToken && afterClose.ownerIdentity === owner.ownerToken &&
                read.historyDelivery == null && admittedRoomRead == null && admittedCheckpointRoomRead == null &&
                roomDriver == null && roomFrame == null && read.historyStorage == null && read.historyClose == null &&
                read.checkpointHistoryClose == null && historyPager == null && receiptMembershipData == null &&
                record.nativeDatabase != null && record.pending == null && record.parent != null &&
                record.firstChild != null && record.receipt != null && record.issuerAcknowledgement != null &&
                record.attempt?.phase == NativeHistoryAttemptPhaseV2.COMPLETED &&
                record.retiredAttempts.all { it.issuerRetirementDigest != null })
            if (retailCashierPreview || operational) check(record.roleIntent?.role == NativeHistoryDesiredRoleV2.RUN)
            admitLedgerSelectionsUnderGate(afterClose, delivery.employeeSelection, delivery.policySelection,
                delivery.businessPublicationSelection, delivery.deviceAdmissionSelection)
            delivery.consumed = true; delivery.retailCashierPreview = retailCashierPreview; delivery.operational = operational
            read.checkpointHistoryDelivery = null; admittedCheckpointRoomRead = delivery
        }
    }

    private fun admitLedgerSelectionsUnderGate(
        afterClose: OriginalNativeHistorySnapshot,
        employees: NativeEmployeeEnrollmentHistorySelection?,
        policies: NativeEmployeePolicyActivationHistorySelection?,
        publications: NativeBusinessPublicationHistorySelection?,
        admissions: NativeDeviceAdmissionHistorySelection?,
    ) {
        val custody = owner.employeeAndDeviceCustody
        if (employees != null) requireNotNull(custody.employeeEnrollmentsNative).admitOriginalHistory(employees, afterClose)
        else check(custody.employeeEnrollmentsNative == null) // Proved legacy original-only bootstrap.
        if (policies != null) requireNotNull(custody.employeePolicyActivationsNative).admitOriginalHistory(policies, afterClose)
        else check(custody.employeePolicyActivationsNative == null)
        publications?.requireActualTraversal()
        if (admissions != null) requireNotNull(custody.deviceAdmissionsNative).admitOriginalHistory(admissions, afterClose)
        else check(custody.deviceAdmissionsNative == null)
    }

    internal suspend fun prepareOriginalAcknowledgementRecovery(afterClose: OriginalNativeHistorySnapshot): Unit = owner.historyOperation {
        consumeClosedOriginalForRecovery(afterClose)
        requireNotNull(owner.historyAnchor).recoverSettledOriginalForIssuer(afterClose)
        owner.requireDataNative()
    }

    internal suspend fun fenceOriginalPendingInstallation(): OriginalNativeHistorySnapshot = owner.historyOperation {
        requireUnusedOriginalRecoveryLifetime()
        val fenced = requireNotNull(owner.historyAnchor).fencePendingOriginalInstallation()
        owner.ceremoniesDenied.set(true) // Denial only; actual retained native read/ACK work continues.
        fenced
    }

    internal suspend fun settleOriginalPendingInstallation(
        afterClose: OriginalNativeHistorySnapshot,
        child: SelfOwnedInstallationChild,
    ): OriginalNativeHistorySnapshot = owner.historyOperation {
        consumeClosedOriginalForRecovery(afterClose)
        requireNotNull(owner.historyAnchor).settlePendingOriginalInstallation(afterClose, child)
    }

    private fun requireUnusedOriginalRecoveryLifetime() {
        val read = owner.historyRead
        synchronized(owner.historyDeliveryGate) {
            owner.work.requireActive()
            check(!owner.dataUseDeniedNoIo() && admittedRoomRead == null && admittedCheckpointRoomRead == null &&
                roomDriver == null && roomFrame == null && read.historyStorage == null && read.historyClose == null &&
                read.checkpointHistoryClose == null && historyPager == null && historyPagerClose == null &&
                read.historyDelivery == null && read.checkpointHistoryDelivery == null)
        }
    }

    private fun consumeClosedOriginalForRecovery(afterClose: OriginalNativeHistorySnapshot) {
        val read = owner.historyRead
        synchronized(owner.historyDeliveryGate) {
            owner.work.requireActive()
            check(!owner.dataUseDeniedNoIo() && read.historyDelivery === afterClose && afterClose.ownerIdentity === owner.ownerToken &&
                read.checkpointHistoryDelivery == null && admittedRoomRead == null && admittedCheckpointRoomRead == null &&
                roomDriver == null && roomFrame == null && read.historyStorage == null && read.historyClose == null &&
                read.checkpointHistoryClose == null && historyPager == null && historyPagerClose == null)
            // C1 recovery grants no employee/policy custody.
            read.clearDeliveriesUnderGate(abandonReceipt = true, retireCheckpoint = false)
        }
    }
}
