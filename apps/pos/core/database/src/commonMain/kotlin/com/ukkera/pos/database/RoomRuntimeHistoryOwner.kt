package com.ukkera.pos.database

import androidx.room3.Transactor
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock

/** The single production owner of all Room loans on a self-owned database. Construction is
 * confined to startup/installation composition. No supplied MasterRuntimeVerifier, callback
 * COMMITTED result, epoch or healthy Boolean can install this owner on another database. */
internal class RoomRuntimeHistoryOwner private constructor(
    override val database: MasterRoomDatabase,
    private val custody: SelfOwnedNativeHistoryCustody,
    original: OriginalNativeHistorySnapshot,
    mode: Mode,
    membershipAuthority: RuntimeRetailCustomerReceiptMembershipAuthority? = null,
    private val sourceAnchors: RuntimeHistorySourceAnchors = RuntimeHistorySourceAnchors(),
    private val checkpointAdmissionHeld: Boolean = false,
    /** Set only for an owner admitted from a bounded settled-checkpoint read. Its SQLite file
     * was never fully audited, so every business/stock read must carry a root proof and an
     * unproved read refuses; there is no raw-SQL fallback. Independent of the hold above. */
    internal val rootedBusinessReads: Boolean = false,
    /** Set only from a [RoomOriginalHistoryAdmission] minted by the separately named HELD
     * settled-checkpoint retail cashier preview verifier. Rooted operational owner for the closed
     * cashier domain only: approved, employee-governance, device, serial, RPC-trust, backup and
     * first-enrollment lanes refuse here before effects; ingress gates live in the store. */
    internal val retailCashierPreview: Boolean = false,
) : LocalMasterRpcRuntimeOwner {
    internal enum class Mode { INSTALLING, OPERATIONAL, POLICY_HELD, UNKNOWN, CLOSED }
    private val loans = Mutex()
    @Volatile private var durabilityVerifiedOnWriter = false
    private val accessVerificationWaiters = Semaphore(256)
    private val accessVerificationSlot = Mutex()
    private val admissionGeneration = MutableStateFlow(0L)
    // Seqlock for Tier 2A RAM session cache & RPC fast paths (matching iOS MasterRoomDatabase):
    // while any write loan is active, readers observe -1L and fall back to fresh Room checks,
    // eliminating the revocation TOCTOU window between SQLite commit and snapshot publication.
    private val inFlightWriteLoans = MutableStateFlow(0)
    private val writeLoanSeqlock = MutableStateFlow(0L)
    /** Memory-only notifications, including an initial replay for startup races.
     * Collecting Room invalidationTracker.createFlow would register SQL triggers
     * outside a watched native loan. This hint grants no membership or authority. */
    internal val admissionInvalidations: Flow<Unit> get() = admissionGeneration.map { Unit }
    private var serialLoan: SerialPublicationLoan? = null
    // Client/journal workers also inspect this owner. Retirement/uncertainty must be
    // visible outside the Room loan, not only to the writer that changed the mode.
    private val modeState = MutableStateFlow(mode)
    private var mode: Mode
        get() = modeState.value
        set(value) {
            while (true) {
                val current = modeState.value
                // Never allow POLICY_HELD (e.g. concurrent denyBusiness()) to overwrite terminal UNKNOWN/CLOSED.
                if (value == Mode.POLICY_HELD && current in setOf(Mode.UNKNOWN, Mode.CLOSED)) return
                if (modeState.compareAndSet(current, value)) break
            }
            if (value in setOf(Mode.POLICY_HELD, Mode.UNKNOWN, Mode.CLOSED)) {
                store?.retainedOriginalFrames?.close()
            }
        }
    private fun transitionOperationalToPolicyHeld() {
        if (modeState.compareAndSet(Mode.OPERATIONAL, Mode.POLICY_HELD)) {
            store?.retainedOriginalFrames?.close()
        }
    }
    // The Android cohost enrollment boundary samples the last actually settled native head
    // from another worker. Publish it atomically; a stale C1 must not look pristine after auth.
    private val originalState = MutableStateFlow(original)
    private var original: OriginalNativeHistorySnapshot
        get() = originalState.value
        set(value) { originalState.value = value }
    @Volatile private var active: RoomRuntimeHistoryFrame? = null
    private var store: AtomicMasterStore? = null
    private var stockProjection: StockRelationalProjection? = null
    private val receiptClassifierAtAdmission = membershipAuthority?.classifier
    private var receiptClassifier: RuntimeRetailCustomerReceiptEventClassifier? = null
    private val receiptMembershipUseDenied = MutableStateFlow(mode in setOf(Mode.POLICY_HELD, Mode.UNKNOWN, Mode.CLOSED))
    // Keep the resource even if its active cut is denied. Terminal native cleanup owns its
    // artifacts; bounded common root/accounting is released only after that actual cleanup.
    @Volatile private var receiptMembershipResource: RuntimeRetailCustomerReceiptMembershipIndex? =
        (membershipAuthority as? RuntimeRetailCustomerReceiptMembershipAuthority.AuditedScratch)?.seed?.index
    @Volatile private var receiptMembership: ReceiptMembershipCut? = when (membershipAuthority) {
        is RuntimeRetailCustomerReceiptMembershipAuthority.AuditedScratch -> {
            val seed = membershipAuthority.seed
            check(seed.scope == original.record.allocation.coordinates.scope && seed.recordDigest == original.recordDigest &&
                seed.index.matchesPreparedAdmission(original))
            ReceiptMembershipCut.Scratch(original, seed.index)
        }
        is RuntimeRetailCustomerReceiptMembershipAuthority.CheckpointRoot -> {
            check(membershipAuthority.matchesOpenedOriginal(original))
            ReceiptMembershipCut.CheckpointRoot(original, membershipAuthority.classifier, membershipAuthority.stateRoot)
        }
        null -> null
    }
    private var endpoint: LocalMasterEndpoint? = null
    private var ingress: NativeOriginalIntake? = null
    private var securityBound=false
    private var nativeInvocation: NativeOriginalIntakeInvocation? = null
    private var nativeLease: NativeOriginalRetainedLease? = null
    internal val verifier: RoomRuntimeHistoryVerifier = RoomRuntimeHistoryVerifier(this)
    override val originalScope: BranchScope get() = original.record.allocation.coordinates.scope
    override val compositionProfile: com.ukkera.pos.security.LocalCompositionSdkProfileV1
        get() = custody.compositionProfile
    override val originalAuthority: AuthorityIdentity get() = original.record.allocation.coordinates.let {
        AuthorityIdentity(it.assignmentId,it.deviceId,checkNotNull(original.record.definition).definition.authorityEpoch)
    }
    internal val originalRecord: OriginalNativeHistorySnapshot get() = original
    internal val originalCustody: SelfOwnedNativeHistoryCustody get() = custody
    override val operational: Boolean get() = mode == Mode.OPERATIONAL
    override val currentAdmissionGeneration: Long get() = admissionGeneration.value
    override val currentHistoryGeneration: Long get() = currentStableHistoryGeneration()
    internal fun currentStableHistoryGeneration(): Long {
        if (!operational) return -1L
        val s1 = writeLoanSeqlock.value
        val w = inFlightWriteLoans.value
        val gen = originalState.value.record.generation
        val s2 = writeLoanSeqlock.value
        return if (w > 0 || s1 != s2 || !operational) -1L else gen
    }
    internal fun isWriterDurabilityVerified(): Boolean = durabilityVerifiedOnWriter && mode !in setOf(Mode.UNKNOWN, Mode.CLOSED)
    internal fun isCleanlyRetiredReadOnlyFailure(failure: Throwable): Boolean =
        isNativeRetiredFailure(failure) && mode != Mode.UNKNOWN
    /**
     * Consistent backup copy serialized with every writer loan: the native owner copies the bound
     * database between frames and reports the unchanged history anchor at that cut. DATA only.
     */
    internal suspend fun captureBackupSnapshot(destinationPath: String): com.ukkera.pos.security.SelfOwnedNativeBackupCapture =
        loans.withLock {
            currentCoroutineContext().ensureActive()
            check(active == null && serialLoan == null && mode == Mode.OPERATIONAL && !retailCashierPreview)
            val capture = custody.runRoomWork(block = { custody.captureBackupSnapshot(destinationPath) }, discard = { })
            check(capture.historyRecordDigest == original.recordDigest &&
                capture.historyGeneration == original.record.generation)
            capture
        }

    /**
     * Non-blocking idle read-only compaction loan under a genuine owned read-only Room frame
     * (`beginReadOnlyRoomFrame` + single rolled-back `DEFERRED` transaction) so `AndroidSelfOwnedRoomDriver`
     * authorization, native custody framing, and checkout non-blocking semantics are all preserved.
     */
    private suspend fun <T> readOnlyCompactionLoan(
        read: suspend (Transactor) -> T,
    ): CompactionReadLoanResult<T> {
        currentCoroutineContext().ensureActive()
        if (!loans.tryLock()) return CompactionReadLoanResult.Busy
        return try {
            if (checkpointAdmissionHeld ||
                original.record.pending != null ||
                active != null ||
                serialLoan != null ||
                mode != Mode.OPERATIONAL ||
                retailCashierPreview
            ) {
                CompactionReadLoanResult.Unavailable
            } else {
                try {
                    val value = writerLoanLocked(
                        approvedOperationId = null,
                        readOnly = true,
                        maxBusyAttempts = 1,
                        block = { connection ->
                            connection.withTransaction(Transactor.SQLiteTransactionType.DEFERRED) {
                                val result = read(connection)
                                rollback(result)
                            }
                        },
                    )
                    CompactionReadLoanResult.Value(value)
                } catch (_: NativeRoomWorkBusyBeforeSubmission) {
                    CompactionReadLoanResult.Busy
                }
            }
        } finally {
            loans.unlock()
        }
    }

    /**
     * Non-blocking idle compaction eligibility read (#730 / Decision #6). Returns null if the
     * Master is currently busy with a write loan, held, or not operational so checkout is never stalled.
     */
    internal suspend fun inspectCompactionStatus(
        now: com.ukkera.pos.types.UtcInstant,
        alreadyArchivedThroughSequence: Long? = null,
        policy: BranchOperationalCompactionPolicyV1 = BranchOperationalCompactionPolicyV1(),
    ): LocalMasterCompactionStatusV1? {
        val installationId = original.record.allocation.coordinates.installationId
        return when (
            val loan = readOnlyCompactionLoan { connection ->
                LocalMasterCompactionSupportV1.inspectStatusOnConnection(
                    connection = connection,
                    scope = originalScope,
                    authority = originalAuthority,
                    installationId = installationId,
                    now = now,
                    hasActiveHolds = checkpointAdmissionHeld || original.record.pending != null,
                    alreadyArchivedThroughSequence = alreadyArchivedThroughSequence,
                    policy = policy,
                ).status
            }
        ) {
            is CompactionReadLoanResult.Value -> loan.value
            CompactionReadLoanResult.Busy,
            CompactionReadLoanResult.Unavailable -> null
        }
    }

    /**
     * Non-blocking idle backup-gated compaction execution (#730 / Decision #6). Never weakens
     * live Room v10 immutable triggers and refuses fail-closed without verified covering backup proof,
     * durable archive persistence, or while any hold is active. SQL reads run inside short owned
     * read-only rolled-back frames; archive sealing and [archiveSegmentSink] IO run strictly outside
     * any Room loan or native watchdog.
     */
    internal suspend fun executeBackupGatedCompaction(
        now: com.ukkera.pos.types.UtcInstant,
        backupCoverage: LocalVerifiedBackupCoverageV1?,
        verifier: com.ukkera.pos.recovery.RecoveryEvidenceVerifier,
        archiveSegmentSink: LocalCompactedArchiveSinkV1?,
        alreadyArchivedThroughSequence: Long? = null,
        policy: BranchOperationalCompactionPolicyV1 = BranchOperationalCompactionPolicyV1(),
    ): LocalMasterCompactionOutcomeV1 {
        currentCoroutineContext().ensureActive()
        if (mode != Mode.OPERATIONAL || retailCashierPreview) {
            return LocalMasterCompactionOutcomeV1.Unavailable
        }
        if (checkpointAdmissionHeld || original.record.pending != null) {
            return LocalMasterCompactionOutcomeV1.Refused(
                reason = CompactionRefusalReasonV1.HELD_OR_OBLIGATED_RANGE.name,
                status = null,
            )
        }
        val installationId = original.record.allocation.coordinates.installationId
        return LocalMasterCompactionSupportV1.executeBackupGatedWithReader(
            scope = originalScope,
            authority = originalAuthority,
            installationId = installationId,
            now = now,
            hasActiveHolds = checkpointAdmissionHeld || original.record.pending != null,
            backupCoverage = backupCoverage,
            verifier = verifier,
            archiveSegmentSink = archiveSegmentSink,
            alreadyArchivedThroughSequence = alreadyArchivedThroughSequence,
            policy = policy,
            readLoan = object : CompactionReadLoanProvider {
                override suspend fun <T> read(block: suspend (Transactor) -> T): CompactionReadLoanResult<T> =
                    readOnlyCompactionLoan(block)
            },
        )
    }
    /** Read-only eligibility cut, never a replacement for the actual native writer authority. */
    internal fun permitsFirstClientEnrollment(receipt: LocalBranchInstallationReceiptV2): Boolean {
        if (!operational || retailCashierPreview || loans.isLocked) return false
        val snapshot = originalState.value
        val record = snapshot.record
        return record.pending == null && record.issuerAcknowledgement != null && record.parent?.historySequence == 1L &&
            record.parent?.commandSequence == 0L && record.receipt?.digest == receipt.digest &&
            record.roleIntent?.role == NativeHistoryDesiredRoleV2.RUN && originalState.value === snapshot &&
            operational && !loans.isLocked
    }
    /** HELD timed native deadline archive qualification; null (the default) changes nothing. */
    internal var nativeDeadlineArchive: RuntimeNativeDeadlineArchiveProfileV1? = null
        private set

    /** Bound once by trusted composition, before the operational endpoint exists. */
    internal fun bindNativeDeadlineArchive(profile: RuntimeNativeDeadlineArchiveProfileV1) {
        check(nativeDeadlineArchive == null && active == null && operational)
        nativeDeadlineArchive = profile
    }
    internal val permitsHeldResults: Boolean
        get() = !checkpointAdmissionHeld && (if (retailCashierPreview) mode == Mode.OPERATIONAL
            else mode in setOf(Mode.OPERATIONAL, Mode.POLICY_HELD))
    /** Presentation of this SAME owner's settled C1, never restart or SQL-fate evidence. */
    internal val hasUnacknowledgedOriginalInstallation: Boolean get() =
        mode == Mode.INSTALLING && active == null && original.record.pending == null &&
            original.record.parent != null && original.record.firstChild != null && original.record.receipt != null &&
            original.record.attempt?.phase == NativeHistoryAttemptPhaseV2.COMPLETED
    init {
        check(database.runtimeHistoryOwner == null)
        // Preview is a rooted, unheld checkpoint owner; never a full-audit or installation owner.
        check(!retailCashierPreview || (rootedBusinessReads && !checkpointAdmissionHeld &&
            mode in setOf(Mode.OPERATIONAL, Mode.POLICY_HELD)))
        // This constructor runs only in the original actual Room-open producer, after its
        // same native driver completed open. Retain the bound operation, never a close flag.
        receiptMembershipResource?.bindAdmitted(original)
        if (receiptMembershipUseDenied.value) invalidateReceiptMembership()
        custody.retainOriginalRoomClose(database, database::close)
        database.runtimeHistoryOwner = this
    }

    internal fun requireOwnedSecurity(dependencies: LocalMasterSecurityDependencies) {
        val actual=custody.runtimeSecurity
        check(!securityBound && dependencies.protection===actual.protection && dependencies.passwords===actual.passwords &&
            dependencies.environment===actual.environment && dependencies.entropy===actual.entropy &&
            dependencies.storageKey==actual.storageKey && dependencies.pepperReference==actual.pepper)
        securityBound=true
    }
    internal fun bindStore(actual: AtomicMasterStore, classifier: RuntimeRetailCustomerReceiptEventClassifier?,
        stockCodec: StockCanonicalProjectionV2?) {
        check(store == null && actual.scope == originalScope &&
            (receiptClassifierAtAdmission == null || receiptClassifierAtAdmission === classifier))
        stockProjection = stockCodec?.let(::StockRelationalProjection)
        receiptClassifier = classifier; store = actual
        if (classifier != null) {
            val current = receiptMembership
            if (current is ReceiptMembershipCut.CheckpointRoot && current.classifier == null) {
                current.classifier = classifier
            }
        }
    }
    internal fun stockProjectionChanges(frame: RoomRuntimeHistoryFrame): RuntimeStockProjectionChanges {
        requireFrame(frame, frame.connection)
        return RuntimeStockProjectionChanges(originalScope, stockProjection)
    }
    internal fun businessPermanence(frame: RoomRuntimeHistoryFrame): BusinessPermanencePerimeterV1? {
        requireFrame(frame, frame.connection)
        return store?.permanence
    }
    internal fun bindEndpoint(actual: LocalMasterEndpoint) { check(endpoint == null && store != null); endpoint = actual }
    internal fun activeFrameForStore(actual: AtomicMasterStore): RoomRuntimeHistoryFrame? {
        check(store === actual); return active
    }
    internal fun frameFor(connection: Transactor): RoomRuntimeHistoryFrame = checkNotNull(active).also { requireFrame(it,connection) }
    internal fun requireFrame(frame: RoomRuntimeHistoryFrame,connection: Transactor) {
        check(active === frame && frame.connection === connection && database.runtimeHistoryOwner === this &&
            mode !in setOf(Mode.UNKNOWN,Mode.CLOSED))
    }
    internal fun earlierSourceHead(frame: RoomRuntimeHistoryFrame, requested: RetainedCommandEvidence): NativeHistoryRecordedHeadV2? {
        requireFrame(frame, frame.connection)
        val held = original
        check(requested.scope == originalScope && requested.assignmentId == held.record.allocation.coordinates.assignmentId &&
            frame.native.original.lifetimeId == held.lifetimeId && frame.native.original.recordDigest == held.recordDigest &&
            frame.originalParent == held.record.parent)
        return sourceAnchors.select(requested, frame.originalParent)
    }
    internal fun retailCustomerReceiptEventClassifier(frame: RoomRuntimeHistoryFrame): RuntimeRetailCustomerReceiptEventClassifier? {
        requireFrame(frame, frame.connection)
        return receiptClassifier.takeIf { store != null && !receiptMembershipUseDenied.value }
    }
    internal suspend fun verifyRetailCustomerReceiptEventMembership(
        frame: RoomRuntimeHistoryFrame,
        saleId: DomainId,
        root: RuntimeStateTreeRootV1,
        rooted: List<RuntimeRetailCustomerReceiptEventLocator>,
    ): List<RuntimeRetailCustomerReceiptEventLocator>? {
        requireFrame(frame, frame.connection)
        if (store == null || receiptClassifier == null || receiptMembershipUseDenied.value) return null
        return when (val selected = receiptMembership) {
            null -> null
            is ReceiptMembershipCut.Scratch -> {
                val legacy = retailCustomerReceiptEventMembership(frame, saleId, selected) ?: return null
                check(rooted == legacy)
                rooted
            }
            is ReceiptMembershipCut.CheckpointRoot -> {
                if (receiptMembershipResource != null || selected.classifier !== receiptClassifier ||
                    !sameReceiptCut(selected.original, frame.native.original) ||
                    !sameReceiptCut(original, frame.native.original)) return null
                check(selected.expectedRoot == root)
                rooted.takeIf {
                    !receiptMembershipUseDenied.value && receiptMembership === selected &&
                        receiptMembershipResource == null && selected.classifier === receiptClassifier &&
                        sameReceiptCut(selected.original, frame.native.original) &&
                        sameReceiptCut(original, frame.native.original) &&
                        selected.expectedRoot == root
                }
            }
        }
    }

    private suspend fun retailCustomerReceiptEventMembership(
        frame: RoomRuntimeHistoryFrame,
        saleId: DomainId,
        selected: ReceiptMembershipCut.Scratch,
    ): List<RuntimeRetailCustomerReceiptEventLocator>? {
        requireFrame(frame, frame.connection)
        if (store == null || receiptClassifier == null || receiptMembershipUseDenied.value) return null
        if (!sameReceiptCut(selected.original, frame.native.original) || !sameReceiptCut(original, frame.native.original)) return null
        var selection: RuntimeRetailCustomerReceiptMembershipSelection? = null
        var transferred = false
        try {
            val result = selected.index.select(saleId); selection = result
            currentCoroutineContext().ensureActive()
            requireFrame(frame, frame.connection)
            // close() denies use before waiting for this loan. Recheck after all DATA IO;
            // neither a suspended lookup nor a retained scalar cut can survive that denial.
            if (receiptMembershipUseDenied.value || receiptMembership !== selected ||
                receiptMembershipResource !== selected.index ||
                !sameReceiptCut(selected.original, frame.native.original) ||
                !sameReceiptCut(original, frame.native.original)) return null
            val entries = frame.retainRetailCustomerReceiptMembershipSelection(result)
            transferred = true
            // Frame revalidation may itself suspend on Room. The final availability cut
            // therefore follows the successful transfer too, with no further DATA or SQL IO.
            return entries.takeIf { !receiptMembershipUseDenied.value && receiptMembership === selected &&
                receiptMembershipResource === selected.index && sameReceiptCut(selected.original, frame.native.original) &&
                sameReceiptCut(original, frame.native.original) }
        } finally { if (!transferred) selection?.close() }
    }
    internal suspend fun requireRetailCustomerReceiptMembershipDelta(
        frame: RoomRuntimeHistoryFrame,
        delta: RuntimeRetailCustomerReceiptMembershipDelta,
        parentRoot: RuntimeStateTreeRootV1,
        nodes: RuntimeStateTreeNodeStoreV1,
    ) {
        requireFrame(frame, frame.connection)
        when (val selected = checkNotNull(receiptMembership)) {
            is ReceiptMembershipCut.Scratch -> {
                check(store != null && receiptClassifier != null && !receiptMembershipUseDenied.value &&
                    receiptMembershipResource === selected.index && sameReceiptCut(selected.original, frame.native.original) &&
                    sameReceiptCut(original, frame.native.original))
                check(selected.index.canAppend(delta.saleId, delta.locator))
                requireFrame(frame, frame.connection)
                check(!receiptMembershipUseDenied.value && receiptMembership === selected &&
                    sameReceiptCut(selected.original, frame.native.original) && sameReceiptCut(original, frame.native.original))
            }
            is ReceiptMembershipCut.CheckpointRoot -> {
                check(store != null && receiptClassifier != null && selected.classifier === receiptClassifier &&
                    !receiptMembershipUseDenied.value && receiptMembershipResource == null &&
                    sameReceiptCut(selected.original, frame.native.original) &&
                    sameReceiptCut(original, frame.native.original) &&
                    selected.expectedRoot == parentRoot)
                RuntimeHistoryStateValues.requireReceiptLocator(delta.locator)
                val packedKey = RuntimeHistoryStateValues.aggregatePhysicalKey(originalScope, delta.locator.key)
                try {
                    check(RuntimeStateTreeV1.get(parentRoot, RuntimeHistoryStateValues.aggregateKey(delta.locator.key), nodes) ==
                        RuntimeStateTreePointResultV1.Absent)
                    check(RuntimeStateTreeV1.get(parentRoot, RuntimeHistoryStateValues.rowTipKey(RuntimeHistoryTableV2.AGGREGATE, packedKey), nodes) ==
                        RuntimeStateTreePointResultV1.Absent)
                } finally { packedKey.fill(0) }
                val existing = RuntimeHistoryStateValues.readReceiptEvents(parentRoot, nodes, delta.saleId)
                check(existing.size < RuntimeRetailCustomerReceiptMembershipProfile.MAX_EVENTS &&
                    existing.none { it.key.id == delta.locator.key.id })
                requireFrame(frame, frame.connection)
                check(!receiptMembershipUseDenied.value && receiptMembership === selected &&
                    receiptMembershipResource == null && selected.classifier === receiptClassifier &&
                    sameReceiptCut(selected.original, frame.native.original) &&
                    sameReceiptCut(original, frame.native.original) &&
                    selected.expectedRoot == parentRoot)
            }
        }
    }

    /** Called only after this owner's actual outer/native settlement, under its existing loan.
     * An unavailable or mismatched cut is never repaired by a live census or a default empty. */
    private suspend fun settleReceiptMembership(frame: RoomRuntimeHistoryFrame, settlement: SelfOwnedNativeRoomSettlement) {
        if (receiptMembershipUseDenied.value || !sameReceiptCut(original, frame.native.original) ||
            !sameReceiptOrigin(frame.native.original, settlement.original)) {
            invalidateReceiptMembership(); return
        }
        val selected = receiptMembership
        if (selected != null && !sameReceiptCut(selected.original, frame.native.original)) {
            invalidateReceiptMembership(); return
        }
        when (settlement.disposition) {
            SelfOwnedNativeSqlDisposition.COMMITTED -> {
                val committed = frame.retailCustomerReceiptMembershipCommit(settlement.original)
                if (committed == null) { invalidateReceiptMembership(); return }
                if (committed.installation != null) {
                    // RoomSelfOwnedBranchInstallationFrame.initialize/prepareNormalReturn
                    // (RoomLocalBranchInstallationFrame.kt) use the complete schema7
                    // RoomBranchInstallationStorage.originalFootprint and exact seed rereads:
                    // all29 tables, including AGGREGATE=0, before this frame finishes normally.
                    // Neither a missing native parent nor installation DATA alone creates empty.
                    if (selected != null || receiptMembershipResource != null ||
                        frame.native.original.record.parent != null || committed.delta != null) {
                        invalidateReceiptMembership(); return
                    }
                    val installedRoot = committed.settledRoot
                    if (installedRoot == null) { invalidateReceiptMembership(); return }
                    if (receiptMembershipUseDenied.value || !sameReceiptCut(original, frame.native.original)) {
                        invalidateReceiptMembership(); return
                    }
                    receiptMembership = ReceiptMembershipCut.CheckpointRoot(settlement.original, receiptClassifier, installedRoot)
                    if (receiptMembershipUseDenied.value) receiptMembership = null
                } else when (selected) {
                    is ReceiptMembershipCut.Scratch -> {
                        val delta = committed.delta
                        if (delta != null) {
                            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.RECEIPT_COMMITTED_INDEX_ENTERED)
                            selected.index.appendCommitted(delta.saleId, delta.locator)
                            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.RECEIPT_COMMITTED_INDEX_RETURNED)
                        }
                        if (receiptMembershipUseDenied.value || receiptMembership !== selected) {
                            invalidateReceiptMembership(); return
                        }
                        // Root and current original cut publish together under the existing owner
                        // loan, only after every required committed DATA write actually returned.
                        selected.original = settlement.original
                    }
                    is ReceiptMembershipCut.CheckpointRoot -> {
                        if (receiptMembershipUseDenied.value || receiptMembership !== selected ||
                            receiptMembershipResource != null) {
                            invalidateReceiptMembership(); return
                        }
                        if (settlement.original.record.parent != frame.native.original.record.parent) {
                            val nextRoot = committed.settledRoot
                            if (nextRoot == null) { invalidateReceiptMembership(); return }
                            selected.expectedRoot = nextRoot
                        } else if (committed.delta != null || committed.settledRoot != null) {
                            invalidateReceiptMembership(); return
                        }
                        selected.original = settlement.original
                    }
                    null -> Unit
                }
            }
            SelfOwnedNativeSqlDisposition.ROLLED_BACK, SelfOwnedNativeSqlDisposition.NOT_SUBMITTED -> {
                // Rollback can change the authenticated record digest, but cannot change
                // the SQL/native parent or publish a staged receipt EVENT.
                if (settlement.original.record.pending != null ||
                    settlement.original.record.parent != frame.native.original.record.parent) invalidateReceiptMembership()
                else selected?.original = settlement.original
            }
            SelfOwnedNativeSqlDisposition.UNKNOWN -> invalidateReceiptMembership()
        }
    }
    private fun advanceReceiptMembershipAfterAcknowledgement(before: OriginalNativeHistorySnapshot,
        after: OriginalNativeHistorySnapshot) {
        val selected = receiptMembership ?: return
        if (receiptMembershipUseDenied.value || !sameReceiptCut(selected.original, before) ||
            !sameReceiptOrigin(before, after) || before.record.parent != after.record.parent ||
            after.record.pending != null || before.record.receipt?.digest != after.record.receipt?.digest ||
            before.record.firstChild != after.record.firstChild) invalidateReceiptMembership()
        else selected.original = after
    }
    private fun advanceReceiptMembershipAfterUnmutatedRollback(
        before: OriginalNativeHistorySnapshot,
        after: OriginalNativeHistorySnapshot,
    ) {
        val selected = receiptMembership ?: return
        if (receiptMembershipUseDenied.value || !sameReceiptCut(selected.original, before) ||
            !sameReceiptOrigin(before, after) || after.record.pending != null ||
            after.record.parent != before.record.parent
        ) {
            invalidateReceiptMembership()
        } else {
            selected.original = after
            if (receiptMembershipUseDenied.value) receiptMembership = null
        }
    }
    private fun sameReceiptOrigin(left: OriginalNativeHistorySnapshot, right: OriginalNativeHistorySnapshot): Boolean =
        left.lifetimeId == right.lifetimeId && left.record.allocation.digest == right.record.allocation.digest &&
            left.record.allocation.coordinates.scope == right.record.allocation.coordinates.scope
    private fun sameReceiptCut(left: OriginalNativeHistorySnapshot, right: OriginalNativeHistorySnapshot): Boolean =
        sameReceiptOrigin(left, right) && left.recordDigest == right.recordDigest && left.record.parent == right.record.parent &&
            left.record.pending == null && right.record.pending == null

    private sealed class ReceiptMembershipCut(@Volatile var original: OriginalNativeHistorySnapshot) {
        class Scratch(
            original: OriginalNativeHistorySnapshot,
            val index: RuntimeRetailCustomerReceiptMembershipIndex,
        ) : ReceiptMembershipCut(original)

        class CheckpointRoot(
            original: OriginalNativeHistorySnapshot,
            @Volatile var classifier: RuntimeRetailCustomerReceiptEventClassifier?,
            @Volatile var expectedRoot: RuntimeStateTreeRootV1,
        ) : ReceiptMembershipCut(original)
    }
    private fun invalidateReceiptMembership() {
        // Atomic denial only: an active operation owns its root/buffers until it returns.
        receiptMembershipUseDenied.value = true
        receiptMembershipResource?.denyUse()
        receiptMembership = null
    }
    internal fun permits(observation: BranchObservation, business: Boolean): Boolean {
        val frame = active ?: return false
        val parent = frame.native.original.record.parent ?: return false
        return (if (business) mode == Mode.OPERATIONAL else permitsHeldResults) && observation.runtimeFrame === frame &&
            observation.scope == originalScope && observation.authority == originalAuthority &&
            observation.sequence.value == parent.commandSequence && observation.journalHash == parent.commandDigest &&
            observation.authority.epoch.value == parent.commandEpoch
    }
    /** A security service's wider phase is deliberately NOT a Room/native loan. Each actual
     * reserve/read/completion is separately owned; password hashing never borrows SQLite. */
    internal suspend fun <T> securityLane(block: suspend () -> T): T {
        currentCoroutineContext().ensureActive()
        // active belongs to whichever independent request holds the writer. It
        // cannot establish that THIS caller inherited its Room loan. Use the
        // actual native invocation context; each transaction still queues on loans.
        custody.requireUnborrowedRoomEntry()
        check(mode !in setOf(Mode.UNKNOWN,Mode.CLOSED))
        return block()
    }
    /** All native principal-factory callers share this bounded, cancellable queue.
     * Waiting owns neither a Room loan nor a verified identity. The existing verifier
     * still admits one operation and reads fresh protected facts after admission. */
    internal suspend fun <T> accessVerification(block: suspend () -> T): T {
        val caller = currentCoroutineContext()
        caller.ensureActive()
        custody.requireUnborrowedRoomEntry()
        if (!accessVerificationWaiters.tryAcquire()) throw RoomLocalAccessVerificationBusy()
        try {
            return accessVerificationSlot.withLock {
                caller.ensureActive()
                check(mode !in setOf(Mode.UNKNOWN, Mode.CLOSED))
                // An SDK callback deadline abandons delivery, not the actual native loan.
                // Retain admission until its original work and cleanup have really ended;
                // cancellation is rethrown before any verified identity can escape.
                val result = withContext(NonCancellable) { block() }
                caller.ensureActive()
                result
            }
        } finally { accessVerificationWaiters.release() }
    }
    /** Password derivation uses the same original native worker as Room, without borrowing
     * a database connection. Serialize admission with every writer/publication operation.
     * Once admitted, retain this lock through actual native completion even if the request
     * abandons delivery. The native watchdog is unchanged; a hash result grants no authority. */
    internal suspend fun <T> passwordWork(block: suspend () -> T): T {
        val caller = currentCoroutineContext()
        caller.ensureActive()
        custody.requireUnborrowedRoomEntry()
        return loans.withLock {
            caller.ensureActive()
            check(active == null && serialLoan == null && mode !in setOf(Mode.UNKNOWN, Mode.CLOSED))
            val result = withContext(NonCancellable) { block() }
            caller.ensureActive()
            result
        }
    }
    internal suspend fun <T> writerLoan(block: suspend (Transactor) -> T): T = loans.withLock {
        writerLoanLocked(null, block)
    }
    /** Strictly read-only loan on the sole writer; native custody refuses any prepared child. */
    internal suspend fun <T> readOnlyWriterLoan(block: suspend (Transactor) -> T): T = loans.withLock {
        writerLoanLocked(null, block, readOnly = true)
    }
    /** The creation coordinator borrows only this actual owner's writer. A fresh
     * Inserted result requires this SAME frame's native COMMITTED child/final decision;
     * no returned callback value or public receipt substitutes for that observation. */
    internal suspend fun employeeCreationWriterLoan(block: suspend (Transactor) ->
        RoomLocalSecurityOutcome<RoomLocalEmployeeCreationExecution>): RoomLocalSecurityOutcome<RoomLocalEmployeeCreationExecution> = loans.withLock {
        currentCoroutineContext().ensureActive()
        if (!operational || retailCashierPreview || active != null) protectedLocalUnavailable()
        try {
            writerLoanLocked(null, block, creationReceipt = { result ->
                when (result) {
                    is RoomLocalSecurityOutcome.Value -> (result.value as? RoomLocalEmployeeCreationExecution.Inserted)?.receipt
                    else -> null
                }
            })
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { localStorageUncertain() }
    }
    /** Fresh original cancellation needs its own actual committed tombstone child; a
     * prior Applied/Cancelled/conflict observation remains a zero-write lookup. */
    internal suspend fun employeeCreationCancellationWriterLoan(block: suspend (Transactor) ->
        RoomLocalSecurityOutcome<RoomLocalEmployeeCreationCancellationExecution>):
        RoomLocalSecurityOutcome<RoomLocalEmployeeCreationCancellationExecution> = loans.withLock {
        currentCoroutineContext().ensureActive()
        if (!operational || retailCashierPreview || active != null) protectedLocalUnavailable()
        try {
            writerLoanLocked(null, block, creationCancellationReceipt = { result ->
                when (result) {
                    is RoomLocalSecurityOutcome.Value ->
                        (result.value as? RoomLocalEmployeeCreationCancellationExecution.Recorded)?.receipt
                    else -> null
                }
            })
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { localStorageUncertain() }
    }
    /** Keep revocation serialized until the protected request has fully settled and the
     * following native operation has returned. Authentication must precede this loan. */
    internal suspend fun <T> serialPublicationLoan(block: suspend (SerialPublicationLoan) -> T): T = loans.withLock {
        currentCoroutineContext().ensureActive()
        check(operational && !retailCashierPreview && active == null)
        val loan = SerialPublicationLoan()
        check(serialLoan == null)
        serialLoan = loan
        try { block(loan) } finally { serialLoan = null }
    }

    /** Existing authenticated original DATA only, freshly checked under the same native loan.
     * A legacy/missing original is unavailable; this path never captures or repairs SDK state. */
    internal suspend fun readOriginalMasterSdk(): LocalMasterSdkOriginal = serialPublicationLoan { loan ->
        val settled = loan.original
        check(settled.record.pending == null && settled.record.issuerAcknowledgement != null)
        val originalSdk = checkNotNull(settled.record.masterSdkOriginal)
        val actual = custody.snapshotOriginal()
        check(operational && actual.lifetimeId == settled.lifetimeId && actual.recordDigest == settled.recordDigest &&
            actual.record.pending == null && actual.record.masterSdkOriginal?.descriptorDigest == originalSdk.descriptorDigest &&
            originalSdk.allocation.digest == actual.record.allocation.digest &&
            originalSdk.compositionProfile == compositionProfile &&
                originalSdk.appId == compositionProfile.appId(originalScope))
        currentCoroutineContext().ensureActive()
        originalSdk
    }

    /**
     * Zero-write provider-issued settled ancestry and event-point verification bound to this exact
     * current owner lifetime. Runs a rolled-back DEFERRED transaction on the owned Room connection
     * without mutating SQL or the native anchor. Never accepts a Boolean or head DTO.
     */
    internal suspend fun verifySettledOriginalAncestry(
        query: NativeOriginalSettledAncestryQuery,
        retailInterpreters: Map<NativeOriginalDomain, NativeOriginalImportInterpreter>,
        ownerToken: Any,
        isCurrentOwner: () -> Boolean,
        serviceIncarnationId: DomainId,
    ): NativeOriginalSettledAncestryVerification {
        currentCoroutineContext().ensureActive()
        if (!operational || !isCurrentOwner()) {
            return NativeOriginalSettledAncestryVerification.Refused(
                NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE)
        }
        val outcome: Pair<NativeOriginalSettledAncestryVerification.Reason?, RoomRuntimeHistoryFrame.VerifiedSettledAncestryPoint?> = try {
            readOnlyWriterLoan<Pair<NativeOriginalSettledAncestryVerification.Reason?, RoomRuntimeHistoryFrame.VerifiedSettledAncestryPoint?>> { connection ->
                connection.withTransaction<Pair<NativeOriginalSettledAncestryVerification.Reason?, RoomRuntimeHistoryFrame.VerifiedSettledAncestryPoint?>>(
                    Transactor.SQLiteTransactionType.DEFERRED,
                ) {
                    val frame = frameFor(connection)
                    val checked = frame.verifySettledOriginalAncestry(query, retailInterpreters)
                    rollback(checked)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return NativeOriginalSettledAncestryVerification.Refused(
                NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE)
        }
        val (refusal, point) = outcome
        currentCoroutineContext().ensureActive()
        if (refusal != null || point == null) {
            return NativeOriginalSettledAncestryVerification.Refused(
                refusal ?: NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE)
        }
        // Audit latest owner state at acceptance (lifetime, operational mode, non-pending anchor, non-rolled-back parent).
        val latest = original
        val latestParent = latest.record.parent
        if (!operational || !isCurrentOwner() ||
            latest.lifetimeId != point.nativeLifetimeId ||
            latest.record.pending != null ||
            latestParent == null ||
            latestParent.historySequence < point.liveSettledHead.historySequence ||
            (latestParent == point.liveSettledHead && latest.recordDigest != point.originalRecordDigest)) {
            return NativeOriginalSettledAncestryVerification.Refused(
                NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE)
        }
        val expectedDigest = NativeOriginalSettledAncestryQuery.settledIdentitiesDigest(query.settledIdentities)
        if (expectedDigest != query.identitiesDigest ||
            point.verifiedIdentityDigests.size != query.settledIdentities.size) {
            return NativeOriginalSettledAncestryVerification.Refused(
                NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN)
        }
        return NativeOriginalSettledAncestryVerification.Verified(
            NativeOriginalSettledAncestryProof(
                ownerToken = ownerToken,
                isCurrentOwner = isCurrentOwner,
                serviceIncarnationId = serviceIncarnationId,
                nativeLifetimeId = point.nativeLifetimeId,
                originalRecordDigest = point.originalRecordDigest,
                scope = query.scope,
                installationId = query.installationId,
                installationGenesisDigest = query.installationGenesisDigest,
                authorityAssignmentId = query.authorityAssignmentId,
                authorityDeviceId = query.authorityDeviceId,
                authorityEpoch = query.authorityEpoch,
                foundingActorId = query.foundingActorId,
                liveSettledHead = point.liveSettledHead,
                liveStateRootDigest = point.liveStateRootDigest,
                verifiedAnchorHead = query.anchorObservedHead,
                verifiedAnchorStateRootDigest = query.anchorObservedStateRootDigest,
                verifiedIdentityDigests = point.verifiedIdentityDigests,
                verifiedIdentitiesDigest = expectedDigest,
            ),
        )
    }

    internal inner class SerialPublicationLoan internal constructor() {
        private fun requireOpen() {
            check(serialLoan === this && loans.isLocked && operational && active == null)
        }
        // No suspension, native IO or new frame while selecting the last settled cut.
        internal val original: OriginalNativeHistorySnapshot get() {
            requireOpen()
            return this@RoomRuntimeHistoryOwner.original
        }
        internal suspend fun <T> writer(block: suspend (Transactor) -> T): T {
            currentCoroutineContext().ensureActive()
            requireOpen()
            return writerLoanLocked(null, block)
        }
        internal suspend fun <T> readOnlyWriter(block: suspend (Transactor) -> T): Pair<T, OriginalNativeHistorySnapshot> {
            currentCoroutineContext().ensureActive()
            requireOpen()
            var settled: OriginalNativeHistorySnapshot? = null
            val value = writerLoanLocked(
                approvedOperationId = null,
                block = block,
                readOnly = true,
                onActualSettlement = { settled = it.original },
            )
            return value to checkNotNull(settled)
        }
    }
    internal suspend fun <T> approvedCommandWriterLoan(operationId: com.ukkera.pos.types.OperationId,
        block: suspend (Transactor) -> T): T = loans.withLock {
        check(!retailCashierPreview)
        writerLoanLocked(operationId, block)
    }
    private suspend fun <T> writerLoanLocked(approvedOperationId: com.ukkera.pos.types.OperationId?,
        block: suspend (Transactor) -> T, creationReceipt: (T) -> LocalEmployeeCreationReceiptV1? = { null },
        creationCancellationReceipt: (T) -> LocalEmployeeCreationReceiptV1? = { null },
        onSettled: (RoomRuntimeHistoryFrame, SelfOwnedNativeRoomSettlement, T) -> Unit = { _, _, _ -> },
        readOnly: Boolean = false,
        maxBusyAttempts: Int = 200,
        onActualSettlement: (SelfOwnedNativeRoomSettlement) -> Unit = {}): T {
        var attempt = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            check(!checkpointAdmissionHeld && active == null && mode !in setOf(Mode.UNKNOWN, Mode.CLOSED) &&
                (approvedOperationId == null || !retailCashierPreview) &&
                (!readOnly || approvedOperationId == null))
            var entered = false
            try {
                return custody.runRoomWork(block = {
                    entered = true
                    if (!readOnly) {
                        inFlightWriteLoans.update { it + 1 }
                        writeLoanSeqlock.update { if (it == Long.MAX_VALUE) 0L else it + 1L }
                    }
                    try {
                        val native = when {
                            approvedOperationId != null -> custody.beginApprovedCommandRoomFrame(DomainId(approvedOperationId.value))
                            readOnly -> custody.beginReadOnlyRoomFrame()
                            else -> custody.beginRoomFrame()
                        }
                        var frame: RoomRuntimeHistoryFrame? = null
                        var frameClosed = false
                        var returnedSettlement: SelfOwnedNativeRoomSettlement? = null
                        var loanFailure: Throwable? = null
                        fun closeFrameSafely(primaryFailure: Throwable?): Throwable? {
                            if (frameClosed) return null
                            frameClosed = true
                            return try {
                                frame?.close()
                                null
                            } catch (cleanup: Throwable) {
                                if (primaryFailure != null && cleanup !== primaryFailure) {
                                    primaryFailure.addSuppressed(cleanup)
                                }
                                cleanup
                            } finally {
                                active = null
                            }
                        }
                        fun denyFailedLoan(failure: Throwable) {
                            durabilityVerifiedOnWriter = false
                            mode = Mode.UNKNOWN
                            invalidateReceiptMembership()
                            try {
                                val settled = returnedSettlement
                                if (settled == null) custody.retainUnknownRoomFrame(native)
                                else {
                                    // Runtime/DATA failure after an actual native return does not
                                    // make the already consumed frame's financial settlement unknown.
                                    original = settled.original
                                    custody.denyDataUse()
                                }
                            } catch (denialFailure: Throwable) {
                                if (denialFailure !== failure) failure.addSuppressed(denialFailure)
                            }
                        }
                        try {
                            // The real OUTER connection return is mandatory. Room3 schedules separate
                            // TEMP-only invalidation work; it is NOT the financial transaction's fate.
                            // Native settlement below awaits that actual work and its dispatch/restore tails.
                            val result = database.useWriterConnection { connection ->
                                if (!readOnly || !durabilityVerifiedOnWriter) {
                                    requireDurableWriter(connection)
                                    durabilityVerifiedOnWriter = true
                                } else {
                                    check(!connection.inTransaction()) { "Success must not escape an enclosing transaction" }
                                }
                                val owned = RoomRuntimeHistoryFrame(this, connection, native)
                                active = owned; frame = owned
                                block(connection)
                            }
                            checkNotNull(frame)
                            val settlement = custody.settleRoomFrameAfterOuter(native)
                            returnedSettlement = settlement // Only the actual native return establishes this boundary.
                            check(settlement.disposition != SelfOwnedNativeSqlDisposition.UNKNOWN)
                            if (readOnly) {
                                check(
                                    settlement.original.record.pending == null &&
                                        settlement.original.record.parent == original.record.parent,
                                )
                            }
                            onActualSettlement(settlement)
                            if (settlement.disposition == SelfOwnedNativeSqlDisposition.COMMITTED) checkNotNull(frame).requireNormalOuterBody()
                            creationReceipt(result)?.let { checkNotNull(frame).requireEmployeeCreationSettlement(settlement, it) }
                            creationCancellationReceipt(result)?.let {
                                checkNotNull(frame).requireEmployeeCreationCancellationSettlement(settlement, it)
                            }
                            settleReceiptMembership(checkNotNull(frame), settlement)
                            if (settlement.disposition == SelfOwnedNativeSqlDisposition.COMMITTED) {
                                val previous = original.record.parent
                                val child = checkNotNull(settlement.original.record.parent)
                                if (previous != null && child.commandSequence == previous.commandSequence + 1 &&
                                    child.commandEpoch == previous.commandEpoch) {
                                    check(child.historySequence == previous.historySequence + 1 &&
                                        child.installationGenesisDigest == previous.installationGenesisDigest)
                                    sourceAnchors.remember(child)
                                }
                            }
                            original = settlement.original
                            if (original.record.attempt?.phase == NativeHistoryAttemptPhaseV2.RETIRING) {
                                invalidateReceiptMembership(); transitionOperationalToPolicyHeld()
                            }
                            if (mode == Mode.OPERATIONAL) onSettled(checkNotNull(frame), settlement, result)
                            if (settlement.disposition == SelfOwnedNativeSqlDisposition.COMMITTED &&
                                checkNotNull(frame).containsAdmissionImage) {
                                // Serialized by this owner's real writer loan, after outer SQL and
                                // native settlement. Conflation is safe: each wake reads the whole
                                // current census, and the generation is never a durable cursor.
                                val prior = admissionGeneration.value
                                admissionGeneration.value = if (prior == Long.MAX_VALUE) 0L else prior + 1L
                            }
                            // Native settlement does not replay committed effects or reauthorize the caller.
                            result
                        } catch (failure: Throwable) {
                            loanFailure = failure
                            // Layer 2 Never-Halt-On-Business-Error Boundary (W18-LT-01):
                            // Whenever SQLite rolled back cleanly before prepareNativeChild was ever called
                            // (isCleanUnmutated == true), cleanly settle BOTH read-only AND write loans so
                            // business/validation/cancellation errors never brick a healthy Master into
                            // Mode.UNKNOWN or trigger retainUnknownRoomFrame -> halt(70).
                            if (returnedSettlement == null &&
                                native.isCleanUnmutated &&
                                failure !is RuntimeHistoryFormatRejectedV2 &&
                                failure !is CurrentPointIntegrityViolation
                            ) {
                                // Call settleRoomFrameAfterOuter directly on runRoomWork's owned root Job
                                // (never wrap in withContext(NonCancellable), which would replace the
                                // current Job and fail AndroidOwnedRoomCoroutines.drainBeforeNative's
                                // current.actor.root identity check).
                                val settled = try {
                                    custody.settleRoomFrameAfterOuter(native)
                                } catch (_: Throwable) { null }
                                if (settled != null &&
                                    (settled.disposition == SelfOwnedNativeSqlDisposition.NOT_SUBMITTED ||
                                        settled.disposition == SelfOwnedNativeSqlDisposition.ROLLED_BACK) &&
                                    settled.original.record.pending == null &&
                                    settled.original.record.parent == original.record.parent
                                ) {
                                    returnedSettlement = settled
                                    if (isNativeRetiredFailure(failure) || mode == Mode.POLICY_HELD) {
                                        original = settled.original
                                        invalidateReceiptMembership()
                                        transitionOperationalToPolicyHeld()
                                        custody.denyDataUse()
                                    } else if (settled.original.record.attempt?.phase == NativeHistoryAttemptPhaseV2.RETIRING) {
                                        original = settled.original
                                        invalidateReceiptMembership()
                                        transitionOperationalToPolicyHeld()
                                    } else {
                                        advanceReceiptMembershipAfterUnmutatedRollback(native.original, settled.original)
                                        original = settled.original
                                    }
                                    throw failure
                                }
                            }
                            // Close frame cleanly BEFORE terminal denyFailedLoan (which may retainUnknownRoomFrame -> halt(70)).
                            closeFrameSafely(failure)
                            // The mandatory unknown-frame exclusion below may terminate this process
                            // before the original caller can observe its failure. Capture static source
                            // locations only, outside native gates and under the unchanged work deadline.
                            try { reportRuntimeHistoryLoanFailure(failure) }
                            catch (_: Throwable) { /* Observation never changes mandatory denial. */ }
                            denyFailedLoan(failure)
                            throw failure
                        } finally {
                            val cleanupError = closeFrameSafely(loanFailure)
                            active = null
                            if (cleanupError != null && loanFailure == null) {
                                // SQLite COMMIT + native settlement already succeeded; log non-fatal
                                // cleanup error without transitioning a healthy Master to Mode.UNKNOWN.
                                runCatching {
                                    PosDiag.error(
                                        component = "native.database",
                                        event = "frame_close_cleanup_after_settlement",
                                        message = "Non-fatal frame cleanup error after settled Room loan",
                                        error = cleanupError,
                                    )
                                }
                            }
                        }
                    } finally {
                        if (!readOnly) {
                            writeLoanSeqlock.update { if (it == Long.MAX_VALUE) 0L else it + 1L }
                            inFlightWriteLoans.update { it - 1 }
                        }
                    }
                }, discard = { value ->
            // Actual native/SQL work has already completed independently. Only private output
            // is disposed here; cancellation never undoes or resubmits its committed effects.
            when (value) { is LocalAuthenticationResult.Authenticated -> value.tokens.destroy(); else -> Unit }
        })
            } catch (busy: NativeRoomWorkBusyBeforeSubmission) {
                if (entered || ++attempt >= maxBusyAttempts) throw busy
                delay(25L)
            }
        }
    }
    internal suspend fun prepareNativeChild(frame: RoomRuntimeHistoryFrame,child: NativeHistoryRecordedHeadV2,
        intent: NativeHistoryOriginalIntentV2,installation: SelfOwnedInstallationChild?,
        finalDeadline: NativeHistoryFinalDeadlineDeclaration?, protectedFinal: NativeHistoryProtectedFinalDeclaration?,
        businessPublications: NativeCompanyBusinessPublicationObservation? = null,
        businessPublicationDependencies: ByteArray? = null,
        ordinaryCommitEvidence: NativeOrdinaryCommitEvidenceV2? = null) {
        requireFrame(frame,frame.connection)
        custody.prepareRoomChild(frame.native,child,intent,installation,finalDeadline,protectedFinal,
            businessPublications,businessPublicationDependencies,ordinaryCommitEvidence)
    }
    internal suspend fun prepareNativeSerialChild(frame: RoomRuntimeHistoryFrame, child: NativeHistoryRecordedHeadV2,
        access: NativeSerialPrivateRequestCapsuleV1, origin: NativeSerialPrivateRequestCapsuleV1,
        declaration: NativeHistoryProtectedFinalDeclaration) {
        requireFrame(frame, frame.connection)
        check(serialLoan != null && operational && !retailCashierPreview)
        custody.prepareSerialPrivateRoomChild(frame.native, child, access, origin, declaration)
    }
    internal suspend fun bindOriginalEmployeeFrame(frame: RoomRuntimeHistoryFrame, permit: NativeLocalEmployeeProvisioningPermit): NativeEmployeeProvisioningFrame {
        requireFrame(frame, frame.connection)
        check(operational && !retailCashierPreview)
        return custody.bindOriginalEmployeeProvisioningFrame(frame.native, permit)
    }
    internal suspend fun bindOriginalEmployeePolicyFrame(frame: RoomRuntimeHistoryFrame,
        permit: NativeLocalEmployeePolicyActivationPermit): NativeEmployeePolicyActivationFrame {
        requireFrame(frame, frame.connection)
        check(operational && !retailCashierPreview)
        return custody.bindOriginalEmployeePolicyActivationFrame(frame.native, permit)
    }
    internal suspend fun bindOriginalDeviceAdmissionFrame(frame: RoomRuntimeHistoryFrame,
        permit: NativeLocalDeviceAdmissionPermit): NativeDeviceAdmissionFrame {
        requireFrame(frame, frame.connection)
        check(operational && !retailCashierPreview)
        return custody.bindOriginalDeviceAdmissionFrame(frame.native, permit)
    }
    internal fun captureFinalDeadlineNow(frame: RoomRuntimeHistoryFrame, finalWall: com.ukkera.pos.types.UtcInstant) {
        requireFrame(frame,frame.connection); custody.captureRoomFinalDeadlineNow(frame.native,finalWall)
    }
    internal fun finishNativeNow(frame: RoomRuntimeHistoryFrame) {
        requireFrame(frame,frame.connection); custody.finishRoomFrameNow(frame.native)
    }
    internal suspend fun acknowledgeInstallation() {
        check(mode == Mode.INSTALLING && active == null && original.record.parent != null)
        val before = original
        custody.acknowledgeOriginalInstallation()
        val after = custody.snapshotOriginal()
        check(after.record.pending == null && after.record.issuerAcknowledgement != null)
        advanceReceiptMembershipAfterAcknowledgement(before, after)
        original = after
        mode = if (original.record.roleIntent?.role == NativeHistoryDesiredRoleV2.RUN) Mode.OPERATIONAL else Mode.POLICY_HELD
        if (mode == Mode.POLICY_HELD) invalidateReceiptMembership()
    }
    /** Reuses the actual native completion retained after our successful outer Room return.
     * Never opens a new writer, reruns the initializer or constructs a completion from data.
     * Native still refuses if custody/continuity or its same-lifetime capability was lost. */
    internal suspend fun resumeInstallationAcknowledgement(): LocalBranchInstallationReceiptV2 = loans.withLock {
        check(hasUnacknowledgedOriginalInstallation)
        acknowledgeInstallation()
        checkNotNull(original.record.receipt)
    }
    internal suspend fun resumeAdditionalBranchInstallationAcknowledgement(
        authorizer: AdditionalBranchInstallationAuthorizerV2,
    ): LocalBranchInstallationReceiptV2 = loans.withLock {
        check(hasUnacknowledgedOriginalInstallation && mode == Mode.INSTALLING && active == null && original.record.parent != null)
        val before = original
        custody.acknowledgeAdditionalBranchInstallation(authorizer)
        val after = custody.snapshotOriginal()
        check(after.record.pending == null && after.record.issuerAcknowledgement != null)
        advanceReceiptMembershipAfterAcknowledgement(before, after)
        original = after
        mode = if (original.record.roleIntent?.role == NativeHistoryDesiredRoleV2.RUN) Mode.OPERATIONAL else Mode.POLICY_HELD
        if (mode == Mode.POLICY_HELD) invalidateReceiptMembership()
        checkNotNull(original.record.receipt)
    }
    internal fun bindNativeOriginalIntake(store: AtomicMasterStore,database: MasterRoomDatabase,
        endpoint: LocalMasterEndpoint,ingress: NativeOriginalIntake) {
        check(this.store === store && this.database === database && this.endpoint === endpoint && this.ingress == null &&
            mode == Mode.OPERATIONAL && store.ownsNativeOriginalIntake(endpoint,ingress))
        this.ingress = ingress
    }
    internal fun requireNativeOriginal(store: AtomicMasterStore,invocation: NativeOriginalIntakeInvocation,
        lease: NativeOriginalRetainedLease) {
        check(this.store === store && invocation.store === store && invocation.endpoint === endpoint &&
            ingress?.registeredSource === invocation.source && nativeInvocation === invocation && nativeLease === lease &&
            lease.invocation === invocation && invocation.scope == originalScope)
        if (invocation.denied) throw PhysicalRecordingFinalDenied()
    }
    internal suspend fun importNativeOriginal(store: AtomicMasterStore,ingress: NativeOriginalIntake,
        invocation: NativeOriginalIntakeInvocation,lease: NativeOriginalRetainedLease): NativeOriginalIntakeDisposition = loans.withLock {
        check(this.store === store && this.ingress === ingress && nativeInvocation == null && nativeLease == null &&
            ingress.registeredSource === invocation.source && invocation.endpoint === endpoint && lease.invocation === invocation)
        nativeInvocation=invocation; nativeLease=lease
        try {
            val beforeOriginal = original
            var mintedWitness: NativeOriginalImportSettlementWitness? = null
            val result = writerLoanLocked(null, { connection ->
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val frame = frameFor(connection); frame.enterTransaction(currentCoroutineContext())
                    val body = try {
                        requireNativeOriginal(store,invocation,lease)
                        store.importNativeOriginalInFrame(frame,invocation,lease)
                    } catch (denied: PhysicalRecordingFinalDenied) {
                        // This exact invocation was denied before the outer SQL return.
                        // Room and the native owner still have to establish the rollback.
                        if (!invocation.denied) throw denied
                        NativeOriginalHistoryBodyResult.HELD
                    }
                    if (body == NativeOriginalHistoryBodyResult.HELD) rollback(body)
                    body
                }
            }, onSettled = { frame, settlement, bodyResult ->
                if (bodyResult != NativeOriginalHistoryBodyResult.HELD && invocation.source.retailImportSettlementWitnessOptIn) {
                    mintedWitness = frame.mintImportSettlementWitnessAfterOuter(
                        settlement = settlement,
                        beforeOriginal = beforeOriginal,
                        bodyResult = bodyResult,
                        invocation = invocation,
                        lease = lease,
                    )
                }
            })
            val state = if (result == NativeOriginalHistoryBodyResult.HELD)
                NativeOriginalIntakeDisposition.State.DISPOSED else NativeOriginalIntakeDisposition.State.SETTLED
            NativeOriginalIntakeDisposition(invocation, state, if (state == NativeOriginalIntakeDisposition.State.SETTLED) mintedWitness else null)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: NativeRoomWorkBusyBeforeSubmission) {
            // The real custody controller declined the slot before creating Room work.
            // Dispose only this ingress lease and leave the retained original for the next sweep.
            NativeOriginalIntakeDisposition(invocation, if (active == null && mode != Mode.UNKNOWN && mode != Mode.CLOSED)
                NativeOriginalIntakeDisposition.State.DISPOSED else NativeOriginalIntakeDisposition.State.UNCERTAIN)
        }
        catch (failure: Exception) {
            reportPhysicalRecordingFailure(failure)
            NativeOriginalIntakeDisposition(invocation,NativeOriginalIntakeDisposition.State.UNCERTAIN)
        }
        finally { if (mode != Mode.UNKNOWN) { nativeInvocation=null; nativeLease=null } }
    }
    internal fun denyBusiness() {
        invalidateReceiptMembership()
        transitionOperationalToPolicyHeld()
    }
    /** Private undelivered output only, inside the same actual watched open invocation.
     * Do not await terminal custody close here: it drains this invocation before Room close. */
    internal suspend fun discardOpenedOutput() = withContext(NonCancellable) {
        denyBusiness(); custody.denyDataUse()
        check(active == null && !loans.isLocked && serialLoan == null)
        receiptMembershipResource?.abort()
    }
    internal suspend fun close() = withContext(NonCancellable) {
        // Stop admission first, then wait for this owner's actual external Room loan. Terminal
        // native cleanup remains available after one-way data denial, but cannot run SQL. It
        // drains the retained Room jobs and invokes our once-bound database::close before
        // the real driver/namespace/process lease can close or release.
        if (mode == Mode.CLOSED) return@withContext
        denyBusiness()
        loans.withLock {
            try {
                durabilityVerifiedOnWriter = false
                check(database.runtimeHistoryOwner === this@RoomRuntimeHistoryOwner && active == null)
                // Never re-enter ordinary runRoomWork after retirement, nor use a fallback
                // that forgets actual Room close. The same terminal owner retains the action.
                // A candidate created by an in-flight settled C1 may have appeared after
                // the initial denial. The loan is now drained, so deny that exact resource too.
                receiptMembershipResource?.denyUse()
                custody.close()
                receiptMembershipResource?.releaseAfterNativeClose()
                receiptMembershipResource=null; receiptMembership=null; mode=Mode.CLOSED
            } catch (failure: Throwable) { invalidateReceiptMembership(); mode=Mode.UNKNOWN; custody.denyDataUse(); throw failure }
        }
    }
    internal companion object {
        fun installation(database: MasterRoomDatabase,custody: SelfOwnedNativeHistoryCustody,
            original: OriginalNativeHistorySnapshot): RoomRuntimeHistoryOwner {
            check(original.record.parent==null && original.record.pending==null && original.record.nativeDatabase!=null &&
                original.record.attempt?.phase==NativeHistoryAttemptPhaseV2.DATABASE_BOUND)
            return RoomRuntimeHistoryOwner(database,custody,original,Mode.INSTALLING)
        }
        fun existing(database: MasterRoomDatabase,custody: SelfOwnedNativeHistoryCustody,
            admitted: RoomOriginalHistoryAdmission, openedOriginal: OriginalNativeHistorySnapshot): RoomRuntimeHistoryOwner {
            admitted.requireOpenedOriginal(openedOriginal)
            val mode = if (admitted.permitsOperationalOpen &&
                openedOriginal.record.roleIntent?.role == NativeHistoryDesiredRoleV2.RUN) Mode.OPERATIONAL else Mode.POLICY_HELD
            return RoomRuntimeHistoryOwner(database, custody, openedOriginal, mode,
                admitted.retailCustomerReceiptAuthority, admitted.sourceAnchors ?: RuntimeHistorySourceAnchors(),
                checkpointAdmissionHeld = !admitted.permitsOperationalOpen,
                rootedBusinessReads = admitted.checkpointAdmitted,
                retailCashierPreview = admitted.retailCashierPreview)
        }
    }
}

/** Startup binds an actual native read close and post-close observation to the Room driver.
 * Only admission following the complete typed audit may enable business work. */
internal class RoomOriginalHistoryAdmission private constructor(
    val original: OriginalNativeHistorySnapshot,
    val retailCustomerReceiptAuthority: RuntimeRetailCustomerReceiptMembershipAuthority?,
    val sourceAnchors: RuntimeHistorySourceAnchors?,
    private val checkpointDelivery: SelfOwnedNativeCheckpointReadDelivery? = null,
    private val checkpointProfile: CheckpointProfile? = null,
) {
    /** Fixed by the minting factory only; there is no public selector or Boolean. */
    private enum class CheckpointProfile { HELD, RETAIL_CASHIER_PREVIEW, OPERATIONAL }
    init { check((checkpointDelivery == null) == (checkpointProfile == null)) }
    val permitsOperationalOpen: Boolean get() =
        checkpointDelivery == null || checkpointProfile == CheckpointProfile.RETAIL_CASHIER_PREVIEW ||
            checkpointProfile == CheckpointProfile.OPERATIONAL
    /** Admitted from the native one-shot checkpoint delivery instead of the full audit. */
    val checkpointAdmitted: Boolean get() = checkpointDelivery != null
    /** HELD internal settled-checkpoint retail cashier preview; see [RoomRuntimeHistoryOwner.retailCashierPreview]. */
    val retailCashierPreview: Boolean get() =
        checkpointDelivery != null && checkpointProfile == CheckpointProfile.RETAIL_CASHIER_PREVIEW

    val retailCustomerReceiptMembership: RuntimeRetailCustomerReceiptMembershipSeed?
        get() = (retailCustomerReceiptAuthority as? RuntimeRetailCustomerReceiptMembershipAuthority.AuditedScratch)?.seed

    fun requireOpenedOriginal(opened: OriginalNativeHistorySnapshot) {
        check(opened.lifetimeId == original.lifetimeId && opened.recordDigest == original.recordDigest &&
            opened.record.allocation.digest == original.record.allocation.digest &&
            opened.record.allocation.coordinates.scope == original.record.allocation.coordinates.scope &&
            opened.record.nativeDatabase == original.record.nativeDatabase && opened.record.parent == original.record.parent &&
            opened.record.pending == null)
        when (val authority = retailCustomerReceiptAuthority) {
            is RuntimeRetailCustomerReceiptMembershipAuthority.AuditedScratch ->
                check(authority.seed.index.matchesPreparedAdmission(opened))
            is RuntimeRetailCustomerReceiptMembershipAuthority.CheckpointRoot ->
                check(authority.matchesOpenedOriginal(opened))
            null -> Unit
        }
    }
    companion object {
        fun afterClosedScan(selected: RuntimeHistoryReadSelection,original: OriginalNativeHistorySnapshot): RoomOriginalHistoryAdmission {
            check(selected.holds.isEmpty() && selected.recordDigest==original.recordDigest && original.record.pending==null &&
                original.record.parent!=null && original.record.issuerAcknowledgement!=null &&
                original.record.receipt?.digest==selected.receipt.digest)
            val membership = selected.retailCustomerReceiptMembership
            membership?.let { check(it.recordDigest == original.recordDigest &&
                it.scope == original.record.allocation.coordinates.scope && it.index.matchesPreparedAdmission(original)) }
            return RoomOriginalHistoryAdmission(
                original,
                membership?.let { RuntimeRetailCustomerReceiptMembershipAuthority.AuditedScratch(it) },
                selected.sourceAnchors,
            )
        }

        /**
         * Held scratch-free admission path binding operational receipt membership directly to
         * the verified settled checkpoint root and installed classifier. Still requires a
         * complete closed full-audit scan; shortened RUN admission remains disabled.
         */
        fun afterClosedScanWithCheckpointReceiptRoot(
            selected: RuntimeHistoryReadSelection,
            original: OriginalNativeHistorySnapshot,
            binding: RuntimeRetailCustomerReceiptCheckpointBinding,
        ): RoomOriginalHistoryAdmission {
            check(selected.holds.isEmpty() && selected.recordDigest == original.recordDigest &&
                original.record.pending == null && original.record.parent != null &&
                original.record.issuerAcknowledgement != null &&
                original.record.receipt?.digest == selected.receipt.digest &&
                selected.retailCustomerReceiptMembership == null &&
                binding.matches(original))
            return RoomOriginalHistoryAdmission(original, binding.toHeldAuthority(), selected.sourceAnchors)
        }

        /**
         * Held bounded settled-checkpoint admission kept disconnected from [RuntimeHistoryStartup]
         * until checked current-input coverage is qualified. A separately verified receipt
         * classifier profile may supply membership. Typed history and source anchors still
         * require their own proofs.
         */
        fun afterSettledCheckpointVerification(
            verified: RuntimeHistoryVerifiedCheckpointLedgers,
            delivery: SelfOwnedNativeCheckpointReadDelivery,
        ): RoomOriginalHistoryAdmission {
            val original = delivery.original
            val record = original.record
            check(verified.originalRecordDigest == original.recordDigest &&
                verified.settledHead == record.parent &&
                record.nativeDatabase != null && record.pending == null && record.parent != null &&
                record.firstChild != null && record.receipt != null && record.issuerAcknowledgement != null &&
                record.attempt?.phase == NativeHistoryAttemptPhaseV2.COMPLETED &&
                record.retiredAttempts.all { it.issuerRetirementDigest != null })
            val membership = verified.receiptMembership?.also {
                check(it.stateRoot == verified.stateRoot && it.matchesOpenedOriginal(original))
            }
            return RoomOriginalHistoryAdmission(original, membership, null, checkpointDelivery = delivery,
                checkpointProfile = CheckpointProfile.HELD)
        }

        /**
         * HELD internal settled-checkpoint retail cashier preview. Same exact checks as
         * [afterSettledCheckpointVerification], plus the original RUN role intent and a REQUIRED
         * installed-classifier receipt membership bound to the verified checkpoint root. The
         * native side must consume the same delivery through its separately named preview
         * admission. Source anchors stay empty (limitation), so anchored current-source reads
         * remain unavailable rather than inferred.
         */
        fun afterSettledCheckpointVerificationForRetailCashierPreview(
            verified: RuntimeHistoryVerifiedCheckpointLedgers,
            delivery: SelfOwnedNativeCheckpointReadDelivery,
        ): RoomOriginalHistoryAdmission {
            val original = delivery.original
            val record = original.record
            check(verified.originalRecordDigest == original.recordDigest &&
                verified.settledHead == record.parent &&
                record.nativeDatabase != null && record.pending == null && record.parent != null &&
                record.firstChild != null && record.receipt != null && record.issuerAcknowledgement != null &&
                record.attempt?.phase == NativeHistoryAttemptPhaseV2.COMPLETED &&
                record.retiredAttempts.all { it.issuerRetirementDigest != null } &&
                record.roleIntent?.role == NativeHistoryDesiredRoleV2.RUN)
            val membership = checkNotNull(verified.receiptMembership).also {
                check(it.stateRoot == verified.stateRoot && it.matchesOpenedOriginal(original))
            }
            // The preview can acquire the founding cohost catalogue. A consumed employee
            // requires a separately qualified physical-custody acquisition path.
            check(verified.employeeEnrollmentSequences.isEmpty())
            return RoomOriginalHistoryAdmission(original, membership, null, checkpointDelivery = delivery,
                checkpointProfile = CheckpointProfile.RETAIL_CASHIER_PREVIEW)
        }

        /**
         * Qualified O(1) settled-checkpoint operational admission for clean settled RUN stores.
         * Requires the exact same schema, boundary, state-tree root, external company-ledger,
         * receipt-membership, and native post-close reobservation proofs as preview admission,
         * without restricting to single-cohost stores or cashier-preview lanes.
         */
        fun afterSettledCheckpointVerificationForOperational(
            verified: RuntimeHistoryVerifiedCheckpointLedgers,
            delivery: SelfOwnedNativeCheckpointReadDelivery,
        ): RoomOriginalHistoryAdmission {
            val original = delivery.original
            val record = original.record
            check(verified.originalRecordDigest == original.recordDigest &&
                verified.settledHead == record.parent &&
                !verified.hasPurchasingOrders &&
                verified.hasStockActivation &&
                record.nativeDatabase != null && record.pending == null && record.parent != null &&
                record.firstChild != null && record.receipt != null && record.issuerAcknowledgement != null &&
                record.attempt?.phase == NativeHistoryAttemptPhaseV2.COMPLETED &&
                record.retiredAttempts.all { it.issuerRetirementDigest != null } &&
                record.roleIntent?.role == NativeHistoryDesiredRoleV2.RUN)
            val membership = checkNotNull(verified.receiptMembership).also {
                check(it.stateRoot == verified.stateRoot && it.matchesOpenedOriginal(original))
            }
            return RoomOriginalHistoryAdmission(original, membership, null, checkpointDelivery = delivery,
                checkpointProfile = CheckpointProfile.OPERATIONAL)
        }
    }
}

internal suspend fun <T> MasterRoomDatabase.runtimeWriterConnection(block: suspend (Transactor)->T): T {
    val owner = runtimeHistoryOwner
    // Nullable callback results still belong to the original settled loan.
    return if (owner != null) owner.writerLoan(block) else withDirectWriterSeqlock { useWriterConnection(block) }
}

internal suspend fun <T> MasterRoomDatabase.runtimeReadOnlyWriterConnection(block: suspend (Transactor) -> T): T {
    val owner = runtimeHistoryOwner
    return if (owner != null) owner.readOnlyWriterLoan(block) else useWriterConnection(block)
}

internal suspend fun <T> MasterRoomDatabase.runtimeConcurrentReaderConnection(block: suspend (Transactor) -> T): T {
    val owner = runtimeHistoryOwner
    return if (owner != null) owner.readOnlyWriterLoan(block) else useReaderConnection(block)
}

internal fun MasterRoomDatabase.isCleanlyRetiredReadOnlyFailure(failure: Throwable): Boolean =
    runtimeHistoryOwner?.isCleanlyRetiredReadOnlyFailure(failure) == true

internal suspend fun <T> MasterRoomDatabase.runtimeApprovedWriterConnection(operationId: com.ukkera.pos.types.OperationId?,
    block: suspend (Transactor)->T): T {
    if (operationId == null) return runtimeWriterConnection(block)
    val owner = runtimeHistoryOwner
    return if (owner != null) owner.approvedCommandWriterLoan(operationId, block) else withDirectWriterSeqlock { useWriterConnection(block) }
}
