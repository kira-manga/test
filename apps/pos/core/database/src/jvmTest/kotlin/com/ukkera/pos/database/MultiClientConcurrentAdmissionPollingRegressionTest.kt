package com.ukkera.pos.database

import com.ukkera.pos.database.independent.dra09officialrpc.Dra09TestRpcPlatform
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientUnavailable
import com.ukkera.pos.rpc.LocalRpcBranchInfoResponse
import com.ukkera.pos.rpc.LocalRpcOriginalClientOwner
import com.ukkera.pos.rpc.LocalRpcSelectedMasterClientReadback
import com.ukkera.pos.rpc.LocalRpcSelectedMasterClientSource
import com.ukkera.pos.rpc.LocalRpcSelfRegistrationHandler
import com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusOutcome
import com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusResponse
import com.ukkera.pos.sales.store.LocalCashQueryV1
import com.ukkera.pos.sales.store.LocalCashReadCodec
import com.ukkera.pos.security.DesktopClientTargetHandle
import com.ukkera.pos.security.DesktopDevicePairingTarget
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalDevicePairingAction
import com.ukkera.pos.security.LocalDevicePairingApproval
import com.ukkera.pos.security.LocalDevicePairingMasterTransfer
import com.ukkera.pos.security.LocalDevicePairingReference
import com.ukkera.pos.security.LocalMasterSdkOriginal
import com.ukkera.pos.security.LocalOriginalPairingTargetResult
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.types.DomainId
import dev.p2pkit.transport.lan.OrganizationLan
import java.net.Inet4Address
import java.net.NetworkInterface
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * Real 2-Client Concurrent Device Admission + Active Self-Registration Polling Regression Test (#882).
 *
 * Uses the official P2pKit `RpcHost` / `RpcClient`, authenticated-v2 identity, Noise mTLS handshake,
 * framing, `LocalMasterRpcPeerRegistry`, `LocalMasterRpcSessionFence`, `AndroidSelfOwnedMasterService`,
 * and `LocalRpcOriginalHostOwner` over `Dra09TestRpcPlatform` (avoiding single-host TCP hairpin refusal):
 * 1. Client 1 pairs, connects over real P2pKit mTLS, fetches `branch_info`, submits a cashier
 *    self-registration (`PENDING`), and continuously polls `querySelfRegistrationStatusOutcome`.
 * 2. While Client 1 is actively polling over mTLS, Client 2 pairs, is admitted (`approveDevicePairing`
 *    + `admitOriginalDevice` + `host.syncTrustNow()`), connects over mTLS, and fetches `branch_info`.
 * 3. Proves Client 1 NEVER observes `RPC Unauthorized` / `TransientUnavailable` / `NotFound`,
 *    remains connected throughout Client 2's admission + reload, and immediately observes `APPROVED`
 *    when Master approves Client 1's registration.
 */
class MultiClientConcurrentAdmissionPollingRegressionTest {

    private fun activePrivateLan(): OrganizationLan {
        val iface = NetworkInterface.getNetworkInterfaces().toList()
            .first { it.isUp && !it.isLoopback }
        val addr = iface.inetAddresses.toList().filterIsInstance<Inet4Address>().first().hostAddress
        val octets = addr.split(".")
        val cidr = "${octets[0]}.${octets[1]}.${octets[2]}.0/24"
        return OrganizationLan(listOf(cidr), iface.name, addr, 0)
    }

    private suspend fun pairClient(
        master: LanGenuineProcessEndpoint.LanGenuineMaster,
        masterClient: AndroidOriginalLocalClient,
        masterSdk: LocalMasterSdkOriginal,
        clientDir: Path,
        deviceName: String,
    ): Triple<LanLinuxClientTargetPlatform, DesktopClientTargetHandle, DomainId> {
        LanProcessNativeSupport.privateDirectory(clientDir)
        val platform = LanLinuxClientTargetPlatform(clientDir)
        val target = DesktopClientTargetHandle(
            DesktopDevicePairingTarget.prepareNew(platform, master.coordinates.scope, setOf("POS_CLIENT")),
        )
        val sdk = target.acquireSdkIdentity(masterSdk.appId, deviceName)
        assertIs<LocalCompanyAuthorityResult.Value<List<LocalDevicePairingReference>>>(
            masterClient.retainedDevicePairings(),
        )
        val actionId = DomainId.random()
        val action = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
            masterClient.prepareSdkBoundDevicePairing(actionId, sdk),
        ).value
        assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
            masterClient.reviewDevicePairing(action.originalActionId),
        )
        val proof = target.respond(action.challenge)
        val proved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
            masterClient.proveDevicePairingTarget(action, proof),
        ).value
        val approval = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
            masterClient.approveDevicePairing(proved, "head.one", "synthetic-head-pass-2026".toCharArray()),
        ).value
        assertIs<LocalCredentialAdministrationResult.Applied>(masterClient.admitOriginalDevice(approval))
        val imported = target.importApprovedMaster(LocalDevicePairingMasterTransfer.capture(approval))
        return Triple(platform, target, imported.originalPairingActionId)
    }

    /**
     * Constructs an isolated production [LocalRpcOriginalClientOwner] directly (using `:core:database`
     * `jvmTest` friend access to `:adapters:local-rpc`) so two concurrent live-profile clients can
     * run side by side in one JVM without colliding on the process-wide `OriginalTargetClientSlot`.
     */
    private fun openIsolatedRpcClient(
        scope: CoroutineScope,
        target: DesktopClientTargetHandle,
        actionId: DomainId,
        lan: OrganizationLan,
        platform: LanLinuxClientTargetPlatform,
    ): LocalRpcOriginalClientOwner {
        val source = object : LocalRpcSelectedMasterClientSource {
            override suspend fun recover(): LocalRpcSelectedMasterClientReadback {
                try {
                    val original = when (val res = target.recoverSdkOriginalData()) {
                        is LocalOriginalPairingTargetResult.Value -> res.value
                        is LocalOriginalPairingTargetResult.Unavailable ->
                            throw LocalOriginalRpcClientUnavailable(res.reason)
                    }
                    val approvedMaster = when (val res = target.recoverApprovedMasterData(actionId)) {
                        is LocalOriginalPairingTargetResult.Value -> res.value
                        is LocalOriginalPairingTargetResult.Unavailable ->
                            throw LocalOriginalRpcClientUnavailable(res.reason)
                    }
                    return LocalRpcSelectedMasterClientReadback(
                        original = original,
                        approvedMaster = approvedMaster,
                        originalPairingActionId = actionId,
                    )
                } finally {
                    target.denyNewWork()
                }
            }

            override suspend fun close() {
                target.close()
            }
        }
        val lifetime = LocalRpcOriginalClientOwner.retentionLifetime(scope)
        return LocalRpcOriginalClientOwner(
            applicationScope = scope,
            parent = lifetime,
            source = source,
            platform = { Dra09TestRpcPlatform.create(platform.identityStore()) },
            lan = lan,
            recoverableTransport = true,
            onConfirmedClose = {},
        )
    }

    @Test
    fun client1ActiveSelfRegPollingSurvivesConcurrentClient2AdmissionAndConnect(): Unit = runBlocking {
        withTimeout(180_000L) {
            val root = Files.createTempDirectory(
                Path.of(System.getProperty("user.home")),
                "pos-multi-client-admission-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
            )
            LanProcessNativeSupport.privateDirectory(root.resolve("master"))
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root.resolve("master"))
            val lan = activePrivateLan()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

            val statusesByRequest = ConcurrentHashMap<DomainId, Pair<DomainId, String>>()
            val selfRegHandler = object : LocalRpcSelfRegistrationHandler {
                override fun branchInfo(sourceDeviceId: DomainId): LocalRpcBranchInfoResponse =
                    LocalRpcBranchInfoResponse(
                        companyName = "Synthetic Co",
                        branchName = "Multi-Client Cafe",
                        businessType = "CAFE",
                        currencyCode = "EGP",
                    )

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
                    statusesByRequest[requestId] = sourceDeviceId to "PENDING"
                    return LocalRpcSelfRegistrationStatusResponse(requestId.value, "PENDING")
                }

                override fun queryRegistrationStatus(
                    sourceDeviceId: DomainId,
                    requestId: DomainId,
                ): LocalRpcSelfRegistrationStatusResponse? {
                    val entry = statusesByRequest[requestId] ?: return null
                    if (entry.first != sourceDeviceId) return null
                    return LocalRpcSelfRegistrationStatusResponse(requestId.value, entry.second)
                }
            }

            var host: DesktopOriginalRpcHostOwner? = null
            var client1Rpc: LocalRpcOriginalClientOwner? = null
            var client2Rpc: LocalRpcOriginalClientOwner? = null
            var client1Target: DesktopClientTargetHandle? = null
            var client2Target: DesktopClientTargetHandle? = null
            try {
                master.installAndOpen(
                    administrativeOwnerActions = setOf(
                        SecurityAction.DEVICE_ADMINISTRATION,
                        SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
                    ),
                )
                val masterClient = master.service.originalLocalClient()
                val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                    masterClient.recoverRpcMasterOriginal(),
                ).value

                // Start real Master RPC Host BEFORE pairing Client 1 & Client 2 so live trust reload
                // and session-fence isolation are genuinely exercised for BOTH admissions (#882).
                val retainedHost = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                    host = master.factory.owner,
                    applicationScope = scope,
                    original = masterClient,
                    lan = lan,
                    advertise = false,
                    selfRegistrationHandler = selfRegHandler,
                ) { Dra09TestRpcPlatform.create(master.os.openSdkIdentityStore(SelfOwnedNativeProfileV1.LIVE)) }
                host = retainedHost
                retainedHost.start()
                val endpoint = retainedHost.endpoint()

                // 1. Pair, admit, reload trust, and connect Client 1 over real P2pKit Noise mTLS.
                val (c1Platform, c1Target, c1ActionId) = pairClient(
                    master, masterClient, masterSdk, root.resolve("client1"), "Counter 1",
                )
                client1Target = c1Target
                retainedHost.syncTrustNow()

                val c1Rpc = openIsolatedRpcClient(scope, c1Target, c1ActionId, lan, c1Platform)
                client1Rpc = c1Rpc
                client1Target = null // ownership transferred to c1Rpc
                c1Rpc.acquire()
                c1Rpc.connect(endpoint)

                val c1Info = assertNotNull(c1Rpc.fetchSelfRegistrationBranchInfo())
                assertEquals("Multi-Client Cafe", c1Info.branchName)

                val regRequestId = DomainId.random()
                val submitted = assertNotNull(
                    c1Rpc.submitSelfRegistration(
                        requestId = regRequestId,
                        displayName = "Cashier One",
                        login = "cashier1",
                        password = "CashierPassword#2026".toCharArray(),
                        requestedRole = "CASHIER",
                        requestedActions = emptyList(),
                        sourceDeviceName = "Counter 1",
                    ),
                )
                assertEquals("PENDING", submitted.status)

                // 2. Continuously poll Client 1 self-registration status over real mTLS while
                //    Client 2 is concurrently paired, admitted, trust-reloaded, and connected!
                val polling = AtomicBoolean(true)
                val pollCount = AtomicInteger(0)
                val anomalies = CopyOnWriteArrayList<String>()
                val pollJob = launch(Dispatchers.Default) {
                    while (polling.get()) {
                        when (val outcome = c1Rpc.querySelfRegistrationStatusOutcome(regRequestId)) {
                            is LocalRpcSelfRegistrationStatusOutcome.Status -> {
                                if (outcome.response.status != "PENDING") {
                                    anomalies += "unexpected_status=${outcome.response.status}"
                                } else {
                                    pollCount.incrementAndGet()
                                }
                            }
                            LocalRpcSelfRegistrationStatusOutcome.NotFound -> {
                                anomalies += "unexpected_not_found"
                            }
                            LocalRpcSelfRegistrationStatusOutcome.TransientUnavailable -> {
                                anomalies += "unexpected_transient_unavailable"
                            }
                        }
                        delay(50L)
                    }
                }

                try {
                    // Wait for at least 3 clean polls (or fail fast if an anomaly occurred).
                    withTimeout(10_000L) {
                        while (pollCount.get() < 3) {
                            assertTrue(
                                anomalies.isEmpty(),
                                "Client 1 polling failed before Client 2 admission: $anomalies",
                            )
                            delay(25L)
                        }
                    }

                    // Drive continuous real Room business reads on Master while Client 2 pairs & admits
                    // to prove serialized device-pairing custody never returns BUSY under live LAN load (#887).
                    val roomReadCount = AtomicInteger(0)
                    val roomReadActive = AtomicBoolean(true)
                    val roomReadErrors = CopyOnWriteArrayList<String>()
                    val roomReadJob = launch(Dispatchers.Default) {
                        try {
                            master.withOwner { ownerEndpoint, ownerCreds ->
                                val req = LocalCashReadCodec.request(LocalCashQueryV1.OwnCash)
                                while (roomReadActive.get()) {
                                    when (val reply = ownerEndpoint.read(ownerCreds, req)) {
                                        is ReadReply.Data -> roomReadCount.incrementAndGet()
                                        is ReadReply.Unavailable -> roomReadErrors += "read_unavailable=${reply.reason}"
                                    }
                                    delay(2L)
                                }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (t: Throwable) {
                            roomReadErrors += "${t::class.simpleName}:${t.message}"
                        }
                    }
                    try {
                        withTimeout(10_000L) {
                            while (roomReadCount.get() < 5) {
                                assertTrue(roomReadErrors.isEmpty(), "Room read load failed before Client 2 pairing: $roomReadErrors")
                                delay(10L)
                            }
                        }

                        // Pair, admit, trust-reload, and connect Client 2 CONCURRENTLY.
                        val (c2Platform, c2Target, c2ActionId) = pairClient(
                            master, masterClient, masterSdk, root.resolve("client2"), "Counter 2",
                        )
                        client2Target = c2Target
                        retainedHost.syncTrustNow()

                        val c2Rpc = openIsolatedRpcClient(scope, c2Target, c2ActionId, lan, c2Platform)
                        client2Rpc = c2Rpc
                        client2Target = null // ownership transferred to c2Rpc
                        c2Rpc.acquire()
                        c2Rpc.connect(endpoint)

                        val c2Info = assertNotNull(c2Rpc.fetchSelfRegistrationBranchInfo())
                        assertEquals("Multi-Client Cafe", c2Info.branchName)
                    } finally {
                        roomReadActive.set(false)
                        roomReadJob.join()
                    }
                    assertTrue(
                        roomReadErrors.isEmpty(),
                        "Master Room reads failed during concurrent Client 2 pairing (#887): $roomReadErrors",
                    )
                    assertTrue(
                        roomReadCount.get() >= 10,
                        "Expected >=10 concurrent Master Room reads during Client 2 pairing (#887), got ${roomReadCount.get()}",
                    )

                    // Allow additional polls after Client 2 connects to catch any delayed revocation.
                    val pollsAfterC2 = pollCount.get()
                    withTimeout(10_000L) {
                        while (pollCount.get() < pollsAfterC2 + 5) {
                            assertTrue(
                                anomalies.isEmpty(),
                                "Client 1 polling failed during/after Client 2 admission: $anomalies",
                            )
                            delay(25L)
                        }
                    }
                } finally {
                    polling.set(false)
                    pollJob.join()
                }

                assertTrue(
                    anomalies.isEmpty(),
                    "Client 1 polling suffered errors/disconnects during concurrent Client 2 admission: $anomalies",
                )
                assertTrue(pollCount.get() >= 8, "Expected >=8 clean concurrent polls, got ${pollCount.get()}")

                // 3. Approve cashier1 on Master -> Client 1 observes APPROVED on the SAME mTLS session!
                val c1DeviceId = assertNotNull(statusesByRequest[regRequestId]).first
                statusesByRequest[regRequestId] = c1DeviceId to "APPROVED"
                val finalOutcome = c1Rpc.querySelfRegistrationStatusOutcome(regRequestId)
                val approved = assertIs<LocalRpcSelfRegistrationStatusOutcome.Status>(finalOutcome)
                assertEquals("APPROVED", approved.response.status)
            } finally {
                runCatching { client2Rpc?.close() }
                runCatching { client1Rpc?.close() }
                runCatching { client2Target?.close() }
                runCatching { client1Target?.close() }
                runCatching { host?.close() }
                runCatching { master.close() }
                scope.cancel()
                root.toFile().deleteRecursively()
            }
        }
    }
}
