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
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.*

/**
 * Self-authored supporting native LAN client RPC verification for #28:
 * Exercises finished production batch execution, read, snapshot, retained-result lookup,
 * and strict INVENTORY_COST_READ cost-disclosure enforcement through an ACTUAL installed
 * paired LAN client (`LocalOriginalRpcClientOwner` -> `directoryClient(LAN_BUSINESS)` ->
 * `localPairedClientConnection(..., LAN_BUSINESS)` -> `LocalEndpointBranchGateway.remoteBusiness`)
 * connected to a real `DesktopOriginalRpcHostOwner` + Room Master over real OS loopback TCP
 * P2pKit Noise RPC (`TestLoopbackTcpRpcPlatform`).
 */
class ProductionBatchLanClientRpcNativeSupportingTest {
    companion object {
        private const val HEAD_LOGIN = "head.one"
        private const val HEAD_PASSWORD = "synthetic-head-pass-2026"
        private const val INSTALLER_PASSWORD = "synthetic-installer-pass"
        private const val MASTER_PASSWORD = "synthetic-owner-pass-2026"
        private const val EMPLOYEE_PASSWORD = "synthetic-employee-pass-2026"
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

        fun employeeAccount(
            actor: DomainId,
            login: String,
            actions: Set<SecurityAction>,
            devices: Set<DomainId>,
            sessionLimit: Int = 4,
        ): LocalAccountProvisioning {
            val grants = actions.flatMap { action ->
                listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER).map { verb ->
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
                SelfOwnedCompanyFactsV1("Synthetic Production LAN Company", "Synthetic Installer", "installer.one", SelfOwnedKeyProtectionV1.OS_ISOLATED),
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
                    p.prepareOriginalBranch("Synthetic Production LAN Branch", company.rootFingerprint),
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
                SecurityAction.OPENING_INVENTORY_APPROVE,
                SecurityAction.INVENTORY_ADJUST,
                SecurityAction.INVENTORY_QUANTITY_READ,
                SecurityAction.INVENTORY_COST_READ,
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
            enrolled = true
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
        unitCode: String,
        dimension: UnitDimension,
        code: String,
        effectiveFrom: UtcInstant,
    ): LocalSignedSkuV1 {
        val pub = LocalPublishedSkuV1(
            company, id(), skuId, id(), Revision(1), Revision(1),
            LocalNamesV1("Synthetic $code", "مادة $code"), code, emptyList(), unitId, 0,
            LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
            listOf(
                LocalPriceV1(
                    id(), Revision(1), null, 0, qty(unitId, 1), effectiveFrom = effectiveFrom,
                    unitPrice = UnitPrice.parse(Currency.EGP, "10"), inclusion = TaxInclusion.INCLUSIVE,
                    tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                ),
            ),
            unitDefinitions = listOf(CatalogUnit(unitId, Code.exact(unitCode), dimension, 0)),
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

    @Test
    fun installedPairedLanClientExecutesProductionBatchEnforcesCostGrantAndRecoversRetainedResult() = runBlocking {
        val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
        val root = Files.createTempDirectory(Path.of("/var/tmp"), "prod-batch-lan-rpc-", ownerOnly)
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
            val clientSdk = clientTarget.acquireSdkIdentity(masterSdk.appId, "Production Batch LAN Client")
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

            // 2) Enroll two distinct employees on the paired LAN client device:
            //    - prod.manager: holds INVENTORY_QUANTITY_READ + INVENTORY_COST_READ + INVENTORY_ADJUST + OPERATION_RESULT_RECOVERY
            //    - qty.clerk:    holds INVENTORY_QUANTITY_READ + INVENTORY_ADJUST + OPERATION_RESULT_RECOVERY (NO INVENTORY_COST_READ!)
            val managerActor = id()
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
                managerActor,
                "prod.manager",
                setOf(
                    SecurityAction.INVENTORY_QUANTITY_READ,
                    SecurityAction.INVENTORY_COST_READ,
                    SecurityAction.INVENTORY_ADJUST,
                    SecurityAction.OPERATION_RESULT_RECOVERY,
                ),
            )
            enrollEmployee(
                clerkActor,
                "qty.clerk",
                setOf(
                    SecurityAction.INVENTORY_QUANTITY_READ,
                    SecurityAction.INVENTORY_ADJUST,
                    SecurityAction.OPERATION_RESULT_RECOVERY,
                ),
            )

            // 3) Seed real warehouse opening stock on Master:
            //    5,000g flour @ 10,000 minor (2/g) and 1,000g butter @ 12,000 minor (12/g).
            val effectiveFrom = UtcInstant.parseCanonical("2026-11-01T10:00:00Z")
            val company = CompanyScope(scope.organizationId, scope.companyId)
            val unitEa = id()
            val unitGram = id()
            val warehouse = id()
            val recipeId = id()
            val outputSku = id()
            val flourSku = id()
            val butterSku = id()

            master.withOwnerClient { masterEp, creds ->
                committed(masterEp.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "prod.lan.init")))
                suspend fun configure(request: LocalConfigurationRequestV1) =
                    committed(masterEp.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

                configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("LAN Production Kitchen", "مطبخ الإنتاج"), true)))
                for ((sku, code, qtyVal, costVal) in listOf(
                    Triple(flourSku, "FLOUR-LAN", qty(unitGram, 5_000) to money(10_000)),
                    Triple(butterSku, "BUTTER-LAN", qty(unitGram, 1_000) to money(12_000)),
                ).map { (s, c, qc) -> listOf(s, c, qc.first, qc.second) }) {
                    val skuId = sku as DomainId
                    val codeStr = code as String
                    val q = qtyVal as Quantity
                    val cost = costVal as Money
                    val signed = publishSku(master.publications, company, skuId, unitGram, "G", UnitDimension.MASS, codeStr, effectiveFrom)
                    configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
                    val basisId = id()
                    val allocId = id()
                    configure(
                        LocalConfigurationRequestV1.ApproveReceiving(
                            LocalReceivingApprovalV1(
                                basisId, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                                listOf(LocalApprovedStockLineV1(allocId, skuId, warehouse, q, cost, false)),
                            ),
                        ),
                    )
                    committed(
                        masterEp.execute(
                            creds,
                            LocalStockRelationalCommandsV2.opening(
                                op(),
                                LocalGoodsReceiptRequest(
                                    id(), basisId, Revision(0),
                                    listOf(LocalStockItemVersion(skuId, null)),
                                    listOf(
                                        LocalGoodsReceiptLine(
                                            id(), allocId, id(), skuId, warehouse, q, null, null, null, LocalReceiptDisposition.RELEASED, cost,
                                        ),
                                    ),
                                    "prod.lan.opening",
                                ),
                            ),
                        ),
                    )
                }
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
            assertTrue(tcpPort > 0, "Expected live OS TCP port from RpcHost")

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
                LocalBranchDisplayLabels(scope, "Synthetic Production LAN Company", "Synthetic Production LAN Branch"),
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

            // 5) Drive the FULL production batch lifecycle over the REAL installed LAN client RPC gateway as prod.manager!
            val batchId = id()
            val sendOp = op()
            driveManagerProductionLifecycleOverLan(
                heldGateway = heldGateway,
                batchId = batchId,
                sendOp = sendOp,
                recipeId = recipeId,
                outputSku = outputSku,
                warehouse = warehouse,
                unitEa = unitEa,
                unitGram = unitGram,
                flourSku = flourSku,
                butterSku = butterSku,
            )

            // 6) Direct installed LAN client RPC read, snapshot, AND retained-result lookup verification:
            val canonicalSendPayload = LocalProductionBatchCodec.encode(
                LocalProductionBatchRequestV1.SendProduction(
                    batchId = batchId,
                    recipeId = recipeId,
                    recipeRevision = Revision(1),
                    outputSkuId = outputSku,
                    warehouseId = warehouse,
                    estimatedYield = qty(unitEa, 10),
                    issuedIngredients = listOf(
                        LocalProductionIngredientIssueV1(flourSku, qty(unitGram, 2_000), money(1)),
                        LocalProductionIngredientIssueV1(butterSku, qty(unitGram, 500), money(1)),
                    ),
                ),
            )
            val sendIdentity = OperationIdentity(
                scope.branchId,
                sendOp,
                managerActor,
                1,
                semanticDigest(scope, managerActor, LocalProductionBatchCodec.COMMAND, canonicalSendPayload).value,
            )

            val sendCommand = MutationRequest(sendOp, LocalProductionBatchCodec.COMMAND, canonicalSendPayload)
            verifyManagerRpcAndCostRevocation(
                directory = directory,
                masterClient = masterClient,
                cohostedClient = checkNotNull(master.service.client),
                cohostedConnectionId = checkNotNull(master.service.localConnectionId),
                scope = scope,
                managerActor = managerActor,
                batchId = batchId,
                flourSku = flourSku,
                sendIdentity = sendIdentity,
                sendCommand = sendCommand,
            )
            verifyQuantityOnlyClerkDeniedOverLan(
                directory = directory,
                heldGateway = heldGateway,
                batchId = batchId,
                recipeId = recipeId,
                outputSku = outputSku,
                warehouse = warehouse,
                unitEa = unitEa,
                unitGram = unitGram,
                flourSku = flourSku,
                butterSku = butterSku,
                sendIdentity = sendIdentity,
            )

            // 7) Close RPC transport, cold-reopen Master SQLite, and confirm committed inventory & batch durability.
            gateway?.closeAndAwait(); gateway = null
            journals?.close(); journals = null
            rpcOwner?.close(); rpcOwner = null
            host?.close(); host = null

            master.reopenCold()
            verifyColdReopenDurability(master, warehouse, flourSku, butterSku, outputSku, batchId)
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

    private suspend fun driveManagerProductionLifecycleOverLan(
        heldGateway: LocalEndpointBranchGateway,
        batchId: DomainId,
        sendOp: OperationId,
        recipeId: DomainId,
        outputSku: DomainId,
        warehouse: DomainId,
        unitEa: DomainId,
        unitGram: DomainId,
        flourSku: DomainId,
        butterSku: DomainId,
    ) {
        val sendIntent = LocalCommandIntent(
            operationId = sendOp,
            action = LocalAction.PRODUCTION_SEND,
            formVersion = 1,
            reference = null,
            values = listOf(
                LocalScalarInput(LocalField.BATCH_ID, LocalScalarValue.Identifier(batchId)),
                LocalScalarInput(LocalField.RECIPE_ID, LocalScalarValue.Identifier(recipeId)),
                LocalScalarInput(LocalField.EXPECTED_FOOD_RECIPE_REVISION, LocalScalarValue.Integer(1)),
                LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Identifier(outputSku)),
                LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Identifier(warehouse)),
                LocalScalarInput(LocalField.UNIT, LocalScalarValue.Identifier(unitEa)),
                LocalScalarInput(LocalField.QUANTITY_SCALE, LocalScalarValue.Integer(0)),
                LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("10")),
            ),
            lineField = LocalField.LINES,
            lines = listOf(
                LocalInputLine(
                    id(),
                    listOf(
                        LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Identifier(flourSku)),
                        LocalScalarInput(LocalField.UNIT, LocalScalarValue.Identifier(unitGram)),
                        LocalScalarInput(LocalField.QUANTITY_SCALE, LocalScalarValue.Integer(0)),
                        LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("2000")),
                        LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("0.01")),
                    ),
                ),
                LocalInputLine(
                    id(),
                    listOf(
                        LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Identifier(butterSku)),
                        LocalScalarInput(LocalField.UNIT, LocalScalarValue.Identifier(unitGram)),
                        LocalScalarInput(LocalField.QUANTITY_SCALE, LocalScalarValue.Integer(0)),
                        LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("500")),
                        LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("0.01")),
                    ),
                ),
            ),
        )

        val managerSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
            heldGateway.signIn("prod.manager", EMPLOYEE_PASSWORD.toCharArray(), false),
        ).session
        try {
            val workflows = managerSession.workflows

            val invPage = assertIs<LocalReadResult.Available>(
                workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY)),
            ).page
            assertTrue(
                invPage.forms.any { it.action == LocalAction.PRODUCTION_SEND },
                "Installed LAN client Inventory page must advertise PRODUCTION_SEND for prod.manager",
            )

            // PRODUCTION_SEND over real LAN_BUSINESS RPC
            val sendStaged = assertIs<LocalStageResult.Staged>(workflows.stage(sendIntent))
            val sendRecorded = assertIs<LocalOperationResult.Recorded>(workflows.submit(sendStaged.operation.operationId))
            assertEquals(LocalRecordedDecision.APPLIED, sendRecorded.decision, "LAN SendProduction must apply: ${sendRecorded.message}")
            assertEquals(LocalRecordKind.PRODUCTION_BATCH, sendRecorded.result?.reference?.kind)
            assertIs<LocalAcknowledgementResult.Acknowledged>(workflows.acknowledgeRecorded(sendStaged.operation.operationId))

            val wipPage = assertIs<LocalReadResult.Available>(
                workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, search = "batch:${batchId.value}")),
            ).page
            val wipRecord = wipPage.records.single()
            assertEquals(Revision(0), wipRecord.reference.revision)
            assertTrue(wipPage.forms.any { it.action == LocalAction.PRODUCTION_RECORD_WASTE })
            assertTrue(wipPage.forms.any { it.action == LocalAction.PRODUCTION_POST_YIELD })
            assertFalse(wipPage.forms.any { it.action == LocalAction.PRODUCTION_RECORD_ASSEMBLED_SALE })

            // PRODUCTION_RECORD_WASTE over real LAN_BUSINESS RPC
            val wasteStaged = assertIs<LocalStageResult.Staged>(
                workflows.stage(
                    LocalCommandIntent(
                        operationId = op(),
                        action = LocalAction.PRODUCTION_RECORD_WASTE,
                        formVersion = 1,
                        reference = wipRecord.reference,
                        values = listOf(
                            LocalScalarInput(LocalField.BATCH_ID, LocalScalarValue.Identifier(batchId)),
                            LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(0)),
                            LocalScalarInput(LocalField.UNIT, LocalScalarValue.Identifier(unitEa)),
                            LocalScalarInput(LocalField.QUANTITY_SCALE, LocalScalarValue.Integer(0)),
                            LocalScalarInput(LocalField.WASTE_QUANTITY, LocalScalarValue.Decimal("1")),
                            LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("LAN client tray waste")),
                        ),
                    ),
                ),
            )
            val wasteRecorded = assertIs<LocalOperationResult.Recorded>(workflows.submit(wasteStaged.operation.operationId))
            assertEquals(LocalRecordedDecision.APPLIED, wasteRecorded.decision, wasteRecorded.message.english)
            assertIs<LocalAcknowledgementResult.Acknowledged>(workflows.acknowledgeRecorded(wasteStaged.operation.operationId))

            // PRODUCTION_POST_YIELD over real LAN_BUSINESS RPC
            val yieldStaged = assertIs<LocalStageResult.Staged>(
                workflows.stage(
                    LocalCommandIntent(
                        operationId = op(),
                        action = LocalAction.PRODUCTION_POST_YIELD,
                        formVersion = 1,
                        reference = LocalRecordReference(LocalRecordKind.PRODUCTION_BATCH, batchId, Revision(1)),
                        values = listOf(
                            LocalScalarInput(LocalField.BATCH_ID, LocalScalarValue.Identifier(batchId)),
                            LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(1)),
                            LocalScalarInput(LocalField.UNIT, LocalScalarValue.Identifier(unitEa)),
                            LocalScalarInput(LocalField.QUANTITY_SCALE, LocalScalarValue.Integer(0)),
                            LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("8")),
                            LocalScalarInput(LocalField.WASTE_QUANTITY, LocalScalarValue.Decimal("1")),
                            LocalScalarInput(LocalField.WASTE_COST, LocalScalarValue.Decimal("20.00")),
                        ),
                    ),
                ),
            )
            val yieldRecorded = assertIs<LocalOperationResult.Recorded>(workflows.submit(yieldStaged.operation.operationId))
            assertEquals(LocalRecordedDecision.APPLIED, yieldRecorded.decision, yieldRecorded.message.english)
            assertIs<LocalAcknowledgementResult.Acknowledged>(workflows.acknowledgeRecorded(yieldStaged.operation.operationId))

            // PRODUCTION_RECORD_ASSEMBLED_SALE over real LAN_BUSINESS RPC
            val saleStaged = assertIs<LocalStageResult.Staged>(
                workflows.stage(
                    LocalCommandIntent(
                        operationId = op(),
                        action = LocalAction.PRODUCTION_RECORD_ASSEMBLED_SALE,
                        formVersion = 1,
                        reference = LocalRecordReference(LocalRecordKind.PRODUCTION_BATCH, batchId, Revision(2)),
                        values = listOf(
                            LocalScalarInput(LocalField.BATCH_ID, LocalScalarValue.Identifier(batchId)),
                            LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(2)),
                            LocalScalarInput(LocalField.SALE_ID, LocalScalarValue.Identifier(id())),
                            LocalScalarInput(LocalField.UNIT, LocalScalarValue.Identifier(unitEa)),
                            LocalScalarInput(LocalField.QUANTITY_SCALE, LocalScalarValue.Integer(0)),
                            LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("3")),
                        ),
                    ),
                ),
            )
            val saleRecorded = assertIs<LocalOperationResult.Recorded>(workflows.submit(saleStaged.operation.operationId))
            assertEquals(LocalRecordedDecision.APPLIED, saleRecorded.decision, saleRecorded.message.english)
            assertIs<LocalAcknowledgementResult.Acknowledged>(workflows.acknowledgeRecorded(saleStaged.operation.operationId))

            val finalPage = assertIs<LocalReadResult.Available>(
                workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, search = "batch:${batchId.value}")),
            ).page
            val finalRec = finalPage.records.single()
            assertEquals(Revision(3), finalRec.reference.revision)
            assertEquals("RELEASED", finalRec.status?.english)
            assertEquals("5", finalRec.values.first { it.label.english == "Sellable assembled remaining" }.value.english)
            assertEquals("0", finalRec.values.first { it.label.english == "Component reconsumption count" }.value.english)
            assertEquals("80.00 EGP", finalRec.values.first { it.label.english == "Released finished cost" }.value.english)
            assertEquals("20.00 EGP", finalRec.values.first { it.label.english == "Recorded waste cost" }.value.english)

            assertEquals(LocalSessionEndResult.REVOKED, managerSession.logout())
        } finally {
            managerSession.close()
        }
    }

    private suspend fun verifyManagerRpcAndCostRevocation(
        directory: com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient,
        masterClient: AndroidOriginalLocalClient,
        cohostedClient: LocalMasterClient,
        cohostedConnectionId: DomainId,
        scope: BranchScope,
        managerActor: DomainId,
        batchId: DomainId,
        flourSku: DomainId,
        sendIdentity: OperationIdentity,
        sendCommand: MutationRequest,
    ) {
        val managerAuth = assertIs<LocalAuthenticationResult.Authenticated>(
            directory.signIn(directory.connectionId, LocalLoginIdentifier("prod.manager"), EMPLOYEE_PASSWORD.toCharArray(), false),
        )
        val managerCreds = LocalGatewayCredentials(directory.connectionId, managerAuth.tokens.access)
        val cohostedAuth = assertIs<LocalAuthenticationResult.Authenticated>(
            cohostedClient.signIn(cohostedConnectionId, LocalLoginIdentifier("prod.manager"), EMPLOYEE_PASSWORD.toCharArray(), false),
        )
        val cohostedCreds = LocalGatewayCredentials(cohostedConnectionId, cohostedAuth.tokens.access)
        try {
            val readReply = assertIs<ReadReply.Data>(directory.read(managerCreds, LocalProductionBatchCodec.read(batchId)))
            val readBatch = assertIs<LocalProductionBatchReadResultV1.Found>(LocalProductionBatchCodec.decodeRead(readReply.payload)).batch
            assertEquals(Revision(3), readBatch.revision)
            assertEquals(money(8_000), readBatch.releasedFinishedCost)
            assertEquals(money(2_000), readBatch.recordedWasteCost)

            val snapReply = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                directory.snapshot(managerCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalProductionBatchCodec.read(batchId)),
            )
            val snapBatch = assertIs<LocalProductionBatchReadResultV1.Found>(LocalProductionBatchCodec.decodeRead(snapReply.data.payload)).batch
            assertEquals(readBatch, snapBatch)

            val lookupReply = assertIs<LookupReply.Found>(directory.lookup(managerCreds, sendIdentity))
            assertTrue(lookupReply.result.committed)
            assertTrue(lookupReply.result.replayed)
            val lookedUp = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(lookupReply.result.result),
            ).batch
            assertEquals(batchId, lookedUp.batchId)
            assertEquals(money(10_000), lookedUp.totalIssuedCost)

            // Before cost-grant revocation, co-hosted lookup and duplicate execute both succeed for prod.manager.
            val cohostedLookupBefore = assertIs<LookupReply.Found>(cohostedClient.lookup(cohostedCreds, sendIdentity))
            assertEquals(money(10_000), assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(cohostedLookupBefore.result.result),
            ).batch.totalIssuedCost)
            val cohostedReplayBefore = assertIs<MutationReply.Recorded>(cohostedClient.execute(cohostedCreds, sendCommand))
            assertTrue(cohostedReplayBefore.replayed)
            assertEquals(money(10_000), assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(cohostedReplayBefore.result),
            ).batch.totalIssuedCost)

            // Revoke ONLY INVENTORY_COST_READ from prod.manager (keeping INVENTORY_QUANTITY_READ,
            // INVENTORY_ADJUST, and OPERATION_RESULT_RECOVERY). The SAME original actor must now
            // be denied batch read, snapshot, AND retained-result lookup on their own sendIdentity!
            val reducedGrants = setOf(
                SecurityAction.INVENTORY_QUANTITY_READ,
                SecurityAction.INVENTORY_ADJUST,
                SecurityAction.OPERATION_RESULT_RECOVERY,
            ).flatMap { action ->
                listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER).map { verb ->
                    PermissionGrant(
                        Permission(action, verb),
                        scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                        OwnerAccess.OWN_ONLY,
                        managerActor,
                    )
                }
            }
            val reducedPolicy = ActivatedLocalPolicy(
                scope,
                managerActor,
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

            val revokedReadFailure = try {
                val reply = directory.read(managerCreds, LocalProductionBatchCodec.read(batchId))
                assertEquals(ReadFailure.AUTHORIZATION_DENIED, assertIs<ReadReply.Unavailable>(reply).reason)
                null
            } catch (rpc: RpcFailure) {
                rpc
            }
            if (revokedReadFailure != null) {
                assertEquals(RpcFailureKind.Unauthorized, revokedReadFailure.kind, "Same actor without INVENTORY_COST_READ must be rejected Unauthorized on batch read")
            }

            val revokedSnapFailure = try {
                val reply = directory.snapshot(managerCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalProductionBatchCodec.read(batchId))
                assertEquals(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED, assertIs<LocalMasterChangesReplyV1.Unavailable>(reply).reason)
                null
            } catch (rpc: RpcFailure) {
                rpc
            }
            if (revokedSnapFailure != null) {
                assertEquals(RpcFailureKind.Unauthorized, revokedSnapFailure.kind, "Same actor without INVENTORY_COST_READ must be rejected Unauthorized on batch snapshot")
            }

            // LAN_BUSINESS lookup denies unauthorized retained-result disclosure inside businessReply
            // (LocalRpcMasterSessionIngress.kt) via non-disclosing RpcReply.ApplicationError(UNAVAILABLE),
            // which LocalMasterClientRpcBridgeV1 maps to LookupReply.Deferred(STORAGE_UNCERTAIN) with
            // zero payload bytes. Verify both the non-disclosing denial AND that the exact same live
            // directory/session still serves quantity-only inventory reads (INVENTORY_QUANTITY_READ).
            assertTrue(directory.isCurrent(), "Directory client must still be live before revoked lookup")
            val revokedLookupFailure = try {
                val reply = directory.lookup(managerCreds, sendIdentity)
                val deferred = assertIs<LookupReply.Deferred>(
                    reply,
                    "Revoked actor without INVENTORY_COST_READ must never receive LookupReply.Found; got $reply",
                )
                assertTrue(
                    deferred.reason in setOf(DeferredReason.AUTHORIZATION_DENIED, DeferredReason.STORAGE_UNCERTAIN),
                    "Expected AUTHORIZATION_DENIED or non-disclosing STORAGE_UNCERTAIN on revoked lookup, got ${deferred.reason}",
                )
                null
            } catch (rpc: RpcFailure) {
                rpc
            }
            if (revokedLookupFailure != null) {
                assertEquals(RpcFailureKind.Unauthorized, revokedLookupFailure.kind, "Same original actor without INVENTORY_COST_READ must be rejected Unauthorized on retained lookup")
            }
            assertTrue(directory.isCurrent(), "Directory client must remain live after revoked lookup")
            val revokedLanReplayFailure = try {
                val reply = directory.execute(managerCreds, sendCommand)
                val deferred = assertIs<MutationReply.Deferred>(
                    reply,
                    "Revoked actor without INVENTORY_COST_READ must never receive MutationReply.Recorded on LAN duplicate execute; got $reply",
                )
                assertTrue(
                    deferred.reason in setOf(DeferredReason.AUTHORIZATION_DENIED, DeferredReason.STORAGE_UNCERTAIN),
                    "Expected AUTHORIZATION_DENIED or non-disclosing STORAGE_UNCERTAIN on revoked LAN duplicate execute, got ${deferred.reason}",
                )
                null
            } catch (rpc: RpcFailure) {
                rpc
            }
            if (revokedLanReplayFailure != null) {
                assertEquals(RpcFailureKind.Unauthorized, revokedLanReplayFailure.kind)
            }
            assertTrue(directory.isCurrent(), "Directory client must remain live after revoked duplicate execute")

            // Co-hosted Master lookup AND duplicate execute with the same operationId MUST ALSO deny
            // retained cost disclosure after INVENTORY_COST_READ is revoked, while non-cost quantity
            // reads still succeed on the same session.
            val cohostedLookupAfter = assertIs<LookupReply.Deferred>(
                cohostedClient.lookup(cohostedCreds, sendIdentity),
                "Co-hosted local lookup must deny retained production batch cost disclosure after INVENTORY_COST_READ revocation",
            )
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, cohostedLookupAfter.reason)

            val cohostedReplayAfter = assertIs<MutationReply.Deferred>(
                cohostedClient.execute(cohostedCreds, sendCommand),
                "Co-hosted duplicate execute with same operationId must deny retained production batch cost disclosure after INVENTORY_COST_READ revocation",
            )
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, cohostedReplayAfter.reason)

            val cohostedStillAllowedQty = assertIs<ReadReply.Data>(
                cohostedClient.read(cohostedCreds, LocalStockCommands.quantities(flourSku)),
                "Co-hosted actor retaining INVENTORY_QUANTITY_READ must still read non-cost stock quantities",
            )
            assertTrue(LocalStockQueries.decodeQuantities(cohostedStillAllowedQty.payload).rows.isNotEmpty())

            val stillAllowedQtyReply = assertIs<ReadReply.Data>(
                directory.read(managerCreds, LocalStockCommands.quantities(flourSku)),
                "Same actor retaining INVENTORY_QUANTITY_READ must still read non-cost stock quantities over the same LAN directory",
            )
            assertTrue(LocalStockQueries.decodeQuantities(stillAllowedQtyReply.payload).rows.isNotEmpty())
        } finally {
            runCatching { cohostedClient.logout(cohostedCreds) }
            cohostedAuth.tokens.destroy()
            assertEquals(LocalSignOutResult.Revoked, directory.logout(managerCreds))
            managerAuth.tokens.destroy()
        }
    }

    private suspend fun verifyQuantityOnlyClerkDeniedOverLan(
        directory: com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient,
        heldGateway: LocalEndpointBranchGateway,
        batchId: DomainId,
        recipeId: DomainId,
        outputSku: DomainId,
        warehouse: DomainId,
        unitEa: DomainId,
        unitGram: DomainId,
        flourSku: DomainId,
        butterSku: DomainId,
        sendIdentity: OperationIdentity,
    ) {
        val clerkAuth = assertIs<LocalAuthenticationResult.Authenticated>(
            directory.signIn(directory.connectionId, LocalLoginIdentifier("qty.clerk"), EMPLOYEE_PASSWORD.toCharArray(), false),
        )
        val clerkCreds = LocalGatewayCredentials(directory.connectionId, clerkAuth.tokens.access)
        try {
            // Fresh SendProduction by qty.clerk (who HAS INVENTORY_ADJUST + INVENTORY_QUANTITY_READ, NO INVENTORY_COST_READ)
            // MUST be denied at the Master over LAN RPC so authoritative ingredient/batch costs are never disclosed!
            val clerkFreshSendCmd = LocalProductionBatchCodec.command(
                op(),
                LocalProductionBatchRequestV1.SendProduction(
                    batchId = id(),
                    recipeId = recipeId,
                    recipeRevision = Revision(1),
                    outputSkuId = outputSku,
                    warehouseId = warehouse,
                    estimatedYield = qty(unitEa, 5),
                    issuedIngredients = listOf(
                        LocalProductionIngredientIssueV1(flourSku, qty(unitGram, 1_000), money(1)),
                        LocalProductionIngredientIssueV1(butterSku, qty(unitGram, 250), money(1)),
                    ),
                ),
            )
            val clerkExecFailure = try {
                val reply = directory.execute(clerkCreds, clerkFreshSendCmd)
                val deferred = assertIs<MutationReply.Deferred>(
                    reply,
                    "Clerk with INVENTORY_ADJUST alone (no INVENTORY_COST_READ) must not receive MutationReply.Recorded; got $reply",
                )
                assertTrue(deferred.reason in setOf(DeferredReason.AUTHORIZATION_DENIED, DeferredReason.STORAGE_UNCERTAIN))
                null
            } catch (rpc: RpcFailure) {
                rpc
            }
            if (clerkExecFailure != null) {
                assertEquals(RpcFailureKind.Unauthorized, clerkExecFailure.kind, "Clerk without INVENTORY_COST_READ must be rejected Unauthorized on SendProduction")
            }

            val clerkReadFailure = try {
                val reply = directory.read(clerkCreds, LocalProductionBatchCodec.read(batchId))
                assertEquals(ReadFailure.AUTHORIZATION_DENIED, assertIs<ReadReply.Unavailable>(reply).reason)
                null
            } catch (rpc: RpcFailure) {
                rpc
            }
            if (clerkReadFailure != null) {
                assertEquals(RpcFailureKind.Unauthorized, clerkReadFailure.kind, "Quantity-only clerk must not read cost-bearing batch over LAN RPC")
            }

            val clerkSnapFailure = try {
                val reply = directory.snapshot(clerkCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalProductionBatchCodec.read(batchId))
                assertEquals(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED, assertIs<LocalMasterChangesReplyV1.Unavailable>(reply).reason)
                null
            } catch (rpc: RpcFailure) {
                rpc
            }
            if (clerkSnapFailure != null) {
                assertEquals(RpcFailureKind.Unauthorized, clerkSnapFailure.kind, "Quantity-only clerk must not snapshot cost-bearing batch over LAN RPC")
            }

            val clerkLookupDenied = try {
                val reply = directory.lookup(clerkCreds, sendIdentity)
                assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<LookupReply.Deferred>(reply).reason)
                true
            } catch (rpc: RpcFailure) {
                assertEquals(RpcFailureKind.Unauthorized, rpc.kind)
                true
            } catch (_: IllegalStateException) {
                // LocalRpcOriginalClientOwner also rejects cross-actor retained lookup locally before sending.
                true
            }
            assertTrue(clerkLookupDenied)
        } finally {
            assertEquals(LocalSignOutResult.Revoked, directory.logout(clerkCreds))
            clerkAuth.tokens.destroy()
        }

        val clerkSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
            heldGateway.signIn("qty.clerk", EMPLOYEE_PASSWORD.toCharArray(), false),
        ).session
        try {
            val clerkInvPage = assertIs<LocalReadResult.Available>(
                clerkSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY)),
            ).page
            assertFalse(
                clerkInvPage.forms.any { it.action == LocalAction.PRODUCTION_SEND },
                "Quantity-only clerk without INVENTORY_COST_READ must not be offered cost-bearing PRODUCTION_SEND form",
            )
            val clerkBatchRead = assertIs<LocalReadResult.Unavailable>(
                clerkSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, search = "batch:${batchId.value}")),
            )
            assertTrue(
                clerkBatchRead.problem in setOf(LocalServiceProblem.DENIED, LocalServiceProblem.UNAVAILABLE),
                "Expected DENIED/UNAVAILABLE on quantity-only clerk batch lookup, got ${clerkBatchRead.problem}",
            )
            assertEquals(LocalSessionEndResult.REVOKED, clerkSession.logout())
        } finally {
            clerkSession.close()
        }
    }

    private suspend fun verifyColdReopenDurability(
        master: MasterNode,
        warehouse: DomainId,
        flourSku: DomainId,
        butterSku: DomainId,
        outputSku: DomainId,
        batchId: DomainId,
    ) {
        master.withOwnerClient { masterEp, creds ->
            suspend fun onHand(sku: DomainId): Long = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(masterEp.read(creds, LocalStockCommands.quantities(sku))).payload,
            ).rows.filter { it.position.warehouseId == warehouse && it.position.custody == StockCustody.RELEASED }
                .sumOf { it.onHand.scaled }

            assertEquals(3_000L, onHand(flourSku), "Flour balance must persist after cold reopen")
            assertEquals(500L, onHand(butterSku), "Butter balance must persist after cold reopen")
            assertEquals(5L, onHand(outputSku), "Assembled output balance must persist after cold reopen")
            val coldBatch = assertIs<LocalProductionBatchReadResultV1.Found>(
                LocalProductionBatchCodec.decodeRead(
                    assertIs<ReadReply.Data>(masterEp.read(creds, LocalProductionBatchCodec.read(batchId))).payload,
                ),
            ).batch
            assertEquals(Revision(3), coldBatch.revision)
            assertEquals(0, coldBatch.componentReconsumptionCount)
            assertEquals(money(8_000), coldBatch.releasedFinishedCost)
            assertEquals(money(2_000), coldBatch.recordedWasteCost)
            Unit
        }
    }
}
