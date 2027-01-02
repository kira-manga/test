package com.ukkera.pos.rpc

import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.DeferredReason
import com.ukkera.pos.database.LocalMasterChangeCursorV1
import com.ukkera.pos.database.LocalMasterChangesFailureV1
import com.ukkera.pos.database.LocalMasterChangesReplyV1
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.LookupReply
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.ReadFailure
import com.ukkera.pos.database.ReadKey
import com.ukkera.pos.database.ReadReply
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.rpc.independent.physicalsession.physicalSessionFixture
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalAuthenticationDenial
import com.ukkera.pos.security.LocalAuthenticationObservation
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalDevicePairingSdkOriginal
import com.ukkera.pos.security.LocalEmployeePrincipal
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionView
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.LocalSignOutResult
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcApplicationSession
import dev.p2pkit.rpc.RpcAuthorizationContext
import dev.p2pkit.rpc.RpcAuthorizationOperation
import dev.p2pkit.rpc.RpcAuthorizationScope
import dev.p2pkit.rpc.RpcCallContext
import dev.p2pkit.rpc.RpcPhysicalSession
import dev.p2pkit.rpc.RpcPhysicalSessionClosure
import dev.p2pkit.rpc.RpcReply
import dev.p2pkit.rpc.RpcRequestId
import dev.p2pkit.rpc.RpcTrustPurpose
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/**
 * Wave 19A unit tests covering:
 * 1. V1 authentication tombstone reclamation past 256 exchanges on a persistent physical session.
 * 2. Solo Mode (`isRemoteSignInAllowed = false`) blocking LOGIN & REFRESH before slot allocation,
 *    plus defense-in-depth handler denial on mid-exchange toggle.
 * 3. `RetainedRpcOperationQueue` delivering committed replies when the socket drops after decode
 *    while the owner is still open, and failing closed when the owner is explicitly retired.
 * 4. Mid-flight disconnect / retired client returning typed Unavailable / STORAGE_UNCERTAIN
 *    from `LocalRpcRemoteDirectoryClient` and `LocalRpcRemoteAuthenticationService`.
 * 5. Fail-closed exception boundary in `LocalRpcMasterAuthenticationIngress.authorize`.
 */
class Wave19LocalRpcHardeningTest {
    private val testLan = OrganizationLan(
        allowedSubnets = listOf("10.78.0.0/24"),
        interfaceName = "pos-w19-fixture",
        localAddress = "10.78.0.1",
        listenPort = 0,
    )

    private class FakeAuthPeer(
        override val connectionId: DomainId = DomainId.random(),
        override val scope: BranchScope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random()),
        override val deviceId: DomainId = DomainId.random(),
        var current: Boolean = true,
    ) : AuthenticationIngressPeer {
        override fun isCurrent(): Boolean = current
    }

    private class FakeAuthRegistration(
        val peer: FakeAuthPeer = FakeAuthPeer(),
    ) : AuthenticationIngressRegistration {
        var registerCalls = 0
        var revokeCalls = 0
        var signInCalls = 0
        var refreshCalls = 0
        var throwOnAuthorizeCheck = false

        override fun retireAll() = Unit
        override suspend fun awaitSessionRevocation() = Unit
        override suspend fun revokeApplicationSession(session: RpcApplicationSession) {
            revokeCalls++
            session.revoke()
        }
        override suspend fun captureSessionEpoch(): Any = Unit
        override suspend fun registerAuthenticationExchange(
            session: RpcApplicationSession,
            physical: RpcPhysicalSession,
        ): AuthenticationIngressPeer {
            registerCalls++
            return peer
        }
        override fun currentHistoryGeneration(): Long = 1L
        override fun observeMonotonicMoment(): LocalAuthenticationObservation? = null
        override suspend fun isAuthenticationExchangeResultCurrent(
            peer: AuthenticationIngressPeer,
            session: RpcApplicationSession,
        ): Boolean {
            if (throwOnAuthorizeCheck) throw RuntimeException("simulated-authorize-check-boom")
            return session.isActive
        }
        override suspend fun prepareAuthenticationExchangeResult(
            session: RpcApplicationSession,
            peer: AuthenticationIngressPeer,
            view: LocalSessionView,
        ): Boolean = true
        override suspend fun completeAuthenticationExchangeResult(
            session: RpcApplicationSession,
            peer: AuthenticationIngressPeer,
            principal: LocalEmployeePrincipal,
        ): Boolean = true
        override suspend fun authenticateLocal(credentials: LocalGatewayCredentials): LocalEmployeePrincipal? {
            if (throwOnAuthorizeCheck) throw RuntimeException("simulated-principal-check-boom")
            return null
        }
        override suspend fun signIn(
            connectionId: DomainId,
            login: LocalLoginIdentifier,
            password: CharArray,
            explicitDeviceMove: Boolean,
        ): LocalAuthenticationResult {
            signInCalls++
            return LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED)
        }
        override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult {
            refreshCalls++
            return LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED)
        }
        override suspend fun current(credentials: LocalGatewayCredentials, settled: Boolean): LocalSessionViewResult =
            LocalSessionViewResult.Denied
        override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult =
            LocalSignOutResult.Revoked
    }

    @Test
    fun v1AuthTombstoneReclamationAllowsPast256ExchangesWithoutPhysicalClosure() = runTest {
        physicalSessionFixture { f ->
            val parentJob = SupervisorJob()
            val cleanupScope = CoroutineScope(parentJob + Dispatchers.Default)
            val clock = TestTimeSource()
            val reg = FakeAuthRegistration()
            val ingress = LocalRpcMasterAuthenticationIngress(
                registration = reg,
                cleanupScope = cleanupScope,
                parent = parentJob,
                ownsRegistration = false,
                startOwnCleanupJob = false,
                isRemoteSignInAllowed = { true },
                timeSource = clock,
                v1ExchangeLifetime = 120.seconds,
                v1TombstoneGrace = 30.seconds,
            )
            try {
                assertEquals(RpcPhysicalSessionClosure.Open, f.sdkA.capability.closure.value)
                val allocatedScopes = mutableListOf<RpcAuthorizationScope>()
                // Fill all 256 v1 issuing slots on a single persistent physical session.
                repeat(256) { index ->
                    val req = LocalRpcAuthenticationRequest(
                        exchangeId = DomainId.random().value,
                        action = LocalRpcAuthenticationAction.LOGIN,
                        login = "cashier.one",
                        password = "secret-password".toCharArray(),
                    )
                    val scope = ingress.authenticateForTest(
                        authenticationExchangeProcedure.version,
                        f.authenticationData(f.sdkA.capability),
                        req,
                    )
                    assertNotNull(scope, "Slot $index should be admitted")
                    allocatedScopes += scope
                }
                assertEquals(256, ingress.activeEntryCountForTest())

                // 257th exchange is refused while all 256 are still active.
                val overflowActive = ingress.authenticateForTest(
                    authenticationExchangeProcedure.version,
                    f.authenticationData(f.sdkA.capability),
                    LocalRpcAuthenticationRequest(
                        exchangeId = DomainId.random().value,
                        action = LocalRpcAuthenticationAction.LOGIN,
                        login = "cashier.one",
                        password = "secret-password".toCharArray(),
                    ),
                )
                assertNull(overflowActive, "257th exchange must be refused while 256 slots are active")

                // Expire/revoke all 256 sessions while the physical TCP session stays Open.
                allocatedScopes.forEach { it.session.revoke() }
                assertEquals(RpcPhysicalSessionClosure.Open, f.sdkA.capability.closure.value)

                // First reap records expiredAt and revokes, holding entries during the 30s dedup grace.
                ingress.reapPeriodic()
                assertEquals(256, ingress.activeEntryCountForTest())

                clock += 29.seconds
                ingress.reapPeriodic()
                assertEquals(256, ingress.activeEntryCountForTest(), "Entries must remain held within dedup grace")

                // Past the 30s dedup grace, v1 tombstones are reclaimed even though physical session is still Open.
                clock += 2.seconds
                ingress.reapPeriodic()
                assertEquals(0, ingress.activeEntryCountForTest(), "Expired v1 tombstones must be reclaimed after grace")
                assertEquals(RpcPhysicalSessionClosure.Open, f.sdkA.capability.closure.value)

                // Exchanges #257..#300 succeed cleanly on the same persistent physical connection!
                repeat(44) { idx ->
                    val scope = ingress.authenticateForTest(
                        authenticationExchangeProcedure.version,
                        f.authenticationData(f.sdkA.capability),
                        LocalRpcAuthenticationRequest(
                            exchangeId = DomainId.random().value,
                            action = LocalRpcAuthenticationAction.LOGIN,
                            login = "cashier.one",
                            password = "secret-password".toCharArray(),
                        ),
                    )
                    assertNotNull(scope, "Post-reclamation exchange #$idx must succeed")
                }
                assertEquals(44, ingress.activeEntryCountForTest())
            } finally {
                ingress.closeOwned()
                parentJob.cancelAndJoin()
            }
        }
    }

    @Test
    fun soloModeBlocksLoginAndRefreshBeforeSlotAllocationAndInHandlerDefenseInDepth() = runTest {
        physicalSessionFixture { f ->
            val parentJob = SupervisorJob()
            val cleanupScope = CoroutineScope(parentJob + Dispatchers.Default)
            val reg = FakeAuthRegistration()
            var remoteAllowed = false
            val ingress = LocalRpcMasterAuthenticationIngress(
                registration = reg,
                cleanupScope = cleanupScope,
                parent = parentJob,
                ownsRegistration = false,
                startOwnCleanupJob = false,
                isRemoteSignInAllowed = { remoteAllowed },
            )
            try {
                // 1. Solo Mode blocks LOGIN before allocating any v1 entry or calling registration.
                val loginScope = ingress.authenticateForTest(
                    authenticationExchangeProcedure.version,
                    f.authenticationData(f.sdkA.capability),
                    LocalRpcAuthenticationRequest(
                        exchangeId = DomainId.random().value,
                        action = LocalRpcAuthenticationAction.LOGIN,
                        login = "remote.user",
                        password = "secret-password".toCharArray(),
                    ),
                )
                assertNull(loginScope, "Solo Mode must block LOGIN in authenticate before allocating a slot")
                assertEquals(0, ingress.activeEntryCountForTest())
                assertEquals(0, reg.registerCalls)

                // 2. Solo Mode blocks REFRESH before allocating any v1 entry or calling registration.
                val refreshScope = ingress.authenticateForTest(
                    authenticationExchangeProcedure.version,
                    f.authenticationData(f.sdkA.capability),
                    LocalRpcAuthenticationRequest(
                        exchangeId = DomainId.random().value,
                        action = LocalRpcAuthenticationAction.REFRESH,
                        bearer = ByteArray(52) { 7 },
                    ),
                )
                assertNull(refreshScope, "Solo Mode must block REFRESH in authenticate before allocating a slot")
                assertEquals(0, ingress.activeEntryCountForTest())
                assertEquals(0, reg.registerCalls)

                // 3. Defense-in-depth: if Solo Mode toggles AFTER authenticate admitted REFRESH,
                //    exchangeOwned still blocks REFRESH without calling registration.refresh().
                remoteAllowed = true
                val exchangeId = DomainId.random().value
                val bearer = ByteArray(52) { 9 }
                val admitted = ingress.authenticateForTest(
                    authenticationExchangeProcedure.version,
                    f.authenticationData(f.sdkA.capability),
                    LocalRpcAuthenticationRequest(
                        exchangeId = exchangeId,
                        action = LocalRpcAuthenticationAction.REFRESH,
                        bearer = bearer.copyOf(),
                    ),
                )
                assertNotNull(admitted)
                assertEquals(1, ingress.activeEntryCountForTest())

                remoteAllowed = false
                val reply = ingress.exchangeForTest(
                    authenticationExchangeProcedure.version,
                    f.handlerData(scope = admitted, physical = f.sdkA.capability),
                    LocalRpcAuthenticationRequest(
                        exchangeId = exchangeId,
                        action = LocalRpcAuthenticationAction.REFRESH,
                        bearer = bearer.copyOf(),
                    ),
                )
                val success = assertIs<RpcReply.Success<LocalRpcAuthenticationResponse>>(reply)
                assertEquals(
                    LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED),
                    success.value.authenticationResult(),
                )
                assertEquals(0, reg.refreshCalls, "Handler must not invoke refresh() when Solo Mode toggled on")
            } finally {
                ingress.closeOwned()
                parentJob.cancelAndJoin()
            }
        }
    }

    @Test
    fun authorizeFailsClosedWhenUnderlyingCheckThrows() = runTest {
        physicalSessionFixture { f ->
            val parentJob = SupervisorJob()
            val cleanupScope = CoroutineScope(parentJob + Dispatchers.Default)
            val reg = FakeAuthRegistration()
            val ingress = LocalRpcMasterAuthenticationIngress(
                registration = reg,
                cleanupScope = cleanupScope,
                parent = parentJob,
                ownsRegistration = false,
                startOwnCleanupJob = false,
            )
            try {
                val scope = assertNotNull(
                    ingress.authenticateForTest(
                        authenticationExchangeProcedure.version,
                        f.authenticationData(f.sdkA.capability),
                        LocalRpcAuthenticationRequest(
                            exchangeId = DomainId.random().value,
                            action = LocalRpcAuthenticationAction.LOGIN,
                            login = "cashier.one",
                            password = "secret-password".toCharArray(),
                        ),
                    ),
                )
                // Simulate unexpected exception during peer currentness check.
                val failingPeer = object : AuthenticationIngressPeer {
                    override val connectionId: DomainId = DomainId.random()
                    override val scope: BranchScope = reg.peer.scope
                    override val deviceId: DomainId = reg.peer.deviceId
                    override fun isCurrent(): Boolean = throw IllegalStateException("simulated-boom")
                }
                fun authzCtx(scopeVal: RpcAuthorizationScope): RpcAuthorizationContext {
                    val reqIdCtor = RpcRequestId::class.java.getDeclaredConstructor(String::class.java)
                        .apply { isAccessible = true }
                    val reqId = reqIdCtor.newInstance(DomainId.random().value)
                    val ctor = RpcAuthorizationContext::class.java.getDeclaredConstructor(
                        dev.p2pkit.core.PeerIdentity::class.java,
                        RpcRequestId::class.java,
                        String::class.java,
                        Int::class.javaPrimitiveType,
                        String::class.java,
                        RpcAuthorizationScope::class.java,
                        RpcAuthorizationOperation::class.java,
                        RpcPhysicalSession::class.java,
                        RpcPhysicalSession::class.java,
                    ).apply { isAccessible = true }
                    return ctor.newInstance(
                        f.sdkA.capability.peer,
                        reqId,
                        authenticationExchangeProcedure.name,
                        authenticationExchangeProcedure.version,
                        "w19-host",
                        scopeVal,
                        RpcAuthorizationOperation.Execute,
                        f.sdkA.capability,
                        f.sdkA.capability,
                    )
                }
                val ctx = authzCtx(scope)
                // Normal authorize succeeds.
                assertTrue(ingress.authorizeForTest(authenticationExchangeProcedure.version, ctx))

                // If the peer's isCurrent throws, authorize catches and returns false instead of propagating.
                val throwingReg = object : AuthenticationIngressRegistration by reg {
                    override suspend fun registerAuthenticationExchange(
                        session: RpcApplicationSession,
                        physical: RpcPhysicalSession,
                    ): AuthenticationIngressPeer = object : AuthenticationIngressPeer {
                        var calls = 0
                        override val connectionId: DomainId = failingPeer.connectionId
                        override val scope: BranchScope = failingPeer.scope
                        override val deviceId: DomainId = failingPeer.deviceId
                        override fun isCurrent(): Boolean {
                            calls++
                            if (calls > 3) throw IllegalStateException("simulated-authorize-boom")
                            return true
                        }
                    }
                }
                val throwingIngress = LocalRpcMasterAuthenticationIngress(
                    registration = throwingReg,
                    cleanupScope = cleanupScope,
                    parent = parentJob,
                    ownsRegistration = false,
                    startOwnCleanupJob = false,
                )
                try {
                    val scope2 = assertNotNull(
                        throwingIngress.authenticateForTest(
                            authenticationExchangeProcedure.version,
                            f.authenticationData(f.sdkA.capability),
                            LocalRpcAuthenticationRequest(
                                exchangeId = DomainId.random().value,
                                action = LocalRpcAuthenticationAction.LOGIN,
                                login = "cashier.one",
                                password = "secret-password".toCharArray(),
                            ),
                        ),
                    )
                    val ctx2 = authzCtx(scope2)
                    assertFalse(
                        throwingIngress.authorizeForTest(authenticationExchangeProcedure.version, ctx2),
                        "authorize must fail closed (false) instead of throwing",
                    )
                } finally {
                    throwingIngress.closeOwned()
                }
            } finally {
                ingress.closeOwned()
                parentJob.cancelAndJoin()
            }
        }
    }

    @Test
    fun retainedRpcOperationQueueDeliversCommittedReplyAfterSocketDropUnlessOwnerExplicitlyClosed() = runTest {
        val gate = Mutex()
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Default)
        val queue = RetainedRpcOperationQueue(gate, scope, maxConcurrent = 2)
        try {
            var socketConnected = true
            var ownerOpen = true
            val workerEntered = CompletableDeferred<Unit>()
            val releaseReply = CompletableDeferred<Unit>()
            var destroyedCount = 0

            // Case 1: Socket drops mid-flight AFTER reply decoded, while owner is NOT explicitly closed.
            val deferred = async {
                queue.execute(
                    isCurrentLocked = { socketConnected && ownerOpen },
                    canDeliverResultLocked = { ownerOpen },
                    prepareInputLocked = { "req-1" },
                    destroyInput = {},
                    destroyResult = { destroyedCount++ },
                    unavailable = { "UNAVAILABLE" },
                    busy = { "BUSY" },
                ) { _, operation ->
                    workerEntered.complete(Unit)
                    releaseReply.await()
                    queue.completeWorker(
                        operation = operation,
                        value = "COMMITTED_ROTATED_TOKENS",
                        failure = null,
                        isStillCurrentLocked = { ownerOpen },
                    )
                }
            }
            workerEntered.await()
            // TCP socket drops before worker completes post-decode delivery!
            socketConnected = false
            releaseReply.complete(Unit)

            assertEquals("COMMITTED_ROTATED_TOKENS", deferred.await())
            assertEquals(0, destroyedCount)

            // Case 2: Owner IS explicitly closed/denied mid-flight -> delivery is refused and result destroyed.
            socketConnected = true
            ownerOpen = true
            val workerEntered2 = CompletableDeferred<Unit>()
            val releaseReply2 = CompletableDeferred<Unit>()
            supervisorScope {
                val deferred2 = async {
                    queue.execute(
                        isCurrentLocked = { socketConnected && ownerOpen },
                        canDeliverResultLocked = { ownerOpen },
                        prepareInputLocked = { "req-2" },
                        destroyInput = {},
                        destroyResult = { destroyedCount++ },
                        unavailable = { "UNAVAILABLE" },
                        busy = { "BUSY" },
                    ) { _, operation ->
                        workerEntered2.complete(Unit)
                        releaseReply2.await()
                        queue.completeWorker(
                            operation = operation,
                            value = "SHOULD_NOT_ESCAPE",
                            failure = null,
                            isStillCurrentLocked = { ownerOpen },
                        )
                    }
                }
                workerEntered2.await()
                ownerOpen = false
                releaseReply2.complete(Unit)

                assertFailsWith<IllegalStateException> { deferred2.await() }
            }
            assertEquals(1, destroyedCount, "Result must be destroyed when owner is explicitly closed/denied")
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun midFlightDisconnectReturnsTypedUnavailableFromDirectoryAndAuthClients() = runTest {
        val appJob = SupervisorJob()
        val appScope = CoroutineScope(appJob + Dispatchers.Default)
        val trustStore = LocalRpcPinnedTrustStore(
            expectedAppId = AppId("com.ukkera.pos.w19"),
            allowedPurposes = setOf(RpcTrustPurpose.SelectedHosts),
            fingerprintsProvider = { setOf(PeerFingerprint("p2f1-" + "e".repeat(51) + "a")) },
        )
        val owner = LocalRpcOriginalClientOwner(
            applicationScope = appScope,
            parent = appJob,
            source = object : LocalRpcOriginalClientSource {
                override suspend fun recoverOriginal(): LocalDevicePairingSdkOriginal = error("unused")
                override suspend fun close() = Unit
            },
            platform = { error("unused") },
            lan = testLan,
            trustStore = trustStore,
            onConfirmedClose = {},
        )
        val bearer = OpaqueCredential(ByteArray(52) { 5 })
        try {
            val authService = LocalRpcRemoteAuthenticationService(owner, DomainId.random())
            val directory = LocalRpcRemoteDirectoryClient(
                owner = owner,
                authentication = authService,
                profile = LocalMasterRpcWorkflowProfile.SUPPLIERS,
            )
            val credentials = LocalGatewayCredentials(authService.connectionId, bearer)
            val opId = OperationId(DomainId.random().value)
            val zeroDigest = PayloadDigest("0".repeat(64))

            // Close owner to force retired state; every directory & auth method must return
            // typed Unavailable / STORAGE_UNCERTAIN rather than throwing IllegalStateException.
            owner.close()

            val readReply = directory.read(credentials, ReadRequest(ReadKey("sales.food.read", 1), StoredBytes(ByteArray(0))))
            assertEquals(ReadFailure.STORAGE_UNCERTAIN, assertIs<ReadReply.Unavailable>(readReply).reason)

            val execReply = directory.execute(
                credentials,
                MutationRequest(
                    operationId = opId,
                    command = CommandKey("sales.food.open", 1),
                    payload = StoredBytes(ByteArray(0)),
                ),
            )
            assertIs<MutationReply.Deferred>(execReply).also {
                assertEquals(opId, it.operationId)
                assertEquals(DeferredReason.STORAGE_UNCERTAIN, it.reason)
            }

            val lookupReply = directory.lookup(
                credentials,
                OperationIdentity(
                    branchId = DomainId.random(),
                    operationId = opId,
                    originalActorId = DomainId.random(),
                    semanticDigestVersion = 1,
                    semanticSha256 = zeroDigest.value,
                ),
            )
            assertIs<LookupReply.Deferred>(lookupReply).also {
                assertEquals(opId, it.operationId)
                assertEquals(DeferredReason.STORAGE_UNCERTAIN, it.reason)
            }

            val snapReply = directory.snapshot(
                credentials,
                LocalMasterRpcWorkflowProfile.SUPPLIERS,
                ReadRequest(ReadKey("sales.food.read", 1), StoredBytes(ByteArray(0))),
                null,
            )
            assertEquals(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN, assertIs<LocalMasterChangesReplyV1.Unavailable>(snapReply).reason)

            val cursor = LocalMasterChangeCursorV1(
                scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random()),
                authority = AuthorityIdentity(DomainId.random(), DomainId.random(), Revision(1)),
                branchRevision = Revision(1),
                sequence = JournalSequence(1),
                journalHash = zeroDigest,
                actorId = DomainId.random(),
                deviceId = DomainId.random(),
                sessionId = DomainId.random(),
                sessionGeneration = SessionGeneration(1),
                admissionRevision = Revision(1),
                policyRevision = Revision(1),
                profile = LocalMasterRpcWorkflowProfile.SUPPLIERS,
                selectorDigest = zeroDigest,
                projectionDigest = zeroDigest,
            )
            val pullReply = directory.pull(
                credentials,
                LocalMasterRpcWorkflowProfile.SUPPLIERS,
                ReadRequest(ReadKey("sales.food.read", 1), StoredBytes(ByteArray(0))),
                cursor,
            )
            assertEquals(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN, assertIs<LocalMasterChangesReplyV1.Unavailable>(pullReply).reason)

            assertEquals(
                LocalAuthenticationResult.Unavailable,
                authService.signIn(authService.connectionId, LocalLoginIdentifier("cashier.one"), "secret".toCharArray()),
            )
            assertEquals(LocalAuthenticationResult.Unavailable, authService.refresh(credentials))
            assertEquals(LocalSessionViewResult.Unavailable, authService.current(credentials))
            assertEquals(LocalSignOutResult.Unavailable, authService.logout(credentials))
        } finally {
            bearer.destroy()
            appJob.cancelAndJoin()
        }
    }

    @Test
    fun pinnedTrustedPeerSelfRegistrationRevokesSessionAndHonorsSoloMode() = runTest {
        physicalSessionFixture { f ->
            val fp = checkNotNull(f.sdkA.capability.peer.fingerprint)
            val session = RpcApplicationSession(fp, "pinned-reg", "s-1", 30.seconds)
            assertTrue(session.isActive)

            var soloAllowed = false
            val ingress = LocalRpcMasterSelfRegistrationIngress.forPinnedTrustedPeers(
                trustedClientsProvider = { setOf(fp) },
                deviceIdForFingerprint = { DomainId.random() },
                handler = object : LocalRpcSelfRegistrationHandler {
                    override fun branchInfo(sourceDeviceId: DomainId): LocalRpcBranchInfoResponse =
                        LocalRpcBranchInfoResponse("Co", "Branch")
                    override suspend fun submitRegistration(
                        sourceDeviceId: DomainId,
                        requestId: DomainId,
                        displayName: String,
                        login: String,
                        passwordCopy: CharArray,
                        requestedRole: String,
                        requestedActions: List<String>,
                        sourceDeviceName: String,
                    ): LocalRpcSelfRegistrationStatusResponse {
                        passwordCopy.fill('\u0000')
                        return LocalRpcSelfRegistrationStatusResponse(requestId.value, "PENDING")
                    }
                    override fun queryRegistrationStatus(
                        sourceDeviceId: DomainId,
                        requestId: DomainId,
                    ): LocalRpcSelfRegistrationStatusResponse? = null
                },
                isRetired = { false },
                isRemoteSignInAllowed = { soloAllowed },
            )
            try {
                // Directly verify PinnedTrustedPeerAdmission.revoke actually revokes the session.
                val admissionField = LocalRpcMasterSelfRegistrationIngress::class.java.getDeclaredField("admission")
                    .apply { isAccessible = true }
                val admission = admissionField.get(ingress) as SelfRegistrationPeerAdmission
                admission.revoke(session)
                assertFalse(session.isActive, "PinnedTrustedPeerAdmission.revoke must call session.revoke()")

                // Verify Solo Mode blocks self-registration admission before allocating any scope.
                val authMethod = LocalRpcMasterSelfRegistrationIngress::class.java.getDeclaredMethod(
                    "authenticatePairedDevice",
                    dev.p2pkit.rpc.RpcAuthenticationContext::class.java,
                    String::class.java,
                    String::class.java,
                    kotlin.coroutines.Continuation::class.java,
                ).apply { isAccessible = true }
                val blocked = kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn<RpcAuthorizationScope?> { cont ->
                    authMethod.invoke(ingress, f.authenticationData(f.sdkA.capability), selfRegistrationSubmitProcedure.name, "submit:1", cont)
                }
                assertNull(blocked, "Solo Mode must block self-registration admission")
                assertEquals(0, ingress.activeScopeCountForTest())

                soloAllowed = true
                val allowed = kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn<RpcAuthorizationScope?> { cont ->
                    authMethod.invoke(ingress, f.authenticationData(f.sdkA.capability), selfRegistrationSubmitProcedure.name, "submit:2", cont)
                }
                assertNotNull(allowed, "Collaborative Mode must allow paired-device self-registration")
                assertEquals(1, ingress.activeScopeCountForTest())
            } finally {
                ingress.closeOwned()
                assertEquals(0, ingress.activeScopeCountForTest())
            }
        }
    }
}
