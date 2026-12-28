package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.catalog.store.LocalConfigurationCodec
import com.ukkera.pos.catalog.store.LocalConfigurationDirectoryV1
import com.ukkera.pos.catalog.store.LocalConfigurationProfile
import com.ukkera.pos.catalog.store.LocalConfigurationResultV1
import com.ukkera.pos.database.DeferredReason
import com.ukkera.pos.database.LocalMasterChangeCursorV1
import com.ukkera.pos.database.LocalMasterChangesBatchClient
import com.ukkera.pos.database.LocalMasterChangesBatchReplyV1
import com.ukkera.pos.database.LocalMasterChangesClient
import com.ukkera.pos.database.LocalMasterChangesFailureV1
import com.ukkera.pos.database.LocalMasterChangesReplyV1
import com.ukkera.pos.database.LocalMasterClient
import com.ukkera.pos.database.LocalMasterEndpointHealth
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.LookupReply
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.ReadReply
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.diagnostics.PosActionTrace
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalSessionTokens
import com.ukkera.pos.security.LocalSessionView
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.LocalSignOutResult
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.OwnerAccess
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionLimits
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * Full-stack UI-Gateway RPC Call-Count & < 500 ms Latency Budget Regression Test (Wave 7).
 *
 * Verifies the exact client-side RPC budgets through `LocalEndpointBranchGateway.remoteBusiness(...)`
 * + `LocalEndpointWorkflowGateway` + `LocalWorkflowReadViewCoordinator` + `PosActionTrace`:
 * 1. Sign-In fires `1` `signIn` and `1` post-attachment `current` (no redundant pre-attachment `current`),
 *    and propagates `PosActionTrace` cleanly across `ownedWork`.
 * 2. Cold tab open fires `0` extra `current` calls (reusing fresh confirmed view) and consumes coherent
 *    discovery snapshots directly with `0` redundant `snapshotBatch` RPCs!
 * 3. Warm tab switch fires `0` extra `current` calls and `1` `snapshotBatch` (0 extra discovery snapshots).
 * 4. Master denial (`AUTHORIZATION_DENIED`) immediately invalidates the cached view and forces fresh
 *    `current` verification, retiring the revoked session fail-closed.
 * 5. `LocalEndpointBranchGateway.configuredFlow` updates reactively on `close()`.
 */
class Wave7RpcCallCountAndLatencyBudgetTest {

    private class CountingRemoteBusinessEndpoint(
        private val scope: BranchScope,
        private val actorId: DomainId,
        private val deviceId: DomainId,
        private val login: LocalLoginIdentifier,
    ) : LocalMasterClient, LocalMasterChangesClient, LocalMasterChangesBatchClient {
        override val health: StateFlow<LocalMasterEndpointHealth> = MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)
        val signInCalls = AtomicInteger(0)
        val currentCalls = AtomicInteger(0)
        val snapshotCalls = AtomicInteger(0)
        val snapshotBatchCalls = AtomicInteger(0)
        val pullCalls = AtomicInteger(0)
        var denyNextRead = false
        var denyCurrent = false

        private val sessionId = DomainId.random()
        private val bootId = DomainId.random()
        private val policy = ActivatedLocalPolicy(
            scope = scope,
            actorId = actorId,
            revision = Revision(1),
            grants = listOf(
                PermissionGrant(
                    permission = Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
                    scope = scope,
                    effect = GrantEffect.ALLOW,
                    limits = PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
                    ownerAccess = OwnerAccess.OWN_ONLY,
                    namedSubjectId = actorId,
                ),
            ),
            sessionPolicy = LocalSessionPolicy(1),
            throttlePolicy = ThrottlePolicy(),
            approvalPolicy = null,
        )
        private val sessionView = LocalSessionView(
            actorId = actorId,
            scope = scope,
            deviceId = deviceId,
            sessionId = sessionId,
            generation = SessionGeneration(1),
            login = login,
            policy = policy,
            accessExpiresAt = MonotonicMoment(bootId, 1_800_000L),
            workExpiresAt = MonotonicMoment(bootId, 28_800_000L),
        )
        private val authority = AuthorityIdentity.localBranch(DomainId.random())
        private val journalHash = sha256("wave7-journal-head".encodeToByteArray())

        private fun emptyDirectorySnapshot(request: ReadRequest): LocalMasterChangesReplyV1.Snapshot {
            val payload = LocalConfigurationCodec.encodeResult(
                LocalConfigurationResultV1.Directory(
                    LocalConfigurationDirectoryV1(
                        kind = LocalConfigurationProfile.WAREHOUSE,
                        branchRevision = Revision(1),
                        items = emptyList(),
                        nextCursor = null,
                    ),
                ),
            )
            val data = ReadReply.Data(payload, Revision(1), UtcInstant(1_700_000_000_000L))
            val selectorDigest = sha256((request.query.name + ":" + request.query.version).encodeToByteArray() + request.payload)
            val projectionDigest = sha256(payload)
            val cursor = LocalMasterChangeCursorV1(
                scope = scope,
                authority = authority,
                branchRevision = Revision(1),
                sequence = JournalSequence(1),
                journalHash = journalHash,
                actorId = actorId,
                deviceId = deviceId,
                sessionId = sessionId,
                sessionGeneration = SessionGeneration(1),
                admissionRevision = Revision(1),
                policyRevision = policy.revision,
                profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                selectorDigest = selectorDigest,
                projectionDigest = projectionDigest,
            )
            return LocalMasterChangesReplyV1.Snapshot(data, cursor)
        }

        override suspend fun signIn(
            connectionId: DomainId,
            login: LocalLoginIdentifier,
            password: CharArray,
            explicitDeviceMove: Boolean,
        ): LocalAuthenticationResult {
            password.fill('\u0000')
            signInCalls.incrementAndGet()
            PosActionTrace.recordRpc("pos.auth.sign-in", 5L, ok = true)
            val access = OpaqueCredential(ByteArray(32) { 7 })
            val refresh = OpaqueCredential(ByteArray(32) { 9 })
            return LocalAuthenticationResult.Authenticated(
                LocalSessionTokens(sessionView, access, refresh),
            )
        }

        override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult =
            LocalAuthenticationResult.Unavailable

        override suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult {
            currentCalls.incrementAndGet()
            PosActionTrace.recordRpc("pos.auth.current", 2L, ok = !denyCurrent)
            return if (denyCurrent) LocalSessionViewResult.Denied else LocalSessionViewResult.Current(sessionView)
        }

        override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult = LocalSignOutResult.Revoked

        override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply =
            MutationReply.Deferred(request.operationId, DeferredReason.UNKNOWN_COMMAND)

        override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity): LookupReply =
            LookupReply.AbsentAtCurrentWriter(identity.operationId)

        override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply =
            emptyDirectorySnapshot(request).data

        override suspend fun snapshot(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            request: ReadRequest,
            expectedCut: LocalMasterChangeCursorV1?,
        ): LocalMasterChangesReplyV1 {
            snapshotCalls.incrementAndGet()
            PosActionTrace.recordRpc("pos.changes.snapshot", 4L, ok = !denyNextRead)
            if (denyNextRead) return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            return emptyDirectorySnapshot(request)
        }

        override suspend fun snapshotBatch(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            selections: List<ReadRequest>,
        ): LocalMasterChangesBatchReplyV1 {
            snapshotBatchCalls.incrementAndGet()
            PosActionTrace.recordRpc("pos.changes.snapshot-batch", 4L, ok = !denyNextRead)
            if (denyNextRead) return LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            return LocalMasterChangesBatchReplyV1.Snapshot(selections.map { emptyDirectorySnapshot(it) })
        }

        override suspend fun pull(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            request: ReadRequest,
            after: LocalMasterChangeCursorV1,
        ): LocalMasterChangesReplyV1 {
            pullCalls.incrementAndGet()
            PosActionTrace.recordRpc("pos.changes.pull", 2L, ok = !denyNextRead)
            if (denyNextRead) return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            return LocalMasterChangesReplyV1.Unchanged(after, UtcInstant(1_700_000_000_000L))
        }
    }

    private class InMemoryClientReadViews(
        override val owner: LocalClientIdentity,
    ) : LocalClientReadViewStore {
        private var current: StoredClientReadViewBatchV1? = null
        override suspend fun load(): JournalRead<StoredClientReadViewBatchV1?> = JournalRead.Value(current)
        override suspend fun replace(batch: StoredClientReadViewBatchV1?): JournalWrite {
            current = batch
            return JournalWrite.DURABLE
        }
    }

    private class InMemoryIntentJournal(
        override val owner: LocalClientIdentity,
    ) : LocalClientIntentJournal {
        override val requests = kotlinx.coroutines.sync.Mutex()
        override val readViews: LocalClientReadViewStore = InMemoryClientReadViews(owner)
        private val entries = mutableMapOf<OperationId, StoredClientIntentV1>()
        override suspend fun find(operationId: OperationId) = JournalRead.Value(entries[operationId])
        override suspend fun pending() = JournalRead.Value(entries.values.filter { !it.acknowledged })
        override suspend fun stage(entry: StoredClientIntentV1): JournalWrite {
            entries[entry.operationId] = entry
            return JournalWrite.DURABLE
        }
        override suspend fun markDispatched(operationId: OperationId) = JournalWrite.DURABLE
        override suspend fun remember(operationId: OperationId, result: StoredKernelResultV1) = JournalWrite.DURABLE
        override suspend fun acknowledge(operationId: OperationId, result: StoredKernelResultV1) = JournalWrite.DURABLE
        override suspend fun saveActionApproval(operationId: OperationId, approval: StoredActionApprovalV1) = JournalWrite.DURABLE
        override suspend fun documentarySource(documentId: DomainId) = JournalRead.Value(null)
        override suspend fun documentarySources() = JournalRead.Value(emptyList<StoredClientDocumentarySourceV1>())
        override suspend fun prepareDocumentarySource(
            beginOperationId: OperationId,
            begin: com.ukkera.pos.catalog.store.LocalBeginPurchasingDocumentV1,
            chunkOperationIds: List<OperationId>,
            completeOperationId: OperationId,
            complete: com.ukkera.pos.catalog.store.LocalCompletePurchasingDocumentV1,
            originalBytes: ByteArray,
        ): StoredClientDocumentarySourceV1 = error("unused")
        override suspend fun saveDocumentarySource(source: StoredClientDocumentarySourceV1) = JournalWrite.DURABLE
        override suspend fun appendDocumentaryCompletionRetry(source: StoredClientDocumentarySourceV1) = JournalWrite.DURABLE
    }

    private class InMemoryCredentialJournal(
        override val owner: LocalClientDeviceIdentity,
    ) : LocalClientCredentialJournal {
        override val requests = kotlinx.coroutines.sync.Mutex()
        private var state = StoredClientCredentials(owner, Revision(0), emptyList(), emptyList())
        override suspend fun read(): JournalRead<StoredClientCredentials> = JournalRead.Value(state.copySnapshot())
        override suspend fun replace(expectedRevision: Revision, next: StoredClientCredentials): JournalWrite {
            if (state.revision != expectedRevision) return JournalWrite.UNAVAILABLE
            state.destroy()
            state = next.copySnapshot()
            return JournalWrite.DURABLE
        }
    }

    @Test
    fun remoteBusinessSignInReadSwitchPollAndRevocationMeetExactRpcCallCountBudgets(): Unit = runBlocking {
        withTimeout(30_000L) {
            val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
            val actorId = DomainId.random()
            val deviceId = DomainId.random()
            val connectionId = DomainId.random()
            val login = LocalLoginIdentifier("wave7.cashier")

            val endpoint = CountingRemoteBusinessEndpoint(scope, actorId, deviceId, login)
            val deviceIdentity = LocalClientDeviceIdentity(scope, deviceId)
            val clientIdentity = LocalClientIdentity(scope, actorId, deviceId)
            val connection = LocalRemoteBusinessClientConnection(
                endpoint = endpoint,
                connectionId = connectionId,
                identity = deviceIdentity,
                labels = LocalBranchDisplayLabels(scope, "Wave7 Co", "Main Branch"),
                currentLifetime = { true },
            )
            val connections = MutableStateFlow<LocalRemoteBusinessClientConnection?>(connection)
            val credJournal = InMemoryCredentialJournal(deviceIdentity)
            val intentJournal = InMemoryIntentJournal(clientIdentity)
            val intentSource = object : LocalAuthenticatedClientIntentJournalSource {
                override suspend fun current(owner: LocalClientIdentity): LocalClientIntentJournal? =
                    if (owner == clientIdentity) intentJournal else null
                override suspend fun acquireAuthenticated(
                    owner: LocalClientIdentity,
                    credentials: LocalGatewayCredentials,
                ): LocalClientIntentJournal? = if (owner == clientIdentity) intentJournal else null
            }

            val gateway = LocalEndpointBranchGateway.remoteBusiness(connections, credJournal, intentSource)
            try {
                assertTrue(gateway.configured)
                assertTrue(gateway.configuredFlow.value)

                // 1) Sign-In: strictly 1 signIn + 1 post-attachment current (not 2 or 6!),
                //    AND PosActionTrace propagates across ownedWork so both RPCs are recorded!
                val signInMark = TimeSource.Monotonic.markNow()
                val (signInResult, tracedSignInRpcs) = PosActionTrace.trace("SIGN_IN_TEST") { trace ->
                    val res = gateway.signIn(login.value, "Wave7Pass#1234".toCharArray())
                    res to trace.rpcOperations()
                }
                val signInMs = signInMark.elapsedNow().inWholeMilliseconds
                val session = assertIs<SignInResult.Authenticated<com.ukkera.pos.app.BranchUiSession>>(signInResult).session
                assertEquals(1, endpoint.signInCalls.get(), "Sign-In must execute exactly 1 signIn RPC")
                assertEquals(1, endpoint.currentCalls.get(), "REMOTE_BUSINESS Sign-In must execute exactly 1 post-attachment CURRENT RPC")
                assertEquals(
                    listOf("pos.auth.sign-in", "pos.auth.current"),
                    tracedSignInRpcs,
                    "PosActionTrace must propagate through ownedWork and record signIn + post-attachment current",
                )
                assertTrue(signInMs < 500L, "Sign-In exceeded 500ms budget: ${signInMs}ms")

                // 2) Cold tab open (SETUP/Warehouses): 0 extra CURRENT calls + 0 redundant snapshotBatch!
                val setupQuery = LocalWorkflowQuery(LocalWorkflow.SETUP)
                val coldMark = TimeSource.Monotonic.markNow()
                val coldRead = session.workflows.read(setupQuery)
                val coldMs = coldMark.elapsedNow().inWholeMilliseconds
                assertIs<LocalReadResult.Available>(coldRead)
                assertEquals(1, endpoint.currentCalls.get(), "Cold tab open must reuse fresh confirmed view (0 extra CURRENT RPCs)")
                assertEquals(0, endpoint.snapshotBatchCalls.get(), "Cold tab open must consume coherent discovery snapshot with 0 redundant snapshotBatch RPCs")
                assertTrue(endpoint.snapshotCalls.get() >= 1, "Cold tab open should run discovery snapshot")
                assertTrue(coldMs < 500L, "Cold tab open exceeded 500ms budget: ${coldMs}ms")

                // 3) Warm tab re-open: 0 extra CURRENT calls + 1 snapshotBatch (0 extra discovery snapshot calls)!
                val snapBeforeWarm = endpoint.snapshotCalls.get()
                val warmMark = TimeSource.Monotonic.markNow()
                val warmRead = session.workflows.read(setupQuery)
                val warmMs = warmMark.elapsedNow().inWholeMilliseconds
                assertIs<LocalReadResult.Available>(warmRead)
                assertEquals(1, endpoint.currentCalls.get(), "Warm tab switch must fire 0 extra CURRENT RPCs")
                assertEquals(snapBeforeWarm, endpoint.snapshotCalls.get(), "Warm tab switch must fire 0 extra discovery snapshots")
                assertEquals(1, endpoint.snapshotBatchCalls.get(), "Warm tab switch must fire exactly 1 snapshotBatch RPC")
                assertTrue(warmMs < 500L, "Warm tab switch exceeded 500ms budget: ${warmMs}ms")

                // 4) Denial invalidates cached view immediately and triggers fresh Master CURRENT check.
                endpoint.denyNextRead = true
                endpoint.denyCurrent = true
                val deniedRead = session.workflows.read(setupQuery)
                assertIs<LocalReadResult.Unavailable>(deniedRead)
                assertEquals(
                    2,
                    endpoint.currentCalls.get(),
                    "Master denial must invalidate cached view and immediately re-verify CURRENT",
                )
                assertFalse(session.isCurrent(), "Denied session must retire fail-closed immediately")
            } finally {
                gateway.closeAndAwait()
                assertFalse(gateway.configured)
                assertFalse(gateway.configuredFlow.value)
            }
        }
    }
}
