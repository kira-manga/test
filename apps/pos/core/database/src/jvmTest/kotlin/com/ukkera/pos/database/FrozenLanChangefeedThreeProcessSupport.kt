package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.*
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.*
import kotlin.time.Clock

@Serializable
internal data class C01FixturePayload(
    val skuA: String,
    val skuB: String,
    val cashA: String,
    val cashB: String,
)

@Serializable
internal data class C05FixturePayload(
    val skuA: String,
    val skuB: String,
    val cardTender: String,
)

@Serializable
internal data class FPagesFixturePayload(
    val skuIds: List<String>,
    val actorA: String = "",
)

internal object Batch10Support {
    const val HEAD_LOGIN = "head.admin"
    const val HEAD_PASSWORD = "Head#Password2026"
    const val INSTALLER_PASSWORD = "Installer#Password2026"
    const val MASTER_LOGIN = "master.owner"
    const val MASTER_PASSWORD = "Master#Password2026"
    const val CASHIER_A_PASSWORD = "CashierA#Password2026"
    const val CASHIER_B_PASSWORD = "CashierB#Password2026"

    val effectiveFrom: UtcInstant = UtcInstant.parseCanonical("2026-01-01T00:00:00Z")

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
        SecurityAction.RETURN_RECEIPT_LOOKUP,
        SecurityAction.OPERATION_RESULT_RECOVERY,
    )

    val READ_ONLY_CATALOG_STOCK_ACTIONS: Set<SecurityAction> = setOf(
        SecurityAction.CATALOG_READ,
        SecurityAction.INVENTORY_QUANTITY_READ,
    )

    fun id(): DomainId = DomainId.random()
    fun op(): OperationId = OperationId.random()
    fun money(minor: Long): Money = Money(Currency.EGP, minor)
    fun qty(unit: DomainId, value: Long): Quantity = Quantity(unit, value, 0)
    fun now(): UtcInstant = UtcInstant(Clock.System.now())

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
                    Revision(0),
                    grants,
                    LocalSessionPolicy(maxSessions),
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
            val nextPolicy = ActivatedLocalPolicy(
                coordinates.scope,
                coordinates.firstActorId,
                Revision(1),
                owner.policy.grants + PermissionGrant(
                    Permission(SecurityAction.BRANCH_ACTIVITY_ACTIVATE, PermissionVerb.ADMINISTER),
                    coordinates.scope,
                    GrantEffect.ALLOW,
                    PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                    OwnerAccess.OWN_ONLY,
                    coordinates.firstActorId,
                ),
                owner.policy.sessionPolicy,
                owner.policy.throttlePolicy,
                owner.policy.approvalPolicy,
            )
            val originalClient = service.originalLocalClient()
            val policyAction = retryOnBusyAuthority("prepare policy") { originalClient.prepareEmployeePolicy(id(), nextPolicy) }
            val approval = retryOnBusyAuthority("approve policy") {
                originalClient.approveEmployeePolicy(policyAction, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("activate policy") { originalClient.activateEmployeePolicy(approval, nextPolicy) }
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

        suspend fun publishSignedSku(sku: LocalPublishedSkuV1): LocalSignedSkuV1 {
            val proposal = CompanyBusinessPublicationProposal(
                sku.company,
                CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                sku.publicationId,
                sku.skuId,
                LocalConfigurationCodec.canonicalPublication(sku),
            )
            val prepared = retryOnBusyAuthority("prepare sku ${sku.code}") { publications.prepare(proposal) }
            val reviewed = retryOnBusyAuthority("review sku ${sku.code}") { publications.review(prepared.originalActionId) }
            val output = retryOnBusyAuthority("approve sku ${sku.code}") {
                publications.approve(reviewed, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            return output.readNativeCompanySku()
        }

        suspend fun publishSignedActivity(activities: Set<LocalSalesActivity>): LocalSignedCompanyActivityProfileV1 {
            val company = CompanyScope(coordinates.scope.organizationId, coordinates.scope.companyId)
            val proposal = LocalPublishedCompanyActivityProfileV1(
                company, id(), id(), Revision(1), activities,
            ).toNativeCompanyActivityProposal()
            val prep = retryOnBusyAuthority("prepare activity") { publications.prepare(proposal) }
            val rev = retryOnBusyAuthority("review activity") { publications.review(prep.originalActionId) }
            return retryOnBusyAuthority("approve activity") {
                publications.approve(rev, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }.readNativeCompanyActivityProfile()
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

    class ThreeProcessCluster(
        val master: MasterNode,
        val exchange: LanFixtureExchange,
        val appScope: CoroutineScope,
        val deviceC1: DomainId,
        val deviceC2: DomainId,
        val actorA: DomainId,
        val actorB: DomainId,
        var procC1: Process,
        val procC2: Process,
        val serverGate: Batch10TcpFaultGate,
        private val startHostAction: suspend () -> DesktopOriginalRpcHostOwner,
    ) {
        var host: DesktopOriginalRpcHostOwner? = null
            private set

        suspend fun startHost(): DesktopOriginalRpcHostOwner {
            check(host == null) { "Host already started" }
            return startHostAction().also { host = it }
        }
    }

    suspend fun startThreeProcessCluster(
        root: Path,
        mainClass: String,
        caseId: String,
        label: String,
        actionsA: Set<SecurityAction>,
        actionsB: Set<SecurityAction>,
    ): ThreeProcessCluster {
        val masterRoot = LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        val exchangeDir = LanProcessNativeSupport.privateDirectory(root.resolve("exchange"))
        val exchange = LanFixtureExchange(exchangeDir, 360_000L)
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val master = MasterNode(masterRoot)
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
            val p1 = launchClientProcess(mainClass, caseId, "client1", "initial", root, "client1.log").also { procC1 = it }
            val p2 = launchClientProcess(mainClass, caseId, "client2", "initial", root, "client2.log").also { procC2 = it }

            val c1Pid = awaitKeyCheckingProcesses(exchange, "client1.pid.initial", p1, p2).decodeToString().toLong()
            val c2Pid = awaitKeyCheckingProcesses(exchange, "client2.pid.initial", p1, p2).decodeToString().toLong()
            assertEquals(3, setOf(masterPid, c1Pid, c2Pid).size, "Master, C1, and C2 must be three distinct OS PIDs")

            val deviceIds = mutableMapOf<String, DomainId>()
            for (role in listOf("client1", "client2")) {
                val sdk = LocalDevicePairingSdkIdentityV2.decode(
                    awaitKeyCheckingProcesses(exchange, "$role.sdk", p1, p2),
                )
                val pairingAction = retryOnBusyAuthority("$role prepareSdkBoundDevicePairing") {
                    masterClient.prepareSdkBoundDevicePairing(DomainId.random(), sdk)
                }
                exchange.put("$role.challenge", pairingAction.challenge.copyWireBytes())
                val possession = LocalDevicePairingPossession.decode(
                    awaitKeyCheckingProcesses(exchange, "$role.possession", p1, p2),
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
                    DomainId(awaitKeyCheckingProcesses(exchange, "$role.imported", p1, p2).decodeToString()),
                )
                deviceIds[role] = sdk.target.admission.deviceId
            }
            val deviceC1 = checkNotNull(deviceIds["client1"])
            val deviceC2 = checkNotNull(deviceIds["client2"])
            assertNotEquals(deviceC1, deviceC2)
            val allAdmittedDevices = setOf(master.coordinates.deviceId, deviceC1, deviceC2)

            val actorA = id()
            val actorB = id()
            val acctA = master.employeeAccount(actorA, "cashier.a", allAdmittedDevices, actionsA)
            val acctB = master.employeeAccount(actorB, "cashier.b", allAdmittedDevices, actionsB)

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

            val serverGate = Batch10TcpFaultGate()
            val startHostAction: suspend () -> DesktopOriginalRpcHostOwner = {
                val lan = frozenActivePrivateLan()
                val host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                    master.factory.owner,
                    appScope,
                    masterClient,
                    lan,
                    false,
                ) {
                    Batch10LoopbackTcpRpcPlatform.create(
                        master.os.openSdkIdentityStore(master.profile),
                        serverFaultGate = serverGate,
                    )
                }
                host.acquire()
                host.start()
                val tcpPort = host.endpoint().port
                assertTrue(tcpPort > 0)
                exchange.putText("master.port", tcpPort.toString())
                host
            }
            return ThreeProcessCluster(master, exchange, appScope, deviceC1, deviceC2, actorA, actorB, p1, p2, serverGate, startHostAction)
        } catch (t: Throwable) {
            procC1?.let { destroyIfAlive(it) }
            procC2?.let { destroyIfAlive(it) }
            runCatching { master.close() }
            appScope.cancel()
            throw t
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
            for ((idx, p) in procs.withIndex()) {
                if (!p.isAlive) {
                    val exitCode = p.exitValue()
                    val logs = listOf("client1.log", "client2.log").mapNotNull { name ->
                        val f = activeTestRoot?.resolve(name)
                        if (f != null && Files.exists(f)) "=== $name ===\n${Files.readString(f).takeLast(4000)}" else null
                    }.joinToString("\n")
                    fail("Child process client${idx + 1} exited prematurely (code=$exitCode) while Master awaited '$key'.\n$logs")
                }
            }
            delay(50)
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    fun finishClusterProcesses(root: Path, procC1: Process, procC2: Process, onFailure: () -> Unit) {
        val c1Done = procC1.waitFor(120, TimeUnit.SECONDS)
        val c2Done = procC2.waitFor(120, TimeUnit.SECONDS)
        if (!c1Done || !c2Done || procC1.exitValue() != 0 || procC2.exitValue() != 0) {
            onFailure()
            val logs = Files.list(root).use { stream ->
                stream.filter { it.fileName.toString().endsWith(".log") }
                    .sorted()
                    .map { f -> "--- ${f.fileName} ---\n${Files.readString(f).takeLast(3000)}" }
                    .toList()
                    .joinToString("\n")
            }
            fail(
                "Child process failure (c1Done=$c1Done c1Exit=${if (c1Done) procC1.exitValue() else "running"} " +
                    "c2Done=$c2Done c2Exit=${if (c2Done) procC2.exitValue() else "running"}).\n$logs",
            )
        }
    }

    data class FPagesSetup(
        val eachUnit: DomainId,
        val warehouseId: DomainId,
        val skuIds: List<DomainId>,
        val productIds: List<DomainId>,
        val priceRuleIds: List<DomainId>,
        val taxIds: List<DomainId>,
    )

    suspend fun setupFPagesInitialS0(master: MasterNode, label: String): FPagesSetup {
        val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
        val eachUnit = id()
        val wh = id()
        val skuIds = (0..7).map { id() }.sortedBy { it.value }
        val productIds = (0..7).map { id() }
        val priceRuleIds = (0..7).map { id() }
        val taxIds = (0..7).map { id() }

        val signedActivity = master.publishSignedActivity(setOf(LocalSalesActivity.CLOTHING))

        val initialSkus = (1..7).map { idx ->
            val code = "LAN-P-0$idx"
            val display = if (idx % 2 == 1) "same" else "مشترك"
            master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), skuIds[idx], productIds[idx], Revision(1), Revision(0),
                    LocalNamesV1(display, display), code, listOf("62200000000$idx"), eachUnit, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            priceRuleIds[idx], Revision(1), "COUNTER", 0, qty(eachUnit, 1), effectiveFrom = effectiveFrom,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(taxIds[idx], Revision(1), "VAT14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0)),
                ),
            )
        }

        master.withOwnerClient { ep, creds ->
            committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "$label.init")))
            committed(ep.execute(creds, LocalBranchActivityCodecV1.activateInitial(op(), LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)))))
            for (signed in initialSkus) {
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signed)))))
            }
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Pages WH", "مخزن الصفحات"), true))))))
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, wh, true))))))

            for (idx in 1..7) {
                val basis = id(); val alloc = id()
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null, listOf(LocalApprovedStockLineV1(alloc, skuIds[idx], wh, qty(eachUnit, idx.toLong()), money(idx.toLong() * 1_000L), false))))))))
                committed(ep.execute(creds, LocalStockRelationalCommandsV2.opening(op(), LocalGoodsReceiptRequest(id(), basis, Revision(0), listOf(LocalStockItemVersion(skuIds[idx], null)), listOf(LocalGoodsReceiptLine(id(), alloc, id(), skuIds[idx], wh, qty(eachUnit, idx.toLong()), null, null, null, LocalReceiptDisposition.RELEASED, money(idx.toLong() * 1_000L))), "$label.open.$idx"))))
            }
        }
        return FPagesSetup(eachUnit, wh, skuIds, productIds, priceRuleIds, taxIds)
    }

    suspend fun commitFPagesS0ToS1(master: MasterNode, fx: FPagesSetup, label: String) {
        val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
        val signed00 = master.publishSignedSku(
            LocalPublishedSkuV1(
                company, id(), fx.skuIds[0], fx.productIds[0], Revision(1), Revision(0),
                LocalNamesV1("same", "same"), "LAN-P-00", listOf("622000000000"), fx.eachUnit, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(LocalPriceV1(fx.priceRuleIds[0], Revision(1), "COUNTER", 0, qty(fx.eachUnit, 1), effectiveFrom = effectiveFrom, unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE, tax = TaxSnapshot(fx.taxIds[0], Revision(1), "VAT14", PercentageRate.parse("14")))),
                unitDefinitions = listOf(CatalogUnit(fx.eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0)),
            ),
        )
        val deactivated04 = master.publishSignedSku(
            LocalPublishedSkuV1(
                company, id(), fx.skuIds[4], fx.productIds[4], Revision(2), Revision(1),
                LocalNamesV1("مشترك", "مشترك"), "LAN-P-04", listOf("622000000004"), fx.eachUnit, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, false, false, false, emptyList(),
                listOf(LocalPriceV1(fx.priceRuleIds[4], Revision(1), "COUNTER", 0, qty(fx.eachUnit, 1), effectiveFrom = effectiveFrom, unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE, tax = TaxSnapshot(fx.taxIds[4], Revision(1), "VAT14", PercentageRate.parse("14")))),
                unitDefinitions = listOf(CatalogUnit(fx.eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0)),
            ),
        )
        master.withOwnerClient { ep, creds ->
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signed00)))))
            val basis00 = id(); val alloc00 = id()
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(basis00, LocalBasisKindV1.OPENING, null, effectiveFrom, null, listOf(LocalApprovedStockLineV1(alloc00, fx.skuIds[0], fx.warehouseId, qty(fx.eachUnit, 10), money(10_000), false))))))))
            committed(ep.execute(creds, LocalStockRelationalCommandsV2.opening(op(), LocalGoodsReceiptRequest(id(), basis00, Revision(0), listOf(LocalStockItemVersion(fx.skuIds[0], null)), listOf(LocalGoodsReceiptLine(id(), alloc00, id(), fx.skuIds[0], fx.warehouseId, qty(fx.eachUnit, 10), null, null, null, LocalReceiptDisposition.RELEASED, money(10_000))), "$label.insert00"))))

            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(deactivated04)))))
            val q04 = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuIds[4]))).payload)
            val countId = id()
            committed(ep.execute(creds, LocalStockRelationalCommandsV2.captureCount(op(), LocalCountCaptureRequest(countId, q04.rows.single().position, checkNotNull(q04.itemStorageRevision), "$label.remove04.cap"))))
            committed(ep.execute(creds, LocalStockRelationalCommandsV2.postCount(op(), LocalCountPostRequest(countId, Revision(1), qty(fx.eachUnit, 0), "$label.remove04.post"))))
        }
    }

    suspend fun commitFPagesS1ToS2(master: MasterNode, fx: FPagesSetup, label: String): JournalSequence {
        return master.withOwnerClient { ep, creds ->
            val supplierId = id()
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Pages Supplier", "مورد الصفحات"), true))))))
            val basis02 = id(); val alloc02 = id()
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(basis02, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, effectiveFrom, null, listOf(LocalApprovedStockLineV1(alloc02, fx.skuIds[2], fx.warehouseId, qty(fx.eachUnit, 5), money(5_000), false))))))))
            val q02 = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuIds[2]))).payload)
            committed(ep.execute(creds, LocalStockRelationalCommandsV2.receive(op(), LocalGoodsReceiptRequest(id(), basis02, Revision(0), listOf(LocalStockItemVersion(fx.skuIds[2], q02.itemStorageRevision)), listOf(LocalGoodsReceiptLine(id(), alloc02, id(), fx.skuIds[2], fx.warehouseId, qty(fx.eachUnit, 5), null, null, null, LocalReceiptDisposition.RELEASED, money(5_000))), "$label.add5to02")))).sequence
        }
    }

    suspend fun currentMasterSequence(master: MasterNode, skuId: DomainId): JournalSequence =
        master.withOwnerClient { ep, creds ->
            val changes = ep as LocalMasterChangesClient
            assertIs<LocalMasterChangesReplyV1.Snapshot>(
                changes.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalStockCommands.quantities(skuId)),
            ).cursor.sequence
        }

    class ClientBundle(
        val appScope: CoroutineScope,
        val rpc: LocalOriginalRpcClientOwner,
        val journals: DesktopPairedDeviceClientCredentials,
        val lanBusiness: LocalRpcRemoteDirectoryClient,
        val gateway: LocalEndpointBranchGateway,
        val connectionFlow: MutableStateFlow<LocalRemoteBusinessClientConnection?>,
        val faultGate: Batch10TcpFaultGate,
        val scope: BranchScope,
        val deviceId: DomainId,
        val localAddress: String,
        val tcpPort: Int,
        val root: Path,
        val caseId: String,
    ) {
        suspend fun rebindGateway(directory: LocalRpcRemoteDirectoryClient) {
            val connection = localPairedClientConnection(
                directory,
                directory.connectionId,
                LocalClientDeviceIdentity(scope, deviceId),
                LocalBranchDisplayLabels(scope, "Synthetic $caseId Company", "Synthetic $caseId Branch"),
                profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                acquirePhysicalBinding = { checkNotNull(journals.remotePhysicalBinding(rpc, directory)) },
            ) {
                directory.isCurrent() && journals.isCurrent()
            } as LocalRemoteBusinessClientConnection
            connectionFlow.value = connection
        }

        suspend fun close() {
            withContext(NonCancellable) {
                runCatching { gateway.retryCleanup() }
                runCatching { rpc.close() }
                runCatching { journals.close() }
                appScope.cancel()
            }
        }
    }

    suspend fun openClientBundle(
        caseId: String,
        role: String,
        phase: String,
        root: Path,
        exchange: LanFixtureExchange,
    ): ClientBundle {
        exchange.putText("$role.pid.$phase", ProcessHandle.current().pid().toString())
        val masterSdk = LocalMasterSdkOriginal.decode(exchange.await("master.sdk"))
        val scopeParts = exchange.awaitText("master.scope").split("/")
        val scope = BranchScope(DomainId(scopeParts[0]), DomainId(scopeParts[1]), DomainId(scopeParts[2]))
        val rawPlatform = LanLinuxClientTargetPlatform(root)
        val platform = LanPaymentPhysicalNativeSupport.platform(rawPlatform, root)
        val lan = frozenActivePrivateLan()

        val target: DesktopClientTargetHandle
        val originalPairingActionId: DomainId
        val targetDeviceId: DomainId
        val journalAction: LocalPairedDeviceCredentialJournalAction
        if (phase == "initial") {
            target = DesktopClientTargetHandle(
                DesktopDevicePairingTarget.prepareNew(platform, scope, setOf("POS_CLIENT")),
            )
            val sdk = target.acquireSdkIdentity(masterSdk.appId, "Frozen $caseId $role")
            exchange.put("$role.sdk", sdk.copyWireBytes())
            val challenge = LocalDevicePairingChallenge.decode(exchange.await("$role.challenge"))
            exchange.put("$role.possession", target.respond(challenge).copyWireBytes())
            val transfer = LocalDevicePairingMasterTransfer.decode(exchange.await("$role.master-transfer"))
            val approved = target.importApprovedMaster(transfer)
            originalPairingActionId = approved.originalPairingActionId
            targetDeviceId = approved.targetDeviceId
            exchange.putText("$role.pairing-action-id", originalPairingActionId.value)
            exchange.putText("$role.device-id", targetDeviceId.value)
            exchange.putText("$role.imported", targetDeviceId.value)
            journalAction = LocalPairedDeviceCredentialJournalAction.ENROLL
        } else {
            val rawTarget = DesktopDevicePairingTarget.openExisting(platform)
            originalPairingActionId = DomainId(exchange.awaitText("$role.pairing-action-id"))
            val expectedDeviceId = DomainId(exchange.awaitText("$role.device-id"))
            val recovered = rawTarget.recoverApprovedMaster(originalPairingActionId)
            assertEquals(expectedDeviceId, recovered.targetDeviceId, "$role restart must retain exact targetDeviceId")
            targetDeviceId = recovered.targetDeviceId
            target = DesktopClientTargetHandle(rawTarget)
            journalAction = LocalPairedDeviceCredentialJournalAction.REOPEN
        }

        val tcpPort = exchange.awaitText("master.port").toInt()
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val faultGate = Batch10TcpFaultGate()
        val rootOwner = Any()
        val custody = target.acquireCredentialJournalCustody(rootOwner, originalPairingActionId, journalAction)
        val journals = assertIs<DesktopPairedDeviceClientCredentialsResult.Opened>(
            DesktopPairedDeviceClientCredentials.acquireForActorIntents(
                rootOwner,
                custody,
                LanProcessJournalSupport.storage(root),
                actorIntentAction = journalAction,
            ),
        ).credentials
        val rpc = LocalOriginalRpcClientOwner.retainRecoverableExisting(
            applicationScope = appScope,
            target = target,
            originalPairingActionId = originalPairingActionId,
            lan = lan,
            platform = { Batch10LoopbackTcpRpcPlatform.create(rawPlatform.identityStore(), clientFaultGate = faultGate) },
            requireNetwork = {},
        )
        rpc.acquire()
        connectWithRetry(rpc, RpcEndpoint(lan.localAddress, tcpPort))
        val directory = rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
        val intents = checkNotNull(journals.actorIntentSource(rpc))
        val connection = localPairedClientConnection(
            directory,
            directory.connectionId,
            LocalClientDeviceIdentity(scope, targetDeviceId),
            LocalBranchDisplayLabels(scope, "Synthetic $caseId Company", "Synthetic $caseId Branch"),
            profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
            acquirePhysicalBinding = { checkNotNull(journals.remotePhysicalBinding(rpc, directory)) },
        ) {
            directory.isCurrent() && journals.isCurrent()
        } as LocalRemoteBusinessClientConnection
        val connectionFlow = MutableStateFlow<LocalRemoteBusinessClientConnection?>(connection)
        val gateway = LocalEndpointBranchGateway.remoteBusiness(
            connectionFlow,
            journals.credentials,
            intents,
            null,
        )
        return ClientBundle(appScope, rpc, journals, directory, gateway, connectionFlow, faultGate, scope, targetDeviceId, lan.localAddress, tcpPort, root, caseId)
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

    suspend fun signInUi(
        gateway: LocalEndpointBranchGateway,
        login: String,
        password: String,
        explicitDeviceMove: Boolean = false,
    ): BranchUiSession {
        val pw = password.toCharArray()
        val r = gateway.signIn(login, pw, explicitDeviceMove)
        pw.fill('\u0000')
        return assertIs<SignInResult.Authenticated<BranchUiSession>>(r, "UI sign-in failed for $login: $r").session
    }

    fun skuPageRequest(after: DomainId? = null, limit: Int = 3): ReadRequest =
        ReadRequest(
            LocalConfigurationProfile.QUERY,
            LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, after = after, limit = limit)),
        )

    data class PinnedSkuPages(
        val items: List<LocalConfigurationListItemV1>,
        val cut: LocalMasterChangeCursorV1,
        val pageSizes: List<Int>,
        val pageBytes: List<Int>,
    )

    suspend fun readAllSkuPagesPinned(
        lanBusiness: LocalRpcRemoteDirectoryClient,
        creds: LocalGatewayCredentials,
        limit: Int = 3,
    ): PinnedSkuPages {
        val items = mutableListOf<LocalConfigurationListItemV1>()
        val pageSizes = mutableListOf<Int>()
        val pageBytes = mutableListOf<Int>()
        var after: DomainId? = null
        var pinnedCut: LocalMasterChangeCursorV1? = null
        while (true) {
            val reply = lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuPageRequest(after, limit), pinnedCut)
            val snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(reply, "Expected pinned SKU snapshot but got $reply")
            assertTrue(snap.data.payload.size <= LOCAL_MASTER_CHANGES_BATCH_MAX_PROJECTION_BYTES_V1)
            if (pinnedCut != null) {
                assertEquals(pinnedCut.branchRevision, snap.cursor.branchRevision)
                assertEquals(pinnedCut.sequence, snap.cursor.sequence)
                assertEquals(pinnedCut.journalHash, snap.cursor.journalHash)
            } else {
                pinnedCut = snap.cursor
            }
            val page = LocalConfigurationCodec.decodePage(snap.data.payload)
            assertTrue(page.items.size <= limit)
            items += page.items
            pageSizes += page.items.size
            pageBytes += snap.data.payload.size
            after = page.nextAfter ?: break
        }
        return PinnedSkuPages(items, checkNotNull(pinnedCut), pageSizes, pageBytes)
    }

    suspend fun readOnHandQuantitiesPinned(
        lanBusiness: LocalRpcRemoteDirectoryClient,
        creds: LocalGatewayCredentials,
        skuIds: List<DomainId>,
    ): Pair<Map<DomainId, Long>, LocalMasterChangeCursorV1> {
        val batch = assertIs<LocalMasterChangesBatchReplyV1.Snapshot>(
            lanBusiness.snapshotBatch(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuIds.map { LocalStockCommands.quantities(it) }),
        )
        val cut = batch.snapshots.first().cursor
        val map = linkedMapOf<DomainId, Long>()
        skuIds.forEachIndexed { idx, skuId ->
            val snap = batch.snapshots[idx]
            assertEquals(cut.branchRevision, snap.cursor.branchRevision)
            assertEquals(cut.sequence, snap.cursor.sequence)
            assertEquals(cut.journalHash, snap.cursor.journalHash)
            val page = LocalStockQueries.decodeQuantities(snap.data.payload)
            map[skuId] = page.rows.sumOf { it.onHand.scaled }
        }
        return map to cut
    }

    data class StagedSaleFinalize(
        val orderId: DomainId,
        val collectionId: DomainId,
        val saleId: DomainId,
        val finalizeOpId: OperationId,
    )

    suspend fun stageRetailCashSale(
        session: BranchUiSession,
        skuQuantities: List<Pair<DomainId, String>>,
        expectedCashMinor: Long,
        saleIdOverride: DomainId? = null,
    ): StagedSaleFinalize {
        suspend fun stagePhysical(request: LocalRetailPhysicalRequest): OperationId {
            val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(session.retailPhysical.prepare(request)).value
            return assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(prepared)).value.operationId
        }
        val checkout = assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
        val form = checkout.forms.single { it.action == LocalAction.ORDER_CREATE }
        val orderId = DomainId.random()
        val catRev = (form.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer).value
        val lines = skuQuantities.map { (skuId, qtyText) ->
            val ref = checkout.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuId }.reference
            LocalInputLine(
                DomainId.random(),
                listOf(
                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(ref)),
                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(qtyText)),
                ),
            )
        }
        val createOp = OperationId.random()
        assertIs<LocalStageResult.Staged>(
            session.workflows.stage(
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
            ),
        )
        val createRec = assertIs<LocalOperationResult.Recorded>(session.workflows.submit(createOp))
        assertEquals(LocalRecordedDecision.APPLIED, createRec.decision)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(createOp))

        val beginOp = stagePhysical(LocalRetailPhysicalRequest.BeginCollection(orderId))
        assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(beginOp))
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(beginOp))

        val orderDetail = assertIs<LocalReadResult.Available>(
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId))),
        ).page
        val collectionId = orderDetail.records.single { it.reference.kind == LocalRecordKind.COLLECTION }.reference.id

        val payOp = stagePhysical(LocalRetailPhysicalRequest.Payment(collectionId))
        val lifetime = LocalRetailPhysicalLifetime()
        try {
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(session.retailPhysical.start(payOp, lifetime)).value
            val recOp = instruction.display.recordingOperationId
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                instruction.capture(
                    LocalRetailObservation.CashReceived(
                        LocalRetailEvidence(DomainId.random(), UtcInstant(Clock.System.now())),
                        Money(Currency.EGP, expectedCashMinor),
                        Money(Currency.EGP, 0L),
                    ),
                ),
            )
            withTimeout(90_000L) {
                while (true) {
                    val prog = session.retailPhysical.recover(recOp)
                    if (prog is LocalRetailPhysicalReply.Progress && prog.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                    delay(100)
                }
            }
            val applyOp = stagePhysical(LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL))
            val applied = assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(applyOp)).value
            assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, applied.state)
            assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(payOp))
            assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(applyOp))
        } finally {
            lifetime.deny()
        }

        val collectionPage = assertIs<LocalReadResult.Available>(
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT, reference = LocalRecordReference(LocalRecordKind.COLLECTION, collectionId))),
        ).page
        val finalizeForm = collectionPage.forms.single { it.action == LocalAction.SALE_FINALIZE }
        fun initialScalar(field: LocalField): LocalScalarValue =
            checkNotNull(finalizeForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue)
        val saleId = saleIdOverride ?: (initialScalar(LocalField.SALE_ID) as LocalScalarValue.Identifier).value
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
                        LocalScalarInput(LocalField.SALE_ID, LocalScalarValue.Identifier(saleId)),
                        LocalScalarInput(LocalField.STOCK_ISSUE_ID, initialScalar(LocalField.STOCK_ISSUE_ID)),
                    ),
                ),
            ),
        )
        return StagedSaleFinalize(orderId, collectionId, saleId, finOp)
    }

    data class CapturedExternalPending(
        val orderId: DomainId,
        val collectionId: DomainId,
        val startOpId: OperationId,
        val recordingOpId: OperationId,
    )

    /**
     * Exercises the genuine production `LocalRetailPhysicalGateway` flow up to capturing a
     * synthetic `ExternalAttested` payment observation (`SQL_ORIGINAL_PENDING`) WITHOUT applying
     * or finalizing it, leaving real durable physical evidence pending on Client & Master.
     */
    suspend fun captureExternalAttestedPending(
        session: BranchUiSession,
        skuQuantities: List<Pair<DomainId, String>>,
        externalTenderId: DomainId,
        expectedMinor: Long,
        terminal: String,
        reference: String,
    ): CapturedExternalPending {
        suspend fun stagePhysical(request: LocalRetailPhysicalRequest): OperationId {
            val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(session.retailPhysical.prepare(request)).value
            return assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(prepared)).value.operationId
        }
        val checkout = assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
        val form = checkout.forms.single { it.action == LocalAction.ORDER_CREATE }
        val orderId = DomainId.random()
        val catRev = (form.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer).value
        val lines = skuQuantities.map { (skuId, qtyText) ->
            val ref = checkout.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuId }.reference
            LocalInputLine(
                DomainId.random(),
                listOf(
                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(ref)),
                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(qtyText)),
                ),
            )
        }
        val createOp = OperationId.random()
        assertIs<LocalStageResult.Staged>(
            session.workflows.stage(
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
            ),
        )
        val createRec = assertIs<LocalOperationResult.Recorded>(session.workflows.submit(createOp))
        assertEquals(LocalRecordedDecision.APPLIED, createRec.decision)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(createOp))

        val beginOp = stagePhysical(LocalRetailPhysicalRequest.BeginCollection(orderId))
        assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(beginOp))
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(beginOp))

        val orderDetail = assertIs<LocalReadResult.Available>(
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId))),
        ).page
        val collectionId = orderDetail.records.single { it.reference.kind == LocalRecordKind.COLLECTION }.reference.id

        val startOp = stagePhysical(
            LocalRetailPhysicalRequest.Payment(
                collectionId,
                amount = Money(Currency.EGP, expectedMinor),
                externalTenderId = externalTenderId,
                expectedTenderRevision = Revision(0),
            ),
        )
        val lifetime = LocalRetailPhysicalLifetime()
        val recOp = try {
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(session.retailPhysical.start(startOp, lifetime)).value
            assertEquals(Money(Currency.EGP, expectedMinor), instruction.display.amount)
            val recordingOpId = instruction.display.recordingOperationId
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                instruction.capture(
                    LocalRetailObservation.ExternalAttested(
                        LocalRetailEvidence(DomainId.random(), UtcInstant(Clock.System.now())),
                        terminal,
                        reference,
                    ),
                ),
            )
            withTimeout(90_000L) {
                while (true) {
                    val prog = session.retailPhysical.recover(recordingOpId)
                    if (prog is LocalRetailPhysicalReply.Progress && prog.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                    delay(100)
                }
            }
            // Acknowledge the already-recorded instruction-start op so the actor's single-slot
            // non-physical staging journal can concurrently hold an unresolved staged original,
            // while recordingOpId remains durably unapplied at SQL_ORIGINAL_PENDING.
            assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(startOp))
            recordingOpId
        } finally {
            lifetime.deny()
        }
        return CapturedExternalPending(orderId, collectionId, startOp, recOp)
    }

    internal suspend fun loadPersistedReadViews(
        bundle: ClientBundle,
        actorId: DomainId,
    ): StoredClientReadViewBatchV1? {
        val source = checkNotNull(bundle.journals.actorIntentSource(bundle.rpc)) {
            "Expected active actorIntentSource"
        }
        val journal = checkNotNull(source.current(LocalClientIdentity(bundle.scope, actorId, bundle.deviceId))) {
            "Expected already-open actor intent journal for $actorId"
        }
        val store = checkNotNull(journal.readViews) { "Expected ProtectedClientReadViews on desktop actor journal" }
        return assertIs<JournalRead.Value<StoredClientReadViewBatchV1?>>(store.load()).value
    }

    fun pageContainsQuantity(page: LocalWorkflowPage, expected: String): Boolean =
        page.records.any { rec ->
            rec.values.any { v ->
                v.value.english.trim() == expected ||
                    v.value.english.contains("On hand: $expected") ||
                    v.value.english.startsWith("$expected ")
            }
        }
}

internal class Batch10TcpFaultGate {
    val blockAllOutbound = AtomicBoolean(false)
    val dropNextOutbound = AtomicBoolean(false)
    private val dropConnectionIndex = AtomicInteger(-1)
    private val outboundHold = AtomicReference<Triple<Int, CompletableDeferred<Unit>, CompletableDeferred<Unit>>?>(null)
    @Volatile var latestAcceptedConnectionIndex: Int = -1
    val lastInboundConnectionIndex = AtomicInteger(-1)

    fun dropNextOutboundOnConnection(connectionIndex: Int) {
        dropConnectionIndex.set(connectionIndex)
    }

    fun armHoldNextOutbound(connectionIndex: Int = -1): Pair<CompletableDeferred<Unit>, CompletableDeferred<Unit>> {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        outboundHold.set(Triple(connectionIndex, entered, release))
        return entered to release
    }

    suspend fun awaitOutboundHoldIfArmed(connectionIndex: Int) {
        val current = outboundHold.get() ?: return
        if (current.first >= 0 && current.first != connectionIndex) return
        if (!outboundHold.compareAndSet(current, null)) return
        current.second.complete(Unit)
        current.third.await()
    }

    fun shouldDropOutbound(connectionIndex: Int): Boolean {
        if (blockAllOutbound.get()) return true
        val target = dropConnectionIndex.get()
        if (target >= 0 && target == connectionIndex && dropConnectionIndex.compareAndSet(target, -1)) return true
        return dropNextOutbound.compareAndSet(true, false)
    }

    fun disarm() {
        blockAllOutbound.set(false)
        dropNextOutbound.set(false)
        dropConnectionIndex.set(-1)
        outboundHold.getAndSet(null)?.let { (_, entered, release) ->
            entered.complete(Unit)
            release.complete(Unit)
        }
    }
}

private class Batch10LoopbackTcpTransportFactory(
    private val clientFaultGate: Batch10TcpFaultGate?,
    private val serverFaultGate: Batch10TcpFaultGate?,
) : TransportFactory {
    override val descriptor: TransportDescriptor =
        TransportDescriptor(TransportKind.LAN, setOf(TransportCapability.DATA))

    override fun build(context: TransportContext): TransportPair =
        TransportPair(data = Batch10LoopbackTcpTransport(clientFaultGate, serverFaultGate), discovery = null)
}

private class Batch10LoopbackTcpTransport(
    private val clientFaultGate: Batch10TcpFaultGate?,
    private val serverFaultGate: Batch10TcpFaultGate?,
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
        val srv = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        server = srv
        _tcpPort.value = srv.localPort
        acceptThread = Thread({
            while (!closed.get() && !srv.isClosed) {
                val sock = try { srv.accept() } catch (_: IOException) { break }
                sock.tcpNoDelay = true
                val idx = acceptedCount.getAndIncrement()
                serverFaultGate?.latestAcceptedConnectionIndex = idx
                if (!incoming.trySend(Batch10TcpRawConnection(sock, serverFaultGate, idx)).isSuccess) {
                    runCatching { sock.close() }
                }
            }
        }, "pos-b10-tcp-accept-${srv.localPort}").apply {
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
        Batch10TcpRawConnection(sock, clientFaultGate, -1)
    }

    override fun incomingConnections(): Flow<RawConnection> = incoming.receiveAsFlow()

    override suspend fun close() {
        if (closed.compareAndSet(false, true)) {
            stop()
            incoming.close()
        }
    }

    private class Batch10TcpRawConnection(
        private val socket: Socket,
        private val faultGate: Batch10TcpFaultGate?,
        private val connectionIndex: Int,
    ) : RawConnection {
        private val _state = MutableStateFlow(ConnectionState.Connected)
        private val writeLock = Any()
        private val finished = AtomicBoolean(false)

        override val state: StateFlow<ConnectionState> = _state.asStateFlow()

        override suspend fun write(bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
            if (finished.get()) throw IllegalStateException("Test TCP socket is closed")
            faultGate?.awaitOutboundHoldIfArmed(connectionIndex)
            if (faultGate?.shouldDropOutbound(connectionIndex) == true) {
                close()
                throw IOException("Injected Batch10 TCP outbound drop on conn=$connectionIndex")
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
                    if (connectionIndex >= 0) faultGate?.lastInboundConnectionIndex?.set(connectionIndex)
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

internal object Batch10LoopbackTcpRpcPlatform {
    @Suppress("UNCHECKED_CAST")
    fun create(
        store: JvmSecureIdentityStore,
        clientFaultGate: Batch10TcpFaultGate? = null,
        serverFaultGate: Batch10TcpFaultGate? = null,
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
                transports { register(Batch10LoopbackTcpTransportFactory(clientFaultGate, serverFaultGate)) }
                networkProvisioning { jvm() }
            }
        }
        return constructor.newInstance(factory) as RpcPlatform
    }
}
