package com.ukkera.pos.rpc

import com.ukkera.pos.database.LocalMasterChangeCursorV1
import com.ukkera.pos.database.LocalMasterChangesFailureV1
import com.ukkera.pos.database.LocalMasterChangesReplyV1
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.ReadKey
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalDevicePairingSdkOriginal
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.security.JvmSecureIdentityStore
import dev.p2pkit.rpc.RpcApplicationSession
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.RpcTrustPurpose
import dev.p2pkit.rpc.jvm
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class LocalRpcHardeningUnitTest {
    private val testLan = OrganizationLan(
        allowedSubnets = listOf("10.77.0.0/24"),
        interfaceName = "pos-no-network-fixture",
        localAddress = "10.77.0.1",
        listenPort = 0,
    )

    @Test
    fun closeOwnedSessionsAndChildrenContinuesAllCleanupStepsOnPartialFailure() = runTest {
        val fp = PeerFingerprint("p2f1-" + "a".repeat(52))
        val session1 = RpcApplicationSession(fp, "p", "s1", 30.seconds)
        val session2 = RpcApplicationSession(fp, "p", "s2", 30.seconds)
        val session3 = RpcApplicationSession(fp, "p", "s3", 30.seconds)

        val steps = mutableListOf<String>()
        val revoked = mutableListOf<RpcApplicationSession>()

        val failure = assertFailsWith<IllegalStateException> {
            closeOwnedSessionsAndChildren(
                deny = { steps += "deny" },
                ownsRegistration = false,
                awaitSessionRevocation = { steps += "awaitSessionRevocation" },
                snapshotActiveSessions = { listOf(session1, session2, session3) },
                revokeSession = { session ->
                    revoked += session
                    if (session === session1) throw IllegalStateException("revoke-s1-failed")
                    if (session === session2) throw IllegalStateException("revoke-s2-failed")
                },
                stopCleanupJob = { steps += "stopCleanupJob" },
                closeAuthentication = {
                    steps += "closeAuthentication"
                    throw IllegalStateException("auth-close-failed")
                },
                closePhysicalOriginal = { steps += "closePhysicalOriginal" },
                closeSelfRegistration = { steps += "closeSelfRegistration" },
                awaitCallbacksDrained = { steps += "awaitCallbacksDrained" },
                destroyCurrentIdentityCustody = { steps += "destroyCurrentIdentityCustody" },
                retireBindingsAndClear = {
                    steps += "retireBindingsAndClear"
                    throw IllegalStateException("retire-bindings-failed")
                },
                destroyBusinessCustody = { steps += "destroyBusinessCustody" },
            )
        }

        assertEquals("revoke-s1-failed", failure.message)
        assertEquals(listOf(session1, session2, session3), revoked)
        assertEquals(
            listOf(
                "deny",
                "stopCleanupJob",
                "closeAuthentication",
                "closePhysicalOriginal",
                "closeSelfRegistration",
                "awaitCallbacksDrained",
                "destroyCurrentIdentityCustody",
                "retireBindingsAndClear",
                "destroyBusinessCustody",
            ),
            steps,
        )
    }

    @Test
    fun closeOwnedPhysicalOriginalDrainsAndRevokesRemainingSessionsWhenFirstRevokeThrows() = runTest {
        val fp = PeerFingerprint("p2f1-" + "b".repeat(51) + "a")
        val session1 = RpcApplicationSession(fp, "p", "p1", 30.seconds)
        val session2 = RpcApplicationSession(fp, "p", "p2", 30.seconds)

        val steps = mutableListOf<String>()
        val preAndPostRevokes = mutableListOf<RpcApplicationSession>()
        var cleared = false

        val failure = assertFailsWith<IllegalStateException> {
            closeOwnedPhysicalOriginal(
                deny = { steps += "deny" },
                cancelCleanupJob = { steps += "cancelCleanupJob" },
                snapshotSessions = { listOf(session1, session2) },
                revokeSession = { session ->
                    preAndPostRevokes += session
                    if (session === session1) throw IllegalStateException("physical-revoke-s1-failed")
                },
                awaitCallbacksDrained = { steps += "awaitCallbacksDrained" },
                withFinalLocks = { block ->
                    steps += "withFinalLocks"
                    block()
                },
                cleanupFailure = { null },
                clearEntriesOnCleanClose = { cleared = true },
            )
        }

        assertEquals("physical-revoke-s1-failed", failure.message)
        // Both sessions attempted pre-drain AND post-drain; entries stay uncleared on failure.
        assertEquals(listOf(session1, session2, session1, session2), preAndPostRevokes)
        assertEquals(listOf("deny", "cancelCleanupJob", "awaitCallbacksDrained", "withFinalLocks"), steps)
        assertFalse(cleared)
    }

    @Test
    fun originalClientOwnerClearsCachedBranchInfoForFactoryOnClose() = runTest {
        val appJob = SupervisorJob()
        val appScope = CoroutineScope(appJob + Dispatchers.Default)
        var closeCallbackCount = 0
        val trustStore = LocalRpcPinnedTrustStore(
            expectedAppId = AppId("com.ukkera.pos.test"),
            allowedPurposes = setOf(RpcTrustPurpose.SelectedHosts),
            fingerprintsProvider = { setOf(PeerFingerprint("p2f1-" + "c".repeat(51) + "a")) },
        )
        val owner = LocalRpcOriginalClientOwner(
            applicationScope = appScope,
            parent = appJob,
            source = object : LocalRpcOriginalClientSource {
                override suspend fun recoverOriginal(): LocalDevicePairingSdkOriginal {
                    error("Unused in close test")
                }

                override suspend fun close() = Unit
            },
            platform = { error("Unused platform in close test") },
            lan = testLan,
            trustStore = trustStore,
            onConfirmedClose = { closeCallbackCount++ },
        )
        val inMemoryStore = object : JvmSecureIdentityStore {
            override fun read(namespace: String): ByteArray? = null
            override fun putIfAbsent(namespace: String, value: ByteArray): ByteArray = value.copyOf()
            override fun delete(namespace: String): Boolean = false
        }
        val dummyFactory = LocalRpcFactoryOwner.captureClient(
            platform = RpcPlatform.jvm(inMemoryStore),
            applicationScope = appScope,
            appId = AppId("com.ukkera.pos.test"),
            exactDeviceName = "Test Counter",
            lan = testLan,
            trustStore = trustStore,
        )
        try {
            val branchInfo = LocalRpcBranchInfoResponse(
                companyName = "Acme",
                branchName = "Main Branch",
                businessType = "RETAIL",
                currencyCode = "USD",
            )
            owner.cachedBranchInfoForFactory = dummyFactory to branchInfo
            assertNotNull(owner.cachedBranchInfoForFactory)

            owner.close()

            assertNull(owner.cachedBranchInfoForFactory)
            assertEquals(LocalRpcFactoryPhase.CLOSED, owner.phase.value)
            assertEquals(1, closeCallbackCount)
        } finally {
            dummyFactory.close()
            appJob.cancelAndJoin()
        }
    }

    @Test
    fun remoteDirectoryClientRejectsUnknownQueryOnSnapshotAndPullForRestrictedProfiles() = runTest {
        val appJob = SupervisorJob()
        val appScope = CoroutineScope(appJob + Dispatchers.Default)
        val trustStore = LocalRpcPinnedTrustStore(
            expectedAppId = AppId("com.ukkera.pos.test"),
            allowedPurposes = setOf(RpcTrustPurpose.SelectedHosts),
            fingerprintsProvider = { setOf(PeerFingerprint("p2f1-" + "d".repeat(51) + "a")) },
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
        val bearer = OpaqueCredential(ByteArray(32) { 1 })
        try {
            val authService = LocalRpcRemoteAuthenticationService(owner, DomainId.random())
            val reportsClient = LocalRpcRemoteDirectoryClient(
                owner = owner,
                authentication = authService,
                profile = LocalMasterRpcWorkflowProfile.REPORTS,
            )
            val credentials = LocalGatewayCredentials(authService.connectionId, bearer)
            val unknownRequest = ReadRequest(ReadKey("unknown.foreign.query", 1), StoredBytes(ByteArray(0)))
            val otherProfileRequest = ReadRequest(
                ReadKey("sales.food.read", 1),
                StoredBytes(ByteArray(0)),
            )

            val unknownSnapshot = reportsClient.snapshot(
                credentials = credentials,
                profile = LocalMasterRpcWorkflowProfile.REPORTS,
                selection = unknownRequest,
                expectedCut = null,
            )
            assertTrue(unknownSnapshot is LocalMasterChangesReplyV1.Unavailable)
            assertEquals(LocalMasterChangesFailureV1.UNKNOWN_QUERY, unknownSnapshot.reason)

            val deniedSnapshot = reportsClient.snapshot(
                credentials = credentials,
                profile = LocalMasterRpcWorkflowProfile.REPORTS,
                selection = otherProfileRequest,
                expectedCut = null,
            )
            assertTrue(deniedSnapshot is LocalMasterChangesReplyV1.Unavailable)
            assertEquals(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED, deniedSnapshot.reason)

            val zeroDigest = PayloadDigest("0".repeat(64))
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
                profile = LocalMasterRpcWorkflowProfile.REPORTS,
                selectorDigest = zeroDigest,
                projectionDigest = zeroDigest,
            )
            val unknownPull = reportsClient.pull(
                credentials = credentials,
                profile = LocalMasterRpcWorkflowProfile.REPORTS,
                selection = unknownRequest,
                cursor = cursor,
            )
            assertTrue(unknownPull is LocalMasterChangesReplyV1.Unavailable)
            assertEquals(LocalMasterChangesFailureV1.UNKNOWN_QUERY, unknownPull.reason)

            val deniedPull = reportsClient.pull(
                credentials = credentials,
                profile = LocalMasterRpcWorkflowProfile.REPORTS,
                selection = otherProfileRequest,
                cursor = cursor,
            )
            assertTrue(deniedPull is LocalMasterChangesReplyV1.Unavailable)
            assertEquals(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED, deniedPull.reason)
        } finally {
            bearer.destroy()
            owner.close()
            appJob.cancelAndJoin()
        }
    }

    @Test
    fun directHostOwnerClosesAutomaticallyWhenParentScopeCancelsAndRollsBackCreateFailure() = runTest {
        val parentJob = SupervisorJob()
        val parentScope = CoroutineScope(parentJob + Dispatchers.Default)
        var platformCalls = 0
        val hostOwner = LocalRpcDirectHostOwner(
            scope = parentScope,
            appId = AppId("com.ukkera.pos.direct.test"),
            deviceName = "Test Host",
            lan = testLan,
            trustedClientsProvider = { emptySet() },
            selfRegistrationHandler = object : LocalRpcSelfRegistrationHandler {
                override fun branchInfo(sourceDeviceId: DomainId): LocalRpcBranchInfoResponse? = null
                override suspend fun submitRegistration(
                    sourceDeviceId: DomainId,
                    requestId: DomainId,
                    displayName: String,
                    login: String,
                    passwordCopy: CharArray,
                    requestedRole: String,
                    requestedActions: List<String>,
                    sourceDeviceName: String,
                ): LocalRpcSelfRegistrationStatusResponse? {
                    passwordCopy.fill('\u0000')
                    return null
                }

                override fun queryRegistrationStatus(
                    sourceDeviceId: DomainId,
                    requestId: DomainId,
                ): LocalRpcSelfRegistrationStatusResponse? = null
            },
            platform = {
                platformCalls++
                throw IllegalStateException("simulated-platform-failure")
            },
        )

        // Failed create rolls back cleanly without leaking or poisoning retry.
        assertFailsWith<IllegalStateException> { hostOwner.acquireIdentity() }
        assertEquals(1, platformCalls)

        // Parent scope cancellation triggers automatic close via the UNDISPATCHED observer.
        parentJob.cancelAndJoin()
        assertFailsWith<IllegalStateException> { hostOwner.acquireIdentity() }
    }

    @Test
    fun selfRegistrationIngressCloseOwnedHandlesRevokeFailureWithoutLeakingCustody() = runTest {
        val revoked = mutableListOf<RpcApplicationSession>()
        val admission = object : SelfRegistrationPeerAdmission {
            override suspend fun admit(
                session: RpcApplicationSession,
                physical: dev.p2pkit.rpc.RpcPhysicalSession,
            ): SelfRegistrationAdmittedPeer? = null

            override suspend fun revoke(session: RpcApplicationSession) {
                revoked += session
                throw IllegalStateException("revoke-failed")
            }
        }
        val ingress = LocalRpcMasterSelfRegistrationIngress(
            admission = admission,
            handler = object : LocalRpcSelfRegistrationHandler {
                override fun branchInfo(sourceDeviceId: DomainId): LocalRpcBranchInfoResponse? = null
                override suspend fun submitRegistration(
                    sourceDeviceId: DomainId,
                    requestId: DomainId,
                    displayName: String,
                    login: String,
                    passwordCopy: CharArray,
                    requestedRole: String,
                    requestedActions: List<String>,
                    sourceDeviceName: String,
                ): LocalRpcSelfRegistrationStatusResponse? {
                    passwordCopy.fill('\u0000')
                    return null
                }

                override fun queryRegistrationStatus(
                    sourceDeviceId: DomainId,
                    requestId: DomainId,
                ): LocalRpcSelfRegistrationStatusResponse? = null
            },
            isRetired = { false },
        )
        ingress.closeOwned()
        assertEquals(0, ingress.activeScopeCountForTest())
        assertTrue(revoked.isEmpty())
    }
}
