package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.setup.*
import com.ukkera.pos.app.gateway.setup.ipc.*
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.setup.*
import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.store.LocalSalesAction
import com.ukkera.pos.sales.store.LocalSalesResultCodec
import com.ukkera.pos.sales.store.LocalSalesResultV1
import com.ukkera.pos.sales.store.LocalSalesRevision
import com.ukkera.pos.sales.store.LocalSalesStoreProfile
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.*
import kotlin.time.Instant
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Wave 18 Gateway, Contracts, Solo Mode, Soft-Reconnect (P0-1), Non-Cancelling Reconcile (P0-2),
 * Drawer/Safe Provisioning (P0-3), Cohost Lookup Skip (P1.1), and Desktop IPC Test Suite.
 */
class Wave18GatewayAndSoloModeTest {

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private class InMemoryCredentialJournal(owner: LocalClientDeviceIdentity) : LocalClientCredentialJournal(owner) {
        private val lock = Mutex()
        private var current = StoredClientCredentials()

        override suspend fun read(): JournalRead<StoredClientCredentials> = lock.withLock {
            JournalRead.Value(cloneCredentials(current))
        }

        override suspend fun replace(expectedRevision: Long, next: StoredClientCredentials): JournalWrite = lock.withLock {
            if (current.revision != expectedRevision) return@withLock JournalWrite.IDENTITY_CONFLICT
            val copied = cloneCredentials(next)
            current.destroy()
            current = copied
            JournalWrite.DURABLE
        }

        override suspend fun close() = lock.withLock {
            current.destroy()
        }

        private fun cloneCredentials(src: StoredClientCredentials): StoredClientCredentials = StoredClientCredentials(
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

    private class InMemoryIntentJournal(owner: LocalClientIdentity) : LocalClientIntentJournal(owner) {
        private val lock = Mutex()
        private val entries = LinkedHashMap<OperationId, StoredClientIntentV1>()

        override suspend fun find(operationId: OperationId): JournalRead<StoredClientIntentV1?> = lock.withLock {
            JournalRead.Value(entries[operationId])
        }

        override suspend fun pending(): JournalRead<List<StoredClientIntentV1>> = lock.withLock {
            JournalRead.Value(entries.values.filter { !it.acknowledged })
        }

        override suspend fun stage(entry: StoredClientIntentV1): JournalWrite = lock.withLock {
            if (entry.operationId in entries) return@withLock JournalWrite.IDENTITY_CONFLICT
            entries[entry.operationId] = entry
            JournalWrite.DURABLE
        }

        override suspend fun markDispatched(operationId: OperationId): JournalWrite = lock.withLock {
            val cur = entries[operationId] ?: return@withLock JournalWrite.UNAVAILABLE
            entries[operationId] = cur.copy(phase = LocalPendingPhase.DISPATCH_UNRESOLVED.name)
            JournalWrite.DURABLE
        }

        override suspend fun remember(operationId: OperationId, result: StoredKernelResultV1): JournalWrite = lock.withLock {
            val cur = entries[operationId] ?: return@withLock JournalWrite.UNAVAILABLE
            entries[operationId] = cur.copy(phase = LocalPendingPhase.RECORDED_UNACKNOWLEDGED.name, recorded = result)
            JournalWrite.DURABLE
        }

        override suspend fun acknowledge(operationId: OperationId, result: StoredKernelResultV1): JournalWrite = lock.withLock {
            val cur = entries[operationId] ?: return@withLock JournalWrite.UNAVAILABLE
            entries[operationId] = cur.copy(
                phase = LocalPendingPhase.RECORDED_UNACKNOWLEDGED.name,
                recorded = result,
                acknowledged = true,
            )
            JournalWrite.DURABLE
        }

        override suspend fun close() = Unit
    }

    private companion object {
        fun wireToken(prefix: String, sessionId: DomainId, fill: Byte): ByteArray {
            val out = ByteArray(52) { fill }
            for (i in 0 until 4) out[i] = prefix[i].code.toByte()
            val hex = sessionId.value.replace("-", "")
            for (i in 0 until 16) {
                out[4 + i] = ((hex[i * 2].digitToInt(16) shl 4) or hex[i * 2 + 1].digitToInt(16)).toByte()
            }
            return out
        }
    }

    private class FakeAuthService(
        val scope: BranchScope,
        val actorId: DomainId,
        val deviceId: DomainId,
        val login: LocalLoginIdentifier,
    ) : LocalAuthenticationService {
        val sessionId = DomainId.random()
        private val bootId = DomainId.random()
        var currentBehavior: () -> LocalSessionViewResult = { LocalSessionViewResult.Current(sessionView) }

        val policy = ActivatedLocalPolicy(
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

        val sessionView = LocalSessionView(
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

        override suspend fun signIn(
            connectionId: DomainId,
            login: LocalLoginIdentifier,
            password: CharArray,
            explicitDeviceMove: Boolean,
        ): LocalAuthenticationResult {
            password.fill('\u0000')
            return LocalAuthenticationResult.Authenticated(
                LocalSessionTokens(
                    sessionView,
                    OpaqueCredential(wireToken("ULA1", sessionId, 3)),
                    OpaqueCredential(wireToken("ULR1", sessionId, 5)),
                ),
            )
        }

        override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult =
            LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED)

        override suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult =
            currentBehavior()

        override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult =
            LocalSignOutResult.Revoked
    }

    // -------------------------------------------------------------------------
    // 1. P0-1: Synchronous Soft-Reconnect Grace + Fail-Closed Invariants
    // -------------------------------------------------------------------------

    @Test
    fun p0_1_synchronousSoftReconnectGraceSurvivesSocketDropBeforeMonitorFlipsAndRebinds(): Unit = runBlocking {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val actorId = DomainId.random()
        val deviceId = DomainId.random()
        val login = LocalLoginIdentifier("cashier.w18")
        val auth = FakeAuthService(scope, actorId, deviceId, login)
        val deviceIdentity = LocalClientDeviceIdentity(scope, deviceId)
        val labels = LocalBranchDisplayLabels(scope, "Co W18", "Branch W18")
        val stableBinding = LocalClientAuthenticationBinding.RemoteOriginalAttachment(DomainId.random())

        val conn1Alive = AtomicBoolean(true)
        val conn1 = localPairedClientConnection(
            authentication = auth,
            connectionId = DomainId.random(),
            identity = deviceIdentity,
            labels = labels,
            profile = null,
        ) { conn1Alive.get() } as LocalAuthenticationOnlyConnection

        val connectionsFlow = MutableStateFlow<LocalAuthenticationClientConnection?>(conn1)
        val reconnectingFlow = MutableStateFlow(false)
        val dropDetected = AtomicInteger(0)
        val gateway = LocalEndpointBranchGateway.authenticationOnlyRebindable(
            connections = connectionsFlow,
            credentials = InMemoryCredentialJournal(deviceIdentity),
            reconnecting = reconnectingFlow,
            stableRemoteBinding = stableBinding,
            onTransportDropDetected = { dropDetected.incrementAndGet() },
        )
        try {
            val session = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                gateway.signIn("cashier.w18", "Secret#18".toCharArray()),
            ).session
            val genBefore = assertNotNull(session.attachmentKey).generation

            // Socket drops SUDDENLY before SetupLanAttachmentCoordinator's 1s monitor flips reconnectingFlow!
            conn1Alive.set(false)
            assertFalse(reconnectingFlow.value, "Monitor has not ticked yet")

            // Immediate check during drop must synchronously enter grace and return RETRY_LATER (ZERO offline grant!)
            val duringDrop = assertIs<LocalSessionCheckResult.Unavailable>(session.current())
            assertEquals(LocalServiceProblem.RETRY_LATER, duringDrop.problem)
            assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value, "Session must survive transient drop in grace")
            assertTrue(gateway.isInReconnectGrace(), "Gateway must have synchronously stamped reconnect grace")
            withTimeout(2_000L) {
                while (dropDetected.get() == 0) delay(10L)
            }
            assertEquals(1, dropDetected.get(), "onTransportDropDetected must fire immediately to wake fast reconnect")

            // Rebind onto a fresh live connection to the exact same pinned Master
            val conn2 = localPairedClientConnection(
                authentication = auth,
                connectionId = DomainId.random(),
                identity = deviceIdentity,
                labels = labels,
                profile = null,
            ) { true } as LocalAuthenticationOnlyConnection
            gateway.rebindRemoteConnection(
                newConnection = conn2,
                onPublishLive = { connectionsFlow.value = conn2 },
                onComplete = { reconnectingFlow.value = false },
            )

            assertFalse(gateway.isInReconnectGrace(), "Grace must clear after rebind")
            val afterRebind = assertIs<LocalSessionCheckResult.Current>(session.current())
            assertTrue(
                assertNotNull(afterRebind.attachmentKey).generation > genBefore,
                "Attachment generation must advance after rebind",
            )
            assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value)
        } finally {
            gateway.closeAndAwait()
        }
    }

    @Test
    fun p0_1_deniedAndAbortedAndExpiredGraceStillFailClosedImmediately(): Unit = runBlocking {
        val originalGrace = LocalEndpointBranchGateway.transportReconnectGraceMillis
        try {
            val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
            val actorId = DomainId.random()
            val deviceId = DomainId.random()
            val login = LocalLoginIdentifier("cashier.fc")
            val deviceIdentity = LocalClientDeviceIdentity(scope, deviceId)
            val labels = LocalBranchDisplayLabels(scope, "Co FC", "Branch FC")

            // (A) Master Denied -> REAUTHENTICATION_REQUIRED immediately (never enters grace!)
            run {
                val auth = FakeAuthService(scope, actorId, deviceId, login)
                val conn = localPairedClientConnection(auth, DomainId.random(), deviceIdentity, labels, null) { true }
                val gw = LocalEndpointBranchGateway.authenticationOnlyRebindable(
                    connections = MutableStateFlow(conn),
                    credentials = InMemoryCredentialJournal(deviceIdentity),
                    reconnecting = MutableStateFlow(false),
                    stableRemoteBinding = LocalClientAuthenticationBinding.RemoteOriginalAttachment(DomainId.random()),
                )
                try {
                    val session = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                        gw.signIn("cashier.fc", "Secret#18".toCharArray()),
                    ).session
                    auth.currentBehavior = { LocalSessionViewResult.Denied }
                    val check = assertIs<LocalSessionCheckResult.Unavailable>(session.current())
                    assertEquals(LocalServiceProblem.SESSION_ENDED, check.problem)
                    assertEquals(LocalSessionLifecycle.REAUTHENTICATION_REQUIRED, session.lifecycle?.value)
                    assertFalse(gw.isInReconnectGrace())
                } finally {
                    gw.closeAndAwait()
                }
            }

            // (B) abortTransportReconnectGrace() -> ends session immediately on drop
            run {
                val auth = FakeAuthService(scope, actorId, deviceId, login)
                val alive = AtomicBoolean(true)
                val conn = localPairedClientConnection(auth, DomainId.random(), deviceIdentity, labels, null) { alive.get() }
                val gw = LocalEndpointBranchGateway.authenticationOnlyRebindable(
                    connections = MutableStateFlow(conn),
                    credentials = InMemoryCredentialJournal(deviceIdentity),
                    reconnecting = MutableStateFlow(false),
                    stableRemoteBinding = LocalClientAuthenticationBinding.RemoteOriginalAttachment(DomainId.random()),
                )
                try {
                    val session = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                        gw.signIn("cashier.fc", "Secret#18".toCharArray()),
                    ).session
                    gw.abortTransportReconnectGrace()
                    alive.set(false)
                    val check = assertIs<LocalSessionCheckResult.Unavailable>(session.current())
                    assertEquals(LocalServiceProblem.UNAVAILABLE, check.problem)
                    assertEquals(LocalSessionLifecycle.AUTHORITY_UNAVAILABLE, session.lifecycle?.value)
                } finally {
                    gw.closeAndAwait()
                }
            }

            // (C) Grace window expiry -> ends session with AUTHORITY_UNAVAILABLE
            run {
                LocalEndpointBranchGateway.transportReconnectGraceMillis = 120L
                val auth = FakeAuthService(scope, actorId, deviceId, login)
                val alive = AtomicBoolean(true)
                val conn = localPairedClientConnection(auth, DomainId.random(), deviceIdentity, labels, null) { alive.get() }
                val gw = LocalEndpointBranchGateway.authenticationOnlyRebindable(
                    connections = MutableStateFlow(conn),
                    credentials = InMemoryCredentialJournal(deviceIdentity),
                    reconnecting = MutableStateFlow(false),
                    stableRemoteBinding = LocalClientAuthenticationBinding.RemoteOriginalAttachment(DomainId.random()),
                )
                try {
                    val session = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                        gw.signIn("cashier.fc", "Secret#18".toCharArray()),
                    ).session
                    alive.set(false)
                    assertEquals(
                        LocalServiceProblem.RETRY_LATER,
                        assertIs<LocalSessionCheckResult.Unavailable>(session.current()).problem,
                    )
                    delay(180L)
                    val expired = assertIs<LocalSessionCheckResult.Unavailable>(session.current())
                    assertEquals(LocalServiceProblem.UNAVAILABLE, expired.problem)
                    assertEquals(LocalSessionLifecycle.AUTHORITY_UNAVAILABLE, session.lifecycle?.value)
                } finally {
                    gw.closeAndAwait()
                }
            }
        } finally {
            LocalEndpointBranchGateway.transportReconnectGraceMillis = originalGrace
        }
    }

    // -------------------------------------------------------------------------
    // 2. P0-2: NonCancellable Stage-Submit-Ack Never Strands Staged Ops
    // -------------------------------------------------------------------------

    @Test
    fun p0_2_cancellingCallerAfterStageStillCompletesSubmitAndAckCleanly(): Unit = runBlocking {
        val actorId = DomainId.random()
        val submitEntered = CompletableDeferred<Unit>()
        val releaseSubmit = CompletableDeferred<Unit>()
        val submittedOps = mutableListOf<OperationId>()
        val ackedOps = mutableListOf<OperationId>()

        val workflows = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = LocalReadResult.Available(
                LocalWorkflowPage(
                    workflow = LocalWorkflow.CASH,
                    records = emptyList(),
                    forms = listOf(LocalActionForm(LocalAction.CUSTODIAN_CONFIGURE, 1, LocalText("Cust", "عهدة"), emptyList())),
                ),
            )
            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult =
                LocalStageResult.Staged(LocalPendingOperation(intent.operationId, intent.action, LocalText("s", "س")))
            override suspend fun submit(operationId: OperationId): LocalOperationResult {
                submitEntered.complete(Unit)
                releaseSubmit.await()
                submittedOps += operationId
                return LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("ok", "تم"))
            }
            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("ok", "تم"))
            override suspend fun pending(cursor: String?): LocalPendingResult = LocalPendingResult.Available(emptyList())
            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                ackedOps += operationId
                return LocalAcknowledgementResult.Acknowledged(operationId)
            }
        }

        val job = launch(Dispatchers.Default) {
            ensureCashCustodianConfigured(workflows, actorId, ensureDefaultDrawer = false, isFreshStore = true)
        }
        submitEntered.await()
        job.cancel()
        delay(40L)
        releaseSubmit.complete(Unit)
        job.join()

        assertEquals(1, submittedOps.size, "Already-staged CUSTODIAN_CONFIGURE must still finish submit under NonCancellable")
        assertEquals(submittedOps, ackedOps, "Already-staged operation must also be acknowledged so zero pending op strands")
    }

    // -------------------------------------------------------------------------
    // 3. P0-3 + R4 §2.3: Pending ACK Drain + Safe Provisioning + Cohost Lookup Skip
    // -------------------------------------------------------------------------

    @Test
    fun p0_3_drainsUnacknowledgedOpRetriesTransientAndProvisionsDrawerAndSafe(): Unit = runBlocking {
        val actorId = DomainId.random()
        val stalePendingId = OperationId.random()
        var staleAcked = false
        var drawerStageAttempts = 0
        var custodianConfigured = false
        var drawerConfigured = false
        var safeConfigured = false
        val stagedActions = linkedMapOf<OperationId, LocalAction>()
        val ackedOps = mutableSetOf<OperationId>()

        val workflows = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
                if (query.search == "safes") {
                    val safeRecords = if (safeConfigured) {
                        listOf(LocalRecord(LocalRecordReference(LocalRecordKind.SAFE, DomainId.random(), Revision(1)), LocalText("Main Safe", "Main Safe")))
                    } else emptyList()
                    return LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.CASH, safeRecords, emptyList()))
                }
                val records = buildList {
                    if (custodianConfigured) {
                        add(LocalRecord(LocalRecordReference(LocalRecordKind.CUSTODIAN, actorId, Revision(1)), LocalText("Cust", "عهدة")))
                    }
                    if (drawerConfigured) {
                        add(LocalRecord(LocalRecordReference(LocalRecordKind.DRAWER, DomainId.random(), Revision(1)), LocalText("Main Counter", "Main Counter")))
                    }
                }
                val forms = listOf(
                    LocalActionForm(LocalAction.CUSTODIAN_CONFIGURE, 1, LocalText("Cust", "عهدة"), emptyList()),
                    LocalActionForm(LocalAction.DRAWER_CONFIGURE, 1, LocalText("Drawer", "درج"), emptyList()),
                    LocalActionForm(LocalAction.SAFE_CONFIGURE, 1, LocalText("Safe", "خزنة"), emptyList()),
                )
                return LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.CASH, records, forms))
            }

            override suspend fun pending(cursor: String?): LocalPendingResult = LocalPendingResult.Available(
                if (!staleAcked) {
                    listOf(
                        LocalPendingOperation(
                            operationId = stalePendingId,
                            action = LocalAction.CUSTODIAN_CONFIGURE,
                            label = LocalText("Stale", "معلق"),
                            summary = emptyList(),
                            phase = LocalPendingPhase.RECORDED_UNACKNOWLEDGED,
                            submitAllowed = false,
                            recordedDecision = LocalRecordedDecision.APPLIED,
                        ),
                    )
                } else emptyList(),
            )

            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                if (!staleAcked) return LocalStageResult.NotStaged(LocalServiceProblem.RETRY_LATER)
                if (intent.action == LocalAction.DRAWER_CONFIGURE && drawerStageAttempts++ == 0) {
                    return LocalStageResult.NotStaged(LocalServiceProblem.RETRY_LATER)
                }
                stagedActions[intent.operationId] = intent.action
                return LocalStageResult.Staged(LocalPendingOperation(intent.operationId, intent.action, LocalText("s", "س")))
            }

            override suspend fun submit(operationId: OperationId): LocalOperationResult {
                when (stagedActions.getValue(operationId)) {
                    LocalAction.CUSTODIAN_CONFIGURE -> custodianConfigured = true
                    LocalAction.DRAWER_CONFIGURE -> drawerConfigured = true
                    LocalAction.SAFE_CONFIGURE -> safeConfigured = true
                    else -> error("Unexpected action")
                }
                return LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("ok", "تم"))
            }

            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("ok", "تم"))

            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                if (operationId == stalePendingId) staleAcked = true
                ackedOps += operationId
                return LocalAcknowledgementResult.Acknowledged(operationId)
            }
        }

        val outcome = ensureCashCustodianConfigured(
            workflows = workflows,
            actorId = actorId,
            ensureDefaultDrawer = true,
            defaultDrawerLabel = "Main Counter",
            isFreshStore = false,
            ensureDefaultSafe = true,
            defaultSafeLabel = "Main Safe",
        )

        assertTrue(staleAcked, "Stale RECORDED_UNACKNOWLEDGED pending op must be drained before staging")
        assertEquals(CashCustodianProvisionStatus.CONFIGURED, outcome.custodianStatus)
        assertEquals(CashCustodianProvisionStatus.CONFIGURED, outcome.drawerStatus)
        assertEquals(CashCustodianProvisionStatus.CONFIGURED, outcome.safeStatus)
        assertTrue(outcome.custodianReady && outcome.drawerReady && outcome.safeReady)
        assertEquals("Main Counter", outcome.verifiedDrawerLabel)
        assertEquals(4, ackedOps.size, "Must ack stale pending + custodian + drawer + safe")
    }

    @Test
    fun p1_1_cohostFullBusinessSkipsPreExecuteAndPostSubmitLookup(): Unit = runBlocking {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val actorId = DomainId.random()
        val deviceId = DomainId.random()
        val sessionId = DomainId.random()
        val bootId = DomainId.random()
        val login = LocalLoginIdentifier("owner.w18")
        val policy = ActivatedLocalPolicy(
            scope = scope,
            actorId = actorId,
            revision = Revision(1),
            grants = listOf(
                PermissionGrant(
                    permission = Permission(SecurityAction.CASH_CONFIGURE, PermissionVerb.PERFORM),
                    scope = scope,
                    effect = GrantEffect.ALLOW,
                    limits = PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
                    ownerAccess = OwnerAccess.ANY_OWNER,
                    namedSubjectId = actorId,
                ),
            ),
            sessionPolicy = LocalSessionPolicy(1),
            throttlePolicy = ThrottlePolicy(),
            approvalPolicy = null,
        )
        val view = LocalSessionView(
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
        val lookupCalls = AtomicInteger(0)
        val executeCalls = AtomicInteger(0)
        val fixedNow = UtcInstant(Instant.fromEpochMilliseconds(1_700_000_000_000L))
        val endpoint = object : LocalMasterClient {
            override val health: StateFlow<LocalMasterEndpointHealth> = MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)
            override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply {
                executeCalls.incrementAndGet()
                val body = LocalSalesResultCodec.encode(
                    LocalSalesResultV1.Applied(
                        action = LocalSalesAction.CUSTODIAN_CONFIGURED,
                        documentId = actorId,
                        revisions = listOf(LocalSalesRevision("custodian", actorId, Revision(1))),
                    ),
                )
                return MutationReply.Recorded(
                    operationId = request.operationId,
                    originalActorId = actorId,
                    committed = true,
                    code = "APPLIED",
                    result = body,
                    authorityEpoch = Revision(1),
                    sequence = JournalSequence(1),
                    recordedAt = fixedNow,
                    replayed = false,
                )
            }
            override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity): LookupReply {
                lookupCalls.incrementAndGet()
                return LookupReply.AbsentAtCurrentWriter(identity.operationId)
            }
            override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply =
                ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
            override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray, explicitDeviceMove: Boolean) =
                LocalAuthenticationResult.Unavailable
            override suspend fun refresh(credentials: LocalGatewayCredentials) = LocalAuthenticationResult.Unavailable
            override suspend fun current(credentials: LocalGatewayCredentials) = LocalSessionViewResult.Current(view)
            override suspend fun logout(credentials: LocalGatewayCredentials) = LocalSignOutResult.Revoked
        }
        val journal = InMemoryIntentJournal(LocalClientIdentity(scope, actorId, deviceId))
        val installed = LocalWorkflowInstallation(
            commands = setOf(LocalSalesStoreProfile.CASH_COMMAND),
            reads = emptySet(),
        )
        val gateway = LocalEndpointWorkflowGateway(
            endpoint = endpoint,
            journal = journal,
            credentials = LocalWorkflowCredentialSource {
                LocalWorkflowCredentialLease(
                    LocalGatewayCredentials(DomainId.random(), OpaqueCredential(wireToken("ULA1", sessionId, 1))),
                ) { true }
            },
            installed = installed,
        )

        val opId = OperationId.random()
        val intent = LocalCommandIntent(
            operationId = opId,
            action = LocalAction.CUSTODIAN_CONFIGURE,
            formVersion = 1,
            reference = null,
            values = listOf(LocalScalarInput(LocalField.CUSTODIAN_ID, LocalScalarValue.Identifier(actorId))),
        )
        assertIs<LocalStageResult.Staged>(gateway.stage(intent))
        val recorded = assertIs<LocalOperationResult.Recorded>(gateway.submit(opId))
        assertEquals(LocalRecordedDecision.APPLIED, recorded.decision)
        assertIs<LocalAcknowledgementResult.Acknowledged>(gateway.acknowledgeRecorded(opId))
        assertEquals(1, executeCalls.get(), "Must execute exactly once")
        assertEquals(0, lookupCalls.get(), "Cohost FULL_BUSINESS must skip redundant pre-execute and post-submit lookup")
    }

    // -------------------------------------------------------------------------
    // 4. LocalMasterHeadCustodyCodec 9-line Legacy vs 11-line Round-Trip
    // -------------------------------------------------------------------------

    @Test
    fun custodyCodecParsesLegacy9LineAsTeamCompletedAndRoundTrips11Line(): Unit {
        val secret = "TestSecret_Wave18_0123456789ABCD".toCharArray()
        try {
            // Legacy 9-line raw UTF-8 payload (iOS v1)
            val legacyRaw = listOf(
                LocalMasterHeadCustodyCodec.FORMAT_V1,
                "head.legacy",
                secret.concatToString(),
                "Old Shop",
                LocalBusinessType.CAFE.name,
                "SAR",
                "15",
                "owner.old",
                "Owner Old",
            ).joinToString("\n", postfix = "\n").encodeToByteArray()
            val decodedLegacyRaw = assertNotNull(
                LocalMasterHeadCustodyCodec.decodeRawUtf8SecretPayload(legacyRaw, LocalMasterHeadCustodyCodec.FORMAT_V1),
            )
            try {
                assertEquals("Old Shop", decodedLegacyRaw.profile.branchName)
                assertEquals(LocalBranchOperatingMode.TEAM, decodedLegacyRaw.profile.operatingMode)
                assertTrue(decodedLegacyRaw.profile.ownerOnboardingCompleted)
            } finally {
                decodedLegacyRaw.clear()
            }

            // New 11-line Base64 payload (JVM/Android v2)
            val soloProfile = LocalMasterQuickBranchProfile(
                branchName = "Solo Bakery",
                businessType = LocalBusinessType.CAFE,
                currencyCode = "EGP",
                taxRatePercent = "14",
                ownerLogin = "owner.solo",
                ownerDisplayName = "Solo Owner",
                operatingMode = LocalBranchOperatingMode.SOLO,
                ownerOnboardingCompleted = false,
            )
            val encoded11 = LocalMasterHeadCustodyCodec.encodeBase64SecretPayload(
                headLogin = "head.solo",
                headSecret = secret,
                profile = soloProfile,
                formatHeader = LocalMasterHeadCustodyCodec.FORMAT_V2,
            )
            val lines = LocalMasterHeadCustodyCodec.splitByteLines(encoded11)
            assertEquals(11, lines.size, "New custody payloads must encode 11 lines")
            val decoded11 = assertNotNull(
                LocalMasterHeadCustodyCodec.decodeBase64SecretPayload(encoded11, LocalMasterHeadCustodyCodec.FORMAT_V2),
            )
            try {
                assertEquals(soloProfile, decoded11.profile)
                assertTrue(decoded11.secret.contentEquals(secret))
            } finally {
                decoded11.clear()
            }

            // FileLocalMasterHeadCustody.updateBranchProfile round-trip
            val tmpDir = Files.createTempDirectory("w18-custody-")
            try {
                val custody = FileLocalMasterHeadCustody(tmpDir.resolve("head.dat").toFile())
                custody.saveHeadCustody("head.solo", secret.copyOf(), soloProfile)
                val updated = assertNotNull(
                    custody.updateBranchProfile {
                        it.copy(operatingMode = LocalBranchOperatingMode.TEAM, ownerOnboardingCompleted = true)
                    },
                )
                assertEquals(LocalBranchOperatingMode.TEAM, updated.operatingMode)
                assertTrue(updated.ownerOnboardingCompleted)
                val reread = assertNotNull(custody.readBranchProfile())
                assertEquals(updated, reread)
                assertEquals("head.solo", custody.readHeadLogin())
                val secretCopy = assertNotNull(custody.readHeadSecretCopy())
                try {
                    assertTrue(secretCopy.contentEquals(secret))
                } finally {
                    secretCopy.fill('\u0000')
                }
            } finally {
                tmpDir.toFile().deleteRecursively()
            }
        } finally {
            secret.fill('\u0000')
        }
    }

    // -------------------------------------------------------------------------
    // 5. Solo Mode Blocks Pairing Courier & Self-Registration (SOLO_MODE_ACTIVE)
    // -------------------------------------------------------------------------

    @Test
    fun soloModeRefusesPairingCourierAndReturnsSoloModeActiveOnSelfRegistration(): Unit = runBlocking {
        val gate = LocalSetupMonitor()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val branchScope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        var operatingMode = LocalBranchOperatingMode.SOLO
        val viewRef = AtomicReference(
            LocalSetupView(
                phase = LocalSetupPhase.FRESH_DEVICE_PAIRING,
                freshDevicePairing = LocalSetupFreshDevicePairingView(
                    reviewId = DomainId.random(),
                    role = LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER,
                    stage = LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_IMPORT,
                ),
            ),
        )
        val publishedCount = AtomicInteger(0)

        try {
            val pairing = SetupLanPairingCoordinator(
                gate = gate,
                scope = scope,
                isRetiringLocked = { false },
                currentViewLocked = { viewRef.get() },
                activeMasterScopeLocked = { branchScope },
                activeLanHostPortLocked = { 48480 },
                readBranchProfileDirect = { null },
                publishLocked = { publishedCount.incrementAndGet() },
                operatingModeLocked = { operatingMode },
            )
            pairing.startLanPairingCourier("192.168.1.50")
            val courierView = withSetupLock(gate) { pairing.lanCourierViewLocked(null, null, null) }
            assertFalse(courierView.active, "Pairing courier must not start in SOLO mode")
            assertTrue(courierView.statusCaution)
            assertTrue(courierView.statusMessage?.english?.contains("Solo Mode", ignoreCase = true) == true)

            // Self-registration Master handler in SOLO mode
            val quickCustody = InMemoryLocalMasterHeadCustody().apply {
                saveHeadCustody(
                    "head.solo",
                    "TestHeadSecret_Wave18_1234567890".toCharArray(),
                    LocalMasterQuickBranchProfile(
                        branchName = "Solo Store",
                        operatingMode = LocalBranchOperatingMode.SOLO,
                        ownerOnboardingCompleted = true,
                    ),
                )
            }
            val quickStore = SetupQuickStoreCoordinator(
                gate = gate,
                scope = scope,
                headCustody = quickCustody,
                isRetiringLocked = { false },
                continueWork = { true },
                change = {},
                publishLocked = {},
                problemLocked = {},
                fail = {},
                nativeFailure = {},
                authorityFailure = {},
                start = { _, _, _ -> },
                host = object : SetupQuickStoreCoordinator.QuickStoreHost {
                    override suspend fun acquireProvisioner(originalOnly: Boolean) = null
                    override fun retainFoundingAction(action: LocalCompanyFoundingAction) {}
                    override fun retainBranchAction(action: LocalProvisionerPendingAction) {}
                    override fun retainPreparationCoordinates(coordinates: SelfOwnedAllocationCoordinatesV1) {}
                    override suspend fun prepareAndReadTarget(coordinates: SelfOwnedAllocationCoordinatesV1, branchName: String) = false
                    override suspend fun openOriginalInstallation(keepPendingOwner: Boolean) {}
                    override fun activeOperationalTargetLocked() = null
                    override suspend fun presentInstallationResult(outcome: LocalMasterInstallationOutcome) {}
                    override suspend fun attachReopenedCohostClient() = false
                    override fun approveEmployeeEnrollment(reviewId: DomainId, headSecret: CharArray, managerAuthGate: SetupManagerAuthGate?) {}
                    override fun approveEmployeePolicy(reviewId: DomainId, headSecret: CharArray, managerAuthGate: SetupManagerAuthGate?) {}
                    override fun approveDeviceAdmission(reviewId: DomainId, headSecret: CharArray, managerAuthGate: SetupManagerAuthGate?) {}
                    override fun canOrchestrateLanDeviceAcceptLocked() = false
                    override fun runOrchestratedLanDeviceAccept(reviewId: DomainId, secret: CharArray, managerAuthGate: SetupManagerAuthGate?) {}
                },
            )
            val intentStorage = object : LocalSetupIntentStorage {
                private val data = LinkedHashMap<String, ByteArray>()
                override fun names(): List<String> = data.keys.toList()
                override fun read(name: String): ByteArray = checkNotNull(data[name]).copyOf()
                override fun writeExclusive(name: String, bytes: ByteArray, allowExactExisting: Boolean) {
                    val existing = data[name]
                    if (existing != null) {
                        check(allowExactExisting && existing.contentEquals(bytes))
                    } else {
                        data[name] = bytes.copyOf()
                    }
                }
                override fun verify() = Unit
            }
            val selfReg = SetupSelfRegistrationCoordinator(
                gate = gate,
                scope = scope,
                employeeSetupIntents = LocalEmployeeSetupIntents(intentStorage),
                quickStore = quickStore,
                isRetiringLocked = { false },
                currentViewLocked = { viewRef.get() },
                elapsedOrNull = { 1000L },
                activeLocalClientLocked = { null },
                activeTargetBranchNameLocked = { "Solo Store" },
                connectedLanClientLocked = { null },
                requireEmployeeTargetContextLocked = { error("unused") },
                publishLocked = {},
                problemLocked = {},
                start = { _, _, _ -> },
                employeeOpenPhases = emptySet(),
                operatingModeLocked = { operatingMode },
            )
            val handler = selfReg.buildMasterSelfRegistrationHandler()
            val deviceId = DomainId.random()
            val reqId = DomainId.random()
            val passwordBuf = "Cashier#1234".toCharArray()
            val submitResp = assertNotNull(
                handler.submitRegistration(
                    sourceDeviceId = deviceId,
                    requestId = reqId,
                    displayName = "Cashier One",
                    login = "cashier.one",
                    passwordCopy = passwordBuf,
                    requestedRole = LocalEmployeeRolePreset.CASHIER.name,
                    requestedActions = emptyList(),
                    sourceDeviceName = "Tablet 1",
                ),
            )
            assertEquals(LocalSelfRegistrationStatus.SOLO_MODE_ACTIVE.name, submitResp.status)
            assertTrue(passwordBuf.all { it == '\u0000' }, "Password buffer must be wiped immediately in SOLO mode")

            val queryResp = assertNotNull(handler.queryRegistrationStatus(deviceId, reqId))
            assertEquals(LocalSelfRegistrationStatus.SOLO_MODE_ACTIVE.name, queryResp.status)
        } finally {
            scope.cancel()
        }
    }

    // -------------------------------------------------------------------------
    // 6. Desktop IPC Round-Trip for Operating Mode & Owner Onboarding
    // -------------------------------------------------------------------------

    @Test
    fun desktopIpcRoundTripsOperatingModeOnboardingAndViewFields(): Unit = runBlocking {
        val modeReceived = CompletableDeferred<LocalBranchOperatingMode>()
        val onboardingReceived = CompletableDeferred<LocalBranchOperatingMode?>()
        val controller = object : LocalSetupController {
            override val compositionProfile: LocalCompositionSdkProfileV1 = LocalMasterSdkProfileV1
            val mutable = MutableStateFlow(
                LocalSetupView(
                    phase = LocalSetupPhase.INSTALLATION_RETAINED,
                    locked = true,
                    branchOperatingMode = LocalBranchOperatingMode.SOLO,
                    ownerOnboardingCompleted = false,
                ),
            )
            override val state: StateFlow<LocalSetupView> = mutable
            override fun setBranchOperatingMode(mode: LocalBranchOperatingMode) {
                mutable.value = mutable.value.copy(branchOperatingMode = mode)
                modeReceived.complete(mode)
            }
            override fun completeOwnerOnboarding(mode: LocalBranchOperatingMode?) {
                mutable.value = mutable.value.copy(
                    branchOperatingMode = mode ?: mutable.value.branchOperatingMode,
                    ownerOnboardingCompleted = true,
                )
                onboardingReceived.complete(mode)
            }
            override fun chooseNewLocalCompany() = Unit
            override fun inspectOriginalCompany() = Unit
            override fun resumeOriginalCompany() = Unit
            override fun inspectOriginalInstallation() = Unit
            override fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput) = Unit
            override fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray) = Unit
            override fun prepareOriginalBranch(branchName: String) = Unit
            override fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray) = Unit
            override fun prepareOriginalNativeTarget() = Unit
            override fun openOriginalFirstAccount() = Unit
            override fun prepareFirstAccount(input: LocalSetupFirstAccountInput) = Unit
            override fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray) = Unit
            override fun resumeOriginalInstallationAcknowledgement() = Unit
            override fun refreshOriginalStatus() = Unit
            override fun lockPresentation() = Unit
            override fun resumePresentation() = Unit
        }

        val s2cIn = PipedInputStream(64 * 1024)
        val s2cOut = PipedOutputStream(s2cIn)
        val c2sIn = PipedInputStream(64 * 1024)
        val c2sOut = PipedOutputStream(c2sIn)
        val accepted = AtomicBoolean(false)
        val closed = CountDownLatch(1)

        val serverConn = object : DesktopSetupIpcConnection {
            override val input: InputStream = c2sIn
            override val output: OutputStream = s2cOut
            override fun close() {
                runCatching { c2sIn.close() }
                runCatching { s2cOut.close() }
                closed.countDown()
            }
        }
        val clientConn = object : DesktopSetupIpcConnection {
            override val input: InputStream = s2cIn
            override val output: OutputStream = c2sOut
            override fun close() {
                runCatching { s2cIn.close() }
                runCatching { c2sOut.close() }
            }
        }
        val listener = object : DesktopSetupIpcEndpoint {
            override fun accept(): DesktopSetupIpcConnection {
                if (accepted.compareAndSet(false, true)) return serverConn
                closed.await(5, TimeUnit.SECONDS)
                throw java.io.IOException("closed")
            }
            override fun close() { closed.countDown() }
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = DesktopSetupIpcServer(controller, DesktopSetupIpcDocuments(), scope)
        server.serve(listener)
        val remote = DesktopRemoteSetupController.connect(clientConn, null, scope)
        try {
            val initial = withTimeout(5_000L) {
                remote.state.first { it.phase == LocalSetupPhase.INSTALLATION_RETAINED }
            }
            assertTrue(initial.locked)
            assertEquals(LocalBranchOperatingMode.SOLO, initial.branchOperatingMode, "Locked IPC view must preserve branchOperatingMode")
            assertFalse(initial.ownerOnboardingCompleted, "Locked IPC view must preserve ownerOnboardingCompleted")

            remote.setBranchOperatingMode(LocalBranchOperatingMode.TEAM)
            assertEquals(LocalBranchOperatingMode.TEAM, withTimeout(5_000L) { modeReceived.await() })

            remote.completeOwnerOnboarding(LocalBranchOperatingMode.SOLO)
            assertEquals(LocalBranchOperatingMode.SOLO, withTimeout(5_000L) { onboardingReceived.await() })

            val finalView = withTimeout(5_000L) {
                remote.state.first { it.ownerOnboardingCompleted && it.branchOperatingMode == LocalBranchOperatingMode.SOLO }
            }
            assertEquals(LocalBranchOperatingMode.SOLO, finalView.branchOperatingMode)
            assertTrue(finalView.ownerOnboardingCompleted)
        } finally {
            remote.close()
            server.closeAndJoin()
            scope.cancel()
        }
    }

    // -------------------------------------------------------------------------
    // 7. Requirement #1 Layer B: Master Live readUpdates() on LocalMasterChangeSignal
    // -------------------------------------------------------------------------

    @Test
    fun masterLiveReadUpdatesCoalescesCommitsRespectsCanPollAndSkipsPaginatedReports(): Unit = runBlocking {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val actorId = DomainId.random()
        val deviceId = DomainId.random()
        val sessionId = DomainId.random()
        val bootId = DomainId.random()
        val login = LocalLoginIdentifier("owner.live")
        val policy = ActivatedLocalPolicy(
            scope = scope,
            actorId = actorId,
            revision = Revision(1),
            grants = listOf(
                PermissionGrant(
                    permission = Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
                    scope = scope,
                    effect = GrantEffect.ALLOW,
                    limits = PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
                    ownerAccess = OwnerAccess.ANY_OWNER,
                    namedSubjectId = actorId,
                ),
            ),
            sessionPolicy = LocalSessionPolicy(1),
            throttlePolicy = ThrottlePolicy(),
            approvalPolicy = null,
        )
        val view = LocalSessionView(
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
        val commits = MutableStateFlow(1L)
        val warehouseReads = AtomicInteger(0)
        val fixedNow = UtcInstant(Instant.fromEpochMilliseconds(1_700_000_000_000L))
        val endpoint = object : LocalMasterClient, LocalMasterChangeSignal {
            override val health: StateFlow<LocalMasterEndpointHealth> = MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)
            override val commitSequence: StateFlow<Long> = commits
            override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest) =
                MutationReply.Deferred(request.operationId, DeferredReason.UNKNOWN_COMMAND)
            override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity) =
                LookupReply.AbsentAtCurrentWriter(identity.operationId)
            override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply {
                val kind = if (request.query == com.ukkera.pos.catalog.store.LocalConfigurationProfile.QUERY) {
                    com.ukkera.pos.catalog.store.LocalConfigurationCodec.decodeQuery(request.payload).kind
                } else {
                    com.ukkera.pos.catalog.store.LocalConfigurationProfile.WAREHOUSE
                }
                if (kind == com.ukkera.pos.catalog.store.LocalConfigurationProfile.WAREHOUSE) {
                    warehouseReads.incrementAndGet()
                }
                val payload = kotlinx.serialization.json.Json { encodeDefaults = true }.encodeToString(
                    com.ukkera.pos.catalog.store.LocalConfigurationPageV1.serializer(),
                    com.ukkera.pos.catalog.store.LocalConfigurationPageV1(
                        kind = kind,
                        items = emptyList(),
                        nextAfter = null,
                    ),
                ).encodeToByteArray()
                return ReadReply.Data(StoredBytes(payload), Revision(commits.value), fixedNow)
            }
            override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray, explicitDeviceMove: Boolean) =
                LocalAuthenticationResult.Unavailable
            override suspend fun refresh(credentials: LocalGatewayCredentials) = LocalAuthenticationResult.Unavailable
            override suspend fun current(credentials: LocalGatewayCredentials) = LocalSessionViewResult.Current(view)
            override suspend fun logout(credentials: LocalGatewayCredentials) = LocalSignOutResult.Revoked
        }
        val journal = InMemoryIntentJournal(LocalClientIdentity(scope, actorId, deviceId))
        val gateway = LocalEndpointWorkflowGateway(
            endpoint = endpoint,
            journal = journal,
            credentials = LocalWorkflowCredentialSource {
                LocalWorkflowCredentialLease(
                    LocalGatewayCredentials(DomainId.random(), OpaqueCredential(wireToken("ULA1", sessionId, 2))),
                ) { true }
            },
            installed = LocalWorkflowInstallation(
                commands = emptySet(),
                reads = setOf(com.ukkera.pos.catalog.store.LocalConfigurationProfile.QUERY),
            ),
        )

        // Paginated REPORTS (after != null) must complete immediately with zero emissions
        val paginatedReportQuery = LocalWorkflowQuery(
            workflow = LocalWorkflow.REPORTS,
            branchReport = LocalBranchReportQuery(
                section = LocalBranchReportSection.CASH_SESSIONS,
                after = DomainId.random(),
                expectedBranchRevision = Revision(1),
            ),
        )
        val reportUpdates = mutableListOf<LocalWorkflowReadUpdate>()
        withTimeout(1_000L) {
            gateway.readUpdates(paginatedReportQuery) { true }.collect { reportUpdates += it }
        }
        assertTrue(reportUpdates.isEmpty(), "Paginated REPORTS must be skipped by master live readUpdates")

        // Live updates coalesce bursts and defer while pollingAllowed() == false
        val allowPoll = AtomicBoolean(false)
        val received = CompletableDeferred<LocalWorkflowReadUpdate>()
        val collector = launch(Dispatchers.Default) {
            gateway.readUpdates(LocalWorkflowQuery(LocalWorkflow.SETUP)) { allowPoll.get() }.collect { update ->
                received.complete(update)
            }
        }
        try {
            delay(50L)
            // Burst of 3 rapid commits while polling is disallowed
            commits.value = 2L
            commits.value = 3L
            commits.value = 4L
            delay(250L)
            assertFalse(received.isCompleted, "Must defer while pollingAllowed() is false")
            assertEquals(0, warehouseReads.get())

            // Re-enable polling -> pending change fires once and emits Available
            allowPoll.set(true)
            val update = withTimeout(2_000L) { received.await() }
            assertIs<LocalWorkflowReadUpdate.Available>(update)
            assertEquals(LocalWorkflow.SETUP, update.page.workflow)
            assertEquals(1, warehouseReads.get(), "Burst commits must coalesce into a single authorized page read")
        } finally {
            collector.cancelAndJoin()
        }
    }
}
