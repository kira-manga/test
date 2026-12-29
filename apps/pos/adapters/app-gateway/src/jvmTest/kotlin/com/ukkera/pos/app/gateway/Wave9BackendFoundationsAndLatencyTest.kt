package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalRetailPhysicalReply
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalSessionAttachmentKey
import com.ukkera.pos.app.LocalSessionCheckResult
import com.ukkera.pos.app.LocalSessionLifecycle
import com.ukkera.pos.app.LocalSetupClosureAvailability
import com.ukkera.pos.app.LocalStageResult
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.SessionDisplayContext
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.gateway.setup.ipc.DesktopMasterEmployeeData
import com.ukkera.pos.app.gateway.setup.ipc.DesktopMasterEmployeeGateway
import com.ukkera.pos.app.gateway.setup.ipc.IpcMessage
import com.ukkera.pos.app.navigation.AppArea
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
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.CompanyBusinessPublicationAction
import com.ukkera.pos.security.CompanyBusinessPublicationOutput
import com.ukkera.pos.security.CompanyBusinessPublicationProposal
import com.ukkera.pos.security.CompanyBusinessPublicationReference
import com.ukkera.pos.security.CompanyBusinessPublicationSerializer
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalCompanyAuthorityFailure
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompanyBusinessPublicationController
import com.ukkera.pos.security.LocalCompanyBusinessPublications
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalSessionTokens
import com.ukkera.pos.security.LocalSessionView
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.LocalSignOutResult
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.NativeCompanyPublicationTrust
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.OwnerAccess
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionLimits
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import dev.p2pkit.rpc.RpcFailurePhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

/**
 * Wave 9 backend foundations & latency regression tests:
 * - P0-1: Transient `Busy` / `RETRY_LATER` / `OPERATION_UNAVAILABLE` preserves session & drafts
 *   without spurious sign-out, while genuine `Denied`/`Unavailable` still fail closed.
 * - Bug A: `INVENTORY` role (`CATALOG_READ`, `INVENTORY_QUANTITY_READ`, `CASH_CONFIGURE`) does
 *   not unlock `Orders`, `Cashier`, or `Drawer`; and `RpcFailureKind.Unauthorized` on a
 *   still-`Current` session maps to `LocalServiceProblem.DENIED` (never `UNAVAILABLE`/`POS-NET-02`).
 * - Bug C: Pre-write `stageActivation` failure returns `LocalStageResult.NotStaged`, never false `Uncertain`.
 * - Workstream 5A: Deferred remote physical provider suspends cleanly and fails closed (`NOT_CONFIGURED`)
 *   when unavailable.
 */
class Wave9BackendFoundationsAndLatencyTest {

    private companion object {
        fun wireToken(prefix: String, sessionId: DomainId, fill: Byte): ByteArray {
            val out = ByteArray(52) { fill }
            for (i in 0 until 4) out[i] = prefix[i].code.toByte()
            val hex = sessionId.value.replace("-", "")
            for (i in 0 until 16) out[4 + i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            return out
        }

        fun cloneCredentials(source: StoredClientCredentials): StoredClientCredentials =
            StoredClientCredentials(
                revision = source.revision,
                attempts = source.attempts.toList(),
                sessions = source.sessions.map { row ->
                    StoredClientSessionV1(
                        localId = row.localId,
                        identity = row.identity,
                        binding = row.binding,
                        login = row.login,
                        sessionId = row.sessionId,
                        generation = row.generation,
                        accessExpiresAt = row.accessExpiresAt,
                        workExpiresAt = row.workExpiresAt,
                        phase = row.phase,
                        originalRevoked = row.originalRevoked,
                        access = row.access.useBytes(::OpaqueCredential),
                        refresh = row.refresh.useBytes(::OpaqueCredential),
                    )
                },
                enrollments = source.enrollments.toList(),
                administrations = source.administrations.toList(),
                formatVersion = source.formatVersion,
                employeeCreations = source.employeeCreations.toList(),
            )
    }

    private class ScriptedRemoteEndpoint(
        val scope: BranchScope,
        val actorId: DomainId,
        val deviceId: DomainId,
        val login: LocalLoginIdentifier,
        grants: List<PermissionGrant>,
    ) : LocalMasterClient, LocalMasterChangesClient, LocalMasterChangesBatchClient {
        override val health: StateFlow<LocalMasterEndpointHealth> =
            MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)

        var currentResult: () -> LocalSessionViewResult = { LocalSessionViewResult.Current(sessionView) }
        var readBehavior: () -> LocalMasterChangesBatchReplyV1 = {
            throw RpcFailure(RpcFailureKind.Unauthorized, RpcFailurePhase.AwaitingResponse)
        }
        var directReadBehavior: () -> ReadReply = {
            throw RpcFailure(RpcFailureKind.Unauthorized, RpcFailurePhase.AwaitingResponse)
        }

        private val sessionId = DomainId.random()
        private val bootId = DomainId.random()
        val policy = ActivatedLocalPolicy(
            scope = scope,
            actorId = actorId,
            revision = Revision(1),
            grants = grants,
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
            val access = OpaqueCredential(wireToken("ULA1", sessionId, 3))
            val refresh = OpaqueCredential(wireToken("ULR1", sessionId, 5))
            return LocalAuthenticationResult.Authenticated(LocalSessionTokens(sessionView, access, refresh))
        }

        override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult =
            LocalAuthenticationResult.Unavailable

        override suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult = currentResult()
        override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult = LocalSignOutResult.Revoked
        override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply =
            MutationReply.Deferred(request.operationId, DeferredReason.UNKNOWN_COMMAND)
        override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity): LookupReply =
            LookupReply.AbsentAtCurrentWriter(identity.operationId)
        override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply =
            directReadBehavior()
        override suspend fun snapshot(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            request: ReadRequest,
            expectedCut: LocalMasterChangeCursorV1?,
        ): LocalMasterChangesReplyV1 {
            throw RpcFailure(RpcFailureKind.Unauthorized, RpcFailurePhase.AwaitingResponse)
        }
        override suspend fun snapshotBatch(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            selections: List<ReadRequest>,
        ): LocalMasterChangesBatchReplyV1 = readBehavior()
        override suspend fun pull(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            request: ReadRequest,
            after: LocalMasterChangeCursorV1,
        ): LocalMasterChangesReplyV1 = LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
    }

    private class MemoryReadViews(owner: LocalClientIdentity) : LocalClientReadViewStore(owner) {
        private var current: StoredClientReadViewBatchV1? = null
        override suspend fun load(): JournalRead<StoredClientReadViewBatchV1?> = JournalRead.Value(current)
        override suspend fun replace(batch: StoredClientReadViewBatchV1?): JournalWrite {
            current = batch; return JournalWrite.DURABLE
        }
        override suspend fun close() = Unit
    }

    private class MemoryIntentJournal(owner: LocalClientIdentity) : LocalClientIntentJournal(owner) {
        override val readViews: LocalClientReadViewStore = MemoryReadViews(owner)
        private val entries = mutableMapOf<OperationId, StoredClientIntentV1>()
        override suspend fun find(operationId: OperationId) = JournalRead.Value(entries[operationId])
        override suspend fun pending() = JournalRead.Value(entries.values.filter { !it.acknowledged })
        override suspend fun stage(intent: StoredClientIntentV1): JournalWrite {
            entries[intent.operationId] = intent; return JournalWrite.DURABLE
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

    private fun grant(scope: BranchScope, actorId: DomainId, action: SecurityAction, verb: PermissionVerb = PermissionVerb.PERFORM) =
        PermissionGrant(
            permission = Permission(action, verb),
            scope = scope,
            effect = GrantEffect.ALLOW,
            limits = PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
            ownerAccess = OwnerAccess.OWN_ONLY,
            namedSubjectId = actorId,
        )

    @Test
    fun inventoryRoleHidesOrdersCashierDrawerAndMapsUnauthorizedToDeniedNotNetworkError(): Unit = runBlocking {
        withTimeout(15_000L) {
            val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
            val actorId = DomainId.random()
            val deviceId = DomainId.random()
            val connectionId = DomainId.random()
            val login = LocalLoginIdentifier("wave9.inventory")

            val endpoint = ScriptedRemoteEndpoint(
                scope = scope,
                actorId = actorId,
                deviceId = deviceId,
                login = login,
                grants = listOf(
                    grant(scope, actorId, SecurityAction.CATALOG_READ),
                    grant(scope, actorId, SecurityAction.INVENTORY_QUANTITY_READ),
                    grant(scope, actorId, SecurityAction.CASH_CONFIGURE, PermissionVerb.ADMINISTER),
                ),
            )
            val deviceIdentity = LocalClientDeviceIdentity(scope, deviceId)
            val clientIdentity = LocalClientIdentity(scope, actorId, deviceId)
            val connection = LocalRemoteBusinessClientConnection(
                endpoint = endpoint,
                connectionId = connectionId,
                identity = deviceIdentity,
                labels = LocalBranchDisplayLabels(scope, "Wave9 Co", "Main Branch"),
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
            try {
                val signedIn = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                    gateway.signIn(login.value, "SyntheticPass!99".toCharArray()),
                )
                val session = signedIn.session
                // Bug A (part 1): INVENTORY grants must NOT expose Orders, Cashier, or Drawer.
                assertTrue(AppArea.CATALOG in session.display.allowedAreas)
                assertTrue(AppArea.STOCK in session.display.allowedAreas)
                assertTrue(AppArea.SETUP in session.display.allowedAreas)
                assertFalse(AppArea.ORDERS in session.display.allowedAreas, "CATALOG_READ must not unlock Orders")
                assertFalse(AppArea.CASHIER in session.display.allowedAreas, "CATALOG_READ must not unlock Cashier")
                assertFalse(AppArea.DRAWER in session.display.allowedAreas, "CASH_CONFIGURE alone must not unlock Drawer")

                // Bug A (part 2): RpcFailureKind.Unauthorized while session is still Current -> DENIED (POS-AUTH-01), NOT UNAVAILABLE (POS-NET-02).
                val read = assertIs<LocalReadResult.Unavailable>(
                    session.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS)),
                )
                assertEquals(LocalServiceProblem.DENIED, read.problem, "Unauthorized on active session must map to DENIED, never UNAVAILABLE/POS-NET-02")
                assertTrue(session.isCurrent(), "Permission refusal on one workflow must keep valid employee session active")

                // P0-1: Transient Busy on session.current() must return RETRY_LATER without ending the session.
                endpoint.currentResult = { LocalSessionViewResult.Busy }
                val busyCheck = assertIs<LocalSessionCheckResult.Unavailable>(session.current())
                assertEquals(LocalServiceProblem.RETRY_LATER, busyCheck.problem)
                assertTrue(session.isCurrent(), "Transient Busy must keep the employee session active")
                assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value)

                // Subsequent Current check recovers cleanly.
                endpoint.currentResult = { LocalSessionViewResult.Current(endpoint.sessionView) }
                assertIs<LocalSessionCheckResult.Current>(session.current())
                assertTrue(session.isCurrent())

                // Genuine Denied still terminates fail-closed.
                endpoint.currentResult = { LocalSessionViewResult.Denied }
                assertIs<LocalSessionCheckResult.Unavailable>(session.current())
                assertFalse(session.isCurrent())
            } finally {
                gateway.close()
                credJournal.close()
                intentJournal.close()
            }
        }
    }

    @Test
    fun desktopIpcBusyAndOperationUnavailablePreserveActiveSession(): Unit = runBlocking {
        val sessionId = DomainId.random().value
        val display = SessionDisplayContext(
            actorId = DomainId.random(),
            companyId = DomainId.random(),
            branchId = DomainId.random(),
            actorName = "Synthetic Owner",
            companyName = "Wave9 Co",
            branchName = "Main Branch",
            allowedAreas = setOf(AppArea.CATALOG, AppArea.STOCK),
        )
        val attachmentKey = LocalSessionAttachmentKey(DomainId.random(), 1L)
        var currentMode = "BUSY"
        lateinit var gateway: DesktopMasterEmployeeGateway

        gateway = DesktopMasterEmployeeGateway(
            scope = this,
            live = { true },
            send = { frame ->
                val req = frame.message as IpcMessage.EmployeeRequest
                when (req.method) {
                    "signIn" -> gateway.reply(
                        IpcMessage.EmployeeReply(
                            req.requestId,
                            sessionId,
                            DesktopMasterEmployeeData.encode(
                                listOf(
                                    display, attachmentKey, true, true, true, true, true, true, true,
                                    LocalSetupClosureAvailability.AVAILABLE,
                                ),
                            ),
                        ),
                    )
                    "current" -> when (currentMode) {
                        "BUSY" -> gateway.reply(
                            IpcMessage.EmployeeReply(
                                req.requestId,
                                sessionId,
                                DesktopMasterEmployeeData.encode(
                                    LocalSessionCheckResult.Unavailable(LocalServiceProblem.RETRY_LATER, attachmentKey),
                                ),
                            ),
                        )
                        "OP_UNAVAIL" -> gateway.reply(
                            IpcMessage.EmployeeReply(req.requestId, sessionId, problem = "OPERATION_UNAVAILABLE"),
                        )
                        else -> gateway.reply(
                            IpcMessage.EmployeeReply(
                                req.requestId,
                                sessionId,
                                DesktopMasterEmployeeData.encode(LocalSessionCheckResult.Current(display, attachmentKey)),
                            ),
                        )
                    }
                }
                true
            },
            disconnectTransport = {},
        )

        val auth = assertIs<SignInResult.Authenticated<BranchUiSession>>(
            gateway.signIn("owner", "SyntheticPass!99".toCharArray()),
        )
        val session = auth.session
        assertTrue(session.isCurrent())

        val busy = assertIs<LocalSessionCheckResult.Unavailable>(session.current())
        assertEquals(LocalServiceProblem.RETRY_LATER, busy.problem)
        assertTrue(session.isCurrent(), "RETRY_LATER check must keep Desktop IPC session active")
        assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value)

        currentMode = "OP_UNAVAIL"
        val opUnavail = assertIs<LocalSessionCheckResult.Unavailable>(session.current())
        assertEquals(LocalServiceProblem.RETRY_LATER, opUnavail.problem)
        assertTrue(session.isCurrent(), "OPERATION_UNAVAILABLE check must keep Desktop IPC session active")

        currentMode = "OK"
        assertIs<LocalSessionCheckResult.Current>(session.current())
        assertTrue(session.isCurrent())
    }

    @Test
    fun remoteBusinessSessionWithoutPhysicalBindingFailsClosedWithNotConfigured(): Unit = runBlocking {
        withTimeout(15_000L) {
            val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
            val actorId = DomainId.random()
            val deviceId = DomainId.random()
            val login = LocalLoginIdentifier("wave9.cashier")

            val endpoint = ScriptedRemoteEndpoint(
                scope = scope,
                actorId = actorId,
                deviceId = deviceId,
                login = login,
                grants = listOf(grant(scope, actorId, SecurityAction.ORDER_CREATE)),
            )
            val deviceIdentity = LocalClientDeviceIdentity(scope, deviceId)
            val clientIdentity = LocalClientIdentity(scope, actorId, deviceId)
            val intentJournal = MemoryIntentJournal(clientIdentity)
            val credentialJournal = MemoryCredentialJournal(deviceIdentity)
            val connection = LocalRemoteBusinessClientConnection(
                endpoint = endpoint,
                connectionId = DomainId.random(),
                identity = deviceIdentity,
                labels = LocalBranchDisplayLabels(scope, "Synthetic Co", "Main Branch"),
                retailPhysicalBinding = null,
                currentLifetime = { true },
            )
            val gateway = LocalEndpointBranchGateway.remoteBusiness(
                connections = MutableStateFlow(connection),
                credentials = credentialJournal,
                intents = object : LocalAuthenticatedClientIntentJournalSource {
                    override suspend fun current(owner: LocalClientIdentity): LocalClientIntentJournal? =
                        if (owner == clientIdentity) intentJournal else null
                    override suspend fun acquireAuthenticated(
                        owner: LocalClientIdentity,
                        credentials: LocalGatewayCredentials,
                    ): LocalClientIntentJournal? = if (owner == clientIdentity) intentJournal else null
                },
            )
            try {
                val auth = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                    gateway.signIn(login.value, "SyntheticPass!99".toCharArray()),
                )
                val reply = assertIs<LocalRetailPhysicalReply.Unavailable>(
                    auth.session.retailPhysical.paymentContext(DomainId.random()),
                )
                assertEquals(LocalServiceProblem.NOT_CONFIGURED, reply.problem)
            } finally {
                gateway.close()
                intentJournal.close()
            }
        }
    }

    @Test
    fun preWriteCompanyCatalogStageFailureReturnsNotStagedNeverUncertain(): Unit = runBlocking {
        withTimeout(15_000L) {
            val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
            val actorId = DomainId.random()
            val deviceId = DomainId.random()
            val login = LocalLoginIdentifier("wave9.owner")

            val endpoint = ScriptedRemoteEndpoint(
                scope = scope,
                actorId = actorId,
                deviceId = deviceId,
                login = login,
                grants = listOf(
                    grant(scope, actorId, SecurityAction.CATALOG_READ),
                    grant(scope, actorId, SecurityAction.CATALOG_ACTIVATE),
                ),
            )
            endpoint.directReadBehavior = { ReadReply.Unavailable(com.ukkera.pos.database.ReadFailure.SERVICE_BUSY) }
            val intentJournal = MemoryIntentJournal(LocalClientIdentity(scope, actorId, deviceId))

            val failingController = object : LocalCompanyBusinessPublicationController {
                override suspend fun prepare(proposal: CompanyBusinessPublicationProposal) =
                    LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, SelfOwnedInstallationFailureV1.BUSY)
                override suspend fun approve(action: CompanyBusinessPublicationAction, headLogin: String, headSecret: CharArray):
                    LocalCompanyAuthorityResult<CompanyBusinessPublicationOutput> {
                    headSecret.fill('\u0000')
                    return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, SelfOwnedInstallationFailureV1.BUSY)
                }
                override suspend fun recover(originalActionId: DomainId) =
                    LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, SelfOwnedInstallationFailureV1.BUSY)
                override suspend fun review(originalActionId: DomainId) =
                    LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, SelfOwnedInstallationFailureV1.BUSY)
                override suspend fun retained() =
                    LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, SelfOwnedInstallationFailureV1.BUSY)
            }
            val trust = NativeCompanyPublicationTrust(
                company = scope.company(),
                rootFingerprint = "a".repeat(64),
            )
            val publications = LocalCompanyBusinessPublications(failingController, trust)
            val catalogGateway = LocalEndpointCompanyCatalogGateway(
                publications = publications,
                endpoint = endpoint,
                journal = intentJournal,
                credentials = LocalWorkflowCredentialSource {
                    LocalWorkflowCredentialLease(
                        LocalGatewayCredentials(DomainId.random(), OpaqueCredential(ByteArray(32) { 1 })),
                        currentLifetime = { true },
                    )
                },
                installed = LocalWorkflowInstallation(
                    setOf(com.ukkera.pos.catalog.store.LocalConfigurationProfile.COMMAND),
                    setOf(com.ukkera.pos.catalog.store.LocalConfigurationProfile.QUERY),
                ),
            )
            try {
                // Pre-write failure (before journal.find / journal.stage) must return NotStaged, NEVER Uncertain!
                val staged = assertIs<LocalStageResult.NotStaged>(catalogGateway.stageActivation(DomainId.random()))
                assertEquals(LocalServiceProblem.RETRY_LATER, staged.problem)
            } finally {
                intentJournal.close()
            }
        }
    }

    @Test
    fun serializedBusinessPublicationsIsIdempotentUnderNonReentrantMutex(): Unit = runBlocking {
        withTimeout(5_000L) {
            val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
            val mutex = Mutex()
            var lockEntries = 0
            data class MutexSerializer(val gate: Mutex) : CompanyBusinessPublicationSerializer {
                override suspend fun <T> serialize(block: suspend () -> T): T = gate.withLock {
                    lockEntries += 1
                    block()
                }
            }
            val rawController = object : LocalCompanyBusinessPublicationController {
                override suspend fun prepare(proposal: CompanyBusinessPublicationProposal) =
                    LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
                override suspend fun approve(action: CompanyBusinessPublicationAction, headLogin: String, headSecret: CharArray):
                    LocalCompanyAuthorityResult<CompanyBusinessPublicationOutput> {
                    headSecret.fill('\u0000')
                    return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
                }
                override suspend fun recover(originalActionId: DomainId) =
                    LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
                override suspend fun review(originalActionId: DomainId) =
                    LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
                override suspend fun retained() =
                    LocalCompanyAuthorityResult.Value(emptyList<CompanyBusinessPublicationReference>())
            }
            val raw = LocalCompanyBusinessPublications(
                rawController,
                NativeCompanyPublicationTrust(company = scope.company(), rootFingerprint = "b".repeat(64)),
            )
            val once = raw.serialized(MutexSerializer(mutex))
            val twice = once.serialized(MutexSerializer(mutex))
            assertSame(once, twice, "Re-wrapping with an equal serializer must be idempotent to prevent Mutex deadlock")
            val retained = assertIs<LocalCompanyAuthorityResult.Value<List<CompanyBusinessPublicationReference>>>(twice.retained())
            assertTrue(retained.value.isEmpty())
            assertEquals(1, lockEntries, "Non-reentrant Mutex must be entered exactly once")
        }
    }
}
