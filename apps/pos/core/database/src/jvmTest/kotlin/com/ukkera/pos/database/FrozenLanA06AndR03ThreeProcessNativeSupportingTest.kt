package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.app.navigation.SecurityRoot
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
import java.net.InetAddress
import java.net.InetSocketAddress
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
 * Self-authored three-process, real-TCP production-binding verification for frozen cases
 * `LAN-R03` and `LAN-A06` with fixture `F-BASE` + `F-RETAIL` from
 * `qa/pos/designs/lan-master-client-v1/{cases,fixtures}.json` (under #223 / #59).
 * Frozen design files are untouched.
 *
 * Architecture:
 * - Three independent OS processes per test (Master JVM + Child JVM `client1` + Child JVM `client2`,
 *   asserting three distinct OS PIDs), three separate protected storage roots, and three separate
 *   native/SDK key owners communicating over real OS loopback TCP sockets (`127.0.0.1`) beneath
 *   official P2pKit `RpcHost`/`RpcClient` (authenticated-v2 identity, Noise encryption, framing, RPC).
 * - Uses genuine `DesktopOriginalRpcHostOwner`, `LocalOriginalRpcClientOwner`,
 *   `DesktopPairedDeviceClientCredentials` (`ENROLL` + `REOPEN`), `LocalEndpointBranchGateway`,
 *   `UkkeraRuntime`, `LocalWorkflowController`, and `AndroidSelfOwnedMasterService` over real Room/SQLite.
 *
 * Boundary disclosure: runs on Linux (`LanLinuxOriginalOs` / `LanLinuxClientTargetPlatform`) using
 * loopback OS TCP sockets under `ControllableLoopbackTcpRpcPlatform` (with real TCP fault injection
 * for lost reply / lost logout frames, without requiring Linux network namespaces). Multi-interface /
 * namespace TCP (`POS_DISPOSABLE_TCP_NAMESPACE`) and Windows/macOS/Android/iOS target-device
 * qualification remain separately tracked under #223, #63, and #61.
 */
class FrozenLanA06AndR03ThreeProcessNativeSupportingTest {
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
            maxSessions: Int,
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

        suspend fun openOperational(): Long {
            check(opened == null)
            val t0 = System.nanoTime()
            val operational = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
            val openedCoords = operational.context.materialAtOpen.coordinates
            assertEquals(coordinates.scope, openedCoords.scope, "Reopened Master scope changed")
            assertEquals(coordinates.deviceId, openedCoords.deviceId, "Reopened Master deviceId changed")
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
            return (System.nanoTime() - t0) / 1_000_000L
        }

        /** Terminates and reopens the exact same Master; returns launch-to-ready elapsed ms. */
        suspend fun reopenColdMeasuringLaunchToReadyMs(): Long {
            runtime?.close()
            runtime = null
            assertTrue(checkNotNull(opened).quiesceAndClose())
            opened = null
            return openOperational()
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
            FrozenLanA06R03ClientProcess::class.java.name,
            caseId,
            role,
            root.toString(),
        )
            .redirectErrorStream(true)
            .redirectOutput(logFile)
            .start()
    }

    private suspend fun configureFrozenRetail(
        master: MasterNode,
        skuA: DomainId,
        skuB: DomainId,
        warehouse: DomainId,
        drawerM: DomainId,
        drawerA: DomainId,
        drawerB: DomainId,
        actorM: DomainId,
        actorA: DomainId,
        actorB: DomainId,
    ) {
        val effectiveFrom = UtcInstant.parseCanonical("2026-08-01T00:00:00Z")
        val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
        val unit = id()
        master.withOwnerClient { masterEp, creds ->
            committed(masterEp.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "frozen.lan.init")))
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
                            "frozen.lan.opening",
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
    }

    private suspend fun verifyFrozenRetailAfterSaleLedgers(
        master: MasterNode,
        label: String,
        skuA: DomainId,
        skuB: DomainId,
        warehouse: DomainId,
        cashM: DomainId,
        cashA: DomainId,
        cashB: DomainId,
        sale: FrozenLanB01SaleOutcome,
    ) {
        master.withOwnerClient { endpoint, creds ->
            suspend fun readData(request: ReadRequest): StoredBytes =
                assertIs<ReadReply.Data>(endpoint.read(creds, request), request.query.toString()).payload

            val paidSale = assertIs<LocalCollectionReadResultV1.PaidSale>(
                LocalCollectionReadCodec.decode(
                    readData(LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(DomainId(sale.saleId)))),
                ),
            ).value
            assertEquals(money(22_800), paidSale.payable, "$label: payable_minor must be 22,800")
            val netMinor = paidSale.components.filter { it.kind == "ITEM_NET" }.sumOf { it.amount.minor }
            val taxMinor = paidSale.components.filter { it.kind == "ITEM_TAX" }.sumOf { it.amount.minor }
            assertEquals(20_000L, netMinor, "$label: net_minor must be 20,000")
            assertEquals(2_800L, taxMinor, "$label: tax_minor must be 2,800")

            val stockA = LocalStockQueries.decodeQuantities(readData(LocalStockCommands.quantities(skuA)))
            val stockB = LocalStockQueries.decodeQuantities(readData(LocalStockCommands.quantities(skuB)))
            assertEquals(11L, stockA.rows.single { it.position.warehouseId == warehouse }.onHand.scaled)
            assertEquals(9L, stockB.rows.single { it.position.warehouseId == warehouse }.onHand.scaled)

            val costA = LocalStockQueries.decodeCosts(readData(LocalStockCommands.costs(skuA)))
            val costB = LocalStockQueries.decodeCosts(readData(LocalStockCommands.costs(skuB)))
            val valueA = costA.rows.sumOf { it.carryingValue.minor }
            val valueB = costB.rows.sumOf { it.carryingValue.minor }
            assertEquals(44_000L, valueA, "$label: sku-A carrying value must be 44,000")
            assertEquals(54_000L, valueB, "$label: sku-B carrying value must be 54,000")
            assertEquals(10_000L, (48_000L - valueA) + (60_000L - valueB), "$label: issue_cost_minor must be 10,000")

            val dmSession = assertIs<LocalCashReadResultV1.Session>(
                LocalCashReadCodec.decode(readData(LocalCashReadCodec.request(LocalCashQueryV1.Session(cashM)))),
            ).session
            assertEquals(money(100_000), dmSession.expectedCash, "$label: D-M must stay 100,000")
            assertIs<LocalCashReadResultV1.NotAvailable>(
                LocalCashReadCodec.decode(readData(LocalCashReadCodec.request(LocalCashQueryV1.Session(cashA)))),
            )
            assertIs<LocalCashReadResultV1.NotAvailable>(
                LocalCashReadCodec.decode(readData(LocalCashReadCodec.request(LocalCashQueryV1.Session(cashB)))),
            )
        }
        master.withActorClient("cashier.a", CASHIER_PASSWORD, explicitDeviceMove = true) { endpoint, creds ->
            val raw = assertIs<ReadReply.Data>(
                endpoint.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashA))),
            ).payload
            val daSession = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(raw)).session
            assertEquals(money(122_800), daSession.expectedCash, "$label: D-A must be 122,800")
        }
        master.withActorClient("cashier.b", CASHIER_PASSWORD, explicitDeviceMove = true) { endpoint, creds ->
            val raw = assertIs<ReadReply.Data>(
                endpoint.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashB))),
            ).payload
            val dbSession = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(raw)).session
            assertEquals(money(100_000), dbSession.expectedCash, "$label: D-B must stay 100,000")
        }
    }

    /**
     * Frozen case `LAN-R03` (`F-BASE` + `F-RETAIL`, 3 independent OS processes M/C1/C2):
     * - Commits F-RETAIL sale from C1 while dropping the finalization TCP reply so C1 retains
     *   `finalizeOp` as unknown/unresolved in its encrypted client journal; C2 holds a saved
     *   pre-sale cut (`sku-A=12`, `sku-B=10`).
     * - Terminates and cold-reopens the SAME Master without WAN, verifying identical Master
     *   scope/device/SDK identity, writer exclusivity, committed `after_sale` durable ledgers,
     *   and measuring launch-to-ready separately.
     * - Reconnects C1 and C2 over fresh TCP sessions, requiring explicit reauthentication; C1
     *   recovers its original committed `finalizeOp` without duplicate debit/sale and acknowledges it;
     *   C2 converges automatically from its saved pre-restart cut (`10 -> 9`, `12 -> 11`) with
     *   `OWN_ONLY` privacy preserved.
     */
    @Test
    fun frozenLanR03SameMasterRestartRetainsAuthorityProgressAndOriginalSale(): Unit = runBlocking {
        withTimeout(300_000L) {
            val root = Files.createTempDirectory(
                Path.of(System.getProperty("user.home")),
                "pos-frozen-lan-r03-",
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
            var keepLogs = false
            try {
                master.installAndOpen("LAN R03")
                val masterClient = master.service.originalLocalClient()
                val preRestartSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                    masterClient.recoverRpcMasterOriginal(),
                ).value
                val preRestartSdkBytes = preRestartSdk.copyWireBytes()

                exchange.put("master.sdk", preRestartSdkBytes)
                exchange.putText(
                    "master.scope",
                    master.coordinates.scope.let { "${it.organizationId.value}/${it.companyId.value}/${it.branchId.value}" },
                )

                procC1 = launchClientProcess("LAN-R03", "client1", root)
                procC2 = launchClientProcess("LAN-R03", "client2", root)

                val masterPid = ProcessHandle.current().pid()
                val c1Pid = exchange.awaitText("client1.pid").toLong()
                val c2Pid = exchange.awaitText("client2.pid").toLong()
                assertEquals(
                    3,
                    setOf(masterPid, c1Pid, c2Pid).size,
                    "LAN-R03 requires three distinct OS processes: master=$masterPid, c1=$c1Pid, c2=$c2Pid",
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

                val masterReplyDropper = TcpFaultGate()
                host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                    master.factory.owner, appScope, masterClient, lan, false,
                ) {
                    ControllableLoopbackTcpRpcPlatform.create(
                        master.os.openSdkIdentityStore(master.profile),
                        serverFaultGate = masterReplyDropper,
                    )
                }
                host.acquire()
                host.start()
                val tcpPort1 = host.endpoint().port
                assertTrue(tcpPort1 > 0)
                exchange.putText("master.port", tcpPort1.toString())

                val skuA = id(); val skuB = id(); val warehouse = id()
                val drawerM = id(); val drawerA = id(); val drawerB = id()
                val cashM = id(); val cashA = id(); val cashB = id()
                configureFrozenRetail(master, skuA, skuB, warehouse, drawerM, drawerA, drawerB, actorM, actorA, actorB)

                val plan = FrozenLanA06R03Plan(
                    caseId = "LAN-R03",
                    skuA = skuA.value,
                    skuB = skuB.value,
                    drawerA = drawerA.value,
                    drawerB = drawerB.value,
                    cashA = cashA.value,
                    cashB = cashB.value,
                    actorA = actorA.value,
                    actorB = actorB.value,
                )
                exchange.putText("fixtures.plan", Json.encodeToString(FrozenLanA06R03Plan.serializer(), plan))

                suspend fun awaitKey(key: String): ByteArray = withTimeout(240_000L) {
                    while (true) {
                        exchange.read(key)?.let { return@withTimeout it }
                        listOf("client1" to procC1, "client2" to procC2).forEach { (name, proc) ->
                            if (!proc.isAlive) {
                                error("$name exited early (${proc.exitValue()}) while waiting for '$key'")
                            }
                        }
                        delay(50)
                    }
                    error("unreachable")
                }

                val mSession = master.signInLocalUi().also { masterUi = it }
                frozenOpenCashDrawerViaUi(mSession, drawerM, cashM)

                awaitKey("client1.drawer-open")
                awaitKey("client2.saved-pre-sale-cut")

                // Trigger C1 to commit the F-RETAIL sale while Master drops the TCP finalization reply
                // immediately AFTER durable Room commit of PaidSale(saleId). Reuse one owner session
                // so the outbound socket check performs only a lightweight Room read (no Argon2id sign-in loop).
                exchange.putText("r03.commit-with-lost-reply", "go")
                val armedSaleId = DomainId(awaitKey("client1.finalize-armed").decodeToString())
                val saleOutcome = master.withOwnerClient { ep, creds ->
                    try {
                        masterReplyDropper.armDropOutboundWhen {
                            runBlocking {
                                val reply = ep.read(
                                    creds,
                                    LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(armedSaleId)),
                                )
                                val committed = reply is ReadReply.Data &&
                                    LocalCollectionReadCodec.decode(reply.payload) is LocalCollectionReadResultV1.PaidSale
                                if (committed) masterReplyDropper.blockAllOutbound.set(true)
                                committed
                            }
                        }
                        exchange.putText("master.finalize-drop-armed", "armed")
                        val outcome = Json.decodeFromString(
                            FrozenLanB01SaleOutcome.serializer(),
                            awaitKey("client1.sale-unknown-committed").decodeToString(),
                        )
                        // Confirm Master has genuinely committed SALE_FINALIZE in durable Room storage.
                        withTimeout(30_000L) {
                            while (true) {
                                val reply = ep.read(
                                    creds,
                                    LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(DomainId(outcome.saleId))),
                                )
                                val committedOnMaster = reply is ReadReply.Data &&
                                    LocalCollectionReadCodec.decode(reply.payload) is LocalCollectionReadResultV1.PaidSale
                                if (committedOnMaster) break
                                delay(100)
                            }
                        }
                        outcome
                    } finally {
                        masterReplyDropper.disarm()
                    }
                }

                // Terminate and cold-reopen the SAME Master without WAN; measure launch-to-ready separately.
                runCatching { masterUi?.close() }; masterUi = null
                runCatching { host.close() }; host = null
                val launchToReadyMs = master.reopenColdMeasuringLaunchToReadyMs()
                println("LAN_R03_LAUNCH_TO_READY_MS=$launchToReadyMs")
                assertTrue(launchToReadyMs in 0..60_000L, "LAN-R03 launch-to-ready exceeded 60s target: ${launchToReadyMs}ms")

                // Assert identical Master SDK original identity & writer exclusivity on the reopened Master.
                val reopenedClient = master.service.originalLocalClient()
                val postRestartSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                    reopenedClient.recoverRpcMasterOriginal(),
                ).value
                assertContentEquals(
                    preRestartSdkBytes,
                    postRestartSdk.copyWireBytes(),
                    "Reopened Master must retain exact original SDK identity bytes",
                )
                val secondWriterAttempt = DesktopSelfOwnedInstallationOwner.open(master.os, master.profile)
                assertFalse(
                    secondWriterAttempt is SelfOwnedNativeOpenResult.Opened,
                    "Writer exclusivity breached: second Master open succeeded while primary writer was active",
                )

                // Assert durable committed after_sale ledgers survived cold restart before any client reconnects.
                verifyFrozenRetailAfterSaleLedgers(master, "LAN-R03 post-restart", skuA, skuB, warehouse, cashM, cashA, cashB, saleOutcome)

                // Restart RpcHost on the reopened Master and publish new TCP port for fresh client reconnections.
                host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                    master.factory.owner, appScope, reopenedClient, lan, false,
                ) {
                    ControllableLoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(master.profile))
                }
                host.acquire()
                host.start()
                val tcpPort2 = host.endpoint().port
                assertTrue(tcpPort2 > 0)
                exchange.putText("master.port.after-restart", tcpPort2.toString())

                // Await C1 recovering its original unknown finalizeOp + C2 converging automatically after restart.
                awaitKey("client1.r03-recovered")
                awaitKey("client2.r03-converged")

                exchange.putText("clients.release", "done")
                assertTrue(checkNotNull(procC1).waitFor(60, TimeUnit.SECONDS), "client1 timed out")
                assertTrue(checkNotNull(procC2).waitFor(60, TimeUnit.SECONDS), "client2 timed out")
                assertEquals(0, procC1.exitValue(), "client1 failed:\n${Files.readString(root.resolve("client1.log"))}")
                assertEquals(0, procC2.exitValue(), "client2 failed:\n${Files.readString(root.resolve("client2.log"))}")

                // Final durable verification: zero duplicate sale/debit after C1 recovery.
                verifyFrozenRetailAfterSaleLedgers(master, "LAN-R03 post-recovery", skuA, skuB, warehouse, cashM, cashA, cashB, saleOutcome)
            } catch (failure: Throwable) {
                keepLogs = true
                val c1Log = runCatching { Files.readString(root.resolve("client1.log")) }.getOrDefault("<no client1.log>")
                val c2Log = runCatching { Files.readString(root.resolve("client2.log")) }.getOrDefault("<no client2.log>")
                System.err.println("FrozenLanR03 failed: ${failure.message}\n--- client1.log ---\n$c1Log\n--- client2.log ---\n$c2Log")
                throw failure
            } finally {
                withContext(NonCancellable) {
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

    /**
     * Frozen case `LAN-A06` (`F-BASE` + `F-RETAIL`, 3 independent OS processes M/C1/C2):
     * - C1 (`actor-A`) holds a live private UI subscription (`LocalWorkflowController` on CASH/ORDERS)
     *   plus an uncertain/unacknowledged `F-RETAIL` sale finalization in `actor-A`'s encrypted journal.
     * - C1 locks/logs out via `UkkeraRuntime.signOut()` while remote logout fails over TCP (`dropNextOutbound`):
     *   local lock is immediate, active tokens/private UI/subscriptions clear, late `actor-A` calls fail,
     *   and pending logout revocation remains tracked (`pendingRevocations == 1`, `cleanupNeedsAttention == true`).
     * - M backend continues serving C2 (`actor-B`) uninterrupted.
     * - `actor-B` (`LocalSessionPolicy(1)`, active on C2) explicitly signs into C1: without consent gets
     *   `DEVICE_MOVE_REQUIRED`; with explicit device-move consent signs in cleanly, sees ZERO `actor-A`
     *   private frames/orders/drawer totals/pending intents, and sees intact `D-B = 100,000` (zero custody
     *   closure/transfer/duplication).
     * - C1 UI restarts: starts locked (`SecurityRoot.BOOTSTRAP`), stored tokens are revocation material only
     *   (never automatic login), and `retryCleanup()` genuinely settles pending revocations to `0`.
     * - `actor-A`'s unresolved monetary identity/evidence and `D-A = 122,800` remain intact and recoverable
     *   solely by `actor-A` after fresh explicit sign-in.
     */
    @Test
    fun frozenLanA06LogoutSwitchAndStaleCallbackPrivacy(): Unit = runBlocking {
        withTimeout(300_000L) {
            val root = Files.createTempDirectory(
                Path.of(System.getProperty("user.home")),
                "pos-frozen-lan-a06-",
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
            var keepLogs = false
            try {
                master.installAndOpen("LAN A06")
                val masterClient = master.service.originalLocalClient()
                val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                    masterClient.recoverRpcMasterOriginal(),
                ).value

                exchange.put("master.sdk", masterSdk.copyWireBytes())
                exchange.putText(
                    "master.scope",
                    master.coordinates.scope.let { "${it.organizationId.value}/${it.companyId.value}/${it.branchId.value}" },
                )

                procC1 = launchClientProcess("LAN-A06", "client1", root)
                procC2 = launchClientProcess("LAN-A06", "client2", root)

                val masterPid = ProcessHandle.current().pid()
                val c1Pid = exchange.awaitText("client1.pid").toLong()
                val c2Pid = exchange.awaitText("client2.pid").toLong()
                assertEquals(
                    3,
                    setOf(masterPid, c1Pid, c2Pid).size,
                    "LAN-A06 requires three distinct OS processes: master=$masterPid, c1=$c1Pid, c2=$c2Pid",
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
                // actor-B has maxSessions=1 so signing actor-B into C1 while active on C2 genuinely
                // requires explicit device-move consent (SignInFailure.DEVICE_MOVE_REQUIRED -> explicitDeviceMove=true).
                for ((role, login, actor, maxSessions) in listOf(
                    Quad("client1", "cashier.a", actorA, 2),
                    Quad("client2", "cashier.b", actorB, 1),
                )) {
                    val req = DomainId.random()
                    val def = master.cashierAccount(actor, login, admittedDevices.toSet(), maxSessions = maxSessions)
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

                val masterReplyDropper = TcpFaultGate()
                host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                    master.factory.owner, appScope, masterClient, lan, false,
                ) {
                    ControllableLoopbackTcpRpcPlatform.create(
                        master.os.openSdkIdentityStore(master.profile),
                        serverFaultGate = masterReplyDropper,
                    )
                }
                host.acquire()
                host.start()
                val tcpPort = host.endpoint().port
                assertTrue(tcpPort > 0)
                exchange.putText("master.port", tcpPort.toString())

                val skuA = id(); val skuB = id(); val warehouse = id()
                val drawerM = id(); val drawerA = id(); val drawerB = id()
                val cashM = id(); val cashA = id(); val cashB = id()
                configureFrozenRetail(master, skuA, skuB, warehouse, drawerM, drawerA, drawerB, actorM, actorA, actorB)

                val plan = FrozenLanA06R03Plan(
                    caseId = "LAN-A06",
                    skuA = skuA.value,
                    skuB = skuB.value,
                    drawerA = drawerA.value,
                    drawerB = drawerB.value,
                    cashA = cashA.value,
                    cashB = cashB.value,
                    actorA = actorA.value,
                    actorB = actorB.value,
                )
                exchange.putText("fixtures.plan", Json.encodeToString(FrozenLanA06R03Plan.serializer(), plan))

                suspend fun awaitKey(key: String): ByteArray = withTimeout(240_000L) {
                    while (true) {
                        exchange.read(key)?.let { return@withTimeout it }
                        listOf("client1" to procC1, "client2" to procC2).forEach { (name, proc) ->
                            if (!proc.isAlive) {
                                error("$name exited early (${proc.exitValue()}) while waiting for '$key'")
                            }
                        }
                        delay(50)
                    }
                    error("unreachable")
                }

                val mSession = master.signInLocalUi().also { masterUi = it }
                frozenOpenCashDrawerViaUi(mSession, drawerM, cashM)

                awaitKey("client1.drawer-open")
                awaitKey("client2.drawer-open")

                exchange.putText("a06.run", "go")
                val armedSaleId = DomainId(awaitKey("client1.finalize-armed").decodeToString())
                val saleOutcome = master.withOwnerClient { ep, creds ->
                    try {
                        masterReplyDropper.armDropOutboundWhen {
                            runBlocking {
                                val reply = ep.read(
                                    creds,
                                    LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(armedSaleId)),
                                )
                                reply is ReadReply.Data &&
                                    LocalCollectionReadCodec.decode(reply.payload) is LocalCollectionReadResultV1.PaidSale
                            }
                        }
                        exchange.putText("master.finalize-drop-armed", "armed")
                        Json.decodeFromString(
                            FrozenLanB01SaleOutcome.serializer(),
                            awaitKey("client1.a06-completed").decodeToString(),
                        )
                    } finally {
                        masterReplyDropper.disarm()
                    }
                }
                awaitKey("client2.a06-healthy-during-c1-logout")

                exchange.putText("clients.release", "done")
                assertTrue(checkNotNull(procC1).waitFor(60, TimeUnit.SECONDS), "client1 timed out")
                assertTrue(checkNotNull(procC2).waitFor(60, TimeUnit.SECONDS), "client2 timed out")
                assertEquals(0, procC1.exitValue(), "client1 failed:\n${Files.readString(root.resolve("client1.log"))}")
                assertEquals(0, procC2.exitValue(), "client2 failed:\n${Files.readString(root.resolve("client2.log"))}")

                // Verify Master durable ledgers & drawers separately (no custody closure/transfer/duplication).
                verifyFrozenRetailAfterSaleLedgers(master, "LAN-A06 post-switch", skuA, skuB, warehouse, cashM, cashA, cashB, saleOutcome)
            } catch (failure: Throwable) {
                keepLogs = true
                val c1Log = runCatching { Files.readString(root.resolve("client1.log")) }.getOrDefault("<no client1.log>")
                val c2Log = runCatching { Files.readString(root.resolve("client2.log")) }.getOrDefault("<no client2.log>")
                System.err.println("FrozenLanA06 failed: ${failure.message}\n--- client1.log ---\n$c1Log\n--- client2.log ---\n$c2Log")
                throw failure
            } finally {
                withContext(NonCancellable) {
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

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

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
internal data class FrozenLanA06R03Plan(
    val caseId: String,
    val skuA: String,
    val skuB: String,
    val drawerA: String,
    val drawerB: String,
    val cashA: String,
    val cashB: String,
    val actorA: String,
    val actorB: String,
)

/** Separate child JVM OS process for C1 / C2 in FrozenLanA06AndR03ThreeProcessNativeSupportingTest. */
internal object FrozenLanA06R03ClientProcess {
    private const val CASHIER_PASSWORD = "synthetic-cashier-pass-2026"

    private class ClientBundle(
        val rpc: LocalOriginalRpcClientOwner,
        val journals: DesktopPairedDeviceClientCredentials,
        val gateway: LocalEndpointBranchGateway,
        val faultGate: TcpFaultGate,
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

                val tcpPort1 = exchange.awaitText("master.port").toInt()
                val plan = Json.decodeFromString(FrozenLanA06R03Plan.serializer(), exchange.awaitText("fixtures.plan"))
                val lan = frozenActivePrivateLan()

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
                    return ClientBundle(heldRpc, heldJournals, heldGateway, faultGate)
                }

                if (role == "client2") {
                    exchange.await("client1.connected")
                }
                bundle = openClientBundle(tcpPort1, firstOpen = true, existingTarget = target).also {
                    initialTarget = null
                }
                if (role == "client1") {
                    exchange.putText("client1.connected", "connected")
                }

                val skuA = DomainId(plan.skuA)
                val skuB = DomainId(plan.skuB)
                val drawerA = DomainId(plan.drawerA)
                val drawerB = DomainId(plan.drawerB)
                val cashA = DomainId(plan.cashA)
                val cashB = DomainId(plan.cashB)
                val actorA = DomainId(plan.actorA)

                when (caseId) {
                    "LAN-R03" -> {
                        if (role == "client1") {
                            val ui1 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                checkNotNull(bundle).gateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), false),
                            ).session
                            frozenOpenCashDrawerViaUi(ui1, drawerA, cashA)
                            exchange.putText("client1.drawer-open", "opened")

                            exchange.await("r03.commit-with-lost-reply")
                            val outcome = executeRetailSaleWithDroppedFinalizeReply(
                                ui1, actorA, skuA, skuB, exchange,
                            )
                            ui1.close()
                            checkNotNull(bundle).closeAll()
                            bundle = null
                            exchange.putText(
                                "client1.sale-unknown-committed",
                                Json.encodeToString(FrozenLanB01SaleOutcome.serializer(), outcome),
                            )

                            // Await reopened Master port, reconnect cleanly, explicitly reauthenticate,
                            // verify pending unknown finalizeOp, recover exact original APPLIED result,
                            // acknowledge it, and verify durable post-recovery state.
                            val tcpPort2 = exchange.awaitText("master.port.after-restart").toInt()
                            bundle = openClientBundle(tcpPort2, firstOpen = false, existingTarget = null)
                            exchange.putText("client1.reconnected", "reconnected")

                            // Verify fresh UkkeraRuntime starts locked (stored tokens are not auto-login).
                            assertRuntimeStartsLocked(checkNotNull(bundle).gateway)

                            // Clean up prior session token from pre-restart, then explicitly reauthenticate.
                            checkNotNull(bundle).gateway.retryCleanup()
                            val ui2 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                checkNotNull(bundle).gateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), true),
                            ).session
                            val finalizeOp = OperationId(outcome.finalizeOpId)
                            val pending = assertIs<LocalPendingResult.Available>(ui2.workflows.pending())
                            assertTrue(
                                pending.operations.any { it.operationId == finalizeOp },
                                "LAN-R03 C1 must retain unknown finalizeOp $finalizeOp in pending after Master restart",
                            )
                            val recovered = assertIs<LocalOperationResult.Recorded>(ui2.workflows.lookup(finalizeOp))
                            assertEquals(LocalRecordedDecision.APPLIED, recovered.decision, recovered.message.english)
                            assertIs<LocalAcknowledgementResult.Acknowledged>(ui2.workflows.acknowledgeRecorded(finalizeOp))
                            val afterAck = assertIs<LocalPendingResult.Available>(ui2.workflows.pending())
                            assertTrue(
                                afterAck.operations.none { it.operationId == finalizeOp },
                                "Acknowledged finalizeOp must leave pending list",
                            )
                            val readSkuA = assertIs<LocalReadResult.Available>(
                                ui2.workflows.read(
                                    LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA)),
                                ),
                            )
                            assertEquals("11", frozenOnHandFromStockPage(readSkuA.page))
                            val cashPage = assertIs<LocalReadResult.Available>(
                                ui2.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
                            ).page
                            val renderedCash = cashPage.records.flatMap { it.values }.joinToString(" | ") { "${it.label.english}=${it.value.english}" }
                            assertTrue(
                                renderedCash.contains("1,228.00") || renderedCash.contains("1228.00"),
                                "C1 D-A expected 1,228.00 after recovery, got: $renderedCash",
                            )
                            exchange.putText("client1.r03-recovered", "recovered")
                            exchange.await("clients.release")
                            assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
                        } else {
                            // client2: open drawer, save pre-sale current cut (skuA=12, skuB=10),
                            // disconnect before restart, reconnect after Master restart, reauthenticate,
                            // and verify automatic convergence to skuA=11, skuB=9 + OWN_ONLY privacy.
                            val ui1 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                checkNotNull(bundle).gateway.signIn("cashier.b", CASHIER_PASSWORD.toCharArray(), false),
                            ).session
                            frozenOpenCashDrawerViaUi(ui1, drawerB, cashB)
                            val preSkuA = assertIs<LocalReadResult.Available>(
                                ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA))),
                            )
                            val preSkuB = assertIs<LocalReadResult.Available>(
                                ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuB))),
                            )
                            assertEquals("12", frozenOnHandFromStockPage(preSkuA.page))
                            assertEquals("10", frozenOnHandFromStockPage(preSkuB.page))
                            exchange.putText("client2.saved-pre-sale-cut", "12/10")

                            val saleOutcome = Json.decodeFromString(
                                FrozenLanB01SaleOutcome.serializer(),
                                exchange.awaitText("client1.sale-unknown-committed"),
                            )
                            ui1.close()
                            checkNotNull(bundle).closeAll()
                            bundle = null

                            val tcpPort2 = exchange.awaitText("master.port.after-restart").toInt()
                            exchange.await("client1.reconnected")
                            bundle = openClientBundle(tcpPort2, firstOpen = false, existingTarget = null)
                            assertRuntimeStartsLocked(checkNotNull(bundle).gateway)
                            checkNotNull(bundle).gateway.retryCleanup()
                            val ui2 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                checkNotNull(bundle).gateway.signIn("cashier.b", CASHIER_PASSWORD.toCharArray(), true),
                            ).session
                            val postSkuA = assertIs<LocalReadResult.Available>(
                                ui2.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA))),
                            )
                            val postSkuB = assertIs<LocalReadResult.Available>(
                                ui2.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuB))),
                            )
                            assertEquals("11", frozenOnHandFromStockPage(postSkuA.page))
                            assertEquals("9", frozenOnHandFromStockPage(postSkuB.page))
                            frozenVerifyNonOriginPrivacy(
                                "client2", ui2, DomainId(saleOutcome.orderId), skuA,
                                isCashierWithoutCostGrant = true,
                            )
                            exchange.putText("client2.r03-converged", "11/9-private")
                            exchange.await("clients.release")
                            assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
                        }
                    }

                    "LAN-A06" -> {
                        if (role == "client1") {
                            val ui1 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                checkNotNull(bundle).gateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), false),
                            ).session
                            frozenOpenCashDrawerViaUi(ui1, drawerA, cashA)
                            exchange.putText("client1.drawer-open", "opened")
                            exchange.await("a06.run")

                            // Step 1: Commit F-RETAIL sale with dropped TCP finalization reply so actor-A
                            // retains finalizeOp as unknown/unresolved in actor-A's encrypted intent journal.
                            val outcome = executeRetailSaleWithDroppedFinalizeReply(
                                ui1, actorA, skuA, skuB, exchange,
                            )
                            ui1.close()
                            checkNotNull(bundle).closeAll()
                            bundle = null

                            // Step 2: Reconnect TCP cleanly, settle Step 1's unrevoked session so pendingRevocations
                            // starts cleanly at 0, then sign actor-A into genuine UkkeraRuntime +
                            // LocalWorkflowController holding actor-A's live private CASH view & unresolved finalizeOp.
                            bundle = openClientBundle(tcpPort1, firstOpen = false, existingTarget = null)
                            val activeBundle = checkNotNull(bundle)
                            assertEquals(
                                0,
                                activeBundle.gateway.retryCleanup().pendingRevocations,
                                "Pre-step cleanup must settle Step 1's disconnected session before Step 3 logout test",
                            )
                            val uiExecutor = Executors.newSingleThreadExecutor { r ->
                                Thread(r, "lan-a06-c1-ui").apply { isDaemon = true }
                            }
                            val uiDispatcher = uiExecutor.asCoroutineDispatcher()
                            Dispatchers.setMain(uiDispatcher)
                            val controllerScope = CoroutineScope(SupervisorJob() + uiDispatcher)
                            var appRuntime: UkkeraRuntime? = null
                            var controllerA: LocalWorkflowController? = null
                            try {
                                val runtime1 = UkkeraRuntime(
                                    AppDependencies(
                                        branchGateway = activeBundle.gateway,
                                        platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                                    ),
                                ).also { appRuntime = it }
                                withContext(uiDispatcher) {
                                    runtime1.openSignIn(false, runtime1.navigator.token())
                                    runtime1.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), runtime1.navigator.token())
                                }
                                withTimeout(30_000L) {
                                    while (runtime1.navigator.state.value.root != SecurityRoot.BRANCH_WORKSPACE) {
                                        delay(25)
                                    }
                                }
                                val sessionA = checkNotNull(
                                    withContext(uiDispatcher) { runtime1.localSessionFor(runtime1.navigator.token()) },
                                ) { "actor-A session not active in UkkeraRuntime" }
                                val ctrlA = withContext(uiDispatcher) {
                                    LocalWorkflowController(runtime1, sessionA, runtime1.navigator.token(), controllerScope).also {
                                        controllerA = it
                                        it.activate(LocalWorkflow.CASH)
                                    }
                                }
                                // Wait for actor-A's private CASH view (1,228.00) to render.
                                withTimeout(30_000L) {
                                    while (true) {
                                        val page = ctrlA.state.value.page
                                        val text = page?.records.orEmpty().flatMap { it.values }.joinToString("|") { it.value.english }
                                        if (text.contains("1,228.00") || text.contains("1228.00")) break
                                        delay(25)
                                    }
                                }
                                val finalizeOp = OperationId(outcome.finalizeOpId)
                                val pendingA = assertIs<LocalPendingResult.Available>(sessionA.workflows.pending())
                                assertTrue(pendingA.operations.any { it.operationId == finalizeOp })

                                // Step 3: Lose remote logout reply over real TCP, then invoke UkkeraRuntime.signOut().
                                activeBundle.faultGate.dropNextOutbound.set(true)
                                withContext(uiDispatcher) { runtime1.signOut() }

                                // Immediate local lock & UI clearance:
                                assertEquals(SecurityRoot.BOOTSTRAP, runtime1.navigator.state.value.root)
                                assertTrue(runtime1.presentation.value.locallyLocked)
                                assertFalse(sessionA.isCurrent(), "actor-A session must retire immediately on local lock")

                                // Wait for background lost remote logout to settle as UNRESOLVED (cleanupNeedsAttention=true).
                                withTimeout(30_000L) {
                                    while (runtime1.presentation.value.revocationPending) {
                                        delay(25)
                                    }
                                }
                                assertTrue(
                                    runtime1.presentation.value.cleanupNeedsAttention,
                                    "Lost remote logout must surface cleanupNeedsAttention=true",
                                )
                                assertEquals(
                                    1,
                                    activeBundle.gateway.cleanupStatus().pendingRevocations,
                                    "Pending logout revocation must remain tracked until genuine settlement",
                                )

                                // Deliver late actor-A callback / stale read after lock: must be refused.
                                val lateRead = sessionA.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH))
                                assertIs<LocalReadResult.Unavailable>(
                                    lateRead,
                                    "Late actor-A read must be refused after local lock",
                                )

                                // Signal C2 to verify Master continues serving C2 normally while C1 logout is pending.
                                exchange.putText("a06.c1-locked-pending", "locked")
                                exchange.await("client2.a06-healthy-during-c1-logout")

                                withContext(uiDispatcher) {
                                    controllerA?.close(); controllerA = null
                                    runtime1.close(); appRuntime = null
                                }
                            } finally {
                                withContext(NonCancellable) {
                                    runCatching { withContext(uiDispatcher) { controllerA?.close(); appRuntime?.close() } }
                                    controllerScope.cancel()
                                    Dispatchers.resetMain()
                                    uiDispatcher.close()
                                    uiExecutor.shutdownNow()
                                }
                            }
                            activeBundle.closeAll()
                            bundle = null

                            // Step 4: Reconnect TCP cleanly and explicitly sign actor-B (active on C2 with
                            // LocalSessionPolicy(1)) into C1 with required device-move consent.
                            // actor-B is signing into C1 for the first time, so actorIntentAction=ENROLL
                            // creates actor-B's separate encrypted intent journal while device custody is REOPEN.
                            bundle = openClientBundle(
                                tcpPort1,
                                firstOpen = false,
                                existingTarget = null,
                                actorIntentAction = LocalPairedDeviceCredentialJournalAction.ENROLL,
                            )
                            val switchBundle = checkNotNull(bundle)
                            assertEquals(
                                1,
                                switchBundle.gateway.cleanupStatus().pendingRevocations,
                                "actor-A pending revocation must survive C1 reconnect before settlement",
                            )
                            val withoutConsent = switchBundle.gateway.signIn("cashier.b", CASHIER_PASSWORD.toCharArray(), explicitDeviceMove = false)
                            assertEquals(
                                SignInResult.Rejected(SignInFailure.DEVICE_MOVE_REQUIRED),
                                withoutConsent,
                                "Signing actor-B into C1 while active on C2 must require explicit device-move consent",
                            )
                            val sessionB = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                switchBundle.gateway.signIn("cashier.b", CASHIER_PASSWORD.toCharArray(), explicitDeviceMove = true),
                            ).session

                            // Assert ZERO actor-A private frames, orders, D-A totals, or unresolved intents appear to actor-B.
                            frozenVerifyNonOriginPrivacy(
                                "client1-as-actorB", sessionB, DomainId(outcome.orderId), skuA,
                                isCashierWithoutCostGrant = true,
                            )
                            val pendingB = assertIs<LocalPendingResult.Available>(sessionB.workflows.pending())
                            val finalizeOp = OperationId(outcome.finalizeOpId)
                            assertTrue(
                                pendingB.operations.none { it.operationId == finalizeOp },
                                "actor-A unresolved finalizeOp must not leak or replay under actor-B",
                            )
                            val cashPageB = assertIs<LocalReadResult.Available>(
                                sessionB.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
                            ).page
                            val renderedCashB = cashPageB.records.flatMap { it.values }.joinToString(" | ") { "${it.label.english}=${it.value.english}" }
                            assertTrue(
                                renderedCashB.contains("1,000.00") || renderedCashB.contains("1000.00"),
                                "actor-B D-B must stay intact at 1,000.00, got: $renderedCashB",
                            )
                            assertFalse(
                                renderedCashB.contains("1,228.00") || renderedCashB.contains("1228.00"),
                                "actor-A D-A leaked to actor-B: $renderedCashB",
                            )
                            // Close actor-B UI without revoking to simulate abrupt UI restart.
                            sessionB.close()
                            switchBundle.closeAll()
                            bundle = null

                            // Step 5: Restart C1 UI over persisted credentials; verify locked startup,
                            // stored tokens are revocation-only (not auto-login), and genuine retryCleanup().
                            bundle = openClientBundle(tcpPort1, firstOpen = false, existingTarget = null)
                            val restartBundle = checkNotNull(bundle)
                            assertRuntimeStartsLocked(restartBundle.gateway)
                            val beforeCleanup = restartBundle.gateway.cleanupStatus()
                            assertTrue(
                                beforeCleanup.pendingRevocations >= 1,
                                "Stored restart tokens must remain tracked for revocation cleanup",
                            )
                            val afterCleanup = restartBundle.gateway.retryCleanup()
                            assertEquals(0, afterCleanup.pendingRevocations, "retryCleanup must settle all pending revocations")

                            // Step 6: Fresh explicit actor-A login recovers actor-A's original unresolved finalizeOp.
                            val sessionA2 = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                restartBundle.gateway.signIn("cashier.a", CASHIER_PASSWORD.toCharArray(), false),
                            ).session
                            val pendingA2 = assertIs<LocalPendingResult.Available>(sessionA2.workflows.pending())
                            assertTrue(
                                pendingA2.operations.any { it.operationId == finalizeOp },
                                "actor-A unresolved finalizeOp must survive actor-B session and UI restart",
                            )
                            val recovered = assertIs<LocalOperationResult.Recorded>(sessionA2.workflows.lookup(finalizeOp))
                            assertEquals(LocalRecordedDecision.APPLIED, recovered.decision, recovered.message.english)
                            assertIs<LocalAcknowledgementResult.Acknowledged>(sessionA2.workflows.acknowledgeRecorded(finalizeOp))
                            assertEquals(LocalSessionEndResult.REVOKED, sessionA2.logout())

                            exchange.putText(
                                "client1.a06-completed",
                                Json.encodeToString(FrozenLanB01SaleOutcome.serializer(), outcome),
                            )
                            exchange.await("clients.release")
                        } else {
                            // client2: sign in actor-B, open D-B, keep serving while C1 undergoes lost logout,
                            // verify Master serves C2 cleanly before C1 takes over actor-B via explicit device move.
                            val uiB = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                checkNotNull(bundle).gateway.signIn("cashier.b", CASHIER_PASSWORD.toCharArray(), false),
                            ).session
                            frozenOpenCashDrawerViaUi(uiB, drawerB, cashB)
                            exchange.putText("client2.drawer-open", "opened")

                            exchange.await("a06.c1-locked-pending")
                            val readSkuA = assertIs<LocalReadResult.Available>(
                                uiB.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA))),
                            )
                            assertEquals("11", frozenOnHandFromStockPage(readSkuA.page))
                            val cashRead = assertIs<LocalReadResult.Available>(
                                uiB.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
                            ).page
                            val rendered = cashRead.records.flatMap { it.values }.joinToString(" | ") { "${it.label.english}=${it.value.english}" }
                            assertTrue(rendered.contains("1,000.00") || rendered.contains("1000.00"))
                            exchange.putText("client2.a06-healthy-during-c1-logout", "healthy")

                            exchange.await("clients.release")
                            uiB.close()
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

    /**
     * Runs exact F-RETAIL sale through payment capture/apply, stages SALE_FINALIZE, then drops the
     * incoming TCP reply frame after Master commits SALE_FINALIZE so the client genuinely receives
     * `LocalOperationResult.Unresolved` while Master holds the committed sale.
     */
    private suspend fun executeRetailSaleWithDroppedFinalizeReply(
        originSession: BranchUiSession,
        originActorId: DomainId,
        skuA: DomainId,
        skuB: DomainId,
        exchange: LanFixtureExchange,
    ): FrozenLanB01SaleOutcome {
        suspend fun stagePhysical(request: LocalRetailPhysicalRequest): OperationId {
            val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(originSession.retailPhysical.prepare(request)).value
            return assertIs<LocalRetailPhysicalReply.Staged>(originSession.retailPhysical.stage(prepared)).value.operationId
        }

        val ordersPage = assertIs<LocalReadResult.Available>(
            originSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT)),
        ).page
        val createForm = ordersPage.forms.single { it.action == LocalAction.ORDER_CREATE }
        val catalogRevision = (
            createForm.fields.filterIsInstance<LocalFormField.Scalar>()
                .single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer
            ).value
        val skuARef = ordersPage.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuA }.reference
        val skuBRef = ordersPage.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuB }.reference

        val orderId = DomainId.random()
        val createOp = OperationId.random()
        assertIs<LocalStageResult.Staged>(
            originSession.workflows.stage(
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
                    listOf(
                        LocalInputLine(DomainId.random(), listOf(LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuARef)), LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")))),
                        LocalInputLine(DomainId.random(), listOf(LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuBRef)), LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")))),
                    ),
                ),
            ),
        )
        val created = assertIs<LocalOperationResult.Recorded>(originSession.workflows.submit(createOp))
        assertEquals(LocalRecordedDecision.APPLIED, created.decision, created.message.english)
        assertIs<LocalAcknowledgementResult.Acknowledged>(originSession.workflows.acknowledgeRecorded(createOp))

        val beginOp = stagePhysical(LocalRetailPhysicalRequest.BeginCollection(orderId))
        assertIs<LocalRetailPhysicalReply.Progress>(originSession.retailPhysical.continueSql(beginOp))
        assertIs<LocalAcknowledgementResult.Acknowledged>(originSession.workflows.acknowledgeRecorded(beginOp))

        val orderDetail = assertIs<LocalReadResult.Available>(
            originSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId))),
        ).page
        val orderRecord = orderDetail.records.single { it.reference.kind == LocalRecordKind.ORDER && it.reference.id == orderId }
        val collectionId = DomainId(orderRecord.values.single { it.label.english == "Collection ID" }.value.english)

        val lifetime = LocalRetailPhysicalLifetime()
        try {
            val startOp = stagePhysical(LocalRetailPhysicalRequest.Payment(collectionId))
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(originSession.retailPhysical.start(startOp, lifetime)).value
            assertEquals(Money(Currency.EGP, 22_800), instruction.display.amount)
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
                    if (state is LocalRetailPhysicalReply.Progress && state.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                    delay(100)
                }
            }
            val applyOp = stagePhysical(LocalRetailPhysicalRequest.Apply(recordingOp, LocalRetailObservationPhase.ORIGINAL))
            val applied = assertIs<LocalRetailPhysicalReply.Progress>(originSession.retailPhysical.continueSql(applyOp))
            assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, applied.value.state)
            assertIs<LocalAcknowledgementResult.Acknowledged>(originSession.workflows.acknowledgeRecorded(startOp))
            assertIs<LocalAcknowledgementResult.Acknowledged>(originSession.workflows.acknowledgeRecorded(applyOp))
        } finally {
            lifetime.deny()
        }

        val collectionPage = assertIs<LocalReadResult.Available>(
            originSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.COLLECTION, collectionId))),
        ).page
        val finalizeForm = collectionPage.forms.single { it.action == LocalAction.SALE_FINALIZE }
        fun initialScalar(field: LocalField): LocalScalarValue =
            checkNotNull(finalizeForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue)
        val saleId = (initialScalar(LocalField.SALE_ID) as LocalScalarValue.Identifier).value
        val stockIssueId = (initialScalar(LocalField.STOCK_ISSUE_ID) as LocalScalarValue.Identifier).value
        val finalizeOp = OperationId.random()
        assertIs<LocalStageResult.Staged>(
            originSession.workflows.stage(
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
        // Signal Master to arm its post-commit TCP reply dropper for this exact saleId, then submit.
        // Master executes SALE_FINALIZE, commits PaidSale(saleId) durably to Room, and drops the
        // outbound TCP reply socket before writing a single byte of the reply back to C1.
        exchange.putText("client1.finalize-armed", saleId.value)
        exchange.await("master.finalize-drop-armed")
        val outcome = originSession.workflows.submit(finalizeOp)
        assertIs<LocalOperationResult.Unresolved>(
            outcome,
            "Expected LocalOperationResult.Unresolved when SALE_FINALIZE TCP reply is dropped, got: $outcome",
        )
        return FrozenLanB01SaleOutcome(
            orderId = orderId.value,
            collectionId = collectionId.value,
            saleId = saleId.value,
            finalizeOpId = finalizeOp.value,
            originActorId = originActorId.value,
        )
    }
}

/**
 * Real-TCP fault injection gate for simulating wire-level reply loss or outbound disconnect.
 * Supports both client-side immediate outbound drop (lost logout) and Master-side predicate-gated
 * outbound reply drop (dropping the exact post-commit TCP reply after durable Room commit).
 */
internal class TcpFaultGate {
    val dropNextOutbound = AtomicBoolean(false)
    val blockAllOutbound = AtomicBoolean(false)
    @Volatile var latestAcceptedConnectionIndex: Int = -1
    @Volatile private var outboundPredicate: (() -> Boolean)? = null
    @Volatile private var targetConnectionIndex: Int? = null
    private val outboundHold = java.util.concurrent.atomic.AtomicReference<Pair<CompletableDeferred<Unit>, CompletableDeferred<Unit>>?>(null)

    fun armHoldNextOutbound(): Pair<CompletableDeferred<Unit>, CompletableDeferred<Unit>> {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        outboundHold.set(entered to release)
        return entered to release
    }

    suspend fun awaitOutboundHoldIfArmed() {
        val pair = outboundHold.getAndSet(null) ?: return
        pair.first.complete(Unit)
        pair.second.await()
    }

    fun armDropOutboundWhen(predicate: () -> Boolean) {
        targetConnectionIndex = null
        outboundPredicate = predicate
    }

    fun armDropOutboundForConnectionWhen(connectionIndex: Int, predicate: () -> Boolean) {
        targetConnectionIndex = connectionIndex
        outboundPredicate = predicate
    }

    fun disarm() {
        dropNextOutbound.set(false)
        blockAllOutbound.set(false)
        targetConnectionIndex = null
        outboundPredicate = null
        outboundHold.getAndSet(null)?.let { (entered, release) ->
            entered.complete(Unit)
            release.complete(Unit)
        }
    }

    fun shouldDropOutbound(connectionIndex: Int = -1): Boolean {
        if (blockAllOutbound.get()) return true
        if (dropNextOutbound.compareAndSet(true, false)) return true
        val pred = outboundPredicate ?: return false
        val target = targetConnectionIndex
        if (target != null && connectionIndex != target) return false
        return synchronized(this) {
            if (blockAllOutbound.get()) return@synchronized true
            val active = outboundPredicate ?: return@synchronized false
            val activeTarget = targetConnectionIndex
            if (activeTarget != null && connectionIndex != activeTarget) return@synchronized false
            if (active()) {
                outboundPredicate = null
                targetConnectionIndex = null
                true
            } else {
                false
            }
        }
    }
}

private class ControllableLoopbackTcpTransportFactory(
    private val clientFaultGate: TcpFaultGate?,
    private val serverFaultGate: TcpFaultGate?,
) : TransportFactory {
    override val descriptor: TransportDescriptor =
        TransportDescriptor(TransportKind.LAN, setOf(TransportCapability.DATA))

    override fun build(context: TransportContext): TransportPair =
        TransportPair(data = ControllableLoopbackTcpTransport(clientFaultGate, serverFaultGate), discovery = null)
}

private class ControllableLoopbackTcpTransport(
    private val clientFaultGate: TcpFaultGate?,
    private val serverFaultGate: TcpFaultGate?,
) : DataTransport, HasLocalTcpEndpoint {
    private val _tcpPort = MutableStateFlow<Int?>(null)
    private val incoming = Channel<RawConnection>(Channel.UNLIMITED)
    private val started = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    private val acceptedCount = java.util.concurrent.atomic.AtomicInteger(0)
    fun latestAcceptedConnectionIndex(): Int = acceptedCount.get() - 1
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
                val connIdx = acceptedCount.getAndIncrement()
                serverFaultGate?.latestAcceptedConnectionIndex = connIdx
                if (!incoming.trySend(ControllableTcpRawConnection(sock, serverFaultGate, connIdx)).isSuccess) {
                    runCatching { sock.close() }
                }
            }
        }, "pos-ctrl-tcp-accept-${srv.localPort}").apply {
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
        ControllableTcpRawConnection(sock, clientFaultGate)
    }

    override fun incomingConnections(): Flow<RawConnection> = incoming.receiveAsFlow()

    override suspend fun close() {
        if (closed.compareAndSet(false, true)) {
            stop()
            incoming.close()
        }
    }

    private class ControllableTcpRawConnection(
        private val socket: Socket,
        private val faultGate: TcpFaultGate?,
        private val connectionIndex: Int = -1,
    ) : RawConnection {
        private val _state = MutableStateFlow(ConnectionState.Connected)
        private val writeLock = Any()
        private val finished = AtomicBoolean(false)

        override val state: StateFlow<ConnectionState> = _state.asStateFlow()

        override suspend fun write(bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
            if (finished.get()) throw IllegalStateException("Test TCP socket is closed")
            faultGate?.awaitOutboundHoldIfArmed()
            if (faultGate?.shouldDropOutbound(connectionIndex) == true) {
                close()
                throw IOException("Injected TCP outbound drop")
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

internal object ControllableLoopbackTcpRpcPlatform {
    @Suppress("UNCHECKED_CAST")
    fun create(
        store: JvmSecureIdentityStore,
        clientFaultGate: TcpFaultGate? = null,
        serverFaultGate: TcpFaultGate? = null,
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
                transports { register(ControllableLoopbackTcpTransportFactory(clientFaultGate, serverFaultGate)) }
                networkProvisioning { jvm() }
            }
        }
        return constructor.newInstance(factory) as RpcPlatform
    }
}
