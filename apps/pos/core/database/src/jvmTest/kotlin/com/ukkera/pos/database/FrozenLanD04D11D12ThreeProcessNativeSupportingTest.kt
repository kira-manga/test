package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.app.navigation.SecurityRoot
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
import com.ukkera.pos.sales.FoodStationDeliveryMode
import com.ukkera.pos.sales.SalesRule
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
 * `LAN-D04`, `LAN-D11`, and `LAN-D12` with fixtures `F-BASE`, `F-RETAIL`, `F-RESTAURANT`,
 * and `F-TRANSFER` from `qa/pos/designs/lan-master-client-v1/{cases,fixtures}.json`
 * (under #223 / #59). Frozen design files are untouched.
 *
 * Architecture:
 * - Three independent OS JVM processes per test/variant (Master JVM + Child JVM `client1` +
 *   Child JVM `client2`, asserting three distinct OS PIDs).
 * - Three separate protected storage roots and independent native/software key owners.
 * - Real loopback OS TCP (`127.0.0.1`) beneath official P2pKit `RpcHost`/`RpcClient` Noise +
 *   authenticated-v2 with connection-scoped wire-level TCP outbound reply-drop control.
 * - Production services end-to-end: `DesktopDevicePairingTarget`, `DesktopPairedDeviceClientCredentials`,
 *   `LocalEndpointBranchGateway`, `UkkeraRuntime`, `LocalWorkflowController`, and
 *   `AndroidSelfOwnedMasterService` over Room/SQLite.
 */
class FrozenLanD04D11D12ThreeProcessNativeSupportingTest {
    private val effectiveFrom = UtcInstant.parseCanonical("2026-01-01T00:00:00Z")

    private fun id(): DomainId = DomainId.random()
    private fun op(): OperationId = OperationId.random()
    private fun money(minor: Long): Money = Money(Currency.EGP, minor)
    private fun qty(unit: DomainId, value: Long): Quantity = Quantity(unit, value, 0)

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

    private fun launchClientProcess(caseId: String, role: String, mode: String, root: Path, logSuffix: String = ""): Process {
        val javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val logFile = root.resolve("$role$logSuffix.log").toFile()
        val cmd = listOf(
            javaBin,
            "-Xmx768m",
            "-D${LanGenuinePaymentSupport.ENABLE_PROPERTY}=true",
            "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}",
            "-cp",
            testClasspath(),
            FrozenLanD04D11D12ClientProcess::class.java.name,
            caseId,
            role,
            mode,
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
            maxSessions: Int = 3,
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
                            OwnerAccess.OWN_ONLY,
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

        suspend fun <T> withOwnerClient(block: suspend (LocalMasterClient, LocalGatewayCredentials) -> T): T =
            withActorClient(MASTER_LOGIN, MASTER_PASSWORD, block)

        suspend fun <T> withActorClient(
            login: String,
            password: String,
            block: suspend (LocalMasterClient, LocalGatewayCredentials) -> T,
        ): T {
            val endpoint = checkNotNull(service.client)
            val conn = checkNotNull(service.localConnectionId)
            val auth = assertIs<LocalAuthenticationResult.Authenticated>(
                endpoint.signIn(conn, LocalLoginIdentifier(login), password.toCharArray(), false),
                "Master local signIn($login) failed",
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

        suspend fun close() {
            runCatching { runtime?.close() }
            runtime = null
            runCatching { opened?.quiesceAndClose() }
            opened = null
        }
    }

    private data class ThreeProcessCluster(
        val masterPid: Long,
        val c1Pid: Long,
        val c2Pid: Long,
        val actorM: DomainId,
        val actorA: DomainId,
        val actorB: DomainId,
        val procC1: Process,
        val procC2: Process,
        val hostFaultGate: TcpFaultGate,
        val startHost: suspend () -> DesktopOriginalRpcHostOwner,
    )

    private var activeLogRoot: Path? = null

    private suspend fun awaitKeyCheckingProcesses(
        exchange: LanFixtureExchange,
        key: String,
        vararg procs: Pair<String, Process?>,
    ): ByteArray = withTimeout(600_000L) {
        while (true) {
            exchange.read(key)?.let { return@withTimeout it }
            procs.forEach { (name, proc) ->
                if (proc != null && !proc.isAlive) {
                    exchange.read(key)?.let { return@withTimeout it }
                    val logDir = activeLogRoot
                    val tails = if (logDir != null && Files.isDirectory(logDir)) {
                        Files.list(logDir).use { stream ->
                            stream.filter { it.fileName.toString().endsWith(".log") }
                                .sorted()
                                .map { f -> "--- ${f.fileName} ---\n${Files.readString(f).takeLast(3000)}" }
                                .toList()
                                .joinToString("\n")
                        }
                    } else "(no log)"
                    error("$name exited early (${proc.exitValue()}) while waiting for '$key':\n$tails")
                }
            }
            delay(50)
        }
        error("unreachable")
    }

    private suspend fun finishProcesses(root: Path, vararg procs: Pair<String, Process?>) {
        for ((name, proc) in procs) {
            if (proc == null) continue
            assertTrue(proc.waitFor(90, TimeUnit.SECONDS), "$name did not exit cleanly")
            if (proc.exitValue() != 0) {
                val logs = Files.list(root).use { stream ->
                    stream.filter { it.fileName.toString().endsWith(".log") }
                        .sorted()
                        .map { f -> "--- ${f.fileName} ---\n${Files.readString(f).takeLast(3500)}" }
                        .toList()
                        .joinToString("\n")
                }
                fail("$name exited with ${proc.exitValue()}:\n$logs")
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
        actorAActions: Set<SecurityAction> = CASHIER_ACTIONS,
        actorBActions: Set<SecurityAction> = CASHIER_ACTIONS,
        actorAKitchenStations: Set<DomainId> = emptySet(),
        actorBKitchenStations: Set<DomainId> = emptySet(),
    ): ThreeProcessCluster {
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

        val procC1 = launchClientProcess(caseId, "client1", "enroll", root, ".1")
        val procC2 = launchClientProcess(caseId, "client2", "enroll", root)

        val masterPid = ProcessHandle.current().pid()
        val c1Pid = awaitKeyCheckingProcesses(exchange, "client1.pid.1", "client1" to procC1, "client2" to procC2).decodeToString().toLong()
        val c2Pid = awaitKeyCheckingProcesses(exchange, "client2.pid", "client1" to procC1, "client2" to procC2).decodeToString().toLong()
        assertEquals(3, setOf(masterPid, c1Pid, c2Pid).size, "$caseId requires 3 distinct OS PIDs: M=$masterPid, C1=$c1Pid, C2=$c2Pid")

        val admittedDevices = linkedSetOf(master.coordinates.deviceId)
        for (role in listOf("client1", "client2")) {
            val sdk = LocalDevicePairingSdkIdentityV2.decode(
                awaitKeyCheckingProcesses(exchange, "$role.sdk", "client1" to procC1, "client2" to procC2),
            )
            val pairingAction = retryOnBusyAuthority("$role prepareSdkBoundDevicePairing") {
                masterClient.prepareSdkBoundDevicePairing(DomainId.random(), sdk)
            }
            exchange.put("$role.challenge", pairingAction.challenge.copyWireBytes())
            val possession = LocalDevicePairingPossession.decode(
                awaitKeyCheckingProcesses(exchange, "$role.possession", "client1" to procC1, "client2" to procC2),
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
                DomainId(awaitKeyCheckingProcesses(exchange, "$role.imported", "client1" to procC1, "client2" to procC2).decodeToString()),
            )
            admittedDevices += sdk.target.admission.deviceId
        }

        val actorM = master.coordinates.firstActorId
        val actorA = id()
        val actorB = id()
        for ((tag, login, actorId, actions, stations) in listOf(
            listOf("client1", "cashier.a", actorA, actorAActions, actorAKitchenStations),
            listOf("client2", "cashier.b", actorB, actorBActions, actorBKitchenStations),
        )) {
            val req = DomainId.random()
            @Suppress("UNCHECKED_CAST")
            val def = master.employeeAccount(
                actorId as DomainId,
                login as String,
                admittedDevices.toSet(),
                actions as Set<SecurityAction>,
                maxSessions = 3,
                kitchenStationTargets = stations as Set<DomainId>,
            )
            val prep = retryOnBusyAuthority("$tag prepareEmployeeEnrollment") {
                masterClient.prepareEmployeeEnrollment(req, def, true)
            }
            val approved = retryOnBusyAuthority("$tag approveEmployeeEnrollment") {
                masterClient.approveEmployeeEnrollment(prep, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("$tag provisionAccount") {
                approved.provisionAccount(req, def, CASHIER_PASSWORD.toCharArray())
            }
        }

        val hostFaultGate = TcpFaultGate()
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
                    serverFaultGate = hostFaultGate,
                )
            }
            startedHost.acquire()
            startedHost.start()
            val tcpPort = startedHost.endpoint().port
            assertTrue(tcpPort > 0)
            exchange.putText("master.port", tcpPort.toString())
            startedHost
        }

        return ThreeProcessCluster(masterPid, c1Pid, c2Pid, actorM, actorA, actorB, procC1, procC2, hostFaultGate, startHost)
    }

    private suspend fun readStockQty(endpoint: LocalMasterClient, creds: LocalGatewayCredentials, skuId: DomainId): LocalStockQuantityPage {
        val r = assertIs<ReadReply.Data>(endpoint.read(creds, LocalStockCommands.quantities(skuId)))
        return LocalStockQueries.decodeQuantities(r.payload)
    }

    private suspend fun readStockCost(endpoint: LocalMasterClient, creds: LocalGatewayCredentials, skuId: DomainId): LocalStockCostPage {
        val r = assertIs<ReadReply.Data>(endpoint.read(creds, LocalStockCommands.costs(skuId)))
        return LocalStockQueries.decodeCosts(r.payload)
    }

    private suspend fun readCashSession(endpoint: LocalMasterClient, creds: LocalGatewayCredentials, sessionId: DomainId): LocalCashSessionViewV1 {
        val r = assertIs<ReadReply.Data>(endpoint.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(sessionId))))
        return assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(r.payload)).session
    }

    private suspend fun readOrder(endpoint: LocalMasterClient, creds: LocalGatewayCredentials, orderId: DomainId): LocalOrderViewV1 {
        val r = assertIs<ReadReply.Data>(endpoint.read(creds, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(orderId))))
        return LocalOrderReadCodecV2.decode(r.payload).orders.single().order
    }

    private data class RetailFixtureIds(
        val each: DomainId,
        val wh: DomainId,
        val skuA: DomainId,
        val skuB: DomainId,
        val drawerM: DomainId,
        val drawerA: DomainId,
        val drawerB: DomainId,
        val cashM: DomainId,
        val cashA: DomainId,
        val cashB: DomainId,
    )

    private suspend fun seedRetailFixture(master: MasterNode, actorM: DomainId, actorA: DomainId, actorB: DomainId): RetailFixtureIds {
        val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
        val each = id(); val wh = id(); val skuA = id(); val skuB = id()
        val drawerM = id(); val drawerA = id(); val drawerB = id()
        val cashM = id(); val cashA = id(); val cashB = id()

        val unitDef = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0))
        val signedAct = master.publishSignedActivity(
            LocalPublishedCompanyActivityProfileV1(
                company, id(), id(), Revision(1),
                setOf(LocalSalesActivity.CLOTHING, LocalSalesActivity.SUPERMARKET, LocalSalesActivity.RESTAURANT),
            ),
        )
        val signedSkuA = master.publishSignedSku(
            LocalPublishedSkuV1(
                company, id(), skuA, id(), Revision(1), Revision(0),
                LocalNamesV1("SKU-A Shirt", "صنف أ"), "SKU-A", listOf("6220001000001"), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), "COUNTER", 0, qty(each, 1), effectiveFrom = effectiveFrom,
                        unitPrice = UnitPrice.parse(Currency.EGP, "100.00"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")),
                    ),
                ),
                unitDefinitions = unitDef,
            ),
        )
        val signedSkuB = master.publishSignedSku(
            LocalPublishedSkuV1(
                company, id(), skuB, id(), Revision(1), Revision(0),
                LocalNamesV1("SKU-B Jacket", "صنف ب"), "SKU-B", listOf("6220001000002"), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), "COUNTER", 0, qty(each, 1), effectiveFrom = effectiveFrom,
                        unitPrice = UnitPrice.parse(Currency.EGP, "100.00"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")),
                    ),
                ),
                unitDefinitions = unitDef,
            ),
        )

        master.withOwnerClient { ep, creds ->
            committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "lan.d04d11d12.init")))
            committed(
                ep.execute(
                    creds,
                    LocalBranchActivityCodecV1.activateInitial(
                        op(),
                        LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedAct)),
                    ),
                ),
            )
            committed(
                ep.execute(
                    creds,
                    MutationRequest(
                        op(), LocalConfigurationProfile.COMMAND,
                        LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن"), true))),
                    ),
                ),
            )
            committed(
                ep.execute(
                    creds,
                    MutationRequest(
                        op(), LocalConfigurationProfile.COMMAND,
                        LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, wh, true))),
                    ),
                ),
            )
            for (signed in listOf(signedSkuA, signedSkuB)) {
                committed(
                    ep.execute(
                        creds,
                        MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signed))),
                    ),
                )
            }
            for ((sku, count, costMinor) in listOf(Triple(skuA, 12L, 48_000L), Triple(skuB, 10L, 60_000L))) {
                val basis = id(); val alloc = id()
                committed(
                    ep.execute(
                        creds,
                        MutationRequest(
                            op(), LocalConfigurationProfile.COMMAND,
                            LocalConfigurationCodec.encode(
                                LocalConfigurationRequestV1.ApproveReceiving(
                                    LocalReceivingApprovalV1(
                                        basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                                        listOf(LocalApprovedStockLineV1(alloc, sku, wh, qty(each, count), money(costMinor), false)),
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
                                listOf(LocalGoodsReceiptLine(id(), alloc, id(), sku, wh, qty(each, count), null, null, null, LocalReceiptDisposition.RELEASED, money(costMinor))),
                                "lan.d04d11d12.opening",
                            ),
                        ),
                    ),
                )
            }
            for ((dId, label) in listOf(drawerM to "D-M", drawerA to "D-A", drawerB to "D-B")) {
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(dId, label, Currency.EGP))))
            }
            for (cust in listOf(actorM, actorA, actorB)) {
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(cust))))
            }
            committed(
                ep.execute(
                    creds,
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.Open(
                            cashM, drawerM, Revision(0), Revision(0),
                            BusinessDate(LocalDate(2026, 6, 15)), id(), money(100_000), LocalCashEvidenceV1(id(), effectiveFrom),
                        ),
                    ),
                ),
            )
        }
        return RetailFixtureIds(each, wh, skuA, skuB, drawerM, drawerA, drawerB, cashM, cashA, cashB)
    }

    /**
     * Frozen `LAN-D04` (`F-BASE` + `F-RETAIL` + `F-RESTAURANT` + `F-TRANSFER`):
     * Same original duplicate delivery (100 duplicate transport deliveries each, including
     * concurrent first-delivery burst, cancelled/re-dispatched submission, and fresh transport
     * connections) and recovery across Master cold reopen and Client restart (new OS PID) are
     * one transaction for Retail sale, Restaurant Send, and Warehouse Transfer.
     */
    @Test
    fun frozenLanD04SameOriginalDuplicateDeliveryAndRecoveryAreOneTransaction(): Unit = runBlocking {
        runLanD04RetailVariant()
        runLanD04RestaurantSendVariant()
        runLanD04TransferVariant()
    }

    private suspend fun runLanD04RetailVariant() {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-d04-retail-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client1"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client2"))
        val exchange = LanFixtureExchange(root.resolve("exchange"), 360_000L)
        val master = MasterNode(root.resolve("master"))
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var rpcHost: DesktopOriginalRpcHostOwner? = null
        var procC1: Process? = null
        var procC1Restart: Process? = null
        var procC2: Process? = null
        try {
            val c = startThreeProcessCluster("LAN-D04-RETAIL", "LAN-D04-RETAIL", root, exchange, master, appScope)
            procC1 = c.procC1
            procC2 = c.procC2
            val fx = seedRetailFixture(master, c.actorM, c.actorA, c.actorB)

            exchange.putText(
                "fixtures.plan",
                Json.encodeToString(
                    FrozenLanD04D11D12Plan.serializer(),
                    FrozenLanD04D11D12Plan(
                        skuA = fx.skuA.value, skuB = fx.skuB.value, each = fx.each.value,
                        whSrc = fx.wh.value, whDst = fx.wh.value,
                        actorM = c.actorM.value, actorA = c.actorA.value, actorB = c.actorB.value,
                        drawerA = fx.drawerA.value, sessionA = fx.cashA.value,
                        drawerB = fx.drawerB.value, sessionB = fx.cashB.value,
                    ),
                ),
            )
            rpcHost = c.startHost()

            awaitKeyCheckingProcesses(exchange, "client1.d04-retail-100-done", "client1" to c.procC1, "client2" to c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.d04-retail-converged", "client2" to c.procC2)
            finishProcesses(root, "client1" to c.procC1)
            procC1 = null

            // Verify F-RETAIL after_sale ONCE before restart.
            master.withOwnerClient { ep, creds ->
                assertEquals(11L, readStockQty(ep, creds, fx.skuA).rows.single().onHand.scaled)
                assertEquals(0L, readStockQty(ep, creds, fx.skuA).rows.single().reserved.scaled)
                assertEquals(9L, readStockQty(ep, creds, fx.skuB).rows.single().onHand.scaled)
                assertEquals(0L, readStockQty(ep, creds, fx.skuB).rows.single().reserved.scaled)
                assertEquals(44_000L, readStockCost(ep, creds, fx.skuA).rows.single().carryingValue.minor)
                assertEquals(54_000L, readStockCost(ep, creds, fx.skuB).rows.single().carryingValue.minor)
                assertEquals(100_000L, readCashSession(ep, creds, fx.cashM).expectedCash.minor)
            }
            master.withActorClient("cashier.a", CASHIER_PASSWORD) { ep, creds ->
                assertEquals(122_800L, readCashSession(ep, creds, fx.cashA).expectedCash.minor)
            }
            master.withActorClient("cashier.b", CASHIER_PASSWORD) { ep, creds ->
                assertEquals(100_000L, readCashSession(ep, creds, fx.cashB).expectedCash.minor)
            }

            exchange.putText("d04.retail.c2-done", "done")
            finishProcesses(root, "client2" to c.procC2)
            procC2 = null

            // Full cold Master reopen + restarted C1 (new OS PID) recovering the exact same original!
            rpcHost.close()
            rpcHost = null
            master.reopenCold()
            val restartedMasterClient = master.service.originalLocalClient()
            val lan = frozenActivePrivateLan()
            rpcHost = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                master.factory.owner, appScope, restartedMasterClient, lan, false,
            ) { ControllableLoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(master.profile)) }
            rpcHost.acquire()
            rpcHost.start()
            exchange.putText("master.port.2", rpcHost.endpoint().port.toString())

            val c1Restart = launchClientProcess("LAN-D04-RETAIL", "client1", "reopen-d04-retail", root, ".2").also { procC1Restart = it }
            val c1RestartPid = awaitKeyCheckingProcesses(exchange, "client1.pid.2", "client1-reopen" to c1Restart).decodeToString().toLong()
            assertNotEquals(c.c1Pid, c1RestartPid, "Restarted C1 must have a distinct OS PID")
            assertNotEquals(c.masterPid, c1RestartPid)
            awaitKeyCheckingProcesses(exchange, "client1.d04-retail-recovered", "client1-reopen" to c1Restart)
            finishProcesses(root, "client1-reopen" to c1Restart)
            procC1Restart = null

            master.withOwnerClient { ep, creds ->
                assertEquals(11L, readStockQty(ep, creds, fx.skuA).rows.single().onHand.scaled)
                assertEquals(0L, readStockQty(ep, creds, fx.skuA).rows.single().reserved.scaled)
                assertEquals(9L, readStockQty(ep, creds, fx.skuB).rows.single().onHand.scaled)
                assertEquals(44_000L, readStockCost(ep, creds, fx.skuA).rows.single().carryingValue.minor)
                assertEquals(54_000L, readStockCost(ep, creds, fx.skuB).rows.single().carryingValue.minor)
                assertEquals(100_000L, readCashSession(ep, creds, fx.cashM).expectedCash.minor)
            }
            master.withActorClient("cashier.a", CASHIER_PASSWORD) { ep, creds ->
                assertEquals(122_800L, readCashSession(ep, creds, fx.cashA).expectedCash.minor)
            }
            master.withActorClient("cashier.b", CASHIER_PASSWORD) { ep, creds ->
                assertEquals(100_000L, readCashSession(ep, creds, fx.cashB).expectedCash.minor)
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { procC1?.destroyForcibly() }
                runCatching { procC1Restart?.destroyForcibly() }
                runCatching { procC2?.destroyForcibly() }
                runCatching { rpcHost?.close() }
                runCatching { master.close() }
                appScope.cancel()
                runCatching { root.toFile().deleteRecursively() }
            }
        }
    }

    private suspend fun runLanD04RestaurantSendVariant() {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-d04-rest-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client1"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client2"))
        val stationK1 = id()
        val stationK2 = id()
        val exchange = LanFixtureExchange(root.resolve("exchange"), 360_000L)
        val master = MasterNode(root.resolve("master"), kitchenTargetStations = setOf(stationK1, stationK2))
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var rpcHost: DesktopOriginalRpcHostOwner? = null
        var procC1: Process? = null
        var procC2: Process? = null
        try {
            val kActions = setOf(SecurityAction.KITCHEN_TASK, SecurityAction.OPERATION_RESULT_RECOVERY)
            val c = startThreeProcessCluster(
                caseId = "LAN-D04-REST",
                label = "LAN-D04-REST",
                root = root,
                exchange = exchange,
                master = master,
                appScope = appScope,
                actorAActions = kActions,
                actorBActions = kActions,
                actorAKitchenStations = setOf(stationK1),
                actorBKitchenStations = setOf(stationK2),
            )
            procC1 = c.procC1
            procC2 = c.procC2

            val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
            val each = id(); val gram = id(); val wh = id()
            val breadSku = id(); val meatSku = id(); val burgerSku = id()
            val recipeId = id(); val choiceId = id(); val routeKey1 = id(); val routeKey2 = id()
            val drawerM = id(); val cashM = id()

            val eaDef = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0))
            val gDef = listOf(CatalogUnit(gram, Code.exact("G"), UnitDimension.MASS, 0))
            val signedAct = master.publishSignedActivity(
                LocalPublishedCompanyActivityProfileV1(company, id(), id(), Revision(1), setOf(LocalSalesActivity.RESTAURANT)),
            )
            val signedBread = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), breadSku, id(), Revision(1), Revision(1),
                    LocalNamesV1("Burger Bun", "خبز"), "ING-BREAD", emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, false, true, emptyList(), emptyList(),
                    unitDefinitions = eaDef,
                ),
            )
            val signedMeat = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), meatSku, id(), Revision(2), Revision(1),
                    LocalNamesV1("Burger Patty", "لحم"), "ING-MEAT", emptyList(), gram, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, false, true, emptyList(), emptyList(),
                    unitDefinitions = gDef,
                ),
            )
            val signedBurger = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), burgerSku, id(), Revision(3), Revision(1),
                    LocalNamesV1("Classic Burger", "برجر"), "FOOD-BURGER", emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.MADE_TO_ORDER, false, false, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), "DINE_IN", 0, qty(each, 1), effectiveFrom = effectiveFrom,
                            unitPrice = UnitPrice.parse(Currency.EGP, "100.00"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = eaDef,
                ),
            )
            val signedRecipe = master.publishSignedRecipe(
                LocalPublishedFoodRecipeV1(
                    company, id(), recipeId, Revision(1), burgerSku, Revision(1), qty(each, 1), qty(each, 1),
                    listOf(
                        LocalFoodRecipeChoiceV1(
                            choiceId, LocalNamesV1("Standard", "عادي"), emptyList(),
                            listOf(
                                LocalFoodIngredientDefinitionV1(id(), breadSku, Revision(1), qty(each, 1)),
                                LocalFoodIngredientDefinitionV1(id(), meatSku, Revision(1), qty(gram, 150)),
                            ),
                            listOf(routeKey1, routeKey2), burgerSku,
                        ),
                    ),
                    true,
                ),
            )

            master.withOwnerClient { ep, creds ->
                committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "lan.d04.rest.init")))
                committed(
                    ep.execute(
                        creds,
                        LocalBranchActivityCodecV1.activateInitial(
                            op(),
                            LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedAct)),
                        ),
                    ),
                )
                committed(
                    ep.execute(
                        creds,
                        MutationRequest(
                            op(), LocalConfigurationProfile.COMMAND,
                            LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Kitchen WH", "مخزن المطبخ"), true))),
                        ),
                    ),
                )
                for (s in listOf(signedBread, signedMeat, signedBurger)) {
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(s)))))
                }
                for (row in listOf(listOf(breadSku, each, 10L, 5_000L), listOf(meatSku, gram, 1_500L, 6_000L))) {
                    val sId = row[0] as DomainId; val uId = row[1] as DomainId; val cnt = row[2] as Long; val costM = row[3] as Long
                    val basis = id(); val alloc = id()
                    committed(
                        ep.execute(
                            creds,
                            MutationRequest(
                                op(), LocalConfigurationProfile.COMMAND,
                                LocalConfigurationCodec.encode(
                                    LocalConfigurationRequestV1.ApproveReceiving(
                                        LocalReceivingApprovalV1(
                                            basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                                            listOf(LocalApprovedStockLineV1(alloc, sId, wh, qty(uId, cnt), money(costM), false)),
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
                                    id(), basis, Revision(0), listOf(LocalStockItemVersion(sId, null)),
                                    listOf(LocalGoodsReceiptLine(id(), alloc, id(), sId, wh, qty(uId, cnt), null, null, null, LocalReceiptDisposition.RELEASED, money(costM))),
                                    "lan.d04.rest.opening",
                                ),
                            ),
                        ),
                    )
                }
                committed(ep.execute(creds, LocalFoodConfigurationCodecV1.command(op(), LocalFoodConfigurationRequestV1.Station(null, LocalFoodStationDefinitionV1(stationK1, LocalNamesV1("Grill K1", "شواية"), FoodStationDeliveryMode.DISPLAY, true)))))
                committed(ep.execute(creds, LocalFoodConfigurationCodecV1.command(op(), LocalFoodConfigurationRequestV1.Station(null, LocalFoodStationDefinitionV1(stationK2, LocalNamesV1("Assembly K2", "تجميع"), FoodStationDeliveryMode.DISPLAY, true)))))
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
                                    listOf(LocalFoodRouteTargetV1(routeKey1, stationK1), LocalFoodRouteTargetV1(routeKey2, stationK2)),
                                    true,
                                ),
                            ),
                        ),
                    ),
                )
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(drawerM, "D-M", Currency.EGP))))
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(c.actorM))))
                committed(
                    ep.execute(
                        creds,
                        LocalSalesCommands.cash(
                            op(),
                            LocalCashRequestV1.Open(cashM, drawerM, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 6, 15)), id(), money(100_000), LocalCashEvidenceV1(id(), effectiveFrom)),
                        ),
                    ),
                )
            }

            exchange.putText(
                "fixtures.plan",
                Json.encodeToString(
                    FrozenLanD04D11D12Plan.serializer(),
                    FrozenLanD04D11D12Plan(
                        skuA = breadSku.value, skuB = meatSku.value, each = each.value,
                        whSrc = wh.value, whDst = wh.value,
                        actorM = c.actorM.value, actorA = c.actorA.value, actorB = c.actorB.value,
                        drawerA = stationK1.value, sessionA = stationK1.value,
                        drawerB = stationK2.value, sessionB = stationK2.value,
                    ),
                ),
            )
            rpcHost = c.startHost()

            awaitKeyCheckingProcesses(exchange, "client1.d04-rest-subscribed", "client1" to c.procC1, "client2" to c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.d04-rest-subscribed", "client1" to c.procC1, "client2" to c.procC2)

            val orderId = id()
            val (portion2, portion1) = listOf(id(), id()).sortedBy { it.value }
            val sendOp = op()
            val sendReq = LocalFoodStockCodecV2.command(
                sendOp,
                LocalFoodStockRequestV2.Preparation(LocalFoodRequestV1.Send(orderId, Revision(2), listOf(portion1, portion2))),
            )
            var expectedSeq: JournalSequence? = null
            var expectedResultBytes: ByteArray? = null
            var originalTaskIds: Set<DomainId> = emptySet()
            var originalIssueIds: Set<DomainId> = emptySet()

            master.withOwnerClient { ep, creds ->
                val menuRev = checkNotNull(
                    LocalFoodMenuCodecV1.result(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalFoodMenuCodecV1.read(LocalFoodMenuQueryV1(recipeId)))).payload,
                    ).catalogRevision,
                )
                committed(
                    ep.execute(
                        creds,
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.ActivityProtected(
                                LocalFoodDraftCreateV1(orderId, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table D04")),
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
                                    orderId, Revision(1), menuRev,
                                    listOf(
                                        LocalFoodPortionSelectionV1(portion1, burgerSku, recipeId, Revision(1), choiceId, emptyList(), qty(each, 1)),
                                        LocalFoodPortionSelectionV1(portion2, burgerSku, recipeId, Revision(1), choiceId, emptyList(), qty(each, 1)),
                                    ),
                                ),
                            ),
                        ),
                    ),
                )
                // Fire 100 duplicate deliveries of the SAME Send original (20 concurrent burst + 80 sequential).
                val burst = coroutineScope {
                    (1..20).map { async(Dispatchers.IO) { ep.execute(creds, sendReq) } }.awaitAll()
                }.map { reply ->
                    when (reply) {
                        is MutationReply.Recorded -> committed(reply)
                        is MutationReply.Deferred -> {
                            assertTrue(
                                reply.reason == DeferredReason.SERVICE_BUSY || reply.reason == DeferredReason.RESERVED_OPERATION_NOT_RECORDED,
                                "Unexpected concurrent Send burst deferral reason=${reply.reason}",
                            )
                            committed(ep.execute(creds, sendReq))
                        }
                        else -> fail("Unexpected concurrent Send burst reply: $reply")
                    }
                }
                val seq = (21..100).map { committed(ep.execute(creds, sendReq)) }
                val all100 = burst + seq
                assertEquals(100, all100.size)
                assertEquals(1, all100.count { !it.replayed }, "Exactly 1 of 100 Send deliveries must be non-replayed")
                assertEquals(99, all100.count { it.replayed }, "Remaining 99 of 100 Send deliveries must be replayed=true")
                expectedSeq = all100.first().sequence
                expectedResultBytes = all100.first().result.copyBytes()
                for (r in all100) {
                    assertEquals(expectedSeq, r.sequence)
                    assertContentEquals(expectedResultBytes, r.result.copyBytes())
                }
                val detailBefore = checkNotNull(
                    LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(ep.read(creds, LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderId)))).payload).detail,
                )
                originalTaskIds = detailBefore.portions.flatMap { it.preparation.tasks.map { t -> t.taskId } }.toSet()
                originalIssueIds = detailBefore.portions.mapNotNull { it.preparation.issueId }.toSet()
                assertEquals(4, originalTaskIds.size)
                assertEquals(2, originalIssueIds.size)
                assertEquals(8L, readStockQty(ep, creds, breadSku).rows.single().onHand.scaled)
                assertEquals(1_200L, readStockQty(ep, creds, meatSku).rows.single().onHand.scaled)
                assertEquals(4_000L, readStockCost(ep, creds, breadSku).rows.single().carryingValue.minor)
                assertEquals(4_800L, readStockCost(ep, creds, meatSku).rows.single().carryingValue.minor)
                assertEquals(100_000L, readCashSession(ep, creds, cashM).expectedCash.minor)
            }

            awaitKeyCheckingProcesses(exchange, "client1.d04-rest-converged", "client1" to c.procC1, "client2" to c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.d04-rest-converged", "client1" to c.procC1, "client2" to c.procC2)
            exchange.putText("d04.rest.done", "done")
            finishProcesses(root, "client1" to c.procC1, "client2" to c.procC2)
            procC1 = null
            procC2 = null

            // Cold Master reopen + fresh recovery of sendOp!
            rpcHost.close()
            rpcHost = null
            master.reopenCold()
            master.withOwnerClient { ep, creds ->
                val recovered = committed(ep.execute(creds, sendReq))
                assertTrue(recovered.replayed, "Post-reopen Send recovery must be replayed=true")
                assertEquals(expectedSeq, recovered.sequence)
                assertContentEquals(expectedResultBytes, recovered.result.copyBytes())
                val detailAfter = checkNotNull(
                    LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(ep.read(creds, LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderId)))).payload).detail,
                )
                assertEquals(originalTaskIds, detailAfter.portions.flatMap { it.preparation.tasks.map { t -> t.taskId } }.toSet())
                assertEquals(originalIssueIds, detailAfter.portions.mapNotNull { it.preparation.issueId }.toSet())
                assertEquals(8L, readStockQty(ep, creds, breadSku).rows.single().onHand.scaled)
                assertEquals(1_200L, readStockQty(ep, creds, meatSku).rows.single().onHand.scaled)
                assertEquals(4_000L, readStockCost(ep, creds, breadSku).rows.single().carryingValue.minor)
                assertEquals(4_800L, readStockCost(ep, creds, meatSku).rows.single().carryingValue.minor)
                assertEquals(100_000L, readCashSession(ep, creds, cashM).expectedCash.minor)
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { procC1?.destroyForcibly() }
                runCatching { procC2?.destroyForcibly() }
                runCatching { rpcHost?.close() }
                runCatching { master.close() }
                appScope.cancel()
                runCatching { root.toFile().deleteRecursively() }
            }
        }
    }

    private suspend fun runLanD04TransferVariant() {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-d04-xfer-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client1"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client2"))
        val exchange = LanFixtureExchange(root.resolve("exchange"), 360_000L)
        val master = MasterNode(root.resolve("master"))
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var rpcHost: DesktopOriginalRpcHostOwner? = null
        var procC1: Process? = null
        var procC1Restart: Process? = null
        var procC2: Process? = null
        try {
            val c = startThreeProcessCluster(
                caseId = "LAN-D04-XFER",
                label = "LAN-D04-XFER",
                root = root,
                exchange = exchange,
                master = master,
                appScope = appScope,
                actorAActions = CASHIER_ACTIONS + SecurityAction.INVENTORY_ADJUST,
                actorBActions = CASHIER_ACTIONS,
            )
            procC1 = c.procC1
            procC2 = c.procC2

            val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
            val each = id(); val whSrc = id(); val whDst = id(); val skuA = id()
            val drawerM = id(); val cashM = id()

            val signedAct = master.publishSignedActivity(
                LocalPublishedCompanyActivityProfileV1(company, id(), id(), Revision(1), setOf(LocalSalesActivity.CLOTHING)),
            )
            val signedSku = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), skuA, id(), Revision(1), Revision(0),
                    LocalNamesV1("Transfer SKU", "صنف تحويل"), "XFER-SKU", listOf("6220009000001"), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), "COUNTER", 0, qty(each, 1), effectiveFrom = effectiveFrom,
                            unitPrice = UnitPrice.parse(Currency.EGP, "100.00"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                ),
            )
            master.withOwnerClient { ep, creds ->
                committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "lan.d04.xfer.init")))
                committed(
                    ep.execute(
                        creds,
                        LocalBranchActivityCodecV1.activateInitial(
                            op(),
                            LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedAct)),
                        ),
                    ),
                )
                for ((whId, name) in listOf(whSrc to "WH-1", whDst to "WH-2")) {
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(whId, LocalNamesV1(name, name), true))))))
                }
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSku)))))
                val basis = id(); val alloc1 = id(); val alloc2 = id()
                committed(
                    ep.execute(
                        creds,
                        MutationRequest(
                            op(), LocalConfigurationProfile.COMMAND,
                            LocalConfigurationCodec.encode(
                                LocalConfigurationRequestV1.ApproveReceiving(
                                    LocalReceivingApprovalV1(
                                        basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                                        listOf(
                                            LocalApprovedStockLineV1(alloc1, skuA, whSrc, qty(each, 10), money(25_000), false),
                                            LocalApprovedStockLineV1(alloc2, skuA, whDst, qty(each, 2), money(6_000), false),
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
                                id(), basis, Revision(0), listOf(LocalStockItemVersion(skuA, null)),
                                listOf(
                                    LocalGoodsReceiptLine(id(), alloc1, id(), skuA, whSrc, qty(each, 10), null, null, null, LocalReceiptDisposition.RELEASED, money(25_000)),
                                    LocalGoodsReceiptLine(id(), alloc2, id(), skuA, whDst, qty(each, 2), null, null, null, LocalReceiptDisposition.RELEASED, money(6_000)),
                                ),
                                "lan.d04.xfer.opening",
                            ),
                        ),
                    ),
                )
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(drawerM, "D-M", Currency.EGP))))
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(c.actorM))))
                committed(
                    ep.execute(
                        creds,
                        LocalSalesCommands.cash(
                            op(),
                            LocalCashRequestV1.Open(cashM, drawerM, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 6, 15)), id(), money(100_000), LocalCashEvidenceV1(id(), effectiveFrom)),
                        ),
                    ),
                )
            }

            exchange.putText(
                "fixtures.plan",
                Json.encodeToString(
                    FrozenLanD04D11D12Plan.serializer(),
                    FrozenLanD04D11D12Plan(
                        skuA = skuA.value, skuB = skuA.value, each = each.value,
                        whSrc = whSrc.value, whDst = whDst.value,
                        actorM = c.actorM.value, actorA = c.actorA.value, actorB = c.actorB.value,
                        drawerA = drawerM.value, sessionA = cashM.value,
                        drawerB = drawerM.value, sessionB = cashM.value,
                    ),
                ),
            )
            rpcHost = c.startHost()

            awaitKeyCheckingProcesses(exchange, "client1.d04-xfer-100-done", "client1" to c.procC1, "client2" to c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.d04-xfer-converged", "client2" to c.procC2)
            finishProcesses(root, "client1" to c.procC1)
            procC1 = null

            master.withOwnerClient { ep, creds ->
                val q = readStockQty(ep, creds, skuA).rows.associateBy { it.position.warehouseId }
                val cs = readStockCost(ep, creds, skuA).rows.associateBy { it.warehouseId }
                assertEquals(7L, q.getValue(whSrc).onHand.scaled)
                assertEquals(5L, q.getValue(whDst).onHand.scaled)
                assertEquals(17_500L, cs.getValue(whSrc).carryingValue.minor)
                assertEquals(13_500L, cs.getValue(whDst).carryingValue.minor)
                assertEquals(100_000L, readCashSession(ep, creds, cashM).expectedCash.minor)
            }

            exchange.putText("d04.xfer.c2-done", "done")
            finishProcesses(root, "client2" to c.procC2)
            procC2 = null

            // Cold Master reopen + restarted C1 (new OS PID) recovering the exact same transfer original!
            rpcHost.close()
            rpcHost = null
            master.reopenCold()
            val restartedMasterClient = master.service.originalLocalClient()
            val lan = frozenActivePrivateLan()
            rpcHost = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                master.factory.owner, appScope, restartedMasterClient, lan, false,
            ) { ControllableLoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(master.profile)) }
            rpcHost.acquire()
            rpcHost.start()
            exchange.putText("master.port.2", rpcHost.endpoint().port.toString())

            val c1Restart = launchClientProcess("LAN-D04-XFER", "client1", "reopen-d04-xfer", root, ".2").also { procC1Restart = it }
            val c1RestartPid = awaitKeyCheckingProcesses(exchange, "client1.pid.2", "client1-reopen" to c1Restart).decodeToString().toLong()
            assertNotEquals(c.c1Pid, c1RestartPid)
            awaitKeyCheckingProcesses(exchange, "client1.d04-xfer-recovered", "client1-reopen" to c1Restart)
            finishProcesses(root, "client1-reopen" to c1Restart)
            procC1Restart = null

            master.withOwnerClient { ep, creds ->
                val q = readStockQty(ep, creds, skuA).rows.associateBy { it.position.warehouseId }
                val cs = readStockCost(ep, creds, skuA).rows.associateBy { it.warehouseId }
                assertEquals(7L, q.getValue(whSrc).onHand.scaled)
                assertEquals(5L, q.getValue(whDst).onHand.scaled)
                assertEquals(17_500L, cs.getValue(whSrc).carryingValue.minor)
                assertEquals(13_500L, cs.getValue(whDst).carryingValue.minor)
                assertEquals(100_000L, readCashSession(ep, creds, cashM).expectedCash.minor)
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { procC1?.destroyForcibly() }
                runCatching { procC1Restart?.destroyForcibly() }
                runCatching { procC2?.destroyForcibly() }
                runCatching { rpcHost?.close() }
                runCatching { master.close() }
                appScope.cancel()
                runCatching { root.toFile().deleteRecursively() }
            }
        }
    }

    /**
     * Frozen `LAN-D11` (`F-BASE` + `F-RETAIL`):
     * Drawer close has a deterministic payment cut across all three variants with C2 connected
     * throughout as an authorized independent observer:
     * 1. Payment before close (`expectedCash=111,400`, stale pre-payment close rejected, immutable closed record).
     * 2. Close before payment (`expectedCash=100,000`, post-cut payment rejected with zero cash/stock/sale effect).
     * 3. Unknown collection at close (wire-level TCP reply drop on `SALE_FINALIZE` -> `Unresolved`; stale close
     *    rejected; `C1` recovers `SALE_FINALIZE` via original `operationId` -> closes at `expectedCash=111,400`),
     * plus open-order `CLOSING_BLOCKED` check and cold Master reopen preservation.
     */
    @Test
    fun frozenLanD11DrawerCloseHasDeterministicPaymentCut(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-d11-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client1"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client2"))
        val exchange = LanFixtureExchange(root.resolve("exchange"), 600_000L)
        val master = MasterNode(root.resolve("master"))
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var rpcHost: DesktopOriginalRpcHostOwner? = null
        var procC1: Process? = null
        var procC2: Process? = null
        try {
            val c = startThreeProcessCluster("LAN-D11", "LAN-D11", root, exchange, master, appScope)
            procC1 = c.procC1
            procC2 = c.procC2
            val fx = seedRetailFixture(master, c.actorM, c.actorA, c.actorB)

            exchange.putText(
                "fixtures.plan",
                Json.encodeToString(
                    FrozenLanD04D11D12Plan.serializer(),
                    FrozenLanD04D11D12Plan(
                        skuA = fx.skuA.value, skuB = fx.skuB.value, each = fx.each.value,
                        whSrc = fx.wh.value, whDst = fx.wh.value,
                        actorM = c.actorM.value, actorA = c.actorA.value, actorB = c.actorB.value,
                        drawerA = fx.drawerA.value, sessionA = fx.cashA.value,
                        drawerB = fx.drawerB.value, sessionB = fx.cashB.value,
                    ),
                ),
            )
            rpcHost = c.startHost()

            // === VARIANT 1: Payment before close (cashA: 100,000 -> 111,400; SKU-A: 12 -> 11) ===
            awaitKeyCheckingProcesses(exchange, "client1.d11-v1-closed", "client1" to c.procC1, "client2" to c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.d11-v1-observed", "client1" to c.procC1, "client2" to c.procC2)
            master.withActorClient("cashier.a", CASHIER_PASSWORD) { ep, creds ->
                val s1 = readCashSession(ep, creds, fx.cashA)
                assertEquals("SUBMITTED_CLOSED", s1.status)
                assertEquals(111_400L, s1.expectedCash.minor)
                assertEquals(111_400L, s1.counted?.minor)
            }
            master.withOwnerClient { ep, creds ->
                assertEquals(11L, readStockQty(ep, creds, fx.skuA).rows.single().onHand.scaled)
            }

            // Provision fresh drawer D-A2 for Variant 2 (Close before payment).
            val drawerA2 = id()
            master.withOwnerClient { ep, creds ->
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(drawerA2, "D-A2", Currency.EGP))))
            }
            exchange.putText("d11.drawer-a2", drawerA2.value)
            val sessionA2 = DomainId(awaitKeyCheckingProcesses(exchange, "client1.d11-v2-closed", "client1" to c.procC1, "client2" to c.procC2).decodeToString())
            master.withActorClient("cashier.a", CASHIER_PASSWORD) { ep, creds ->
                val s2 = readCashSession(ep, creds, sessionA2)
                assertEquals("SUBMITTED_CLOSED", s2.status)
                assertEquals(100_000L, s2.expectedCash.minor)
                assertEquals(100_000L, s2.counted?.minor)
            }
            master.withOwnerClient { ep, creds ->
                assertEquals(11L, readStockQty(ep, creds, fx.skuA).rows.single().onHand.scaled)
                assertEquals(0L, readStockQty(ep, creds, fx.skuA).rows.single().reserved.scaled)
            }

            // Provision fresh drawer D-A3 for Variant 3 (Unknown collection at close).
            val drawerA3 = id()
            master.withOwnerClient { ep, creds ->
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(drawerA3, "D-A3", Currency.EGP))))
            }
            exchange.putText("d11.drawer-a3", drawerA3.value)

            // Arm wire-level reply drop on C1's connection (index 0) after Master commits Variant 3 sale (SKU-A: 11 -> 10).
            awaitKeyCheckingProcesses(exchange, "client1.d11-v3-arm-drop", "client1" to c.procC1, "client2" to c.procC2)
            master.withOwnerClient { ep, creds ->
                c.hostFaultGate.armDropOutboundForConnectionWhen(0) {
                    runBlocking {
                        readStockQty(ep, creds, fx.skuA).rows.single().onHand.scaled == 10L
                    }
                }
                exchange.putText("d11.v3-drop-armed", "armed")
                awaitKeyCheckingProcesses(exchange, "client1.d11-v3-unresolved", "client1" to c.procC1, "client2" to c.procC2)
                c.hostFaultGate.disarm()
                exchange.putText("d11.v3-disarmed", "disarmed")
            }

            val sessionA3 = DomainId(awaitKeyCheckingProcesses(exchange, "client1.d11-v3-closed", "client1" to c.procC1, "client2" to c.procC2).decodeToString())
            awaitKeyCheckingProcesses(exchange, "client2.d11-v3-observed", "client2" to c.procC2)
            exchange.putText("d11.c2-done", "done")
            finishProcesses(root, "client1" to c.procC1, "client2" to c.procC2)
            procC1 = null
            procC2 = null

            // Cold Master reopen: all three closed drawer records remain immutable with exact expected/counted totals!
            rpcHost.close()
            rpcHost = null
            master.reopenCold()
            master.withActorClient("cashier.a", CASHIER_PASSWORD) { ep, creds ->
                val r1 = readCashSession(ep, creds, fx.cashA)
                val r2 = readCashSession(ep, creds, sessionA2)
                val r3 = readCashSession(ep, creds, sessionA3)
                assertEquals("SUBMITTED_CLOSED", r1.status)
                assertEquals(111_400L, r1.expectedCash.minor)
                assertEquals(111_400L, r1.counted?.minor)
                assertEquals("SUBMITTED_CLOSED", r2.status)
                assertEquals(100_000L, r2.expectedCash.minor)
                assertEquals(100_000L, r2.counted?.minor)
                assertEquals("SUBMITTED_CLOSED", r3.status)
                assertEquals(111_400L, r3.expectedCash.minor)
                assertEquals(111_400L, r3.counted?.minor)
            }
            master.withActorClient("cashier.b", CASHIER_PASSWORD) { ep, creds ->
                assertEquals(100_000L, readCashSession(ep, creds, fx.cashB).expectedCash.minor)
            }
            master.withOwnerClient { ep, creds ->
                assertEquals(100_000L, readCashSession(ep, creds, fx.cashM).expectedCash.minor)
                assertEquals(10L, readStockQty(ep, creds, fx.skuA).rows.single().onHand.scaled)
                assertEquals(0L, readStockQty(ep, creds, fx.skuA).rows.single().reserved.scaled)
                assertEquals(40_000L, readStockCost(ep, creds, fx.skuA).rows.single().carryingValue.minor)
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { procC1?.destroyForcibly() }
                runCatching { procC2?.destroyForcibly() }
                runCatching { rpcHost?.close() }
                runCatching { master.close() }
                appScope.cancel()
                runCatching { root.toFile().deleteRecursively() }
            }
        }
    }

    /**
     * Frozen `LAN-D12` (`F-BASE`):
     * Handoff versus collection preserves owner and actual collector across both protected
     * ordering cuts:
     * 1. Handoff transition first (`order1`): while handoff is offered, `Begin` is refused with
     *    `HANDOFF_CONFLICT`; once `C2` (`cashier.b`) accepts handoff first, `C1` (`cashier.a`)
     *    cannot collect (stale or fresh revision) and duplicate accept is rejected; `C2` collects
     *    `11,400` into `D-B` preserving `owner=actorB` and untouched `D-A`.
     * 2. Collection lock/commit first (`order2` + `order3`): once `C1` (`cashier.a`) locks
     *    collection (`Begin`), incompatible handoff offer and Master reassignment are rejected
     *    (`PAYABLE_LOCKED`), and when `C1` cancels an offered handoff and locks collection before
     *    `C2`'s concurrent `AcceptHandoff` (`order3`), `C2`'s accept + duplicate accept are rejected
     *    while `C1` collects into `D-A`, preserving exact stock, drawers, and audit trail across
     *    cold Master reopen.
     */
    @Test
    fun frozenLanD12HandoffVersusCollectionPreservesOwnerAndActualCollector(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-d12-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client1"))
        LanProcessNativeSupport.privateDirectory(root.resolve("client2"))
        val exchange = LanFixtureExchange(root.resolve("exchange"), 360_000L)
        val master = MasterNode(root.resolve("master"))
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var rpcHost: DesktopOriginalRpcHostOwner? = null
        var procC1: Process? = null
        var procC2: Process? = null
        try {
            val c = startThreeProcessCluster("LAN-D12", "LAN-D12", root, exchange, master, appScope)
            procC1 = c.procC1
            procC2 = c.procC2
            val fx = seedRetailFixture(master, c.actorM, c.actorA, c.actorB)

            exchange.putText(
                "fixtures.plan",
                Json.encodeToString(
                    FrozenLanD04D11D12Plan.serializer(),
                    FrozenLanD04D11D12Plan(
                        skuA = fx.skuA.value, skuB = fx.skuB.value, each = fx.each.value,
                        whSrc = fx.wh.value, whDst = fx.wh.value,
                        actorM = c.actorM.value, actorA = c.actorA.value, actorB = c.actorB.value,
                        drawerA = fx.drawerA.value, sessionA = fx.cashA.value,
                        drawerB = fx.drawerB.value, sessionB = fx.cashB.value,
                    ),
                ),
            )
            rpcHost = c.startHost()

            // Variant 1 (order1): handoff wins first -> C1 rejected -> C2 collects into D-B.
            val order1Id = DomainId(awaitKeyCheckingProcesses(exchange, "client2.d12-v1-done", "client1" to c.procC1, "client2" to c.procC2).decodeToString())
            master.withActorClient("cashier.b", CASHIER_PASSWORD) { ep, creds ->
                val o1 = readOrder(ep, creds, order1Id)
                assertEquals(c.actorB, o1.ownerId)
                assertNotNull(o1.saleId)
                assertEquals(111_400L, readCashSession(ep, creds, fx.cashB).expectedCash.minor)
            }
            master.withActorClient("cashier.a", CASHIER_PASSWORD) { ep, creds ->
                assertEquals(100_000L, readCashSession(ep, creds, fx.cashA).expectedCash.minor)
            }

            // Variant 2a (order2): C1 locks collection FIRST -> Master reassign MUST be rejected with PAYABLE_LOCKED!
            val order2Id = DomainId(awaitKeyCheckingProcesses(exchange, "client1.d12-v2-locked", "client1" to c.procC1, "client2" to c.procC2).decodeToString())
            val o2Locked = master.withActorClient("cashier.a", CASHIER_PASSWORD) { ep, creds ->
                readOrder(ep, creds, order2Id)
            }
            assertNotNull(o2Locked.collectionId)
            assertNull(o2Locked.saleId)
            master.withOwnerClient { ep, creds ->
                val reassignLocked = assertIs<MutationReply.Recorded>(
                    ep.execute(
                        creds,
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.ReassignOrder(
                                order2Id, o2Locked.revision, c.actorA, c.actorB, "cannot.reassign.locked",
                                LocalCashEvidenceV1(id(), UtcInstant(Clock.System.now())),
                            ),
                        ),
                    ),
                )
                assertFalse(reassignLocked.committed, "Reassigning an order with an active collection lock must be rejected")
                assertEquals(SalesRule.PAYABLE_LOCKED, assertIs<LocalSalesResultV1.Rejected>(LocalSalesResultCodec.decode(reassignLocked.result)).rule)
            }
            exchange.putText("d12.v2-master-reassign-checked", "checked")

            // Variant 2a completes + Variant 2b (order3: C1 cancels handoff + locks before C2's concurrent AcceptHandoff).
            val order3Id = DomainId(awaitKeyCheckingProcesses(exchange, "client1.d12-v3-done", "client1" to c.procC1, "client2" to c.procC2).decodeToString())
            awaitKeyCheckingProcesses(exchange, "client2.d12-v3-done", "client2" to c.procC2)
            finishProcesses(root, "client1" to c.procC1, "client2" to c.procC2)
            procC1 = null
            procC2 = null

            // Cold Master reopen: verify exact stock, drawers, and owner/collector preservation.
            rpcHost.close()
            rpcHost = null
            master.reopenCold()
            master.withActorClient("cashier.b", CASHIER_PASSWORD) { ep, creds ->
                val r1 = readOrder(ep, creds, order1Id)
                assertEquals(c.actorB, r1.ownerId)
                assertNotNull(r1.saleId)
                assertEquals(111_400L, readCashSession(ep, creds, fx.cashB).expectedCash.minor)
            }
            master.withActorClient("cashier.a", CASHIER_PASSWORD) { ep, creds ->
                val r2 = readOrder(ep, creds, order2Id)
                val r3 = readOrder(ep, creds, order3Id)
                assertEquals(c.actorA, r2.ownerId)
                assertNotNull(r2.saleId)
                assertEquals(c.actorA, r3.ownerId)
                assertNotNull(r3.saleId)
                assertEquals(122_800L, readCashSession(ep, creds, fx.cashA).expectedCash.minor)
            }
            master.withOwnerClient { ep, creds ->
                assertEquals(100_000L, readCashSession(ep, creds, fx.cashM).expectedCash.minor)
                assertEquals(9L, readStockQty(ep, creds, fx.skuA).rows.single().onHand.scaled)
                assertEquals(0L, readStockQty(ep, creds, fx.skuA).rows.single().reserved.scaled)
                assertEquals(36_000L, readStockCost(ep, creds, fx.skuA).rows.single().carryingValue.minor)
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { procC1?.destroyForcibly() }
                runCatching { procC2?.destroyForcibly() }
                runCatching { rpcHost?.close() }
                runCatching { master.close() }
                appScope.cancel()
                runCatching { root.toFile().deleteRecursively() }
            }
        }
    }

    companion object {
        private const val HEAD_LOGIN = "head.one"
        private const val INSTALLER_PASSWORD = "synthetic-installer-password-2026"
        private const val HEAD_PASSWORD = "synthetic-head-password-2026"
        private const val MASTER_LOGIN = "owner.m"
        private const val MASTER_PASSWORD = "synthetic-master-password-2026"
        internal const val CASHIER_PASSWORD = "synthetic-cashier-password-2026"

        private val MASTER_ADMIN_ACTIONS = setOf(
            SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
            SecurityAction.DEVICE_ADMINISTRATION,
            SecurityAction.CATALOG_ACTIVATE,
            SecurityAction.WAREHOUSE_CONFIGURE,
            SecurityAction.SUPPLIER_ADMINISTRATION,
            SecurityAction.PURCHASING_APPROVE,
            SecurityAction.OPENING_INVENTORY_APPROVE,
            SecurityAction.INVENTORY_ADJUST,
            SecurityAction.INVENTORY_QUANTITY_READ,
            SecurityAction.INVENTORY_COST_READ,
            SecurityAction.CATALOG_READ,
            SecurityAction.CASH_CONFIGURE,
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
            SecurityAction.COLLECTION_FINALIZE,
            SecurityAction.COLLECTION_FINALIZE_ZERO,
            SecurityAction.COLLECTION_ATTEST,
            SecurityAction.COLLECTION_RESOLVE,
            SecurityAction.KITCHEN_TASK,
        )
        private val MASTER_ACTIONS = MASTER_ADMIN_ACTIONS + setOf(
            SecurityAction.OPERATION_RESULT_RECOVERY,
            SecurityAction.PURCHASING_READ,
            SecurityAction.RETURN_RECEIPT_LOOKUP,
        )
        private val CASHIER_ACTIONS = setOf(
            SecurityAction.CATALOG_READ,
            SecurityAction.INVENTORY_QUANTITY_READ,
            SecurityAction.CASH_OPEN,
            SecurityAction.CASH_MOVE,
            SecurityAction.CASH_CLOSE,
            SecurityAction.CASH_READ,
            SecurityAction.ORDER_CREATE,
            SecurityAction.ORDER_EDIT,
            SecurityAction.ORDER_READ,
            SecurityAction.ORDER_HANDOFF,
            SecurityAction.COLLECTION_BEGIN,
            SecurityAction.COLLECTION_FINALIZE,
            SecurityAction.COLLECTION_FINALIZE_ZERO,
            SecurityAction.COLLECTION_ATTEST,
            SecurityAction.COLLECTION_RESOLVE,
            SecurityAction.OPERATION_RESULT_RECOVERY,
        )
    }
}

@Serializable
private data class FrozenLanD04D11D12Plan(
    val skuA: String,
    val skuB: String,
    val each: String,
    val whSrc: String,
    val whDst: String,
    val actorM: String,
    val actorA: String,
    val actorB: String,
    val drawerA: String,
    val sessionA: String,
    val drawerB: String,
    val sessionB: String,
)

/**
 * Independent child JVM process for `FrozenLanD04D11D12ThreeProcessNativeSupportingTest`.
 * Uses genuine `DesktopDevicePairingTarget`, `DesktopPairedDeviceClientCredentials`,
 * `LocalOriginalRpcClientOwner`, `LocalEndpointBranchGateway`, `UkkeraRuntime`, and
 * `LocalWorkflowController` over real loopback OS TCP (`127.0.0.1`).
 */
object FrozenLanD04D11D12ClientProcess {
    private data class ClientBundle(
        val rpc: LocalOriginalRpcClientOwner,
        val journals: DesktopPairedDeviceClientCredentials,
        val directory: LocalRpcRemoteDirectoryClient,
        val gateway: LocalEndpointBranchGateway,
    )

    private data class StagedSaleFinalize(
        val orderId: DomainId,
        val collectionId: DomainId,
        val saleId: DomainId,
        val issueId: DomainId,
        val expectedOrderRev: Revision,
        val expectedCollectionRev: Revision,
        val expectedReservationRev: Revision,
        val operationId: OperationId,
    )

    @JvmStatic
    fun main(args: Array<String>): Unit = runBlocking {
        val caseId = args[0]
        val role = args[1]
        val mode = args[2]
        val root = Path.of(args[3])
        val clientRoot = LanProcessNativeSupport.privateDirectory(root.resolve(role))
        val exchange = LanFixtureExchange(root.resolve("exchange"), 600_000L)

        val pidKey = when {
            role == "client2" -> "client2.pid"
            mode == "enroll" -> "client1.pid.1"
            else -> "client1.pid.2"
        }
        exchange.putText(pidKey, ProcessHandle.current().pid().toString())

        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var initialTarget: DesktopClientTargetHandle? = null
        var bundle: ClientBundle? = null
        try {
            withTimeout(600_000L) {
                val masterSdk = LocalMasterSdkOriginal.decode(exchange.await("master.sdk"))
                val scopeParts = exchange.awaitText("master.scope").split("/")
                val scope = BranchScope(DomainId(scopeParts[0]), DomainId(scopeParts[1]), DomainId(scopeParts[2]))
                val rawPlatform = LanLinuxClientTargetPlatform(clientRoot)
                val platform = LanPaymentPhysicalNativeSupport.platform(rawPlatform, clientRoot)
                val lan = frozenActivePrivateLan()
                val rpcProfile = if (caseId == "LAN-D04-REST") LocalMasterRpcWorkflowProfile.KITCHEN else LocalMasterRpcWorkflowProfile.LAN_BUSINESS

                val target: DesktopClientTargetHandle
                val originalPairingActionId: DomainId
                val targetDeviceId: DomainId
                val journalAction: LocalPairedDeviceCredentialJournalAction
                if (mode == "enroll") {
                    target = DesktopClientTargetHandle(
                        DesktopDevicePairingTarget.prepareNew(platform, scope, setOf("POS_CLIENT")),
                    ).also { initialTarget = it }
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
                    assertEquals(expectedDeviceId, recovered.targetDeviceId)
                    targetDeviceId = recovered.targetDeviceId
                    target = DesktopClientTargetHandle(rawTarget).also { initialTarget = it }
                    journalAction = LocalPairedDeviceCredentialJournalAction.REOPEN
                }

                val portKey = if (mode.startsWith("reopen-")) "master.port.2" else "master.port"
                val tcpPort = exchange.awaitText(portKey).toInt()
                val plan = Json.decodeFromString(FrozenLanD04D11D12Plan.serializer(), exchange.awaitText("fixtures.plan"))

                if (mode == "enroll" && role == "client2") {
                    exchange.await("client1.connected")
                }

                val rootOwner = Any()
                val custody = target.acquireCredentialJournalCustody(rootOwner, originalPairingActionId, journalAction)
                val heldJournals = assertIs<DesktopPairedDeviceClientCredentialsResult.Opened>(
                    DesktopPairedDeviceClientCredentials.acquireForActorIntents(
                        rootOwner,
                        custody,
                        LanProcessJournalSupport.storage(clientRoot),
                        actorIntentAction = journalAction,
                    ),
                ).credentials
                val heldRpc = LocalOriginalRpcClientOwner.retainRecoverableExisting(
                    applicationScope = appScope,
                    target = target,
                    originalPairingActionId = originalPairingActionId,
                    lan = lan,
                    platform = { ControllableLoopbackTcpRpcPlatform.create(rawPlatform.identityStore()) },
                    requireNetwork = {},
                )
                initialTarget = null
                heldRpc.acquire()
                connectWithRetry(heldRpc, RpcEndpoint(lan.localAddress, tcpPort))
                val directory = heldRpc.directoryClient(rpcProfile)
                val intents = checkNotNull(heldJournals.actorIntentSource(heldRpc))
                val connection = localPairedClientConnection(
                    directory,
                    directory.connectionId,
                    LocalClientDeviceIdentity(scope, targetDeviceId),
                    LocalBranchDisplayLabels(scope, "Synthetic $caseId Company", "Synthetic $caseId Branch"),
                    profile = rpcProfile,
                    acquirePhysicalBinding = {
                        if (rpcProfile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS) {
                            checkNotNull(heldJournals.remotePhysicalBinding(heldRpc, directory))
                        } else null
                    },
                ) {
                    directory.isCurrent() && heldJournals.isCurrent()
                }
                val businessFlow = (connection as? LocalRemoteBusinessClientConnection)?.let {
                    MutableStateFlow<LocalRemoteBusinessClientConnection?>(it)
                }
                val heldGateway = when (connection) {
                    is LocalRemoteBusinessClientConnection -> LocalEndpointBranchGateway.remoteBusiness(
                        checkNotNull(businessFlow),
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
                    else -> error("Unexpected connection type: ${connection::class}")
                }
                bundle = ClientBundle(heldRpc, heldJournals, directory, heldGateway)
                val reconnectBusiness: suspend () -> LocalRpcRemoteDirectoryClient = {
                    heldRpc.recoverTransport()
                    connectWithRetry(heldRpc, RpcEndpoint(lan.localAddress, tcpPort))
                    val freshDir = heldRpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
                    val freshConn = localPairedClientConnection(
                        freshDir,
                        freshDir.connectionId,
                        LocalClientDeviceIdentity(scope, targetDeviceId),
                        LocalBranchDisplayLabels(scope, "Synthetic $caseId Company", "Synthetic $caseId Branch"),
                        profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                        acquirePhysicalBinding = {
                            checkNotNull(heldJournals.remotePhysicalBinding(heldRpc, freshDir))
                        },
                    ) {
                        freshDir.isCurrent() && heldJournals.isCurrent()
                    } as LocalRemoteBusinessClientConnection
                    checkNotNull(businessFlow).value = freshConn
                    heldGateway.retryCleanup()
                    freshDir
                }

                if (mode == "enroll" && role == "client1") {
                    exchange.putText("client1.connected", "connected")
                }

                when (caseId) {
                    "LAN-D04-RETAIL" -> handleD04Retail(role, mode, bundle, plan, exchange, tcpPort, appScope)
                    "LAN-D04-REST" -> handleD04Rest(role, bundle, plan, exchange)
                    "LAN-D04-XFER" -> handleD04Xfer(role, mode, bundle, plan, exchange, tcpPort, appScope)
                    "LAN-D11" -> handleD11(role, bundle, plan, exchange, reconnectBusiness)
                    "LAN-D12" -> handleD12(role, bundle, plan, exchange)
                    else -> error("Unknown caseId=$caseId")
                }
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { bundle?.gateway?.retryCleanup() }
                runCatching { bundle?.rpc?.close() }
                runCatching { bundle?.journals?.close() }
                runCatching { initialTarget?.close() }
                appScope.cancel()
            }
        }
    }

    private suspend fun connectWithRetry(rpc: LocalOriginalRpcClientOwner, endpoint: RpcEndpoint) {
        var attempt = 0
        var waitMs = 400L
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
                waitMs = minOf(5_000L, waitMs * 2L)
            }
        }
    }

    private suspend fun signInUi(gateway: LocalEndpointBranchGateway, login: String): BranchUiSession {
        return assertIs<SignInResult.Authenticated<BranchUiSession>>(
            gateway.signIn(login, FrozenLanD04D11D12ThreeProcessNativeSupportingTest.CASHIER_PASSWORD.toCharArray(), false),
            "Client UI signIn($login) failed",
        ).session
    }

    private suspend fun <T> withRawRpcCreds(
        directory: LocalRpcRemoteDirectoryClient,
        login: String,
        block: suspend (LocalGatewayCredentials) -> T,
    ): T {
        val auth = assertIs<LocalAuthenticationResult.Authenticated>(
            directory.signIn(
                directory.connectionId,
                LocalLoginIdentifier(login),
                FrozenLanD04D11D12ThreeProcessNativeSupportingTest.CASHIER_PASSWORD.toCharArray(),
                false,
            ),
            "Raw RPC signIn($login) failed",
        )
        val creds = LocalGatewayCredentials(directory.connectionId, auth.tokens.access)
        return try {
            block(creds)
        } finally {
            runCatching { directory.logout(creds) }
            auth.tokens.destroy()
        }
    }

    private suspend fun readInventoryQty(session: BranchUiSession, skuId: DomainId): Long {
        val page = assertIs<LocalReadResult.Available>(
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuId))),
        ).page
        return checkNotNull(frozenOnHandFromStockPage(page)).toLong()
    }

    private fun op(): OperationId = OperationId.random()

    private suspend fun handleD04Retail(
        role: String,
        mode: String,
        b: ClientBundle,
        plan: FrozenLanD04D11D12Plan,
        exchange: LanFixtureExchange,
        tcpPort: Int,
        appScope: CoroutineScope,
    ) {
        val skuA = DomainId(plan.skuA)
        val skuB = DomainId(plan.skuB)
        if (role == "client2") {
            val ui = signInUi(b.gateway, "cashier.b")
            try {
                frozenOpenCashDrawerViaUi(ui, DomainId(plan.drawerB), DomainId(plan.sessionB))
                val costRead = ui.workflows.read(
                    LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA), inventory = LocalInventorySection.COSTS),
                )
                assertFalse(costRead is LocalReadResult.Available, "C2 must NOT access cost views")

                val liveInitial = CompletableDeferred<Unit>()
                val liveConverged = CompletableDeferred<Unit>()
                val liveJob = appScope.launch {
                    frozenObserveLiveSku(
                        role = role, session = ui, skuId = skuA,
                        expectedInitial = "12", expectedAfter = "11",
                        onInitial = { liveInitial.complete(Unit) },
                        onConverged = { liveConverged.complete(Unit) },
                    )
                }
                withTimeout(120_000L) { liveInitial.await() }
                exchange.putText("client2.d04-retail-ready", "ready")
                withTimeout(240_000L) { liveConverged.await() }
                liveJob.join()
                exchange.putText("client2.d04-retail-converged", "converged")
                exchange.await("d04.retail.c2-done")
                assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
            } finally {
                ui.close()
            }
            return
        }

        if (mode == "enroll") {
            exchange.await("client2.d04-retail-ready")
            val ui = signInUi(b.gateway, "cashier.a")
            try {
                frozenOpenCashDrawerViaUi(ui, DomainId(plan.drawerA), DomainId(plan.sessionA))
                val staged = stageRetailCashSale(ui, listOf(skuA to "1", skuB to "1"), 22_800L)
                exchange.putText("d04.retail.fin-op", staged.operationId.value)
                exchange.putText("d04.retail.sale-id", staged.saleId.value)

                val finReq = LocalCollectionStockCodecV2.command(
                    staged.operationId,
                    LocalCollectionStockRequestV2.Finalize(
                        staged.orderId, staged.expectedOrderRev, staged.collectionId,
                        staged.expectedCollectionRev, staged.expectedReservationRev, staged.saleId, staged.issueId,
                    ),
                )
                // End UI session cleanly (keeping staged finOp unacknowledged in heldJournals for post-restart recovery),
                // then fire 1 cancelled delivery + 20-way concurrent first-delivery burst + deliveries 21..85 on current TCP!
                assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
                var expectedSeq: JournalSequence? = null
                var expectedResult: ByteArray? = null
                withRawRpcCreds(b.directory, "cashier.a") { rawCreds ->
                    val cancelJob = appScope.launch { runCatching { b.directory.execute(rawCreds, finReq) } }
                    cancelJob.cancel()
                    val burstRec = coroutineScope {
                        (1..20).map { async(Dispatchers.IO) { executeBurstDelivery(b.directory, rawCreds, finReq) } }.awaitAll()
                    }

                    expectedSeq = burstRec.first().sequence
                    expectedResult = burstRec.first().result.copyBytes()
                    for (r in burstRec) {
                        assertTrue(r.committed)
                        assertEquals(expectedSeq, r.sequence)
                        assertContentEquals(expectedResult, r.result.copyBytes())
                    }
                    // Deliveries 21..85 on current TCP connection.
                    for (i in 21..85) {
                        val r = assertIs<MutationReply.Recorded>(b.directory.execute(rawCreds, finReq))
                        assertTrue(r.committed && r.replayed, "Delivery #$i must be committed & replayed=true")
                        assertEquals(expectedSeq, r.sequence)
                        assertContentEquals(expectedResult, r.result.copyBytes())
                    }
                }
                // Deliveries 86..100 across a brand-new TCP connection / transport ID!
                b.rpc.recoverTransport()
                connectWithRetry(b.rpc, RpcEndpoint(frozenActivePrivateLan().localAddress, tcpPort))
                val freshDir = b.rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
                withRawRpcCreds(freshDir, "cashier.a") { freshCreds ->
                    for (i in 86..100) {
                        val r = assertIs<MutationReply.Recorded>(freshDir.execute(freshCreds, finReq))
                        assertTrue(r.committed && r.replayed, "Fresh-transport delivery #$i must be committed & replayed=true")
                        assertEquals(expectedSeq, r.sequence)
                        assertContentEquals(expectedResult, r.result.copyBytes())
                    }
                }
                // Leave staged finOp unacknowledged so restarted C1 recovers the exact same original after restart!
                exchange.putText("client1.d04-retail-100-done", "done")
            } finally {
                ui.close()
            }
        } else {
            assertRuntimeStartsLocked(b.gateway)
            val finOp = OperationId(exchange.awaitText("d04.retail.fin-op"))
            val saleId = DomainId(exchange.awaitText("d04.retail.sale-id"))
            val ui = signInUi(b.gateway, "cashier.a")
            try {
                val looked = assertIs<LocalOperationResult.Recorded>(ui.workflows.lookup(finOp))
                assertEquals(LocalRecordedDecision.APPLIED, looked.decision)
                assertEquals(saleId, looked.result?.reference?.id)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(finOp))
                assertEquals(11L, readInventoryQty(ui, skuA))
                exchange.putText("client1.d04-retail-recovered", "recovered")
                assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
            } finally {
                ui.close()
            }
        }
    }

    private suspend fun handleD04Rest(
        role: String,
        b: ClientBundle,
        plan: FrozenLanD04D11D12Plan,
        exchange: LanFixtureExchange,
    ) {
        val login = if (role == "client1") "cashier.a" else "cashier.b"
        val stationId = DomainId(if (role == "client1") plan.drawerA else plan.drawerB)
        val ui = signInUi(b.gateway, login)
        try {
            val tasks = observeLiveKitchenTasks(
                role = role,
                session = ui,
                stationId = stationId,
                expectedInitialCount = 0,
                expectedTargetCount = 2,
                onInitial = { exchange.putText("$role.d04-rest-subscribed", "subscribed") },
            )
            assertEquals(2, tasks.size)
            assertTrue(tasks.all { it.taskState == LocalFoodTaskState.QUEUED })
            exchange.putText("$role.d04-rest-converged", "converged")
            exchange.await("d04.rest.done")
            assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
        } finally {
            ui.close()
        }
    }

    private suspend fun handleD04Xfer(
        role: String,
        mode: String,
        b: ClientBundle,
        plan: FrozenLanD04D11D12Plan,
        exchange: LanFixtureExchange,
        tcpPort: Int,
        appScope: CoroutineScope,
    ) {
        val skuA = DomainId(plan.skuA)
        val whSrc = DomainId(plan.whSrc)
        val whDst = DomainId(plan.whDst)
        if (role == "client2") {
            val ui = signInUi(b.gateway, "cashier.b")
            try {
                observeLiveMultiWarehouseQtys(
                    role = role,
                    session = ui,
                    skuId = skuA,
                    expectedInitial = listOf(2L, 10L),
                    expectedTarget = listOf(5L, 7L),
                    onInitial = { exchange.putText("client2.d04-xfer-ready", "ready") },
                )
                exchange.putText("client2.d04-xfer-converged", "converged")
                exchange.await("d04.xfer.c2-done")
                assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
            } finally {
                ui.close()
            }
            return
        }

        if (mode == "enroll") {
            exchange.await("client2.d04-xfer-ready")
            val ui = signInUi(b.gateway, "cashier.a")
            try {
                val qtyPage = assertIs<LocalReadResult.Available>(
                    ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA))),
                ).page
                val srcCutRef = qtyPage.records.single { rec ->
                    rec.reference.kind == LocalRecordKind.STOCK_CUT &&
                        rec.values.any { v ->
                            v.label.english == "On hand" &&
                                v.value.english.substringBefore(" ").trim() == "10"
                        }
                }.reference
                val cutPage = assertIs<LocalReadResult.Available>(
                    ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = srcCutRef)),
                ).page
                val xferForm = cutPage.forms.single { it.action == LocalAction.WAREHOUSE_TRANSFER }
                fun initVal(f: LocalField): LocalScalarValue =
                    checkNotNull(xferForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == f }.initialValue)
                val destChoice = assertIs<LocalReferenceResult.Available>(
                    ui.workflows.references(LocalReferenceQuery(LocalReferenceSource(LocalRecordKind.WAREHOUSE), exactId = whDst)),
                ).page.choices.single().reference
                val transferId = DomainId.random()
                val issueId = DomainId.random()
                val receiptId = DomainId.random()
                val xferOp = OperationId.random()
                val expectedItemRev = (initVal(LocalField.EXPECTED_ITEM_STORAGE_REVISION) as LocalScalarValue.Integer).value

                val overrides = mapOf(
                    LocalField.TRANSFER_ID to LocalScalarValue.Identifier(transferId),
                    LocalField.SOURCE_EVENT_ID to LocalScalarValue.Identifier(issueId),
                    LocalField.DESTINATION_EVENT_ID to LocalScalarValue.Identifier(receiptId),
                    LocalField.DESTINATION_ID to LocalScalarValue.Reference(destChoice),
                    LocalField.QUANTITY to LocalScalarValue.Decimal("3"),
                    LocalField.REASON to LocalScalarValue.Text("lan.d04.transfer.100"),
                )
                val transferScalars = xferForm.fields.filterIsInstance<LocalFormField.Scalar>().mapNotNull { field ->
                    val v = overrides[field.field] ?: field.initialValue
                    v?.let { LocalScalarInput(field.field, it) }
                }

                assertIs<LocalStageResult.Staged>(
                    ui.workflows.stage(
                        LocalCommandIntent(
                            xferOp,
                            LocalAction.WAREHOUSE_TRANSFER,
                            xferForm.version,
                            srcCutRef,
                            transferScalars,
                        ),
                    ),
                )
                exchange.putText("d04.xfer.op", xferOp.value)

                val xferReq = LocalStockRelationalCommandsV2.transfer(
                    xferOp,
                    LocalWarehouseTransferRequest(
                        transferId, issueId, receiptId,
                        LocalStockPositionRef(skuA, whSrc, null, StockCustody.RELEASED),
                        whDst, Revision(expectedItemRev), Quantity(DomainId(plan.each), 3L, 0),
                        "lan.d04.transfer.100",
                    ),
                )
                assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
                var expectedSeq: JournalSequence? = null
                var expectedResult: ByteArray? = null
                withRawRpcCreds(b.directory, "cashier.a") { rawCreds ->
                    val cancelJob = appScope.launch { runCatching { b.directory.execute(rawCreds, xferReq) } }
                    cancelJob.cancel()
                    val burstRec = coroutineScope {
                        (1..20).map { async(Dispatchers.IO) { executeBurstDelivery(b.directory, rawCreds, xferReq) } }.awaitAll()
                    }

                    expectedSeq = burstRec.first().sequence
                    expectedResult = burstRec.first().result.copyBytes()
                    for (r in burstRec) {
                        assertTrue(r.committed)
                        assertEquals(expectedSeq, r.sequence)
                        assertContentEquals(expectedResult, r.result.copyBytes())
                    }
                    for (i in 21..85) {
                        val r = assertIs<MutationReply.Recorded>(b.directory.execute(rawCreds, xferReq))
                        assertTrue(r.committed && r.replayed)
                        assertEquals(expectedSeq, r.sequence)
                        assertContentEquals(expectedResult, r.result.copyBytes())
                    }
                }
                b.rpc.recoverTransport()
                connectWithRetry(b.rpc, RpcEndpoint(frozenActivePrivateLan().localAddress, tcpPort))
                val freshDir = b.rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
                withRawRpcCreds(freshDir, "cashier.a") { freshCreds ->
                    for (i in 86..100) {
                        val r = assertIs<MutationReply.Recorded>(freshDir.execute(freshCreds, xferReq))
                        assertTrue(r.committed && r.replayed)
                        assertEquals(expectedSeq, r.sequence)
                        assertContentEquals(expectedResult, r.result.copyBytes())
                    }
                }
                exchange.putText("client1.d04-xfer-100-done", "done")
            } finally {
                ui.close()
            }
        } else {
            assertRuntimeStartsLocked(b.gateway)
            val xferOp = OperationId(exchange.awaitText("d04.xfer.op"))
            val ui = signInUi(b.gateway, "cashier.a")
            try {
                val looked = assertIs<LocalOperationResult.Recorded>(ui.workflows.lookup(xferOp))
                assertEquals(LocalRecordedDecision.APPLIED, looked.decision)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(xferOp))
                exchange.putText("client1.d04-xfer-recovered", "recovered")
                assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
            } finally {
                ui.close()
            }
        }
    }

    private suspend fun handleD11(
        role: String,
        b: ClientBundle,
        plan: FrozenLanD04D11D12Plan,
        exchange: LanFixtureExchange,
        reconnectBusiness: suspend () -> LocalRpcRemoteDirectoryClient,
    ) {
        val skuA = DomainId(plan.skuA)
        val sessionA1 = DomainId(plan.sessionA)
        if (role == "client2") {
            val ui = signInUi(b.gateway, "cashier.b")
            try {
                frozenOpenCashDrawerViaUi(ui, DomainId(plan.drawerB), DomainId(plan.sessionB))
                observeLiveSkuSequence(
                    role = role,
                    session = ui,
                    skuId = skuA,
                    stages = listOf(
                        "12" to { exchange.putText("client2.d11-ready", "ready") },
                        "11" to { exchange.putText("client2.d11-v1-observed", "observed") },
                        "10" to { exchange.putText("client2.d11-v3-observed", "observed") },
                    ),
                )
                exchange.await("d11.c2-done")
                assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
            } finally {
                ui.close()
            }
            return
        }

        exchange.await("client2.d11-ready")
        val ui = signInUi(b.gateway, "cashier.a")
        try {
            frozenOpenCashDrawerViaUi(ui, DomainId(plan.drawerA), sessionA1)

            // === VARIANT 1: Payment before close ===
            val stagedV1 = stageRetailCashSale(ui, listOf(skuA to "1"), 11_400L)
            val finV1 = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(stagedV1.operationId))
            assertEquals(LocalRecordedDecision.APPLIED, finV1.decision, finV1.message.english)
            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(stagedV1.operationId))

            withRawRpcCreds(b.directory, "cashier.a") { rawCreds ->
                val staleClose = assertIs<MutationReply.Recorded>(
                    b.directory.execute(rawCreds, LocalSalesCommands.cash(op(), LocalCashRequestV1.BeginClosing(sessionA1, Revision(0), Revision(0)))),
                )
                assertFalse(staleClose.committed, "Stale pre-payment BeginClosing must be rejected")
                assertEquals(SalesRule.REVISION_CONFLICT, assertIs<LocalSalesResultV1.Rejected>(LocalSalesResultCodec.decode(staleClose.result)).rule)
            }

            closeActiveDrawerViaUi(ui, 111_400L)
            withRawRpcCreds(b.directory, "cashier.a") { rawCreds ->
                val postCloseMut = assertIs<MutationReply.Recorded>(
                    b.directory.execute(
                        rawCreds,
                        LocalSalesCommands.cash(
                            op(),
                            LocalCashRequestV1.RecordClosingCount(
                                sessionA1, Revision(4), null, Money(Currency.EGP, 100_000),
                                LocalCashEvidenceV1(DomainId.random(), UtcInstant(Clock.System.now())), null,
                            ),
                        ),
                    ),
                )
                assertFalse(postCloseMut.committed, "Closed cash session must remain immutable")
            }
            exchange.putText("client1.d11-v1-closed", "closed")

            // === VARIANT 2: Close before payment ===
            val drawerA2 = DomainId(exchange.awaitText("d11.drawer-a2"))
            val sessionA2 = openDrawerViaUi(ui, drawerA2, 100_000L)
            closeActiveDrawerViaUi(ui, 100_000L)
            val orderPostClose = createUnpaidOrder(ui, listOf(skuA to "1"))
            withRawRpcCreds(b.directory, "cashier.a") { rawCreds ->
                val postCloseBegin = assertIs<MutationReply.Recorded>(
                    b.directory.execute(
                        rawCreds,
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.Begin(orderPostClose, Revision(0), sessionA2, Revision(0), DomainId.random(), DomainId.random()),
                        ),
                    ),
                )
                assertFalse(postCloseBegin.committed, "Payment against already-closed drawer sessionA2 must be rejected")
            }
            assertEquals(11L, readInventoryQty(ui, skuA))
            exchange.putText("client1.d11-v2-closed", sessionA2.value)

            // === VARIANT 3: Unknown collection at close ===
            val drawerA3 = DomainId(exchange.awaitText("d11.drawer-a3"))
            val sessionA3 = openDrawerViaUi(ui, drawerA3, 100_000L)
            var workRevBeforeBlock = Revision(0)
            withRawRpcCreds(b.directory, "cashier.a") { rawCreds ->
                val ownRead = assertIs<ReadReply.Data>(b.directory.read(rawCreds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash)))
                val ownCashV3 = assertIs<LocalCashReadResultV1.OwnCash>(LocalCashReadCodec.decode(ownRead.payload))
                workRevBeforeBlock = ownCashV3.workRevision
                val blockedClose = assertIs<MutationReply.Recorded>(
                    b.directory.execute(rawCreds, LocalSalesCommands.cash(op(), LocalCashRequestV1.BeginClosing(sessionA3, Revision(0), workRevBeforeBlock))),
                )
                assertFalse(blockedClose.committed, "Open unpaid order must block BeginClosing")
                assertEquals(SalesRule.CLOSING_BLOCKED, assertIs<LocalSalesResultV1.Rejected>(LocalSalesResultCodec.decode(blockedClose.result)).rule)
            }

            val stagedV3 = stageFinalizeForExistingOrder(ui, orderPostClose, 11_400L)
            exchange.putText("client1.d11-v3-arm-drop", "arm")
            exchange.await("d11.v3-drop-armed")
            val dropRes = ui.workflows.submit(stagedV3.operationId)
            assertIs<LocalOperationResult.Unresolved>(dropRes, "Dropped SALE_FINALIZE reply must stay Unresolved, got $dropRes")
            exchange.putText("client1.d11-v3-unresolved", "unresolved")

            // After wire-level TCP reply drop, reconnect cleanly once Master disarms the fault gate.
            exchange.await("d11.v3-disarmed")
            ui.close()
            val freshDir = reconnectBusiness()
            // While SALE_FINALIZE is unresolved/unacknowledged, stale pre-payment BeginClosing(Revision(0)) is REJECTED!
            withRawRpcCreds(freshDir, "cashier.a") { rawCreds ->
                val staleDuringUnresolved = assertIs<MutationReply.Recorded>(
                    freshDir.execute(rawCreds, LocalSalesCommands.cash(op(), LocalCashRequestV1.BeginClosing(sessionA3, Revision(0), workRevBeforeBlock))),
                )
                assertFalse(staleDuringUnresolved.committed, "Stale close during unresolved committed sale must be rejected")
            }

            val uiReconnected = signInUi(b.gateway, "cashier.a")
            try {
                val recoveredV3 = assertIs<LocalOperationResult.Recorded>(uiReconnected.workflows.lookup(stagedV3.operationId))
                assertEquals(LocalRecordedDecision.APPLIED, recoveredV3.decision)
                assertEquals(stagedV3.saleId, recoveredV3.result?.reference?.id)
                assertIs<LocalAcknowledgementResult.Acknowledged>(uiReconnected.workflows.acknowledgeRecorded(stagedV3.operationId))
                closeActiveDrawerViaUi(uiReconnected, 111_400L)
                exchange.putText("client1.d11-v3-closed", sessionA3.value)
                assertEquals(LocalSessionEndResult.REVOKED, uiReconnected.logout())
            } finally {
                uiReconnected.close()
            }
        } finally {
            ui.close()
        }
    }

    private suspend fun handleD12(
        role: String,
        b: ClientBundle,
        plan: FrozenLanD04D11D12Plan,
        exchange: LanFixtureExchange,
    ) {
        val skuA = DomainId(plan.skuA)
        val actorB = DomainId(plan.actorB)
        val sessionA = DomainId(plan.sessionA)
        if (role == "client1") {
            val ui = signInUi(b.gateway, "cashier.a")
            try {
                frozenOpenCashDrawerViaUi(ui, DomainId(plan.drawerA), sessionA)

                // === VARIANT 1: Handoff transition first (order1) ===
                val order1 = createUnpaidOrder(ui, listOf(skuA to "1"))
                val handoff1 = offerHandoffViaUi(ui, order1, actorB)
                withRawRpcCreds(b.directory, "cashier.a") { rawCreds ->
                    val conflictBegin = assertIs<MutationReply.Recorded>(
                        b.directory.execute(
                            rawCreds,
                            LocalCollectionStockCodecV2.command(
                                op(),
                                LocalCollectionStockRequestV2.Begin(order1, Revision(1), sessionA, Revision(0), DomainId.random(), DomainId.random()),
                            ),
                        ),
                    )
                    assertFalse(conflictBegin.committed, "Begin during open handoff offer must be rejected")
                    assertEquals(SalesRule.HANDOFF_CONFLICT, assertIs<LocalSalesResultV1.Rejected>(LocalSalesResultCodec.decode(conflictBegin.result)).rule)
                }

                exchange.putText("d12.v1-order1", "${order1.value}/${handoff1.value}")
                exchange.await("client2.d12-v1-accepted")

                withRawRpcCreds(b.directory, "cashier.a") { rawCreds ->
                    // After C2 accepts handoff, C1's LAN_BUSINESS RPC execute on order1 is denied at
                    // Master's non-disclosing RPC authorization boundary (ApplicationError -> Deferred)
                    // or rejected without committing.
                    val staleAfterAccept = b.directory.execute(
                        rawCreds,
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.Begin(order1, Revision(1), sessionA, Revision(0), DomainId.random(), DomainId.random()),
                        ),
                    )
                    assertTrue(
                        (staleAfterAccept is MutationReply.Recorded && !staleAfterAccept.committed) ||
                            (staleAfterAccept is MutationReply.Deferred &&
                                (staleAfterAccept.reason == DeferredReason.AUTHORIZATION_DENIED ||
                                    staleAfterAccept.reason == DeferredReason.STORAGE_UNCERTAIN)),
                        "Former owner C1 stale Begin after handoff accept must be rejected/denied, got: $staleAfterAccept (reason=${(staleAfterAccept as? MutationReply.Deferred)?.reason})",
                    )
                    val freshAfterAccept = b.directory.execute(
                        rawCreds,
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.Begin(order1, Revision(2), sessionA, Revision(0), DomainId.random(), DomainId.random()),
                        ),
                    )
                    assertTrue(
                        (freshAfterAccept is MutationReply.Recorded && !freshAfterAccept.committed) ||
                            (freshAfterAccept is MutationReply.Deferred &&
                                (freshAfterAccept.reason == DeferredReason.AUTHORIZATION_DENIED ||
                                    freshAfterAccept.reason == DeferredReason.STORAGE_UNCERTAIN)),
                        "Former owner C1 fresh Begin after handoff accept must be rejected/denied, got: $freshAfterAccept (reason=${(freshAfterAccept as? MutationReply.Deferred)?.reason})",
                    )
                }
                // Production UI retail-physical gateway must also refuse former owner C1 from beginning collection on order1!
                assertFalse(
                    ui.retailPhysical.prepare(LocalRetailPhysicalRequest.BeginCollection(order1)) is LocalRetailPhysicalReply.Prepared,
                    "Former owner C1 UI must not prepare BeginCollection after C2 accepted handoff",
                )
                exchange.putText("client1.d12-v1-rejected", "rejected")
                exchange.await("client2.d12-v1-done")

                // === VARIANT 2a: Collection lock wins first (order2) ===
                val order2 = createUnpaidOrder(ui, listOf(skuA to "1"))
                val beginOp2 = stagePhysical(ui, LocalRetailPhysicalRequest.BeginCollection(order2))
                assertIs<LocalRetailPhysicalReply.Progress>(ui.retailPhysical.continueSql(beginOp2))
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(beginOp2))

                withRawRpcCreds(b.directory, "cashier.a") { rawCreds ->
                    val offerStale = assertIs<MutationReply.Recorded>(
                        b.directory.execute(
                            rawCreds,
                            LocalCollectionStockCodecV2.command(
                                op(),
                                LocalCollectionStockRequestV2.OfferHandoff(
                                    order2, Revision(0), DomainId.random(), actorB,
                                    LocalCashEvidenceV1(DomainId.random(), UtcInstant(Clock.System.now())),
                                ),
                            ),
                        ),
                    )
                    assertFalse(offerStale.committed)
                    assertEquals(SalesRule.REVISION_CONFLICT, assertIs<LocalSalesResultV1.Rejected>(LocalSalesResultCodec.decode(offerStale.result)).rule)

                    val offerLocked = assertIs<MutationReply.Recorded>(
                        b.directory.execute(
                            rawCreds,
                            LocalCollectionStockCodecV2.command(
                                op(),
                                LocalCollectionStockRequestV2.OfferHandoff(
                                    order2, Revision(1), DomainId.random(), actorB,
                                    LocalCashEvidenceV1(DomainId.random(), UtcInstant(Clock.System.now())),
                                ),
                            ),
                        ),
                    )
                    assertFalse(offerLocked.committed)
                    assertEquals(SalesRule.PAYABLE_LOCKED, assertIs<LocalSalesResultV1.Rejected>(LocalSalesResultCodec.decode(offerLocked.result)).rule)
                }

                exchange.putText("client1.d12-v2-locked", order2.value)
                exchange.await("d12.v2-master-reassign-checked")

                val fin2 = finishBegunOrderCollection(ui, order2, 11_400L)
                val fin2Res = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(fin2.operationId))
                assertEquals(LocalRecordedDecision.APPLIED, fin2Res.decision, fin2Res.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(fin2.operationId))

                // === VARIANT 2b: Order3 offered -> C1 cancels handoff + locks Begin BEFORE C2's concurrent AcceptHandoff ===
                val order3 = createUnpaidOrder(ui, listOf(skuA to "1"))
                val handoff3 = offerHandoffViaUi(ui, order3, actorB)
                exchange.putText("d12.v3-order3", "${order3.value}/${handoff3.value}")
                exchange.await("client2.d12-v3-staged")

                withRawRpcCreds(b.directory, "cashier.a") { rawCreds ->
                    val cancelRes = assertIs<MutationReply.Recorded>(
                        b.directory.execute(
                            rawCreds,
                            LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CancelHandoff(order3, Revision(1), handoff3)),
                        ),
                    )
                    assertTrue(cancelRes.committed, "CancelHandoff must succeed before C2 accept")
                }
                val beginOp3 = stagePhysical(ui, LocalRetailPhysicalRequest.BeginCollection(order3))
                assertIs<LocalRetailPhysicalReply.Progress>(ui.retailPhysical.continueSql(beginOp3))
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(beginOp3))

                exchange.putText("d12.v3-c1-locked", "locked")
                exchange.await("client2.d12-v3-accept-rejected")

                val fin3 = finishBegunOrderCollection(ui, order3, 11_400L)
                val fin3Res = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(fin3.operationId))
                assertEquals(LocalRecordedDecision.APPLIED, fin3Res.decision, fin3Res.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(fin3.operationId))
                exchange.putText("client1.d12-v3-done", order3.value)
                assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
            } finally {
                ui.close()
            }
        } else {
            val ui = signInUi(b.gateway, "cashier.b")
            try {
                frozenOpenCashDrawerViaUi(ui, DomainId(plan.drawerB), DomainId(plan.sessionB))

                // === VARIANT 1: C2 accepts handoff FIRST on order1 ===
                val (order1Str, handoff1Str) = exchange.awaitText("d12.v1-order1").split("/")
                val order1 = DomainId(order1Str)
                val handoff1 = DomainId(handoff1Str)

                val incoming = assertIs<LocalReadResult.Available>(
                    ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, search = "handoff:${order1.value}")),
                ).page
                val acceptForm = incoming.forms.single { it.action == LocalAction.ORDER_ACCEPT_HANDOFF }
                val acceptOp = OperationId.random()
                assertIs<LocalStageResult.Staged>(
                    ui.workflows.stage(
                        LocalCommandIntent(
                            acceptOp,
                            LocalAction.ORDER_ACCEPT_HANDOFF,
                            acceptForm.version,
                            null,
                            listOf(
                                LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(order1)),
                                LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(1)),
                                LocalScalarInput(LocalField.HANDOFF_ID, LocalScalarValue.Identifier(handoff1)),
                                LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                                LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(UtcInstant(Clock.System.now()).canonicalString())),
                            ),
                        ),
                    ),
                )
                val accepted = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(acceptOp))
                assertEquals(LocalRecordedDecision.APPLIED, accepted.decision, accepted.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(acceptOp))

                withRawRpcCreds(b.directory, "cashier.b") { rawCreds ->
                    val dupAccept = assertIs<MutationReply.Recorded>(
                        b.directory.execute(
                            rawCreds,
                            LocalCollectionStockCodecV2.command(
                                op(),
                                LocalCollectionStockRequestV2.AcceptHandoff(
                                    order1, Revision(1), handoff1,
                                    LocalCashEvidenceV1(DomainId.random(), UtcInstant(Clock.System.now())),
                                ),
                            ),
                        ),
                    )
                    assertFalse(dupAccept.committed, "Duplicate handoff acceptance must be rejected")
                }

                exchange.putText("client2.d12-v1-accepted", "accepted")
                exchange.await("client1.d12-v1-rejected")

                val fin1 = stageFinalizeForExistingOrder(ui, order1, 11_400L)
                val fin1Res = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(fin1.operationId))
                assertEquals(LocalRecordedDecision.APPLIED, fin1Res.decision, fin1Res.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(fin1.operationId))
                exchange.putText("client2.d12-v1-done", order1.value)

                // === VARIANT 2b: Stage AcceptHandoff on order3, wait for C1 cancel+lock, submit -> REJECTED! ===
                val (order3Str, handoff3Str) = exchange.awaitText("d12.v3-order3").split("/")
                val order3 = DomainId(order3Str)
                val handoff3 = DomainId(handoff3Str)
                val inc3 = assertIs<LocalReadResult.Available>(
                    ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, search = "handoff:${order3.value}")),
                ).page
                val accForm3 = inc3.forms.single { it.action == LocalAction.ORDER_ACCEPT_HANDOFF }
                val accOp3 = OperationId.random()
                assertIs<LocalStageResult.Staged>(
                    ui.workflows.stage(
                        LocalCommandIntent(
                            accOp3,
                            LocalAction.ORDER_ACCEPT_HANDOFF,
                            accForm3.version,
                            null,
                            listOf(
                                LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(order3)),
                                LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(1)),
                                LocalScalarInput(LocalField.HANDOFF_ID, LocalScalarValue.Identifier(handoff3)),
                                LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                                LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(UtcInstant(Clock.System.now()).canonicalString())),
                            ),
                        ),
                    ),
                )
                exchange.putText("client2.d12-v3-staged", "staged")
                exchange.await("d12.v3-c1-locked")

                val lostAccept = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(accOp3))
                assertEquals(LocalRecordedDecision.REJECTED, lostAccept.decision, "Stale AcceptHandoff after C1 cancel+lock must be REJECTED")
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(accOp3))

                withRawRpcCreds(b.directory, "cashier.b") { rawCreds ->
                    val dup3 = assertIs<MutationReply.Recorded>(
                        b.directory.execute(
                            rawCreds,
                            LocalCollectionStockCodecV2.command(
                                op(),
                                LocalCollectionStockRequestV2.AcceptHandoff(
                                    order3, Revision(1), handoff3,
                                    LocalCashEvidenceV1(DomainId.random(), UtcInstant(Clock.System.now())),
                                ),
                            ),
                        ),
                    )
                    assertFalse(dup3.committed, "Duplicate stale AcceptHandoff must be rejected")
                }
                exchange.putText("client2.d12-v3-accept-rejected", "rejected")
                exchange.await("client1.d12-v3-done")
                exchange.putText("client2.d12-v3-done", "done")
                assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
            } finally {
                ui.close()
            }
        }
    }

    private suspend fun openDrawerViaUi(session: BranchUiSession, drawerId: DomainId, openingMinor: Long): DomainId {
        val page = assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH))).page
        val openForm = page.forms.single { it.action == LocalAction.CASH_OPEN }
        fun initVal(f: LocalField): LocalScalarValue =
            checkNotNull(openForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == f }.initialValue)
        val drawerRef = openForm.fields.filterIsInstance<LocalFormField.Scalar>()
            .single { it.field == LocalField.DRAWER_ID }
            .references.single { it.reference.id == drawerId }.reference
        val sessionId = DomainId.random()
        val openOp = OperationId.random()
        assertIs<LocalStageResult.Staged>(
            session.workflows.stage(
                LocalCommandIntent(
                    openOp,
                    LocalAction.CASH_OPEN,
                    openForm.version,
                    null,
                    listOf(
                        LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(sessionId)),
                        LocalScalarInput(LocalField.DRAWER_ID, LocalScalarValue.Reference(drawerRef)),
                        LocalScalarInput(LocalField.EXPECTED_CUSTODIAN_REVISION, initVal(LocalField.EXPECTED_CUSTODIAN_REVISION)),
                        LocalScalarInput(LocalField.BUSINESS_DATE, LocalScalarValue.Date("2026-06-15")),
                        LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                        LocalScalarInput(LocalField.OPENING_FLOAT, LocalScalarValue.Decimal(minorToMajor(openingMinor))),
                        LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                        LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(UtcInstant(Clock.System.now()).canonicalString())),
                    ),
                ),
            ),
        )
        val res = assertIs<LocalOperationResult.Recorded>(session.workflows.submit(openOp))
        assertEquals(LocalRecordedDecision.APPLIED, res.decision, res.message.english)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(openOp))
        return sessionId
    }

    private suspend fun closeActiveDrawerViaUi(session: BranchUiSession, countedMinor: Long) {
        fun fVal(form: LocalActionForm, f: LocalField): LocalScalarValue =
            checkNotNull(form.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == f }.initialValue)

        // 1. CASH_BEGIN_CLOSE
        val openPage = assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH))).page
        val beginForm = openPage.forms.single { it.action == LocalAction.CASH_BEGIN_CLOSE }
        val beginOp = OperationId.random()
        assertIs<LocalStageResult.Staged>(
            session.workflows.stage(
                LocalCommandIntent(
                    beginOp,
                    LocalAction.CASH_BEGIN_CLOSE,
                    beginForm.version,
                    null,
                    listOf(
                        LocalScalarInput(LocalField.SESSION_ID, fVal(beginForm, LocalField.SESSION_ID)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, fVal(beginForm, LocalField.EXPECTED_REVISION)),
                        LocalScalarInput(LocalField.EXPECTED_WORK_REVISION, fVal(beginForm, LocalField.EXPECTED_WORK_REVISION)),
                    ),
                ),
            ),
        )
        val beginRes = assertIs<LocalOperationResult.Recorded>(session.workflows.submit(beginOp))
        assertEquals(LocalRecordedDecision.APPLIED, beginRes.decision, beginRes.message.english)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(beginOp))

        // 2. CASH_RECORD_COUNT
        val closingPage = assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH))).page
        val countForm = closingPage.forms.single { it.action == LocalAction.CASH_RECORD_COUNT }
        val countOp = OperationId.random()
        assertIs<LocalStageResult.Staged>(
            session.workflows.stage(
                LocalCommandIntent(
                    countOp,
                    LocalAction.CASH_RECORD_COUNT,
                    countForm.version,
                    null,
                    listOf(
                        LocalScalarInput(LocalField.SESSION_ID, fVal(countForm, LocalField.SESSION_ID)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, fVal(countForm, LocalField.EXPECTED_REVISION)),
                        LocalScalarInput(LocalField.COUNTED_CASH, LocalScalarValue.Decimal(minorToMajor(countedMinor))),
                        LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                        LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(UtcInstant(Clock.System.now()).canonicalString())),
                    ),
                ),
            ),
        )
        val countRes = assertIs<LocalOperationResult.Recorded>(session.workflows.submit(countOp))
        assertEquals(LocalRecordedDecision.APPLIED, countRes.decision, countRes.message.english)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(countOp))

        // 3. CASH_SUBMIT_COUNTED
        val countedPage = assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH))).page
        val submitForm = countedPage.forms.single { it.action == LocalAction.CASH_SUBMIT_COUNTED }
        val submitOp = OperationId.random()
        assertIs<LocalStageResult.Staged>(
            session.workflows.stage(
                LocalCommandIntent(
                    submitOp,
                    LocalAction.CASH_SUBMIT_COUNTED,
                    submitForm.version,
                    null,
                    listOf(
                        LocalScalarInput(LocalField.SESSION_ID, fVal(submitForm, LocalField.SESSION_ID)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, fVal(submitForm, LocalField.EXPECTED_REVISION)),
                        LocalScalarInput(LocalField.CASH_COUNT_ID, fVal(submitForm, LocalField.CASH_COUNT_ID)),
                        LocalScalarInput(LocalField.COUNTED_CASH, fVal(submitForm, LocalField.COUNTED_CASH)),
                        LocalScalarInput(LocalField.RETAINED_FLOAT, fVal(submitForm, LocalField.RETAINED_FLOAT)),
                    ),
                ),
            ),
        )
        val submitRes = assertIs<LocalOperationResult.Recorded>(session.workflows.submit(submitOp))
        assertEquals(LocalRecordedDecision.APPLIED, submitRes.decision, submitRes.message.english)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(submitOp))
    }

    private suspend fun offerHandoffViaUi(session: BranchUiSession, orderId: DomainId, recipientId: DomainId): DomainId {
        val detail = assertIs<LocalReadResult.Available>(
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId))),
        ).page
        val offerForm = detail.forms.single { it.action == LocalAction.ORDER_OFFER_HANDOFF }
        fun fVal(f: LocalField): LocalScalarValue =
            checkNotNull(offerForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == f }.initialValue)
        val handoffId = DomainId.random()
        val offerOp = OperationId.random()
        assertIs<LocalStageResult.Staged>(
            session.workflows.stage(
                LocalCommandIntent(
                    offerOp,
                    LocalAction.ORDER_OFFER_HANDOFF,
                    offerForm.version,
                    null,
                    listOf(
                        LocalScalarInput(LocalField.ORDER_ID, fVal(LocalField.ORDER_ID)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, fVal(LocalField.EXPECTED_REVISION)),
                        LocalScalarInput(LocalField.HANDOFF_ID, LocalScalarValue.Identifier(handoffId)),
                        LocalScalarInput(LocalField.RECIPIENT_ID, LocalScalarValue.Identifier(recipientId)),
                        LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                        LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(UtcInstant(Clock.System.now()).canonicalString())),
                    ),
                ),
            ),
        )
        val res = assertIs<LocalOperationResult.Recorded>(session.workflows.submit(offerOp))
        assertEquals(LocalRecordedDecision.APPLIED, res.decision, res.message.english)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(offerOp))
        return handoffId
    }

    private suspend fun createUnpaidOrder(session: BranchUiSession, skuQuantities: List<Pair<DomainId, String>>): DomainId {
        val page = assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
        val createForm = page.forms.single { it.action == LocalAction.ORDER_CREATE }
        val catalogRev = (createForm.fields.filterIsInstance<LocalFormField.Scalar>()
            .single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer).value
        val lines = skuQuantities.map { (skuId, qtyText) ->
            val ref = page.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuId }.reference
            LocalInputLine(
                DomainId.random(),
                listOf(
                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(ref)),
                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(qtyText)),
                ),
            )
        }
        val orderId = DomainId.random()
        val createOp = OperationId.random()
        val createStaged = session.workflows.stage(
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
                lines,
            ),
        )
        assertIs<LocalStageResult.Staged>(createStaged, "ORDER_CREATE stage failed: $createStaged (formVersion=${createForm.version}, fields=${createForm.fields.map { it.field }})")
        val res = assertIs<LocalOperationResult.Recorded>(session.workflows.submit(createOp))
        assertEquals(LocalRecordedDecision.APPLIED, res.decision, res.message.english)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(createOp))
        return orderId
    }

    private fun minorToMajor(minor: Long): String {
        val whole = minor / 100L
        val frac = (minor % 100L).toString().padStart(2, '0')
        return "$whole.$frac"
    }

    private suspend fun stagePhysical(session: BranchUiSession, req: LocalRetailPhysicalRequest): OperationId {
        val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(session.retailPhysical.prepare(req), "prepare($req) failed").value
        return assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(prepared), "stage($req) failed").value.operationId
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
        val uiExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "lan-d04-kitchen-$role").apply { isDaemon = true } }
        val uiDispatcher = uiExecutor.asCoroutineDispatcher()
        Dispatchers.setMain(uiDispatcher)
        val controllerScope = CoroutineScope(SupervisorJob() + uiDispatcher)
        var runtime: UkkeraRuntime? = null
        var controller: LocalWorkflowController? = null
        var convergedTasks: List<LocalFoodUiTask>? = null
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
                live.activate(LocalWorkflow.KITCHEN, food = LocalFoodUiQuery.StationTasks(stationId))
            }
            val active = checkNotNull(controller)
            var initialDone = false
            withTimeout(180_000L) {
                active.state.first { st ->
                    st.readProblem?.let { error("$role live kitchen read failed: $it") }
                    val body = st.page?.food?.body as? LocalFoodUiBody.Tasks ?: return@first false
                    if (!initialDone) {
                        if (body.tasks.size == expectedInitialCount) {
                            initialDone = true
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
        return checkNotNull(convergedTasks)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun observeLiveMultiWarehouseQtys(
        role: String,
        session: BranchUiSession,
        skuId: DomainId,
        expectedInitial: List<Long>,
        expectedTarget: List<Long>,
        onInitial: () -> Unit,
    ) {
        val uiExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "lan-d04-xfer-$role").apply { isDaemon = true } }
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
            var initialDone = false
            withTimeout(180_000L) {
                active.state.first { st ->
                    st.readProblem?.let { error("$role live xfer inventory read failed: $it") }
                    val qtys = st.page?.records
                        ?.filter { it.reference.kind == LocalRecordKind.STOCK_CUT }
                        ?.mapNotNull { r ->
                            r.values.firstOrNull { it.label.english == "On hand" }
                                ?.value?.english?.substringBefore(" ")?.trim()?.toLongOrNull()
                        }
                        ?.sorted().orEmpty()
                    if (!initialDone) {
                        if (qtys == expectedInitial) {
                            initialDone = true
                            onInitial()
                        }
                        false
                    } else {
                        qtys == expectedTarget
                    }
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

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun observeLiveSkuSequence(
        role: String,
        session: BranchUiSession,
        skuId: DomainId,
        stages: List<Pair<String, () -> Unit>>,
    ) {
        val uiExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "lan-d11-obs-$role").apply { isDaemon = true } }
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

    private suspend fun stageRetailCashSale(
        session: BranchUiSession,
        skuQuantities: List<Pair<DomainId, String>>,
        expectedCashMinor: Long,
    ): StagedSaleFinalize {
        val orderId = createUnpaidOrder(session, skuQuantities)
        return stageFinalizeForExistingOrder(session, orderId, expectedCashMinor)
    }

    private suspend fun stageFinalizeForExistingOrder(
        session: BranchUiSession,
        orderId: DomainId,
        expectedCashMinor: Long,
    ): StagedSaleFinalize {
        val beginOp = stagePhysical(session, LocalRetailPhysicalRequest.BeginCollection(orderId))
        assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(beginOp))
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(beginOp))
        return finishBegunOrderCollection(session, orderId, expectedCashMinor)
    }

    private suspend fun executeBurstDelivery(
        directory: LocalRpcRemoteDirectoryClient,
        rawCreds: LocalGatewayCredentials,
        request: MutationRequest,
    ): MutationReply.Recorded = withTimeout(60_000L) {
        while (true) {
            val reply = try {
                directory.execute(rawCreds, request)
            } catch (failure: RpcFailure) {
                if (failure.kind == RpcFailureKind.Overloaded) {
                    delay(50)
                    continue
                }
                throw failure
            }
            when (reply) {
                is MutationReply.Recorded -> return@withTimeout reply
                is MutationReply.Deferred -> {
                    assertTrue(
                        reply.reason == DeferredReason.SERVICE_BUSY || reply.reason == DeferredReason.RESERVED_OPERATION_NOT_RECORDED,
                        "Unexpected concurrent burst deferral reason=${reply.reason}",
                    )
                    delay(50)
                }
                else -> fail("Unexpected concurrent burst reply: $reply")
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    private suspend fun startPhysicalPaymentRetrying(
        session: BranchUiSession,
        request: LocalRetailPhysicalRequest.Payment,
        lifetime: LocalRetailPhysicalLifetime,
    ): Pair<OperationId, LocalRetailPhysicalInstruction> =
        withTimeout(90_000L) {
            while (true) {
                val startOp = stagePhysical(session, request)
                when (val reply = session.retailPhysical.start(startOp, lifetime)) {
                    is LocalRetailPhysicalReply.Instruction -> return@withTimeout startOp to reply.value
                    is LocalRetailPhysicalReply.Unavailable -> {
                        while (true) {
                            when (val rec = session.retailPhysical.recover(startOp)) {
                                is LocalRetailPhysicalReply.Unavailable -> delay(150)
                                is LocalRetailPhysicalReply.Progress -> {
                                    if (rec.value.state == LocalRetailDurableState.DISPATCH_UNRESOLVED) {
                                        delay(200)
                                        break
                                    }
                                    error("Physical start $startOp entered non-absent state after Unavailable: ${rec.value}")
                                }
                                else -> error("Unexpected retailPhysical.recover reply for $startOp: $rec")
                            }
                        }
                    }
                    else -> error("Unexpected retailPhysical.start reply for $startOp: $reply")
                }
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }

    private suspend fun finishBegunOrderCollection(
        session: BranchUiSession,
        orderId: DomainId,
        expectedCashMinor: Long,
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
            val (startOp, instruction) = startPhysicalPaymentRetrying(session, LocalRetailPhysicalRequest.Payment(collectionId), lifetime)
            assertEquals(Money(Currency.EGP, expectedCashMinor), instruction.display.amount)
            val recOp = instruction.display.recordingOperationId
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                instruction.capture(
                    LocalRetailObservation.CashReceived(
                        LocalRetailEvidence(DomainId.random(), UtcInstant(Clock.System.now())),
                        Money(Currency.EGP, expectedCashMinor),
                        Money(Currency.EGP, 0),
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
        val finStaged = session.workflows.stage(
            LocalCommandIntent(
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
            ),
        )
        assertIs<LocalStageResult.Staged>(finStaged, "SALE_FINALIZE stage failed: $finStaged")
        return StagedSaleFinalize(orderId, collectionId, saleId, issueId, expOrderRev, expCollRev, expResRev, finOp)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun assertRuntimeStartsLocked(gateway: LocalEndpointBranchGateway) {
        val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "lan-d04-locked-check").apply { isDaemon = true } }
        val disp = exec.asCoroutineDispatcher()
        Dispatchers.setMain(disp)
        var rt: UkkeraRuntime? = null
        try {
            val runtime = UkkeraRuntime(
                AppDependencies(
                    branchGateway = gateway,
                    platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                ),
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
