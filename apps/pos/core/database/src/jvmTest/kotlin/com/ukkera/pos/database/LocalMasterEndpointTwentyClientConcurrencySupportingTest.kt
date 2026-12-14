package com.ukkera.pos.database

import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcApplicationSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * Verifies #714 / #298 / #198: default production queue & concurrency sizing on
 * [LocalMasterEndpoint] (default maximumQueuedRequests = 192) handles sustained bursts from
 * 20 concurrent LAN Client devices (20 distinct actors, devices, connections, and sessions)
 * performing simultaneous mixed writes and priority reads without artificial
 * SERVICE_BUSY / QUEUE_FULL rejections, while preserving exact durability and isolation.
 */
class LocalMasterEndpointTwentyClientConcurrencySupportingTest {

    @Test
    fun twentyConcurrentClientsMixedBurstCommitsWithZeroServiceBusy() = runBlocking {
        val fixture = StoreFixture()
        val releaseBarrier = CompletableDeferred<Unit>()
        val firstEntered = CompletableDeferred<Unit>()
        val writeCounter = AtomicInteger(0)

        val burstWriteHandler = object : MasterCommandHandler {
            override val key = CommandKey("qualification.twenty-client.write", 1)
            override val writableKinds = setOf("qualification.twenty-client")
            override val claimNamespaces = emptySet<String>()
            override fun normalize(input: StoredBytes): StoredBytes = input
            override suspend fun prepare(
                normalized: StoredBytes,
                view: CommandReadView,
                context: CommandContext,
            ): PreparedMutation {
                if (writeCounter.incrementAndGet() == 1) {
                    firstEntered.complete(Unit)
                    releaseBarrier.await()
                }
                val docId = DomainId(normalized.copyBytes().decodeToString())
                val document = AggregateKey("qualification.twenty-client", docId)
                return object : PreparedMutation() {
                    override val requirement = AuthorizationRequirement(
                        Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM),
                        view.scope,
                        ActionBinding(docId, Revision(0), context.semanticDigest, context.operationId, "twenty.client.write"),
                    )
                    override val affectedResources = setOf(
                        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, context.originalActorId),
                        RecoveryResourceKey(RecoveryResourceKind.STOCK, docId),
                    )
                    override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                        ProposedOutcome.Apply(
                            StoredBytes(docId.value.encodeToByteArray()),
                            listOf(AggregateChange(document, null, "twenty-client/v1", StoredBytes(docId.value.encodeToByteArray()))),
                        )
                }
            }
        }

        val burstReadHandler = object : MasterReadHandler {
            override val key = ReadKey("qualification.twenty-client.read", 1)
            override fun normalize(input: StoredBytes): StoredBytes = input
            override suspend fun prepare(
                normalized: StoredBytes,
                view: CommandReadView,
                context: ReadContext,
            ): PreparedRead = object : PreparedRead() {
                override val requirements = listOf(
                    AuthorizationRequirement(
                        Permission(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM),
                        view.scope,
                        null,
                    ),
                )
                override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes =
                    StoredBytes("${context.actorId.value}:${normalized.copyBytes().decodeToString()}".encodeToByteArray())
            }
        }

        data class ClientIdentity(
            val actorId: DomainId,
            val deviceId: DomainId,
            val connectionId: DomainId,
            val sessionId: DomainId,
            val tokenByte: Byte,
        )

        val clientCount = 20
        val writesPerClient = 3 // 60 concurrent writes (> old 32-slot queue!)
        val readsPerClient = 4 // 80 concurrent reads (> old 32-slot queue!)
        val clients = (1..clientCount).map { idx ->
            ClientIdentity(
                actorId = testId(400 + idx),
                deviceId = testId(500 + idx),
                connectionId = testId(600 + idx),
                sessionId = testId(700 + idx),
                tokenByte = (idx and 0x7F).toByte(),
            )
        }
        val byConnection = clients.associateBy { it.connectionId }
        val knownActors = clients.map { it.actorId }.toSet()

        val verifier = object : PrincipalVerifier {
            override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity? {
                val entry = byConnection[credentials.connectionId] ?: return null
                return VerifiedLocalIdentity(
                    actorId = entry.actorId,
                    scope = TEST_SCOPE,
                    deviceId = entry.deviceId,
                    sessionId = entry.sessionId,
                    sessionGeneration = SessionGeneration(1),
                    admissionRevision = Revision(1),
                    purpose = AuthenticationPurpose.INTERACTIVE,
                )
            }
            override suspend fun verifyCentral(credentials: CentralGatewayCredentials): VerifiedCentralIdentity? = null
            override suspend fun verifyDevice(credentials: DeviceGatewayCredentials): VerifiedDeviceIdentity? = null
            override suspend fun verifyService(credentials: ServiceGatewayCredentials): VerifiedServiceIdentity? = null
        }

        val multiClientAuth = TransactionAuthorizationSource { principal, view ->
            val state = view.aggregate(AUTH_KEY)?.payload?.copyBytes()?.decodeToString()
            if (principal.kind != PrincipalKind.LOCAL_EMPLOYEE || state == null || principal.subjectId !in knownActors) {
                null
            } else {
                AuthorizationSnapshot(
                    principal.subjectId,
                    principal.kind,
                    principal.scope,
                    principal.authenticationId,
                    principal.generation,
                    principal.deviceId,
                    principal.admissionRevision,
                    Revision(1),
                    accountEnabled = true,
                    sessionActive = true,
                    deviceAdmitted = true,
                    authenticationPurpose = AuthenticationPurpose.INTERACTIVE,
                    grants = listOf(
                        PermissionGrant(Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM), TEST_SCOPE, GrantEffect.ALLOW),
                        PermissionGrant(Permission(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM), TEST_SCOPE, GrantEffect.ALLOW),
                        PermissionGrant(Permission(SecurityAction.OPERATION_RESULT_RECOVERY, PermissionVerb.PERFORM), TEST_SCOPE, GrantEffect.ALLOW),
                    ),
                )
            }
        }

        try {
            fixture.seed()
            val store = AtomicMasterStore(
                fixture.database,
                TEST_SCOPE,
                TEST_AUTHORITY,
                listOf(burstWriteHandler),
                multiClientAuth,
                fixture.runtime,
                MasterClock { fixture.clockValue },
                readHandlers = listOf(burstReadHandler),
            )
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
            // Uses production default maximumQueuedRequests (192) with workers = 1 to match
            // RoomSelfOwnedMasterComposition's single-writer priority-read architecture.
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
                maximumRequestMillis = 30_000,
            )

            // Hold the first write so all 20 clients enqueue simultaneously past the old 32-slot ceiling.
            val firstClient = clients.first()
            val firstWrite = async(Dispatchers.Default) {
                val creds = LocalGatewayCredentials(firstClient.connectionId, OpaqueCredential(ByteArray(32) { firstClient.tokenByte }))
                endpoint.execute(
                    creds,
                    MutationRequest(OperationId.random(), burstWriteHandler.key, StoredBytes(DomainId.random().value.encodeToByteArray())),
                )
            }
            firstEntered.await()

            val totalBurstJobs = (clientCount * writesPerClient - 1) + (clientCount * readsPerClient)
            val enteredCount = AtomicInteger(0)
            val allSubmitted = CompletableDeferred<Unit>()
            val writeJobs = clients.flatMapIndexed { clientIdx, entry ->
                val countForClient = if (clientIdx == 0) writesPerClient - 1 else writesPerClient
                (1..countForClient).map {
                    async(Dispatchers.Default) {
                        val creds = LocalGatewayCredentials(entry.connectionId, OpaqueCredential(ByteArray(32) { entry.tokenByte }))
                        if (enteredCount.incrementAndGet() == totalBurstJobs) allSubmitted.complete(Unit)
                        endpoint.execute(
                            creds,
                            MutationRequest(OperationId.random(), burstWriteHandler.key, StoredBytes(DomainId.random().value.encodeToByteArray())),
                        )
                    }
                }
            }
            val readJobs = clients.flatMap { entry ->
                (1..readsPerClient).map { readIdx ->
                    async(Dispatchers.Default) {
                        val creds = LocalGatewayCredentials(entry.connectionId, OpaqueCredential(ByteArray(32) { entry.tokenByte }))
                        val payload = "read-${entry.deviceId.value}-$readIdx"
                        val expected = "${entry.actorId.value}:$payload"
                        if (enteredCount.incrementAndGet() == totalBurstJobs) allSubmitted.complete(Unit)
                        expected to endpoint.read(creds, ReadRequest(burstReadHandler.key, StoredBytes(payload.encodeToByteArray())))
                    }
                }
            }

            // Deterministically wait until all 139 burst coroutines are launched and queued behind
            // the held firstWrite before releasing the barrier.
            allSubmitted.await()
            repeat(5) { yield() }
            releaseBarrier.complete(Unit)

            val allWriteReplies = listOf(firstWrite.await()) + writeJobs.awaitAll()
            val allReadReplies = readJobs.awaitAll()

            val expectedWrites = clientCount * writesPerClient
            assertEquals(expectedWrites, allWriteReplies.size)
            val busyWrites = allWriteReplies.count { it is MutationReply.Deferred && it.reason == DeferredReason.SERVICE_BUSY }
            assertEquals(0, busyWrites, "Expected zero SERVICE_BUSY under 20-client burst of $expectedWrites writes")
            assertTrue(
                allWriteReplies.all { it is MutationReply.Recorded && it.committed },
                "Every write from 20 concurrent clients must commit cleanly, got: ${allWriteReplies.filterNot { it is MutationReply.Recorded && it.committed }}",
            )
            assertEquals(expectedWrites.toLong(), fixture.count("operation_result"))

            val expectedReads = clientCount * readsPerClient
            assertEquals(expectedReads, allReadReplies.size)
            allReadReplies.forEach { (expectedResponse, reply) ->
                val data = assertIs<ReadReply.Data>(
                    reply,
                    "Expected zero read SERVICE_BUSY under 20-client burst of $expectedReads reads, got $reply",
                )
                assertEquals(expectedResponse, data.payload.copyBytes().decodeToString())
            }

            endpoint.stopAccepting()
            endpoint.awaitQuiescence()
        } finally {
            fixture.close()
        }
    }

    @Test
    fun twentyConcurrentClientSessionsRetainedAndSelectivelyInvalidatedInRpcSessionFence() = runBlocking {
        val fence = LocalMasterRpcSessionFence()
        val originToken = Any()
        fence.bind(originToken)
        val epoch = assertNotNull(fence.captureSessionEpoch(originToken))

        val sessions = (1..20).map { idx ->
            val actorId = testId(800 + idx)
            val deviceId = testId(850 + idx)
            val sessionId = testId(900 + idx)
            val fpChar = ('a' + (idx - 1))
            // Canonical 256-bit RFC 4648 Base32 (52 chars; final char's low 4 padding bits must be 0, e.g. 'a')
            val fp = PeerFingerprint("p2f1-" + fpChar.toString().repeat(51) + "a")
            val identity = LocalMasterRpcSessionIdentity(
                scope = TEST_SCOPE,
                actorId = actorId,
                deviceId = deviceId,
                sessionId = sessionId,
                generation = SessionGeneration(1),
                admissionRevision = Revision(1),
                purpose = AuthenticationPurpose.INTERACTIVE,
            )
            val sdkSession = RpcApplicationSession(fp, actorId.value, sessionId.value, 60.seconds)
            assertTrue(
                fence.retainResourceApplicationSession(originToken, epoch, sdkSession, identity),
                "Client #$idx resource session must retain cleanly in LocalMasterRpcSessionFence",
            )
            identity to sdkSession
        }

        // All 20 concurrent client sessions are active simultaneously.
        assertEquals(20, sessions.count { it.second.isActive })

        // Policy invalidation for client #7 cuts ONLY client #7's resource session; the other 19 stay active!
        val targetActor = sessions[6].first.actorId
        fence.beforeProtectedWrite(LocalMasterRpcSessionInvalidation.Policy(TEST_SCOPE, targetActor))
        assertFalse(sessions[6].second.isActive, "Policy-updated client #7 resource session must be cut")
        sessions.forEachIndexed { idx, (_, sdkSession) ->
            if (idx != 6) {
                assertTrue(sdkSession.isActive, "Unrelated client #${idx + 1} session must remain active")
            }
        }

        // Verify 8-slot auth concurrency budget is accepted by LocalMasterSecurityDependencies
        val authDeps = LocalMasterSecurityDependencies(
            protection = UnavailableDeviceProtectedLocalStorage,
            storageKey = ProtectedStorageKeyReference(testId(990)),
            passwords = object : LocalPasswordHasher {
                override suspend fun create(password: CharArray, binding: CredentialBinding, pepperReference: ProtectedPepperReference) =
                    PasswordHashingResult.Unavailable(PasswordFailure.PROVIDER_UNAVAILABLE)
                override suspend fun verify(password: CharArray, expectedBinding: CredentialBinding, record: PasswordHashRecord) =
                    PasswordVerificationResult.Unavailable(PasswordFailure.PROVIDER_UNAVAILABLE)
            },
            pepperReference = ProtectedPepperReference(testId(991)),
            entropy = LocalAuthenticationEntropy { it.fill(1) },
            environment = LocalAuthenticationEnvironment { null },
            peers = LocalAuthenticatedPeerSource { null },
            maximumConcurrentAuthentication = 8,
        )
        assertEquals(8, authDeps.maximumConcurrentAuthentication)

        // Clean up remaining SDK sessions
        sessions.forEach { (_, s) -> if (s.isActive) s.revoke() }
    }
}
