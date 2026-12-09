package com.ukkera.pos.database

import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.core.AppId
import dev.p2pkit.core.ConnectionState
import dev.p2pkit.core.P2pKit
import dev.p2pkit.core.Peer
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
import dev.p2pkit.core.Platform
import dev.p2pkit.core.TransportKind
import dev.p2pkit.core.dsl.P2pKitBuilder
import dev.p2pkit.core.dsl.TransportsBuilder
import dev.p2pkit.core.dsl.jvmSecureIdentityStore
import dev.p2pkit.core.security.JvmSecureIdentityStore
import dev.p2pkit.core.transport.DataTransport
import dev.p2pkit.core.transport.DiscoveryTransport
import dev.p2pkit.core.transport.HasLocalTcpEndpoint
import dev.p2pkit.core.transport.InternalPeer
import dev.p2pkit.core.transport.LocalPeerInfo
import dev.p2pkit.core.transport.PeerAuthenticationHint
import dev.p2pkit.core.transport.PeerEvent
import dev.p2pkit.core.transport.PeerOrigin
import dev.p2pkit.core.transport.RawConnection
import dev.p2pkit.core.transport.TransportCapability
import dev.p2pkit.core.transport.TransportContext
import dev.p2pkit.core.transport.TransportDescriptor
import dev.p2pkit.core.transport.TransportFactory
import dev.p2pkit.core.transport.TransportHint
import dev.p2pkit.core.transport.TransportPair
import dev.p2pkit.provisioning.desktop.jvm
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcExecutionEvidence
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import dev.p2pkit.rpc.RpcFailurePhase
import dev.p2pkit.rpc.RpcHost
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.RpcTrustPurpose
import dev.p2pkit.rpc.RpcTrustStore
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.*

@Serializable
internal data class B13DiscoveryAdvertisement(
    val peerId: String,
    val deviceName: String,
    val appId: String,
    val fingerprint: String,
    val host: String,
    val port: Int,
)

internal object Batch13Support {
    const val HEAD_LOGIN = "head.admin"
    const val HEAD_PASSWORD = "Head#Password2026"
    const val INSTALLER_PASSWORD = "Installer#Password2026"
    const val MASTER_LOGIN = "master.owner"
    const val MASTER_PASSWORD = "Master#Password2026"
    const val CASHIER_A_PASSWORD = "CashierA#Password2026"
    const val CASHIER_B_PASSWORD = "CashierB#Password2026"

    private val MASTER_ADMIN_ACTIONS = setOf(
        SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
        SecurityAction.DEVICE_ADMINISTRATION,
        SecurityAction.INVENTORY_ADJUST,
        SecurityAction.CATALOG_ACTIVATE,
        SecurityAction.WAREHOUSE_CONFIGURE,
        SecurityAction.SUPPLIER_ADMINISTRATION,
        SecurityAction.PURCHASING_APPROVE,
        SecurityAction.OPENING_INVENTORY_APPROVE,
        SecurityAction.TENDER_CONFIGURE,
        SecurityAction.CASH_CONFIGURE,
        SecurityAction.CASH_OPEN,
        SecurityAction.CASH_MOVE,
        SecurityAction.CASH_READ,
        SecurityAction.CASH_CLOSE,
        SecurityAction.ORDER_CREATE,
        SecurityAction.ORDER_EDIT,
        SecurityAction.ORDER_READ,
        SecurityAction.COLLECTION_BEGIN,
        SecurityAction.COLLECTION_FINALIZE,
        SecurityAction.COLLECTION_FINALIZE_ZERO,
        SecurityAction.COLLECTION_ATTEST,
        SecurityAction.COLLECTION_RESOLVE,
        SecurityAction.INVENTORY_QUANTITY_READ,
        SecurityAction.INVENTORY_COST_READ,
        SecurityAction.CATALOG_READ,
    )

    private val MASTER_ACTIONS = MASTER_ADMIN_ACTIONS + setOf(
        SecurityAction.OPERATION_RESULT_RECOVERY,
        SecurityAction.PURCHASING_READ,
        SecurityAction.RETURN_RECEIPT_LOOKUP,
    )

    val SETUP_EXTRA_ADMIN_ACTIONS: Set<SecurityAction> = setOf(
        SecurityAction.BRANCH_ACTIVITY_ACTIVATE,
        SecurityAction.SETUP_RESULT_READ,
        SecurityAction.SETUP_RESULT_DELIVERY_ACKNOWLEDGE,
        SecurityAction.SETUP_BUSINESS_GO_LIVE,
        SecurityAction.SETUP_CONFIGURATION_SETTLE,
        SecurityAction.SETUP_CATALOG_IMPORT_SETTLE,
        SecurityAction.SETUP_OPENING_SETTLE,
        SecurityAction.SETUP_CHECKPOINTS_READ,
    )

    val CASHIER_ACTIONS: Set<SecurityAction> = setOf(
        SecurityAction.ORDER_CREATE,
        SecurityAction.ORDER_EDIT,
        SecurityAction.ORDER_READ,
        SecurityAction.COLLECTION_BEGIN,
        SecurityAction.COLLECTION_FINALIZE,
        SecurityAction.COLLECTION_FINALIZE_ZERO,
        SecurityAction.COLLECTION_ATTEST,
        SecurityAction.COLLECTION_RESOLVE,
        SecurityAction.CASH_OPEN,
        SecurityAction.CASH_MOVE,
        SecurityAction.CASH_READ,
        SecurityAction.CASH_CLOSE,
        SecurityAction.INVENTORY_QUANTITY_READ,
        SecurityAction.CATALOG_READ,
        SecurityAction.OPERATION_RESULT_RECOVERY,
    )

    fun id(): DomainId = DomainId.random()
    fun op(): OperationId = OperationId.random()
    fun money(minor: Long): Money = Money(Currency.EGP, minor)
    fun qty(unit: DomainId, value: Long): Quantity = Quantity(unit, value, 0)

    fun committed(reply: MutationReply): MutationReply.Recorded {
        val rec = assertIs<MutationReply.Recorded>(
            reply,
            "Expected Recorded(committed=true) but got $reply (reason=${(reply as? MutationReply.Deferred)?.reason})",
        )
        assertTrue(rec.committed, "Expected committed=true but got code=${rec.code}")
        return rec
    }

    suspend fun <T> retryOnBusyAuthority(label: String, block: suspend () -> LocalCompanyAuthorityResult<T>): T =
        withTimeout(15_000L) {
            while (true) {
                when (val r = block()) {
                    is LocalCompanyAuthorityResult.Value -> return@withTimeout r.value
                    is LocalCompanyAuthorityResult.Unavailable -> {
                        if (r.nativeReason?.name == "BUSY") {
                            delay(25)
                            continue
                        }
                        fail("$label failed: $r")
                    }
                }
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }

    suspend fun retryOnBusyAdmin(label: String, block: suspend () -> LocalCredentialAdministrationResult) {
        withTimeout(15_000L) {
            while (true) {
                when (val r = block()) {
                    is LocalCredentialAdministrationResult.Applied -> return@withTimeout
                    LocalCredentialAdministrationResult.Busy -> {
                        delay(25)
                        continue
                    }
                    else -> fail("$label failed: $r")
                }
            }
        }
    }

    fun createPrivateTestRoot(prefix: String): Path {
        val home = Path.of(System.getProperty("user.home"))
        return Files.createTempDirectory(
            home,
            prefix,
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        ).toRealPath()
    }

    fun deleteTree(path: Path) {
        if (!Files.exists(path)) return
        Files.walk(path).sorted(Comparator.reverseOrder()).forEach { runCatching { Files.deleteIfExists(it) } }
    }

    fun destroyIfAlive(proc: Process) {
        if (proc.isAlive) {
            proc.destroyForcibly()
            proc.waitFor(5, TimeUnit.SECONDS)
        }
    }

    class MasterNode(val root: Path) {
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
            val grants = MASTER_ACTIONS.flatMap { action ->
                val verbs = if (action in MASTER_ADMIN_ACTIONS) {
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
                        OwnerAccess.OWN_ONLY,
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

        fun employeeAccount(
            actor: DomainId,
            login: String,
            devices: Set<DomainId>,
            actions: Set<SecurityAction>,
            maxSessions: Int = 2,
            policyRevision: Revision = Revision(0),
        ): LocalAccountProvisioning {
            val grants = actions.map { action ->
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
                    policyRevision,
                    grants,
                    LocalSessionPolicy(maxSessions),
                    ThrottlePolicy(),
                    approvalPolicy = null,
                ),
                LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                devices,
            )
        }

        suspend fun installAndOpen(label: String, grantSetupClosureActions: Boolean = false) {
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

            val extraActions = if (grantSetupClosureActions) SETUP_EXTRA_ADMIN_ACTIONS else setOf(SecurityAction.BRANCH_ACTIVITY_ACTIVATE)
            val extraGrants = extraActions.flatMap { action ->
                listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER).map { verb ->
                    PermissionGrant(
                        Permission(action, verb),
                        coordinates.scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                        OwnerAccess.OWN_ONLY,
                        coordinates.firstActorId,
                    )
                }
            }
            val nextPolicy = ActivatedLocalPolicy(
                coordinates.scope,
                coordinates.firstActorId,
                Revision(1),
                owner.policy.grants + extraGrants,
                owner.policy.sessionPolicy,
                owner.policy.throttlePolicy,
                owner.policy.approvalPolicy,
            )
            activatePolicy(nextPolicy)
        }

        suspend fun activatePolicy(policy: ActivatedLocalPolicy) {
            val originalClient = service.originalLocalClient()
            val policyAction = retryOnBusyAuthority("prepare policy rev=${policy.revision.value}") {
                originalClient.prepareEmployeePolicy(id(), policy)
            }
            val approval = retryOnBusyAuthority("approve policy rev=${policy.revision.value}") {
                originalClient.approveEmployeePolicy(policyAction, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("activate policy rev=${policy.revision.value}") {
                originalClient.activateEmployeePolicy(approval, policy)
            }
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

        suspend fun reopenCold() {
            runtime?.close()
            runtime = null
            assertTrue(checkNotNull(opened).quiesceAndClose())
            opened = null
            openOperational()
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
                "Sign-in failed for $login",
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

    suspend fun createUnapprovedRogueHost(
        rogueRoot: Path,
        lifetime: CoroutineScope,
        lan: OrganizationLan,
        original: LocalMasterSdkOriginal,
        clientFingerprints: Set<PeerFingerprint>,
        discoveryDir: Path,
        advertise: Boolean = true,
    ): RpcHost {
        LanProcessNativeSupport.privateDirectory(rogueRoot)
        return RpcHost.create(
            Batch13LoopbackTcpRpcPlatform.create(LanPersistentIdentityStore(rogueRoot), discoveryDir = discoveryDir),
            lifetime,
        ) {
            appId = original.appId
            deviceName = original.exactDeviceName
            this.lan = lan
            this.advertise = advertise
            allowNearbyPairing = false
            trustStore = object : RpcTrustStore {
                override suspend fun load(appId: AppId, purpose: RpcTrustPurpose): Set<PeerFingerprint> = clientFingerprints
                override suspend fun replace(appId: AppId, purpose: RpcTrustPurpose, fingerprints: Set<PeerFingerprint>) {}
            }
        }
    }

    fun launchClientProcess(
        mainClass: String,
        caseId: String,
        role: String,
        phase: String,
        root: Path,
        logName: String,
    ): Process {
        val javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val classpath = System.getProperty("java.class.path")
        val processRoot = LanProcessNativeSupport.privateDirectory(root.resolve(role))
        val exchangeDir = root.resolve("exchange")
        val logFile = root.resolve(logName).toFile()
        val pb = ProcessBuilder(
            javaBin,
            "-Xmx512m",
            "-D${LanGenuinePaymentSupport.ENABLE_PROPERTY}=true",
            "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}",
            "-cp",
            classpath,
            mainClass,
            caseId,
            role,
            phase,
            processRoot.toString(),
            exchangeDir.toString(),
        )
        pb.redirectErrorStream(true)
        pb.redirectOutput(logFile)
        activeTestRoot = logFile.toPath().parent
        return pb.start()
    }

    @Volatile
    private var activeTestRoot: Path? = null

    suspend fun awaitKeyCheckingProcesses(
        exchange: LanFixtureExchange,
        key: String,
        vararg procs: Process,
    ): ByteArray = withTimeout(300_000L) {
        while (true) {
            exchange.read(key)?.let { return@withTimeout it }
            var allExited = procs.isNotEmpty()
            for ((idx, p) in procs.withIndex()) {
                if (!p.isAlive) {
                    val exitCode = p.exitValue()
                    if (exitCode != 0) {
                        exchange.read(key)?.let { return@withTimeout it }
                        val logs = listOf("client1.log", "client2.log").mapNotNull { name ->
                            val f = activeTestRoot?.resolve(name)
                            if (f != null && Files.exists(f)) "=== $name ===\n${Files.readString(f).takeLast(4000)}" else null
                        }.joinToString("\n")
                        fail("Child process client${idx + 1} exited prematurely (code=$exitCode) while Master awaited '$key'.\n$logs")
                    }
                } else {
                    allExited = false
                }
            }
            if (allExited) {
                exchange.read(key)?.let { return@withTimeout it }
                fail("All child processes exited cleanly before '$key' was written.")
            }
            delay(50)
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    fun finishClusterProcesses(
        root: Path,
        procC1: Process,
        procC2: Process,
        onKeepLogs: () -> Unit,
    ) {
        val ok1 = procC1.waitFor(90, TimeUnit.SECONDS)
        val ok2 = procC2.waitFor(90, TimeUnit.SECONDS)
        if (!ok1 || !ok2 || procC1.exitValue() != 0 || procC2.exitValue() != 0) {
            onKeepLogs()
            val c1Log = runCatching { Files.readString(root.resolve("client1.log")).takeLast(4000) }.getOrDefault("(none)")
            val c2Log = runCatching { Files.readString(root.resolve("client2.log")).takeLast(4000) }.getOrDefault("(none)")
            fail("Client process failed (ok1=$ok1 exit1=${if (ok1) procC1.exitValue() else -1}, ok2=$ok2 exit2=${if (ok2) procC2.exitValue() else -1})\n--- C1 ---\n$c1Log\n--- C2 ---\n$c2Log")
        }
    }

    suspend fun pairTargetFromClientProcess(
        caseId: String,
        role: String,
        phase: String,
        root: Path,
        exchange: LanFixtureExchange,
    ): Triple<DesktopClientTargetHandle, DomainId, DomainId> {
        exchange.putText("$role.pid.$phase", ProcessHandle.current().pid().toString())
        val masterSdk = LocalMasterSdkOriginal.decode(exchange.await("master.sdk"))
        val scopeParts = exchange.awaitText("master.scope").split("/")
        val scope = BranchScope(DomainId(scopeParts[0]), DomainId(scopeParts[1]), DomainId(scopeParts[2]))
        val rawPlatform = LanLinuxClientTargetPlatform(root)
        val platform = LanPaymentPhysicalNativeSupport.platform(rawPlatform, root)
        if (phase == "initial") {
            val target = DesktopClientTargetHandle(
                DesktopDevicePairingTarget.prepareNew(platform, scope, setOf("POS_CLIENT")),
            )
            val sdk = target.acquireSdkIdentity(masterSdk.appId, "Frozen $caseId $role")
            exchange.put("$role.sdk", sdk.copyWireBytes())
            val challenge = LocalDevicePairingChallenge.decode(exchange.await("$role.challenge"))
            exchange.put("$role.possession", target.respond(challenge).copyWireBytes())
            val transfer = LocalDevicePairingMasterTransfer.decode(exchange.await("$role.master-transfer"))
            val approved = target.importApprovedMaster(transfer)
            exchange.putText("$role.pairing-action-id", approved.originalPairingActionId.value)
            exchange.putText("$role.device-id", approved.targetDeviceId.value)
            exchange.putText("$role.imported", approved.targetDeviceId.value)
            return Triple(target, approved.originalPairingActionId, approved.targetDeviceId)
        } else {
            val rawTarget = DesktopDevicePairingTarget.openExisting(platform)
            val originalPairingActionId = DomainId(exchange.awaitText("$role.pairing-action-id"))
            val expectedDeviceId = DomainId(exchange.awaitText("$role.device-id"))
            val recovered = rawTarget.recoverApprovedMaster(originalPairingActionId)
            assertEquals(expectedDeviceId, recovered.targetDeviceId)
            return Triple(DesktopClientTargetHandle(rawTarget), originalPairingActionId, recovered.targetDeviceId)
        }
    }

    suspend fun connectWithRetry(rpc: LocalOriginalRpcClientOwner, endpoint: RpcEndpoint) {
        var attempt = 0
        var waitMs = 250L
        while (true) {
            if (attempt > 0) rpc.recoverTransport()
            try {
                rpc.connect(endpoint)
                return
            } catch (failure: RpcFailure) {
                if (failure.kind != RpcFailureKind.NotConnected ||
                    failure.phase != RpcFailurePhase.Negotiation ||
                    failure.executionEvidence != RpcExecutionEvidence.NotSent ||
                    ++attempt >= 8
                ) {
                    throw failure
                }
                delay(waitMs)
                waitMs = minOf(8_000L, waitMs * 2L)
            }
        }
    }

    suspend fun signInDirect(
        lanBusiness: LocalRpcRemoteDirectoryClient,
        login: String,
        password: String,
        explicitDeviceMove: Boolean = false,
    ): Pair<LocalGatewayCredentials, LocalSessionTokens> {
        val pw = password.toCharArray()
        val auth = lanBusiness.signIn(lanBusiness.connectionId, LocalLoginIdentifier(login), pw, explicitDeviceMove)
        pw.fill('\u0000')
        val ok = assertIs<LocalAuthenticationResult.Authenticated>(auth, "Direct sign-in failed for $login: $auth")
        return LocalGatewayCredentials(lanBusiness.connectionId, ok.tokens.access) to ok.tokens
    }
}

internal class Batch13DirectoryDiscoveryTransport(
    private val discoveryDir: Path,
    private val dataTransport: HasLocalTcpEndpoint,
    private val discoveryBlockedFlag: Path? = null,
) : DiscoveryTransport {
    override val type: TransportKind = TransportKind.LAN
    private val _events = MutableSharedFlow<PeerEvent>(extraBufferCapacity = 64)
    override val events: Flow<PeerEvent> = _events.asSharedFlow()
    private val advFile = AtomicReference<Path?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var scanJob: Job? = null

    override suspend fun startAdvertising(localPeerInfo: LocalPeerInfo) {
        withContext(Dispatchers.IO) {
            Files.createDirectories(discoveryDir)
            val port = withTimeout(10_000L) {
                while (dataTransport.tcpPort.value == null) delay(20)
                checkNotNull(dataTransport.tcpPort.value)
            }
            val adv = B13DiscoveryAdvertisement(
                peerId = localPeerInfo.peerId.value,
                deviceName = localPeerInfo.deviceName,
                appId = localPeerInfo.appId.value,
                fingerprint = localPeerInfo.fingerprint?.value ?: "",
                host = "127.0.0.1",
                port = port,
            )
            val file = discoveryDir.resolve("${localPeerInfo.peerId.value}.adv")
            val tmp = discoveryDir.resolve("${localPeerInfo.peerId.value}.adv.tmp")
            Files.writeString(
                tmp,
                Json.encodeToString(B13DiscoveryAdvertisement.serializer(), adv),
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
            )
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            advFile.set(file)
        }
    }

    override suspend fun stopAdvertising() {
        withContext(Dispatchers.IO) {
            advFile.getAndSet(null)?.let { runCatching { Files.deleteIfExists(it) } }
        }
    }

    override suspend fun startDiscovery() {
        stopDiscovery()
        scanJob = scope.launch {
            val known = linkedMapOf<String, B13DiscoveryAdvertisement>()
            while (isActive) {
                if (discoveryBlockedFlag == null || !Files.exists(discoveryBlockedFlag)) {
                    val current = linkedMapOf<String, B13DiscoveryAdvertisement>()
                    if (Files.exists(discoveryDir)) {
                        Files.list(discoveryDir).use { stream ->
                            stream.filter { it.fileName.toString().endsWith(".adv") }.forEach { path ->
                                runCatching {
                                    val adv = Json.decodeFromString(B13DiscoveryAdvertisement.serializer(), Files.readString(path))
                                    current[adv.peerId] = adv
                                }
                            }
                        }
                    }
                    for ((peerId, adv) in current) {
                        if (known[peerId] != adv) {
                            known[peerId] = adv
                            _events.emit(
                                PeerEvent.Found(
                                    InternalPeer(
                                        publicPeer = Peer(PeerId(adv.peerId), adv.deviceName, Platform.JVM_DESKTOP, setOf(TransportKind.LAN)),
                                        transportHints = listOf(TransportHint(TransportKind.LAN, adv.host, adv.port)),
                                        origin = PeerOrigin.Discovered,
                                        authenticationHint = adv.fingerprint.takeIf { it.isNotEmpty() }?.let {
                                            PeerAuthenticationHint.UntrustedDiscoveryClaim(PeerFingerprint(it))
                                        },
                                    ),
                                ),
                            )
                        }
                    }
                    val removed = known.keys - current.keys
                    for (gone in removed) {
                        known.remove(gone)
                        _events.emit(PeerEvent.Lost(PeerId(gone)))
                    }
                }
                delay(100)
            }
        }
    }

    override suspend fun stopDiscovery() {
        scanJob?.cancelAndJoin()
        scanJob = null
    }
}

private class Batch13LoopbackTcpTransportFactory(
    private val discoveryDir: Path?,
    private val discoveryBlockedFlag: Path?,
) : TransportFactory {
    override val descriptor: TransportDescriptor =
        TransportDescriptor(
            TransportKind.LAN,
            if (discoveryDir != null) setOf(TransportCapability.DATA, TransportCapability.DISCOVERY) else setOf(TransportCapability.DATA),
        )

    override fun build(context: TransportContext): TransportPair {
        val data = Batch13LoopbackTcpTransport()
        val discovery = discoveryDir?.let { Batch13DirectoryDiscoveryTransport(it, data, discoveryBlockedFlag) }
        return TransportPair(data = data, discovery = discovery)
    }
}

private class Batch13LoopbackTcpTransport : DataTransport, HasLocalTcpEndpoint {
    private val _tcpPort = MutableStateFlow<Int?>(null)
    private val incoming = Channel<RawConnection>(Channel.UNLIMITED)
    private val started = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    @Volatile private var server: ServerSocket? = null
    @Volatile private var acceptThread: Thread? = null

    override val type: TransportKind = TransportKind.LAN
    override val priority: Int = 100
    override val tcpPort: StateFlow<Int?> = _tcpPort.asStateFlow()

    override suspend fun start(): Result<Unit> = withContext(Dispatchers.IO) {
        if (closed.get()) return@withContext Result.failure(IllegalStateException("Test TCP transport closed"))
        if (!started.compareAndSet(false, true)) return@withContext Result.success(Unit)
        val srv = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        server = srv
        _tcpPort.value = srv.localPort
        acceptThread = Thread({
            while (!closed.get() && !srv.isClosed) {
                val sock = try { srv.accept() } catch (_: IOException) { break }
                sock.tcpNoDelay = true
                if (!incoming.trySend(Batch13TcpRawConnection(sock)).isSuccess) {
                    runCatching { sock.close() }
                }
            }
        }, "pos-b13-tcp-accept-${srv.localPort}").apply {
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
        Batch13TcpRawConnection(sock)
    }

    override fun incomingConnections(): Flow<RawConnection> = incoming.receiveAsFlow()

    override suspend fun close() {
        if (closed.compareAndSet(false, true)) {
            stop()
            incoming.close()
        }
    }

    private class Batch13TcpRawConnection(private val socket: Socket) : RawConnection {
        private val _state = MutableStateFlow(ConnectionState.Connected)
        private val writeLock = Any()
        private val finished = AtomicBoolean(false)

        override val state: StateFlow<ConnectionState> = _state.asStateFlow()

        override suspend fun write(bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
            if (finished.get()) throw IllegalStateException("Test TCP socket is closed")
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
                if (n > 0) emit(buf.copyOf(n))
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

internal object Batch13LoopbackTcpRpcPlatform {
    @Suppress("UNCHECKED_CAST")
    fun create(
        store: JvmSecureIdentityStore,
        discoveryDir: Path? = null,
        discoveryBlockedFlag: Path? = null,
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
                jvmSecureIdentityStore(store)
                transports { register(Batch13LoopbackTcpTransportFactory(discoveryDir, discoveryBlockedFlag)) }
                networkProvisioning { jvm() }
            }
        }
        return constructor.newInstance(factory) as RpcPlatform
    }
}
