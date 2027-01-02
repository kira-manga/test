package com.ukkera.pos.database

import androidx.room3.useWriterConnection
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.rpc.LocalRpcAuthenticationAction
import com.ukkera.pos.rpc.LocalRpcAuthenticationRequest
import com.ukkera.pos.rpc.LocalRpcMasterAuthenticationIngress
import com.ukkera.pos.rpc.LocalRpcMasterSessionIngress
import com.ukkera.pos.rpc.VerifiedBusinessSuccess
import com.ukkera.pos.rpc.authenticationExchangeProcedure
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import dev.p2pkit.core.AppId
import dev.p2pkit.core.ConnectionState
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
import dev.p2pkit.core.PeerIdentity
import dev.p2pkit.rpc.RpcAuthenticationContext
import dev.p2pkit.rpc.RpcAuthorizationContext
import dev.p2pkit.rpc.RpcAuthorizationOperation
import dev.p2pkit.rpc.RpcAuthorizationScope
import dev.p2pkit.rpc.RpcCallContext
import dev.p2pkit.rpc.RpcPhysicalSession
import dev.p2pkit.rpc.RpcReply
import dev.p2pkit.rpc.RpcRequestId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Wave 18 targeted verification suite covering:
 * (a) LocalMasterChangeSignal.commitSequence increments on committed writes & admin ops only.
 * (b) RoomLocalAuthenticationService.authenticateRpcBinding Tier 2A RAM cache hit + invalidation.
 * (c) DurableRoomProfile PRAGMAs (temp_store=MEMORY, desktop cache_size=-16384, wal_autocheckpoint=1000).
 * (d) AtomicMasterRpcBusinessAuthorizer.verifyLanBusinessExecuteDisclosureInTransaction for
 *     LocalMasterRpcRetainedResultSourceAccessProvider handlers.
 * (e) LocalRpcMasterAuthenticationIngress solo-mode guard (isRemoteSignInAllowed = { false } vs { true }).
 * (f) LocalRpcMasterSessionIngress multi-callback authorizeBusiness(Success/Status/Duplicate),
 *     widened 15s changes clock window, Receipt/Cancel eviction, and immediate invalidation on
 *     historyGeneration bump or session revocation.
 */
class Wave18DbRpcCoreTest {

    private class EndpointHarness(
        extraHandlers: List<MasterCommandHandler> = emptyList(),
        extraReadHandlers: List<MasterReadHandler> = emptyList(),
        enableOriginalReadAccess: Boolean = false,
    ) : AutoCloseable {
        val fixture = StoreFixture()
        val actorId = testId(9810)
        val secondActorId = testId(9819)
        val deviceId = TEST_AUTHORITY.deviceId
        val connId = testId(9811)
        val storageRef = ProtectedStorageKeyReference(testId(9812))
        val pepperRef = ProtectedPepperReference(testId(9813))
        val issuerContextId = testId(9814)
        val bootId = testId(9815)
        val protection = TestLocalStorageAead(storageRef, ByteArray(32) { (it + 53).toByte() })
        val envCalls = AtomicInteger(0)
        @Volatile var monoMs: Long = 50_000L
        @Volatile var peerCurrent: Boolean = true
        @Volatile var ceremonyOpen: Boolean = true
        val remotePeerMap = mutableMapOf<DomainId, LocalAuthenticatedPeer>()

        private val pepperKey = SecretKeySpec(ByteArray(32) { (it + 71).toByte() }, "HmacSHA256")
        private val pepper = object : DeviceProtectedPepper {
            override val protectionStatus: KeyProtectionStatus get() = protection.protectionStatus
            override suspend fun hmacSha256(reference: ProtectedPepperReference, message: ByteArray): PepperMacResult {
                if (protectionStatus != KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT) {
                    return PepperMacResult.Unavailable(ProtectedKeyFailure.CONTEXT_NOT_QUALIFIED)
                }
                val mac = Mac.getInstance("HmacSHA256")
                mac.init(pepperKey)
                return PepperMacResult.Authenticated(mac.doFinal(message))
            }
        }

        val deps = LocalMasterSecurityDependencies(
            protection = protection,
            storageKey = storageRef,
            passwords = JvmLocalPasswordHasher(pepper, PasswordHashParameters()),
            pepperReference = pepperRef,
            entropy = LocalAuthenticationEntropy { out -> SecureRandom().nextBytes(out) },
            environment = LocalAuthenticationEnvironment {
                envCalls.incrementAndGet()
                LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, monoMs))
            },
            peers = LocalAuthenticatedPeerSource { id ->
                if (id == connId) {
                    LocalAuthenticatedPeer(connId, TEST_SCOPE, deviceId, "w18-key", "w18-fp") { peerCurrent }
                } else {
                    remotePeerMap[id]?.takeIf { it.isCurrent() }
                }
            },
            maximumConcurrentAuthentication = 256,
            provisioning = LocalProvisioningAuthority { request ->
                if (ceremonyOpen) LocalProvisioningPermit(request) { ceremonyOpen } else null
            },
        )

        val security = LocalMasterSecurity(fixture.database, TEST_SCOPE, deps)
        val store: AtomicMasterStore = AtomicMasterStore(
            database = fixture.database,
            scope = TEST_SCOPE,
            authority = TEST_AUTHORITY,
            handlers = listOf(fixture.handler) + extraHandlers,
            authorizationSource = security.authorization,
            runtimeVerifier = fixture.runtime,
            clock = MasterClock { fixture.clockValue },
            readHandlers = extraReadHandlers,
            approvalSource = security.transactionApprovals,
        )
        val approvals = security.createApprovalService(store.approvalCommandPreparation())
        val endpoint = LocalMasterEndpoint(
            store = store,
            principals = security.principalFactory,
            authentication = security.authentication,
            credentials = security.credentials,
            approvals = approvals,
            retirement = LocalMasterRetirement { },
            watchdogDispatcher = Dispatchers.IO,
            dispatcher = Dispatchers.Default,
            workers = 2,
            maximumQueuedRequests = 64,
            maximumRequestMillis = 30_000L,
            administration = security.administration,
            originalReadAccess = if (enableOriginalReadAccess) security.originalReadAccess else null,
        )

        suspend fun seedAndSignIn(grants: List<PermissionGrant> = defaultGrants()): LocalSessionTokens {
            fixture.seed()
            val admission = LocalDeviceAdmission(
                TEST_SCOPE, deviceId, Revision(0), true, "w18-key", "w18-fp", setOf("pos.local"),
            )
            assertIs<LocalCredentialAdministrationResult.Applied>(
                endpoint.admitDevice(DomainId.random(), admission),
            )
            val policy = ActivatedLocalPolicy(
                scope = TEST_SCOPE,
                actorId = actorId,
                revision = Revision(0),
                grants = grants,
                sessionPolicy = LocalSessionPolicy(4),
                throttlePolicy = ThrottlePolicy(),
            )
            val tokenPolicy = LocalTokenPolicy(accessLifetimeMillis = 3_600_000L, workLifetimeMillis = 7_200_000L)
            assertIs<LocalCredentialAdministrationResult.Applied>(
                endpoint.provisionAccount(
                    DomainId.random(),
                    LocalAccountProvisioning(actorId, LocalLoginIdentifier("w18.cashier"), policy, tokenPolicy, setOf(deviceId)),
                    "w18-pass-2026".toCharArray(),
                ),
            )
            ceremonyOpen = false
            return assertIs<LocalAuthenticationResult.Authenticated>(
                endpoint.signIn(connId, LocalLoginIdentifier("w18.cashier"), "w18-pass-2026".toCharArray()),
            ).tokens
        }

        fun defaultGrants(): List<PermissionGrant> = listOf(
            allowLocal(SecurityAction.INVENTORY_ADJUST),
            allowLocal(SecurityAction.ORDER_READ),
            allowLocal(SecurityAction.ORDER_CREATE),
            allowLocal(SecurityAction.OPERATION_RESULT_RECOVERY),
            PermissionGrant(
                Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER),
                TEST_SCOPE,
                GrantEffect.ALLOW,
            ),
        )

        fun creds(tokens: LocalSessionTokens, connectionId: DomainId = connId): LocalGatewayCredentials =
            LocalGatewayCredentials(connectionId, tokens.access.useBytes(::OpaqueCredential))

        override fun close() {
            endpoint.stopAccepting()
            runBlocking { endpoint.awaitQuiescence() }
            fixture.close()
        }
    }

    @Test
    fun localMasterChangeSignalIncrementsOnCommittedWritesAndAdminOpsOnly(): Unit = runBlocking {
        EndpointHarness().use { h ->
            val signal: LocalMasterChangeSignal = h.endpoint
            assertEquals(0L, signal.commitSequence.value, "Initial commitSequence must be 0")

            // admitDevice + provisionAccount + signIn are 3 committed state mutations -> commitSequence == 3.
            val tokens = h.seedAndSignIn()
            try {
                assertEquals(3L, signal.commitSequence.value, "admitDevice + provisionAccount + signIn must bump commitSequence three times")

                // Read-only operations (current, lookup) MUST NOT bump commitSequence.
                val cRead = h.creds(tokens)
                try {
                    assertIs<LocalSessionViewResult.Current>(h.endpoint.current(cRead))
                    val missingReq = h.fixture.request(number = 999, input = CounterInput(id = testId(500), delta = 1))
                    assertIs<LookupReply.AbsentAtCurrentWriter>(
                        h.endpoint.lookup(cRead, h.fixture.identity(missingReq, h.actorId)),
                    )
                } finally { cRead.bearer.destroy() }
                assertEquals(3L, signal.commitSequence.value, "Read-only calls must not bump commitSequence")

                // Committed mutation bumps commitSequence.
                val req1 = h.fixture.request(number = 1, input = CounterInput(id = testId(500), delta = 1))
                val cWrite1 = h.creds(tokens)
                val reply1 = try {
                    assertIs<MutationReply.Recorded>(h.endpoint.execute(cWrite1, req1))
                } finally { cWrite1.bearer.destroy() }
                assertTrue(reply1.committed)
                assertFalse(reply1.replayed)
                assertEquals(4L, signal.commitSequence.value, "Committed execute must bump commitSequence")

                // Replaying the exact same mutation MUST NOT bump commitSequence.
                val cReplay = h.creds(tokens)
                val replay1 = try {
                    assertIs<MutationReply.Recorded>(h.endpoint.execute(cReplay, req1))
                } finally { cReplay.bearer.destroy() }
                assertTrue(replay1.replayed)
                assertEquals(4L, signal.commitSequence.value, "Replayed execute must not bump commitSequence")

                // Recorded rejection (committed == false, replayed == false) persists operation/journal
                // and advances branch_authority.revision, so it MUST bump commitSequence.
                val reqReject = h.fixture.request(
                    number = 2,
                    input = CounterInput(id = testId(500), delta = 1, reject = true),
                )
                val cReject = h.creds(tokens)
                val rejected = try {
                    assertIs<MutationReply.Recorded>(h.endpoint.execute(cReject, reqReject))
                } finally { cReject.bearer.destroy() }
                assertFalse(rejected.committed)
                assertFalse(rejected.replayed)
                assertEquals(5L, signal.commitSequence.value, "Recorded rejection advancing branch_authority.revision must bump commitSequence")

                // Replaying the recorded rejection MUST NOT bump commitSequence.
                val cRejectReplay = h.creds(tokens)
                val rejectedReplay = try {
                    assertIs<MutationReply.Recorded>(h.endpoint.execute(cRejectReplay, reqReject))
                } finally { cRejectReplay.bearer.destroy() }
                assertTrue(rejectedReplay.replayed)
                assertEquals(5L, signal.commitSequence.value, "Replayed rejection must not bump commitSequence")

                // Denied admin operation (ceremony closed) MUST NOT bump commitSequence.
                val nextPolicy = ActivatedLocalPolicy(
                    scope = TEST_SCOPE,
                    actorId = h.actorId,
                    revision = Revision(1),
                    grants = h.defaultGrants(),
                    sessionPolicy = LocalSessionPolicy(4),
                    throttlePolicy = ThrottlePolicy(),
                )
                assertEquals(
                    LocalCredentialAdministrationResult.Denied,
                    h.endpoint.activatePolicy(DomainId.random(), nextPolicy),
                )
                assertEquals(5L, signal.commitSequence.value, "Denied admin op must not bump commitSequence")

                // Applied admin operation (activatePolicy) bumps commitSequence.
                h.ceremonyOpen = true
                assertIs<LocalCredentialAdministrationResult.Applied>(
                    h.endpoint.activatePolicy(DomainId.random(), nextPolicy),
                )
                h.ceremonyOpen = false
                assertEquals(6L, signal.commitSequence.value, "Applied activatePolicy must bump commitSequence")

                // Explicit notifyCommittedChange() (e.g., company-catalog publication) bumps commitSequence.
                h.endpoint.notifyCommittedChange()
                assertEquals(7L, signal.commitSequence.value, "notifyCommittedChange must bump commitSequence")
            } finally {
                tokens.destroy()
            }
        }
    }

    @Test
    fun authenticateRpcBindingHitsRamCacheAndInvalidatesOnWriteAndRevocation(): Unit = runBlocking {
        EndpointHarness().use { h ->
            val tokens = h.seedAndSignIn()
            try {
                val opensBeforeCold = h.protection.openCalls
                val c1 = h.creds(tokens)
                val first = try {
                    assertIs<RoomRpcBindingResult.Authenticated>(h.endpoint.authenticateRpcBinding(c1))
                } finally { c1.bearer.destroy() }
                assertEquals(h.actorId, first.identity.principal.actorId)
                assertTrue(assertNotNull(first.identity.remainingMillis()) > 0L)
                assertTrue(h.protection.openCalls > opensBeforeCold, "Cold miss must decrypt from protected store")

                // Subsequent authenticateRpcBinding calls hit Tier 2A RAM cache with 0 AEAD opens.
                val opensAfterWarm = h.protection.openCalls
                repeat(3) {
                    val c = h.creds(tokens)
                    try {
                        val hit = assertIs<RoomRpcBindingResult.Authenticated>(h.endpoint.authenticateRpcBinding(c))
                        assertEquals(h.actorId, hit.identity.principal.actorId)
                        assertTrue(assertNotNull(hit.identity.remainingMillis()) > 0L)
                    } finally { c.bearer.destroy() }
                }
                assertEquals(
                    opensAfterWarm,
                    h.protection.openCalls,
                    "Warm authenticateRpcBinding calls must hit RAM cache with 0 AEAD opens",
                )

                // A writer transaction invalidates the RAM cache and forces a fresh protected read.
                h.fixture.database.withDirectWriterSeqlock { }
                val cAfterWrite = h.creds(tokens)
                try {
                    assertIs<RoomRpcBindingResult.Authenticated>(h.endpoint.authenticateRpcBinding(cAfterWrite))
                } finally { cAfterWrite.bearer.destroy() }
                assertTrue(
                    h.protection.openCalls > opensAfterWarm,
                    "Writer generation bump must invalidate authenticateRpcBinding RAM cache",
                )

                // Unqualified protection immediately fails closed with 0 monotonic clock calls.
                h.protection.status = KeyProtectionStatus.UNQUALIFIED_CONTEXT
                val clockBefore = h.envCalls.get()
                val cUnqualified = h.creds(tokens)
                try {
                    assertEquals(RoomRpcBindingResult.Unavailable, h.endpoint.authenticateRpcBinding(cUnqualified))
                } finally { cUnqualified.bearer.destroy() }
                assertEquals(clockBefore, h.envCalls.get(), "Unqualified protection must fail closed with 0 clock calls")
                h.protection.status = KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT

                // Logout immediately revokes the session and denies authenticateRpcBinding.
                val cLogout = h.creds(tokens)
                try {
                    assertEquals(LocalSignOutResult.Revoked, h.endpoint.logout(cLogout))
                } finally { cLogout.bearer.destroy() }
                val cRevoked = h.creds(tokens)
                try {
                    assertEquals(RoomRpcBindingResult.Denied, h.endpoint.authenticateRpcBinding(cRevoked))
                } finally { cRevoked.bearer.destroy() }
            } finally {
                tokens.destroy()
            }
        }
    }

    @Test
    fun durableRoomProfileAppliesMemoryTempStoreDesktopCacheSizeAndWalAutocheckpoint(): Unit = runBlocking {
        val f = StoreFixture()
        try {
            f.seed()
            f.database.useWriterConnection { conn ->
                val journalMode = conn.usePrepared("PRAGMA main.journal_mode") { check(it.step()); it.getText(0).lowercase() }
                val synchronous = conn.usePrepared("PRAGMA main.synchronous") { check(it.step()); it.getLong(0) }
                val foreignKeys = conn.usePrepared("PRAGMA foreign_keys") { check(it.step()); it.getLong(0) }
                val tempStore = conn.usePrepared("PRAGMA temp_store") { check(it.step()); it.getLong(0) }
                val cacheSize = conn.usePrepared("PRAGMA cache_size") { check(it.step()); it.getLong(0) }
                val walAutoCheckpoint = conn.usePrepared("PRAGMA wal_autocheckpoint") { check(it.step()); it.getLong(0) }
                assertEquals("wal", journalMode)
                assertEquals(2L, synchronous)
                assertEquals(1L, foreignKeys)
                assertEquals(2L, tempStore, "PRAGMA temp_store must be MEMORY (2)")
                assertEquals(-16384L, cacheSize, "Desktop JVM writer PRAGMA cache_size must be -16384 (16 MiB)")
                assertEquals(1000L, walAutoCheckpoint, "PRAGMA wal_autocheckpoint must be 1000")
            }
        } finally {
            f.close()
        }
    }

    private class SyntheticSourceDisclosureHandler(
        override val key: CommandKey = CommandKey("sales.document-reprint.write", 1),
        private val disclosureAction: SecurityAction = SecurityAction.ORDER_READ,
    ) : MasterCommandHandler, LocalMasterRpcRetainedResultSourceAccessProvider {
        override val writableKinds: Set<String> = setOf("counter")
        override val claimNamespaces: Set<String> = emptySet()
        override fun normalize(input: StoredBytes): StoredBytes = input
        override fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
            profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS

        override suspend fun rpcRetainedResultRequirements(
            profile: LocalMasterRpcWorkflowProfile,
            normalized: StoredBytes,
            view: CommandReadView,
            context: CommandContext,
        ): List<AuthorizationRequirement>? {
            if (profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS) return null
            return listOf(
                AuthorizationRequirement(
                    Permission(disclosureAction, PermissionVerb.PERFORM),
                    context.scope,
                    ActionBinding(context.originalActorId, Revision(0), context.semanticDigest, context.operationId, "floor.source.read"),
                    LimitUse.NotApplicable,
                    OwnerConstraint.OwnerPrivate(context.originalActorId),
                ),
            )
        }

        override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
            val req = AuthorizationRequirement(
                Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM),
                context.scope,
                ActionBinding(context.originalActorId, Revision(0), context.semanticDigest, context.operationId, "floor.op"),
                LimitUse.NotApplicable,
            )
            return object : PreparedMutation() {
                override val requirement: AuthorizationRequirement = req
                override val affectedResources = setOf(
                    com.ukkera.pos.recovery.RecoveryResourceKey(
                        com.ukkera.pos.recovery.RecoveryResourceKind.AUTHORIZATION,
                        context.originalActorId,
                    ),
                )
                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                    ProposedOutcome.Apply(StoredBytes("ok".encodeToByteArray()), emptyList(), emptyList(), emptyList())
            }
        }
    }

    @Test
    fun verifyLanBusinessExecuteDisclosureInTransactionSupportsSourceAccessProvider(): Unit = runBlocking {
        val handler = SyntheticSourceDisclosureHandler()
        EndpointHarness(extraHandlers = listOf(handler)).use { h ->
            val tokens = h.seedAndSignIn()
            try {
                val payload = StoredBytes("seat-guests".encodeToByteArray())
                val opId = OperationId.random()
                val req = MutationRequest(opId, handler.key, payload)
                val c = h.creds(tokens)
                val principal = assertNotNull(h.security.principalFactory.authenticateLocal(c))
                c.bearer.destroy()
                val digest = semanticDigest(TEST_SCOPE, principal.actorId, handler.key, payload)

                val physicalLatch = PhysicalRecordingServiceLatch()
                val masterClock = MasterClock { h.fixture.clockValue }
                val authorizer = AtomicMasterRpcBusinessAuthorizer(
                    store = h.store,
                    database = h.fixture.database,
                    dao = h.fixture.database.facts(),
                    scope = TEST_SCOPE,
                    authority = TEST_AUTHORITY,
                    handlers = mapOf(handler.key to handler),
                    readHandlers = emptyMap(),
                    authorizationSource = h.security.authorization,
                    runtimeVerifier = h.fixture.runtime,
                    clock = masterClock,
                    physicalService = physicalLatch,
                    changefeed = AtomicMasterChangefeedReader(
                        h.store, h.fixture.database, h.fixture.database.facts(), TEST_SCOPE, TEST_AUTHORITY,
                        emptyMap(), h.security.authorization, h.fixture.runtime, masterClock, physicalLatch,
                    ),
                )

                val snapshot = AuthorizationSnapshot(
                    subjectId = principal.actorId,
                    kind = PrincipalKind.LOCAL_EMPLOYEE,
                    scope = TEST_SCOPE,
                    authenticationId = principal.sessionId,
                    generation = principal.sessionGeneration,
                    deviceId = principal.deviceId,
                    admissionRevision = principal.admissionRevision,
                    policyRevision = Revision(0),
                    accountEnabled = true,
                    sessionActive = true,
                    deviceAdmitted = true,
                    authenticationPurpose = AuthenticationPurpose.INTERACTIVE,
                    grants = listOf(
                        allowLocal(SecurityAction.ORDER_CREATE),
                        allowLocal(SecurityAction.ORDER_READ),
                        allowLocal(SecurityAction.OPERATION_RESULT_RECOVERY),
                    ),
                )
                val provider = CurrentAuthorizationProvider { actor -> snapshot.takeIf { actor.subjectId == principal.actorId } }
                val policy = AuthorizationPolicy(provider)

                // Pre-write source requirements verified -> returns true when committed and authorized.
                val preWriteReqs = handler.rpcRetainedResultRequirements(
                    LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                    payload,
                    object : CommandReadView {
                        override val scope = TEST_SCOPE
                        override suspend fun aggregate(key: AggregateKey): StoredAggregate? = null
                        override suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> = emptyMap()
                        override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage = AggregateKeyPage(emptyList(), null)
                        override suspend fun claim(key: ClaimKey): DomainId? = null
                        override suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> = emptyMap()
                        override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? = null
                    },
                    CommandContext(TEST_SCOPE, principal.actorId, opId, handler.key, digest),
                )
                assertNotNull(preWriteReqs)
                assertTrue(
                    authorizer.verifyLanBusinessExecuteDisclosureInTransaction(
                        principal = principal,
                        provider = provider,
                        policy = policy,
                        request = req,
                        handler = handler,
                        normalized = payload,
                        digest = digest,
                        committed = true,
                        replayed = false,
                        preWriteSourceRequirements = preWriteReqs,
                    ),
                    "Authorized LocalMasterRpcRetainedResultSourceAccessProvider must verify disclosure in-transaction",
                )

                // Missing disclosure grant -> returns false (conservative fallback without rollback).
                val noReadSnapshot = AuthorizationSnapshot(
                    subjectId = snapshot.subjectId,
                    kind = snapshot.kind,
                    scope = snapshot.scope,
                    authenticationId = snapshot.authenticationId,
                    generation = snapshot.generation,
                    deviceId = snapshot.deviceId,
                    admissionRevision = snapshot.admissionRevision,
                    policyRevision = snapshot.policyRevision,
                    accountEnabled = snapshot.accountEnabled,
                    sessionActive = snapshot.sessionActive,
                    deviceAdmitted = snapshot.deviceAdmitted,
                    authenticationPurpose = snapshot.authenticationPurpose,
                    grants = listOf(
                        allowLocal(SecurityAction.ORDER_CREATE),
                        allowLocal(SecurityAction.OPERATION_RESULT_RECOVERY),
                    ),
                )
                val noReadProvider = CurrentAuthorizationProvider { noReadSnapshot }
                assertFalse(
                    authorizer.verifyLanBusinessExecuteDisclosureInTransaction(
                        principal = principal,
                        provider = noReadProvider,
                        policy = AuthorizationPolicy(noReadProvider),
                        request = req,
                        handler = handler,
                        normalized = payload,
                        digest = digest,
                        committed = true,
                        replayed = false,
                        preWriteSourceRequirements = preWriteReqs,
                    ),
                    "Missing disclosure grant must return false",
                )

                // Rejected (committed == false) or missing preWriteSourceRequirements -> returns false.
                assertFalse(
                    authorizer.verifyLanBusinessExecuteDisclosureInTransaction(
                        principal = principal,
                        provider = provider,
                        policy = policy,
                        request = req,
                        handler = handler,
                        normalized = payload,
                        digest = digest,
                        committed = false,
                        replayed = false,
                        preWriteSourceRequirements = preWriteReqs,
                    ),
                )
                assertFalse(
                    authorizer.verifyLanBusinessExecuteDisclosureInTransaction(
                        principal = principal,
                        provider = provider,
                        policy = policy,
                        request = req,
                        handler = handler,
                        normalized = payload,
                        digest = digest,
                        committed = true,
                        replayed = false,
                        preWriteSourceRequirements = null,
                    ),
                )
            } finally {
                tokens.destroy()
            }
        }
    }

    private object SyntheticSdk {
        private val longType: Class<*> = java.lang.Long.TYPE
        private val intType: Class<*> = java.lang.Integer.TYPE
        private val suspendFn1: Class<*> = Class.forName("kotlin.jvm.functions.Function1")

        fun physicalSession(peer: PeerIdentity): Pair<MutableStateFlow<ConnectionState>, RpcPhysicalSession> {
            val state = MutableStateFlow<ConnectionState>(ConnectionState.Connected)
            val close: suspend () -> Unit = { state.value = ConnectionState.Closed }
            val ctor = RpcPhysicalSession::class.java.getConstructor(
                PeerIdentity::class.java, longType, StateFlow::class.java, suspendFn1,
            )
            return state to ctor.newInstance(peer, 1L, state, close)
        }

        fun authentication(physical: RpcPhysicalSession): RpcAuthenticationContext =
            RpcAuthenticationContext::class.java.getConstructor(
                PeerIdentity::class.java, RpcPhysicalSession::class.java,
            ).newInstance(physical.peer, physical)

        fun authorization(
            physical: RpcPhysicalSession,
            scope: RpcAuthorizationScope,
            procedure: String,
            operation: RpcAuthorizationOperation,
            version: Int = 1,
        ): RpcAuthorizationContext {
            val reqId = RpcRequestId::class.java.getConstructor(String::class.java)
                .newInstance("req-${DomainId.random().value}")
            return RpcAuthorizationContext::class.java.getConstructor(
                PeerIdentity::class.java, RpcRequestId::class.java, String::class.java, intType,
                String::class.java, RpcAuthorizationScope::class.java, RpcAuthorizationOperation::class.java,
                RpcPhysicalSession::class.java, RpcPhysicalSession::class.java,
            ).newInstance(
                physical.peer, reqId, procedure, version, "w18-host", scope, operation, physical, physical,
            )
        }

        fun callContext(
            physical: RpcPhysicalSession,
            scope: RpcAuthorizationScope,
        ): RpcCallContext {
            val reqId = RpcRequestId::class.java.getConstructor(String::class.java)
                .newInstance("call-${DomainId.random().value}")
            return RpcCallContext::class.java.getConstructor(
                PeerIdentity::class.java,
                RpcRequestId::class.java,
                longType,
                String::class.java,
                java.lang.Long::class.java,
                RpcAuthorizationScope::class.java,
                RpcPhysicalSession::class.java,
            ).newInstance(physical.peer, reqId, 1_000L, "w18-host", null, scope, physical)
        }
    }

    @Test
    fun soloModeGuardDeniesRemoteLoginAndAllowsWhenEnabled(): Unit = runBlocking {
        EndpointHarness().use { h ->
            val tokens = h.seedAndSignIn()
            val parentJob = SupervisorJob()
            val cleanupScope = CoroutineScope(parentJob + Dispatchers.Default)
            val remoteDeviceId = testId(9870)
            val peerFp = PeerFingerprint("p2f1-" + "d".repeat(51) + "a")
            val peerId = PeerId("p2id2-" + "d".repeat(51) + "a")
            val peerIdentity = PeerIdentity(peerId, peerFp)
            val compProfile = LocalTrainingSdkProfileV1(LocalTrainingCompositionSlot.TRAINING_1)
            val appId = compProfile.appId(TEST_SCOPE)

            val remoteKeyId = testId(9873)
            val remotePublicPoint = ByteArray(65) { index -> if (index == 0) 4.toByte() else (index + 17).toByte() }
            val remoteAdmission = LocalDeviceAdmission(
                TEST_SCOPE,
                remoteDeviceId,
                Revision(0),
                true,
                remoteKeyId.value,
                sha256(remotePublicPoint).value,
                setOf("pos.local"),
            )
            h.ceremonyOpen = true
            assertIs<LocalCredentialAdministrationResult.Applied>(
                h.endpoint.admitDevice(DomainId.random(), remoteAdmission),
            )
            // Update account to also allow remoteDeviceId.
            val accountPolicy = ActivatedLocalPolicy(
                scope = TEST_SCOPE,
                actorId = h.secondActorId,
                revision = Revision(0),
                grants = h.defaultGrants(),
                sessionPolicy = LocalSessionPolicy(4),
                throttlePolicy = ThrottlePolicy(),
            )
            assertIs<LocalCredentialAdministrationResult.Applied>(
                h.endpoint.provisionAccount(
                    DomainId.random(),
                    LocalAccountProvisioning(
                        h.secondActorId,
                        LocalLoginIdentifier("w18.remote"),
                        accountPolicy,
                        LocalTokenPolicy(3_600_000L, 7_200_000L),
                        setOf(h.deviceId, remoteDeviceId),
                    ),
                    "w18-remote-pass".toCharArray(),
                ),
            )
            h.ceremonyOpen = false

            val runtimeOwner = object : LocalMasterRpcRuntimeOwner {
                override val database: MasterRoomDatabase = h.fixture.database
                override val operational: Boolean = true
                override val originalScope: BranchScope = TEST_SCOPE
                override val originalAuthority = TEST_AUTHORITY
                override val compositionProfile = compProfile
                override val currentAdmissionGeneration: Long = 1L
                override val currentHistoryGeneration: Long = 1L
            }
            val localPeer = LocalAuthenticatedPeer(h.connId, TEST_SCOPE, h.deviceId, "w18-key", "w18-fp") { true }
            val fence = LocalMasterRpcSessionFence()
            val registry = LocalMasterRpcPeerRegistry(
                owner = runtimeOwner,
                localPeer = localPeer,
                entropy = h.deps.entropy,
                environment = h.deps.environment,
                sessionFence = fence,
            )
            val sdkId = LocalDevicePairingSdkIdentityV2.captureDesktop(
                originalAcquisitionId = testId(9871),
                originalPreparationId = testId(9872),
                target = LocalDevicePairingTargetDescriptor.capture(remoteAdmission, remoteKeyId, remotePublicPoint),
                installedApplication = SelfOwnedLinuxUiIdentityV2("w18.test.remote", 1000),
                appId = appId,
                peerId = peerId,
                fingerprint = peerFp,
                pairingQr = "p2pkit:v2:p2a1-" + "a".repeat(52) + ":" + peerFp.value,
            )
            val association = LocalMasterRpcPeerAssociation(
                admission = remoteAdmission,
                sdkIdentity = sdkId,
                ownerRef = runtimeOwner,
                currentCheck = { true },
                belongsCheck = { it === runtimeOwner },
            )
            val trust = LocalMasterRpcTrust(object : LocalMasterRpcTrustController {
                override suspend fun readCurrent(exactAppId: AppId, expected: Set<PeerFingerprint>?): Set<PeerFingerprint> =
                    setOf(peerFp)
                override suspend fun readPeerAssociation(exactAppId: AppId, peer: PeerIdentity): LocalMasterRpcPeerAssociation? =
                    association.takeIf { peer == peerIdentity }
            })
            val lifetime = object : LocalMasterRpcPeerRegistrationLifetime {
                override val cleanupScope: CoroutineScope = cleanupScope
                override fun isCurrent(): Boolean = parentJob.isActive
            }
            // Bridge registered peer into LocalAuthenticatedPeerSource so endpoint.signIn recognizes it.
            val registration = registry.bind(lifetime, trust, appId, h.endpoint, h.security.principalFactory)
            val (_, physical) = SyntheticSdk.physicalSession(peerIdentity)
            val registered = assertNotNull(registration.register(physical))
            h.remotePeerMap[registered.nativePeer.connectionId] = registered.nativePeer

            var soloAllowed = false
            val authIngress = LocalRpcMasterAuthenticationIngress(
                registration = registration,
                cleanupScope = cleanupScope,
                parent = parentJob,
                ownsRegistration = false,
                startOwnCleanupJob = false,
                isRemoteSignInAllowed = { soloAllowed },
            )
            try {
                // Invoke authenticate + handler via internal reflective helper on the ingress.
                val authMethod = LocalRpcMasterAuthenticationIngress::class.java.getDeclaredMethod(
                    "authenticate",
                    Int::class.javaPrimitiveType,
                    RpcAuthenticationContext::class.java,
                    LocalRpcAuthenticationRequest::class.java,
                    kotlin.coroutines.Continuation::class.java,
                ).apply { isAccessible = true }
                val exchangeMethod = LocalRpcMasterAuthenticationIngress::class.java.getDeclaredMethod(
                    "exchange",
                    Int::class.javaPrimitiveType,
                    RpcCallContext::class.java,
                    LocalRpcAuthenticationRequest::class.java,
                    kotlin.coroutines.Continuation::class.java,
                ).apply { isAccessible = true }

                suspend fun runLogin(exchangeId: String, expectScopeAuthenticated: Boolean): LocalAuthenticationResult {
                    val reqForAuth = LocalRpcAuthenticationRequest(
                        exchangeId = exchangeId,
                        action = LocalRpcAuthenticationAction.LOGIN,
                        login = "w18.remote",
                        password = "w18-remote-pass".toCharArray(),
                        explicitDeviceMove = false,
                    )
                    val scope = kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn<RpcAuthorizationScope?> { cont ->
                        authMethod.invoke(authIngress, authenticationExchangeProcedure.version, SyntheticSdk.authentication(physical), reqForAuth, cont)
                    }
                    if (scope == null) {
                        assertFalse(expectScopeAuthenticated, "Device exchange scope must authenticate when solo mode is off")
                        return LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED)
                    }
                    val reqForHandler = LocalRpcAuthenticationRequest(
                        exchangeId = exchangeId,
                        action = LocalRpcAuthenticationAction.LOGIN,
                        login = "w18.remote",
                        password = "w18-remote-pass".toCharArray(),
                        explicitDeviceMove = false,
                    )
                    @Suppress("UNCHECKED_CAST")
                    val reply = kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn<RpcReply<com.ukkera.pos.rpc.LocalRpcAuthenticationResponse, *>> { cont ->
                        exchangeMethod.invoke(authIngress, authenticationExchangeProcedure.version, SyntheticSdk.callContext(physical, scope), reqForHandler, cont)
                    }
                    val success = assertIs<RpcReply.Success<com.ukkera.pos.rpc.LocalRpcAuthenticationResponse>>(reply)
                    return success.value.authenticationResult()
                }

                // 1. Solo mode (isRemoteSignInAllowed = false): remote LOGIN immediately denied.
                soloAllowed = false
                val denied = runLogin(DomainId.random().value, expectScopeAuthenticated = false)
                assertEquals(
                    LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED),
                    denied,
                    "Solo mode must deny remote LOGIN immediately",
                )

                // 2. Collaborative mode (isRemoteSignInAllowed = true): remote LOGIN succeeds.
                soloAllowed = true
                val allowed = runLogin(DomainId.random().value, expectScopeAuthenticated = true)
                val authenticated = assertIs<LocalAuthenticationResult.Authenticated>(
                    allowed,
                    "Remote LOGIN must succeed when isRemoteSignInAllowed returns true",
                )
                authenticated.tokens.destroy()
            } finally {
                authIngress.closeOwned()
                parentJob.cancel()
                cleanupScope.cancel()
                tokens.destroy()
            }
        }
    }

    @Test
    fun lanBusinessIngressWidenedClockWindowMultiCallbackSuccessAndGenerationInvalidation(): Unit = runBlocking {
        EndpointHarness(enableOriginalReadAccess = true).use { h ->
            val tokens = h.seedAndSignIn()
            val parentJob = SupervisorJob()
            val cleanupScope = CoroutineScope(parentJob + Dispatchers.Default)
            val remoteDeviceId = testId(9880)
            val peerFp = PeerFingerprint("p2f1-" + "e".repeat(51) + "a")
            val peerId = PeerId("p2id2-" + "e".repeat(51) + "a")
            val peerIdentity = PeerIdentity(peerId, peerFp)
            val compProfile = LocalTrainingSdkProfileV1(LocalTrainingCompositionSlot.TRAINING_1)
            val appId = compProfile.appId(TEST_SCOPE)
            val historyGen = AtomicLong(10L)

            val remoteKeyId = testId(9883)
            val remotePublicPoint = ByteArray(65) { index -> if (index == 0) 4.toByte() else (index + 29).toByte() }
            val remoteAdmission = LocalDeviceAdmission(
                TEST_SCOPE,
                remoteDeviceId,
                Revision(0),
                true,
                remoteKeyId.value,
                sha256(remotePublicPoint).value,
                setOf("pos.local"),
            )
            h.ceremonyOpen = true
            assertIs<LocalCredentialAdministrationResult.Applied>(
                h.endpoint.admitDevice(DomainId.random(), remoteAdmission),
            )
            val lanPolicy = ActivatedLocalPolicy(
                scope = TEST_SCOPE,
                actorId = h.secondActorId,
                revision = Revision(0),
                grants = h.defaultGrants(),
                sessionPolicy = LocalSessionPolicy(4),
                throttlePolicy = ThrottlePolicy(),
            )
            assertIs<LocalCredentialAdministrationResult.Applied>(
                h.endpoint.provisionAccount(
                    DomainId.random(),
                    LocalAccountProvisioning(
                        h.secondActorId,
                        LocalLoginIdentifier("w18.lan"),
                        lanPolicy,
                        LocalTokenPolicy(3_600_000L, 7_200_000L),
                        setOf(h.deviceId, remoteDeviceId),
                    ),
                    "w18-lan-pass".toCharArray(),
                ),
            )
            h.ceremonyOpen = false

            val runtimeOwner = object : LocalMasterRpcRuntimeOwner {
                override val database: MasterRoomDatabase = h.fixture.database
                override val operational: Boolean = true
                override val originalScope: BranchScope = TEST_SCOPE
                override val originalAuthority = TEST_AUTHORITY
                override val compositionProfile = compProfile
                override val currentAdmissionGeneration: Long = 1L
                override val currentHistoryGeneration: Long get() = historyGen.get()
            }
            val localPeer = LocalAuthenticatedPeer(h.connId, TEST_SCOPE, h.deviceId, "w18-key", "w18-fp") { true }
            val fence = LocalMasterRpcSessionFence()
            val registry = LocalMasterRpcPeerRegistry(
                owner = runtimeOwner,
                localPeer = localPeer,
                entropy = h.deps.entropy,
                environment = h.deps.environment,
                sessionFence = fence,
            )
            val sdkId = LocalDevicePairingSdkIdentityV2.captureDesktop(
                originalAcquisitionId = testId(9881),
                originalPreparationId = testId(9882),
                target = LocalDevicePairingTargetDescriptor.capture(remoteAdmission, remoteKeyId, remotePublicPoint),
                installedApplication = SelfOwnedLinuxUiIdentityV2("w18.test.lan", 1000),
                appId = appId,
                peerId = peerId,
                fingerprint = peerFp,
                pairingQr = "p2pkit:v2:p2a1-" + "a".repeat(52) + ":" + peerFp.value,
            )
            val association = LocalMasterRpcPeerAssociation(
                admission = remoteAdmission,
                sdkIdentity = sdkId,
                ownerRef = runtimeOwner,
                currentCheck = { true },
                belongsCheck = { it === runtimeOwner },
            )
            val trust = LocalMasterRpcTrust(object : LocalMasterRpcTrustController {
                override suspend fun readCurrent(exactAppId: AppId, expected: Set<PeerFingerprint>?): Set<PeerFingerprint> =
                    setOf(peerFp)
                override suspend fun readPeerAssociation(exactAppId: AppId, peer: PeerIdentity): LocalMasterRpcPeerAssociation? =
                    association.takeIf { peer == peerIdentity }
            })
            val lifetime = object : LocalMasterRpcPeerRegistrationLifetime {
                override val cleanupScope: CoroutineScope = cleanupScope
                override fun isCurrent(): Boolean = parentJob.isActive
            }

            // Harness endpoint has originalReadAccess enabled so supportsFenceBackedOriginalReads() == true.
            val registration = registry.bind(lifetime, trust, appId, h.endpoint, h.security.principalFactory)
            val (_, physical) = SyntheticSdk.physicalSession(peerIdentity)
            val registered = assertNotNull(registration.register(physical))
            h.remotePeerMap[registered.nativePeer.connectionId] = registered.nativePeer

            val lanTokens = assertIs<LocalAuthenticationResult.Authenticated>(
                h.endpoint.signIn(
                    registered.nativePeer.connectionId,
                    LocalLoginIdentifier("w18.lan"),
                    "w18-lan-pass".toCharArray(),
                ),
            ).tokens
            val ingress = LocalRpcMasterSessionIngress(
                registration = registration,
                cleanupScope = cleanupScope,
                parent = parentJob,
                ownsRegistration = false,
            )
            try {
                val lanCreds = h.creds(lanTokens, registered.nativePeer.connectionId)
                val lookupId = OperationIdentity(
                    TEST_SCOPE.branchId,
                    OperationId.random(),
                    h.secondActorId,
                    1,
                    sha256("w18-lookup".encodeToByteArray()).value,
                )
                val lookupAccess = LocalMasterRpcBusinessAccess.Lookup(lookupId, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
                val lookupReq = LocalMasterRpcLookupRequestV1.capture(lanCreds, lookupId)
                val lookupScope = assertNotNull(
                    ingress.authenticateBusiness(SyntheticSdk.authentication(physical), lookupReq, lookupAccess),
                    "LAN_BUSINESS lookup authenticateBusiness must succeed",
                )
                lanCreds.bearer.destroy()

                // Locate the retained session entry and seed a verifiedBusinessSuccess cut as businessReply does.
                val registryField = LocalRpcMasterSessionIngress::class.java.getDeclaredField("sessionRegistry").apply {
                    isAccessible = true
                }
                val sessionRegistry = registryField.get(ingress) as com.ukkera.pos.rpc.LocalRpcSessionRegistry
                val entry = assertNotNull(sessionRegistry.findFirst { it.scope.session === lookupScope.session })
                val procName = ingress.procedureName(lookupAccess)
                val t0 = assertNotNull(registration.observeMonotonicMoment())
                entry.verifiedBusinessSuccesses.put(
                    lookupScope.resource,
                    VerifiedBusinessSuccess(
                        procedure = procName,
                        resource = lookupScope.resource,
                        historyGeneration = historyGen.get(),
                        observedAt = t0,
                    ),
                )

                // Advance clock by +5_000 ms (within widened 15_000 ms window, past old 1_000 ms window!).
                h.monoMs += 5_000L
                val opensBefore = h.protection.openCalls

                // Multi-callback: Success #1 (retention), Success #2 (wire send), Status, Duplicate
                // MUST ALL succeed on fast path with 0 AEAD/Room opens!
                for (op in listOf(
                    RpcAuthorizationOperation.Success,
                    RpcAuthorizationOperation.Success,
                    RpcAuthorizationOperation.Status,
                    RpcAuthorizationOperation.Duplicate,
                )) {
                    assertTrue(
                        ingress.authorizeBusiness(SyntheticSdk.authorization(physical, lookupScope, procName, op)),
                        "LAN_BUSINESS authorizeBusiness($op) must succeed within widened 15s window",
                    )
                }
                assertEquals(
                    opensBefore,
                    h.protection.openCalls,
                    "Multi-callback Success/Status/Duplicate must reuse verified cut with 0 extra Room/AEAD reads",
                )

                // Bumping historyGeneration immediately invalidates and evicts the cached verified cut!
                historyGen.incrementAndGet()
                assertTrue(
                    ingress.authorizeBusiness(
                        SyntheticSdk.authorization(physical, lookupScope, procName, RpcAuthorizationOperation.Success),
                    ),
                    "After historyGeneration bump, authorizeBusiness must cleanly fall back to full Room auth",
                )
                assertEquals(
                    null,
                    entry.verifiedBusinessSuccesses.get(lookupScope.resource),
                    "historyGeneration mismatch must evict stale VerifiedBusinessSuccess entry",
                )

                // Re-populate and verify Receipt evicts the entry.
                entry.verifiedBusinessSuccesses.put(
                    lookupScope.resource,
                    VerifiedBusinessSuccess(procName, lookupScope.resource, historyGen.get(), registration.observeMonotonicMoment()),
                )
                assertTrue(
                    ingress.authorizeBusiness(
                        SyntheticSdk.authorization(physical, lookupScope, procName, RpcAuthorizationOperation.Receipt),
                    ),
                )
                assertEquals(
                    null,
                    entry.verifiedBusinessSuccesses.get(lookupScope.resource),
                    "Receipt must evict verifiedBusinessSuccesses entry",
                )

                // Revoking the SDK application session immediately denies authorizeBusiness even with a cached cut.
                entry.verifiedBusinessSuccesses.put(
                    lookupScope.resource,
                    VerifiedBusinessSuccess(procName, lookupScope.resource, historyGen.get(), registration.observeMonotonicMoment()),
                )
                registration.revokeApplicationSession(lookupScope.session)
                assertFalse(
                    ingress.authorizeBusiness(
                        SyntheticSdk.authorization(physical, lookupScope, procName, RpcAuthorizationOperation.Success),
                    ),
                    "Revoked session must immediately fail closed",
                )
            } finally {
                ingress.closeOwned()
                lanTokens.destroy()
                parentJob.cancel()
                cleanupScope.cancel()
                tokens.destroy()
            }
        }
    }
}
