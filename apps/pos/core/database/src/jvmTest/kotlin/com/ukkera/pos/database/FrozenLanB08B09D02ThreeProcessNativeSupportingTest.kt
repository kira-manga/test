package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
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
 * `LAN-D02`, `LAN-B08`, and `LAN-B09` with fixture `F-BASE` from
 * `qa/pos/designs/lan-master-client-v1/{cases,fixtures}.json` (under #223 / #59).
 * Frozen design files are untouched.
 *
 * Architecture:
 * - Three independent OS JVM processes per test (Master JVM + Child JVM `client1` + Child JVM `client2`,
 *   asserting three distinct OS PIDs).
 * - Three separate protected storage roots and independent native/software key owners.
 * - Real loopback OS TCP (`127.0.0.1`) beneath official P2pKit `RpcHost`/`RpcClient` Noise +
 *   authenticated-v2.
 * - Production services end-to-end: `DesktopDevicePairingTarget`, `DesktopPairedDeviceClientCredentials`,
 *   `LocalEndpointBranchGateway`, `UkkeraRuntime`, `LocalWorkflowController`, and
 *   `AndroidSelfOwnedMasterService` over Room/SQLite.
 */
class FrozenLanB08B09D02ThreeProcessNativeSupportingTest {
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
            FrozenLanB08B09D02ClientProcess::class.java.name,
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
                        if (action == SecurityAction.ORDER_REASSIGN || action == SecurityAction.ORDER_READ) OwnerAccess.ANY_OWNER else OwnerAccess.OWN_ONLY,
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
            maxSessions: Int = 1,
            actions: Set<SecurityAction> = CASHIER_ACTIONS,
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

        suspend fun activatePolicy(policy: ActivatedLocalPolicy) {
            val originalClient = service.originalLocalClient()
            val policyAction = retryOnBusyAuthority("prepare policy") { originalClient.prepareEmployeePolicy(id(), policy) }
            val approval = retryOnBusyAuthority("approve policy") {
                originalClient.approveEmployeePolicy(policyAction, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("activate policy") { originalClient.activateEmployeePolicy(approval, policy) }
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
                owner.policy.grants + listOf(
                    PermissionGrant(
                        Permission(SecurityAction.BRANCH_ACTIVITY_ACTIVATE, PermissionVerb.ADMINISTER),
                        coordinates.scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                        OwnerAccess.OWN_ONLY,
                        coordinates.firstActorId,
                    ),
                ),
                owner.policy.sessionPolicy,
                owner.policy.throttlePolicy,
                owner.policy.approvalPolicy,
            )
            activatePolicy(nextPolicy)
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

        suspend fun publishSignedPricePolicy(policy: LocalPricePolicyEntryV1): LocalSignedPricePolicyEntryV1 {
            val proposal = CompanyBusinessPublicationProposal(
                policy.company, CompanyBusinessPublicationKind.PRICE_POLICY_V1,
                policy.publicationId, policy.entryId, LocalPricingCodec.canonicalPolicy(policy),
            )
            val prepared = retryOnBusyAuthority("prepare price policy") { publications.prepare(proposal) }
            val reviewed = retryOnBusyAuthority("review price policy") { publications.review(prepared.originalActionId) }
            val output = retryOnBusyAuthority("approve price policy") {
                publications.approve(reviewed, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            return output.readNativeCompanyPricePolicy()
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
        val admittedDevices: Set<DomainId>,
        val procC1: Process,
        val procC2: Process,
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
                                .map { f -> "--- ${f.fileName} ---\n${Files.readString(f).takeLast(2500)}" }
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
                        .map { f -> "--- ${f.fileName} ---\n${Files.readString(f).takeLast(3000)}" }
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
        actorAMaxSessions: Int = 1,
        actorBMaxSessions: Int = 1,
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

        val procC1 = launchClientProcess(caseId, "client1", root)
        val procC2 = launchClientProcess(caseId, "client2", root)

        val masterPid = ProcessHandle.current().pid()
        val c1Pid = awaitKeyCheckingProcesses(exchange, "client1.pid", "client1" to procC1, "client2" to procC2).decodeToString().toLong()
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
        for ((tag, login, actorId, maxSess) in listOf(
            listOf("client1", "cashier.a", actorA, actorAMaxSessions),
            listOf("client2", "cashier.b", actorB, actorBMaxSessions),
        )) {
            val req = DomainId.random()
            val def = master.cashierAccount(actorId as DomainId, login as String, admittedDevices.toSet(), maxSessions = maxSess as Int)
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

        val startHost: suspend () -> DesktopOriginalRpcHostOwner = {
            val lan = frozenActivePrivateLan()
            val startedHost = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                master.factory.owner,
                appScope,
                masterClient,
                lan,
                false,
            ) {
                ControllableLoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(master.profile))
            }
            startedHost.acquire()
            startedHost.start()
            val tcpPort = startedHost.endpoint().port
            assertTrue(tcpPort > 0)
            exchange.putText("master.port", tcpPort.toString())
            startedHost
        }

        return ThreeProcessCluster(masterPid, c1Pid, c2Pid, actorM, actorA, actorB, admittedDevices.toSet(), procC1, procC2, startHost)
    }

    private data class BaseFixtureIds(
        val eachUnit: DomainId,
        val wh: DomainId,
        val skuA: DomainId,
        val skuB: DomainId,
        val productA: DomainId,
        val productB: DomainId,
        val ruleA: DomainId,
        val ruleB: DomainId,
        val taxPolicyId: DomainId,
        val drawerM: DomainId,
        val drawerA: DomainId,
        val drawerB: DomainId,
        val cashM: DomainId,
        val cashA: DomainId,
        val cashB: DomainId,
    )

    private suspend fun setupBaseFixture(
        master: MasterNode,
        c: ThreeProcessCluster,
        label: String,
        skuAPriceRevision: Revision = Revision(1),
        skuARevision: Revision = Revision(0),
        skuACatalogRevision: Revision = Revision(1),
    ): BaseFixtureIds {
        val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
        val eachUnit = id()
        val wh = id()
        val skuA = id(); val skuB = id()
        val productA = id(); val productB = id()
        val ruleA = id(); val ruleB = id()
        val taxPolicyId = id()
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
                company, id(), skuA, productA, skuACatalogRevision, skuARevision,
                LocalNamesV1("Synthetic Shirt A", "قميص أ"), "SKU-A", listOf("100000000001"), eachUnit, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        ruleA, skuAPriceRevision, "COUNTER", 0, qty(eachUnit, 1), effectiveFrom = effectiveFrom,
                        unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(taxPolicyId, Revision(1), "VAT14", PercentageRate.parse("14")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0)),
            ),
        )
        val signedSkuB = master.publishSignedSku(
            LocalPublishedSkuV1(
                company, id(), skuB, productB, Revision(1), Revision(0),
                LocalNamesV1("Synthetic Jacket B", "جاكيت ب"), "SKU-B", listOf("100000000002"), eachUnit, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        ruleB, Revision(1), "COUNTER", 0, qty(eachUnit, 1), effectiveFrom = effectiveFrom,
                        unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(taxPolicyId, Revision(1), "VAT14", PercentageRate.parse("14")),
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

        return BaseFixtureIds(eachUnit, wh, skuA, skuB, productA, productB, ruleA, ruleB, taxPolicyId, drawerM, drawerA, drawerB, cashM, cashA, cashB)
    }

    /**
     * Frozen `LAN-D02` (`F-BASE`):
     * - Explicitly provisioned same-owner multi-session policy (`maxSessions = 2` for `cashier.a`);
     *   `cashier.a` genuinely authenticates independently on both `C1` and `C2` (`explicitDeviceMove = false`).
     * - Both barrier orders (`Replacement X commits first`, `Replacement Y commits first`) from the same
     *   `expectedRevision = 0`: exactly one replacement commits (`0 -> 1`), the other fails with
     *   `REVISION_CONFLICT` without clobbering or mixing bodies.
     * - Unrepresentable variant order (`variantId = skuA`) created on Master is protected against accidental
     *   replacement by the bounded retail editor (no `ORDER_REPLACE` form offered; direct replace returns `NOT_IMPLEMENTED`).
     * - Zero stock reservation/issue, zero cash/payment delta, zero paid sales, different-owner (`cashier.b`)
     *   access denied, and cold Master reopen preservation.
     */
    @Test
    fun frozenLanD02StaleEditLosesWithoutClobberingWinner(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-d02-",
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
            val c = startThreeProcessCluster(
                caseId = "LAN-D02",
                label = "LAN-D02",
                root = root,
                exchange = exchange,
                master = master,
                appScope = appScope,
                actorAMaxSessions = 2,
                actorBMaxSessions = 1,
            )
            procC1 = c.procC1
            procC2 = c.procC2
            val fx = setupBaseFixture(master, c, "lan.d02")

            // Create a variant-bearing unlocked order owned by cashier.a to verify editor preservation guard.
            val variantOrderId = id()
            master.withActorClient("cashier.a", CASHIER_PASSWORD, explicitDeviceMove = false) { ep, creds ->
                committed(
                    ep.execute(
                        creds,
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.CreateOrder(
                                variantOrderId,
                                LocalOrderSelectionV1(
                                    LocalSalesActivity.CLOTHING,
                                    LocalSalesChannel.COUNTER,
                                    Currency.EGP,
                                    Revision(1),
                                    listOf(LocalOrderLineV1(id(), id(), fx.skuA, qty(fx.eachUnit, 1), variantId = fx.skuA)),
                                ),
                            ),
                        ),
                    ),
                )
            }

            exchange.putText(
                "fixtures.plan",
                Json.encodeToString(
                    FrozenLanB08B09D02Plan.serializer(),
                    FrozenLanB08B09D02Plan(
                        skuA = fx.skuA.value,
                        skuB = fx.skuB.value,
                        drawerA = fx.drawerA.value,
                        drawerB = fx.drawerB.value,
                        cashA = fx.cashA.value,
                        cashB = fx.cashB.value,
                        actorA = c.actorA.value,
                        actorB = c.actorB.value,
                        extraOrderId = variantOrderId.value,
                    ),
                ),
            )
            rpcHost = c.startHost()

            // Round 1 (X commits first): C1 creates order1; both C1 and C2 stage replacements from rev 0; C1 commits first, C2 loses.
            val order1Id = DomainId(awaitKeyCheckingProcesses(exchange, "d02.r1.order-id", "client1" to procC1, "client2" to procC2).decodeToString())
            awaitKeyCheckingProcesses(exchange, "d02.r1.c1-staged", "client1" to procC1, "client2" to procC2)
            awaitKeyCheckingProcesses(exchange, "d02.r1.c2-staged", "client1" to procC1, "client2" to procC2)
            exchange.putText("d02.r1.c1-go", "go")
            assertEquals("APPLIED", awaitKeyCheckingProcesses(exchange, "d02.r1.c1-result", "client1" to procC1, "client2" to procC2).decodeToString())
            exchange.putText("d02.r1.c2-go", "go")
            assertEquals("REJECTED", awaitKeyCheckingProcesses(exchange, "d02.r1.c2-result", "client1" to procC1, "client2" to procC2).decodeToString())

            // Round 2 (Y commits first): C1 creates order2; both C1 and C2 stage replacements from rev 0; C2 commits first, C1 loses.
            val order2Id = DomainId(awaitKeyCheckingProcesses(exchange, "d02.r2.order-id", "client1" to procC1, "client2" to procC2).decodeToString())
            awaitKeyCheckingProcesses(exchange, "d02.r2.c1-staged", "client1" to procC1, "client2" to procC2)
            awaitKeyCheckingProcesses(exchange, "d02.r2.c2-staged", "client1" to procC1, "client2" to procC2)
            exchange.putText("d02.r2.c2-go", "go")
            assertEquals("APPLIED", awaitKeyCheckingProcesses(exchange, "d02.r2.c2-result", "client1" to procC1, "client2" to procC2).decodeToString())
            exchange.putText("d02.r2.c1-go", "go")
            assertEquals("REJECTED", awaitKeyCheckingProcesses(exchange, "d02.r2.c1-result", "client1" to procC1, "client2" to procC2).decodeToString())

            assertEquals("VARIANT_PROTECTED", awaitKeyCheckingProcesses(exchange, "d02.variant-checked", "client1" to procC1, "client2" to procC2).decodeToString())

            exchange.putText("clients.release", "done")
            finishProcesses(root, "client1" to procC1, "client2" to procC2)
            rpcHost.close()
            rpcHost = null

            suspend fun assertD02State(stage: String) {
                master.withOwnerClient<Unit> { ep, creds ->
                    val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuA))).payload).rows.single()
                    val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuB))).payload).rows.single()
                    assertEquals(qty(fx.eachUnit, 12), qA.onHand, "$stage: SKU-A onHand must remain 12")
                    assertEquals(qty(fx.eachUnit, 0), qA.reserved, "$stage: SKU-A reserved must remain 0")
                    assertEquals(qty(fx.eachUnit, 10), qB.onHand, "$stage: SKU-B onHand must remain 10")
                    assertEquals(qty(fx.eachUnit, 0), qB.reserved, "$stage: SKU-B reserved must remain 0")
                    assertEquals(money(48_000), LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(fx.skuA))).payload).rows.single().carryingValue)
                    assertEquals(money(60_000), LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(fx.skuB))).payload).rows.single().carryingValue)
                    val cashM = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(100_000), cashM.expectedCash)
                }
                master.withActorClient("cashier.a", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                    val o1 = LocalOrderReadCodec.decode(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalOrderReadCodec.request(LocalOrderQueryV1.Order(order1Id)))).payload,
                    ).orders.single()
                    assertEquals(Revision(1), o1.revision, "$stage: order1 must have exactly one revision transition")
                    assertEquals(1, o1.selection.lines.size, "$stage: order1 must equal complete body X (never mixed)")
                    assertEquals(fx.skuA, o1.selection.lines.single().itemId)
                    assertEquals(qty(fx.eachUnit, 2), o1.selection.lines.single().quantity)
                    assertEquals(money(22_800), o1.payable)
                    assertNull(o1.collectionId)
                    assertNull(o1.saleId)

                    val o2 = LocalOrderReadCodec.decode(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalOrderReadCodec.request(LocalOrderQueryV1.Order(order2Id)))).payload,
                    ).orders.single()
                    assertEquals(Revision(1), o2.revision, "$stage: order2 must have exactly one revision transition")
                    assertEquals(1, o2.selection.lines.size, "$stage: order2 must equal complete body Y (never mixed)")
                    assertEquals(fx.skuB, o2.selection.lines.single().itemId)
                    assertEquals(qty(fx.eachUnit, 1), o2.selection.lines.single().quantity)
                    assertEquals(money(11_400), o2.payable)
                    assertNull(o2.collectionId)
                    assertNull(o2.saleId)

                    // Direct Master-side stale replacement verifies exact REVISION_CONFLICT code.
                    val staleMaster = assertIs<MutationReply.Recorded>(
                        ep.execute(
                            creds,
                            LocalCollectionStockCodecV2.command(
                                op(),
                                LocalCollectionStockRequestV2.ReplaceUnlockedOrder(
                                    order1Id,
                                    Revision(0),
                                    LocalOrderSelectionV1(
                                        LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1),
                                        listOf(LocalOrderLineV1(id(), id(), fx.skuB, qty(fx.eachUnit, 1))),
                                    ),
                                ),
                            ),
                        ),
                    )
                    assertFalse(staleMaster.committed, "$stage: stale replace from rev 0 must be rejected")
                    assertEquals("sales.stock.rule_rejected", staleMaster.code)
                    assertEquals(
                        LocalSalesResultV1.Rejected(SalesRule.REVISION_CONFLICT),
                        LocalSalesResultCodec.decode(staleMaster.result),
                        "$stage: stale replace must return exact SalesRule.REVISION_CONFLICT",
                    )

                    val oVar = LocalOrderReadCodec.decode(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalOrderReadCodec.request(LocalOrderQueryV1.Order(variantOrderId)))).payload,
                    ).orders.single()
                    assertEquals(Revision(0), oVar.revision)
                    assertEquals(fx.skuA, oVar.selection.lines.single().variantId, "$stage: variant order must stay intact")

                    val cashA = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(100_000), cashA.expectedCash)
                }
                // Different-owner (cashier.b) access remains denied!
                master.withActorClient("cashier.b", CASHIER_PASSWORD, explicitDeviceMove = false) { ep, creds ->
                    for (targetOrder in listOf(order1Id, order2Id, variantOrderId)) {
                        val read = ep.read(creds, LocalOrderReadCodec.request(LocalOrderQueryV1.Order(targetOrder)))
                        val visible = read is ReadReply.Data && LocalOrderReadCodec.decode(read.payload).orders.isNotEmpty()
                        assertFalse(visible, "$stage: cashier.b must not read cashier.a order $targetOrder")
                    }
                    val deniedReplace = ep.execute(
                        creds,
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.ReplaceUnlockedOrder(
                                order1Id,
                                Revision(1),
                                LocalOrderSelectionV1(
                                    LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1),
                                    listOf(LocalOrderLineV1(id(), id(), fx.skuB, qty(fx.eachUnit, 1))),
                                ),
                            ),
                        ),
                    )
                    assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<MutationReply.Deferred>(deniedReplace).reason)
                }
            }

            assertD02State("before-cold-reopen")
            master.reopenCold()
            assertD02State("after-cold-reopen")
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
     * Frozen `LAN-B08` (`F-BASE`):
     * - `A` (`C1`) creates/parks a private unpaid order (`order1`) while `B` (`C2`) tries list, direct-ID,
     *   incoming-handoff, and live controller routes: `B` receives zero private orders.
     * - `A` explicitly offers handoff (`ORDER_OFFER_HANDOFF`); before acceptance `owner == A`; `B` accepts
     *   (`ORDER_ACCEPT_HANDOFF`) and tries a second acceptance of the same handoff (refused cleanly).
     * - Automatic live convergence (zero manual Refresh): `order1` disappears from `A`'s live `ORDERS`
     *   projection and appears in `B`'s live `ORDERS` projection; `A` loses ordinary private access.
     * - For `order2` created by `A`: unauthorized actors without `SecurityAction.ORDER_REASSIGN` are denied;
     *   invalid reassignment reason is refused; explicitly granted manager (`owner.one` on Master) reassigns
     *   `order2` to `B` with explicit reason (`shift.coverage.b08`), automatically invalidating `A`'s live
     *   projection and populating `B`'s live projection; cash custody stays untouched (`100,000` each) and
     *   both transitions survive cold Master reopen.
     */
    @Test
    fun frozenLanB08OwnershipChangesInvalidateAndPopulateOnlyCorrectAudiences(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-b08-",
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
            val c = startThreeProcessCluster("LAN-B08", "LAN-B08", root, exchange, master, appScope)
            procC1 = c.procC1
            procC2 = c.procC2
            val fx = setupBaseFixture(master, c, "lan.b08")

            exchange.putText(
                "fixtures.plan",
                Json.encodeToString(
                    FrozenLanB08B09D02Plan.serializer(),
                    FrozenLanB08B09D02Plan(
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

            // Wait for Phase 1 & 2 (handoff offer, pre-acceptance owner check, double accept, live convergence)
            val order1Id = DomainId(awaitKeyCheckingProcesses(exchange, "b08.order1-offered", "client1" to procC1, "client2" to procC2).decodeToString())
            // Confirm on Master before acceptance that owner is STILL A and handoff is pending to B.
            master.withOwnerClient<Unit> { ep, creds ->
                val review = LocalManagerOrderReviewCodec.decode(
                    assertIs<ReadReply.Data>(ep.read(creds, LocalManagerOrderReviewCodec.request(LocalManagerOrderReviewQueryV1(order1Id)))).payload,
                    LocalManagerOrderReviewQueryV1(order1Id),
                ).orders.single().order
                assertEquals(c.actorA, review.ownerId, "Before acceptance owner must remain actorA")
                assertNotNull(review.handoffId, "Offered handoffId must be present before acceptance")
                assertEquals(c.actorB, review.handoffRecipientId)
            }
            exchange.putText("b08.order1-accept-go", "go")

            assertEquals("HANDOFF_CONVERGED", awaitKeyCheckingProcesses(exchange, "b08.order1-converged-c1", "client1" to procC1, "client2" to procC2).decodeToString())
            assertEquals("HANDOFF_CONVERGED", awaitKeyCheckingProcesses(exchange, "b08.order1-converged-c2", "client1" to procC1, "client2" to procC2).decodeToString())

            // Phase 3: Manager reassignment on order2 created by A on C1!
            val order2Id = DomainId(awaitKeyCheckingProcesses(exchange, "b08.order2-ready", "client1" to procC1, "client2" to procC2).decodeToString())

            // Verify Master UI manager reassignment workflow:
            // 1. Blank/invalid reason is rejected (NotStaged).
            // 2. Valid explicit reason commits ORDER_REASSIGN (actorA -> actorB).
            master.withMasterUiSession { uiM ->
                val reassignRead = uiM.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, search = "reassign:${order2Id.value}"))
                val reassignPage = assertIs<LocalReadResult.Available>(
                    reassignRead,
                    "Master UI reassign read failed: $reassignRead",
                ).page
                val form = reassignPage.forms.single { it.action == LocalAction.ORDER_REASSIGN }
                fun initialScalar(field: LocalField): LocalScalarValue =
                    checkNotNull(form.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue)

                val badReasonStage = uiM.workflows.stage(
                    LocalCommandIntent(
                        OperationId.random(),
                        LocalAction.ORDER_REASSIGN,
                        form.version,
                        null,
                        listOf(
                            LocalScalarInput(LocalField.ORDER_ID, initialScalar(LocalField.ORDER_ID)),
                            LocalScalarInput(LocalField.EXPECTED_REVISION, initialScalar(LocalField.EXPECTED_REVISION)),
                            LocalScalarInput(LocalField.PREVIOUS_OWNER_ID, initialScalar(LocalField.PREVIOUS_OWNER_ID)),
                            LocalScalarInput(LocalField.RECIPIENT_ID, LocalScalarValue.Identifier(c.actorB)),
                            LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("invalid reason with spaces")),
                            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(UtcInstant(Clock.System.now()).canonicalString())),
                        ),
                    ),
                )
                assertIs<LocalStageResult.NotStaged>(badReasonStage, "Malformed reassignment reason must be rejected")

                val reassignOp = OperationId.random()
                val goodStage = uiM.workflows.stage(
                    LocalCommandIntent(
                        reassignOp,
                        LocalAction.ORDER_REASSIGN,
                        form.version,
                        null,
                        listOf(
                            LocalScalarInput(LocalField.ORDER_ID, initialScalar(LocalField.ORDER_ID)),
                            LocalScalarInput(LocalField.EXPECTED_REVISION, initialScalar(LocalField.EXPECTED_REVISION)),
                            LocalScalarInput(LocalField.PREVIOUS_OWNER_ID, initialScalar(LocalField.PREVIOUS_OWNER_ID)),
                            LocalScalarInput(LocalField.RECIPIENT_ID, LocalScalarValue.Identifier(c.actorB)),
                            LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("shift.coverage.b08")),
                            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(UtcInstant(Clock.System.now()).canonicalString())),
                        ),
                    ),
                )
                assertIs<LocalStageResult.Staged>(goodStage, "Valid manager reassignment must stage cleanly: $goodStage")
                val rec = assertIs<LocalOperationResult.Recorded>(uiM.workflows.submit(reassignOp))
                assertEquals(LocalRecordedDecision.APPLIED, rec.decision, rec.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(uiM.workflows.acknowledgeRecorded(reassignOp))
            }

            // Both C1 (drops order2) and C2 (gains order2) converge automatically without manual Refresh!
            assertEquals("REASSIGN_CONVERGED", awaitKeyCheckingProcesses(exchange, "b08.order2-converged-c1", "client1" to procC1, "client2" to procC2).decodeToString())
            assertEquals("REASSIGN_CONVERGED", awaitKeyCheckingProcesses(exchange, "b08.order2-converged-c2", "client1" to procC1, "client2" to procC2).decodeToString())

            exchange.putText("clients.release", "done")
            finishProcesses(root, "client1" to procC1, "client2" to procC2)
            rpcHost.close()
            rpcHost = null

            suspend fun assertB08State(stage: String) {
                master.withOwnerClient<Unit> { ep, creds ->
                    val r1 = LocalManagerOrderReviewCodec.decode(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalManagerOrderReviewCodec.request(LocalManagerOrderReviewQueryV1(order1Id)))).payload,
                        LocalManagerOrderReviewQueryV1(order1Id),
                    ).orders.single().order
                    assertEquals(c.actorB, r1.ownerId, "$stage: order1 must be owned by actorB")
                    assertNull(r1.handoffId)
                    assertEquals(money(11_400), r1.payable, "$stage: order1 quote must remain unchanged")

                    val r2 = LocalManagerOrderReviewCodec.decode(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalManagerOrderReviewCodec.request(LocalManagerOrderReviewQueryV1(order2Id)))).payload,
                        LocalManagerOrderReviewQueryV1(order2Id),
                    ).orders.single().order
                    assertEquals(c.actorB, r2.ownerId, "$stage: order2 must be owned by actorB")
                    assertEquals(Revision(1), r2.revision, "$stage: order2 must have 1 revision transition")
                    assertEquals(money(11_400), r2.payable, "$stage: order2 quote must remain unchanged")

                    val cashM = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(100_000), cashM.expectedCash)
                }
                master.withActorClient("cashier.a", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                    // Actor A has no ordinary private access to order1 or order2, and cannot call ReassignOrder.
                    for (oid in listOf(order1Id, order2Id)) {
                        val read = ep.read(creds, LocalOrderReadCodec.request(LocalOrderQueryV1.Order(oid)))
                        val visible = read is ReadReply.Data && LocalOrderReadCodec.decode(read.payload).orders.isNotEmpty()
                        assertFalse(visible, "$stage: former owner A must have zero ordinary private access to $oid")
                    }
                    val deniedReassign = ep.execute(
                        creds,
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.ReassignOrder(
                                order2Id, Revision(1), c.actorB, c.actorA, "unauthorized.takeback",
                                LocalCashEvidenceV1(id(), effectiveFrom),
                            ),
                        ),
                    )
                    assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<MutationReply.Deferred>(deniedReassign).reason)
                    val cashA = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(100_000), cashA.expectedCash, "$stage: A cash custody must never move")
                }
                master.withActorClient("cashier.b", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                    val owned = LocalOrderReadCodec.decode(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalOrderReadCodec.request(LocalOrderQueryV1.OwnOrders()))).payload,
                    ).orders.map { it.orderId }.toSet()
                    assertEquals(setOf(order1Id, order2Id), owned, "$stage: B must own both order1 and order2")
                    val cashB = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(100_000), cashB.expectedCash, "$stage: B cash custody must never move")
                }
            }

            assertB08State("before-cold-reopen")
            master.reopenCold()
            assertB08State("after-cold-reopen")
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
     * Frozen `LAN-B09` (`F-BASE`):
     * - Genuine signed company SKU-A at price revision 5 (`100 EGP`) + genuine signed `PRICE_POLICY_V1` +
     *   branch override `120 EGP` bound to rev 5 (`13,680` with 14% VAT), plus unrelated SKU-B branch override
     *   `90 EGP` bound to rev 1 (`10,260` with 14% VAT).
     * - Before activating rev 6: `C1` creates unlocked `draftOrderA` (`13,680`) and finalizes paid `paidOrderA`
     *   (`13,680` cash into `D-A=113,680`). Both `C1` and `C2` keep live `CHECKOUT` SKU projections open.
     * - Activate genuine signed company SKU-A revision 6 (`150 EGP`, `17,100` with 14% VAT) locally at `M`
     *   with zero central services:
     *   - Effective SKU-A price becomes `150 EGP` (`SUPERSEDED_COMPANY_REVISION`).
     *   - Delayed/replayed rev-5 `ChangeBranchPrice(120)` is refused (`committed=false`); effective stays `150 EGP`.
     *   - Unrelated SKU-B branch override (`90 EGP`) remains `APPLIED`.
     *   - Paid `paidOrderA` stays `13,680`; Variant 1 untouched `draftOrderA` preserves `13,680`; Variant 2
     *     explicit `ORDER_REPLACE` on `draftOrderA` pinned to rev 6 reprices cleanly to `17,100`.
     *   - Both `C1` and `C2` converge automatically to SKU-A revision 6 (zero manual Refresh) and quote `17,100`.
     *   - Explicit policy revoke on `cashier.b` (`CATALOG_READ` + `ORDER_READ` removed at Master) takes immediate
     *     effect on `C2` (prior session immediately fails with `SESSION_ENDED` / `DENIED`, freshly signed-in
     *     revoked-policy session fails closed with `DENIED` / `UNAVAILABLE` on `CHECKOUT` and `ORDERS`, and
     *     Master enforces exact `ReadFailure.AUTHORIZATION_DENIED` before and after cold reopen).
     *   - Preserved across cold Master reopen.
     */
    @Test
    fun frozenLanB09ActivatedConfigurationAndPresentationConvergeAtomically(): Unit = runBlocking {
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-lan-b09-",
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
            val c = startThreeProcessCluster("LAN-B09", "LAN-B09", root, exchange, master, appScope)
            procC1 = c.procC1
            procC2 = c.procC2
            val fx = setupBaseFixture(
                master, c, "lan.b09",
                skuAPriceRevision = Revision(5),
                skuARevision = Revision(0),
                skuACatalogRevision = Revision(5),
            )
            val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)

            // Publish & activate genuine signed PRICE_POLICY_V1 for SKU-A (rev 5 -> branch 120) and SKU-B (rev 1 -> branch 90).
            val policyEntryA = id(); val policyPubA = id()
            val signedPolicyA = master.publishSignedPricePolicy(
                LocalPricePolicyEntryV1(
                    company, policyEntryA, policyPubA, Revision(1), fx.skuA, fx.ruleA,
                    branchOverridesEnabled = true, authorizationReferenceQuantity = qty(fx.eachUnit, 1),
                    effectiveFrom = effectiveFrom, effectiveUntil = null,
                ),
            )
            val policyEntryB = id(); val policyPubB = id()
            val signedPolicyB = master.publishSignedPricePolicy(
                LocalPricePolicyEntryV1(
                    company, policyEntryB, policyPubB, Revision(1), fx.skuB, fx.ruleB,
                    branchOverridesEnabled = true, authorizationReferenceQuantity = qty(fx.eachUnit, 1),
                    effectiveFrom = effectiveFrom, effectiveUntil = null,
                ),
            )
            master.withOwnerClient<Unit> { ep, creds ->
                committed(ep.execute(creds, MutationRequest(op(), LocalPricingProfile.COMMAND, LocalPricingCodec.encode(LocalPricingRequestV1.ReceivePolicy(signedPolicyA)))))
                committed(ep.execute(creds, MutationRequest(op(), LocalPricingProfile.COMMAND, LocalPricingCodec.encode(LocalPricingRequestV1.ActivatePolicy(policyPubA, null)))))
                committed(
                    ep.execute(
                        creds,
                        MutationRequest(
                            op(),
                            LocalPricingProfile.COMMAND,
                            LocalPricingCodec.encode(
                                LocalPricingRequestV1.ChangeBranchPrice(
                                    fx.skuA, fx.ruleA, Revision(5), Revision(1), null,
                                    UnitPrice.parse(Currency.EGP, "120"), null, "lan.b09.branch.120",
                                ),
                            ),
                        ),
                    ),
                )

                committed(ep.execute(creds, MutationRequest(op(), LocalPricingProfile.COMMAND, LocalPricingCodec.encode(LocalPricingRequestV1.ReceivePolicy(signedPolicyB)))))
                committed(ep.execute(creds, MutationRequest(op(), LocalPricingProfile.COMMAND, LocalPricingCodec.encode(LocalPricingRequestV1.ActivatePolicy(policyPubB, null)))))
                committed(
                    ep.execute(
                        creds,
                        MutationRequest(
                            op(),
                            LocalPricingProfile.COMMAND,
                            LocalPricingCodec.encode(
                                LocalPricingRequestV1.ChangeBranchPrice(
                                    fx.skuB, fx.ruleB, Revision(1), Revision(1), null,
                                    UnitPrice.parse(Currency.EGP, "90"), null, "lan.b09.unrelated.90",
                                ),
                            ),
                        ),
                    ),
                )

                val previewA = LocalPricingCodec.decodePage(
                    assertIs<ReadReply.Data>(ep.read(creds, ReadRequest(LocalPricingProfile.QUERY, LocalPricingCodec.query(LocalPricingQueryV1.Preview(fx.skuA, "COUNTER", qty(fx.eachUnit, 1)))))).payload,
                ).preview!!
                assertEquals(UnitPrice.parse(Currency.EGP, "120"), previewA.effectiveUnitPrice)
                assertEquals("APPLIED", previewA.selected?.branch?.disposition)
            }

            exchange.putText(
                "fixtures.plan",
                Json.encodeToString(
                    FrozenLanB08B09D02Plan.serializer(),
                    FrozenLanB08B09D02Plan(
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

            // Wait for C1 to create unlocked draftOrderA (13,680) + finalize paidOrderA (13,680), and BOTH C1 & C2 to watch SKU-A rev 5 live!
            val preOrders = Json.decodeFromString(
                FrozenLanB09PreOrders.serializer(),
                awaitKeyCheckingProcesses(exchange, "b09.c1-pre-ready", "client1" to procC1, "client2" to procC2).decodeToString(),
            )
            awaitKeyCheckingProcesses(exchange, "b09.c2-watching-rev5", "client1" to procC1, "client2" to procC2)

            // Activate genuine signed company SKU-A rev 6 (150 EGP) locally on Master without central services!
            val signedSkuARev6 = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), fx.skuA, fx.productA, Revision(6), Revision(1),
                    LocalNamesV1("Synthetic Shirt A", "قميص أ"), "SKU-A", listOf("100000000001"), fx.eachUnit, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            fx.ruleA, Revision(6), "COUNTER", 0, qty(fx.eachUnit, 1), effectiveFrom = effectiveFrom,
                            unitPrice = UnitPrice.parse(Currency.EGP, "150"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(fx.taxPolicyId, Revision(1), "VAT14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(fx.eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0)),
                ),
            )
            master.withOwnerClient<Unit> { ep, creds ->
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSkuARev6)))))

                // Effective price of SKU-A must now be 150 EGP and rev-5 branch override SUPERSEDED_COMPANY_REVISION.
                val previewA6 = LocalPricingCodec.decodePage(
                    assertIs<ReadReply.Data>(ep.read(creds, ReadRequest(LocalPricingProfile.QUERY, LocalPricingCodec.query(LocalPricingQueryV1.Preview(fx.skuA, "COUNTER", qty(fx.eachUnit, 1)))))).payload,
                ).preview!!
                assertEquals(UnitPrice.parse(Currency.EGP, "150"), previewA6.effectiveUnitPrice)
                assertEquals("SUPERSEDED_COMPANY_REVISION", previewA6.selected?.branch?.disposition)

                // Delayed/replayed old rev-5 branch override update cannot restore 120!
                val staleOverride = assertIs<MutationReply.Recorded>(
                    ep.execute(
                        creds,
                        MutationRequest(
                            op(),
                            LocalPricingProfile.COMMAND,
                            LocalPricingCodec.encode(
                                LocalPricingRequestV1.ChangeBranchPrice(
                                    fx.skuA, fx.ruleA, Revision(5), Revision(1), Revision(1),
                                    UnitPrice.parse(Currency.EGP, "120"), null, "lan.b09.delayed.rev5",
                                ),
                            ),
                        ),
                    ),
                )
                assertFalse(staleOverride.committed, "Delayed rev-5 branch override must be refused after rev-6 activation")
                assertEquals("catalog.stale_price_context", staleOverride.code)

                // Unrelated SKU-B branch override (90 EGP) remains intact!
                val previewB = LocalPricingCodec.decodePage(
                    assertIs<ReadReply.Data>(ep.read(creds, ReadRequest(LocalPricingProfile.QUERY, LocalPricingCodec.query(LocalPricingQueryV1.Preview(fx.skuB, "COUNTER", qty(fx.eachUnit, 1)))))).payload,
                ).preview!!
                assertEquals(UnitPrice.parse(Currency.EGP, "90"), previewB.effectiveUnitPrice)
                assertEquals("APPLIED", previewB.selected?.branch?.disposition)
            }

            // Wait for BOTH C1 and C2 to converge live to SKU-A rev 6, verify Variant 1 (preserved draft 13,680) + Variant 2 (explicit reprice 17,100) + paid order 13,680!
            assertEquals("B09_C1_CONVERGED_AND_REPRICED", awaitKeyCheckingProcesses(exchange, "b09.c1-post-rev6", "client1" to procC1, "client2" to procC2).decodeToString())
            val c2OrderId = DomainId(awaitKeyCheckingProcesses(exchange, "b09.c2-post-rev6-order", "client1" to procC1, "client2" to procC2).decodeToString())

            // Apply explicit policy revoke on cashier.b (removing CATALOG_READ and ORDER_READ) at protected activation boundary!
            val revokedActions = CASHIER_ACTIONS - setOf(SecurityAction.CATALOG_READ, SecurityAction.ORDER_READ)
            val revokedPolicyB = ActivatedLocalPolicy(
                master.coordinates.scope,
                c.actorB,
                Revision(1),
                revokedActions.map { action ->
                    PermissionGrant(
                        Permission(action, PermissionVerb.PERFORM),
                        master.coordinates.scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                        OwnerAccess.OWN_ONLY,
                        c.actorB,
                    )
                },
                LocalSessionPolicy(1),
                ThrottlePolicy(),
                approvalPolicy = null,
            )
            master.activatePolicy(revokedPolicyB)
            exchange.putText("b09.c2-policy-revoked", "revoked")
            assertEquals("B09_C2_REVOKED_DENIED", awaitKeyCheckingProcesses(exchange, "b09.c2-revoked-verified", "client1" to procC1, "client2" to procC2).decodeToString())

            exchange.putText("clients.release", "done")
            finishProcesses(root, "client1" to procC1, "client2" to procC2)
            rpcHost.close()
            rpcHost = null

            val draftOrderId = DomainId(preOrders.draftOrderId)
            val paidOrderId = DomainId(preOrders.paidOrderId)
            val paidSaleId = DomainId(preOrders.paidSaleId)

            suspend fun assertB09State(stage: String) {
                master.withOwnerClient<Unit> { ep, creds ->
                    val previewA = LocalPricingCodec.decodePage(
                        assertIs<ReadReply.Data>(ep.read(creds, ReadRequest(LocalPricingProfile.QUERY, LocalPricingCodec.query(LocalPricingQueryV1.Preview(fx.skuA, "COUNTER", qty(fx.eachUnit, 1)))))).payload,
                    ).preview!!
                    assertEquals(UnitPrice.parse(Currency.EGP, "150"), previewA.effectiveUnitPrice, "$stage: SKU-A must stay 150 EGP")
                    assertEquals("SUPERSEDED_COMPANY_REVISION", previewA.selected?.branch?.disposition)

                    val previewB = LocalPricingCodec.decodePage(
                        assertIs<ReadReply.Data>(ep.read(creds, ReadRequest(LocalPricingProfile.QUERY, LocalPricingCodec.query(LocalPricingQueryV1.Preview(fx.skuB, "COUNTER", qty(fx.eachUnit, 1)))))).payload,
                    ).preview!!
                    assertEquals(UnitPrice.parse(Currency.EGP, "90"), previewB.effectiveUnitPrice, "$stage: SKU-B branch override must stay 90 EGP")
                    assertEquals("APPLIED", previewB.selected?.branch?.disposition)

                    val paidSale = assertIs<LocalCollectionReadResultV1.PaidSale>(
                        LocalCollectionReadCodec.decode(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(paidSaleId)))).payload,
                        ),
                    ).value
                    assertEquals(money(13_680), paidSale.payable, "$stage: locked/paid sale must preserve 13,680")

                    val draftReview = LocalManagerOrderReviewCodec.decode(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalManagerOrderReviewCodec.request(LocalManagerOrderReviewQueryV1(draftOrderId)))).payload,
                        LocalManagerOrderReviewQueryV1(draftOrderId),
                    ).orders.single().order
                    assertEquals(money(17_100), draftReview.payable, "$stage: explicitly repriced draft must be 17,100")

                    val c2Review = LocalManagerOrderReviewCodec.decode(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalManagerOrderReviewCodec.request(LocalManagerOrderReviewQueryV1(c2OrderId)))).payload,
                        LocalManagerOrderReviewQueryV1(c2OrderId),
                    ).orders.single().order
                    assertEquals(money(17_100), c2Review.payable, "$stage: C2 rev-6 order must be 17,100")
                }
                master.withActorClient("cashier.a", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                    val paidOrder = LocalOrderReadCodec.decode(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalOrderReadCodec.request(LocalOrderQueryV1.Order(paidOrderId)))).payload,
                    ).orders.single()
                    assertEquals(money(13_680), paidOrder.payable)
                    val cashA = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                    ).session!!
                    assertEquals(money(113_680), cashA.expectedCash)
                }
                master.withActorClient("cashier.b", CASHIER_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                    val deniedCatalog = assertIs<ReadReply.Unavailable>(
                        ep.read(creds, ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, id = fx.skuA)))),
                        "$stage: revoked cashier.b must remain denied CATALOG_READ",
                    )
                    assertEquals(ReadFailure.AUTHORIZATION_DENIED, deniedCatalog.reason)
                    val deniedOrders = assertIs<ReadReply.Unavailable>(
                        ep.read(creds, LocalOrderReadCodec.request(LocalOrderQueryV1.OwnOrders())),
                        "$stage: revoked cashier.b must remain denied ORDER_READ",
                    )
                    assertEquals(ReadFailure.AUTHORIZATION_DENIED, deniedOrders.reason)
                }
            }

            assertB09State("before-cold-reopen")
            master.reopenCold()
            assertB09State("after-cold-reopen")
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
            SecurityAction.ORDER_HANDOFF,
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
            SecurityAction.ORDER_REASSIGN,
            SecurityAction.BRANCH_PRICE_EDIT,
        )

        private val CASHIER_ACTIONS = setOf(
            SecurityAction.ORDER_CREATE,
            SecurityAction.ORDER_EDIT,
            SecurityAction.ORDER_READ,
            SecurityAction.ORDER_HANDOFF,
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
private data class FrozenLanB08B09D02Plan(
    val skuA: String,
    val skuB: String,
    val drawerA: String,
    val drawerB: String,
    val cashA: String,
    val cashB: String,
    val actorA: String,
    val actorB: String,
    val extraOrderId: String? = null,
)

@Serializable
private data class FrozenLanB09PreOrders(
    val draftOrderId: String,
    val paidOrderId: String,
    val paidSaleId: String,
)

internal object FrozenLanB08B09D02ClientProcess {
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
        val exchange = LanFixtureExchange(root.resolve("exchange"), 360_000L)
        exchange.putText("$role.pid", ProcessHandle.current().pid().toString())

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
                val plan = Json.decodeFromString(FrozenLanB08B09D02Plan.serializer(), exchange.awaitText("fixtures.plan"))

                if (role == "client2") {
                    exchange.await("client1.connected")
                }

                val rootOwner = Any()
                val custody = target.acquireCredentialJournalCustody(
                    rootOwner,
                    originalPairingActionId,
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
                if (role == "client1") {
                    exchange.putText("client1.connected", "connected")
                }

                val skuA = DomainId(plan.skuA)
                val skuB = DomainId(plan.skuB)
                val drawerA = DomainId(plan.drawerA)
                val drawerB = DomainId(plan.drawerB)
                val cashA = DomainId(plan.cashA)
                val cashB = DomainId(plan.cashB)
                val actorB = DomainId(plan.actorB)

                when (caseId) {
                    "LAN-D02" -> runLanD02(role, heldGateway, exchange, plan, skuA, skuB, drawerA, cashA)
                    "LAN-B08" -> runLanB08(role, heldGateway, exchange, skuA, skuB, drawerA, drawerB, cashA, cashB, actorB)
                    "LAN-B09" -> runLanB09(role, heldGateway, exchange, skuA, drawerA, drawerB, cashA, cashB)
                    else -> error("Unsupported caseId: $caseId")
                }
            }
        } finally {
            runCatching { bundle?.closeAll() }
            runCatching { initialTarget?.close() }
            appScope.cancel()
        }
    }

    private suspend fun runLanD02(
        role: String,
        heldGateway: LocalEndpointBranchGateway,
        exchange: LanFixtureExchange,
        plan: FrozenLanB08B09D02Plan,
        skuA: DomainId,
        skuB: DomainId,
        drawerA: DomainId,
        cashA: DomainId,
    ) {
        // BOTH C1 and C2 genuinely authenticate cashier.a concurrently (maxSessions = 2, explicitDeviceMove = false)!
        val ui = assertIs<SignInResult.Authenticated<BranchUiSession>>(
            heldGateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), false),
        ).session
        if (role == "client1") {
            frozenOpenCashDrawerViaUi(ui, drawerA, cashA)
        }

                        suspend fun createOrder(sku: DomainId, qtyText: String): DomainId {
                            val page = assertIs<LocalReadResult.Available>(ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
                            val form = page.forms.single { it.action == LocalAction.ORDER_CREATE }
                            val catRev = (form.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer).value
                            val ref = page.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == sku }.reference
                            val oid = DomainId.random()
                            val opId = OperationId.random()
                            assertIs<LocalStageResult.Staged>(
                                ui.workflows.stage(
                                    LocalCommandIntent(
                                        opId, LocalAction.ORDER_CREATE, form.version, null,
                                        listOf(
                                            LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(oid)),
                                            LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(catRev)),
                                            LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.CLOTHING.name)),
                                            LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                                        ),
                                        LocalField.LINES,
                                        listOf(
                                            LocalInputLine(
                                                DomainId.random(),
                                                listOf(
                                                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(ref)),
                                                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(qtyText)),
                                                ),
                                            ),
                                        ),
                                    ),
                                ),
                            )
                            val rec = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(opId))
                            assertEquals(LocalRecordedDecision.APPLIED, rec.decision, rec.message.english)
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(opId))
                            return oid
                        }

                        suspend fun stageReplace(orderId: DomainId, targetSku: DomainId, qtyText: String): OperationId {
                            val checkoutPage = assertIs<LocalReadResult.Available>(ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
                            val skuRef = checkoutPage.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == targetSku }.reference
                            val orderPage = assertIs<LocalReadResult.Available>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId))),
                            ).page
                            val form = orderPage.forms.single { it.action == LocalAction.ORDER_REPLACE }
                            fun initialScalar(field: LocalField): LocalScalarValue =
                                checkNotNull(form.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue)
                            val opId = OperationId.random()
                            val staged = ui.workflows.stage(
                                LocalCommandIntent(
                                    opId, LocalAction.ORDER_REPLACE, form.version, null,
                                    listOf(
                                        LocalScalarInput(LocalField.ORDER_ID, initialScalar(LocalField.ORDER_ID)),
                                        LocalScalarInput(LocalField.EXPECTED_REVISION, initialScalar(LocalField.EXPECTED_REVISION)),
                                        LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, initialScalar(LocalField.EXPECTED_CATALOG_REVISION)),
                                        LocalScalarInput(LocalField.ACTIVITY, initialScalar(LocalField.ACTIVITY)),
                                        LocalScalarInput(LocalField.CHANNEL, initialScalar(LocalField.CHANNEL)),
                                    ),
                                    LocalField.LINES,
                                    listOf(
                                        LocalInputLine(
                                            DomainId.random(),
                                            listOf(
                                                LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                                                LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(qtyText)),
                                            ),
                                        ),
                                    ),
                                ),
                            )
                            assertIs<LocalStageResult.Staged>(staged, "$role ORDER_REPLACE stage failed: $staged")
                            return opId
                        }

                        // Round 1 (X commits first): C1 creates order1; C1 stages X (2 SKU-A), C2 stages Y (1 SKU-B).
                        val order1 = if (role == "client1") {
                            createOrder(skuA, "1").also { exchange.putText("d02.r1.order-id", it.value) }
                        } else {
                            DomainId(exchange.awaitText("d02.r1.order-id"))
                        }
                        val opR1 = if (role == "client1") stageReplace(order1, skuA, "2") else stageReplace(order1, skuB, "1")
                        exchange.putText(if (role == "client1") "d02.r1.c1-staged" else "d02.r1.c2-staged", opR1.value)
                        exchange.await(if (role == "client1") "d02.r1.c1-go" else "d02.r1.c2-go")
                        val resR1 = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(opR1))
                        assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(opR1))
                        exchange.putText(if (role == "client1") "d02.r1.c1-result" else "d02.r1.c2-result", resR1.decision.name)

                        // Round 2 (Y commits first): C1 creates order2; C1 stages X (2 SKU-A), C2 stages Y (1 SKU-B).
                        val order2 = if (role == "client1") {
                            createOrder(skuA, "1").also { exchange.putText("d02.r2.order-id", it.value) }
                        } else {
                            DomainId(exchange.awaitText("d02.r2.order-id"))
                        }
                        val opR2 = if (role == "client1") stageReplace(order2, skuA, "2") else stageReplace(order2, skuB, "1")
                        exchange.putText(if (role == "client1") "d02.r2.c1-staged" else "d02.r2.c2-staged", opR2.value)
                        exchange.await(if (role == "client1") "d02.r2.c1-go" else "d02.r2.c2-go")
                        val resR2 = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(opR2))
                        assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(opR2))
                        exchange.putText(if (role == "client1") "d02.r2.c1-result" else "d02.r2.c2-result", resR2.decision.name)

                        // Variant-order protection check on C1: bounded retail editor must NOT offer ORDER_REPLACE and direct stage must fail NOT_IMPLEMENTED!
                        if (role == "client1") {
                            val varOrderId = DomainId(checkNotNull(plan.extraOrderId))
                            val varPage = assertIs<LocalReadResult.Available>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, varOrderId))),
                            ).page
                            assertTrue(varPage.forms.none { it.action == LocalAction.ORDER_REPLACE }, "Variant order must not offer bounded ORDER_REPLACE form")
                            val checkoutPage = assertIs<LocalReadResult.Available>(ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
                            val skuRef = checkoutPage.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuA }.reference
                            val directStage = ui.workflows.stage(
                                LocalCommandIntent(
                                    OperationId.random(), LocalAction.ORDER_REPLACE, 2, null,
                                    listOf(
                                        LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(varOrderId)),
                                        LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(0)),
                                        LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(1)),
                                        LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.CLOTHING.name)),
                                        LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                                    ),
                                    LocalField.LINES,
                                    listOf(
                                        LocalInputLine(
                                            DomainId.random(),
                                            listOf(
                                                LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                                                LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("2")),
                                            ),
                                        ),
                                    ),
                                ),
                            )
                            val notStaged = assertIs<LocalStageResult.NotStaged>(directStage)
                            assertEquals(LocalServiceProblem.NOT_IMPLEMENTED, notStaged.problem)
                            exchange.putText("d02.variant-checked", "VARIANT_PROTECTED")
                        }

                        exchange.await("clients.release")
                        assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
    }

    private suspend fun runLanB08(
        role: String,
        heldGateway: LocalEndpointBranchGateway,
        exchange: LanFixtureExchange,
        skuA: DomainId,
        skuB: DomainId,
        drawerA: DomainId,
        drawerB: DomainId,
        cashA: DomainId,
        cashB: DomainId,
        actorB: DomainId,
    ) = coroutineScope {
                        val login = if (role == "client1") "cashier.a" else "cashier.b"
                        val drawer = if (role == "client1") drawerA else drawerB
                        val cash = if (role == "client1") cashA else cashB
                        val ui = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                            heldGateway.signIn(login, CASHIER_PASSWORD.toCharArray(), false),
                        ).session
                        frozenOpenCashDrawerViaUi(ui, drawer, cash)

                        suspend fun createParkedOrder(sku: DomainId): DomainId {
                            val page = assertIs<LocalReadResult.Available>(ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
                            val form = page.forms.single { it.action == LocalAction.ORDER_CREATE }
                            val catRev = (form.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer).value
                            val ref = page.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == sku }.reference
                            val oid = DomainId.random()
                            val opId = OperationId.random()
                            assertIs<LocalStageResult.Staged>(
                                ui.workflows.stage(
                                    LocalCommandIntent(
                                        opId, LocalAction.ORDER_CREATE, form.version, null,
                                        listOf(
                                            LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(oid)),
                                            LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(catRev)),
                                            LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.CLOTHING.name)),
                                            LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                                        ),
                                        LocalField.LINES,
                                        listOf(
                                            LocalInputLine(
                                                DomainId.random(),
                                                listOf(
                                                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(ref)),
                                                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                                                ),
                                            ),
                                        ),
                                    ),
                                ),
                            )
                            val rec = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(opId))
                            assertEquals(LocalRecordedDecision.APPLIED, rec.decision, rec.message.english)
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(opId))
                            return oid
                        }

                        if (role == "client1") {
                            // Phase 1: A creates parked private unpaid order1.
                            val order1 = createParkedOrder(skuA)
                            exchange.putText("b08.order1-created", order1.value)
                            exchange.await("b08.c2-private-probed")

                            // Watch A's live ORDERS list: starts with [order1], automatically drops order1 on B's acceptance!
                            val liveInit1 = CompletableDeferred<Unit>()
                            val liveDone1 = CompletableDeferred<Unit>()
                            val job1 = launch {
                                observeLiveOrders(
                                    role = "client1-order1",
                                    session = ui,
                                    matchesInitial = { ids -> order1 in ids },
                                    matchesTarget = { ids -> order1 !in ids },
                                    onInitial = { liveInit1.complete(Unit) },
                                    onConverged = { liveDone1.complete(Unit) },
                                )
                            }
                            withTimeout(120_000L) { liveInit1.await() }

                            // Offer handoff to actorB.
                            val detail1 = assertIs<LocalReadResult.Available>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, order1))),
                            ).page
                            val offerForm = detail1.forms.single { it.action == LocalAction.ORDER_OFFER_HANDOFF }
                            fun initOf(f: LocalActionForm, field: LocalField): LocalScalarValue =
                                checkNotNull(f.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue)
                            val handoffOp = OperationId.random()
                            assertIs<LocalStageResult.Staged>(
                                ui.workflows.stage(
                                    LocalCommandIntent(
                                        handoffOp, LocalAction.ORDER_OFFER_HANDOFF, offerForm.version, null,
                                        listOf(
                                            LocalScalarInput(LocalField.ORDER_ID, initOf(offerForm, LocalField.ORDER_ID)),
                                            LocalScalarInput(LocalField.EXPECTED_REVISION, initOf(offerForm, LocalField.EXPECTED_REVISION)),
                                            LocalScalarInput(LocalField.HANDOFF_ID, LocalScalarValue.Identifier(DomainId.random())),
                                            LocalScalarInput(LocalField.RECIPIENT_ID, LocalScalarValue.Identifier(actorB)),
                                            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                                            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(UtcInstant(Clock.System.now()).canonicalString())),
                                        ),
                                    ),
                                ),
                            )
                            val offeredRec = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(handoffOp))
                            assertEquals(LocalRecordedDecision.APPLIED, offeredRec.decision, offeredRec.message.english)
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(handoffOp))
                            exchange.putText("b08.order1-offered", order1.value)

                            // Live controller on C1 must automatically drop order1 after B accepts!
                            withTimeout(120_000L) { liveDone1.await() }
                            job1.join()
                            // Verify A has no ordinary private access to order1 anymore!
                            val afterHandoffDirect = assertIs<LocalReadResult.Available>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, order1))),
                            ).page
                            assertTrue(afterHandoffDirect.records.isEmpty(), "Former owner A must see zero records for handed-off order1")
                            exchange.putText("b08.order1-converged-c1", "HANDOFF_CONVERGED")

                            // Phase 3: A creates order2 and watches live ORDERS list -> Master reassigns order2 to B -> C1 drops order2 automatically!
                            val order2 = createParkedOrder(skuB)
                            // Non-manager cashier.a attempting reassign:<order2> must be Denied!
                            val deniedReassignRead = ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, search = "reassign:${order2.value}"))
                            assertFalse(deniedReassignRead is LocalReadResult.Available, "Cashier without ORDER_REASSIGN must not read reassign:<order2>")

                            val liveInit2 = CompletableDeferred<Unit>()
                            val liveDone2 = CompletableDeferred<Unit>()
                            val job2 = launch {
                                observeLiveOrders(
                                    role = "client1-order2",
                                    session = ui,
                                    matchesInitial = { ids -> order2 in ids },
                                    matchesTarget = { ids -> order2 !in ids },
                                    onInitial = { liveInit2.complete(Unit) },
                                    onConverged = { liveDone2.complete(Unit) },
                                )
                            }
                            withTimeout(120_000L) { liveInit2.await() }
                            exchange.putText("b08.order2-created-by-c1", order2.value)
                            exchange.await("b08.c2-watching-order2")
                            exchange.putText("b08.order2-ready", order2.value)

                            withTimeout(120_000L) { liveDone2.await() }
                            job2.join()
                            exchange.putText("b08.order2-converged-c1", "REASSIGN_CONVERGED")
                        } else {
                            // client2 (cashier.b): Probe A's private order1 via list, direct-ID, and incoming handoff BEFORE offer -> all empty!
                            val order1 = DomainId(exchange.awaitText("b08.order1-created"))
                            val listBefore = assertIs<LocalReadResult.Available>(ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS))).page
                            assertTrue(listBefore.records.none { it.reference.id == order1 }, "B list must not leak A's private order1")
                            val directBefore = assertIs<LocalReadResult.Available>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, order1))),
                            ).page
                            assertTrue(directBefore.records.isEmpty(), "B direct-ID must not leak A's private order1")
                            val handoffBefore = assertIs<LocalReadResult.Available>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, search = "handoff:${order1.value}")),
                            ).page
                            assertTrue(handoffBefore.records.isEmpty(), "B incoming handoff must be empty before A offers")

                            // Keep live ORDERS list open on C2 (0 orders -> automatically gains order1 upon acceptance!)
                            val liveInit1 = CompletableDeferred<Unit>()
                            val liveDone1 = CompletableDeferred<Unit>()
                            val job1 = launch {
                                observeLiveOrders(
                                    role = "client2-order1",
                                    session = ui,
                                    matchesInitial = { ids -> order1 !in ids },
                                    matchesTarget = { ids -> order1 in ids },
                                    onInitial = { liveInit1.complete(Unit) },
                                    onConverged = { liveDone1.complete(Unit) },
                                )
                            }
                            withTimeout(120_000L) { liveInit1.await() }
                            exchange.putText("b08.c2-private-probed", "probed")

                            exchange.await("b08.order1-accept-go")

                            // Read incoming handoff:ORDER_ID and accept once, then attempt a second acceptance with fresh operationId!
                            val incomingPage = assertIs<LocalReadResult.Available>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, search = "handoff:${order1.value}")),
                            ).page
                            val acceptForm = incomingPage.forms.single { it.action == LocalAction.ORDER_ACCEPT_HANDOFF }
                            fun initOf(f: LocalActionForm, field: LocalField): LocalScalarValue =
                                checkNotNull(f.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue)
                            val acceptValues = listOf(
                                LocalScalarInput(LocalField.ORDER_ID, initOf(acceptForm, LocalField.ORDER_ID)),
                                LocalScalarInput(LocalField.EXPECTED_REVISION, initOf(acceptForm, LocalField.EXPECTED_REVISION)),
                                LocalScalarInput(LocalField.HANDOFF_ID, initOf(acceptForm, LocalField.HANDOFF_ID)),
                                LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                                LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(UtcInstant(Clock.System.now()).canonicalString())),
                            )
                            val acceptOp1 = OperationId.random()
                            assertIs<LocalStageResult.Staged>(
                                ui.workflows.stage(LocalCommandIntent(acceptOp1, LocalAction.ORDER_ACCEPT_HANDOFF, acceptForm.version, null, acceptValues)),
                            )
                            val rec1 = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(acceptOp1))
                            assertEquals(LocalRecordedDecision.APPLIED, rec1.decision, rec1.message.english)
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(acceptOp1))

                            // Second acceptance attempt with fresh operationId must be refused cleanly (zero second transition)!
                            val acceptOp2 = OperationId.random()
                            val secondStage = ui.workflows.stage(LocalCommandIntent(acceptOp2, LocalAction.ORDER_ACCEPT_HANDOFF, acceptForm.version, null, acceptValues))
                            if (secondStage is LocalStageResult.Staged) {
                                val rec2 = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(acceptOp2))
                                assertEquals(LocalRecordedDecision.REJECTED, rec2.decision, "Second acceptance must be REJECTED")
                                assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(acceptOp2))
                            } else {
                                assertIs<LocalStageResult.NotStaged>(secondStage)
                            }

                            withTimeout(120_000L) { liveDone1.await() }
                            job1.join()
                            exchange.putText("b08.order1-converged-c2", "HANDOFF_CONVERGED")

                            // Phase 3: Watch live ORDERS list on C2 -> Master reassigns order2 to B -> C2 gains order2 automatically!
                            val order2 = DomainId(exchange.awaitText("b08.order2-created-by-c1"))
                            val liveInit2 = CompletableDeferred<Unit>()
                            val liveDone2 = CompletableDeferred<Unit>()
                            val job2 = launch {
                                observeLiveOrders(
                                    role = "client2-order2",
                                    session = ui,
                                    matchesInitial = { ids -> order1 in ids && order2 !in ids },
                                    matchesTarget = { ids -> order1 in ids && order2 in ids },
                                    onInitial = { liveInit2.complete(Unit) },
                                    onConverged = { liveDone2.complete(Unit) },
                                )
                            }
                            withTimeout(120_000L) { liveInit2.await() }
                            exchange.putText("b08.c2-watching-order2", "watching")

                            withTimeout(120_000L) { liveDone2.await() }
                            job2.join()
                            exchange.putText("b08.order2-converged-c2", "REASSIGN_CONVERGED")
                        }

                        exchange.await("clients.release")
                        assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
    }

    private suspend fun runLanB09(
        role: String,
        heldGateway: LocalEndpointBranchGateway,
        exchange: LanFixtureExchange,
        skuA: DomainId,
        drawerA: DomainId,
        drawerB: DomainId,
        cashA: DomainId,
        cashB: DomainId,
    ) = coroutineScope {
                        val login = if (role == "client1") "cashier.a" else "cashier.b"
                        val drawer = if (role == "client1") drawerA else drawerB
                        val cash = if (role == "client1") cashA else cashB
                        val ui = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                            heldGateway.signIn(login, CASHIER_PASSWORD.toCharArray(), false),
                        ).session
                        frozenOpenCashDrawerViaUi(ui, drawer, cash)

                        suspend fun createDraftOrder(sku: DomainId, expectedPayableText: String): DomainId {
                            val page = assertIs<LocalReadResult.Available>(ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
                            val form = page.forms.single { it.action == LocalAction.ORDER_CREATE }
                            val catRev = (form.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer).value
                            val ref = page.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == sku }.reference
                            val oid = DomainId.random()
                            val opId = OperationId.random()
                            assertIs<LocalStageResult.Staged>(
                                ui.workflows.stage(
                                    LocalCommandIntent(
                                        opId, LocalAction.ORDER_CREATE, form.version, null,
                                        listOf(
                                            LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(oid)),
                                            LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(catRev)),
                                            LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.CLOTHING.name)),
                                            LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                                        ),
                                        LocalField.LINES,
                                        listOf(
                                            LocalInputLine(
                                                DomainId.random(),
                                                listOf(
                                                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(ref)),
                                                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                                                ),
                                            ),
                                        ),
                                    ),
                                ),
                            )
                            val rec = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(opId))
                            assertEquals(LocalRecordedDecision.APPLIED, rec.decision, rec.message.english)
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(opId))
                            val detail = assertIs<LocalReadResult.Available>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, oid))),
                            ).page
                            val payableText = detail.records.single { it.reference.kind == LocalRecordKind.ORDER && it.reference.id == oid }
                                .values.single { it.label.english == "Exact payable" }.value.english
                            assertTrue(payableText.contains(expectedPayableText), "Expected payable containing $expectedPayableText, got $payableText")
                            return oid
                        }

                        if (role == "client1") {
                            // Create unlocked draftOrderA @ branch override 120 EGP + 14% VAT = 136.80 EGP (13,680 minor)
                            val draftOrderA = createDraftOrder(skuA, "136.80")
                            // Finalize paidOrderA @ 136.80 EGP (13,680 minor)
                            val (paidOrderA, paidSaleA) = finalizeSingleSkuCashSale(ui, skuA, expectedCashMinor = 13_680L)

                            // Keep live CHECKOUT projection watching SKU-A revision (5 -> 6) without manual Refresh!
                            val liveInit = CompletableDeferred<Unit>()
                            val liveDone = CompletableDeferred<Unit>()
                            val liveJob = launch {
                                observeLiveCheckoutSkuRevision(
                                    role = "client1",
                                    session = ui,
                                    skuId = skuA,
                                    expectedInitial = Revision(0),
                                    expectedAfter = Revision(1),
                                    onInitial = { liveInit.complete(Unit) },
                                    onConverged = { liveDone.complete(Unit) },
                                )
                            }
                            withTimeout(120_000L) { liveInit.await() }
                            exchange.putText(
                                "b09.c1-pre-ready",
                                Json.encodeToString(
                                    FrozenLanB09PreOrders.serializer(),
                                    FrozenLanB09PreOrders(draftOrderA.value, paidOrderA.value, paidSaleA.value),
                                ),
                            )

                            // Automatically converge to SKU-A revision 6!
                            withTimeout(90_000L) { liveDone.await() }
                            liveJob.join()

                            // Variant 1 (Preserve eligible existing quotes): untouched draftOrderA STILL quotes 136.80 EGP!
                            val preservedDraft = assertIs<LocalReadResult.Available>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, draftOrderA))),
                            ).page
                            val preservedPayable = preservedDraft.records.single { it.reference.kind == LocalRecordKind.ORDER && it.reference.id == draftOrderA }
                                .values.single { it.label.english == "Exact payable" }.value.english
                            assertTrue(preservedPayable.contains("136.80"), "Untouched draft must preserve 136.80 quote, got $preservedPayable")

                            // Paid order stays locked at 136.80 EGP!
                            val paidDetail = assertIs<LocalReadResult.Available>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, paidOrderA))),
                            ).page
                            val paidPayable = paidDetail.records.single { it.reference.kind == LocalRecordKind.ORDER && it.reference.id == paidOrderA }
                                .values.single { it.label.english == "Exact payable" }.value.english
                            assertTrue(paidPayable.contains("136.80"), "Paid order must remain locked at 136.80, got $paidPayable")

                            // Variant 2 (Explicit reprice eligible unlocked draft): ORDER_REPLACE pinned to rev 6 reprices draftOrderA to 171.00 EGP!
                            val replaceForm = preservedDraft.forms.single { it.action == LocalAction.ORDER_REPLACE }
                            fun initOf(field: LocalField): LocalScalarValue =
                                checkNotNull(replaceForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue)
                            val checkout6 = assertIs<LocalReadResult.Available>(ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
                            val skuRef6 = checkout6.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuA }.reference
                            assertEquals(Revision(1), skuRef6.revision)
                            val repriceOp = OperationId.random()
                            assertIs<LocalStageResult.Staged>(
                                ui.workflows.stage(
                                    LocalCommandIntent(
                                        repriceOp, LocalAction.ORDER_REPLACE, replaceForm.version, null,
                                        listOf(
                                            LocalScalarInput(LocalField.ORDER_ID, initOf(LocalField.ORDER_ID)),
                                            LocalScalarInput(LocalField.EXPECTED_REVISION, initOf(LocalField.EXPECTED_REVISION)),
                                            LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, initOf(LocalField.EXPECTED_CATALOG_REVISION)),
                                            LocalScalarInput(LocalField.ACTIVITY, initOf(LocalField.ACTIVITY)),
                                            LocalScalarInput(LocalField.CHANNEL, initOf(LocalField.CHANNEL)),
                                        ),
                                        LocalField.LINES,
                                        listOf(
                                            LocalInputLine(
                                                DomainId.random(),
                                                listOf(
                                                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef6)),
                                                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                                                ),
                                            ),
                                        ),
                                    ),
                                ),
                            )
                            val repriceRec = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(repriceOp))
                            assertEquals(LocalRecordedDecision.APPLIED, repriceRec.decision, repriceRec.message.english)
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(repriceOp))

                            val repricedDetail = assertIs<LocalReadResult.Available>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, draftOrderA))),
                            ).page
                            val repricedPayable = repricedDetail.records.single { it.reference.kind == LocalRecordKind.ORDER && it.reference.id == draftOrderA }
                                .values.single { it.label.english == "Exact payable" }.value.english
                            assertTrue(repricedPayable.contains("171.00"), "Explicitly repriced draft must quote 171.00, got $repricedPayable")

                            exchange.putText("b09.c1-post-rev6", "B09_C1_CONVERGED_AND_REPRICED")
                        } else {
                            // client2 (cashier.b): watch SKU-A live on CHECKOUT (rev 5 -> rev 6)!
                            val liveInit = CompletableDeferred<Unit>()
                            val liveDone = CompletableDeferred<Unit>()
                            val liveJob = launch {
                                observeLiveCheckoutSkuRevision(
                                    role = "client2",
                                    session = ui,
                                    skuId = skuA,
                                    expectedInitial = Revision(0),
                                    expectedAfter = Revision(1),
                                    onInitial = { liveInit.complete(Unit) },
                                    onConverged = { liveDone.complete(Unit) },
                                )
                            }
                            withTimeout(120_000L) { liveInit.await() }
                            exchange.putText("b09.c2-watching-rev5", "watching")

                            exchange.await("b09.c1-pre-ready")
                            withTimeout(90_000L) { liveDone.await() }
                            liveJob.join()

                            // Create a fresh order on C2 -> automatically quotes 171.00 EGP (150 + 14% VAT)!
                            val c2Order = createDraftOrder(skuA, "171.00")
                            exchange.putText("b09.c2-post-rev6-order", c2Order.value)

                            // Wait for Master to activate policy revoke on cashier.b -> immediate server denial!
                            exchange.await("b09.c2-policy-revoked")
                            val priorDeniedCheckout = assertIs<LocalReadResult.Unavailable>(
                                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT)),
                                "Revoked cashier.b prior-policy CHECKOUT read must fail immediately",
                            )
                            assertTrue(
                                priorDeniedCheckout.problem in setOf(LocalServiceProblem.DENIED, LocalServiceProblem.SESSION_ENDED),
                                "Expected DENIED or SESSION_ENDED after policy activation, got ${priorDeniedCheckout.problem}",
                            )
                            runCatching { ui.logout() }
                            ui.close()
                            heldGateway.retryCleanup()

                            val uiAfterRevoke = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                heldGateway.signIn(login, CASHIER_PASSWORD.toCharArray(), true),
                            ).session
                            val deniedCheckout = assertIs<LocalReadResult.Unavailable>(
                                uiAfterRevoke.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT)),
                                "Revoked cashier.b CHECKOUT read must fail closed immediately",
                            )
                            assertTrue(
                                deniedCheckout.problem in setOf(LocalServiceProblem.DENIED, LocalServiceProblem.UNAVAILABLE),
                                "Expected DENIED or fail-closed UNAVAILABLE on revoked CHECKOUT, got ${deniedCheckout.problem}",
                            )
                            val deniedOrders = assertIs<LocalReadResult.Unavailable>(
                                uiAfterRevoke.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS)),
                                "Revoked cashier.b ORDERS read must fail closed immediately",
                            )
                            assertTrue(
                                deniedOrders.problem in setOf(LocalServiceProblem.DENIED, LocalServiceProblem.UNAVAILABLE),
                                "Expected DENIED or fail-closed UNAVAILABLE on revoked ORDERS, got ${deniedOrders.problem}",
                            )
                            exchange.putText("b09.c2-revoked-verified", "B09_C2_REVOKED_DENIED")

                            exchange.await("clients.release")
                            assertEquals(LocalSessionEndResult.REVOKED, uiAfterRevoke.logout())
                            uiAfterRevoke.close()
                            return@coroutineScope
                        }

                        exchange.await("clients.release")
                        assertEquals(LocalSessionEndResult.REVOKED, ui.logout())
    }

    private suspend fun finalizeSingleSkuCashSale(
        session: BranchUiSession,
        skuId: DomainId,
        expectedCashMinor: Long,
    ): Pair<DomainId, DomainId> {
        suspend fun stagePhysical(request: LocalRetailPhysicalRequest): OperationId {
            val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(session.retailPhysical.prepare(request)).value
            return assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(prepared)).value.operationId
        }
        val page = assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
        val form = page.forms.single { it.action == LocalAction.ORDER_CREATE }
        val catRev = (form.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer).value
        val ref = page.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuId }.reference
        val orderId = DomainId.random()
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
                    listOf(
                        LocalInputLine(
                            DomainId.random(),
                            listOf(
                                LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(ref)),
                                LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                            ),
                        ),
                    ),
                ),
            ),
        )
        assertEquals(LocalRecordedDecision.APPLIED, assertIs<LocalOperationResult.Recorded>(session.workflows.submit(createOp)).decision)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(createOp))

        val beginOp = stagePhysical(LocalRetailPhysicalRequest.BeginCollection(orderId))
        assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(beginOp))
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(beginOp))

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
            assertEquals(
                LocalRetailDurableState.FINANCIALLY_APPLIED,
                assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(applyOp)).value.state,
            )
            assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(startOp))
            assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(applyOp))
        } finally {
            lifetime.deny()
        }

        val collectionPage = assertIs<LocalReadResult.Available>(
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.COLLECTION, collectionId))),
        ).page
        val finalizeForm = collectionPage.forms.single { it.action == LocalAction.SALE_FINALIZE }
        fun initOf(field: LocalField): LocalScalarValue =
            checkNotNull(finalizeForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue)
        val saleId = (initOf(LocalField.SALE_ID) as LocalScalarValue.Identifier).value
        val finOp = OperationId.random()
        assertIs<LocalStageResult.Staged>(
            session.workflows.stage(
                LocalCommandIntent(
                    finOp, LocalAction.SALE_FINALIZE, finalizeForm.version, null,
                    listOf(
                        LocalScalarInput(LocalField.ORDER_ID, initOf(LocalField.ORDER_ID)),
                        LocalScalarInput(LocalField.COLLECTION_ID, initOf(LocalField.COLLECTION_ID)),
                        LocalScalarInput(LocalField.EXPECTED_COLLECTION_REVISION, initOf(LocalField.EXPECTED_COLLECTION_REVISION)),
                        LocalScalarInput(LocalField.EXPECTED_ORDER_REVISION, initOf(LocalField.EXPECTED_ORDER_REVISION)),
                        LocalScalarInput(LocalField.EXPECTED_RESERVATION_REVISION, initOf(LocalField.EXPECTED_RESERVATION_REVISION)),
                        LocalScalarInput(LocalField.AMOUNT, initOf(LocalField.AMOUNT)),
                        LocalScalarInput(LocalField.SALE_ID, initOf(LocalField.SALE_ID)),
                        LocalScalarInput(LocalField.STOCK_ISSUE_ID, initOf(LocalField.STOCK_ISSUE_ID)),
                    ),
                ),
            ),
        )
        assertEquals(LocalRecordedDecision.APPLIED, assertIs<LocalOperationResult.Recorded>(session.workflows.submit(finOp)).decision)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(finOp))
        return orderId to saleId
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun observeLiveOrders(
        role: String,
        session: BranchUiSession,
        matchesInitial: (Set<DomainId>) -> Boolean,
        matchesTarget: (Set<DomainId>) -> Boolean,
        onInitial: () -> Unit,
        onConverged: () -> Unit,
    ) {
        assertIs<LocalWorkflowLiveViews>(session.workflows, "$role missing LocalWorkflowLiveViews")
        val uiExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "lan-b08-$role-ui").apply { isDaemon = true } }
        val uiDispatcher = uiExecutor.asCoroutineDispatcher()
        Dispatchers.setMain(uiDispatcher)
        val controllerScope = CoroutineScope(SupervisorJob() + uiDispatcher)
        var runtime: UkkeraRuntime? = null
        var controller: LocalWorkflowController? = null
        try {
            val borrowed = object : BranchUiSession by session {
                override fun close() = Unit
            }
            val signInGateway = object : BranchUiGateway {
                override val configured: Boolean = true
                override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                    SignInResult.Authenticated(borrowed)
            }
            val appRuntime = UkkeraRuntime(AppDependencies(branchGateway = signInGateway, platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
            runtime = appRuntime
            withContext(uiDispatcher) {
                appRuntime.openSignIn(false, appRuntime.navigator.token())
                appRuntime.signIn(borrowed.display.actorName, charArrayOf('x'), appRuntime.navigator.token())
                val c = LocalWorkflowController(appRuntime, borrowed, appRuntime.navigator.token(), controllerScope)
                controller = c
                c.activate(LocalWorkflow.ORDERS, null)
            }
            val active = checkNotNull(controller)
            var initSent = false
            active.state.collect { uiState ->
                uiState.readProblem?.let { error("$role live ORDERS read failed: $it") }
                val page = uiState.page ?: return@collect
                val ids = page.records.filter { it.reference.kind == LocalRecordKind.ORDER }.map { it.reference.id }.toSet()
                if (!initSent) {
                    if (matchesInitial(ids)) {
                        initSent = true
                        onInitial()
                    }
                } else if (matchesTarget(ids)) {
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

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun observeLiveCheckoutSkuRevision(
        role: String,
        session: BranchUiSession,
        skuId: DomainId,
        expectedInitial: Revision,
        expectedAfter: Revision,
        onInitial: () -> Unit,
        onConverged: () -> Unit,
    ) {
        assertIs<LocalWorkflowLiveViews>(session.workflows, "$role missing LocalWorkflowLiveViews")
        val uiExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "lan-b09-$role-ui").apply { isDaemon = true } }
        val uiDispatcher = uiExecutor.asCoroutineDispatcher()
        Dispatchers.setMain(uiDispatcher)
        val controllerScope = CoroutineScope(SupervisorJob() + uiDispatcher)
        var runtime: UkkeraRuntime? = null
        var controller: LocalWorkflowController? = null
        try {
            val borrowed = object : BranchUiSession by session {
                override fun close() = Unit
            }
            val signInGateway = object : BranchUiGateway {
                override val configured: Boolean = true
                override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                    SignInResult.Authenticated(borrowed)
            }
            val appRuntime = UkkeraRuntime(AppDependencies(branchGateway = signInGateway, platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
            runtime = appRuntime
            withContext(uiDispatcher) {
                appRuntime.openSignIn(false, appRuntime.navigator.token())
                appRuntime.signIn(borrowed.display.actorName, charArrayOf('x'), appRuntime.navigator.token())
                val c = LocalWorkflowController(appRuntime, borrowed, appRuntime.navigator.token(), controllerScope)
                controller = c
                c.activate(LocalWorkflow.CHECKOUT, LocalRecordReference(LocalRecordKind.SKU, skuId))
            }
            val active = checkNotNull(controller)
            var initSent = false
            active.state.collect { uiState ->
                uiState.readProblem?.let { error("$role live CHECKOUT read failed: $it") }
                val page = uiState.page ?: return@collect
                val rev = page.records.singleOrNull { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuId }?.reference?.revision
                if (rev == null) return@collect
                if (!initSent) {
                    check(rev == expectedInitial) { "$role initial SKU revision expected $expectedInitial, got $rev" }
                    initSent = true
                    onInitial()
                } else if (rev == expectedAfter) {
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
