package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.PriceComponentKind
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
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
 * `LAN-D03`, `LAN-D08`, and `LAN-R04` with fixtures `F-BASE` and `F-RETAIL` from
 * `qa/pos/designs/lan-master-client-v1/{cases,fixtures}.json` (under #223 / #59).
 * Frozen design files are untouched.
 *
 * Architecture:
 * - Three independent OS JVM processes per test (Master JVM + Child JVM `client1` + Child JVM `client2`,
 *   asserting distinct OS PIDs including fresh OS PIDs across real `Process.destroyForcibly()` client
 *   terminations and restarts in `LAN-D08` and `LAN-R04`).
 * - Three separate protected storage roots and independent native/software key owners.
 * - Real loopback OS TCP (`127.0.0.1`) beneath official P2pKit `RpcHost`/`RpcClient` Noise +
 *   authenticated-v2, with connection-scoped wire-level TCP outbound reply-drop control.
 * - Production services end-to-end: `DesktopDevicePairingTarget` (`prepareNew` + `openExisting`),
 *   `DesktopPairedDeviceClientCredentials` (`ENROLL` + `REOPEN`), `LocalEndpointBranchGateway`,
 *   `UkkeraRuntime`, `LocalWorkflowController`, and `AndroidSelfOwnedMasterService` over Room/SQLite.
 */
class FrozenLanD03D08R04ThreeProcessNativeSupportingTest {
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
        val cmd = mutableListOf(
            javaBin,
            "-Xmx768m",
            "-D${LanGenuinePaymentSupport.ENABLE_PROPERTY}=true",
            "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}",
            "-cp",
            testClasspath(),
            FrozenLanD03D08R04ClientProcess::class.java.name,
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
            val owner = ownerAccount(coordinates.firstActorId, setOf(coordinates.deviceId))
            val definition = installing.prepareOriginalDefinition(
                owner,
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

        suspend fun <T> withMasterUiSession(block: suspend (BranchUiSession) -> T): T {
            val gw = checkNotNull(runtime).branchGateway
            val session = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                gw.signIn(MASTER_LOGIN, MASTER_PASSWORD.toCharArray(), false),
            ).session
            return try {
                block(session)
            } finally {
                runCatching { session.logout() }
                runCatching { session.close() }
                runCatching { gw.retryCleanup() }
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
    ): ByteArray = withTimeout(360_000L) {
        while (true) {
            exchange.read(key)?.let { return@withTimeout it }
            procs.forEach { (name, proc) ->
                if (proc != null && !proc.isAlive) {
                    val logDir = activeLogRoot
                    val tails = if (logDir != null && Files.isDirectory(logDir)) {
                        Files.list(logDir).use { stream ->
                            stream.filter { it.fileName.toString().endsWith(".log") }
                                .sorted()
                                .map { f -> "--- ${f.fileName} ---\n${Files.readString(f).takeLast(12_000)}" }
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
                        .map { f -> "--- ${f.fileName} ---\n${Files.readString(f).takeLast(12_000)}" }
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
        val actorC = id()
        for ((tag, login, actorId) in listOf(
            Triple("client1", "cashier.a", actorA),
            Triple("client2", "cashier.b", actorB),
            Triple("client3", "cashier.c", actorC),
        )) {
            val req = DomainId.random()
            val def = master.cashierAccount(actorId, login, admittedDevices.toSet(), maxSessions = 2)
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

    private data class RetailFixtureIds(
        val eachUnit: DomainId,
        val wh: DomainId,
        val supplierId: DomainId,
        val skuA: DomainId,
        val skuB: DomainId,
        val drawerM: DomainId,
        val drawerA: DomainId,
        val drawerB: DomainId,
        val cashM: DomainId,
        val cashA: DomainId,
        val cashB: DomainId,
    )

    private suspend fun setupRetailFixture(master: MasterNode, c: ThreeProcessCluster, label: String): RetailFixtureIds {
        val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
        val eachUnit = id()
        val wh = id()
        val supplierId = id()
        val skuA = id()
        val skuB = id()
        val drawerM = id(); val drawerA = id(); val drawerB = id()
        val cashM = id(); val cashA = id(); val cashB = id()

        val signedActivity = retryOnBusyAuthority("approve activity") {
            val p = LocalPublishedCompanyActivityProfileV1(
                company, id(), id(), Revision(1), setOf(LocalSalesActivity.CLOTHING),
            ).toNativeCompanyActivityProposal()
            val prep = retryOnBusyAuthority("prepare activity") { master.publications.prepare(p) }
            val rev = retryOnBusyAuthority("review activity") { master.publications.review(prep.originalActionId) }
            master.publications.approve(rev, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
        }.readNativeCompanyActivityProfile()

        val signedSkuA = master.publishSignedSku(
            LocalPublishedSkuV1(
                company, id(), skuA, id(), Revision(1), Revision(0),
                LocalNamesV1("Synthetic Shirt A", "قميص أ"), "SKU-A", listOf("100000000001"), eachUnit, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), "COUNTER", 0, qty(eachUnit, 1), effectiveFrom = effectiveFrom,
                        unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0)),
            ),
        )
        val signedSkuB = master.publishSignedSku(
            LocalPublishedSkuV1(
                company, id(), skuB, id(), Revision(1), Revision(0),
                LocalNamesV1("Synthetic Jacket B", "جاكيت ب"), "SKU-B", listOf("100000000002"), eachUnit, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), "COUNTER", 0, qty(eachUnit, 1), effectiveFrom = effectiveFrom,
                        unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0)),
            ),
        )

        master.withOwnerClient<Unit> { ep, creds ->
            committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "$label.init")))
            committed(
                ep.execute(
                    creds,
                    LocalBranchActivityCodecV1.activateInitial(
                        op(),
                        LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)),
                    ),
                ),
            )
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSkuA)))))
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSkuB)))))
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true))))))
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, wh, true))))))
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Synthetic Supplier", "مورد"), true))))))

            for ((sku, quantity, value) in listOf(
                Triple(skuA, qty(eachUnit, 12), money(48_000)),
                Triple(skuB, qty(eachUnit, 10), money(60_000)),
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
                                "$label.opening",
                            ),
                        ),
                    ),
                )
            }

            for ((dId, dName, custodian) in listOf(
                Triple(drawerM, "Drawer M", c.actorM),
                Triple(drawerA, "Drawer A", c.actorA),
                Triple(drawerB, "Drawer B", c.actorB),
            )) {
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(dId, dName, Currency.EGP))))
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(custodian))))
            }
            committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashM, drawerM, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 8, 1)), id(), money(100_000), LocalCashEvidenceV1(id(), effectiveFrom)))))
        }

        return RetailFixtureIds(eachUnit, wh, supplierId, skuA, skuB, drawerM, drawerA, drawerB, cashM, cashA, cashB)
    }

    /**
     * Frozen `LAN-D03` (`F-RETAIL`):
     * - `A/C1` and `B/C2` simultaneously each sell `1 SKU-A` from initial `12` using separate originals
     *   and exact `11,400` cash each, while `M` local UI and both Client quantity projections remain active.
     * - Both valid sales commit exactly once: `SKU-A=10 / 40,000`, total issue `8,000`, `SKU-B=10 / 60,000`,
     *   two paid sales (`net=20,000`, `tax=2,800`, `gross=22,800`), `D-A=111,400`, `D-B=111,400`, `D-M=100,000`.
     * - `M`, `C1`, and `C2` converge automatically without manual Refresh; `OWN_ONLY` and cost privacy preserved;
     *   preserved across cold Master reopen.
     */
    @Test
    fun frozenLanD03ConcurrentIndependentCommitsBothSurvive(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-d03-",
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
            val c = startThreeProcessCluster("LAN-D03", "LAN-D03", root, exchange, master, appScope)
            procC1 = c.procC1
            procC2 = c.procC2
            val fx = setupRetailFixture(master, c, "lan.d03")

            exchange.putText(
                "fixtures.plan",
                Json.encodeToString(
                    FrozenLanD03D08R04Plan.serializer(),
                    FrozenLanD03D08R04Plan(
                        skuA = fx.skuA.value,
                        skuB = fx.skuB.value,
                        drawerA = fx.drawerA.value,
                        drawerB = fx.drawerB.value,
                        cashA = fx.cashA.value,
                        cashB = fx.cashB.value,
                        actorA = c.actorA.value,
                        actorB = c.actorB.value,
                    ),
                ),
            )
            rpcHost = c.startHost()

            // Start Master live UI projection on SKU-A (12 -> 10) while C1 and C2 simultaneously sell 1 SKU-A each!
            val masterConverged = CompletableDeferred<Unit>()
            val masterInitial = CompletableDeferred<Unit>()
            val masterWatcher = appScope.launch {
                master.withMasterUiSession { uiM ->
                    frozenObserveLiveSku(
                        role = "master",
                        session = uiM,
                        skuId = fx.skuA,
                        expectedInitial = "12",
                        expectedAfter = "10",
                        onInitial = { masterInitial.complete(Unit) },
                        onConverged = { masterConverged.complete(Unit) },
                    )
                }
            }
            withTimeout(60_000L) { masterInitial.await() }

            // Wait for BOTH C1 and C2 to open drawers, observe initial 12, and reserve their own 1 SKU-A
            // via BeginCollection before entering Payment (whose two-phase prepare->commit intentionally
            // pins SKU-A storageRevision against concurrent stock reservations).
            awaitKeyCheckingProcesses(exchange, "client1.d03-collection-begun", "client1" to c.procC1, "client2" to c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.d03-collection-begun", "client1" to c.procC1, "client2" to c.procC2)
            exchange.putText("d03.payment-go", "go")

            // Wait for BOTH C1 and C2 to capture cash and stage SALE_FINALIZE.
            awaitKeyCheckingProcesses(exchange, "client1.d03-staged", "client1" to c.procC1, "client2" to c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.d03-staged", "client1" to c.procC1, "client2" to c.procC2)

            // Release both clients simultaneously to execute SALE_FINALIZE concurrently over real TCP!
            exchange.putText("d03.finalize-go", "go")

            val out1 = Json.decodeFromString(
                FrozenLanD03SaleOutcome.serializer(),
                awaitKeyCheckingProcesses(exchange, "client1.d03-done", "client1" to c.procC1, "client2" to c.procC2).decodeToString(),
            )
            val out2 = Json.decodeFromString(
                FrozenLanD03SaleOutcome.serializer(),
                awaitKeyCheckingProcesses(exchange, "client2.d03-done", "client1" to c.procC1, "client2" to c.procC2).decodeToString(),
            )
            assertNotEquals(out1.saleId, out2.saleId, "Concurrent sales must produce two distinct sale IDs")
            assertNotEquals(out1.finalizeOpId, out2.finalizeOpId, "Concurrent sales must use distinct operation IDs")

            // Master live UI automatically converges 12 -> 10 without manual Refresh!
            withTimeout(60_000L) { masterConverged.await() }
            masterWatcher.join()

            exchange.putText("clients.release", "done")
            finishProcesses(root, "client1" to procC1, "client2" to procC2)
            rpcHost.close()
            rpcHost = null

            suspend fun assertD03Ledgers(stage: String) {
                master.withOwnerClient<Unit> { ep, creds ->
                    val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuA))).payload).rows.single()
                    val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuB))).payload).rows.single()
                    assertEquals(qty(fx.eachUnit, 10), qA.onHand, "$stage: SKU-A must be 10")
                    assertEquals(qty(fx.eachUnit, 0), qA.reserved, "$stage: SKU-A reserved must be 0")
                    assertEquals(qty(fx.eachUnit, 10), qB.onHand, "$stage: SKU-B must remain 10")

                    val costA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(fx.skuA))).payload).rows.single().carryingValue
                    val costB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(fx.skuB))).payload).rows.single().carryingValue
                    assertEquals(money(40_000), costA, "$stage: SKU-A carrying value must be 40,000 (total issue=8,000)")
                    assertEquals(8_000L, 48_000L - costA.minor, "$stage: total issued cost must be 8,000 minor")
                    assertEquals(money(60_000), costB, "$stage: SKU-B carrying value must remain 60,000")

                    val cashM = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(100_000), cashM.expectedCash, "$stage: D-M must stay 100,000")

                    var combinedNet = 0L
                    var combinedTax = 0L
                    var combinedGross = 0L
                    for (saleId in listOf(DomainId(out1.saleId), DomainId(out2.saleId))) {
                        val sale = assertIs<LocalCollectionReadResultV1.PaidSale>(
                            LocalCollectionReadCodec.decode(
                                assertIs<ReadReply.Data>(ep.read(creds, LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(saleId)))).payload,
                            ),
                        ).value
                        val saleNet = sale.components.filter { it.kind == PriceComponentKind.ITEM_NET.name }.sumOf { it.amount.minor }
                        val saleTax = sale.components.filter { it.kind == PriceComponentKind.ITEM_TAX.name }.sumOf { it.amount.minor }
                        assertEquals(10_000L, saleNet, "$stage: sale $saleId net must be 10,000")
                        assertEquals(1_400L, saleTax, "$stage: sale $saleId tax must be 1,400")
                        assertEquals(money(11_400), sale.payable, "$stage: sale $saleId gross must be 11,400")
                        combinedNet += saleNet
                        combinedTax += saleTax
                        combinedGross += sale.payable.minor
                    }
                    assertEquals(20_000L, combinedNet, "$stage: combined net must be 20,000")
                    assertEquals(2_800L, combinedTax, "$stage: combined tax must be 2,800")
                    assertEquals(22_800L, combinedGross, "$stage: combined gross must be 22,800")
                }
                for ((login, expectedActor, ids) in listOf(
                    Triple("cashier.a", c.actorA, Triple(DomainId(out1.orderId), DomainId(out1.saleId), DomainId(out2.orderId))),
                    Triple("cashier.b", c.actorB, Triple(DomainId(out2.orderId), DomainId(out2.saleId), DomainId(out1.orderId))),
                )) {
                    val (ownOrderId, ownSaleId, peerOrderId) = ids
                    master.withActorClient(login, CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                        val cash = assertIs<LocalCashReadResultV1.OwnCash>(
                            LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                        ).session!!
                        assertEquals(money(111_400), cash.expectedCash, "$stage: $login drawer must be 111,400")
                        val ownOrder = LocalOrderReadCodec.decode(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalOrderReadCodec.request(LocalOrderQueryV1.Order(ownOrderId)))).payload,
                        ).orders.single()
                        assertEquals(expectedActor, ownOrder.ownerId, "$stage: order $ownOrderId must retain owner $expectedActor")
                        assertEquals(ownSaleId, ownOrder.saleId, "$stage: order $ownOrderId must bind sale $ownSaleId")
                        // OWN_ONLY boundary: cashier cannot read the other cashier's order.
                        val peerRead = ep.read(creds, LocalOrderReadCodec.request(LocalOrderQueryV1.Order(peerOrderId)))
                        val peerVisible = peerRead is ReadReply.Data &&
                            LocalOrderReadCodec.decode(peerRead.payload).orders.isNotEmpty()
                        assertFalse(peerVisible, "$stage: $login must not read peer order $peerOrderId under OWN_ONLY")
                    }
                }
            }

            assertD03Ledgers("before-cold-reopen")
            master.reopenCold()
            assertD03Ledgers("after-cold-reopen")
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
     * Frozen `LAN-D08` (`F-RETAIL`):
     * - Real OS `Process.destroyForcibly()` (`SIGKILL` equivalent) of `C1` across all 3 exact durability cut points
     *   while `C2` remains continuously connected and performing permitted reads:
     *   1. After durable `stage(SALE_FINALIZE)` before `submit` -> restarted `C1` (new OS PID) starts locked
     *      (no auto-login, no silent auto-submit), explicitly authenticates `cashier.a`, confirms staged op is
     *      still pending and uncommitted at `M`, submits & commits once, acknowledges.
     *   2. After `M` commits `SALE_FINALIZE` with wire-level TCP reply drop before `C1` remembers result ->
     *      restarted `C1` (new OS PID) starts locked, explicitly authenticates `cashier.a`, recovers exact
     *      committed `APPLIED` result via original `operationId` (`NO_DUPLICATE`), acknowledges.
     *   3. After `C1` durably remembers `Recorded(APPLIED)` before `acknowledgeRecorded` -> restarted `C1`
     *      (new OS PID) starts locked, explicitly authenticates `cashier.c` FIRST on same device (while `C2`
     *      stays live on `cashier.b`) and verifies zero leakage of `cashier.a`'s unacknowledged result into
     *      `cashier.c`'s audience, then explicitly authenticates `cashier.a` and acknowledges the remembered result.
     * - Exact 3-sale ledgers (`SKU-A=9/36,000`, `SKU-B=9/54,000`, `D-A=145,600`, `D-B=D-M=100,000`) verified
     *   before and after cold Master reopen.
     */
    @Test
    fun frozenLanD08ClientTerminationPreservesStagedUnknownAndRememberedOriginal(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-d08-",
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
            val c = startThreeProcessCluster("LAN-D08", "LAN-D08", root, exchange, master, appScope)
            procC1 = c.procC1
            procC2 = c.procC2
            val fx = setupRetailFixture(master, c, "lan.d08")

            exchange.putText(
                "fixtures.plan",
                Json.encodeToString(
                    FrozenLanD03D08R04Plan.serializer(),
                    FrozenLanD03D08R04Plan(
                        skuA = fx.skuA.value,
                        skuB = fx.skuB.value,
                        drawerA = fx.drawerA.value,
                        drawerB = fx.drawerB.value,
                        cashA = fx.cashA.value,
                        cashB = fx.cashB.value,
                        actorA = c.actorA.value,
                        actorB = c.actorB.value,
                    ),
                ),
            )
            rpcHost = c.startHost()

            // === CUT 1: Kill C1 AFTER durable stage(SALE_FINALIZE) BEFORE submit ===
            val cut1Info = awaitKeyCheckingProcesses(exchange, "client1.d08-cut1-staged", "client1" to procC1, "client2" to procC2).decodeToString()
            assertTrue(cut1Info.isNotBlank())
            procC1.destroyForcibly()
            assertTrue(procC1.waitFor(30, TimeUnit.SECONDS), "C1 did not terminate after Cut 1 kill")
            procC1 = null

            // Verify C2 stays healthy while C1 is dead, and Master has ZERO committed sale (SKU-A=12, SKU-B=10)!
            exchange.putText("d08.c2-probe-1", "go")
            assertEquals("12", awaitKeyCheckingProcesses(exchange, "client2.d08-probe-1", "client2" to procC2).decodeToString())
            master.withOwnerClient<Unit> { ep, creds ->
                val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuA))).payload).rows.single()
                assertEquals(qty(fx.eachUnit, 12), qA.onHand, "Cut 1 staged op must NOT be committed on Master")
            }

            // Restart C1 (brand-new OS PID) on same client1 root: recover staged op, submit once, then run Cut 2!
            procC1 = launchClientProcess("LAN-D08", "client1", "reopen-d08-cut1", root, ".2")
            val c1Pid2 = awaitKeyCheckingProcesses(exchange, "client1.pid.2", "client1" to procC1, "client2" to procC2).decodeToString().toLong()
            assertNotEquals(c.c1Pid, c1Pid2, "Restarted C1 (Cut 1) must have a new OS PID")

            // === CUT 2: Arm wire-level TCP reply drop ONLY on restarted C1's connection (index 2: C1_1=0, C2=1, C1_2=2) ===
            awaitKeyCheckingProcesses(exchange, "client1.d08-cut2-arm-drop", "client1" to procC1, "client2" to procC2)
            val cut2Info = master.withOwnerClient { ep, creds ->
                try {
                    c.hostFaultGate.armDropOutboundForConnectionWhen(2) {
                        runBlocking {
                            val qReply = ep.read(creds, LocalStockCommands.quantities(fx.skuA))
                            qReply is ReadReply.Data &&
                                LocalStockQueries.decodeQuantities(qReply.payload).rows.single().onHand == qty(fx.eachUnit, 10)
                        }
                    }
                    exchange.putText("d08.cut2-drop-armed", "armed")
                    awaitKeyCheckingProcesses(exchange, "client1.d08-cut2-unknown", "client1" to procC1, "client2" to procC2).decodeToString()
                } finally {
                    c.hostFaultGate.disarm()
                }
            }
            assertTrue(cut2Info.isNotBlank())
            procC1.destroyForcibly()
            assertTrue(procC1.waitFor(30, TimeUnit.SECONDS), "C1 did not terminate after Cut 2 kill")
            procC1 = null

            // Verify Master committed sale 2 (SKU-A=10) and C2 stays healthy and reads 10!
            master.withOwnerClient<Unit> { ep, creds ->
                val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuA))).payload).rows.single()
                assertEquals(qty(fx.eachUnit, 10), qA.onHand, "Cut 2 committed sale 2 must decrement SKU-A to 10")
            }
            exchange.putText("d08.c2-probe-2", "go")
            assertEquals("10", awaitKeyCheckingProcesses(exchange, "client2.d08-probe-2", "client2" to procC2).decodeToString())

            // Restart C1 (3rd OS PID): recover unknown sale 2 (NO_DUPLICATE), then commit sale 3 & kill before ACK!
            procC1 = launchClientProcess("LAN-D08", "client1", "reopen-d08-cut2", root, ".3")
            val c1Pid3 = awaitKeyCheckingProcesses(exchange, "client1.pid.3", "client1" to procC1, "client2" to procC2).decodeToString().toLong()
            assertEquals(3, setOf(c.c1Pid, c1Pid2, c1Pid3).size, "Restarted C1 (Cut 2) must have a 3rd distinct OS PID")

            // === CUT 3: Kill C1 AFTER local durable result remembrance BEFORE acknowledgeRecorded ===
            val cut3Info = awaitKeyCheckingProcesses(exchange, "client1.d08-cut3-remembered", "client1" to procC1, "client2" to procC2).decodeToString()
            assertTrue(cut3Info.isNotBlank())
            procC1.destroyForcibly()
            assertTrue(procC1.waitFor(30, TimeUnit.SECONDS), "C1 did not terminate after Cut 3 kill")
            procC1 = null

            exchange.putText("d08.c2-probe-3", "go")
            assertEquals("9", awaitKeyCheckingProcesses(exchange, "client2.d08-probe-3", "client2" to procC2).decodeToString())

            // Restart C1 (4th OS PID): sign in cashier.c FIRST (verify zero actor-A leakage), then cashier.a to ACK!
            procC1 = launchClientProcess("LAN-D08", "client1", "reopen-d08-cut3", root, ".4")
            val c1Pid4 = awaitKeyCheckingProcesses(exchange, "client1.pid.4", "client1" to procC1, "client2" to procC2).decodeToString().toLong()
            assertEquals(4, setOf(c.c1Pid, c1Pid2, c1Pid3, c1Pid4).size, "Restarted C1 (Cut 3) must have a 4th distinct OS PID")

            assertEquals(
                "D08_CUT3_ACTOR_SWITCH_AND_ACK_VERIFIED",
                awaitKeyCheckingProcesses(exchange, "client1.d08-all-done", "client1" to procC1, "client2" to procC2).decodeToString(),
            )

            exchange.putText("clients.release", "done")
            finishProcesses(root, "client1" to procC1, "client2" to procC2)
            rpcHost.close()
            rpcHost = null

            suspend fun assertD08Ledgers(stage: String) {
                master.withOwnerClient<Unit> { ep, creds ->
                    val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuA))).payload).rows.single()
                    val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuB))).payload).rows.single()
                    assertEquals(qty(fx.eachUnit, 9), qA.onHand, "$stage: SKU-A must be 9 (12 - 1 - 1 - 1, zero duplicate)")
                    assertEquals(qty(fx.eachUnit, 0), qA.reserved, "$stage: SKU-A reserved must be 0")
                    assertEquals(qty(fx.eachUnit, 9), qB.onHand, "$stage: SKU-B must be 9 (10 - 1)")
                    val costA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(fx.skuA))).payload).rows.single().carryingValue
                    val costB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(fx.skuB))).payload).rows.single().carryingValue
                    assertEquals(money(36_000), costA, "$stage: SKU-A carrying value must be 36,000")
                    assertEquals(money(54_000), costB, "$stage: SKU-B carrying value must be 54,000")
                    val cashM = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(100_000), cashM.expectedCash, "$stage: D-M must stay 100,000")
                }
                master.withActorClient("cashier.a", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                    val cashA = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(145_600), cashA.expectedCash, "$stage: D-A must be 145,600 (100,000 + 22,800 + 11,400 + 11,400)")
                }
                master.withActorClient("cashier.b", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                    val cashB = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(100_000), cashB.expectedCash, "$stage: D-B must stay 100,000")
                }
            }

            assertD08Ledgers("before-cold-reopen")
            master.reopenCold()
            assertD08Ledgers("after-cold-reopen")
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
     * Frozen `LAN-R04`:
     * - `C1` applies a real persisted read-view page/cursor (`SKU-A=12`) and executes an `F-RETAIL` sale whose
     *   `SALE_FINALIZE` commits at `M` while the TCP reply drops (`Unresolved`), then `C1` is terminated via
     *   OS `Process.destroyForcibly()`.
     * - While `C1` is offline, `C2` sells `1 SKU-A` (`11 -> 10`, `D-B=111,400`) and `M` receives `+3` units of
     *   `SKU-A` (`10 -> 13`), with `C2` converging live to `13`.
     * - Verifies corrupt/missing retained client custody fails closed on disposable copies (no new-identity or
     *   empty-history fallback).
     * - Restarts `C1` as a fresh OS JVM process (distinct PID) on its preserved storage root: confirms exact
     *   retained pairing/device identity, locked/authentication-first startup (`SecurityRoot.BOOTSTRAP`, no
     *   auto-login), explicit re-authentication of `cashier.a`, recovery of unknown `SALE_FINALIZE` without
     *   replaying monetary work, and automatic convergence to post-cut `SKU-A=13` / `SKU-B=9`.
     */
    @Test
    fun frozenLanR04ClientRestartRequiresFreshAuthorityAndRetainsProgress(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-r04-",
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
            val c = startThreeProcessCluster("LAN-R04", "LAN-R04", root, exchange, master, appScope)
            procC1 = c.procC1
            procC2 = c.procC2
            val fx = setupRetailFixture(master, c, "lan.r04")

            exchange.putText(
                "fixtures.plan",
                Json.encodeToString(
                    FrozenLanD03D08R04Plan.serializer(),
                    FrozenLanD03D08R04Plan(
                        skuA = fx.skuA.value,
                        skuB = fx.skuB.value,
                        drawerA = fx.drawerA.value,
                        drawerB = fx.drawerB.value,
                        cashA = fx.cashA.value,
                        cashB = fx.cashB.value,
                        actorA = c.actorA.value,
                        actorB = c.actorB.value,
                    ),
                ),
            )
            rpcHost = c.startHost()

            // Arm wire-level reply drop ONLY on C1's connection (index 0) after Master commits F-RETAIL (SKU-A: 12 -> 11)!
            awaitKeyCheckingProcesses(exchange, "client1.r04-arm-drop", "client1" to procC1, "client2" to procC2)
            master.withOwnerClient<Unit> { ep, creds ->
                try {
                    c.hostFaultGate.armDropOutboundForConnectionWhen(0) {
                        runBlocking {
                            val qReply = ep.read(creds, LocalStockCommands.quantities(fx.skuA))
                            qReply is ReadReply.Data &&
                                LocalStockQueries.decodeQuantities(qReply.payload).rows.single().onHand == qty(fx.eachUnit, 11)
                        }
                    }
                    exchange.putText("r04.drop-armed", "armed")
                    awaitKeyCheckingProcesses(exchange, "client1.r04-unknown-ready-for-kill", "client1" to procC1, "client2" to procC2)
                } finally {
                    c.hostFaultGate.disarm()
                }
            }

            // Kill C1 with real OS destroyForcibly()!
            procC1.destroyForcibly()
            assertTrue(procC1.waitFor(30, TimeUnit.SECONDS), "C1 did not terminate after LAN-R04 kill")
            procC1 = null

            // While C1 is dead: C2 sells 1 SKU-A (11 -> 10) AND M receives +3 SKU-A (10 -> 13)!
            exchange.putText("r04.c2-sell-go", "go")
            awaitKeyCheckingProcesses(exchange, "client2.r04-c2-sold", "client2" to procC2)

            master.withOwnerClient<Unit> { ep, creds ->
                val currentItemRev = checkNotNull(
                    LocalStockQueries.decodeQuantities(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuA))).payload,
                    ).itemStorageRevision,
                )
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
                                        basis, LocalBasisKindV1.LOCAL_PURCHASE, fx.supplierId, effectiveFrom, null,
                                        listOf(LocalApprovedStockLineV1(alloc, fx.skuA, fx.wh, qty(fx.eachUnit, 3), money(12_000), false)),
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
                                id(), basis, Revision(0), listOf(LocalStockItemVersion(fx.skuA, currentItemRev)),
                                listOf(LocalGoodsReceiptLine(id(), alloc, id(), fx.skuA, fx.wh, qty(fx.eachUnit, 3), null, null, null, LocalReceiptDisposition.RELEASED, money(12_000))),
                                "lan.r04.receive",
                            ),
                        ),
                    ),
                )
            }
            // C2 converges live to 13!
            assertEquals("13", awaitKeyCheckingProcesses(exchange, "client2.r04-converged-13", "client2" to procC2).decodeToString())

            // Corrupt/missing retained client custody must fail closed (never fabricate new identity or empty history)!
            val corruptCopy = root.resolve("client1-corrupt-copy")
            root.resolve("client1").toFile().copyRecursively(corruptCopy.toFile(), overwrite = true)
            val ownerOnlyDir = PosixFilePermissions.fromString("rwx------")
            val ownerOnlyFile = PosixFilePermissions.fromString("rw-------")
            Files.walk(corruptCopy).use { paths ->
                paths.forEach { p ->
                    Files.setPosixFilePermissions(p, if (Files.isDirectory(p)) ownerOnlyDir else ownerOnlyFile)
                }
            }
            val pairingDir = corruptCopy.resolve("native-data/ukkera-device-pairing-target-v1")
            assertTrue(Files.isDirectory(pairingDir), "Expected persisted pairing directory in C1 storage root")
            Files.list(pairingDir).use { stream ->
                stream.filter { Files.isRegularFile(it) }.forEach { f ->
                    Files.write(f, byteArrayOf(0x00, 0x01, 0x02, 0x03))
                }
            }
            val corruptRaw = LanLinuxClientTargetPlatform(corruptCopy)
            val corruptOpenFailed = runCatching { DesktopDevicePairingTarget.openExisting(corruptRaw) }.isFailure
            assertTrue(corruptOpenFailed, "Corrupt retained client pairing custody must fail closed")

            val missingCopy = root.resolve("client1-missing-copy")
            Files.createDirectories(missingCopy, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            val missingRaw = LanLinuxClientTargetPlatform(missingCopy)
            val missingOpenFailed = runCatching { DesktopDevicePairingTarget.openExisting(missingRaw) }.isFailure
            assertTrue(missingOpenFailed, "Missing retained client pairing custody must fail closed")

            // Restart C1 (brand-new OS PID) on preserved genuine root/client1!
            procC1 = launchClientProcess("LAN-R04", "client1", "reopen-r04", root, ".2")
            val c1Pid2 = awaitKeyCheckingProcesses(exchange, "client1.pid.2", "client1" to procC1, "client2" to procC2).decodeToString().toLong()
            assertNotEquals(c.c1Pid, c1Pid2, "Restarted C1 (LAN-R04) must have a new OS PID")

            assertEquals(
                "R04_RESTART_LOCKED_RECOVERED_AND_CONVERGED_13_9",
                awaitKeyCheckingProcesses(exchange, "client1.r04-done", "client1" to procC1, "client2" to procC2).decodeToString(),
            )

            exchange.putText("clients.release", "done")
            finishProcesses(root, "client1" to procC1, "client2" to procC2)
            rpcHost.close()
            rpcHost = null

            suspend fun assertR04Ledgers(stage: String) {
                master.withOwnerClient<Unit> { ep, creds ->
                    val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuA))).payload).rows.single()
                    val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuB))).payload).rows.single()
                    assertEquals(qty(fx.eachUnit, 13), qA.onHand, "$stage: SKU-A must be 13 (12 - 1 - 1 + 3)")
                    assertEquals(qty(fx.eachUnit, 0), qA.reserved, "$stage: SKU-A reserved must be 0")
                    assertEquals(qty(fx.eachUnit, 9), qB.onHand, "$stage: SKU-B must be 9 (10 - 1)")
                    val costA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(fx.skuA))).payload).rows.single().carryingValue
                    val costB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(fx.skuB))).payload).rows.single().carryingValue
                    assertEquals(money(52_000), costA, "$stage: SKU-A carrying value must be 52,000")
                    assertEquals(money(54_000), costB, "$stage: SKU-B carrying value must be 54,000")
                    val cashM = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(100_000), cashM.expectedCash, "$stage: D-M must stay 100,000")
                }
                master.withActorClient("cashier.a", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                    val cashA = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(122_800), cashA.expectedCash, "$stage: D-A must be 122,800 (single F-RETAIL sale, no duplicate)")
                }
                master.withActorClient("cashier.b", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                    val cashB = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(111_400), cashB.expectedCash, "$stage: D-B must be 111,400")
                }
            }

            assertR04Ledgers("before-cold-reopen")
            master.reopenCold()
            assertR04Ledgers("after-cold-reopen")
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

        private val MASTER_ADMIN_ACTIONS = setOf(
            SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
            SecurityAction.DEVICE_ADMINISTRATION,
            SecurityAction.INVENTORY_ADJUST,
            SecurityAction.CATALOG_ACTIVATE,
            SecurityAction.WAREHOUSE_CONFIGURE,
            SecurityAction.SUPPLIER_ADMINISTRATION,
            SecurityAction.PURCHASING_APPROVE,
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
        )

        private val MASTER_ACTIONS = MASTER_ADMIN_ACTIONS + setOf(
            SecurityAction.OPERATION_RESULT_RECOVERY,
            SecurityAction.PURCHASING_READ,
            SecurityAction.RETURN_RECEIPT_LOOKUP,
        )

        private val CASHIER_ACTIONS = setOf(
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
    }
}

@Serializable
private data class FrozenLanD03D08R04Plan(
    val skuA: String,
    val skuB: String,
    val drawerA: String,
    val drawerB: String,
    val cashA: String,
    val cashB: String,
    val actorA: String,
    val actorB: String,
)

@Serializable
private data class FrozenLanD03SaleOutcome(
    val orderId: String,
    val saleId: String,
    val finalizeOpId: String,
)

internal object FrozenLanD03D08R04ClientProcess {
    private const val CASHIER_PASSWORD = "synthetic-cashier-pass-2026"

    private class ClientBundle(
        val rpc: LocalOriginalRpcClientOwner,
        val journals: DesktopPairedDeviceClientCredentials,
        val gateway: LocalEndpointBranchGateway,
    ) {
        suspend fun closeAll() {
            runCatching { rpc.close() }
            runCatching { journals.close() }
        }
    }

    @JvmStatic
    fun main(args: Array<String>): Unit = runBlocking {
        require(args.size == 4) { "Expected <caseId> <role> <mode> <rootDir>" }
        val caseId = args[0]
        val role = args[1]
        val mode = args[2]
        val root = Path.of(args[3])
        require(role == "client1" || role == "client2")
        val clientRoot = root.resolve(role)
        Files.createDirectories(
            clientRoot,
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        val exchange = LanFixtureExchange(root.resolve("exchange"), 360_000L)
        val pidKey = when {
            role == "client2" -> "client2.pid"
            mode == "enroll" -> "client1.pid.1"
            mode == "reopen-d08-cut1" || mode == "reopen-r04" -> "client1.pid.2"
            mode == "reopen-d08-cut2" -> "client1.pid.3"
            mode == "reopen-d08-cut3" -> "client1.pid.4"
            else -> error("Unknown mode: $mode")
        }
        exchange.putText(pidKey, ProcessHandle.current().pid().toString())

        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var initialTarget: DesktopClientTargetHandle? = null
        var bundle: ClientBundle? = null
        try {
            withTimeout(360_000L) {
                val masterSdk = LocalMasterSdkOriginal.decode(exchange.await("master.sdk"))
                val scopeParts = exchange.awaitText("master.scope").split("/")
                val scope = BranchScope(DomainId(scopeParts[0]), DomainId(scopeParts[1]), DomainId(scopeParts[2]))
                val rawPlatform = LanLinuxClientTargetPlatform(clientRoot)
                val platform = LanPaymentPhysicalNativeSupport.platform(rawPlatform, clientRoot)
                val lan = frozenActivePrivateLan()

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
                    assertEquals(
                        expectedDeviceId,
                        recovered.targetDeviceId,
                        "$role restarted process must retain exact original targetDeviceId",
                    )
                    targetDeviceId = recovered.targetDeviceId
                    target = DesktopClientTargetHandle(rawTarget).also { initialTarget = it }
                    journalAction = LocalPairedDeviceCredentialJournalAction.REOPEN
                }

                val tcpPort = exchange.awaitText("master.port").toInt()
                val plan = Json.decodeFromString(FrozenLanD03D08R04Plan.serializer(), exchange.awaitText("fixtures.plan"))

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
                val endpoint = RpcEndpoint(lan.localAddress, tcpPort)
                var attempt = 0
                var waitMs = 500L
                while (true) {
                    if (attempt > 0) heldRpc.recoverTransport()
                    try {
                        heldRpc.connect(endpoint)
                        break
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
                val directory = heldRpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
                val intents = checkNotNull(heldJournals.actorIntentSource(heldRpc))
                val connection = localPairedClientConnection(
                    directory,
                    directory.connectionId,
                    LocalClientDeviceIdentity(scope, targetDeviceId),
                    LocalBranchDisplayLabels(scope, "Synthetic $caseId Company", "Synthetic $caseId Branch"),
                    profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                    acquirePhysicalBinding = {
                        checkNotNull(heldJournals.remotePhysicalBinding(heldRpc, directory))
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
                bundle = ClientBundle(heldRpc, heldJournals, heldGateway)
                if (mode == "enroll" && role == "client1") {
                    exchange.putText("client1.connected", "connected")
                }

                val skuA = DomainId(plan.skuA)
                val skuB = DomainId(plan.skuB)
                val drawerA = DomainId(plan.drawerA)
                val drawerB = DomainId(plan.drawerB)
                val cashA = DomainId(plan.cashA)
                val cashB = DomainId(plan.cashB)

                when (caseId) {
                    "LAN-D03" -> {
                        val login = if (role == "client1") "cashier.a" else "cashier.b"
                        val drawer = if (role == "client1") drawerA else drawerB
                        val cash = if (role == "client1") cashA else cashB
                        val ui = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                            heldGateway.signIn(login, CASHIER_PASSWORD.toCharArray(), false),
                        ).session
                        frozenOpenCashDrawerViaUi(ui, drawer, cash)

                        // Verify cost-view denial before proceeding.
                        val costRead = ui.workflows.read(
                            LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA), inventory = LocalInventorySection.COSTS),
                        )
                        assertFalse(costRead is LocalReadResult.Available, "$role must NOT access cost views")

                        // Keep live quantity projection active across the simultaneous sale (12 -> 10)!
                        val liveInitial = CompletableDeferred<Unit>()
                        val liveConverged = CompletableDeferred<Unit>()
                        val liveJob = launch {
                            frozenObserveLiveSku(
                                role = role,
                                session = ui,
                                skuId = skuA,
                                expectedInitial = "12",
                                expectedAfter = "10",
                                onInitial = { liveInitial.complete(Unit) },
                                onConverged = { liveConverged.complete(Unit) },
                            )
                        }
                        withTimeout(60_000L) { liveInitial.await() }

                        // Prepare 1 SKU-A sale (11,400 cash) through staging SALE_FINALIZE, then wait on barrier!
                        val staged = stageRetailSaleFinalize(
                            ui,
                            listOf(skuA to "1"),
                            expectedCashMinor = 11_400L,
                            afterBeginCollection = {
                                exchange.putText("$role.d03-collection-begun", "begun")
                                exchange.await("d03.payment-go")
                            },
                        )
                        exchange.putText("$role.d03-staged", staged.finalizeOpId.value)
                        exchange.await("d03.finalize-go")

                        val finRec = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(staged.finalizeOpId))
                        assertEquals(LocalRecordedDecision.APPLIED, finRec.decision, "$role finalize rejected: ${finRec.message.english}")
                        assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(staged.finalizeOpId))

                        // Wait for live automatic convergence to 10 (zero manual Refresh)!
                        withTimeout(60_000L) { liveConverged.await() }
                        liveJob.join()

                        exchange.putText(
                            "$role.d03-done",
                            Json.encodeToString(
                                FrozenLanD03SaleOutcome.serializer(),
                                FrozenLanD03SaleOutcome(staged.orderId.value, staged.saleId.value, staged.finalizeOpId.value),
                            ),
                        )
                        exchange.await("clients.release")
                        assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
                    }

                    "LAN-D08" -> {
                        if (role == "client2") {
                            val ui2 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                heldGateway.signIn("cashier.b", CASHIER_PASSWORD.toCharArray(), false),
                            ).session
                            frozenOpenCashDrawerViaUi(ui2, drawerB, cashB)
                            for (probeIdx in 1..3) {
                                exchange.await("d08.c2-probe-$probeIdx")
                                val page = assertIs<LocalReadResult.Available>(
                                    ui2.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA))),
                                ).page
                                exchange.putText("client2.d08-probe-$probeIdx", checkNotNull(frozenOnHandFromStockPage(page)))
                            }
                            exchange.await("clients.release")
                            assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
                        } else {
                            when (mode) {
                                "enroll" -> {
                                    // Enroll cashier.c's own separate actor-intent journal on C1 during initial device setup so Cut 3 REOPEN can switch actors cleanly.
                                    val uiCEnroll = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                        heldGateway.signIn("cashier.c", CASHIER_PASSWORD.toCharArray(), false),
                                    ).session
                                    assertEquals(LocalSessionEndResult.REVOKED, uiCEnroll.logout())
                                    uiCEnroll.close()
                                    heldGateway.retryCleanup()

                                    val ui1 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                        heldGateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), false),
                                    ).session
                                    frozenOpenCashDrawerViaUi(ui1, drawerA, cashA)
                                    // Cut 1: Stage F-RETAIL (1 SKU-A + 1 SKU-B = 22,800) SALE_FINALIZE, do NOT submit, await OS kill!
                                    val staged1 = stageRetailSaleFinalize(ui1, listOf(skuA to "1", skuB to "1"), expectedCashMinor = 22_800L)
                                    exchange.putText("client1.d08-cut1-staged", staged1.finalizeOpId.value)
                                    delay(300_000L)
                                }

                                "reopen-d08-cut1" -> {
                                    assertRuntimeStartsLocked(heldGateway)
                                    heldGateway.retryCleanup()
                                    val ui1 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                        heldGateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), true),
                                    ).session
                                    val op1 = OperationId(exchange.awaitText("client1.d08-cut1-staged"))
                                    // Must survive in pending and NOT have been auto-submitted!
                                    val pending1 = assertIs<LocalPendingResult.Available>(ui1.workflows.pending())
                                    assertTrue(pending1.operations.any { it.operationId == op1 }, "Cut 1 staged op must survive OS kill in pending")
                                    val beforeSubmit = ui1.workflows.lookup(op1)
                                    assertFalse(beforeSubmit is LocalOperationResult.Recorded, "Cut 1 staged op must NOT auto-submit on restart")
                                    val rec1 = assertIs<LocalOperationResult.Recorded>(ui1.workflows.submit(op1))
                                    assertEquals(LocalRecordedDecision.APPLIED, rec1.decision, rec1.message.english)
                                    assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(op1))

                                    // Cut 2: Stage sale 2 (1 SKU-A = 11,400), arm wire-level reply drop on Master, submit -> Unresolved, await OS kill!
                                    val staged2 = stageRetailSaleFinalize(ui1, listOf(skuA to "1"), expectedCashMinor = 11_400L)
                                    exchange.putText("client1.d08-cut2-op", staged2.finalizeOpId.value)
                                    exchange.putText("client1.d08-cut2-arm-drop", "arm")
                                    exchange.await("d08.cut2-drop-armed")
                                    val res2 = ui1.workflows.submit(staged2.finalizeOpId)
                                    assertIs<LocalOperationResult.Unresolved>(res2, "Cut 2 dropped reply must leave operation Unresolved, got $res2")
                                    exchange.putText("client1.d08-cut2-unknown", staged2.finalizeOpId.value)
                                    delay(300_000L)
                                }

                                "reopen-d08-cut2" -> {
                                    assertRuntimeStartsLocked(heldGateway)
                                    heldGateway.retryCleanup()
                                    val ui1 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                        heldGateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), true),
                                    ).session
                                    val op2 = OperationId(exchange.awaitText("client1.d08-cut2-op"))
                                    val pending2 = assertIs<LocalPendingResult.Available>(ui1.workflows.pending())
                                    assertTrue(pending2.operations.any { it.operationId == op2 }, "Cut 2 unknown op must survive OS kill in pending")
                                    val rec2 = assertIs<LocalOperationResult.Recorded>(ui1.workflows.lookup(op2))
                                    assertEquals(LocalRecordedDecision.APPLIED, rec2.decision, rec2.message.english)
                                    assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(op2))

                                    // Cut 3: Stage & commit sale 3 (1 SKU-A = 11,400) so C1 remembers Recorded(APPLIED), do NOT ACK, await OS kill!
                                    val staged3 = stageRetailSaleFinalize(ui1, listOf(skuA to "1"), expectedCashMinor = 11_400L)
                                    val rec3 = assertIs<LocalOperationResult.Recorded>(ui1.workflows.submit(staged3.finalizeOpId))
                                    assertEquals(LocalRecordedDecision.APPLIED, rec3.decision, rec3.message.english)
                                    exchange.putText("client1.d08-cut3-remembered", staged3.finalizeOpId.value)
                                    delay(300_000L)
                                }

                                "reopen-d08-cut3" -> {
                                    assertRuntimeStartsLocked(heldGateway)
                                    heldGateway.retryCleanup()
                                    val op3 = OperationId(exchange.awaitText("client1.d08-cut3-remembered"))

                                    // Sign in DIFFERENT actor (cashier.c) FIRST on same device (leaving C2's cashier.b session live!): must NOT see actor-A's remembered op3!
                                    val signInC = heldGateway.signIn("cashier.c", CASHIER_PASSWORD.toCharArray(), false)
                                    val uiC = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                        signInC,
                                        "cashier.c sign-in on Cut 3 reopen failed: $signInC",
                                    ).session
                                    val pendingC = assertIs<LocalPendingResult.Available>(uiC.workflows.pending())
                                    assertTrue(
                                        pendingC.operations.none { it.operationId == op3 },
                                        "Actor-A remembered op3 must NEVER enter actor-C's pending audience",
                                    )
                                    assertFalse(
                                        uiC.workflows.lookup(op3) is LocalOperationResult.Recorded,
                                        "Actor-C must NOT recover actor-A's remembered op3",
                                    )
                                    assertEquals(LocalSessionEndResult.REVOKED, uiC.logout())
                                    uiC.close()

                                    // Now explicitly sign in actor-A: remembered op3 must still be preserved and acknowledge cleanly!
                                    val signInA = heldGateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), true)
                                    val uiA = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                        signInA,
                                        "cashier.a sign-in on Cut 3 reopen failed: $signInA",
                                    ).session
                                    val pendingA = assertIs<LocalPendingResult.Available>(uiA.workflows.pending())
                                    assertTrue(pendingA.operations.any { it.operationId == op3 }, "Cut 3 remembered unacknowledged op3 must survive OS kill and actor switch")
                                    assertIs<LocalAcknowledgementResult.Acknowledged>(uiA.workflows.acknowledgeRecorded(op3))
                                    val afterAck = assertIs<LocalPendingResult.Available>(uiA.workflows.pending())
                                    assertTrue(afterAck.operations.none { it.operationId == op3 }, "Acknowledged op3 must leave pending")

                                    exchange.putText("client1.d08-all-done", "D08_CUT3_ACTOR_SWITCH_AND_ACK_VERIFIED")
                                    exchange.await("clients.release")
                                    assertEquals(LocalSessionEndResult.REVOKED, uiA.logout())
                                }

                                else -> error("Unsupported LAN-D08 mode: $mode")
                            }
                        }
                    }

                    "LAN-R04" -> {
                        if (role == "client2") {
                            val ui2 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                heldGateway.signIn("cashier.b", CASHIER_PASSWORD.toCharArray(), false),
                            ).session
                            frozenOpenCashDrawerViaUi(ui2, drawerB, cashB)
                            exchange.await("r04.c2-sell-go")
                            // Sell 1 SKU-A (11 -> 10) while C1 is dead!
                            val staged = stageRetailSaleFinalize(ui2, listOf(skuA to "1"), expectedCashMinor = 11_400L)
                            val rec = assertIs<LocalOperationResult.Recorded>(ui2.workflows.submit(staged.finalizeOpId))
                            assertEquals(LocalRecordedDecision.APPLIED, rec.decision, rec.message.english)
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui2.workflows.acknowledgeRecorded(staged.finalizeOpId))
                            // Now observe SKU-A live (10 -> 13 after Master receiving +3)!
                            coroutineScope {
                                launch {
                                    frozenObserveLiveSku(
                                        role = "client2",
                                        session = ui2,
                                        skuId = skuA,
                                        expectedInitial = "10",
                                        expectedAfter = "13",
                                        onInitial = { exchange.putText("client2.r04-c2-sold", "sold") },
                                        onConverged = { },
                                    )
                                }.join()
                            }
                            exchange.putText("client2.r04-converged-13", "13")
                            exchange.await("clients.release")
                            assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
                        } else {
                            when (mode) {
                                "enroll" -> {
                                    val ui1 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                        heldGateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), false),
                                    ).session
                                    frozenOpenCashDrawerViaUi(ui1, drawerA, cashA)
                                    // Persist a genuine read-view page/cursor (SKU-A = 12) before kill!
                                    val initialPage = assertIs<LocalReadResult.Available>(
                                        ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA))),
                                    ).page
                                    assertEquals("12", frozenOnHandFromStockPage(initialPage))

                                    // Execute F-RETAIL (1 SKU-A + 1 SKU-B = 22,800) with dropped SALE_FINALIZE reply!
                                    val staged = stageRetailSaleFinalize(ui1, listOf(skuA to "1", skuB to "1"), expectedCashMinor = 22_800L)
                                    exchange.putText("client1.r04-op", staged.finalizeOpId.value)
                                    exchange.putText("client1.r04-arm-drop", "arm")
                                    exchange.await("r04.drop-armed")
                                    val res = ui1.workflows.submit(staged.finalizeOpId)
                                    assertIs<LocalOperationResult.Unresolved>(res, "LAN-R04 dropped reply must stay Unresolved, got $res")
                                    exchange.putText("client1.r04-unknown-ready-for-kill", staged.finalizeOpId.value)
                                    delay(300_000L)
                                }

                                "reopen-r04" -> {
                                    // Startup must be locked/authentication-first (stored tokens are NOT auto-login; protected routes quarantined)!
                                    assertRuntimeStartsLocked(heldGateway)
                                    heldGateway.retryCleanup()

                                    // Explicit re-authentication of cashier.a!
                                    val ui1 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                        heldGateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), true),
                                    ).session
                                    val opR04 = OperationId(exchange.awaitText("client1.r04-op"))
                                    val pending = assertIs<LocalPendingResult.Available>(ui1.workflows.pending())
                                    assertTrue(pending.operations.any { it.operationId == opR04 }, "LAN-R04 unknown op must survive OS kill/restart")
                                    val recovered = assertIs<LocalOperationResult.Recorded>(ui1.workflows.lookup(opR04))
                                    assertEquals(LocalRecordedDecision.APPLIED, recovered.decision, recovered.message.english)
                                    assertIs<LocalAcknowledgementResult.Acknowledged>(ui1.workflows.acknowledgeRecorded(opR04))

                                    // Live read must automatically converge to post-cut SKU-A=13 and SKU-B=9!
                                    val pageA = assertIs<LocalReadResult.Available>(
                                        ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA))),
                                    ).page
                                    assertEquals("13", frozenOnHandFromStockPage(pageA), "Restarted C1 must converge to post-cut SKU-A=13")
                                    val pageB = assertIs<LocalReadResult.Available>(
                                        ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuB))),
                                    ).page
                                    assertEquals("9", frozenOnHandFromStockPage(pageB), "Restarted C1 must converge to post-cut SKU-B=9")

                                    exchange.putText("client1.r04-done", "R04_RESTART_LOCKED_RECOVERED_AND_CONVERGED_13_9")
                                    exchange.await("clients.release")
                                    assertEquals(LocalSessionEndResult.REVOKED, ui1.logout())
                                }

                                else -> error("Unsupported LAN-R04 mode: $mode")
                            }
                        }
                    }

                    else -> error("Unsupported caseId: $caseId")
                }
            }
        } catch (failure: Throwable) {
            System.err.println("CLIENT_FATAL[$caseId/$role/$mode]: ${failure::class.qualifiedName}: ${failure.message}")
            failure.printStackTrace(System.err)
            System.err.flush()
            throw failure
        } finally {
            runCatching { bundle?.closeAll() }
            runCatching { initialTarget?.close() }
            appScope.cancel()
        }
    }

    private data class StagedSaleFinalize(
        val orderId: DomainId,
        val collectionId: DomainId,
        val saleId: DomainId,
        val finalizeOpId: OperationId,
    )

    private suspend fun stageRetailSaleFinalize(
        session: BranchUiSession,
        skuQuantities: List<Pair<DomainId, String>>,
        expectedCashMinor: Long,
        afterBeginCollection: (suspend () -> Unit)? = null,
    ): StagedSaleFinalize {
        suspend fun stagePhysical(request: LocalRetailPhysicalRequest): OperationId {
            val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(session.retailPhysical.prepare(request)).value
            return assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(prepared)).value.operationId
        }

        val ordersPage = assertIs<LocalReadResult.Available>(
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT)),
        ).page
        val createForm = ordersPage.forms.single { it.action == LocalAction.ORDER_CREATE }
        val catalogRevision = (
            createForm.fields.filterIsInstance<LocalFormField.Scalar>()
                .single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer
            ).value
        val lines = skuQuantities.map { (skuId, qtyText) ->
            val ref = ordersPage.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuId }.reference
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
                    LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(catalogRevision)),
                    LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.CLOTHING.name)),
                    LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                ),
                LocalField.LINES,
                lines,
            ),
        )
        assertIs<LocalStageResult.Staged>(createStaged, "ORDER_CREATE stage failed: $createStaged")
        val created = assertIs<LocalOperationResult.Recorded>(session.workflows.submit(createOp))
        assertEquals(LocalRecordedDecision.APPLIED, created.decision, created.message.english)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(createOp))

        val beginOp = stagePhysical(LocalRetailPhysicalRequest.BeginCollection(orderId))
        assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(beginOp))
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(beginOp))
        afterBeginCollection?.invoke()

        val orderDetail = assertIs<LocalReadResult.Available>(
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId))),
        ).page
        val collectionId = DomainId(
            orderDetail.records.single { it.reference.kind == LocalRecordKind.ORDER && it.reference.id == orderId }
                .values.single { it.label.english == "Collection ID" }.value.english,
        )

        val lifetime = LocalRetailPhysicalLifetime()
        try {
            val startOp = stagePhysical(LocalRetailPhysicalRequest.Payment(collectionId))
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(session.retailPhysical.start(startOp, lifetime)).value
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
            val applyOp = stagePhysical(LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL))
            val applyProg = assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(applyOp)).value
            assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, applyProg.state)
            assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(startOp))
            assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(applyOp))
        } finally {
            lifetime.deny()
        }

        val collectionPage = assertIs<LocalReadResult.Available>(
            session.workflows.read(
                LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.COLLECTION, collectionId)),
            ),
        ).page
        val finalizeForm = collectionPage.forms.single { it.action == LocalAction.SALE_FINALIZE }
        fun initialScalar(field: LocalField): LocalScalarValue =
            checkNotNull(
                finalizeForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue,
            )
        val saleId = (initialScalar(LocalField.SALE_ID) as LocalScalarValue.Identifier).value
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
        val finStaged = session.workflows.stage(finIntent)
        assertIs<LocalStageResult.Staged>(finStaged, "SALE_FINALIZE stage failed: $finStaged")
        return StagedSaleFinalize(orderId, collectionId, saleId, finOp)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun assertRuntimeStartsLocked(gateway: LocalEndpointBranchGateway) {
        val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "lan-locked-check").apply { isDaemon = true } }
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
            assertEquals(
                SecurityRoot.BOOTSTRAP,
                root,
                "Restarted UI must start locked in SecurityRoot.BOOTSTRAP (stored tokens are not automatic login)",
            )
            val activeSession = withContext(disp) { runtime.localSessionFor(runtime.navigator.token()) }
            assertNull(activeSession, "Restarted UI must not auto-authenticate a stored session")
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
