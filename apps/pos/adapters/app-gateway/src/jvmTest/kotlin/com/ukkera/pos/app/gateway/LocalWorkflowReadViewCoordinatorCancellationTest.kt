package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowPage
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.database.LocalMasterChangeCursorV1
import com.ukkera.pos.database.LocalMasterChangesBatchClient
import com.ukkera.pos.database.LocalMasterChangesBatchReplyV1
import com.ukkera.pos.database.LocalMasterChangesClient
import com.ukkera.pos.database.LocalMasterChangesReplyV1
import com.ukkera.pos.database.LocalMasterClient
import com.ukkera.pos.database.LocalMasterEndpointHealth
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.LookupReply
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.ReadKey
import com.ukkera.pos.database.ReadReply
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalSessionView
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.LocalSignOutResult
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Regression test for paired remote Client tab-switch cancellation:
 * cancelling [LocalWorkflowReadViewCoordinator.read] while `store.replace(batch)` is in-flight
 * (e.g. during Windows CNG head-key rotation) must shield the in-flight `store.replace` under
 * `NonCancellable` so [ProtectedClientReadViews] is never permanently bricked (`closed = true` ->
 * `STORAGE_UNCERTAIN`) for subsequent Orders / Cash drawer reads on the same session.
 */
class LocalWorkflowReadViewCoordinatorCancellationTest {
    private val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
    private val actorId = DomainId.random()
    private val deviceId = DomainId.random()
    private val sessionId = DomainId.random()
    private val connectionId = DomainId.random()
    private val authority = AuthorityIdentity(DomainId.random(), DomainId.random(), Revision(1L))
    private val owner = LocalClientIdentity(scope, actorId, deviceId)
    private val catalogReadKey = ReadKey("catalog.skus", 1)
    private val ordersReadKey = ReadKey("sales.orders", 1)
    private val cashReadKey = ReadKey("cash.drawers", 1)
    private val observedAt = UtcInstant.parseCanonical("2026-12-22T00:00:00Z")

    private class FailClosedOnCancellationReadViewStore(
        owner: LocalClientIdentity,
    ) : LocalClientReadViewStore(owner) {
        private val gate = Mutex()
        private var closed = false
        private var current: StoredClientReadViewBatchV1? = null
        var replaceEntered: CompletableDeferred<Unit>? = null
        var replaceRelease: CompletableDeferred<Unit>? = null
        var completedReplaces = 0

        override suspend fun load(): JournalRead<StoredClientReadViewBatchV1?> = gate.withLock {
            if (closed) JournalRead.Unavailable else JournalRead.Value(current)
        }

        override suspend fun replace(batch: StoredClientReadViewBatchV1?): JournalWrite = gate.withLock {
            if (closed) return@withLock JournalWrite.UNAVAILABLE
            try {
                replaceEntered?.complete(Unit)
                replaceRelease?.await()
                current = batch
                completedReplaces += 1
                JournalWrite.DURABLE
            } catch (failure: Throwable) {
                // Exact ProtectedClientReadViews.replace invariant: direct cancellation marks closed = true.
                closed = true
                throw failure
            }
        }

        override suspend fun close() = gate.withLock {
            closed = true
        }
    }

    private fun testAccess(): GatewayAccess {
        val credentials = LocalGatewayCredentials(
            connectionId = connectionId,
            bearer = OpaqueCredential("synthetic-bearer-token-2026".encodeToByteArray()),
        )
        val lease = LocalWorkflowCredentialLease(credentials) { true }
        val bootId = DomainId.random()
        val view = LocalSessionView(
            actorId = actorId,
            scope = scope,
            deviceId = deviceId,
            sessionId = sessionId,
            generation = SessionGeneration(1L),
            login = LocalLoginIdentifier("cashier.one"),
            policy = ActivatedLocalPolicy(
                scope = scope,
                actorId = actorId,
                revision = Revision(1L),
                grants = emptyList(),
                sessionPolicy = LocalSessionPolicy(2),
                throttlePolicy = ThrottlePolicy(),
                approvalPolicy = null,
            ),
            accessExpiresAt = MonotonicMoment(bootId, Long.MAX_VALUE / 2),
            workExpiresAt = MonotonicMoment(bootId, Long.MAX_VALUE / 2),
        )
        val installed = LocalWorkflowInstallation(
            commands = emptySet(),
            reads = setOf(catalogReadKey, ordersReadKey, cashReadKey),
        )
        val dummyEndpoint = object : LocalMasterClient {
            override val health: StateFlow<LocalMasterEndpointHealth> =
                MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)
            override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply =
                error("not used")
            override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity): LookupReply =
                error("not used")
            override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply =
                error("not used")
            override suspend fun signIn(
                connectionId: DomainId,
                login: LocalLoginIdentifier,
                password: CharArray,
                explicitDeviceMove: Boolean,
            ): LocalAuthenticationResult = error("not used")
            override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult =
                error("not used")
            override suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult =
                error("not used")
            override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult =
                error("not used")
        }
        return GatewayAccess(dummyEndpoint, lease, view, installed)
    }

    private fun changesClient(): LocalMasterChangesClient {
        return object : LocalMasterChangesClient, LocalMasterChangesBatchClient {
            private fun snapshotFor(
                selection: ReadRequest,
                expectedCut: LocalMasterChangeCursorV1?,
            ): LocalMasterChangesReplyV1.Snapshot {
                val bytes = selection.query.name.encodeToByteArray()
                val payload = StoredBytes(bytes)
                val cursor = LocalMasterChangeCursorV1(
                    scope = scope,
                    authority = authority,
                    branchRevision = Revision(2L),
                    sequence = JournalSequence(2L),
                    journalHash = PayloadDigest("a".repeat(64)),
                    actorId = actorId,
                    deviceId = deviceId,
                    sessionId = sessionId,
                    sessionGeneration = SessionGeneration(1L),
                    admissionRevision = Revision(1L),
                    policyRevision = Revision(1L),
                    profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                    selectorDigest = sha256(bytes),
                    projectionDigest = sha256(bytes),
                )
                return LocalMasterChangesReplyV1.Snapshot(
                    data = ReadReply.Data(payload, Revision(2L), observedAt),
                    cursor = expectedCut ?: cursor,
                )
            }

            override suspend fun snapshot(
                credentials: LocalGatewayCredentials,
                profile: LocalMasterRpcWorkflowProfile,
                selection: ReadRequest,
                expectedCut: LocalMasterChangeCursorV1?,
            ): LocalMasterChangesReplyV1 = snapshotFor(selection, expectedCut)

            override suspend fun snapshotBatch(
                credentials: LocalGatewayCredentials,
                profile: LocalMasterRpcWorkflowProfile,
                selections: List<ReadRequest>,
            ): LocalMasterChangesBatchReplyV1 = LocalMasterChangesBatchReplyV1.Snapshot(
                selections.map { snapshotFor(it, expectedCut = null) },
            )

            override suspend fun pull(
                credentials: LocalGatewayCredentials,
                profile: LocalMasterRpcWorkflowProfile,
                selection: ReadRequest,
                after: LocalMasterChangeCursorV1,
            ): LocalMasterChangesReplyV1 = LocalMasterChangesReplyV1.Unchanged(after, observedAt)
        }
    }

    @Test
    fun cancellingTabReadDuringStoreReplaceDoesNotBrickSubsequentOrdersOrCashReads(): Unit = runBlocking {
        val store = FailClosedOnCancellationReadViewStore(owner)
        val coordinator = LocalWorkflowReadViewCoordinator(
            client = changesClient(),
            store = store,
            profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
        )
        val access = testAccess()

        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        store.replaceEntered = entered
        store.replaceRelease = release

        var catalogCancelled = false
        val catalogJob = async(Dispatchers.Default) {
            try {
                coordinator.read(access, LocalWorkflowQuery(LocalWorkflow.CATALOG)) { readAccess, query ->
                    readAccess.read(ReadRequest(catalogReadKey, StoredBytes(ByteArray(0))))
                    LocalWorkflowPage(workflow = query.workflow, records = emptyList(), forms = emptyList())
                }
            } catch (cancelled: CancellationException) {
                catalogCancelled = true
                throw cancelled
            }
        }

        // Wait until store.replace(batch) is actively in-flight (simulating slow CNG key rotation),
        // then simulate user switching tab from Catalog -> Cash drawer.
        entered.await()
        catalogJob.cancel()
        delay(50)
        // Release the in-flight native write so it settles cleanly under NonCancellable.
        release.complete(Unit)
        catalogJob.join()
        assertTrue(catalogCancelled, "Cancelled Catalog read must still throw CancellationException")
        assertTrue(catalogJob.isCancelled)

        store.replaceEntered = null
        store.replaceRelease = null

        // Subsequent Cash drawer and Orders reads on the SAME session & store MUST succeed with zero STORAGE_UNCERTAIN.
        val cashPage = coordinator.read(access, LocalWorkflowQuery(LocalWorkflow.CASH)) { readAccess, query ->
            readAccess.read(ReadRequest(cashReadKey, StoredBytes(ByteArray(0))))
            LocalWorkflowPage(workflow = query.workflow, records = emptyList(), forms = emptyList())
        }
        assertEquals(LocalWorkflow.CASH, cashPage.workflow)

        val ordersPage = coordinator.read(access, LocalWorkflowQuery(LocalWorkflow.ORDERS)) { readAccess, query ->
            readAccess.read(ReadRequest(ordersReadKey, StoredBytes(ByteArray(0))))
            LocalWorkflowPage(workflow = query.workflow, records = emptyList(), forms = emptyList())
        }
        assertEquals(LocalWorkflow.ORDERS, ordersPage.workflow)
        assertTrue(store.completedReplaces >= 3)
    }

    @Test
    fun directCancellationOfStoreReplaceStillFailsClosed(): Unit = runBlocking {
        val store = FailClosedOnCancellationReadViewStore(owner)
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        store.replaceEntered = entered
        store.replaceRelease = release
        val job = async(Dispatchers.Default) { store.replace(null) }
        entered.await()
        job.cancelAndJoin()
        release.complete(Unit)
        assertEquals(JournalRead.Unavailable, store.load())
        assertFalse(store.replace(null) == JournalWrite.DURABLE)
    }
}
