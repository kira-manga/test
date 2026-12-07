package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.StockCustody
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
import dev.p2pkit.rpc.RpcExecutionEvidence
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import dev.p2pkit.rpc.RpcFailurePhase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.*
import kotlin.time.Clock

/**
 * Self-authored three-process, real-TCP production-binding verification for frozen cases
 * `LAN-B05`, `LAN-B06`, and `LAN-B07` with fixtures `F-BASE`, `F-TRANSFER`, and `F-RETAIL`
 * from `qa/pos/designs/lan-master-client-v1/{cases,fixtures}.json` (under #223 / #59).
 * Frozen design files are untouched.
 *
 * Architecture:
 * - Three independent OS JVM processes per test (Master JVM + Child JVM `client1` + Child JVM `client2`,
 *   asserting three distinct OS PIDs), three separate protected storage roots, and three separate
 *   native/SDK key owners communicating over real OS loopback TCP sockets (`127.0.0.1`) beneath
 *   official P2pKit `RpcHost`/`RpcClient` (authenticated-v2 identity, Noise encryption, framing, RPC).
 * - Uses genuine `DesktopOriginalRpcHostOwner`, `LocalOriginalRpcClientOwner`,
 *   `DesktopPairedDeviceClientCredentials`, `LocalEndpointBranchGateway`,
 *   `DesktopLocalBranchRuntime`, and `AndroidSelfOwnedMasterService` over real Room/SQLite.
 */
class FrozenLanB05B06B07ThreeProcessNativeSupportingTest {
    private val effectiveFrom = UtcInstant.parseCanonical("2026-01-01T00:00:00Z")

    private fun id(): DomainId = DomainId.random()
    private fun op(): OperationId = OperationId.random()
    private fun money(minor: Long): Money = Money(Currency.EGP, minor)
    private fun qty(unit: DomainId, units: Long): Quantity = Quantity(unit, units, 0)
    private fun now(): UtcInstant = UtcInstant(Clock.System.now())

    private fun committed(reply: MutationReply): MutationReply.Recorded {
        val recorded = assertIs<MutationReply.Recorded>(
            reply,
            "Expected Recorded, got $reply (reason=${(reply as? MutationReply.Deferred)?.reason})",
        )
        assertTrue(recorded.committed, "Expected committed=true, got code=${recorded.code}")
        return recorded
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
        val cmd = mutableListOf(
            javaBin,
            "-Xmx768m",
            "-D${LanGenuinePaymentSupport.ENABLE_PROPERTY}=true",
            "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}",
        )
        if (java.lang.Boolean.getBoolean("ukkera.lan.verifierDiagnostics")) {
            cmd += "-Dukkera.lan.verifierDiagnostics=true"
        }
        cmd += listOf(
            "-cp",
            testClasspath(),
            FrozenLanB05B06B07ClientProcess::class.java.name,
            caseId,
            role,
            root.toAbsolutePath().toString(),
        )
        val pb = ProcessBuilder(cmd)
        pb.redirectErrorStream(true)
        pb.redirectOutput(logFile)
        return pb.start()
    }

    private inner class MasterNode(val root: Path) {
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
                        if (action == SecurityAction.CUSTOMER_RECEIPT_RECORD) OwnerAccess.ANY_OWNER else OwnerAccess.OWN_ONLY,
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
            extraActions: Set<SecurityAction> = emptySet(),
            maxSessions: Int = 2,
        ): LocalAccountProvisioning {
            val grants = (CASHIER_ACTIONS + extraActions).map { action ->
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

        suspend fun publishSignedReturnRights(policy: LocalPublishedReturnRightsPolicy): LocalSignedReturnRightsPolicy {
            val proposal = policy.toNativeCompanyReturnRightsProposal()
            val prepared = retryOnBusyAuthority("prepare return rights") { publications.prepare(proposal) }
            val reviewed = retryOnBusyAuthority("review return rights") { publications.review(prepared.originalActionId) }
            val output = retryOnBusyAuthority("approve return rights") {
                publications.approve(reviewed, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            return output.readNativeCompanyReturnRightsPolicy()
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
            runCatching { opened?.quiesceAndClose() }
            opened = null
        }
    }

    private data class ClusterContext(
        val actorM: DomainId,
        val actorA: DomainId,
        val actorB: DomainId,
        val procC1: Process,
        val procC2: Process,
        val startHost: suspend () -> DesktopOriginalRpcHostOwner,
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
                val logTail = if (Files.isRegularFile(logPath)) Files.readString(logPath).takeLast(4000) else "(no log)"
                fail("$name exited with ${proc.exitValue()}:\n$logTail")
            }
        }
    }

    private suspend fun startThreeProcessCluster(
        caseId: String,
        label: String,
        root: Path,
        exchange: LanFixtureExchange,
        master: MasterNode,
        appScope: CoroutineScope,
        extraCashierAActions: Set<SecurityAction> = emptySet(),
        extraCashierBActions: Set<SecurityAction> = emptySet(),
        masterFaultGate: TcpFaultGate? = null,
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
        val c1Pid = awaitKeyCheckingProcesses(exchange, "client1.pid", procC1, procC2).decodeToString().toLong()
        val c2Pid = awaitKeyCheckingProcesses(exchange, "client2.pid", procC1, procC2).decodeToString().toLong()
        assertEquals(
            3,
            setOf(masterPid, c1Pid, c2Pid).size,
            "$caseId requires three distinct OS processes: master=$masterPid, c1=$c1Pid, c2=$c2Pid",
        )

        val admittedDevices = linkedSetOf(master.coordinates.deviceId)
        for (role in listOf("client1", "client2")) {
            val sdk = LocalDevicePairingSdkIdentityV2.decode(awaitKeyCheckingProcesses(exchange, "$role.sdk", procC1, procC2))
            val pairingAction = retryOnBusyAuthority("$role prepareSdkBoundDevicePairing") {
                masterClient.prepareSdkBoundDevicePairing(DomainId.random(), sdk)
            }
            exchange.put("$role.challenge", pairingAction.challenge.copyWireBytes())
            val possession = LocalDevicePairingPossession.decode(awaitKeyCheckingProcesses(exchange, "$role.possession", procC1, procC2))
            val proved = retryOnBusyAuthority("$role proveDevicePairingTarget") {
                masterClient.proveDevicePairingTarget(pairingAction, possession)
            }
            val approval = retryOnBusyAuthority("$role approveDevicePairing") {
                masterClient.approveDevicePairing(proved, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("$role admitOriginalDevice") { masterClient.admitOriginalDevice(approval) }
            exchange.put("$role.master-transfer", LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes())
            assertEquals(sdk.target.admission.deviceId, DomainId(awaitKeyCheckingProcesses(exchange, "$role.imported", procC1, procC2).decodeToString()))
            admittedDevices += sdk.target.admission.deviceId
        }

        val actorM = master.coordinates.firstActorId
        val actorA = id()
        val actorB = id()
        for ((role, login, actor, extraActions) in listOf(
            listOf("client1", "cashier.a", actorA, extraCashierAActions),
            listOf("client2", "cashier.b", actorB, extraCashierBActions),
        )) {
            @Suppress("UNCHECKED_CAST")
            val roleStr = role as String
            val loginStr = login as String
            val actorId = actor as DomainId
            @Suppress("UNCHECKED_CAST")
            val extra = extraActions as Set<SecurityAction>
            val req = DomainId.random()
            val def = master.cashierAccount(actorId, loginStr, admittedDevices.toSet(), extraActions = extra, maxSessions = 2)
            val prep = retryOnBusyAuthority("$roleStr prepareEmployeeEnrollment") {
                masterClient.prepareEmployeeEnrollment(req, def, true)
            }
            val approved = retryOnBusyAuthority("$roleStr approveEmployeeEnrollment") {
                masterClient.approveEmployeeEnrollment(prep, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("$roleStr provisionAccount") {
                approved.provisionAccount(req, def, CASHIER_PASSWORD.toCharArray())
            }
        }

        val startHost: suspend () -> DesktopOriginalRpcHostOwner = {
            val lan = frozenActivePrivateLan()
            val startedHost = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                master.factory.owner,
                appScope,
                masterClient,
                lan,
                false,
            ) {
                ControllableLoopbackTcpRpcPlatform.create(
                    master.os.openSdkIdentityStore(master.profile),
                    serverFaultGate = masterFaultGate,
                )
            }
            startedHost.acquire()
            startedHost.start()
            val tcpPort = startedHost.endpoint().port
            assertTrue(tcpPort > 0)
            exchange.putText("master.port", tcpPort.toString())
            startedHost
        }

        return ClusterContext(actorM, actorA, actorB, procC1, procC2, startHost)
    }

    /**
     * Frozen `LAN-B05` (`F-BASE` + `F-TRANSFER`):
     * Same-branch warehouse transfer of 3 units (`lan.rebalance-1`) from `whSrc` (10 @ 25 = 25,000)
     * to `whDst` (2 @ 30 = 6,000) over real loopback TCP with wire-level reply loss & original-ID recovery:
     * - `whSrc`: 7 units / 17,500 minor; `whDst`: 5 units / 13,500 minor; total 12 / 31,000; cash delta 0.
     * - Non-origin quantity-only `C2` automatically converges (`10 -> 7` on `whSrc`, `5` on `whDst`) without
     *   manual Refresh and with zero cost/margin leakage.
     * - Invalid variants (blank reason, source == destination, unknown/cross-branch destination) under
     *   separate operationIds are refused with zero effects.
     * - Full cold Master reopen preserves exact quantities, carrying values, and zero cash delta.
     */
    @Test
    fun frozenLanB05WarehouseTransferConservedValueReplyLossRecoveryAndLiveViews(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-frozen-lan-b05-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client1"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client2"))
        val exchange = LanFixtureExchange(root.resolve("exchange"), 240_000L)
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val master = MasterNode(root.resolve("master"))
        val masterReplyDropper = TcpFaultGate()
        var host: DesktopOriginalRpcHostOwner? = null
        var procC1: Process? = null
        var procC2: Process? = null
        var keepLogs = false
        try {
            withTimeout(240_000L) {
                val c = startThreeProcessCluster(
                    "LAN-B05", "LAN-B05", root, exchange, master, appScope,
                    extraCashierAActions = setOf(SecurityAction.INVENTORY_ADJUST),
                    masterFaultGate = masterReplyDropper,
                )
                procC1 = c.procC1; procC2 = c.procC2

                val unit = id()
                val whSrc = id()
                val whDst = id()
                val skuT = id()
                val drawerM = id()
                val cashM = id()
                val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
                val unitDef = CatalogUnit(unit, Code.exact("EA"), UnitDimension.COUNT, 0)

                val skuTPub = master.publishSignedSku(
                    LocalPublishedSkuV1(
                        company, id(), skuT, id(), Revision(1), Revision(0),
                        LocalNamesV1("Transfer Item T", "صنف نقل"), "SKU-T", emptyList(), unit, 0,
                        LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                        listOf(
                            LocalPriceV1(
                                id(), Revision(1), null, 0, qty(unit, 1), effectiveFrom = effectiveFrom,
                                unitPrice = UnitPrice.parse(Currency.EGP, "50.00"), inclusion = TaxInclusion.EXCLUSIVE,
                                tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC_VAT_14", PercentageRate.parse("14")),
                            ),
                        ),
                        unitDefinitions = listOf(unitDef),
                    ),
                )

                val srcLotId = id()
                val dstLotId = id()
                master.withOwnerClient { ep, creds ->
                    committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "frozen.b05.init")))
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(whSrc, LocalNamesV1("WH-SRC", "مخزن مصدر"), true))))))
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(whDst, LocalNamesV1("WH-DST", "مخزن وجهة"), true))))))
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(skuTPub)))))

                    val basis = id()
                    val allowSrc = id()
                    val allowDst = id()
                    committed(
                        ep.execute(
                            creds,
                            MutationRequest(
                                op(),
                                LocalConfigurationProfile.COMMAND,
                                LocalConfigurationCodec.encode(
                                    LocalConfigurationRequestV1.ApproveReceiving(
                                        LocalReceivingApprovalV1(
                                            basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                                            listOf(
                                                LocalApprovedStockLineV1(allowSrc, skuT, whSrc, qty(unit, 10), money(25_000), false),
                                                LocalApprovedStockLineV1(allowDst, skuT, whDst, qty(unit, 2), money(6_000), false),
                                            ),
                                        ),
                                    ),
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
                                    listOf(LocalStockItemVersion(skuT, null)),
                                    listOf(
                                        LocalGoodsReceiptLine(id(), allowSrc, id(), skuT, whSrc, qty(unit, 10), null, null, null, LocalReceiptDisposition.RELEASED, money(25_000)),
                                        LocalGoodsReceiptLine(id(), allowDst, id(), skuT, whDst, qty(unit, 2), null, null, null, LocalReceiptDisposition.RELEASED, money(6_000)),
                                    ),
                                    "frozen.b05.opening",
                                ),
                            ),
                        ),
                    )
                    committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(drawerM, "Drawer D-M", Currency.EGP))))
                    committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(c.actorM))))
                    committed(
                        ep.execute(
                            creds,
                            LocalSalesCommands.cash(
                                op(),
                                LocalCashRequestV1.Open(cashM, drawerM, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), now())),
                            ),
                        ),
                    )
                }

                val plan = FrozenLanB05B06B07Plan(
                    caseId = "LAN-B05",
                    skuA = skuT.value,
                    skuB = skuT.value,
                    unitId = unit.value,
                    warehouseId = whSrc.value,
                    warehouse2Id = whDst.value,
                    drawerA = drawerM.value,
                    drawerB = drawerM.value,
                    cashA = cashM.value,
                    cashB = cashM.value,
                    actorA = c.actorA.value,
                    actorB = c.actorB.value,
                    extraId = srcLotId.value,
                )
                host = c.startHost()
                exchange.putText("fixtures.plan", Json.encodeToString(FrozenLanB05B06B07Plan.serializer(), plan))

                // Wait for C2 live inventory viewer to lock onto pre-transfer (whSrc=10, whDst=2) before C1 transfers 3.
                awaitKeyCheckingProcesses(exchange, "client2.b05-initial-ready", c.procC1, c.procC2)
                exchange.putText("b05.c1-transfer-go", "go")

                // Arm Master-side post-commit TCP reply dropper ONLY on C1's connection (connectionIndex = 0),
                // leaving C2's live convergence push (connectionIndex = 1) completely untouched!
                awaitKeyCheckingProcesses(exchange, "client1.b05-transfer-armed", c.procC1, c.procC2)
                master.withOwnerClient { ep, creds ->
                    try {
                        masterReplyDropper.armDropOutboundForConnectionWhen(0) {
                            runBlocking {
                                val qtyReply = ep.read(creds, LocalStockCommands.quantities(skuT))
                                qtyReply is ReadReply.Data &&
                                    LocalStockQueries.decodeQuantities(qtyReply.payload).rows
                                        .filter { it.position.warehouseId == whSrc }
                                        .sumOf { it.onHand.scaled } == 7L
                            }
                        }
                        exchange.putText("master.b05-drop-armed", "armed")
                        awaitKeyCheckingProcesses(exchange, "client1.b05-unresolved", c.procC1, c.procC2)
                    } finally {
                        masterReplyDropper.disarm()
                    }
                }

                assertEquals(
                    "TRANSFERRED_RECOVERED_AND_INVALID_REFUSED",
                    awaitKeyCheckingProcesses(exchange, "client1.b05-done", c.procC1, c.procC2).decodeToString(),
                )
                assertEquals(
                    "CONVERGED_7_5_NO_COST_LEAK",
                    awaitKeyCheckingProcesses(exchange, "client2.b05-converged", c.procC1, c.procC2).decodeToString(),
                )

                exchange.putText("clients.release", "release")
                finishClusterProcesses(root, c.procC1, c.procC2) { keepLogs = true }
                checkNotNull(host).close()

                suspend fun verifyB05Ledger(phase: String) {
                    master.withOwnerClient { ep, creds ->
                        val qtyView = LocalStockQueries.decodeQuantities(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuT))).payload,
                        )
                        val srcQty = qtyView.rows.filter { it.position.warehouseId == whSrc }.sumOf { it.onHand.scaled }
                        val dstQty = qtyView.rows.filter { it.position.warehouseId == whDst }.sumOf { it.onHand.scaled }
                        assertEquals(7L, srcQty, "$phase: whSrc quantity must be 7")
                        assertEquals(5L, dstQty, "$phase: whDst quantity must be 5")
                        assertEquals(12L, srcQty + dstQty, "$phase: total quantity must stay 12")

                        val costView = LocalStockQueries.decodeCosts(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuT))).payload,
                        )
                        val srcVal = costView.rows.filter { it.warehouseId == whSrc }.sumOf { it.carryingValue.minor }
                        val dstVal = costView.rows.filter { it.warehouseId == whDst }.sumOf { it.carryingValue.minor }
                        assertEquals(17_500L, srcVal, "$phase: whSrc carrying value must be 17,500")
                        assertEquals(13_500L, dstVal, "$phase: whDst carrying value must be 13,500")
                        assertEquals(31_000L, srcVal + dstVal, "$phase: total conserved value must stay 31,000")

                        val dm = assertIs<LocalCashReadResultV1.Session>(
                            LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashM)))).payload),
                        ).session
                        assertEquals(money(100_000), dm.expectedCash, "$phase: cash delta must be 0")
                    }
                }

                verifyB05Ledger("pre-reopen")
                master.reopenCold()
                verifyB05Ledger("post-reopen")
            }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            withContext(NonCancellable) {
                runCatching { host?.close() }
                for (proc in listOfNotNull(procC1, procC2)) {
                    if (proc.isAlive) proc.destroyForcibly()
                }
                runCatching { master.close() }
                appScope.cancel()
                if (!keepLogs) root.toFile().deleteRecursively()
            }
        }
    }

    /**
     * Frozen `LAN-B06` (`F-BASE` + `F-RETAIL`):
     * Receiving +3 units of `SKU-A` @ 40 EGP/unit (`12,000` minor) under one original receipt source identity:
     * - `SKU-A`: 12 -> 15 units, carrying value 48,000 -> 60,000; `SKU-B`: 10 / 60,000 unchanged.
     * - Duplicate/recovered execute with the same original `operationId` returns `replayed=true` with
     *   zero duplicate stock or second source; no sale, invoice, or cash movement is invented.
     * - Both `C1` and `C2` stay on live authorized quantity views and automatically converge `12 -> 15`
     *   without manual Refresh and without cost leakage.
     * - Preserved across full cold Master reopen.
     */
    @Test
    fun frozenLanB06ReceivingVisibleOnceInvoiceDistinctAndLiveClientConvergence(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-frozen-lan-b06-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client1"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client2"))
        val exchange = LanFixtureExchange(root.resolve("exchange"), 240_000L)
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val master = MasterNode(root.resolve("master"))
        var host: DesktopOriginalRpcHostOwner? = null
        var procC1: Process? = null
        var procC2: Process? = null
        var keepLogs = false
        try {
            withTimeout(240_000L) {
                val c = startThreeProcessCluster("LAN-B06", "LAN-B06", root, exchange, master, appScope)
                procC1 = c.procC1; procC2 = c.procC2

                val unit = id()
                val warehouse = id()
                val skuA = id()
                val skuB = id()
                val drawerM = id()
                val cashM = id()
                val supplierId = id()
                val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
                val unitDef = CatalogUnit(unit, Code.exact("EA"), UnitDimension.COUNT, 0)

                val skuAPub = master.publishSignedSku(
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
                val skuBPub = master.publishSignedSku(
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
                    committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "frozen.b06.init")))
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Main WH", "المخزن الرئيسي"), true))))))
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Frozen B06 Supplier", "مورد"), true))))))
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(skuAPub)))))
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(skuBPub)))))

                    val basis = id()
                    val allowA = id()
                    val allowB = id()
                    committed(
                        ep.execute(
                            creds,
                            MutationRequest(
                                op(),
                                LocalConfigurationProfile.COMMAND,
                                LocalConfigurationCodec.encode(
                                    LocalConfigurationRequestV1.ApproveReceiving(
                                        LocalReceivingApprovalV1(
                                            basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                                            listOf(
                                                LocalApprovedStockLineV1(allowA, skuA, warehouse, qty(unit, 12), money(48_000), false),
                                                LocalApprovedStockLineV1(allowB, skuB, warehouse, qty(unit, 10), money(60_000), false),
                                            ),
                                        ),
                                    ),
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
                                    "frozen.b06.opening",
                                ),
                            ),
                        ),
                    )
                    committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(drawerM, "Drawer D-M", Currency.EGP))))
                    committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(c.actorM))))
                    committed(
                        ep.execute(
                            creds,
                            LocalSalesCommands.cash(
                                op(),
                                LocalCashRequestV1.Open(cashM, drawerM, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), now())),
                            ),
                        ),
                    )
                }

                val plan = FrozenLanB05B06B07Plan(
                    caseId = "LAN-B06",
                    skuA = skuA.value,
                    skuB = skuB.value,
                    unitId = unit.value,
                    warehouseId = warehouse.value,
                    warehouse2Id = warehouse.value,
                    drawerA = drawerM.value,
                    drawerB = drawerM.value,
                    cashA = cashM.value,
                    cashB = cashM.value,
                    actorA = c.actorA.value,
                    actorB = c.actorB.value,
                    extraId = supplierId.value,
                )
                host = c.startHost()
                exchange.putText("fixtures.plan", Json.encodeToString(FrozenLanB05B06B07Plan.serializer(), plan))

                // Wait for BOTH C1 and C2 to hold active live SKU-A="12" subscriptions!
                awaitKeyCheckingProcesses(exchange, "client1.b06-initial-12", c.procC1, c.procC2)
                awaitKeyCheckingProcesses(exchange, "client2.b06-initial-12", c.procC1, c.procC2)

                // Master receives +3 SKU-A @ 40 EGP/unit (12,000 minor) using ONE original operationId + sourceId,
                // then replays the exact original operationId to prove idempotent recovery (no second stock/source)!
                val receiveOpId = op()
                val receiveSourceId = id()
                master.withOwnerClient { ep, creds ->
                    val currentItemRev = checkNotNull(
                        LocalStockQueries.decodeQuantities(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload,
                        ).itemStorageRevision,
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
                    val receiveReq = LocalStockRelationalCommandsV2.receive(
                        receiveOpId,
                        LocalGoodsReceiptRequest(
                            id(), recBasis, Revision(0),
                            listOf(LocalStockItemVersion(skuA, currentItemRev)),
                            listOf(
                                LocalGoodsReceiptLine(id(), recAllow, receiveSourceId, skuA, warehouse, qty(unit, 3), null, null, null, LocalReceiptDisposition.RELEASED, money(12_000)),
                            ),
                            "frozen.b06.receive3",
                        ),
                    )
                    val first = committed(ep.execute(creds, receiveReq))
                    assertFalse(first.replayed)
                    val replayed = committed(ep.execute(creds, receiveReq))
                    assertTrue(replayed.replayed, "Duplicate receive with same operationId must replay without allocating a second source")
                    assertEquals(first.sequence, replayed.sequence)
                    assertEquals(first.result, replayed.result)
                }

                // Wait for BOTH C1 and C2 to automatically converge live 12 -> 15 (no manual Refresh, no cost leak)!
                assertEquals("CONVERGED_15_10", awaitKeyCheckingProcesses(exchange, "client1.b06-converged", c.procC1, c.procC2).decodeToString())
                assertEquals("CONVERGED_15_10", awaitKeyCheckingProcesses(exchange, "client2.b06-converged", c.procC1, c.procC2).decodeToString())

                exchange.putText("clients.release", "release")
                finishClusterProcesses(root, c.procC1, c.procC2) { keepLogs = true }
                checkNotNull(host).close()

                suspend fun verifyB06Ledger(phase: String) {
                    master.withOwnerClient { ep, creds ->
                        val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload)
                        val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuB))).payload)
                        assertEquals(15L, qA.rows.sumOf { it.onHand.scaled }, "$phase: SKU-A must be 15")
                        assertEquals(10L, qB.rows.sumOf { it.onHand.scaled }, "$phase: SKU-B must stay 10")

                        val cA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuA))).payload)
                        val cB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuB))).payload)
                        assertEquals(60_000L, cA.rows.sumOf { it.carryingValue.minor }, "$phase: SKU-A value must be 60,000")
                        assertEquals(60_000L, cB.rows.sumOf { it.carryingValue.minor }, "$phase: SKU-B value must stay 60,000")

                        val dm = assertIs<LocalCashReadResultV1.Session>(
                            LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashM)))).payload),
                        ).session
                        assertEquals(money(100_000), dm.expectedCash, "$phase: receiving must invent zero cash movement")

                        val invPage = LocalPurchasingCodec.invoicePage(
                            assertIs<ReadReply.Data>(
                                ep.read(creds, ReadRequest(LocalPurchasingProfile.READ_INVOICES, LocalPurchasingCodec.query(LocalPurchasingQueryV1(LocalPurchasingSectionV1.INVOICE)))),
                            ).payload,
                        )
                        assertTrue(
                            invPage.documents.orEmpty().isEmpty(),
                            "$phase: receiving must invent zero supplier invoices, got ${invPage.documents}",
                        )
                    }
                }

                verifyB06Ledger("pre-reopen")
                master.reopenCold()
                verifyB06Ledger("post-reopen")
            }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            withContext(NonCancellable) {
                runCatching { host?.close() }
                for (proc in listOfNotNull(procC1, procC2)) {
                    if (proc.isAlive) proc.destroyForcibly()
                }
                runCatching { master.close() }
                appScope.cancel()
                if (!keepLogs) root.toFile().deleteRecursively()
            }
        }
    }

    /**
     * Frozen `LAN-B07` (`F-BASE` + `F-RETAIL`):
     * Offline same-branch return and original snapshots after a price change:
     * - `C1` (`cashier.a`, `D-A`) completes settled `F-RETAIL` sale (`SKU-A=11/44,000`, `SKU-B=9/54,000`, `D-A=122,800`).
     * - `M` raises current `SKU-A` price from `100.00 EGP` to `180.00 EGP` (verifying original snapshot immutability).
     * - `M` records counter receipt, qualifies & accepts 1 sellable `SKU-A` return (`INSPECTED_SELLABLE`), and posts
     *   `RELEASED` return stock restoration (`SKU-A: 11 -> 12`, carrying value `44,000 -> 48,000`, cost `4,000`).
     * - `C2` (`cashier.b` on separate drawer `D-B = 100,000`) pays the cash refund (`11,400` = original net 10,000 + tax 1,400):
     *   - `D-B = 88,600`, original sale drawer `D-A` stays `122,800` (zero custody transfer!).
     *   - Remaining receipt entitlement: `SKU-A = 0`, `SKU-B = 1`, remaining gross `11,400`.
     *   - Other-branch (`B2`) receipt lookup returns `NotAvailable` and return-case creation is refused with zero mutation.
     * - Both `C1` and `C2` automatically converge live on `SKU-A: 11 -> 12` without Refresh.
     * - Full cold Master reopen preserves all stock, cash, return, and remaining-entitlement ledgers.
     */
    @Test
    fun frozenLanB07OfflineSameBranchReturnOriginalSnapshotsAndSeparateDrawerRefund(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-frozen-lan-b07-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client1"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client2"))
        val exchange = LanFixtureExchange(root.resolve("exchange"), 240_000L)
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val master = MasterNode(root.resolve("master"))
        var host: DesktopOriginalRpcHostOwner? = null
        var procC1: Process? = null
        var procC2: Process? = null
        var keepLogs = false
        try {
            withTimeout(240_000L) {
                val c = startThreeProcessCluster(
                    "LAN-B07", "LAN-B07", root, exchange, master, appScope,
                    extraCashierBActions = setOf(
                        SecurityAction.REFUND_RECORD,
                        SecurityAction.REFUND_RESOLVE,
                        SecurityAction.RETURN_RECEIPT_LOOKUP,
                    ),
                )
                procC1 = c.procC1; procC2 = c.procC2

                val unit = id()
                val warehouse = id()
                val skuA = id()
                val skuB = id()
                val drawerA = id()
                val drawerB = id()
                val cashA = id()
                val cashB = id()
                val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
                val unitDef = CatalogUnit(unit, Code.exact("EA"), UnitDimension.COUNT, 0)
                val skuAProductId = id()
                val skuAPriceId = id()
                val returnPromise = LocalRetailReturnPromiseV1(
                    id(), Revision(1), "SYNTHETIC", "Synthetic 14 day promise",
                    "وعد إرجاع اختبار", changeOfMindReceiptWindowDays = 14,
                )

                val skuAPubV1 = master.publishSignedSku(
                    LocalPublishedSkuV1(
                        company, id(), skuA, skuAProductId, Revision(1), Revision(0),
                        LocalNamesV1("Retail Item A", "صنف أ"), "SKU-A", emptyList(), unit, 0,
                        LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                        listOf(
                            LocalPriceV1(
                                skuAPriceId, Revision(1), null, 0, qty(unit, 1), effectiveFrom = effectiveFrom,
                                unitPrice = UnitPrice.parse(Currency.EGP, "100.00"), inclusion = TaxInclusion.EXCLUSIVE,
                                tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC_VAT_14", PercentageRate.parse("14")),
                            ),
                        ),
                        unitDefinitions = listOf(unitDef),
                        returnPromise = returnPromise,
                    ),
                )
                // Pre-sign SKU-A v2 (180.00 EGP) via company publication authority before live LAN RPCs begin;
                // it will be installed on the offline Master only AFTER C1 completes the 100.00 EGP sale.
                val skuAPubV2 = master.publishSignedSku(
                    LocalPublishedSkuV1(
                        company, id(), skuA, skuAProductId, Revision(2), Revision(1),
                        LocalNamesV1("Retail Item A", "صنف أ"), "SKU-A", emptyList(), unit, 0,
                        LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                        listOf(
                            LocalPriceV1(
                                skuAPriceId, Revision(2), null, 0, qty(unit, 1), effectiveFrom = effectiveFrom,
                                unitPrice = UnitPrice.parse(Currency.EGP, "180.00"), inclusion = TaxInclusion.EXCLUSIVE,
                                tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC_VAT_14", PercentageRate.parse("14")),
                            ),
                        ),
                        unitDefinitions = listOf(unitDef),
                        returnPromise = returnPromise,
                    ),
                )
                val skuBPub = master.publishSignedSku(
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
                        returnPromise = returnPromise,
                    ),
                )
                val rightsPub = master.publishSignedReturnRights(
                    LocalPublishedReturnRightsPolicy(
                        company, id(), id(), Revision(1), "EG",
                        "https://cpa.gov.eg/en-us/Consumer-Rights", "2026-11-14",
                        listOf(LocalReturnRightsRule("SYNTHETIC", LocalReturnRightsReason.CHANGE_OF_MIND, LocalReturnRightsTreatment.RECEIPT_WINDOW, receiptWindowDays = 14)),
                        "Synthetic continuing rights", "حقوق مستمرة اختبار",
                    ),
                )

                master.withOwnerClient { ep, creds ->
                    committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "frozen.b07.init")))
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Main WH", "المخزن الرئيسي"), true))))))
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouse, true))))))
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(skuAPubV1)))))
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(skuBPub)))))
                    committed(ep.execute(creds, LocalReturnRightsActivationCodecV1.activate(op(), LocalActivateReturnRightsV1(Revision(0), LocalReturnRightsPublicationCodec.signedPublication(rightsPub)))))

                    val basis = id()
                    val allowA = id()
                    val allowB = id()
                    committed(
                        ep.execute(
                            creds,
                            MutationRequest(
                                op(),
                                LocalConfigurationProfile.COMMAND,
                                LocalConfigurationCodec.encode(
                                    LocalConfigurationRequestV1.ApproveReceiving(
                                        LocalReceivingApprovalV1(
                                            basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                                            listOf(
                                                LocalApprovedStockLineV1(allowA, skuA, warehouse, qty(unit, 12), money(48_000), false),
                                                LocalApprovedStockLineV1(allowB, skuB, warehouse, qty(unit, 10), money(60_000), false),
                                            ),
                                        ),
                                    ),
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
                                    "frozen.b07.opening",
                                ),
                            ),
                        ),
                    )
                    for (cashCmd in listOf(
                        LocalCashRequestV1.ConfigureDrawer(drawerA, "Drawer D-A", Currency.EGP),
                        LocalCashRequestV1.ConfigureDrawer(drawerB, "Drawer D-B", Currency.EGP),
                        LocalCashRequestV1.ConfigureCustodian(c.actorM),
                        LocalCashRequestV1.ConfigureCustodian(c.actorA),
                        LocalCashRequestV1.ConfigureCustodian(c.actorB),
                    )) {
                        committed(ep.execute(creds, LocalSalesCommands.cash(op(), cashCmd)))
                    }
                }

                val plan = FrozenLanB05B06B07Plan(
                    caseId = "LAN-B07",
                    skuA = skuA.value,
                    skuB = skuB.value,
                    unitId = unit.value,
                    warehouseId = warehouse.value,
                    warehouse2Id = warehouse.value,
                    drawerA = drawerA.value,
                    drawerB = drawerB.value,
                    cashA = cashA.value,
                    cashB = cashB.value,
                    actorA = c.actorA.value,
                    actorB = c.actorB.value,
                )
                host = c.startHost()
                exchange.putText("fixtures.plan", Json.encodeToString(FrozenLanB05B06B07Plan.serializer(), plan))

                // 1. Wait for C1 to execute the settled F-RETAIL sale (A: 12->11, B: 10->9, D-A: 122,800)
                //    and for BOTH C1 & C2 to subscribe live to SKU-A="11".
                val saleOutcome = Json.decodeFromString(
                    FrozenLanB01SaleOutcome.serializer(),
                    awaitKeyCheckingProcesses(exchange, "client1.b07-sale-done", c.procC1, c.procC2).decodeToString(),
                )
                val portionParts = awaitKeyCheckingProcesses(exchange, "client1.b07-portions", c.procC1, c.procC2).decodeToString().split("|")
                awaitKeyCheckingProcesses(exchange, "client1.b07-watching-11", c.procC1, c.procC2)
                awaitKeyCheckingProcesses(exchange, "client2.b07-watching-11", c.procC1, c.procC2)

                val saleId = DomainId(saleOutcome.saleId)
                val collectionId = DomainId(saleOutcome.collectionId)

                // 2. Install pre-signed SKU-A v2 catalog price (180.00 EGP / 18,000 minor) AFTER the sale,
                //    record customer receipt, qualify & accept 1 sellable SKU-A return,
                //    and post RELEASED return stock restoration (SKU-A: 11 -> 12).
                val caseId = id()
                val returnId = id()
                var originalPaymentId = id()
                val portionAId = DomainId(portionParts[0])
                val portionBId = DomainId(portionParts[1])

                master.withOwnerClient { ep, creds ->
                    committed(
                        ep.execute(
                            creds,
                            MutationRequest(
                                op(),
                                LocalConfigurationProfile.COMMAND,
                                LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(skuAPubV2)),
                            ),
                        ),
                    )
                    val paidSale = assertIs<LocalCollectionReadResultV1.PaidSale>(
                        LocalCollectionReadCodec.decode(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(saleId)))).payload,
                        ),
                    ).value
                    originalPaymentId = paidSale.tenders.single().originalPaymentId

                    val receiptBefore = assertIs<LocalReturnReadResultV1.Receipt>(
                        LocalReturnReadCodec.decode(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalReturnReadCodec.request(LocalReturnQueryV1.Receipt(saleId)))).payload,
                        ),
                    )
                    assertEquals(2, receiptBefore.lines.size, "F-RETAIL sale must have 2 returnable receipt lines")
                    assertTrue(receiptBefore.lines.any { it.portionId == portionAId }, "Receipt must contain SKU-A portion")
                    assertTrue(receiptBefore.lines.any { it.portionId == portionBId }, "Receipt must contain SKU-B portion")

                    committed(
                        ep.execute(
                            creds,
                            LocalRetailCustomerReceiptCodec.command(
                                op(),
                                LocalRetailCustomerReceiptRequestV1(
                                    saleId, Revision(0), now(), "Africa/Cairo",
                                    LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER,
                                    listOf(
                                        LocalRetailCustomerReceiptPortionV1(portionAId, qty(unit, 1)),
                                        LocalRetailCustomerReceiptPortionV1(portionBId, qty(unit, 1)),
                                    ).sortedBy { it.portionId.value },
                                ),
                            ),
                        ),
                    )

                    val claimedAt = now()
                    val facts = LocalReturnCaseFactsV1(
                        LocalReturnClaimFactsV1(saleId, portionAId, qty(unit, 1), null, claimedAt, "frozen.b07.return", LocalCashEvidenceV1(id(), claimedAt)),
                        "UNCHANGED", LocalReturnRequestedRemedyV1.REFUND, "Africa/Cairo", LocalReturnClaimReasonV1.CHANGE_OF_MIND,
                    )
                    committed(ep.execute(creds, LocalReturnCaseCommandCodecV1.command(op(), LocalReturnCaseRequestV1.Record(caseId, facts))))
                    committed(
                        ep.execute(
                            creds,
                            LocalReturnCaseCommandCodecV1.command(
                                op(),
                                LocalReturnCaseRequestV1.AppendReceiptEvidence(
                                    caseId, Revision(0),
                                    LocalReturnCaseReceiptBindingV1(saleId, portionAId, qty(unit, 1), LocalCashEvidenceV1(id(), now())),
                                ),
                            ),
                        ),
                    )
                    val inspectedAt = now()
                    val qualifyCmd = LocalReturnCaseCommandCodecV1.command(
                        op(),
                        LocalReturnCaseRequestV1.Qualify(
                            caseId, Revision(1), Revision(0),
                            ordinaryInspection = LocalReturnOrdinaryInspectionV1(LocalReturnInspectionConditionV1.UNCHANGED, LocalCashEvidenceV1(id(), inspectedAt), inspectedAt.canonicalString()),
                        ),
                    )
                    committed(ep.execute(creds, qualifyCmd))
                    committed(
                        ep.execute(
                            creds,
                            LocalReturnCaseCommandCodecV1.command(
                                op(),
                                LocalReturnCaseRequestV1.Accept(
                                    caseId, Revision(2), qualifyCmd.operationId, Revision(0), Revision(0),
                                    returnId, LocalReturnDispositionV1.INSPECTED_SELLABLE, LocalCashEvidenceV1(id(), now()),
                                ),
                            ),
                        ),
                    )

                    // Post RELEASED stock restoration for 1 unit of SKU-A (11 -> 12, value 44,000 -> 48,000)!
                    val returnStock = assertIs<LocalReturnStockReadResultV1.Original>(
                        LocalReturnStockReadCodecV1.decode(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalReturnStockReadCodecV1.request(LocalReturnStockQueryV1(saleId, caseId, returnId)))).payload,
                        ),
                    )
                    val allocId = returnStock.allocations.single().allocationId
                    committed(
                        ep.execute(
                            creds,
                            LocalReturnStockCodecV1.request(
                                op(),
                                LocalReturnStockRequestV1(
                                    saleId = saleId, caseId = caseId, returnId = returnId,
                                    expectedCaseRevision = returnStock.caseRevision,
                                    expectedDispositionRevision = returnStock.dispositionRevision,
                                    acceptedQuantity = returnStock.acceptedQuantity,
                                    expectedPostedQuantity = returnStock.postedQuantity,
                                    issueId = returnStock.issueId,
                                    expectedIssueRevision = returnStock.issueRevision,
                                    restorationId = id(),
                                    selections = listOf(LocalReturnStockSelectionV1(allocId, qty(unit, 1), LocalReturnStockCustodyV1.RELEASED)),
                                    inspectionEvidence = LocalCashEvidenceV1(id(), now()),
                                ),
                            ),
                        ),
                    )

                    // Verify unknown / other-branch (B2) receipt lookup returns NotAvailable & qualification is refused!
                    val b2ReceiptId = id()
                    val b2PortionId = id()
                    val b2CaseId = id()
                    val b2Lookup = LocalReturnReadCodec.decode(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalReturnReadCodec.request(LocalReturnQueryV1.Receipt(b2ReceiptId)))).payload,
                    )
                    assertIs<LocalReturnReadResultV1.NotAvailable>(b2Lookup, "Other-branch B2 receipt must not fabricate entitlement")
                    committed(
                        ep.execute(
                            creds,
                            LocalReturnCaseCommandCodecV1.command(
                                op(),
                                LocalReturnCaseRequestV1.Record(
                                    b2CaseId,
                                    LocalReturnCaseFactsV1(
                                        LocalReturnClaimFactsV1(b2ReceiptId, b2PortionId, qty(unit, 1), null, now(), "frozen.b07.b2", LocalCashEvidenceV1(id(), now())),
                                        "UNCHANGED", LocalReturnRequestedRemedyV1.REFUND, "Africa/Cairo", LocalReturnClaimReasonV1.CHANGE_OF_MIND,
                                    ),
                                ),
                            ),
                        ),
                    )
                    committed(
                        ep.execute(
                            creds,
                            LocalReturnCaseCommandCodecV1.command(
                                op(),
                                LocalReturnCaseRequestV1.AppendReceiptEvidence(
                                    b2CaseId, Revision(0),
                                    LocalReturnCaseReceiptBindingV1(b2ReceiptId, b2PortionId, qty(unit, 1), LocalCashEvidenceV1(id(), now())),
                                ),
                            ),
                        ),
                    )
                    val b2InspectedAt = now()
                    val b2QualifyCmd = LocalReturnCaseCommandCodecV1.command(
                        op(),
                        LocalReturnCaseRequestV1.Qualify(
                            b2CaseId, Revision(1), Revision(0),
                            ordinaryInspection = LocalReturnOrdinaryInspectionV1(LocalReturnInspectionConditionV1.UNCHANGED, LocalCashEvidenceV1(id(), b2InspectedAt), b2InspectedAt.canonicalString()),
                        ),
                    )
                    val b2QualifyReply = committed(ep.execute(creds, b2QualifyCmd))
                    val b2Qualified = assertIs<LocalReturnCaseResultV1.Applied>(LocalReturnCaseCommandCodecV1.decodeResult(b2QualifyReply.result))
                    assertEquals(LocalReturnCaseStageV1.PENDING, b2Qualified.stage, "Other-branch B2 receipt must stay PENDING (unbound/unaccepted)")
                    val b2AcceptReply = ep.execute(
                        creds,
                        LocalReturnCaseCommandCodecV1.command(
                            op(),
                            LocalReturnCaseRequestV1.Accept(
                                b2CaseId, Revision(2), b2QualifyCmd.operationId, Revision(0), Revision(0),
                                id(), LocalReturnDispositionV1.INSPECTED_SELLABLE, LocalCashEvidenceV1(id(), now()),
                            ),
                        ),
                    )
                    val b2Rejected = assertIs<MutationReply.Recorded>(b2AcceptReply)
                    assertFalse(b2Rejected.committed, "Other-branch B2 receipt return acceptance must be rejected (code=${b2Rejected.code})")
                }

                // 3. Instruct C2 (cashier.b on separate drawer D-B) to pay the cash refund (11,400 minor)!
                exchange.putText(
                    "b07.refund-target",
                    "${saleId.value}|${caseId.value}|${returnId.value}|${originalPaymentId.value}",
                )

                assertEquals("CONVERGED_12", awaitKeyCheckingProcesses(exchange, "client1.b07-converged", c.procC1, c.procC2).decodeToString())
                assertEquals("REFUNDED_AND_CONVERGED_12", awaitKeyCheckingProcesses(exchange, "client2.b07-done", c.procC1, c.procC2).decodeToString())

                exchange.putText("clients.release", "release")
                finishClusterProcesses(root, c.procC1, c.procC2) { keepLogs = true }
                checkNotNull(host).close()

                suspend fun verifyB07Ledger(phase: String) {
                    master.withOwnerClient { ep, creds ->
                        val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload)
                        val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuB))).payload)
                        assertEquals(12L, qA.rows.sumOf { it.onHand.scaled }, "$phase: SKU-A must restore to 12")
                        assertEquals(9L, qB.rows.sumOf { it.onHand.scaled }, "$phase: SKU-B must stay 9")

                        val cA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuA))).payload)
                        val cB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuB))).payload)
                        assertEquals(48_000L, cA.rows.sumOf { it.carryingValue.minor }, "$phase: SKU-A value must restore to 48,000")
                        assertEquals(54_000L, cB.rows.sumOf { it.carryingValue.minor }, "$phase: SKU-B value must stay 54,000")

                        val accepted = assertIs<LocalReturnReadResultV1.AcceptedReturns>(
                            LocalReturnReadCodec.decode(
                                assertIs<ReadReply.Data>(ep.read(creds, LocalReturnReadCodec.request(LocalReturnQueryV1.Accepted(saleId, caseId, returnId)))).payload,
                            ),
                        ).returns.single()
                        assertEquals(money(11_400), accepted.originalPayable, "$phase: return must use original 11,400 snapshot (not new 180 EGP price)")
                        assertEquals(money(11_400), accepted.refunded, "$phase: refunded amount must be 11,400")
                        assertEquals(money(0), accepted.due, "$phase: remaining due must be 0")
                        assertEquals(LocalReturnCompletionStatusV1.COMPLETE, accepted.completionStatus, "$phase: return must be COMPLETE")

                        val receiptAfter = assertIs<LocalReturnReadResultV1.Receipt>(
                            LocalReturnReadCodec.decode(
                                assertIs<ReadReply.Data>(ep.read(creds, LocalReturnReadCodec.request(LocalReturnQueryV1.Receipt(saleId)))).payload,
                            ),
                        )
                        val lineA = receiptAfter.lines.single { it.portionId == portionAId }
                        val lineB = receiptAfter.lines.single { it.portionId == portionBId }
                        assertEquals(0L, lineA.remainingQuantity.scaled, "$phase: SKU-A remaining entitlement must be 0")
                        assertEquals(1L, lineB.remainingQuantity.scaled, "$phase: SKU-B remaining entitlement must be 1")
                        assertEquals(money(11_400), lineB.originalRefundable, "$phase: SKU-B remaining gross must be 11,400")

                        // Original sale snapshot remains immutable (22,800 payable).
                        val paidSale = assertIs<LocalCollectionReadResultV1.PaidSale>(
                            LocalCollectionReadCodec.decode(
                                assertIs<ReadReply.Data>(ep.read(creds, LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(saleId)))).payload,
                            ),
                        ).value
                        assertEquals(money(22_800), paidSale.payable, "$phase: original sale snapshot must remain 22,800")
                    }
                    master.withActorClient("cashier.a", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                        val da = assertIs<LocalCashReadResultV1.Session>(
                            LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashA)))).payload),
                        ).session
                        assertEquals(money(122_800), da.expectedCash, "$phase: original sale drawer D-A must stay 122,800 (zero custody transfer)")
                    }
                    master.withActorClient("cashier.b", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                        val db = assertIs<LocalCashReadResultV1.Session>(
                            LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashB)))).payload),
                        ).session
                        assertEquals(money(88_600), db.expectedCash, "$phase: refund drawer D-B must be 88,600 (100,000 - 11,400)")
                    }
                }

                verifyB07Ledger("pre-reopen")
                master.reopenCold()
                verifyB07Ledger("post-reopen")
            }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            withContext(NonCancellable) {
                runCatching { host?.close() }
                for (proc in listOfNotNull(procC1, procC2)) {
                    if (proc.isAlive) proc.destroyForcibly()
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
            SecurityAction.PURCHASING_READ,
            SecurityAction.CASH_CLOSE,
            SecurityAction.RETURN_RECEIPT_LOOKUP,
            SecurityAction.RETURN_CLAIM,
            SecurityAction.RETURN_ACCEPT,
            SecurityAction.CUSTOMER_RECEIPT_RECORD,
            SecurityAction.REFUND_RECORD,
            SecurityAction.REFUND_RESOLVE,
            SecurityAction.BRANCH_REPORT,
        )
    }
}

@Serializable
internal data class FrozenLanB05B06B07Plan(
    val caseId: String,
    val skuA: String,
    val skuB: String,
    val unitId: String,
    val warehouseId: String,
    val warehouse2Id: String,
    val drawerA: String,
    val drawerB: String,
    val cashA: String,
    val cashB: String,
    val actorA: String,
    val actorB: String,
    val extraId: String = "",
)

/** Independent OS child JVM process for `LAN-B05`, `LAN-B06`, and `LAN-B07` client roles. */
internal object FrozenLanB05B06B07ClientProcess {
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
        Files.createDirectories(
            clientRoot,
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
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
                val plan = Json.decodeFromString(FrozenLanB05B06B07Plan.serializer(), exchange.awaitText("fixtures.plan"))
                val lan = frozenActivePrivateLan()

                val skuA = DomainId(plan.skuA)
                val skuB = DomainId(plan.skuB)
                val unitId = DomainId(plan.unitId)
                val wh1 = DomainId(plan.warehouseId)
                val wh2 = DomainId(plan.warehouse2Id)
                val drawerA = DomainId(plan.drawerA)
                val drawerB = DomainId(plan.drawerB)
                val cashA = DomainId(plan.cashA)
                val cashB = DomainId(plan.cashB)
                val actorA = DomainId(plan.actorA)

                suspend fun openClientBundle(
                    port: Int,
                    firstOpen: Boolean,
                    existingTarget: DesktopClientTargetHandle?,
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
                            actorIntentAction = if (firstOpen) LocalPairedDeviceCredentialJournalAction.ENROLL
                            else LocalPairedDeviceCredentialJournalAction.REOPEN,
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
                    val endpoint = RpcEndpoint(lan.localAddress, port)
                    var connectAttempt = 0
                    var connectWait = 500L
                    val connectErrors = mutableListOf<String>()
                    while (true) {
                        if (connectAttempt > 0) {
                            val before = checkNotNull(heldRpc.original.value)
                            heldRpc.recoverTransport()
                            val recovered = checkNotNull(heldRpc.original.value)
                            check(
                                recovered.identity.copyWireBytes().contentEquals(before.identity.copyWireBytes()) &&
                                    recovered.exactDeviceName == before.exactDeviceName,
                            ) { "Recovered Client identity differs" }
                        }
                        try {
                            heldRpc.connect(endpoint)
                            break
                        } catch (failure: RpcFailure) {
                            connectErrors += "try#${connectAttempt + 1}(kind=${failure.kind},phase=${failure.phase},ev=${failure.executionEvidence},cause=${failure.cause})"
                            if (failure.kind != RpcFailureKind.NotConnected ||
                                failure.phase != RpcFailurePhase.Negotiation ||
                                failure.executionEvidence != RpcExecutionEvidence.NotSent ||
                                ++connectAttempt >= 7
                            ) {
                                val probe = runCatching {
                                    java.net.Socket().use { s ->
                                        s.connect(java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), port), 2_000)
                                        "tcp-ok"
                                    }
                                }.getOrElse { "tcp-err:${it.javaClass.simpleName}:${it.message}" }
                                throw IllegalStateException(
                                    "$caseId/$role connect failed endpoint=$endpoint lan=${lan.interfaceName}/${lan.localAddress} probe=$probe attempts=$connectErrors",
                                    failure,
                                )
                            }
                            delay(connectWait)
                            connectWait = minOf(8_000L, connectWait * 2L)
                        }
                    }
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
                    "LAN-B05" -> {
                        val srcPosRef = LocalStockPositionRef(skuA, wh1, null, StockCustody.RELEASED)
                        val srcPosId = LocalStockRelationalProfileV2.positionKey(srcPosRef.inScope(scope)).id
                        val srcCutRef = LocalRecordReference(LocalRecordKind.STOCK_CUT, srcPosId, parentId = skuA)

                        if (role == "client1") {
                            val b1 = checkNotNull(bundle)
                            val ui1 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                b1.gateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), false),
                            ).session

                            exchange.await("b05.c1-transfer-go")

                            // Read the position page via authorized inventory UI to get the WAREHOUSE_TRANSFER form.
                            val cutPage = assertIs<LocalReadResult.Available>(
                                ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = srcCutRef)),
                            ).page
                            val transferForm = cutPage.forms.single { it.action == LocalAction.WAREHOUSE_TRANSFER }
                            val wh2Ref = assertIs<LocalReferenceResult.Available>(
                                ui1.workflows.references(LocalReferenceQuery(LocalReferenceSource(LocalRecordKind.WAREHOUSE), exactId = wh2)),
                            ).page.choices.single().reference

                            fun buildTransferScalars(form: LocalActionForm, destRef: LocalRecordReference, qtyStr: String, reason: String): List<LocalScalarInput> {
                                val overrides = mapOf(
                                    LocalField.TRANSFER_ID to LocalScalarValue.Identifier(DomainId.random()),
                                    LocalField.SOURCE_EVENT_ID to LocalScalarValue.Identifier(DomainId.random()),
                                    LocalField.DESTINATION_EVENT_ID to LocalScalarValue.Identifier(DomainId.random()),
                                    LocalField.DESTINATION_ID to LocalScalarValue.Reference(destRef),
                                    LocalField.QUANTITY to LocalScalarValue.Decimal(qtyStr),
                                    LocalField.REASON to LocalScalarValue.Text(reason),
                                )
                                return form.fields.filterIsInstance<LocalFormField.Scalar>().mapNotNull { field ->
                                    val v = overrides[field.field] ?: field.initialValue
                                    v?.let { LocalScalarInput(field.field, it) }
                                }
                            }

                            val transferOpId = OperationId.random()
                            val transferIntent = LocalCommandIntent(
                                transferOpId,
                                LocalAction.WAREHOUSE_TRANSFER,
                                transferForm.version,
                                srcCutRef,
                                buildTransferScalars(transferForm, wh2Ref, "3", "lan.rebalance-1"),
                            )
                            val stageRes = ui1.workflows.stage(transferIntent)
                            assertIs<LocalStageResult.Staged>(stageRes, "Expected Staged for WAREHOUSE_TRANSFER, got: $stageRes")

                            // Signal Master to arm its post-commit TCP reply dropper on C1's connection only, then submit.
                            // Master commits durably (whSrc=7, whDst=5), pushes live to C2, and drops C1's reply -> Unresolved!
                            exchange.putText("client1.b05-transfer-armed", transferOpId.value)
                            exchange.await("master.b05-drop-armed")
                            val submitRes = ui1.workflows.submit(transferOpId)
                            assertIs<LocalOperationResult.Unresolved>(
                                submitRes,
                                "Expected LocalOperationResult.Unresolved when Master drops post-commit WAREHOUSE_TRANSFER TCP reply, got: $submitRes",
                            )
                            exchange.putText("client1.b05-unresolved", transferOpId.value)
                            ui1.close()
                            b1.closeAll()
                            bundle = null

                            // Reconnect cleanly, recover exact original operationId (NO duplicate transfer!), acknowledge it!
                            bundle = openClientBundle(tcpPort, firstOpen = false, existingTarget = null)
                            val b2 = checkNotNull(bundle)
                            b2.gateway.retryCleanup()
                            val ui2 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                b2.gateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), true),
                            ).session
                            val recovered = assertIs<LocalOperationResult.Recorded>(ui2.workflows.lookup(transferOpId))
                            assertEquals(LocalRecordedDecision.APPLIED, recovered.decision, recovered.message.english)
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui2.workflows.acknowledgeRecorded(transferOpId))

                            // Invalid variants under separate original operationIds -> all refused with zero effect!
                            val afterCutPage = assertIs<LocalReadResult.Available>(
                                ui2.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = srcCutRef)),
                            ).page
                            val afterForm = afterCutPage.forms.single { it.action == LocalAction.WAREHOUSE_TRANSFER }

                            suspend fun assertInvalidTransferRefused(label: String, destRef: LocalRecordReference, reason: String) {
                                val badOp = OperationId.random()
                                val badIntent = LocalCommandIntent(
                                    badOp,
                                    LocalAction.WAREHOUSE_TRANSFER,
                                    afterForm.version,
                                    srcCutRef,
                                    buildTransferScalars(afterForm, destRef, "1", reason),
                                )
                                when (val staged = ui2.workflows.stage(badIntent)) {
                                    is LocalStageResult.NotStaged -> Unit // Refused cleanly before dispatch
                                    is LocalStageResult.Staged -> {
                                        val res = assertIs<LocalOperationResult.Recorded>(ui2.workflows.submit(badOp))
                                        assertEquals(LocalRecordedDecision.REJECTED, res.decision, "$label must be REJECTED, got ${res.message.english}")
                                        assertIs<LocalAcknowledgementResult.Acknowledged>(ui2.workflows.acknowledgeRecorded(badOp))
                                    }
                                    else -> fail("$label unexpected stage result: $staged")
                                }
                            }

                            assertInvalidTransferRefused("source-equals-dest", LocalRecordReference(LocalRecordKind.WAREHOUSE, wh1, revision = wh2Ref.revision), "lan.rebalance-bad-same")
                            assertInvalidTransferRefused("blank-reason", wh2Ref, "   ")
                            assertInvalidTransferRefused("unknown-cross-branch-dest", LocalRecordReference(LocalRecordKind.WAREHOUSE, DomainId.random(), revision = wh2Ref.revision), "lan.rebalance-bad-wh")

                            exchange.putText("client1.b05-done", "TRANSFERRED_RECOVERED_AND_INVALID_REFUSED")
                            exchange.await("clients.release")
                            assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
                        } else {
                            // client2: quantity-only observer (NO INVENTORY_COST_READ!)
                            val b = checkNotNull(bundle)
                            val ui2 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                b.gateway.signIn("cashier.b", CASHIER_PASSWORD.toCharArray(), false),
                            ).session

                            // Observe live automatic convergence on SKU-T multi-warehouse view ([10, 2] -> [7, 5]) without manual Refresh!
                            coroutineScope {
                                launch {
                                    observeLiveMultiWarehouseSku(
                                        role = "client2",
                                        session = ui2,
                                        skuId = skuA,
                                        expectedInitialSorted = listOf("10", "2"),
                                        expectedAfterSorted = listOf("5", "7"),
                                        onInitial = { exchange.putText("client2.b05-initial-ready", "ready") },
                                        onConverged = { },
                                    )
                                }.join()
                            }
                            // Verify exact whSrc=7 and whDst=5 on SKU quantity page AND verify cost view is denied!
                            val skuPage = assertIs<LocalReadResult.Available>(
                                ui2.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA))),
                            ).page
                            val qtyValues = skuPage.records.mapNotNull { rec ->
                                rec.values.firstOrNull { it.label.english == "On hand" }?.value?.english?.substringBefore(" ")?.trim()
                            }.sorted()
                            assertEquals(listOf("5", "7"), qtyValues, "Expected whSrc=7 and whDst=5 in C2 inventory page, got $qtyValues")

                            val costRead = ui2.workflows.read(
                                LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA), inventory = LocalInventorySection.COSTS),
                            )
                            assertFalse(costRead is LocalReadResult.Available, "Quantity-only C2 must NOT access cost views, got: $costRead")

                            exchange.putText("client2.b05-converged", "CONVERGED_7_5_NO_COST_LEAK")
                            exchange.await("clients.release")
                            assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
                        }
                    }

                    "LAN-B06" -> {
                        val b = checkNotNull(bundle)
                        val login = if (role == "client1") "cashier.a" else "cashier.b"
                        val ui = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                            b.gateway.signIn(login, CASHIER_PASSWORD.toCharArray(), false),
                        ).session

                        // Both C1 and C2 hold live SKU-A views and automatically converge 12 -> 15 with ZERO manual Refresh!
                        coroutineScope {
                            launch {
                                frozenObserveLiveSku(
                                    role = role,
                                    session = ui,
                                    skuId = skuA,
                                    expectedInitial = "12",
                                    expectedAfter = "15",
                                    onInitial = { exchange.putText("$role.b06-initial-12", "12") },
                                    onConverged = { },
                                )
                            }.join()
                        }
                        val skuBPage = assertIs<LocalReadResult.Available>(
                            ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuB))),
                        ).page
                        assertEquals("10", frozenOnHandFromStockPage(skuBPage), "$role: SKU-B must remain 10")
                        val costRead = ui.workflows.read(
                            LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA), inventory = LocalInventorySection.COSTS),
                        )
                        assertFalse(costRead is LocalReadResult.Available, "$role must NOT access cost views")

                        exchange.putText("$role.b06-converged", "CONVERGED_15_10")
                        exchange.await("clients.release")
                        assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
                    }

                    "LAN-B07" -> {
                        if (role == "client1") {
                            val b1 = checkNotNull(bundle)
                            val ui1 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                b1.gateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), false),
                            ).session
                            frozenOpenCashDrawerViaUi(ui1, drawerA, cashA)

                            // Execute full settled F-RETAIL cash sale on C1 (A: 12->11, B: 10->9, D-A: 122,800).
                            val saleOutcome = frozenExecuteRetailSaleViaUi(ui1, actorA, skuA, skuB)
                            val orderDetail = assertIs<LocalReadResult.Available>(
                                ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, DomainId(saleOutcome.orderId)))),
                            ).page
                            val lineRecords = orderDetail.records.filter { it.reference.kind == LocalRecordKind.ORDER_LINE }
                            val portionA = lineRecords.single { r -> r.values.any { it.value.english == skuA.value } }.reference.id
                            val portionB = lineRecords.single { r -> r.values.any { it.value.english == skuB.value } }.reference.id
                            exchange.putText("client1.b07-portions", "${portionA.value}|${portionB.value}")
                            exchange.putText(
                                "client1.b07-sale-done",
                                Json.encodeToString(FrozenLanB01SaleOutcome.serializer(), saleOutcome),
                            )

                            // Automatically observe SKU-A live convergence 11 -> 12 when return stock is restored!
                            coroutineScope {
                                launch {
                                    frozenObserveLiveSku(
                                        role = "client1",
                                        session = ui1,
                                        skuId = skuA,
                                        expectedInitial = "11",
                                        expectedAfter = "12",
                                        onInitial = { exchange.putText("client1.b07-watching-11", "11") },
                                        onConverged = { exchange.putText("client1.b07-converged", "CONVERGED_12") },
                                    )
                                }.join()
                            }

                            exchange.await("clients.release")
                            assertEquals(LocalSessionEndResult.REVOKED, ui1.logout())
                        } else {
                            // client2 (cashier.b on separate drawer D-B): watch SKU-A 11 -> 12 AND pay the cash refund!
                            val b2 = checkNotNull(bundle)
                            val ui2 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                b2.gateway.signIn("cashier.b", CASHIER_PASSWORD.toCharArray(), false),
                            ).session
                            frozenOpenCashDrawerViaUi(ui2, drawerB, cashB)
                            exchange.await("client1.b07-sale-done")

                            coroutineScope {
                                launch {
                                    frozenObserveLiveSku(
                                        role = "client2",
                                        session = ui2,
                                        skuId = skuA,
                                        expectedInitial = "11",
                                        expectedAfter = "12",
                                        onInitial = { exchange.putText("client2.b07-watching-11", "11") },
                                        onConverged = { },
                                    )
                                }.join()
                            }

                            val parts = exchange.awaitText("b07.refund-target").split("|")
                            val saleId = DomainId(parts[0])
                            val caseId = DomainId(parts[1])
                            val returnId = DomainId(parts[2])
                            val origPaymentId = DomainId(parts[3])

                            // Pay the physical cash refund via genuine retailPhysical on C2's separate drawer D-B!
                            val refundPrep = assertIs<LocalRetailPhysicalReply.Prepared>(
                                ui2.retailPhysical.prepare(LocalRetailPhysicalRequest.Refund(saleId, caseId, returnId, origPaymentId)),
                            ).value
                            val refundOp = assertIs<LocalRetailPhysicalReply.Staged>(ui2.retailPhysical.stage(refundPrep)).value.operationId
                            val lifetime = LocalRetailPhysicalLifetime()
                            try {
                                val startReply = ui2.retailPhysical.start(refundOp, lifetime)
                                val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(
                                    startReply,
                                    "Expected Instruction for LAN-B07 refund start, got: $startReply",
                                ).value
                                val recOp = instruction.display.recordingOperationId
                                assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                                    instruction.capture(LocalRetailObservation.CashPaid(LocalRetailEvidence(DomainId.random(), UtcInstant(Clock.System.now())))),
                                )
                                withTimeout(90_000L) {
                                    while (true) {
                                        val prog = ui2.retailPhysical.recover(recOp)
                                        if (prog is LocalRetailPhysicalReply.Progress && prog.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                                        delay(100)
                                    }
                                }
                                val applyPrep = assertIs<LocalRetailPhysicalReply.Prepared>(
                                    ui2.retailPhysical.prepare(LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL)),
                                ).value
                                val applyOp = assertIs<LocalRetailPhysicalReply.Staged>(ui2.retailPhysical.stage(applyPrep)).value.operationId
                                val applyProg = assertIs<LocalRetailPhysicalReply.Progress>(ui2.retailPhysical.continueSql(applyOp)).value
                                assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, applyProg.state, "Refund must be FINANCIALLY_APPLIED")
                                assertIs<LocalAcknowledgementResult.Acknowledged>(ui2.workflows.acknowledgeRecorded(refundOp))
                                assertIs<LocalAcknowledgementResult.Acknowledged>(ui2.workflows.acknowledgeRecorded(applyOp))
                            } finally {
                                lifetime.deny()
                            }

                            exchange.putText("client2.b07-done", "REFUNDED_AND_CONVERGED_12")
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

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun observeLiveMultiWarehouseSku(
        role: String,
        session: BranchUiSession,
        skuId: DomainId,
        expectedInitialSorted: List<String>,
        expectedAfterSorted: List<String>,
        onInitial: () -> Unit,
        onConverged: () -> Unit,
    ) {
        assertIs<LocalWorkflowLiveViews>(session.workflows, "$role missing LocalWorkflowLiveViews")
        val uiExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "lan-b05-$role-ui").apply { isDaemon = true }
        }
        val uiDispatcher = uiExecutor.asCoroutineDispatcher()
        Dispatchers.setMain(uiDispatcher)
        val controllerScope = CoroutineScope(SupervisorJob() + uiDispatcher)
        var runtime: UkkeraRuntime? = null
        var controller: LocalWorkflowController? = null
        try {
            val borrowedSession = object : BranchUiSession by session {
                override fun close() = Unit
            }
            val signInGateway = object : BranchUiGateway {
                override val configured: Boolean = true
                override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                    SignInResult.Authenticated(borrowedSession)
            }
            val appRuntime = UkkeraRuntime(
                AppDependencies(
                    branchGateway = signInGateway,
                    platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                ),
            )
            runtime = appRuntime
            withContext(uiDispatcher) {
                appRuntime.openSignIn(false, appRuntime.navigator.token())
                appRuntime.signIn(borrowedSession.display.actorName, charArrayOf('x'), appRuntime.navigator.token())
                val liveController = LocalWorkflowController(
                    appRuntime,
                    borrowedSession,
                    appRuntime.navigator.token(),
                    controllerScope,
                )
                controller = liveController
                liveController.activate(
                    LocalWorkflow.INVENTORY,
                    LocalRecordReference(LocalRecordKind.SKU, skuId),
                )
            }
            val activeController = checkNotNull(controller)
            var initialSignaled = false
            activeController.state.collect { uiState ->
                uiState.readProblem?.let { problem ->
                    error("$role production LocalWorkflowController read failed: $problem")
                }
                val page = uiState.page ?: return@collect
                val qtys = page.records.mapNotNull { rec ->
                    rec.values.firstOrNull { it.label.english == "On hand" }?.value?.english?.substringBefore(" ")?.trim()
                }.sorted()
                if (!initialSignaled) {
                    check(qtys == expectedInitialSorted) {
                        "$role initial displayed quantities for $skuId: expected $expectedInitialSorted, got $qtys"
                    }
                    initialSignaled = true
                    onInitial()
                } else if (qtys == expectedAfterSorted) {
                    onConverged()
                    currentCoroutineContext().cancel()
                }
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
}
