package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.StockCustody
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.*
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient
import com.ukkera.pos.sales.FoodIngredientReturnDisposition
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
 * `LAN-D06`, `LAN-D09`, and `LAN-D10` with fixtures `F-BASE`, `F-RETAIL`, and `F-RESTAURANT`
 * from `qa/pos/designs/lan-master-client-v1/{cases,fixtures}.json` (under #606 / #223).
 * Frozen design files are untouched.
 *
 * Architecture:
 * - Three independent OS JVM processes per test (Master JVM + Child JVM `client1` +
 *   Child JVM `client2`, asserting three distinct OS PIDs).
 * - Three separate protected storage roots (`rwx------`) and independent native/software key owners.
 * - Real loopback OS TCP (`127.0.0.1`) beneath official P2pKit `RpcHost`/`RpcClient` Noise +
 *   authenticated-v2 with connection-scoped wire-level TCP outbound drop and in-flight hold control.
 * - Production services end-to-end: `DesktopDevicePairingTarget`, `DesktopPairedDeviceClientCredentials`,
 *   `LocalEndpointBranchGateway`, `UkkeraRuntime`, `LocalWorkflowController`, and
 *   `AndroidSelfOwnedMasterService` over Room/SQLite, followed by cold Master reopen preservation.
 */
class FrozenLanD06D09D10ThreeProcessNativeSupportingTest {
    private val effectiveFrom = UtcInstant.parseCanonical("2026-01-01T00:00:00Z")

    private fun id(): DomainId = DomainId.random()
    private fun op(): OperationId = OperationId.random()
    private fun money(minor: Long): Money = Money(Currency.EGP, minor)
    private fun qty(unit: DomainId, value: Long): Quantity = Quantity(unit, value, 0)
    private fun now(): UtcInstant = UtcInstant(Clock.System.now())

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
            FrozenLanD06D09D10ClientProcess::class.java.name,
            caseId,
            role,
            root.toAbsolutePath().toString(),
        )
        val pb = ProcessBuilder(cmd)
        pb.redirectErrorStream(true)
        pb.redirectOutput(logFile)
        return pb.start()
    }

    private inner class MasterNode(val root: Path, private val kitchenTargetStations: Set<DomainId>? = null) {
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
                verbs.mapNotNull { verb ->
                    if (action == SecurityAction.KITCHEN_TASK && kitchenTargetStations == null) return@mapNotNull null
                    PermissionGrant(
                        Permission(action, verb),
                        coordinates.scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                        OwnerAccess.ANY_OWNER,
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
            maxSessions: Int = 8,
            kitchenStationTargets: Set<DomainId> = emptySet(),
        ): LocalAccountProvisioning {
            val grants = actions.flatMap { action ->
                if (action == SecurityAction.KITCHEN_TASK && kitchenStationTargets.isNotEmpty()) {
                    kitchenStationTargets.map { station ->
                        PermissionGrant(
                            Permission(action, PermissionVerb.PERFORM),
                            coordinates.scope,
                            GrantEffect.ALLOW,
                            PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                            OwnerAccess.ANY_OWNER,
                            actor,
                            targetIds = setOf(station),
                        )
                    }
                } else {
                    listOf(
                        PermissionGrant(
                            Permission(action, PermissionVerb.PERFORM),
                            coordinates.scope,
                            GrantEffect.ALLOW,
                            PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                            OwnerAccess.OWN_ONLY,
                            actor,
                        ),
                    )
                }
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

        suspend fun publishSignedActivity(activity: LocalPublishedCompanyActivityProfileV1): LocalSignedCompanyActivityProfileV1 {
            val proposal = activity.toNativeCompanyActivityProposal()
            val prepared = retryOnBusyAuthority("prepare activity") { publications.prepare(proposal) }
            val reviewed = retryOnBusyAuthority("review activity") { publications.review(prepared.originalActionId) }
            val output = retryOnBusyAuthority("approve activity") {
                publications.approve(reviewed, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            return output.readNativeCompanyActivityProfile()
        }

        suspend fun publishSignedRecipe(recipe: LocalPublishedFoodRecipeV1): LocalSignedFoodRecipeV1 {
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

        suspend fun readCashSession(login: String, password: String, cashId: DomainId): LocalCashSessionViewV1 =
            withActorClient(login, password, explicitDeviceMove = false) { ep, creds ->
                assertIs<LocalCashReadResultV1.Session>(
                    LocalCashReadCodec.decode(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashId)))).payload,
                    ),
                ).session
            }

        suspend fun close() {
            runCatching { runtime?.close() }
            runtime = null
            opened?.let { runCatching { it.quiesceAndClose() } }
            opened = null
        }
    }

    @Volatile
    private var activeTestRoot: Path? = null

    private suspend fun awaitKeyCheckingProcesses(
        exchange: LanFixtureExchange,
        key: String,
        vararg processes: Process,
        timeoutMs: Long = 300_000L,
    ): ByteArray {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            exchange.read(key)?.let { return it }
            for (p in processes) {
                if (!p.isAlive) {
                    exchange.read(key)?.let { return it }
                    val logs = listOf("client1.log", "client2.log").mapNotNull { name ->
                        val f = activeTestRoot?.resolve(name)
                        if (f != null && Files.exists(f)) "=== $name ===\n${Files.readString(f).takeLast(4000)}" else null
                    }.joinToString("\n")
                    fail("Client process exited early (exit=${p.exitValue()}) while waiting for '$key'\n$logs")
                }
            }
            delay(50)
        }
        fail("Timed out after ${timeoutMs}ms waiting for '$key'")
    }

    private fun finishClusterProcesses(
        root: Path,
        vararg processes: Process,
        onError: () -> Unit,
    ) {
        val failures = mutableListOf<String>()
        for ((index, p) in processes.withIndex()) {
            val exited = p.waitFor(120, TimeUnit.SECONDS)
            if (!exited) {
                p.destroyForcibly()
                failures += "process[$index] did not exit within 120s"
            } else if (p.exitValue() != 0) {
                failures += "process[$index] exited with ${p.exitValue()}"
            }
        }
        if (failures.isNotEmpty()) {
            onError()
            val logs = listOf("client1.log", "client2.log").mapNotNull { name ->
                val f = root.resolve(name)
                if (Files.exists(f)) "=== $name ===\n${Files.readString(f).takeLast(6000)}" else null
            }.joinToString("\n")
            fail("Child JVM failures: ${failures.joinToString("; ")}\n$logs")
        }
    }

    private data class ThreeProcessCluster(
        val master: MasterNode,
        val exchange: LanFixtureExchange,
        val appScope: CoroutineScope,
        val deviceC1: DomainId,
        val deviceC2: DomainId,
        val actorA: DomainId,
        val actorB: DomainId,
        val procC1: Process,
        val procC2: Process,
        val replyDropper: TcpFaultGate,
        private val startHostAction: suspend () -> DesktopOriginalRpcHostOwner,
    ) {
        var host: DesktopOriginalRpcHostOwner? = null
            private set

        suspend fun startHost(): DesktopOriginalRpcHostOwner {
            check(host == null) { "Host already started" }
            val startedHost = startHostAction()
            host = startedHost
            return startedHost
        }

        fun latestAcceptedConnectionIndex(): Int = replyDropper.latestAcceptedConnectionIndex
    }

    private suspend fun startThreeProcessCluster(
        root: Path,
        caseId: String,
        label: String,
        actionsA: Set<SecurityAction>,
        actionsB: Set<SecurityAction>,
        kitchenStationsMaster: Set<DomainId>? = null,
        kitchenTargetsA: Set<DomainId> = emptySet(),
        kitchenTargetsB: Set<DomainId> = emptySet(),
    ): ThreeProcessCluster {
        activeTestRoot = root
        val masterRoot = LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        val exchangeDir = LanProcessNativeSupport.privateDirectory(root.resolve("exchange"))
        val exchange = LanFixtureExchange(exchangeDir, 360_000L)
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val master = MasterNode(masterRoot, kitchenTargetStations = kitchenStationsMaster)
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

            val c1Pid = awaitKeyCheckingProcesses(exchange, "client1.pid", p1, p2).decodeToString().toLong()
            val c2Pid = awaitKeyCheckingProcesses(exchange, "client2.pid", p1, p2).decodeToString().toLong()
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
            val acctA = master.employeeAccount(actorA, "cashier.a", allAdmittedDevices, actionsA, kitchenStationTargets = kitchenTargetsA)
            val acctB = master.employeeAccount(actorB, "cashier.b", allAdmittedDevices, actionsB, kitchenStationTargets = kitchenTargetsB)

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

            val replyDropper = TcpFaultGate()
            val startHostAction: suspend () -> DesktopOriginalRpcHostOwner = {
                val lan = frozenActivePrivateLan()
                val host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                    master.factory.owner,
                    appScope,
                    masterClient,
                    lan,
                    false,
                ) {
                    ControllableLoopbackTcpRpcPlatform.create(
                        master.os.openSdkIdentityStore(master.profile),
                        serverFaultGate = replyDropper,
                    )
                }
                host.acquire()
                host.start()
                val tcpPort = host.endpoint().port
                assertTrue(tcpPort > 0)
                exchange.putText("master.port", tcpPort.toString())
                host
            }
            return ThreeProcessCluster(master, exchange, appScope, deviceC1, deviceC2, actorA, actorB, p1, p2, replyDropper, startHostAction)
        } catch (t: Throwable) {
            procC1?.let { if (it.isAlive) { it.destroyForcibly(); it.waitFor(5, TimeUnit.SECONDS) } }
            procC2?.let { if (it.isAlive) { it.destroyForcibly(); it.waitFor(5, TimeUnit.SECONDS) } }
            runCatching { master.close() }
            appScope.cancel()
            throw t
        }
    }

    /**
     * Frozen `LAN-D06` (`F-BASE` + `F-RETAIL.external_sale`):
     * - Variant 1 (`Lost before actual receive`): `C1` completes external-paid attestation (`22,800` minor
     *   `CARD`, `cash_delta = 0`), stages `finOp1` (`SALE_FINALIZE`), drops outbound TCP request BEFORE Master
     *   receives it -> `Unresolved`, healed `lookup(finOp1)` sees no recorded sale (`!Recorded`), `pending()` retains
     *   `finOp1`, `SKU-A=12`, `SKU-B=10`, `D-A=100,000`, external attestation persists.
     * - Variant 2 (`Lookup while earlier writer may commit`): `C1` dispatches exact `finOp1` over TCP with
     *   `b.faultGate.armHoldNextOutbound()`, holding the request frame in flight while Master verifies
     *   `LookupReply.AbsentAtCurrentWriter` (`SKU-A=12`, `D-A=100,000`) and `C1`'s `pending()` still holds `finOp1`
     *   (no fabricated rollback); releasing the held frame commits `finOp1` once (`net=20,000 / tax=2,800 / gross=22,800`,
     *   external `22,800`, `cash_delta=0 / D-A=100,000`, `SKU-A=11 / 44,000`, `SKU-B=9 / 54,000`, `issue_cost=10,000`),
     *   and `lookup(finOp1)` confirms `Recorded(APPLIED)`.
     * - Variant 3 (`Lost after durable commit`): Fresh `F-RETAIL.external_sale` `order2` (`22,800` external `CARD`,
     *   `cash_delta = 0`) staged as `finOp2`; Master drops outbound TCP reply AFTER durable commit -> `C1` sees
     *   `Unresolved`, reconnects over fresh TCP, recovers `finOp2` via lookup-only (`Recorded(APPLIED)`, zero duplicate,
     *   zero external re-charge), `C2` observes live `SKU-A` convergence (`12 -> 11 -> 10`), and cold Master reopen
     *   preserves exact ledgers.
     */
    @Test
    fun frozenLanD06LostRequestReplyAndLookupVersusLateCommitRace(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-d06-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        var keepLogs = false
        var cluster: ThreeProcessCluster? = null
        try {
            val actions = setOf(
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
            val c = startThreeProcessCluster(root, "LAN-D06", "LAN-D06", actions, actions)
            cluster = c
            val master = c.master
            val exchange = c.exchange
            val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
            val unit = id()
            val wh = id()
            val skuA = id()
            val skuB = id()
            val cardTender = id()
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
                committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "frozen.d06.init")))
                suspend fun cfg(r: LocalConfigurationRequestV1) =
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(r))))
                cfg(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن"), true)))
                cfg(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, wh, true)))
                cfg(LocalConfigurationRequestV1.InstallCompanySku(signedA))
                cfg(LocalConfigurationRequestV1.InstallCompanySku(signedB))
                cfg(
                    LocalConfigurationRequestV1.ConfigureTender(
                        null,
                        LocalTenderV1(cardTender, LocalNamesV1("Card Terminal", "جهاز بطاقة"), LocalExternalTenderKindV1.CARD, requiresTerminal = true, requiresReference = true, active = true),
                    ),
                )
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
                                "frozen.d06.opening",
                            ),
                        ),
                    ),
                )
                suspend fun cashCmd(r: LocalCashRequestV1) = committed(ep.execute(creds, LocalSalesCommands.cash(op(), r)))
                cashCmd(LocalCashRequestV1.ConfigureDrawer(drawerM, "Drawer M", Currency.EGP))
                cashCmd(LocalCashRequestV1.ConfigureCustodian(master.coordinates.firstActorId))
                cashCmd(LocalCashRequestV1.Open(cashM, drawerM, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), now())))
                cashCmd(LocalCashRequestV1.ConfigureDrawer(drawerA, "Drawer A", Currency.EGP))
                cashCmd(LocalCashRequestV1.ConfigureCustodian(c.actorA))
                cashCmd(LocalCashRequestV1.ConfigureDrawer(drawerB, "Drawer B", Currency.EGP))
                cashCmd(LocalCashRequestV1.ConfigureCustodian(c.actorB))
            }
            master.withActorClient("cashier.a", CASHIER_A_PASSWORD) { ep, creds ->
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashA, drawerA, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), now())))))
            }
            master.withActorClient("cashier.b", CASHIER_B_PASSWORD) { ep, creds ->
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashB, drawerB, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), now())))))
            }

            val fixturesJson = Json.encodeToString(
                D06FixturePayload.serializer(),
                D06FixturePayload(skuA.value, skuB.value, cardTender.value),
            )
            exchange.putText("d06.fixtures", fixturesJson)
            c.startHost()

            // Wait for C1 + C2 initial readiness (C1 conn 0, C2 conn 1)
            awaitKeyCheckingProcesses(exchange, "client2.d06-watching-12", c.procC1, c.procC2)

            // Variant 2: C1's exact finOp1 TCP frame is held in flight on C1's outbound socket!
            // Verify lookup on Master while earlier writer may still commit returns AbsentAtCurrentWriter (zero rollback, zero stock/cash/sale side effects!)
            val heldParts = awaitKeyCheckingProcesses(exchange, "client1.d06-v2-held", c.procC1, c.procC2).decodeToString().split("|")
            val heldFinOp1 = OperationId(heldParts[0])
            val heldOrder1 = DomainId(heldParts[1])
            val heldColl1 = DomainId(heldParts[2])
            val heldSale1 = DomainId(heldParts[3])
            val heldIssue1 = DomainId(heldParts[4])
            val heldOrderRev1 = Revision(heldParts[5].toLong())
            val heldCollRev1 = Revision(heldParts[6].toLong())
            val heldResRev1 = Revision(heldParts[7].toLong())
            master.withActorClient("cashier.a", CASHIER_A_PASSWORD, explicitDeviceMove = false) { ep, creds ->
                val finReq1 = LocalCollectionStockCodecV2.command(
                    heldFinOp1,
                    LocalCollectionStockRequestV2.Finalize(
                        heldOrder1, heldOrderRev1, heldColl1, heldCollRev1, heldResRev1, heldSale1, heldIssue1,
                    ),
                )
                val norm = LocalCollectionStockCodecV2.normalize(finReq1.payload)
                val digest = semanticDigest(master.coordinates.scope, c.actorA, finReq1.command, norm)
                val absent = ep.lookup(creds, OperationIdentity(master.coordinates.scope.branchId, heldFinOp1, c.actorA, 1, digest.value))
                assertIs<LookupReply.AbsentAtCurrentWriter>(absent, "Lookup while earlier TCP writer is held must report AbsentAtCurrentWriter, got $absent")
            }
            master.withOwnerClient { ep, creds ->
                val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload).rows.single()
                assertEquals(12L, qA.onHand.scaled, "Held in-flight finalize must not have debited SKU-A yet")
            }
            assertEquals(100_000L, master.readCashSession("cashier.a", CASHIER_A_PASSWORD, cashA).expectedCash.minor, "External sale cash_delta must remain 0")
            exchange.putText("master.d06-v2-release", "release")

            // Wait for Variant 1 (lost request before receive) & Variant 2 (held late commit) completion on order1
            val sale1Id = DomainId(awaitKeyCheckingProcesses(exchange, "client1.d06-sale1-committed", c.procC1, c.procC2).decodeToString())
            // Verify exact F-RETAIL.external_sale ledgers after sale1:
            master.withOwnerClient { ep, creds ->
                val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload).rows.single()
                val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuB))).payload).rows.single()
                val cA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuA))).payload).rows.single()
                val cB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuB))).payload).rows.single()
                assertEquals(11L, qA.onHand.scaled)
                assertEquals(0L, qA.reserved.scaled)
                assertEquals(44_000L, cA.carryingValue.minor)
                assertEquals(9L, qB.onHand.scaled)
                assertEquals(0L, qB.reserved.scaled)
                assertEquals(54_000L, cB.carryingValue.minor)
                assertEquals(10_000L, (48_000L - cA.carryingValue.minor) + (60_000L - cB.carryingValue.minor))
                val paid1 = assertIs<LocalCollectionReadResultV1.PaidSale>(LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(sale1Id)))).payload)).value
                assertEquals(money(22_800), paid1.payable)
                assertEquals(20_000L, paid1.components.filter { it.kind == "ITEM_NET" }.sumOf { it.amount.minor })
                assertEquals(2_800L, paid1.components.filter { it.kind == "ITEM_TAX" }.sumOf { it.amount.minor })
                assertEquals(money(22_800), paid1.tenders.single().amount)
                assertEquals("CARD", paid1.tenders.single().tender.kind)
            }
            assertEquals(100_000L, master.readCashSession("cashier.a", CASHIER_A_PASSWORD, cashA).expectedCash.minor, "External sale must have cash_delta=0 (drawer stays 100,000)")
            awaitKeyCheckingProcesses(exchange, "client2.d06-converged-11", c.procC1, c.procC2)
            exchange.putText("master.d06-sale1-verified", "ok")

            // Variant 3: C1 reconnected cleanly right before sale2 so latestAcceptedConnectionIndex() IS C1's exact connection!
            val sale2Id = DomainId(awaitKeyCheckingProcesses(exchange, "client1.d06-sale2-staged", c.procC1, c.procC2).decodeToString())
            val connIdxForSale2 = c.latestAcceptedConnectionIndex()
            master.withOwnerClient { ep, creds ->
                try {
                    c.replyDropper.armDropOutboundForConnectionWhen(connIdxForSale2) {
                        runBlocking {
                            val qReply = ep.read(creds, LocalStockCommands.quantities(skuA))
                            qReply is ReadReply.Data &&
                                LocalStockQueries.decodeQuantities(qReply.payload).rows.single().onHand.scaled == 10L
                        }
                    }
                    exchange.putText("master.d06-drop-armed", "armed")
                    awaitKeyCheckingProcesses(exchange, "client1.d06-drop-observed", c.procC1, c.procC2)
                } finally {
                    c.replyDropper.disarm()
                }
                val qAfterDrop = LocalStockQueries.decodeQuantities(
                    assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload,
                ).rows.single()
                assertEquals(10L, qAfterDrop.onHand.scaled, "Master must have durably committed sale 2 before C1 lookup recovery")
            }
            exchange.putText("master.d06-recover-go", "go")
            awaitKeyCheckingProcesses(exchange, "client1.d06-done", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.d06-converged-10", c.procC1, c.procC2)

            exchange.putText("clients.release", "release")
            finishClusterProcesses(root, c.procC1, c.procC2) { keepLogs = true }
            c.host?.close()

            suspend fun verifyFinalD06Ledger(phase: String) {
                master.withOwnerClient { ep, creds ->
                    val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload).rows.single()
                    val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuB))).payload).rows.single()
                    val cA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuA))).payload).rows.single()
                    val cB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuB))).payload).rows.single()
                    assertEquals(10L, qA.onHand.scaled, "$phase SKU-A onHand")
                    assertEquals(0L, qA.reserved.scaled, "$phase SKU-A reserved")
                    assertEquals(40_000L, cA.carryingValue.minor, "$phase SKU-A value")
                    assertEquals(8L, qB.onHand.scaled, "$phase SKU-B onHand")
                    assertEquals(0L, qB.reserved.scaled, "$phase SKU-B reserved")
                    assertEquals(48_000L, cB.carryingValue.minor, "$phase SKU-B value")
                    for ((label, sid) in listOf("sale1" to sale1Id, "sale2" to sale2Id)) {
                        val paid = assertIs<LocalCollectionReadResultV1.PaidSale>(LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(sid)))).payload)).value
                        assertEquals(money(22_800), paid.payable, "$phase $label payable")
                        assertEquals(20_000L, paid.components.filter { it.kind == "ITEM_NET" }.sumOf { it.amount.minor }, "$phase $label net")
                        assertEquals(2_800L, paid.components.filter { it.kind == "ITEM_TAX" }.sumOf { it.amount.minor }, "$phase $label tax")
                        assertEquals("CARD", paid.tenders.single().tender.kind, "$phase $label tender kind")
                    }
                }
                assertEquals(100_000L, master.readCashSession(MASTER_LOGIN, MASTER_PASSWORD, cashM).expectedCash.minor, "$phase D-M cash delta must be 0")
                assertEquals(100_000L, master.readCashSession("cashier.a", CASHIER_A_PASSWORD, cashA).expectedCash.minor, "$phase D-A cash delta must be 0")
                assertEquals(100_000L, master.readCashSession("cashier.b", CASHIER_B_PASSWORD, cashB).expectedCash.minor, "$phase D-B cash delta must be 0")
            }

            verifyFinalD06Ledger("before-cold-reopen")
            master.reopenCold()
            verifyFinalD06Ledger("after-cold-reopen")
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            withContext(NonCancellable) {
                cluster?.let { c ->
                    runCatching { c.host?.close() }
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
     * Frozen `LAN-D09` (`F-BASE` + `F-RETAIL`):
     * Concurrent returns cannot exceed one remaining `SKU-A` entitlement (`11,400` minor):
     * - Variant 1 (`C1 ordered first`, `sale1`): Two independent qualified return cases compete for `sale1`'s
     *   single `1 SKU-A` entitlement (`cashier.a` ordered first); `case1A` wins (`entitlement 1 -> 0`, `RELEASED`
     *   stock restoration `11 -> 12 / 44,000 -> 48,000` once), `case1B` fails closed with `RETURN_ENTITLEMENT_EXHAUSTED`
     *   (zero effects); `C1` pays cash refund `11,400` over real TCP from `D-A` (`122,800 -> 111,400`), `D-B` stays
     *   `100,000`, and `C2` cannot refund against the consumed entitlement.
     * - Variant 2 + 3 (`C2 ordered first` + `Winning refund reply unknown`, `sale2`): On `sale2` (`C1` sells `1 SKU-A + 1 SKU-B`),
     *   two independent qualified return cases compete with `cashier.b` (`case2B`) ordered first -> `case2B` wins
     *   (`entitlement 1 -> 0`, stock restored `11 -> 12` once), `case2A` fails closed with `RETURN_ENTITLEMENT_EXHAUSTED`.
     *   `C2` executes physical cash refund `11,400` from `D-B` with wire-level TCP outbound reply drop on `Apply` ->
     *   `C2` receives `Unresolved` while Master committed `D-B: 100,000 -> 88,600`; while `C2`'s reply is unknown,
     *   entitlement stays `0` and a fresh `cashier.a` return attempt is refused with `RETURN_ENTITLEMENT_EXHAUSTED`;
     *   `C2` reconnects over fresh TCP, recovers winning refund (`FINANCIALLY_APPLIED`, zero duplicate), acknowledges,
     *   and cold Master reopen preserves all exact ledgers.
     */
    @Test
    fun frozenLanD09ConcurrentReturnsCannotExceedOneRemainingEntitlement(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-d09-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        var keepLogs = false
        var cluster: ThreeProcessCluster? = null
        try {
            val actions = setOf(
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
                SecurityAction.RETURN_RECEIPT_LOOKUP,
                SecurityAction.RETURN_CLAIM,
                SecurityAction.RETURN_ACCEPT,
                SecurityAction.REFUND_RECORD,
                SecurityAction.OPERATION_RESULT_RECOVERY,
            )
            val c = startThreeProcessCluster(root, "LAN-D09", "LAN-D09", actions, actions)
            cluster = c
            val master = c.master
            val exchange = c.exchange
            val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
            val unit = id()
            val wh = id()
            val skuA = id()
            val skuB = id()
            val drawerM = id(); val cashM = id()
            val drawerA = id(); val cashA = id()
            val drawerB = id(); val cashB = id()
            val unitDef = CatalogUnit(unit, Code.exact("EA"), UnitDimension.COUNT, 0)
            val returnPromise = LocalRetailReturnPromiseV1(
                id(), Revision(1), "SYNTHETIC", "Synthetic 14 day promise",
                "وعد إرجاع اختبار", changeOfMindReceiptWindowDays = 14,
            )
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
                    returnPromise = returnPromise,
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
                    returnPromise = returnPromise,
                ),
            )
            val signedRights = master.publishSignedReturnRights(
                LocalPublishedReturnRightsPolicy(
                    company, id(), id(), Revision(1), "EG",
                    "https://cpa.gov.eg/en-us/Consumer-Rights", "2026-11-14",
                    listOf(LocalReturnRightsRule("SYNTHETIC", LocalReturnRightsReason.CHANGE_OF_MIND, LocalReturnRightsTreatment.RECEIPT_WINDOW, receiptWindowDays = 14)),
                    "Synthetic continuing rights", "حقوق مستمرة اختبار",
                ),
            )

            master.withOwnerClient { ep, creds ->
                committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "frozen.d09.init")))
                suspend fun cfg(r: LocalConfigurationRequestV1) =
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(r))))
                cfg(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن"), true)))
                cfg(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, wh, true)))
                cfg(LocalConfigurationRequestV1.InstallCompanySku(signedA))
                cfg(LocalConfigurationRequestV1.InstallCompanySku(signedB))
                committed(
                    ep.execute(
                        creds,
                        LocalReturnRightsActivationCodecV1.activate(
                            op(),
                            LocalActivateReturnRightsV1(Revision(0), LocalReturnRightsPublicationCodec.signedPublication(signedRights)),
                        ),
                    ),
                )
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
                                "frozen.d09.opening",
                            ),
                        ),
                    ),
                )
                suspend fun cashCmd(r: LocalCashRequestV1) = committed(ep.execute(creds, LocalSalesCommands.cash(op(), r)))
                cashCmd(LocalCashRequestV1.ConfigureDrawer(drawerM, "Drawer M", Currency.EGP))
                cashCmd(LocalCashRequestV1.ConfigureCustodian(master.coordinates.firstActorId))
                cashCmd(LocalCashRequestV1.Open(cashM, drawerM, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), now())))
                cashCmd(LocalCashRequestV1.ConfigureDrawer(drawerA, "Drawer A", Currency.EGP))
                cashCmd(LocalCashRequestV1.ConfigureCustodian(c.actorA))
                cashCmd(LocalCashRequestV1.ConfigureDrawer(drawerB, "Drawer B", Currency.EGP))
                cashCmd(LocalCashRequestV1.ConfigureCustodian(c.actorB))
            }
            master.withActorClient("cashier.a", CASHIER_A_PASSWORD) { ep, creds ->
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashA, drawerA, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), now())))))
            }
            master.withActorClient("cashier.b", CASHIER_B_PASSWORD) { ep, creds ->
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashB, drawerB, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), now())))))
            }

            exchange.putText("d09.fixtures", Json.encodeToString(D09FixturePayload.serializer(), D09FixturePayload(skuA.value, skuB.value)))
            c.startHost()

            data class PreparedReturnCases(
                val caseA: DomainId,
                val qualifyOpA: OperationId,
                val caseB: DomainId,
                val qualifyOpB: OperationId,
                val origPaymentId: DomainId,
                val portionAId: DomainId,
            )

            suspend fun prepareReceiptAndTwoQualifiedCases(saleId: DomainId, orderId: DomainId, label: String): PreparedReturnCases {
                var origPaymentId: DomainId? = null
                var portionAId: DomainId? = null
                var portionBId: DomainId? = null
                master.withActorClient("cashier.a", CASHIER_A_PASSWORD) { ep, creds ->
                    val orderView = LocalOrderReadCodec.decode(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalOrderReadCodec.request(LocalOrderQueryV1.Order(orderId)))).payload,
                    ).orders.single()
                    portionAId = orderView.selection.lines.single { it.itemId == skuA }.portionId
                    portionBId = orderView.selection.lines.single { it.itemId == skuB }.portionId
                }
                val resolvedPortionA = checkNotNull(portionAId)
                val resolvedPortionB = checkNotNull(portionBId)
                master.withOwnerClient { ep, creds ->
                    val paidSale = assertIs<LocalCollectionReadResultV1.PaidSale>(
                        LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(saleId)))).payload),
                    ).value
                    origPaymentId = paidSale.tenders.single().originalPaymentId
                    val receiptBefore = assertIs<LocalReturnReadResultV1.Receipt>(
                        LocalReturnReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalReturnReadCodec.request(LocalReturnQueryV1.Receipt(saleId)))).payload),
                    )
                    assertEquals(1L, receiptBefore.lines.single { it.portionId == resolvedPortionA }.remainingQuantity.scaled)
                    committed(
                        ep.execute(
                            creds,
                            LocalRetailCustomerReceiptCodec.command(
                                op(),
                                LocalRetailCustomerReceiptRequestV1(
                                    saleId, Revision(0), now(), "Africa/Cairo",
                                    LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER,
                                    listOf(
                                        LocalRetailCustomerReceiptPortionV1(resolvedPortionA, qty(unit, 1)),
                                        LocalRetailCustomerReceiptPortionV1(resolvedPortionB, qty(unit, 1)),
                                    ).sortedBy { it.portionId.value },
                                ),
                            ),
                        ),
                    )
                }
                val finalOrigPaymentId = checkNotNull(origPaymentId)
                val finalPortionAId = checkNotNull(portionAId)
                suspend fun recordAndQualify(login: String, password: String, tag: String): Pair<DomainId, OperationId> {
                    val cid = id()
                    var qOp: OperationId? = null
                    master.withActorClient(login, password) { ep, creds ->
                        val claimedAt = now()
                        val facts = LocalReturnCaseFactsV1(
                            LocalReturnClaimFactsV1(saleId, finalPortionAId, qty(unit, 1), null, claimedAt, "frozen.d09.$label.$tag", LocalCashEvidenceV1(id(), claimedAt)),
                            "UNCHANGED", LocalReturnRequestedRemedyV1.REFUND, "Africa/Cairo", LocalReturnClaimReasonV1.CHANGE_OF_MIND,
                        )
                        committed(ep.execute(creds, LocalReturnCaseCommandCodecV1.command(op(), LocalReturnCaseRequestV1.Record(cid, facts))))
                        committed(
                            ep.execute(
                                creds,
                                LocalReturnCaseCommandCodecV1.command(
                                    op(),
                                    LocalReturnCaseRequestV1.AppendReceiptEvidence(
                                        cid, Revision(0),
                                        LocalReturnCaseReceiptBindingV1(saleId, finalPortionAId, qty(unit, 1), LocalCashEvidenceV1(id(), now())),
                                    ),
                                ),
                            ),
                        )
                        val inspectedAt = now()
                        val qCmd = LocalReturnCaseCommandCodecV1.command(
                            op(),
                            LocalReturnCaseRequestV1.Qualify(
                                cid, Revision(1), Revision(0),
                                ordinaryInspection = LocalReturnOrdinaryInspectionV1(LocalReturnInspectionConditionV1.UNCHANGED, LocalCashEvidenceV1(id(), inspectedAt), inspectedAt.canonicalString()),
                            ),
                        )
                        committed(ep.execute(creds, qCmd))
                        qOp = qCmd.operationId
                    }
                    return cid to checkNotNull(qOp)
                }
                val (aId, aQ) = recordAndQualify("cashier.a", CASHIER_A_PASSWORD, "a")
                val (bId, bQ) = recordAndQualify("cashier.b", CASHIER_B_PASSWORD, "b")
                return PreparedReturnCases(aId, aQ, bId, bQ, finalOrigPaymentId, finalPortionAId)
            }

            suspend fun restoreReturnedUnit(saleId: DomainId, caseId: DomainId, returnId: DomainId) {
                master.withOwnerClient { ep, creds ->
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
                }
            }

            // === Variant 1: C1 ordered first (sale1) ===
            val sale1Parts = awaitKeyCheckingProcesses(exchange, "client1.d09-sale1-done", c.procC1, c.procC2).decodeToString().split("|")
            val sale1Id = DomainId(sale1Parts[0]); val order1Id = DomainId(sale1Parts[1])
            val cases1 = prepareReceiptAndTwoQualifiedCases(sale1Id, order1Id, "v1")
            val ret1A = id()
            val ret1B = id()
            // C1 (cashier.a) accepts first -> consumes entitlement 1 -> 0
            master.withActorClient("cashier.a", CASHIER_A_PASSWORD) { ep, creds ->
                committed(
                    ep.execute(
                        creds,
                        LocalReturnCaseCommandCodecV1.command(
                            op(),
                            LocalReturnCaseRequestV1.Accept(
                                cases1.caseA, Revision(2), cases1.qualifyOpA, Revision(0), Revision(0),
                                ret1A, LocalReturnDispositionV1.INSPECTED_SELLABLE, LocalCashEvidenceV1(id(), now()),
                            ),
                        ),
                    ),
                )
            }
            // C2 (cashier.b) attempts to accept the same exhausted unit -> refused RETURN_ENTITLEMENT_EXHAUSTED (zero effects)
            master.withActorClient("cashier.b", CASHIER_B_PASSWORD) { ep, creds ->
                val loseStale = assertIs<MutationReply.Recorded>(
                    ep.execute(
                        creds,
                        LocalReturnCaseCommandCodecV1.command(
                            op(),
                            LocalReturnCaseRequestV1.Accept(
                                cases1.caseB, Revision(2), cases1.qualifyOpB, Revision(0), Revision(0),
                                ret1B, LocalReturnDispositionV1.INSPECTED_SELLABLE, LocalCashEvidenceV1(id(), now()),
                            ),
                        ),
                    ),
                )
                assertFalse(loseStale.committed, "Loser stale-entitlement accept must be rejected")
                val loseFresh = assertIs<MutationReply.Recorded>(
                    ep.execute(
                        creds,
                        LocalReturnCaseCommandCodecV1.command(
                            op(),
                            LocalReturnCaseRequestV1.Accept(
                                cases1.caseB, Revision(2), cases1.qualifyOpB, Revision(1), Revision(0),
                                id(), LocalReturnDispositionV1.INSPECTED_SELLABLE, LocalCashEvidenceV1(id(), now()),
                            ),
                        ),
                    ),
                )
                assertFalse(loseFresh.committed, "Loser fresh-entitlement accept must be rejected")
                val refused = assertIs<LocalReturnCaseResultV1.Refused>(LocalReturnCaseCommandCodecV1.decodeResult(loseFresh.result))
                assertEquals("RETURN_ENTITLEMENT_EXHAUSTED", refused.reason)
            }
            restoreReturnedUnit(sale1Id, cases1.caseA, ret1A)
            // C1 pays cash refund 11,400 from D-A (122,800 -> 111,400)
            exchange.putText("d09.v1-c1-refund", "${sale1Id.value}|${cases1.caseA.value}|${ret1A.value}|${cases1.origPaymentId.value}")
            awaitKeyCheckingProcesses(exchange, "client1.d09-v1-refunded", c.procC1, c.procC2)

            // Verify Variant 1 ledgers: SKU-A=12/48,000, D-A=111,400, D-B=100,000, entitlement SKU-A remaining=0
            master.withOwnerClient { ep, creds ->
                val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload).rows.single()
                val cA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuA))).payload).rows.single()
                assertEquals(12L, qA.onHand.scaled)
                assertEquals(48_000L, cA.carryingValue.minor)
                val r1 = assertIs<LocalReturnReadResultV1.Receipt>(LocalReturnReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalReturnReadCodec.request(LocalReturnQueryV1.Receipt(sale1Id)))).payload))
                assertEquals(0L, r1.lines.single { it.portionId == cases1.portionAId }.remainingQuantity.scaled)
            }
            assertEquals(111_400L, master.readCashSession("cashier.a", CASHIER_A_PASSWORD, cashA).expectedCash.minor)
            assertEquals(100_000L, master.readCashSession("cashier.b", CASHIER_B_PASSWORD, cashB).expectedCash.minor)

            // === Variant 2 + 3: C2 ordered first + Winning refund reply unknown (sale2) ===
            exchange.putText("d09.v2-go", "go")
            val sale2Parts = awaitKeyCheckingProcesses(exchange, "client1.d09-sale2-done", c.procC1, c.procC2).decodeToString().split("|")
            val sale2Id = DomainId(sale2Parts[0]); val order2Id = DomainId(sale2Parts[1])
            val cases2 = prepareReceiptAndTwoQualifiedCases(sale2Id, order2Id, "v2")
            val ret2B = id()
            // C2 (cashier.b) accepts first -> consumes entitlement 1 -> 0
            master.withActorClient("cashier.b", CASHIER_B_PASSWORD) { ep, creds ->
                committed(
                    ep.execute(
                        creds,
                        LocalReturnCaseCommandCodecV1.command(
                            op(),
                            LocalReturnCaseRequestV1.Accept(
                                cases2.caseB, Revision(2), cases2.qualifyOpB, Revision(0), Revision(0),
                                ret2B, LocalReturnDispositionV1.INSPECTED_SELLABLE, LocalCashEvidenceV1(id(), now()),
                            ),
                        ),
                    ),
                )
            }
            // C1 (cashier.a) loses with RETURN_ENTITLEMENT_EXHAUSTED
            master.withActorClient("cashier.a", CASHIER_A_PASSWORD) { ep, creds ->
                val loseFresh = assertIs<MutationReply.Recorded>(
                    ep.execute(
                        creds,
                        LocalReturnCaseCommandCodecV1.command(
                            op(),
                            LocalReturnCaseRequestV1.Accept(
                                cases2.caseA, Revision(2), cases2.qualifyOpA, Revision(1), Revision(0),
                                id(), LocalReturnDispositionV1.INSPECTED_SELLABLE, LocalCashEvidenceV1(id(), now()),
                            ),
                        ),
                    ),
                )
                assertFalse(loseFresh.committed)
                val refused = assertIs<LocalReturnCaseResultV1.Refused>(LocalReturnCaseCommandCodecV1.decodeResult(loseFresh.result))
                assertEquals("RETURN_ENTITLEMENT_EXHAUSTED", refused.reason)
            }
            restoreReturnedUnit(sale2Id, cases2.caseB, ret2B)

            // C2 reconnects cleanly and stages Apply; Master arms TCP reply drop on C2's exact accepted connection once D-B drops to 88,600!
            exchange.putText("d09.v2-c2-refund", "${sale2Id.value}|${cases2.caseB.value}|${ret2B.value}|${cases2.origPaymentId.value}")
            awaitKeyCheckingProcesses(exchange, "client2.d09-v2-apply-staged", c.procC1, c.procC2)
            val c2ConnIdx = c.latestAcceptedConnectionIndex()
            master.withActorClient("cashier.b", CASHIER_B_PASSWORD, explicitDeviceMove = false) { ep, creds ->
                try {
                    c.replyDropper.armDropOutboundForConnectionWhen(c2ConnIdx) {
                        runBlocking {
                            val reply = ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashB)))
                            reply is ReadReply.Data &&
                                (LocalCashReadCodec.decode(reply.payload) as? LocalCashReadResultV1.Session)?.session?.expectedCash?.minor == 88_600L
                        }
                    }
                    exchange.putText("master.d09-drop-armed", "armed")
                    awaitKeyCheckingProcesses(exchange, "client2.d09-v2-reply-lost", c.procC1, c.procC2)
                } finally {
                    c.replyDropper.disarm()
                }
            }

            // While C2's winning refund reply is unknown, verify entitlement stays 0 and loser C1 is still refused!
            master.withActorClient("cashier.a", CASHIER_A_PASSWORD) { ep, creds ->
                val retryLose = assertIs<MutationReply.Recorded>(
                    ep.execute(
                        creds,
                        LocalReturnCaseCommandCodecV1.command(
                            op(),
                            LocalReturnCaseRequestV1.Accept(
                                cases2.caseA, Revision(2), cases2.qualifyOpA, Revision(1), Revision(0),
                                id(), LocalReturnDispositionV1.INSPECTED_SELLABLE, LocalCashEvidenceV1(id(), now()),
                            ),
                        ),
                    ),
                )
                assertFalse(retryLose.committed)
                assertEquals("RETURN_ENTITLEMENT_EXHAUSTED", assertIs<LocalReturnCaseResultV1.Refused>(LocalReturnCaseCommandCodecV1.decodeResult(retryLose.result)).reason)
            }
            exchange.putText("master.d09-v2-recover-go", "go")
            awaitKeyCheckingProcesses(exchange, "client2.d09-v2-recovered", c.procC1, c.procC2)

            exchange.putText("clients.release", "release")
            finishClusterProcesses(root, c.procC1, c.procC2) { keepLogs = true }
            c.host?.close()

            suspend fun verifyFinalD09Ledger(phase: String) {
                master.withOwnerClient { ep, creds ->
                    val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload).rows.single()
                    val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuB))).payload).rows.single()
                    val cA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuA))).payload).rows.single()
                    val cB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuB))).payload).rows.single()
                    assertEquals(12L, qA.onHand.scaled, "$phase SKU-A restored twice across 2 sales (12 - 2 + 2 = 12)")
                    assertEquals(0L, qA.reserved.scaled, "$phase SKU-A reserved")
                    assertEquals(48_000L, cA.carryingValue.minor, "$phase SKU-A value")
                    assertEquals(8L, qB.onHand.scaled, "$phase SKU-B onHand (2 sold, 0 returned)")
                    assertEquals(48_000L, cB.carryingValue.minor, "$phase SKU-B value")
                }
                assertEquals(100_000L, master.readCashSession(MASTER_LOGIN, MASTER_PASSWORD, cashM).expectedCash.minor, "$phase D-M")
                // D-A: 100,000 + 22,800 (sale1) - 11,400 (refund1) + 22,800 (sale2) = 134,200
                assertEquals(134_200L, master.readCashSession("cashier.a", CASHIER_A_PASSWORD, cashA).expectedCash.minor, "$phase D-A")
                // D-B: 100,000 - 11,400 (refund2, exact single debit across reply-loss recovery) = 88,600
                assertEquals(88_600L, master.readCashSession("cashier.b", CASHIER_B_PASSWORD, cashB).expectedCash.minor, "$phase D-B")
            }

            verifyFinalD09Ledger("before-cold-reopen")
            master.reopenCold()
            verifyFinalD09Ledger("after-cold-reopen")
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            withContext(NonCancellable) {
                cluster?.let { c ->
                    runCatching { c.host?.close() }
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
     * Frozen `LAN-D10` (`F-BASE` + `F-RESTAURANT`):
     * Kitchen `Start` versus confirmed before-start cancellation in both commit orders with automatic live
     * stock/station observation and cold Master reopen:
     * - Variant 1 (`Cancel commits before Start`, `portion1`): `M` sends `portion1` (`bread 10 -> 9`, `meat 1500 -> 1350`,
     *   `portion2` stays `NOT_SENT`), `C1` (`K1` Grill) reads `portion1` `QUEUED` over real TCP (`KITCHEN` profile) and
     *   `C2` observes live `bread = 9` over real TCP (`LAN_BUSINESS`); `M` requests `Cancel` (`CANCEL_PENDING`), `K1` and
     *   `K2` confirm unstarted (`CONFIRM_UNSTARTED(RELEASED)`) on Master -> `CANCELLED_BEFORE_START` (`CANCEL_CONFIRMED`),
     *   exact reversal of `1 bread / 150 g meat` (`bread = 10 / 5,000`, `meat = 1,500 / 6,000`), live `C2` convergence
     *   `9 -> 10`; subsequent stale & fresh `C1` (`K1`) `Station(START)` attempts over real TCP (`KITCHEN`) are rejected
     *   (`committed=false`).
     * - Variant 2 (`Start commits before Cancel`, `portion2`): `M` sends `portion2` (`bread 10 -> 9`, `meat 1500 -> 1350`,
     *   live `C2` convergence `10 -> 9`), `C1` (`K1` Grill) commits `Station(START)` over real TCP (`KITCHEN`) while `K2`
     *   remains `QUEUED` -> `PREPARING` (`tasks.any { it.startedAt != null }`); `M` requests `Cancel` (`CANCEL_PENDING`);
     *   `K2` `CONFIRM_UNSTARTED` is rejected (`committed=false`); `K1` executes `DiscardStarted` -> `WASTE_AFTER_START`
     *   (`bread=9 / 4,500`, `meat=1,350 / 5,400`, zero automatic restock, zero second negative issue, `D-M=100,000`);
     *   duplicate `DiscardStarted` and subsequent `C1` (`K1`) `Station(START)` over real TCP (`KITCHEN`) are rejected;
     *   cold Master reopen preserves exact state.
     */
    @Test
    fun frozenLanD10KitchenStartVersusConfirmedBeforeStartCancellation(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-d10-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        var keepLogs = false
        var cluster: ThreeProcessCluster? = null
        try {
            val grillStation = id()
            val assemblyStation = id()
            val actionsA = setOf(
                SecurityAction.CATALOG_READ,
                SecurityAction.INVENTORY_QUANTITY_READ,
                SecurityAction.KITCHEN_TASK,
                SecurityAction.OPERATION_RESULT_RECOVERY,
            )
            val actionsB = setOf(
                SecurityAction.CATALOG_READ,
                SecurityAction.INVENTORY_QUANTITY_READ,
                SecurityAction.KITCHEN_TASK,
                SecurityAction.OPERATION_RESULT_RECOVERY,
            )
            val c = startThreeProcessCluster(
                root, "LAN-D10", "LAN-D10",
                actionsA, actionsB,
                kitchenStationsMaster = setOf(grillStation, assemblyStation),
                kitchenTargetsA = setOf(grillStation),
                kitchenTargetsB = setOf(assemblyStation),
            )
            cluster = c
            val master = c.master
            val exchange = c.exchange
            val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
            val each = id(); val gram = id()
            val wh = id()
            val breadSku = id(); val meatSku = id(); val burgerSku = id()
            val recipeId = id(); val choiceId = id()
            val routeKeyGrill = id(); val routeKeyAssembly = id()
            val drawerM = id(); val cashM = id()

            val signedActivity = master.publishSignedActivity(
                LocalPublishedCompanyActivityProfileV1(
                    company, id(), id(), Revision(1), setOf(LocalSalesActivity.RESTAURANT),
                ),
            )
            val signedBread = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), breadSku, id(), Revision(1), Revision(1),
                    LocalNamesV1("Burger Bread", "خبز برجر"), "ING-BREAD", emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, false, true, emptyList(),
                    emptyList(), unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                ),
            )
            val signedMeat = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), meatSku, id(), Revision(1), Revision(1),
                    LocalNamesV1("Burger Meat G", "لحم برجر"), "ING-MEAT", emptyList(), gram, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, false, true, emptyList(),
                    emptyList(), unitDefinitions = listOf(CatalogUnit(gram, Code.exact("G"), UnitDimension.MASS, 0)),
                ),
            )
            val signedBurger = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), burgerSku, id(), Revision(1), Revision(1),
                    LocalNamesV1("Classic Burger", "برجر كلاسيك"), "FOOD-BURGER", emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.MADE_TO_ORDER, false, false, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), "DINE_IN", 0, qty(each, 1), effectiveFrom = effectiveFrom,
                            unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                ),
            )
            val signedRecipe = master.publishSignedRecipe(
                LocalPublishedFoodRecipeV1(
                    company, id(), recipeId, Revision(1), burgerSku, Revision(1), qty(each, 1), qty(each, 1),
                    listOf(
                        LocalFoodRecipeChoiceV1(
                            choiceId, LocalNamesV1("Standard Burger", "برجر عادي"), emptyList(),
                            listOf(
                                LocalFoodIngredientDefinitionV1(id(), breadSku, Revision(1), qty(each, 1)),
                                LocalFoodIngredientDefinitionV1(id(), meatSku, Revision(1), qty(gram, 150)),
                            ),
                            listOf(routeKeyGrill, routeKeyAssembly),
                            burgerSku,
                        ),
                    ),
                    true,
                ),
            )

            lateinit var catalogRev: Revision
            master.withOwnerClient { ep, creds ->
                committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "frozen.d10.init")))
                committed(
                    ep.execute(
                        creds,
                        LocalBranchActivityCodecV1.activateInitial(
                            op(),
                            LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)),
                        ),
                    ),
                )
                suspend fun cfg(r: LocalConfigurationRequestV1) =
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(r))))
                cfg(LocalConfigurationRequestV1.InstallCompanySku(signedBread))
                cfg(LocalConfigurationRequestV1.InstallCompanySku(signedMeat))
                cfg(LocalConfigurationRequestV1.InstallCompanySku(signedBurger))
                cfg(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Kitchen WH", "مخزن المطبخ"), true)))
                for ((sku, quantity, value) in listOf(
                    Triple(breadSku, qty(each, 10), money(5_000)),
                    Triple(meatSku, qty(gram, 1_500), money(6_000)),
                )) {
                    val basis = id(); val alloc = id()
                    cfg(
                        LocalConfigurationRequestV1.ApproveReceiving(
                            LocalReceivingApprovalV1(
                                basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                                listOf(LocalApprovedStockLineV1(alloc, sku, wh, quantity, value, false)),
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
                                    "frozen.d10.opening",
                                ),
                            ),
                        ),
                    )
                }
                committed(ep.execute(creds, LocalFoodConfigurationCodecV1.command(op(), LocalFoodConfigurationRequestV1.Station(null, LocalFoodStationDefinitionV1(grillStation, LocalNamesV1("Grill K1", "شواية"), FoodStationDeliveryMode.DISPLAY, true)))))
                committed(ep.execute(creds, LocalFoodConfigurationCodecV1.command(op(), LocalFoodConfigurationRequestV1.Station(null, LocalFoodStationDefinitionV1(assemblyStation, LocalNamesV1("Assembly K2", "تجميع"), FoodStationDeliveryMode.DISPLAY, true)))))
                committed(ep.execute(creds, LocalFoodConfigurationCodecV1.command(op(), LocalFoodConfigurationRequestV1.InstallRecipe(signedRecipe))))
                committed(
                    ep.execute(
                        creds,
                        LocalFoodConfigurationCodecV1.command(
                            op(),
                            LocalFoodConfigurationRequestV1.Route(
                                null,
                                LocalFoodRecipeRouteV1(
                                    id(), recipeId, Revision(1), LocalSalesActivity.RESTAURANT, LocalSalesChannel.DINE_IN, wh,
                                    listOf(LocalFoodRouteTargetV1(routeKeyGrill, grillStation), LocalFoodRouteTargetV1(routeKeyAssembly, assemblyStation)),
                                    true,
                                ),
                            ),
                        ),
                    ),
                )
                val menu = LocalFoodMenuCodecV1.result(assertIs<ReadReply.Data>(ep.read(creds, LocalFoodMenuCodecV1.read(LocalFoodMenuQueryV1(recipeId)))).payload)
                catalogRev = checkNotNull(menu.catalogRevision)
                suspend fun cashCmd(r: LocalCashRequestV1) = committed(ep.execute(creds, LocalSalesCommands.cash(op(), r)))
                cashCmd(LocalCashRequestV1.ConfigureDrawer(drawerM, "Drawer M", Currency.EGP))
                cashCmd(LocalCashRequestV1.ConfigureCustodian(master.coordinates.firstActorId))
                cashCmd(LocalCashRequestV1.Open(cashM, drawerM, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), now())))
            }

            val orderId = id()
            val sortedPortions = listOf(id(), id()).sortedBy { it.value }
            val portion1 = sortedPortions[0]
            val portion2 = sortedPortions[1]

            exchange.putText(
                "d10.fixtures",
                Json.encodeToString(
                    D10FixturePayload.serializer(),
                    D10FixturePayload(orderId.value, portion1.value, portion2.value, grillStation.value, assemblyStation.value, breadSku.value),
                ),
            )
            c.startHost()

            // Wait for C2 live bread observer (10) & C1 KDS ready
            awaitKeyCheckingProcesses(exchange, "client2.d10-watching-10", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client1.d10-ready", c.procC1, c.procC2)

            suspend fun readFoodDetail(): LocalFoodOrderDetailV1 =
                master.withOwnerClient { ep, creds ->
                    checkNotNull(
                        LocalFoodReadCodecV1.result(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderId)))).payload,
                        ).detail,
                    )
                }

            // Create draft + QuotedAdd 2 portions, send ONLY portion1 first (bread 10 -> 9, meat 1500 -> 1350)
            master.withOwnerClient { ep, creds ->
                committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.ActivityProtected(
                                LocalFoodDraftCreateV1(orderId, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table D10")),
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
                                    orderId, Revision(1), catalogRev,
                                    listOf(
                                        LocalFoodPortionSelectionV1(portion1, burgerSku, recipeId, Revision(1), choiceId, emptyList(), qty(each, 1)),
                                        LocalFoodPortionSelectionV1(portion2, burgerSku, recipeId, Revision(1), choiceId, emptyList(), qty(each, 1)),
                                    ),
                                ),
                            ),
                        ),
                    ),
                )
                committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Preparation(LocalFoodRequestV1.Send(orderId, Revision(2), listOf(portion1))),
                        ),
                    ),
                )
            }
            awaitKeyCheckingProcesses(exchange, "client2.d10-bread-9-sent1", c.procC1, c.procC2)
            // C1 verifies portion1 is QUEUED on its K1 Grill station over real loopback TCP (KITCHEN profile)
            exchange.putText("d10.v1-check-k1-queued", "go")
            awaitKeyCheckingProcesses(exchange, "client1.d10-v1-k1-saw-queued", c.procC1, c.procC2)

            // === Variant 1: Cancel commits before Start on portion1 ===
            val dBeforeCancel1 = readFoodDetail()
            val sentOrderRev1 = dBeforeCancel1.summary.revision
            val sentPortionRev1 = dBeforeCancel1.portions.single { it.portionId == portion1 }.preparation.revision
            master.withOwnerClient { ep, creds ->
                committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Preparation(
                                LocalFoodRequestV1.Cancel(orderId, sentOrderRev1, portion1, sentPortionRev1, id()),
                            ),
                        ),
                    ),
                )
            }
            val dCancelPending1 = readFoodDetail()
            assertEquals(FoodPreparationStatus.CANCEL_PENDING, dCancelPending1.portions.single { it.portionId == portion1 }.preparation.status)
            // K1 confirms unstarted, then K2 confirms unstarted via Master owner (without stealing C1/C2 device sessions) -> CANCELLED_BEFORE_START -> bread 9 -> 10, meat 1350 -> 1500!
            master.withOwnerClient { ep, creds ->
                committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Preparation(
                                LocalFoodRequestV1.Station(
                                    orderId, dCancelPending1.summary.revision, portion1,
                                    dCancelPending1.portions.single { it.portionId == portion1 }.preparation.revision,
                                    grillStation, LocalFoodStationActionV1.CONFIRM_UNSTARTED, id(), FoodIngredientReturnDisposition.RELEASED,
                                ),
                            ),
                        ),
                    ),
                )
            }
            val dAfterK1 = readFoodDetail()
            master.withOwnerClient { ep, creds ->
                committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Preparation(
                                LocalFoodRequestV1.Station(
                                    orderId, dAfterK1.summary.revision, portion1,
                                    dAfterK1.portions.single { it.portionId == portion1 }.preparation.revision,
                                    assemblyStation, LocalFoodStationActionV1.CONFIRM_UNSTARTED, id(), FoodIngredientReturnDisposition.RELEASED,
                                ),
                            ),
                        ),
                    ),
                )
            }
            // C2 automatically converges bread 9 -> 10 over real TCP!
            awaitKeyCheckingProcesses(exchange, "client2.d10-v1-k2-confirmed-bread-10", c.procC1, c.procC2)

            val dCancelled1 = readFoodDetail()
            val p1Cancelled = dCancelled1.portions.single { it.portionId == portion1 }.preparation
            assertEquals(FoodPreparationStatus.CANCELLED_BEFORE_START, p1Cancelled.status)
            assertTrue(p1Cancelled.tasks.all { it.status == FoodStationStatus.CANCEL_CONFIRMED })
            assertEquals(FoodPreparationStatus.NOT_SENT, dCancelled1.portions.single { it.portionId == portion2 }.preparation.status)
            // Verify exact restored stock: bread=10/5,000, meat=1,500/6,000
            master.withOwnerClient { ep, creds ->
                val qBread = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(breadSku))).payload).rows.single()
                val qMeat = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(meatSku))).payload).rows.single()
                val cBread = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(breadSku))).payload).rows.single()
                val cMeat = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(meatSku))).payload).rows.single()
                assertEquals(10L, qBread.onHand.scaled)
                assertEquals(5_000L, cBread.carryingValue.minor)
                assertEquals(1500L, qMeat.onHand.scaled)
                assertEquals(6_000L, cMeat.carryingValue.minor)
            }
            // C1 tries stale (pre-cancel rev) & fresh (cancelled rev) Station(START) over real TCP (KITCHEN profile) -> both rejected!
            exchange.putText(
                "d10.v1-c1-late-start",
                "${sentOrderRev1.value}|${sentPortionRev1.value}|${dCancelled1.summary.revision.value}|${p1Cancelled.revision.value}",
            )
            awaitKeyCheckingProcesses(exchange, "client1.d10-v1-late-start-rejected", c.procC1, c.procC2)

            // === Variant 2: Start commits before Cancel on portion2 ===
            val dBeforeSend2 = readFoodDetail()
            master.withOwnerClient { ep, creds ->
                committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Preparation(LocalFoodRequestV1.Send(orderId, dBeforeSend2.summary.revision, listOf(portion2))),
                        ),
                    ),
                )
            }
            awaitKeyCheckingProcesses(exchange, "client2.d10-bread-9-sent2", c.procC1, c.procC2)
            val dSent2 = readFoodDetail()
            // C1 (K1) commits Station(START) over real loopback TCP (KITCHEN profile) while K2 remains QUEUED!
            exchange.putText(
                "d10.v2-c1-start",
                "${dSent2.summary.revision.value}|${dSent2.portions.single { it.portionId == portion2 }.preparation.revision.value}",
            )
            awaitKeyCheckingProcesses(exchange, "client1.d10-v2-k1-started", c.procC1, c.procC2)

            val dStarted2 = readFoodDetail()
            val p2Started = dStarted2.portions.single { it.portionId == portion2 }.preparation
            assertEquals(FoodPreparationStatus.PREPARING, p2Started.status)
            assertTrue(p2Started.tasks.any { it.startedAt != null })
            assertEquals(FoodStationStatus.STARTED, p2Started.tasks.single { it.stationId == grillStation }.status)
            assertEquals(FoodStationStatus.QUEUED, p2Started.tasks.single { it.stationId == assemblyStation }.status)

            // M requests cancellation on already-started portion2 -> CANCEL_PENDING
            master.withOwnerClient { ep, creds ->
                committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Preparation(
                                LocalFoodRequestV1.Cancel(orderId, dStarted2.summary.revision, portion2, p2Started.revision, id()),
                            ),
                        ),
                    ),
                )
            }
            val dCancelPending2 = readFoodDetail()
            val p2Pending = dCancelPending2.portions.single { it.portionId == portion2 }.preparation
            assertEquals(FoodPreparationStatus.CANCEL_PENDING, p2Pending.status)

            // K2 tries CONFIRM_UNSTARTED -> MUST be rejected (portion already started on K1, no automatic restock!)
            master.withOwnerClient { ep, creds ->
                val rej = ep.execute(
                    creds,
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Preparation(
                            LocalFoodRequestV1.Station(
                                orderId, dCancelPending2.summary.revision, portion2, p2Pending.revision,
                                assemblyStation, LocalFoodStationActionV1.CONFIRM_UNSTARTED, id(), FoodIngredientReturnDisposition.RELEASED,
                            ),
                        ),
                    ),
                )
                assertTrue(
                    (rej is MutationReply.Recorded && !rej.committed) ||
                        (rej is MutationReply.Deferred && rej.reason == DeferredReason.CURRENT_SOURCE_UNAVAILABLE),
                    "CONFIRM_UNSTARTED on already-started portion must be rejected, got $rej (${(rej as? MutationReply.Deferred)?.reason})",
                )
            }

            // K1 records DiscardStarted -> WASTE_AFTER_START without automatic restock or second negative issue!
            val dBeforeDiscard = readFoodDetail()
            val p2BeforeDiscard = dBeforeDiscard.portions.single { it.portionId == portion2 }.preparation
            master.withOwnerClient { ep, creds ->
                committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Preparation(
                                LocalFoodRequestV1.DiscardStarted(orderId, dBeforeDiscard.summary.revision, portion2, p2BeforeDiscard.revision, grillStation),
                            ),
                        ),
                    ),
                )
                val dupDisc = ep.execute(
                    creds,
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Preparation(
                            LocalFoodRequestV1.DiscardStarted(orderId, dBeforeDiscard.summary.revision.next(), portion2, p2BeforeDiscard.revision.next(), grillStation),
                        ),
                    ),
                )
                assertTrue(
                    (dupDisc is MutationReply.Recorded && !dupDisc.committed) ||
                        (dupDisc is MutationReply.Deferred && dupDisc.reason == DeferredReason.CURRENT_SOURCE_UNAVAILABLE),
                    "Duplicate DiscardStarted must be rejected, got $dupDisc (${(dupDisc as? MutationReply.Deferred)?.reason})",
                )
            }
            val dAfterDiscard = readFoodDetail()
            val p2AfterDiscard = dAfterDiscard.portions.single { it.portionId == portion2 }.preparation
            // C1 (K1) tries Station(START) over real TCP (KITCHEN profile) on WASTE_AFTER_START portion2 -> rejected!
            exchange.putText("d10.v2-c1-late-start", "${dAfterDiscard.summary.revision.value}|${p2AfterDiscard.revision.value}")
            awaitKeyCheckingProcesses(exchange, "client1.d10-v2-late-start-rejected", c.procC1, c.procC2)

            exchange.putText("clients.release", "release")
            finishClusterProcesses(root, c.procC1, c.procC2) { keepLogs = true }
            c.host?.close()

            suspend fun verifyFinalD10Ledger(phase: String) {
                val detail = readFoodDetail()
                val p1Final = detail.portions.single { it.portionId == portion1 }.preparation
                assertEquals(FoodPreparationStatus.CANCELLED_BEFORE_START, p1Final.status, "$phase portion1")
                assertTrue(p1Final.tasks.all { it.status == FoodStationStatus.CANCEL_CONFIRMED }, "$phase portion1 tasks")
                val p2Final = detail.portions.single { it.portionId == portion2 }.preparation
                assertEquals(FoodPreparationStatus.WASTE_AFTER_START, p2Final.status, "$phase portion2")
                assertTrue(p2Final.tasks.all { it.status == FoodStationStatus.CANCELLED }, "$phase portion2 tasks")
                master.withOwnerClient { ep, creds ->
                    val qBread = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(breadSku))).payload).rows.single()
                    val qMeat = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(meatSku))).payload).rows.single()
                    val cBread = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(breadSku))).payload).rows.single()
                    val cMeat = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(meatSku))).payload).rows.single()
                    assertEquals(9L, qBread.onHand.scaled, "$phase bread onHand (no restock, no second debit)")
                    assertEquals(4_500L, cBread.carryingValue.minor, "$phase bread value")
                    assertEquals(1350L, qMeat.onHand.scaled, "$phase meat onHand")
                    assertEquals(5_400L, cMeat.carryingValue.minor, "$phase meat value")
                    val sM = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashM)))).payload)).session
                    assertEquals(100_000L, sM.expectedCash.minor, "$phase D-M untouched")
                }
            }

            verifyFinalD10Ledger("before-cold-reopen")
            master.reopenCold()
            verifyFinalD10Ledger("after-cold-reopen")
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            withContext(NonCancellable) {
                cluster?.let { c ->
                    runCatching { c.host?.close() }
                    runCatching { c.procC1.destroyForcibly() }
                    runCatching { c.procC2.destroyForcibly() }
                    runCatching { c.master.close() }
                    runCatching { c.appScope.cancel() }
                }
                if (!keepLogs) runCatching { root.toFile().deleteRecursively() }
            }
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

        private val MASTER_ADMIN_ACTIONS = setOf(
            SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
            SecurityAction.DEVICE_ADMINISTRATION,
            SecurityAction.CATALOG_ACTIVATE,
            SecurityAction.WAREHOUSE_CONFIGURE,
            SecurityAction.OPENING_INVENTORY_APPROVE,
            SecurityAction.INVENTORY_ADJUST,
            SecurityAction.INVENTORY_QUANTITY_READ,
            SecurityAction.INVENTORY_COST_READ,
            SecurityAction.CATALOG_READ,
            SecurityAction.CASH_CONFIGURE,
            SecurityAction.TENDER_CONFIGURE,
            SecurityAction.CASH_OPEN,
            SecurityAction.CASH_MOVE,
            SecurityAction.CASH_CLOSE,
            SecurityAction.CASH_READ,
            SecurityAction.ORDER_CREATE,
            SecurityAction.ORDER_EDIT,
            SecurityAction.ORDER_READ,
            SecurityAction.ORDER_HANDOFF,
            SecurityAction.ORDER_REASSIGN,
            SecurityAction.COLLECTION_BEGIN,
            SecurityAction.COLLECTION_ATTEST,
            SecurityAction.COLLECTION_FINALIZE,
            SecurityAction.COLLECTION_FINALIZE_ZERO,
            SecurityAction.COLLECTION_RESOLVE,
            SecurityAction.KITCHEN_TASK,
        )

        private val MASTER_ACTIONS = setOf(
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
            SecurityAction.RETURN_CLAIM,
            SecurityAction.RETURN_ACCEPT,
            SecurityAction.CUSTOMER_RECEIPT_RECORD,
            SecurityAction.REFUND_RECORD,
            SecurityAction.INVENTORY_QUANTITY_READ,
            SecurityAction.INVENTORY_COST_READ,
            SecurityAction.KITCHEN_TASK,
        )
    }
}

@Serializable
private data class D06FixturePayload(
    val skuA: String,
    val skuB: String,
    val cardTender: String,
)

@Serializable
private data class D09FixturePayload(
    val skuA: String,
    val skuB: String,
)

@Serializable
private data class D10FixturePayload(
    val orderId: String,
    val portion1: String,
    val portion2: String,
    val grillStation: String,
    val assemblyStation: String,
    val breadSku: String,
)

internal object FrozenLanD06D09D10ClientProcess {
    private data class ClientBundle(
        val rpc: LocalOriginalRpcClientOwner,
        val journals: DesktopPairedDeviceClientCredentials,
        val directory: LocalRpcRemoteDirectoryClient,
        val gateway: LocalEndpointBranchGateway?,
        val faultGate: TcpFaultGate,
        val reconnect: suspend (String, Int) -> Unit,
        val closeAll: suspend () -> Unit,
    )

    private data class StagedSaleFinalize(
        val orderId: DomainId,
        val collectionId: DomainId,
        val saleId: DomainId,
        val issueId: DomainId,
        val expectedOrderRevision: Revision,
        val expectedCollectionRevision: Revision,
        val expectedReservationRevision: Revision,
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

            // Ensure C1 connects first (connIdx=0) and C2 connects second (connIdx=1)
            if (role == "client2") {
                exchange.awaitText("client1.connected")
            }

            val rootOwner = Any()
            val custody = target.acquireCredentialJournalCustody(rootOwner, originalPairingActionId, LocalPairedDeviceCredentialJournalAction.ENROLL)
            val heldJournals = assertIs<DesktopPairedDeviceClientCredentialsResult.Opened>(
                DesktopPairedDeviceClientCredentials.acquireForActorIntents(
                    rootOwner,
                    custody,
                    LanProcessJournalSupport.storage(clientRoot),
                    actorIntentAction = LocalPairedDeviceCredentialJournalAction.ENROLL,
                ),
            ).credentials
            val gate = TcpFaultGate()
            val heldRpc = LocalOriginalRpcClientOwner.retainRecoverableExisting(
                applicationScope = appScope,
                target = target,
                originalPairingActionId = originalPairingActionId,
                lan = lan,
                platform = { ControllableLoopbackTcpRpcPlatform.create(rawPlatform.identityStore(), clientFaultGate = gate) },
                requireNetwork = {},
            )
            initialTarget = null
            heldRpc.acquire()
            connectWithRetry(heldRpc, RpcEndpoint(lan.localAddress, tcpPort))

            val rpcProfile = if (caseId == "LAN-D10" && role == "client1") {
                LocalMasterRpcWorkflowProfile.KITCHEN
            } else {
                LocalMasterRpcWorkflowProfile.LAN_BUSINESS
            }
            val directory = heldRpc.directoryClient(rpcProfile)
            val intents = checkNotNull(heldJournals.actorIntentSource(heldRpc))
            suspend fun buildBusinessConnection(dir: LocalRpcRemoteDirectoryClient): LocalRemoteBusinessClientConnection =
                localPairedClientConnection(
                    dir,
                    dir.connectionId,
                    LocalClientDeviceIdentity(scope, targetDeviceId),
                    LocalBranchDisplayLabels(scope, "Synthetic $caseId Company", "Synthetic $caseId Branch"),
                    profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                    acquirePhysicalBinding = { checkNotNull(heldJournals.remotePhysicalBinding(heldRpc, dir)) },
                ) {
                    dir.isCurrent() && heldJournals.isCurrent()
                } as LocalRemoteBusinessClientConnection
            val connectionFlow = if (rpcProfile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS) {
                MutableStateFlow<LocalRemoteBusinessClientConnection?>(buildBusinessConnection(directory))
            } else {
                null
            }
            val gateway = connectionFlow?.let { flow ->
                LocalEndpointBranchGateway.remoteBusiness(
                    flow,
                    heldJournals.credentials,
                    intents,
                    null,
                )
            }
            bundle = ClientBundle(
                heldRpc,
                heldJournals,
                directory,
                gateway,
                gate,
                reconnect = { addr, port ->
                    heldRpc.recoverTransport()
                    connectWithRetry(heldRpc, RpcEndpoint(addr, port))
                    connectionFlow?.value = buildBusinessConnection(heldRpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS))
                },
            ) {
                runCatching { heldRpc.close() }
                runCatching { heldJournals.close() }
            }
            if (role == "client1") {
                exchange.putText("client1.connected", "0")
            }

            val b = checkNotNull(bundle)
            b.gateway?.let { assertRuntimeStartsLocked(it) }

            when (caseId) {
                "LAN-D06" -> handleD06(role, b, exchange, lan.localAddress, tcpPort)
                "LAN-D09" -> handleD09(role, b, exchange, lan.localAddress, tcpPort)
                "LAN-D10" -> handleD10(role, b, exchange)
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

    private suspend fun handleD06(
        role: String,
        b: ClientBundle,
        exchange: LanFixtureExchange,
        localAddress: String,
        tcpPort: Int,
    ) {
        val fx = Json.decodeFromString(D06FixturePayload.serializer(), exchange.awaitText("d06.fixtures"))
        val skuA = DomainId(fx.skuA)
        val skuB = DomainId(fx.skuB)
        val cardTender = DomainId(fx.cardTender)

        if (role == "client2") {
            val ui2 = signInUi(b.gateway, "cashier.b", FrozenLanD06D09D10ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD)
            try {
                observeLiveSkuSequence(
                    role = "client2",
                    session = ui2,
                    skuId = skuA,
                    stages = listOf(
                        "12" to { exchange.putText("client2.d06-watching-12", "12") },
                        "11" to { exchange.putText("client2.d06-converged-11", "11") },
                        "10" to { exchange.putText("client2.d06-converged-10", "10") },
                    ),
                )
                exchange.await("clients.release")
                assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
            } finally {
                ui2.close()
            }
            return
        }

        // client1 (cashier.a)
        exchange.awaitText("client2.d06-watching-12")
        var ui1 = signInUi(b.gateway, "cashier.a", FrozenLanD06D09D10ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD)
        try {
            // Stage F-RETAIL.external_sale #1 (1 SKU-A + 1 SKU-B = 22,800 external CARD attestation, cash delta = 0)
            val staged1 = stageRetailExternalSale(ui1, listOf(skuA to "1", skuB to "1"), cardTender, 22_800L, "TERM-D06-1", "REF-D06-1")
            assertTrue(assertIs<LocalPendingResult.Available>(ui1.workflows.pending()).operations.any { it.operationId == staged1.finalizeOpId })

            // Variant 1: Lost before actual receive — drop outbound TCP request on C1 before Master receives it!
            b.faultGate.blockAllOutbound.set(true)
            val lostReqRes = ui1.workflows.submit(staged1.finalizeOpId)
            assertIs<LocalOperationResult.Unresolved>(lostReqRes, "Dropped outbound request must yield Unresolved, got $lostReqRes")
            b.faultGate.blockAllOutbound.set(false)
            ui1.close()
            b.reconnect(localAddress, tcpPort)
            ui1 = signInUi(b.gateway, "cashier.a", FrozenLanD06D09D10ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD)

            // Confirm absence on Master (not recorded yet, pending still retained, no fabricated rollback!)
            val afterDropLookup = ui1.workflows.lookup(staged1.finalizeOpId)
            assertFalse(afterDropLookup is LocalOperationResult.Recorded, "Master never received dropped request, got $afterDropLookup")
            assertTrue(assertIs<LocalPendingResult.Available>(ui1.workflows.pending()).operations.any { it.operationId == staged1.finalizeOpId }, "Pending op must persist without fabricated rollback")

            // Variant 2: Lookup while earlier writer may commit — hold C1's exact finOp1 TCP frame in flight while Master verifies AbsentAtCurrentWriter!
            val (entered, release) = b.faultGate.armHoldNextOutbound()
            val lateCommitRes = coroutineScope {
                val deferred = async(Dispatchers.IO) { ui1.workflows.submit(staged1.finalizeOpId) }
                withTimeout(30_000L) { entered.await() }
                exchange.putText(
                    "client1.d06-v2-held",
                    listOf(
                        staged1.finalizeOpId.value,
                        staged1.orderId.value,
                        staged1.collectionId.value,
                        staged1.saleId.value,
                        staged1.issueId.value,
                        staged1.expectedOrderRevision.value.toString(),
                        staged1.expectedCollectionRevision.value.toString(),
                        staged1.expectedReservationRevision.value.toString(),
                    ).joinToString("|"),
                )
                exchange.awaitText("master.d06-v2-release")
                release.complete(Unit)
                deferred.await()
            }
            val lateRec = assertIs<LocalOperationResult.Recorded>(lateCommitRes, "Released held finOp1 must commit cleanly, got $lateCommitRes")
            assertEquals(LocalRecordedDecision.APPLIED, lateRec.decision)

            // Confirm lookup-only also recovers the exact committed finOp1 (zero new financial operation, zero re-charge!)
            val rec1 = assertIs<LocalOperationResult.Recorded>(ui1.workflows.lookup(staged1.finalizeOpId))
            assertEquals(LocalRecordedDecision.APPLIED, rec1.decision)
            assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(staged1.finalizeOpId))
            exchange.putText("client1.d06-sale1-committed", staged1.saleId.value)
            exchange.awaitText("master.d06-sale1-verified")

            // Variant 3: Lost after durable commit — reconnect cleanly so Master's latestAcceptedConnectionIndex() is C1's exact connection!
            ui1.close()
            b.reconnect(localAddress, tcpPort)
            ui1 = signInUi(b.gateway, "cashier.a", FrozenLanD06D09D10ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD)
            val staged2 = stageRetailExternalSale(ui1, listOf(skuA to "1", skuB to "1"), cardTender, 22_800L, "TERM-D06-2", "REF-D06-2")
            exchange.putText("client1.d06-sale2-staged", staged2.saleId.value)
            exchange.awaitText("master.d06-drop-armed")

            val dropReplyRes = ui1.workflows.submit(staged2.finalizeOpId)
            assertIs<LocalOperationResult.Unresolved>(dropReplyRes, "Post-commit dropped reply must yield Unresolved, got $dropReplyRes")
            exchange.putText("client1.d06-drop-observed", "observed")
            exchange.awaitText("master.d06-recover-go")

            // Reconnect over fresh TCP & recover via lookup-only (NO duplicate, NO re-charge!)
            ui1.close()
            b.reconnect(localAddress, tcpPort)
            ui1 = signInUi(b.gateway, "cashier.a", FrozenLanD06D09D10ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD)
            val rec2 = assertIs<LocalOperationResult.Recorded>(ui1.workflows.lookup(staged2.finalizeOpId))
            assertEquals(LocalRecordedDecision.APPLIED, rec2.decision)
            assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(staged2.finalizeOpId))
            exchange.putText("client1.d06-done", "done")

            exchange.await("clients.release")
            assertEquals(LocalSessionEndResult.REVOKED, ui1.logout())
        } finally {
            ui1.close()
        }
    }

    private suspend fun handleD09(
        role: String,
        b: ClientBundle,
        exchange: LanFixtureExchange,
        localAddress: String,
        tcpPort: Int,
    ) {
        val fx = Json.decodeFromString(D09FixturePayload.serializer(), exchange.awaitText("d09.fixtures"))
        val skuA = DomainId(fx.skuA)
        val skuB = DomainId(fx.skuB)

        if (role == "client1") {
            val ui1 = signInUi(b.gateway, "cashier.a", FrozenLanD06D09D10ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD)
            try {
                // Sale 1 (1 SKU-A + 1 SKU-B = 22,800 cash into D-A)
                val s1 = stageRetailCashSale(ui1, listOf(skuA to "1", skuB to "1"), 22_800L)
                val r1 = assertIs<LocalOperationResult.Recorded>(ui1.workflows.submit(s1.finalizeOpId))
                assertEquals(LocalRecordedDecision.APPLIED, r1.decision)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(s1.finalizeOpId))
                exchange.putText("client1.d09-sale1-done", "${s1.saleId.value}|${s1.orderId.value}")

                // Variant 1: C1 wins return on sale1 -> pays cash refund 11,400 from D-A
                val v1Parts = exchange.awaitText("d09.v1-c1-refund").split("|")
                executeCashRefund(ui1, DomainId(v1Parts[0]), DomainId(v1Parts[1]), DomainId(v1Parts[2]), DomainId(v1Parts[3]))
                exchange.putText("client1.d09-v1-refunded", "done")

                // Variant 2: Sale 2 (1 SKU-A + 1 SKU-B = 22,800 cash into D-A)
                exchange.awaitText("d09.v2-go")
                val s2 = stageRetailCashSale(ui1, listOf(skuA to "1", skuB to "1"), 22_800L)
                val r2 = assertIs<LocalOperationResult.Recorded>(ui1.workflows.submit(s2.finalizeOpId))
                assertEquals(LocalRecordedDecision.APPLIED, r2.decision)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(s2.finalizeOpId))
                exchange.putText("client1.d09-sale2-done", "${s2.saleId.value}|${s2.orderId.value}")

                exchange.await("clients.release")
                assertEquals(LocalSessionEndResult.REVOKED, ui1.logout())
            } finally {
                ui1.close()
            }
            return
        }

        // client2 (cashier.b on D-B)
        var ui2 = signInUi(b.gateway, "cashier.b", FrozenLanD06D09D10ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD)
        try {
            val v2Parts = exchange.awaitText("d09.v2-c2-refund").split("|")
            val saleId = DomainId(v2Parts[0])
            val caseId = DomainId(v2Parts[1])
            val returnId = DomainId(v2Parts[2])
            val origPaymentId = DomainId(v2Parts[3])

            // Start & capture physical CashPaid on C2, stage Apply, then trigger wire-level TCP reply drop!
            val refundOp = stagePhysical(ui2, LocalRetailPhysicalRequest.Refund(saleId, caseId, returnId, origPaymentId))
            val lifetime = LocalRetailPhysicalLifetime()
            try {
                val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(ui2.retailPhysical.start(refundOp, lifetime)).value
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
                val applyOp = stagePhysical(ui2, LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL))
                ui2.close()
                b.reconnect(localAddress, tcpPort)
                ui2 = signInUi(b.gateway, "cashier.b", FrozenLanD06D09D10ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD)
                exchange.putText("client2.d09-v2-apply-staged", "staged")
                exchange.awaitText("master.d09-drop-armed")

                // ContinueSql drops reply after Master commits -> Unavailable / unresolved!
                val dropped = ui2.retailPhysical.continueSql(applyOp)
                assertFalse(
                    dropped is LocalRetailPhysicalReply.Progress && dropped.value.state == LocalRetailDurableState.FINANCIALLY_APPLIED,
                    "Dropped reply must not report FINANCIALLY_APPLIED immediately: $dropped",
                )
                exchange.putText("client2.d09-v2-reply-lost", "lost")

                exchange.awaitText("master.d09-v2-recover-go")
                ui2.close()
                b.reconnect(localAddress, tcpPort)
                ui2 = signInUi(b.gateway, "cashier.b", FrozenLanD06D09D10ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD)

                val recovered = assertIs<LocalRetailPhysicalReply.Progress>(ui2.retailPhysical.continueSql(applyOp)).value
                assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, recovered.state, "Recovered winning refund must be FINANCIALLY_APPLIED")
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui2.workflows.acknowledgeRecorded(refundOp))
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui2.workflows.acknowledgeRecorded(applyOp))
            } finally {
                lifetime.deny()
            }
            exchange.putText("client2.d09-v2-recovered", "recovered")

            exchange.await("clients.release")
            assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
        } finally {
            ui2.close()
        }
    }

    private suspend fun handleD10(
        role: String,
        b: ClientBundle,
        exchange: LanFixtureExchange,
    ) {
        val fx = Json.decodeFromString(D10FixturePayload.serializer(), exchange.awaitText("d10.fixtures"))
        val orderId = DomainId(fx.orderId)
        val portion1 = DomainId(fx.portion1)
        val portion2 = DomainId(fx.portion2)
        val grillStation = DomainId(fx.grillStation)
        val breadSku = DomainId(fx.breadSku)

        if (role == "client1") {
            val kitchenDir = b.directory
            exchange.putText("client1.d10-ready", "ready")
            withRawRpcCreds(kitchenDir, "cashier.a", FrozenLanD06D09D10ThreeProcessNativeSupportingTest.CASHIER_A_PASSWORD) { creds ->
                // Verify K1 Grill sees portion1 QUEUED over real loopback TCP (KITCHEN profile)
                exchange.awaitText("d10.v1-check-k1-queued")
                val k1Tasks = LocalFoodReadCodecV1.result(
                    assertIs<ReadReply.Data>(kitchenDir.read(creds, LocalFoodReadCodecV1.read(LocalFoodQueryV1.Station(grillStation)))).payload,
                ).tasks
                val p1Task = k1Tasks.single { it.portionId == portion1 }
                assertEquals(FoodStationStatus.QUEUED, p1Task.taskStatus)
                exchange.putText("client1.d10-v1-k1-saw-queued", "queued")

                // Variant 1: Stale & fresh Station(START) on CANCELLED_BEFORE_START portion1 over real TCP MUST both be rejected!
                val revParts = exchange.awaitText("d10.v1-c1-late-start").split("|").map { Revision(it.toLong()) }
                val staleStart = kitchenDir.execute(
                    creds,
                    LocalFoodStockCodecV2.command(
                        OperationId.random(),
                        LocalFoodStockRequestV2.Preparation(
                            LocalFoodRequestV1.Station(orderId, revParts[0], portion1, revParts[1], grillStation, LocalFoodStationActionV1.START),
                        ),
                    ),
                )
                assertTrue(
                    (staleStart is MutationReply.Recorded && !staleStart.committed) ||
                        (staleStart is MutationReply.Deferred && staleStart.reason == DeferredReason.CURRENT_SOURCE_UNAVAILABLE),
                    "Stale Start after cancel must be rejected, got $staleStart (${(staleStart as? MutationReply.Deferred)?.reason})",
                )
                val freshStart = kitchenDir.execute(
                    creds,
                    LocalFoodStockCodecV2.command(
                        OperationId.random(),
                        LocalFoodStockRequestV2.Preparation(
                            LocalFoodRequestV1.Station(orderId, revParts[2], portion1, revParts[3], grillStation, LocalFoodStationActionV1.START),
                        ),
                    ),
                )
                assertTrue(
                    (freshStart is MutationReply.Recorded && !freshStart.committed) ||
                        (freshStart is MutationReply.Deferred && freshStart.reason == DeferredReason.CURRENT_SOURCE_UNAVAILABLE),
                    "Fresh Start on CANCELLED_BEFORE_START portion must be rejected, got $freshStart (${(freshStart as? MutationReply.Deferred)?.reason})",
                )
                exchange.putText("client1.d10-v1-late-start-rejected", "rejected")

                // Variant 2: K1 commits Station(START) on portion2 over real loopback TCP (KITCHEN profile) BEFORE cancel!
                val (oRev2, pRev2) = exchange.awaitText("d10.v2-c1-start").split("|").map { Revision(it.toLong()) }
                val start2 = assertIs<MutationReply.Recorded>(
                    kitchenDir.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            OperationId.random(),
                            LocalFoodStockRequestV2.Preparation(
                                LocalFoodRequestV1.Station(orderId, oRev2, portion2, pRev2, grillStation, LocalFoodStationActionV1.START),
                            ),
                        ),
                    ),
                )
                assertTrue(start2.committed, "K1 START on portion2 must commit over TCP (code=${start2.code})")
                exchange.putText("client1.d10-v2-k1-started", "started")

                // Variant 2: Station(START) after WASTE_AFTER_START over real TCP MUST be rejected!
                val (oRevDisc, pRevDisc) = exchange.awaitText("d10.v2-c1-late-start").split("|").map { Revision(it.toLong()) }
                val lateStart2 = kitchenDir.execute(
                    creds,
                    LocalFoodStockCodecV2.command(
                        OperationId.random(),
                        LocalFoodStockRequestV2.Preparation(
                            LocalFoodRequestV1.Station(orderId, oRevDisc, portion2, pRevDisc, grillStation, LocalFoodStationActionV1.START),
                        ),
                    ),
                )
                assertTrue(
                    (lateStart2 is MutationReply.Recorded && !lateStart2.committed) ||
                        (lateStart2 is MutationReply.Deferred && lateStart2.reason == DeferredReason.CURRENT_SOURCE_UNAVAILABLE),
                    "Start on WASTE_AFTER_START portion must be rejected, got $lateStart2 (${(lateStart2 as? MutationReply.Deferred)?.reason})",
                )
                exchange.putText("client1.d10-v2-late-start-rejected", "rejected")
            }
            exchange.await("clients.release")
            return
        }

        // client2 (cashier.b): observes live bread convergence (10 -> 9 -> 10 -> 9) over real TCP!
        val ui2 = signInUi(b.gateway, "cashier.b", FrozenLanD06D09D10ThreeProcessNativeSupportingTest.CASHIER_B_PASSWORD)
        try {
            observeLiveSkuSequence(
                role = "client2",
                session = ui2,
                skuId = breadSku,
                stages = listOf(
                    "10" to { exchange.putText("client2.d10-watching-10", "10") },
                    "9" to { exchange.putText("client2.d10-bread-9-sent1", "9") },
                    "10" to { exchange.putText("client2.d10-v1-k2-confirmed-bread-10", "10") },
                    "9" to { exchange.putText("client2.d10-bread-9-sent2", "9") },
                ),
            )
            exchange.await("clients.release")
            assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
        } finally {
            ui2.close()
        }
    }

    private suspend fun executeCashRefund(
        ui: BranchUiSession,
        saleId: DomainId,
        caseId: DomainId,
        returnId: DomainId,
        origPaymentId: DomainId,
    ) {
        val refundOp = stagePhysical(ui, LocalRetailPhysicalRequest.Refund(saleId, caseId, returnId, origPaymentId))
        val lifetime = LocalRetailPhysicalLifetime()
        try {
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(ui.retailPhysical.start(refundOp, lifetime)).value
            val recOp = instruction.display.recordingOperationId
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                instruction.capture(LocalRetailObservation.CashPaid(LocalRetailEvidence(DomainId.random(), UtcInstant(Clock.System.now())))),
            )
            withTimeout(90_000L) {
                while (true) {
                    val prog = ui.retailPhysical.recover(recOp)
                    if (prog is LocalRetailPhysicalReply.Progress && prog.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                    delay(100)
                }
            }
            val applyOp = stagePhysical(ui, LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL))
            val applyProg = assertIs<LocalRetailPhysicalReply.Progress>(ui.retailPhysical.continueSql(applyOp)).value
            assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, applyProg.state)
            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(refundOp))
            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(applyOp))
        } finally {
            lifetime.deny()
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

    private suspend fun signInUi(gateway: LocalEndpointBranchGateway?, login: String, password: String): BranchUiSession {
        val auth = assertIs<SignInResult.Authenticated<BranchUiSession>>(
            checkNotNull(gateway).signIn(login, password.toCharArray(), false),
        )
        return auth.session
    }

    private suspend fun <T> withRawRpcCreds(
        directory: LocalRpcRemoteDirectoryClient,
        login: String,
        password: String,
        block: suspend (LocalGatewayCredentials) -> T,
    ): T {
        val conn = directory.connectionId
        val auth = assertIs<LocalAuthenticationResult.Authenticated>(
            directory.signIn(conn, LocalLoginIdentifier(login), password.toCharArray(), false),
        )
        val creds = LocalGatewayCredentials(conn, auth.tokens.access)
        return try {
            block(creds)
        } finally {
            try {
                runCatching { directory.logout(creds) }
            } finally {
                auth.tokens.destroy()
            }
        }
    }

    private suspend fun stagePhysical(session: BranchUiSession, request: LocalRetailPhysicalRequest): OperationId {
        val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(session.retailPhysical.prepare(request), "$request").value
        return assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(prepared)).value.operationId
    }

    private suspend fun createUnpaidOrder(
        session: BranchUiSession,
        skuQuantities: List<Pair<DomainId, String>>,
    ): DomainId {
        val checkout = assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
        val form = checkout.forms.single { it.action == LocalAction.ORDER_CREATE }
        val orderId = DomainId.random()
        val catRev = (
            form.fields.filterIsInstance<LocalFormField.Scalar>()
                .single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer
            ).value
        val createOp = OperationId.random()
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
        assertIs<LocalStageResult.Staged>(
            session.workflows.stage(
                LocalCommandIntent(
                    createOp,
                    LocalAction.ORDER_CREATE,
                    form.version,
                    null,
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
        val rec = assertIs<LocalOperationResult.Recorded>(session.workflows.submit(createOp))
        assertEquals(LocalRecordedDecision.APPLIED, rec.decision)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(createOp))
        return orderId
    }

    private suspend fun stageRetailCashSale(
        session: BranchUiSession,
        skuQuantities: List<Pair<DomainId, String>>,
        expectedCashMinor: Long,
    ): StagedSaleFinalize {
        val orderId = createUnpaidOrder(session, skuQuantities)
        val beginOp = stagePhysical(session, LocalRetailPhysicalRequest.BeginCollection(orderId))
        assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(beginOp))
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(beginOp))
        return completePaymentAndStageFinalize(
            session, orderId, expectedCashMinor,
            paymentRequest = { colId -> LocalRetailPhysicalRequest.Payment(colId) },
            observation = {
                LocalRetailObservation.CashReceived(
                    LocalRetailEvidence(DomainId.random(), UtcInstant(Clock.System.now())),
                    Money(Currency.EGP, expectedCashMinor),
                    Money(Currency.EGP, 0),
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
    ): StagedSaleFinalize {
        val orderId = createUnpaidOrder(session, skuQuantities)
        val beginOp = stagePhysical(session, LocalRetailPhysicalRequest.BeginCollection(orderId))
        assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(beginOp))
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(beginOp))
        return completePaymentAndStageFinalize(
            session, orderId, expectedMinor,
            paymentRequest = { colId ->
                LocalRetailPhysicalRequest.Payment(
                    colId,
                    amount = Money(Currency.EGP, expectedMinor),
                    externalTenderId = externalTenderId,
                    expectedTenderRevision = Revision(0),
                )
            },
            observation = {
                LocalRetailObservation.ExternalAttested(
                    LocalRetailEvidence(DomainId.random(), UtcInstant(Clock.System.now())),
                    terminal,
                    reference,
                )
            },
        )
    }

    private suspend fun completePaymentAndStageFinalize(
        session: BranchUiSession,
        orderId: DomainId,
        expectedMinor: Long,
        paymentRequest: (DomainId) -> LocalRetailPhysicalRequest.Payment,
        observation: () -> LocalRetailObservation,
    ): StagedSaleFinalize {
        val orderDetail = assertIs<LocalReadResult.Available>(
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId))),
        ).page
        val collectionId = DomainId(
            orderDetail.records.single { it.reference.kind == LocalRecordKind.ORDER && it.reference.id == orderId }
                .values.single { it.label.english == "Collection ID" }.value.english,
        )
        val lifetime = LocalRetailPhysicalLifetime()
        try {
            val startOp = stagePhysical(session, paymentRequest(collectionId))
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(session.retailPhysical.start(startOp, lifetime)).value
            assertEquals(Money(Currency.EGP, expectedMinor), instruction.display.amount)
            val recOp = instruction.display.recordingOperationId
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(instruction.capture(observation()))
            withTimeout(90_000L) {
                while (true) {
                    val prog = session.retailPhysical.recover(recOp)
                    if (prog is LocalRetailPhysicalReply.Progress && prog.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                    delay(100)
                }
            }
            val applyOp = stagePhysical(session, LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL))
            val applyProg = assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(applyOp)).value
            assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, applyProg.state)
            assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(startOp))
            assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(applyOp))
        } finally {
            lifetime.deny()
        }

        val collectionPage = assertIs<LocalReadResult.Available>(
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.COLLECTION, collectionId))),
        ).page
        val finalizeForm = collectionPage.forms.single { it.action == LocalAction.SALE_FINALIZE }
        fun initialScalar(field: LocalField): LocalScalarValue =
            checkNotNull(finalizeForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue)
        val saleId = (initialScalar(LocalField.SALE_ID) as LocalScalarValue.Identifier).value
        val issueId = (initialScalar(LocalField.STOCK_ISSUE_ID) as LocalScalarValue.Identifier).value
        val expOrderRev = Revision((initialScalar(LocalField.EXPECTED_ORDER_REVISION) as LocalScalarValue.Integer).value)
        val expCollRev = Revision((initialScalar(LocalField.EXPECTED_COLLECTION_REVISION) as LocalScalarValue.Integer).value)
        val expResRev = Revision((initialScalar(LocalField.EXPECTED_RESERVATION_REVISION) as LocalScalarValue.Integer).value)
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
        return StagedSaleFinalize(orderId, collectionId, saleId, issueId, expOrderRev, expCollRev, expResRev, finOp)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun observeLiveSkuSequence(
        role: String,
        session: BranchUiSession,
        skuId: DomainId,
        stages: List<Pair<String, () -> Unit>>,
    ) {
        val uiExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "lan-d06-obs-$role").apply { isDaemon = true } }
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
            var lastStateSummary = "initial"
            try {
                withTimeout(600_000L) {
                    active.state.first { st ->
                        lastStateSummary = "problem=${st.readProblem} records=${st.page?.records?.size}"
                        st.readProblem?.let { error("$role live sku read failed: $it") }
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
                throw IllegalStateException(
                    "$role observeLiveSkuSequence timed out at idx=$idx/${stages.size} expected=${stages.getOrNull(idx)?.first} lastQty=$lastQty ($lastStateSummary)",
                    t,
                )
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
        val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "lan-d06-locked-check").apply { isDaemon = true } }
        val disp = exec.asCoroutineDispatcher()
        Dispatchers.setMain(disp)
        var rt: UkkeraRuntime? = null
        try {
            val runtime = UkkeraRuntime(
                AppDependencies(branchGateway = gateway, platform = PlatformCapabilities(PlatformFamily.DESKTOP)),
            ).also { rt = it }
            val root = withContext(disp) { runtime.navigator.state.value.root }
            assertEquals(SecurityRoot.BOOTSTRAP, root)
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
