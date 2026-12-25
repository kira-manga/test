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
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import com.ukkera.pos.types.*
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.Executors
import kotlin.test.*
import kotlin.time.Clock

/**
 * Self-authored supporting native LAN client RPC + production UI controller verification for #33:
 * Exercises immutable original documents (UNPAID_CHECK, PAID_RECEIPT) and marked reprints
 * (DOCUMENT_REPRINT_BEGIN, DOCUMENT_REPRINT_RECORD_OUTCOME) through an ACTUAL installed paired
 * LAN client (`LocalOriginalRpcClientOwner` -> `directoryClient(LAN_BUSINESS)` ->
 * `localPairedClientConnection(..., LAN_BUSINESS)` -> `LocalEndpointBranchGateway.remoteBusiness` ->
 * `UkkeraRuntime` + production `LocalWorkflowController`) connected to a real
 * `DesktopOriginalRpcHostOwner` + Room Master over real OS loopback TCP P2pKit Noise RPC
 * (`TestLoopbackTcpRpcPlatform`).
 *
 * The test NEVER calls `LocalImmutableDocumentFormatter` directly; all formatted English and
 * Arabic RTL receipt / marked-reprint strings are asserted strictly from the production
 * `LocalWorkflowController` displayed page state returned over LAN RPC.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ImmutableDocumentsLanClientRpcNativeSupportingTest {
    companion object {
        private const val HEAD_LOGIN = "head.one"
        private const val HEAD_PASSWORD = "synthetic-head-pass-2026"
        private const val INSTALLER_PASSWORD = "synthetic-installer-pass"
        private const val MASTER_PASSWORD = "synthetic-owner-pass-2026"
        private const val EMPLOYEE_PASSWORD = "synthetic-employee-pass-2026"
    }

    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun now() = UtcInstant(Clock.System.now())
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

    private inner class MasterNode(val root: Path) {
        val os = LinuxTestOs(root, N.binding(N.macIdentity)) { }
        val profile = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1)
        val factory = DesktopSelfOwnedMasterServiceFactory(
            DesktopSelfOwnedMasterNativeOwner,
            DesktopSelfOwnedMasterDiagnostics,
        )
        private var opened: AndroidSelfOwnedMasterService? = null
        lateinit var service: AndroidSelfOwnedMasterService
            private set
        lateinit var coordinates: SelfOwnedAllocationCoordinatesV1
            private set
        lateinit var publications: LocalCompanyBusinessPublications
            private set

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

        fun employeeAccount(
            actor: DomainId,
            login: String,
            actions: Set<SecurityAction>,
            devices: Set<DomainId>,
            sessionLimit: Int = 4,
        ): LocalAccountProvisioning {
            val adminActions = setOf(
                SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
                SecurityAction.DEVICE_ADMINISTRATION,
                SecurityAction.CATALOG_ACTIVATE,
                SecurityAction.WAREHOUSE_CONFIGURE,
                SecurityAction.TENDER_CONFIGURE,
                SecurityAction.OPENING_INVENTORY_APPROVE,
                SecurityAction.PURCHASING_APPROVE,
                SecurityAction.INVENTORY_ADJUST,
                SecurityAction.CASH_CONFIGURE,
            )
            val grants = actions.flatMap { action ->
                val verbs = if (action in adminActions) listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER)
                else listOf(PermissionVerb.PERFORM)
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
                LocalLoginIdentifier(login),
                ActivatedLocalPolicy(
                    coordinates.scope,
                    actor,
                    Revision(0),
                    grants,
                    LocalSessionPolicy(sessionLimit),
                    ThrottlePolicy(),
                    approvalPolicy = null,
                ),
                LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                devices,
            )
        }

        suspend fun installAndOpen() {
            val founding = LocalCompanyFoundingFactsV1(
                SelfOwnedCompanyFactsV1("Synthetic Doc33 LAN Company", "Synthetic Installer", "installer.one", SelfOwnedKeyProtectionV1.OS_ISOLATED),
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
                    p.prepareOriginalBranch("Synthetic Doc33 LAN Branch", company.rootFingerprint),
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
            val ownerActions = setOf(
                SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
                SecurityAction.DEVICE_ADMINISTRATION,
                SecurityAction.OPERATION_RESULT_RECOVERY,
                SecurityAction.CATALOG_ACTIVATE,
                SecurityAction.CATALOG_READ,
                SecurityAction.WAREHOUSE_CONFIGURE,
                SecurityAction.TENDER_CONFIGURE,
                SecurityAction.OPENING_INVENTORY_APPROVE,
                SecurityAction.PURCHASING_APPROVE,
                SecurityAction.INVENTORY_ADJUST,
                SecurityAction.INVENTORY_QUANTITY_READ,
                SecurityAction.INVENTORY_COST_READ,
                SecurityAction.CASH_CONFIGURE,
                SecurityAction.CASH_OPEN,
                SecurityAction.CASH_MOVE,
                SecurityAction.CASH_READ,
                SecurityAction.ORDER_CREATE,
                SecurityAction.ORDER_EDIT,
                SecurityAction.ORDER_READ,
                SecurityAction.COLLECTION_BEGIN,
                SecurityAction.COLLECTION_ATTEST,
                SecurityAction.COLLECTION_RESOLVE,
                SecurityAction.COLLECTION_FINALIZE,
                SecurityAction.COLLECTION_FINALIZE_ZERO,
                SecurityAction.RETURN_RECEIPT_LOOKUP,
                SecurityAction.RETURN_CLAIM,
                SecurityAction.RETURN_ACCEPT,
                SecurityAction.CUSTOMER_RECEIPT_RECORD,
            )
            val definition = installing.prepareOriginalDefinition(
                employeeAccount(coordinates.firstActorId, "owner.one", ownerActions, setOf(coordinates.deviceId)),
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
        }

        suspend fun reopenCold() {
            assertTrue(checkNotNull(opened).quiesceAndClose())
            opened = null
            os.nextBoot()
            openOperational()
        }

        suspend fun <T> withOwnerClient(block: suspend (LocalMasterClient, LocalGatewayCredentials) -> T): T {
            val client = checkNotNull(service.client)
            val connectionId = checkNotNull(service.localConnectionId)
            val auth = assertIs<LocalAuthenticationResult.Authenticated>(
                client.signIn(connectionId, LocalLoginIdentifier("owner.one"), MASTER_PASSWORD.toCharArray(), false),
            )
            val creds = LocalGatewayCredentials(connectionId, auth.tokens.access)
            return try {
                block(client, creds)
            } finally {
                runCatching { client.logout(creds) }
                auth.tokens.destroy()
            }
        }

        suspend fun close() {
            runCatching { opened?.quiesceAndClose() }
            opened = null
        }
    }

    private suspend fun publishSku(
        publications: LocalCompanyBusinessPublications,
        company: CompanyScope,
        skuId: DomainId,
        unitId: DomainId,
        effectiveFrom: UtcInstant,
    ): LocalSignedSkuV1 {
        val pub = LocalPublishedSkuV1(
            company, id(), skuId, id(), Revision(1), Revision(0),
            LocalNamesV1("Synthetic receipt item", "صنف إيصال اختبار"), "DOC-33-LAN", emptyList(), unitId, 0,
            LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
            listOf(
                LocalPriceV1(
                    id(), Revision(1), null, 0, qty(unitId, 1), effectiveFrom = effectiveFrom,
                    unitPrice = UnitPrice.parse(Currency.EGP, "0"), inclusion = TaxInclusion.INCLUSIVE,
                    tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                ),
            ),
            unitDefinitions = listOf(CatalogUnit(unitId, Code.exact("EA"), UnitDimension.COUNT, 0)),
            returnPromise = LocalRetailReturnPromiseV1(
                id(), Revision(1), "SYNTHETIC", "Synthetic 14 day promise",
                "وعد إرجاع اختبار", changeOfMindReceiptWindowDays = 14,
            ),
        )
        val proposal = CompanyBusinessPublicationProposal(
            company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
            pub.publicationId, skuId, LocalConfigurationCodec.canonicalPublication(pub),
        )
        val prepared = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(publications.prepare(proposal)).value
        val reviewed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(publications.review(prepared.originalActionId)).value
        return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
            publications.approve(reviewed, HEAD_LOGIN, HEAD_PASSWORD.toCharArray()),
        ).value.readNativeCompanySku()
    }

    private suspend fun publishReturnRights(
        publications: LocalCompanyBusinessPublications,
        company: CompanyScope,
    ): LocalSignedReturnRightsPolicy {
        val rights = LocalPublishedReturnRightsPolicy(
            company, id(), id(), Revision(1), "EG",
            "https://cpa.gov.eg/en-us/Consumer-Rights", "2026-11-14",
            listOf(LocalReturnRightsRule("SYNTHETIC", LocalReturnRightsReason.CHANGE_OF_MIND, LocalReturnRightsTreatment.RECEIPT_WINDOW, receiptWindowDays = 14)),
            "Synthetic continuing rights", "حقوق مستمرة اختبار",
        )
        val proposal = rights.toNativeCompanyReturnRightsProposal()
        val prepared = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(publications.prepare(proposal)).value
        val reviewed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(publications.review(prepared.originalActionId)).value
        return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
            publications.approve(reviewed, HEAD_LOGIN, HEAD_PASSWORD.toCharArray()),
        ).value.readNativeCompanyReturnRightsPolicy()
    }

    private suspend fun waitForPage(
        controller: LocalWorkflowController,
        predicate: (LocalWorkspaceState) -> Boolean,
    ): LocalWorkflowPage = withTimeout(15_000L) {
        val state = controller.state.first { s ->
            s.readProblem?.let { p -> error("LocalWorkflowController read failed: $p") }
            !s.working && s.page != null && predicate(s)
        }
        checkNotNull(state.page)
    }

    @Test
    fun installedPairedLanClientDisplaysOriginalAndMarkedReprintsViaWorkflowControllerAndEnforcesRevocation(): Unit = runBlocking {
        val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
        val root = Files.createTempDirectory(Path.of("/var/tmp"), "doc33-lan-rpc-", ownerOnly)
        val masterRoot = Files.createDirectory(root.resolve("master"), ownerOnly)
        val clientRoot = Files.createDirectory(root.resolve("client"), ownerOnly)
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val master = MasterNode(masterRoot)
        var host: DesktopOriginalRpcHostOwner? = null
        var targetHandle: DesktopClientTargetHandle? = null
        var journals: DesktopPairedDeviceClientCredentials? = null
        var rpcOwner: LocalOriginalRpcClientOwner? = null
        var gateway: LocalEndpointBranchGateway? = null
        try {
            master.installAndOpen()
            val scope = master.coordinates.scope
            val masterClient = master.service.originalLocalClient()
            val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginalV2>>(
                masterClient.recoverRpcMasterOriginal(),
            ).value

            // 1) Genuine SDK-bound pairing ceremony for a separate paired LAN client device.
            val rawClientPlatform = LanLinuxClientTargetPlatform(clientRoot, LocalTrainingCompositionSlot.TRAINING_1)
            val clientTarget = DesktopClientTargetHandle(
                DesktopDevicePairingTarget.prepareNew(rawClientPlatform, scope, setOf("POS_CLIENT")),
            ).also { targetHandle = it }
            val clientSdk = clientTarget.acquireSdkIdentity(masterSdk.appId, "Doc33 LAN Client")
            val pairingAction = retryOnBusyAuthority("prepareSdkBoundDevicePairing") {
                masterClient.prepareSdkBoundDevicePairing(DomainId.random(), clientSdk)
            }
            val possession = clientTarget.respond(pairingAction.challenge)
            val proved = retryOnBusyAuthority("proveDevicePairingTarget") {
                masterClient.proveDevicePairingTarget(pairingAction, possession)
            }
            val pairingApproval = retryOnBusyAuthority("approveDevicePairing") {
                masterClient.approveDevicePairing(proved, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("admitOriginalDevice") { masterClient.admitOriginalDevice(pairingApproval) }
            val approvedClient = clientTarget.importApprovedMaster(LocalDevicePairingMasterTransfer.capture(pairingApproval))
            assertEquals(clientSdk.target.admission.deviceId, approvedClient.targetDeviceId)

            val admittedDevices = setOf(master.coordinates.deviceId, approvedClient.targetDeviceId)

            // 2) Enroll cashier (full sales + RETURN_RECEIPT_LOOKUP) and clerk (OWN_ONLY ORDER_READ, NO RETURN_RECEIPT_LOOKUP).
            val cashierActor = id()
            val clerkActor = id()
            suspend fun enrollEmployee(actor: DomainId, login: String, actions: Set<SecurityAction>) {
                val req = id()
                val def = master.employeeAccount(actor, login, actions, admittedDevices, sessionLimit = 4)
                val prep = retryOnBusyAuthority("$login prepareEmployeeEnrollment") {
                    masterClient.prepareEmployeeEnrollment(req, def, true)
                }
                val approved = retryOnBusyAuthority("$login approveEmployeeEnrollment") {
                    masterClient.approveEmployeeEnrollment(prep, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
                }
                retryOnBusyAdmin("$login provisionAccount") {
                    approved.provisionAccount(req, def, EMPLOYEE_PASSWORD.toCharArray())
                }
            }
            enrollEmployee(
                cashierActor,
                "doc.cashier",
                setOf(
                    SecurityAction.CATALOG_READ,
                    SecurityAction.INVENTORY_QUANTITY_READ,
                    SecurityAction.CASH_OPEN,
                    SecurityAction.CASH_READ,
                    SecurityAction.ORDER_CREATE,
                    SecurityAction.ORDER_READ,
                    SecurityAction.COLLECTION_BEGIN,
                    SecurityAction.COLLECTION_ATTEST,
                    SecurityAction.COLLECTION_RESOLVE,
                    SecurityAction.COLLECTION_FINALIZE,
                    SecurityAction.RETURN_RECEIPT_LOOKUP,
                    SecurityAction.OPERATION_RESULT_RECOVERY,
                ),
            )
            enrollEmployee(
                clerkActor,
                "doc.clerk",
                setOf(
                    SecurityAction.ORDER_READ,
                    SecurityAction.INVENTORY_QUANTITY_READ,
                    SecurityAction.OPERATION_RESULT_RECOVERY,
                ),
            )

            // 3) Seed catalog SKU, return rights, opening stock, drawer, custodian, and an owner-private open order on Master.
            val company = CompanyScope(scope.organizationId, scope.companyId)
            val unitEa = id()
            val sku = id()
            val warehouse = id()
            val drawer = id()
            val cashSessionId = id()
            val ownerOpenOrderId = id()
            val paidPortionId = id()
            val returnCaseId = id()
            val acceptedReturnId = id()
            val effectiveAt = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
            val signedSku = publishSku(master.publications, company, sku, unitEa, effectiveAt)
            val signedRights = publishReturnRights(master.publications, company)

            val saleId = id()
            master.withOwnerClient { ep, creds ->
                committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "doc33.lan.init")))
                suspend fun cfg(r: LocalConfigurationRequestV1) =
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(r))))
                cfg(LocalConfigurationRequestV1.InstallCompanySku(signedSku))
                cfg(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Main warehouse", "المخزن الرئيسي"), true)))
                cfg(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouse, true)))
                val basis = id()
                val alloc = id()
                cfg(
                    LocalConfigurationRequestV1.ApproveReceiving(
                        LocalReceivingApprovalV1(
                            basis, LocalBasisKindV1.OPENING, null, effectiveAt, null,
                            listOf(LocalApprovedStockLineV1(alloc, sku, warehouse, qty(unitEa, 10), money(40_000), false)),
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
                                listOf(LocalGoodsReceiptLine(id(), alloc, id(), sku, warehouse, qty(unitEa, 10), null, null, null, LocalReceiptDisposition.RELEASED, money(40_000))),
                                "doc33.lan.opening",
                            ),
                        ),
                    ),
                )
                committed(
                    ep.execute(
                        creds,
                        LocalReturnRightsActivationCodecV1.activate(
                            op(),
                            LocalActivateReturnRightsV1(Revision(0), LocalReturnRightsPublicationCodec.signedPublication(signedRights)),
                        ),
                    ),
                )
                suspend fun cashCmd(r: LocalCashRequestV1) = committed(ep.execute(creds, LocalSalesCommands.cash(op(), r)))
                cashCmd(LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic Doc33 LAN drawer", Currency.EGP))
                cashCmd(LocalCashRequestV1.ConfigureCustodian(master.coordinates.firstActorId))
                cashCmd(LocalCashRequestV1.ConfigureCustodian(cashierActor))
                cashCmd(
                    LocalCashRequestV1.Open(
                        cashSessionId, drawer, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(),
                        money(100_000), LocalCashEvidenceV1(id(), effectiveAt),
                    ),
                )

                // Unpaid open order owned by owner.one (for cross-owner UnpaidCheck privacy verification over LAN RPC).
                committed(
                    ep.execute(
                        creds,
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.CreateOrder(
                                ownerOpenOrderId,
                                LocalOrderSelectionV1(
                                    LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
                                    listOf(LocalOrderLineV1(id(), id(), sku, qty(unitEa, 1))),
                                ),
                            ),
                        ),
                    ),
                )

                // Create and finalize a genuine normalized V2 paid sale on Master (COLLECTION_FINALIZE_ZERO).
                val paidOrderId = id()
                committed(
                    ep.execute(
                        creds,
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.CreateOrder(
                                paidOrderId,
                                LocalOrderSelectionV1(
                                    LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
                                    listOf(LocalOrderLineV1(id(), paidPortionId, sku, qty(unitEa, 2))),
                                ),
                            ),
                        ),
                    ),
                )
                val colId = id()
                val curCash = assertIs<LocalCashReadResultV1.Session>(
                    LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashSessionId)))).payload),
                ).session
                committed(
                    ep.execute(
                        creds,
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.Begin(paidOrderId, Revision(0), cashSessionId, curCash.revision, colId, id()),
                        ),
                    ),
                )
                val curCol = assertIs<LocalCollectionReadResultV1.Collection>(
                    LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCollectionReadCodec.request(LocalCollectionQueryV1.Collection(colId)))).payload),
                ).value
                val reservation = assertIs<LocalCollectionReadResultV1.NormalizedReservation>(
                    LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCollectionReadCodec.request(LocalCollectionQueryV1.StockCut(colId)))).payload),
                )
                committed(
                    ep.execute(
                        creds,
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.Finalize(curCol.orderId, curCol.orderRevision, colId, curCol.collectionRevision, reservation.revision, saleId, id()),
                        ),
                    ),
                )
                // Record customer receipt and accept a 1-unit return so a real REFUND_DOCUMENT exists on Master.
                committed(
                    ep.execute(
                        creds,
                        LocalRetailCustomerReceiptCodec.command(
                            op(),
                            LocalRetailCustomerReceiptRequestV1(
                                saleId, Revision(0), now(), "Africa/Cairo",
                                LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER,
                                listOf(LocalRetailCustomerReceiptPortionV1(paidPortionId, qty(unitEa, 2))),
                            ),
                        ),
                    ),
                )
                val claimedAt = now()
                val returnFacts = LocalReturnCaseFactsV1(
                    LocalReturnClaimFactsV1(saleId, paidPortionId, qty(unitEa, 1), null, claimedAt, "synthetic.doc33.lan.return", LocalCashEvidenceV1(id(), claimedAt)),
                    "UNCHANGED", LocalReturnRequestedRemedyV1.REFUND, "Africa/Cairo", LocalReturnClaimReasonV1.CHANGE_OF_MIND,
                )
                committed(ep.execute(creds, LocalReturnCaseCommandCodecV1.command(op(), LocalReturnCaseRequestV1.Record(returnCaseId, returnFacts))))
                committed(
                    ep.execute(
                        creds,
                        LocalReturnCaseCommandCodecV1.command(
                            op(),
                            LocalReturnCaseRequestV1.AppendReceiptEvidence(
                                returnCaseId, Revision(0),
                                LocalReturnCaseReceiptBindingV1(saleId, paidPortionId, qty(unitEa, 1), LocalCashEvidenceV1(id(), now())),
                            ),
                        ),
                    ),
                )
                val inspectedAt = now()
                val qualifyCmd = LocalReturnCaseCommandCodecV1.command(
                    op(),
                    LocalReturnCaseRequestV1.Qualify(
                        returnCaseId, Revision(1), Revision(0),
                        ordinaryInspection = LocalReturnOrdinaryInspectionV1(
                            LocalReturnInspectionConditionV1.UNCHANGED, LocalCashEvidenceV1(id(), inspectedAt), inspectedAt.canonicalString(),
                        ),
                    ),
                )
                committed(ep.execute(creds, qualifyCmd))
                committed(
                    ep.execute(
                        creds,
                        LocalReturnCaseCommandCodecV1.command(
                            op(),
                            LocalReturnCaseRequestV1.Accept(
                                returnCaseId, Revision(2), qualifyCmd.operationId, Revision(0), Revision(0),
                                acceptedReturnId, LocalReturnDispositionV1.INSPECTED_SELLABLE, LocalCashEvidenceV1(id(), now()),
                            ),
                        ),
                    ),
                )
            }

            // 4) Start real P2pKit RPC Host on Master and connect paired LAN Client over real OS loopback TCP.
            val lan = frozenActivePrivateLan()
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
            assertTrue(tcpPort > 0)

            val clientRootOwner = Any()
            val clientCustody = clientTarget.acquireCredentialJournalCustody(
                clientRootOwner,
                approvedClient.originalPairingActionId,
                LocalPairedDeviceCredentialJournalAction.ENROLL,
            )
            val heldJournals = assertIs<DesktopPairedDeviceClientCredentialsResult.Opened>(
                DesktopPairedDeviceClientCredentials.acquireForActorIntents(
                    clientRootOwner,
                    clientCustody,
                    LanProcessJournalSupport.storage(clientRoot),
                ),
            ).credentials.also { journals = it }

            val heldRpc = LocalOriginalRpcClientOwner.retainRecoverableExisting(
                applicationScope = appScope,
                target = clientTarget,
                originalPairingActionId = approvedClient.originalPairingActionId,
                lan = lan,
                platform = { TestLoopbackTcpRpcPlatform.create(rawClientPlatform.identityStore()) },
                requireNetwork = {},
            ).also { rpcOwner = it; targetHandle = null }
            heldRpc.acquire()
            heldRpc.connect(RpcEndpoint(lan.localAddress, tcpPort))

            val directory = heldRpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
            val intents = checkNotNull(heldJournals.actorIntentSource(heldRpc)) { "Paired client actor intent source unavailable" }
            val connection = localPairedClientConnection(
                directory,
                directory.connectionId,
                LocalClientDeviceIdentity(scope, approvedClient.targetDeviceId),
                LocalBranchDisplayLabels(scope, "Synthetic Doc33 LAN Company", "Synthetic Doc33 LAN Branch"),
                profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                acquirePhysicalBinding = { null },
            ) {
                directory.isCurrent() && heldJournals.isCurrent()
            } as LocalRemoteBusinessClientConnection
            val heldGateway = LocalEndpointBranchGateway.remoteBusiness(
                MutableStateFlow<LocalRemoteBusinessClientConnection?>(connection),
                heldJournals.credentials,
                intents,
                null,
            ).also { gateway = it }

            // 5) On the REAL installed LAN client: create an unpaid order, inspect displayed UNPAID_CHECK
            //    via production LocalWorkflowController, then open the finalized PAID_RECEIPT & issue
            //    marked reprints #1 (PRINT_FAILED) and #2 (ATTESTED_PRINTED) via LocalWorkflowController!
            val reprint1Id = id()
            val reprint1BeginOp = op()
            val reprint2Id = id()
            driveLanClientOriginalAndMarkedReprints(
                heldGateway = heldGateway,
                skuId = sku,
                ownerActorId = master.coordinates.firstActorId,
                paidPortionId = paidPortionId,
                saleId = saleId,
                returnCaseId = returnCaseId,
                acceptedReturnId = acceptedReturnId,
                reprint1Id = reprint1Id,
                reprint1BeginOp = reprint1BeginOp,
                reprint2Id = reprint2Id,
            )

            // 6) Verify direct LAN client directory read, snapshot, retained-result lookup, AND
            //    same-actor revocation of RETURN_RECEIPT_LOOKUP over the live wire!
            val canonicalBegin1 = LocalImmutableDocumentCodec.normalizeReprint(
                LocalImmutableDocumentCodec.reprintCommand(
                    reprint1BeginOp,
                    LocalDocumentReprintRequestV1.Begin(
                        reprintId = reprint1Id,
                        documentKind = LocalDocumentKindV1.PAID_RECEIPT,
                        documentId = saleId,
                        reason = "Customer requested first marked copy over LAN",
                    ),
                ).payload,
            )
            val begin1Identity = OperationIdentity(
                scope.branchId,
                reprint1BeginOp,
                cashierActor,
                1,
                semanticDigest(scope, cashierActor, LocalImmutableDocumentCodec.REPRINT_COMMAND, canonicalBegin1).value,
            )
            verifyCashierRpcAndRevocationOverLan(
                directory = directory,
                masterClient = masterClient,
                scope = scope,
                cashierActor = cashierActor,
                sku = sku,
                saleId = saleId,
                begin1Identity = begin1Identity,
                reprint1Id = reprint1Id,
            )

            // 7) Verify clerk without RETURN_RECEIPT_LOOKUP is denied PaidReceipt/Reprints over LAN RPC
            //    and receives non-disclosing NotAvailable on owner.one's UnpaidCheck!
            verifyUnauthorizedClerkOverLan(
                directory = directory,
                saleId = saleId,
                ownerOpenOrderId = ownerOpenOrderId,
            )

            // 8) Close RPC transport, cold-reopen Master SQLite, and confirm original receipt immutability + both reprints survive!
            gateway?.closeAndAwait(); gateway = null
            journals?.close(); journals = null
            rpcOwner?.close(); rpcOwner = null
            host?.close(); host = null

            master.reopenCold()
            verifyColdReopenImmutableDocs(master, saleId, reprint1Id, reprint2Id)
        } finally {
            runCatching { gateway?.closeAndAwait() }
            runCatching { journals?.close() }
            runCatching { rpcOwner?.close() }
            runCatching { targetHandle?.close() }
            runCatching { host?.close() }
            runCatching { master.close() }
            appScope.cancel()
            runCatching { root.toFile().deleteRecursively() }
        }
    }

    private suspend fun driveLanClientOriginalAndMarkedReprints(
        heldGateway: LocalEndpointBranchGateway,
        skuId: DomainId,
        ownerActorId: DomainId,
        paidPortionId: DomainId,
        saleId: DomainId,
        returnCaseId: DomainId,
        acceptedReturnId: DomainId,
        reprint1Id: DomainId,
        reprint1BeginOp: OperationId,
        reprint2Id: DomainId,
    ) {
        val cashierSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
            heldGateway.signIn("doc.cashier", EMPLOYEE_PASSWORD.toCharArray(), false),
        ).session
        val uiExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "doc33-lan-ui-controller").apply { isDaemon = true }
        }
        val uiDispatcher = uiExecutor.asCoroutineDispatcher()
        Dispatchers.setMain(uiDispatcher)
        val controllerScope = CoroutineScope(SupervisorJob() + uiDispatcher)
        var runtime: UkkeraRuntime? = null
        var controller: LocalWorkflowController? = null
        try {
            val workflows = cashierSession.workflows

            // A) Create an unpaid order on the installed LAN client and view UNPAID_CHECK via LocalWorkflowController!
            val ordersPage = assertIs<LocalReadResult.Available>(workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
            val createForm = ordersPage.forms.single { it.action == LocalAction.ORDER_CREATE }
            val catalogRevision = (
                createForm.fields.filterIsInstance<LocalFormField.Scalar>()
                    .single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer
                ).value
            val skuRef = ordersPage.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuId }.reference
            val orderId = id()
            val lanCreateResult = workflows.stage(
                LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.ORDER_CREATE,
                    formVersion = createForm.version,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(orderId)),
                        LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(catalogRevision)),
                        LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.CLOTHING.name)),
                        LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                    ),
                    lineField = LocalField.LINES,
                    lines = listOf(
                        LocalInputLine(
                            id(),
                            listOf(
                                LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                                LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                            ),
                        ),
                    ),
                ),
            )
            val createStaged = assertIs<LocalStageResult.Staged>(lanCreateResult, "LAN ORDER_CREATE stage failed: $lanCreateResult")
            val createRec = assertIs<LocalOperationResult.Recorded>(workflows.submit(createStaged.operation.operationId))
            assertEquals(LocalRecordedDecision.APPLIED, createRec.decision, createRec.message.english)
            assertIs<LocalAcknowledgementResult.Acknowledged>(workflows.acknowledgeRecorded(createStaged.operation.operationId))

            val borrowedSession = object : BranchUiSession by cashierSession {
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
            val liveController = withContext(uiDispatcher) {
                appRuntime.openSignIn(false, appRuntime.navigator.token())
                appRuntime.signIn(borrowedSession.display.actorName, charArrayOf('x'), appRuntime.navigator.token())
                LocalWorkflowController(
                    appRuntime,
                    borrowedSession,
                    appRuntime.navigator.token(),
                    controllerScope,
                ).also { controller = it }
            }

            withContext(uiDispatcher) {
                liveController.activate(LocalWorkflow.ORDERS, LocalRecordReference(LocalRecordKind.ORDER, orderId))
            }
            val orderPage = waitForPage(liveController) { state ->
                state.page!!.records.any { it.reference.kind == LocalRecordKind.IMMUTABLE_UNPAID_CHECK && it.reference.id == orderId }
            }
            val unpaidLink = orderPage.records.single { it.reference.kind == LocalRecordKind.IMMUTABLE_UNPAID_CHECK && it.reference.id == orderId }
            withContext(uiDispatcher) {
                liveController.selectRecord(unpaidLink.reference, appRuntime.navigator.token())
            }
            val unpaidPage = waitForPage(liveController) { state ->
                state.page!!.records.any { it.reference.kind == LocalRecordKind.IMMUTABLE_UNPAID_CHECK && it.values.any { v -> v.label.english == "Rendered immutable document" } }
            }
            val unpaidRendered = unpaidPage.records.single { it.reference.kind == LocalRecordKind.IMMUTABLE_UNPAID_CHECK }
                .values.first { it.label.english == "Rendered immutable document" }.value
            assertTrue(unpaidRendered.english.contains("UNPAID CHECK — NOT A PAID RECEIPT"), unpaidRendered.english)
            assertTrue(unpaidRendered.arabic.contains("فاتورة غير مدفوعة — ليست إيصال سداد"), unpaidRendered.arabic)

            // B) Open paid receipt in production LocalWorkflowController (using RETURN_RECEIPT_LOOKUP over LAN RPC) -> inspect displayed original!
            withContext(uiDispatcher) {
                liveController.deactivate()
                liveController.activate(LocalWorkflow.ORDERS, LocalRecordReference(LocalRecordKind.IMMUTABLE_DOCUMENT, saleId))
            }
            val origDocPage = waitForPage(liveController) { state ->
                state.page!!.records.any { it.reference.kind == LocalRecordKind.IMMUTABLE_DOCUMENT && it.values.any { v -> v.label.english == "Rendered immutable document" } }
            }
            val origRecord = origDocPage.records.single { it.reference.kind == LocalRecordKind.IMMUTABLE_DOCUMENT }
            val origRendered = origRecord.values.first { it.label.english == "Rendered immutable document" }.value
            assertTrue(origRendered.english.contains("PAID RECEIPT"), origRendered.english)
            assertTrue(origRendered.english.contains("Creator: ${ownerActorId.value}"), origRendered.english)
            assertTrue(origRendered.english.contains("Collector: ${ownerActorId.value}"), origRendered.english)
            assertTrue(origRendered.english.contains("Line ${paidPortionId.value}") && origRendered.english.contains("qty"), origRendered.english)
            assertTrue(origRendered.english.contains("0.00"), origRendered.english)
            assertTrue(origRendered.arabic.contains("إيصال بيع مدفوع"), origRendered.arabic)
            assertTrue(origRendered.arabic.contains("المنشئ الأصلي: \u2066${ownerActorId.value}\u2069"), origRendered.arabic)
            assertTrue(origRendered.arabic.contains("المحصّل: \u2066${ownerActorId.value}\u2069"), origRendered.arabic)
            assertTrue(origRendered.arabic.contains("بند \u2066${paidPortionId.value}\u2069"), origRendered.arabic)
            assertTrue(origRendered.arabic.contains("\u2066") && origRendered.arabic.contains("\u2069"), "Arabic RTL receipt must carry LRI/PDI isolates")
            assertTrue(origDocPage.forms.any { it.action == LocalAction.DOCUMENT_REPRINT_BEGIN })

            // B2) Paired LAN client opens REFUND_DOCUMENT directly from LocalWorkflow.RETURNS while plain RETURNS fails closed for actors without RETURN_CLAIM!
            val refundDocPage = assertIs<LocalReadResult.Available>(
                workflows.read(
                    LocalWorkflowQuery(
                        LocalWorkflow.RETURNS,
                        search = "refund-document:${saleId.value}:${returnCaseId.value}:${acceptedReturnId.value}",
                    ),
                ),
            ).page
            val refundRecord = refundDocPage.records.single { it.reference.kind == LocalRecordKind.IMMUTABLE_DOCUMENT && it.reference.id == acceptedReturnId }
            val refundRendered = refundRecord.values.first { it.label.english == "Rendered immutable document" }.value
            assertTrue(refundRendered.english.contains("REFUND DOCUMENT"), refundRendered.english)
            assertTrue(refundRendered.english.contains("Creator: ${ownerActorId.value}") && refundRendered.english.contains("Collector: ${ownerActorId.value}"), refundRendered.english)
            assertTrue(refundRendered.english.contains("Line ${paidPortionId.value}") && refundRendered.english.contains("qty"), refundRendered.english)
            assertTrue(refundRendered.arabic.contains("مستند استرداد مبلغ"), refundRendered.arabic)
            assertTrue(refundRendered.arabic.contains("بند \u2066${paidPortionId.value}\u2069"), refundRendered.arabic)
            assertTrue(refundDocPage.forms.any { it.action == LocalAction.DOCUMENT_REPRINT_BEGIN })
            val plainReturnsUnavailable = assertIs<LocalReadResult.Unavailable>(
                workflows.read(LocalWorkflowQuery(LocalWorkflow.RETURNS)),
            )
            assertEquals(LocalServiceProblem.UNAVAILABLE, plainReturnsUnavailable.problem)

            // F) Issue marked reprint #1 (PRINT_FAILED) and #2 (ATTESTED_PRINTED) over LAN RPC!
            suspend fun submitReprintIntent(intent: LocalCommandIntent) {
                val staged = assertIs<LocalStageResult.Staged>(workflows.stage(intent))
                val rec = assertIs<LocalOperationResult.Recorded>(workflows.submit(staged.operation.operationId))
                assertEquals(LocalRecordedDecision.APPLIED, rec.decision, rec.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(workflows.acknowledgeRecorded(staged.operation.operationId))
            }
            submitReprintIntent(
                LocalCommandIntent(
                    operationId = reprint1BeginOp,
                    action = LocalAction.DOCUMENT_REPRINT_BEGIN,
                    formVersion = 1,
                    reference = origRecord.reference,
                    values = listOf(
                        LocalScalarInput(LocalField.REPRINT_ID, LocalScalarValue.Identifier(reprint1Id)),
                        LocalScalarInput(LocalField.DOCUMENT_KIND, LocalScalarValue.Choice(LocalDocumentKindV1.PAID_RECEIPT.name)),
                        LocalScalarInput(LocalField.DOCUMENT_ID, LocalScalarValue.Identifier(saleId)),
                        LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("Customer requested first marked copy over LAN")),
                    ),
                ),
            )
            submitReprintIntent(
                LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.DOCUMENT_REPRINT_RECORD_OUTCOME,
                    formVersion = 1,
                    reference = LocalRecordReference(LocalRecordKind.DOCUMENT_REPRINT, reprint1Id, Revision(0), saleId),
                    values = listOf(
                        LocalScalarInput(LocalField.REPRINT_ID, LocalScalarValue.Identifier(reprint1Id)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(0)),
                        LocalScalarInput(LocalField.PRINT_OUTCOME, LocalScalarValue.Choice(LocalDocumentPrintOutcomeV1.PRINT_FAILED.name)),
                        LocalScalarInput(LocalField.DIAGNOSTIC_CODE, LocalScalarValue.Text("THERMAL_PAPER_OUT")),
                    ),
                ),
            )
            submitReprintIntent(
                LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.DOCUMENT_REPRINT_BEGIN,
                    formVersion = 1,
                    reference = origRecord.reference,
                    values = listOf(
                        LocalScalarInput(LocalField.REPRINT_ID, LocalScalarValue.Identifier(reprint2Id)),
                        LocalScalarInput(LocalField.DOCUMENT_KIND, LocalScalarValue.Choice(LocalDocumentKindV1.PAID_RECEIPT.name)),
                        LocalScalarInput(LocalField.DOCUMENT_ID, LocalScalarValue.Identifier(saleId)),
                        LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("Retry after paper reload over LAN")),
                    ),
                ),
            )
            submitReprintIntent(
                LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.DOCUMENT_REPRINT_RECORD_OUTCOME,
                    formVersion = 1,
                    reference = LocalRecordReference(LocalRecordKind.DOCUMENT_REPRINT, reprint2Id, Revision(0), saleId),
                    values = listOf(
                        LocalScalarInput(LocalField.REPRINT_ID, LocalScalarValue.Identifier(reprint2Id)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(0)),
                        LocalScalarInput(LocalField.PRINT_OUTCOME, LocalScalarValue.Choice(LocalDocumentPrintOutcomeV1.ATTESTED_PRINTED.name)),
                    ),
                ),
            )

            // G) Refresh production LocalWorkflowController and assert BOTH displayed marked copies directly from UI state!
            withContext(uiDispatcher) {
                liveController.refresh(appRuntime.navigator.token())
            }
            val updatedPage = waitForPage(liveController) { state ->
                state.page!!.records.count { it.reference.kind == LocalRecordKind.DOCUMENT_REPRINT } == 2
            }
            val displayedReprint1 = updatedPage.records.single { it.reference.id == reprint1Id }
            val displayedReprint2 = updatedPage.records.single { it.reference.id == reprint2Id }
            val rendered1 = displayedReprint1.values.first { it.label.english == "Rendered marked reprint" }.value
            val rendered2 = displayedReprint2.values.first { it.label.english == "Rendered marked reprint" }.value
            assertTrue(rendered1.english.contains("REPRINT COPY #1"), rendered1.english)
            assertTrue(rendered1.arabic.contains("نسخة / إعادة طباعة"), rendered1.arabic)
            assertEquals("PRINT_FAILED", displayedReprint1.values.first { it.label.english == "Print outcome" }.value.english)
            assertTrue(rendered2.english.contains("REPRINT COPY #2"), rendered2.english)
            assertTrue(rendered2.arabic.contains("نسخة / إعادة طباعة"), rendered2.arabic)
            assertEquals("ATTESTED_PRINTED", displayedReprint2.values.first { it.label.english == "Print outcome" }.value.english)
            assertEquals(
                "2",
                updatedPage.records.single { it.reference.kind == LocalRecordKind.IMMUTABLE_DOCUMENT }
                    .values.first { it.label.english == "Recorded reprints" }.value.english,
            )

            assertEquals(LocalSessionEndResult.REVOKED, cashierSession.logout())
        } finally {
            runCatching { withContext(uiDispatcher) { controller?.close(); runtime?.close() } }
            controllerScope.cancel()
            Dispatchers.resetMain()
            uiDispatcher.close()
            uiExecutor.shutdownNow()
            cashierSession.close()
        }
    }

    private suspend fun verifyCashierRpcAndRevocationOverLan(
        directory: com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient,
        masterClient: AndroidOriginalLocalClient,
        scope: BranchScope,
        cashierActor: DomainId,
        sku: DomainId,
        saleId: DomainId,
        begin1Identity: OperationIdentity,
        reprint1Id: DomainId,
    ) {
        val auth = assertIs<LocalAuthenticationResult.Authenticated>(
            directory.signIn(directory.connectionId, LocalLoginIdentifier("doc.cashier"), EMPLOYEE_PASSWORD.toCharArray(), false),
        )
        val creds = LocalGatewayCredentials(directory.connectionId, auth.tokens.access)
        try {
            val paidReadReq = LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.PaidReceipt(saleId))
            val reprintReadReq = LocalImmutableDocumentCodec.readReprints(LocalDocumentReprintQueryV1(LocalDocumentKindV1.PAID_RECEIPT, saleId))

            val readDoc = assertIs<LocalImmutableDocumentReadResultV1.Document>(
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<ReadReply.Data>(directory.read(creds, paidReadReq)).payload,
                ),
            ).document
            assertEquals(2L, readDoc.reprintCount)

            val snapDoc = assertIs<LocalImmutableDocumentReadResultV1.Document>(
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<LocalMasterChangesReplyV1.Snapshot>(
                        directory.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, paidReadReq),
                    ).data.payload,
                ),
            ).document
            assertEquals(readDoc.documentNumber, snapDoc.documentNumber)

            val lookupReply = assertIs<LookupReply.Found>(directory.lookup(creds, begin1Identity))
            assertTrue(lookupReply.result.committed && lookupReply.result.replayed)
            val lookedUp = assertIs<LocalDocumentReprintResultV1.Recorded>(
                LocalImmutableDocumentCodec.decodeReprintResult(lookupReply.result.result),
            ).reprint
            assertEquals(reprint1Id, lookedUp.reprintId)
            assertEquals(1L, lookedUp.reprintSequence)

            // Revoke ONLY RETURN_RECEIPT_LOOKUP from doc.cashier (keeping ORDER_READ, INVENTORY_QUANTITY_READ, OPERATION_RESULT_RECOVERY).
            val reducedGrants = setOf(
                SecurityAction.ORDER_READ,
                SecurityAction.INVENTORY_QUANTITY_READ,
                SecurityAction.OPERATION_RESULT_RECOVERY,
            ).flatMap { action ->
                listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER).map { verb ->
                    PermissionGrant(
                        Permission(action, verb),
                        scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                        OwnerAccess.OWN_ONLY,
                        cashierActor,
                    )
                }
            }
            val reducedPolicy = ActivatedLocalPolicy(
                scope,
                cashierActor,
                Revision(1),
                reducedGrants,
                LocalSessionPolicy(4),
                ThrottlePolicy(),
                approvalPolicy = null,
            )
            val polPrep = retryOnBusyAuthority("prepareEmployeePolicy") {
                masterClient.prepareEmployeePolicy(id(), reducedPolicy)
            }
            val polApproved = retryOnBusyAuthority("approveEmployeePolicy") {
                masterClient.approveEmployeePolicy(polPrep, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("activateEmployeePolicy") {
                masterClient.activateEmployeePolicy(polApproved, reducedPolicy)
            }

            // Revoked PaidReceipt read, reprint list read, and retained-result lookup must all be denied!
            val revokedDocFailure = try {
                val reply = directory.read(creds, paidReadReq)
                assertEquals(ReadFailure.AUTHORIZATION_DENIED, assertIs<ReadReply.Unavailable>(reply).reason)
                null
            } catch (rpc: RpcFailure) {
                rpc
            }
            if (revokedDocFailure != null) assertEquals(RpcFailureKind.Unauthorized, revokedDocFailure.kind)

            val revokedReprintListFailure = try {
                val reply = directory.read(creds, reprintReadReq)
                assertEquals(ReadFailure.AUTHORIZATION_DENIED, assertIs<ReadReply.Unavailable>(reply).reason)
                null
            } catch (rpc: RpcFailure) {
                rpc
            }
            if (revokedReprintListFailure != null) assertEquals(RpcFailureKind.Unauthorized, revokedReprintListFailure.kind)

            assertTrue(directory.isCurrent(), "Directory client must still be live before revoked lookup")
            val revokedLookupFailure = try {
                val reply = directory.lookup(creds, begin1Identity)
                val deferred = assertIs<LookupReply.Deferred>(
                    reply,
                    "Revoked actor without RETURN_RECEIPT_LOOKUP must never receive LookupReply.Found; got $reply",
                )
                assertTrue(deferred.reason in setOf(DeferredReason.AUTHORIZATION_DENIED, DeferredReason.STORAGE_UNCERTAIN))
                null
            } catch (rpc: RpcFailure) {
                rpc
            }
            if (revokedLookupFailure != null) assertEquals(RpcFailureKind.Unauthorized, revokedLookupFailure.kind)

            // Same live directory + session STILL succeeds on non-revoked INVENTORY_QUANTITY_READ!
            assertTrue(directory.isCurrent(), "Directory client must remain live after revoked lookup")
            val qtyReply = assertIs<ReadReply.Data>(directory.read(creds, LocalStockCommands.quantities(sku)))
            assertTrue(LocalStockQueries.decodeQuantities(qtyReply.payload).rows.isNotEmpty())
        } finally {
            assertEquals(LocalSignOutResult.Revoked, directory.logout(creds))
            auth.tokens.destroy()
        }
    }

    private suspend fun verifyUnauthorizedClerkOverLan(
        directory: com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient,
        saleId: DomainId,
        ownerOpenOrderId: DomainId,
    ) {
        val clerkAuth = assertIs<LocalAuthenticationResult.Authenticated>(
            directory.signIn(directory.connectionId, LocalLoginIdentifier("doc.clerk"), EMPLOYEE_PASSWORD.toCharArray(), false),
        )
        val clerkCreds = LocalGatewayCredentials(directory.connectionId, clerkAuth.tokens.access)
        try {
            // Cross-owner UnpaidCheck returns non-disclosing NotAvailable (no disclosure, no existence oracle).
            val crossOwnerReply = assertIs<ReadReply.Data>(
                directory.read(clerkCreds, LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.UnpaidCheck(ownerOpenOrderId))),
            )
            assertEquals(
                LocalImmutableDocumentReadResultV1.NotAvailable,
                LocalImmutableDocumentCodec.decodeDocumentResult(crossOwnerReply.payload),
            )

            // Clerk without RETURN_RECEIPT_LOOKUP is denied PaidReceipt and Reprints over LAN RPC.
            val deniedPaid = try {
                val reply = directory.read(clerkCreds, LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.PaidReceipt(saleId)))
                assertEquals(ReadFailure.AUTHORIZATION_DENIED, assertIs<ReadReply.Unavailable>(reply).reason)
                null
            } catch (rpc: RpcFailure) {
                rpc
            }
            if (deniedPaid != null) assertEquals(RpcFailureKind.Unauthorized, deniedPaid.kind)

            val deniedReprints = try {
                val reply = directory.read(clerkCreds, LocalImmutableDocumentCodec.readReprints(LocalDocumentReprintQueryV1(LocalDocumentKindV1.PAID_RECEIPT, saleId)))
                assertEquals(ReadFailure.AUTHORIZATION_DENIED, assertIs<ReadReply.Unavailable>(reply).reason)
                null
            } catch (rpc: RpcFailure) {
                rpc
            }
            if (deniedReprints != null) assertEquals(RpcFailureKind.Unauthorized, deniedReprints.kind)
        } finally {
            assertEquals(LocalSignOutResult.Revoked, directory.logout(clerkCreds))
            clerkAuth.tokens.destroy()
        }
    }

    private suspend fun verifyColdReopenImmutableDocs(
        master: MasterNode,
        saleId: DomainId,
        reprint1Id: DomainId,
        reprint2Id: DomainId,
    ) {
        master.withOwnerClient { ep, creds ->
            val coldDoc = assertIs<LocalImmutableDocumentReadResultV1.Document>(
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<ReadReply.Data>(ep.read(creds, LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.PaidReceipt(saleId)))).payload,
                ),
            ).document
            assertEquals(LocalDocumentKindV1.PAID_RECEIPT, coldDoc.kind)
            assertEquals(money(0), coldDoc.totalPayable)
            assertEquals(2L, coldDoc.reprintCount)
            val coldReprints = LocalImmutableDocumentCodec.decodeReprintPage(
                assertIs<ReadReply.Data>(ep.read(creds, LocalImmutableDocumentCodec.readReprints(LocalDocumentReprintQueryV1(LocalDocumentKindV1.PAID_RECEIPT, saleId)))).payload,
            ).reprints
            assertEquals(listOf(reprint1Id, reprint2Id), coldReprints.map { it.reprintId })
            assertEquals(listOf(LocalDocumentPrintOutcomeV1.PRINT_FAILED, LocalDocumentPrintOutcomeV1.ATTESTED_PRINTED), coldReprints.map { it.outcome })
            Unit
        }
    }
}
