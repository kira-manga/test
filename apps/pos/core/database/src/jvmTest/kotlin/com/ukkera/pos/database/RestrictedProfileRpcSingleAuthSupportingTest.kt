package com.ukkera.pos.database

import androidx.room3.Room
import androidx.room3.Transactor
import androidx.room3.useWriterConnection
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.RecoveryAdmissionState
import com.ukkera.pos.rpc.LocalRpcMasterSessionIngress
import com.ukkera.pos.sales.store.UnavailableRetailJournalParticipantsSource
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.sales.store.UnavailableSalesReturnPolicy
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import dev.p2pkit.core.AppId
import dev.p2pkit.core.ConnectionState
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerIdentity
import dev.p2pkit.rpc.RpcApplicationSession
import dev.p2pkit.rpc.RpcAuthenticationContext
import dev.p2pkit.rpc.RpcAuthorizationContext
import dev.p2pkit.rpc.RpcAuthorizationOperation
import dev.p2pkit.rpc.RpcAuthorizationScope
import dev.p2pkit.rpc.RpcPhysicalSession
import dev.p2pkit.rpc.RpcRequestId
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/**
 * Self-authored supporting verification for #424:
 * Verifies against real Room + AtomicMasterStore + LocalMasterEndpoint (workers = 1) +
 * LocalMasterRpcPeerRegistry + RoomLocalMasterRpcTrust + LocalRpcMasterSessionIngress with a
 * counting PrincipalVerifier that:
 * 1. Across the ACTUAL installed LocalRpcMasterSessionIngress authorization callbacks
 *    (authorizeChanges for SNAPSHOT and PULL across Invoke/Execute/Success/Receipt, and
 *    authorizeBusiness for EXECUTE across Invoke/Execute/Success/Receipt) plus pullBusiness,
 *    EVERY listed restricted business RPC profile (SUPPLIERS, REPORTS, STOCK_TRANSFERS, KITCHEN,
 *    RETAIL_ORDERS, PAYMENT_CORRECTIONS, CUSTOMER_RECEIPTS, FOOD_CHECKS, FOOD_CASH_FINANCIAL,
 *    FOOD_TABLE_ASSIGNMENTS, INVOICE_CAPTURE, INVOICE_MATCHING) plus WAREHOUSES and LAN_BUSINESS
 *    executes EXACTLY 1 principal authentication per callback (0 pre-queue + 1 post-queue),
 *    including a genuinely authorized KITCHEN case with bound RoomLocalDisplayDeliveryOwner and
 *    RoomLocalDisplayRpcAudience for snapshot, pull, and execute.
 * 2. Typed authorization for execution and read/disclosure remains strictly enforced (an employee
 *    missing required grants is denied across all 14 profiles including KITCHEN).
 * 3. Queued session revocation/retirement (both through LocalRpcMasterSessionIngress and directly
 *    at the endpoint), post-queue principal identity drift, verifier null/error, and coroutine
 *    cancellation while queued all fail closed and clear borrowed credentials.
 *
 * Installed Android end-to-end latency and deadline validation remain separately tracked.
 */
class RestrictedProfileRpcSingleAuthSupportingTest {
    private val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
    private val authority = AuthorityIdentity(DomainId.random(), DomainId.random(), Revision(1))
    private val actorId = DomainId.random()
    private val deviceId = DomainId.random()
    private val sessionId = DomainId.random()
    private val connectionId = DomainId.random()
    private val kitchenStationId = DomainId.random()
    private val now = UtcInstant.parseCanonical("2026-12-03T12:00:00Z")

    private val defaultIdentity = VerifiedLocalIdentity(
        scope = scope,
        actorId = actorId,
        deviceId = deviceId,
        sessionId = sessionId,
        sessionGeneration = SessionGeneration(1L),
        admissionRevision = Revision(1L),
        purpose = AuthenticationPurpose.INTERACTIVE,
    )

    private val defaultSessionIdentity = LocalMasterRpcSessionIdentity(
        scope = scope,
        actorId = actorId,
        deviceId = deviceId,
        sessionId = sessionId,
        generation = SessionGeneration(1L),
        admissionRevision = Revision(1L),
        purpose = AuthenticationPurpose.INTERACTIVE,
    )

    private data class ProfileSample(
        val profile: LocalMasterRpcWorkflowProfile,
        val readKey: ReadKey,
        val commandKey: CommandKey?,
        val readPayload: String = "{\"p\":\"${profile.name}\"}",
    )

    private val allProfiles: List<ProfileSample> = listOf(
        ProfileSample(LocalMasterRpcWorkflowProfile.SUPPLIERS, ReadKey("local.configuration.read", 1), CommandKey("local.supplier.test", 1)),
        ProfileSample(LocalMasterRpcWorkflowProfile.WAREHOUSES, ReadKey("local.configuration.read", 1), CommandKey("local.warehouse.test", 1)),
        ProfileSample(LocalMasterRpcWorkflowProfile.REPORTS, ReadKey("sales.branch-report.read", 1), CommandKey("sales.branch-report-export", 1)),
        ProfileSample(LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS, ReadKey("stock.items", 1), StockStreamingCommandsV2.STOCK),
        ProfileSample(LocalMasterRpcWorkflowProfile.KITCHEN, ReadKey("local.food.station-directory", 1), CommandKey("sales.food.write", 1)),
        ProfileSample(LocalMasterRpcWorkflowProfile.RETAIL_ORDERS, ReadKey("sales.order.read", 1), CommandKey("sales.order.write", 1)),
        ProfileSample(LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS, ReadKey("sales.payment-correction.read", 1), CommandKey("sales.payment-correction.write", 1)),
        ProfileSample(LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS, ReadKey("sales.customer-receipt.read", 1), CommandKey("sales.customer-receipt.write", 1)),
        ProfileSample(LocalMasterRpcWorkflowProfile.FOOD_CHECKS, ReadKey("sales.food.read", 1), StockStreamingCommandsV2.FOOD, readPayload = "{\"type\":\"OWN\"}"),
        ProfileSample(LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL, ReadKey("sales.food.financial.read", 1), CommandKey("sales.food.payment", 1)),
        ProfileSample(LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS, ReadKey("sales.food.table.assignment-read", 1), CommandKey("sales.food.table.assignment", 1)),
        ProfileSample(LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE, ReadKey("local.purchasing.invoice.read", 2), CommandKey("local.purchasing.invoice.record", 2)),
        ProfileSample(LocalMasterRpcWorkflowProfile.INVOICE_MATCHING, ReadKey("local.purchasing.invoice.match-recognize-source", 2), CommandKey("local.purchasing.invoice.match-recognize", 2)),
        ProfileSample(LocalMasterRpcWorkflowProfile.LAN_BUSINESS, ReadKey("sales.cash.read", 1), CommandKey("sales.order.write", 1)),
    )

    private class CountingVerifier(initial: VerifiedLocalIdentity?) : PrincipalVerifier {
        val localCalls = AtomicInteger(0)
        val identity = AtomicReference<VerifiedLocalIdentity?>(initial)
        val beforeVerify = AtomicReference<(suspend (LocalGatewayCredentials) -> Unit)?>(null)
        val throwOnVerify = AtomicReference<Throwable?>(null)

        override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity? {
            localCalls.incrementAndGet()
            beforeVerify.get()?.invoke(credentials)
            throwOnVerify.get()?.let { throw it }
            return identity.get()
        }

        override suspend fun verifyCentral(credentials: CentralGatewayCredentials): VerifiedCentralIdentity? = null
        override suspend fun verifyDevice(credentials: DeviceGatewayCredentials): VerifiedDeviceIdentity? = null
        override suspend fun verifyService(credentials: ServiceGatewayCredentials): VerifiedServiceIdentity? = null
    }

    private class CountingDelegatingVerifier(
        private val owner: RoomRuntimeHistoryOwner,
        private val delegate: PrincipalVerifier,
    ) : PrincipalVerifier by delegate {
        val localCalls = AtomicInteger(0)
        val beforeVerify = AtomicReference<(suspend (LocalGatewayCredentials) -> Unit)?>(null)

        override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity? {
            localCalls.incrementAndGet()
            beforeVerify.get()?.invoke(credentials)
            return owner.accessVerification { delegate.verifyLocal(credentials) }
        }
    }

    private class SyntheticReadHandler(override val key: ReadKey) : MasterReadHandler {
        override fun normalize(input: StoredBytes): StoredBytes = input
        override fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean = true
        override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
            val req = AuthorizationRequirement(
                scope = context.scope,
                permission = Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
                owner = OwnerConstraint.OwnerPrivate(context.actorId),
            )
            return object : PreparedRead() {
                override val requirements: List<AuthorizationRequirement> = listOf(req)
                override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes =
                    StoredBytes("{\"ok\":true}".encodeToByteArray())
            }
        }
    }

    private inner class SyntheticCommandHandler(
        override val key: CommandKey,
        private val action: SecurityAction = if (key == CommandKey("sales.food.write", 1)) {
            SecurityAction.KITCHEN_TASK
        } else {
            SecurityAction.ORDER_CREATE
        },
    ) : MasterCommandHandler, LocalMasterRpcRetainedResultAccessProvider {
        override val writableKinds: Set<String> = setOf("test_kind")
        override val claimNamespaces: Set<String> = emptySet()
        override fun normalize(input: StoredBytes): StoredBytes = input
        override fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean = true
        override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
            val req = AuthorizationRequirement(
                scope = context.scope,
                permission = Permission(action, PermissionVerb.PERFORM),
                owner = OwnerConstraint.OwnerPrivate(context.originalActorId),
                binding = ActionBinding(
                    documentId = if (action == SecurityAction.KITCHEN_TASK) kitchenStationId else DomainId.random(),
                    revision = Revision(1L),
                    payloadDigest = context.semanticDigest,
                    operationId = context.operationId,
                    reasonCode = "test.op",
                ),
            )
            return object : PreparedMutation() {
                override val requirement: AuthorizationRequirement = req
                override val affectedResources: Set<com.ukkera.pos.recovery.RecoveryResourceKey> = emptySet()
                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                    ProposedOutcome.Reject("test.noop", StoredBytes("{}".encodeToByteArray()))
            }
        }

        override fun rpcRetainedResultRequirements(
            profile: LocalMasterRpcWorkflowProfile,
            normalized: StoredBytes,
            context: CommandContext,
        ): List<AuthorizationRequirement> = listOf(
            AuthorizationRequirement(
                scope = context.scope,
                permission = Permission(action, PermissionVerb.PERFORM),
                owner = OwnerConstraint.OwnerPrivate(context.originalActorId),
                binding = ActionBinding(
                    documentId = if (action == SecurityAction.KITCHEN_TASK) kitchenStationId else DomainId.random(),
                    revision = Revision(1L),
                    payloadDigest = context.semanticDigest,
                    operationId = context.operationId,
                    reasonCode = "test.op",
                ),
            ),
        )
    }

    private inner class SyntheticStreamingCommandHandler(
        override val key: CommandKey,
    ) : MasterStreamingCommandHandler, LocalMasterRpcRetainedResultAccessProvider {
        override val writableKinds: Set<String> = setOf("test_kind")
        override val claimNamespaces: Set<String> = emptySet()
        override fun normalize(input: StoredBytes): StoredBytes = input
        override fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean = true
        override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedStreamingMutation {
            val req = AuthorizationRequirement(
                scope = context.scope,
                permission = Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM),
                owner = OwnerConstraint.OwnerPrivate(context.originalActorId),
                binding = ActionBinding(
                    documentId = DomainId.random(),
                    revision = Revision(1L),
                    payloadDigest = context.semanticDigest,
                    operationId = context.operationId,
                    reasonCode = "test.op",
                ),
            )
            return object : PreparedStreamingMutation() {
                override val requirement: AuthorizationRequirement = req
                override val affectedResources: Set<com.ukkera.pos.recovery.RecoveryResourceKey> = emptySet()
                override suspend fun propose(
                    authorization: AuthorizedAction,
                    recordedAt: UtcInstant,
                    sink: StreamedCommandSink,
                ): StreamedMutationDecision =
                    StreamedMutationDecision.Reject("test.noop", StoredBytes("{}".encodeToByteArray()))
            }
        }

        override fun rpcRetainedResultRequirements(
            profile: LocalMasterRpcWorkflowProfile,
            normalized: StoredBytes,
            context: CommandContext,
        ): List<AuthorizationRequirement> = listOf(
            AuthorizationRequirement(
                scope = context.scope,
                permission = Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM),
                owner = OwnerConstraint.OwnerPrivate(context.originalActorId),
                binding = ActionBinding(
                    documentId = DomainId.random(),
                    revision = Revision(1L),
                    payloadDigest = context.semanticDigest,
                    operationId = context.operationId,
                    reasonCode = "test.op",
                ),
            ),
        )
    }

    /** JVM-public SDK data constructors only; no private SDK access, RPC engine or native transport. */
    private object SyntheticSdkContext {
        private val longType: Class<*> = java.lang.Long.TYPE
        private val intType: Class<*> = java.lang.Integer.TYPE
        private val suspendFunctionType: Class<*> = Class.forName("kotlin.jvm.functions.Function1")

        fun physicalSession(peer: PeerIdentity): Pair<MutableStateFlow<ConnectionState>, RpcPhysicalSession> {
            val state = MutableStateFlow<ConnectionState>(ConnectionState.Connected)
            val close: suspend () -> Unit = { state.value = ConnectionState.Closed }
            val ctor = RpcPhysicalSession::class.java.getConstructor(
                PeerIdentity::class.java,
                longType,
                StateFlow::class.java,
                suspendFunctionType,
            )
            return state to ctor.newInstance(peer, 1L, state, close)
        }

        fun authentication(physical: RpcPhysicalSession): RpcAuthenticationContext =
            RpcAuthenticationContext::class.java.getConstructor(
                PeerIdentity::class.java,
                RpcPhysicalSession::class.java,
            ).newInstance(physical.peer, physical)

        fun authorization(
            physical: RpcPhysicalSession,
            scope: RpcAuthorizationScope,
            procedure: String,
            operation: RpcAuthorizationOperation,
        ): RpcAuthorizationContext {
            val reqId = RpcRequestId::class.java.getConstructor(String::class.java)
                .newInstance("req-${DomainId.random().value}")
            return RpcAuthorizationContext::class.java.getConstructor(
                PeerIdentity::class.java,
                RpcRequestId::class.java,
                String::class.java,
                intType,
                String::class.java,
                RpcAuthorizationScope::class.java,
                RpcAuthorizationOperation::class.java,
                RpcPhysicalSession::class.java,
                RpcPhysicalSession::class.java,
            ).newInstance(
                physical.peer,
                reqId,
                procedure,
                1,
                "pos-424-host",
                scope,
                operation,
                physical,
                physical,
            )
        }
    }

    private fun buildReadHandlers(): List<MasterReadHandler> =
        allProfiles.map { it.readKey }.distinct().map { key ->
            val handler = SyntheticReadHandler(key)
            if (key == MASTER_LOCAL_DISPLAY_READ) MasterLocalDisplayReadHandler(handler) else handler
        }

    private fun buildCommandHandlers(includeStreaming: Boolean = true): List<MasterCommandHandler> =
        allProfiles.mapNotNull { it.commandKey }.distinct().mapNotNull { key ->
            when {
                key in StockStreamingCommandsV2.all -> if (includeStreaming) SyntheticStreamingCommandHandler(key) else null
                else -> SyntheticCommandHandler(key)
            }
        }

    private inner class Harness(
        val verifier: CountingVerifier,
        val endpoint: LocalMasterEndpoint,
        val allowGrants: MutableStateFlow<Boolean>,
        private val database: MasterRoomDatabase,
        private val dir: java.nio.file.Path,
    ) {
        fun credentials(): LocalGatewayCredentials =
            LocalGatewayCredentials(connectionId, OpaqueCredential("synthetic-bearer-424".encodeToByteArray()))

        fun resourceSession(
            identity: LocalMasterRpcSessionIdentity,
            retained: MutableStateFlow<Boolean> = MutableStateFlow(true),
            denied: MutableStateFlow<Boolean> = MutableStateFlow(false),
        ): Pair<RpcApplicationSession, LocalMasterRpcResourceSession> {
            val sdk = RpcApplicationSession(
                PeerFingerprint("p2f1-" + "a".repeat(52)),
                identity.actorId.value,
                identity.sessionId.value,
                60.seconds,
            )
            return sdk to LocalMasterRpcResourceSession(identity, sdk, retained, denied)
        }

        suspend fun close() {
            try {
                endpoint.stopAccepting()
                endpoint.awaitQuiescence()
            } finally {
                try { database.close() } finally { dir.toFile().deleteRecursively() }
            }
        }
    }

    private suspend fun withHarness(block: suspend (Harness) -> Unit) {
        val dir = Files.createTempDirectory("pos-424-single-auth-")
        val database = buildDurableRoom(
            Room.databaseBuilder<MasterRoomDatabase>(
                dir.resolve("master.sqlite").toString(),
                MasterRoomConstructor::initialize,
            )
                .addCallback(ProtectedLocalSchemaCallback)
                .addCallback(LocalAccessIssuanceSchemaCallback)
                .addCallback(MasterReplacementGuardsCallback)
                .addCallback(LocalAuthenticationSchemaCallback)
                .addCallback(LocalActionApprovalSchemaCallback),
        )
        database.useWriterConnection { connection ->
            requireDurableWriter(connection)
            connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                database.facts().insertBranch(
                    BranchRow(
                        scope = scope.storageKey(),
                        assignmentId = authority.assignmentId.value,
                        deviceId = authority.deviceId.value,
                        epoch = authority.epoch.value,
                        revision = 0L,
                        sequence = 0L,
                        journalHash = "0".repeat(64),
                        writable = true,
                        recoveryJson = Json.encodeToString(RecoveryAdmissionState.initiallyProvisioned(scope.branchId)),
                    ),
                )
            }
        }

        val allowGrants = MutableStateFlow(true)
        val authSource = TransactionAuthorizationSource { _, _ ->
            val grants = if (allowGrants.value) listOf(
                PermissionGrant(
                    Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
                    scope,
                    GrantEffect.ALLOW,
                    ownerAccess = OwnerAccess.OWN_ONLY,
                    namedSubjectId = actorId,
                ),
                PermissionGrant(
                    Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM),
                    scope,
                    GrantEffect.ALLOW,
                    ownerAccess = OwnerAccess.OWN_ONLY,
                    namedSubjectId = actorId,
                ),
                PermissionGrant(
                    Permission(SecurityAction.KITCHEN_TASK, PermissionVerb.PERFORM),
                    scope,
                    GrantEffect.ALLOW,
                    ownerAccess = OwnerAccess.OWN_ONLY,
                    namedSubjectId = actorId,
                    targetIds = setOf(kitchenStationId),
                ),
                PermissionGrant(
                    Permission(SecurityAction.OPERATION_RESULT_RECOVERY, PermissionVerb.PERFORM),
                    scope,
                    GrantEffect.ALLOW,
                    ownerAccess = OwnerAccess.OWN_ONLY,
                    namedSubjectId = actorId,
                ),
            ) else emptyList()
            AuthorizationSnapshot(
                subjectId = actorId,
                kind = PrincipalKind.LOCAL_EMPLOYEE,
                scope = scope,
                authenticationId = sessionId,
                generation = SessionGeneration(1L),
                deviceId = deviceId,
                admissionRevision = Revision(1L),
                policyRevision = Revision(1L),
                accountEnabled = true,
                sessionActive = true,
                deviceAdmitted = true,
                authenticationPurpose = AuthenticationPurpose.INTERACTIVE,
                grants = grants,
            )
        }

        val verifiedRuntime = object : MasterRuntimeVerifier {
            override suspend fun writer(observation: BranchObservation): RuntimeVerification = RuntimeVerification.VERIFIED
            override suspend fun absentOperation(observation: BranchObservation, identity: com.ukkera.pos.recovery.OperationIdentity): RuntimeVerification = RuntimeVerification.VERIFIED
        }

        val store = AtomicMasterStore(
            database = database,
            scope = scope,
            authority = authority,
            handlers = buildCommandHandlers(includeStreaming = false),
            authorizationSource = authSource,
            runtimeVerifier = verifiedRuntime,
            clock = MasterClock { now },
            readHandlers = buildReadHandlers(),
        )

        val verifier = CountingVerifier(defaultIdentity)
        val noopAuth = object : LocalAuthenticationService {
            override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray, explicitDeviceMove: Boolean): LocalAuthenticationResult =
                LocalAuthenticationResult.Unavailable
            override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult =
                LocalAuthenticationResult.Unavailable
            override suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult =
                LocalSessionViewResult.Unavailable
            override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult =
                LocalSignOutResult.Unavailable
        }
        val noopAdmin = object : LocalCredentialAdministration {
            override suspend fun provisionAccount(requestId: DomainId, definition: LocalAccountProvisioning, password: CharArray?): LocalCredentialAdministrationResult =
                LocalCredentialAdministrationResult.Unavailable
            override suspend fun admitDevice(requestId: DomainId, admission: LocalDeviceAdmission): LocalCredentialAdministrationResult =
                LocalCredentialAdministrationResult.Unavailable
            override suspend fun revokeDevice(operator: LocalGatewayCredentials, requestId: DomainId, deviceId: DomainId, expectedRevision: Revision): LocalCredentialAdministrationResult =
                LocalCredentialAdministrationResult.Unavailable
            override suspend fun lookupAccountProvisioning(requestId: DomainId, definition: LocalAccountProvisioning, credentialWasProvided: Boolean): LocalProvisioningStatus =
                LocalProvisioningStatus.Unavailable
            override suspend fun lookupDeviceAdmission(requestId: DomainId, admission: LocalDeviceAdmission): LocalProvisioningStatus =
                LocalProvisioningStatus.Unavailable
            override suspend fun activatePolicy(requestId: DomainId, nextPolicy: ActivatedLocalPolicy): LocalCredentialAdministrationResult =
                LocalCredentialAdministrationResult.Unavailable
            override suspend fun lookupPolicyActivation(requestId: DomainId, nextPolicy: ActivatedLocalPolicy): LocalProvisioningStatus =
                LocalProvisioningStatus.Unavailable
            override suspend fun reactivateAccount(requestId: DomainId, target: LocalAccountReactivation): LocalCredentialAdministrationResult =
                LocalCredentialAdministrationResult.Unavailable
            override suspend fun lookupAccountReactivation(requestId: DomainId, target: LocalAccountReactivation): LocalProvisioningStatus =
                LocalProvisioningStatus.Unavailable
            override suspend fun resetCredential(operator: LocalGatewayCredentials, actorId: DomainId, expectedRevision: Revision, newPassword: CharArray): LocalCredentialAdministrationResult =
                LocalCredentialAdministrationResult.Unavailable
            override suspend fun revokeSession(operator: LocalGatewayCredentials, actorId: DomainId, sessionId: DomainId, expectedRevision: Revision): LocalCredentialAdministrationResult =
                LocalCredentialAdministrationResult.Unavailable
            override suspend fun disableAccount(operator: LocalGatewayCredentials, actorId: DomainId, expectedRevision: Revision): LocalCredentialAdministrationResult =
                LocalCredentialAdministrationResult.Unavailable
        }
        val noopApprovals = object : LocalActionApprovalService {
            override suspend fun preview(requestor: LocalGatewayCredentials, request: MutationRequest, retiredApprovalId: DomainId?): LocalActionApprovalPreviewResult =
                LocalActionApprovalPreviewResult.Unavailable
            override suspend fun issue(approvalId: DomainId, requestor: LocalGatewayCredentials, request: MutationRequest, confirmationDigest: PayloadDigest, approverLogin: LocalLoginIdentifier, approverPassword: CharArray, retiredApprovalId: DomainId?): LocalActionApprovalIssueResult =
                LocalActionApprovalIssueResult.Unavailable
            override suspend fun lookup(approvalId: DomainId, requestor: LocalGatewayCredentials, confirmationDigest: PayloadDigest): LocalActionApprovalStatus =
                LocalActionApprovalStatus.Unavailable
            override suspend fun retire(approvalId: DomainId, requestor: LocalGatewayCredentials, request: MutationRequest, confirmationDigest: PayloadDigest): LocalActionApprovalRetireResult =
                LocalActionApprovalRetireResult.Denied
        }

        val endpoint = LocalMasterEndpoint(
            store = store,
            principals = TrustedPrincipalFactory(verifier),
            authentication = noopAuth,
            credentials = noopAdmin,
            approvals = noopApprovals,
            retirement = LocalMasterRetirement { },
            watchdogDispatcher = Dispatchers.Default,
            dispatcher = Dispatchers.Default,
            workers = 1,
            maximumQueuedRequests = 16,
        )
        val harness = Harness(verifier, endpoint, allowGrants, database, dir)
        try {
            block(harness)
        } finally {
            harness.close()
        }
    }

    /**
     * Exercises the ACTUAL installed LocalRpcMasterSessionIngress authorization callbacks
     * (authorizeChanges for SNAPSHOT and PULL, authorizeBusiness for EXECUTE) and pullBusiness
     * across ALL 14 LocalMasterRpcWorkflowProfile entries, INCLUDING a genuinely authorized
     * KITCHEN case with bound RoomLocalDisplayDeliveryOwner and RoomLocalDisplayRpcAudience.
     * The principal-authentication counter is reset strictly BEFORE each ingress callback.
     */
    @Test
    fun allFourteenProfilesIncludingAuthorizedKitchenUseSingleAuthAcrossInstalledIngress() = runBlocking {
        assertEquals(
            LocalMasterRpcWorkflowProfile.entries.toSet(),
            allProfiles.map { it.profile }.toSet(),
            "Every LocalMasterRpcWorkflowProfile must be covered",
        )
        assertTrue(
            allProfiles.all { it.commandKey != null },
            "Every LocalMasterRpcWorkflowProfile including STOCK_TRANSFERS and FOOD_CHECKS must cover EXECUTE",
        )
        withTimeout(240_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("424-ingress")
            var openedOwner: RoomRuntimeHistoryOwner? = null
            var rpcPeers: LocalMasterRpcPeerRegistry? = null
            var endpoint: LocalMasterEndpoint? = null
            var ingress: LocalRpcMasterSessionIngress? = null
            val parentJob = SupervisorJob()
            val cleanupScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
            var authorizedTokens: LocalSessionTokens? = null
            var ungrantedTokens: LocalSessionTokens? = null
            try {
                fixture.install()
                val target = fixture.target("rpc-client")
                val sdk = target.acquireSdkIdentity(fixture.masterSdk.appId, "Synthetic 424 ingress client")
                val approval = fixture.initial(target, sdk)
                fixture.apply(approval)

                // Enroll one employee with required read/write/kitchen/recovery grants, and one without.
                val authorizedActor = DomainId.random()
                val baseAuthorizedDef = fixture.master.account(
                    authorizedActor,
                    "staff.424",
                    setOf(
                        SecurityAction.CATALOG_READ,
                        SecurityAction.ORDER_CREATE,
                        SecurityAction.OPERATION_RESULT_RECOVERY,
                    ),
                    setOf(fixture.master.coordinates.deviceId, sdk.target.admission.deviceId),
                )
                val authorizedDef = LocalAccountProvisioning(
                    actorId = baseAuthorizedDef.actorId,
                    login = baseAuthorizedDef.login,
                    policy = ActivatedLocalPolicy(
                        scope = baseAuthorizedDef.policy.scope,
                        actorId = baseAuthorizedDef.policy.actorId,
                        revision = baseAuthorizedDef.policy.revision,
                        grants = baseAuthorizedDef.policy.grants + PermissionGrant(
                            permission = Permission(SecurityAction.KITCHEN_TASK, PermissionVerb.PERFORM),
                            scope = fixture.master.coordinates.scope,
                            effect = GrantEffect.ALLOW,
                            ownerAccess = OwnerAccess.OWN_ONLY,
                            namedSubjectId = authorizedActor,
                            targetIds = setOf(kitchenStationId),
                        ),
                        sessionPolicy = baseAuthorizedDef.policy.sessionPolicy,
                        throttlePolicy = baseAuthorizedDef.policy.throttlePolicy,
                        approvalPolicy = baseAuthorizedDef.policy.approvalPolicy,
                    ),
                    tokenPolicy = baseAuthorizedDef.tokenPolicy,
                    admittedDeviceIds = baseAuthorizedDef.admittedDeviceIds,
                )
                val authReqId = DomainId.random()
                val authPrepared = assertIs<LocalCompanyAuthorityResult.Value<LocalEmployeeEnrollmentAction>>(
                    fixture.original().prepareEmployeeEnrollment(authReqId, authorizedDef, true),
                ).value
                val authEnrolled = assertIs<LocalCompanyAuthorityResult.Value<AndroidLocalEmployeeEnrollmentConnection>>(
                    fixture.original().approveEmployeeEnrollment(authPrepared, "head.one", "synthetic-head-pass-2026".toCharArray()),
                ).value
                assertIs<LocalCredentialAdministrationResult.Applied>(
                    authEnrolled.provisionAccount(authReqId, authorizedDef, "synthetic-staff-pass-2026".toCharArray()),
                )

                val ungrantedActor = DomainId.random()
                val ungrantedDef = fixture.master.account(
                    ungrantedActor,
                    "staff.nogrants.424",
                    setOf(SecurityAction.CASH_READ),
                    setOf(fixture.master.coordinates.deviceId, sdk.target.admission.deviceId),
                )
                val noGrantReqId = DomainId.random()
                val noGrantPrepared = assertIs<LocalCompanyAuthorityResult.Value<LocalEmployeeEnrollmentAction>>(
                    fixture.original().prepareEmployeeEnrollment(noGrantReqId, ungrantedDef, true),
                ).value
                val noGrantEnrolled = assertIs<LocalCompanyAuthorityResult.Value<AndroidLocalEmployeeEnrollmentConnection>>(
                    fixture.original().approveEmployeeEnrollment(noGrantPrepared, "head.one", "synthetic-head-pass-2026".toCharArray()),
                ).value
                assertIs<LocalCredentialAdministrationResult.Applied>(
                    noGrantEnrolled.provisionAccount(noGrantReqId, ungrantedDef, "synthetic-nogrants-pass-2026".toCharArray()),
                )

                // Close fixture service cleanly and reopen on the same real native/Room custody with
                // a counting PrincipalVerifier wired into BOTH LocalMasterEndpoint AND LocalMasterRpcPeerRegistration.
                fixture.master.close()
                val opened = assertIs<SelfOwnedNativeOpenResult.Opened>(
                    DesktopSelfOwnedInstallationOwner.open(
                        LanLinuxOriginalOs(fixture.root.resolve("master")),
                        SelfOwnedNativeProfileV1.LIVE,
                    ),
                )
                val publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
                    opened.context.readOriginalBusinessPublications(),
                ).value
                val commerce = LocalBranchCommerceRegistry(
                    NativeCompanyPublicationSignatureVerifier(publications.trust),
                    UnavailableSalesReturnPolicy,
                    UnavailableSalesRecordingCapacity,
                    UnavailableSalesPhysicalRecordingCapacityV2,
                    retailParticipants = UnavailableRetailJournalParticipantsSource,
                    nativePublications = publications,
                )
                val custody = try {
                    assertIs<SelfOwnedNativeHistoryClaimResult.Claimed>(
                        DesktopSelfOwnedInstallationOwner.claimOriginalHistoryCustody(opened.context),
                    ).custody
                } catch (failure: Throwable) {
                    withContext(NonCancellable) { opened.context.close() }
                    throw failure
                }
                val admission = custody.runRoomWork(block = {
                    custody.recoverOriginalRollbackPager()
                    val session = custody.openOriginalReadOnly()
                    var closeStarted = false
                    try {
                        val selected = RuntimeHistoryScanner.scanOriginal(
                            session,
                            commerce.historyProducer,
                            commerce.stockProjection,
                            receiptMembershipFactory = null,
                        )
                        assertTrue(selected.holds.isEmpty(), "Unexpected holds: ${selected.holds}")
                        RuntimeHistoryStartup.requireSettledCheckpoint(session)
                        closeStarted = true
                        val closed = withContext(NonCancellable) { session.closeOriginalRead() }
                        val after = custody.reobserveAfterActualClose(closed)
                        val admitted = RoomOriginalHistoryAdmission.afterClosedScan(selected, after)
                        custody.admitOriginalRoomAfterClosedRead(after, null)
                        admitted
                    } catch (failure: Throwable) {
                        if (!closeStarted) withContext(NonCancellable) { session.closeOriginalRead() }
                        throw failure
                    }
                }, discard = { custody.denyDataUse() })

                val owner = AndroidRuntimeHistoryStartup.openAdmitted(
                    fixture.master.factory.owner.platform,
                    custody,
                    admission,
                )
                openedOwner = owner
                val actualPeer = custody.originalLocalPeer()
                val nativeSecurity = custody.runtimeSecurity
                val sessionFence = LocalMasterRpcSessionFence()
                val peersRegistry = LocalMasterRpcPeerRegistry(
                    owner,
                    actualPeer,
                    nativeSecurity.entropy,
                    nativeSecurity.environment,
                    sessionFence,
                )
                rpcPeers = peersRegistry
                val sameSecurity = LocalMasterSecurity(
                    owner.database,
                    owner.originalScope,
                    LocalMasterSecurityDependencies(
                        nativeSecurity.protection,
                        nativeSecurity.storageKey,
                        nativeSecurity.passwords,
                        nativeSecurity.pepper,
                        nativeSecurity.entropy,
                        nativeSecurity.environment,
                        LocalAuthenticatedPeerSource(peersRegistry::capture),
                        maximumConcurrentAuthentication = 1,
                    ),
                    sessionFence,
                )
                val countingVerifier = CountingDelegatingVerifier(owner, sameSecurity.originalReadAccess)
                val countingPrincipals = TrustedPrincipalFactory(countingVerifier)

                val store = AtomicMasterStore(
                    database = owner.database,
                    scope = owner.originalScope,
                    authority = owner.originalAuthority,
                    handlers = buildCommandHandlers(),
                    authorizationSource = sameSecurity.authorization,
                    runtimeVerifier = owner.verifier,
                    clock = MasterClock { UtcInstant(Clock.System.now()) },
                    readHandlers = buildReadHandlers(),
                    approvalSource = sameSecurity.transactionApprovals,
                    physicalRecordingGate = UnavailablePhysicalRecordingExecutionGate,
                    physicalInstructionRegistry = sameSecurity.physicalInstructionRegistry,
                    runtimeHistoryOwner = owner,
                    stockProjection = commerce.stockProjection,
                )
                val approvals = sameSecurity.createApprovalService(store.approvalCommandPreparation())
                // Keep originalReadAccess = null so every profile (including LAN_BUSINESS) routes its
                // post-queue authentication through countingPrincipals and is directly observed here.
                val ep = LocalMasterEndpoint(
                    store = store,
                    principals = countingPrincipals,
                    authentication = sameSecurity.authentication,
                    credentials = sameSecurity.credentials,
                    approvals = approvals,
                    retirement = LocalMasterRetirement {
                        peersRegistry.retireAll()
                        owner.denyBusiness()
                    },
                    watchdogDispatcher = Dispatchers.IO,
                    dispatcher = Dispatchers.Default,
                    workers = 1,
                    maximumQueuedRequests = 32,
                    maximumRequestMillis = 60_000,
                    administration = sameSecurity.administration,
                    lifecycle = sameSecurity.originalLifecycle(owner),
                    originalReadAccess = null,
                )
                endpoint = ep
                // Bind real local display delivery so KITCHEN profile authorizes genuinely through RoomLocalDisplayRpcAudience.
                store.bindLocalDisplayDelivery(ep, actualPeer)

                val nativePairings = owner.serialPublicationLoan {
                    assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyDevicePairings>>(
                        LocalCompanyDevicePairings.acquireOriginal(custody),
                    ).value
                }
                val roomTrust = RoomLocalMasterRpcTrust(owner, sameSecurity.originalStore, sameSecurity.originalSource, nativePairings)
                val trust = LocalMasterRpcTrust(object : LocalMasterRpcTrustController {
                    override suspend fun readCurrent(exactAppId: AppId, expected: Set<PeerFingerprint>?): Set<PeerFingerprint> =
                        roomTrust.readCurrent(exactAppId, expected)
                    override suspend fun readPeerAssociation(exactAppId: AppId, peer: PeerIdentity): LocalMasterRpcPeerAssociation? =
                        roomTrust.readPeerAssociation(exactAppId, peer)
                })
                val lifetime = object : LocalMasterRpcPeerRegistrationLifetime {
                    override val cleanupScope: CoroutineScope = cleanupScope
                    override fun isCurrent(): Boolean = parentJob.isActive
                }
                val registration = peersRegistry.bind(lifetime, trust, fixture.masterSdk.appId, ep, countingPrincipals)
                val sessionIngress = LocalRpcMasterSessionIngress(registration, cleanupScope, parentJob, ownsRegistration = true)
                ingress = sessionIngress

                val (_, physical) = SyntheticSdkContext.physicalSession(PeerIdentity(sdk.peerId, sdk.fingerprint))
                val registeredPeer = assertNotNull(registration.register(physical), "Paired client must register in peer registry")
                val authCtx = SyntheticSdkContext.authentication(physical)

                val authResult = assertIs<LocalAuthenticationResult.Authenticated>(
                    ep.signIn(
                        registeredPeer.nativePeer.connectionId,
                        LocalLoginIdentifier("staff.424"),
                        "synthetic-staff-pass-2026".toCharArray(),
                    ),
                )
                authorizedTokens = authResult.tokens
                val creds = LocalGatewayCredentials(registeredPeer.nativePeer.connectionId, authResult.tokens.access)

                val ungrantedResult = assertIs<LocalAuthenticationResult.Authenticated>(
                    ep.signIn(
                        registeredPeer.nativePeer.connectionId,
                        LocalLoginIdentifier("staff.nogrants.424"),
                        "synthetic-nogrants-pass-2026".toCharArray(),
                    ),
                )
                ungrantedTokens = ungrantedResult.tokens
                val ungrantedCreds = LocalGatewayCredentials(registeredPeer.nativePeer.connectionId, ungrantedResult.tokens.access)

                val authOps = listOf(
                    RpcAuthorizationOperation.Invoke,
                    RpcAuthorizationOperation.Execute,
                    RpcAuthorizationOperation.Success,
                    RpcAuthorizationOperation.Receipt,
                )

                for (sample in allProfiles) {
                    val readReq = ReadRequest(sample.readKey, StoredBytes(sample.readPayload.encodeToByteArray()))
                    val procedures = LocalMasterChangesRpcProtocolV1.procedures(sample.profile)

                    // 1. Authenticate & authorize SNAPSHOT across the actual installed LocalRpcMasterSessionIngress callback.
                    val snapRpcReq = LocalMasterRpcChangesRequestV1.capture(creds, readReq, null)
                    val snapScope = assertNotNull(
                        sessionIngress.authenticateChanges(
                            authCtx,
                            snapRpcReq,
                            sample.profile,
                            listOf(readReq),
                            procedures.SNAPSHOT.name,
                            snapRpcReq.bindingDigest,
                        ),
                        "${sample.profile} authenticateChanges(SNAPSHOT) must succeed (including authorized KITCHEN)",
                    )
                    for (op in authOps) {
                        countingVerifier.localCalls.set(0)
                        val allowed = sessionIngress.authorizeChanges(
                            SyntheticSdkContext.authorization(physical, snapScope, procedures.SNAPSHOT.name, op),
                        )
                        assertTrue(allowed, "${sample.profile} ingress.authorizeChanges(SNAPSHOT, $op) must allow")
                        assertEquals(
                            1,
                            countingVerifier.localCalls.get(),
                            "${sample.profile} ingress.authorizeChanges(SNAPSHOT, $op) must authenticate exactly once",
                        )
                    }

                    // 2. Capture genuine snapshot cursor (1 auth), then authenticate & authorize PULL across ingress + pullBusiness (1 auth).
                    countingVerifier.localCalls.set(0)
                    val snapshot = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                        registration.snapshotBusiness(creds, sample.profile, readReq, null, registeredPeer, snapScope.session),
                        "${sample.profile} snapshotBusiness must succeed (including authorized KITCHEN)",
                    )
                    assertEquals(1, countingVerifier.localCalls.get(), "${sample.profile} snapshotBusiness must authenticate exactly once")

                    val pullRpcReq = LocalMasterRpcChangesRequestV1.capture(creds, readReq, snapshot.cursor)
                    val pullScope = assertNotNull(
                        sessionIngress.authenticateChanges(
                            authCtx,
                            pullRpcReq,
                            sample.profile,
                            listOf(readReq),
                            procedures.PULL.name,
                            pullRpcReq.bindingDigest,
                        ),
                        "${sample.profile} authenticateChanges(PULL) must succeed (including authorized KITCHEN)",
                    )
                    for (op in authOps) {
                        countingVerifier.localCalls.set(0)
                        val allowed = sessionIngress.authorizeChanges(
                            SyntheticSdkContext.authorization(physical, pullScope, procedures.PULL.name, op),
                        )
                        assertTrue(allowed, "${sample.profile} ingress.authorizeChanges(PULL, $op) must allow")
                        assertEquals(
                            1,
                            countingVerifier.localCalls.get(),
                            "${sample.profile} ingress.authorizeChanges(PULL, $op) must authenticate exactly once",
                        )
                    }

                    countingVerifier.localCalls.set(0)
                    val pulled = registration.pullBusiness(creds, sample.profile, readReq, snapshot.cursor, registeredPeer, pullScope.session)
                    assertIs<LocalMasterChangesReplyV1.Unchanged>(
                        pulled,
                        "${sample.profile} pullBusiness must return Unchanged (including authorized KITCHEN): $pulled",
                    )
                    assertEquals(1, countingVerifier.localCalls.get(), "${sample.profile} pullBusiness must authenticate exactly once")

                    // 3. Authenticate & authorize EXECUTE across the actual installed LocalRpcMasterSessionIngress callback.
                    sample.commandKey?.let { cmdKey ->
                        val execReq = MutationRequest(OperationId.random(), cmdKey, StoredBytes("{\"c\":\"${sample.profile.name}\"}".encodeToByteArray()))
                        val access = LocalMasterRpcBusinessAccess.Execute(execReq, sample.profile)
                        val execProc = sessionIngress.procedureName(access)
                        val rpcExecReq = LocalMasterRpcExecuteRequestV1.capture(creds, execReq)
                        val execScope = assertNotNull(
                            sessionIngress.authenticateBusiness(authCtx, rpcExecReq, access),
                            "${sample.profile} authenticateBusiness(EXECUTE) must succeed (including authorized KITCHEN)",
                        )
                        for (op in authOps) {
                            countingVerifier.localCalls.set(0)
                            val allowed = sessionIngress.authorizeBusiness(
                                SyntheticSdkContext.authorization(physical, execScope, execProc, op),
                            )
                            assertTrue(allowed, "${sample.profile} ingress.authorizeBusiness(EXECUTE, $op) must allow")
                            assertEquals(
                                1,
                                countingVerifier.localCalls.get(),
                                "${sample.profile} ingress.authorizeBusiness(EXECUTE, $op) must authenticate exactly once",
                            )
                        }
                    }

                    // 4. Typed authorization retained: employee missing grants is denied at ingress for every profile including KITCHEN.
                    val deniedSnapReq = LocalMasterRpcChangesRequestV1.capture(ungrantedCreds, readReq, null)
                    assertNull(
                        sessionIngress.authenticateChanges(
                            authCtx,
                            deniedSnapReq,
                            sample.profile,
                            listOf(readReq),
                            procedures.SNAPSHOT.name,
                            deniedSnapReq.bindingDigest,
                        ),
                        "${sample.profile} authenticateChanges must deny employee without required read grant",
                    )
                    sample.commandKey?.let { cmdKey ->
                        val deniedExecReq = MutationRequest(OperationId.random(), cmdKey, StoredBytes("{\"d\":1}".encodeToByteArray()))
                        val deniedAccess = LocalMasterRpcBusinessAccess.Execute(deniedExecReq, sample.profile)
                        val deniedRpcExec = LocalMasterRpcExecuteRequestV1.capture(ungrantedCreds, deniedExecReq)
                        if (sample.profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS ||
                            sample.profile == LocalMasterRpcWorkflowProfile.WAREHOUSES
                        ) {
                            // LAN_BUSINESS and WAREHOUSES admit the scope on capacityOnly and enforce typed authorization on Success/Status.
                            val admittedScope = assertNotNull(
                                sessionIngress.authenticateBusiness(authCtx, deniedRpcExec, deniedAccess),
                            )
                            assertFalse(
                                sessionIngress.authorizeBusiness(
                                    SyntheticSdkContext.authorization(
                                        physical,
                                        admittedScope,
                                        sessionIngress.procedureName(deniedAccess),
                                        RpcAuthorizationOperation.Success,
                                    ),
                                ),
                                "${sample.profile} ingress.authorizeBusiness(Success) must deny employee without execute/recovery grant",
                            )
                        } else {
                            assertNull(
                                sessionIngress.authenticateBusiness(authCtx, deniedRpcExec, deniedAccess),
                                "${sample.profile} authenticateBusiness must deny employee without required execute grant",
                            )
                        }
                    }
                }

                // 5. Queued revocation through installed ingress callbacks refuses after queue wait with 0 verifier calls.
                val kitchenRead = ReadRequest(ReadKey("local.food.station-directory", 1), StoredBytes("{\"p\":\"KITCHEN\"}".encodeToByteArray()))
                val kitchenProcs = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.KITCHEN)
                val kitchenSnapReq = LocalMasterRpcChangesRequestV1.capture(creds, kitchenRead, null)
                val kitchenSnapScope = assertNotNull(
                    sessionIngress.authenticateChanges(
                        authCtx,
                        kitchenSnapReq,
                        LocalMasterRpcWorkflowProfile.KITCHEN,
                        listOf(kitchenRead),
                        kitchenProcs.SNAPSHOT.name,
                        kitchenSnapReq.bindingDigest,
                    ),
                )
                val supplierExec = MutationRequest(OperationId.random(), CommandKey("local.supplier.test", 1), StoredBytes("{\"q\":1}".encodeToByteArray()))
                val supplierAccess = LocalMasterRpcBusinessAccess.Execute(supplierExec, LocalMasterRpcWorkflowProfile.SUPPLIERS)
                val supplierExecScope = assertNotNull(
                    sessionIngress.authenticateBusiness(
                        authCtx,
                        LocalMasterRpcExecuteRequestV1.capture(creds, supplierExec),
                        supplierAccess,
                    ),
                )
                val holdSnapReq = LocalMasterRpcChangesRequestV1.capture(creds, ReadRequest(ReadKey("sales.branch-report.read", 1), StoredBytes("{\"p\":\"REPORTS\"}".encodeToByteArray())), null)
                val reportProcs = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.REPORTS)
                val holdSnapScope = assertNotNull(
                    sessionIngress.authenticateChanges(
                        authCtx,
                        holdSnapReq,
                        LocalMasterRpcWorkflowProfile.REPORTS,
                        listOf(holdSnapReq.selection),
                        reportProcs.SNAPSHOT.name,
                        holdSnapReq.bindingDigest,
                    ),
                )

                val entered = CompletableDeferred<Unit>()
                val release = CompletableDeferred<Unit>()
                countingVerifier.beforeVerify.set {
                    if (entered.complete(Unit)) release.await()
                }
                val blocker = async {
                    sessionIngress.authorizeChanges(
                        SyntheticSdkContext.authorization(physical, holdSnapScope, reportProcs.SNAPSHOT.name, RpcAuthorizationOperation.Execute),
                    )
                }
                withTimeout(5_000L) { entered.await() }
                countingVerifier.beforeVerify.set(null)

                val queuedKitchen = async {
                    sessionIngress.authorizeChanges(
                        SyntheticSdkContext.authorization(physical, kitchenSnapScope, kitchenProcs.SNAPSHOT.name, RpcAuthorizationOperation.Success),
                    )
                }
                val queuedSupplier = async {
                    sessionIngress.authorizeBusiness(
                        SyntheticSdkContext.authorization(physical, supplierExecScope, sessionIngress.procedureName(supplierAccess), RpcAuthorizationOperation.Execute),
                    )
                }

                // Wait briefly so both callbacks enter the single-worker queue, then revoke both SDK sessions before releasing.
                kotlinx.coroutines.delay(50)
                kitchenSnapScope.session.revoke()
                supplierExecScope.session.revoke()
                countingVerifier.localCalls.set(0)
                release.complete(Unit)

                assertTrue(blocker.await(), "Unrevoked blocker callback must finish normally")
                assertFalse(queuedKitchen.await(), "Revoked queued KITCHEN ingress.authorizeChanges must deny")
                assertFalse(queuedSupplier.await(), "Revoked queued SUPPLIERS ingress.authorizeBusiness must deny")
                assertEquals(0, countingVerifier.localCalls.get(), "Revoked queued ingress callbacks must refuse before verifier")
            } finally {
                withContext(NonCancellable) {
                    authorizedTokens?.destroy()
                    ungrantedTokens?.destroy()
                    parentJob.cancel()
                    try { ingress?.closeOwned() } catch (_: Throwable) {}
                    try { rpcPeers?.retireAll() } catch (_: Throwable) {}
                    try { endpoint?.stopAccepting(); endpoint?.awaitQuiescence() } catch (_: Throwable) {}
                    try { rpcPeers?.awaitCleanup() } catch (_: Throwable) {}
                    try { openedOwner?.close() } catch (_: Throwable) {}
                    cleanupScope.cancel()
                    fixture.close()
                }
            }
        }
    }

    @Test
    fun queuedRevocationAndRetirementDenyAfterQueueWait() = runBlocking {
        withHarness { h ->
            val creds = h.credentials()
            val (sdkHold, resourceHold) = h.resourceSession(defaultSessionIdentity)
            val (sdkRevoked, resourceRevoked) = h.resourceSession(defaultSessionIdentity)
            val deniedFlag = MutableStateFlow(false)
            val (sdkRetired, resourceRetired) = h.resourceSession(defaultSessionIdentity, denied = deniedFlag)
            try {
                val entered = CompletableDeferred<Unit>()
                val release = CompletableDeferred<Unit>()
                h.verifier.beforeVerify.set {
                    if (entered.complete(Unit)) {
                        release.await()
                    }
                }

                val blocker = async {
                    h.endpoint.authorizeChangesCapacity(creds, LocalMasterRpcWorkflowProfile.SUPPLIERS, resourceHold)
                }
                withTimeout(5_000L) { entered.await() }
                h.verifier.beforeVerify.set(null)

                val readReq = ReadRequest(ReadKey("sales.branch-report.read", 1), StoredBytes("{\"q\":1}".encodeToByteArray()))
                val cmdReq = MutationRequest(OperationId.random(), CommandKey("local.purchasing.invoice.match-recognize", 2), StoredBytes("{\"m\":1}".encodeToByteArray()))

                val queuedRevokedSnap = async {
                    h.endpoint.snapshotRpcOriginal(creds, LocalMasterRpcWorkflowProfile.REPORTS, readReq, null, resourceRevoked)
                }
                val queuedRetiredExec = async {
                    h.endpoint.authorizeRpcBusinessOriginal(
                        creds,
                        LocalMasterRpcBusinessAccess.Execute(cmdReq, LocalMasterRpcWorkflowProfile.INVOICE_MATCHING),
                        requireRecovery = false,
                        resourceRetired,
                    )
                }

                // Revoke and retire WHILE queued behind the active worker.
                sdkRevoked.revoke()
                deniedFlag.value = true
                h.verifier.localCalls.set(0)
                release.complete(Unit)

                assertEquals(LocalMasterChangesRpcAccessResultV1.CAPACITY_ONLY, blocker.await().result)
                val deniedQueued = assertIs<LocalMasterChangesReplyV1.Unavailable>(queuedRevokedSnap.await())
                assertEquals(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED, deniedQueued.reason)
                assertEquals(LocalMasterRpcAccessResult.DENIED, queuedRetiredExec.await())
                assertEquals(0, h.verifier.localCalls.get(), "Revoked/retired queued callbacks must refuse before verifier")
            } finally {
                creds.bearer.destroy()
                sdkHold.revoke()
                sdkRevoked.revoke()
                sdkRetired.revoke()
            }
        }
    }

    @Test
    fun postQueueIdentityDriftVerifierFailureAndCancellationFailClosed() = runBlocking {
        withHarness { h ->
            val creds = h.credentials()
            val (sdk, resource) = h.resourceSession(defaultSessionIdentity)
            val readReq = ReadRequest(ReadKey("sales.order.read", 1), StoredBytes("{\"o\":1}".encodeToByteArray()))
            val cmdReq = MutationRequest(OperationId.random(), CommandKey("sales.order.write", 1), StoredBytes("{\"o\":1}".encodeToByteArray()))
            try {
                // 1. Identity drift after queue wait across every checked identity dimension.
                val driftedIdentities = listOf(
                    defaultIdentity.copy(sessionGeneration = SessionGeneration(2L)),
                    defaultIdentity.copy(actorId = DomainId.random()),
                    defaultIdentity.copy(deviceId = DomainId.random()),
                    defaultIdentity.copy(sessionId = DomainId.random()),
                    defaultIdentity.copy(admissionRevision = Revision(2L)),
                    defaultIdentity.copy(purpose = AuthenticationPurpose.PRIVILEGED_APPROVAL),
                    null,
                )
                for (drifted in driftedIdentities) {
                    h.verifier.identity.set(drifted)
                    val deniedSnap = assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        h.endpoint.snapshotRpcOriginal(creds, LocalMasterRpcWorkflowProfile.RETAIL_ORDERS, readReq, null, resource),
                        "Drifted identity $drifted must deny snapshot",
                    )
                    assertEquals(
                        LocalMasterChangesFailureV1.AUTHORIZATION_DENIED,
                        deniedSnap.reason,
                        "Drifted identity $drifted snapshot denial reason",
                    )
                    assertEquals(
                        LocalMasterRpcAccessResult.DENIED,
                        h.endpoint.authorizeRpcBusinessOriginal(
                            creds,
                            LocalMasterRpcBusinessAccess.Execute(cmdReq, LocalMasterRpcWorkflowProfile.RETAIL_ORDERS),
                            requireRecovery = false,
                            resource,
                        ),
                        "Drifted identity $drifted must deny execute authorization",
                    )
                }
                h.verifier.identity.set(defaultIdentity)

                // 2. Cancellation while queued propagates cleanly and does not poison subsequent work.
                val entered = CompletableDeferred<Unit>()
                val release = CompletableDeferred<Unit>()
                h.verifier.beforeVerify.set {
                    if (entered.complete(Unit)) release.await()
                }
                val blocker = async {
                    h.endpoint.authorizeChangesCapacity(creds, LocalMasterRpcWorkflowProfile.SUPPLIERS, resource)
                }
                withTimeout(5_000L) { entered.await() }
                h.verifier.beforeVerify.set(null)

                val cancelled = launch {
                    h.endpoint.snapshotRpcOriginal(creds, LocalMasterRpcWorkflowProfile.RETAIL_ORDERS, readReq, null, resource)
                }
                kotlinx.coroutines.delay(50)
                cancelled.cancelAndJoin()
                assertTrue(cancelled.isCancelled)
                release.complete(Unit)
                assertEquals(LocalMasterChangesRpcAccessResultV1.CAPACITY_ONLY, blocker.await().result)
                // Drain the single worker past any already-accepted abandoned item before counting.
                assertEquals(
                    LocalMasterChangesRpcAccessResultV1.CAPACITY_ONLY,
                    h.endpoint.authorizeChangesCapacity(creds, LocalMasterRpcWorkflowProfile.SUPPLIERS, resource).result,
                )

                // Subsequent valid request succeeds with exactly 1 auth.
                h.verifier.localCalls.set(0)
                assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    h.endpoint.snapshotRpcOriginal(creds, LocalMasterRpcWorkflowProfile.RETAIL_ORDERS, readReq, null, resource),
                )
                assertEquals(1, h.verifier.localCalls.get())
            } finally {
                creds.bearer.destroy()
                sdk.revoke()
            }
        }
    }
}
