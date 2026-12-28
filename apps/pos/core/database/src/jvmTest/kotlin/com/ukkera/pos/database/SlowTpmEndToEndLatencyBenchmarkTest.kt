package com.ukkera.pos.database

import com.ukkera.pos.catalog.store.LocalConfigurationCodec
import com.ukkera.pos.catalog.store.LocalConfigurationProfile
import com.ukkera.pos.catalog.store.LocalConfigurationQueryV1
import com.ukkera.pos.catalog.store.LocalConfigurationRequestV1
import com.ukkera.pos.catalog.store.LocalNamesV1
import com.ukkera.pos.catalog.store.LocalWarehouseV1
import com.ukkera.pos.database.independent.dra09officialrpc.Dra09TestRpcPlatform
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientUnavailable
import com.ukkera.pos.rpc.LocalRpcBranchInfoResponse
import com.ukkera.pos.rpc.LocalRpcOriginalClientOwner
import com.ukkera.pos.rpc.LocalRpcSelectedMasterClientReadback
import com.ukkera.pos.rpc.LocalRpcSelectedMasterClientSource
import com.ukkera.pos.rpc.LocalRpcSelfRegistrationHandler
import com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusResponse
import com.ukkera.pos.security.DesktopClientTargetHandle
import com.ukkera.pos.security.DesktopDevicePairingTarget
import com.ukkera.pos.security.DesktopKeyCustody
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalDevicePairingAction
import com.ukkera.pos.security.LocalDevicePairingApproval
import com.ukkera.pos.security.LocalDevicePairingMasterTransfer
import com.ukkera.pos.security.LocalDevicePairingReference
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalMasterSdkOriginal
import com.ukkera.pos.security.LocalOriginalPairingTargetResult
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.LocalSignOutResult
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.transport.lan.OrganizationLan
import java.net.Inet4Address
import java.net.NetworkInterface
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue

/**
 * End-to-End Slow-TPM / Hardware-Keystore Latency & Call-Count Regression Benchmark (#901).
 *
 * Wraps the Master's real [DesktopKeyCustody] with a realistic slow hardware TPM simulator
 * (configurable per-sign and per-point delays plus exact call counters) and drives REAL
 * P2pKit Noise mTLS LAN RPCs between an isolated [LocalRpcOriginalClientOwner] and a live
 * [DesktopOriginalRpcHostOwner] + [AndroidSelfOwnedMasterService] + Room SQLite WAL stack:
 *
 * 1. Warm `branch-info` under 200 ms slow TPM -> asserts 0 TPM signs, 0 point opens, < 500 ms.
 * 2. Real employee `LOGIN` (with frozen 600,000-iteration PBKDF2) under realistic 35 ms Windows
 *    fTPM delay -> asserts <= 6 TPM signs (down from ~82), 0 extra point opens.
 * 3. `CURRENT` session check under 200 ms slow TPM -> asserts 0 TPM signs, 0 point opens, < 500 ms.
 * 4. Screen open (`snapshotBatch`, cold + warm) under 200 ms slow TPM -> asserts 0 TPM signs,
 *    0 point opens, < 500 ms.
 * 5. Background poll (`changes.pull` Unchanged) under 200 ms slow TPM -> asserts 0 TPM signs,
 *    0 point opens, < 500 ms.
 * 6. Real business mutation (`execute`: ConfigureWarehouse) under 100 ms slow TPM -> asserts
 *    <= 3 TPM signs (down from ~47-94), 0 extra point opens, < 500 ms.
 * 7. Post-mutation `changes.pull` (Snapshot) under 200 ms slow TPM -> asserts 0 TPM signs,
 *    0 point opens, < 500 ms, and immediately observes the committed mutation.
 * 8. Real-time revocation (`logout`) -> asserts immediate fail-closed `Denied` /
 *    `AUTHORIZATION_DENIED` on the very next `CURRENT` and `changes.pull` (zero security regression).
 */
class SlowTpmEndToEndLatencyBenchmarkTest {

    private class SlowTpmCountingKeyCustody(
        private val delegate: DesktopKeyCustody,
    ) : DesktopKeyCustody by delegate {
        val tpmSignDelayMs = AtomicLong(0L)
        val tpmPointDelayMs = AtomicLong(0L)

        val p256SignCalls = AtomicInteger(0)
        val p256PointCalls = AtomicInteger(0)
        val symmetricCheckCalls = AtomicInteger(0)
        val symmetricOpsCalls = AtomicInteger(0)
        val pointCallers = java.util.concurrent.ConcurrentHashMap<String, AtomicInteger>()
        val symCheckCallers = java.util.concurrent.ConcurrentHashMap<String, AtomicInteger>()

        fun resetCounters() {
            p256SignCalls.set(0)
            p256PointCalls.set(0)
            symmetricCheckCalls.set(0)
            symmetricOpsCalls.set(0)
            pointCallers.clear()
            symCheckCallers.clear()
        }

        private fun recordCaller(target: java.util.concurrent.ConcurrentHashMap<String, AtomicInteger>) {
            val frames = Throwable().stackTrace.filter { el ->
                el.className.startsWith("com.ukkera.pos.") &&
                    !el.className.contains("SlowTpm")
            }.take(6)
            val key = if (frames.isEmpty()) "unknown" else frames.joinToString("<-") {
                "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}"
            }
            target.computeIfAbsent(key) { AtomicInteger(0) }.incrementAndGet()
        }

        fun formatCallers(target: java.util.concurrent.ConcurrentHashMap<String, AtomicInteger>): String =
            target.entries.sortedByDescending { it.value.get() }.joinToString(",") { "${it.key}=${it.value.get()}" }

        fun setDelays(signMs: Long, pointMs: Long) {
            tpmSignDelayMs.set(signMs)
            tpmPointDelayMs.set(pointMs)
        }

        private fun sleepIfPositive(ms: Long) {
            if (ms > 0L) Thread.sleep(ms)
        }

        override fun p256Point(alias: String): ByteArray? {
            p256PointCalls.incrementAndGet()
            recordCaller(pointCallers)
            sleepIfPositive(tpmPointDelayMs.get())
            return delegate.p256Point(alias)
        }

        override fun signP256(alias: String, message: ByteArray): ByteArray {
            p256SignCalls.incrementAndGet()
            sleepIfPositive(tpmSignDelayMs.get())
            return delegate.signP256(alias, message)
        }

        override fun signP256WithPoint(alias: String, message: ByteArray): Pair<ByteArray, ByteArray>? {
            p256SignCalls.incrementAndGet()
            sleepIfPositive(tpmSignDelayMs.get())
            return delegate.signP256WithPoint(alias, message)
        }

        override fun symmetricCheck(alias: String): ByteArray? {
            symmetricCheckCalls.incrementAndGet()
            recordCaller(symCheckCallers)
            return delegate.symmetricCheck(alias)
        }

        override fun symmetricCheckAes(alias: String): ByteArray? {
            symmetricCheckCalls.incrementAndGet()
            recordCaller(symCheckCallers)
            return delegate.symmetricCheckAes(alias)
        }

        override fun symmetricCheckHmac(alias: String): ByteArray? {
            symmetricCheckCalls.incrementAndGet()
            recordCaller(symCheckCallers)
            return delegate.symmetricCheckHmac(alias)
        }

        override fun sealAes(alias: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> {
            symmetricOpsCalls.incrementAndGet()
            return delegate.sealAes(alias, aad, plaintext)
        }

        override fun openAes(alias: String, aad: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray {
            symmetricOpsCalls.incrementAndGet()
            return delegate.openAes(alias, aad, nonce, ciphertext)
        }

        override fun sealAesVerified(
            alias: String,
            proofAad: ByteArray,
            proofNonce: ByteArray,
            proofCiphertext: ByteArray,
            expectedProofPlaintext: ByteArray,
            aad: ByteArray,
            plaintext: ByteArray,
        ): Pair<ByteArray, ByteArray> {
            symmetricOpsCalls.incrementAndGet()
            return delegate.sealAesVerified(
                alias, proofAad, proofNonce, proofCiphertext, expectedProofPlaintext, aad, plaintext,
            )
        }

        override fun openAesVerified(
            alias: String,
            proofAad: ByteArray,
            proofNonce: ByteArray,
            proofCiphertext: ByteArray,
            expectedProofPlaintext: ByteArray,
            aad: ByteArray,
            nonce: ByteArray,
            ciphertext: ByteArray,
        ): ByteArray {
            symmetricOpsCalls.incrementAndGet()
            return delegate.openAesVerified(
                alias, proofAad, proofNonce, proofCiphertext, expectedProofPlaintext, aad, nonce, ciphertext,
            )
        }

        override fun sealAesBatchVerified(
            alias: String,
            proofAad: ByteArray,
            proofNonce: ByteArray,
            proofCiphertext: ByteArray,
            expectedProofPlaintext: ByteArray,
            items: List<Pair<ByteArray, ByteArray>>,
        ): List<Pair<ByteArray, ByteArray>> {
            symmetricOpsCalls.incrementAndGet()
            return delegate.sealAesBatchVerified(
                alias, proofAad, proofNonce, proofCiphertext, expectedProofPlaintext, items,
            )
        }

        override fun openAesBatchVerified(
            alias: String,
            proofAad: ByteArray,
            proofNonce: ByteArray,
            proofCiphertext: ByteArray,
            expectedProofPlaintext: ByteArray,
            items: List<Triple<ByteArray, ByteArray, ByteArray>>,
        ): List<ByteArray> {
            symmetricOpsCalls.incrementAndGet()
            return delegate.openAesBatchVerified(
                alias, proofAad, proofNonce, proofCiphertext, expectedProofPlaintext, items,
            )
        }

        override fun hmac(alias: String, message: ByteArray): ByteArray {
            symmetricOpsCalls.incrementAndGet()
            return delegate.hmac(alias, message)
        }

        override fun hmacVerified(
            alias: String,
            proofMessage: ByteArray,
            expectedProof: ByteArray,
            message: ByteArray,
        ): ByteArray {
            symmetricOpsCalls.incrementAndGet()
            return delegate.hmacVerified(alias, proofMessage, expectedProof, message)
        }
    }

    private fun activePrivateLan(): OrganizationLan {
        val iface = NetworkInterface.getNetworkInterfaces().toList()
            .first { it.isUp && !it.isLoopback && it.inetAddresses.toList().any { addr -> addr is Inet4Address } }
        val addr = iface.inetAddresses.toList().filterIsInstance<Inet4Address>().first().hostAddress
        val octets = addr.split(".")
        val cidr = "${octets[0]}.${octets[1]}.${octets[2]}.0/24"
        return OrganizationLan(listOf(cidr), iface.name, addr, 0)
    }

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
    fun slowTpmEndToEndLatencyAndCallCountRegressionBenchmark(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(180_000L) {
            val root = Files.createTempDirectory(
                Path.of(System.getProperty("user.home")),
                "pos-slow-tpm-bench-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
            )
            val masterDir = root.resolve("master")
            LanProcessNativeSupport.privateDirectory(masterDir)

            lateinit var slowTpm: SlowTpmCountingKeyCustody
            val masterOs = LanLinuxOriginalOs(masterDir) { underlying ->
                SlowTpmCountingKeyCustody(underlying).also { slowTpm = it }
            }
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(masterDir, os = masterOs)
            val lan = activePrivateLan()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

            val selfRegHandler = object : LocalRpcSelfRegistrationHandler {
                override fun branchInfo(sourceDeviceId: DomainId): LocalRpcBranchInfoResponse =
                    LocalRpcBranchInfoResponse(
                        companyName = "Synthetic Co",
                        branchName = "Slow TPM Cafe",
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
                    return LocalRpcSelfRegistrationStatusResponse(requestId.value, "PENDING")
                }

                override fun queryRegistrationStatus(
                    sourceDeviceId: DomainId,
                    requestId: DomainId,
                ): LocalRpcSelfRegistrationStatusResponse? = null
            }

            var host: DesktopOriginalRpcHostOwner? = null
            var clientRpc: LocalRpcOriginalClientOwner? = null
            var clientTarget: DesktopClientTargetHandle? = null
            var accessToken: OpaqueCredential? = null
            var refreshToken: OpaqueCredential? = null
            try {
                // Bootstrap Master + pair 1 client + enroll 1 employee with TPM delay = 0 ms.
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

                val clientDir = root.resolve("client1")
                LanProcessNativeSupport.privateDirectory(clientDir)
                val clientPlatform = LanLinuxClientTargetPlatform(clientDir)
                val target = DesktopClientTargetHandle(
                    DesktopDevicePairingTarget.prepareNew(clientPlatform, master.coordinates.scope, setOf("POS_CLIENT")),
                )
                clientTarget = target
                val clientSdk = target.acquireSdkIdentity(masterSdk.appId, "Bench Counter 1")
                assertIs<LocalCompanyAuthorityResult.Value<List<LocalDevicePairingReference>>>(
                    masterClient.retainedDevicePairings(),
                )
                val pairActionId = DomainId.random()
                val pairAction = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    masterClient.prepareSdkBoundDevicePairing(pairActionId, clientSdk),
                ).value
                assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    masterClient.reviewDevicePairing(pairAction.originalActionId),
                )
                val proof = target.respond(pairAction.challenge)
                val proved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    masterClient.proveDevicePairingTarget(pairAction, proof),
                ).value
                val pairApproval = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
                    masterClient.approveDevicePairing(proved, "head.one", "synthetic-head-pass-2026".toCharArray()),
                ).value
                assertIs<LocalCredentialAdministrationResult.Applied>(masterClient.admitOriginalDevice(pairApproval))
                val imported = target.importApprovedMaster(LocalDevicePairingMasterTransfer.capture(pairApproval))
                val clientDeviceId = pairApproval.requested.admission.deviceId

                val actorId = DomainId.random()
                val definition = master.account(
                    actor = actorId,
                    login = "bench.cashier",
                    actions = setOf(
                        SecurityAction.CATALOG_READ,
                        SecurityAction.WAREHOUSE_CONFIGURE,
                        SecurityAction.OPERATION_RESULT_RECOVERY,
                    ),
                    devices = setOf(master.coordinates.deviceId, clientDeviceId),
                    administrativeActions = setOf(SecurityAction.WAREHOUSE_CONFIGURE),
                )
                val enrollReq = DomainId.random()
                val preparedEnroll = assertIs<LocalCompanyAuthorityResult.Value<com.ukkera.pos.security.LocalEmployeeEnrollmentAction>>(
                    masterClient.prepareEmployeeEnrollment(enrollReq, definition, true),
                ).value
                val approvedEnroll = assertIs<LocalCompanyAuthorityResult.Value<AndroidLocalEmployeeEnrollmentConnection>>(
                    masterClient.approveEmployeeEnrollment(
                        preparedEnroll,
                        "head.one",
                        "synthetic-head-pass-2026".toCharArray(),
                    ),
                ).value
                assertIs<LocalCredentialAdministrationResult.Applied>(
                    approvedEnroll.provisionAccount(enrollReq, definition, "BenchPass#2026".toCharArray()),
                )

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

                val rpc = openIsolatedRpcClient(scope, target, imported.originalPairingActionId, lan, clientPlatform)
                clientRpc = rpc
                clientTarget = null
                rpc.acquire()
                rpc.connect(endpoint)

                // Warm up initial physical peer registration (first connection census).
                assertNotNull(rpc.fetchSelfRegistrationBranchInfo())

                val authService = rpc.authenticationService()
                val lanBusiness = rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
                val warehouseQuery = ReadRequest(
                    LocalConfigurationProfile.QUERY,
                    LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.WAREHOUSE, limit = 25)),
                )

                // -------------------------------------------------------------------------
                // BENCHMARK 1: Warm pos.registration.branch-info under 200 ms slow TPM
                // -------------------------------------------------------------------------
                slowTpm.setDelays(signMs = 200L, pointMs = 40L)
                slowTpm.resetCounters()
                val branchInfoMark = TimeSource.Monotonic.markNow()
                val info = assertNotNull(rpc.fetchSelfRegistrationBranchInfo())
                val branchInfoMs = branchInfoMark.elapsedNow().inWholeMilliseconds
                val branchInfoSigns = slowTpm.p256SignCalls.get()
                val branchInfoPoints = slowTpm.p256PointCalls.get()
                assertEquals("Slow TPM Cafe", info.branchName)
                println("[WAVE6_SLOW_TPM_BENCHMARK] branch-info (200ms TPM): elapsedMs=$branchInfoMs signs=$branchInfoSigns points=$branchInfoPoints symCheck=${slowTpm.symmetricCheckCalls.get()}")
                assertEquals(0, branchInfoSigns, "Warm branch-info must execute 0 TPM signs")
                assertEquals(0, branchInfoPoints, "Warm branch-info must execute 0 TPM point opens")
                assertTrue(branchInfoMs < 500L, "Warm branch-info exceeded 500 ms budget: ${branchInfoMs}ms")

                // -------------------------------------------------------------------------
                // BENCHMARK 2: Real Employee LOGIN (600k PBKDF2) under realistic 35 ms fTPM
                // -------------------------------------------------------------------------
                slowTpm.setDelays(signMs = 35L, pointMs = 10L)
                slowTpm.resetCounters()
                val loginMark = TimeSource.Monotonic.markNow()
                val loginRes = authService.signIn(
                    connectionId = authService.connectionId,
                    login = LocalLoginIdentifier("bench.cashier"),
                    password = "BenchPass#2026".toCharArray(),
                    explicitDeviceMove = false,
                )
                val loginMs = loginMark.elapsedNow().inWholeMilliseconds
                val loginSigns = slowTpm.p256SignCalls.get()
                val loginPoints = slowTpm.p256PointCalls.get()
                val loginSymChecks = slowTpm.symmetricCheckCalls.get()
                val authed = assertIs<LocalAuthenticationResult.Authenticated>(loginRes)
                accessToken = authed.tokens.access.useBytes(::OpaqueCredential)
                refreshToken = authed.tokens.refresh.useBytes(::OpaqueCredential)
                authed.tokens.destroy()
                val loginPointCallers = slowTpm.formatCallers(slowTpm.pointCallers)
                val loginSymCallers = slowTpm.formatCallers(slowTpm.symCheckCallers)
                println(
                    "[WAVE6_SLOW_TPM_BENCHMARK] LOGIN (35ms fTPM + 600k PBKDF2): elapsedMs=$loginMs " +
                        "signs=$loginSigns points=$loginPoints symCheck=$loginSymChecks" +
                        (if (loginPoints > 0) " pointCallers=[$loginPointCallers]" else "") +
                        (if (loginSymChecks > 0) " symCallers=[$loginSymCallers]" else ""),
                )
                assertTrue(loginSigns <= 6, "LOGIN executed too many TPM signs (expected <= 6, got $loginSigns)")
                assertEquals(0, loginPoints, "LOGIN must execute 0 redundant TPM point opens (got $loginPoints; callers=$loginPointCallers)")
                assertEquals(0, loginSymChecks, "LOGIN must execute 0 redundant symmetric checks (got $loginSymChecks; callers=$loginSymCallers)")

                fun accessCreds(): LocalGatewayCredentials = LocalGatewayCredentials(
                    authService.connectionId,
                    checkNotNull(accessToken).useBytes(::OpaqueCredential),
                )

                // -------------------------------------------------------------------------
                // BENCHMARK 3: pos.auth.exchange (CURRENT) under 200 ms slow TPM
                // -------------------------------------------------------------------------
                slowTpm.setDelays(signMs = 200L, pointMs = 40L)
                slowTpm.resetCounters()
                val currentMark = TimeSource.Monotonic.markNow()
                val currentRes = accessCreds().let { creds ->
                    try { authService.current(creds) } finally { creds.bearer.destroy() }
                }
                val currentMs = currentMark.elapsedNow().inWholeMilliseconds
                val currentSigns = slowTpm.p256SignCalls.get()
                val currentPoints = slowTpm.p256PointCalls.get()
                assertIs<LocalSessionViewResult.Current>(currentRes)
                println("[WAVE6_SLOW_TPM_BENCHMARK] CURRENT (200ms TPM): elapsedMs=$currentMs signs=$currentSigns points=$currentPoints symCheck=${slowTpm.symmetricCheckCalls.get()}")
                assertEquals(0, currentSigns, "CURRENT must execute 0 TPM signs")
                assertEquals(0, currentPoints, "CURRENT must execute 0 TPM point opens")
                assertTrue(currentMs < 500L, "CURRENT exceeded 500 ms budget: ${currentMs}ms")

                // -------------------------------------------------------------------------
                // BENCHMARK 4: Screen Open snapshotBatch (cold + warm) under 200 ms slow TPM
                // -------------------------------------------------------------------------
                slowTpm.setDelays(signMs = 200L, pointMs = 40L)
                slowTpm.resetCounters()
                val coldBatchMark = TimeSource.Monotonic.markNow()
                val coldBatch = accessCreds().let { creds ->
                    try { lanBusiness.snapshotBatch(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, listOf(warehouseQuery)) }
                    finally { creds.bearer.destroy() }
                }
                val coldBatchMs = coldBatchMark.elapsedNow().inWholeMilliseconds
                val coldBatchSigns = slowTpm.p256SignCalls.get()
                val coldBatchPoints = slowTpm.p256PointCalls.get()
                val coldSnapshot = assertIs<LocalMasterChangesBatchReplyV1.Snapshot>(coldBatch)
                println("[WAVE6_SLOW_TPM_BENCHMARK] snapshotBatch cold (200ms TPM): elapsedMs=$coldBatchMs signs=$coldBatchSigns points=$coldBatchPoints")
                assertEquals(0, coldBatchSigns, "Cold snapshotBatch must execute 0 TPM signs")
                assertEquals(0, coldBatchPoints, "Cold snapshotBatch must execute 0 TPM point opens")
                assertTrue(coldBatchMs < 500L, "Cold snapshotBatch exceeded 500 ms budget: ${coldBatchMs}ms")

                slowTpm.resetCounters()
                val warmBatchMark = TimeSource.Monotonic.markNow()
                val warmBatch = accessCreds().let { creds ->
                    try { lanBusiness.snapshotBatch(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, listOf(warehouseQuery)) }
                    finally { creds.bearer.destroy() }
                }
                val warmBatchMs = warmBatchMark.elapsedNow().inWholeMilliseconds
                val warmBatchSigns = slowTpm.p256SignCalls.get()
                val warmBatchPoints = slowTpm.p256PointCalls.get()
                val warmSnapshot = assertIs<LocalMasterChangesBatchReplyV1.Snapshot>(warmBatch)
                val cursorBeforeMutation = warmSnapshot.snapshots.single().cursor
                println("[WAVE6_SLOW_TPM_BENCHMARK] snapshotBatch warm (200ms TPM): elapsedMs=$warmBatchMs signs=$warmBatchSigns points=$warmBatchPoints")
                assertEquals(0, warmBatchSigns, "Warm snapshotBatch must execute 0 TPM signs")
                assertEquals(0, warmBatchPoints, "Warm snapshotBatch must execute 0 TPM point opens")
                assertTrue(warmBatchMs < 500L, "Warm snapshotBatch exceeded 500 ms budget: ${warmBatchMs}ms")

                // -------------------------------------------------------------------------
                // BENCHMARK 5: Background Poll changes.pull (Unchanged) under 200 ms slow TPM
                // -------------------------------------------------------------------------
                slowTpm.resetCounters()
                val pullUnchangedMark = TimeSource.Monotonic.markNow()
                val unchangedReply = accessCreds().let { creds ->
                    try { lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, warehouseQuery, cursorBeforeMutation) }
                    finally { creds.bearer.destroy() }
                }
                val pullUnchangedMs = pullUnchangedMark.elapsedNow().inWholeMilliseconds
                val pullUnchangedSigns = slowTpm.p256SignCalls.get()
                val pullUnchangedPoints = slowTpm.p256PointCalls.get()
                assertIs<LocalMasterChangesReplyV1.Unchanged>(unchangedReply)
                println("[WAVE6_SLOW_TPM_BENCHMARK] changes.pull Unchanged (200ms TPM): elapsedMs=$pullUnchangedMs signs=$pullUnchangedSigns points=$pullUnchangedPoints")
                assertEquals(0, pullUnchangedSigns, "changes.pull must execute 0 TPM signs")
                assertEquals(0, pullUnchangedPoints, "changes.pull must execute 0 TPM point opens")
                assertTrue(pullUnchangedMs < 500L, "changes.pull exceeded 500 ms budget: ${pullUnchangedMs}ms")

                // -------------------------------------------------------------------------
                // BENCHMARK 6: Real Business Mutation (execute) under 100 ms slow TPM
                // -------------------------------------------------------------------------
                slowTpm.setDelays(signMs = 100L, pointMs = 25L)
                slowTpm.resetCounters()
                val whId = DomainId.random()
                val mutationReq = MutationRequest(
                    OperationId.random(),
                    LocalConfigurationProfile.COMMAND,
                    LocalConfigurationCodec.encode(
                        LocalConfigurationRequestV1.ConfigureWarehouse(
                            null,
                            LocalWarehouseV1(whId, LocalNamesV1("Fast Warehouse", "المخزن السريع"), true),
                        ),
                    ),
                )
                val execMark = TimeSource.Monotonic.markNow()
                val execReply = accessCreds().let { creds ->
                    try { lanBusiness.execute(creds, mutationReq) }
                    finally { creds.bearer.destroy() }
                }
                val execMs = execMark.elapsedNow().inWholeMilliseconds
                val execSigns = slowTpm.p256SignCalls.get()
                val execPoints = slowTpm.p256PointCalls.get()
                val execSymChecks = slowTpm.symmetricCheckCalls.get()
                val recorded = assertIs<MutationReply.Recorded>(execReply)
                assertTrue(recorded.committed, "ConfigureWarehouse mutation must commit")
                println("[WAVE6_SLOW_TPM_BENCHMARK] execute ConfigureWarehouse (100ms TPM): elapsedMs=$execMs signs=$execSigns points=$execPoints symCheck=$execSymChecks")
                assertTrue(execSigns <= 3, "Business execute ran too many TPM signs (expected <= 3, got $execSigns)")
                assertEquals(0, execPoints, "Business execute must run 0 redundant TPM point opens (got $execPoints)")
                assertEquals(0, execSymChecks, "Business execute must run 0 redundant symmetric checks (got $execSymChecks)")
                assertTrue(execMs < 500L, "Business execute exceeded 500 ms budget under 100ms TPM: ${execMs}ms")

                // -------------------------------------------------------------------------
                // BENCHMARK 7: Post-Mutation changes.pull (Snapshot) under 200 ms slow TPM
                // -------------------------------------------------------------------------
                slowTpm.setDelays(signMs = 200L, pointMs = 40L)
                slowTpm.resetCounters()
                val pullAfterMark = TimeSource.Monotonic.markNow()
                val afterReply = accessCreds().let { creds ->
                    try { lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, warehouseQuery, cursorBeforeMutation) }
                    finally { creds.bearer.destroy() }
                }
                val pullAfterMs = pullAfterMark.elapsedNow().inWholeMilliseconds
                val pullAfterSigns = slowTpm.p256SignCalls.get()
                val pullAfterPoints = slowTpm.p256PointCalls.get()
                val updatedSnapshot = assertIs<LocalMasterChangesReplyV1.Snapshot>(afterReply)
                println("[WAVE6_SLOW_TPM_BENCHMARK] changes.pull Snapshot (200ms TPM): elapsedMs=$pullAfterMs signs=$pullAfterSigns points=$pullAfterPoints")
                assertEquals(0, pullAfterSigns, "Post-mutation changes.pull must execute 0 TPM signs")
                assertEquals(0, pullAfterPoints, "Post-mutation changes.pull must execute 0 TPM point opens")
                assertTrue(pullAfterMs < 500L, "Post-mutation changes.pull exceeded 500 ms budget: ${pullAfterMs}ms")

                // -------------------------------------------------------------------------
                // BENCHMARK 8: Real-Time Revocation (logout) Security Invariant Sanity Check
                // -------------------------------------------------------------------------
                slowTpm.setDelays(signMs = 0L, pointMs = 0L)
                val logoutCreds = LocalGatewayCredentials(
                    authService.connectionId,
                    checkNotNull(refreshToken).useBytes(::OpaqueCredential),
                )
                val signOut = try { authService.logout(logoutCreds) } finally { logoutCreds.bearer.destroy() }
                assertEquals(LocalSignOutResult.Revoked, signOut)

                val postLogoutCurrent = accessCreds().let { creds ->
                    try { authService.current(creds) } finally { creds.bearer.destroy() }
                }
                assertEquals(LocalSessionViewResult.Denied, postLogoutCurrent, "Revoked session MUST fail CURRENT immediately")

                val postLogoutPullDenied = try {
                    val reply = accessCreds().let { creds ->
                        try { lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, warehouseQuery, updatedSnapshot.cursor) }
                        finally { creds.bearer.destroy() }
                    }
                    reply is LocalMasterChangesReplyV1.Unavailable &&
                        reply.reason == LocalMasterChangesFailureV1.AUTHORIZATION_DENIED
                } catch (failure: RpcFailure) {
                    // Immediate fail-closed rejection at P2pKit RPC authentication/authorization layer
                    // is the strongest revocation outcome: the revoked session never reaches the handler.
                    failure.kind.name == "Unauthorized"
                }
                assertTrue(
                    postLogoutPullDenied,
                    "Revoked session MUST fail changes.pull immediately with Unauthorized or AUTHORIZATION_DENIED",
                )
            } finally {
                runCatching { accessToken?.destroy() }
                runCatching { refreshToken?.destroy() }
                runCatching { clientRpc?.close() }
                runCatching { clientTarget?.close() }
                runCatching { host?.close() }
                runCatching { master.close() }
                scope.cancel()
                root.toFile().deleteRecursively()
            }
        }
    }
}
