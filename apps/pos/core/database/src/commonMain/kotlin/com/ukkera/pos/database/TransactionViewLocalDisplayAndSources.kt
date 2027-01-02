package com.ukkera.pos.database

import com.ukkera.pos.database.setup.SavedOriginalSetupV1
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.NativeCompanyBusinessPublicationSnapshot
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Instant
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Local display delivery hooks and lifecycle guards extracted from [TransactionView].
 */
internal class TransactionViewLocalDisplaySupport(
    private val view: TransactionView,
) {
    private var localDisplayRpcAudience: RoomLocalDisplayRpcAudience? = null
    private var localDisplayOwner: RoomLocalDisplayDeliveryOwner? = null
    private var localDisplayAccess: MasterLocalDisplayDeliveryAccess? = null
    private var localDisplayReadOwner: RoomLocalDisplayDeliveryOwner? = null
    private var localDisplayPrepared = false
    private var localDisplayUsed = false
    private var localDisplayDenied = false
    private var localDisplayBusy = false
    private var localDisplayIntentReads = 0

    internal val isDenied: Boolean
        get() = localDisplayDenied

    internal fun bindLocalDisplayDelivery(
        store: AtomicMasterStore,
        database: MasterRoomDatabase,
        owner: RoomLocalDisplayDeliveryOwner,
    ) {
        view.ensureBody()
        val actual = view.writer ?: view.unavailable()
        check(actual.database === database && owner.store === store && owner.database === database &&
            store.scope == view.scope && actual.principal.scope == view.scope)
        val existing = localDisplayOwner
        check(existing == null || existing === owner)
        localDisplayOwner = owner
    }

    internal fun bindLocalDisplayRpcAudience(audience: RoomLocalDisplayRpcAudience) {
        view.ensureBody()
        val actual = view.writer ?: deny()
        val owner = localDisplayOwner ?: deny()
        if (localDisplayRpcAudience != null || !audience.belongsTo(actual.database, actual.principal) ||
            owner.database !== actual.database || owner.history.originalScope != actual.principal.scope)
            deny()
        localDisplayRpcAudience = audience
        localDisplayPrepared = true
        localDisplayUsed = true
        if (!owner.current() || !audience.current()) deny()
    }

    private fun displayBelongsTo(owner: RoomLocalDisplayDeliveryOwner, actual: TransactionView.WriterOwner): Boolean =
        owner.belongsTo(actual.database, actual.principal) || localDisplayRpcAudience?.let {
            owner.database === actual.database && it.belongsTo(actual.database, actual.principal)
        } == true

    private fun displayCurrent(owner: RoomLocalDisplayDeliveryOwner): Boolean =
        owner.current() && (localDisplayRpcAudience?.current() ?: true)

    internal fun localDisplayDeliveryAccess(): MasterLocalDisplayDeliveryAccess? {
        view.ensureBody()
        val actual = view.writer ?: return null
        val owner = localDisplayOwner ?: return null
        if (view.localAuthorization == null || !displayBelongsTo(owner, actual)) return null
        if (!displayCurrent(owner)) {
            if (localDisplayReadOwner != null) deny()
            return null
        }
        localDisplayPrepared = true
        return localDisplayAccess ?: MasterLocalDisplayDeliveryAccess(view, owner).also { localDisplayAccess = it }
    }

    internal fun enterLocalDisplayRead(reader: MasterLocalDisplayReadHandler) {
        val access = localDisplayDeliveryAccess() ?: deny()
        check(access.owner.reader === reader && localDisplayReadOwner == null)
        localDisplayReadOwner = access.owner
    }

    internal fun armLocalDisplaySupport() {
        view.ensureBody()
        if (!localDisplayPrepared) return
        localDisplayUsed = true
        if (localDisplayOwner?.let(::displayCurrent) != true) deny()
    }

    internal suspend fun consumeLocalDisplayIntent(
        owner: RoomLocalDisplayDeliveryOwner,
        operationId: OperationId,
        ordinal: Int,
        expectedBody: StoredBytes,
    ) {
        try {
            requireLocalDisplayBody(owner)
            if (localDisplayBusy || localDisplayIntentReads >= MASTER_LOCAL_DISPLAY_MAX_INTENTS) view.unavailable()
            localDisplayIntentReads++
            localDisplayBusy = true
            requireMasterLocalDisplayIntent(view.dao, view.scope, operationId, ordinal, expectedBody) {
                requireLocalDisplayBody(owner)
            }
            requireLocalDisplayBody(owner)
        } catch (cancelled: CancellationException) {
            view.recordCancellation(cancelled)
            throw cancelled
        } catch (_: MasterLocalDisplayDeliveryUnavailable) {
            deny()
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            view.deny()
        } catch (failure: Exception) {
            view.recordDiagnosticCause(failure)
            view.unavailable()
        } finally {
            localDisplayBusy = false
        }
    }

    private suspend fun requireLocalDisplayBody(owner: RoomLocalDisplayDeliveryOwner) {
        view.ensureBody()
        val actual = view.writer ?: view.unavailable()
        if (localDisplayOwner !== owner || localDisplayReadOwner !== owner || view.localAuthorization == null ||
            !displayBelongsTo(owner, actual) || currentCoroutineContext() != actual.coroutineContext ||
            !actual.connection.inTransaction()) view.unavailable()
        if (!displayCurrent(owner)) deny()
    }

    internal fun requireBeforeReturn() {
        if (localDisplayUsed && localDisplayOwner?.let(::displayCurrent) != true) deny()
    }

    internal fun requireFinalState() {
        if (localDisplayUsed && (localDisplayOwner?.stateCurrent() != true ||
            localDisplayRpcAudience?.stateCurrent() == false)) deny()
    }

    internal fun deny(): Nothing {
        localDisplayDenied = true
        view.throwIfFailed()
        masterLocalDisplayUnavailable()
    }

    internal fun clearOnClose() {
        localDisplayRpcAudience = null
        localDisplayAccess = null
        localDisplayReadOwner = null
    }
}

/**
 * Historical, rejected-source, handoff, saved-setup and committed-result read adapters
 * extracted from [TransactionView].
 */
internal class TransactionViewHistoricalSourceAdapter(
    private val view: TransactionView,
) {
    internal suspend fun retailCustomerReceiptEventMembership(saleId: DomainId): List<RuntimeRetailCustomerReceiptEventLocator>? =
        view.tracedRead(PhysicalReadDependency.Range(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND)) {
            // Preserve the physical range dependency. Only selected points become ordinary
            // row observations; historical receipt producers still verify the complete BEFORE
            // membership independently, including all old retained census dependencies.
            val owner = view.writer ?: return@tracedRead null
            val frame = owner.historyFrame ?: return@tracedRead null
            val context = currentCoroutineContext()
            context.ensureActive()
            check(context == owner.coroutineContext && owner.principal.scope == view.scope && owner.connection.inTransaction())
            frame.retailCustomerReceiptEventMembership(view, saleId).also { view.ensureBody() }
        }

    internal suspend fun originalNativeBusinessPublications(): NativeCompanyBusinessPublicationSnapshot? {
        view.ensureBody()
        // Detached DAO readers and native-original mirrors cannot create this employee
        // command observation. Only the actual borrowed writer has a registered frame
        // (or, on native owners without JCA RuntimeHistoryFrame such as iOS Master, a
        // kernel-bound verified NativeCompanyPublicationTrust).
        val owner = view.writer ?: return null
        val frame = owner.historyFrame
        if (frame != null) {
            val actual = currentCoroutineContext()
            actual.ensureActive()
            check(owner.principal.scope == view.scope && actual == owner.coroutineContext)
            return frame.originalBusinessPublications(view, actual)
        }
        val trust = view.nativeBusinessPublicationTrust ?: return null
        val actual = currentCoroutineContext()
        actual.ensureActive()
        check(owner.principal.scope == view.scope && actual == owner.coroutineContext)
        if (trust.company != view.scope.company()) return null
        return trust.currentCompletedSnapshot()
    }

    internal suspend fun qualifiedSerialRegistrationTime(): QualifiedSerialRegistrationTime? {
        view.ensureBody()
        val actual = view.writer ?: return null
        val bound = view.serialRegistrationClock ?: return null
        // A detached view, native-original mirror or unbound authorization source cannot
        // obtain even the serial-specific observation. Action authorization remains separate.
        if (view.localAuthorization == null) return null
        val context = currentCoroutineContext()
        context.ensureActive()
        check(context == actual.coroutineContext && actual.principal.scope == view.scope &&
            bound.store.scope == view.scope && actual.connection.inTransaction())
        val qualified = (bound.clock as? SerialRegistrationMasterClock)?.qualifiedSerialRegistrationTime()
        view.ensureBody()
        return qualified
    }

    internal suspend fun handoffRecipients(orderId: DomainId, after: DomainId?, limit: Int): LocalHandoffRecipientPage =
        view.nonPhysicalOwnedRead { checkNotNull(view.localAuthorization).handoffRecipients(orderId, after, limit) }

    internal suspend fun handoffRecipient(orderId: DomainId, recipientId: DomainId,
        action: com.ukkera.pos.security.SecurityAction = com.ukkera.pos.security.SecurityAction.ORDER_HANDOFF): LocalHandoffRecipient? =
        view.nonPhysicalOwnedRead { checkNotNull(view.localAuthorization).handoffRecipient(orderId, recipientId, action) }

    internal suspend fun handoffInboxTarget(): DomainId? =
        view.nonPhysicalOwnedRead { checkNotNull(view.localAuthorization).handoffInboxTarget() }

    internal suspend fun issueHandoffCursor(phase: String, after: String?): String =
        view.nonPhysicalOwnedRead { checkNotNull(view.localAuthorization).issueHandoffCursor(phase, after) }

    internal suspend fun resumeHandoffCursor(phase: String, handle: String): LocalHandoffCursorPosition? =
        view.nonPhysicalOwnedRead { checkNotNull(view.localAuthorization).resumeHandoffCursor(phase, handle) }

    internal suspend fun financialOriginalSources(operationId: OperationId): RuntimeHistoricalFinancialSources? =
        view.tracedRead(PhysicalReadDependency.Retained(operationId)) {
            view.writer?.historyFrame?.financialOriginalSources(view, operationId)
        }

    internal suspend fun cashConfigurationOriginalSources(operationId: OperationId): RuntimeHistoricalCashConfigurationSources? =
        view.tracedRead(PhysicalReadDependency.Retained(operationId)) {
            view.writer?.historyFrame?.cashConfigurationOriginalSources(view, operationId)
        }

    internal suspend fun hasOriginalPurchaseApprovalDeadline(operationId: OperationId, deadline: UtcInstant): Boolean =
        view.tracedRead(PhysicalReadDependency.Retained(operationId)) {
            view.writer?.historyFrame?.hasOriginalPurchaseApprovalDeadline(view, operationId, deadline) == true
        }

    internal suspend fun <T> withLegacyBusinessSources(
        rootOperationId: OperationId,
        use: suspend (RuntimeLegacyBusinessSourceGraph) -> T,
    ): T? = view.tracedRead(PhysicalReadDependency.Retained(rootOperationId)) {
        view.writer?.historyFrame?.withLegacyBusinessSources(view, rootOperationId, use)
    }

    internal suspend fun <T> withCurrentLegacyBusinessSources(
        key: AggregateKey,
        use: suspend (RuntimeCurrentLegacyBusinessSources) -> T,
    ): T? = view.tracedRead(PhysicalReadDependency.Aggregate(key)) {
        view.writer?.historyFrame?.withCurrentLegacyBusinessSources(view, key, use)
    }

    internal suspend fun foodCheckRejectedOriginalSources(operationId: OperationId): RuntimeHistoricalFoodCheckRejectedSources? =
        view.tracedRead(PhysicalReadDependency.Retained(operationId)) {
            // Only this admitted native writer can originate the immutable BEFORE projection.
            // A non-native/legacy read has no source proof, not a successful empty cut.
            view.writer?.historyFrame?.foodCheckRejectedOriginalSources(view, operationId)
        }

    internal suspend fun foodTableAssignmentRejectedOriginalSources(operationId: OperationId): RuntimeHistoricalFoodTableAssignmentRejectedSources? =
        view.tracedRead(PhysicalReadDependency.Retained(operationId)) {
            // Only the exact native frame can supply the original BEFORE literals;
            // absent native custody is unavailable, not a substitute current-order read.
            view.writer?.historyFrame?.foodTableAssignmentRejectedOriginalSources(view, operationId)
        }

    internal suspend fun foodPaymentAlreadyAppliedOriginalSources(operationId: OperationId): RuntimeHistoricalFoodPaymentAlreadyAppliedSources? =
        view.tracedRead(PhysicalReadDependency.Retained(operationId)) {
            // Only the actual unmutated native frame can select the refused operation's
            // original observations; retained ancestry or current rows cannot replace them.
            view.writer?.historyFrame?.foodPaymentAlreadyAppliedOriginalSources(view, operationId)
        }

    internal suspend fun foodPaymentValueMismatchOriginalSources(operationId: OperationId): RuntimeHistoricalFoodPaymentValueMismatchSources? =
        view.tracedRead(PhysicalReadDependency.Retained(operationId)) {
            // Only the actual unmutated native frame can select the refused operation's
            // original observations; retained ancestry or current rows cannot replace them.
            view.writer?.historyFrame?.foodPaymentValueMismatchOriginalSources(view, operationId)
        }

    internal suspend fun savedOriginalSetup(): SavedOriginalSetupV1? = view.nonPhysicalOwnedRead {
        val owner = view.writer?.database?.runtimeHistoryOwner ?: return@nonPhysicalOwnedRead null
        if (owner.originalScope != view.scope || owner.compositionProfile.mode != LocalSetupCompositionMode.LIVE)
            return@nonPhysicalOwnedRead null
        val record = owner.originalRecord.record
        val receipt = record.receipt ?: return@nonPhysicalOwnedRead null
        val definition = record.definition ?: return@nonPhysicalOwnedRead null
        val coordinates = receipt.core.allocation.coordinates
        check(coordinates.scope == view.scope)
        check(definition.definitionDigest == receipt.core.definitionDigest) {
            "Saved original definition/receipt identity diverged"
        }
        SavedOriginalSetupV1(
            scope = view.scope,
            installationId = coordinates.installationId,
            assignmentId = coordinates.assignmentId,
            deviceId = coordinates.deviceId,
            firstActorId = coordinates.firstActorId,
            originalRequestId = receipt.core.originalRequestId,
            issuedAttemptId = receipt.core.issuedAttemptId,
            attemptSequence = receipt.core.attemptSequence,
            definitionDigest = receipt.core.definitionDigest,
            genesisDigest = receipt.genesis,
            receiptDigest = receipt.digest,
            installationAuthorityEpoch = receipt.core.authorityEpoch,
            currentAuthorityEpoch = owner.originalAuthority.epoch,
            installedAt = UtcInstant(Instant.fromEpochMilliseconds(receipt.core.installedAtOsUtcEpochMillis)),
            nativeSettlement = record.pending == null && record.issuerAcknowledgement != null &&
                record.parent != null && record.firstChild != null,
        )
    }

    internal suspend fun committedOperationsRecordedAt(operationIds: List<OperationId>): Map<OperationId, UtcInstant> {
        view.ensureBody()
        if (view.physicalTrace != null) { view.physicalTrace.fail(); view.unavailable() }
        if (operationIds.isEmpty()) return emptyMap()
        val out = LinkedHashMap<OperationId, UtcInstant>(operationIds.size)
        return try {
            for (chunk in operationIds.distinct().chunked(200)) {
                val rows = view.dao.committedOperationTimestamps(view.scope.storageKey(), chunk.map { it.value })
                view.ensureBody()
                for (row in rows) {
                    out[OperationId(row.operationId)] = UtcInstant.parseCanonical(row.committedAt)
                }
            }
            out
        } catch (cancelled: CancellationException) {
            view.recordCancellation(cancelled)
            throw cancelled
        } catch (denied: MasterReadAuthorizationDenied) {
            throw denied
        } catch (invalid: MasterReadInvalidSelection) {
            throw invalid
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            view.deny()
        } catch (failure: Exception) {
            view.recordDiagnosticCause(failure)
            view.unavailable()
        }
    }

    internal suspend fun firstCommittedCommandResultForDocument(
        commands: Set<String>,
        documentId: DomainId,
        requiredMarker: String?,
        predicate: (CommittedCommandResultEvidence) -> Boolean,
    ): CommittedCommandResultEvidence? {
        view.ensureBody()
        if (view.physicalTrace != null) { view.physicalTrace.fail(); view.unavailable() }
        if (commands.isEmpty()) return null
        val sortedCommands = commands.onEach(::requireProtocolName).sorted()
        val documentIdBytes = documentId.value.encodeToByteArray()
        val markerBytes = (requiredMarker ?: "").encodeToByteArray()
        val pageSize = 64
        var afterSequence = Long.MIN_VALUE
        try {
            while (true) {
                val rows = view.dao.committedCommandResultsForDocument(
                    view.scope.storageKey(),
                    sortedCommands,
                    afterSequence,
                    documentIdBytes,
                    markerBytes,
                    pageSize,
                )
                view.ensureBody()
                for (row in rows) {
                    val ev = CommittedCommandResultEvidence(
                        result = StoredBytes(row.result),
                        committedAt = UtcInstant.parseCanonical(row.committedAt),
                    )
                    if (predicate(ev)) return ev
                }
                if (rows.size < pageSize) return null
                afterSequence = rows.last().sequence
            }
        } catch (cancelled: CancellationException) {
            view.recordCancellation(cancelled)
            throw cancelled
        } catch (denied: MasterReadAuthorizationDenied) {
            throw denied
        } catch (invalid: MasterReadInvalidSelection) {
            throw invalid
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            view.deny()
        } catch (failure: Exception) {
            view.recordDiagnosticCause(failure)
            view.unavailable()
        }
    }

    internal suspend fun scanCommittedCommandResults(
        commands: Set<String>,
        onResult: (CommittedCommandResultEvidence) -> Unit,
    ): Boolean {
        view.ensureBody()
        if (view.physicalTrace != null) { view.physicalTrace.fail(); view.unavailable() }
        if (commands.isEmpty()) return true
        val sortedCommands = commands.onEach(::requireProtocolName).sorted()
        val pageSize = 128
        var afterEpoch = Long.MIN_VALUE
        var afterSequence = Long.MIN_VALUE
        try {
            while (true) {
                val rows = view.dao.committedCommandResultsPage(
                    view.scope.storageKey(),
                    sortedCommands,
                    afterEpoch,
                    afterSequence,
                    pageSize,
                )
                view.ensureBody()
                for (row in rows) {
                    onResult(
                        CommittedCommandResultEvidence(
                            result = StoredBytes(row.result),
                            committedAt = UtcInstant.parseCanonical(row.committedAt),
                        ),
                    )
                }
                if (rows.size < pageSize) return true
                val last = rows.last()
                afterEpoch = last.epoch
                afterSequence = last.sequence
            }
        } catch (cancelled: CancellationException) {
            view.recordCancellation(cancelled)
            throw cancelled
        } catch (denied: MasterReadAuthorizationDenied) {
            throw denied
        } catch (invalid: MasterReadInvalidSelection) {
            throw invalid
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            view.deny()
        } catch (failure: Exception) {
            view.recordDiagnosticCause(failure)
            view.unavailable()
        }
    }
}
