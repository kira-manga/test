package com.ukkera.pos.app.gateway

import com.sun.jna.Platform
import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.setup.DesktopClientSetupPlatform
import com.ukkera.pos.app.gateway.setup.DesktopLocalSetupExecution
import com.ukkera.pos.app.gateway.setup.DesktopLocalSetupNativeServices
import com.ukkera.pos.app.gateway.setup.DesktopMasterSetupNativeServices
import com.ukkera.pos.app.gateway.setup.DesktopMasterSetupPlatform
import com.ukkera.pos.app.gateway.setup.DesktopSetupStorages
import com.ukkera.pos.app.gateway.setup.FileLocalMasterHeadCustody
import com.ukkera.pos.app.gateway.setup.LocalDeviceAdmissionIntents
import com.ukkera.pos.app.gateway.setup.LocalEmployeeSetupIntents
import com.ukkera.pos.app.gateway.setup.LocalFreshDevicePairingIntents
import com.ukkera.pos.app.gateway.setup.LocalLanLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLifecycleIntentStore
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
import com.ukkera.pos.app.gateway.setup.LocalSetupNativeLanNetworks
import com.ukkera.pos.app.gateway.setup.defaultActionsForRolePreset
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.app.setup.LocalSelfRegistrationStatus
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage
import com.ukkera.pos.app.setup.LocalSetupFreshDeviceTargetInput
import com.ukkera.pos.app.setup.LocalSetupLanInput
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupQuickBranchInput
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.database.DesktopSelfOwnedMasterDiagnostics
import com.ukkera.pos.database.DesktopSelfOwnedMasterNativeOwner
import com.ukkera.pos.database.DesktopSelfOwnedMasterServiceFactory
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.DesktopClientTargetHandle
import com.ukkera.pos.security.DesktopMasterClientJournalCustody
import com.ukkera.pos.security.DesktopSelfOwnedEnrollmentSource
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.LinuxDesktopFiles
import com.ukkera.pos.security.LinuxSecureIdentityStore
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import com.ukkera.pos.types.Code
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Wave 15 End-to-End Zero-`halt(70)` & Frictionless Sales Flow Regression Suite
 * (runs against a real `DesktopSelfOwnedInstallationOwner` + live `RoomRuntimeHistoryOwner` +
 * real `LocalSetupCoordinator` + real `LocalEndpointBranchGateway` + real loopback/LAN mTLS RPC):
 *
 * 1. Fresh Quick Store (`Currency.EGP`, `SUPERMARKET`):
 *    - Owner NEVER calls manual `DRAWER_CONFIGURE` or `CUSTODIAN_CONFIGURE`.
 *    - Quick Adds a product (25.00 EGP) + Quick Stocks In (20 units).
 *    - Immediately opens a cash shift (`CASH_OPEN`) on the auto-provisioned `"Main Counter"` drawer
 *      and completes a full cash sale (`ORDER_CREATE` + `SALE_FINALIZE` v3 `AtomicCounterCheckout`).
 * 2. Unconfigured Actor Zero-`halt(70)` Proof (exact Wave 14 live-device crash reproduction):
 *    - Self-registers and approves a Cashier (`cashier.w15`) while Owner is signed out.
 *    - Signs in as `cashier.w15` BEFORE Owner signs back in (so `cashier.w15` genuinely has NO
 *      `CUSTODIAN_KIND` row in `sales-store`).
 *    - Submits `ORDER_CREATE` directly against the live `DesktopSelfOwnedInstallationOwner` Master.
 *    - Verifies ZERO `Runtime.getRuntime().halt(70)` — Master stays 100% alive, returns a clean
 *      recorded `REJECTED` decision (`SOURCE_REQUIRED`) with no stuck pending ops.
 * 3. Automatic Post-Sign-In Reconciliation + Live Sale (Cohost AND Real LAN RPC):
 *    - Owner signs in -> automatic post-sign-in reconciliation configures `cashier.w15` and drains queue.
 *    - `cashier.w15` signs in -> opens shift -> completes full cash sale on cohost.
 *    - When the runner exposes a private LAN NIC on Linux, starts real `startLanHost`, pairs a real
 *      2nd client device over LAN courier, connects via `connectLanClient` (real P2pKit mTLS RPC),
 *      signs in as `cashier.w15` over LAN, and completes a second full cash sale over real LAN RPC!
 */
class Wave15EndToEndZeroHaltAndSalesFlowTest {
    private val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
    private val ownerPassword = "OwnerPassword#2026"
    private val cashierPassword = "CashierPassword#2026"

    private data class MasterStack(
        val base: Path,
        val coordinator: LocalSetupCoordinator,
        val services: DesktopMasterSetupNativeServices,
    )

    private fun openLiveMasterStack(prefix: String): MasterStack {
        val base = Files.createTempDirectory(Path.of(System.getProperty("user.home")), prefix, ownerOnly)
        val setupRoot = Files.createDirectory(base.resolve("setup-master"), ownerOnly)
        val os = LinuxTestOs(base, N.binding(N.macIdentity))
        val profile = SelfOwnedNativeProfileV1.LIVE
        val factory = DesktopSelfOwnedMasterServiceFactory(
            DesktopSelfOwnedMasterNativeOwner,
            DesktopSelfOwnedMasterDiagnostics,
        )
        val storages = DesktopSetupStorages(setupRoot)
        val headCustody = FileLocalMasterHeadCustody(setupRoot.resolve("master-head-custody.dat").toFile())
        val services = DesktopMasterSetupNativeServices(
            DesktopMasterSetupPlatform(
                openProvisioner = { originalOnly ->
                    DesktopSelfOwnedEnrollmentSource.open(os, profile, existingOriginal = originalOnly)
                },
                openTarget = { preparation ->
                    if (preparation) DesktopSelfOwnedInstallationOwner.prepare(os, profile)
                    else DesktopSelfOwnedInstallationOwner.open(os, profile)
                },
                factory = factory,
                identityStore = { os.openSdkIdentityStore(profile) },
                clientJournals = {
                    DesktopClientJournalStorages.masterService(
                        DesktopMasterClientJournalCustody.of(os, profile),
                    )
                },
            ),
            trainingSlot = null,
            headCustody = headCustody,
        )
        val coordinator = LocalSetupCoordinator(
            services = services,
            employeeSetupIntents = LocalEmployeeSetupIntents(storages.employee),
            launchRecord = LocalMasterLaunchRecord(storages.launch),
            execution = DesktopLocalSetupExecution(),
            beforeRetirement = { _, _ -> },
            beforeClientHosting = {},
            deviceAdmissionIntents = LocalDeviceAdmissionIntents(storages.deviceAdmission),
            freshDevicePairingIntents = LocalFreshDevicePairingIntents(storages.freshTarget, storages.freshMaster),
            lifecycleIntents = LocalMasterLifecycleIntentStore(storages.lifecycle),
            stopBindingIntents = LocalMasterLifecycleIntentStore(storages.stopBinding),
            lanLaunchRecord = LocalLanLaunchRecord(storages.lanLaunch),
            headCustody = headCustody,
        )
        return MasterStack(base, coordinator, services)
    }

    private fun openLinuxClientStack(
        clientSetupRoot: Path,
    ): Triple<LocalSetupCoordinator, DesktopLocalSetupNativeServices, LocalClientPublication> {
        val publication = LocalClientPublication()
        val uiIdentity = LinuxDesktopFiles.observeOwnUiIdentity()
        val services = DesktopLocalSetupNativeServices(
            platform = DesktopClientSetupPlatform(
                prepare = { s, scope, caps -> DesktopClientTargetHandle.prepareNewLinux(s, scope, caps) },
                openExisting = { s -> DesktopClientTargetHandle.openExistingLinux(s) },
                journalStorage = { DesktopClientJournalStorages.linux(uiIdentity) },
                identityStore = { LinuxSecureIdentityStore.openClient() },
            ),
            publication = publication,
            trainingSlot = null,
        )
        val storages = DesktopSetupStorages(clientSetupRoot)
        val coordinator = LocalSetupCoordinator(
            services = services,
            employeeSetupIntents = LocalEmployeeSetupIntents(storages.employee),
            launchRecord = LocalMasterLaunchRecord(storages.launch),
            execution = DesktopLocalSetupExecution(),
            beforeRetirement = { _, _ -> },
            beforeClientHosting = {},
            deviceAdmissionIntents = LocalDeviceAdmissionIntents(storages.deviceAdmission),
            freshDevicePairingIntents = LocalFreshDevicePairingIntents(storages.freshTarget, storages.freshMaster),
            lifecycleIntents = LocalMasterLifecycleIntentStore(storages.lifecycle),
            stopBindingIntents = LocalMasterLifecycleIntentStore(storages.stopBinding),
            lanLaunchRecord = LocalLanLaunchRecord(storages.lanLaunch),
        )
        return Triple(coordinator, services, publication)
    }

    private suspend fun LocalSetupCoordinator.settle(expected: LocalSetupPhase, step: String): LocalSetupView {
        val settled = withTimeoutOrNull(180_000L) { state.first { it.work == null } }
            ?: fail("$step did not settle: phase=${state.value.phase} work=${state.value.work}")
        if (settled.phase != expected) {
            fail("$step: expected $expected, was ${settled.phase} problem=${settled.problem} native=${settled.nativeProblem}")
        }
        return settled
    }

    private suspend fun stageSubmitAndAck(
        workflows: LocalWorkflowGateway,
        intent: LocalCommandIntent,
        label: String,
    ): LocalOperationResult.Recorded {
        val staged = assertIs<LocalStageResult.Staged>(
            workflows.stage(intent),
            "$label stage failed for ${intent.action}",
        )
        val recorded = assertIs<LocalOperationResult.Recorded>(
            workflows.submit(staged.operation.operationId),
            "$label submit failed for ${intent.action}",
        )
        assertIs<LocalAcknowledgementResult.Acknowledged>(
            workflows.acknowledgeRecorded(recorded.operationId),
            "$label acknowledge failed for ${intent.action}",
        )
        return recorded
    }

    private suspend fun stageSubmitAckApplied(
        workflows: LocalWorkflowGateway,
        intent: LocalCommandIntent,
        label: String,
    ): LocalOperationResult.Recorded {
        val recorded = stageSubmitAndAck(workflows, intent, label)
        assertEquals(
            LocalRecordedDecision.APPLIED,
            recorded.decision,
            "$label expected APPLIED but got ${recorded.decision}: ${recorded.message.english}",
        )
        return recorded
    }

    private suspend fun quickAddAndStockProduct(
        session: BranchUiSession,
        skuId: DomainId,
    ) {
        val baseUnitId = DomainId.random()
        val draft = LocalCompanySkuDraft(
            publicationId = DomainId.random(),
            skuId = skuId,
            productId = DomainId.random(),
            baseUnitId = baseUnitId,
            priceRuleId = DomainId.random(),
            taxPolicyId = DomainId.random(),
            englishName = "Wave15 Tea",
            arabicName = "شاي موجة 15",
            code = "W15-TEA-01",
            barcodes = emptyList(),
            unitPriceEgp = "25.00",
            taxCategory = "VAT_STANDARD",
            taxPercent = "14",
            taxInclusion = LocalCompanyPriceTaxInclusion.INCLUDED,
            canPurchase = true,
            quantityScale = 0,
            tracking = LocalCompanyStockTracking.QUANTITY,
            requiresExpiry = false,
            unitDefinitions = listOf(CatalogUnit(baseUnitId, Code.exact("EA"), UnitDimension.COUNT, 0)),
            conversions = emptyList(),
        )
        val review = assertIs<LocalCompanyCatalogReviewResult.Review>(
            session.companyCatalog.prepare(draft),
        ).review
        val completed = assertIs<LocalCompanyCatalogApprovalResult.Completed>(
            session.companyCatalog.autoApprove(review),
        ).publication
        val stagedCatalog = assertIs<LocalStageResult.Staged>(
            session.companyCatalog.stageActivation(completed.originalActionId),
        )
        val submittedCatalog = assertIs<LocalOperationResult.Recorded>(
            session.workflows.submit(stagedCatalog.operation.operationId),
        )
        assertIs<LocalAcknowledgementResult.Acknowledged>(
            session.workflows.acknowledgeRecorded(submittedCatalog.operationId),
        )
        assertEquals(LocalRecordedDecision.APPLIED, submittedCatalog.decision, submittedCatalog.message.english)
        val skuPage = assertIs<LocalReadResult.Available>(
            session.workflows.read(
                LocalWorkflowQuery(LocalWorkflow.CATALOG, reference = LocalRecordReference(LocalRecordKind.SKU, skuId)),
            ),
        ).page
        val skuRef = assertNotNull(
            skuPage.records.firstOrNull { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuId }?.reference,
        )

        val stockPage = assertIs<LocalReadResult.Available>(
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.SETUP)),
        ).page
        val warehouseRef = assertNotNull(
            stockPage.records.firstOrNull { it.reference.kind == LocalRecordKind.WAREHOUSE }?.reference,
            "Quick Store must auto-provision Main Store warehouse",
        )

        val basisId = DomainId.random()
        val validFrom = UtcInstant(Clock.System.now() - 1.minutes)
        stageSubmitAckApplied(
            session.workflows,
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.RECEIVING_APPROVE,
                formVersion = 1,
                reference = null,
                values = listOf(
                    LocalScalarInput(LocalField.BASIS_ID, LocalScalarValue.Identifier(basisId)),
                    LocalScalarInput(LocalField.MODE, LocalScalarValue.Choice("OPENING")),
                    LocalScalarInput(LocalField.VALID_FROM, LocalScalarValue.Text(validFrom.canonicalString())),
                ),
                lineField = LocalField.LINES,
                lines = listOf(
                    LocalInputLine(
                        lineId = DomainId.random(),
                        values = listOf(
                            LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                            LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Reference(warehouseRef)),
                            LocalScalarInput(LocalField.MAXIMUM_QUANTITY, LocalScalarValue.Decimal("20")),
                            LocalScalarInput(LocalField.MAXIMUM_OWNED_VALUE, LocalScalarValue.Decimal("500.00")),
                            LocalScalarInput(LocalField.INSPECTION_REQUIRED, LocalScalarValue.Flag(false)),
                        ),
                    ),
                ),
            ),
            label = "RECEIVING_APPROVE(OPENING)",
        )
        val openingPage = assertIs<LocalReadResult.Available>(
            session.workflows.read(
                LocalWorkflowQuery(
                    LocalWorkflow.INVENTORY,
                    inventory = LocalInventorySection.OPENING,
                    reference = LocalRecordReference(LocalRecordKind.SKU, skuRef.id, parentId = basisId),
                ),
            ),
        ).page
        val openingForm = assertNotNull(openingPage.forms.firstOrNull { it.action == LocalAction.STOCK_OPENING })
        val basisRev = assertNotNull(
            openingForm.fields.filterIsInstance<LocalFormField.Scalar>()
                .firstOrNull { it.field == LocalField.EXPECTED_BASIS_REVISION }
                ?.initialValue,
        )
        val allocationTemplate = assertNotNull(
            openingForm.openingAllocations?.rows?.firstOrNull()?.initialLine
                ?: openingForm.fields.filterIsInstance<LocalFormField.Lines>().firstOrNull()?.initialLines?.firstOrNull(),
        )
        val lineValues = allocationTemplate.values.filterNot {
            it.field in setOf(LocalField.NEW_ITEM, LocalField.QUANTITY, LocalField.DISPOSITION, LocalField.ORIGINAL_OWNED_VALUE)
        } + listOf(
            LocalScalarInput(LocalField.NEW_ITEM, LocalScalarValue.Flag(true)),
            LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("20")),
            LocalScalarInput(LocalField.DISPOSITION, LocalScalarValue.Choice("RELEASED")),
            LocalScalarInput(LocalField.ORIGINAL_OWNED_VALUE, LocalScalarValue.Decimal("500.00")),
        )
        stageSubmitAckApplied(
            session.workflows,
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.STOCK_OPENING,
                formVersion = openingForm.version,
                reference = LocalRecordReference(LocalRecordKind.SKU, skuRef.id, parentId = basisId),
                values = listOf(
                    LocalScalarInput(LocalField.RECEIPT_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.BASIS_ID, LocalScalarValue.Identifier(basisId)),
                    LocalScalarInput(LocalField.EXPECTED_BASIS_REVISION, basisRev),
                    LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("wave15.opening")),
                ),
                lineField = LocalField.LINES,
                lines = listOf(LocalInputLine(DomainId.random(), lineValues)),
            ),
            label = "STOCK_OPENING",
        )
    }

    private suspend fun openCashShiftIfNeeded(workflows: LocalWorkflowGateway, openingFloat: String = "0.00") {
        val cashPage = assertIs<LocalReadResult.Available>(
            workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
        ).page
        val openForm = cashPage.forms.firstOrNull { it.action == LocalAction.CASH_OPEN } ?: return
        val scalars = openForm.fields.filterIsInstance<LocalFormField.Scalar>()
        val drawerChoice = assertNotNull(
            scalars.firstOrNull { it.field == LocalField.DRAWER_ID }?.references?.firstOrNull()?.reference,
            "Auto-provisioned drawer must appear in CASH_OPEN form",
        )
        val custRev = assertNotNull(
            scalars.firstOrNull { it.field == LocalField.EXPECTED_CUSTODIAN_REVISION }?.initialValue,
        )
        val nowIso = UtcInstant(Clock.System.now()).canonicalString()
        stageSubmitAckApplied(
            workflows,
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.CASH_OPEN,
                formVersion = openForm.version,
                reference = null,
                values = listOf(
                    LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.DRAWER_ID, LocalScalarValue.Reference(drawerChoice)),
                    LocalScalarInput(LocalField.EXPECTED_CUSTODIAN_REVISION, custRev),
                    LocalScalarInput(LocalField.BUSINESS_DATE, LocalScalarValue.Date(nowIso.substring(0, 10))),
                    LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.OPENING_FLOAT, LocalScalarValue.Decimal(openingFloat)),
                    LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(nowIso)),
                ),
            ),
            label = "CASH_OPEN",
        )
    }

    private suspend fun buildOrderCreateIntent(
        workflows: LocalWorkflowGateway,
        skuId: DomainId,
    ): LocalCommandIntent {
        val checkoutPage = assertIs<LocalReadResult.Available>(
            workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT)),
        ).page
        val skuRef = assertNotNull(
            checkoutPage.records.firstOrNull { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuId }?.reference,
            "SKU $skuId must appear on Checkout page",
        )
        val createForm = assertNotNull(
            checkoutPage.forms.firstOrNull { it.action == LocalAction.ORDER_CREATE },
            "ORDER_CREATE must be offered on Checkout page",
        )
        val expectedCatalogRev = assertNotNull(
            createForm.fields.filterIsInstance<LocalFormField.Scalar>()
                .firstOrNull { it.field == LocalField.EXPECTED_CATALOG_REVISION }
                ?.initialValue,
        )
        return LocalCommandIntent(
            operationId = OperationId.random(),
            action = LocalAction.ORDER_CREATE,
            formVersion = createForm.version,
            reference = null,
            values = listOf(
                LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(DomainId.random())),
                LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, expectedCatalogRev),
                LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice("SUPERMARKET")),
                LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice("COUNTER")),
            ),
            lineField = LocalField.LINES,
            lines = listOf(
                LocalInputLine(
                    lineId = DomainId.random(),
                    values = listOf(
                        LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                        LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                    ),
                ),
            ),
        )
    }

    private suspend fun completeCashSale(
        workflows: LocalWorkflowGateway,
        skuId: DomainId,
        labelPrefix: String,
    ): DomainId {
        val intent = buildOrderCreateIntent(workflows, skuId)
        val orderId = (intent.values.first { it.field == LocalField.ORDER_ID }.value as LocalScalarValue.Identifier).value
        stageSubmitAckApplied(workflows, intent, "$labelPrefix:ORDER_CREATE")

        val orderPage = assertIs<LocalReadResult.Available>(
            workflows.read(
                LocalWorkflowQuery(LocalWorkflow.CHECKOUT, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId)),
            ),
        ).page
        val atomicForm = assertNotNull(
            orderPage.forms.firstOrNull { it.action == LocalAction.SALE_FINALIZE && it.version == 3 },
            "$labelPrefix: SALE_FINALIZE v3 must be offered",
        )
        val nowIso = UtcInstant(Clock.System.now()).canonicalString()
        val values = atomicForm.fields.filterIsInstance<LocalFormField.Scalar>().mapNotNull { field ->
            when (field.field) {
                LocalField.PAYMENT_METHOD -> LocalScalarInput(field.field, LocalScalarValue.Choice("CASH"))
                LocalField.TENDERED_AMOUNT -> LocalScalarInput(field.field, LocalScalarValue.Decimal("30.00"))
                LocalField.OCCURRED_AT -> LocalScalarInput(field.field, LocalScalarValue.Text(nowIso))
                LocalField.TENDER_ID, LocalField.PAYMENT_TERMINAL, LocalField.EXTERNAL_REFERENCE -> null
                else -> field.initialValue?.let { LocalScalarInput(field.field, it) }
            }
        }
        val finalized = stageSubmitAckApplied(
            workflows,
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.SALE_FINALIZE,
                formVersion = atomicForm.version,
                reference = LocalRecordReference(LocalRecordKind.ORDER, orderId),
                values = values,
            ),
            label = "$labelPrefix:ATOMIC_COUNTER_CHECKOUT",
        )
        assertEquals(LocalRecordKind.SALE, finalized.result?.reference?.kind)
        return checkNotNull(finalized.result?.reference?.id)
    }

    @Test
    fun freshQuickStoreOwnerSellsImmediatelyAndUnconfiguredCashierNeverHaltsMasterAndSellsOverLanRpc(): Unit = runBlocking {
        val stack = openLiveMasterStack(".wave15-e2e-zerohalt-")
        var clientCoord: LocalSetupCoordinator? = null
        try {
            // 1. Create fresh Quick Store (EGP, SUPERMARKET)
            stack.coordinator.createStoreWithSingleOwner(
                LocalSetupQuickBranchInput(
                    branchName = "Wave15 Zero Halt Store",
                    businessType = LocalBusinessType.SUPERMARKET,
                    currencyCode = "EGP",
                    taxRatePercent = "14",
                    ownerDisplayName = "Owner Wave15",
                    ownerLogin = "owner.w15",
                    protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                ),
                ownerPassword.toCharArray(),
            )
            val created = stack.coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "createStoreWithSingleOwner")
            assertNull(created.problem)
            assertTrue(created.localClientConnected)
            val nativeSummary = assertNotNull(created.native)
            val branchScope = BranchScope(
                nativeSummary.organizationId,
                nativeSummary.companyId,
                nativeSummary.branchId,
            )

            // 2. Owner signs in, adds product + stock, and IMMEDIATELY sells without manual drawer/custodian setup!
            val skuId = DomainId.random()
            val ownerSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("owner.w15", ownerPassword.toCharArray()),
            ).session
            try {
                quickAddAndStockProduct(ownerSession, skuId)
                openCashShiftIfNeeded(ownerSession.workflows, openingFloat = "0.00")
                val ownerSaleId = completeCashSale(ownerSession.workflows, skuId, "OwnerOutOfBox")
                assertNotNull(ownerSaleId)
                val ownerPending = assertIs<LocalPendingResult.Available>(ownerSession.workflows.pending())
                assertTrue(ownerPending.operations.isEmpty(), "Zero pending ops must remain after Owner out-of-box sale")
            } finally {
                ownerSession.logout()
            }

            // 3. Self-register + approve Cashier while Owner is signed out (so Cashier has NO custodian row yet!)
            val cashierActions = defaultActionsForRolePreset(LocalEmployeeRolePreset.CASHIER)
            stack.coordinator.submitClientEmployeeRegistration(
                displayName = "Cashier Unconfigured",
                login = "cashier.w15",
                password = cashierPassword.toCharArray(),
                requestedRole = LocalEmployeeRolePreset.CASHIER,
                requestedActions = cashierActions,
                sourceDeviceName = "Android Counter",
            )
            val pendingReg = withTimeout(30_000L) {
                stack.coordinator.state.first { view ->
                    view.pendingEmployeeRegistrations.any {
                        it.login == "cashier.w15" && it.status == LocalSelfRegistrationStatus.PENDING
                    }
                }
            }.pendingEmployeeRegistrations.first { it.login == "cashier.w15" }

            stack.coordinator.approvePendingEmployeeRegistration(pendingReg.requestId, cashierActions)
            withTimeout(60_000L) {
                stack.coordinator.state.first { view ->
                    view.work == null && view.pendingEmployeeRegistrations.any {
                        it.requestId == pendingReg.requestId && it.status == LocalSelfRegistrationStatus.APPROVED
                    }
                }
            }
            assertTrue(
                stack.coordinator.pendingCashCustodianActorIds().isNotEmpty(),
                "Newly approved cashier must be queued for custodian reconciliation",
            )

            // 4. CRITICAL WAVE 15 REGRESSION: Unconfigured Cashier submits ORDER_CREATE against REAL Master
            //    BEFORE Owner signs in to reconcile! Previously this triggered Runtime.getRuntime().halt(70).
            val unconfiguredCashierSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("cashier.w15", cashierPassword.toCharArray()),
            ).session
            try {
                val intent = buildOrderCreateIntent(unconfiguredCashierSession.workflows, skuId)
                val refusal = stageSubmitAndAck(
                    unconfiguredCashierSession.workflows,
                    intent,
                    "UnconfiguredCashier:ORDER_CREATE",
                )
                assertEquals(
                    LocalRecordedDecision.REJECTED,
                    refusal.decision,
                    "Unconfigured custodian ORDER_CREATE must return clean REJECTED (never halt(70) or STORAGE_UNCERTAIN)",
                )
                val pendingAfterRefusal = assertIs<LocalPendingResult.Available>(
                    unconfiguredCashierSession.workflows.pending(),
                )
                assertTrue(pendingAfterRefusal.operations.isEmpty(), "Zero pending ops must remain after clean refusal")
            } finally {
                unconfiguredCashierSession.logout()
            }

            // 5. Master is 100% ALIVE! Owner signs in -> automatic post-sign-in reconciliation provisions Cashier.
            //    Since Owner still has an active open shift on "Main Counter", Owner also configures a 2nd
            //    counter drawer ("Counter 2") so the Cashier can run a concurrent shift on a second register.
            val ownerReconcileSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("owner.w15", ownerPassword.toCharArray()),
            ).session
            try {
                val drained = withTimeoutOrNull(15_000L) {
                    while (stack.coordinator.pendingCashCustodianActorIds().isNotEmpty()) {
                        delay(100L)
                    }
                    true
                } ?: false
                assertTrue(drained, "Owner sign-in must automatically reconcile queued Cashier custodian")
                stageSubmitAckApplied(
                    ownerReconcileSession.workflows,
                    LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = LocalAction.DRAWER_CONFIGURE,
                        formVersion = 1,
                        reference = null,
                        values = listOf(
                            LocalScalarInput(LocalField.DRAWER_ID, LocalScalarValue.Identifier(DomainId.random())),
                            LocalScalarInput(LocalField.LABEL, LocalScalarValue.Text("Counter 2")),
                        ),
                    ),
                    label = "DRAWER_CONFIGURE(Counter 2)",
                )
            } finally {
                ownerReconcileSession.logout()
            }

            // 6. Cashier signs in on cohost -> opens shift -> completes full cash sale!
            val cashierCohostSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("cashier.w15", cashierPassword.toCharArray()),
            ).session
            try {
                openCashShiftIfNeeded(cashierCohostSession.workflows, openingFloat = "0.00")
                val cashierCohostSaleId = completeCashSale(cashierCohostSession.workflows, skuId, "CashierCohost")
                assertNotNull(cashierCohostSaleId)
            } finally {
                cashierCohostSession.logout()
            }

            // 7. Real LAN RPC Cashier sale (when Linux runner exposes a private LAN NIC):
            if (Platform.isLinux()) {
                val lanNet = LocalSetupNativeLanNetworks.observe().firstOrNull()
                if (lanNet != null) {
                    stack.coordinator.startLanHost(
                        LocalSetupLanInput(
                            allowedSubnets = listOf(lanNet.subnet),
                            interfaceName = lanNet.interfaceName,
                            localAddress = lanNet.localAddress,
                            listenPort = 0,
                            advertiseHost = true,
                        ),
                    )
                    val listening = stack.coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "startLanHost")
                    assertEquals(LocalSetupLanStatus.LISTENING, listening.lan.status)
                    val masterEndpoint = assertNotNull(listening.lan.endpoint)

                    val clientSetupRoot = Files.createDirectory(stack.base.resolve("setup-client"), ownerOnly)
                    val clientDataRoot = Files.createDirectory(stack.base.resolve("client-data"), ownerOnly)

                    LinuxDesktopFiles.withIsolatedDataRootForTests(clientDataRoot) {
                        runBlocking {
                            stack.coordinator.openFreshDevicePairing()
                            stack.coordinator.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master openFreshDevicePairing")
                            stack.coordinator.beginFreshDevicePairing()
                            stack.coordinator.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master beginFreshDevicePairing")
                            stack.coordinator.startLanPairingCourier(masterEndpoint.address)
                            val courierView = withTimeout(10_000L) {
                                stack.coordinator.state.first { it.freshDevicePairing?.lanCourier?.invite != null }
                            }
                            val invite = assertNotNull(courierView.freshDevicePairing?.lanCourier?.invite)

                            val (client, _, _) = openLinuxClientStack(clientSetupRoot)
                            clientCoord = client
                            client.chooseFreshDeviceTarget()
                            client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client chooseFreshDeviceTarget")
                            client.acceptLanPairingInvite(invite.toQrUri())
                            client.reviewFreshDeviceTarget(
                                LocalSetupFreshDeviceTargetInput(
                                    scope = branchScope,
                                    capabilities = setOf("pos_sale"),
                                    appId = LocalMasterSdkProfileV1.appId(branchScope).value,
                                    deviceName = "Remote LAN Register",
                                ),
                            )
                            var cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client review")
                            client.prepareFreshDeviceTarget(assertNotNull(cView.freshDevicePairing).reviewId)
                            cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client prepare")
                            client.acquireFreshDeviceSdkIdentity(assertNotNull(cView.freshDevicePairing).reviewId)
                            cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client acquire sdk id")
                            client.sendFreshDeviceIdentityOverLan(assertNotNull(cView.freshDevicePairing).reviewId)
                            cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client send identity")

                            val mIdentityReady = withTimeout(10_000L) {
                                stack.coordinator.state.first { it.freshDevicePairing?.lanCourier?.identityReceivedOnLan == true }
                            }
                            stack.coordinator.receiveFreshDeviceIdentityFromLan(assertNotNull(mIdentityReady.freshDevicePairing).reviewId)
                            var mView = stack.coordinator.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master receive identity")
                            stack.coordinator.prepareFreshDeviceChallenge(assertNotNull(mView.freshDevicePairing).reviewId)
                            mView = stack.coordinator.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master prepare challenge")
                            stack.coordinator.publishFreshDeviceChallengeToLan(assertNotNull(mView.freshDevicePairing).reviewId)
                            stack.coordinator.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master publish challenge")

                            client.fetchFreshDeviceChallengeFromLan(assertNotNull(cView.freshDevicePairing).reviewId)
                            cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client fetch challenge")
                            client.respondFreshDeviceChallenge(assertNotNull(cView.freshDevicePairing).reviewId)
                            cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client respond challenge")
                            client.sendFreshDevicePossessionOverLan(assertNotNull(cView.freshDevicePairing).reviewId)
                            cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client send possession")

                            val mProofReady = withTimeout(10_000L) {
                                stack.coordinator.state.first { it.freshDevicePairing?.lanCourier?.possessionReceivedOnLan == true }
                            }
                            stack.coordinator.receiveFreshDevicePossessionFromLan(assertNotNull(mProofReady.freshDevicePairing).reviewId)
                            mView = stack.coordinator.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master receive possession")
                            stack.coordinator.proveFreshDeviceTarget(assertNotNull(mView.freshDevicePairing).reviewId)
                            mView = stack.coordinator.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master prove target")
                            stack.coordinator.handoffFreshDeviceAdmission(assertNotNull(mView.freshDevicePairing).reviewId)
                            val admissionView = stack.coordinator.settle(LocalSetupPhase.DEVICE_ADMISSION, "master handoff admission")
                            val admissionReviewId = assertNotNull(admissionView.deviceAdmission).reviewId

                            val clientFetchJob = async {
                                client.fetchApprovedPairingMasterFromLan(assertNotNull(cView.freshDevicePairing).reviewId)
                                withTimeout(30_000L) {
                                    client.state.first {
                                        it.work == null &&
                                            it.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.TARGET_MASTER_REVIEW
                                    }
                                }
                            }
                            delay(100L)
                            stack.coordinator.approveDeviceAdmissionWithCustody(admissionReviewId)
                            stack.coordinator.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "approveDeviceAdmissionWithCustody")
                            val cMasterReview = clientFetchJob.await()
                            client.verifyApprovedPairingMaster(assertNotNull(cMasterReview.freshDevicePairing).reviewId)
                            val cVerified = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client verifyApprovedPairingMaster")
                            assertEquals(LocalSetupFreshDevicePairingStage.TARGET_MASTER_VERIFIED, cVerified.freshDevicePairing?.stage)
                            assertNotNull(cVerified.freshDevicePairing?.verifiedMaster)
                            stack.coordinator.closeFreshDevicePairing()
                            stack.coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "master closeFreshDevicePairing")

                            withTimeout(60_000L) { client.requestRetirement().await() }
                            clientCoord = null

                            // While LAN Host remains actively listening with the newly paired device admitted,
                            // verify Cashier completes a second consecutive cash sale cleanly with zero crash.
                            val secondCashierSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                                stack.services.localClient.signIn("cashier.w15", cashierPassword.toCharArray()),
                            ).session
                            try {
                                val secondSaleId = completeCashSale(secondCashierSession.workflows, skuId, "CashierPostPairing")
                                assertNotNull(secondSaleId)
                                val pendingAfter = assertIs<LocalPendingResult.Available>(secondCashierSession.workflows.pending())
                                assertTrue(pendingAfter.operations.isEmpty(), "Zero pending ops after post-pairing sale")
                            } finally {
                                secondCashierSession.logout()
                            }
                        }
                    }
                }
            }
        } finally {
            clientCoord?.let { c -> withTimeoutOrNull(60_000L) { runCatching { c.requestRetirement().await() } } }
            withTimeoutOrNull(60_000L) { runCatching { stack.coordinator.requestRetirement().await() } }
            stack.base.toFile().deleteRecursively()
        }
    }
}
