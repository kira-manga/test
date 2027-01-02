package com.ukkera.pos.database

import androidx.room3.Transactor
import com.ukkera.pos.database.setup.SavedOriginalSetupV1
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.security.AuthenticatedPrincipal
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.AuthorizationRequirement
import com.ukkera.pos.security.AuthorizationSnapshot
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalEmployeePrincipal
import com.ukkera.pos.security.NativeCompanyBusinessPublicationSnapshot
import com.ukkera.pos.security.NativeCompanyPublicationTrust
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Ordinary handlers retain only CommandReadView. Protected current authorization can bind only
 * the exact owner-bearing view created inside the kernel's actual writer. The legacy two-arg
 * constructor supplies no protected authority and remains useful for ordinary typed read tests.
 */
internal class TransactionView private constructor(
    override val scope: BranchScope,
    internal val dao: MasterDao,
    internal val writer: WriterOwner?,
    internal val physicalTrace: PhysicalInstructionReadTrace? = null,
    private val nativeOriginalFrame: RoomRuntimeHistoryFrame? = null,
) : StockRelationalReadView {
    internal constructor(scope: BranchScope, dao: MasterDao) : this(scope, dao, null)

    internal class WriterOwner(
        val database: MasterRoomDatabase,
        val connection: Transactor,
        val coroutineContext: CoroutineContext,
        val principal: LocalEmployeePrincipal,
        val historyFrame: RoomRuntimeHistoryFrame?,
    )

    internal class SerialRegistrationClockOwner(val store: AtomicMasterStore, val clock: MasterClock)

    private enum class Phase { BODY, PREPARING, PREPARED, FINISHED, CLOSED }
    private enum class Failure { AUTHORIZATION, STORAGE }

    private var stockLoan: StockSqlLoan? = null
    private var stockCodec: StockCanonicalProjectionV2? = null
    private var checkoutRead: CheckoutReadScope? = null
    private var businessPointCheckpoint: RuntimeHistoryCheckoutState? = null
    // Rooted owners only: the SAME bound parent-root state, retained past preparation and
    // guarded so every later proof re-asserts that this frame captured no business change.
    private var commitPhaseCheckpoint: RuntimeHistoryCheckoutState? = null
    private var stockAccess: StockRelationalAccess? = null
    private var phase = Phase.BODY
    private var failure: Failure? = null
    private var cancellation: CancellationException? = null
    internal var diagnosticCause: Throwable? = null
        private set
    internal var serialRegistrationClock: SerialRegistrationClockOwner? = null
        private set
    internal var nativeBusinessPublicationTrust: NativeCompanyPublicationTrust? = null
        private set
    private var returnEntitlementWitness = false
    private var returnEntitlementWitnessReplay = false
    internal var localAuthorization: RoomCurrentLocalAuthorizationBinding? = null
        private set
    private var actionApproval: RoomActionApprovalBinding? = null
    private var actionApprovalId: DomainId? = null
    private var actionApprovalRequirement: AuthorizationRequirement? = null
    internal var physicalAuthorization: PhysicalInstructionAuthorizationFrame? = null
        private set

    private val localDisplay = TransactionViewLocalDisplaySupport(this)
    private val historicalSources = TransactionViewHistoricalSourceAdapter(this)

    internal companion object {
        internal fun forWriter(
            scope: BranchScope,
            dao: MasterDao,
            database: MasterRoomDatabase,
            connection: Transactor,
            coroutineContext: CoroutineContext,
            principal: LocalEmployeePrincipal,
            physicalTrace: PhysicalInstructionReadTrace? = null,
        ): TransactionView {
            val history = database.runtimeHistoryOwner?.frameFor(connection)
            return TransactionView(scope, dao, WriterOwner(database, connection, coroutineContext, principal, history), physicalTrace).also {
                history?.bindView(it, coroutineContext, principal)
            }
        }

        /** No employee authority: exact original-history frame, same real connection and loan. */
        internal fun forNativeOriginal(
            scope: BranchScope,
            dao: MasterDao,
            frame: RoomRuntimeHistoryFrame,
            store: AtomicMasterStore,
            invocation: NativeOriginalIntakeInvocation,
            lease: NativeOriginalRetainedLease,
        ): TransactionView {
            val view = TransactionView(scope, dao, null, nativeOriginalFrame = frame)
            frame.bindNativeOriginalView(store, invocation, lease, view)
            return view
        }
    }

    internal fun bindStock(store: AtomicMasterStore, database: MasterRoomDatabase, codec: StockCanonicalProjectionV2) {
        ensureBody()
        val actual = writer ?: unavailable()
        check(actual.database === database && actual.principal.scope == store.scope && scope == store.scope)
        val existing = stockLoan
        if (existing != null) { check(existing.owner === store && stockCodec === codec); return }
        val loan = StockSqlLoan(store, scope, DomainId.random(), actual.connection, actual.coroutineContext, physicalTrace)
        stockLoan = loan; stockCodec = codec
        stockAccess = StockRelationalAccess(
            loan,
            codec,
            checkoutStateSource = { selected ->
                if (checkoutRead == selected) actual.historyFrame?.checkoutState(this) else null
            },
            recordedPaymentStockSource = { original, producers, interactiveStart ->
                actual.historyFrame?.recordedPaymentStock(this, original, producers, interactiveStart)
            },
        )
    }

    internal fun bindNativeBusinessPublicationTrust(
        store: AtomicMasterStore,
        database: MasterRoomDatabase,
        trust: NativeCompanyPublicationTrust,
    ) {
        ensureBody()
        val actual = writer ?: unavailable()
        check(actual.database === database && actual.principal.scope == store.scope && scope == store.scope)
        val existing = nativeBusinessPublicationTrust
        if (existing != null) {
            check(existing === trust)
            return
        }
        nativeBusinessPublicationTrust = trust
    }

    /** Called by the actual kernel with its existing clock, never a handler-supplied source. */
    internal fun bindSerialRegistrationClock(
        store: AtomicMasterStore,
        database: MasterRoomDatabase,
        clock: MasterClock,
    ) {
        ensureBody()
        val actual = writer ?: unavailable()
        check(actual.database === database && actual.principal.scope == store.scope && scope == store.scope)
        val existing = serialRegistrationClock
        if (existing != null) {
            check(existing.store === store && existing.clock === clock)
            return
        }
        serialRegistrationClock = SerialRegistrationClockOwner(store, clock)
    }

    internal fun bindLocalDisplayDelivery(
        store: AtomicMasterStore,
        database: MasterRoomDatabase,
        owner: RoomLocalDisplayDeliveryOwner,
    ) = localDisplay.bindLocalDisplayDelivery(store, database, owner)

    internal fun bindLocalDisplayRpcAudience(audience: RoomLocalDisplayRpcAudience) =
        localDisplay.bindLocalDisplayRpcAudience(audience)

    internal fun localDisplayDeliveryAccess(): MasterLocalDisplayDeliveryAccess? =
        localDisplay.localDisplayDeliveryAccess()

    /** The concrete registered reader owns this entire projection; absence cannot fall back. */
    internal fun enterLocalDisplayRead(reader: MasterLocalDisplayReadHandler) =
        localDisplay.enterLocalDisplayRead(reader)

    /** Preparation samples support, but only actual current admission relies on it. Earlier
     * identity/conflict/permission/recovery refusals must not become source refusals at return. */
    internal fun armLocalDisplaySupport() = localDisplay.armLocalDisplaySupport()

    internal suspend fun consumeLocalDisplayIntent(
        owner: RoomLocalDisplayDeliveryOwner,
        operationId: OperationId,
        ordinal: Int,
        expectedBody: StoredBytes,
    ) = localDisplay.consumeLocalDisplayIntent(owner, operationId, ordinal, expectedBody)

    internal fun bindNativeStock(store: AtomicMasterStore, frame: RoomRuntimeHistoryFrame, codec: StockCanonicalProjectionV2) {
        ensureBody()
        check(writer == null && nativeOriginalFrame === frame && stockLoan == null && store.scope == scope)
        val loan = StockSqlLoan(store, scope, DomainId.random(), frame.connection, frame.coroutineContext)
        stockLoan = loan; stockCodec = codec
        stockAccess = StockRelationalAccess(loan, codec, checkoutStateSource = null, recordedPaymentStockSource = { original, producers, interactiveStart ->
            check(interactiveStart == null)
            frame.recordedNativePaymentStock(this, original, producers)
        })
    }

    internal fun bindNativeRecordedPaymentStart(start: RetainedCommandEvidence) {
        ensureBody()
        check(nativeOriginalFrame != null && writer == null)
        stockAccess?.bindNativeRecordedPaymentStart(start)
    }

    override suspend fun stockRelationalAccess(): StockRelationalAccess {
        ensureBody()
        // Only the kernel-installed loan is admitted. Its actual rows/claims/originals and
        // fixed ranges are traced, and incomplete page traversal forbids trace finalization.
        if (physicalAuthorization != null) { physicalTrace?.fail(); unavailable() }
        val access = stockAccess ?: unavailable()
        access.loan.requireBody()
        return access
    }

    internal suspend fun <T> withLiteralRevalidationBatch(use: suspend () -> T): T {
        ensureBody()
        val access = stockAccess ?: return use()
        return access.originals.withLiteralRevalidationBatch(use)
    }

    /** The kernel confines checkout reads to the relevant retail payment phase. */
    internal fun bindCheckoutRead(selected: CheckoutReadScope) {
        ensureBody()
        check(checkoutRead == null)
        checkoutRead = selected
    }

    internal suspend fun bindStockPlanCheckpoint() {
        ensureBody()
        val access = stockAccess ?: return
        val selected = writer?.historyFrame?.checkoutState(this) ?: return
        access.bindPlanCheckpoint(selected)
    }

    internal suspend fun bindDirectReceivingStockPlan(operationId: OperationId) {
        ensureBody()
        stockAccess?.bindDirectReceivingPlan(operationId)
    }

    internal suspend fun bindDirectCollectionStockPlan(operationId: OperationId) {
        ensureBody()
        stockAccess?.bindDirectCollectionPlan(operationId)
    }

    internal suspend fun bindStockPreparationCheckpoint(retailReturn: Boolean = false, retailReturnIssueCut: Boolean = false) {
        ensureBody()
        val access = stockAccess ?: return
        val selected = writer?.historyFrame?.checkoutState(this) ?: return
        access.bindPreparationCheckpoint(selected, retailReturn, retailReturnIssueCut)
    }

    internal suspend fun bindCashierRecordedPaymentRead() {
        ensureBody()
        stockAccess?.bindCashierRecordedPaymentRead()
    }

    internal suspend fun bindAcceptedReturnPaymentRead(actor: DomainId) {
        ensureBody()
        stockAccess?.bindAcceptedReturnPaymentRead(actor)
    }

    internal suspend fun <T> withBatchReadSelectionCut(
        selectedCheckoutRead: CheckoutReadScope?,
        cashierRecordedPayment: Boolean,
        acceptedReturnActor: DomainId?,
        block: suspend () -> T,
    ): T {
        ensureBody()
        check(checkoutRead == null)
        if (selectedCheckoutRead != null) bindCheckoutRead(selectedCheckoutRead)
        if (cashierRecordedPayment) bindCashierRecordedPaymentRead()
        if (acceptedReturnActor != null) bindAcceptedReturnPaymentRead(acceptedReturnActor)
        return try {
            block()
        } finally {
            checkoutRead = null
            stockAccess?.clearBatchReadSelectionCuts()
        }
    }

    internal suspend fun bindNativeRetailCaptureCheckpoint(frame: RoomRuntimeHistoryFrame) {
        bindNativeOriginalCaptureCheckpoint(frame, NativeOriginalDomain.RETAIL_PAYMENT_V3)
    }

    internal suspend fun bindNativeOriginalCaptureCheckpoint(frame: RoomRuntimeHistoryFrame, domain: NativeOriginalDomain) {
        ensureBody()
        check(writer == null && nativeOriginalFrame === frame && businessPointCheckpoint == null)
        val state = frame.nativeOriginalCaptureState(this, domain)
        businessPointCheckpoint = state
        // Rooted owners only: native Capture's stock rows, claims, originals and supported
        // complete ranges prove against this SAME empty-capture cut instead of a raw census.
        if (rootedBusinessReads()) stockAccess?.bindCommitPhaseCheckpoint(state)
    }

    internal suspend fun bindBusinessPointCheckpoint() {
        ensureBody()
        // Root authentication is in addition to the same actual trace. Physical
        // publication still retains and invalidates every observed live dependency.
        check(businessPointCheckpoint == null)
        businessPointCheckpoint = writer?.historyFrame?.checkoutState(this)
    }

    internal suspend fun bindRecordedInteractiveRetailStart(start: PhysicalRecordingCommittedStart) {
        ensureBody()
        check(physicalTrace != null && writer != null && nativeOriginalFrame == null)
        when (start.startKind) {
            PhysicalRecordingStartKind.PAYMENT -> check(checkoutRead == CheckoutReadScope.STOCK_RESERVATION)
            PhysicalRecordingStartKind.REFUND -> check(checkoutRead == null)
        }
        stockAccess?.bindRecordedInteractiveRetailStart(start)
    }

    internal suspend fun finishPreparationCheckpoints(commitPhase: Boolean = false) {
        ensureBody()
        stockAccess?.finishPreparationCheckpoint()
        stockAccess?.finishCommitPhaseCheckpoint()
        val prepared = businessPointCheckpoint
        prepared?.requireCut()
        businessPointCheckpoint = null
        // Exhaustive owners keep their original behavior: later reads are unproved DATA there.
        // A rooted owner keeps proving later commit-phase reads against the same unmutated
        // parent root. Without a bound state it keeps refusing (requireRootedFallbackAbsent).
        if (!commitPhase || prepared == null || !rootedBusinessReads()) return
        check(commitPhaseCheckpoint == null)
        val frame = writer?.historyFrame ?: return
        val guarded = prepared.guarded { frame.requireBusinessParentUnmutated(this) }
        guarded.requireCut()
        commitPhaseCheckpoint = guarded
        stockAccess?.bindCommitPhaseCheckpoint(guarded)
    }

    /** End of a rooted commit phase: before the first business write. The parent root then no
     * longer describes this frame, so any later unproved business read refuses again. */
    internal suspend fun finishCommitPhaseProof() {
        ensureBody()
        val retained = commitPhaseCheckpoint ?: return
        retained.requireCut()
        commitPhaseCheckpoint = null
        stockAccess?.finishCommitPhaseCheckpoint()
    }

    private fun pointProof(): RuntimeHistoryCheckoutState? = businessPointCheckpoint ?: commitPhaseCheckpoint

    /** Held financial witness observation for this one CASE writer; grants nothing. */
    internal fun bindReturnEntitlementWitness() {
        ensureBody()
        check(writer != null && !returnEntitlementWitness)
        returnEntitlementWitness = true
    }

    override suspend fun returnEntitlementWitnessHeld(): Boolean {
        ensureBody()
        // Detached DAO readers and native-original mirrors never observe or write the witness.
        return returnEntitlementWitness && writer != null
    }

    internal fun bindReturnEntitlementWitnessReplay() {
        ensureBody()
        check(writer != null && !returnEntitlementWitnessReplay)
        returnEntitlementWitnessReplay = true
    }

    override suspend fun returnEntitlementWitnessReplayHeld(): Boolean {
        ensureBody()
        return returnEntitlementWitnessReplay && writer != null
    }

    override suspend fun reportReturnEntitlementWalk(line: String) {
        // Held diagnostics only, writer views only; the bound switches are reported, never consulted.
        if (writer != null && retainedOriginalReadProfileEnabled())
            reportRetainedOriginalReadProfile("$line witness=$returnEntitlementWitness replay=$returnEntitlementWitnessReplay")
    }

    internal fun bindStockCommand(context: CommandContext) {
        ensureBody()
        stockLoan?.let { loan ->
            check(context.scope == scope && loan.commandContext == null && loan.readCapture == null)
            loan.commandContext = context
        }
    }

    internal suspend fun validateStockReadEvidence(plan: ProposedOutcome.Apply) {
        ensureBody()
        val access = stockAccess
        if (access == null) check(plan.changes.none { it.key.kind == StockReadEvidenceV1.KIND })
        else access.validateReadEvidence(plan)
    }

    internal suspend fun originalForKernel(operationId: OperationId): RetainedOriginalV2? =
        tracedRetainedRead(operationId) {
            val access = stockAccess
            if (access == null) retainedCommand(operationId)?.let { RetainedOriginalV2.Legacy(it) }
            else access.originals.read(operationId).also { ensureBody() }
        }

    /** Kernel execute-idempotency and lookup read: preserves full literal/fragment checks and
     * compares the selected pair or proved both-absent result against the admitted native frame's
     * settled checkpoint root (including when no stock codec is installed and in POLICY_HELD). */
    internal suspend fun settledOriginalForKernel(operationId: OperationId): RetainedOriginalV2? =
        tracedRead(PhysicalReadDependency.Retained(operationId)) {
            val frame = writer?.historyFrame
            val access = stockAccess
            val original = if (access == null) retainedCommand(operationId)?.let { RetainedOriginalV2.Legacy(it) }
            else access.readKernelOriginal(operationId) {
                pointProof() ?: frame?.checkoutState(this)
            }.also { ensureBody() }
            if (frame != null) {
                try {
                    frame.verifySettledRetainedOriginal(this, operationId, original)
                } catch (cancelled: CancellationException) {
                    recordCancellation(cancelled)
                    throw cancelled
                } catch (failure: Exception) {
                    recordDiagnosticCause(failure)
                    unavailable()
                }
            }
            original
        }

    /** Legacy RPC-lookup companion using the same settled checkpoint root verification without
     * altering ordinary [retainedCommand] callers. */
    internal suspend fun settledRetainedCommand(operationId: OperationId): RetainedCommandEvidence? =
        tracedRead(PhysicalReadDependency.Retained(operationId)) {
            val frame = writer?.historyFrame
            val evidence = retainedCommand(operationId)
            if (frame != null) {
                try {
                    frame.verifySettledRetainedOriginal(this, operationId, evidence?.let { RetainedOriginalV2.Legacy(it) })
                } catch (cancelled: CancellationException) {
                    recordCancellation(cancelled)
                    throw cancelled
                } catch (failure: Exception) {
                    recordDiagnosticCause(failure)
                    unavailable()
                }
            }
            evidence
        }

    internal fun ownedBy(database: MasterRoomDatabase, principal: LocalEmployeePrincipal): Boolean {
        ensureBody()
        val owner = writer ?: return false
        return owner.database === database && owner.principal === principal
    }

    internal suspend fun settledReservationAggregate(key: AggregateKey): StoredAggregate? =
        tracedRead(PhysicalReadDependency.Aggregate(key)) {
            check(key.kind == ReservedOperations.KIND)
            val frame = writer?.historyFrame
            // A rooted owner accepts the SAME settled-root reservation verification as this
            // point's proof instead of refusing before it can run. Without a writer frame it
            // still refuses. Exhaustive owners keep the original read-then-verify order.
            var verified = false
            val settled: (suspend (StoredAggregate?) -> Unit)? = if (frame != null && rootedBusinessReads()) { selected ->
                frame.verifySettledReservationAggregate(this, key, selected)
                verified = true
            } else null
            val row = tracedPointRead { trace -> pointAggregate(key, trace, settled) }
            if (!verified) frame?.verifySettledReservationAggregate(this, key, row)
            row
        }

    override suspend fun aggregate(key: AggregateKey): StoredAggregate? = tracedPointRead { trace -> pointAggregate(key, trace, null) }

    override suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> = tracedPointRead { trace ->
        requireProtocolName(kind)
        require(ids.size <= MAX_CURRENT_POINT_BATCH) { "Aggregate batch exceeds supported bounds" }
        if (ids.isEmpty()) return@tracedPointRead emptyMap()
        val uniqueIds = ids.distinct()
        val rows = readCurrentAggregates(dao, scope, kind, uniqueIds, ::ensureBody)
        for (id in uniqueIds) {
            val key = AggregateKey(kind, id)
            val row = rows[id]
            val proved = stockAccess?.verifyCurrentAggregate(key, row) == true ||
                pointProof()?.let { it.requireAggregate(key, row); true } == true
            if (!proved) requireRootedFallbackAbsent()
            (writer?.historyFrame ?: nativeOriginalFrame)?.recordAggregate(key, row)
            stockLoan?.readCapture?.aggregate(key, row)
            if (proved) trace?.addAggregatePoint(key, row) else trace?.add(PhysicalReadDependency.Aggregate(key))
        }
        rows
    }

    /** [rootedProof] is only supplied on a rooted owner and runs only when no bound state proved
     * the row; it then is this point's proof. Otherwise an unproved rooted read refuses. */
    private suspend fun pointAggregate(
        key: AggregateKey,
        trace: PhysicalInstructionReadTrace?,
        rootedProof: (suspend (StoredAggregate?) -> Unit)?,
    ): StoredAggregate? {
        val row = readCurrentAggregate(dao, scope, key, ::ensureBody)
        val proved = stockAccess?.verifyCurrentAggregate(key, row) == true ||
            pointProof()?.let { it.requireAggregate(key, row); true } == true ||
            rootedProof?.let { it(row); true } == true
        if (!proved) requireRootedFallbackAbsent()
        (writer?.historyFrame ?: nativeOriginalFrame)?.recordAggregate(key, row)
        stockLoan?.readCapture?.aggregate(key, row)
        if (proved) trace?.addAggregatePoint(key, row) else trace?.add(PhysicalReadDependency.Aggregate(key))
        return row
    }

    override suspend fun retailCustomerReceiptEventMembership(saleId: DomainId): List<RuntimeRetailCustomerReceiptEventLocator>? =
        historicalSources.retailCustomerReceiptEventMembership(saleId)

    override suspend fun originalNativeBusinessPublications(): NativeCompanyBusinessPublicationSnapshot? =
        historicalSources.originalNativeBusinessPublications()

    override suspend fun qualifiedSerialRegistrationTime(): QualifiedSerialRegistrationTime? =
        historicalSources.qualifiedSerialRegistrationTime()

    override suspend fun claim(key: ClaimKey): DomainId? = tracedPointRead { trace ->
        val owner = readCurrentClaim(dao, scope, key, ::ensureBody)
        val proved = stockAccess?.verifyCurrentClaim(key, owner) == true ||
            pointProof()?.let { it.requireClaim(key, owner); true } == true
        if (!proved) requireRootedFallbackAbsent()
        (writer?.historyFrame ?: nativeOriginalFrame)?.recordClaim(key, owner)
        stockLoan?.readCapture?.append(StreamedSourceObservationV2.Claim(key, owner))
        if (proved) trace?.addClaimPoint(key, owner) else trace?.add(PhysicalReadDependency.Claim(key))
        owner
    }

    override suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> = tracedPointRead { trace ->
        requireProtocolName(namespace)
        require(keys.size <= MAX_CURRENT_POINT_BATCH) { "Claim batch exceeds supported bounds" }
        if (keys.isEmpty()) return@tracedPointRead emptyMap()
        val uniqueKeys = keys.distinct()
        val owners = readCurrentClaims(dao, scope, namespace, uniqueKeys, ::ensureBody)
        for (rawKey in uniqueKeys) {
            val key = ClaimKey(namespace, rawKey)
            val owner = owners[rawKey]
            val proved = stockAccess?.verifyCurrentClaim(key, owner) == true ||
                pointProof()?.let { it.requireClaim(key, owner); true } == true
            if (!proved) requireRootedFallbackAbsent()
            (writer?.historyFrame ?: nativeOriginalFrame)?.recordClaim(key, owner)
            stockLoan?.readCapture?.append(StreamedSourceObservationV2.Claim(key, owner))
            if (proved) trace?.addClaimPoint(key, owner) else trace?.add(PhysicalReadDependency.Claim(key))
        }
        owners
    }

    override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage = tracedRead(PhysicalReadDependency.Range(kind)) {
        requireProtocolName(kind)
        require(limit in 1..100) { "Aggregate key page exceeds supported bounds" }
        ensureBody()
        if (kind in StockRelationalKindsV2.all) physicalTrace?.stockKeysStart(kind, after)
        val rows = try {
            dao.aggregateKeys(scope.storageKey(), kind, after?.value, limit + 1)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            throw CurrentPointIntegrityViolation("Current stored key unavailable")
        }
        ensureBody()
        val ids = try {
            check(rows.size <= limit + 1)
            val parsed = rows.map { DomainId(checkNotNull(it.boundedId)) }
            check(parsed.zipWithNext().all { (a, b) -> a.value < b.value })
            check(after == null || parsed.all { it.value > after.value })
            parsed
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            throw CurrentPointIntegrityViolation("Current stored key unavailable")
        }
        val selected = ids.take(limit)
        val next = if (ids.size > limit) selected.last() else null
        val page = AggregateKeyPage(selected.map { AggregateKey(kind, it) }, next)
        if (stockAccess?.verifyCurrentAggregateKeys(kind, after, limit, page) != true) {
            val checkpoint = pointProof()
            if (checkpoint != null) checkpoint.requireAggregateKeys(kind, after, limit, page)
            else requireRootedFallbackAbsent()
        }
        if (kind in StockRelationalKindsV2.all) physicalTrace?.stockKeysEnd(kind, next)
        page
    }

    override suspend fun claimKeys(namespace: String, prefix: String, after: String?, limit: Int): ClaimKeyPage = nonPhysicalOwnedRead {
        readCurrentClaimKeys(dao, scope, namespace, prefix, after, limit, ::ensureBody).also {
            if (stockAccess?.verifyCurrentClaimKeys(namespace, prefix, after, limit, it) != true) {
                val checkpoint = pointProof()
                if (checkpoint != null) checkpoint.requireClaimKeys(namespace, prefix, after, limit, it)
                else requireRootedFallbackAbsent()
            }
        }
    }

    internal suspend fun handoffRecipients(orderId: DomainId, after: DomainId?, limit: Int): LocalHandoffRecipientPage =
        historicalSources.handoffRecipients(orderId, after, limit)
    internal suspend fun handoffRecipient(orderId: DomainId, recipientId: DomainId,
        action: com.ukkera.pos.security.SecurityAction = com.ukkera.pos.security.SecurityAction.ORDER_HANDOFF): LocalHandoffRecipient? =
        historicalSources.handoffRecipient(orderId, recipientId, action)
    internal suspend fun handoffInboxTarget(): DomainId? =
        historicalSources.handoffInboxTarget()
    internal suspend fun issueHandoffCursor(phase: String, after: String?): String =
        historicalSources.issueHandoffCursor(phase, after)
    internal suspend fun resumeHandoffCursor(phase: String, handle: String): LocalHandoffCursorPosition? =
        historicalSources.resumeHandoffCursor(phase, handle)

    override suspend fun financialOriginalSources(operationId: OperationId): RuntimeHistoricalFinancialSources? =
        historicalSources.financialOriginalSources(operationId)

    override suspend fun cashConfigurationOriginalSources(operationId: OperationId): RuntimeHistoricalCashConfigurationSources? =
        historicalSources.cashConfigurationOriginalSources(operationId)

    override suspend fun hasOriginalPurchaseApprovalDeadline(operationId: OperationId, deadline: UtcInstant): Boolean =
        historicalSources.hasOriginalPurchaseApprovalDeadline(operationId, deadline)

    override suspend fun <T> withLegacyBusinessSources(
        rootOperationId: OperationId,
        use: suspend (RuntimeLegacyBusinessSourceGraph) -> T,
    ): T? = historicalSources.withLegacyBusinessSources(rootOperationId, use)

    override suspend fun <T> withCurrentLegacyBusinessSources(
        key: AggregateKey,
        use: suspend (RuntimeCurrentLegacyBusinessSources) -> T,
    ): T? = historicalSources.withCurrentLegacyBusinessSources(key, use)

    override suspend fun foodCheckRejectedOriginalSources(operationId: OperationId): RuntimeHistoricalFoodCheckRejectedSources? =
        historicalSources.foodCheckRejectedOriginalSources(operationId)

    override suspend fun foodTableAssignmentRejectedOriginalSources(operationId: OperationId): RuntimeHistoricalFoodTableAssignmentRejectedSources? =
        historicalSources.foodTableAssignmentRejectedOriginalSources(operationId)

    override suspend fun foodPaymentAlreadyAppliedOriginalSources(operationId: OperationId): RuntimeHistoricalFoodPaymentAlreadyAppliedSources? =
        historicalSources.foodPaymentAlreadyAppliedOriginalSources(operationId)

    override suspend fun foodPaymentValueMismatchOriginalSources(operationId: OperationId): RuntimeHistoricalFoodPaymentValueMismatchSources? =
        historicalSources.foodPaymentValueMismatchOriginalSources(operationId)

    override suspend fun savedOriginalSetup(): SavedOriginalSetupV1? =
        historicalSources.savedOriginalSetup()

    override suspend fun committedOperationsRecordedAt(operationIds: List<OperationId>): Map<OperationId, UtcInstant> =
        historicalSources.committedOperationsRecordedAt(operationIds)

    override suspend fun firstCommittedCommandResultForDocument(
        commands: Set<String>,
        documentId: DomainId,
        requiredMarker: String?,
        predicate: (CommittedCommandResultEvidence) -> Boolean,
    ): CommittedCommandResultEvidence? =
        historicalSources.firstCommittedCommandResultForDocument(commands, documentId, requiredMarker, predicate)

    override suspend fun scanCommittedCommandResults(
        commands: Set<String>,
        onResult: (CommittedCommandResultEvidence) -> Unit,
    ): Boolean = historicalSources.scanCommittedCommandResults(commands, onResult)

    override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? = tracedRetainedRead(operationId) {
        val operationMetadata = retainedRead { dao.retainedOperationMetadata(scope.storageKey(), operationId.value) }
        val journalMetadata = retainedRead { dao.retainedJournalMetadata(scope.storageKey(), operationId.value) }
        if (operationMetadata == null && journalMetadata == null) {
            if (stockAccess?.verifyCurrentRetainedPair(operationId, null, null) != true) {
                val checkpoint = pointProof()
                if (checkpoint != null) checkpoint.requireRetainedOriginal(operationId, null, null)
                else requireRootedFallbackAbsent()
            }
            return@tracedRetainedRead null
        }
        if (operationMetadata == null || journalMetadata == null) {
            retainedCommandUnavailable(RetainedCommandIssue.INCOMPLETE_PAIR)
        }
        if (!operationMetadata.storageValid || operationMetadata.byteCount !in 0L..MAX_STORED_BYTES.toLong() ||
            !journalMetadata.storageValid || journalMetadata.byteCount !in 0L..MAX_RETAINED_ENVELOPE_BYTES.toLong()) {
            retainedCommandUnavailable(RetainedCommandIssue.INVALID_STORAGE)
        }
        // Both members were checked before either BLOB is hydrated. All queries
        // borrow the caller's same IMMEDIATE transaction; no new read transaction.
        val operation = retainedRead { dao.operation(scope.storageKey(), operationId.value) }
        val journal = retainedRead { dao.retainedJournal(scope.storageKey(), operationId.value) }
        // A disappearing pair is not the original both-absent observation.
        if (operation == null || journal == null) retainedCommandUnavailable(RetainedCommandIssue.INCOMPLETE_PAIR)
        if (stockAccess?.verifyCurrentRetainedPair(operationId, operation, journal) != true) {
            val checkpoint = pointProof()
            if (checkpoint != null) checkpoint.requireRetainedOriginal(operationId, operation, journal)
            else requireRootedFallbackAbsent()
        }
        decodeRetainedCommand(scope, operationId, operation, journal)
    }

    /** Retained-operation lookup whose trace effect depends on the authenticated result.
     * An absent operation is a footprint dependency (a later commit under that id must
     * invalidate). A present, fully decoded and pair-checked retained operation is
     * immutable history: operation_result is keyed by (scope, operationId), uses an
     * aborting insert and is never deleted, so no later business write can commit under
     * that id. It is classified with [PhysicalInstructionReadTrace.addPresentRetained]
     * and does not enter the footprint. A failed read still fails the whole trace. */
    private suspend fun <T : Any> tracedRetainedRead(operationId: OperationId, read: suspend () -> T?): T? {
        return try {
            ensureBody()
            nativeOriginalFrame?.requireNativeOriginalBody(this, currentCoroutineContext())
            physicalTrace?.requireRecording()
            read().also { value ->
                nativeOriginalFrame?.requireNativeOriginalBody(this, currentCoroutineContext())
                physicalTrace?.let { trace ->
                    if (value == null) trace.add(PhysicalReadDependency.Retained(operationId))
                    else trace.addPresentRetained(operationId)
                }
            }
        } catch (failure: Throwable) { physicalTrace?.fail(); throw failure }
    }

    /** Business point read whose trace effect depends on the authenticated result: see
     * [PhysicalInstructionReadTrace.addAggregatePoint]. Absent and updateable reads remain
     * dependencies; history recording and read capture are unchanged. Failure fails the trace. */
    private suspend fun <T> tracedPointRead(read: suspend (PhysicalInstructionReadTrace?) -> T): T {
        return try {
            ensureBody()
            nativeOriginalFrame?.requireNativeOriginalBody(this, currentCoroutineContext())
            val trace = physicalTrace
            trace?.requireRecording()
            read(trace).also {
                nativeOriginalFrame?.requireNativeOriginalBody(this, currentCoroutineContext())
            }
        } catch (failure: Throwable) { physicalTrace?.fail(); throw failure }
    }

    internal suspend fun <T> tracedRead(dependency: PhysicalReadDependency, read: suspend () -> T): T {
        return try {
            ensureBody()
            nativeOriginalFrame?.requireNativeOriginalBody(this, currentCoroutineContext())
            physicalTrace?.add(dependency) // Before even an absent read; never truncate a footprint.
            read().also { nativeOriginalFrame?.requireNativeOriginalBody(this, currentCoroutineContext()) }
        } catch (failure: Throwable) { physicalTrace?.fail(); throw failure }
    }

    /** R2 is nonphysical. Never silently add an untracked range/protected dependency to B4. */
    internal suspend fun <T> nonPhysicalOwnedRead(read: suspend () -> T): T = try {
        ensureBody()
        if (writer == null || localAuthorization == null || physicalTrace != null || physicalAuthorization != null) {
            physicalTrace?.fail(); unavailable()
        }
        read().also { ensureBody() }
    } catch (cancelled: CancellationException) {
        recordCancellation(cancelled)
        throw cancelled
    } catch (denied: MasterReadAuthorizationDenied) {
        throw denied
    } catch (invalid: MasterReadInvalidSelection) {
        throw invalid
    } catch (_: MasterLocalDisplayDeliveryUnavailable) {
        localDisplay.deny()
    } catch (_: RoomCurrentLocalAuthorizationDenied) { deny() }
    catch (failure: Exception) {
        recordDiagnosticCause(failure)
        unavailable()
    }

    internal fun attachPhysicalAuthorization(
        registry: PhysicalInstructionPublicationRegistry,
        binding: PhysicalInstructionNativeBinding,
        resources: Set<RecoveryResourceKey>,
        businessDeadlineExclusive: UtcInstant?,
    ) {
        ensureBody()
        val owner = writer ?: unavailable()
        if (physicalAuthorization != null || actionApproval != null || localAuthorization == null ||
            !binding.origin.matches(owner.principal) || binding.scope != scope || binding.denial.denied) throw PhysicalRecordingFinalDenied()
        val dependencies = (physicalTrace ?: throw PhysicalRecordingFinalDenied()).freeze(resources)
        physicalAuthorization = PhysicalInstructionAuthorizationFrame(registry, binding, dependencies, businessDeadlineExclusive)
    }

    internal suspend fun currentLocalAuthorization(
        source: RoomCurrentLocalAuthorizationSource,
        principal: AuthenticatedPrincipal,
        initialRead: RoomLocalAccessPrincipalVerifier.ReadVerification? = null,
    ): AuthorizationSnapshot = try {
        ensureBody()
        val owner = writer ?: unavailable()
        // Bind the selected immutable principal from the kernel, not the first caller's choice.
        if (principal !== owner.principal) unavailable()
        val selected = owner.principal
        if (selected.scope != scope || selected.authenticationPurpose != AuthenticationPurpose.INTERACTIVE) deny()
        val existing = localAuthorization
        if (existing != null && (initialRead != null || !existing.belongsTo(source, principal))) unavailable()
        val binding = existing ?: source.bind(owner.database, owner.connection, selected, owner.coroutineContext).also {
            // Attach before the first suspension so even a caught/reentrant read retains poison.
            localAuthorization = it
        }
        val facts = initialRead?.takeInitialCommandFacts(owner.connection, owner.historyFrame ?: unavailable(), source, selected)
        binding.current(facts)
    } catch (cancelled: CancellationException) {
        recordCancellation(cancelled)
        throw cancelled
    } catch (_: RoomCurrentLocalAuthorizationDenied) {
        deny()
    } catch (failure: Exception) {
        recordDiagnosticCause(failure)
        unavailable()
    }

    /** A capture is available only on this actual original writer/principal and its already
     * successful protected authorization binding. Native-original import has no such binding. */
    internal fun captureRuntimeCommandAuthorization(
        frame: RoomRuntimeHistoryFrame,
        principal: LocalEmployeePrincipal,
    ): RuntimeCommandAuthorizationSnapshotV1 = try {
        ensureBody()
        val owner = writer ?: unavailable()
        if (owner.historyFrame !== frame || owner.principal !== principal) unavailable()
        (localAuthorization ?: unavailable()).captureRuntimeCommandAuthorization()
    } catch (cancelled: CancellationException) {
        recordCancellation(cancelled)
        throw cancelled
    } catch (_: RoomCurrentLocalAuthorizationDenied) {
        deny()
    } catch (failure: Exception) {
        recordDiagnosticCause(failure)
        unavailable()
    }

    internal fun captureRuntimeApprovalUse(
        frame: RoomRuntimeHistoryFrame,
        principal: LocalEmployeePrincipal,
        applied: Boolean,
    ): RuntimeActionApprovalUseCapture {
        ensureBody()
        val owner = writer ?: unavailable()
        if (owner.historyFrame !== frame || owner.principal !== principal) unavailable()
        return (actionApproval ?: unavailable()).captureRuntimeApprovalUse(applied)
    }

    /** Only this actual writer/principal may bind the exact protected approval source. */
    internal suspend fun prepareActionApproval(
        source: RoomTransactionApprovalSource,
        principal: LocalEmployeePrincipal,
        approvalId: DomainId,
        requirement: AuthorizationRequirement,
    ): TransactionApprovalDecision = try {
        ensureBody()
        val owner = writer ?: unavailable()
        if (principal !== owner.principal || principal.scope != scope || requirement.scope != scope ||
            localAuthorization == null) unavailable()
        val previous = actionApproval
        if (previous != null && (!previous.belongsTo(source, principal) || actionApprovalId != approvalId ||
                actionApprovalRequirement != requirement)) unavailable()
        val binding = previous ?: source.bind(owner.database, owner.connection, principal,
            owner.coroutineContext, this, approvalId, requirement).also {
            // Attach before suspension; caught cancellation/storage failures cannot detach it.
            actionApproval = it
            actionApprovalId = approvalId
            actionApprovalRequirement = requirement
        }
        binding.prepare()
    } catch (cancelled: CancellationException) {
        recordCancellation(cancelled)
        throw cancelled
    } catch (_: RoomCurrentLocalAuthorizationDenied) {
        deny()
    } catch (failure: Exception) {
        recordDiagnosticCause(failure)
        unavailable()
    }

    internal suspend fun consumeActionApproval(
        source: RoomTransactionApprovalSource,
        permit: TransactionApprovalPermit,
    ): Boolean = try {
        ensureBody()
        val owner = writer ?: unavailable()
        val binding = actionApproval ?: unavailable()
        if (permit.owner !== binding || permit.approvalId != actionApprovalId ||
            !binding.belongsTo(source, owner.principal)) unavailable()
        binding.consume(permit)
    } catch (cancelled: CancellationException) {
        recordCancellation(cancelled)
        throw cancelled
    } catch (_: RoomCurrentLocalAuthorizationDenied) {
        deny()
    } catch (failure: Exception) {
        recordDiagnosticCause(failure)
        unavailable()
    }

    /** Called on every NORMAL body return only. No arbitrary finalizer callback is accepted. */
    internal suspend fun prepareNormalReturn() {
        try {
            ensureBody()
            businessPointCheckpoint?.requireCut()
            businessPointCheckpoint = null
            commitPhaseCheckpoint = null
            stockAccess?.finishCommitPhaseCheckpoint()
            phase = Phase.PREPARING
            stockLoan?.prepareNormalReturn()
            actionApproval?.prepareNormalReturn()
            val binding = localAuthorization
            if (binding != null) {
                binding.prepareNormalReturn()
                physicalAuthorization?.prepare(binding, writer?.coroutineContext ?: unavailable())
            } else if (writer != null) {
                // Generic test/trust adapters gain no protected authority from this path.
                check(writer.connection.inTransaction())
                writer.coroutineContext.ensureActive()
            } else if (nativeOriginalFrame != null) {
                nativeOriginalFrame.requireNativeOriginalBody(this, currentCoroutineContext())
                check(nativeOriginalFrame.connection.inTransaction())
                nativeOriginalFrame.coroutineContext.ensureActive()
            }
            localDisplay.requireBeforeReturn()
            throwIfFailed()
            check(phase == Phase.PREPARING) { "Transaction view has expired" }
            (writer?.historyFrame ?: nativeOriginalFrame)?.prepareFromView(this)
            phase = Phase.PREPARED
        } catch (denied: PhysicalRecordingFinalDenied) {
            physicalTrace?.fail()
            throw denied
        } catch (cancelled: CancellationException) {
            recordCancellation(cancelled)
            throw cancelled
        } catch (_: MasterLocalDisplayDeliveryUnavailable) {
            localDisplay.deny()
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            deny()
        } catch (failure: Exception) {
            recordDiagnosticCause(failure)
            unavailable()
        }
    }

    /** No SQL, provider-health query or suspension after the binding's final clock sample. */
    internal fun finishNow() {
        try {
            writer?.coroutineContext?.ensureActive()
            nativeOriginalFrame?.let { it.requireNativeOriginalBody(this, it.coroutineContext) }
            throwIfFailed()
            check(phase == Phase.PREPARED) { "Transaction view has expired" }
            if (physicalAuthorization != null && physicalTrace?.readyForFinalization() != true) throw PhysicalRecordingFinalDenied()
            // SDK activity includes its own age/clock callback. Sample it before the last
            // authoritative clock; afterwards check only captured one-way retirement state.
            // POS access/work expiry uses that final native witness. SDK expiry is also
            // independently enforced at result release; its clock is not correlated here.
            localDisplay.requireBeforeReturn()
            stockLoan?.finishNow()
            val finalObservation = localAuthorization?.finishNow()
            actionApproval?.let { it.finishAt(finalObservation ?: unavailable()) }
            if (physicalAuthorization != null && physicalTrace?.readyForFinalization() != true) throw PhysicalRecordingFinalDenied()
            physicalAuthorization?.let { it.finishAt(finalObservation ?: unavailable()) }
            localDisplay.requireFinalState()
            throwIfFailed()
            check(phase == Phase.PREPARED) { "Transaction view has expired" }
            (writer?.historyFrame ?: nativeOriginalFrame)?.finishFromView(this)
            phase = Phase.FINISHED
        } catch (denied: PhysicalRecordingFinalDenied) {
            physicalTrace?.fail()
            throw denied
        } catch (cancelled: CancellationException) {
            recordCancellation(cancelled)
            throw cancelled
        } catch (_: MasterLocalDisplayDeliveryUnavailable) {
            localDisplay.deny()
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            deny()
        } catch (failure: Exception) {
            recordDiagnosticCause(failure)
            unavailable()
        }
    }

    private suspend fun <T> retainedRead(read: suspend () -> T): T {
        ensureBody()
        val value = try {
            read()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            recordDiagnosticCause(failure)
            retainedCommandUnavailable(RetainedCommandIssue.INVALID_STORAGE)
        }
        ensureBody()
        return value
    }

    internal fun ensureBody() {
        writer?.coroutineContext?.ensureActive()
        nativeOriginalFrame?.coroutineContext?.ensureActive()
        throwIfFailed()
        check(phase == Phase.BODY) { "Transaction view has expired" }
    }

    internal fun recordCancellation(cancelled: CancellationException) {
        if (cancellation == null) cancellation = cancelled
    }

    internal fun recordDiagnosticCause(cause: Throwable) {
        if (diagnosticCause == null) diagnosticCause = cause
        if (isStorageIntegrityFailure(cause)) {
            (writer?.historyFrame ?: nativeOriginalFrame)?.recordStorageIntegrityViolation()
        }
    }

    internal fun deny(): Nothing {
        if (failure == null) failure = Failure.AUTHORIZATION
        throwIfFailed()
        currentLocalAuthorizationDenied()
    }

    /** A settled-checkpoint-admitted owner never audited this SQLite file: an unproved
     * business row, claim, range or retained pair is DATA only and refuses, never an input. */
    private fun requireRootedFallbackAbsent() {
        if (rootedBusinessReads()) unavailable()
    }

    private fun rootedBusinessReads(): Boolean =
        (writer?.historyFrame ?: nativeOriginalFrame)?.rootedBusinessReads == true ||
            writer?.database?.runtimeHistoryOwner?.rootedBusinessReads == true

    internal fun unavailable(): Nothing {
        if (failure == null) failure = Failure.STORAGE
        throwIfFailed()
        protectedLocalUnavailable()
    }

    internal fun throwIfFailed() {
        cancellation?.let { throw it }
        when (failure) {
            Failure.AUTHORIZATION -> currentLocalAuthorizationDenied()
            Failure.STORAGE -> protectedLocalUnavailable()
            null -> Unit
        }
        if (localDisplay.isDenied) masterLocalDisplayUnavailable()
    }

    /** Cleanup still owns the exact borrowed connection. A failed scratch DROP/close
     * escapes before the outer return, forbidding publication or connection reuse. */
    suspend fun close() {
        phase = Phase.CLOSED
        businessPointCheckpoint = null
        commitPhaseCheckpoint = null
        physicalTrace?.fail()
        physicalAuthorization = null
        localDisplay.clearOnClose()
        var primaryFailure: Throwable? = null
        fun recordCleanupFailure(failure: Throwable) {
            val existing = primaryFailure
            if (existing == null) primaryFailure = failure
            else if (existing !== failure) existing.addSuppressed(failure)
        }
        try { stockLoan?.abortBeforeReturn() }
        catch (failure: Throwable) { recordCleanupFailure(failure) }
        try { actionApproval?.close() }
        catch (failure: Throwable) { recordCleanupFailure(failure) }
        try { localAuthorization?.close() }
        catch (failure: Throwable) { recordCleanupFailure(failure) }
        try { stockAccess?.originals?.reportReadProfile() }
        catch (failure: Throwable) { recordCleanupFailure(failure) }
        primaryFailure?.let { throw it }
    }
}
