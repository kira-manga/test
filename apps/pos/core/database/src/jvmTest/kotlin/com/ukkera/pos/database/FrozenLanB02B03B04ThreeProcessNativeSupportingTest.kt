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
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient
import com.ukkera.pos.sales.FoodCollectionStatus
import com.ukkera.pos.sales.FoodPreparationStatus
import com.ukkera.pos.sales.FoodStationDeliveryMode
import com.ukkera.pos.sales.FoodStationStatus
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
import kotlinx.coroutines.flow.first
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
 * `LAN-B02`, `LAN-B03`, and `LAN-B04` with fixtures `F-BASE`, `F-SUPERMARKET`, `F-RESTAURANT`,
 * and `F-CAFE` from `qa/pos/designs/lan-master-client-v1/{cases,fixtures}.json` (under #223 / #59).
 * Frozen design files are untouched.
 *
 * Architecture:
 * - Three independent OS JVM processes per test (Master JVM + Child JVM `client1` + Child JVM `client2`,
 *   asserting three distinct OS PIDs), three separate protected storage roots, and three separate
 *   native/SDK key owners communicating over real OS loopback TCP sockets (`127.0.0.1`) beneath
 *   official P2pKit `RpcHost`/`RpcClient` (authenticated-v2 identity, Noise encryption, framing, RPC).
 * - Uses genuine `DesktopOriginalRpcHostOwner`, `LocalOriginalRpcClientOwner`,
 *   `DesktopPairedDeviceClientCredentials`, `LocalEndpointBranchGateway`, `LocalWorkflowController`,
 *   `DesktopLocalBranchRuntime`, and `AndroidSelfOwnedMasterService` over real Room/SQLite.
 */
class FrozenLanB02B03B04ThreeProcessNativeSupportingTest {
    private val effectiveFrom = UtcInstant.parseCanonical("2026-01-01T00:00:00Z")

    private fun id(): DomainId = DomainId.random()
    private fun op(): OperationId = OperationId.random()
    private fun money(minor: Long): Money = Money(Currency.EGP, minor)
    private fun qty(unit: DomainId, scaled: Long, scale: Int = 0): Quantity = Quantity(unit, scaled, scale)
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
            "-cp",
            testClasspath(),
            FrozenLanB02B03B04ClientProcess::class.java.name,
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
        init {
            Files.createDirectories(
                root,
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
            )
        }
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

        fun ownerAccount(
            actor: DomainId,
            devices: Set<DomainId>,
            kitchenTargetStations: Set<DomainId>? = null,
        ): LocalAccountProvisioning {
            val grants = MASTER_ACTIONS.flatMap { action ->
                val verbs = if (action in MASTER_ADMIN_ACTIONS) {
                    listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER)
                } else {
                    listOf(PermissionVerb.PERFORM)
                }
                verbs.mapNotNull { verb ->
                    if (action == SecurityAction.KITCHEN_TASK && kitchenTargetStations == null) return@mapNotNull null
                    PermissionGrant(
                        Permission(action, verb),
                        coordinates.scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                        OwnerAccess.OWN_ONLY,
                        actor,
                        targetIds = if (action == SecurityAction.KITCHEN_TASK) kitchenTargetStations else null,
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
            kitchenTargetStations: Set<DomainId>? = null,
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
                    targetIds = if (action == SecurityAction.KITCHEN_TASK) kitchenTargetStations else null,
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

        suspend fun installAndOpen(label: String, ownerKitchenTargetStations: Set<DomainId>? = null) {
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
            val context = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile)).context
            val installing = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(factory.forOriginalInstallation(context)).service
            val owner = ownerAccount(coordinates.firstActorId, setOf(coordinates.deviceId), ownerKitchenTargetStations)
            val definition = installing.prepareOriginalDefinition(owner, Revision(1))
            var outcome = installing.installOriginal(
                definition.definition,
                HEAD_LOGIN,
                HEAD_PASSWORD.toCharArray(),
                MASTER_PASSWORD.toCharArray(),
            )
            if (outcome == LocalMasterInstallationOutcome.AcknowledgementPending) {
                outcome = installing.resumeOriginalAcknowledgement()
            }
            assertIs<LocalMasterInstallationOutcome.Installed>(outcome)
            assertTrue(installing.quiesceAndClose())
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
            val original = service.originalLocalClient()
            val policyAction = retryOnBusyAuthority("prepare policy") { original.prepareEmployeePolicy(id(), nextPolicy) }
            val approval = retryOnBusyAuthority("approve policy") {
                original.approveEmployeePolicy(policyAction, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("activate policy") { original.activateEmployeePolicy(approval, nextPolicy) }
        }

        suspend fun openOperational() {
            val ctx = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile)).context
            publications = retryOnBusyAuthority("read publications") { ctx.readOriginalBusinessPublications() }
            val verifier = NativeCompanyPublicationSignatureVerifier(publications.trust)
            val storage = DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile))
            val physical = checkNotNull(DesktopOriginalPhysicalJournalExecutionGate.create(factory.owner, storage))
            val registry = LocalBranchCommerceRegistry(
                verifier,
                LocalCatalogReturnPolicySource(verifier),
                UnavailableSalesRecordingCapacity,
                UnavailableSalesPhysicalRecordingCapacityV2,
                retailParticipants = physical,
                nativePublications = publications,
            )
            val res = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
                factory.fromOriginalContext(
                    ctx,
                    registry.commands,
                    registry.reads,
                    physical,
                    registry.nativeOriginalImports,
                    registry.stockProjection,
                    registry.historyProducer,
                ),
            )
            opened = res.service
            service = res.service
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

        suspend fun enrollEmployee(account: LocalAccountProvisioning, password: String) {
            val original = service.originalLocalClient()
            val reqId = id()
            val prepared = retryOnBusyAuthority("prepare employee ${account.login.value}") {
                original.prepareEmployeeEnrollment(reqId, account, true)
            }
            val approved = retryOnBusyAuthority("approve employee ${account.login.value}") {
                original.approveEmployeeEnrollment(prepared, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("provision employee ${account.login.value}") {
                approved.provisionAccount(reqId, account, password.toCharArray())
            }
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

        suspend fun publishSignedFoodRecipe(recipe: LocalPublishedFoodRecipeV1): LocalSignedFoodRecipeV1 {
            val proposal = CompanyBusinessPublicationProposal(
                recipe.company, CompanyBusinessPublicationKind.FOOD_RECIPE_V1,
                recipe.publicationId, recipe.recipeId, LocalFoodConfigurationCodecV1.canonicalPublication(recipe),
            )
            val prepared = retryOnBusyAuthority("prepare recipe") { publications.prepare(proposal) }
            val reviewed = retryOnBusyAuthority("review recipe") { publications.review(prepared.originalActionId) }
            val output = retryOnBusyAuthority("approve recipe") {
                publications.approve(reviewed, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            return output.readNativeCompanyFoodRecipe()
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
    ): ByteArray = withTimeout(420_000L) {
        while (true) {
            exchange.read(key)?.let { return@withTimeout it }
            listOf("client1" to procC1, "client2" to procC2).forEach { (name, proc) ->
                if (!proc.isAlive) {
                    val tails = listOf("client1", "client2").joinToString("\n") { peer ->
                        val logFile = activeLogRoot?.resolve("$peer.log")
                        val tail = if (logFile != null && Files.isRegularFile(logFile)) Files.readString(logFile).takeLast(2000) else "(no log)"
                        "--- $peer.log ---\n$tail"
                    }
                    error("$name exited early (${proc.exitValue()}) while waiting for '$key':\n$tails")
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
        actorAActions: Set<SecurityAction>,
        actorBActions: Set<SecurityAction>,
        actorAKitchenStations: Set<DomainId>? = null,
        actorBKitchenStations: Set<DomainId>? = null,
        ownerKitchenTargetStations: Set<DomainId>? = null,
    ): ClusterContext {
        activeLogRoot = root
        master.installAndOpen(label, ownerKitchenTargetStations)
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
        val pidC1 = awaitKeyCheckingProcesses(exchange, "client1.pid", procC1, procC2).decodeToString().toLong()
        val pidC2 = awaitKeyCheckingProcesses(exchange, "client2.pid", procC1, procC2).decodeToString().toLong()
        assertEquals(3, setOf(masterPid, pidC1, pidC2).size, "Expected 3 distinct OS PIDs: M=$masterPid C1=$pidC1 C2=$pidC2")

        val devices = mutableMapOf<String, DomainId>()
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
            devices[role] = sdk.target.admission.deviceId
        }

        val actorM = master.coordinates.firstActorId
        val actorA = id()
        val actorB = id()
        val devC1 = checkNotNull(devices["client1"])
        val devC2 = checkNotNull(devices["client2"])
        val allAdmittedDevices = setOf(master.coordinates.deviceId, devC1, devC2)

        master.enrollEmployee(
            master.employeeAccount(actorA, "cashier.a", allAdmittedDevices, actorAActions, actorAKitchenStations),
            CASHIER_PASSWORD,
        )
        master.enrollEmployee(
            master.employeeAccount(actorB, "cashier.b", allAdmittedDevices, actorBActions, actorBKitchenStations),
            CASHIER_PASSWORD,
        )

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

    private suspend fun collectFoodCashOnMasterUi(
        master: MasterNode,
        cashId: DomainId,
        orderId: DomainId,
        expectedGross: Money,
    ): Pair<DomainId, DomainId> {
        val ui = assertIs<SignInResult.Authenticated<BranchUiSession>>(
            checkNotNull(master.runtime).branchGateway.signIn(MASTER_LOGIN, MASTER_PASSWORD.toCharArray(), true),
        ).session
        try {
            val detail = master.withOwnerClient { ep, creds ->
                checkNotNull(
                    LocalFoodReadCodecV1.result(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderId)))).payload,
                    ).detail,
                )
            }
            assertEquals(expectedGross, detail.originalQuotedTotal)
            val ownCash = master.withOwnerClient { ep, creds ->
                assertIs<LocalCashReadResultV1.OwnCash>(
                    LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                ).session!!
            }
            val collectionId = id()
            master.withOwnerClient { ep, creds ->
                committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Financial(
                                LocalFoodFinancialRequestV1.BeginCollection(orderId, detail.summary.revision, collectionId, cashId, ownCash.revision),
                            ),
                        ),
                    ),
                )
            }

            suspend fun stagePhysical(req: LocalRetailPhysicalRequest): OperationId {
                val prep = assertIs<LocalRetailPhysicalReply.Prepared>(ui.retailPhysical.prepare(req)).value
                return assertIs<LocalRetailPhysicalReply.Staged>(ui.retailPhysical.stage(prep)).value.operationId
            }

            val startOp = stagePhysical(LocalRetailPhysicalRequest.Payment(collectionId, subject = LocalPaymentSubject.FOOD))
            val lifetime = LocalRetailPhysicalLifetime()
            try {
                val instr = assertIs<LocalRetailPhysicalReply.Instruction>(ui.retailPhysical.start(startOp, lifetime)).value
                assertEquals(expectedGross, instr.display.amount)
                val recOp = instr.display.recordingOperationId
                assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                    instr.capture(LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), now()), expectedGross, money(0))),
                )
                withTimeout(90_000L) {
                    while (true) {
                        val prog = ui.retailPhysical.recoverFood(recOp)
                        if (prog is LocalRetailPhysicalReply.Progress && prog.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                        delay(100)
                    }
                }
                val applyOp = stagePhysical(LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL, LocalPaymentSubject.FOOD))
                val appliedProg = assertIs<LocalRetailPhysicalReply.Progress>(ui.retailPhysical.continueSql(applyOp)).value
                assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, appliedProg.state)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(startOp))
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(applyOp))
            } finally {
                lifetime.deny()
            }

            val saleId = id()
            master.withOwnerClient { ep, creds ->
                val colView = assertIs<LocalFoodFinancialReadResultV1.Collection>(
                    LocalFoodFinancialReadCodecV1.result(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalFoodFinancialReadCodecV1.read(LocalFoodFinancialQueryV1.Collection(collectionId)))).payload,
                    ),
                ).value
                assertEquals(expectedGross, colView.collected)
                committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Financial(
                                LocalFoodFinancialRequestV1.FinalizePaid(collectionId, colView.collectionDomainRevision, saleId),
                            ),
                        ),
                    ),
                )
                val finalized = assertIs<LocalFoodFinancialReadResultV1.Collection>(
                    LocalFoodFinancialReadCodecV1.result(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalFoodFinancialReadCodecV1.read(LocalFoodFinancialQueryV1.Collection(collectionId)))).payload,
                    ),
                ).value
                assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, finalized.status)
            }
            return collectionId to saleId
        } finally {
            ui.close()
        }
    }

    /**
     * Frozen `LAN-B02` (`F-SUPERMARKET`):
     * - Weighted SKU (`decimalScale=6`, exact barcode `0012345000012` with leading zeros preserved),
     *   initial `10.000000 kg` @ `40 EGP/kg` (`40,000` minor), `80 EGP/kg` + `14%` tax.
     * - `C1` scans exact barcode `0012345000012` via supermarket UI (`LocalWorkflow.CHECKOUT`),
     *   verifies invalid inputs (`12345000012` stripped zeros, malformed barcode, `0`, `-1.250000`,
     *   `1.2500001` 7th fractional digit) are rejected with zero effects, then sells `1.250000 kg`
     *   for `11,400` cash (`net=10,000`, `tax=1,400`, `gross=11,400`, `cost=5,000`).
     * - `C2` automatically converges via live `readUpdates` (`10.000000 kg` -> `8.750000 kg`) without
     *   manual Refresh, with zero cost leakage; `M` verifies `8.750000 kg / 35,000` carrying value and
     *   `drawerA = 111,400` (`drawerB = 100,000`), preserved across cold Master reopen.
     */
    @Test
    fun frozenLanB02WeightedSupermarketScanAndPrecisePropagation(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-b02-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client1"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client2"))
        val exchange = LanFixtureExchange(root.resolve("exchange"), 420_000L)
        val master = MasterNode(root.resolve("master"))
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var rpcHost: DesktopOriginalRpcHostOwner? = null
        var procC1: Process? = null
        var procC2: Process? = null
        try {
            val c = startThreeProcessCluster(
                caseId = "LAN-B02",
                label = "LAN-B02",
                root = root,
                exchange = exchange,
                master = master,
                appScope = appScope,
                actorAActions = CASHIER_RETAIL_ACTIONS,
                actorBActions = CASHIER_RETAIL_ACTIONS,
            )
            procC1 = c.procC1
            procC2 = c.procC2

            val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
            val kgUnit = id()
            val wh = id()
            val skuWeight = id()
            val drawerM = id(); val cashM = id()
            val drawerA = id(); val cashA = id()
            val drawerB = id(); val cashB = id()
            val exactBarcode = "0012345000012"

            val signedActivity = retryOnBusyAuthority("approve activity") {
                val p = LocalPublishedCompanyActivityProfileV1(
                    company, id(), id(), Revision(1), setOf(LocalSalesActivity.SUPERMARKET),
                ).toNativeCompanyActivityProposal()
                val prep = retryOnBusyAuthority("prepare activity") { master.publications.prepare(p) }
                val rev = retryOnBusyAuthority("review activity") { master.publications.review(prep.originalActionId) }
                master.publications.approve(rev, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }.readNativeCompanyActivityProfile()

            val signedSku = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), skuWeight, id(), Revision(1), Revision(0),
                    LocalNamesV1("Weighted Cheese KG", "جبنة بالوزن"), "SMKT-KG-1",
                    listOf(exactBarcode), kgUnit, 6, LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL,
                    false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, qty(kgUnit, 1_000_000L, 6), effectiveFrom = effectiveFrom,
                            unitPrice = UnitPrice.parse(Currency.EGP, "80"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(kgUnit, Code.exact("KG"), UnitDimension.MASS, 6)),
                ),
            )

            master.withOwnerClient { ep, creds ->
                committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "lan.b02.init")))
                committed(
                    ep.execute(
                        creds,
                        LocalBranchActivityCodecV1.activateInitial(
                            op(),
                            LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)),
                        ),
                    ),
                )
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSku)))))
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Supermarket WH", "مخزن السوبرماركت"), true))))))
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, wh, true))))))

                val basis = id(); val alloc = id()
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
                                        listOf(LocalApprovedStockLineV1(alloc, skuWeight, wh, qty(kgUnit, 10_000_000L, 6), money(40_000), false)),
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
                                id(), basis, Revision(0), listOf(LocalStockItemVersion(skuWeight, null)),
                                listOf(LocalGoodsReceiptLine(id(), alloc, id(), skuWeight, wh, qty(kgUnit, 10_000_000L, 6), null, null, null, LocalReceiptDisposition.RELEASED, money(40_000))),
                                "lan.b02.opening",
                            ),
                        ),
                    ),
                )
                for ((dr, actor) in listOf(drawerM to c.actorM, drawerA to c.actorA, drawerB to c.actorB)) {
                    committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(dr, "Drawer ${dr.value.take(6)}", Currency.EGP))))
                    committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(actor))))
                }
                committed(
                    ep.execute(
                        creds,
                        LocalSalesCommands.cash(
                            op(),
                            LocalCashRequestV1.Open(cashM, drawerM, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 1, 2)), id(), money(100_000), LocalCashEvidenceV1(id(), effectiveFrom)),
                        ),
                    ),
                )
            }

            exchange.putText(
                "fixtures.plan",
                Json.encodeToString(
                    FrozenLanB02B03B04Plan.serializer(),
                    FrozenLanB02B03B04Plan(
                        skuPrimary = skuWeight.value,
                        barcode = exactBarcode,
                        drawerA = drawerA.value,
                        drawerB = drawerB.value,
                        cashA = cashA.value,
                        cashB = cashB.value,
                        actorA = c.actorA.value,
                    ),
                ),
            )
            rpcHost = c.startHost()

            // Wait for C2 live subscription at 10.000000 kg before C1 executes the scan + invalid probes + sale.
            awaitKeyCheckingProcesses(exchange, "client2.b02-initial-ready", c.procC1, c.procC2)
            exchange.putText("b02.c1-go", "go")

            val c1Result = awaitKeyCheckingProcesses(exchange, "client1.b02-done", c.procC1, c.procC2).decodeToString()
            assertEquals("B02_SCAN_INVALID_REJECTED_AND_SOLD", c1Result)
            val c2Result = awaitKeyCheckingProcesses(exchange, "client2.b02-converged", c.procC1, c.procC2).decodeToString()
            assertEquals("B02_CONVERGED_8_750000_NO_COST_LEAK", c2Result)

            suspend fun assertSupermarketLedgers(stage: String) {
                master.withOwnerClient { ep, creds ->
                    val q = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuWeight))).payload)
                    val row = q.rows.single { it.position.warehouseId == wh }
                    assertEquals(qty(kgUnit, 8_750_000L, 6), row.onHand, "$stage: remaining stock must be 8.750000 kg")
                    assertEquals(qty(kgUnit, 0L, 6), row.reserved, "$stage: reserved must be 0")

                    val costs = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuWeight))).payload)
                    assertEquals(money(35_000), costs.rows.single().carryingValue, "$stage: remaining carrying value must be 35,000 minor")

                    val skuPage = LocalConfigurationCodec.decodePage(
                        assertIs<ReadReply.Data>(
                            ep.read(creds, ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, barcode = exactBarcode, limit = 1)))),
                        ).payload,
                    )
                    assertEquals(listOf(skuWeight), skuPage.items.map { it.id }, "$stage: exact barcode must match skuWeight")
                    val detail = assertIs<LocalConfigurationDetailV1.Sku>(skuPage.detail)
                    assertEquals(listOf(exactBarcode), detail.barcodes, "$stage: leading zeros must be unchanged")

                    val strippedPage = LocalConfigurationCodec.decodePage(
                        assertIs<ReadReply.Data>(
                            ep.read(creds, ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, barcode = "12345000012", limit = 1)))),
                        ).payload,
                    )
                    assertTrue(strippedPage.items.isEmpty(), "$stage: stripped leading-zero barcode must NOT coerce or match")

                    val cashMView = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(100_000), cashMView.expectedCash, "$stage: M drawer must stay 100,000")
                }
                master.withActorClient("cashier.a", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                    val cashAView = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(111_400), cashAView.expectedCash, "$stage: C1 origin drawer must be 111,400")
                }
                master.withActorClient("cashier.b", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                    val cashBView = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(100_000), cashBView.expectedCash, "$stage: C2 drawer must stay 100,000")
                }
            }

            exchange.putText("clients.release", "done")
            finishClusterProcesses(root, procC1, procC2) { }
            rpcHost.close()
            rpcHost = null

            assertSupermarketLedgers("before-cold-reopen")
            master.reopenCold()
            assertSupermarketLedgers("after-cold-reopen")
        } finally {
            procC1?.destroyForcibly()
            procC2?.destroyForcibly()
            runCatching { rpcHost?.close() }
            withContext(NonCancellable) { master.close() }
            appScope.cancel()
            runCatching { root.toFile().deleteRecursively() }
        }
    }

    /**
     * Frozen `LAN-B03` (`F-RESTAURANT`):
     * - Two-station burger recipe (`grill` = `K1` on `C1`, `assembly` = `K2` on `C2`), `bread=10` @ `5 EGP`,
     *   `meat=1,500 g` @ `0.04 EGP/g`, `drawer=100,000`.
     * - `C1` (`K1`) and `C2` (`K2`) connect simultaneously over real TCP to their separate permitted station
     *   boards (`LocalWorkflow.KITCHEN` live `readUpdates`, zero manual Refresh) and verify cross-station denial.
     * - `M` sends 2 burger portions -> 2 portions / 4 station tasks, `bread=8 / 4,000`, `meat=1,200 g / 4,800`,
     *   `issued_cost=2,200`, `cash_delta=0`.
     * - `C1` starts & readies `portion1` on `grill` while `C2` leaves `portion1` `QUEUED` -> `M` observes
     *   `portion1` is `PREPARING` (started, NOT `READY`). Once `C2` starts & readies `portion1` on `assembly`,
     *   `M` observes `portion1` is `READY`. Both complete `portion2`.
     * - `M` collects `22,800` cash (`net=20,000`, `tax=2,800`, `gross=22,800`, `drawer=122,800`), `bread=8` and
     *   `meat=1,200 g` unchanged (`additional_issue=0`), preserved across cold Master reopen.
     */
    @Test
    fun frozenLanB03RestaurantSendTwoSimultaneousStationsAndCollection(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-b03-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client1"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client2"))
        val exchange = LanFixtureExchange(root.resolve("exchange"), 420_000L)
        val master = MasterNode(root.resolve("master"))
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var rpcHost: DesktopOriginalRpcHostOwner? = null
        var procC1: Process? = null
        var procC2: Process? = null
        try {
            val stationGrill = id()
            val stationAssembly = id()
            val c = startThreeProcessCluster(
                caseId = "LAN-B03",
                label = "LAN-B03",
                root = root,
                exchange = exchange,
                master = master,
                appScope = appScope,
                actorAActions = setOf(SecurityAction.KITCHEN_TASK, SecurityAction.OPERATION_RESULT_RECOVERY),
                actorBActions = setOf(SecurityAction.KITCHEN_TASK, SecurityAction.OPERATION_RESULT_RECOVERY),
                actorAKitchenStations = setOf(stationGrill),
                actorBKitchenStations = setOf(stationAssembly),
                ownerKitchenTargetStations = setOf(stationGrill, stationAssembly),
            )
            procC1 = c.procC1
            procC2 = c.procC2

            val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
            val eachUnit = id()
            val gramUnit = id()
            val wh = id()
            val skuBread = id()
            val skuMeat = id()
            val skuBurger = id()
            val recipeId = id()
            val choiceId = id()
            val routeKeyGrill = id()
            val routeKeyAssembly = id()
            val drawerM = id(); val cashM = id()

            val signedActivity = retryOnBusyAuthority("approve activity") {
                val p = LocalPublishedCompanyActivityProfileV1(
                    company, id(), id(), Revision(1), setOf(LocalSalesActivity.RESTAURANT),
                ).toNativeCompanyActivityProposal()
                val prep = retryOnBusyAuthority("prepare activity") { master.publications.prepare(p) }
                val rev = retryOnBusyAuthority("review activity") { master.publications.review(prep.originalActionId) }
                master.publications.approve(rev, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }.readNativeCompanyActivityProfile()

            val signedBread = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), skuBread, id(), Revision(1), Revision(1),
                    LocalNamesV1("Burger Bread", "خبز برجر"), "ING-BREAD", emptyList(), eachUnit, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, false, true, emptyList(),
                    emptyList(), unitDefinitions = listOf(CatalogUnit(eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0)),
                ),
            )
            val signedMeat = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), skuMeat, id(), Revision(1), Revision(1),
                    LocalNamesV1("Burger Meat G", "لحم برجر"), "ING-MEAT", emptyList(), gramUnit, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, false, true, emptyList(),
                    emptyList(), unitDefinitions = listOf(CatalogUnit(gramUnit, Code.exact("G"), UnitDimension.MASS, 0)),
                ),
            )
            val signedBurger = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), skuBurger, id(), Revision(1), Revision(1),
                    LocalNamesV1("Synthetic Burger", "برجر"), "FOOD-BURGER", emptyList(), eachUnit, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.MADE_TO_ORDER, false, false, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), "DINE_IN", 0, qty(eachUnit, 1), effectiveFrom = effectiveFrom,
                            unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0)),
                ),
            )
            val signedRecipe = master.publishSignedFoodRecipe(
                LocalPublishedFoodRecipeV1(
                    company, id(), recipeId, Revision(1), skuBurger, Revision(1), qty(eachUnit, 1), qty(eachUnit, 1),
                    listOf(
                        LocalFoodRecipeChoiceV1(
                            choiceId, LocalNamesV1("Standard Burger", "برجر عادي"), emptyList(),
                            listOf(
                                LocalFoodIngredientDefinitionV1(id(), skuBread, Revision(1), qty(eachUnit, 1)),
                                LocalFoodIngredientDefinitionV1(id(), skuMeat, Revision(1), qty(gramUnit, 150)),
                            ),
                            listOf(routeKeyGrill, routeKeyAssembly),
                            skuBurger,
                        ),
                    ),
                    true,
                ),
            )

            master.withOwnerClient { ep, creds ->
                committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "lan.b03.init")))
                committed(
                    ep.execute(
                        creds,
                        LocalBranchActivityCodecV1.activateInitial(
                            op(),
                            LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)),
                        ),
                    ),
                )
                for (sku in listOf(signedBread, signedMeat, signedBurger)) {
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(sku)))))
                }
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Kitchen WH", "مخزن المطبخ"), true))))))

                for ((sku, quantity, value) in listOf(
                    Triple(skuBread, qty(eachUnit, 10), money(5_000)),
                    Triple(skuMeat, qty(gramUnit, 1_500), money(6_000)),
                )) {
                    val basis = id(); val alloc = id()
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
                                            listOf(LocalApprovedStockLineV1(alloc, sku, wh, quantity, value, false)),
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
                                    id(), basis, Revision(0), listOf(LocalStockItemVersion(sku, null)),
                                    listOf(LocalGoodsReceiptLine(id(), alloc, id(), sku, wh, quantity, null, null, null, LocalReceiptDisposition.RELEASED, value)),
                                    "lan.b03.opening",
                                ),
                            ),
                        ),
                    )
                }

                for (cfg in listOf(
                    LocalFoodConfigurationRequestV1.Station(null, LocalFoodStationDefinitionV1(stationGrill, LocalNamesV1("Grill K1", "الشواية"), FoodStationDeliveryMode.DISPLAY, true)),
                    LocalFoodConfigurationRequestV1.Station(null, LocalFoodStationDefinitionV1(stationAssembly, LocalNamesV1("Assembly K2", "التجميع"), FoodStationDeliveryMode.DISPLAY, true)),
                    LocalFoodConfigurationRequestV1.InstallRecipe(signedRecipe),
                    LocalFoodConfigurationRequestV1.Route(
                        null,
                        LocalFoodRecipeRouteV1(
                            id(), recipeId, Revision(1), LocalSalesActivity.RESTAURANT, LocalSalesChannel.DINE_IN, wh,
                            listOf(
                                LocalFoodRouteTargetV1(routeKeyGrill, stationGrill),
                                LocalFoodRouteTargetV1(routeKeyAssembly, stationAssembly),
                            ),
                            true,
                        ),
                    ),
                )) {
                    committed(ep.execute(creds, LocalFoodConfigurationCodecV1.command(op(), cfg)))
                }
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(drawerM, "Restaurant M Drawer", Currency.EGP))))
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(c.actorM))))
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashM, drawerM, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 1, 2)), id(), money(100_000), LocalCashEvidenceV1(id(), effectiveFrom)))))
            }

            val orderId = id()
            val (portion1, portion2) = listOf(id(), id()).sortedBy { it.value }
            exchange.putText(
                "fixtures.plan",
                Json.encodeToString(
                    FrozenLanB02B03B04Plan.serializer(),
                    FrozenLanB02B03B04Plan(
                        station1 = stationGrill.value,
                        station2 = stationAssembly.value,
                        orderId = orderId.value,
                        portion1 = portion1.value,
                        portion2 = portion2.value,
                    ),
                ),
            )
            rpcHost = c.startHost()

            // Wait for BOTH K1 (C1) and K2 (C2) to open live station boards and verify cross-station denial.
            awaitKeyCheckingProcesses(exchange, "client1.b03-k1-watching", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.b03-k2-watching", c.procC1, c.procC2)

            // Master creates 2 burger portions and Sends through production services!
            val sendIssueIds: Map<DomainId, DomainId> = master.withOwnerClient { ep, creds ->
                val menu = LocalFoodMenuCodecV1.result(assertIs<ReadReply.Data>(ep.read(creds, LocalFoodMenuCodecV1.read(LocalFoodMenuQueryV1(recipeId)))).payload)
                val catRev = checkNotNull(menu.catalogRevision)
                committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.ActivityProtected(
                                LocalFoodDraftCreateV1(orderId, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table B03")),
                            ),
                        ),
                    ),
                )
                committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                                LocalFoodRequestV1.Add(
                                    orderId, Revision(1), catRev,
                                    listOf(
                                        LocalFoodPortionSelectionV1(portion1, skuBurger, recipeId, Revision(1), choiceId, emptyList(), qty(eachUnit, 1)),
                                        LocalFoodPortionSelectionV1(portion2, skuBurger, recipeId, Revision(1), choiceId, emptyList(), qty(eachUnit, 1)),
                                    ),
                                ),
                            ),
                        ),
                    ),
                )
                val sendReply = committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Preparation(LocalFoodRequestV1.Send(orderId, Revision(2), listOf(portion1, portion2))),
                        ),
                    ),
                )
                val sendResult = LocalFoodCodecV1.result(sendReply.result)
                assertEquals(2, sendResult.portions.size)
                sendResult.portions.associate { it.portionId to checkNotNull(it.issueId) }
            }

            // Verify immediate Send ledgers: bread=8/4000, meat=1200/4800, issued_cost=2200, cash_delta=0!
            master.withOwnerClient { ep, creds ->
                val breadQ = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuBread))).payload)
                val meatQ = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuMeat))).payload)
                assertEquals(qty(eachUnit, 8), breadQ.rows.single().onHand)
                assertEquals(qty(gramUnit, 1_200), meatQ.rows.single().onHand)
                val breadCost = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuBread))).payload).rows.single().carryingValue
                val meatCost = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuMeat))).payload).rows.single().carryingValue
                assertEquals(money(4_000), breadCost)
                assertEquals(money(4_800), meatCost)
                assertEquals(2_200L, (5_000L - breadCost.minor) + (6_000L - meatCost.minor), "Send issued cost must equal 2,200 minor")
                val cashAfterSend = assertIs<LocalCashReadResultV1.OwnCash>(
                    LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                ).session!!
                assertEquals(money(100_000), cashAfterSend.expectedCash, "Send must have zero cash delta")
            }

            // Both K1 and K2 automatically converge to 2 QUEUED tasks each (4 station tasks total)!
            awaitKeyCheckingProcesses(exchange, "client1.b03-k1-converged-2", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.b03-k2-converged-2", c.procC1, c.procC2)

            // Phase 1: K1 (C1) Starts + Readies portion1 while K2 (C2) leaves portion1 QUEUED!
            exchange.putText("b03.k1-ready-p1", "go")
            awaitKeyCheckingProcesses(exchange, "client1.b03-k1-p1-ready", c.procC1, c.procC2)

            master.withOwnerClient { ep, creds ->
                val detail = checkNotNull(
                    LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(ep.read(creds, LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderId)))).payload).detail,
                )
                val p1 = detail.portions.single { it.portionId == portion1 }
                assertEquals(
                    FoodPreparationStatus.PREPARING,
                    p1.preparation.status,
                    "Portion1 must be PREPARING (NOT READY) when K1 is READY and K2 is still QUEUED",
                )
                assertEquals(FoodStationStatus.READY, p1.preparation.tasks.single { it.stationId == stationGrill }.status)
                assertEquals(FoodStationStatus.QUEUED, p1.preparation.tasks.single { it.stationId == stationAssembly }.status)
            }

            // Phase 2: K2 (C2) Starts + Readies portion1 -> portion1 becomes READY!
            exchange.putText("b03.k2-ready-p1", "go")
            awaitKeyCheckingProcesses(exchange, "client2.b03-k2-p1-ready", c.procC1, c.procC2)

            master.withOwnerClient { ep, creds ->
                val detail = checkNotNull(
                    LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(ep.read(creds, LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderId)))).payload).detail,
                )
                val p1 = detail.portions.single { it.portionId == portion1 }
                assertEquals(FoodPreparationStatus.READY, p1.preparation.status, "Portion1 must be READY after both K1 and K2 are READY")
            }

            // Phase 3: K1 and K2 complete portion2 -> both portions READY!
            exchange.putText("b03.k1-ready-p2", "go")
            awaitKeyCheckingProcesses(exchange, "client1.b03-k1-p2-ready", c.procC1, c.procC2)
            exchange.putText("b03.k2-ready-p2", "go")
            awaitKeyCheckingProcesses(exchange, "client2.b03-k2-p2-ready", c.procC1, c.procC2)

            // Collect 22,800 cash through Master UI!
            val (collectionId, _) = collectFoodCashOnMasterUi(master, cashM, orderId, money(22_800))

            exchange.putText("clients.release", "done")
            finishClusterProcesses(root, procC1, procC2) { }
            rpcHost.close()
            rpcHost = null

            suspend fun assertRestaurantLedgers(stage: String) {
                master.withOwnerClient { ep, creds ->
                    val breadQ = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuBread))).payload)
                    val meatQ = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuMeat))).payload)
                    assertEquals(qty(eachUnit, 8), breadQ.rows.single().onHand, "$stage: bread must remain 8")
                    assertEquals(qty(gramUnit, 1_200), meatQ.rows.single().onHand, "$stage: meat must remain 1200g")
                    val breadCost = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuBread))).payload).rows.single().carryingValue
                    val meatCost = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuMeat))).payload).rows.single().carryingValue
                    assertEquals(money(4_000), breadCost, "$stage: additional bread issue must be 0")
                    assertEquals(money(4_800), meatCost, "$stage: additional meat issue must be 0")

                    val cashAfterCollect = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(122_800), cashAfterCollect.expectedCash, "$stage: drawer must be 122,800")

                    val detail = checkNotNull(
                        LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(ep.read(creds, LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderId)))).payload).detail,
                    )
                    assertEquals(money(22_800), detail.originalQuotedTotal)
                    assertTrue(detail.portions.all { it.preparation.status == FoodPreparationStatus.READY })
                    assertEquals(sendIssueIds, detail.portions.associate { it.portionId to checkNotNull(it.preparation.issueId) }, "$stage: original Send issue IDs must stay unchanged")

                    val colView = assertIs<LocalFoodFinancialReadResultV1.Collection>(
                        LocalFoodFinancialReadCodecV1.result(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalFoodFinancialReadCodecV1.read(LocalFoodFinancialQueryV1.Collection(collectionId)))).payload,
                        ),
                    ).value
                    assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, colView.status)
                    assertEquals(money(22_800), colView.collected)
                }
            }

            assertRestaurantLedgers("before-cold-reopen")
            master.reopenCold()
            assertRestaurantLedgers("after-cold-reopen")
        } finally {
            procC1?.destroyForcibly()
            procC2?.destroyForcibly()
            runCatching { rpcHost?.close() }
            withContext(NonCancellable) { master.close() }
            appScope.cancel()
            runCatching { root.toFile().deleteRecursively() }
        }
    }

    /**
     * Frozen `LAN-B04` (`F-CAFE`):
     * - Cafe recipe (`beans=1,000 g` @ `0.02 EGP/g` = `2,000` minor, `milk=5,000 ml` @ `0.002 EGP/ml` = `1,000` minor,
     *   per coffee: `18 g beans` + `150 ml milk`, `50 EGP` net + `14%` tax = `5,700` minor gross, `cost=66` minor).
     * - `C1` subscribes live to barista station board (`LocalWorkflow.KITCHEN`, zero cost/financial fields);
     *   `C2` subscribes live to `beans` (`1,000 -> 964 g`) and `milk` (`5,000 -> 4,700 ml`) quantity projections
     *   and verifies cost reads are denied.
     * - `M` sends 2 coffees -> `beans=964 g / 1,928`, `milk=4,700 ml / 940`, `issued_cost=132`, `cash_delta=0`;
     *   `C1` and `C2` converge automatically without manual Refresh; `C1` completes both barista tasks;
     *   `M` collects `11,400` cash (`net=10,000`, `tax=1,400`, `gross=11,400`, `drawer=111,400`, `additional_issue=0`),
     *   preserved across cold Master reopen.
     */
    @Test
    fun frozenLanB04CafeRecipeAndLivePreparationStockVisibility(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-b04-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client1"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client2"))
        val exchange = LanFixtureExchange(root.resolve("exchange"), 420_000L)
        val master = MasterNode(root.resolve("master"))
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var rpcHost: DesktopOriginalRpcHostOwner? = null
        var procC1: Process? = null
        var procC2: Process? = null
        try {
            val stationBarista = id()
            val c = startThreeProcessCluster(
                caseId = "LAN-B04",
                label = "LAN-B04",
                root = root,
                exchange = exchange,
                master = master,
                appScope = appScope,
                actorAActions = setOf(SecurityAction.KITCHEN_TASK, SecurityAction.OPERATION_RESULT_RECOVERY),
                actorBActions = setOf(SecurityAction.INVENTORY_QUANTITY_READ, SecurityAction.CATALOG_READ),
                actorAKitchenStations = setOf(stationBarista),
                ownerKitchenTargetStations = setOf(stationBarista),
            )
            procC1 = c.procC1
            procC2 = c.procC2

            val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
            val eachUnit = id()
            val gramUnit = id()
            val mlUnit = id()
            val wh = id()
            val skuBeans = id()
            val skuMilk = id()
            val skuCoffee = id()
            val recipeId = id()
            val choiceId = id()
            val routeKeyBarista = id()
            val drawerM = id(); val cashM = id()

            val signedActivity = retryOnBusyAuthority("approve activity") {
                val p = LocalPublishedCompanyActivityProfileV1(
                    company, id(), id(), Revision(1), setOf(LocalSalesActivity.CAFE),
                ).toNativeCompanyActivityProposal()
                val prep = retryOnBusyAuthority("prepare activity") { master.publications.prepare(p) }
                val rev = retryOnBusyAuthority("review activity") { master.publications.review(prep.originalActionId) }
                master.publications.approve(rev, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }.readNativeCompanyActivityProfile()

            val signedBeans = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), skuBeans, id(), Revision(1), Revision(1),
                    LocalNamesV1("Coffee Beans G", "حبوب قهوة"), "CAFE-BEANS", emptyList(), gramUnit, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, false, true, emptyList(),
                    emptyList(), unitDefinitions = listOf(CatalogUnit(gramUnit, Code.exact("G"), UnitDimension.MASS, 0)),
                ),
            )
            val signedMilk = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), skuMilk, id(), Revision(1), Revision(1),
                    LocalNamesV1("Fresh Milk ML", "حليب"), "CAFE-MILK", emptyList(), mlUnit, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, false, true, emptyList(),
                    emptyList(), unitDefinitions = listOf(CatalogUnit(mlUnit, Code.exact("ML"), UnitDimension.VOLUME, 0)),
                ),
            )
            val signedCoffee = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), skuCoffee, id(), Revision(1), Revision(1),
                    LocalNamesV1("Cafe Latte", "قهوة"), "CAFE-COFFEE", emptyList(), eachUnit, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.MADE_TO_ORDER, false, false, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), "COUNTER", 0, qty(eachUnit, 1), effectiveFrom = effectiveFrom,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0)),
                ),
            )
            val signedRecipe = master.publishSignedFoodRecipe(
                LocalPublishedFoodRecipeV1(
                    company, id(), recipeId, Revision(1), skuCoffee, Revision(1), qty(eachUnit, 1), qty(eachUnit, 1),
                    listOf(
                        LocalFoodRecipeChoiceV1(
                            choiceId, LocalNamesV1("Standard Coffee", "قهوة عادية"), emptyList(),
                            listOf(
                                LocalFoodIngredientDefinitionV1(id(), skuBeans, Revision(1), qty(gramUnit, 18)),
                                LocalFoodIngredientDefinitionV1(id(), skuMilk, Revision(1), qty(mlUnit, 150)),
                            ),
                            listOf(routeKeyBarista),
                            skuCoffee,
                        ),
                    ),
                    true,
                ),
            )

            master.withOwnerClient { ep, creds ->
                committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "lan.b04.init")))
                committed(
                    ep.execute(
                        creds,
                        LocalBranchActivityCodecV1.activateInitial(
                            op(),
                            LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)),
                        ),
                    ),
                )
                for (sku in listOf(signedBeans, signedMilk, signedCoffee)) {
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(sku)))))
                }
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Cafe Bar WH", "مخزن المقهى"), true))))))

                for ((sku, quantity, value) in listOf(
                    Triple(skuBeans, qty(gramUnit, 1_000), money(2_000)),
                    Triple(skuMilk, qty(mlUnit, 5_000), money(1_000)),
                )) {
                    val basis = id(); val alloc = id()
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
                                            listOf(LocalApprovedStockLineV1(alloc, sku, wh, quantity, value, false)),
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
                                    id(), basis, Revision(0), listOf(LocalStockItemVersion(sku, null)),
                                    listOf(LocalGoodsReceiptLine(id(), alloc, id(), sku, wh, quantity, null, null, null, LocalReceiptDisposition.RELEASED, value)),
                                    "lan.b04.opening",
                                ),
                            ),
                        ),
                    )
                }

                for (cfg in listOf(
                    LocalFoodConfigurationRequestV1.Station(null, LocalFoodStationDefinitionV1(stationBarista, LocalNamesV1("Barista Bar", "الباريستا"), FoodStationDeliveryMode.DISPLAY, true)),
                    LocalFoodConfigurationRequestV1.InstallRecipe(signedRecipe),
                    LocalFoodConfigurationRequestV1.Route(
                        null,
                        LocalFoodRecipeRouteV1(
                            id(), recipeId, Revision(1), LocalSalesActivity.CAFE, LocalSalesChannel.COUNTER, wh,
                            listOf(LocalFoodRouteTargetV1(routeKeyBarista, stationBarista)),
                            true,
                        ),
                    ),
                )) {
                    committed(ep.execute(creds, LocalFoodConfigurationCodecV1.command(op(), cfg)))
                }
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(drawerM, "Cafe M Drawer", Currency.EGP))))
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(c.actorM))))
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashM, drawerM, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 1, 2)), id(), money(100_000), LocalCashEvidenceV1(id(), effectiveFrom)))))
            }

            val orderId = id()
            val (portion1, portion2) = listOf(id(), id()).sortedBy { it.value }
            exchange.putText(
                "fixtures.plan",
                Json.encodeToString(
                    FrozenLanB02B03B04Plan.serializer(),
                    FrozenLanB02B03B04Plan(
                        skuPrimary = skuBeans.value,
                        skuSecondary = skuMilk.value,
                        station1 = stationBarista.value,
                        orderId = orderId.value,
                        portion1 = portion1.value,
                        portion2 = portion2.value,
                    ),
                ),
            )
            rpcHost = c.startHost()

            awaitKeyCheckingProcesses(exchange, "client1.b04-barista-watching", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.b04-stock-watching", c.procC1, c.procC2)

            // Master creates & sends 2 coffees!
            val sendIssueIds: Map<DomainId, DomainId> = master.withOwnerClient { ep, creds ->
                val menu = LocalFoodMenuCodecV1.result(assertIs<ReadReply.Data>(ep.read(creds, LocalFoodMenuCodecV1.read(LocalFoodMenuQueryV1(recipeId)))).payload)
                val catRev = checkNotNull(menu.catalogRevision)
                committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.ActivityProtected(
                                LocalFoodDraftCreateV1(orderId, LocalSalesActivity.CAFE, LocalFoodServiceV1(LocalSalesChannel.COUNTER, "Cafe Counter 1")),
                            ),
                        ),
                    ),
                )
                committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                                LocalFoodRequestV1.Add(
                                    orderId, Revision(1), catRev,
                                    listOf(
                                        LocalFoodPortionSelectionV1(portion1, skuCoffee, recipeId, Revision(1), choiceId, emptyList(), qty(eachUnit, 1)),
                                        LocalFoodPortionSelectionV1(portion2, skuCoffee, recipeId, Revision(1), choiceId, emptyList(), qty(eachUnit, 1)),
                                    ),
                                ),
                            ),
                        ),
                    ),
                )
                val sendReply = committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Preparation(LocalFoodRequestV1.Send(orderId, Revision(2), listOf(portion1, portion2))),
                        ),
                    ),
                )
                LocalFoodCodecV1.result(sendReply.result).portions.associate { it.portionId to checkNotNull(it.issueId) }
            }

            // Verify immediate Send ledgers: beans=964g (1,928), milk=4,700ml (940), issue_cost=132, cash_delta=0!
            master.withOwnerClient { ep, creds ->
                val beansQ = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuBeans))).payload)
                val milkQ = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuMilk))).payload)
                assertEquals(qty(gramUnit, 964), beansQ.rows.single().onHand)
                assertEquals(qty(mlUnit, 4_700), milkQ.rows.single().onHand)
                val beansCost = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuBeans))).payload).rows.single().carryingValue
                val milkCost = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuMilk))).payload).rows.single().carryingValue
                assertEquals(money(1_928), beansCost)
                assertEquals(money(940), milkCost)
                assertEquals(132L, (2_000L - beansCost.minor) + (1_000L - milkCost.minor), "Cafe Send issued cost must equal 132 minor")
                val cashAfterSend = assertIs<LocalCashReadResultV1.OwnCash>(
                    LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                ).session!!
                assertEquals(money(100_000), cashAfterSend.expectedCash, "Cafe Send must have zero cash delta")
            }

            // Wait for C1 barista tasks & C2 ingredient projections to converge automatically!
            assertEquals("B04_BARISTA_DONE", awaitKeyCheckingProcesses(exchange, "client1.b04-barista-done", c.procC1, c.procC2).decodeToString())
            assertEquals("B04_STOCK_CONVERGED_964_4700_NO_COST_LEAK", awaitKeyCheckingProcesses(exchange, "client2.b04-stock-converged", c.procC1, c.procC2).decodeToString())

            // Collect 11,400 cash through Master UI!
            val (collectionId, _) = collectFoodCashOnMasterUi(master, cashM, orderId, money(11_400))

            exchange.putText("clients.release", "done")
            finishClusterProcesses(root, procC1, procC2) { }
            rpcHost.close()
            rpcHost = null

            suspend fun assertCafeLedgers(stage: String) {
                master.withOwnerClient { ep, creds ->
                    val beansQ = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuBeans))).payload)
                    val milkQ = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuMilk))).payload)
                    assertEquals(qty(gramUnit, 964), beansQ.rows.single().onHand, "$stage: beans must remain 964g")
                    assertEquals(qty(mlUnit, 4_700), milkQ.rows.single().onHand, "$stage: milk must remain 4700ml")
                    val beansCost = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuBeans))).payload).rows.single().carryingValue
                    val milkCost = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuMilk))).payload).rows.single().carryingValue
                    assertEquals(money(1_928), beansCost, "$stage: additional beans issue must be 0")
                    assertEquals(money(940), milkCost, "$stage: additional milk issue must be 0")

                    val cashAfterCollect = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(111_400), cashAfterCollect.expectedCash, "$stage: drawer must be 111,400")

                    val detail = checkNotNull(
                        LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(ep.read(creds, LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderId)))).payload).detail,
                    )
                    assertEquals(money(11_400), detail.originalQuotedTotal)
                    assertTrue(detail.portions.all { it.preparation.status == FoodPreparationStatus.READY })
                    assertEquals(sendIssueIds, detail.portions.associate { it.portionId to checkNotNull(it.preparation.issueId) }, "$stage: original issue IDs must stay unchanged")

                    val colView = assertIs<LocalFoodFinancialReadResultV1.Collection>(
                        LocalFoodFinancialReadCodecV1.result(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalFoodFinancialReadCodecV1.read(LocalFoodFinancialQueryV1.Collection(collectionId)))).payload,
                        ),
                    ).value
                    assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, colView.status)
                    assertEquals(money(11_400), colView.collected)
                }
            }

            assertCafeLedgers("before-cold-reopen")
            master.reopenCold()
            assertCafeLedgers("after-cold-reopen")
        } finally {
            procC1?.destroyForcibly()
            procC2?.destroyForcibly()
            runCatching { rpcHost?.close() }
            withContext(NonCancellable) { master.close() }
            appScope.cancel()
            runCatching { root.toFile().deleteRecursively() }
        }
    }

    companion object {
        private const val HEAD_LOGIN = "head.one"
        private const val HEAD_PASSWORD = "synthetic-head-pass-2026"
        private const val INSTALLER_PASSWORD = "synthetic-installer-pass-2026"
        private const val MASTER_LOGIN = "owner.one"
        private const val MASTER_PASSWORD = "synthetic-owner-pass-2026"
        private const val CASHIER_PASSWORD = "synthetic-cashier-pass-2026"

        private val MASTER_ACTIONS = setOf(
            SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
            SecurityAction.DEVICE_ADMINISTRATION,
            SecurityAction.OPERATION_RESULT_RECOVERY,
            SecurityAction.INVENTORY_ADJUST,
            SecurityAction.CATALOG_ACTIVATE,
            SecurityAction.WAREHOUSE_CONFIGURE,
            SecurityAction.OPENING_INVENTORY_APPROVE,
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
            SecurityAction.KITCHEN_TASK,
        )

        private val MASTER_ADMIN_ACTIONS = setOf(
            SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
            SecurityAction.DEVICE_ADMINISTRATION,
            SecurityAction.CATALOG_ACTIVATE,
            SecurityAction.WAREHOUSE_CONFIGURE,
            SecurityAction.OPENING_INVENTORY_APPROVE,
            SecurityAction.CASH_CONFIGURE,
            SecurityAction.KITCHEN_TASK,
        )

        private val CASHIER_RETAIL_ACTIONS = setOf(
            SecurityAction.OPERATION_RESULT_RECOVERY,
            SecurityAction.CASH_OPEN,
            SecurityAction.CASH_READ,
            SecurityAction.ORDER_CREATE,
            SecurityAction.ORDER_EDIT,
            SecurityAction.ORDER_READ,
            SecurityAction.COLLECTION_BEGIN,
            SecurityAction.COLLECTION_FINALIZE,
            SecurityAction.COLLECTION_FINALIZE_ZERO,
            SecurityAction.COLLECTION_ATTEST,
            SecurityAction.INVENTORY_QUANTITY_READ,
            SecurityAction.CATALOG_READ,
        )
    }
}

@Serializable
internal data class FrozenLanB02B03B04Plan(
    val skuPrimary: String = "",
    val skuSecondary: String = "",
    val barcode: String = "",
    val drawerA: String = "",
    val drawerB: String = "",
    val cashA: String = "",
    val cashB: String = "",
    val actorA: String = "",
    val station1: String = "",
    val station2: String = "",
    val orderId: String = "",
    val portion1: String = "",
    val portion2: String = "",
)

/**
 * Child OS JVM process for `client1` and `client2` in `FrozenLanB02B03B04ThreeProcessNativeSupportingTest`.
 */
object FrozenLanB02B03B04ClientProcess {
    private const val CASHIER_PASSWORD = "synthetic-cashier-pass-2026"

    private class ClientBundle(
        val rpc: LocalOriginalRpcClientOwner,
        val journals: DesktopPairedDeviceClientCredentials,
        val gateway: LocalEndpointBranchGateway,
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
        val exchange = LanFixtureExchange(root.resolve("exchange"), 420_000L)
        exchange.putText("$role.pid", ProcessHandle.current().pid().toString())

        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var initialTarget: DesktopClientTargetHandle? = null
        var bundle: ClientBundle? = null
        try {
            withTimeout(420_000L) {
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
                val plan = Json.decodeFromString(FrozenLanB02B03B04Plan.serializer(), exchange.awaitText("fixtures.plan"))
                val lan = frozenActivePrivateLan()

                if (role == "client2") {
                    exchange.await("client1.connected")
                }

                val rootOwner = Any()
                val custody = target.acquireCredentialJournalCustody(
                    rootOwner,
                    approved.originalPairingActionId,
                    LocalPairedDeviceCredentialJournalAction.ENROLL,
                )
                val heldJournals = assertIs<DesktopPairedDeviceClientCredentialsResult.Opened>(
                    DesktopPairedDeviceClientCredentials.acquireForActorIntents(
                        rootOwner,
                        custody,
                        LanProcessJournalSupport.storage(clientRoot),
                        actorIntentAction = LocalPairedDeviceCredentialJournalAction.ENROLL,
                    ),
                ).credentials
                val heldRpc = LocalOriginalRpcClientOwner.retainRecoverableExisting(
                    applicationScope = appScope,
                    target = target,
                    originalPairingActionId = approved.originalPairingActionId,
                    lan = lan,
                    platform = { ControllableLoopbackTcpRpcPlatform.create(rawPlatform.identityStore()) },
                    requireNetwork = {},
                )
                initialTarget = null
                heldRpc.acquire()
                val endpoint = RpcEndpoint(lan.localAddress, tcpPort)
                var connectAttempt = 0
                var connectWait = 500L
                while (true) {
                    if (connectAttempt > 0) heldRpc.recoverTransport()
                    try {
                        heldRpc.connect(endpoint)
                        break
                    } catch (failure: RpcFailure) {
                        if (failure.kind != RpcFailureKind.NotConnected ||
                            failure.phase != RpcFailurePhase.Negotiation ||
                            failure.executionEvidence != RpcExecutionEvidence.NotSent ||
                            ++connectAttempt >= 7
                        ) {
                            throw failure
                        }
                        delay(connectWait)
                        connectWait = minOf(8_000L, connectWait * 2L)
                    }
                }
                val rpcProfile = when {
                    caseId == "LAN-B03" -> LocalMasterRpcWorkflowProfile.KITCHEN
                    caseId == "LAN-B04" && role == "client1" -> LocalMasterRpcWorkflowProfile.KITCHEN
                    else -> LocalMasterRpcWorkflowProfile.LAN_BUSINESS
                }
                val directory = heldRpc.directoryClient(rpcProfile)
                val intents = checkNotNull(heldJournals.actorIntentSource(heldRpc))
                val connection = localPairedClientConnection(
                    directory,
                    directory.connectionId,
                    LocalClientDeviceIdentity(scope, approved.targetDeviceId),
                    LocalBranchDisplayLabels(scope, "Synthetic $caseId Company", "Synthetic $caseId Branch"),
                    profile = rpcProfile,
                    acquirePhysicalBinding = {
                        if (rpcProfile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS) {
                            checkNotNull(heldJournals.remotePhysicalBinding(heldRpc, directory))
                        } else {
                            null
                        }
                    },
                ) {
                    directory.isCurrent() && heldJournals.isCurrent()
                }
                val heldGateway = when (connection) {
                    is LocalRemoteBusinessClientConnection -> LocalEndpointBranchGateway.remoteBusiness(
                        MutableStateFlow<LocalRemoteBusinessClientConnection?>(connection),
                        heldJournals.credentials,
                        intents,
                        null,
                    )
                    is LocalDirectoryClientConnection -> LocalEndpointBranchGateway.directoryOnly(
                        MutableStateFlow<LocalDirectoryClientConnection?>(connection),
                        heldJournals.credentials,
                        intents,
                        rpcProfile,
                    )
                    else -> error("Unexpected client connection type: ${connection::class}")
                }
                bundle = ClientBundle(heldRpc, heldJournals, heldGateway, directory)
                if (role == "client1") {
                    exchange.putText("client1.connected", "connected")
                }

                when (caseId) {
                    "LAN-B02" -> {
                        val skuWeight = DomainId(plan.skuPrimary)
                        val exactBarcode = plan.barcode
                        val drawerA = DomainId(plan.drawerA)
                        val drawerB = DomainId(plan.drawerB)
                        val cashA = DomainId(plan.cashA)
                        val cashB = DomainId(plan.cashB)

                        if (role == "client1") {
                            val ui1 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                heldGateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), false),
                            ).session
                            frozenOpenCashDrawerViaUi(ui1, drawerA, cashA)
                            exchange.await("b02.c1-go")

                            // 1. Scan exact barcode "0012345000012" through the real supermarket checkout UI!
                            val scanPage = assertIs<LocalReadResult.Available>(
                                ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT, search = exactBarcode)),
                            ).page
                            val matchedSku = scanPage.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuWeight }
                            val skuRef = matchedSku.reference
                            val skuDetailPage = assertIs<LocalReadResult.Available>(
                                ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT, reference = skuRef)),
                            ).page
                            val detailText = skuDetailPage.records.flatMap { it.values }.joinToString(" | ") { "${it.label.english}=${it.value.english}" }
                            assertTrue(detailText.contains("Quantity precision=6"), "Weighted SKU checkout detail must show scale 6: $detailText")
                            assertTrue(detailText.contains("Fulfillment=RETAIL"), "Weighted SKU checkout detail must show RETAIL fulfillment: $detailText")

                            // 2. Invalid barcode checks: stripped leading zeros ("12345000012") & malformed barcode must NOT match!
                            val strippedPage = assertIs<LocalReadResult.Available>(
                                ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT, search = "12345000012")),
                            ).page
                            assertTrue(strippedPage.records.none { it.reference.id == skuWeight }, "Stripped leading-zero barcode must NOT coerce to $exactBarcode")

                            val malformedRead = ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT, search = "bad barcode !!"))
                            if (malformedRead is LocalReadResult.Available) {
                                assertTrue(malformedRead.page.records.none { it.reference.id == skuWeight }, "Malformed barcode must NOT match $skuWeight")
                            }

                            val createForm = scanPage.forms.single { it.action == LocalAction.ORDER_CREATE }
                            val catalogRevision = (
                                createForm.fields.filterIsInstance<LocalFormField.Scalar>()
                                    .single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer
                                ).value

                            // 3. Invalid quantities: 0, negative, and 7th fractional digit must fail closed with zero effects!
                            for (badQty in listOf("0", "-1.250000", "1.2500001")) {
                                val badOp = OperationId.random()
                                val badIntent = LocalCommandIntent(
                                    badOp,
                                    LocalAction.ORDER_CREATE,
                                    createForm.version,
                                    null,
                                    listOf(
                                        LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(DomainId.random())),
                                        LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(catalogRevision)),
                                        LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.SUPERMARKET.name)),
                                        LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                                    ),
                                    LocalField.LINES,
                                    listOf(
                                        LocalInputLine(
                                            DomainId.random(),
                                            listOf(
                                                LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                                                LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(badQty)),
                                            ),
                                        ),
                                    ),
                                )
                                when (val staged = ui1.workflows.stage(badIntent)) {
                                    is LocalStageResult.NotStaged -> Unit
                                    is LocalStageResult.Staged -> {
                                        val rec = assertIs<LocalOperationResult.Recorded>(ui1.workflows.submit(badOp))
                                        assertEquals(LocalRecordedDecision.REJECTED, rec.decision, "Invalid qty '$badQty' must be REJECTED")
                                        assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(badOp))
                                    }
                                    else -> fail("Unexpected stage result for invalid qty '$badQty': $staged")
                                }
                            }

                            // 4. Valid supermarket weighted sale: 1.250000 kg @ 80 EGP/kg + 14% tax = 11,400 minor cash!
                            suspend fun stagePhysical(req: LocalRetailPhysicalRequest): OperationId {
                                val prep = assertIs<LocalRetailPhysicalReply.Prepared>(ui1.retailPhysical.prepare(req)).value
                                return assertIs<LocalRetailPhysicalReply.Staged>(ui1.retailPhysical.stage(prep)).value.operationId
                            }
                            val orderId = DomainId.random()
                            val createOp = OperationId.random()
                            val createIntent = LocalCommandIntent(
                                createOp,
                                LocalAction.ORDER_CREATE,
                                createForm.version,
                                null,
                                listOf(
                                    LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(orderId)),
                                    LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(catalogRevision)),
                                    LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.SUPERMARKET.name)),
                                    LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                                ),
                                LocalField.LINES,
                                listOf(
                                    LocalInputLine(
                                        DomainId.random(),
                                        listOf(
                                            LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                                            LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1.250000")),
                                        ),
                                    ),
                                ),
                            )
                            val createStaged = ui1.workflows.stage(createIntent)
                            assertIs<LocalStageResult.Staged>(createStaged, "createIntent stage failed: $createStaged")
                            val created = assertIs<LocalOperationResult.Recorded>(ui1.workflows.submit(createOp))
                            assertEquals(LocalRecordedDecision.APPLIED, created.decision, created.message.english)
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(createOp))

                            val beginOp = stagePhysical(LocalRetailPhysicalRequest.BeginCollection(orderId))
                            assertIs<LocalRetailPhysicalReply.Progress>(ui1.retailPhysical.continueSql(beginOp))
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(beginOp))

                            val orderDetail = assertIs<LocalReadResult.Available>(
                                ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId))),
                            ).page
                            val collectionId = DomainId(
                                orderDetail.records.single { it.reference.kind == LocalRecordKind.ORDER && it.reference.id == orderId }
                                    .values.single { it.label.english == "Collection ID" }.value.english,
                            )

                            val lifetime = LocalRetailPhysicalLifetime()
                            try {
                                val startOp = stagePhysical(LocalRetailPhysicalRequest.Payment(collectionId))
                                val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(ui1.retailPhysical.start(startOp, lifetime)).value
                                assertEquals(Money(Currency.EGP, 11_400), instruction.display.amount, "F-SUPERMARKET gross must be 11,400 minor")
                                val recOp = instruction.display.recordingOperationId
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
                                        val prog = ui1.retailPhysical.recover(recOp)
                                        if (prog is LocalRetailPhysicalReply.Progress && prog.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                                        delay(100)
                                    }
                                }
                                val applyOp = stagePhysical(LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL))
                                val applyProg = assertIs<LocalRetailPhysicalReply.Progress>(ui1.retailPhysical.continueSql(applyOp)).value
                                assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, applyProg.state)
                                assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(startOp))
                                assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(applyOp))
                            } finally {
                                lifetime.deny()
                            }

                            val collectionPage = assertIs<LocalReadResult.Available>(
                                ui1.workflows.read(
                                    LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.COLLECTION, collectionId)),
                                ),
                            ).page
                            val finalizeForm = collectionPage.forms.single { it.action == LocalAction.SALE_FINALIZE }
                            fun initialScalar(field: LocalField): LocalScalarValue =
                                checkNotNull(
                                    finalizeForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue,
                                )
                            val finOp = OperationId.random()
                            val finIntent = LocalCommandIntent(
                                finOp,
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
                                    LocalScalarInput(LocalField.SALE_ID, initialScalar(LocalField.SALE_ID)),
                                    LocalScalarInput(LocalField.STOCK_ISSUE_ID, initialScalar(LocalField.STOCK_ISSUE_ID)),
                                ),
                            )
                            assertIs<LocalStageResult.Staged>(ui1.workflows.stage(finIntent))
                            val finRec = assertIs<LocalOperationResult.Recorded>(ui1.workflows.submit(finOp))
                            assertEquals(LocalRecordedDecision.APPLIED, finRec.decision, finRec.message.english)
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(finOp))

                            exchange.putText("client1.b02-done", "B02_SCAN_INVALID_REJECTED_AND_SOLD")
                            exchange.await("clients.release")
                            assertEquals(LocalSessionEndResult.REVOKED, ui1.logout())
                        } else {
                            val ui2 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                heldGateway.signIn("cashier.b", CASHIER_PASSWORD.toCharArray(), false),
                            ).session
                            frozenOpenCashDrawerViaUi(ui2, drawerB, cashB)
                            coroutineScope {
                                launch {
                                    frozenObserveLiveSku(
                                        role = "client2",
                                        session = ui2,
                                        skuId = skuWeight,
                                        expectedInitial = "10.000000",
                                        expectedAfter = "8.750000",
                                        onInitial = { exchange.putText("client2.b02-initial-ready", "ready") },
                                        onConverged = { },
                                    )
                                }.join()
                            }
                            val costRead = ui2.workflows.read(
                                LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuWeight), inventory = LocalInventorySection.COSTS),
                            )
                            assertFalse(costRead is LocalReadResult.Available, "C2 must NOT access cost views")
                            exchange.putText("client2.b02-converged", "B02_CONVERGED_8_750000_NO_COST_LEAK")
                            exchange.await("clients.release")
                            assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
                        }
                    }

                    "LAN-B03" -> {
                        val ownStation = DomainId(if (role == "client1") plan.station1 else plan.station2)
                        val otherStation = DomainId(if (role == "client1") plan.station2 else plan.station1)
                        val portion1 = DomainId(plan.portion1)
                        val portion2 = DomainId(plan.portion2)
                        val login = if (role == "client1") "cashier.a" else "cashier.b"
                        val tag = if (role == "client1") "k1" else "k2"

                        val ui = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                            heldGateway.signIn(login, CASHIER_PASSWORD.toCharArray(), false),
                        ).session

                        // Verify cross-station read is denied (station privacy)!
                        val otherStationRead = ui.workflows.read(
                            LocalWorkflowQuery(LocalWorkflow.KITCHEN, food = LocalFoodUiQuery.StationTasks(otherStation)),
                        )
                        assertFalse(otherStationRead is LocalReadResult.Available, "$role must NOT read other station $otherStation")

                        // Open live automatic Kitchen station board subscription (starts at 0 tasks -> converges to 2 QUEUED tasks)!
                        val initialTasks = observeLiveKitchenTasks(
                            role = role,
                            session = ui,
                            stationId = ownStation,
                            expectedInitialCount = 0,
                            expectedTargetCount = 2,
                            onInitial = { exchange.putText("$role.b03-$tag-watching", "watching") },
                        )
                        val tasksByPortion = initialTasks.associateBy { it.portionId }
                        assertEquals(2, initialTasks.size)
                        assertEquals(setOf(portion1, portion2), tasksByPortion.keys)
                        assertTrue(initialTasks.all { it.taskState == LocalFoodTaskState.QUEUED && it.stationId == ownStation })
                        exchange.putText("$role.b03-$tag-converged-2", "2")

                        // Phase 1 / 2: start + ready portion1 when signaled by Master.
                        exchange.await("b03.$tag-ready-p1")
                        startAndReadyPortionViaKitchenUi(ui, ownStation, tasksByPortion.getValue(portion1).taskId)
                        exchange.putText("$role.b03-$tag-p1-ready", "ready")

                        // Phase 3: start + ready portion2 when signaled by Master.
                        exchange.await("b03.$tag-ready-p2")
                        startAndReadyPortionViaKitchenUi(ui, ownStation, tasksByPortion.getValue(portion2).taskId)
                        exchange.putText("$role.b03-$tag-p2-ready", "ready")

                        exchange.await("clients.release")
                        assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
                    }

                    "LAN-B04" -> {
                        val skuBeans = DomainId(plan.skuPrimary)
                        val skuMilk = DomainId(plan.skuSecondary)
                        val stationBarista = DomainId(plan.station1)
                        val portion1 = DomainId(plan.portion1)
                        val portion2 = DomainId(plan.portion2)

                        if (role == "client1") {
                            val ui1 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                heldGateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), false),
                            ).session
                            val tasks = observeLiveKitchenTasks(
                                role = "client1",
                                session = ui1,
                                stationId = stationBarista,
                                expectedInitialCount = 0,
                                expectedTargetCount = 2,
                                onInitial = { exchange.putText("client1.b04-barista-watching", "watching") },
                            )
                            val tasksByPortion = tasks.associateBy { it.portionId }
                            assertEquals(setOf(portion1, portion2), tasksByPortion.keys)
                            startAndReadyPortionViaKitchenUi(ui1, stationBarista, tasksByPortion.getValue(portion1).taskId)
                            startAndReadyPortionViaKitchenUi(ui1, stationBarista, tasksByPortion.getValue(portion2).taskId)
                            exchange.putText("client1.b04-barista-done", "B04_BARISTA_DONE")
                            exchange.await("clients.release")
                            assertEquals(LocalSessionEndResult.REVOKED, ui1.logout())
                        } else {
                            val ui2 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                heldGateway.signIn("cashier.b", CASHIER_PASSWORD.toCharArray(), false),
                            ).session
                            val costRead = ui2.workflows.read(
                                LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuBeans), inventory = LocalInventorySection.COSTS),
                            )
                            assertFalse(costRead is LocalReadResult.Available, "C2 must NOT access cafe ingredient cost views")
                            val milkInitial = assertIs<LocalReadResult.Available>(
                                ui2.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuMilk))),
                            ).page
                            assertEquals("5000", frozenOnHandFromStockPage(milkInitial))
                            // Watch beans (1000 -> 964) live via production LocalWorkflowController, then verify milk (4700).
                            coroutineScope {
                                launch {
                                    frozenObserveLiveSku(
                                        role = "client2",
                                        session = ui2,
                                        skuId = skuBeans,
                                        expectedInitial = "1000",
                                        expectedAfter = "964",
                                        onInitial = { exchange.putText("client2.b04-stock-watching", "watching") },
                                        onConverged = { },
                                    )
                                }.join()
                            }
                            val milkAfter = assertIs<LocalReadResult.Available>(
                                ui2.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuMilk))),
                            ).page
                            assertEquals("4700", frozenOnHandFromStockPage(milkAfter), "C2 milk must converge to 4700")
                            exchange.putText("client2.b04-stock-converged", "B04_STOCK_CONVERGED_964_4700_NO_COST_LEAK")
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

    private suspend fun startAndReadyPortionViaKitchenUi(
        session: BranchUiSession,
        stationId: DomainId,
        taskId: DomainId,
    ) {
        suspend fun executeTaskAction(action: LocalAction) {
            val taskPage = assertIs<LocalReadResult.Available>(
                session.workflows.read(LocalWorkflowQuery(LocalWorkflow.KITCHEN, food = LocalFoodUiQuery.Task(stationId, taskId))),
            ).page
            val actionForm = taskPage.forms.single { it.action == action }
            val scalars = actionForm.fields.filterIsInstance<LocalFormField.Scalar>().mapNotNull { f ->
                f.initialValue?.let { LocalScalarInput(f.field, it) }
            }
            val opId = OperationId.random()
            val intent = LocalCommandIntent(opId, action, actionForm.version, null, scalars)
            assertIs<LocalStageResult.Staged>(session.workflows.stage(intent), "$action not staged for $taskId")
            val rec = assertIs<LocalOperationResult.Recorded>(session.workflows.submit(opId))
            assertEquals(LocalRecordedDecision.APPLIED, rec.decision, "$action rejected: ${rec.message.english}")
            assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(opId))
        }
        executeTaskAction(LocalAction.FOOD_STATION_START)
        executeTaskAction(LocalAction.FOOD_STATION_READY)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun observeLiveKitchenTasks(
        role: String,
        session: BranchUiSession,
        stationId: DomainId,
        expectedInitialCount: Int,
        expectedTargetCount: Int,
        onInitial: () -> Unit,
    ): List<LocalFoodUiTask> {
        assertIs<LocalWorkflowLiveViews>(session.workflows, "$role missing LocalWorkflowLiveViews")
        val uiExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "lan-kitchen-$role-ui").apply { isDaemon = true }
        }
        val uiDispatcher = uiExecutor.asCoroutineDispatcher()
        Dispatchers.setMain(uiDispatcher)
        val controllerScope = CoroutineScope(SupervisorJob() + uiDispatcher)
        var runtime: UkkeraRuntime? = null
        var controller: LocalWorkflowController? = null
        var convergedTasks: List<LocalFoodUiTask>? = null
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
                liveController.activate(LocalWorkflow.KITCHEN, food = LocalFoodUiQuery.StationTasks(stationId))
            }
            val activeController = checkNotNull(controller)
            var initialSignaled = false
            activeController.state.first { uiState ->
                uiState.readProblem?.let { problem ->
                    error("$role production LocalWorkflowController kitchen read failed: $problem")
                }
                val body = uiState.page?.food?.body as? LocalFoodUiBody.Tasks ?: return@first false
                if (!initialSignaled) {
                    if (body.tasks.size == expectedInitialCount) {
                        initialSignaled = true
                        onInitial()
                    }
                    false
                } else if (body.tasks.size == expectedTargetCount) {
                    convergedTasks = body.tasks
                    true
                } else {
                    false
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
        return checkNotNull(convergedTasks) { "$role did not converge to $expectedTargetCount kitchen tasks" }
    }
}
