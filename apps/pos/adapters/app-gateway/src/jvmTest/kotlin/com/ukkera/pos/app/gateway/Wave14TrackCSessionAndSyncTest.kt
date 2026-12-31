package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalSessionCheckResult
import com.ukkera.pos.app.LocalSessionLifecycle
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowLiveViews
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.LocalWorkflowReadUpdate
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.catalog.store.LocalConfigurationCodec
import com.ukkera.pos.catalog.store.LocalConfigurationPageV1
import com.ukkera.pos.catalog.store.LocalConfigurationProfile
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
import com.ukkera.pos.database.StoredBytes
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
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json

/**
 * Wave 14 Track C regression tests for:
 * - LT-12: Proactive token rotation with unchanged policy keeps the UI attachment key (no POS-OPS-042 /
 *   POS-OPS-020 interruption), while a genuine policy revision change still retires & replaces the attachment.
 * - LT-05: `freshCachedView` avoids redundant `current()` RPCs within the extended 45s TTL while
 *   invalidating immediately on expiry, proactive refresh due, or denial; selector templates survive
 *   denied/empty tab switches without forcing repeated 3-RPC discovery bursts.
 * - LT-06: Business-level RBAC `AUTHORIZATION_DENIED` does not trigger spurious refresh RPCs or end
 *   an active session, and concurrent silent refreshes coalesce cleanly without duplicate rotation.
 */
class Wave14TrackCSessionAndSyncTest {

    private companion object {
        val pageJson = Json { encodeDefaults = true }
        val fixedUtc = UtcInstant(Instant.fromEpochMilliseconds(1_700_000_000_000L))

        fun wireToken(prefix: String, sessionId: DomainId, fill: Byte): ByteArray {
            val out = ByteArray(52) { fill }
            for (i in 0 until 4) out[i] = prefix[i].code.toByte()
            val hex = sessionId.value.replace("-", "")
            for (i in 0 until 16) {
                out[4 + i] = ((hex[i * 2].digitToInt(16) shl 4) or hex[i * 2 + 1].digitToInt(16)).toByte()
            }
            return out
        }

        fun cloneCredentials(src: StoredClientCredentials): StoredClientCredentials = StoredClientCredentials(
            revision = src.revision,
            attempts = src.attempts.toList(),
            sessions = src.sessions.map { s ->
                StoredClientSessionV1(
                    localId = s.localId,
                    identity = s.identity,
                    login = s.login,
                    binding = s.binding,
                    sessionId = s.sessionId,
                    generation = s.generation,
                    accessExpiresAt = s.accessExpiresAt,
                    workExpiresAt = s.workExpiresAt,
                    phase = s.phase,
                    originalRevoked = s.originalRevoked,
                    access = s.access.useBytes(::OpaqueCredential),
                    refresh = s.refresh.useBytes(::OpaqueCredential),
                )
            },
            enrollments = src.enrollments.toList(),
            administrations = src.administrations.toList(),
            formatVersion = src.formatVersion,
            employeeCreations = src.employeeCreations.toList(),
        )
    }

    private class TrackCFakeEndpoint(
        private val scope: BranchScope,
        private val actorId: DomainId,
        private val deviceId: DomainId,
        private val login: LocalLoginIdentifier,
    ) : LocalMasterClient, LocalMasterChangesClient, LocalMasterChangesBatchClient {
        override val health: StateFlow<LocalMasterEndpointHealth> = MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)
        val signInCalls = AtomicInteger(0)
        val currentCalls = AtomicInteger(0)
        val refreshCalls = AtomicInteger(0)
        val snapshotCalls = AtomicInteger(0)
        val snapshotBatchCalls = AtomicInteger(0)
        val pullCalls = AtomicInteger(0)

        private val bootId = DomainId.random()
        private val authority = AuthorityIdentity(DomainId.random(), deviceId, Revision(1))
        private val journalHash = sha256("wave14-trackc-journal".encodeToByteArray())
        private val generationCounter = AtomicLong(1L)

        var currentSessionId: DomainId = DomainId.random()
        var activePolicy: ActivatedLocalPolicy = ActivatedLocalPolicy(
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
                PermissionGrant(
                    permission = Permission(SecurityAction.WAREHOUSE_CONFIGURE, PermissionVerb.ADMINISTER),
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
        var policyOnNextRefresh: ActivatedLocalPolicy? = null
        var denyCurrent: Boolean = false
        var denyReadPredicate: (ReadRequest) -> Boolean = { false }

        private fun currentView(): LocalSessionView = LocalSessionView(
            actorId = actorId,
            scope = scope,
            deviceId = deviceId,
            sessionId = currentSessionId,
            generation = SessionGeneration(generationCounter.get()),
            login = login,
            policy = activePolicy,
            accessExpiresAt = MonotonicMoment(bootId, 1_800_000L),
            workExpiresAt = MonotonicMoment(bootId, 28_800_000L),
        )

        private fun emptyPageSnapshot(request: ReadRequest): LocalMasterChangesReplyV1.Snapshot {
            val kind = if (request.query == LocalConfigurationProfile.QUERY) {
                LocalConfigurationCodec.decodeQuery(request.payload).kind
            } else {
                LocalConfigurationProfile.WAREHOUSE
            }
            val payloadBytes = pageJson.encodeToString(
                LocalConfigurationPageV1.serializer(),
                LocalConfigurationPageV1(kind = kind, items = emptyList(), nextAfter = null),
            ).encodeToByteArray()
            val payload = StoredBytes(payloadBytes)
            val data = ReadReply.Data(payload, Revision(1), fixedUtc)
            val selectorDigest = sha256((request.query.name + ":" + request.query.version).encodeToByteArray() + request.payload.copyBytes())
            val projectionDigest = sha256(payloadBytes)
            val cursor = LocalMasterChangeCursorV1(
                scope = scope,
                authority = authority,
                branchRevision = Revision(1),
                sequence = JournalSequence(1),
                journalHash = journalHash,
                actorId = actorId,
                deviceId = deviceId,
                sessionId = currentSessionId,
                sessionGeneration = SessionGeneration(generationCounter.get()),
                admissionRevision = Revision(1),
                policyRevision = activePolicy.revision,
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
            val access = OpaqueCredential(wireToken("ULA1", currentSessionId, 7))
            val refresh = OpaqueCredential(wireToken("ULR1", currentSessionId, 9))
            return LocalAuthenticationResult.Authenticated(LocalSessionTokens(currentView(), access, refresh))
        }

        override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult {
            refreshCalls.incrementAndGet()
            policyOnNextRefresh?.let { activePolicy = it; policyOnNextRefresh = null }
            currentSessionId = DomainId.random()
            val nextGen = generationCounter.incrementAndGet()
            val access = OpaqueCredential(wireToken("ULA1", currentSessionId, (7 + nextGen).toByte()))
            val refresh = OpaqueCredential(wireToken("ULR1", currentSessionId, (9 + nextGen).toByte()))
            return LocalAuthenticationResult.Authenticated(LocalSessionTokens(currentView(), access, refresh))
        }

        override suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult {
            currentCalls.incrementAndGet()
            return if (denyCurrent) LocalSessionViewResult.Denied else LocalSessionViewResult.Current(currentView())
        }

        override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult = LocalSignOutResult.Revoked

        override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply =
            MutationReply.Deferred(request.operationId, DeferredReason.UNKNOWN_COMMAND)

        override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity): LookupReply =
            LookupReply.AbsentAtCurrentWriter(identity.operationId)

        override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply =
            emptyPageSnapshot(request).data

        override suspend fun snapshot(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            request: ReadRequest,
            expectedCut: LocalMasterChangeCursorV1?,
        ): LocalMasterChangesReplyV1 {
            snapshotCalls.incrementAndGet()
            if (denyReadPredicate(request)) {
                return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            }
            return emptyPageSnapshot(request)
        }

        override suspend fun snapshotBatch(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            selections: List<ReadRequest>,
        ): LocalMasterChangesBatchReplyV1 {
            snapshotBatchCalls.incrementAndGet()
            if (selections.any(denyReadPredicate)) {
                return LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            }
            return LocalMasterChangesBatchReplyV1.Snapshot(selections.map(::emptyPageSnapshot))
        }

        override suspend fun pull(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            request: ReadRequest,
            after: LocalMasterChangeCursorV1,
        ): LocalMasterChangesReplyV1 {
            pullCalls.incrementAndGet()
            if (denyReadPredicate(request)) {
                return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            }
            return LocalMasterChangesReplyV1.Unchanged(after, fixedUtc)
        }
    }

    private class MemoryReadViews(owner: LocalClientIdentity) : LocalClientReadViewStore(owner) {
        private var current: StoredClientReadViewBatchV1? = null
        override suspend fun load(): JournalRead<StoredClientReadViewBatchV1?> = JournalRead.Value(current)
        override suspend fun replace(batch: StoredClientReadViewBatchV1?): JournalWrite {
            current = batch
            return JournalWrite.DURABLE
        }
        override suspend fun close() = Unit
    }

    private class MemoryIntentJournal(owner: LocalClientIdentity) : LocalClientIntentJournal(owner) {
        override val readViews: LocalClientReadViewStore = MemoryReadViews(owner)
        private val entries = mutableMapOf<OperationId, StoredClientIntentV1>()
        override suspend fun find(operationId: OperationId) = JournalRead.Value(entries[operationId])
        override suspend fun pending() = JournalRead.Value(entries.values.filter { !it.acknowledged })
        override suspend fun stage(intent: StoredClientIntentV1): JournalWrite {
            entries[intent.operationId] = intent
            return JournalWrite.DURABLE
        }
        override suspend fun markDispatched(operationId: OperationId) = JournalWrite.DURABLE
        override suspend fun remember(operationId: OperationId, result: StoredKernelResultV1) = JournalWrite.DURABLE
        override suspend fun acknowledge(operationId: OperationId, result: StoredKernelResultV1) = JournalWrite.DURABLE
        override suspend fun close() = Unit
    }

    private class MemoryCredentialJournal(owner: LocalClientDeviceIdentity) : LocalClientCredentialJournal(owner) {
        private var state = StoredClientCredentials()
        override suspend fun read(): JournalRead<StoredClientCredentials> = JournalRead.Value(cloneCredentials(state))
        override suspend fun replace(expectedRevision: Long, next: StoredClientCredentials): JournalWrite {
            if (state.revision != expectedRevision) return JournalWrite.UNAVAILABLE
            val copied = cloneCredentials(next)
            state.destroy()
            state = copied
            return JournalWrite.DURABLE
        }
        override suspend fun close() { state.destroy() }
    }

    private data class Harness(
        val scope: BranchScope,
        val actorId: DomainId,
        val endpoint: TrackCFakeEndpoint,
        val gateway: LocalEndpointBranchGateway,
        val credJournal: MemoryCredentialJournal,
        val intentJournal: MemoryIntentJournal,
    ) {
        suspend fun close() {
            gateway.closeAndAwait()
            credJournal.close()
            intentJournal.close()
        }
    }

    private fun newHarness(): Harness {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val actorId = DomainId.random()
        val deviceId = DomainId.random()
        val login = LocalLoginIdentifier("trackc.cashier")
        val endpoint = TrackCFakeEndpoint(scope, actorId, deviceId, login)
        val deviceIdentity = LocalClientDeviceIdentity(scope, deviceId)
        val clientIdentity = LocalClientIdentity(scope, actorId, deviceId)
        val connection = LocalRemoteBusinessClientConnection(
            endpoint = endpoint,
            connectionId = DomainId.random(),
            identity = deviceIdentity,
            labels = LocalBranchDisplayLabels(scope, "TrackC Co", "Main Branch"),
            currentLifetime = { true },
        )
        val credJournal = MemoryCredentialJournal(deviceIdentity)
        val intentJournal = MemoryIntentJournal(clientIdentity)
        val intentSource = object : LocalAuthenticatedClientIntentJournalSource {
            override suspend fun current(owner: LocalClientIdentity): LocalClientIntentJournal? =
                if (owner == clientIdentity) intentJournal else null
            override suspend fun acquireAuthenticated(
                owner: LocalClientIdentity,
                credentials: LocalGatewayCredentials,
            ): LocalClientIntentJournal? = if (owner == clientIdentity) intentJournal else null
        }
        val gateway = LocalEndpointBranchGateway.remoteBusiness(
            MutableStateFlow(connection),
            credJournal,
            intentSource,
        )
        return Harness(scope, actorId, endpoint, gateway, credJournal, intentJournal)
    }

    @Test
    fun lt12_proactiveRefreshWithUnchangedPolicyKeepsAttachmentKeyAndContinuesReadsAndPolling(): Unit = runBlocking {
        withTimeout(15_000L) {
            val savedThreshold = LocalEndpointBranchGateway.proactiveRefreshThresholdMillis
            val h = newHarness()
            try {
                val session = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                    h.gateway.signIn("trackc.cashier", "SyntheticPass!99".toCharArray()),
                ).session
                val initialKey = assertNotNull(session.attachmentKey)
                assertEquals(1L, initialKey.generation)

                val setupQuery = LocalWorkflowQuery(LocalWorkflow.SETUP)
                assertIs<LocalReadResult.Available>(session.workflows.read(setupQuery))

                // Proactive rotation with identical policy must rotate durable tokens WITHOUT
                // incrementing attachmentKey (no POS-OPS-042 / POS-OPS-020 interruption).
                LocalEndpointBranchGateway.proactiveRefreshThresholdMillis = 0L
                val checked = assertIs<LocalSessionCheckResult.Current>(session.current())
                assertEquals(1, h.endpoint.refreshCalls.get(), "Proactive refresh must rotate tokens before expiry")
                assertEquals(initialKey, checked.attachmentKey, "Unchanged-policy proactive refresh must keep attachmentKey")
                assertEquals(initialKey, session.attachmentUpdates?.value)
                assertTrue(session.isCurrent())

                // Restore normal threshold so follow-up read/poll uses the rotated session cleanly.
                LocalEndpointBranchGateway.proactiveRefreshThresholdMillis = savedThreshold

                // Background poll on the retained read-view batch must seamlessly re-read under the
                // rotated session generation instead of emitting SESSION_ENDED.
                val liveViews = assertIs<LocalWorkflowLiveViews>(session.workflows)
                val pollUpdate = liveViews.readUpdates(setupQuery).first()
                assertIs<LocalWorkflowReadUpdate.Available>(
                    pollUpdate,
                    "Proactive same-policy token rotation must re-read cleanly without emitting SESSION_ENDED",
                )

                // Subsequent explicit tab read continues cleanly on the same adapter.
                assertIs<LocalReadResult.Available>(session.workflows.read(setupQuery))
                assertTrue(session.isCurrent())
            } finally {
                LocalEndpointBranchGateway.proactiveRefreshThresholdMillis = savedThreshold
                h.close()
            }
        }
    }

    @Test
    fun lt12_proactiveRefreshWithChangedPolicyRevisionStillRotatesAttachmentKey(): Unit = runBlocking {
        withTimeout(15_000L) {
            val savedThreshold = LocalEndpointBranchGateway.proactiveRefreshThresholdMillis
            val h = newHarness()
            try {
                val session = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                    h.gateway.signIn("trackc.cashier", "SyntheticPass!99".toCharArray()),
                ).session
                val initialKey = assertNotNull(session.attachmentKey)
                val oldWorkflows = session.workflows

                // Master bumps policy revision (e.g. withdraws WAREHOUSE_CONFIGURE) during proactive refresh.
                h.endpoint.policyOnNextRefresh = ActivatedLocalPolicy(
                    scope = h.scope,
                    actorId = h.actorId,
                    revision = Revision(2),
                    grants = listOf(
                        PermissionGrant(
                            permission = Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
                            scope = h.scope,
                            effect = GrantEffect.ALLOW,
                            limits = PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
                            ownerAccess = OwnerAccess.OWN_ONLY,
                            namedSubjectId = h.actorId,
                        ),
                    ),
                    sessionPolicy = h.endpoint.activePolicy.sessionPolicy,
                    throttlePolicy = h.endpoint.activePolicy.throttlePolicy,
                    approvalPolicy = h.endpoint.activePolicy.approvalPolicy,
                )
                LocalEndpointBranchGateway.proactiveRefreshThresholdMillis = 0L
                val checked = assertIs<LocalSessionCheckResult.Current>(session.current())
                assertEquals(1, h.endpoint.refreshCalls.get())
                assertNotEquals(initialKey, checked.attachmentKey, "Policy revision change MUST rotate attachmentKey")
                assertEquals(2L, checked.attachmentKey?.generation)
                assertEquals(checked.attachmentKey, session.attachmentUpdates?.value)
                assertTrue(session.isCurrent())

                // Old workflow adapter must be retired and initiate zero further calls.
                LocalEndpointBranchGateway.proactiveRefreshThresholdMillis = savedThreshold
                val callsBefore = h.endpoint.snapshotCalls.get() + h.endpoint.snapshotBatchCalls.get()
                assertIs<LocalReadResult.Unavailable>(oldWorkflows.read(LocalWorkflowQuery(LocalWorkflow.SETUP)))
                assertEquals(callsBefore, h.endpoint.snapshotCalls.get() + h.endpoint.snapshotBatchCalls.get())
            } finally {
                LocalEndpointBranchGateway.proactiveRefreshThresholdMillis = savedThreshold
                h.close()
            }
        }
    }

    @Test
    fun lt05_freshCachedViewExtendsBeyondIdlePollCadenceAndInvalidatesImmediately(): Unit = runBlocking {
        withTimeout(15_000L) {
            val savedTtl = LocalEndpointBranchGateway.cachedViewTtlMillis
            val h = newHarness()
            try {
                assertTrue(
                    LocalEndpointBranchGateway.cachedViewTtlMillis >= 45_000L,
                    "Cached view TTL must exceed the 15s idle BACKGROUND_POLL cadence",
                )
                val session = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                    h.gateway.signIn("trackc.cashier", "SyntheticPass!99".toCharArray()),
                ).session
                assertEquals(1, h.endpoint.currentCalls.get())

                // Multiple reads within TTL reuse the confirmed view with 0 extra current() RPCs.
                val setupQuery = LocalWorkflowQuery(LocalWorkflow.SETUP)
                assertIs<LocalReadResult.Available>(session.workflows.read(setupQuery))
                assertIs<LocalReadResult.Available>(session.workflows.read(setupQuery))
                assertEquals(1, h.endpoint.currentCalls.get(), "Reads within 45s TTL must not fire extra current() RPCs")

                // Setting TTL to 0 forces immediate live re-verification against Master.
                LocalEndpointBranchGateway.cachedViewTtlMillis = 0L
                assertIs<LocalReadResult.Available>(session.workflows.read(setupQuery))
                assertEquals(2, h.endpoint.currentCalls.get(), "Expired TTL must force live Master current() check")

                // Restoring TTL and simulating revocation still invalidates immediately and fails closed.
                LocalEndpointBranchGateway.cachedViewTtlMillis = savedTtl
                h.endpoint.denyReadPredicate = { true }
                h.endpoint.denyCurrent = true
                assertIs<LocalReadResult.Unavailable>(session.workflows.read(setupQuery))
                assertTrue(
                    h.endpoint.currentCalls.get() >= 3,
                    "Master denial must immediately bypass cached view (calls=${h.endpoint.currentCalls.get()})",
                )
                assertFalse(session.isCurrent(), "Revoked session must retire fail-closed immediately")
            } finally {
                LocalEndpointBranchGateway.cachedViewTtlMillis = savedTtl
                h.close()
            }
        }
    }

    @Test
    fun lt06_businessRbacDenialDoesNotTriggerSpuriousRefreshAndPreservesSelectorTemplates(): Unit = runBlocking {
        withTimeout(15_000L) {
            val h = newHarness()
            try {
                val session = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                    h.gateway.signIn("trackc.cashier", "SyntheticPass!99".toCharArray()),
                ).session
                val setupQuery = LocalWorkflowQuery(LocalWorkflow.SETUP)
                // Warm SETUP selector templates on first read.
                assertIs<LocalReadResult.Available>(session.workflows.read(setupQuery))

                // Simulate a business-level RBAC denial on a different tab (CATALOG) while session remains valid.
                h.endpoint.denyReadPredicate = { req ->
                    req.query != LocalConfigurationProfile.QUERY ||
                        LocalConfigurationCodec.decodeQuery(req.payload).kind != LocalConfigurationProfile.WAREHOUSE
                }
                val denied = assertIs<LocalReadResult.Unavailable>(
                    session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CATALOG)),
                )
                assertEquals(LocalServiceProblem.DENIED, denied.problem)
                assertEquals(0, h.endpoint.refreshCalls.get(), "Business-level RBAC denial must never trigger refresh")
                assertTrue(session.isCurrent(), "Valid session must stay active after business RBAC denial")
                assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value)

                // Re-reading the authorized SETUP tab must reuse cached selector templates (snapshotBatch,
                // NOT a fresh cold discovery snapshot burst!).
                val snapshotsBeforeReturn = h.endpoint.snapshotCalls.get()
                val batchesBeforeReturn = h.endpoint.snapshotBatchCalls.get()
                h.endpoint.denyReadPredicate = { false }
                assertIs<LocalReadResult.Available>(session.workflows.read(setupQuery))
                assertEquals(
                    snapshotsBeforeReturn,
                    h.endpoint.snapshotCalls.get(),
                    "Selector templates must survive a prior denied tab read without triggering cold discovery",
                )
                assertEquals(
                    batchesBeforeReturn + 1,
                    h.endpoint.snapshotBatchCalls.get(),
                    "Revisiting tab after denied tab read should use warm snapshotBatch",
                )
            } finally {
                h.close()
            }
        }
    }
}
