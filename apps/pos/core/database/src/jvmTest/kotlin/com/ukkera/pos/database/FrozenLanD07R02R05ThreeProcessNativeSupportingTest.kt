package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchStorage
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.*
import com.ukkera.pos.recovery.*
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.core.ConnectionState
import dev.p2pkit.core.P2pKit
import dev.p2pkit.core.TransportKind
import dev.p2pkit.core.dsl.P2pKitBuilder
import dev.p2pkit.core.dsl.TransportsBuilder
import dev.p2pkit.core.dsl.jvmSecureIdentityStore
import dev.p2pkit.core.security.JvmSecureIdentityStore
import dev.p2pkit.core.transport.DataTransport
import dev.p2pkit.core.transport.HasLocalTcpEndpoint
import dev.p2pkit.core.transport.InternalPeer
import dev.p2pkit.core.transport.RawConnection
import dev.p2pkit.core.transport.TransportCapability
import dev.p2pkit.core.transport.TransportContext
import dev.p2pkit.core.transport.TransportDescriptor
import dev.p2pkit.core.transport.TransportFactory
import dev.p2pkit.core.transport.TransportPair
import dev.p2pkit.provisioning.desktop.jvm
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcExecutionEvidence
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import dev.p2pkit.rpc.RpcFailurePhase
import dev.p2pkit.rpc.RpcPlatform
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.*
import kotlin.time.Clock

/**
 * Self-authored three-process, real-TCP production-binding verification for frozen cases
 * `LAN-D07`, `LAN-R02`, and `LAN-R05` with fixtures `F-BASE` and `F-RETAIL` /
 * `F-RETAIL.external_sale` from `qa/pos/designs/lan-master-client-v1/{cases,fixtures}.json`
 * (under #608 / #223). Frozen design files are untouched.
 *
 * Architecture:
 * - Three independent OS JVM processes per test (`master` + `client1` + `client2`, asserting
 *   distinct OS PIDs; in `LAN-D07`, Master itself runs as a killable child OS JVM across four
 *   distinct Master OS PIDs terminated with real `Process.destroyForcibly()` at deterministic
 *   pre-commit, post-commit-before-reply, and indeterminate external-sale commit cuts).
 * - Three separate protected storage roots (`rwx------`) and independent native/software key owners.
 * - Real loopback OS TCP (`127.0.0.1`) beneath official P2pKit `RpcHost`/`RpcClient` Noise +
 *   authenticated-v2 with deterministic bind-port control (enabling genuine hostile-host
 *   old-address replacement in `LAN-R02`), inbound/outbound frame holds, and flap injection.
 */
class FrozenLanD07R02R05ThreeProcessNativeSupportingTest {
    private val effectiveFrom = UtcInstant.parseCanonical("2026-01-01T00:00:00Z")

    private fun id(): DomainId = DomainId.random()
    private fun op(): OperationId = OperationId.random()
    private fun money(minor: Long): Money = Money(Currency.EGP, minor)
    private fun qty(unit: DomainId, value: Long): Quantity = Quantity(unit, value, 0)
    private fun now(): UtcInstant = UtcInstant(Clock.System.now())
    private fun digest(label: String): String = sha256(label.encodeToByteArray()).value
    private fun evidence(label: String): RecoveryEvidenceRef = RecoveryEvidenceRef(id(), digest(label))

    private fun committed(reply: MutationReply): MutationReply.Recorded {
        val rec = assertIs<MutationReply.Recorded>(
            reply,
            "Expected Recorded(committed=true) but got $reply (reason=${(reply as? MutationReply.Deferred)?.reason})",
        )
        assertTrue(rec.committed, "Expected committed=true but got code=${rec.code}")
        return rec
    }

    private suspend fun <T> retryOnBusyAuthority(label: String, block: suspend () -> LocalCompanyAuthorityResult<T>): T =
        withTimeout(10_000L) {
            while (true) {
                when (val res = block()) {
                    is LocalCompanyAuthorityResult.Value -> return@withTimeout res.value
                    is LocalCompanyAuthorityResult.Unavailable -> {
                        if (res.nativeReason?.name == "BUSY") {
                            delay(50)
                            continue
                        }
                        fail("$label failed: $res")
                    }
                }
            }
            error("unreachable")
        }

    private suspend fun retryOnBusyAdmin(
        label: String,
        call: suspend () -> LocalCredentialAdministrationResult,
    ) = withTimeout(10_000L) {
        while (true) {
            when (val res = call()) {
                is LocalCredentialAdministrationResult.Applied -> return@withTimeout
                LocalCredentialAdministrationResult.Busy -> {
                    delay(50)
                    continue
                }
                else -> fail("$label failed: $res")
            }
        }
    }

    private fun testClasspath(): String = System.getProperty("java.class.path")

    private fun launchClientProcess(caseId: String, role: String, root: Path): Process {
        val javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val logFile = root.resolve("$role.log").toFile()
        val cmd = listOf(
            javaBin,
            "-Xmx768m",
            "-D${LanGenuinePaymentSupport.ENABLE_PROPERTY}=true",
            "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}",
            "-cp",
            testClasspath(),
            FrozenLanD07R02R05ClientProcess::class.java.name,
            caseId,
            role,
            root.toAbsolutePath().toString(),
        )
        val pb = ProcessBuilder(cmd)
        pb.redirectErrorStream(true)
        pb.redirectOutput(logFile)
        return pb.start()
    }

    private fun launchD07MasterProcess(phase: String, root: Path, logSuffix: String): Process {
        val javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val logFile = root.resolve("master$logSuffix.log").toFile()
        val cmd = listOf(
            javaBin,
            "-Xmx1024m",
            "-D${LanGenuinePaymentSupport.ENABLE_PROPERTY}=true",
            "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}",
            "-cp",
            testClasspath(),
            FrozenLanD07MasterProcess::class.java.name,
            phase,
            root.toAbsolutePath().toString(),
        )
        val pb = ProcessBuilder(cmd)
        pb.redirectErrorStream(true)
        pb.redirectOutput(logFile)
        return pb.start()
    }

    private fun launchR02HostileMasterProcess(bindPort: Int, root: Path): Process {
        val javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val logFile = root.resolve("hostile-master.log").toFile()
        val cmd = listOf(
            javaBin,
            "-Xmx768m",
            "-D${LanGenuinePaymentSupport.ENABLE_PROPERTY}=true",
            "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}",
            "-cp",
            testClasspath(),
            FrozenLanR02HostileMasterProcess::class.java.name,
            bindPort.toString(),
            root.toAbsolutePath().toString(),
        )
        val pb = ProcessBuilder(cmd)
        pb.redirectErrorStream(true)
        pb.redirectOutput(logFile)
        return pb.start()
    }

    private suspend fun awaitKeyCheckingProcesses(
        exchange: LanFixtureExchange,
        key: String,
        root: Path,
        vararg processes: Pair<String, Process?>,
        timeoutMs: Long = 360_000L,
    ): ByteArray {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            exchange.read(key)?.let { return it }
            for ((name, p) in processes) {
                if (p != null && !p.isAlive) {
                    exchange.read(key)?.let { return it }
                    val logs = readLogsTail(root)
                    fail("$name exited early (exit=${p.exitValue()}) while waiting for '$key'\n$logs")
                }
            }
            delay(50)
        }
        fail("Timed out after ${timeoutMs}ms waiting for '$key'\n${readLogsTail(root)}")
    }

    private fun readLogsTail(root: Path): String =
        if (!Files.isDirectory(root)) "(no log dir)"
        else Files.list(root).use { stream ->
            stream.filter { it.fileName.toString().endsWith(".log") }
                .sorted()
                .map { f -> "=== ${f.fileName} ===\n${Files.readString(f).takeLast(4000)}" }
                .toList()
                .joinToString("\n")
        }

    private fun finishProcesses(root: Path, vararg processes: Pair<String, Process?>, onError: () -> Unit) {
        val failures = mutableListOf<String>()
        for ((name, p) in processes) {
            if (p == null) continue
            val exited = p.waitFor(120, TimeUnit.SECONDS)
            if (!exited) {
                p.destroyForcibly()
                failures += "$name did not exit within 120s"
            } else if (p.exitValue() != 0) {
                failures += "$name exited with ${p.exitValue()}"
            }
        }
        if (failures.isNotEmpty()) {
            onError()
            fail("Child JVM failures: ${failures.joinToString("; ")}\n${readLogsTail(root)}")
        }
    }

    private inner class MasterNode(val root: Path, val includeLifecycleAdmin: Boolean = false) {
        val os = LanLinuxOriginalOs(root)
        val profile = SelfOwnedNativeProfileV1.LIVE
        val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        lateinit var coordinates: SelfOwnedAllocationCoordinatesV1
            private set
        lateinit var service: AndroidSelfOwnedMasterService
            private set
        lateinit var publications: LocalCompanyBusinessPublications
            private set
        var runtime: DesktopLocalBranchRuntime? = null
            private set
        private var opened: AndroidSelfOwnedMasterService? = null
        private var enrolled = false

        private fun <T> provisioner(block: (SelfOwnedDesktopProvisionerV2) -> T): T {
            val platform = DesktopSelfOwnedOriginalPlatform(os)
            val work = AndroidOwnedInstallationWork(
                checkNotNull(AndroidProvisionerProcessLease.acquire(profile)),
                platform.process,
            )
            try {
                val environment = platform.captureEnvironment(work, profile, preparation = true)
                val registry = platform.provisionerRegistry(environment, work)
                registry.openNative()
                try {
                    return block(
                        SelfOwnedDesktopProvisionerV2(
                            environment,
                            registry as SelfOwnedProvisionerRegistryStoreV2,
                            platform.provisionerKeys(environment, registry, work),
                            work,
                        ),
                    )
                } finally {
                    registry.closeNative()
                }
            } finally {
                runBlocking { withTimeout(30_000L) { work.requestClose { }.await() } }
            }
        }

        fun ownerAccount(actor: DomainId, devices: Set<DomainId>): LocalAccountProvisioning {
            val adminActions = if (includeLifecycleAdmin) {
                MASTER_ADMIN_ACTIONS + SecurityAction.MASTER_LIFECYCLE
            } else {
                MASTER_ADMIN_ACTIONS
            }
            val actions = if (includeLifecycleAdmin) {
                MASTER_ACTIONS + SecurityAction.MASTER_LIFECYCLE
            } else {
                MASTER_ACTIONS
            }
            val grants = actions.flatMap { action ->
                val verbs = if (action in adminActions) {
                    listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER)
                } else {
                    listOf(PermissionVerb.PERFORM)
                }
                verbs.map { verb ->
                    PermissionGrant(
                        Permission(action, verb),
                        coordinates.scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                        OwnerAccess.ANY_OWNER,
                        actor,
                    )
                }
            }
            return LocalAccountProvisioning(
                actor,
                LocalLoginIdentifier(MASTER_LOGIN),
                ActivatedLocalPolicy(
                    coordinates.scope,
                    actor,
                    Revision(0),
                    grants,
                    LocalSessionPolicy(4),
                    ThrottlePolicy(),
                    approvalPolicy = null,
                ),
                LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                devices,
            )
        }

        fun employeeAccount(actor: DomainId, login: String, devices: Set<DomainId>): LocalAccountProvisioning {
            val grants = CASHIER_ACTIONS.map { action ->
                PermissionGrant(
                    Permission(action, PermissionVerb.PERFORM),
                    coordinates.scope,
                    GrantEffect.ALLOW,
                    PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                    OwnerAccess.OWN_ONLY,
                    actor,
                )
            }
            return LocalAccountProvisioning(
                actor,
                LocalLoginIdentifier(login),
                ActivatedLocalPolicy(
                    coordinates.scope,
                    actor,
                    Revision(0),
                    grants,
                    LocalSessionPolicy(16),
                    ThrottlePolicy(),
                    approvalPolicy = null,
                ),
                LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                devices,
            )
        }

        suspend fun installAndOpen(label: String) {
            val founding = LocalCompanyFoundingFactsV1(
                SelfOwnedCompanyFactsV1("Synthetic $label Company", "Synthetic Installer", "installer.one", SelfOwnedKeyProtectionV1.OS_ISOLATED),
                "Synthetic Head",
                HEAD_LOGIN,
                LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
                LocalCompanyHeadPurposeV1.entries.toSet(),
            )
            val company = provisioner { p ->
                p.completeNewCompanyAndHead(
                    p.prepareNewCompanyAndHead(founding),
                    INSTALLER_PASSWORD.toCharArray(),
                    HEAD_PASSWORD.toCharArray(),
                )
            }
            provisioner { p ->
                p.issueOriginalPreparation(
                    p.prepareOriginalBranch("Synthetic $label Branch", company.rootFingerprint),
                    "installer.one",
                    INSTALLER_PASSWORD.toCharArray(),
                )
            }
            val prepared = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.prepare(os, profile))
            coordinates = prepared.context.materialAtOpen.coordinates
            prepared.context.close()

            val original = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
            val installing = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(factory.forOriginalInstallation(original.context)).service
            opened = installing
            service = installing
            val owner = ownerAccount(coordinates.firstActorId, setOf(coordinates.deviceId))
            val definition = installing.prepareOriginalDefinition(owner, Revision(1)).definition
            var outcome = installing.installOriginal(
                definition,
                HEAD_LOGIN,
                HEAD_PASSWORD.toCharArray(),
                MASTER_PASSWORD.toCharArray(),
            )
            if (outcome == LocalMasterInstallationOutcome.AcknowledgementPending) {
                outcome = installing.resumeOriginalAcknowledgement()
            }
            assertIs<LocalMasterInstallationOutcome.Installed>(outcome)
            assertTrue(installing.quiesceAndClose())
            opened = null
            openOperational()
        }

        suspend fun openOperational() {
            check(opened == null)
            val operational = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
            val openedCoords = operational.context.materialAtOpen.coordinates
            assertEquals(coordinates.scope, openedCoords.scope)
            assertEquals(coordinates.deviceId, openedCoords.deviceId)
            publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
                operational.context.readOriginalBusinessPublications(),
            ).value
            val storage = DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile))
            val physical = checkNotNull(DesktopOriginalPhysicalJournalExecutionGate.create(factory.owner, storage))
            val signatureVerifier = NativeCompanyPublicationSignatureVerifier(publications.trust)
            val registry = LocalBranchCommerceRegistry(
                signatureVerifier,
                LocalCatalogReturnPolicySource(signatureVerifier),
                UnavailableSalesRecordingCapacity,
                UnavailableSalesPhysicalRecordingCapacityV2,
                retailParticipants = physical,
                nativePublications = publications,
            )
            val composed = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
                factory.fromOriginalContext(
                    operational.context,
                    registry.commands,
                    registry.reads,
                    physical,
                    registry.nativeOriginalImports,
                    registry.stockProjection,
                    registry.historyProducer,
                ),
            )
            service = composed.service
            opened = service
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, service.mode.value)
            assertTrue(
                physical.acquireRemoteOriginalOwner(
                    service.originalLocalClient(),
                    if (enrolled) DistributedPhysicalNativeAction.REOPEN_EXISTING else DistributedPhysicalNativeAction.ENROLL_ORIGINAL,
                ),
            )
            runtime = checkNotNull(
                DesktopLocalBranchRuntime.connectOriginal(
                    factory.owner,
                    service,
                    if (enrolled) LocalOriginalClientJournalAction.REOPEN_EXISTING else LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT,
                    storage,
                ),
            )
            enrolled = true
        }

        suspend fun openHeldLifecycleOnly(): AndroidSelfOwnedMasterService {
            check(opened == null)
            val ctx = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
            val heldPubs = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
                ctx.context.readOriginalBusinessPublications(),
            ).value
            val sigVerifier = NativeCompanyPublicationSignatureVerifier(heldPubs.trust)
            val registry = LocalBranchCommerceRegistry(
                sigVerifier,
                LocalCatalogReturnPolicySource(sigVerifier),
                UnavailableSalesRecordingCapacity,
                UnavailableSalesPhysicalRecordingCapacityV2,
                nativePublications = heldPubs,
            )
            val held = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
                factory.forOriginalInstallation(ctx.context, registry.stockProjection, registry.historyProducer),
            ).service
            opened = held
            service = held
            assertEquals(LocalMasterLifecycleMode.INSTALLED_RUNTIME_HELD, held.mode.value)
            return held
        }

        suspend fun closeHeldLifecycleOnly() {
            assertTrue(checkNotNull(opened).quiesceAndClose())
            opened = null
        }

        suspend fun closeOperationalOnly() {
            runtime?.close()
            runtime = null
            assertTrue(checkNotNull(opened).quiesceAndClose())
            opened = null
        }

        suspend fun reopenCold() {
            closeOperationalOnly()
            openOperational()
        }

        suspend fun publishSignedSku(sku: LocalPublishedSkuV1): LocalSignedSkuV1 {
            val proposal = CompanyBusinessPublicationProposal(
                sku.company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                sku.publicationId, sku.skuId, LocalConfigurationCodec.canonicalPublication(sku),
            )
            val prepared = retryOnBusyAuthority("prepare sku") { publications.prepare(proposal) }
            val reviewed = retryOnBusyAuthority("review sku") { publications.review(prepared.originalActionId) }
            val output = retryOnBusyAuthority("approve sku") {
                publications.approve(reviewed, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            return output.readNativeCompanySku()
        }

        suspend fun <T> withActorClient(
            login: String,
            password: String,
            explicitDeviceMove: Boolean = false,
            block: suspend (LocalMasterClient, LocalGatewayCredentials) -> T,
        ): T {
            val endpoint = checkNotNull(service.client)
            val conn = checkNotNull(service.localConnectionId)
            val auth = assertIs<LocalAuthenticationResult.Authenticated>(
                endpoint.signIn(conn, LocalLoginIdentifier(login), password.toCharArray(), explicitDeviceMove),
            )
            val creds = LocalGatewayCredentials(conn, auth.tokens.access)
            return try {
                block(endpoint, creds)
            } finally {
                try {
                    assertEquals(LocalSignOutResult.Revoked, endpoint.logout(creds))
                } finally {
                    auth.tokens.destroy()
                }
            }
        }

        suspend fun <T> withOwnerClient(block: suspend (LocalMasterClient, LocalGatewayCredentials) -> T): T =
            withActorClient(MASTER_LOGIN, MASTER_PASSWORD, false, block)

        suspend fun close() {
            runCatching { runtime?.close() }
            runtime = null
            opened?.let { runCatching { it.quiesceAndClose() } }
            opened = null
        }
    }

    private data class ThreeProcessCluster(
        val master: MasterNode,
        val exchange: LanFixtureExchange,
        val appScope: CoroutineScope,
        val actorA: DomainId,
        val actorB: DomainId,
        val procC1: Process,
        val procC2: Process,
    ) {
        suspend fun startHost(bindPort: Int = 0, faultGate: Batch9TcpFaultGate = Batch9TcpFaultGate()): Pair<DesktopOriginalRpcHostOwner, Int> {
            val lan = frozenActivePrivateLan()
            val masterClient = master.service.originalLocalClient()
            val host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                master.factory.owner,
                appScope,
                masterClient,
                lan,
                false,
            ) {
                Batch9LoopbackTcpRpcPlatform.create(
                    master.os.openSdkIdentityStore(master.profile),
                    serverFaultGate = faultGate,
                    bindPort = bindPort,
                )
            }
            host.acquire()
            host.start()
            val tcpPort = host.endpoint().port
            assertTrue(tcpPort > 0)
            return host to tcpPort
        }
    }

    private suspend fun startThreeProcessCluster(
        root: Path,
        caseId: String,
        label: String,
        includeLifecycleAdmin: Boolean = false,
    ): ThreeProcessCluster {
        val masterRoot = LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        val exchangeDir = LanProcessNativeSupport.privateDirectory(root.resolve("exchange"))
        val exchange = LanFixtureExchange(exchangeDir, 360_000L)
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val master = MasterNode(masterRoot, includeLifecycleAdmin = includeLifecycleAdmin)
        var procC1: Process? = null
        var procC2: Process? = null
        try {
            master.installAndOpen(label)

            val masterClient = master.service.originalLocalClient()
            val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                masterClient.recoverRpcMasterOriginal(),
            ).value
            exchange.put("master.sdk", masterSdk.copyWireBytes())
            exchange.putText(
                "master.scope",
                master.coordinates.scope.let { "${it.organizationId.value}/${it.companyId.value}/${it.branchId.value}" },
            )

            val masterPid = ProcessHandle.current().pid()
            val p1 = launchClientProcess(caseId, "client1", root).also { procC1 = it }
            val p2 = launchClientProcess(caseId, "client2", root).also { procC2 = it }

            val c1Pid = awaitKeyCheckingProcesses(exchange, "client1.pid", root, "client1" to p1, "client2" to p2).decodeToString().toLong()
            val c2Pid = awaitKeyCheckingProcesses(exchange, "client2.pid", root, "client1" to p1, "client2" to p2).decodeToString().toLong()
            assertEquals(3, setOf(masterPid, c1Pid, c2Pid).size, "Master, C1, and C2 must be three distinct OS PIDs")

            val deviceIds = mutableMapOf<String, DomainId>()
            for (role in listOf("client1", "client2")) {
                val sdk = LocalDevicePairingSdkIdentityV2.decode(
                    awaitKeyCheckingProcesses(exchange, "$role.sdk", root, "client1" to p1, "client2" to p2),
                )
                val pairingAction = retryOnBusyAuthority("$role prepareSdkBoundDevicePairing") {
                    masterClient.prepareSdkBoundDevicePairing(DomainId.random(), sdk)
                }
                exchange.put("$role.challenge", pairingAction.challenge.copyWireBytes())
                val possession = LocalDevicePairingPossession.decode(
                    awaitKeyCheckingProcesses(exchange, "$role.possession", root, "client1" to p1, "client2" to p2),
                )
                val proved = retryOnBusyAuthority("$role proveDevicePairingTarget") {
                    masterClient.proveDevicePairingTarget(pairingAction, possession)
                }
                val approval = retryOnBusyAuthority("$role approveDevicePairing") {
                    masterClient.approveDevicePairing(proved, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
                }
                retryOnBusyAdmin("$role admitOriginalDevice") { masterClient.admitOriginalDevice(approval) }
                exchange.put("$role.master-transfer", LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes())
                assertEquals(
                    sdk.target.admission.deviceId,
                    DomainId(awaitKeyCheckingProcesses(exchange, "$role.imported", root, "client1" to p1, "client2" to p2).decodeToString()),
                )
                deviceIds[role] = sdk.target.admission.deviceId
            }
            val deviceC1 = checkNotNull(deviceIds["client1"])
            val deviceC2 = checkNotNull(deviceIds["client2"])
            assertNotEquals(deviceC1, deviceC2)
            val allAdmittedDevices = setOf(master.coordinates.deviceId, deviceC1, deviceC2)

            val actorA = id()
            val actorB = id()
            val acctA = master.employeeAccount(actorA, "cashier.a", allAdmittedDevices)
            val acctB = master.employeeAccount(actorB, "cashier.b", allAdmittedDevices)

            val enrollReqA = id()
            val prepA = retryOnBusyAuthority("prepare enroll A") { masterClient.prepareEmployeeEnrollment(enrollReqA, acctA, true) }
            val connA = retryOnBusyAuthority("approve enroll A") {
                masterClient.approveEmployeeEnrollment(prepA, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("provision A") { connA.provisionAccount(enrollReqA, acctA, CASHIER_A_PASSWORD.toCharArray()) }

            val enrollReqB = id()
            val prepB = retryOnBusyAuthority("prepare enroll B") { masterClient.prepareEmployeeEnrollment(enrollReqB, acctB, true) }
            val connB = retryOnBusyAuthority("approve enroll B") {
                masterClient.approveEmployeeEnrollment(prepB, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("provision B") { connB.provisionAccount(enrollReqB, acctB, CASHIER_B_PASSWORD.toCharArray()) }

            return ThreeProcessCluster(master, exchange, appScope, actorA, actorB, p1, p2)
        } catch (t: Throwable) {
            procC1?.let { if (it.isAlive) { it.destroyForcibly(); it.waitFor(5, TimeUnit.SECONDS) } }
            procC2?.let { if (it.isAlive) { it.destroyForcibly(); it.waitFor(5, TimeUnit.SECONDS) } }
            runCatching { master.close() }
            appScope.cancel()
            throw t
        }
    }

    private data class RetailFixtureIds(
        val skuA: DomainId,
        val skuB: DomainId,
        val cashM: DomainId,
        val cashA: DomainId,
        val cashB: DomainId,
    )

    private suspend fun setupRetailFixture(master: MasterNode, actorA: DomainId, actorB: DomainId, label: String): RetailFixtureIds {
        val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
        val unit = id(); val wh = id()
        val skuA = id(); val skuB = id()
        val drawerM = id(); val cashM = id()
        val drawerA = id(); val cashA = id()
        val drawerB = id(); val cashB = id()
        val unitDef = CatalogUnit(unit, Code.exact("EA"), UnitDimension.COUNT, 0)

        val signedA = master.publishSignedSku(
            LocalPublishedSkuV1(
                company, id(), skuA, id(), Revision(1), Revision(0),
                LocalNamesV1("Retail Item A", "صنف أ"), "SKU-A", emptyList(), unit, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, qty(unit, 1), effectiveFrom = effectiveFrom,
                        unitPrice = UnitPrice.parse(Currency.EGP, "100.00"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC_VAT_14", PercentageRate.parse("14")),
                    ),
                ),
                unitDefinitions = listOf(unitDef),
            ),
        )
        val signedB = master.publishSignedSku(
            LocalPublishedSkuV1(
                company, id(), skuB, id(), Revision(1), Revision(0),
                LocalNamesV1("Retail Item B", "صنف ب"), "SKU-B", emptyList(), unit, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, qty(unit, 1), effectiveFrom = effectiveFrom,
                        unitPrice = UnitPrice.parse(Currency.EGP, "100.00"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC_VAT_14", PercentageRate.parse("14")),
                    ),
                ),
                unitDefinitions = listOf(unitDef),
            ),
        )

        master.withOwnerClient { ep, creds ->
            committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "frozen.$label.init")))
            suspend fun cfg(r: LocalConfigurationRequestV1) =
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(r))))
            cfg(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن"), true)))
            cfg(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, wh, true)))
            cfg(LocalConfigurationRequestV1.InstallCompanySku(signedA))
            cfg(LocalConfigurationRequestV1.InstallCompanySku(signedB))
            val basis = id(); val allocA = id(); val allocB = id()
            cfg(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                        listOf(
                            LocalApprovedStockLineV1(allocA, skuA, wh, qty(unit, 12), money(48_000), false),
                            LocalApprovedStockLineV1(allocB, skuB, wh, qty(unit, 10), money(60_000), false),
                        ),
                    ),
                ),
            )
            committed(
                ep.execute(
                    creds,
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), basis, Revision(0),
                            listOf(LocalStockItemVersion(skuA, null), LocalStockItemVersion(skuB, null)),
                            listOf(
                                LocalGoodsReceiptLine(id(), allocA, id(), skuA, wh, qty(unit, 12), null, null, null, LocalReceiptDisposition.RELEASED, money(48_000)),
                                LocalGoodsReceiptLine(id(), allocB, id(), skuB, wh, qty(unit, 10), null, null, null, LocalReceiptDisposition.RELEASED, money(60_000)),
                            ),
                            "frozen.$label.opening",
                        ),
                    ),
                ),
            )
            suspend fun cashCmd(r: LocalCashRequestV1) = committed(ep.execute(creds, LocalSalesCommands.cash(op(), r)))
            cashCmd(LocalCashRequestV1.ConfigureDrawer(drawerM, "Drawer M", Currency.EGP))
            cashCmd(LocalCashRequestV1.ConfigureCustodian(master.coordinates.firstActorId))
            cashCmd(LocalCashRequestV1.Open(cashM, drawerM, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), now())))
            cashCmd(LocalCashRequestV1.ConfigureDrawer(drawerA, "Drawer A", Currency.EGP))
            cashCmd(LocalCashRequestV1.ConfigureCustodian(actorA))
            cashCmd(LocalCashRequestV1.ConfigureDrawer(drawerB, "Drawer B", Currency.EGP))
            cashCmd(LocalCashRequestV1.ConfigureCustodian(actorB))
        }
        master.withActorClient("cashier.a", CASHIER_A_PASSWORD) { ep, creds ->
            committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashA, drawerA, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), now())))))
        }
        master.withActorClient("cashier.b", CASHIER_B_PASSWORD) { ep, creds ->
            committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashB, drawerB, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), now())))))
        }
        return RetailFixtureIds(skuA, skuB, cashM, cashA, cashB)
    }

    /**
     * Frozen `LAN-D07` (`F-BASE` + `F-RETAIL` + `F-RETAIL.external_sale`):
     * Master itself runs as an independent OS JVM process terminated with real `Process.destroyForcibly()`
     * across four distinct Master OS PIDs at all three deterministic commit cuts:
     * 1. `Prepared writes before commit` (`masterProc1` killed via SIGKILL while `C1`'s staged `ORDER_CREATE`
     *    frame is held pre-commit): offline reopen on `masterProc2` proves zero sale/cash/stock/result/journal effects.
     * 2. `Durable commit before reply` (`masterProc2` killed via SIGKILL after `C1`'s `F-RETAIL` cash
     *    `SALE_FINALIZE` commits `SKU-A=11 / D-A=122,800` before a single reply byte leaves TCP): offline reopen on
     *    `masterProc3` retains identical SDK original identity, `C1` recovers `Recorded(APPLIED)` via `lookup`
     *    (zero duplicate), and `C2` converges live `12 -> 11`.
     * 3. `Indeterminate commit` (`masterProc3` killed via SIGKILL after `C2`'s `F-RETAIL.external_sale` `22,800`
     *    `CARD` `SALE_FINALIZE` commits `SKU-A=10 / cash_delta=0 / D-B=100,000` before reply): `C2` retains
     *    `pending()` without fabricated rollback or false success; offline reopen on `masterProc4` lets `C2`
     *    recover `Recorded(APPLIED)` via `lookup` once (`CARD=22,800`, `ITEM_NET=20,000`, `ITEM_TAX=2,800`,
     *    `D-B=100,000`, `D-A=122,800`, `D-M=100,000`, `SKU-A=10/40,000`, `SKU-B=8/48,000`).
     */
    @Test
    fun frozenLanD07MasterProcessTerminationAtDeterministicCommitCuts(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-d07-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        var keepLogs = false
        var masterProc: Process? = null
        var procC1: Process? = null
        var procC2: Process? = null
        try {
            val exchangeDir = LanProcessNativeSupport.privateDirectory(root.resolve("exchange"))
            val exchange = LanFixtureExchange(exchangeDir, 360_000L)

            // Spawn genuine Master OS JVM #1 + C1 + C2 (3 distinct OS PIDs)
            val m1 = launchD07MasterProcess("cut1-init", root, ".1").also { masterProc = it }
            val c1 = launchClientProcess("LAN-D07", "client1", root).also { procC1 = it }
            val c2 = launchClientProcess("LAN-D07", "client2", root).also { procC2 = it }

            val mPid1 = awaitKeyCheckingProcesses(exchange, "master.pid.1", root, "master1" to m1, "client1" to c1, "client2" to c2).decodeToString().toLong()
            val c1Pid = awaitKeyCheckingProcesses(exchange, "client1.pid", root, "master1" to m1, "client1" to c1, "client2" to c2).decodeToString().toLong()
            val c2Pid = awaitKeyCheckingProcesses(exchange, "client2.pid", root, "master1" to m1, "client1" to c1, "client2" to c2).decodeToString().toLong()
            assertEquals(3, setOf(mPid1, c1Pid, c2Pid).size, "Master1, C1, and C2 must have 3 distinct OS PIDs")

            // === Cut 1: Pre-commit kill of Master JVM #1 ===
            awaitKeyCheckingProcesses(exchange, "master.d07-cut1-hit", root, "master1" to m1, "client1" to c1, "client2" to c2)
            m1.destroyForcibly()
            assertTrue(m1.waitFor(30, TimeUnit.SECONDS), "Master1 must terminate on destroyForcibly")
            masterProc = null
            awaitKeyCheckingProcesses(exchange, "client1.d07-cut1-unresolved", root, "client1" to c1, "client2" to c2)

            // === Cut 2: Boot Master JVM #2 offline, verify zero precommit effects, then kill after durable cash commit before reply ===
            val m2 = launchD07MasterProcess("cut2-postcommit-cash", root, ".2").also { masterProc = it }
            val mPid2 = awaitKeyCheckingProcesses(exchange, "master.pid.2", root, "master2" to m2, "client1" to c1, "client2" to c2).decodeToString().toLong()
            assertNotEquals(mPid1, mPid2, "Master2 must have a fresh OS PID")
            awaitKeyCheckingProcesses(exchange, "master.d07-cut2-hit", root, "master2" to m2, "client1" to c1, "client2" to c2)
            m2.destroyForcibly()
            assertTrue(m2.waitFor(30, TimeUnit.SECONDS), "Master2 must terminate on destroyForcibly")
            masterProc = null
            awaitKeyCheckingProcesses(exchange, "client1.d07-cut2-unresolved", root, "client1" to c1, "client2" to c2)

            // === Cut 3: Boot Master JVM #3 offline, C1 recovers cash sale, C2 submits external CARD sale -> kill after commit before reply ===
            val m3 = launchD07MasterProcess("cut3-indeterminate-external", root, ".3").also { masterProc = it }
            val mPid3 = awaitKeyCheckingProcesses(exchange, "master.pid.3", root, "master3" to m3, "client1" to c1, "client2" to c2).decodeToString().toLong()
            assertEquals(3, setOf(mPid1, mPid2, mPid3).size, "Master3 must have a third distinct OS PID")
            awaitKeyCheckingProcesses(exchange, "master.d07-cut3-hit", root, "master3" to m3, "client1" to c1, "client2" to c2)
            m3.destroyForcibly()
            assertTrue(m3.waitFor(30, TimeUnit.SECONDS), "Master3 must terminate on destroyForcibly")
            masterProc = null
            awaitKeyCheckingProcesses(exchange, "client2.d07-cut3-unresolved", root, "client1" to c1, "client2" to c2)

            // === Final recovery: Boot Master JVM #4 offline, C2 recovers external CARD sale, verify exact final ledgers ===
            val m4 = launchD07MasterProcess("cut4-final-verify", root, ".4").also { masterProc = it }
            val mPid4 = awaitKeyCheckingProcesses(exchange, "master.pid.4", root, "master4" to m4, "client1" to c1, "client2" to c2).decodeToString().toLong()
            assertEquals(4, setOf(mPid1, mPid2, mPid3, mPid4).size, "Master4 must have a fourth distinct OS PID")
            awaitKeyCheckingProcesses(exchange, "master.d07-final-verified", root, "master4" to m4, "client1" to c1, "client2" to c2)

            exchange.putText("clients.release", "release")
            finishProcesses(root, "master4" to m4, "client1" to c1, "client2" to c2) { keepLogs = true }
            masterProc = null; procC1 = null; procC2 = null
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            withContext(NonCancellable) {
                runCatching { masterProc?.destroyForcibly() }
                runCatching { procC1?.destroyForcibly() }
                runCatching { procC2?.destroyForcibly() }
                if (!keepLogs) runCatching { root.toFile().deleteRecursively() }
            }
        }
    }

    /**
     * Frozen `LAN-R02` (`F-BASE` + `F-RETAIL`):
     * - Variant 1 (`Same-M address change`): Master moves from `port1` to `port2` (`port2 != port1`,
     *   identical native/SDK identity); `C1` and `C2` recover via `LocalOriginalRpcClientOwner.recoverTransport()`
     *   and reconnect to `port2`.
     * - Variant 2 (`10 fixed disconnect/reconnect cycles`): `C1` flaps through 10 deterministic TCP
     *   disconnect/reconnect cycles while `C2` commits foreground sales (`SKU-A: 12 -> 11 -> 10`,
     *   `D-B: 100,000 -> 145,600`); after stable connectivity, `C1`'s live `LocalWorkflowController`
     *   converges automatically to `10` with zero manual Refresh.
     * - Variant 3 (`Hostile old-address replacement`): Genuine independent second Master (`hostileMaster`)
     *   binds to the exact old `port1`; `C1` attempts to connect to `port1` with its pinned selected-Master
     *   trust store and fails closed (hostile host rejected, zero credential leakage), then recovers back
     *   to genuine Master on `port2` and commits a verified sale (`10 -> 9`, `D-A=122,800`) preserved across
     *   cold Master reopen.
     */
    @Test
    fun frozenLanR02AddressChangeFlappingAndHostileOldAddressReplacement(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-r02-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        var keepLogs = false
        var cluster: ThreeProcessCluster? = null
        var host1: DesktopOriginalRpcHostOwner? = null
        var host2: DesktopOriginalRpcHostOwner? = null
        var hostileProc: Process? = null
        try {
            val c = startThreeProcessCluster(root, "LAN-R02", "LAN-R02")
            cluster = c
            val fx = setupRetailFixture(c.master, c.actorA, c.actorB, "r02")
            c.exchange.putText(
                "r02.fixtures",
                Json.encodeToString(Batch9RetailPayload.serializer(), Batch9RetailPayload(fx.skuA.value, fx.skuB.value, "")),
            )

            // Start genuine Master on port1
            val (h1, port1) = c.startHost()
            host1 = h1
            c.exchange.putText("master.port", port1.toString())

            awaitKeyCheckingProcesses(c.exchange, "client1.r02-port1-ready", root, "client1" to c.procC1, "client2" to c.procC2)
            awaitKeyCheckingProcesses(c.exchange, "client2.r02-port1-ready", root, "client1" to c.procC1, "client2" to c.procC2)

            // Variant 1: Same-M address change (close host1 on port1, cold-reopen same Master, bind host2 on fresh port2)
            h1.close()
            host1 = null
            c.master.reopenCold()
            val (h2, port2) = c.startHost()
            host2 = h2
            assertNotEquals(port1, port2, "Address-change port2 must differ from port1")
            c.exchange.putText("master.port.2", port2.toString())

            awaitKeyCheckingProcesses(c.exchange, "client1.r02-port2-ready", root, "client1" to c.procC1, "client2" to c.procC2)
            awaitKeyCheckingProcesses(c.exchange, "client2.r02-port2-ready", root, "client1" to c.procC1, "client2" to c.procC2)

            // Variant 2: C1 executes 10 fixed disconnect/reconnect cycles while C2 sells 2 F-RETAIL sales (12 -> 11 -> 10)
            c.exchange.putText("r02.flap-go", "go")
            awaitKeyCheckingProcesses(c.exchange, "client2.r02-sales-done-10", root, "client1" to c.procC1, "client2" to c.procC2)
            awaitKeyCheckingProcesses(c.exchange, "client1.r02-flapped-and-converged-10", root, "client1" to c.procC1, "client2" to c.procC2)

            // Variant 3: Spin up a genuine independent HOSTILE Master in a separate OS JVM process on the EXACT old port1!
            val hp = launchR02HostileMasterProcess(port1, root).also { hostileProc = it }
            val hostileReadyPort = awaitKeyCheckingProcesses(
                c.exchange,
                "r02.hostile-ready",
                root,
                "client1" to c.procC1,
                "client2" to c.procC2,
                "hostile-master" to hp,
            ).decodeToString().toInt()
            assertEquals(port1, hostileReadyPort, "Hostile Master must bind the exact old port1")
            assertNotEquals(
                c.master.coordinates.installationId.value,
                c.exchange.awaitText("r02.hostile-installation-id"),
                "Hostile Master must have an independent installation identity",
            )

            // C1 attempts old port1 -> MUST fail closed, then reconnect to genuine port2 and commit sale (10 -> 9)!
            awaitKeyCheckingProcesses(c.exchange, "client1.r02-hostile-rejected-and-sale-9", root, "client1" to c.procC1, "client2" to c.procC2, "hostile-master" to hp)
            awaitKeyCheckingProcesses(c.exchange, "client2.r02-converged-9", root, "client1" to c.procC1, "client2" to c.procC2, "hostile-master" to hp)

            c.exchange.putText("clients.release", "release")
            finishProcesses(root, "client1" to c.procC1, "client2" to c.procC2, "hostile-master" to hp) { keepLogs = true }
            hostileProc = null
            host2.close(); host2 = null

            suspend fun verifyR02Ledgers(phase: String) {
                c.master.withOwnerClient { ep, creds ->
                    val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuA))).payload).rows.single()
                    val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuB))).payload).rows.single()
                    val cA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(fx.skuA))).payload).rows.single()
                    val cB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(fx.skuB))).payload).rows.single()
                    assertEquals(9L, qA.onHand.scaled, "$phase SKU-A (12 - 2 C2 - 1 C1 = 9)")
                    assertEquals(0L, qA.reserved.scaled, "$phase SKU-A reserved")
                    assertEquals(36_000L, cA.carryingValue.minor, "$phase SKU-A value")
                    assertEquals(7L, qB.onHand.scaled, "$phase SKU-B (10 - 2 C2 - 1 C1 = 7)")
                    assertEquals(42_000L, cB.carryingValue.minor, "$phase SKU-B value")
                    val sM = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(fx.cashM)))).payload)).session
                    assertEquals(100_000L, sM.expectedCash.minor, "$phase D-M")
                }
                c.master.withActorClient("cashier.a", CASHIER_A_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                    val sA = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(fx.cashA)))).payload)).session
                    assertEquals(122_800L, sA.expectedCash.minor, "$phase D-A")
                }
                c.master.withActorClient("cashier.b", CASHIER_B_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                    val sB = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(fx.cashB)))).payload)).session
                    assertEquals(145_600L, sB.expectedCash.minor, "$phase D-B")
                }
            }

            verifyR02Ledgers("before-cold-reopen")
            c.master.reopenCold()
            verifyR02Ledgers("after-cold-reopen")
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            withContext(NonCancellable) {
                runCatching { host1?.close() }
                runCatching { host2?.close() }
                runCatching { hostileProc?.destroyForcibly() }
                cluster?.let { c ->
                    runCatching { c.procC1.destroyForcibly() }
                    runCatching { c.procC2.destroyForcibly() }
                    runCatching { c.master.close() }
                    runCatching { c.appScope.cancel() }
                }
                if (!keepLogs) runCatching { root.toFile().deleteRecursively() }
            }
        }
    }

    /**
     * Frozen `LAN-R05` (`F-BASE` + `F-RETAIL`):
     * - Variant 1 (`Intentional stopped`): Explicit current administration commits `LocalMasterLifecycleAction.STOP`,
     *   persists `LocalMasterLaunchRecord.retainStop()` to private file storage, drains/closes host & Master;
     *   reopening launch record proves `Read.Stopped` and installation-only open proves `INSTALLED_RUNTIME_HELD`
     *   (no authoritative writer or RPC host auto-starts). Both disconnected clients fail closed on reads and
     *   ordinary financial mutations while preserving evidence. Unauthorized resume (`AUTHENTICATION_REFUSED` on
     *   bad password, `NOT_AUTHORIZED` on `cashier.a` without `MASTER_LIFECYCLE`) fails closed. Only explicit
     *   authorized `LocalMasterLifecycleAction.RESUME` permits reopening `OPERATIONAL` so clients recover.
     * - Variant 2 & 3 (`Interrupted sealed handover` & `Retired`): Using production `LocalAuthorityHandoverCodec`,
     *   prepares/drains/seals a planned handover (`SEALED`), cold-reopens Master proving
     *   `AuthorityWriterDecision.NO_ACTIVE_AUTHORITY` persists and post-seal abort fails (`POST_SEAL_ABORT_FORBIDDEN`),
     *   then activates successor (`oldMaster` retired) and cold-reopens Master proving `oldMaster` permanently
     *   receives `AuthorityWriterDecision.STALE_OR_RETIRED_AUTHORITY` while `F-RETAIL` ledgers stay intact.
     */
    @Test
    fun frozenLanR05IntentionalStopRetirementAndInterruptedSealedHandoverPreventAutoResurrection(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-r05-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        var keepLogs = false
        var cluster: ThreeProcessCluster? = null
        var host: DesktopOriginalRpcHostOwner? = null
        try {
            val c = startThreeProcessCluster(root, "LAN-R05", "LAN-R05", includeLifecycleAdmin = true)
            cluster = c
            val fx = setupRetailFixture(c.master, c.actorA, c.actorB, "r05")
            c.exchange.putText(
                "r05.fixtures",
                Json.encodeToString(Batch9RetailPayload.serializer(), Batch9RetailPayload(fx.skuA.value, fx.skuB.value, "")),
            )

            val launchFile = root.resolve("master/launch-record.bin")
            val launchStorage = FileMasterLaunchStorage(launchFile)
            val launchRecord = LocalMasterLaunchRecord(launchStorage)

            val (h1, port1) = c.startHost()
            host = h1
            c.exchange.putText("master.port", port1.toString())

            // C1 completes initial F-RETAIL sale (SKU-A: 12 -> 11, D-A=122,800) and C2 converges to 11
            awaitKeyCheckingProcesses(c.exchange, "client1.r05-sale1-done", root, "client1" to c.procC1, "client2" to c.procC2)
            awaitKeyCheckingProcesses(c.exchange, "client2.r05-converged-11", root, "client1" to c.procC1, "client2" to c.procC2)

            // === Variant 1: Explicit authorized intentional STOP ===
            val stopReq = LocalMasterLifecycleRequest(id(), LocalMasterLifecycleAction.STOP)
            val stopRes = assertIs<LocalMasterLifecycleResult.Committed>(
                c.master.service.authenticateAndApplyLifecycle(
                    LocalLoginIdentifier(MASTER_LOGIN),
                    MASTER_PASSWORD.toCharArray(),
                    stopReq,
                ),
            )
            assertEquals(LocalMasterLifecycleAction.STOP, stopRes.receipt.action)
            launchRecord.retainStop()
            host.close(); host = null
            c.master.closeOperationalOnly()

            // Verify persisted stop survives restart: launch record is Stopped & held owner stays INSTALLED_RUNTIME_HELD!
            assertEquals(LocalMasterLaunchRecord.Read.Stopped, LocalMasterLaunchRecord(launchStorage).read())
            val heldOwner = c.master.openHeldLifecycleOnly()
            assertEquals(LocalMasterLifecycleMode.INSTALLED_RUNTIME_HELD, heldOwner.mode.value)
            delay(500) // Allow timers to tick; no silent operational resurrection!
            assertEquals(LocalMasterLifecycleMode.INSTALLED_RUNTIME_HELD, heldOwner.mode.value)

            // Signal clients while Master is intentionally stopped: both MUST fail closed & preserve evidence!
            c.exchange.putText("master.r05-stopped", "stopped")
            awaitKeyCheckingProcesses(c.exchange, "client1.r05-verified-stopped", root, "client1" to c.procC1, "client2" to c.procC2)
            awaitKeyCheckingProcesses(c.exchange, "client2.r05-verified-stopped", root, "client1" to c.procC1, "client2" to c.procC2)

            // Verify unauthorized resume attempts fail closed!
            val badPass = assertIs<LocalMasterLifecycleResult.Denied>(
                heldOwner.authenticateAndApplyLifecycle(
                    LocalLoginIdentifier(MASTER_LOGIN),
                    "wrong-password-2026".toCharArray(),
                    LocalMasterLifecycleRequest(id(), LocalMasterLifecycleAction.RESUME),
                ),
            )
            assertEquals(LocalMasterLifecycleDenial.AUTHENTICATION_REFUSED, badPass.reason)
            val noGrant = assertIs<LocalMasterLifecycleResult.Denied>(
                heldOwner.authenticateAndApplyLifecycle(
                    LocalLoginIdentifier("cashier.a"),
                    CASHIER_A_PASSWORD.toCharArray(),
                    LocalMasterLifecycleRequest(id(), LocalMasterLifecycleAction.RESUME),
                ),
            )
            assertEquals(LocalMasterLifecycleDenial.NOT_AUTHORIZED, noGrant.reason)
            assertEquals(LocalMasterLifecycleMode.INSTALLED_RUNTIME_HELD, heldOwner.mode.value)

            // Explicit authorized RESUME clears held stop -> reopen OPERATIONAL -> clients recover!
            val resumeRes = assertIs<LocalMasterLifecycleResult.Committed>(
                heldOwner.authenticateAndApplyLifecycle(
                    LocalLoginIdentifier(MASTER_LOGIN),
                    MASTER_PASSWORD.toCharArray(),
                    LocalMasterLifecycleRequest(id(), LocalMasterLifecycleAction.RESUME),
                ),
            )
            assertEquals(LocalMasterLifecycleAction.RESUME, resumeRes.receipt.action)
            c.master.closeHeldLifecycleOnly()
            c.master.openOperational()
            val (h2, port2) = c.startHost()
            host = h2
            c.exchange.putText("master.port.2", port2.toString())
            awaitKeyCheckingProcesses(c.exchange, "client1.r05-resumed-ok", root, "client1" to c.procC1, "client2" to c.procC2)
            awaitKeyCheckingProcesses(c.exchange, "client2.r05-resumed-ok", root, "client1" to c.procC1, "client2" to c.procC2)

            c.exchange.putText("clients.release", "release")
            finishProcesses(root, "client1" to c.procC1, "client2" to c.procC2) { keepLogs = true }
            host.close(); host = null

            // === Variants 2 & 3: Interrupted SEALED handover & RETIRED predecessor across cold Master restarts ===
            val branchId = c.master.coordinates.scope.branchId
            val recordId = id()
            val delegateId = c.master.coordinates.firstActorId
            val oldMaster = AuthorityIdentity(assignmentId = id(), deviceId = c.master.coordinates.deviceId, epoch = Revision(1))
            val successor = AuthorityIdentity(assignmentId = id(), deviceId = id(), epoch = Revision(2))
            val runtimeOld = id(); val runtimeNew = id()
            val storageEvOld = evidence("r05-storage-old")
            val storageEvNew = evidence("r05-storage-new")
            val binding = AuthorityTransferBinding(branchId, id(), id(), oldMaster, successor)
            val checkpoint = RecoveryCheckpoint(id(), JournalPosition(branchId, oldMaster, JournalSequence(10L)), digest("r05-cut"))
            val evPrep = evidence("r05-prep"); val evReady = evidence("r05-ready"); val evDrain = evidence("r05-drain")
            val evDrained = evidence("r05-drained"); val evTargetCut = evidence("r05-target-cut")
            val evSealRecord = evidence("r05-seal-record"); val evActivate = evidence("r05-activate")
            val evAbortDec = evidence("r05-abort-dec"); val evAbortTarget = evidence("r05-abort-target")

            suspend fun handoverRec(req: LocalAuthorityHandoverRequestV1): LocalBranchAuthorityViewV1 =
                c.master.withOwnerClient { ep, creds ->
                    assertIs<LocalAuthorityHandoverResultV1.Recorded>(
                        LocalAuthorityHandoverCodec.decodeResult(committed(ep.execute(creds, LocalAuthorityHandoverCodec.command(op(), req))).result),
                    ).state
                }

            suspend fun probe(authority: AuthorityIdentity, rt: DomainId, storageEv: RecoveryEvidenceRef): AuthorityWriterDecision =
                c.master.withOwnerClient { ep, creds ->
                    val data = assertIs<ReadReply.Data>(ep.read(creds, LocalAuthorityHandoverCodec.read(recordId, LocalAuthorityWriterProbeV1(authority, rt, storageEv))))
                    checkNotNull(assertIs<LocalAuthorityHandoverReadResultV1.Found>(LocalAuthorityHandoverCodec.decodeRead(data.payload)).writerDecision)
                }

            var st = handoverRec(LocalAuthorityHandoverRequestV1.ProvisionAuthority(recordId, oldMaster, delegateId, digest("delegate-key")))
            for ((ref, tag) in listOf(
                storageEvOld to "storage.ownership.old",
                storageEvNew to "storage.ownership.new",
                evPrep to "handover.approval",
                evReady to "handover.readiness",
                evDrain to "handover.drain",
                evDrained to "handover.seal.drained",
                evTargetCut to "handover.seal.target_cut",
                evActivate to "handover.activate.target",
                evAbortDec to "handover.abort.decision",
                evAbortTarget to "handover.abort.target",
            )) {
                st = handoverRec(LocalAuthorityHandoverRequestV1.AttestEvidence(recordId, st.revision, ref, tag))
            }
            assertEquals(AuthorityWriterDecision.ACTIVE, probe(oldMaster, runtimeOld, storageEvOld))
            st = handoverRec(LocalAuthorityHandoverRequestV1.PreparePlannedHandover(recordId, st.revision, PrepareHandover(binding, delegateId, evPrep, evReady)))
            st = handoverRec(LocalAuthorityHandoverRequestV1.DrainPlannedHandover(recordId, st.revision, DrainHandover(binding, evDrain)))
            st = handoverRec(LocalAuthorityHandoverRequestV1.SealPlannedHandover(recordId, st.revision, SealHandover(binding, checkpoint, evDrained, evTargetCut, evSealRecord)))
            assertEquals(AuthorityWriterDecision.NO_ACTIVE_AUTHORITY, probe(oldMaster, runtimeOld, storageEvOld))

            // Cold reopen while SEALED (interrupted sealed handover): must remain NO_ACTIVE_AUTHORITY & refuse post-seal abort!
            c.master.reopenCold()
            assertEquals(AuthorityWriterDecision.NO_ACTIVE_AUTHORITY, probe(oldMaster, runtimeOld, storageEvOld))
            c.master.withOwnerClient { ep, creds ->
                val abortAfterSeal = assertIs<MutationReply.Recorded>(
                    ep.execute(creds, LocalAuthorityHandoverCodec.command(op(), LocalAuthorityHandoverRequestV1.AbortPlannedHandover(recordId, st.revision, AbortHandover(binding, evAbortDec, evAbortTarget)))),
                )
                assertFalse(abortAfterSeal.committed, "Post-seal abort must be refused")
                assertEquals(
                    RecoveryRefusal.POST_SEAL_ABORT_FORBIDDEN.name,
                    assertIs<LocalAuthorityHandoverResultV1.Refused>(LocalAuthorityHandoverCodec.decodeResult(abortAfterSeal.result)).reason,
                )
            }

            // Activate successor -> oldMaster becomes RETIRED -> cold reopen proves STALE_OR_RETIRED_AUTHORITY persists!
            st = handoverRec(LocalAuthorityHandoverRequestV1.ActivatePlannedHandover(recordId, st.revision, ActivateHandover(binding, checkpoint, evSealRecord, evActivate)))
            c.master.reopenCold()
            assertEquals(AuthorityWriterDecision.STALE_OR_RETIRED_AUTHORITY, probe(oldMaster, runtimeOld, storageEvOld))
            assertEquals(AuthorityWriterDecision.ACTIVE, probe(successor, runtimeNew, storageEvNew))

            // Verify committed F-RETAIL ledgers survived all lifecycle & handover cold reopens intact
            c.master.withOwnerClient { ep, creds ->
                val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuA))).payload).rows.single()
                val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuB))).payload).rows.single()
                val cA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(fx.skuA))).payload).rows.single()
                val cB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(fx.skuB))).payload).rows.single()
                assertEquals(11L, qA.onHand.scaled)
                assertEquals(44_000L, cA.carryingValue.minor)
                assertEquals(9L, qB.onHand.scaled)
                assertEquals(54_000L, cB.carryingValue.minor)
            }
            c.master.withActorClient("cashier.a", CASHIER_A_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                val sA = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(fx.cashA)))).payload)).session
                assertEquals(122_800L, sA.expectedCash.minor)
            }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            withContext(NonCancellable) {
                runCatching { host?.close() }
                cluster?.let { c ->
                    runCatching { c.procC1.destroyForcibly() }
                    runCatching { c.procC2.destroyForcibly() }
                    runCatching { c.master.close() }
                    runCatching { c.appScope.cancel() }
                }
                if (!keepLogs) runCatching { root.toFile().deleteRecursively() }
            }
        }
    }

    private class FileMasterLaunchStorage(private val file: Path) : LocalMasterLaunchStorage {
        override fun read(): ByteArray? = if (Files.exists(file)) Files.readAllBytes(file) else null
        override fun replaceAndForce(bytes: ByteArray) {
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling("${file.fileName}.tmp")
            Files.write(tmp, bytes)
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
    }

    companion object {
        internal const val HEAD_LOGIN = "head.one"
        internal const val HEAD_PASSWORD = "synthetic-head-pass-2026"
        internal const val INSTALLER_PASSWORD = "synthetic-installer-pass-2026"
        internal const val MASTER_LOGIN = "master.owner"
        internal const val MASTER_PASSWORD = "synthetic-master-pass-2026"
        internal const val CASHIER_A_PASSWORD = "synthetic-cashier-a-pass-2026"
        internal const val CASHIER_B_PASSWORD = "synthetic-cashier-b-pass-2026"

        internal val MASTER_ADMIN_ACTIONS = setOf(
            SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
            SecurityAction.DEVICE_ADMINISTRATION,
            SecurityAction.CATALOG_ACTIVATE,
            SecurityAction.WAREHOUSE_CONFIGURE,
            SecurityAction.OPENING_INVENTORY_APPROVE,
            SecurityAction.CASH_CONFIGURE,
            SecurityAction.TENDER_CONFIGURE,
        )

        internal val MASTER_ACTIONS = setOf(
            SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
            SecurityAction.DEVICE_ADMINISTRATION,
            SecurityAction.OPERATION_RESULT_RECOVERY,
            SecurityAction.INVENTORY_ADJUST,
            SecurityAction.CATALOG_ACTIVATE,
            SecurityAction.CATALOG_READ,
            SecurityAction.WAREHOUSE_CONFIGURE,
            SecurityAction.OPENING_INVENTORY_APPROVE,
            SecurityAction.CASH_CONFIGURE,
            SecurityAction.TENDER_CONFIGURE,
            SecurityAction.CASH_OPEN,
            SecurityAction.CASH_MOVE,
            SecurityAction.CASH_READ,
            SecurityAction.CASH_CLOSE,
            SecurityAction.ORDER_CREATE,
            SecurityAction.ORDER_EDIT,
            SecurityAction.ORDER_READ,
            SecurityAction.COLLECTION_BEGIN,
            SecurityAction.COLLECTION_ATTEST,
            SecurityAction.COLLECTION_FINALIZE,
            SecurityAction.COLLECTION_FINALIZE_ZERO,
            SecurityAction.COLLECTION_RESOLVE,
            SecurityAction.RETURN_RECEIPT_LOOKUP,
            SecurityAction.INVENTORY_QUANTITY_READ,
            SecurityAction.INVENTORY_COST_READ,
        )

        internal val CASHIER_ACTIONS = setOf(
            SecurityAction.CATALOG_READ,
            SecurityAction.INVENTORY_QUANTITY_READ,
            SecurityAction.CASH_OPEN,
            SecurityAction.CASH_READ,
            SecurityAction.ORDER_CREATE,
            SecurityAction.ORDER_EDIT,
            SecurityAction.ORDER_READ,
            SecurityAction.COLLECTION_BEGIN,
            SecurityAction.COLLECTION_ATTEST,
            SecurityAction.COLLECTION_FINALIZE,
            SecurityAction.OPERATION_RESULT_RECOVERY,
        )
    }
}

@Serializable
private data class Batch9RetailPayload(
    val skuA: String,
    val skuB: String,
    val cardTender: String,
)

@Serializable
private data class D07MasterStatePayload(
    val skuA: String,
    val skuB: String,
    val cardTender: String,
    val cashM: String,
    val cashA: String,
    val cashB: String,
    val expectedInstallationId: String,
)

/**
 * Independent killable Master OS JVM process for frozen `LAN-D07`.
 * Runs across four separate OS PIDs on the exact same protected `master` storage root,
 * enabling genuine OS `Process.destroyForcibly()` (SIGKILL) at pre-commit, post-commit-before-reply,
 * and indeterminate external-sale commit cuts.
 */
internal object FrozenLanD07MasterProcess {
    private val effectiveFrom = UtcInstant.parseCanonical("2026-01-01T00:00:00Z")
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun money(minor: Long) = Money(Currency.EGP, minor)
    private fun qty(unit: DomainId, value: Long) = Quantity(unit, value, 0)
    private fun now() = UtcInstant(Clock.System.now())

    private fun committed(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "Expected Recorded, got $reply").also {
            assertTrue(it.committed, "Expected committed=true, got code=${it.code}")
        }

    private suspend fun <T> retryOnBusyAuthority(block: suspend () -> LocalCompanyAuthorityResult<T>): T =
        withTimeout(10_000L) {
            while (true) {
                when (val r = block()) {
                    is LocalCompanyAuthorityResult.Value -> return@withTimeout r.value
                    is LocalCompanyAuthorityResult.Unavailable -> if (r.nativeReason?.name == "BUSY") delay(50) else fail("$r")
                }
            }
            error("unreachable")
        }

    private suspend fun retryOnBusyAdmin(call: suspend () -> LocalCredentialAdministrationResult) =
        withTimeout(10_000L) {
            while (true) {
                when (val r = call()) {
                    is LocalCredentialAdministrationResult.Applied -> return@withTimeout
                    LocalCredentialAdministrationResult.Busy -> delay(50)
                    else -> fail("$r")
                }
            }
        }

    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 2) { "Expected: <phase> <root>" }
        val phase = args[0]
        val root = Path.of(args[1])
        runBlocking { runMaster(phase, root) }
    }

    private suspend fun runMaster(phase: String, root: Path) {
        val masterRoot = LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        val exchange = LanFixtureExchange(root.resolve("exchange"), 360_000L)
        val os = LanLinuxOriginalOs(masterRoot)
        val profile = SelfOwnedNativeProfileV1.LIVE
        val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var service: AndroidSelfOwnedMasterService? = null
        var host: DesktopOriginalRpcHostOwner? = null

        suspend fun openOperational(enrolled: Boolean): Triple<AndroidSelfOwnedMasterService, SelfOwnedAllocationCoordinatesV1, LocalCompanyBusinessPublications> {
            val opened = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
            val coords = opened.context.materialAtOpen.coordinates
            val pubs = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
                opened.context.readOriginalBusinessPublications(),
            ).value
            val storage = DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile))
            val physical = checkNotNull(DesktopOriginalPhysicalJournalExecutionGate.create(factory.owner, storage))
            val verifier = NativeCompanyPublicationSignatureVerifier(pubs.trust)
            val registry = LocalBranchCommerceRegistry(
                verifier,
                LocalCatalogReturnPolicySource(verifier),
                UnavailableSalesRecordingCapacity,
                UnavailableSalesPhysicalRecordingCapacityV2,
                retailParticipants = physical,
                nativePublications = pubs,
            )
            val svc = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
                factory.fromOriginalContext(
                    opened.context, registry.commands, registry.reads, physical,
                    registry.nativeOriginalImports, registry.stockProjection, registry.historyProducer,
                ),
            ).service
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, svc.mode.value)
            assertTrue(
                physical.acquireRemoteOriginalOwner(
                    svc.originalLocalClient(),
                    if (enrolled) DistributedPhysicalNativeAction.REOPEN_EXISTING else DistributedPhysicalNativeAction.ENROLL_ORIGINAL,
                ),
            )
            return Triple(svc, coords, pubs)
        }

        suspend fun <T> withActor(
            svc: AndroidSelfOwnedMasterService,
            login: String,
            password: String,
            explicitDeviceMove: Boolean = false,
            block: suspend (LocalMasterClient, LocalGatewayCredentials) -> T,
        ): T {
            val ep = checkNotNull(svc.client)
            val conn = checkNotNull(svc.localConnectionId)
            val auth = assertIs<LocalAuthenticationResult.Authenticated>(
                ep.signIn(conn, LocalLoginIdentifier(login), password.toCharArray(), explicitDeviceMove),
            )
            val creds = LocalGatewayCredentials(conn, auth.tokens.access)
            return try {
                block(ep, creds)
            } finally {
                try {
                    assertEquals(LocalSignOutResult.Revoked, ep.logout(creds))
                } finally {
                    auth.tokens.destroy()
                }
            }
        }

        suspend fun startHost(svc: AndroidSelfOwnedMasterService, gate: Batch9TcpFaultGate): Pair<DesktopOriginalRpcHostOwner, Int> {
            val h = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                factory.owner,
                appScope,
                svc.originalLocalClient(),
                frozenActivePrivateLan(),
                false,
            ) {
                Batch9LoopbackTcpRpcPlatform.create(os.openSdkIdentityStore(profile), serverFaultGate = gate)
            }
            h.acquire()
            h.start()
            val port = h.endpoint().port
            assertTrue(port > 0)
            return h to port
        }

        try {
            when (phase) {
                "cut1-init" -> {
                    exchange.putText("master.pid.1", ProcessHandle.current().pid().toString())
                    val platform = DesktopSelfOwnedOriginalPlatform(os)
                    val work = AndroidOwnedInstallationWork(checkNotNull(AndroidProvisionerProcessLease.acquire(profile)), platform.process)
                    try {
                        val env = platform.captureEnvironment(work, profile, preparation = true)
                        val reg = platform.provisionerRegistry(env, work)
                        reg.openNative()
                        try {
                            val prov = SelfOwnedDesktopProvisionerV2(env, reg as SelfOwnedProvisionerRegistryStoreV2, platform.provisionerKeys(env, reg, work), work)
                            val founding = LocalCompanyFoundingFactsV1(
                                SelfOwnedCompanyFactsV1("Synthetic LAN-D07 Company", "Synthetic Installer", "installer.one", SelfOwnedKeyProtectionV1.OS_ISOLATED),
                                "Synthetic Head",
                                FrozenLanD07R02R05ThreeProcessNativeSupportingTest.HEAD_LOGIN,
                                LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
                                LocalCompanyHeadPurposeV1.entries.toSet(),
                            )
                            val co = prov.completeNewCompanyAndHead(
                                prov.prepareNewCompanyAndHead(founding),
                                FrozenLanD07R02R05ThreeProcessNativeSupportingTest.INSTALLER_PASSWORD.toCharArray(),
                                FrozenLanD07R02R05ThreeProcessNativeSupportingTest.HEAD_PASSWORD.toCharArray(),
                            )
                            prov.issueOriginalPreparation(
                                prov.prepareOriginalBranch("Synthetic LAN-D07 Branch", co.rootFingerprint),
                                "installer.one",
                                FrozenLanD07R02R05ThreeProcessNativeSupportingTest.INSTALLER_PASSWORD.toCharArray(),
                            )
                        } finally {
                            reg.closeNative()
                        }
                    } finally {
                        withTimeout(30_000L) { work.requestClose { }.await() }
                    }

                    val prep = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.prepare(os, profile))
                    val coords = prep.context.materialAtOpen.coordinates
                    prep.context.close()

                    val orig = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
                    val inst = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(factory.forOriginalInstallation(orig.context)).service
                    val ownerGrants = FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_ACTIONS.flatMap { act ->
                        val verbs = if (act in FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_ADMIN_ACTIONS) {
                            listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER)
                        } else listOf(PermissionVerb.PERFORM)
                        verbs.map { v ->
                            PermissionGrant(Permission(act, v), coords.scope, GrantEffect.ALLOW, PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000), OwnerAccess.ANY_OWNER, coords.firstActorId)
                        }
                    }
                    val ownerAcct = LocalAccountProvisioning(
                        coords.firstActorId, LocalLoginIdentifier(FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_LOGIN),
                        ActivatedLocalPolicy(coords.scope, coords.firstActorId, Revision(0), ownerGrants, LocalSessionPolicy(4), ThrottlePolicy(), null),
                        LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L), setOf(coords.deviceId),
                    )
                    val def = inst.prepareOriginalDefinition(ownerAcct, Revision(1)).definition
                    var out = inst.installOriginal(
                        def,
                        FrozenLanD07R02R05ThreeProcessNativeSupportingTest.HEAD_LOGIN,
                        FrozenLanD07R02R05ThreeProcessNativeSupportingTest.HEAD_PASSWORD.toCharArray(),
                        FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_PASSWORD.toCharArray(),
                    )
                    if (out == LocalMasterInstallationOutcome.AcknowledgementPending) out = inst.resumeOriginalAcknowledgement()
                    assertIs<LocalMasterInstallationOutcome.Installed>(out)
                    assertTrue(inst.quiesceAndClose())

                    val (svc, opCoords, pubs) = openOperational(enrolled = false)
                    service = svc
                    val mc = svc.originalLocalClient()
                    val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(mc.recoverRpcMasterOriginal()).value
                    exchange.put("master.sdk", masterSdk.copyWireBytes())
                    exchange.putText("master.scope", opCoords.scope.let { "${it.organizationId.value}/${it.companyId.value}/${it.branchId.value}" })

                    val deviceIds = mutableMapOf<String, DomainId>()
                    for (role in listOf("client1", "client2")) {
                        val sdk = LocalDevicePairingSdkIdentityV2.decode(exchange.await("$role.sdk"))
                        val pa = retryOnBusyAuthority { mc.prepareSdkBoundDevicePairing(DomainId.random(), sdk) }
                        exchange.put("$role.challenge", pa.challenge.copyWireBytes())
                        val poss = LocalDevicePairingPossession.decode(exchange.await("$role.possession"))
                        val pr = retryOnBusyAuthority { mc.proveDevicePairingTarget(pa, poss) }
                        val ap = retryOnBusyAuthority { mc.approveDevicePairing(pr, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.HEAD_LOGIN, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.HEAD_PASSWORD.toCharArray()) }
                        retryOnBusyAdmin { mc.admitOriginalDevice(ap) }
                        exchange.put("$role.master-transfer", LocalDevicePairingMasterTransfer.capture(ap).copyWireBytes())
                        assertEquals(sdk.target.admission.deviceId, DomainId(exchange.awaitText("$role.imported")))
                        deviceIds[role] = sdk.target.admission.deviceId
                    }
                    val actorA = id(); val actorB = id()
                    val allAdmittedDevices = setOf(opCoords.deviceId, checkNotNull(deviceIds["client1"]), checkNotNull(deviceIds["client2"]))
                    fun emp(actor: DomainId, login: String) = LocalAccountProvisioning(
                        actor, LocalLoginIdentifier(login),
                        ActivatedLocalPolicy(
                            opCoords.scope, actor, Revision(0),
                            FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_ACTIONS.map { a ->
                                PermissionGrant(Permission(a, PermissionVerb.PERFORM), opCoords.scope, GrantEffect.ALLOW, PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000), OwnerAccess.OWN_ONLY, actor)
                            },
                            LocalSessionPolicy(16), ThrottlePolicy(), null,
                        ),
                        LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L), allAdmittedDevices,
                    )
                    for ((acct, pwd) in listOf(
                        emp(actorA, "cashier.a") to FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD,
                        emp(actorB, "cashier.b") to FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD,
                    )) {
                        val req = id()
                        val pr = retryOnBusyAuthority { mc.prepareEmployeeEnrollment(req, acct, true) }
                        val conn = retryOnBusyAuthority { mc.approveEmployeeEnrollment(pr, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.HEAD_LOGIN, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.HEAD_PASSWORD.toCharArray()) }
                        retryOnBusyAdmin { conn.provisionAccount(req, acct, pwd.toCharArray()) }
                    }

                    val company = CompanyScope(opCoords.scope.organizationId, opCoords.scope.companyId)
                    val unit = id(); val wh = id()
                    val skuA = id(); val skuB = id(); val cardTender = id()
                    val drawerM = id(); val cashM = id(); val drawerA = id(); val cashA = id(); val drawerB = id(); val cashB = id()
                    val unitDef = CatalogUnit(unit, Code.exact("EA"), UnitDimension.COUNT, 0)
                    suspend fun pubSku(skuId: DomainId, code: String, en: String, ar: String): LocalSignedSkuV1 {
                        val pub = LocalPublishedSkuV1(
                            company, id(), skuId, id(), Revision(1), Revision(0), LocalNamesV1(en, ar), code, emptyList(), unit, 0,
                            LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                            listOf(LocalPriceV1(id(), Revision(1), null, 0, qty(unit, 1), effectiveFrom = effectiveFrom, unitPrice = UnitPrice.parse(Currency.EGP, "100.00"), inclusion = TaxInclusion.EXCLUSIVE, tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC_VAT_14", PercentageRate.parse("14")))),
                            unitDefinitions = listOf(unitDef),
                        )
                        val prop = CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pub.publicationId, skuId, LocalConfigurationCodec.canonicalPublication(pub))
                        val p1 = retryOnBusyAuthority { pubs.prepare(prop) }
                        val r1 = retryOnBusyAuthority { pubs.review(p1.originalActionId) }
                        return retryOnBusyAuthority { pubs.approve(r1, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.HEAD_LOGIN, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.HEAD_PASSWORD.toCharArray()) }.readNativeCompanySku()
                    }
                    val signedA = pubSku(skuA, "SKU-A", "Retail Item A", "صنف أ")
                    val signedB = pubSku(skuB, "SKU-B", "Retail Item B", "صنف ب")

                    withActor(svc, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_LOGIN, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_PASSWORD) { ep, creds ->
                        committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "frozen.d07.init")))
                        suspend fun cfg(r: LocalConfigurationRequestV1) = committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(r))))
                        cfg(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن"), true)))
                        cfg(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, wh, true)))
                        cfg(LocalConfigurationRequestV1.InstallCompanySku(signedA))
                        cfg(LocalConfigurationRequestV1.InstallCompanySku(signedB))
                        cfg(LocalConfigurationRequestV1.ConfigureTender(null, LocalTenderV1(cardTender, LocalNamesV1("Card Terminal", "بطاقة"), LocalExternalTenderKindV1.CARD, true, true, true)))
                        val basis = id(); val allocA = id(); val allocB = id()
                        cfg(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null, listOf(LocalApprovedStockLineV1(allocA, skuA, wh, qty(unit, 12), money(48_000), false), LocalApprovedStockLineV1(allocB, skuB, wh, qty(unit, 10), money(60_000), false)))))
                        committed(ep.execute(creds, LocalStockRelationalCommandsV2.opening(op(), LocalGoodsReceiptRequest(id(), basis, Revision(0), listOf(LocalStockItemVersion(skuA, null), LocalStockItemVersion(skuB, null)), listOf(LocalGoodsReceiptLine(id(), allocA, id(), skuA, wh, qty(unit, 12), null, null, null, LocalReceiptDisposition.RELEASED, money(48_000)), LocalGoodsReceiptLine(id(), allocB, id(), skuB, wh, qty(unit, 10), null, null, null, LocalReceiptDisposition.RELEASED, money(60_000))), "frozen.d07.opening"))))
                        suspend fun cashCmd(r: LocalCashRequestV1) = committed(ep.execute(creds, LocalSalesCommands.cash(op(), r)))
                        cashCmd(LocalCashRequestV1.ConfigureDrawer(drawerM, "Drawer M", Currency.EGP))
                        cashCmd(LocalCashRequestV1.ConfigureCustodian(opCoords.firstActorId))
                        cashCmd(LocalCashRequestV1.Open(cashM, drawerM, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), now())))
                        cashCmd(LocalCashRequestV1.ConfigureDrawer(drawerA, "Drawer A", Currency.EGP))
                        cashCmd(LocalCashRequestV1.ConfigureCustodian(actorA))
                        cashCmd(LocalCashRequestV1.ConfigureDrawer(drawerB, "Drawer B", Currency.EGP))
                        cashCmd(LocalCashRequestV1.ConfigureCustodian(actorB))
                    }
                    withActor(svc, "cashier.a", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD) { ep, creds ->
                        committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashA, drawerA, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), now())))))
                    }
                    withActor(svc, "cashier.b", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD) { ep, creds ->
                        committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashB, drawerB, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), now())))))
                    }

                    exchange.putText(
                        "d07.state",
                        Json.encodeToString(
                            D07MasterStatePayload.serializer(),
                            D07MasterStatePayload(skuA.value, skuB.value, cardTender.value, cashM.value, cashA.value, cashB.value, opCoords.installationId.value),
                        ),
                    )
                    exchange.putText("d07.fixtures", Json.encodeToString(Batch9RetailPayload.serializer(), Batch9RetailPayload(skuA.value, skuB.value, cardTender.value)))

                    val gate1 = Batch9TcpFaultGate()
                    val (h1, port1) = startHost(svc, gate1)
                    host = h1
                    exchange.putText("master.port", port1.toString())

                    // Wait for C1 to stage ORDER_CREATE, then arm pre-commit inbound hold on C1 (conn 0)
                    exchange.awaitText("client1.d07-cut1-staged")
                    val (enteredCut1, _) = gate1.armHoldNextInbound(targetConnIdx = 0)
                    exchange.putText("master.d07-cut1-armed", "armed")
                    enteredCut1.await()
                    // Signal orchestrator to execute genuine OS Process.destroyForcibly() on Master1 BEFORE commit!
                    exchange.putText("master.d07-cut1-hit", "hit")
                    delay(300_000L)
                }

                "cut2-postcommit-cash" -> {
                    exchange.putText("master.pid.2", ProcessHandle.current().pid().toString())
                    val st = Json.decodeFromString(D07MasterStatePayload.serializer(), exchange.awaitText("d07.state"))
                    val skuA = DomainId(st.skuA); val skuB = DomainId(st.skuB)
                    val cashM = DomainId(st.cashM); val cashA = DomainId(st.cashA); val cashB = DomainId(st.cashB)
                    val (svc, coords, _) = openOperational(enrolled = true)
                    service = svc
                    assertEquals(st.expectedInstallationId, coords.installationId.value, "Reopened Master2 must retain identical installation identity")

                    // Verify ZERO precommit business effects from killed Master1!
                    withActor(svc, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_LOGIN, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_PASSWORD) { ep, creds ->
                        val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload).rows.single()
                        val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuB))).payload).rows.single()
                        assertEquals(12L, qA.onHand.scaled); assertEquals(0L, qA.reserved.scaled)
                        assertEquals(10L, qB.onHand.scaled); assertEquals(0L, qB.reserved.scaled)
                        val sM = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashM)))).payload)).session
                        assertEquals(100_000L, sM.expectedCash.minor)
                    }
                    withActor(svc, "cashier.a", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                        val sA = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashA)))).payload)).session
                        assertEquals(100_000L, sA.expectedCash.minor)
                    }
                    withActor(svc, "cashier.b", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                        val sB = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashB)))).payload)).session
                        assertEquals(100_000L, sB.expectedCash.minor)
                    }

                    val gate2 = Batch9TcpFaultGate()
                    val (h2, port2) = startHost(svc, gate2)
                    host = h2
                    exchange.putText("master.port.2", port2.toString())

                    // Wait for C1 to pay cash sale and stage SALE_FINALIZE -> arm post-commit outbound hold when SKU-A == 11!
                    exchange.awaitText("client1.d07-cut2-staged")
                    val (enteredCut2, _) = gate2.armHoldNextOutboundWhen(targetConnIdx = 0) {
                        runBlocking {
                            withActor(svc, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_LOGIN, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_PASSWORD) { ep, creds ->
                                LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload).rows.single().onHand.scaled == 11L
                            }
                        }
                    }
                    exchange.putText("master.d07-cut2-armed", "armed")
                    enteredCut2.await()
                    // Signal orchestrator to execute genuine OS Process.destroyForcibly() on Master2 AFTER durable commit BEFORE reply!
                    exchange.putText("master.d07-cut2-hit", "hit")
                    delay(300_000L)
                }

                "cut3-indeterminate-external" -> {
                    exchange.putText("master.pid.3", ProcessHandle.current().pid().toString())
                    val st = Json.decodeFromString(D07MasterStatePayload.serializer(), exchange.awaitText("d07.state"))
                    val skuA = DomainId(st.skuA); val skuB = DomainId(st.skuB)
                    val cashA = DomainId(st.cashA); val cashB = DomainId(st.cashB)
                    val (svc, coords, _) = openOperational(enrolled = true)
                    service = svc
                    assertEquals(st.expectedInstallationId, coords.installationId.value, "Reopened Master3 must retain identical installation identity")

                    // Verify exact post-commit cash sale survived Master2 SIGKILL!
                    withActor(svc, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_LOGIN, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_PASSWORD) { ep, creds ->
                        val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload).rows.single()
                        val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuB))).payload).rows.single()
                        val cA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuA))).payload).rows.single()
                        val cB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuB))).payload).rows.single()
                        assertEquals(11L, qA.onHand.scaled); assertEquals(0L, qA.reserved.scaled); assertEquals(44_000L, cA.carryingValue.minor)
                        assertEquals(9L, qB.onHand.scaled); assertEquals(0L, qB.reserved.scaled); assertEquals(54_000L, cB.carryingValue.minor)
                    }
                    withActor(svc, "cashier.a", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                        val sA = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashA)))).payload)).session
                        assertEquals(122_800L, sA.expectedCash.minor)
                    }
                    withActor(svc, "cashier.b", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                        val sB = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashB)))).payload)).session
                        assertEquals(100_000L, sB.expectedCash.minor)
                    }

                    val gate3 = Batch9TcpFaultGate()
                    val (h3, port3) = startHost(svc, gate3)
                    host = h3
                    exchange.putText("master.port.3", port3.toString())

                    // Wait for C1 to recover cash sale & C2 to stage external CARD SALE_FINALIZE -> hold outbound reply on C2 (conn 1) when SKU-A == 10!
                    exchange.awaitText("client2.d07-cut3-staged")
                    val (enteredCut3, _) = gate3.armHoldNextOutboundWhen(targetConnIdx = 1) {
                        runBlocking {
                            withActor(svc, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_LOGIN, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_PASSWORD) { ep, creds ->
                                LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload).rows.single().onHand.scaled == 10L
                            }
                        }
                    }
                    exchange.putText("master.d07-cut3-armed", "armed")
                    enteredCut3.await()
                    exchange.putText("master.d07-cut3-hit", "hit")
                    delay(300_000L)
                }

                "cut4-final-verify" -> {
                    exchange.putText("master.pid.4", ProcessHandle.current().pid().toString())
                    val st = Json.decodeFromString(D07MasterStatePayload.serializer(), exchange.awaitText("d07.state"))
                    val skuA = DomainId(st.skuA); val skuB = DomainId(st.skuB)
                    val cashM = DomainId(st.cashM); val cashA = DomainId(st.cashA); val cashB = DomainId(st.cashB)
                    val (svc, coords, _) = openOperational(enrolled = true)
                    service = svc
                    assertEquals(st.expectedInstallationId, coords.installationId.value, "Reopened Master4 must retain identical installation identity")

                    val gate4 = Batch9TcpFaultGate()
                    val (h4, port4) = startHost(svc, gate4)
                    host = h4
                    exchange.putText("master.port.4", port4.toString())

                    val extSaleId = DomainId(exchange.awaitText("client2.d07-cut3-recovered"))
                    exchange.awaitText("client1.d07-final-converged-10")

                    // Let client1 and client2 cleanly log out against live Master4 BEFORE Master4 moves
                    // cashier.a/cashier.b sessions locally with explicitDeviceMove=true to inspect cash ledgers.
                    exchange.putText("master.d07-clients-logout", "go")
                    exchange.awaitText("client1.d07-logged-out")
                    exchange.awaitText("client2.d07-logged-out")

                    withActor(svc, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_LOGIN, FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_PASSWORD) { ep, creds ->
                        val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload).rows.single()
                        val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuB))).payload).rows.single()
                        val cA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuA))).payload).rows.single()
                        val cB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuB))).payload).rows.single()
                        assertEquals(10L, qA.onHand.scaled); assertEquals(0L, qA.reserved.scaled); assertEquals(40_000L, cA.carryingValue.minor)
                        assertEquals(8L, qB.onHand.scaled); assertEquals(0L, qB.reserved.scaled); assertEquals(48_000L, cB.carryingValue.minor)
                        val sM = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashM)))).payload)).session
                        assertEquals(100_000L, sM.expectedCash.minor)
                        val paid = assertIs<LocalCollectionReadResultV1.PaidSale>(LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(extSaleId)))).payload)).value
                        assertEquals(money(22_800), paid.payable)
                        assertEquals(20_000L, paid.components.filter { it.kind == "ITEM_NET" }.sumOf { it.amount.minor })
                        assertEquals(2_800L, paid.components.filter { it.kind == "ITEM_TAX" }.sumOf { it.amount.minor })
                        assertEquals("CARD", paid.tenders.single().tender.kind)
                    }
                    withActor(svc, "cashier.a", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                        val sA = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashA)))).payload)).session
                        assertEquals(122_800L, sA.expectedCash.minor)
                    }
                    withActor(svc, "cashier.b", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                        val sB = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashB)))).payload)).session
                        assertEquals(100_000L, sB.expectedCash.minor, "External CARD sale must keep cash_delta=0 (D-B=100,000)")
                    }
                    exchange.putText("master.d07-final-verified", "ok")
                    exchange.await("clients.release")
                }

                else -> error("Unknown phase=$phase")
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { host?.close() }
                runCatching { service?.quiesceAndClose() }
                appScope.cancel()
            }
        }
    }
}

/**
 * Independent hostile Master OS JVM process for frozen `LAN-R02` Variant 3.
 * Runs in its own JVM so `AndroidProvisionerProcessLease` acquires an independent LIVE lease
 * and binds the genuine Master's exact old `port1` with a distinct installation/SDK identity.
 */
internal object FrozenLanR02HostileMasterProcess {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 2) { "Expected: <bindPort> <root>" }
        val bindPort = args[0].toInt()
        val root = Path.of(args[1])
        runBlocking { runHostile(bindPort, root) }
    }

    private suspend fun runHostile(bindPort: Int, root: Path) {
        val hostileRoot = LanProcessNativeSupport.privateDirectory(root.resolve("hostile-master"))
        val exchange = LanFixtureExchange(root.resolve("exchange"), 360_000L)
        val os = LanLinuxOriginalOs(hostileRoot)
        val profile = SelfOwnedNativeProfileV1.LIVE
        val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var service: AndroidSelfOwnedMasterService? = null
        var host: DesktopOriginalRpcHostOwner? = null
        try {
            val platform = DesktopSelfOwnedOriginalPlatform(os)
            val work = AndroidOwnedInstallationWork(checkNotNull(AndroidProvisionerProcessLease.acquire(profile)), platform.process)
            try {
                val env = platform.captureEnvironment(work, profile, preparation = true)
                val reg = platform.provisionerRegistry(env, work)
                reg.openNative()
                try {
                    val prov = SelfOwnedDesktopProvisionerV2(env, reg as SelfOwnedProvisionerRegistryStoreV2, platform.provisionerKeys(env, reg, work), work)
                    val founding = LocalCompanyFoundingFactsV1(
                        SelfOwnedCompanyFactsV1("Synthetic HOSTILE-R02 Company", "Synthetic Installer", "installer.one", SelfOwnedKeyProtectionV1.OS_ISOLATED),
                        "Synthetic Head",
                        FrozenLanD07R02R05ThreeProcessNativeSupportingTest.HEAD_LOGIN,
                        LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
                        LocalCompanyHeadPurposeV1.entries.toSet(),
                    )
                    val co = prov.completeNewCompanyAndHead(
                        prov.prepareNewCompanyAndHead(founding),
                        FrozenLanD07R02R05ThreeProcessNativeSupportingTest.INSTALLER_PASSWORD.toCharArray(),
                        FrozenLanD07R02R05ThreeProcessNativeSupportingTest.HEAD_PASSWORD.toCharArray(),
                    )
                    prov.issueOriginalPreparation(
                        prov.prepareOriginalBranch("Synthetic HOSTILE-R02 Branch", co.rootFingerprint),
                        "installer.one",
                        FrozenLanD07R02R05ThreeProcessNativeSupportingTest.INSTALLER_PASSWORD.toCharArray(),
                    )
                } finally {
                    reg.closeNative()
                }
            } finally {
                withTimeout(30_000L) { work.requestClose { }.await() }
            }

            val prep = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.prepare(os, profile))
            val coords = prep.context.materialAtOpen.coordinates
            prep.context.close()

            val orig = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
            val inst = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(factory.forOriginalInstallation(orig.context)).service
            val ownerGrants = FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_ACTIONS.flatMap { act ->
                val verbs = if (act in FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_ADMIN_ACTIONS) {
                    listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER)
                } else listOf(PermissionVerb.PERFORM)
                verbs.map { v ->
                    PermissionGrant(Permission(act, v), coords.scope, GrantEffect.ALLOW, PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000), OwnerAccess.ANY_OWNER, coords.firstActorId)
                }
            }
            val ownerAcct = LocalAccountProvisioning(
                coords.firstActorId, LocalLoginIdentifier(FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_LOGIN),
                ActivatedLocalPolicy(coords.scope, coords.firstActorId, Revision(0), ownerGrants, LocalSessionPolicy(4), ThrottlePolicy(), null),
                LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L), setOf(coords.deviceId),
            )
            val def = inst.prepareOriginalDefinition(ownerAcct, Revision(1)).definition
            var out = inst.installOriginal(
                def,
                FrozenLanD07R02R05ThreeProcessNativeSupportingTest.HEAD_LOGIN,
                FrozenLanD07R02R05ThreeProcessNativeSupportingTest.HEAD_PASSWORD.toCharArray(),
                FrozenLanD07R02R05ThreeProcessNativeSupportingTest.MASTER_PASSWORD.toCharArray(),
            )
            if (out == LocalMasterInstallationOutcome.AcknowledgementPending) out = inst.resumeOriginalAcknowledgement()
            assertIs<LocalMasterInstallationOutcome.Installed>(out)
            assertTrue(inst.quiesceAndClose())

            val opened = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
            val opCoords = opened.context.materialAtOpen.coordinates
            val pubs = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
                opened.context.readOriginalBusinessPublications(),
            ).value
            val storage = DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile))
            val physical = checkNotNull(DesktopOriginalPhysicalJournalExecutionGate.create(factory.owner, storage))
            val verifier = NativeCompanyPublicationSignatureVerifier(pubs.trust)
            val registry = LocalBranchCommerceRegistry(
                verifier,
                LocalCatalogReturnPolicySource(verifier),
                UnavailableSalesRecordingCapacity,
                UnavailableSalesPhysicalRecordingCapacityV2,
                retailParticipants = physical,
                nativePublications = pubs,
            )
            val svc = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
                factory.fromOriginalContext(
                    opened.context, registry.commands, registry.reads, physical,
                    registry.nativeOriginalImports, registry.stockProjection, registry.historyProducer,
                ),
            ).service
            service = svc
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, svc.mode.value)

            val hh = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                factory.owner,
                appScope,
                svc.originalLocalClient(),
                frozenActivePrivateLan(),
                false,
            ) {
                Batch9LoopbackTcpRpcPlatform.create(os.openSdkIdentityStore(profile), bindPort = bindPort)
            }
            host = hh
            hh.acquire()
            hh.start()
            assertEquals(bindPort, hh.endpoint().port, "Hostile Master must bind the exact old port1")
            exchange.putText("r02.hostile-installation-id", opCoords.installationId.value)
            exchange.putText("r02.hostile-ready", bindPort.toString())
            exchange.await("clients.release")
        } finally {
            withContext(NonCancellable) {
                runCatching { host?.close() }
                runCatching { service?.quiesceAndClose() }
                appScope.cancel()
            }
        }
    }
}

internal object FrozenLanD07R02R05ClientProcess {
    private data class ClientBundle(
        val rpc: LocalOriginalRpcClientOwner,
        val journals: DesktopPairedDeviceClientCredentials,
        val gateway: LocalEndpointBranchGateway,
        val faultGate: Batch9TcpFaultGate,
        val reconnect: suspend (String, Int) -> Unit,
        val closeAll: suspend () -> Unit,
    )

    private data class StagedSale(
        val saleId: DomainId,
        val finalizeOpId: OperationId,
    )

    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 3) { "Expected: <caseId> <role> <root>" }
        val caseId = args[0]
        val role = args[1]
        val root = Path.of(args[2])
        runBlocking { runClient(caseId, role, root) }
    }

    private suspend fun runClient(caseId: String, role: String, root: Path) {
        val exchange = LanFixtureExchange(root.resolve("exchange"), 360_000L)
        val clientRoot = LanProcessNativeSupport.privateDirectory(root.resolve(role))
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var bundle: ClientBundle? = null
        var initialTarget: DesktopClientTargetHandle? = null
        try {
            exchange.putText("$role.pid", ProcessHandle.current().pid().toString())
            val masterSdk = LocalMasterSdkOriginal.decode(exchange.await("master.sdk"))
            val scopeParts = exchange.awaitText("master.scope").split("/")
            val scope = BranchScope(DomainId(scopeParts[0]), DomainId(scopeParts[1]), DomainId(scopeParts[2]))
            val rawPlatform = LanLinuxClientTargetPlatform(clientRoot)
            val platform = LanPaymentPhysicalNativeSupport.platform(rawPlatform, clientRoot)
            val lan = frozenActivePrivateLan()

            val target = DesktopClientTargetHandle(
                DesktopDevicePairingTarget.prepareNew(platform, scope, setOf("POS_CLIENT")),
            ).also { initialTarget = it }
            val sdk = target.acquireSdkIdentity(masterSdk.appId, "Frozen $caseId $role")
            exchange.put("$role.sdk", sdk.copyWireBytes())
            val challenge = LocalDevicePairingChallenge.decode(exchange.await("$role.challenge"))
            exchange.put("$role.possession", target.respond(challenge).copyWireBytes())
            val transfer = LocalDevicePairingMasterTransfer.decode(exchange.await("$role.master-transfer"))
            val approved = target.importApprovedMaster(transfer)
            val originalPairingActionId = approved.originalPairingActionId
            val targetDeviceId = approved.targetDeviceId
            exchange.putText("$role.imported", targetDeviceId.value)

            val tcpPort = exchange.awaitText("master.port").toInt()
            if (role == "client2") exchange.awaitText("client1.connected")

            val rootOwner = Any()
            val custody = target.acquireCredentialJournalCustody(rootOwner, originalPairingActionId, LocalPairedDeviceCredentialJournalAction.ENROLL)
            val heldJournals = assertIs<DesktopPairedDeviceClientCredentialsResult.Opened>(
                DesktopPairedDeviceClientCredentials.acquireForActorIntents(
                    rootOwner, custody, LanProcessJournalSupport.storage(clientRoot),
                    actorIntentAction = LocalPairedDeviceCredentialJournalAction.ENROLL,
                ),
            ).credentials
            val gate = Batch9TcpFaultGate()
            val heldRpc = LocalOriginalRpcClientOwner.retainRecoverableExisting(
                applicationScope = appScope,
                target = target,
                originalPairingActionId = originalPairingActionId,
                lan = lan,
                platform = { Batch9LoopbackTcpRpcPlatform.create(rawPlatform.identityStore(), clientFaultGate = gate) },
                requireNetwork = {},
            )
            initialTarget = null
            heldRpc.acquire()
            connectWithRetry(heldRpc, RpcEndpoint(lan.localAddress, tcpPort))

            val directory = heldRpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
            val intents = checkNotNull(heldJournals.actorIntentSource(heldRpc))
            suspend fun buildConnection(dir: LocalRpcRemoteDirectoryClient): LocalRemoteBusinessClientConnection =
                localPairedClientConnection(
                    dir, dir.connectionId,
                    LocalClientDeviceIdentity(scope, targetDeviceId),
                    LocalBranchDisplayLabels(scope, "Synthetic $caseId Company", "Synthetic $caseId Branch"),
                    profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                    acquirePhysicalBinding = { checkNotNull(heldJournals.remotePhysicalBinding(heldRpc, dir)) },
                ) {
                    dir.isCurrent() && heldJournals.isCurrent()
                } as LocalRemoteBusinessClientConnection
            val connectionFlow = MutableStateFlow<LocalRemoteBusinessClientConnection?>(buildConnection(directory))
            val gateway = LocalEndpointBranchGateway.remoteBusiness(
                connectionFlow,
                heldJournals.credentials, intents, null,
            )
            bundle = ClientBundle(
                heldRpc, heldJournals, gateway, gate,
                reconnect = { addr, port ->
                    heldRpc.recoverTransport()
                    connectWithRetry(heldRpc, RpcEndpoint(addr, port))
                    connectionFlow.value = buildConnection(heldRpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS))
                },
            ) {
                runCatching { heldRpc.close() }
                runCatching { heldJournals.close() }
            }
            if (role == "client1") exchange.putText("client1.connected", "0")

            val b = checkNotNull(bundle)
            assertRuntimeStartsLocked(b.gateway)

            when (caseId) {
                "LAN-D07" -> handleD07(role, b, exchange, lan.localAddress)
                "LAN-R02" -> handleR02(role, b, exchange, lan.localAddress)
                "LAN-R05" -> handleR05(role, b, exchange, lan.localAddress)
                else -> error("Unsupported caseId=$caseId")
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { bundle?.closeAll?.invoke() }
                runCatching { initialTarget?.close() }
                appScope.cancel()
            }
        }
    }

    private suspend fun handleD07(role: String, b: ClientBundle, exchange: LanFixtureExchange, localAddress: String) {
        val fx = Json.decodeFromString(Batch9RetailPayload.serializer(), exchange.awaitText("d07.fixtures"))
        val skuA = DomainId(fx.skuA); val skuB = DomainId(fx.skuB); val cardTender = DomainId(fx.cardTender)

        if (role == "client1") {
            var ui1 = signInUi(b.gateway, "cashier.a", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD)
            try {
                // === Cut 1: Stage ORDER_CREATE & submit while Master1 is SIGKILLed pre-commit ===
                val checkout = assertIs<LocalReadResult.Available>(ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
                val form = checkout.forms.single { it.action == LocalAction.ORDER_CREATE }
                val order1Id = DomainId.random()
                val catRev = (form.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer).value
                val skuARef = checkout.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuA }.reference
                val cut1Op = OperationId.random()
                val cut1Staged = ui1.workflows.stage(
                    LocalCommandIntent(
                        cut1Op, LocalAction.ORDER_CREATE, form.version, null,
                        listOf(
                            LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(order1Id)),
                            LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(catRev)),
                            LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.CLOTHING.name)),
                            LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                        ),
                        LocalField.LINES,
                        listOf(LocalInputLine(DomainId.random(), listOf(LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuARef)), LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1"))))),
                    ),
                )
                assertIs<LocalStageResult.Staged>(cut1Staged, "Cut1 ORDER_CREATE stage failed: $cut1Staged")
                exchange.putText("client1.d07-cut1-staged", cut1Op.value)
                exchange.awaitText("master.d07-cut1-armed")
                val cut1Res = ui1.workflows.submit(cut1Op)
                assertIs<LocalOperationResult.Unresolved>(cut1Res, "Pre-commit killed Master1 must yield Unresolved, got $cut1Res")
                exchange.putText("client1.d07-cut1-unresolved", "unresolved")

                // Reconnect to Master2 (fresh TCP + fresh sign-in), confirm cut1Op NOT recorded
                val port2 = exchange.awaitText("master.port.2").toInt()
                ui1.close()
                b.reconnect(localAddress, port2)
                exchange.putText("client1.d07-connected-m2", "m2")
                ui1 = signInUi(b.gateway, "cashier.a", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD, replaceExisting = true)
                val cut1Lookup = ui1.workflows.lookup(cut1Op)
                assertIs<LocalOperationResult.Pending>(cut1Lookup, "Killed precommit op must remain Pending (absent on Master2), got $cut1Lookup")
                // Resume & acknowledge the pre-commit-killed unpaid ORDER_CREATE on Master2 (zero stock/cash effect) to clear single-pending client journal slot before Cut 2.
                val cut1Resumed = assertIs<LocalOperationResult.Recorded>(ui1.workflows.submit(cut1Op))
                assertEquals(LocalRecordedDecision.APPLIED, cut1Resumed.decision)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(cut1Op))

                // === Cut 2: Complete F-RETAIL cash sale (25,000 tendered, 2,200 change) & submit SALE_FINALIZE -> Master2 SIGKILLed post-commit before reply ===
                val staged2 = stageRetailCashSale(ui1, listOf(skuA to "1", skuB to "1"), expectedMinor = 22_800L, tenderedMinor = 25_000L, changeMinor = 2_200L)
                exchange.putText("client1.d07-cut2-staged", staged2.finalizeOpId.value)
                exchange.awaitText("master.d07-cut2-armed")
                val cut2Res = ui1.workflows.submit(staged2.finalizeOpId)
                assertIs<LocalOperationResult.Unresolved>(cut2Res, "Post-commit killed Master2 must yield Unresolved, got $cut2Res")
                exchange.putText("client1.d07-cut2-unresolved", "unresolved")

                // Reconnect to Master3 (fresh TCP + fresh sign-in), recover finOp2 via lookup -> Recorded(APPLIED)!
                val port3 = exchange.awaitText("master.port.3").toInt()
                ui1.close()
                b.reconnect(localAddress, port3)
                exchange.putText("client1.d07-connected-m3", "m3")
                ui1 = signInUi(b.gateway, "cashier.a", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD, replaceExisting = true)
                val rec2 = assertIs<LocalOperationResult.Recorded>(ui1.workflows.lookup(staged2.finalizeOpId))
                assertEquals(LocalRecordedDecision.APPLIED, rec2.decision)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(staged2.finalizeOpId))
                exchange.putText("client1.d07-cut2-recovered", staged2.saleId.value)

                // Reconnect to Master4 after Master3 SIGKILL and verify converged SKU-A = 10
                val port4 = exchange.awaitText("master.port.4").toInt()
                ui1.close()
                b.reconnect(localAddress, port4)
                ui1 = signInUi(b.gateway, "cashier.a", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD, replaceExisting = true)
                val pageFinal = assertIs<LocalReadResult.Available>(
                    ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA))),
                ).page
                assertEquals("10", frozenOnHandFromStockPage(pageFinal))
                exchange.putText("client1.d07-final-converged-10", "10")

                exchange.awaitText("master.d07-clients-logout")
                assertEquals(LocalSessionEndResult.REVOKED, ui1.logout())
                exchange.putText("client1.d07-logged-out", "ok")
                exchange.await("clients.release")
            } finally {
                ui1.close()
            }
            return
        }

        // client2 (cashier.b)
        // Reconnect across Master2 -> Master3 -> Master4 cleanly after each SIGKILL
        val port2 = exchange.awaitText("master.port.2").toInt()
        exchange.awaitText("client1.d07-connected-m2")
        b.reconnect(localAddress, port2)

        val port3 = exchange.awaitText("master.port.3").toInt()
        exchange.awaitText("client1.d07-connected-m3")
        b.reconnect(localAddress, port3)

        var ui2 = signInUi(b.gateway, "cashier.b", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD, replaceExisting = true)
        try {
            exchange.awaitText("client1.d07-cut2-recovered")
            val pageAfterCash = assertIs<LocalReadResult.Available>(
                ui2.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA))),
            ).page
            assertEquals("11", frozenOnHandFromStockPage(pageAfterCash))

            // === Cut 3: F-RETAIL.external_sale (22,800 CARD, cash_delta=0) -> Master3 SIGKILLed during commit ===
            val staged3 = stageRetailExternalSale(ui2, listOf(skuA to "1", skuB to "1"), cardTender, 22_800L, "TERM-D07-3", "REF-D07-3")
            assertTrue(assertIs<LocalPendingResult.Available>(ui2.workflows.pending()).operations.any { it.operationId == staged3.finalizeOpId })
            exchange.putText("client2.d07-cut3-staged", staged3.finalizeOpId.value)
            exchange.awaitText("master.d07-cut3-armed")
            val cut3Res = ui2.workflows.submit(staged3.finalizeOpId)
            assertIs<LocalOperationResult.Unresolved>(cut3Res, "Indeterminate killed Master3 must yield Unresolved, got $cut3Res")
            exchange.putText("client2.d07-cut3-unresolved", "unresolved")

            // Reconnect to Master4 (fresh TCP + fresh sign-in), confirm pending op stayed retained across SIGKILL, then recover finOp3 via lookup -> Recorded(APPLIED)!
            val port4 = exchange.awaitText("master.port.4").toInt()
            ui2.close()
            b.reconnect(localAddress, port4)
            ui2 = signInUi(b.gateway, "cashier.b", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD, replaceExisting = true)
            assertTrue(assertIs<LocalPendingResult.Available>(ui2.workflows.pending()).operations.any { it.operationId == staged3.finalizeOpId }, "External sale pending op must remain retained without fabricated rollback")
            val rec3 = assertIs<LocalOperationResult.Recorded>(ui2.workflows.lookup(staged3.finalizeOpId))
            assertEquals(LocalRecordedDecision.APPLIED, rec3.decision)
            assertIs<LocalAcknowledgementResult.Acknowledged>(ui2.workflows.acknowledgeRecorded(staged3.finalizeOpId))
            exchange.putText("client2.d07-cut3-recovered", staged3.saleId.value)

            exchange.awaitText("master.d07-clients-logout")
            assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
            exchange.putText("client2.d07-logged-out", "ok")
            exchange.await("clients.release")
        } finally {
            ui2.close()
        }
    }

    private suspend fun handleR02(role: String, b: ClientBundle, exchange: LanFixtureExchange, localAddress: String) {
        val fx = Json.decodeFromString(Batch9RetailPayload.serializer(), exchange.awaitText("r02.fixtures"))
        val skuA = DomainId(fx.skuA); val skuB = DomainId(fx.skuB)

        if (role == "client1") {
            var ui1 = signInUi(b.gateway, "cashier.a", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD)
            try {
                val p1 = assertIs<LocalReadResult.Available>(ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA)))).page
                assertEquals("12", frozenOnHandFromStockPage(p1))
                exchange.putText("client1.r02-port1-ready", "12")

                // Variant 1: Same-Master address change to port2
                val port2 = exchange.awaitText("master.port.2").toInt()
                ui1.close()
                b.reconnect(localAddress, port2)
                ui1 = signInUi(b.gateway, "cashier.a", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD, replaceExisting = true)
                val p2 = assertIs<LocalReadResult.Available>(ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA)))).page
                assertEquals("12", frozenOnHandFromStockPage(p2))
                exchange.putText("client1.r02-port2-ready", "12")

                // Variant 2: 10 fixed disconnect/reconnect cycles while C2 commits foreground sales!
                exchange.awaitText("r02.flap-go")
                repeat(10) { cycle ->
                    b.faultGate.blockAllOutbound.set(true)
                    val blocked = ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA)))
                    assertIs<LocalReadResult.Unavailable>(blocked, "Flap cycle $cycle blocked read must fail closed")
                    b.faultGate.blockAllOutbound.set(false)
                    ui1.close()
                    b.reconnect(localAddress, port2)
                    ui1 = signInUi(b.gateway, "cashier.a", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD, replaceExisting = true)
                    readPageRetrying(ui1, LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA)))
                    delay(50)
                }

                // After stable connectivity, automatic live convergence to 10 without manual Refresh!
                observeLiveSkuSequence(
                    role = "client1",
                    session = ui1,
                    skuId = skuA,
                    stages = listOf("10" to { exchange.putText("client1.r02-flapped-and-converged-10", "10") }),
                )

                // Variant 3: Hostile old-address replacement at exact old port1 MUST fail closed!
                val hostilePort1 = exchange.awaitText("r02.hostile-ready").toInt()
                ui1.close()
                b.rpc.recoverTransport()
                val hostileAttempt = runCatching { b.rpc.connect(RpcEndpoint(localAddress, hostilePort1)) }
                assertTrue(hostileAttempt.isFailure, "Pinned selected-Master trust MUST reject hostile host on old port1")

                // Recover back to genuine Master on port2 and commit verified F-RETAIL sale (10 -> 9)!
                b.reconnect(localAddress, port2)
                ui1 = signInUi(b.gateway, "cashier.a", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD, replaceExisting = true)
                val staged = stageRetailCashSale(ui1, listOf(skuA to "1", skuB to "1"), expectedMinor = 22_800L, tenderedMinor = 22_800L, changeMinor = 0L)
                val rec = assertIs<LocalOperationResult.Recorded>(ui1.workflows.submit(staged.finalizeOpId))
                assertEquals(LocalRecordedDecision.APPLIED, rec.decision)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(staged.finalizeOpId))
                exchange.putText("client1.r02-hostile-rejected-and-sale-9", staged.saleId.value)

                exchange.await("clients.release")
                assertEquals(LocalSessionEndResult.REVOKED, ui1.logout())
            } finally {
                ui1.close()
            }
            return
        }

        // client2 (cashier.b): stays healthy across port change, commits 2 sales during C1 flapping, converges to 9!
        var ui2 = signInUi(b.gateway, "cashier.b", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD)
        try {
            val p1 = assertIs<LocalReadResult.Available>(ui2.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA)))).page
            assertEquals("12", frozenOnHandFromStockPage(p1))
            exchange.putText("client2.r02-port1-ready", "12")

            val port2 = exchange.awaitText("master.port.2").toInt()
            ui2.close()
            b.reconnect(localAddress, port2)
            ui2 = signInUi(b.gateway, "cashier.b", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD, replaceExisting = true)
            val p2 = assertIs<LocalReadResult.Available>(ui2.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA)))).page
            assertEquals("12", frozenOnHandFromStockPage(p2))
            exchange.putText("client2.r02-port2-ready", "12")

            exchange.awaitText("r02.flap-go")
            repeat(2) {
                val staged = stageRetailCashSale(ui2, listOf(skuA to "1", skuB to "1"), expectedMinor = 22_800L, tenderedMinor = 22_800L, changeMinor = 0L)
                val rec = submitWithIdempotentRecovery(ui2, staged.finalizeOpId)
                assertEquals(LocalRecordedDecision.APPLIED, rec.decision)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui2.workflows.acknowledgeRecorded(staged.finalizeOpId))
            }
            exchange.putText("client2.r02-sales-done-10", "10")

            observeLiveSkuSequence(
                role = "client2",
                session = ui2,
                skuId = skuA,
                stages = listOf(
                    "10" to { },
                    "9" to { exchange.putText("client2.r02-converged-9", "9") },
                ),
            )
            exchange.await("clients.release")
            assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
        } finally {
            ui2.close()
        }
    }

    private suspend fun handleR05(role: String, b: ClientBundle, exchange: LanFixtureExchange, localAddress: String) {
        val fx = Json.decodeFromString(Batch9RetailPayload.serializer(), exchange.awaitText("r05.fixtures"))
        val skuA = DomainId(fx.skuA); val skuB = DomainId(fx.skuB)

        if (role == "client1") {
            var ui1 = signInUi(b.gateway, "cashier.a", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD)
            try {
                val s1 = stageRetailCashSale(ui1, listOf(skuA to "1", skuB to "1"), expectedMinor = 22_800L, tenderedMinor = 22_800L, changeMinor = 0L)
                val r1 = assertIs<LocalOperationResult.Recorded>(ui1.workflows.submit(s1.finalizeOpId))
                assertEquals(LocalRecordedDecision.APPLIED, r1.decision)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(s1.finalizeOpId))
                exchange.putText("client1.r05-sale1-done", s1.saleId.value)

                // While Master is intentionally stopped, live reads & financial attempts MUST fail closed!
                exchange.awaitText("master.r05-stopped")
                val stoppedRead = ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA)))
                assertIs<LocalReadResult.Unavailable>(stoppedRead, "Stopped Master must yield Unavailable on client1 read")
                exchange.putText("client1.r05-verified-stopped", "ok")

                // After explicit authorized RESUME on Master, reconnect & freshly sign in
                val port2 = exchange.awaitText("master.port.2").toInt()
                ui1.close()
                b.reconnect(localAddress, port2)
                ui1 = signInUi(b.gateway, "cashier.a", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD, replaceExisting = true)
                val pResumed = assertIs<LocalReadResult.Available>(ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA)))).page
                assertEquals("11", frozenOnHandFromStockPage(pResumed))
                exchange.putText("client1.r05-resumed-ok", "11")

                exchange.await("clients.release")
                assertEquals(LocalSessionEndResult.REVOKED, ui1.logout())
            } finally {
                ui1.close()
            }
            return
        }

        // client2 (cashier.b)
        var ui2 = signInUi(b.gateway, "cashier.b", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD)
        try {
            observeLiveSkuSequence(
                role = "client2",
                session = ui2,
                skuId = skuA,
                stages = listOf(
                    "12" to { },
                    "11" to { exchange.putText("client2.r05-converged-11", "11") },
                ),
            )

            exchange.awaitText("master.r05-stopped")
            val stoppedRead = ui2.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA)))
            assertIs<LocalReadResult.Unavailable>(stoppedRead, "Stopped Master must yield Unavailable on client2 read")
            exchange.putText("client2.r05-verified-stopped", "ok")

            val port2 = exchange.awaitText("master.port.2").toInt()
            ui2.close()
            b.reconnect(localAddress, port2)
            ui2 = signInUi(b.gateway, "cashier.b", FrozenLanD07R02R05ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD, replaceExisting = true)
            val pResumed = assertIs<LocalReadResult.Available>(ui2.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA)))).page
            assertEquals("11", frozenOnHandFromStockPage(pResumed))
            exchange.putText("client2.r05-resumed-ok", "11")

            exchange.await("clients.release")
            assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
        } finally {
            ui2.close()
        }
    }

    private suspend fun connectWithRetry(rpc: LocalOriginalRpcClientOwner, endpoint: RpcEndpoint) {
        var attempt = 0
        var waitMs = 500L
        while (true) {
            if (attempt > 0) rpc.recoverTransport()
            try {
                rpc.connect(endpoint)
                return
            } catch (failure: RpcFailure) {
                if (failure.kind != RpcFailureKind.NotConnected ||
                    failure.phase != RpcFailurePhase.Negotiation ||
                    failure.executionEvidence != RpcExecutionEvidence.NotSent ||
                    ++attempt >= 7
                ) {
                    throw failure
                }
                delay(waitMs)
                waitMs = minOf(8_000L, waitMs * 2L)
            }
        }
    }

    private suspend fun signInUi(
        gateway: LocalEndpointBranchGateway,
        login: String,
        password: String,
        replaceExisting: Boolean = false,
    ): BranchUiSession =
        assertIs<SignInResult.Authenticated<BranchUiSession>>(gateway.signIn(login, password.toCharArray(), replaceExisting)).session

    private suspend fun readPageRetrying(session: BranchUiSession, query: LocalWorkflowQuery): LocalWorkflowPage {
        var lastReply: LocalReadResult? = null
        return try {
            withTimeout(90_000L) {
                while (true) {
                    val reply = session.workflows.read(query)
                    lastReply = reply
                    when (reply) {
                        is LocalReadResult.Available -> return@withTimeout reply.page
                        is LocalReadResult.Unavailable -> {
                            if (reply.problem !in setOf(
                                    LocalServiceProblem.UNAVAILABLE,
                                    LocalServiceProblem.RETRY_LATER,
                                    LocalServiceProblem.READ_RESTART_REQUIRED,
                                )
                            ) {
                                error("Non-retryable workflow read reply for $query: $reply")
                            }
                            delay(150)
                        }
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                error("unreachable")
            }
        } catch (t: TimeoutCancellationException) {
            throw IllegalStateException("readPageRetrying($query) timed out after 90s; lastReply=$lastReply", t)
        }
    }

    private suspend fun stagePhysical(session: BranchUiSession, request: LocalRetailPhysicalRequest): OperationId {
        var lastReply: LocalRetailPhysicalReply? = null
        val prepared = try {
            withTimeout(90_000L) {
                while (true) {
                    val reply = session.retailPhysical.prepare(request)
                    lastReply = reply
                    when (reply) {
                        is LocalRetailPhysicalReply.Prepared -> return@withTimeout reply.value
                        is LocalRetailPhysicalReply.Unavailable -> delay(150)
                        else -> error("Unexpected retailPhysical.prepare reply for $request: $reply")
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                error("unreachable")
            }
        } catch (t: TimeoutCancellationException) {
            throw IllegalStateException("stagePhysical($request) timed out after 90s; lastReply=$lastReply", t)
        }
        return assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(prepared)).value.operationId
    }

    private suspend fun continueSqlRetrying(session: BranchUiSession, operationId: OperationId): LocalRetailPhysicalProgress {
        var lastReply: LocalRetailPhysicalReply? = null
        return try {
            withTimeout(90_000L) {
                while (true) {
                    val reply = session.retailPhysical.continueSql(operationId)
                    lastReply = reply
                    when (reply) {
                        is LocalRetailPhysicalReply.Progress -> return@withTimeout reply.value
                        is LocalRetailPhysicalReply.Unavailable -> delay(150)
                        else -> error("Unexpected retailPhysical.continueSql reply for $operationId: $reply")
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                error("unreachable")
            }
        } catch (t: TimeoutCancellationException) {
            throw IllegalStateException("continueSqlRetrying($operationId) timed out after 90s; lastReply=$lastReply", t)
        }
    }

    private suspend fun createUnpaidOrder(session: BranchUiSession, skuQuantities: List<Pair<DomainId, String>>): DomainId {
        val checkout = readPageRetrying(session, LocalWorkflowQuery(LocalWorkflow.CHECKOUT))
        val form = checkout.forms.single { it.action == LocalAction.ORDER_CREATE }
        val orderId = DomainId.random()
        val catRev = (form.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer).value
        val createOp = OperationId.random()
        val lines = skuQuantities.map { (skuId, qtyText) ->
            val ref = checkout.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuId }.reference
            LocalInputLine(DomainId.random(), listOf(LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(ref)), LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(qtyText))))
        }
        val staged = session.workflows.stage(
            LocalCommandIntent(
                createOp, LocalAction.ORDER_CREATE, form.version, null,
                listOf(
                    LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(orderId)),
                    LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(catRev)),
                    LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.CLOTHING.name)),
                    LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                ),
                LocalField.LINES,
                lines,
            ),
        )
        assertIs<LocalStageResult.Staged>(staged, "ORDER_CREATE stage failed: $staged")
        val rec = submitWithIdempotentRecovery(session, createOp)
        assertEquals(LocalRecordedDecision.APPLIED, rec.decision)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(createOp))
        return orderId
    }

    private suspend fun submitWithIdempotentRecovery(
        session: BranchUiSession,
        operationId: OperationId,
    ): LocalOperationResult.Recorded {
        var result = session.workflows.submit(operationId)
        var attempts = 0
        while (result is LocalOperationResult.Unresolved && attempts < 120) {
            attempts++
            delay(250)
            result = when (val looked = session.workflows.lookup(operationId)) {
                is LocalOperationResult.Recorded -> looked
                is LocalOperationResult.Pending -> session.workflows.submit(operationId)
                else -> looked
            }
        }
        return assertIs<LocalOperationResult.Recorded>(result, "Operation $operationId did not settle after $attempts retries: $result")
    }

    private suspend fun stageRetailCashSale(
        session: BranchUiSession,
        skuQuantities: List<Pair<DomainId, String>>,
        expectedMinor: Long,
        tenderedMinor: Long,
        changeMinor: Long,
    ): StagedSale {
        val orderId = createUnpaidOrder(session, skuQuantities)
        val beginOp = stagePhysical(session, LocalRetailPhysicalRequest.BeginCollection(orderId))
        continueSqlRetrying(session, beginOp)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(beginOp))
        return completePaymentAndStageFinalize(
            session, orderId, expectedMinor,
            paymentRequest = { colId -> LocalRetailPhysicalRequest.Payment(colId) },
            observation = {
                LocalRetailObservation.CashReceived(
                    LocalRetailEvidence(DomainId.random(), UtcInstant(Clock.System.now())),
                    Money(Currency.EGP, tenderedMinor),
                    Money(Currency.EGP, changeMinor),
                )
            },
        )
    }

    private suspend fun stageRetailExternalSale(
        session: BranchUiSession,
        skuQuantities: List<Pair<DomainId, String>>,
        externalTenderId: DomainId,
        expectedMinor: Long,
        terminal: String,
        reference: String,
    ): StagedSale {
        val orderId = createUnpaidOrder(session, skuQuantities)
        val beginOp = stagePhysical(session, LocalRetailPhysicalRequest.BeginCollection(orderId))
        continueSqlRetrying(session, beginOp)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(beginOp))
        return completePaymentAndStageFinalize(
            session, orderId, expectedMinor,
            paymentRequest = { colId ->
                LocalRetailPhysicalRequest.Payment(colId, amount = Money(Currency.EGP, expectedMinor), externalTenderId = externalTenderId, expectedTenderRevision = Revision(0))
            },
            observation = {
                LocalRetailObservation.ExternalAttested(LocalRetailEvidence(DomainId.random(), UtcInstant(Clock.System.now())), terminal, reference)
            },
        )
    }

    private suspend fun completePaymentAndStageFinalize(
        session: BranchUiSession,
        orderId: DomainId,
        expectedMinor: Long,
        paymentRequest: (DomainId) -> LocalRetailPhysicalRequest.Payment,
        observation: () -> LocalRetailObservation,
    ): StagedSale {
        val orderDetail = readPageRetrying(session, LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId)))
        val collectionId = DomainId(
            orderDetail.records.single { it.reference.kind == LocalRecordKind.ORDER && it.reference.id == orderId }
                .values.single { it.label.english == "Collection ID" }.value.english,
        )
        val lifetime = LocalRetailPhysicalLifetime()
        try {
            val startOp = stagePhysical(session, paymentRequest(collectionId))
            val startReply = session.retailPhysical.start(startOp, lifetime)
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(
                startReply,
                "retailPhysical.start($startOp) failed: $startReply",
            ).value
            assertEquals(Money(Currency.EGP, expectedMinor), instruction.display.amount)
            val recOp = instruction.display.recordingOperationId
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(instruction.capture(observation()))
            var lastRecReply: LocalRetailPhysicalReply? = null
            try {
                withTimeout(90_000L) {
                    while (true) {
                        val prog = session.retailPhysical.recover(recOp)
                        lastRecReply = prog
                        if (prog is LocalRetailPhysicalReply.Progress && prog.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                        delay(100)
                    }
                }
            } catch (t: TimeoutCancellationException) {
                throw IllegalStateException("recover($recOp) waiting for SQL_ORIGINAL_PENDING timed out after 90s; lastReply=$lastRecReply", t)
            }
            val applyOp = stagePhysical(session, LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL))
            val applyProg = continueSqlRetrying(session, applyOp)
            assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, applyProg.state)
            assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(startOp))
            assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(applyOp))
        } finally {
            lifetime.deny()
        }

        val collectionPage = readPageRetrying(session, LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.COLLECTION, collectionId)))
        val finalizeForm = collectionPage.forms.single { it.action == LocalAction.SALE_FINALIZE }
        fun initialScalar(field: LocalField): LocalScalarValue =
            checkNotNull(finalizeForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue)
        val saleId = (initialScalar(LocalField.SALE_ID) as LocalScalarValue.Identifier).value
        val finOp = OperationId.random()
        assertIs<LocalStageResult.Staged>(
            session.workflows.stage(
                LocalCommandIntent(
                    finOp, LocalAction.SALE_FINALIZE, finalizeForm.version, null,
                    listOf(
                        LocalScalarInput(LocalField.ORDER_ID, initialScalar(LocalField.ORDER_ID)),
                        LocalScalarInput(LocalField.COLLECTION_ID, initialScalar(LocalField.COLLECTION_ID)),
                        LocalScalarInput(LocalField.EXPECTED_COLLECTION_REVISION, initialScalar(LocalField.EXPECTED_COLLECTION_REVISION)),
                        LocalScalarInput(LocalField.EXPECTED_ORDER_REVISION, initialScalar(LocalField.EXPECTED_ORDER_REVISION)),
                        LocalScalarInput(LocalField.EXPECTED_RESERVATION_REVISION, initialScalar(LocalField.EXPECTED_RESERVATION_REVISION)),
                        LocalScalarInput(LocalField.AMOUNT, initialScalar(LocalField.AMOUNT)),
                        LocalScalarInput(LocalField.SALE_ID, initialScalar(LocalField.SALE_ID)),
                        LocalScalarInput(LocalField.STOCK_ISSUE_ID, initialScalar(LocalField.STOCK_ISSUE_ID)),
                    ),
                ),
            ),
        )
        return StagedSale(saleId, finOp)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun observeLiveSkuSequence(
        role: String,
        session: BranchUiSession,
        skuId: DomainId,
        stages: List<Pair<String, () -> Unit>>,
    ) {
        val uiExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "lan-b9-obs-$role").apply { isDaemon = true } }
        val uiDispatcher = uiExecutor.asCoroutineDispatcher()
        Dispatchers.setMain(uiDispatcher)
        val controllerScope = CoroutineScope(SupervisorJob() + uiDispatcher)
        var runtime: UkkeraRuntime? = null
        var controller: LocalWorkflowController? = null
        try {
            val borrowed = object : BranchUiSession by session { override fun close() = Unit }
            val gw = object : BranchUiGateway {
                override val configured: Boolean = true
                override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                    SignInResult.Authenticated(borrowed)
            }
            val appRuntime = UkkeraRuntime(AppDependencies(branchGateway = gw, platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
            runtime = appRuntime
            withContext(uiDispatcher) {
                appRuntime.openSignIn(false, appRuntime.navigator.token())
                appRuntime.signIn(borrowed.display.actorName, charArrayOf('x'), appRuntime.navigator.token())
                val live = LocalWorkflowController(appRuntime, borrowed, appRuntime.navigator.token(), controllerScope)
                controller = live
                live.activate(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuId))
            }
            val active = checkNotNull(controller)
            var idx = 0
            var lastQty: String? = null
            var lastProblem: LocalServiceProblem? = null
            try {
                withTimeout(600_000L) {
                    active.state.first { st ->
                        val problem = st.readProblem
                        if (problem != null) {
                            lastProblem = problem
                            if (problem !in setOf(
                                    LocalServiceProblem.UNAVAILABLE,
                                    LocalServiceProblem.RETRY_LATER,
                                    LocalServiceProblem.READ_RESTART_REQUIRED,
                                )
                            ) {
                                error("$role live sku read failed: $problem")
                            }
                            return@first false
                        }
                        val qty = st.page?.let(::frozenOnHandFromStockPage) ?: return@first false
                        lastQty = qty
                        if (qty == stages[idx].first) {
                            stages[idx].second()
                            idx++
                        }
                        idx == stages.size
                    }
                }
            } catch (t: TimeoutCancellationException) {
                throw IllegalStateException("$role observeLiveSkuSequence timed out at idx=$idx/${stages.size} expected=${stages.getOrNull(idx)?.first} lastQty=$lastQty lastProblem=$lastProblem", t)
            }
        } finally {
            withContext(NonCancellable) {
                try {
                    withContext(uiDispatcher) {
                        controller?.close()
                        runtime?.close()
                    }
                } finally {
                    controllerScope.cancel()
                    Dispatchers.resetMain()
                    uiDispatcher.close()
                    uiExecutor.shutdownNow()
                }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun assertRuntimeStartsLocked(gateway: LocalEndpointBranchGateway) {
        val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "lan-b9-locked").apply { isDaemon = true } }
        val disp = exec.asCoroutineDispatcher()
        Dispatchers.setMain(disp)
        var rt: UkkeraRuntime? = null
        try {
            val runtime = UkkeraRuntime(AppDependencies(branchGateway = gateway, platform = PlatformCapabilities(PlatformFamily.DESKTOP))).also { rt = it }
            assertEquals(SecurityRoot.BOOTSTRAP, withContext(disp) { runtime.navigator.state.value.root })
            assertNull(withContext(disp) { runtime.localSessionFor(runtime.navigator.token()) })
        } finally {
            withContext(NonCancellable) {
                runCatching { withContext(disp) { rt?.close() } }
                Dispatchers.resetMain()
                disp.close()
                exec.shutdownNow()
            }
        }
    }
}

internal class Batch9TcpFaultGate {
    val blockAllOutbound = AtomicBoolean(false)
    private class ConditionalHold(
        val targetConnIdx: Int?,
        val predicate: () -> Boolean,
        val entered: CompletableDeferred<Unit>,
        val release: CompletableDeferred<Unit>,
    )
    private val inboundHold = AtomicReference<ConditionalHold?>(null)
    private val outboundHold = AtomicReference<ConditionalHold?>(null)

    fun armHoldNextInbound(targetConnIdx: Int? = null): Pair<CompletableDeferred<Unit>, CompletableDeferred<Unit>> {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        inboundHold.set(ConditionalHold(targetConnIdx, { true }, entered, release))
        return entered to release
    }

    fun armHoldNextOutboundWhen(targetConnIdx: Int? = null, predicate: () -> Boolean): Pair<CompletableDeferred<Unit>, CompletableDeferred<Unit>> {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        outboundHold.set(ConditionalHold(targetConnIdx, predicate, entered, release))
        return entered to release
    }

    suspend fun awaitInboundHoldIfArmed(connIdx: Int) {
        val h = inboundHold.get() ?: return
        if (h.targetConnIdx != null && h.targetConnIdx != connIdx) return
        if (h.predicate() && inboundHold.compareAndSet(h, null)) {
            h.entered.complete(Unit)
            h.release.await()
        }
    }

    suspend fun awaitOutboundHoldIfArmed(connIdx: Int) {
        val h = outboundHold.get() ?: return
        if (h.targetConnIdx != null && h.targetConnIdx != connIdx) return
        if (h.predicate() && outboundHold.compareAndSet(h, null)) {
            h.entered.complete(Unit)
            h.release.await()
        }
    }
}

internal object Batch9LoopbackTcpRpcPlatform {
    @Suppress("UNCHECKED_CAST")
    fun create(
        identityStore: JvmSecureIdentityStore,
        serverFaultGate: Batch9TcpFaultGate? = null,
        clientFaultGate: Batch9TcpFaultGate? = null,
        bindPort: Int = 0,
    ): RpcPlatform {
        val constructor = Class.forName("dev.p2pkit.rpc.RpcPlatform")
            .getConstructor(Function1::class.java)
        val factory: (Any) -> P2pKit = { settings ->
            P2pKit.create {
                val configure = settings.javaClass.getMethod("configure", P2pKitBuilder::class.java)
                configure.invoke(settings, this)
                val transportsBuilder = P2pKitBuilder::class.java
                    .getMethod("getTransportsBuilder\$p2p_core").invoke(this) as TransportsBuilder
                val registrations = TransportsBuilder::class.java
                    .getMethod("getRegistrations\$p2p_core").invoke(transportsBuilder) as MutableList<Any>
                registrations.clear()
                jvmSecureIdentityStore(identityStore)
                transports { register(Batch9LoopbackTcpTransportFactory(serverFaultGate, clientFaultGate, bindPort)) }
                networkProvisioning { jvm() }
            }
        }
        return constructor.newInstance(factory) as RpcPlatform
    }
}

private class Batch9LoopbackTcpTransportFactory(
    private val serverFaultGate: Batch9TcpFaultGate?,
    private val clientFaultGate: Batch9TcpFaultGate?,
    private val bindPort: Int,
) : TransportFactory {
    override val descriptor: TransportDescriptor =
        TransportDescriptor(TransportKind.LAN, setOf(TransportCapability.DATA))

    override fun build(context: TransportContext): TransportPair =
        TransportPair(data = Batch9LoopbackTcpTransport(serverFaultGate, clientFaultGate, bindPort), discovery = null)
}

private class Batch9LoopbackTcpTransport(
    private val serverFaultGate: Batch9TcpFaultGate?,
    private val clientFaultGate: Batch9TcpFaultGate?,
    private val bindPort: Int,
) : DataTransport, HasLocalTcpEndpoint {
    private val _tcpPort = MutableStateFlow<Int?>(null)
    private val incoming = Channel<RawConnection>(Channel.UNLIMITED)
    private val started = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    private val acceptedCount = AtomicInteger(0)
    @Volatile private var server: ServerSocket? = null
    @Volatile private var acceptThread: Thread? = null

    override val type: TransportKind = TransportKind.LAN
    override val priority: Int = 100
    override val tcpPort: StateFlow<Int?> = _tcpPort.asStateFlow()

    override suspend fun start(): Result<Unit> = withContext(Dispatchers.IO) {
        if (closed.get()) return@withContext Result.failure(IllegalStateException("Test TCP transport closed"))
        if (!started.compareAndSet(false, true)) return@withContext Result.success(Unit)
        val srv = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(InetAddress.getLoopbackAddress(), bindPort), 50)
        }
        server = srv
        _tcpPort.value = srv.localPort
        acceptThread = Thread({
            while (!closed.get() && !srv.isClosed) {
                val sock = try { srv.accept() } catch (_: IOException) { break }
                sock.tcpNoDelay = true
                val connIdx = acceptedCount.getAndIncrement()
                if (!incoming.trySend(Batch9TcpRawConnection(sock, serverFaultGate, connIdx)).isSuccess) {
                    runCatching { sock.close() }
                }
            }
        }, "pos-b9-tcp-accept-${srv.localPort}").apply {
            isDaemon = true
            start()
        }
        Result.success(Unit)
    }

    override suspend fun stop() {
        started.set(false)
        runCatching { server?.close() }
        server = null
        _tcpPort.value = null
    }

    override fun canConnect(peer: InternalPeer): Boolean =
        peer.transportHints.any { it.type == TransportKind.LAN && (it.port ?: 0) > 0 }

    override suspend fun connect(peer: InternalPeer): RawConnection = withContext(Dispatchers.IO) {
        val port = peer.transportHints.firstOrNull { it.type == TransportKind.LAN && (it.port ?: 0) > 0 }?.port
            ?: throw IllegalStateException("Test TCP peer has no LAN port hint")
        val sock = Socket()
        sock.tcpNoDelay = true
        sock.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 10_000)
        Batch9TcpRawConnection(sock, clientFaultGate)
    }

    override fun incomingConnections(): Flow<RawConnection> = incoming.receiveAsFlow()

    override suspend fun close() {
        if (closed.compareAndSet(false, true)) {
            stop()
            incoming.close()
        }
    }

    private class Batch9TcpRawConnection(
        private val socket: Socket,
        private val faultGate: Batch9TcpFaultGate?,
        private val connectionIndex: Int = -1,
    ) : RawConnection {
        private val _state = MutableStateFlow(ConnectionState.Connected)
        private val writeLock = Any()
        private val finished = AtomicBoolean(false)
        override val state: StateFlow<ConnectionState> = _state.asStateFlow()

        override suspend fun write(bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
            if (finished.get()) throw IllegalStateException("Test TCP socket is closed")
            faultGate?.awaitOutboundHoldIfArmed(connectionIndex)
            if (faultGate?.blockAllOutbound?.get() == true) {
                close()
                throw IOException("Injected TCP outbound drop")
            }
            synchronized(writeLock) {
                val out = socket.getOutputStream()
                out.write(bytes)
                out.flush()
            }
        }

        override fun read(): Flow<ByteArray> = flow {
            val input = socket.getInputStream()
            val buf = ByteArray(65_536)
            while (true) {
                val n = try { input.read(buf) } catch (_: IOException) { -1 }
                if (n < 0) break
                if (n > 0) {
                    faultGate?.awaitInboundHoldIfArmed(connectionIndex)
                    emit(buf.copyOf(n))
                }
            }
            _state.value = ConnectionState.Closed
        }.flowOn(Dispatchers.IO)

        override suspend fun close() {
            withContext(Dispatchers.IO) {
                if (!finished.compareAndSet(false, true)) return@withContext
                _state.value = ConnectionState.Closed
                runCatching { socket.shutdownOutput() }
                runCatching { socket.close() }
            }
        }
    }
}
