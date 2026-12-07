package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.rpc.RpcEndpoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import kotlin.test.*
import kotlin.time.Clock

/**
 * Self-authored three-process, real-TCP production-binding verification for frozen cases
 * `LAN-D01`, `LAN-D05`, and `LAN-R01` with fixture `F-BASE` + `F-RETAIL` from
 * `qa/pos/designs/lan-master-client-v1/{cases,fixtures}.json` (under #223 / #59).
 * Frozen design files are untouched.
 *
 * Architecture:
 * - Three independent OS JVM processes per test (Master JVM + Child JVM `client1` + Child JVM `client2`,
 *   asserting three distinct OS PIDs), three separate protected storage roots, and three separate
 *   native/SDK key owners communicating over real OS loopback TCP sockets (`127.0.0.1`) beneath
 *   official P2pKit `RpcHost`/`RpcClient` (authenticated-v2 identity, Noise encryption, framing, RPC).
 * - Uses genuine `DesktopOriginalRpcHostOwner`, `LocalOriginalRpcClientOwner`,
 *   `DesktopPairedDeviceClientCredentials` (`ENROLL` + `REOPEN`), `LocalEndpointBranchGateway`,
 *   `DesktopLocalBranchRuntime`, and `AndroidSelfOwnedMasterService` over real Room/SQLite.
 *
 * Boundary disclosure: runs on Linux (`LanLinuxOriginalOs` / `LanLinuxClientTargetPlatform`) using
 * loopback OS TCP sockets under `ControllableLoopbackTcpRpcPlatform` (with real TCP fault injection
 * for client partition in `LAN-R01`, without requiring Linux network namespaces). Multi-interface /
 * namespace TCP (`POS_DISPOSABLE_TCP_NAMESPACE`) and Windows/macOS/Android/iOS target-device
 * qualification remain separately tracked under #223, #63, and #61.
 */
class FrozenLanD01D05R01ThreeProcessNativeSupportingTest {
    private class MasterNode(private val root: Path) {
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

        fun cashierAccount(
            actor: DomainId,
            login: String,
            devices: Set<DomainId>,
            maxSessions: Int = 2,
        ): LocalAccountProvisioning {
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
            val definition = installing.prepareOriginalDefinition(
                ownerAccount(coordinates.firstActorId, setOf(coordinates.deviceId)),
                Revision(1),
            ).definition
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
            val registry = LocalBranchCommerceRegistry(
                NativeCompanyPublicationSignatureVerifier(publications.trust),
                UnavailableSalesReturnPolicy,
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

        suspend fun signInLocalUi(): BranchUiSession =
            assertIs<SignInResult.Authenticated<BranchUiSession>>(
                checkNotNull(runtime).branchGateway.signIn(MASTER_LOGIN, MASTER_PASSWORD.toCharArray(), false),
            ).session

        suspend fun close() {
            runCatching { runtime?.close() }
            runtime = null
            runCatching { opened?.quiesceAndClose() }
            opened = null
        }
    }

    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun money(minor: Long) = Money(Currency.EGP, minor)
    private fun qty(unit: DomainId, count: Long) = Quantity(unit, count, 0)

    private fun committed(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private suspend fun <T> retryOnBusyAuthority(
        label: String,
        call: suspend () -> LocalCompanyAuthorityResult<T>,
    ): T = withTimeout(10_000L) {
        while (true) {
            when (val res = call()) {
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

    private suspend fun publishSku(
        publications: LocalCompanyBusinessPublications,
        company: CompanyScope,
        skuId: DomainId,
        unit: DomainId,
        code: String,
        price: String,
        inclusion: TaxInclusion,
        taxRatePercent: String,
        effectiveFrom: UtcInstant,
    ): LocalSignedSkuV1 {
        val publication = LocalPublishedSkuV1(
            company, id(), skuId, id(), Revision(1), Revision(0),
            LocalNamesV1("Frozen $code", "صنف $code"), code, emptyList(), unit, 0,
            LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
            listOf(
                LocalPriceV1(
                    id(), Revision(1), null, 0, qty(unit, 1), effectiveFrom = effectiveFrom,
                    unitPrice = UnitPrice.parse(Currency.EGP, price), inclusion = inclusion,
                    tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC_VAT_14", PercentageRate.parse(taxRatePercent)),
                ),
            ),
            unitDefinitions = listOf(CatalogUnit(unit, Code.exact("EA"), UnitDimension.COUNT, 0)),
        )
        val proposal = CompanyBusinessPublicationProposal(
            company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
            publication.publicationId, skuId, LocalConfigurationCodec.canonicalPublication(publication),
        )
        val prepared = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
            publications.prepare(proposal),
        ).value
        val reviewed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
            publications.review(prepared.originalActionId),
        ).value
        return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
            publications.approve(reviewed, HEAD_LOGIN, HEAD_PASSWORD.toCharArray()),
        ).value.readNativeCompanySku()
    }

    private fun launchClientProcess(caseId: String, role: String, root: Path): Process {
        val javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val classpath = System.getProperty("java.class.path")
        val logFile = root.resolve("$role.log").toFile()
        return ProcessBuilder(
            javaBin,
            "-Xmx512m",
            "-D${LanGenuinePaymentSupport.ENABLE_PROPERTY}=true",
            "-cp",
            classpath,
            FrozenLanD01D05R01ClientProcess::class.java.name,
            caseId,
            role,
            root.toString(),
        )
            .redirectErrorStream(true)
            .redirectOutput(logFile)
            .start()
    }

    private suspend fun setupThreeProcessCluster(
        caseId: String,
        label: String,
        root: Path,
        exchange: LanFixtureExchange,
        master: MasterNode,
        appScope: CoroutineScope,
    ): ClusterContext {
        activeLogRoot = root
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

        val procC1 = launchClientProcess(caseId, "client1", root)
        val procC2 = launchClientProcess(caseId, "client2", root)

        val masterPid = ProcessHandle.current().pid()
        val c1Pid = exchange.awaitText("client1.pid").toLong()
        val c2Pid = exchange.awaitText("client2.pid").toLong()
        assertEquals(
            3,
            setOf(masterPid, c1Pid, c2Pid).size,
            "$caseId requires three distinct OS processes: master=$masterPid, c1=$c1Pid, c2=$c2Pid",
        )

        val admittedDevices = linkedSetOf(master.coordinates.deviceId)
        for (role in listOf("client1", "client2")) {
            val sdk = LocalDevicePairingSdkIdentityV2.decode(exchange.await("$role.sdk"))
            val pairingAction = retryOnBusyAuthority("$role prepareSdkBoundDevicePairing") {
                masterClient.prepareSdkBoundDevicePairing(DomainId.random(), sdk)
            }
            exchange.put("$role.challenge", pairingAction.challenge.copyWireBytes())
            val possession = LocalDevicePairingPossession.decode(exchange.await("$role.possession"))
            val proved = retryOnBusyAuthority("$role proveDevicePairingTarget") {
                masterClient.proveDevicePairingTarget(pairingAction, possession)
            }
            val approval = retryOnBusyAuthority("$role approveDevicePairing") {
                masterClient.approveDevicePairing(proved, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("$role admitOriginalDevice") { masterClient.admitOriginalDevice(approval) }
            exchange.put("$role.master-transfer", LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes())
            assertEquals(sdk.target.admission.deviceId, DomainId(exchange.awaitText("$role.imported")))
            admittedDevices += sdk.target.admission.deviceId
        }

        val actorM = master.coordinates.firstActorId
        val actorA = id()
        val actorB = id()
        for ((role, login, actor) in listOf(
            Triple("client1", "cashier.a", actorA),
            Triple("client2", "cashier.b", actorB),
        )) {
            val req = DomainId.random()
            val def = master.cashierAccount(actor, login, admittedDevices.toSet(), maxSessions = 2)
            val prep = retryOnBusyAuthority("$role prepareEmployeeEnrollment") {
                masterClient.prepareEmployeeEnrollment(req, def, true)
            }
            val approved = retryOnBusyAuthority("$role approveEmployeeEnrollment") {
                masterClient.approveEmployeeEnrollment(prep, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("$role provisionAccount") {
                approved.provisionAccount(req, def, CASHIER_PASSWORD.toCharArray())
            }
        }

        val lan = frozenActivePrivateLan()
        val host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
            master.factory.owner, appScope, masterClient, lan, false,
        ) {
            ControllableLoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(master.profile))
        }
        host.acquire()
        host.start()
        val tcpPort = host.endpoint().port
        assertTrue(tcpPort > 0)
        exchange.putText("master.port", tcpPort.toString())

        return ClusterContext(procC1, procC2, host, actorM, actorA, actorB, tcpPort)
    }

    private data class ClusterContext(
        val procC1: Process,
        val procC2: Process,
        val host: DesktopOriginalRpcHostOwner,
        val actorM: DomainId,
        val actorA: DomainId,
        val actorB: DomainId,
        val tcpPort: Int,
    )

    private var activeLogRoot: Path? = null

    private suspend fun awaitKeyCheckingProcesses(
        exchange: LanFixtureExchange,
        key: String,
        procC1: Process,
        procC2: Process,
    ): ByteArray = withTimeout(240_000L) {
        while (true) {
            exchange.read(key)?.let { return@withTimeout it }
            listOf("client1" to procC1, "client2" to procC2).forEach { (name, proc) ->
                if (!proc.isAlive) {
                    val logFile = activeLogRoot?.resolve("$name.log")
                    val tail = if (logFile != null && Files.isRegularFile(logFile)) Files.readString(logFile).takeLast(3000) else "(no log)"
                    error("$name exited early (${proc.exitValue()}) while waiting for '$key':\n$tail")
                }
            }
            delay(50)
        }
        error("unreachable")
    }

    private suspend fun finishClusterProcesses(
        root: Path,
        procC1: Process?,
        procC2: Process?,
        onFailure: () -> Unit,
    ) {
        for ((name, proc) in listOf("client1" to procC1, "client2" to procC2)) {
            if (proc == null) continue
            assertTrue(proc.waitFor(90, TimeUnit.SECONDS), "$name did not exit cleanly")
            if (proc.exitValue() != 0) {
                onFailure()
                val logPath = root.resolve("$name.log")
                val log = if (Files.exists(logPath)) Files.readString(logPath) else "<no log>"
                fail("$name exited with ${proc.exitValue()}:\n$log")
            }
        }
    }

    /**
     * Frozen case `LAN-D01` (`F-BASE` + `F-RETAIL`, 3 independent OS processes M/C1/C2):
     * - Seeds `SKU-A` with exactly 1 released sellable unit (cost 4,000, price 100.00 + 14% VAT = 11,400)
     *   and `SKU-U` with 2 quarantined (unavailable) units (0 released).
     * - C1 and C2 stage independent 1-unit orders for `SKU-A` and race `BeginCollection` over real TCP
     *   from a synchronized barrier.
     * - Asserts exactly one wins reservation and the other gets authoritative stock shortage (no collection
     *   or payment prompt), verifies winner's reservation stays protected against another attempt by loser
     *   before finalization, then winner completes payment (11,400 cash) & `SALE_FINALIZE`.
     * - Verifies exact durable ledgers & cold Master reopen: gross 11,400 (net 10,000 + tax 1,400),
     *   `SKU-A` stock 0 / carrying value 0 / issue cost 4,000, winner drawer 111,400, loser drawer 100,000.
     * - Also verifies unavailable-only stock (`SKU-U` quarantined only): both C1 and C2 refused,
     *   0 sales and 0 ledger changes.
     */
    @Test
    fun frozenLanD01LastSellableUnitCompetitionAndUnavailableStock(): Unit = runBlocking {
        withTimeout(300_000L) {
            val root = Files.createTempDirectory(
                Path.of(System.getProperty("user.home")),
                "pos-frozen-lan-d01-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
            )
            LanProcessNativeSupport.privateDirectory(root.resolve("master"))
            LanProcessNativeSupport.privateDirectory(root.resolve("client1"))
            LanProcessNativeSupport.privateDirectory(root.resolve("client2"))
            val exchange = LanFixtureExchange(root.resolve("exchange"), 180_000L)
            val master = MasterNode(root.resolve("master"))
            val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            var cluster: ClusterContext? = null
            var masterUi: BranchUiSession? = null
            var keepLogs = false
            try {
                val c = setupThreeProcessCluster("LAN-D01", "LAN D01", root, exchange, master, appScope)
                cluster = c

                val effectiveFrom = UtcInstant.parseCanonical("2026-08-01T00:00:00Z")
                val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
                val unit = id()
                val skuA = id()
                val skuU = id()
                val warehouse = id()
                val drawerM = id(); val drawerA = id(); val drawerB = id()
                val cashM = id(); val cashA = id(); val cashB = id()

                master.withOwnerClient { ep, creds ->
                    committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "frozen.d01.init")))
                    suspend fun configure(request: LocalConfigurationRequestV1) =
                        committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

                    val signedSkuA = publishSku(
                        master.publications, company, skuA, unit,
                        "SKU-A", "100.00", TaxInclusion.EXCLUSIVE, "14", effectiveFrom,
                    )
                    val signedSkuU = publishSku(
                        master.publications, company, skuU, unit,
                        "SKU-U", "100.00", TaxInclusion.EXCLUSIVE, "14", effectiveFrom,
                    )
                    configure(LocalConfigurationRequestV1.InstallCompanySku(signedSkuA))
                    configure(LocalConfigurationRequestV1.InstallCompanySku(signedSkuU))
                    configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Main Warehouse", "المخزن الرئيسي"), true)))
                    configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouse, true)))

                    val basis = id()
                    val allowA = id()
                    val allowU = id()
                    configure(
                        LocalConfigurationRequestV1.ApproveReceiving(
                            LocalReceivingApprovalV1(
                                basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                                listOf(
                                    LocalApprovedStockLineV1(allowA, skuA, warehouse, qty(unit, 1), money(4_000), false),
                                    LocalApprovedStockLineV1(allowU, skuU, warehouse, qty(unit, 2), money(8_000), false),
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
                                    listOf(LocalStockItemVersion(skuA, null), LocalStockItemVersion(skuU, null)),
                                    listOf(
                                        LocalGoodsReceiptLine(id(), allowA, id(), skuA, warehouse, qty(unit, 1), null, null, null, LocalReceiptDisposition.RELEASED, money(4_000)),
                                        LocalGoodsReceiptLine(id(), allowU, id(), skuU, warehouse, qty(unit, 2), null, null, null, LocalReceiptDisposition.QUARANTINE, money(8_000)),
                                    ),
                                    "frozen.d01.opening",
                                ),
                            ),
                        ),
                    )
                    for (cashCmd in listOf(
                        LocalCashRequestV1.ConfigureDrawer(drawerM, "Drawer D-M", Currency.EGP),
                        LocalCashRequestV1.ConfigureDrawer(drawerA, "Drawer D-A", Currency.EGP),
                        LocalCashRequestV1.ConfigureDrawer(drawerB, "Drawer D-B", Currency.EGP),
                        LocalCashRequestV1.ConfigureCustodian(c.actorM),
                        LocalCashRequestV1.ConfigureCustodian(c.actorA),
                        LocalCashRequestV1.ConfigureCustodian(c.actorB),
                    )) {
                        committed(ep.execute(creds, LocalSalesCommands.cash(op(), cashCmd)))
                    }
                }

                val plan = FrozenLanD01D05R01Plan(
                    caseId = "LAN-D01",
                    skuA = skuA.value,
                    skuB = skuU.value,
                    unitId = unit.value,
                    warehouseId = warehouse.value,
                    drawerA = drawerA.value,
                    drawerB = drawerB.value,
                    cashA = cashA.value,
                    cashB = cashB.value,
                    actorA = c.actorA.value,
                    actorB = c.actorB.value,
                )
                exchange.putText("fixtures.plan", Json.encodeToString(FrozenLanD01D05R01Plan.serializer(), plan))

                val mSession = master.signInLocalUi().also { masterUi = it }
                frozenOpenCashDrawerViaUi(mSession, drawerM, cashM)

                awaitKeyCheckingProcesses(exchange, "client1.d01-staged", c.procC1, c.procC2)
                awaitKeyCheckingProcesses(exchange, "client2.d01-staged", c.procC1, c.procC2)

                // Release synchronized race barrier for both C1 and C2 to attempt BeginCollection simultaneously!
                exchange.putText("d01.race-go", "go")

                val c1Outcome = awaitKeyCheckingProcesses(exchange, "client1.d01-race-result", c.procC1, c.procC2).decodeToString()
                val c2Outcome = awaitKeyCheckingProcesses(exchange, "client2.d01-race-result", c.procC1, c.procC2).decodeToString()
                assertTrue(
                    setOf(c1Outcome, c2Outcome) == setOf("WON", "LOST"),
                    "Exactly one client must win the single-unit race and the other must lose: c1=$c1Outcome, c2=$c2Outcome",
                )
                val winnerRole = if (c1Outcome == "WON") "client1" else "client2"
                val loserRole = if (c1Outcome == "WON") "client2" else "client1"

                // While winner still holds unfinalized reservation, tell loser to retry a fresh order against SKU-A.
                exchange.putText("d01.loser-reprobe", loserRole)
                assertEquals(
                    "PROTECTED_REFUSED",
                    awaitKeyCheckingProcesses(exchange, "$loserRole.d01-reprobe-result", c.procC1, c.procC2).decodeToString(),
                )

                // Now let winner finalize payment (11,400 cash) & SALE_FINALIZE.
                exchange.putText("d01.winner-finalize", winnerRole)
                val saleOutcome = Json.decodeFromString(
                    FrozenLanB01SaleOutcome.serializer(),
                    awaitKeyCheckingProcesses(exchange, "$winnerRole.d01-finalized", c.procC1, c.procC2).decodeToString(),
                )

                // Now exercise unavailable-only stock (SKU-U has 2 QUARANTINED units, 0 RELEASED): both must fail!
                exchange.putText("d01.unavailable-go", "go")
                assertEquals(
                    "UNAVAILABLE_REFUSED",
                    awaitKeyCheckingProcesses(exchange, "client1.d01-unavailable-result", c.procC1, c.procC2).decodeToString(),
                )
                assertEquals(
                    "UNAVAILABLE_REFUSED",
                    awaitKeyCheckingProcesses(exchange, "client2.d01-unavailable-result", c.procC1, c.procC2).decodeToString(),
                )

                exchange.putText("clients.release", "done")
                finishClusterProcesses(root, c.procC1, c.procC2) { keepLogs = true }

                masterUi?.logout()
                masterUi = null
                c.host.close()

                suspend fun verifyD01Ledgers(phase: String) {
                    master.withOwnerClient { ep, creds ->
                        suspend fun readData(req: ReadRequest): StoredBytes =
                            assertIs<ReadReply.Data>(ep.read(creds, req), req.query.toString()).payload

                        val paidSale = assertIs<LocalCollectionReadResultV1.PaidSale>(
                            LocalCollectionReadCodec.decode(
                                readData(LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(DomainId(saleOutcome.saleId)))),
                            ),
                        ).value
                        assertEquals(money(11_400), paidSale.payable, "$phase: payable must be 11,400")
                        assertEquals(10_000L, paidSale.components.filter { it.kind == "ITEM_NET" }.sumOf { it.amount.minor }, "$phase: net must be 10,000")
                        assertEquals(1_400L, paidSale.components.filter { it.kind == "ITEM_TAX" }.sumOf { it.amount.minor }, "$phase: tax must be 1,400")

                        val stockA = LocalStockQueries.decodeQuantities(readData(LocalStockCommands.quantities(skuA)))
                        val rowA = stockA.rows.single { it.position.warehouseId == warehouse }
                        assertEquals(0L, rowA.onHand.scaled, "$phase: SKU-A onHand must be 0")
                        assertEquals(0L, rowA.reserved.scaled, "$phase: SKU-A reserved must be 0")
                        assertEquals(0L, rowA.available.scaled, "$phase: SKU-A available must be 0")

                        val costA = LocalStockQueries.decodeCosts(readData(LocalStockCommands.costs(skuA)))
                        assertEquals(0L, costA.rows.sumOf { it.carryingValue.minor }, "$phase: SKU-A carrying value must be 0 (4,000 issued)")

                        val stockU = LocalStockQueries.decodeQuantities(readData(LocalStockCommands.quantities(skuU)))
                        val rowU = stockU.rows.single { it.position.warehouseId == warehouse }
                        assertEquals(2L, rowU.onHand.scaled, "$phase: SKU-U quarantined stock must remain 2")
                        assertEquals(0L, rowU.reserved.scaled, "$phase: SKU-U reserved must remain 0")

                        val dmSession = assertIs<LocalCashReadResultV1.Session>(
                            LocalCashReadCodec.decode(readData(LocalCashReadCodec.request(LocalCashQueryV1.Session(cashM)))),
                        ).session
                        assertEquals(money(100_000), dmSession.expectedCash, "$phase: D-M must stay 100,000")
                    }
                    val expectedCashA = if (winnerRole == "client1") money(111_400) else money(100_000)
                    val expectedCashB = if (winnerRole == "client2") money(111_400) else money(100_000)
                    master.withActorClient("cashier.a", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                        val raw = assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashA)))).payload
                        assertEquals(expectedCashA, assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(raw)).session.expectedCash, "$phase: D-A mismatch")
                    }
                    master.withActorClient("cashier.b", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                        val raw = assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashB)))).payload
                        assertEquals(expectedCashB, assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(raw)).session.expectedCash, "$phase: D-B mismatch")
                    }
                }

                verifyD01Ledgers("pre-reopen")
                master.reopenCold()
                verifyD01Ledgers("post-reopen")
            } catch (t: Throwable) {
                keepLogs = true
                throw t
            } finally {
                runCatching { masterUi?.close() }
                runCatching { cluster?.host?.close() }
                listOf(cluster?.procC1, cluster?.procC2).forEach { proc ->
                    runCatching {
                        if (proc != null && proc.isAlive) {
                            proc.destroyForcibly()
                            proc.waitFor(5, TimeUnit.SECONDS)
                        }
                    }
                }
                runCatching { master.close() }
                appScope.cancel()
                if (!keepLogs) root.toFile().deleteRecursively()
            }
        }
    }

    /**
     * Frozen case `LAN-D05` (`F-BASE` + `F-RETAIL`, 3 independent OS processes M/C1/C2):
     * - C1 commits an original `CreateOrder` (`orderOpId`, 1x `SKU-A`, `catalogRevision`) over real TCP.
     * - Exercises all 5 semantic-conflict & recovery variants over real TCP against Master:
     *   1. Changed quantity (`1 -> 2`) under same `orderOpId` -> `MutationReply.Conflict`, 0 extra effects.
     *   2. Changed expected catalog revision (`rev -> rev.next()`) -> `MutationReply.Conflict`, 0 extra effects.
     *   3. Changed item/amount (`SKU-B` instead of `SKU-A`) -> `MutationReply.Conflict`, 0 extra effects.
     *   4. Changed actor (`C2` actor-B submits exact same `orderOpId` with same or changed body) ->
     *      refused (`Conflict` / denied) with zero disclosure of actor-A's result and 0 extra effects.
     *   5. Transport-only change (C1 disconnects TCP, opens a fresh TCP connection & authenticates
     *      freshly as actor-A, resends exact same `orderOpId` + identical semantic body AND calls
     *      `lookup`) -> returns original committed result (`replayed=true`, identical `sequence`,
     *      `result`, and `originalActorId`) with 0 business re-execution.
     * - Cold-reopens Master and verifies the original order, unchanged stock, and exact sequence survive.
     */
    @Test
    fun frozenLanD05SameOperationChangedSemanticsConflictsAndTransportRecovery(): Unit = runBlocking {
        withTimeout(300_000L) {
            val root = Files.createTempDirectory(
                Path.of(System.getProperty("user.home")),
                "pos-frozen-lan-d05-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
            )
            LanProcessNativeSupport.privateDirectory(root.resolve("master"))
            LanProcessNativeSupport.privateDirectory(root.resolve("client1"))
            LanProcessNativeSupport.privateDirectory(root.resolve("client2"))
            val exchange = LanFixtureExchange(root.resolve("exchange"), 180_000L)
            val master = MasterNode(root.resolve("master"))
            val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            var cluster: ClusterContext? = null
            var keepLogs = false
            try {
                val c = setupThreeProcessCluster("LAN-D05", "LAN D05", root, exchange, master, appScope)
                cluster = c

                val effectiveFrom = UtcInstant.parseCanonical("2026-08-01T00:00:00Z")
                val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
                val unit = id()
                val skuA = id(); val skuB = id(); val warehouse = id()
                val drawerM = id(); val drawerA = id(); val drawerB = id()
                val cashM = id(); val cashA = id(); val cashB = id()

                master.withOwnerClient { ep, creds ->
                    committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "frozen.d05.init")))
                    suspend fun configure(request: LocalConfigurationRequestV1) =
                        committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

                    val signedSkuA = publishSku(master.publications, company, skuA, unit, "SKU-A", "100.00", TaxInclusion.EXCLUSIVE, "14", effectiveFrom)
                    val signedSkuB = publishSku(master.publications, company, skuB, unit, "SKU-B", "114.00", TaxInclusion.INCLUSIVE, "14", effectiveFrom)
                    configure(LocalConfigurationRequestV1.InstallCompanySku(signedSkuA))
                    configure(LocalConfigurationRequestV1.InstallCompanySku(signedSkuB))
                    configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Main Warehouse", "المخزن الرئيسي"), true)))
                    configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouse, true)))

                    val basis = id(); val allowA = id(); val allowB = id()
                    configure(
                        LocalConfigurationRequestV1.ApproveReceiving(
                            LocalReceivingApprovalV1(
                                basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                                listOf(
                                    LocalApprovedStockLineV1(allowA, skuA, warehouse, qty(unit, 12), money(48_000), false),
                                    LocalApprovedStockLineV1(allowB, skuB, warehouse, qty(unit, 10), money(60_000), false),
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
                                        LocalGoodsReceiptLine(id(), allowA, id(), skuA, warehouse, qty(unit, 12), null, null, null, LocalReceiptDisposition.RELEASED, money(48_000)),
                                        LocalGoodsReceiptLine(id(), allowB, id(), skuB, warehouse, qty(unit, 10), null, null, null, LocalReceiptDisposition.RELEASED, money(60_000)),
                                    ),
                                    "frozen.d05.opening",
                                ),
                            ),
                        ),
                    )
                    for (cashCmd in listOf(
                        LocalCashRequestV1.ConfigureDrawer(drawerM, "Drawer D-M", Currency.EGP),
                        LocalCashRequestV1.ConfigureDrawer(drawerA, "Drawer D-A", Currency.EGP),
                        LocalCashRequestV1.ConfigureDrawer(drawerB, "Drawer D-B", Currency.EGP),
                        LocalCashRequestV1.ConfigureCustodian(c.actorM),
                        LocalCashRequestV1.ConfigureCustodian(c.actorA),
                        LocalCashRequestV1.ConfigureCustodian(c.actorB),
                    )) {
                        committed(ep.execute(creds, LocalSalesCommands.cash(op(), cashCmd)))
                    }
                }

                val plan = FrozenLanD01D05R01Plan(
                    caseId = "LAN-D05",
                    skuA = skuA.value,
                    skuB = skuB.value,
                    unitId = unit.value,
                    warehouseId = warehouse.value,
                    drawerA = drawerA.value,
                    drawerB = drawerB.value,
                    cashA = cashA.value,
                    cashB = cashB.value,
                    actorA = c.actorA.value,
                    actorB = c.actorB.value,
                )
                exchange.putText("fixtures.plan", Json.encodeToString(FrozenLanD01D05R01Plan.serializer(), plan))

                val d05Outcome = Json.decodeFromString(
                    FrozenLanD05Outcome.serializer(),
                    awaitKeyCheckingProcesses(exchange, "client1.d05-completed", c.procC1, c.procC2).decodeToString(),
                )
                assertEquals(
                    "ACTOR_MISMATCH_REFUSED",
                    awaitKeyCheckingProcesses(exchange, "client2.d05-completed", c.procC1, c.procC2).decodeToString(),
                )

                exchange.putText("clients.release", "done")
                finishClusterProcesses(root, c.procC1, c.procC2) { keepLogs = true }
                c.host.close()

                suspend fun verifyD05State(phase: String) {
                    master.withActorClient("cashier.a", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                        val orderView = LocalOrderReadCodecV2.decode(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(DomainId(d05Outcome.orderId))))).payload,
                        )
                        val single = orderView.orders.single()
                        assertEquals(DomainId(d05Outcome.orderId), single.order.orderId, "$phase: orderId mismatch")
                        assertEquals(1, single.order.lines.size, "$phase: original order must keep 1 line")
                        assertEquals(Money(Currency.EGP, 11_400), single.order.lines.single().payable, "$phase: original line payable must remain 1x SKU-A (100.00 EGP + 14% exclusive VAT = 114.00 EGP)")
                        assertEquals(1L, single.order.lines.single().quantity.scaled, "$phase: original quantity must remain 1")
                        assertEquals(Revision(0), single.order.revision, "$phase: original order revision must stay 0")
                    }
                    master.withOwnerClient { ep, creds ->
                        val stockA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload)
                        val stockB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuB))).payload)
                        assertEquals(12L, stockA.rows.single { it.position.warehouseId == warehouse }.onHand.scaled, "$phase: SKU-A must stay 12")
                        assertEquals(10L, stockB.rows.single { it.position.warehouseId == warehouse }.onHand.scaled, "$phase: SKU-B must stay 10")
                    }
                }

                verifyD05State("pre-reopen")
                master.reopenCold()
                verifyD05State("post-reopen")
            } catch (t: Throwable) {
                keepLogs = true
                throw t
            } finally {
                runCatching { cluster?.host?.close() }
                listOf(cluster?.procC1, cluster?.procC2).forEach { proc ->
                    runCatching {
                        if (proc != null && proc.isAlive) {
                            proc.destroyForcibly()
                            proc.waitFor(5, TimeUnit.SECONDS)
                        }
                    }
                }
                runCatching { master.close() }
                appScope.cancel()
                if (!keepLogs) root.toFile().deleteRecursively()
            }
        }
    }

    /**
     * Frozen case `LAN-R01` (`F-BASE` + `F-RETAIL`, 3 independent OS processes M/C1/C2):
     * - M, C1, and C2 all connect over real TCP and observe initial F-RETAIL stock (`SKU-A=12`, `SKU-B=10`).
     * - C1 stages an original `ORDER_CREATE` intent in its encrypted client journal, then ONLY C1 is
     *   partitioned from M via real TCP fault injection (`TcpFaultGate.blockAllOutbound = true`).
     * - While partitioned, C1 fails honestly on both command submit (`LocalOperationResult.Unresolved`)
     *   and live reads (`LocalReadResult.Unavailable`) without local authoritative finalization, while
     *   retaining its staged original intent.
     * - Meanwhile M and C2 stay 100% healthy and unblocked: C2 executes a full F-RETAIL cash sale
     *   (`SKU-A=11`, `SKU-B=9`, `payable=22,800`, C2 drawer `122,800`), and M approves + receives
     *   `+3` released units of `SKU-A` (`SKU-A=14`, `SKU-B=9`).
     * - Partition on C1 is lifted: C1 reconnects over real TCP with fresh authentication, recovers &
     *   completes its exact same original pending `operationId` (no cloning), and automatically
     *   converges via live `readUpdates` (zero manual Refresh) to `SKU-A=14`, `SKU-B=9` while preserving
     *   `OWN_ONLY` privacy on C2's sale.
     */
    @Test
    fun frozenLanR01OnePartitionedClientCannotBlockOtherOrFinalizeOffline(): Unit = runBlocking {
        withTimeout(300_000L) {
            val root = Files.createTempDirectory(
                Path.of(System.getProperty("user.home")),
                "pos-frozen-lan-r01-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
            )
            LanProcessNativeSupport.privateDirectory(root.resolve("master"))
            LanProcessNativeSupport.privateDirectory(root.resolve("client1"))
            LanProcessNativeSupport.privateDirectory(root.resolve("client2"))
            val exchange = LanFixtureExchange(root.resolve("exchange"), 180_000L)
            val master = MasterNode(root.resolve("master"))
            val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            var cluster: ClusterContext? = null
            var masterUi: BranchUiSession? = null
            var keepLogs = false
            try {
                val c = setupThreeProcessCluster("LAN-R01", "LAN R01", root, exchange, master, appScope)
                cluster = c

                val effectiveFrom = UtcInstant.parseCanonical("2026-08-01T00:00:00Z")
                val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
                val unit = id()
                val skuA = id(); val skuB = id(); val warehouse = id()
                val drawerM = id(); val drawerA = id(); val drawerB = id()
                val cashM = id(); val cashA = id(); val cashB = id()

                master.withOwnerClient { ep, creds ->
                    committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "frozen.r01.init")))
                    suspend fun configure(request: LocalConfigurationRequestV1) =
                        committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

                    val signedSkuA = publishSku(master.publications, company, skuA, unit, "SKU-A", "100.00", TaxInclusion.EXCLUSIVE, "14", effectiveFrom)
                    val signedSkuB = publishSku(master.publications, company, skuB, unit, "SKU-B", "114.00", TaxInclusion.INCLUSIVE, "14", effectiveFrom)
                    configure(LocalConfigurationRequestV1.InstallCompanySku(signedSkuA))
                    configure(LocalConfigurationRequestV1.InstallCompanySku(signedSkuB))
                    configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Main Warehouse", "المخزن الرئيسي"), true)))
                    configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouse, true)))

                    val basis = id(); val allowA = id(); val allowB = id()
                    configure(
                        LocalConfigurationRequestV1.ApproveReceiving(
                            LocalReceivingApprovalV1(
                                basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                                listOf(
                                    LocalApprovedStockLineV1(allowA, skuA, warehouse, qty(unit, 12), money(48_000), false),
                                    LocalApprovedStockLineV1(allowB, skuB, warehouse, qty(unit, 10), money(60_000), false),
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
                                        LocalGoodsReceiptLine(id(), allowA, id(), skuA, warehouse, qty(unit, 12), null, null, null, LocalReceiptDisposition.RELEASED, money(48_000)),
                                        LocalGoodsReceiptLine(id(), allowB, id(), skuB, warehouse, qty(unit, 10), null, null, null, LocalReceiptDisposition.RELEASED, money(60_000)),
                                    ),
                                    "frozen.r01.opening",
                                ),
                            ),
                        ),
                    )
                    for (cashCmd in listOf(
                        LocalCashRequestV1.ConfigureDrawer(drawerM, "Drawer D-M", Currency.EGP),
                        LocalCashRequestV1.ConfigureDrawer(drawerA, "Drawer D-A", Currency.EGP),
                        LocalCashRequestV1.ConfigureDrawer(drawerB, "Drawer D-B", Currency.EGP),
                        LocalCashRequestV1.ConfigureCustodian(c.actorM),
                        LocalCashRequestV1.ConfigureCustodian(c.actorA),
                        LocalCashRequestV1.ConfigureCustodian(c.actorB),
                    )) {
                        committed(ep.execute(creds, LocalSalesCommands.cash(op(), cashCmd)))
                    }
                }

                val plan = FrozenLanD01D05R01Plan(
                    caseId = "LAN-R01",
                    skuA = skuA.value,
                    skuB = skuB.value,
                    unitId = unit.value,
                    warehouseId = warehouse.value,
                    drawerA = drawerA.value,
                    drawerB = drawerB.value,
                    cashA = cashA.value,
                    cashB = cashB.value,
                    actorA = c.actorA.value,
                    actorB = c.actorB.value,
                )
                exchange.putText("fixtures.plan", Json.encodeToString(FrozenLanD01D05R01Plan.serializer(), plan))

                val mSession = master.signInLocalUi().also { masterUi = it }
                frozenOpenCashDrawerViaUi(mSession, drawerM, cashM)

                // Wait until C1 has observed pre-partition stock (12/10), staged its order,
                // partitioned itself, and confirmed offline submission & read fail honestly!
                awaitKeyCheckingProcesses(exchange, "client1.r01-partitioned-and-blocked-offline", c.procC1, c.procC2)
                awaitKeyCheckingProcesses(exchange, "client2.r01-ready", c.procC1, c.procC2)

                // While C1 is partitioned: C2 executes the full F-RETAIL cash sale (A: 12->11, B: 10->9).
                exchange.putText("r01.c2-execute-sale", "go")
                val c2Sale = Json.decodeFromString(
                    FrozenLanB01SaleOutcome.serializer(),
                    awaitKeyCheckingProcesses(exchange, "client2.r01-sale-done", c.procC1, c.procC2).decodeToString(),
                )

                // Still while C1 is partitioned: M receives +3 units of SKU-A (A: 11->14, B: 9).
                master.withOwnerClient { ep, creds ->
                    val currentItemRev = checkNotNull(
                        LocalStockQueries.decodeQuantities(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload,
                        ).itemStorageRevision,
                    )
                    val supplierId = id()
                    committed(
                        ep.execute(
                            creds,
                            MutationRequest(
                                op(),
                                LocalConfigurationProfile.COMMAND,
                                LocalConfigurationCodec.encode(
                                    LocalConfigurationRequestV1.ConfigureSupplier(
                                        null,
                                        LocalSupplierV1(supplierId, LocalNamesV1("Frozen R01 Supplier", "مورد"), true),
                                    ),
                                ),
                            ),
                        ),
                    )
                    val recBasis = id()
                    val recAllow = id()
                    committed(
                        ep.execute(
                            creds,
                            MutationRequest(
                                op(),
                                LocalConfigurationProfile.COMMAND,
                                LocalConfigurationCodec.encode(
                                    LocalConfigurationRequestV1.ApproveReceiving(
                                        LocalReceivingApprovalV1(
                                            recBasis, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, effectiveFrom, null,
                                            listOf(LocalApprovedStockLineV1(recAllow, skuA, warehouse, qty(unit, 3), money(12_000), false)),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    )
                    committed(
                        ep.execute(
                            creds,
                            LocalStockRelationalCommandsV2.receive(
                                op(),
                                LocalGoodsReceiptRequest(
                                    id(), recBasis, Revision(0),
                                    listOf(LocalStockItemVersion(skuA, currentItemRev)),
                                    listOf(
                                        LocalGoodsReceiptLine(id(), recAllow, id(), skuA, warehouse, qty(unit, 3), null, null, null, LocalReceiptDisposition.RELEASED, money(12_000)),
                                    ),
                                    "frozen.r01.receive3",
                                ),
                            ),
                        ),
                    )
                }

                // Signal C1 to heal its partition, reconnect cleanly with fresh authority, recover its
                // staged original operationId, and converge to exact A=14 / B=9 (plus observe live update).
                assertEquals(
                    "14",
                    awaitKeyCheckingProcesses(exchange, "client2.r01-converged", c.procC1, c.procC2).decodeToString(),
                )
                exchange.putText("r01.c1-heal-and-converge", c2Sale.orderId)
                assertEquals(
                    "CONVERGED_14_9_RECOVERED",
                    awaitKeyCheckingProcesses(exchange, "client1.r01-healed", c.procC1, c.procC2).decodeToString(),
                )

                exchange.putText("clients.release", "done")
                finishClusterProcesses(root, c.procC1, c.procC2) { keepLogs = true }

                masterUi?.logout()
                masterUi = null
                c.host.close()

                suspend fun verifyR01Ledgers(phase: String) {
                    master.withOwnerClient { ep, creds ->
                        suspend fun readData(req: ReadRequest): StoredBytes =
                            assertIs<ReadReply.Data>(ep.read(creds, req), req.query.toString()).payload

                        val paidSale = assertIs<LocalCollectionReadResultV1.PaidSale>(
                            LocalCollectionReadCodec.decode(
                                readData(LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(DomainId(c2Sale.saleId)))),
                            ),
                        ).value
                        assertEquals(money(22_800), paidSale.payable, "$phase: C2 sale payable must be 22,800")

                        val stockA = LocalStockQueries.decodeQuantities(readData(LocalStockCommands.quantities(skuA)))
                        val stockB = LocalStockQueries.decodeQuantities(readData(LocalStockCommands.quantities(skuB)))
                        assertEquals(14L, stockA.rows.single { it.position.warehouseId == warehouse }.onHand.scaled, "$phase: SKU-A must be 14 (12-1+3)")
                        assertEquals(9L, stockB.rows.single { it.position.warehouseId == warehouse }.onHand.scaled, "$phase: SKU-B must be 9 (10-1)")

                        val dmSession = assertIs<LocalCashReadResultV1.Session>(
                            LocalCashReadCodec.decode(readData(LocalCashReadCodec.request(LocalCashQueryV1.Session(cashM)))),
                        ).session
                        assertEquals(money(100_000), dmSession.expectedCash, "$phase: D-M must stay 100,000")
                    }
                    master.withActorClient("cashier.a", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                        val raw = assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashA)))).payload
                        assertEquals(money(100_000), assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(raw)).session.expectedCash, "$phase: D-A must stay 100,000")
                    }
                    master.withActorClient("cashier.b", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                        val raw = assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashB)))).payload
                        assertEquals(money(122_800), assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(raw)).session.expectedCash, "$phase: D-B must be 122,800")
                    }
                }

                verifyR01Ledgers("pre-reopen")
                master.reopenCold()
                verifyR01Ledgers("post-reopen")
            } catch (t: Throwable) {
                keepLogs = true
                throw t
            } finally {
                runCatching { masterUi?.close() }
                runCatching { cluster?.host?.close() }
                listOf(cluster?.procC1, cluster?.procC2).forEach { proc ->
                    runCatching {
                        if (proc != null && proc.isAlive) {
                            proc.destroyForcibly()
                            proc.waitFor(5, TimeUnit.SECONDS)
                        }
                    }
                }
                runCatching { master.close() }
                appScope.cancel()
                if (!keepLogs) root.toFile().deleteRecursively()
            }
        }
    }

    private companion object {
        const val HEAD_LOGIN = "head.one"
        const val MASTER_LOGIN = "owner.one"
        const val INSTALLER_PASSWORD = "synthetic-installer-pass-2026"
        const val HEAD_PASSWORD = "synthetic-head-pass-2026"
        const val MASTER_PASSWORD = "synthetic-master-pass-2026"
        const val CASHIER_PASSWORD = "synthetic-cashier-pass-2026"

        val CASHIER_ACTIONS = setOf(
            SecurityAction.CATALOG_READ,
            SecurityAction.INVENTORY_QUANTITY_READ,
            SecurityAction.CASH_READ,
            SecurityAction.CASH_OPEN,
            SecurityAction.CASH_MOVE,
            SecurityAction.ORDER_CREATE,
            SecurityAction.ORDER_READ,
            SecurityAction.ORDER_EDIT,
            SecurityAction.COLLECTION_BEGIN,
            SecurityAction.COLLECTION_ATTEST,
            SecurityAction.COLLECTION_FINALIZE,
            SecurityAction.COLLECTION_FINALIZE_ZERO,
            SecurityAction.OPERATION_RESULT_RECOVERY,
        )

        val MASTER_ADMIN_ACTIONS = setOf(
            SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
            SecurityAction.DEVICE_ADMINISTRATION,
            SecurityAction.CATALOG_ACTIVATE,
            SecurityAction.WAREHOUSE_CONFIGURE,
            SecurityAction.OPENING_INVENTORY_APPROVE,
            SecurityAction.PURCHASING_APPROVE,
            SecurityAction.SUPPLIER_ADMINISTRATION,
            SecurityAction.INVENTORY_ADJUST,
            SecurityAction.CASH_CONFIGURE,
        )

        val MASTER_ACTIONS = CASHIER_ACTIONS + MASTER_ADMIN_ACTIONS + setOf(
            SecurityAction.INVENTORY_COST_READ,
            SecurityAction.CASH_CLOSE,
            SecurityAction.RETURN_RECEIPT_LOOKUP,
        )
    }
}

@Serializable
internal data class FrozenLanD01D05R01Plan(
    val caseId: String,
    val skuA: String,
    val skuB: String,
    val unitId: String,
    val warehouseId: String,
    val drawerA: String,
    val drawerB: String,
    val cashA: String,
    val cashB: String,
    val actorA: String,
    val actorB: String,
)

@Serializable
internal data class FrozenLanD05Outcome(
    val orderId: String,
    val operationId: String,
    val sequence: Long,
)

/**
 * Independent OS child JVM process for `LAN-D01`, `LAN-D05`, and `LAN-R01` client roles.
 */
internal object FrozenLanD01D05R01ClientProcess {
    private const val CASHIER_PASSWORD = "synthetic-cashier-pass-2026"

    private class ClientBundle(
        val rpc: LocalOriginalRpcClientOwner,
        val journals: DesktopPairedDeviceClientCredentials,
        val gateway: LocalEndpointBranchGateway,
        val faultGate: TcpFaultGate,
        val directory: LocalRpcRemoteDirectoryClient,
    ) {
        suspend fun closeAll() {
            runCatching { gateway.closeAndAwait() }
            runCatching { journals.close() }
            runCatching { rpc.close() }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @JvmStatic
    fun main(args: Array<String>): Unit = runBlocking {
        require(args.size == 3) { "Expected <caseId> <role> <rootDir>" }
        val caseId = args[0]
        val role = args[1]
        val root = Path.of(args[2])
        require(role == "client1" || role == "client2")
        val clientRoot = root.resolve(role)
        val exchange = LanFixtureExchange(root.resolve("exchange"), 240_000L)
        exchange.putText("$role.pid", ProcessHandle.current().pid().toString())

        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var initialTarget: DesktopClientTargetHandle? = null
        var bundle: ClientBundle? = null
        try {
            withTimeout(240_000L) {
                val masterSdk = LocalMasterSdkOriginal.decode(exchange.await("master.sdk"))
                val scopeParts = exchange.awaitText("master.scope").split("/")
                val scope = BranchScope(DomainId(scopeParts[0]), DomainId(scopeParts[1]), DomainId(scopeParts[2]))
                val rawPlatform = LanLinuxClientTargetPlatform(clientRoot)
                val platform = LanPaymentPhysicalNativeSupport.platform(rawPlatform, clientRoot)
                val target = DesktopClientTargetHandle(
                    DesktopDevicePairingTarget.prepareNew(platform, scope, setOf("POS_CLIENT")),
                ).also { initialTarget = it }
                val sdk = target.acquireSdkIdentity(masterSdk.appId, "Frozen $caseId $role")
                exchange.put("$role.sdk", sdk.copyWireBytes())
                val challenge = LocalDevicePairingChallenge.decode(exchange.await("$role.challenge"))
                exchange.put("$role.possession", target.respond(challenge).copyWireBytes())
                val transfer = LocalDevicePairingMasterTransfer.decode(exchange.await("$role.master-transfer"))
                val approved = target.importApprovedMaster(transfer)
                exchange.putText("$role.imported", approved.targetDeviceId.value)

                val tcpPort = exchange.awaitText("master.port").toInt()
                val plan = Json.decodeFromString(FrozenLanD01D05R01Plan.serializer(), exchange.awaitText("fixtures.plan"))
                val lan = frozenActivePrivateLan()

                val skuA = DomainId(plan.skuA)
                val skuB = DomainId(plan.skuB)
                val unitId = DomainId(plan.unitId)
                val drawerA = DomainId(plan.drawerA)
                val drawerB = DomainId(plan.drawerB)
                val cashA = DomainId(plan.cashA)
                val cashB = DomainId(plan.cashB)
                val actorA = DomainId(plan.actorA)
                val actorB = DomainId(plan.actorB)

                suspend fun openClientBundle(
                    port: Int,
                    firstOpen: Boolean,
                    existingTarget: DesktopClientTargetHandle?,
                    actorIntentAction: LocalPairedDeviceCredentialJournalAction =
                        if (firstOpen) LocalPairedDeviceCredentialJournalAction.ENROLL
                        else LocalPairedDeviceCredentialJournalAction.REOPEN,
                ): ClientBundle {
                    val useTarget = existingTarget ?: DesktopClientTargetHandle(
                        DesktopDevicePairingTarget.openExisting(platform),
                    )
                    val rootOwner = Any()
                    val custody = useTarget.acquireCredentialJournalCustody(
                        rootOwner,
                        approved.originalPairingActionId,
                        if (firstOpen) LocalPairedDeviceCredentialJournalAction.ENROLL
                        else LocalPairedDeviceCredentialJournalAction.REOPEN,
                    )
                    val heldJournals = assertIs<DesktopPairedDeviceClientCredentialsResult.Opened>(
                        DesktopPairedDeviceClientCredentials.acquireForActorIntents(
                            rootOwner,
                            custody,
                            LanProcessJournalSupport.storage(clientRoot),
                            actorIntentAction = actorIntentAction,
                        ),
                    ).credentials
                    val faultGate = TcpFaultGate()
                    val heldRpc = LocalOriginalRpcClientOwner.retainRecoverableExisting(
                        applicationScope = appScope,
                        target = useTarget,
                        originalPairingActionId = approved.originalPairingActionId,
                        lan = lan,
                        platform = { ControllableLoopbackTcpRpcPlatform.create(rawPlatform.identityStore(), faultGate) },
                        requireNetwork = {},
                    )
                    heldRpc.acquire()
                    heldRpc.connect(RpcEndpoint(lan.localAddress, port))
                    val directory = heldRpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
                    val intents = checkNotNull(heldJournals.actorIntentSource(heldRpc)) { "$role actor intent source unavailable" }
                    val connection = localPairedClientConnection(
                        directory,
                        directory.connectionId,
                        LocalClientDeviceIdentity(scope, approved.targetDeviceId),
                        LocalBranchDisplayLabels(scope, "Synthetic $caseId Company", "Synthetic $caseId Branch"),
                        profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                        acquirePhysicalBinding = {
                            checkNotNull(heldJournals.remotePhysicalBinding(heldRpc, directory)) {
                                "$role paired remote physical binding unavailable"
                            }
                        },
                    ) {
                        directory.isCurrent() && heldJournals.isCurrent()
                    } as LocalRemoteBusinessClientConnection
                    val heldGateway = LocalEndpointBranchGateway.remoteBusiness(
                        MutableStateFlow<LocalRemoteBusinessClientConnection?>(connection),
                        heldJournals.credentials,
                        intents,
                        null,
                    )
                    return ClientBundle(heldRpc, heldJournals, heldGateway, faultGate, directory)
                }

                if (role == "client2") {
                    exchange.await("client1.connected")
                }
                bundle = openClientBundle(tcpPort, firstOpen = true, existingTarget = target).also {
                    initialTarget = null
                }
                if (role == "client1") {
                    exchange.putText("client1.connected", "connected")
                }

                when (caseId) {
                    "LAN-D01" -> {
                        val isC1 = role == "client1"
                        val login = if (isC1) "cashier.a" else "cashier.b"
                        val drawer = if (isC1) drawerA else drawerB
                        val cash = if (isC1) cashA else cashB
                        val myActor = if (isC1) actorA else actorB
                        val ui = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                            checkNotNull(bundle).gateway.signIn(login, CASHIER_PASSWORD.toCharArray(), false),
                        ).session
                        frozenOpenCashDrawerViaUi(ui, drawer, cash)

                        suspend fun stageAndCreateSingleUnitOrder(targetSku: DomainId): Pair<DomainId, OperationId> {
                            val ordersPage = assertIs<LocalReadResult.Available>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT)),
                            ).page
                            val createForm = ordersPage.forms.single { it.action == LocalAction.ORDER_CREATE }
                            val catalogRev = (
                                createForm.fields.filterIsInstance<LocalFormField.Scalar>()
                                    .single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer
                                ).value
                            val skuRef = ordersPage.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == targetSku }.reference
                            val orderId = DomainId.random()
                            val createOp = OperationId.random()
                            assertIs<LocalStageResult.Staged>(
                                ui.workflows.stage(
                                    LocalCommandIntent(
                                        createOp,
                                        LocalAction.ORDER_CREATE,
                                        createForm.version,
                                        null,
                                        listOf(
                                            LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(orderId)),
                                            LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(catalogRev)),
                                            LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.CLOTHING.name)),
                                            LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                                        ),
                                        LocalField.LINES,
                                        listOf(
                                            LocalInputLine(
                                                DomainId.random(),
                                                listOf(
                                                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                                                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                                                ),
                                            ),
                                        ),
                                    ),
                                ),
                            )
                            val created = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(createOp))
                            assertEquals(LocalRecordedDecision.APPLIED, created.decision, created.message.english)
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(createOp))
                            val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(
                                ui.retailPhysical.prepare(LocalRetailPhysicalRequest.BeginCollection(orderId)),
                            ).value
                            val beginOp = assertIs<LocalRetailPhysicalReply.Staged>(ui.retailPhysical.stage(prepared)).value.operationId
                            return orderId to beginOp
                        }

                        val (orderId, beginOp) = stageAndCreateSingleUnitOrder(skuA)
                        exchange.putText("$role.d01-staged", orderId.value)
                        exchange.await("d01.race-go")

                        val beginReply = ui.retailPhysical.continueSql(beginOp)
                        val beginProg = assertIs<LocalRetailPhysicalReply.Progress>(
                            beginReply,
                            "Expected durable Progress (applied or rejected), got: $beginReply",
                        ).value
                        val won = beginProg.state != LocalRetailDurableState.REJECTED
                        if (won) {
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(beginOp))
                            exchange.putText("$role.d01-race-result", "WON")
                        } else {
                            // Authoritative shortage: rejected/refused, no collection created!
                            assertEquals(LocalRetailDurableState.REJECTED, beginProg.state, "Expected REJECTED shortage for loser, got: $beginProg")
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(beginOp))
                            val orderCheck = assertIs<LocalReadResult.Available>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId))),
                            ).page
                            val orderRec = orderCheck.records.single { it.reference.kind == LocalRecordKind.ORDER && it.reference.id == orderId }
                            assertTrue(
                                orderRec.values.none { it.label.english == "Collection ID" && it.value.english.isNotBlank() },
                                "Loser order must NOT have an active Collection ID after authoritative shortage",
                            )
                            exchange.putText("$role.d01-race-result", "LOST")
                        }

                        val loserRole = exchange.awaitText("d01.loser-reprobe")
                        if (role == loserRole) {
                            // Verify winner's active unfinalized reservation is protected against a second attempt!
                            val (_, reprobeBeginOp) = stageAndCreateSingleUnitOrder(skuA)
                            val reprobeProg = assertIs<LocalRetailPhysicalReply.Progress>(
                                ui.retailPhysical.continueSql(reprobeBeginOp),
                                "Winner's unfinalized reservation must return durable REJECTED Progress",
                            ).value
                            assertEquals(
                                LocalRetailDurableState.REJECTED,
                                reprobeProg.state,
                                "Winner's unfinalized reservation must stay protected, got: $reprobeProg",
                            )
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(reprobeBeginOp))
                            exchange.putText("$role.d01-reprobe-result", "PROTECTED_REFUSED")
                        }

                        val winnerRole = exchange.awaitText("d01.winner-finalize")
                        if (role == winnerRole) {
                            val orderDetail = assertIs<LocalReadResult.Available>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId))),
                            ).page
                            val orderRecord = orderDetail.records.single { it.reference.kind == LocalRecordKind.ORDER && it.reference.id == orderId }
                            val collectionId = DomainId(orderRecord.values.single { it.label.english == "Collection ID" }.value.english)
                            val lifetime = LocalRetailPhysicalLifetime()
                            try {
                                val startPrep = assertIs<LocalRetailPhysicalReply.Prepared>(
                                    ui.retailPhysical.prepare(LocalRetailPhysicalRequest.Payment(collectionId)),
                                ).value
                                val startOp = assertIs<LocalRetailPhysicalReply.Staged>(ui.retailPhysical.stage(startPrep)).value.operationId
                                val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(ui.retailPhysical.start(startOp, lifetime)).value
                                assertEquals(Money(Currency.EGP, 11_400), instruction.display.amount)
                                val recordingOp = instruction.display.recordingOperationId
                                assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                                    instruction.capture(
                                        LocalRetailObservation.CashReceived(
                                            LocalRetailEvidence(DomainId.random(), UtcInstant(Clock.System.now())),
                                            Money(Currency.EGP, 11_400),
                                            Money(Currency.EGP, 0),
                                        ),
                                    ),
                                )
                                withTimeout(90_000L) {
                                    while (true) {
                                        val st = ui.retailPhysical.recover(recordingOp)
                                        if (st is LocalRetailPhysicalReply.Progress && st.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                                        delay(100)
                                    }
                                }
                                val applyPrep = assertIs<LocalRetailPhysicalReply.Prepared>(
                                    ui.retailPhysical.prepare(LocalRetailPhysicalRequest.Apply(recordingOp, LocalRetailObservationPhase.ORIGINAL)),
                                ).value
                                val applyOp = assertIs<LocalRetailPhysicalReply.Staged>(ui.retailPhysical.stage(applyPrep)).value.operationId
                                val applied = assertIs<LocalRetailPhysicalReply.Progress>(ui.retailPhysical.continueSql(applyOp))
                                assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, applied.value.state)
                                assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(startOp))
                                assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(applyOp))
                            } finally {
                                lifetime.deny()
                            }
                            val collectionPage = assertIs<LocalReadResult.Available>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.COLLECTION, collectionId))),
                            ).page
                            val finalizeForm = collectionPage.forms.single { it.action == LocalAction.SALE_FINALIZE }
                            fun initialScalar(field: LocalField): LocalScalarValue =
                                checkNotNull(finalizeForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue)
                            val saleId = (initialScalar(LocalField.SALE_ID) as LocalScalarValue.Identifier).value
                            val stockIssueId = (initialScalar(LocalField.STOCK_ISSUE_ID) as LocalScalarValue.Identifier).value
                            val finalizeOp = OperationId.random()
                            assertIs<LocalStageResult.Staged>(
                                ui.workflows.stage(
                                    LocalCommandIntent(
                                        finalizeOp,
                                        LocalAction.SALE_FINALIZE,
                                        finalizeForm.version,
                                        null,
                                        listOf(
                                            LocalScalarInput(LocalField.ORDER_ID, initialScalar(LocalField.ORDER_ID)),
                                            LocalScalarInput(LocalField.COLLECTION_ID, initialScalar(LocalField.COLLECTION_ID)),
                                            LocalScalarInput(LocalField.EXPECTED_COLLECTION_REVISION, initialScalar(LocalField.EXPECTED_COLLECTION_REVISION)),
                                            LocalScalarInput(LocalField.EXPECTED_ORDER_REVISION, initialScalar(LocalField.EXPECTED_ORDER_REVISION)),
                                            LocalScalarInput(LocalField.EXPECTED_RESERVATION_REVISION, initialScalar(LocalField.EXPECTED_RESERVATION_REVISION)),
                                            LocalScalarInput(LocalField.AMOUNT, initialScalar(LocalField.AMOUNT)),
                                            LocalScalarInput(LocalField.SALE_ID, LocalScalarValue.Identifier(saleId)),
                                            LocalScalarInput(LocalField.STOCK_ISSUE_ID, LocalScalarValue.Identifier(stockIssueId)),
                                        ),
                                    ),
                                ),
                            )
                            val finalized = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(finalizeOp))
                            assertEquals(LocalRecordedDecision.APPLIED, finalized.decision, finalized.message.english)
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(finalizeOp))
                            val outcome = FrozenLanB01SaleOutcome(
                                orderId = orderId.value,
                                collectionId = collectionId.value,
                                saleId = saleId.value,
                                finalizeOpId = finalizeOp.value,
                                originActorId = myActor.value,
                            )
                            exchange.putText("$role.d01-finalized", Json.encodeToString(FrozenLanB01SaleOutcome.serializer(), outcome))
                        }

                        // Unavailable-only stock variant (SKU-U has only QUARANTINE stock): both C1 and C2 must be refused!
                        exchange.await("d01.unavailable-go")
                        val (_, unavailBeginOp) = stageAndCreateSingleUnitOrder(skuB)
                        val unavailProg = assertIs<LocalRetailPhysicalReply.Progress>(
                            ui.retailPhysical.continueSql(unavailBeginOp),
                            "Unavailable-only quarantined stock must return durable REJECTED Progress",
                        ).value
                        assertEquals(
                            LocalRetailDurableState.REJECTED,
                            unavailProg.state,
                            "Unavailable-only quarantined stock must refuse BeginCollection, got: $unavailProg",
                        )
                        assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(unavailBeginOp))
                        exchange.putText("$role.d01-unavailable-result", "UNAVAILABLE_REFUSED")

                        exchange.await("clients.release")
                        assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
                    }

                    "LAN-D05" -> {
                        if (role == "client1") {
                            val b1 = checkNotNull(bundle)
                            val conn1 = b1.directory.connectionId
                            val auth1 = assertIs<LocalAuthenticationResult.Authenticated>(
                                b1.directory.signIn(conn1, LocalLoginIdentifier("cashier.a"), CASHIER_PASSWORD.toCharArray(), false),
                            )
                            val creds1 = LocalGatewayCredentials(conn1, auth1.tokens.access)
                            val catPage = LocalConfigurationCodec.decodePage(
                                assertIs<ReadReply.Data>(
                                    b1.directory.read(creds1, ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU)))),
                                ).payload,
                            )
                            val catalogRev = checkNotNull(catPage.catalogRevision)
                            val orderId = DomainId.random()
                            val lineId = DomainId.random()
                            val priceLineId = DomainId.random()
                            val orderOpId = OperationId.random()
                            val originalSelection = LocalOrderSelectionV1(
                                LocalSalesActivity.CLOTHING,
                                LocalSalesChannel.COUNTER,
                                Currency.EGP,
                                catalogRev,
                                listOf(LocalOrderLineV1(lineId, priceLineId, skuA, Quantity(unitId, 1, 0))),
                            )
                            val originalReq = LocalCollectionStockCodecV2.command(
                                orderOpId,
                                LocalCollectionStockRequestV2.CreateOrder(orderId, originalSelection),
                            )
                            val recorded = assertIs<MutationReply.Recorded>(b1.directory.execute(creds1, originalReq))
                            assertTrue(recorded.committed, recorded.code)
                            assertFalse(recorded.replayed)
                            assertEquals(actorA, recorded.originalActorId)

                            // Variant 1: Changed quantity (1 -> 2) under same operationId -> IdentityConflict!
                            val changedQtyReq = LocalCollectionStockCodecV2.command(
                                orderOpId,
                                LocalCollectionStockRequestV2.CreateOrder(
                                    orderId,
                                    originalSelection.copy(lines = listOf(LocalOrderLineV1(lineId, priceLineId, skuA, Quantity(unitId, 2, 0)))),
                                ),
                            )
                            assertIs<MutationReply.IdentityConflict>(
                                b1.directory.execute(creds1, changedQtyReq),
                                "Changed quantity with same operationId must return IdentityConflict",
                            )

                            // Variant 2: Changed expected catalog revision -> IdentityConflict!
                            val changedRevReq = LocalCollectionStockCodecV2.command(
                                orderOpId,
                                LocalCollectionStockRequestV2.CreateOrder(
                                    orderId,
                                    originalSelection.copy(expectedCatalogRevision = catalogRev.next()),
                                ),
                            )
                            assertIs<MutationReply.IdentityConflict>(
                                b1.directory.execute(creds1, changedRevReq),
                                "Changed expected revision with same operationId must return IdentityConflict",
                            )

                            // Variant 3: Changed SKU/amount (SKU-B instead of SKU-A) -> IdentityConflict!
                            val changedSkuReq = LocalCollectionStockCodecV2.command(
                                orderOpId,
                                LocalCollectionStockRequestV2.CreateOrder(
                                    orderId,
                                    originalSelection.copy(lines = listOf(LocalOrderLineV1(lineId, priceLineId, skuB, Quantity(unitId, 1, 0)))),
                                ),
                            )
                            assertIs<MutationReply.IdentityConflict>(
                                b1.directory.execute(creds1, changedSkuReq),
                                "Changed SKU/amount with same operationId must return IdentityConflict",
                            )

                            // Publish exact original operationId & payload details for C2 (actor-B) mismatch check.
                            exchange.putText(
                                "d05.original-op",
                                "${orderOpId.value}|${orderId.value}|${lineId.value}|${priceLineId.value}|${catalogRev.value}",
                            )
                            exchange.await("client2.d05-actor-mismatch-checked")

                            assertEquals(LocalSignOutResult.Revoked, b1.directory.logout(creds1))
                            auth1.tokens.destroy()
                            b1.closeAll()
                            bundle = null

                            // Variant 5: Transport-only change (new TCP connection + fresh session for actor-A):
                            // same operationId + identical semantic body must recover original result (replayed=true, 0 re-execution)!
                            bundle = openClientBundle(tcpPort, firstOpen = false, existingTarget = null)
                            val b2 = checkNotNull(bundle)
                            val conn2 = b2.directory.connectionId
                            val auth2 = assertIs<LocalAuthenticationResult.Authenticated>(
                                b2.directory.signIn(conn2, LocalLoginIdentifier("cashier.a"), CASHIER_PASSWORD.toCharArray(), false),
                            )
                            val creds2 = LocalGatewayCredentials(conn2, auth2.tokens.access)
                            val replayed = assertIs<MutationReply.Recorded>(b2.directory.execute(creds2, originalReq))
                            assertTrue(replayed.committed)
                            assertTrue(replayed.replayed, "Transport-only recovery must return replayed=true")
                            assertEquals(recorded.sequence, replayed.sequence, "Replayed sequence must match original")
                            assertEquals(recorded.result, replayed.result, "Replayed result must match original")
                            assertEquals(actorA, replayed.originalActorId)

                            val normalized = LocalCollectionStockCodecV2.normalize(originalReq.payload)
                            val digest = semanticDigest(scope, actorA, originalReq.command, normalized)
                            val found = assertIs<LookupReply.Found>(
                                b2.directory.lookup(
                                    creds2,
                                    OperationIdentity(scope.branchId, orderOpId, actorA, 1, digest.value),
                                ),
                            )
                            assertEquals(recorded.sequence, found.result.sequence)
                            assertEquals(recorded.result, found.result.result)
                            assertTrue(found.result.replayed)

                            assertEquals(LocalSignOutResult.Revoked, b2.directory.logout(creds2))
                            auth2.tokens.destroy()

                            exchange.putText(
                                "client1.d05-completed",
                                Json.encodeToString(
                                    FrozenLanD05Outcome.serializer(),
                                    FrozenLanD05Outcome(orderId.value, orderOpId.value, recorded.sequence.value),
                                ),
                            )
                            exchange.await("clients.release")
                        } else {
                            // client2 (actor-B): Variant 4 — submit actor-A's exact operationId over C2's real TCP link!
                            val parts = exchange.awaitText("d05.original-op").split("|")
                            val opId = OperationId(parts[0])
                            val orderId = DomainId(parts[1])
                            val lineId = DomainId(parts[2])
                            val priceLineId = DomainId(parts[3])
                            val catRev = Revision(parts[4].toLong())

                            val b = checkNotNull(bundle)
                            val conn = b.directory.connectionId
                            val auth = assertIs<LocalAuthenticationResult.Authenticated>(
                                b.directory.signIn(conn, LocalLoginIdentifier("cashier.b"), CASHIER_PASSWORD.toCharArray(), false),
                            )
                            val creds = LocalGatewayCredentials(conn, auth.tokens.access)
                            val sameBodyReq = LocalCollectionStockCodecV2.command(
                                opId,
                                LocalCollectionStockRequestV2.CreateOrder(
                                    orderId,
                                    LocalOrderSelectionV1(
                                        LocalSalesActivity.CLOTHING,
                                        LocalSalesChannel.COUNTER,
                                        Currency.EGP,
                                        catRev,
                                        listOf(LocalOrderLineV1(lineId, priceLineId, skuA, Quantity(unitId, 1, 0))),
                                    ),
                                ),
                            )
                            val actorMismatchReply = b.directory.execute(creds, sameBodyReq)
                            assertFalse(
                                actorMismatchReply is MutationReply.Recorded,
                                "Actor-B submitting actor-A's operationId must NEVER disclose actor-A's recorded result, got: $actorMismatchReply",
                            )
                            assertTrue(
                                actorMismatchReply is MutationReply.IdentityConflict ||
                                    (actorMismatchReply is MutationReply.Deferred && actorMismatchReply.reason in setOf(
                                        DeferredReason.AUTHORIZATION_DENIED,
                                        DeferredReason.STORAGE_UNCERTAIN,
                                    )),
                                "Expected IdentityConflict or opaque RPC/Master authorization refusal for actor mismatch, got: $actorMismatchReply (reason=${(actorMismatchReply as? MutationReply.Deferred)?.reason})",
                            )
                            val normalized = LocalCollectionStockCodecV2.normalize(sameBodyReq.payload)
                            val digestB = semanticDigest(scope, actorB, sameBodyReq.command, normalized)
                            val lookupAsB = b.directory.lookup(
                                creds,
                                OperationIdentity(scope.branchId, opId, actorB, 1, digestB.value),
                            )
                            assertFalse(
                                lookupAsB is LookupReply.Found,
                                "Actor-B lookup of actor-A's operationId must NOT return Found, got: $lookupAsB",
                            )
                            assertEquals(LocalSignOutResult.Revoked, b.directory.logout(creds))
                            auth.tokens.destroy()

                            exchange.putText("client2.d05-actor-mismatch-checked", "checked")
                            exchange.putText("client2.d05-completed", "ACTOR_MISMATCH_REFUSED")
                            exchange.await("clients.release")
                        }
                    }

                    "LAN-R01" -> {
                        if (role == "client1") {
                            val b1 = checkNotNull(bundle)
                            val ui1 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                b1.gateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), false),
                            ).session
                            frozenOpenCashDrawerViaUi(ui1, drawerA, cashA)

                            // Observe pre-partition stock (12/10) and stage a real ORDER_CREATE intent locally.
                            val preSkuA = assertIs<LocalReadResult.Available>(
                                ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA))),
                            )
                            assertEquals("12", frozenOnHandFromStockPage(preSkuA.page))
                            val ordersPage = assertIs<LocalReadResult.Available>(
                                ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT)),
                            ).page
                            val createForm = ordersPage.forms.single { it.action == LocalAction.ORDER_CREATE }
                            val catalogRev = (
                                createForm.fields.filterIsInstance<LocalFormField.Scalar>()
                                    .single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer
                                ).value
                            val skuARef = ordersPage.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuA }.reference
                            val stagedOrderId = DomainId.random()
                            val stagedOpId = OperationId.random()
                            assertIs<LocalStageResult.Staged>(
                                ui1.workflows.stage(
                                    LocalCommandIntent(
                                        stagedOpId,
                                        LocalAction.ORDER_CREATE,
                                        createForm.version,
                                        null,
                                        listOf(
                                            LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(stagedOrderId)),
                                            LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(catalogRev)),
                                            LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.CLOTHING.name)),
                                            LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                                        ),
                                        LocalField.LINES,
                                        listOf(
                                            LocalInputLine(
                                                DomainId.random(),
                                                listOf(
                                                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuARef)),
                                                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                                                ),
                                            ),
                                        ),
                                    ),
                                ),
                            )

                            // Partition ONLY C1 from Master via wire-level TCP outbound block!
                            b1.faultGate.blockAllOutbound.set(true)

                            // While partitioned: submitting staged intent and reading live inventory MUST fail honestly!
                            val offlineSubmit = ui1.workflows.submit(stagedOpId)
                            assertIs<LocalOperationResult.Unresolved>(
                                offlineSubmit,
                                "Partitioned C1 must NOT finalize locally; expected Unresolved, got: $offlineSubmit",
                            )
                            val offlineRead = ui1.workflows.read(
                                LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA)),
                            )
                            assertIs<LocalReadResult.Unavailable>(
                                offlineRead,
                                "Partitioned C1 must report Unavailable on live read, got: $offlineRead",
                            )
                            val pendingOffline = ui1.workflows.pending()
                            assertTrue(
                                pendingOffline is LocalPendingResult.Unavailable ||
                                    (pendingOffline is LocalPendingResult.Available && pendingOffline.operations.any { it.operationId == stagedOpId }),
                                "Partitioned C1 pending() must fail closed or show retained stagedOpId, got: $pendingOffline",
                            )

                            // Signal Master & C2 that C1 is partitioned so C2 runs its sale & M receives +3!
                            exchange.putText("client1.r01-partitioned-and-blocked-offline", stagedOpId.value)

                            // Wait until Master tells C1 to heal partition after C2's sale + M's +3 receiving!
                            val c2OrderId = DomainId(exchange.awaitText("r01.c1-heal-and-converge"))

                            ui1.close()
                            b1.closeAll()
                            bundle = null

                            // Heal partition & reconnect cleanly over fresh TCP with explicit re-authentication!
                            bundle = openClientBundle(tcpPort, firstOpen = false, existingTarget = null)
                            val b2 = checkNotNull(bundle)
                            b2.gateway.retryCleanup()
                            val ui2 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                b2.gateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), false),
                            ).session

                            // Pending original operationId survived partition & reconnect; recover/submit exact same ID!
                            val pendingAfterHeal = assertIs<LocalPendingResult.Available>(ui2.workflows.pending())
                            assertTrue(
                                pendingAfterHeal.operations.any { it.operationId == stagedOpId },
                                "Original staged operationId must survive partition and reconnect",
                            )
                            val recovered = assertIs<LocalOperationResult.Recorded>(ui2.workflows.submit(stagedOpId))
                            assertEquals(LocalRecordedDecision.APPLIED, recovered.decision, recovered.message.english)
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui2.workflows.acknowledgeRecorded(stagedOpId))

                            // Verify exact post-partition convergence (SKU-A=14, SKU-B=9) and OWN_ONLY privacy on C2's sale!
                            val postSkuA = assertIs<LocalReadResult.Available>(
                                ui2.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA))),
                            )
                            val postSkuB = assertIs<LocalReadResult.Available>(
                                ui2.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuB))),
                            )
                            assertEquals("14", frozenOnHandFromStockPage(postSkuA.page), "C1 must converge to SKU-A=14 (12-1+3)")
                            assertEquals("9", frozenOnHandFromStockPage(postSkuB.page), "C1 must converge to SKU-B=9 (10-1)")
                            frozenVerifyNonOriginPrivacy(
                                "client1", ui2, c2OrderId, skuA,
                                isCashierWithoutCostGrant = true,
                            )

                            exchange.putText("client1.r01-healed", "CONVERGED_14_9_RECOVERED")
                            exchange.await("clients.release")
                            assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
                        } else {
                            // client2: stay healthy & connected while C1 is partitioned, execute full F-RETAIL sale!
                            val ui2 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                checkNotNull(bundle).gateway.signIn("cashier.b", CASHIER_PASSWORD.toCharArray(), false),
                            ).session
                            frozenOpenCashDrawerViaUi(ui2, drawerB, cashB)
                            exchange.putText("client2.r01-ready", "ready")

                            exchange.await("r01.c2-execute-sale")
                            val c2Outcome = frozenExecuteRetailSaleViaUi(ui2, actorB, skuA, skuB)

                            // Observe automatic convergence on C2 (11 -> 14) after M receives +3 SKU-A!
                            coroutineScope {
                                launch {
                                    frozenObserveLiveSku(
                                        role = "client2",
                                        session = ui2,
                                        skuId = skuA,
                                        expectedInitial = "11",
                                        expectedAfter = "14",
                                        onInitial = {
                                            exchange.putText(
                                                "client2.r01-sale-done",
                                                Json.encodeToString(FrozenLanB01SaleOutcome.serializer(), c2Outcome),
                                            )
                                        },
                                        onConverged = {
                                            exchange.putText("client2.r01-converged", "14")
                                        },
                                    )
                                }.join()
                            }

                            exchange.await("clients.release")
                            assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
                        }
                    }

                    else -> error("Unsupported caseId: $caseId")
                }
            }
        } finally {
            runCatching { bundle?.closeAll() }
            runCatching { initialTarget?.close() }
            appScope.cancel()
        }
    }
}
