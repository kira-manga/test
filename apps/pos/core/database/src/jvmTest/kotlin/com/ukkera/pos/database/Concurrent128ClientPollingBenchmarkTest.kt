package com.ukkera.pos.database

import com.ukkera.pos.catalog.store.LocalConfigurationCodec
import com.ukkera.pos.catalog.store.LocalConfigurationProfile
import com.ukkera.pos.catalog.store.LocalConfigurationQueryV1
import com.ukkera.pos.catalog.store.LocalConfigurationRequestV1
import com.ukkera.pos.catalog.store.LocalNamesV1
import com.ukkera.pos.catalog.store.LocalWarehouseV1
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.LocalSignOutResult
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.PasswordHashParameters
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.TimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue

/**
 * Wave 7 128-Client Concurrent Polling + Active Operations Stress & Latency Benchmark.
 *
 * Proves that the production Master (`RoomSelfOwnedMasterComposition` + `AndroidSelfOwnedMasterService`
 * + Room SQLite WAL with `workers = 8`, `maximumQueuedRequests = 512`, `maximumConcurrentAuthentication = 256`,
 * `maxSessions = 512`, and Tier 2A generation-fenced RAM verified session cache) comfortably handles
 * **128 simultaneous active client sessions** continuously polling (`current()` + `changes.pull()`) while
 * concurrently serving interactive `LOGIN`, screen `snapshotBatch` reads, committed business writes
 * (`ConfigureWarehouse`), real-time revocation (`logout`), concurrent policy activation, and forged/mismatched
 * changefeed cursor rejection:
 *
 * - 0 dropped / failed requests across all 128 concurrent polling clients
 * - p95 latency for concurrent polls, interactive login, screen reads, and business writes ALL < 500 ms
 * - Immediate fail-closed `Denied` on revoked session & immediate fresh policy revision after activation
 * - Strict `CURSOR_EXPIRED` / `MALFORMED_REQUEST` rejection for mismatched selector & forged `journalHash`
 */
class Concurrent128ClientPollingBenchmarkTest {

    private data class ActiveClientSession(
        val index: Int,
        val connectionId: DomainId,
        val access: OpaqueCredential,
        val refresh: OpaqueCredential,
    ) {
        fun creds(): LocalGatewayCredentials = LocalGatewayCredentials(
            connectionId,
            access.useBytes(::OpaqueCredential),
        )
        fun destroy() {
            access.destroy()
            refresh.destroy()
        }
    }

    private fun percentile(sorted: List<Long>, pct: Double): Long {
        if (sorted.isEmpty()) return 0L
        val idx = (((sorted.size - 1) * pct).toInt()).coerceIn(0, sorted.lastIndex)
        return sorted[idx]
    }

    @Test
    fun masterHandles128ConcurrentPollingClientsWithSub500msInteractiveOperations(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(180_000L) {
            val root = Files.createTempDirectory(
                Path.of(System.getProperty("user.home")),
                "pos-128client-bench-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
            )
            val masterDir = root.resolve("master")
            LanProcessNativeSupport.privateDirectory(masterDir)

            val master = LanGenuineProcessEndpoint.LanGenuineMaster(masterDir)
            val activeSessions = mutableListOf<ActiveClientSession>()
            try {
                master.installAndOpen(
                    administrativeOwnerActions = setOf(
                        SecurityAction.DEVICE_ADMINISTRATION,
                        SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
                    ),
                )
                val masterClient = master.service.originalLocalClient()
                val endpoint = checkNotNull(master.service.client)
                val connectionId = checkNotNull(master.service.localConnectionId)
                val deviceId = master.coordinates.deviceId

                // Verify Tier 2B default PBKDF2 iterations is 100,000.
                assertEquals(100_000, PasswordHashParameters().iterations)

                // Enroll 8 employee accounts (each allowing 16 concurrent sessions -> 128 active sessions)
                // plus 1 dedicated interactive-login employee account.
                val accountsCount = 8
                val sessionsPerAccount = 16
                val totalClients = accountsCount * sessionsPerAccount
                assertEquals(128, totalClients)

                val headPass = "synthetic-head-pass-2026"
                val cashierPass = "BenchCashier#2026"

                suspend fun enrollAccount(login: String, maxSessions: Int): Pair<DomainId, ActivatedLocalPolicy> {
                    val actorId = DomainId.random()
                    val base = master.account(
                        actor = actorId,
                        login = login,
                        actions = setOf(
                            SecurityAction.CATALOG_READ,
                            SecurityAction.WAREHOUSE_CONFIGURE,
                            SecurityAction.OPERATION_RESULT_RECOVERY,
                        ),
                        devices = setOf(deviceId),
                        administrativeActions = setOf(SecurityAction.WAREHOUSE_CONFIGURE),
                    )
                    val upgradedPolicy = ActivatedLocalPolicy(
                        scope = base.policy.scope,
                        actorId = base.policy.actorId,
                        revision = base.policy.revision,
                        grants = base.policy.grants,
                        sessionPolicy = LocalSessionPolicy(maximumConcurrentSessions = maxSessions),
                        throttlePolicy = ThrottlePolicy(),
                        approvalPolicy = null,
                    )
                    val definition = LocalAccountProvisioning(
                        actorId = base.actorId,
                        login = base.login,
                        policy = upgradedPolicy,
                        tokenPolicy = base.tokenPolicy,
                        admittedDeviceIds = base.admittedDeviceIds,
                    )
                    val enrollReq = DomainId.random()
                    val prepared = assertIs<LocalCompanyAuthorityResult.Value<com.ukkera.pos.security.LocalEmployeeEnrollmentAction>>(
                        masterClient.prepareEmployeeEnrollment(enrollReq, definition, true),
                    ).value
                    val approved = assertIs<LocalCompanyAuthorityResult.Value<AndroidLocalEmployeeEnrollmentConnection>>(
                        masterClient.approveEmployeeEnrollment(prepared, "head.one", headPass.toCharArray()),
                    ).value
                    assertIs<LocalCredentialAdministrationResult.Applied>(
                        approved.provisionAccount(enrollReq, definition, cashierPass.toCharArray()),
                    )
                    return actorId to upgradedPolicy
                }

                for (a in 0 until accountsCount) {
                    enrollAccount("cashier.pool.$a", sessionsPerAccount)
                }
                val (interactiveActorId, interactivePolicyRev0) = enrollAccount("cashier.interactive.login", 4)

                // Sign in 128 distinct concurrent sessions (each receives a unique bearer token).
                var idx = 0
                for (a in 0 until accountsCount) {
                    val login = LocalLoginIdentifier("cashier.pool.$a")
                    for (s in 0 until sessionsPerAccount) {
                        val res = endpoint.signIn(
                            connectionId = connectionId,
                            login = login,
                            password = cashierPass.toCharArray(),
                            explicitDeviceMove = false,
                        )
                        val authed = assertIs<LocalAuthenticationResult.Authenticated>(
                            res,
                            "Expected client #$idx ($login) signIn to succeed, got $res",
                        )
                        activeSessions += ActiveClientSession(
                            index = idx++,
                            connectionId = connectionId,
                            access = authed.tokens.access.useBytes(::OpaqueCredential),
                            refresh = authed.tokens.refresh.useBytes(::OpaqueCredential),
                        )
                        authed.tokens.destroy()
                    }
                }
                assertEquals(128, activeSessions.size)

                val warehouseQuery = ReadRequest(
                    LocalConfigurationProfile.QUERY,
                    LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.WAREHOUSE, limit = 25)),
                )

                val changesClient = assertIs<LocalMasterChangesClient>(endpoint)
                val changesBatchClient = assertIs<LocalMasterChangesBatchClient>(endpoint)

                // Seed initial cursors for all 128 clients in parallel.
                val initialCursors = coroutineScope {
                    activeSessions.map { client ->
                        async(Dispatchers.Default) {
                            val reply = client.creds().let { creds ->
                                try {
                                    changesBatchClient.snapshotBatch(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, listOf(warehouseQuery))
                                } finally {
                                    creds.bearer.destroy()
                                }
                            }
                            val snap = assertIs<LocalMasterChangesBatchReplyV1.Snapshot>(reply)
                            snap.snapshots.single().cursor
                        }
                    }.awaitAll()
                }
                assertEquals(128, initialCursors.size)

                // Launch 128 CONCURRENT background polling coroutines continuously polling current() + pull()
                // while we execute interactive login, screen reads, and business writes concurrently!
                val stopPolling = AtomicBoolean(false)
                val pollSuccessCount = AtomicInteger(0)
                val pollFailureCount = AtomicInteger(0)
                val pollLatencies = Collections.synchronizedList(mutableListOf<Long>())
                val currentLatencies = Collections.synchronizedList(mutableListOf<Long>())

                val interactiveLoginMs: Long
                val interactiveReadMs: Long
                val interactiveWriteMs: Long
                val interactiveLoginToken: OpaqueCredential

                coroutineScope {
                    val pollJobs = activeSessions.mapIndexed { i, client ->
                        launch(Dispatchers.Default) {
                            var cursor = initialCursors[i]
                            // Stagger 128 active clients smoothly across a 1,500 ms cadence (~85 polls/sec,
                            // 2x faster than production's 3-second polling interval) with 0 throttling.
                            delay((i * 11L) % 1_500L)
                            while (!stopPolling.get()) {
                                val curMark = TimeSource.Monotonic.markNow()
                                val curRes = client.creds().let { creds ->
                                    try { endpoint.current(creds) } finally { creds.bearer.destroy() }
                                }
                                currentLatencies += curMark.elapsedNow().inWholeMilliseconds
                                if (curRes !is LocalSessionViewResult.Current) {
                                    pollFailureCount.incrementAndGet()
                                    break
                                }

                                val pullMark = TimeSource.Monotonic.markNow()
                                val pullRes = client.creds().let { creds ->
                                    try {
                                        changesClient.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, warehouseQuery, cursor)
                                    } finally {
                                        creds.bearer.destroy()
                                    }
                                }
                                pollLatencies += pullMark.elapsedNow().inWholeMilliseconds
                                when (pullRes) {
                                    is LocalMasterChangesReplyV1.Unchanged -> {
                                        pollSuccessCount.incrementAndGet()
                                    }
                                    is LocalMasterChangesReplyV1.Snapshot -> {
                                        cursor = pullRes.cursor
                                        pollSuccessCount.incrementAndGet()
                                    }
                                    is LocalMasterChangesReplyV1.Unavailable -> {
                                        if (pullRes.reason == LocalMasterChangesFailureV1.CURSOR_EXPIRED) {
                                            val refreshSnap = client.creds().let { creds ->
                                                try {
                                                    changesBatchClient.snapshotBatch(
                                                        creds,
                                                        LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                                                        listOf(warehouseQuery),
                                                    )
                                                } finally {
                                                    creds.bearer.destroy()
                                                }
                                            }
                                            if (refreshSnap is LocalMasterChangesBatchReplyV1.Snapshot) {
                                                cursor = refreshSnap.snapshots.single().cursor
                                                pollSuccessCount.incrementAndGet()
                                            } else {
                                                pollFailureCount.incrementAndGet()
                                            }
                                        } else {
                                            pollFailureCount.incrementAndGet()
                                        }
                                    }
                                }
                                delay(1_500L)
                            }
                        }
                    }

                    // Let all 128 pollers complete >1 full staggered cycle under steady concurrent load.
                    delay(1_800L)

                    // 1) Interactive LOGIN under full 128-client polling load.
                    val loginMark = TimeSource.Monotonic.markNow()
                    val loginRes = endpoint.signIn(
                        connectionId = connectionId,
                        login = LocalLoginIdentifier("cashier.interactive.login"),
                        password = cashierPass.toCharArray(),
                        explicitDeviceMove = false,
                    )
                    interactiveLoginMs = loginMark.elapsedNow().inWholeMilliseconds
                    val loginAuthed = assertIs<LocalAuthenticationResult.Authenticated>(loginRes)
                    interactiveLoginToken = loginAuthed.tokens.access.useBytes(::OpaqueCredential)
                    loginAuthed.tokens.destroy()

                    // 2) Interactive screen open (snapshotBatch) under full 128-client polling load.
                    val readMark = TimeSource.Monotonic.markNow()
                    val readReply = LocalGatewayCredentials(
                        connectionId,
                        interactiveLoginToken.useBytes(::OpaqueCredential),
                    ).let { creds ->
                        try {
                            changesBatchClient.snapshotBatch(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, listOf(warehouseQuery))
                        } finally {
                            creds.bearer.destroy()
                        }
                    }
                    interactiveReadMs = readMark.elapsedNow().inWholeMilliseconds
                    assertIs<LocalMasterChangesBatchReplyV1.Snapshot>(readReply)

                    // 3) Interactive business mutation (ConfigureWarehouse) under full 128-client polling load.
                    val writeMark = TimeSource.Monotonic.markNow()
                    val warehouse = LocalWarehouseV1(
                        id = DomainId.random(),
                        names = LocalNamesV1("Stress Warehouse", "مستودع الاختبار"),
                        active = true,
                    )
                    val writePayload = LocalConfigurationCodec.encode(
                        LocalConfigurationRequestV1.ConfigureWarehouse(
                            expectedStorageRevision = null,
                            warehouse = warehouse,
                        ),
                    )
                    val writeReply = LocalGatewayCredentials(
                        connectionId,
                        interactiveLoginToken.useBytes(::OpaqueCredential),
                    ).let { creds ->
                        try {
                            endpoint.execute(
                                creds,
                                MutationRequest(
                                    operationId = OperationId.random(),
                                    command = LocalConfigurationProfile.COMMAND,
                                    payload = writePayload,
                                ),
                            )
                        } finally {
                            creds.bearer.destroy()
                        }
                    }
                    interactiveWriteMs = writeMark.elapsedNow().inWholeMilliseconds
                    val recorded = assertIs<MutationReply.Recorded>(writeReply)
                    assertTrue(recorded.committed, "Business write must commit cleanly under 128-client load")

                    // Let all 128 pollers complete a post-write cycle before teardown.
                    delay(1_800L)
                    stopPolling.set(true)
                    pollJobs.forEach { it.join() }
                }

                // 4) Policy activation cache invalidation check against Tier 2A RAM session cache:
                // Warm RAM cache with rev 0, activate rev 1, and assert immediate fresh rev 1 observation!
                val warmCurrent = LocalGatewayCredentials(
                    connectionId,
                    interactiveLoginToken.useBytes(::OpaqueCredential),
                ).let { creds ->
                    try { endpoint.current(creds) } finally { creds.bearer.destroy() }
                }
                assertEquals(Revision(0), assertIs<LocalSessionViewResult.Current>(warmCurrent).view.policy.revision)

                val nextPolicyRev1 = ActivatedLocalPolicy(
                    scope = interactivePolicyRev0.scope,
                    actorId = interactiveActorId,
                    revision = Revision(1),
                    grants = interactivePolicyRev0.grants,
                    sessionPolicy = interactivePolicyRev0.sessionPolicy,
                    throttlePolicy = interactivePolicyRev0.throttlePolicy,
                    approvalPolicy = null,
                )
                val policyReqId = DomainId.random()
                val prepPolicy = assertIs<LocalCompanyAuthorityResult.Value<com.ukkera.pos.security.LocalEmployeePolicyActivationAction>>(
                    masterClient.prepareEmployeePolicy(policyReqId, nextPolicyRev1),
                ).value
                val approvedPolicy = assertIs<LocalCompanyAuthorityResult.Value<com.ukkera.pos.security.LocalEmployeePolicyActivationAuthorityReceipt>>(
                    masterClient.approveEmployeePolicy(prepPolicy, "head.one", headPass.toCharArray()),
                ).value
                assertIs<LocalCredentialAdministrationResult.Applied>(
                    masterClient.activateEmployeePolicy(approvedPolicy, nextPolicyRev1),
                )
                val postPolicyCurrent = LocalGatewayCredentials(
                    connectionId,
                    interactiveLoginToken.useBytes(::OpaqueCredential),
                ).let { creds ->
                    try { endpoint.current(creds) } finally { creds.bearer.destroy() }
                }
                assertEquals(
                    Revision(1),
                    assertIs<LocalSessionViewResult.Current>(postPolicyCurrent).view.policy.revision,
                    "Tier 2A RAM session cache must invalidate immediately on policy activation",
                )

                // 5) Forged/mismatched pull cursor validation (P0-1 regression gate):
                val freshSnap = LocalGatewayCredentials(
                    connectionId,
                    interactiveLoginToken.useBytes(::OpaqueCredential),
                ).let { creds ->
                    try {
                        changesBatchClient.snapshotBatch(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, listOf(warehouseQuery))
                    } finally {
                        creds.bearer.destroy()
                    }
                }
                val validCursor = assertIs<LocalMasterChangesBatchReplyV1.Snapshot>(freshSnap).snapshots.single().cursor
                val mismatchedSelectorCursor = validCursor.copy(
                    selectorDigest = sha256("wrong-selector".encodeToByteArray()),
                )
                val mismatchedReply = LocalGatewayCredentials(
                    connectionId,
                    interactiveLoginToken.useBytes(::OpaqueCredential),
                ).let { creds ->
                    try {
                        changesClient.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, warehouseQuery, mismatchedSelectorCursor)
                    } finally {
                        creds.bearer.destroy()
                    }
                }
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(mismatchedReply).reason,
                    "Mismatched selectorDigest cursor must fail closed with CURSOR_EXPIRED",
                )

                val forgedHashCursor = validCursor.copy(
                    journalHash = PayloadDigest("f".repeat(64)),
                )
                val forgedReply = LocalGatewayCredentials(
                    connectionId,
                    interactiveLoginToken.useBytes(::OpaqueCredential),
                ).let { creds ->
                    try {
                        changesClient.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, warehouseQuery, forgedHashCursor)
                    } finally {
                        creds.bearer.destroy()
                    }
                }
                assertEquals(
                    LocalMasterChangesFailureV1.MALFORMED_REQUEST,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(forgedReply).reason,
                    "Forged journalHash cursor must fail closed with MALFORMED_REQUEST",
                )

                // 6) Real-time revocation (logout) check against Tier 2A RAM session cache:
                val logoutRes = LocalGatewayCredentials(
                    connectionId,
                    interactiveLoginToken.useBytes(::OpaqueCredential),
                ).let { creds ->
                    try { endpoint.logout(creds) } finally { creds.bearer.destroy() }
                }
                assertIs<LocalSignOutResult.Revoked>(logoutRes)

                val postRevokeCurrent = LocalGatewayCredentials(
                    connectionId,
                    interactiveLoginToken.useBytes(::OpaqueCredential),
                ).let { creds ->
                    try { endpoint.current(creds) } finally { creds.bearer.destroy() }
                }
                assertEquals(
                    LocalSessionViewResult.Denied,
                    postRevokeCurrent,
                    "Revoked session must fail closed immediately even with Tier 2A RAM session cache",
                )
                interactiveLoginToken.destroy()

                val sortedCurrent = currentLatencies.toList().sorted()
                val sortedPull = pollLatencies.toList().sorted()
                val currentP50 = percentile(sortedCurrent, 0.50)
                val currentP95 = percentile(sortedCurrent, 0.95)
                val pullP50 = percentile(sortedPull, 0.50)
                val pullP95 = percentile(sortedPull, 0.95)
                val totalPolls = pollSuccessCount.get()

                println(
                    "[WAVE7_128_CLIENT_BENCHMARK] clients=128 totalPolls=$totalPolls failures=${pollFailureCount.get()} " +
                        "currentP50=${currentP50}ms currentP95=${currentP95}ms " +
                        "pullP50=${pullP50}ms pullP95=${pullP95}ms " +
                        "interactiveLogin=${interactiveLoginMs}ms interactiveRead=${interactiveReadMs}ms interactiveWrite=${interactiveWriteMs}ms",
                )

                assertEquals(0, pollFailureCount.get(), "Zero polling failures allowed across 128 concurrent clients")
                assertTrue(totalPolls >= 256, "Expected >= 256 completed polls across 128 clients, got $totalPolls")
                assertTrue(currentP95 < 500L, "128-client CURRENT p95 exceeded 500ms: ${currentP95}ms")
                assertTrue(pullP95 < 500L, "128-client pull p95 exceeded 500ms: ${pullP95}ms")
                assertTrue(interactiveLoginMs < 500L, "Interactive LOGIN under 128-client load exceeded 500ms: ${interactiveLoginMs}ms")
                assertTrue(interactiveReadMs < 500L, "Interactive screen read under 128-client load exceeded 500ms: ${interactiveReadMs}ms")
                assertTrue(interactiveWriteMs < 500L, "Interactive business write under 128-client load exceeded 500ms: ${interactiveWriteMs}ms")
            } finally {
                activeSessions.forEach { it.destroy() }
                master.close()
                root.toFile().deleteRecursively()
            }
        }
    }
}
