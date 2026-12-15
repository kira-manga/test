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
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.*
import kotlin.time.Clock

/**
 * Self-authored three-process, real-TCP production-binding verification for frozen case `LAN-B01`
 * and fixture `F-RETAIL` from `qa/pos/designs/lan-master-client-v1/{cases,fixtures}.json`
 * (remediating #445 under #223 / #59). Frozen design files are untouched.
 *
 * Architecture:
 * - Three independent OS processes per variant (Master JVM + Child JVM `client1` + Child JVM `client2`,
 *   asserting three distinct OS PIDs), three separate protected storage roots, and three separate
 *   native/SDK key owners communicating over real OS loopback TCP sockets (`127.0.0.1`) beneath
 *   official P2pKit `RpcHost`/`RpcClient` (authenticated-v2 identity, Noise encryption, framing, RPC).
 * - Independent reset of `F-RETAIL` for ALL THREE required origins:
 *   1. `frozenLanB01OriginMasterSameDeviceAdapterConvergesOnBothClients`: Origin M via protected
 *      same-device adapter (`DesktopLocalBranchRuntime`), observed live by C1 and C2.
 *   2. `frozenLanB01OriginClientOneOverRpcConvergesOnMasterAndClientTwo`: Origin C1 (`actor-A`,
 *      drawer `D-A`) over `LAN_BUSINESS` RPC + paired encrypted client journal + remote physical
 *      binding, observed live by M and C2.
 *   3. `frozenLanB01OriginClientTwoOverRpcConvergesOnMasterAndClientOne`: Origin C2 (`actor-B`,
 *      drawer `D-B`) over `LAN_BUSINESS` RPC + paired encrypted client journal + remote physical
 *      binding, observed live by M and C1.
 *
 * Exact frozen `F-RETAIL` inputs and expected values:
 * - `sku-A`: qty 12, unit cost 40 (pool 48,000), 100.00 EGP EXCLUSIVE + 14% tax (gross 11,400)
 * - `sku-B`: qty 10, unit cost 60 (pool 60,000), 114.00 EGP INCLUSIVE + 14% tax
 * - Drawers `D-M`, `D-A`, `D-B`: each opened at 100,000 minor units (1,000.00 EGP)
 * - Sale (`1 sku-A + 1 sku-B`): net 20,000, tax 2,800, payable 22,800, cash tender 25,000, change 2,200,
 *   net cash increase 22,800, issue cost 10,000
 * - After sale: `sku-A` = 11 / 44,000; `sku-B` = 9 / 54,000; origin drawer = 122,800; other two drawers = 100,000;
 *   automatic application-driven convergence on both non-origin mounted live views with zero manual Refresh/pull;
 *   privacy/audience boundaries enforced; cold Master reopen preserves all durable ledgers.
 *
 * Boundary disclosure: runs on Linux (`LanLinuxOriginalOs` / `LanLinuxClientTargetPlatform`) using
 * loopback OS TCP sockets under `TestLoopbackTcpRpcPlatform` (avoiding single-NIC hairpin rejection on
 * standard hosts without Linux network namespaces). Multi-interface/namespace TCP (`POS_DISPOSABLE_TCP_NAMESPACE`)
 * and Windows/macOS/Android/iOS target-device qualification remain separately tracked under #223, #63, and #61.
 */
class FrozenLanB01ThreeOriginConvergenceNativeSupportingTest {
    private enum class OriginRole(val wire: String, val label: String) {
        MASTER("master", "Origin M (same-device protected adapter)"),
        CLIENT_1("client1", "Origin C1 (admitted LAN_BUSINESS TCP)"),
        CLIENT_2("client2", "Origin C2 (admitted LAN_BUSINESS TCP)"),
    }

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

        fun cashierAccount(actor: DomainId, login: String, devices: Set<DomainId>): LocalAccountProvisioning {
            // F-BASE: own orders, own drawer, own sale, quantity/catalog reads; NO costs/export/other-owner orders.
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
                    LocalSessionPolicy(2),
                    ThrottlePolicy(),
                    approvalPolicy = null,
                ),
                LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                devices,
            )
        }

        suspend fun installAndOpen() {
            val founding = LocalCompanyFoundingFactsV1(
                SelfOwnedCompanyFactsV1("Synthetic LAN B01 Company", "Synthetic Installer", "installer.one", SelfOwnedKeyProtectionV1.OS_ISOLATED),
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
                    p.prepareOriginalBranch("Synthetic LAN B01 Branch", company.rootFingerprint),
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
                "Original Master physical catalogue enrollment/reopen unavailable",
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
            block: suspend (LocalMasterClient, LocalGatewayCredentials) -> T,
        ): T {
            val endpoint = checkNotNull(service.client)
            val conn = checkNotNull(service.localConnectionId)
            val auth = assertIs<LocalAuthenticationResult.Authenticated>(
                endpoint.signIn(conn, LocalLoginIdentifier(login), password.toCharArray(), false),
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
            withActorClient(MASTER_LOGIN, MASTER_PASSWORD, block)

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

    private fun launchClientProcess(role: String, root: Path): Process {
        val javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val classpath = System.getProperty("java.class.path")
        val logFile = root.resolve("$role.log").toFile()
        return ProcessBuilder(
            javaBin,
            "-Xmx512m",
            "-D${LanGenuinePaymentSupport.ENABLE_PROPERTY}=true",
            "-cp",
            classpath,
            FrozenLanB01ClientProcess::class.java.name,
            role,
            root.toString(),
        )
            .redirectErrorStream(true)
            .redirectOutput(logFile)
            .start()
    }

    private suspend fun verifyFreshDurableLedgers(
        master: MasterNode,
        skuA: DomainId,
        skuB: DomainId,
        warehouse: DomainId,
        cashM: DomainId,
        cashA: DomainId,
        cashB: DomainId,
        origin: OriginRole,
        sale: FrozenLanB01SaleOutcome,
    ) {
        // 1. Paid sale totals, stock quantities, carrying values, and D-M drawer
        // (read by owner with RETURN_RECEIPT_LOOKUP + INVENTORY_COST_READ).
        master.withOwnerClient { endpoint, creds ->
            suspend fun readData(request: ReadRequest): StoredBytes =
                assertIs<ReadReply.Data>(endpoint.read(creds, request), request.query.toString()).payload

            val paidSale = assertIs<LocalCollectionReadResultV1.PaidSale>(
                LocalCollectionReadCodec.decode(
                    readData(LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(DomainId(sale.saleId)))),
                ),
            ).value
            assertEquals(money(22_800), paidSale.payable, "${origin.label}: payable_minor must be 22,800")
            val netMinor = paidSale.components.filter { it.kind == "ITEM_NET" }.sumOf { it.amount.minor }
            val taxMinor = paidSale.components.filter { it.kind == "ITEM_TAX" }.sumOf { it.amount.minor }
            assertEquals(20_000L, netMinor, "${origin.label}: net_minor must be 20,000")
            assertEquals(2_800L, taxMinor, "${origin.label}: tax_minor must be 2,800")

            // sku-A: 12 -> 11, carrying value 48,000 -> 44,000 (issue cost 4,000)
            // sku-B: 10 -> 9,  carrying value 60,000 -> 54,000 (issue cost 6,000)
            // Total issue cost = 10,000
            val stockA = LocalStockQueries.decodeQuantities(readData(LocalStockCommands.quantities(skuA)))
            val stockB = LocalStockQueries.decodeQuantities(readData(LocalStockCommands.quantities(skuB)))
            assertEquals(11L, stockA.rows.single { it.position.warehouseId == warehouse }.onHand.scaled)
            assertEquals(9L, stockB.rows.single { it.position.warehouseId == warehouse }.onHand.scaled)

            val costA = LocalStockQueries.decodeCosts(readData(LocalStockCommands.costs(skuA)))
            val costB = LocalStockQueries.decodeCosts(readData(LocalStockCommands.costs(skuB)))
            val valueA = costA.rows.sumOf { it.carryingValue.minor }
            val valueB = costB.rows.sumOf { it.carryingValue.minor }
            assertEquals(44_000L, valueA, "${origin.label}: sku-A carrying value must be 44,000")
            assertEquals(54_000L, valueB, "${origin.label}: sku-B carrying value must be 54,000")
            val issueCost = (48_000L - valueA) + (60_000L - valueB)
            assertEquals(10_000L, issueCost, "${origin.label}: total issue_cost_minor must be 10,000")

            val dmSession = assertIs<LocalCashReadResultV1.Session>(
                LocalCashReadCodec.decode(readData(LocalCashReadCodec.request(LocalCashQueryV1.Session(cashM)))),
            ).session
            assertEquals(
                money(if (origin == OriginRole.MASTER) 122_800 else 100_000),
                dmSession.expectedCash,
                "${origin.label}: D-M expected cash mismatch",
            )
            // OWN_ONLY privacy: owner.one must not be able to read cashier.a or cashier.b drawer sessions.
            assertIs<LocalCashReadResultV1.NotAvailable>(
                LocalCashReadCodec.decode(readData(LocalCashReadCodec.request(LocalCashQueryV1.Session(cashA)))),
            )
            assertIs<LocalCashReadResultV1.NotAvailable>(
                LocalCashReadCodec.decode(readData(LocalCashReadCodec.request(LocalCashQueryV1.Session(cashB)))),
            )
        }

        // 3. D-A and D-B drawers read by their respective custodians under OWN_ONLY.
        master.withActorClient("cashier.a", CASHIER_PASSWORD) { endpoint, creds ->
            val raw = assertIs<ReadReply.Data>(
                endpoint.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashA))),
            ).payload
            val daSession = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(raw)).session
            assertEquals(
                money(if (origin == OriginRole.CLIENT_1) 122_800 else 100_000),
                daSession.expectedCash,
                "${origin.label}: D-A expected cash mismatch",
            )
        }
        master.withActorClient("cashier.b", CASHIER_PASSWORD) { endpoint, creds ->
            val raw = assertIs<ReadReply.Data>(
                endpoint.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashB))),
            ).payload
            val dbSession = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(raw)).session
            assertEquals(
                money(if (origin == OriginRole.CLIENT_2) 122_800 else 100_000),
                dbSession.expectedCash,
                "${origin.label}: D-B expected cash mismatch",
            )
        }
    }

    private suspend fun runFrozenLanB01ForOrigin(origin: OriginRole) {
        withTimeout(300_000L) {
            val root = Files.createTempDirectory(
                Path.of(System.getProperty("user.home")),
                "pos-frozen-lan-b01-${origin.wire}-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
            )
            LanProcessNativeSupport.privateDirectory(root.resolve("master"))
            LanProcessNativeSupport.privateDirectory(root.resolve("client1"))
            LanProcessNativeSupport.privateDirectory(root.resolve("client2"))
            val exchange = LanFixtureExchange(root.resolve("exchange"), 180_000L)
            val master = MasterNode(root.resolve("master"))
            val lan = frozenActivePrivateLan()
            val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            var host: DesktopOriginalRpcHostOwner? = null
            var masterUi: BranchUiSession? = null
            var procC1: Process? = null
            var procC2: Process? = null
            var masterObserverJob: Job? = null
            var keepLogs = false
            try {
                master.installAndOpen()
                val masterClient = master.service.originalLocalClient()
                val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                    masterClient.recoverRpcMasterOriginal(),
                ).value

                exchange.put("master.sdk", masterSdk.copyWireBytes())
                exchange.putText(
                    "master.scope",
                    master.coordinates.scope.let { "${it.organizationId.value}/${it.companyId.value}/${it.branchId.value}" },
                )

                // Launch two genuine separate OS JVM processes for C1 and C2.
                procC1 = launchClientProcess("client1", root)
                procC2 = launchClientProcess("client2", root)

                val masterPid = ProcessHandle.current().pid()
                val c1Pid = exchange.awaitText("client1.pid").toLong()
                val c2Pid = exchange.awaitText("client2.pid").toLong()
                assertEquals(
                    3,
                    setOf(masterPid, c1Pid, c2Pid).size,
                    "F-BASE requires three distinct OS processes: master=$masterPid, c1=$c1Pid, c2=$c2Pid",
                )

                // Complete independent pairing ceremonies for C1 and C2.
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
                    val importedDevice = DomainId(exchange.awaitText("$role.imported"))
                    assertEquals(sdk.target.admission.deviceId, importedDevice)
                    admittedDevices += importedDevice
                }

                // Enroll actor-A (cashier.a) and actor-B (cashier.b) with the complete admitted device set.
                val actorM = master.coordinates.firstActorId
                val actorA = id()
                val actorB = id()
                for ((role, login, actor) in listOf(
                    Triple("client1", "cashier.a", actorA),
                    Triple("client2", "cashier.b", actorB),
                )) {
                    val req = DomainId.random()
                    val def = master.cashierAccount(actor, login, admittedDevices.toSet())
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

                // Start official P2pKit RPC host over real OS TCP loopback sockets.
                host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                    master.factory.owner,
                    appScope,
                    masterClient,
                    lan,
                    false,
                ) {
                    TestLoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(master.profile))
                }
                host.acquire()
                host.start()
                val tcpPort = host.endpoint().port
                assertTrue(tcpPort > 0, "Expected live OS TCP port from RpcHost")
                exchange.putText("master.port", tcpPort.toString())

                // Configure exact frozen F-RETAIL inventory, pricing, tax, and drawers on Master.
                val effectiveFrom = UtcInstant.parseCanonical("2026-08-01T00:00:00Z")
                val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
                val unit = id()
                val skuA = id()
                val skuB = id()
                val warehouse = id()
                val drawerM = id()
                val drawerA = id()
                val drawerB = id()
                val cashM = id()
                val cashA = id()
                val cashB = id()

                master.withOwnerClient { masterEp, creds ->
                    committed(masterEp.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "frozen.lan_b01.init")))
                    suspend fun configure(request: LocalConfigurationRequestV1) =
                        committed(masterEp.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

                    val signedSkuA = publishSku(
                        master.publications, company, skuA, unit,
                        "SKU-A", "100.00", TaxInclusion.EXCLUSIVE, "14", effectiveFrom,
                    )
                    val signedSkuB = publishSku(
                        master.publications, company, skuB, unit,
                        "SKU-B", "114.00", TaxInclusion.INCLUSIVE, "14", effectiveFrom,
                    )
                    configure(LocalConfigurationRequestV1.InstallCompanySku(signedSkuA))
                    configure(LocalConfigurationRequestV1.InstallCompanySku(signedSkuB))
                    configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Main Warehouse", "المخزن الرئيسي"), true)))
                    configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouse, true)))

                    val basis = id()
                    val allowA = id()
                    val allowB = id()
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
                        masterEp.execute(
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
                                    "frozen.lan_b01.opening",
                                ),
                            ),
                        ),
                    )
                    for (cashCmd in listOf(
                        LocalCashRequestV1.ConfigureDrawer(drawerM, "Drawer D-M", Currency.EGP),
                        LocalCashRequestV1.ConfigureDrawer(drawerA, "Drawer D-A", Currency.EGP),
                        LocalCashRequestV1.ConfigureDrawer(drawerB, "Drawer D-B", Currency.EGP),
                        LocalCashRequestV1.ConfigureCustodian(actorM),
                        LocalCashRequestV1.ConfigureCustodian(actorA),
                        LocalCashRequestV1.ConfigureCustodian(actorB),
                    )) {
                        committed(masterEp.execute(creds, LocalSalesCommands.cash(op(), cashCmd)))
                    }
                }

                // Publish public fixture IDs so C1 and C2 can connect, sign in, open their own drawers,
                // and assume either origin or live-observer role.
                val plan = FrozenLanB01Plan(
                    originRole = origin.wire,
                    skuA = skuA.value,
                    skuB = skuB.value,
                    drawerA = drawerA.value,
                    drawerB = drawerB.value,
                    cashA = cashA.value,
                    cashB = cashB.value,
                    actorA = actorA.value,
                    actorB = actorB.value,
                    client1ObservedSku = if (origin == OriginRole.MASTER) skuA.value else if (origin == OriginRole.CLIENT_2) skuB.value else null,
                    client1ExpectedInitial = if (origin == OriginRole.MASTER) "12" else if (origin == OriginRole.CLIENT_2) "10" else null,
                    client1ExpectedAfter = if (origin == OriginRole.MASTER) "11" else if (origin == OriginRole.CLIENT_2) "9" else null,
                    client2ObservedSku = if (origin == OriginRole.MASTER || origin == OriginRole.CLIENT_1) skuB.value else null,
                    client2ExpectedInitial = if (origin == OriginRole.MASTER || origin == OriginRole.CLIENT_1) "10" else null,
                    client2ExpectedAfter = if (origin == OriginRole.MASTER || origin == OriginRole.CLIENT_1) "9" else null,
                )
                exchange.putText("fixtures.plan", Json.encodeToString(FrozenLanB01Plan.serializer(), plan))

                suspend fun awaitKey(key: String): ByteArray = withTimeout<ByteArray>(240_000L) {
                    while (true) {
                        exchange.read(key)?.let { return@withTimeout it }
                        listOf("client1" to procC1, "client2" to procC2).forEach { (name, proc) ->
                            if (proc != null && !proc.isAlive) {
                                error("$name exited early with code ${proc.exitValue()} while waiting for '$key'")
                            }
                        }
                        delay(50)
                    }
                    error("unreachable")
                }
                suspend fun awaitTextKey(key: String): String = awaitKey(key).decodeToString()

                // Sign in Master local UI (same-device protected adapter) and open D-M at 100,000.
                val mSession = master.signInLocalUi().also { masterUi = it }
                frozenOpenCashDrawerViaUi(mSession, drawerM, cashM)

                // Await C1 and C2 opening their own drawers over TCP.
                awaitKey("client1.drawer-open")
                awaitKey("client2.drawer-open")

                // If Master is an observer (for Origin C1 or C2), mount live readUpdates on skuA BEFORE sale starts!
                val masterInitialObserved = CompletableDeferred<Unit>()
                val masterConverged = CompletableDeferred<Unit>()
                if (origin != OriginRole.MASTER) {
                    masterObserverJob = appScope.launch {
                        frozenObserveLiveSku(
                            role = "master",
                            session = mSession,
                            skuId = skuA,
                            expectedInitial = "12",
                            expectedAfter = "11",
                            onInitial = { masterInitialObserved.complete(Unit) },
                            onConverged = { masterConverged.complete(Unit) },
                        )
                    }
                    withTimeout(30_000L) { masterInitialObserved.await() }
                }

                // Wait for all non-origin clients to mount their live observers BEFORE triggering sale.
                if (origin != OriginRole.CLIENT_1) awaitKey("client1.observer-ready")
                if (origin != OriginRole.CLIENT_2) awaitKey("client2.observer-ready")
                exchange.putText("sale.go", "begin")

                // Execute sale on origin (either Master locally, or wait for C1/C2 over TCP).
                val saleOutcome: FrozenLanB01SaleOutcome = if (origin == OriginRole.MASTER) {
                    val outcome = frozenExecuteRetailSaleViaUi(mSession, actorM, skuA, skuB)
                    exchange.putText("sale.done", Json.encodeToString(FrozenLanB01SaleOutcome.serializer(), outcome))
                    outcome
                } else {
                    Json.decodeFromString(FrozenLanB01SaleOutcome.serializer(), awaitTextKey("sale.done"))
                }

                // Await AUTOMATIC convergence on both non-origin observers (zero Refresh/pull).
                if (origin != OriginRole.MASTER) {
                    withTimeout(60_000L) { masterConverged.await() }
                    masterObserverJob?.cancelAndJoin()
                    masterObserverJob = null
                    // Also verify Master sees skuB converged and obeys OWN_ONLY order/cash privacy.
                    val mSkuB = assertIs<LocalReadResult.Available>(
                        mSession.workflows.read(
                            LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuB)),
                        ),
                    )
                    assertEquals("9", frozenOnHandFromStockPage(mSkuB.page))
                    frozenVerifyNonOriginPrivacy(
                        "master", mSession, DomainId(saleOutcome.orderId), skuA,
                        isCashierWithoutCostGrant = false,
                    )
                }
                if (origin != OriginRole.CLIENT_1) awaitKey("client1.verified")
                if (origin != OriginRole.CLIENT_2) awaitKey("client2.verified")

                // Release client processes and verify both exit cleanly with code 0.
                exchange.putText("clients.release", "done")
                assertTrue(checkNotNull(procC1).waitFor(60, TimeUnit.SECONDS), "client1 process timed out")
                assertTrue(checkNotNull(procC2).waitFor(60, TimeUnit.SECONDS), "client2 process timed out")
                assertEquals(0, procC1.exitValue(), "client1 failed:\n${Files.readString(root.resolve("client1.log"))}")
                assertEquals(0, procC2.exitValue(), "client2 failed:\n${Files.readString(root.resolve("client2.log"))}")

                // Fresh independent durable ledger verification BEFORE cold restart.
                verifyFreshDurableLedgers(master, skuA, skuB, warehouse, cashM, cashA, cashB, origin, saleOutcome)

                // Cold Master reopen and fresh durable re-verification.
                runCatching { masterUi?.close() }; masterUi = null
                runCatching { host?.close() }; host = null
                master.reopenCold()
                verifyFreshDurableLedgers(master, skuA, skuB, warehouse, cashM, cashA, cashB, origin, saleOutcome)
            } catch (failure: Throwable) {
                keepLogs = true
                val c1Log = runCatching { Files.readString(root.resolve("client1.log")) }.getOrDefault("<no client1.log>")
                val c2Log = runCatching { Files.readString(root.resolve("client2.log")) }.getOrDefault("<no client2.log>")
                System.err.println("FrozenLanB01 (${origin.wire}) failed: ${failure.message}\n--- client1.log ---\n$c1Log\n--- client2.log ---\n$c2Log")
                throw failure
            } finally {
                withContext(NonCancellable) {
                    runCatching { masterObserverJob?.cancelAndJoin() }
                    runCatching { procC1?.destroyForcibly() }
                    runCatching { procC2?.destroyForcibly() }
                    runCatching { procC1?.waitFor(10, TimeUnit.SECONDS) }
                    runCatching { procC2?.waitFor(10, TimeUnit.SECONDS) }
                    runCatching { masterUi?.close() }
                    runCatching { host?.close() }
                    appScope.cancel()
                    runCatching { master.close() }
                    if (!keepLogs) root.toFile().deleteRecursively()
                }
            }
        }
    }

    @Test
    fun frozenLanB01OriginMasterSameDeviceAdapterConvergesOnBothClients(): Unit = runBlocking {
        runFrozenLanB01ForOrigin(OriginRole.MASTER)
    }

    @Test
    fun frozenLanB01OriginClientOneOverRpcConvergesOnMasterAndClientTwo(): Unit = runBlocking {
        runFrozenLanB01ForOrigin(OriginRole.CLIENT_1)
    }

    @Test
    fun frozenLanB01OriginClientTwoOverRpcConvergesOnMasterAndClientOne(): Unit = runBlocking {
        runFrozenLanB01ForOrigin(OriginRole.CLIENT_2)
    }

    private companion object {
        const val HEAD_LOGIN = "head.one"
        const val HEAD_PASSWORD = "synthetic-head-pass-2026"
        const val INSTALLER_PASSWORD = "synthetic-installer-pass-2026"
        const val MASTER_LOGIN = "owner.one"
        const val MASTER_PASSWORD = "synthetic-owner-pass-2026"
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
internal data class FrozenLanB01Plan(
    val originRole: String,
    val skuA: String,
    val skuB: String,
    val drawerA: String,
    val drawerB: String,
    val cashA: String,
    val cashB: String,
    val actorA: String,
    val actorB: String,
    val client1ObservedSku: String?,
    val client1ExpectedInitial: String?,
    val client1ExpectedAfter: String?,
    val client2ObservedSku: String?,
    val client2ExpectedInitial: String?,
    val client2ExpectedAfter: String?,
)

@Serializable
internal data class FrozenLanB01SaleOutcome(
    val orderId: String,
    val collectionId: String,
    val saleId: String,
    val finalizeOpId: String,
    val originActorId: String,
)

/** Separate child JVM OS process for C1 / C2 in FrozenLanB01ThreeOriginConvergenceNativeSupportingTest. */
internal object FrozenLanB01ClientProcess {
    private const val CASHIER_PASSWORD = "synthetic-cashier-pass-2026"

    @JvmStatic
    fun main(args: Array<String>): Unit = runBlocking {
        require(args.size == 2) { "Expected <role> <rootDir>" }
        val role = args[0]
        val root = Path.of(args[1])
        require(role == "client1" || role == "client2")
        val login = if (role == "client1") "cashier.a" else "cashier.b"
        val clientRoot = root.resolve(role)
        val exchange = LanFixtureExchange(root.resolve("exchange"), 240_000L)
        exchange.putText("$role.pid", ProcessHandle.current().pid().toString())

        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var targetHandle: DesktopClientTargetHandle? = null
        var journals: DesktopPairedDeviceClientCredentials? = null
        var rpcOwner: LocalOriginalRpcClientOwner? = null
        var gateway: LocalEndpointBranchGateway? = null
        var session: BranchUiSession? = null
        var observerJob: Job? = null
        try {
            withTimeout(240_000L) {
                val masterSdk = LocalMasterSdkOriginal.decode(exchange.await("master.sdk"))
                val scopeParts = exchange.awaitText("master.scope").split("/")
                val scope = BranchScope(DomainId(scopeParts[0]), DomainId(scopeParts[1]), DomainId(scopeParts[2]))
                val rawPlatform = LanLinuxClientTargetPlatform(clientRoot)
                val platform = LanPaymentPhysicalNativeSupport.platform(rawPlatform, clientRoot)
                val target = DesktopClientTargetHandle(
                    DesktopDevicePairingTarget.prepareNew(platform, scope, setOf("POS_CLIENT")),
                ).also { targetHandle = it }
                val sdk = target.acquireSdkIdentity(masterSdk.appId, "Frozen LAN-B01 $role")
                exchange.put("$role.sdk", sdk.copyWireBytes())
                val challenge = LocalDevicePairingChallenge.decode(exchange.await("$role.challenge"))
                exchange.put("$role.possession", target.respond(challenge).copyWireBytes())
                val transfer = LocalDevicePairingMasterTransfer.decode(exchange.await("$role.master-transfer"))
                val approved = target.importApprovedMaster(transfer)
                exchange.putText("$role.imported", approved.targetDeviceId.value)

                val tcpPort = exchange.awaitText("master.port").toInt()
                val plan = Json.decodeFromString(FrozenLanB01Plan.serializer(), exchange.awaitText("fixtures.plan"))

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
                    ),
                ).credentials.also { journals = it }

                val lan = frozenActivePrivateLan()
                val heldRpc = LocalOriginalRpcClientOwner.retainRecoverableExisting(
                    applicationScope = appScope,
                    target = target,
                    originalPairingActionId = approved.originalPairingActionId,
                    lan = lan,
                    platform = { TestLoopbackTcpRpcPlatform.create(rawPlatform.identityStore()) },
                    requireNetwork = {},
                ).also { rpcOwner = it; targetHandle = null }
                if (role == "client2") {
                    exchange.await("client1.connected")
                }
                heldRpc.acquire()
                heldRpc.connect(RpcEndpoint(lan.localAddress, tcpPort))
                if (role == "client1") {
                    exchange.putText("client1.connected", "connected")
                }

                val directory = heldRpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
                val intents = checkNotNull(heldJournals.actorIntentSource(heldRpc)) { "$role actor intent source unavailable" }
                val connection = localPairedClientConnection(
                    directory,
                    directory.connectionId,
                    LocalClientDeviceIdentity(scope, approved.targetDeviceId),
                    LocalBranchDisplayLabels(scope, "Synthetic LAN B01 Company", "Synthetic LAN B01 Branch"),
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
                ).also { gateway = it }
                val signedIn = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                    heldGateway.signIn(login, CASHIER_PASSWORD.toCharArray(), false),
                )
                val ui = signedIn.session.also { session = it }
                check(ui.isCurrent()) { "$role UI session is not current" }

                val drawerId = DomainId(if (role == "client1") plan.drawerA else plan.drawerB)
                val cashId = DomainId(if (role == "client1") plan.cashA else plan.cashB)
                val actorId = DomainId(if (role == "client1") plan.actorA else plan.actorB)
                val skuA = DomainId(plan.skuA)
                val skuB = DomainId(plan.skuB)

                frozenOpenCashDrawerViaUi(ui, drawerId, cashId)
                exchange.putText("$role.drawer-open", "opened")

                if (plan.originRole == role) {
                    exchange.await("sale.go")
                    val outcome = frozenExecuteRetailSaleViaUi(ui, actorId, skuA, skuB)
                    exchange.putText("sale.done", Json.encodeToString(FrozenLanB01SaleOutcome.serializer(), outcome))
                } else {
                    val observedSku = DomainId(
                        checkNotNull(if (role == "client1") plan.client1ObservedSku else plan.client2ObservedSku),
                    )
                    val expectedInit = checkNotNull(
                        if (role == "client1") plan.client1ExpectedInitial else plan.client2ExpectedInitial,
                    )
                    val expectedAfter = checkNotNull(
                        if (role == "client1") plan.client1ExpectedAfter else plan.client2ExpectedAfter,
                    )
                    val initDone = CompletableDeferred<Unit>()
                    val converged = CompletableDeferred<Unit>()
                    observerJob = appScope.launch {
                        frozenObserveLiveSku(
                            role = role,
                            session = ui,
                            skuId = observedSku,
                            expectedInitial = expectedInit,
                            expectedAfter = expectedAfter,
                            onInitial = { initDone.complete(Unit) },
                            onConverged = { converged.complete(Unit) },
                        )
                    }
                    withTimeout(30_000L) { initDone.await() }
                    exchange.putText("$role.observer-ready", "mounted")

                    val sale = Json.decodeFromString(FrozenLanB01SaleOutcome.serializer(), exchange.awaitText("sale.done"))
                    withTimeout(60_000L) { converged.await() }
                    observerJob?.cancelAndJoin()
                    observerJob = null

                    // Also confirm the second SKU converged and privacy/audience boundaries hold.
                    val otherSku = if (observedSku == skuA) skuB else skuA
                    val otherExpected = if (otherSku == skuA) "11" else "9"
                    val otherRead = assertIs<LocalReadResult.Available>(
                        ui.workflows.read(
                            LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, otherSku)),
                        ),
                    )
                    check(frozenOnHandFromStockPage(otherRead.page) == otherExpected) {
                        "$role other SKU $otherSku expected $otherExpected, got ${frozenOnHandFromStockPage(otherRead.page)}"
                    }
                    frozenVerifyNonOriginPrivacy(
                        role, ui, DomainId(sale.orderId), skuA,
                        isCashierWithoutCostGrant = true,
                    )
                    exchange.putText("$role.verified", "converged-and-private")
                }

                exchange.await("clients.release")
                check(ui.logout() == LocalSessionEndResult.REVOKED) { "$role logout did not revoke" }
            }
        } finally {
            runCatching { observerJob?.cancel() }
            runCatching { session?.close() }
            runCatching { gateway?.closeAndAwait() }
            runCatching { journals?.close() }
            runCatching { rpcOwner?.close() }
            runCatching { targetHandle?.close() }
            appScope.cancel()
        }
    }
}

internal fun frozenActivePrivateLan(): OrganizationLan {
    val iface = NetworkInterface.getNetworkInterfaces().toList()
        .first { it.isUp && !it.isLoopback }
    val addr = iface.inetAddresses.toList().filterIsInstance<Inet4Address>().first().hostAddress
    val octets = addr.split(".")
    val cidr = "${octets[0]}.${octets[1]}.${octets[2]}.0/24"
    return OrganizationLan(listOf(cidr), iface.name, addr, 0)
}

internal fun frozenOnHandFromStockPage(page: LocalWorkflowPage): String? =
    page.records
        .firstOrNull { it.reference.kind == LocalRecordKind.STOCK_CUT }
        ?.values
        ?.firstOrNull { it.label.english == "On hand" }
        ?.value
        ?.english
        ?.substringBefore(" ·")
        ?.trim()

internal suspend fun frozenOpenCashDrawerViaUi(session: BranchUiSession, drawerId: DomainId, cashSessionId: DomainId) {
    val openOp = OperationId.random()
    val intent = LocalCommandIntent(
        openOp,
        LocalAction.CASH_OPEN,
        1,
        null,
        listOf(
            LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(cashSessionId)),
            LocalScalarInput(
                LocalField.DRAWER_ID,
                LocalScalarValue.Reference(LocalRecordReference(LocalRecordKind.DRAWER, drawerId, Revision(0))),
            ),
            LocalScalarInput(LocalField.EXPECTED_CUSTODIAN_REVISION, LocalScalarValue.Integer(0)),
            LocalScalarInput(LocalField.BUSINESS_DATE, LocalScalarValue.Date("2026-08-01")),
            LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(DomainId.random())),
            LocalScalarInput(LocalField.OPENING_FLOAT, LocalScalarValue.Decimal("1000")),
            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(UtcInstant(Clock.System.now()).canonicalString())),
        ),
    )
    assertIs<LocalStageResult.Staged>(session.workflows.stage(intent))
    val recorded = assertIs<LocalOperationResult.Recorded>(session.workflows.submit(openOp))
    assertEquals(LocalRecordedDecision.APPLIED, recorded.decision, recorded.message.english)
    assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(openOp))
}

@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun frozenObserveLiveSku(
    role: String,
    session: BranchUiSession,
    skuId: DomainId,
    expectedInitial: String,
    expectedAfter: String,
    onInitial: () -> Unit,
    onConverged: () -> Unit,
) {
    assertIs<LocalWorkflowLiveViews>(session.workflows, "$role missing LocalWorkflowLiveViews")
    val uiExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "lan-b01-$role-ui").apply { isDaemon = true }
    }
    val uiDispatcher = uiExecutor.asCoroutineDispatcher()
    Dispatchers.setMain(uiDispatcher)
    val controllerScope = CoroutineScope(SupervisorJob() + uiDispatcher)
    var runtime: UkkeraRuntime? = null
    var controller: LocalWorkflowController? = null
    try {
        val borrowedSession = object : BranchUiSession by session {
            // Outer test owns session.close() so post-convergence checks still read through session.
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

        // Observe ONLY the production LocalWorkflowController's displayed state; never issue
        // a test-side session.workflows.read(...) or manual reload on RestartRequired.
        val activeController = checkNotNull(controller)
        var initialSignaled = false
        activeController.state.collect { uiState ->
            uiState.readProblem?.let { problem ->
                error("$role production LocalWorkflowController read failed: $problem")
            }
            val page = uiState.page ?: return@collect
            val displayedQty = frozenOnHandFromStockPage(page)
            if (!initialSignaled) {
                check(displayedQty == expectedInitial) {
                    "$role initial displayed quantity for $skuId: expected $expectedInitial, got $displayedQty"
                }
                initialSignaled = true
                onInitial()
            } else if (displayedQty == expectedAfter) {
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

internal suspend fun frozenExecuteRetailSaleViaUi(
    originSession: BranchUiSession,
    originActorId: DomainId,
    skuA: DomainId,
    skuB: DomainId,
): FrozenLanB01SaleOutcome {
    suspend fun stagePhysical(request: LocalRetailPhysicalRequest): OperationId {
        val prepared = originSession.retailPhysical.prepare(request)
        val prepValue = assertIs<LocalRetailPhysicalReply.Prepared>(
            prepared,
            "Prepare failed for $request: $prepared",
        ).value
        val staged = originSession.retailPhysical.stage(prepValue)
        return assertIs<LocalRetailPhysicalReply.Staged>(
            staged,
            "Stage failed for $request: $staged",
        ).value.operationId
    }

    val ordersPage = run {
        var lastReply: LocalReadResult? = null
        var available: LocalWorkflowPage? = null
        repeat(15) { attempt ->
            val reply = originSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))
            lastReply = reply
            when (reply) {
                is LocalReadResult.Available -> {
                    available = reply.page
                    return@run reply.page
                }
                is LocalReadResult.Unavailable -> {
                    if (reply.problem !in setOf(
                            LocalServiceProblem.UNAVAILABLE,
                            LocalServiceProblem.RETRY_LATER,
                            LocalServiceProblem.READ_RESTART_REQUIRED,
                        )
                    ) {
                        error("Non-retryable CHECKOUT read reply: $reply")
                    }
                    if (attempt < 14) delay(150)
                }
            }
        }
        available ?: assertIs<LocalReadResult.Available>(lastReply, "CHECKOUT read remained unavailable: $lastReply").page
    }
    val createForm = ordersPage.forms.single { it.action == LocalAction.ORDER_CREATE }
    val catalogRevision = (
        createForm.fields.filterIsInstance<LocalFormField.Scalar>()
            .single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer
        ).value

    val skuARef = ordersPage.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuA }.reference
    val skuBRef = ordersPage.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuB }.reference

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
            LocalInputLine(
                DomainId.random(),
                listOf(
                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuBRef)),
                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                ),
            ),
        ),
    )
    val createStaged = originSession.workflows.stage(createIntent)
    assertIs<LocalStageResult.Staged>(createStaged, "ORDER_CREATE not staged: $createStaged; skuARef=$skuARef; skuBRef=$skuBRef; formVer=${createForm.version}")
    val created = assertIs<LocalOperationResult.Recorded>(originSession.workflows.submit(createOp))
    assertEquals(LocalRecordedDecision.APPLIED, created.decision, created.message.english)
    assertIs<LocalAcknowledgementResult.Acknowledged>(originSession.workflows.acknowledgeRecorded(createOp))

    val beginOp = stagePhysical(LocalRetailPhysicalRequest.BeginCollection(orderId))
    assertIs<LocalRetailPhysicalReply.Progress>(originSession.retailPhysical.continueSql(beginOp))
    assertIs<LocalAcknowledgementResult.Acknowledged>(originSession.workflows.acknowledgeRecorded(beginOp))

    val orderDetail = assertIs<LocalReadResult.Available>(
        originSession.workflows.read(
            LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId)),
        ),
    ).page
    val orderRecord = orderDetail.records.single { it.reference.kind == LocalRecordKind.ORDER && it.reference.id == orderId }
    val collectionId = DomainId(orderRecord.values.single { it.label.english == "Collection ID" }.value.english)

    val lifetime = LocalRetailPhysicalLifetime()
    try {
        val startOp = stagePhysical(LocalRetailPhysicalRequest.Payment(collectionId))
        val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(
            originSession.retailPhysical.start(startOp, lifetime),
        ).value
        assertEquals(Money(Currency.EGP, 22_800), instruction.display.amount, "Frozen F-RETAIL payable must be 22,800 minor")
        val recordingOp = instruction.display.recordingOperationId
        assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
            instruction.capture(
                LocalRetailObservation.CashReceived(
                    LocalRetailEvidence(DomainId.random(), UtcInstant(Clock.System.now())),
                    Money(Currency.EGP, 25_000),
                    Money(Currency.EGP, 2_200),
                ),
            ),
        )
        withTimeout(90_000L) {
            while (true) {
                val state = originSession.retailPhysical.recover(recordingOp)
                if (state is LocalRetailPhysicalReply.Progress &&
                    state.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING
                ) {
                    break
                }
                delay(100)
            }
        }
        val applyOp = stagePhysical(
            LocalRetailPhysicalRequest.Apply(recordingOp, LocalRetailObservationPhase.ORIGINAL),
        )
        val appliedReply = originSession.retailPhysical.continueSql(applyOp)
        val applied = assertIs<LocalRetailPhysicalReply.Progress>(
            appliedReply,
            "continueSql(applyOp=$applyOp) returned $appliedReply",
        )
        assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, applied.value.state)
        assertIs<LocalAcknowledgementResult.Acknowledged>(originSession.workflows.acknowledgeRecorded(startOp))
        assertIs<LocalAcknowledgementResult.Acknowledged>(originSession.workflows.acknowledgeRecorded(applyOp))
    } finally {
        lifetime.deny()
    }

    val collectionPage = assertIs<LocalReadResult.Available>(
        originSession.workflows.read(
            LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.COLLECTION, collectionId)),
        ),
    ).page
    val finalizeForm = collectionPage.forms.single { it.action == LocalAction.SALE_FINALIZE }
    fun initialScalar(field: LocalField): LocalScalarValue =
        checkNotNull(
            finalizeForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue,
        )
    val saleId = (initialScalar(LocalField.SALE_ID) as LocalScalarValue.Identifier).value
    val stockIssueId = (initialScalar(LocalField.STOCK_ISSUE_ID) as LocalScalarValue.Identifier).value
    val finalizeOp = OperationId.random()
    val finalizeIntent = LocalCommandIntent(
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
    )
    assertIs<LocalStageResult.Staged>(originSession.workflows.stage(finalizeIntent))
    val finalized = assertIs<LocalOperationResult.Recorded>(originSession.workflows.submit(finalizeOp))
    assertEquals(LocalRecordedDecision.APPLIED, finalized.decision, finalized.message.english)
    assertIs<LocalAcknowledgementResult.Acknowledged>(originSession.workflows.acknowledgeRecorded(finalizeOp))

    return FrozenLanB01SaleOutcome(
        orderId = orderId.value,
        collectionId = collectionId.value,
        saleId = saleId.value,
        finalizeOpId = finalizeOp.value,
        originActorId = originActorId.value,
    )
}

internal suspend fun frozenVerifyNonOriginPrivacy(
    observerRole: String,
    observerSession: BranchUiSession,
    originOrderId: DomainId,
    skuA: DomainId,
    isCashierWithoutCostGrant: Boolean,
) {
    val orderLookup = observerSession.workflows.read(
        LocalWorkflowQuery(LocalWorkflow.ORDERS, search = "order:${originOrderId.value}"),
    )
    if (orderLookup is LocalReadResult.Available) {
        assertTrue(
            orderLookup.page.records.none { it.reference.kind == LocalRecordKind.ORDER && it.reference.id == originOrderId },
            "$observerRole unexpectedly saw origin's private order $originOrderId",
        )
    }
    val cashPage = assertIs<LocalReadResult.Available>(
        observerSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
    ).page
    val renderedCash = cashPage.records.flatMap { it.values }.joinToString(" | ") { "${it.label.english}=${it.value.english}" }
    assertFalse(
        renderedCash.contains("1,228.00") || renderedCash.contains("1228.00"),
        "$observerRole CASH view leaked origin drawer total: $renderedCash",
    )
    if (isCashierWithoutCostGrant) {
        val costRead = observerSession.workflows.read(
            LocalWorkflowQuery(
                LocalWorkflow.INVENTORY,
                reference = LocalRecordReference(LocalRecordKind.SKU, skuA),
                inventory = LocalInventorySection.COSTS,
            ),
        )
        val denied = assertIs<LocalReadResult.Unavailable>(
            costRead,
            "$observerRole without INVENTORY_COST_READ unexpectedly read stock costs",
        )
        assertTrue(
            denied.problem in setOf(LocalServiceProblem.DENIED, LocalServiceProblem.UNAVAILABLE),
            "$observerRole cost read returned unexpected problem: ${denied.problem}",
        )
    }
}

/**
 * Test-only OS TCP loopback transport registered via official P2pKit TransportFactory/DataTransport SPI.
 * Enables three independent OS JVM processes to communicate over real OS TCP sockets (127.0.0.1)
 * beneath official P2pKit RpcHost/RpcClient, authenticated-v2 identity, Noise encryption, and framing
 * without requiring Linux network namespace privileges.
 */
internal object TestLoopbackTcpTransportFactory : TransportFactory {
    override val descriptor: TransportDescriptor =
        TransportDescriptor(TransportKind.LAN, setOf(TransportCapability.DATA))

    override fun build(context: TransportContext): TransportPair =
        TransportPair(data = TestLoopbackTcpTransport(), discovery = null)
}

private class TestLoopbackTcpTransport : DataTransport, HasLocalTcpEndpoint {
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
                val sock = try {
                    srv.accept()
                } catch (_: IOException) {
                    break
                }
                sock.tcpNoDelay = true
                if (!incoming.trySend(TcpSocketRawConnection(sock)).isSuccess) {
                    runCatching { sock.close() }
                }
            }
        }, "pos-test-tcp-accept-${srv.localPort}").apply {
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
        TcpSocketRawConnection(sock)
    }

    override fun incomingConnections(): Flow<RawConnection> = incoming.receiveAsFlow()

    override suspend fun close() {
        if (closed.compareAndSet(false, true)) {
            stop()
            incoming.close()
        }
    }

    private class TcpSocketRawConnection(private val socket: Socket) : RawConnection {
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
                val n = try {
                    input.read(buf)
                } catch (_: IOException) {
                    -1
                }
                if (n < 0) break
                if (n > 0) emit(buf.copyOf(n))
            }
            _state.value = ConnectionState.Closed
        }.flowOn(Dispatchers.IO)

        override suspend fun close(): Unit = withContext(Dispatchers.IO) {
            if (!finished.compareAndSet(false, true)) return@withContext
            _state.value = ConnectionState.Closed
            runCatching { socket.shutdownOutput() }
            runCatching { socket.close() }
            Unit
        }
    }
}

internal object TestLoopbackTcpRpcPlatform {
    @Suppress("UNCHECKED_CAST")
    fun create(store: JvmSecureIdentityStore): RpcPlatform {
        val constructor = Class.forName("dev.p2pkit.rpc.RpcPlatform")
            .getConstructor(kotlin.jvm.functions.Function1::class.java)
        val factory = object : kotlin.jvm.functions.Function1<Any, P2pKit> {
            override fun invoke(settings: Any): P2pKit = P2pKit.create {
                val configure = settings.javaClass.getMethod("configure", P2pKitBuilder::class.java)
                configure.invoke(settings, this)
                val transportsBuilder = P2pKitBuilder::class.java
                    .getMethod("getTransportsBuilder\$p2p_core").invoke(this) as TransportsBuilder
                val registrations = TransportsBuilder::class.java
                    .getMethod("getRegistrations\$p2p_core").invoke(transportsBuilder) as MutableList<Any>
                registrations.clear()
                jvmSecureIdentityStore(store)
                transports { register(TestLoopbackTcpTransportFactory) }
                networkProvisioning { jvm() }
            }
        }
        return constructor.newInstance(factory) as RpcPlatform
    }
}
