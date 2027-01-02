package com.ukkera.pos.database

import androidx.room3.Transactor
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.AuthenticatedPrincipal
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.AuthorizationDecision
import com.ukkera.pos.security.AuthorizationPolicy
import com.ukkera.pos.security.AuthorizedAction
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.CurrentAuthorizationProvider
import com.ukkera.pos.security.LocalEmployeePrincipal
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.NativeRoomWorkBusyBeforeSubmission
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.text.CharacterCodingException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** One request-owned capture; provisional fields never escape the complete outer read. */
internal class ChangesRead(
    val profile: LocalMasterRpcWorkflowProfile,
    val previous: LocalMasterChangeCursorV1?,
    val strictCut: Boolean,
) {
    var cursor: LocalMasterChangeCursorV1? = null
    var unchanged: Boolean = false
    var refusal: LocalMasterChangesFailureV1? = null
}

internal class OriginalReadAuthentication(
    val credentials: LocalGatewayCredentials,
    val resource: LocalMasterRpcResourceSession?,
    val verifier: RoomLocalAccessPrincipalVerifier,
)

internal sealed interface AuthorizedReadPreparation {
    class Ready(val prepared: PreparedRead, val grants: List<AuthorizedAction>) : AuthorizedReadPreparation
    data object Denied : AuthorizedReadPreparation
    data object CapacityExceeded : AuthorizedReadPreparation
}

/**
 * Cohesive changefeed cursor validation, journal window scanning, snapshot/pull/batch reading,
 * and change-RPC capacity/business authorization collaborator for [AtomicMasterStore].
 */
internal class AtomicMasterChangefeedReader(
    private val store: AtomicMasterStore,
    private val database: MasterRoomDatabase,
    private val dao: MasterDao,
    private val scope: BranchScope,
    private val authority: AuthorityIdentity,
    private val readHandlers: Map<ReadKey, MasterReadHandler>,
    private val authorizationSource: TransactionAuthorizationSource,
    private val runtimeVerifier: MasterRuntimeVerifier,
    private val clock: MasterClock,
    private val physicalService: PhysicalRecordingServiceLatch,
) {
    private class BatchReadSelection(
        val handler: MasterReadHandler,
        val request: ReadRequest,
        val normalized: StoredBytes,
    )

    suspend fun snapshot(
        principal: AuthenticatedPrincipal?,
        profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest,
        expectedCut: LocalMasterChangeCursorV1? = null,
    ): LocalMasterChangesReplyV1 =
        changesRead(principal, selection, ChangesRead(profile, expectedCut, true), null)

    suspend fun pull(
        principal: AuthenticatedPrincipal?,
        profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest,
        cursor: LocalMasterChangeCursorV1,
    ): LocalMasterChangesReplyV1 =
        changesRead(principal, selection, ChangesRead(profile, cursor, false), null)

    suspend fun snapshotRpcBusiness(
        principal: AuthenticatedPrincipal?,
        profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest,
        expectedCut: LocalMasterChangeCursorV1?,
        audience: RoomLocalDisplayRpcAudience,
    ): LocalMasterChangesReplyV1 =
        changesRead(principal, selection, ChangesRead(profile, expectedCut, true), audience)

    suspend fun pullRpcBusiness(
        principal: AuthenticatedPrincipal?,
        profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest,
        cursor: LocalMasterChangeCursorV1,
        audience: RoomLocalDisplayRpcAudience,
    ): LocalMasterChangesReplyV1 =
        changesRead(principal, selection, ChangesRead(profile, cursor, false), audience)

    suspend fun snapshotRpcOriginal(
        credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest,
        expectedCut: LocalMasterChangeCursorV1?,
        resource: LocalMasterRpcResourceSession,
        verifier: RoomLocalAccessPrincipalVerifier,
    ): LocalMasterChangesReplyV1 {
        if ((profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS && profile != LocalMasterRpcWorkflowProfile.WAREHOUSES) ||
            !verifier.belongsTo(database, authorizationSource)
        ) return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        return changesRead(
            null, selection, ChangesRead(profile, expectedCut, true), null,
            OriginalReadAuthentication(credentials, resource, verifier),
        )
    }

    suspend fun pullRpcOriginal(
        credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest,
        cursor: LocalMasterChangeCursorV1,
        resource: LocalMasterRpcResourceSession,
        verifier: RoomLocalAccessPrincipalVerifier,
    ): LocalMasterChangesReplyV1 {
        if ((profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS && profile != LocalMasterRpcWorkflowProfile.WAREHOUSES) ||
            !verifier.belongsTo(database, authorizationSource)
        ) return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        return changesRead(
            null, selection, ChangesRead(profile, cursor, false), null,
            OriginalReadAuthentication(credentials, resource, verifier),
        )
    }

    private suspend fun changesRead(
        principal: AuthenticatedPrincipal?,
        selection: ReadRequest,
        capture: ChangesRead,
        audience: RoomLocalDisplayRpcAudience?,
        authentication: OriginalReadAuthentication? = null,
    ): LocalMasterChangesReplyV1 {
        if (capture.profile == LocalMasterRpcWorkflowProfile.KITCHEN) {
            val access = audience?.access as? LocalMasterRpcBusinessAccess.Read
            if (access == null || access.profile != capture.profile || access.request.query != selection.query ||
                access.request.payload != selection.payload
            ) return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        } else if (audience != null) {
            return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        }
        return when (val reply = store.readInternal(principal, selection, audience, capture, authentication)) {
            is ReadReply.Unavailable -> LocalMasterChangesReplyV1.Unavailable(
                // A later authorization/finalization/storage failure always wins over a
                // provisional cursor refusal. Only the exact clean refusal is publishable.
                if (reply.reason == ReadFailure.MALFORMED_REQUEST) capture.refusal ?: changesFailure(reply.reason)
                else changesFailure(reply.reason),
            )
            is ReadReply.Data -> {
                val cursor = capture.cursor
                    ?: return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN)
                if (capture.unchanged) LocalMasterChangesReplyV1.Unchanged(cursor, reply.observedAt)
                else LocalMasterChangesReplyV1.Snapshot(reply, cursor)
            }
        }
    }

    fun changeCursor(
        principal: LocalEmployeePrincipal,
        branch: BranchRow,
        profile: LocalMasterRpcWorkflowProfile,
        digest: PayloadDigest,
        projectionDigest: PayloadDigest,
        grants: List<AuthorizedAction>,
    ): LocalMasterChangeCursorV1 {
        val policy = grants.first().policyRevision
        check(
            grants.all {
                it.actorId == principal.actorId && it.authenticationId == principal.sessionId &&
                    it.generation == principal.sessionGeneration && it.policyRevision == policy
            },
        )
        return LocalMasterChangeCursorV1(
            scope, authority, Revision(branch.revision), JournalSequence(branch.sequence),
            PayloadDigest(branch.journalHash), principal.actorId, principal.deviceId, principal.sessionId,
            principal.sessionGeneration, principal.admissionRevision, policy, profile, digest, projectionDigest,
        )
    }

    fun sameChangeBinding(left: LocalMasterChangeCursorV1, right: LocalMasterChangeCursorV1): Boolean =
        left.scope == right.scope && left.authority == right.authority && left.actorId == right.actorId &&
            left.deviceId == right.deviceId && left.sessionId == right.sessionId &&
            left.sessionGeneration == right.sessionGeneration && left.admissionRevision == right.admissionRevision &&
            left.policyRevision == right.policyRevision && left.profile == right.profile

    fun sameChangeCut(left: LocalMasterChangeCursorV1, right: LocalMasterChangeCursorV1): Boolean =
        left.branchRevision == right.branchRevision && left.sequence == right.sequence && left.journalHash == right.journalHash

    private fun checkedChangeMetadata(row: ChangeJournalMetadata): ChangeJournalMetadata {
        check(
            row.storageValid && row.byteCount in 1L..MAX_RETAINED_ENVELOPE_BYTES.toLong() && row.sequence >= 1 &&
                row.epoch == authority.epoch.value && DomainId(checkNotNull(row.assignmentId)) == authority.assignmentId,
        )
        OperationId(checkNotNull(row.operationId))
        PayloadDigest(checkNotNull(row.previousHash))
        PayloadDigest(checkNotNull(row.hash))
        return row
    }

    /** Validates actual retained envelope bytes; these values never become an RPC projection. */
    private suspend fun checkChangeEnvelope(metadata: ChangeJournalMetadata) {
        val row = checkNotNull(dao.changeJournalEnvelope(scope.storageKey(), metadata.epoch, metadata.sequence))
        check(
            row.scope == scope.storageKey() && row.operationId == metadata.operationId &&
                row.assignmentId == metadata.assignmentId && row.epoch == metadata.epoch && row.sequence == metadata.sequence &&
                row.previousHash == metadata.previousHash && row.hash == metadata.hash && row.envelope.size.toLong() == metadata.byteCount,
        )
        var operation: OperationRow? = null
        try {
            check(sha256(row.envelope) == PayloadDigest(checkNotNull(metadata.hash)))
            val operationId = OperationId(checkNotNull(metadata.operationId))
            val bounds = checkNotNull(dao.retainedOperationMetadata(scope.storageKey(), operationId.value))
            check(bounds.storageValid && bounds.byteCount in 0L..MAX_STORED_BYTES.toLong())
            val original = checkNotNull(dao.operation(scope.storageKey(), operationId.value)).also { operation = it }
            if (RetainedCommandFramesV2.isRoot(row.envelope)) {
                val root = RetainedCommandFramesV2.decodeRoot(row.envelope).identity
                check(
                    root.scope == scope && root.assignmentId == authority.assignmentId && root.authorityEpoch == authority.epoch &&
                        root.sequence.value == metadata.sequence && root.producer.operationId == operationId &&
                        root.previousJournalHash.value == metadata.previousHash && original.scope == scope.storageKey() &&
                        original.operationId == operationId.value && original.epoch == metadata.epoch &&
                        original.sequence == metadata.sequence && original.actorId == root.producer.originalActorId.value &&
                        original.command == root.producer.command.name && original.commandVersion == root.producer.command.version &&
                        original.digest == root.producer.semanticDigest.value && original.outcome == "committed" &&
                        original.authenticationId == root.authenticationId.value && original.policyRevision == root.policyRevision.value &&
                        original.committedAt == root.recordedAt.toString() && original.resultHash == root.resultHash.value &&
                        sha256(original.result) == root.resultHash,
                )
            } else {
                val legacy = checkNotNull(decodeRetainedCommand(scope, operationId, original, row))
                check(
                    legacy.assignmentId == authority.assignmentId && legacy.authorityEpoch == authority.epoch &&
                        legacy.sequence.value == metadata.sequence && legacy.previousJournalHash.value == metadata.previousHash,
                )
            }
        } finally {
            row.envelope.fill(0)
            operation?.result?.fill(0)
        }
    }

    private suspend fun currentChangeHead(cursor: LocalMasterChangeCursorV1): ChangeJournalMetadata? {
        if (cursor.sequence.value == 0L) {
            check(dao.changeJournalWindow(scope.storageKey(), authority.epoch.value, 0, 1).isEmpty())
            return null
        }
        val rows = dao.changeJournalWindow(scope.storageKey(), authority.epoch.value, cursor.sequence.value - 1, 2)
        check(rows.size == 1)
        val head = checkedChangeMetadata(rows.single())
        check(head.sequence == cursor.sequence.value && head.hash == cursor.journalHash.value)
        checkChangeEnvelope(head)
        return head
    }

    suspend fun validateChangeCursor(
        capture: ChangesRead,
        current: LocalMasterChangeCursorV1,
    ): LocalMasterChangesFailureV1? {
        val head = currentChangeHead(current)
        val previous = capture.previous ?: return null
        if (!sameChangeBinding(previous, current) || (!capture.strictCut && previous.selectorDigest != current.selectorDigest))
            return LocalMasterChangesFailureV1.CURSOR_EXPIRED
        if (previous.sequence > current.sequence || previous.branchRevision > current.branchRevision)
            return LocalMasterChangesFailureV1.MALFORMED_REQUEST
        if (previous.sequence == current.sequence) {
            if (!sameChangeCut(previous, current)) return LocalMasterChangesFailureV1.MALFORMED_REQUEST
            return null
        }
        if (previous.branchRevision >= current.branchRevision) return LocalMasterChangesFailureV1.MALFORMED_REQUEST
        if (capture.strictCut) return LocalMasterChangesFailureV1.CURSOR_EXPIRED
        val lag = current.sequence.value - previous.sequence.value
        if (lag > LOCAL_MASTER_CHANGES_MAX_CURSOR_LAG_V1) return LocalMasterChangesFailureV1.CURSOR_EXPIRED
        val includesSaved = previous.sequence.value > 0
        val count = lag.toInt() + if (includesSaved) 1 else 0
        val rows = dao.changeJournalWindow(
            scope.storageKey(), authority.epoch.value,
            if (includesSaved) previous.sequence.value - 1 else 0, count + 1,
        )
        check(rows.size == count)
        var sequence = if (includesSaved) previous.sequence.value else 1L
        var hash: String? = null
        var bytes = 0L
        for (item in rows) {
            val row = checkedChangeMetadata(item)
            check(row.sequence == sequence && (hash == null || row.previousHash == hash))
            if (sequence != current.sequence.value) sequence++
            hash = row.hash
            bytes += row.byteCount // <=4097 validated envelopes of at most 4MiB: cannot overflow Long.
        }
        check(rows.last().sequence == current.sequence.value && hash == current.journalHash.value && head == rows.last())
        // Validate all scalar identities, continuity and hash shapes before legitimate expiry.
        // No body allocation occurs for the range until this bounded total has been checked.
        if (bytes > LOCAL_MASTER_CHANGES_MAX_CATCH_UP_BYTES_V1) return LocalMasterChangesFailureV1.CURSOR_EXPIRED
        rows.forEach { if (it.sequence != current.sequence.value) checkChangeEnvelope(it) }
        val savedHash = if (includesSaved) rows.first().hash else rows.first().previousHash
        if (savedHash != previous.journalHash.value) return LocalMasterChangesFailureV1.MALFORMED_REQUEST
        return null
    }

    suspend fun authenticateOriginalRead(
        connection: Transactor,
        authentication: OriginalReadAuthentication,
        requestContext: CoroutineContext,
        captureInitialCommandCut: Boolean = false,
    ): RoomLocalAccessPrincipalVerifier.ReadVerification? {
        if (!authentication.verifier.belongsTo(database, authorizationSource)) return null
        if (authentication.resource != null && !authentication.resource.current()) return null
        val verified = authentication.verifier.authenticateAtReadWriter(
            database, connection, authentication.credentials, requestContext,
            captureInitialCommandCut = captureInitialCommandCut,
        ) ?: return null
        val principal = verified.principal
        if (principal.scope != scope) return null
        val resource = authentication.resource ?: return verified
        return verified.takeIf {
            principal.authenticationPurpose == AuthenticationPurpose.INTERACTIVE &&
                resource.matchesOriginal(principal)
        }
    }

    /** Shared typed requirements path; no batch can replace it with an identity-only grant. */
    suspend fun prepareAuthorizedRead(
        principal: LocalEmployeePrincipal,
        request: ReadRequest,
        handler: MasterReadHandler,
        normalized: StoredBytes,
        digest: PayloadDigest,
        view: TransactionView,
        policy: AuthorizationPolicy,
        remainingRequirements: Int = 256,
    ): AuthorizedReadPreparation {
        val prepared = handler.prepare(normalized, view, ReadContext(scope, principal.actorId, request.query, digest))
        val requirements = prepared.requirements.toList()
        check(requirements.size in 1..256) { "Query must declare bounded authorization requirements" }
        if (requirements.size > remainingRequirements) return AuthorizedReadPreparation.CapacityExceeded
        val grants = requirements.map { requirement ->
            check(requirement.scope == scope) { "Query returned cross-scope requirement" }
            requirement.binding?.let {
                check(it.operationId == null && it.payloadDigest == digest) {
                    "Query authorization is not bound to normalized input"
                }
            }
            when (val authorization = policy.authorize(principal, requirement)) {
                is AuthorizationDecision.Allowed -> authorization.authorization
                is AuthorizationDecision.Denied -> return AuthorizedReadPreparation.Denied
            }
        }
        return AuthorizedReadPreparation.Ready(prepared, grants)
    }

    /** Whole visible-view replacement; no partial result survives any refusal/finalizer failure. */
    suspend fun snapshotBatch(
        principal: AuthenticatedPrincipal?,
        profile: LocalMasterRpcWorkflowProfile,
        selections: List<ReadRequest>,
    ): LocalMasterChangesBatchReplyV1 =
        snapshotBatchInternal(principal, profile, selections, null)

    /** Single-loan original-verified snapshot batch for LAN/warehouse RPC reads (#901). */
    suspend fun snapshotBatchRpcOriginal(
        credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile,
        selections: List<ReadRequest>,
        resource: LocalMasterRpcResourceSession,
        verifier: RoomLocalAccessPrincipalVerifier,
    ): LocalMasterChangesBatchReplyV1 {
        if (!verifier.belongsTo(database, authorizationSource))
            return LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        return snapshotBatchInternal(null, profile, selections, OriginalReadAuthentication(credentials, resource, verifier))
    }

    /** Multi-selector batch pull executed in one single Room read transaction. */
    suspend fun pullBatch(
        principal: AuthenticatedPrincipal?,
        profile: LocalMasterRpcWorkflowProfile,
        items: List<LocalMasterChangesPullItemV1>,
    ): LocalMasterChangesPullBatchReplyV1 =
        pullBatchInternal(principal, profile, items, null)

    /** Single-loan original-verified batch pull for LAN_BUSINESS RPC polls. */
    suspend fun pullBatchRpcOriginal(
        credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile,
        items: List<LocalMasterChangesPullItemV1>,
        resource: LocalMasterRpcResourceSession,
        verifier: RoomLocalAccessPrincipalVerifier,
    ): LocalMasterChangesPullBatchReplyV1 {
        if (!verifier.belongsTo(database, authorizationSource))
            return LocalMasterChangesPullBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        return pullBatchInternal(null, profile, items, OriginalReadAuthentication(credentials, resource, verifier))
    }

    private suspend fun pullBatchInternal(
        requestPrincipal: AuthenticatedPrincipal?,
        profile: LocalMasterRpcWorkflowProfile,
        items: List<LocalMasterChangesPullItemV1>,
        authentication: OriginalReadAuthentication?,
    ): LocalMasterChangesPullBatchReplyV1 {
        fun refused(reason: LocalMasterChangesFailureV1): LocalMasterChangesPullBatchReplyV1 {
            if (reason == LocalMasterChangesFailureV1.STORAGE_UNCERTAIN) physicalService.deny()
            return LocalMasterChangesPullBatchReplyV1.Unavailable(reason)
        }
        if (store.retailCashierPreview) return refused(LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED)
        if ((authentication == null && requestPrincipal !is LocalEmployeePrincipal) ||
            profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS
        ) return refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        if (requestPrincipal != null && requestPrincipal.scope != scope) return refused(LocalMasterChangesFailureV1.WRONG_SCOPE)
        if (items.size !in 1..LOCAL_MASTER_CHANGES_BATCH_MAX_SELECTORS_V1 ||
            items.sumOf { it.selection.payload.size.toLong() } > LOCAL_MASTER_CHANGES_BATCH_MAX_SELECTION_BYTES_V1
        ) return refused(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
        val normalizedSelections = mutableListOf<BatchReadSelection>()
        val distinct = mutableSetOf<Pair<ReadKey, StoredBytes>>()
        for (item in items) {
            val selection = item.selection
            val handler = readHandlers[selection.query] ?: return refused(LocalMasterChangesFailureV1.UNKNOWN_QUERY)
            val normalized = try {
                handler.normalize(selection.payload)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IllegalArgumentException) {
                return refused(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
            } catch (_: CharacterCodingException) {
                return refused(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
            }
            if (!distinct.add(selection.query to normalized)) return refused(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
            if (!RpcWorkflowProfileMatcher.acceptsRead(profile, selection.query) ||
                !handler.supportsRpcWorkflow(localMasterRpcHandlerProfile(profile, selection.query, normalized, handler), normalized) ||
                (handler as? MasterLocalDisplayReadHandler)?.requiresDelivery(normalized) == true
            ) return refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            normalizedSelections += BatchReadSelection(handler, selection, normalized)
        }
        return try {
            val requestContext = currentCoroutineContext()
            var readVerification: RoomLocalAccessPrincipalVerifier.ReadVerification? = null
            val result = database.runtimeConcurrentReaderConnection { connection ->
                requireDurableReadConnection(database, connection)
                connection.withTransaction(store.readTransactionType()) {
                    database.runtimeHistoryOwner?.frameFor(connection)?.enterTransaction(currentCoroutineContext())
                    val principal = if (authentication == null) requestPrincipal as LocalEmployeePrincipal else {
                        val verified = authenticateOriginalRead(
                            connection, authentication, requestContext,
                            captureInitialCommandCut = database.runtimeHistoryOwner != null,
                        ) ?: rollback(refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED))
                        readVerification = verified
                        verified.principal
                    }
                    val view = store.transactionView(connection, principal)
                    try {
                        val reply = run batchBody@ {
                            val borrowed = readVerification
                            val source = authorizationSource
                            val current = if (borrowed != null && source is RoomCurrentLocalAuthorizationSource &&
                                database.runtimeHistoryOwner != null
                            ) {
                                view.currentLocalAuthorization(source, principal, borrowed)
                            } else {
                                authorizationSource.current(principal, view)
                            }
                            val policy = AuthorizationPolicy(CurrentAuthorizationProvider { selected ->
                                if (selected === principal) current else null
                            })
                            if (policy.currentIdentityDenial(principal) != null)
                                return@batchBody refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
                            val branch = dao.branch(scope.storageKey())
                                ?: return@batchBody refused(LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED)
                            val recovery = store.recoveryState(branch)
                            val observed = store.observe(branch, recovery)
                            if (!branch.writable || observed.authority != authority ||
                                runtimeVerifier.writer(observed) != RuntimeVerification.VERIFIED
                            ) return@batchBody refused(LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED)
                            view.bindStockPreparationCheckpoint()
                            view.bindBusinessPointCheckpoint()
                            val ordinaryLanBusinessBatch = !store.retailCashierPreview &&
                                recovery.holds.isEmpty() &&
                                principal.authenticationPurpose == AuthenticationPurpose.INTERACTIVE
                            var remaining = LOCAL_MASTER_CHANGES_BATCH_MAX_REQUIREMENTS_V1
                            val prepared = mutableListOf<AuthorizedReadPreparation.Ready>()
                            val batchError = view.withLiteralRevalidationBatch {
                                for (selection in normalizedSelections) {
                                    val query = selection.request.query
                                    val ready = view.withBatchReadSelectionCut(
                                        selectedCheckoutRead = CheckoutReadScope.STOCK_RESERVATION.takeIf {
                                            ordinaryLanBusinessBatch &&
                                                (query == RETAIL_CHECKOUT_STOCK_READ || query in STOCK_QUANTITY_CHECKOUT_READS)
                                        },
                                        cashierRecordedPayment = ordinaryLanBusinessBatch && query in ORDINARY_RECORDED_PAYMENT_READS,
                                        acceptedReturnActor = principal.actorId.takeIf {
                                            ordinaryLanBusinessBatch && query == RETAIL_ACCEPTED_RETURN_READ &&
                                                selection.handler.supportsRecordedAcceptedReturnRead(selection.normalized)
                                        },
                                    ) {
                                        prepareAuthorizedRead(
                                            principal, selection.request, selection.handler,
                                            selection.normalized, queryDigest(scope, principal.actorId, query, selection.normalized),
                                            view, policy, remaining,
                                        )
                                    }
                                    when (ready) {
                                        AuthorizedReadPreparation.Denied ->
                                            return@withLiteralRevalidationBatch LocalMasterChangesFailureV1.AUTHORIZATION_DENIED
                                        AuthorizedReadPreparation.CapacityExceeded ->
                                            return@withLiteralRevalidationBatch LocalMasterChangesFailureV1.CAPACITY_EXCEEDED
                                        is AuthorizedReadPreparation.Ready -> {
                                            remaining -= ready.grants.size
                                            prepared += ready
                                        }
                                    }
                                }
                                null
                            }
                            if (batchError != null) return@batchBody refused(batchError)
                            val now = clock.now().also(::requireEvidenceV1Time)
                            view.armLocalDisplaySupport()
                            val replies = mutableListOf<LocalMasterChangesReplyV1>()
                            var bytes = 0L
                            var validatedPreviousCut: LocalMasterChangeCursorV1? = null
                            var firstCurrentCursor: LocalMasterChangeCursorV1? = null
                            for ((index, ready) in prepared.withIndex()) {
                                val payload = ready.prepared.project(ready.grants, now)
                                val selection = normalizedSelections[index]
                                val previous = items[index].cursor
                                val cursor = changeCursor(
                                    principal, branch, profile,
                                    queryDigest(scope, principal.actorId, selection.request.query, selection.normalized),
                                    sha256(payload.bytes()), ready.grants,
                                )
                                if (firstCurrentCursor == null) {
                                    firstCurrentCursor = cursor
                                } else {
                                    check(sameChangeBinding(firstCurrentCursor, cursor) && sameChangeCut(firstCurrentCursor, cursor))
                                }
                                val reuseValidatedCut = validatedPreviousCut != null &&
                                    sameChangeBinding(validatedPreviousCut, previous) &&
                                    sameChangeCut(validatedPreviousCut, previous)
                                val refusal = if (reuseValidatedCut) {
                                    if (!sameChangeBinding(previous, cursor) || previous.selectorDigest != cursor.selectorDigest)
                                        LocalMasterChangesFailureV1.CURSOR_EXPIRED
                                    else null
                                } else {
                                    validateChangeCursor(ChangesRead(profile, previous, strictCut = false), cursor).also { err ->
                                        if (err == null) validatedPreviousCut = previous
                                    }
                                }
                                if (refusal != null) return@batchBody refused(refusal)
                                if (previous.projectionDigest == cursor.projectionDigest && sameChangeCut(previous, cursor)) {
                                    replies += LocalMasterChangesReplyV1.Unchanged(previous, now)
                                } else {
                                    bytes += payload.size
                                    if (bytes > LOCAL_MASTER_CHANGES_BATCH_MAX_PROJECTION_BYTES_V1)
                                        return@batchBody refused(LocalMasterChangesFailureV1.CAPACITY_EXCEEDED)
                                    replies += LocalMasterChangesReplyV1.Snapshot(
                                        ReadReply.Data(payload, Revision(branch.revision), now), cursor,
                                    )
                                }
                            }
                            LocalMasterChangesPullBatchReplyV1.Results(replies)
                        }
                        view.finishPreparationCheckpoints()
                        view.prepareNormalReturn()
                        view.finishNow()
                        reply
                    } catch (_: MasterLocalDisplayDeliveryUnavailable) {
                        rollback(refused(LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED))
                    } catch (_: RoomCurrentLocalAuthorizationDenied) {
                        rollback(refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED))
                    } catch (_: MasterReadAuthorizationDenied) {
                        rollback(refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED))
                    } catch (_: MasterReadInvalidSelection) {
                        rollback(refused(LocalMasterChangesFailureV1.MALFORMED_REQUEST))
                    } finally { view.close() }
                }
            }
            currentCoroutineContext().ensureActive()
            if (readVerification?.currentAfterRelease() == false || authentication?.resource?.current() == false)
                refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            else result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        } catch (_: NativeRoomWorkBusyBeforeSubmission) {
            refused(LocalMasterChangesFailureV1.SERVICE_BUSY)
        } catch (failure: Exception) {
            if (database.isCleanlyRetiredReadOnlyFailure(failure)) {
                refused(LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED)
            } else {
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.QUERY_EXECUTION, failure)
                refused(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN)
            }
        }
    }

    private suspend fun snapshotBatchInternal(
        requestPrincipal: AuthenticatedPrincipal?,
        profile: LocalMasterRpcWorkflowProfile,
        selections: List<ReadRequest>,
        authentication: OriginalReadAuthentication?,
    ): LocalMasterChangesBatchReplyV1 {
        fun refused(reason: LocalMasterChangesFailureV1): LocalMasterChangesBatchReplyV1 {
            if (reason == LocalMasterChangesFailureV1.STORAGE_UNCERTAIN) physicalService.deny()
            return LocalMasterChangesBatchReplyV1.Unavailable(reason)
        }
        if (store.retailCashierPreview) return refused(LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED)
        if ((authentication == null && requestPrincipal !is LocalEmployeePrincipal) ||
            (profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS && profile != LocalMasterRpcWorkflowProfile.WAREHOUSES)
        ) return refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        if (profile == LocalMasterRpcWorkflowProfile.WAREHOUSES && selections.size != 1)
            return refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        if (requestPrincipal != null && requestPrincipal.scope != scope) return refused(LocalMasterChangesFailureV1.WRONG_SCOPE)
        if (selections.size !in 1..LOCAL_MASTER_CHANGES_BATCH_MAX_SELECTORS_V1 ||
            selections.sumOf { it.payload.size.toLong() } > LOCAL_MASTER_CHANGES_BATCH_MAX_SELECTION_BYTES_V1
        ) return refused(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
        val normalizedSelections = mutableListOf<BatchReadSelection>()
        val distinct = mutableSetOf<Pair<ReadKey, StoredBytes>>()
        for (selection in selections) {
            val handler = readHandlers[selection.query] ?: return refused(LocalMasterChangesFailureV1.UNKNOWN_QUERY)
            val normalized = try {
                handler.normalize(selection.payload)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IllegalArgumentException) {
                return refused(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
            } catch (_: CharacterCodingException) {
                return refused(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
            }
            if (!distinct.add(selection.query to normalized)) return refused(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
            if (!RpcWorkflowProfileMatcher.acceptsRead(profile, selection.query) ||
                !handler.supportsRpcWorkflow(localMasterRpcHandlerProfile(profile, selection.query, normalized, handler), normalized) ||
                (handler as? MasterLocalDisplayReadHandler)?.requiresDelivery(normalized) == true
            ) return refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            normalizedSelections += BatchReadSelection(handler, selection, normalized)
        }
        return try {
            val requestContext = currentCoroutineContext()
            var readVerification: RoomLocalAccessPrincipalVerifier.ReadVerification? = null
            val result = database.runtimeConcurrentReaderConnection { connection ->
                requireDurableReadConnection(database, connection)
                connection.withTransaction(store.readTransactionType()) {
                    database.runtimeHistoryOwner?.frameFor(connection)?.enterTransaction(currentCoroutineContext())
                    val principal = if (authentication == null) requestPrincipal as LocalEmployeePrincipal else {
                        val verified = authenticateOriginalRead(
                            connection, authentication, requestContext,
                            captureInitialCommandCut = database.runtimeHistoryOwner != null,
                        ) ?: rollback(refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED))
                        readVerification = verified
                        verified.principal
                    }
                    val view = store.transactionView(connection, principal)
                    try {
                        val reply = run batchBody@ {
                            // This snapshot is confined to this exact original writer/view.
                            // Every requirement is evaluated separately; the original final
                            // protected reread/current sample still qualifies the whole reply.
                            val borrowed = readVerification
                            val source = authorizationSource
                            val current = if (borrowed != null && source is RoomCurrentLocalAuthorizationSource &&
                                database.runtimeHistoryOwner != null
                            ) {
                                view.currentLocalAuthorization(source, principal, borrowed)
                            } else {
                                authorizationSource.current(principal, view)
                            }
                            val policy = AuthorizationPolicy(CurrentAuthorizationProvider { selected ->
                                if (selected === principal) current else null
                            })
                            if (policy.currentIdentityDenial(principal) != null)
                                return@batchBody refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
                            val branch = dao.branch(scope.storageKey())
                                ?: return@batchBody refused(LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED)
                            val recovery = store.recoveryState(branch)
                            val observed = store.observe(branch, recovery)
                            if (!branch.writable || observed.authority != authority ||
                                runtimeVerifier.writer(observed) != RuntimeVerification.VERIFIED
                            ) return@batchBody refused(LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED)
                            view.bindStockPreparationCheckpoint()
                            view.bindBusinessPointCheckpoint()
                            val ordinaryLanBusinessBatch = !store.retailCashierPreview &&
                                profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
                                recovery.holds.isEmpty() &&
                                principal.authenticationPurpose == AuthenticationPurpose.INTERACTIVE
                            var remaining = LOCAL_MASTER_CHANGES_BATCH_MAX_REQUIREMENTS_V1
                            val prepared = mutableListOf<AuthorizedReadPreparation.Ready>()
                            val batchError = view.withLiteralRevalidationBatch {
                                for (selection in normalizedSelections) {
                                    val query = selection.request.query
                                    val ready = view.withBatchReadSelectionCut(
                                        selectedCheckoutRead = CheckoutReadScope.STOCK_RESERVATION.takeIf {
                                            ordinaryLanBusinessBatch &&
                                                (query == RETAIL_CHECKOUT_STOCK_READ || query in STOCK_QUANTITY_CHECKOUT_READS)
                                        },
                                        cashierRecordedPayment = ordinaryLanBusinessBatch && query in ORDINARY_RECORDED_PAYMENT_READS,
                                        acceptedReturnActor = principal.actorId.takeIf {
                                            ordinaryLanBusinessBatch && query == RETAIL_ACCEPTED_RETURN_READ &&
                                                selection.handler.supportsRecordedAcceptedReturnRead(selection.normalized)
                                        },
                                    ) {
                                        prepareAuthorizedRead(
                                            principal, selection.request, selection.handler,
                                            selection.normalized, queryDigest(scope, principal.actorId, query, selection.normalized),
                                            view, policy, remaining,
                                        )
                                    }
                                    when (ready) {
                                        AuthorizedReadPreparation.Denied ->
                                            return@withLiteralRevalidationBatch LocalMasterChangesFailureV1.AUTHORIZATION_DENIED
                                        AuthorizedReadPreparation.CapacityExceeded ->
                                            return@withLiteralRevalidationBatch LocalMasterChangesFailureV1.CAPACITY_EXCEEDED
                                        is AuthorizedReadPreparation.Ready -> {
                                            remaining -= ready.grants.size
                                            prepared += ready
                                        }
                                    }
                                }
                                null
                            }
                            if (batchError != null) return@batchBody refused(batchError)
                            val now = clock.now().also(::requireEvidenceV1Time)
                            view.armLocalDisplaySupport()
                            val snapshots = mutableListOf<LocalMasterChangesReplyV1.Snapshot>()
                            var bytes = 0L
                            for ((index, ready) in prepared.withIndex()) {
                                val payload = ready.prepared.project(ready.grants, now)
                                bytes += payload.size
                                if (bytes > LOCAL_MASTER_CHANGES_BATCH_MAX_PROJECTION_BYTES_V1)
                                    return@batchBody refused(LocalMasterChangesFailureV1.CAPACITY_EXCEEDED)
                                val selection = normalizedSelections[index]
                                val cursor = changeCursor(
                                    principal, branch, profile,
                                    queryDigest(scope, principal.actorId, selection.request.query, selection.normalized),
                                    sha256(payload.bytes()), ready.grants,
                                )
                                if (index == 0) currentChangeHead(cursor)
                                else check(
                                    sameChangeBinding(snapshots.first().cursor, cursor) &&
                                        sameChangeCut(snapshots.first().cursor, cursor),
                                )
                                snapshots += LocalMasterChangesReplyV1.Snapshot(
                                    ReadReply.Data(payload, Revision(branch.revision), now), cursor,
                                )
                            }
                            LocalMasterChangesBatchReplyV1.Snapshot(snapshots)
                        }
                        view.finishPreparationCheckpoints()
                        view.prepareNormalReturn()
                        view.finishNow()
                        reply
                    } catch (_: MasterLocalDisplayDeliveryUnavailable) {
                        rollback(refused(LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED))
                    } catch (_: RoomCurrentLocalAuthorizationDenied) {
                        rollback(refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED))
                    } catch (_: MasterReadAuthorizationDenied) {
                        rollback(refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED))
                    } catch (_: MasterReadInvalidSelection) {
                        rollback(refused(LocalMasterChangesFailureV1.MALFORMED_REQUEST))
                    } finally { view.close() }
                }
            }
            currentCoroutineContext().ensureActive()
            if (readVerification?.currentAfterRelease() == false || authentication?.resource?.current() == false)
                refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            else result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        } catch (_: NativeRoomWorkBusyBeforeSubmission) {
            refused(LocalMasterChangesFailureV1.SERVICE_BUSY)
        } catch (failure: Exception) {
            if (database.isCleanlyRetiredReadOnlyFailure(failure)) {
                refused(LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED)
            } else {
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.QUERY_EXECUTION, failure)
                refused(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN)
            }
        }
    }

    suspend fun authorizeChangesBusiness(
        principal: AuthenticatedPrincipal?,
        profile: LocalMasterRpcWorkflowProfile,
        selections: List<ReadRequest>,
    ): LocalMasterChangesRpcAuthorizationV1 =
        changesAuthorization(snapshotBatch(principal, profile, selections))

    suspend fun authorizeChangesBusinessAtWriter(
        credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile,
        selections: List<ReadRequest>,
        resource: LocalMasterRpcResourceSession,
        verifier: RoomLocalAccessPrincipalVerifier,
    ): LocalMasterChangesRpcAuthorizationV1 {
        if (!verifier.belongsTo(database, authorizationSource))
            return LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.DENIED, null)
        return changesAuthorization(
            snapshotBatchInternal(null, profile, selections, OriginalReadAuthentication(credentials, resource, verifier)),
        )
    }

    private fun changesAuthorization(reply: LocalMasterChangesBatchReplyV1): LocalMasterChangesRpcAuthorizationV1 =
        when (reply) {
            is LocalMasterChangesBatchReplyV1.Snapshot -> LocalMasterChangesRpcAuthorizationV1(
                LocalMasterChangesRpcAccessResultV1.ALLOWED,
                LocalMasterChangesBindingV1.digest(reply.snapshots.map { it.cursor }),
                reply.snapshots.singleOrNull()?.cursor?.let(LocalMasterChangesBindingV1::readProjectionDigest),
                prefetchedSnapshots = reply.snapshots,
            )
            is LocalMasterChangesBatchReplyV1.Unavailable -> LocalMasterChangesRpcAuthorizationV1(
                when (reply.reason) {
                    LocalMasterChangesFailureV1.AUTHORIZATION_DENIED, LocalMasterChangesFailureV1.WRONG_SCOPE,
                    LocalMasterChangesFailureV1.UNKNOWN_QUERY,
                    -> LocalMasterChangesRpcAccessResultV1.DENIED
                    LocalMasterChangesFailureV1.MALFORMED_REQUEST -> LocalMasterChangesRpcAccessResultV1.MALFORMED_ONLY
                    LocalMasterChangesFailureV1.CAPACITY_EXCEEDED -> LocalMasterChangesRpcAccessResultV1.CAPACITY_ONLY
                    LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED, LocalMasterChangesFailureV1.STORAGE_UNCERTAIN,
                    LocalMasterChangesFailureV1.SERVICE_BUSY, LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    -> LocalMasterChangesRpcAccessResultV1.UNAVAILABLE
                },
                null,
            )
        }

    suspend fun authorizeChangesCapacity(
        principal: AuthenticatedPrincipal?,
        profile: LocalMasterRpcWorkflowProfile,
    ): LocalMasterChangesRpcAuthorizationV1 =
        authorizeChangesCapacityInternal(principal, profile, null)

    suspend fun authorizeChangesCapacityAtWriter(
        credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile,
        resource: LocalMasterRpcResourceSession,
        verifier: RoomLocalAccessPrincipalVerifier,
    ): LocalMasterChangesRpcAuthorizationV1 {
        if ((profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS && profile != LocalMasterRpcWorkflowProfile.WAREHOUSES) ||
            !verifier.belongsTo(database, authorizationSource)
        ) return LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.DENIED, null)
        return authorizeChangesCapacityInternal(null, profile, OriginalReadAuthentication(credentials, resource, verifier))
    }

    private suspend fun authorizeChangesCapacityInternal(
        requestPrincipal: AuthenticatedPrincipal?,
        profile: LocalMasterRpcWorkflowProfile,
        authentication: OriginalReadAuthentication?,
    ): LocalMasterChangesRpcAuthorizationV1 {
        // Explicit fixed routes only: a future profile must be reviewed here as well.
        when (profile) {
            LocalMasterRpcWorkflowProfile.SUPPLIERS, LocalMasterRpcWorkflowProfile.WAREHOUSES,
            LocalMasterRpcWorkflowProfile.REPORTS, LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS,
            LocalMasterRpcWorkflowProfile.KITCHEN, LocalMasterRpcWorkflowProfile.RETAIL_ORDERS,
            LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS, LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS,
            LocalMasterRpcWorkflowProfile.FOOD_CHECKS, LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS,
            LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL, LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE,
            LocalMasterRpcWorkflowProfile.INVOICE_MATCHING, LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
            -> Unit
        }
        if (store.retailCashierPreview) return LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.UNAVAILABLE, null)
        if (authentication == null && (requestPrincipal !is LocalEmployeePrincipal || requestPrincipal.scope != scope))
            return LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.DENIED, null)
        return try {
            val requestContext = currentCoroutineContext()
            var readVerification: RoomLocalAccessPrincipalVerifier.ReadVerification? = null
            val result = database.runtimeConcurrentReaderConnection { connection ->
                requireDurableReadConnection(database, connection)
                connection.withTransaction(store.readTransactionType()) {
                    database.runtimeHistoryOwner?.frameFor(connection)?.enterTransaction(currentCoroutineContext())
                    val principal = if (authentication == null) requestPrincipal as LocalEmployeePrincipal else {
                        val verified = authenticateOriginalRead(
                            connection, authentication, requestContext,
                            captureInitialCommandCut = database.runtimeHistoryOwner != null,
                        ) ?: rollback(LocalMasterChangesRpcAccessResultV1.DENIED)
                        readVerification = verified
                        verified.principal
                    }
                    val view = store.transactionView(connection, principal)
                    try {
                        val allowed = run identityBody@ {
                            var initialRead = readVerification
                            val policy = AuthorizationPolicy(CurrentAuthorizationProvider { actor ->
                                val borrowed = initialRead
                                initialRead = null
                                val source = authorizationSource
                                if (borrowed != null && source is RoomCurrentLocalAuthorizationSource &&
                                    database.runtimeHistoryOwner != null
                                ) {
                                    view.currentLocalAuthorization(source, actor, borrowed)
                                } else {
                                    source.current(actor, view)
                                }
                            })
                            if (policy.currentIdentityDenial(principal) != null) return@identityBody false
                            val branch = dao.branch(scope.storageKey()) ?: return@identityBody false
                            val observed = store.observe(branch, store.recoveryState(branch))
                            branch.writable && observed.authority == authority &&
                                runtimeVerifier.writer(observed) == RuntimeVerification.VERIFIED
                        }
                        view.prepareNormalReturn()
                        view.finishNow()
                        if (allowed) LocalMasterChangesRpcAccessResultV1.CAPACITY_ONLY else LocalMasterChangesRpcAccessResultV1.DENIED
                    } catch (_: RoomCurrentLocalAuthorizationDenied) {
                        rollback(LocalMasterChangesRpcAccessResultV1.DENIED)
                    } finally { view.close() }
                }
            }
            currentCoroutineContext().ensureActive()
            LocalMasterChangesRpcAuthorizationV1(
                if (readVerification?.currentAfterRelease() == false || authentication?.resource?.current() == false)
                    LocalMasterChangesRpcAccessResultV1.DENIED else result,
                null,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.DENIED, null)
        } catch (failure: Exception) {
            if (database.isCleanlyRetiredReadOnlyFailure(failure)) {
                LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.DENIED, null)
            } else {
                physicalService.deny()
                LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.UNAVAILABLE, null)
            }
        }
    }
}
