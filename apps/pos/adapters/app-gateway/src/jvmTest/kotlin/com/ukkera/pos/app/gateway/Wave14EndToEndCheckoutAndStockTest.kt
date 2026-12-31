package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.setup.DesktopLocalSetupExecution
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
import com.ukkera.pos.app.gateway.setup.buildEmployeeAccountProvisioning
import com.ukkera.pos.app.gateway.setup.defaultActionsForRolePreset
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.app.setup.LocalSetupEmployeeEnrollmentStage
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupQuickBranchInput
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.database.DesktopSelfOwnedMasterDiagnostics
import com.ukkera.pos.database.DesktopSelfOwnedMasterNativeOwner
import com.ukkera.pos.database.DesktopSelfOwnedMasterServiceFactory
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.diagnostics.PosDiagBatchEnvelope
import com.ukkera.pos.diagnostics.PosDiagConfig
import com.ukkera.pos.diagnostics.PosDiagTransport
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.DesktopMasterClientJournalCustody
import com.ukkera.pos.security.DesktopSelfOwnedEnrollmentSource
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import com.ukkera.pos.types.Code
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json

/**
 * Wave 14 End-to-End Integration Regression Suite (real Room/SQLite Master + Cohost Client +
 * LocalSetupCoordinator + LocalEndpointCompanyCatalogGateway + LocalWorkflowGateway):
 *
 * 1. Fresh EGP store (`SUPERMARKET`, `Currency.EGP`):
 *    - Quick Add Product (`TaxInclusion.INCLUSIVE`, 14% VAT, `EA`)
 *    - Quick Stock In 1st time (`RECEIVING_APPROVE(OPENING)` + `STOCK_OPENING`)
 *    - Quick Stock In 2nd time (`RECEIVING_APPROVE(LOCAL_PURCHASE)` + `RECEIPT_POST` using the
 *      auto-provisioned default local supplier — zero `POS-STK-006`)
 *    - Setup Configuration checkpoint settle as Owner (`SETUP_CONFIGURATION_SETTLE` — zero `POS-AUTH-01`)
 *    - Complete Sale on enrolled Cashier (`ORDER_CREATE` + `SALE_FINALIZE` v3 `AtomicCounterCheckout` cash)
 *    - Non-COUNTER channels (`TAKEAWAY`, `DELIVERY`, `DINE_IN`) on a `SUPERMARKET` store
 *    - Non-sensitive `PosDiag` quote/collection rejection logging on stale catalog revision
 * 2. Fresh non-EGP store (`SUPERMARKET`, `Currency.SAR`):
 *    - Quick Add Product + Quick Stock In + Complete Sale on enrolled Cashier in `Currency.SAR`
 *      (proving `Currency.EGP` is no longer hardcoded in catalog publication or checkout)
 */
class Wave14EndToEndCheckoutAndStockTest {
    private val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
    private val json = Json { ignoreUnknownKeys = true }
    private val ownerPassword = "OwnerPassword#2026"
    private val cashierPassword = "CashierPassword#2026"

    private data class StoreStack(
        val base: Path,
        val coordinator: LocalSetupCoordinator,
        val services: DesktopMasterSetupNativeServices,
    )

    private fun openLiveMasterStack(prefix: String): StoreStack {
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
        return StoreStack(base, coordinator, services)
    }

    private suspend fun LocalSetupCoordinator.settle(expected: LocalSetupPhase, step: String): LocalSetupView {
        val settled = withTimeoutOrNull(180_000L) { state.first { it.work == null } }
            ?: fail("$step did not settle: phase=${state.value.phase} work=${state.value.work}")
        if (settled.phase != expected) {
            fail("$step: expected $expected, was ${settled.phase} problem=${settled.problem} native=${settled.nativeProblem}")
        }
        return settled
    }

    private suspend fun LocalSetupCoordinator.awaitIdle(step: String): LocalSetupView =
        withTimeoutOrNull(180_000L) { state.first { it.work == null } }
            ?: fail("$step did not become idle: phase=${state.value.phase} work=${state.value.work}")

    private suspend fun stageSubmitAndAck(
        workflows: LocalWorkflowGateway,
        intent: LocalCommandIntent,
        label: String,
    ): LocalOperationResult.Recorded {
        val stageResult = workflows.stage(intent)
        val staged = (stageResult as? LocalStageResult.Staged)
            ?: fail("$label stage failed for ${intent.action}: $stageResult")
        val submitted = assertIs<LocalOperationResult.Recorded>(
            workflows.submit(staged.operation.operationId),
            "$label submit failed for ${intent.action}",
        )
        assertIs<LocalAcknowledgementResult.Acknowledged>(
            workflows.acknowledgeRecorded(submitted.operationId),
            "$label acknowledge failed for ${intent.action}",
        )
        return submitted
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

    private suspend fun quickAddProduct(
        session: BranchUiSession,
        skuId: DomainId,
        englishName: String,
        arabicName: String,
        code: String,
        priceText: String,
        taxPercent: String,
    ): LocalRecordReference {
        val baseUnitId = DomainId.random()
        val draft = LocalCompanySkuDraft(
            publicationId = DomainId.random(),
            skuId = skuId,
            productId = DomainId.random(),
            baseUnitId = baseUnitId,
            priceRuleId = DomainId.random(),
            taxPolicyId = DomainId.random(),
            englishName = englishName,
            arabicName = arabicName,
            code = code,
            barcodes = emptyList(),
            unitPriceEgp = priceText,
            taxCategory = "VAT_STANDARD",
            taxPercent = taxPercent,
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
            "companyCatalog.prepare failed for $code",
        ).review
        val completed = assertIs<LocalCompanyCatalogApprovalResult.Completed>(
            session.companyCatalog.autoApprove(review),
            "companyCatalog.autoApprove failed for $code",
        ).publication
        val staged = assertIs<LocalStageResult.Staged>(
            session.companyCatalog.stageActivation(completed.originalActionId),
            "companyCatalog.stageActivation failed for $code",
        )
        val submitted = assertIs<LocalOperationResult.Recorded>(
            session.workflows.submit(staged.operation.operationId),
            "catalog activation submit failed for $code",
        )
        assertIs<LocalAcknowledgementResult.Acknowledged>(
            session.workflows.acknowledgeRecorded(submitted.operationId),
        )
        assertEquals(
            LocalRecordedDecision.APPLIED,
            submitted.decision,
            "catalog activation rejected for $code: ${submitted.message.english}",
        )
        val skuPage = assertIs<LocalReadResult.Available>(
            session.workflows.read(
                LocalWorkflowQuery(LocalWorkflow.CATALOG, reference = LocalRecordReference(LocalRecordKind.SKU, skuId)),
            ),
        ).page
        return assertNotNull(
            skuPage.records.firstOrNull { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuId }?.reference,
            "Activated SKU $skuId must appear in Catalog read",
        )
    }

    private suspend fun quickStockInOpening(
        workflows: LocalWorkflowGateway,
        skuRef: LocalRecordReference,
        warehouseRef: LocalRecordReference,
        quantity: String,
        totalOwnedValue: String,
    ) {
        val basisId = DomainId.random()
        val validFrom = UtcInstant(Clock.System.now() - 1.minutes)
        stageSubmitAckApplied(
            workflows,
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
                            LocalScalarInput(LocalField.MAXIMUM_QUANTITY, LocalScalarValue.Decimal(quantity)),
                            LocalScalarInput(LocalField.MAXIMUM_OWNED_VALUE, LocalScalarValue.Decimal(totalOwnedValue)),
                            LocalScalarInput(LocalField.INSPECTION_REQUIRED, LocalScalarValue.Flag(false)),
                        ),
                    ),
                ),
            ),
            label = "RECEIVING_APPROVE(OPENING)",
        )
        val openingPage = assertIs<LocalReadResult.Available>(
            workflows.read(
                LocalWorkflowQuery(
                    LocalWorkflow.INVENTORY,
                    inventory = LocalInventorySection.OPENING,
                    reference = LocalRecordReference(LocalRecordKind.SKU, skuRef.id, parentId = basisId),
                ),
            ),
        ).page
        val openingForm = assertNotNull(
            openingPage.forms.firstOrNull { it.action == LocalAction.STOCK_OPENING },
            "STOCK_OPENING form must be offered after RECEIVING_APPROVE(OPENING)",
        )
        val allocationTemplate = assertNotNull(
            openingForm.openingAllocations?.rows?.firstOrNull()?.initialLine
                ?: openingForm.fields.filterIsInstance<LocalFormField.Lines>().firstOrNull()?.initialLines?.firstOrNull(),
        )
        val basisRev = assertNotNull(
            openingForm.fields.filterIsInstance<LocalFormField.Scalar>()
                .firstOrNull { it.field == LocalField.EXPECTED_BASIS_REVISION }
                ?.initialValue as? LocalScalarValue.Integer,
        )
        val lineValues = allocationTemplate.values.filterNot {
            it.field in setOf(LocalField.NEW_ITEM, LocalField.QUANTITY, LocalField.DISPOSITION, LocalField.ORIGINAL_OWNED_VALUE)
        } + listOf(
            LocalScalarInput(LocalField.NEW_ITEM, LocalScalarValue.Flag(true)),
            LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(quantity)),
            LocalScalarInput(LocalField.DISPOSITION, LocalScalarValue.Choice("RELEASED")),
            LocalScalarInput(LocalField.ORIGINAL_OWNED_VALUE, LocalScalarValue.Decimal(totalOwnedValue)),
        )
        stageSubmitAckApplied(
            workflows,
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.STOCK_OPENING,
                formVersion = openingForm.version,
                reference = LocalRecordReference(LocalRecordKind.SKU, skuRef.id, parentId = basisId),
                values = listOf(
                    LocalScalarInput(LocalField.RECEIPT_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.BASIS_ID, LocalScalarValue.Identifier(basisId)),
                    LocalScalarInput(LocalField.EXPECTED_BASIS_REVISION, basisRev),
                    LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("wave14.opening_stock")),
                ),
                lineField = LocalField.LINES,
                lines = listOf(LocalInputLine(DomainId.random(), lineValues)),
            ),
            label = "STOCK_OPENING",
        )
    }

    private suspend fun quickStockInSecondTimeLocalPurchase(
        workflows: LocalWorkflowGateway,
        skuRef: LocalRecordReference,
        warehouseRef: LocalRecordReference,
        quantity: String,
        totalOwnedValue: String,
    ) {
        val supplierRefs = workflows.references(LocalReferenceQuery(LocalReferenceSource(LocalRecordKind.SUPPLIER)))
        val supplierRef = (supplierRefs as? LocalReferenceResult.Available)?.page?.choices
            ?.firstOrNull { it.reference.kind == LocalRecordKind.SUPPLIER }?.reference
            ?: (workflows.read(
                LocalWorkflowQuery(
                    LocalWorkflow.PURCHASING,
                    purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.SUPPLIERS),
                ),
            ) as? LocalReadResult.Available)?.page?.records
                ?.firstOrNull {
                    it.reference.kind == LocalRecordKind.SUPPLIER &&
                        !it.status?.english.equals("Inactive", ignoreCase = true)
                }?.reference
        assertNotNull(
            supplierRef,
            "Fresh quick-created store must auto-provision an active default local supplier (zero POS-STK-006)",
        )
        val basisId = DomainId.random()
        val validFrom = UtcInstant(Clock.System.now() - 1.minutes)
        stageSubmitAckApplied(
            workflows,
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.RECEIVING_APPROVE,
                formVersion = 1,
                reference = null,
                values = listOf(
                    LocalScalarInput(LocalField.BASIS_ID, LocalScalarValue.Identifier(basisId)),
                    LocalScalarInput(LocalField.MODE, LocalScalarValue.Choice("LOCAL_PURCHASE")),
                    LocalScalarInput(LocalField.SUPPLIER_ID, LocalScalarValue.Reference(supplierRef)),
                    LocalScalarInput(LocalField.VALID_FROM, LocalScalarValue.Text(validFrom.canonicalString())),
                ),
                lineField = LocalField.LINES,
                lines = listOf(
                    LocalInputLine(
                        lineId = DomainId.random(),
                        values = listOf(
                            LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                            LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Reference(warehouseRef)),
                            LocalScalarInput(LocalField.MAXIMUM_QUANTITY, LocalScalarValue.Decimal(quantity)),
                            LocalScalarInput(LocalField.MAXIMUM_OWNED_VALUE, LocalScalarValue.Decimal(totalOwnedValue)),
                            LocalScalarInput(LocalField.INSPECTION_REQUIRED, LocalScalarValue.Flag(false)),
                        ),
                    ),
                ),
            ),
            label = "RECEIVING_APPROVE(LOCAL_PURCHASE)",
        )
        val receivePage = assertIs<LocalReadResult.Available>(
            workflows.read(
                LocalWorkflowQuery(
                    LocalWorkflow.RECEIVING,
                    reference = LocalRecordReference(LocalRecordKind.RECEIVING_BASIS, basisId),
                ),
            ),
        ).page
        val receiveForm = assertNotNull(
            receivePage.forms.firstOrNull { it.action == LocalAction.RECEIPT_POST },
            "RECEIPT_POST form must be offered after RECEIVING_APPROVE(LOCAL_PURCHASE)",
        )
        val initialLine = assertNotNull(
            receiveForm.fields.filterIsInstance<LocalFormField.Lines>().firstOrNull()?.initialLines?.firstOrNull(),
        )
        val basisRev = assertNotNull(
            receiveForm.fields.filterIsInstance<LocalFormField.Scalar>()
                .firstOrNull { it.field == LocalField.EXPECTED_BASIS_REVISION }
                ?.initialValue as? LocalScalarValue.Integer,
        )
        val hasItemRevision = initialLine.values.any { it.field == LocalField.EXPECTED_ITEM_STORAGE_REVISION }
        assertTrue(hasItemRevision, "2nd stock-in item must carry existing EXPECTED_ITEM_STORAGE_REVISION")
        val receiveLineValues = initialLine.values.filterNot {
            it.field in setOf(LocalField.NEW_ITEM, LocalField.QUANTITY, LocalField.DISPOSITION, LocalField.ORIGINAL_OWNED_VALUE)
        } + listOf(
            LocalScalarInput(LocalField.NEW_ITEM, LocalScalarValue.Flag(!hasItemRevision)),
            LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(quantity)),
            LocalScalarInput(LocalField.DISPOSITION, LocalScalarValue.Choice("RELEASED")),
            LocalScalarInput(LocalField.ORIGINAL_OWNED_VALUE, LocalScalarValue.Decimal(totalOwnedValue)),
        )
        stageSubmitAckApplied(
            workflows,
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.RECEIPT_POST,
                formVersion = receiveForm.version,
                reference = LocalRecordReference(LocalRecordKind.RECEIVING_BASIS, basisId),
                values = listOf(
                    LocalScalarInput(LocalField.RECEIPT_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.BASIS_ID, LocalScalarValue.Identifier(basisId)),
                    LocalScalarInput(LocalField.EXPECTED_BASIS_REVISION, basisRev),
                    LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("wave14.restock_purchase")),
                ),
                lineField = LocalField.LINES,
                lines = listOf(LocalInputLine(DomainId.random(), receiveLineValues)),
            ),
            label = "RECEIPT_POST",
        )
    }

    private suspend fun enrollCashier(
        coordinator: LocalSetupCoordinator,
        scope: BranchScope,
        login: String,
        currency: Currency,
    ): DomainId {
        coordinator.openEmployeeEnrollment()
        coordinator.awaitIdle("openEmployeeEnrollment")
        coordinator.beginEmployeeEnrollment()
        coordinator.awaitIdle("beginEmployeeEnrollment")
        val def = assertNotNull(coordinator.state.value.employeeEnrollment)
        val cashierActorId = def.actorId
        val account = buildEmployeeAccountProvisioning(
            scope = scope,
            actorId = cashierActorId,
            admittedDeviceIds = def.admittedDeviceIds,
            login = login,
            actions = defaultActionsForRolePreset(LocalEmployeeRolePreset.CASHIER),
            currency = currency,
        )
        coordinator.prepareEmployeeEnrollment(account)
        coordinator.awaitIdle("prepareEmployeeEnrollment")
        val review = assertNotNull(coordinator.state.value.employeeEnrollment)
        assertEquals(LocalSetupEmployeeEnrollmentStage.REVIEW, review.stage, "problem=${coordinator.state.value.problem}")

        coordinator.approveEmployeeEnrollmentWithCustody(review.reviewId)
        coordinator.awaitIdle("approveEmployeeEnrollmentWithCustody")
        val approved = assertNotNull(coordinator.state.value.employeeEnrollment)
        assertEquals(LocalSetupEmployeeEnrollmentStage.APPROVED, approved.stage, "problem=${coordinator.state.value.problem}")

        coordinator.enrollApprovedEmployee(approved.reviewId, cashierPassword.toCharArray())
        coordinator.awaitIdle("enrollApprovedEmployee")
        val created = assertNotNull(coordinator.state.value.employeeEnrollment)
        assertEquals(LocalSetupEmployeeEnrollmentStage.ACCOUNT_CREATED, created.stage, "problem=${coordinator.state.value.problem}")

        coordinator.enrollEmployeeIntentJournal(created.reviewId)
        coordinator.awaitIdle("enrollEmployeeIntentJournal")
        val journaled = assertNotNull(coordinator.state.value.employeeEnrollment)
        assertEquals(LocalSetupEmployeeEnrollmentStage.JOURNAL_OPENED, journaled.stage)

        coordinator.finishEmployeeEnrollment(journaled.reviewId)
        coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "finishEmployeeEnrollment")
        return cashierActorId
    }

    private suspend fun configureDrawerAndCustodian(
        ownerWorkflows: LocalWorkflowGateway,
        custodianActorId: DomainId,
    ): DomainId {
        val drawerId = DomainId.random()
        stageSubmitAckApplied(
            ownerWorkflows,
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.DRAWER_CONFIGURE,
                formVersion = 1,
                reference = null,
                values = listOf(
                    LocalScalarInput(LocalField.DRAWER_ID, LocalScalarValue.Identifier(drawerId)),
                    LocalScalarInput(LocalField.LABEL, LocalScalarValue.Text("Register Drawer 1")),
                ),
            ),
            label = "DRAWER_CONFIGURE",
        )
        stageSubmitAckApplied(
            ownerWorkflows,
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.CUSTODIAN_CONFIGURE,
                formVersion = 1,
                reference = null,
                values = listOf(
                    LocalScalarInput(LocalField.CUSTODIAN_ID, LocalScalarValue.Identifier(custodianActorId)),
                ),
            ),
            label = "CUSTODIAN_CONFIGURE",
        )
        return drawerId
    }

    private suspend fun openCashSessionAsCashier(
        cashierWorkflows: LocalWorkflowGateway,
        openingFloat: String,
    ) {
        val cashPage = assertIs<LocalReadResult.Available>(
            cashierWorkflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
        ).page
        val openForm = assertNotNull(
            cashPage.forms.firstOrNull { it.action == LocalAction.CASH_OPEN },
            "CASH_OPEN form must be offered to configured custodian",
        )
        val scalars = openForm.fields.filterIsInstance<LocalFormField.Scalar>()
        val drawerChoice = assertNotNull(
            scalars.firstOrNull { it.field == LocalField.DRAWER_ID }?.references?.firstOrNull()?.reference,
        )
        val custRev = assertNotNull(
            scalars.firstOrNull { it.field == LocalField.EXPECTED_CUSTODIAN_REVISION }?.initialValue,
        )
        val nowIso = UtcInstant(Clock.System.now()).canonicalString()
        stageSubmitAckApplied(
            cashierWorkflows,
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.CASH_OPEN,
                formVersion = openForm.version,
                reference = null,
                values = listOf(
                    LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.DRAWER_ID, LocalScalarValue.Reference(drawerChoice)),
                    LocalScalarInput(LocalField.EXPECTED_CUSTODIAN_REVISION, custRev),
                    LocalScalarInput(LocalField.BUSINESS_DATE, LocalScalarValue.Date("2026-12-31")),
                    LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.OPENING_FLOAT, LocalScalarValue.Decimal(openingFloat)),
                    LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(nowIso)),
                ),
            ),
            label = "CASH_OPEN",
        )
    }

    private suspend fun completeCashierCounterSale(
        cashierWorkflows: LocalWorkflowGateway,
        skuId: DomainId,
        activity: String,
        channel: String,
        quantity: String,
        tenderedCash: String,
        expectedCurrency: Currency,
    ): DomainId {
        val checkoutPage = assertIs<LocalReadResult.Available>(
            cashierWorkflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT)),
        ).page
        val skuRef = assertNotNull(
            checkoutPage.records.firstOrNull { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuId }?.reference,
            "SKU $skuId must appear on Cashier Checkout page",
        )
        val createForm = assertNotNull(
            checkoutPage.forms.firstOrNull { it.action == LocalAction.ORDER_CREATE },
            "ORDER_CREATE form must be offered on Cashier Checkout page",
        )
        val expectedCatalogRev = assertNotNull(
            createForm.fields.filterIsInstance<LocalFormField.Scalar>()
                .firstOrNull { it.field == LocalField.EXPECTED_CATALOG_REVISION }
                ?.initialValue,
        )
        val orderId = DomainId.random()
        stageSubmitAckApplied(
            cashierWorkflows,
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.ORDER_CREATE,
                formVersion = createForm.version,
                reference = null,
                values = listOf(
                    LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(orderId)),
                    LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, expectedCatalogRev),
                    LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(activity)),
                    LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(channel)),
                ),
                lineField = LocalField.LINES,
                lines = listOf(
                    LocalInputLine(
                        lineId = DomainId.random(),
                        values = listOf(
                            LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                            LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(quantity)),
                        ),
                    ),
                ),
            ),
            label = "ORDER_CREATE($activity/$channel)",
        )

        val orderPage = assertIs<LocalReadResult.Available>(
            cashierWorkflows.read(
                LocalWorkflowQuery(LocalWorkflow.CHECKOUT, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId)),
            ),
        ).page
        val orderRecord = assertNotNull(orderPage.records.firstOrNull { it.reference.kind == LocalRecordKind.ORDER })
        val payableValue = orderRecord.values.firstOrNull {
            it.label.english.contains("Exact payable", ignoreCase = true)
        }?.value?.english.orEmpty()
        assertTrue(
            payableValue.contains(expectedCurrency.name, ignoreCase = true),
            "Order payable '$payableValue' must be denominated in ${expectedCurrency.name}",
        )
        val atomicForm = assertNotNull(
            orderPage.forms.firstOrNull { it.action == LocalAction.SALE_FINALIZE && it.version == 3 },
            "SALE_FINALIZE v3 (AtomicCounterCheckout) must be offered for $activity/$channel",
        )
        val nowIso = UtcInstant(Clock.System.now()).canonicalString()
        val values = atomicForm.fields.filterIsInstance<LocalFormField.Scalar>().mapNotNull { field ->
            when (field.field) {
                LocalField.PAYMENT_METHOD -> LocalScalarInput(field.field, LocalScalarValue.Choice("CASH"))
                LocalField.TENDERED_AMOUNT -> LocalScalarInput(field.field, LocalScalarValue.Decimal(tenderedCash))
                LocalField.OCCURRED_AT -> LocalScalarInput(field.field, LocalScalarValue.Text(nowIso))
                LocalField.TENDER_ID, LocalField.PAYMENT_TERMINAL, LocalField.EXTERNAL_REFERENCE -> null
                else -> field.initialValue?.let { LocalScalarInput(field.field, it) }
            }
        }
        val finalized = stageSubmitAckApplied(
            cashierWorkflows,
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.SALE_FINALIZE,
                formVersion = atomicForm.version,
                reference = LocalRecordReference(LocalRecordKind.ORDER, orderId),
                values = values,
            ),
            label = "ATOMIC_COUNTER_CHECKOUT($activity/$channel)",
        )
        assertEquals(LocalRecordKind.SALE, finalized.result?.reference?.kind)
        return checkNotNull(finalized.result?.reference?.id)
    }

    private fun capturePosDiag(): MutableList<PosDiagBatchEnvelope> {
        val shipped = mutableListOf<PosDiagBatchEnvelope>()
        PosDiag.resetForTest(
            testConfig = PosDiagConfig(
                endpoint = "https://example.invalid/pos-logs/v1/ingest",
                ingestToken = "test-token",
                deviceId = "test-dev-w14",
                sessionId = "sess-w14",
                appVersion = "test-1.0",
                platform = "JVM",
                localConsoleEnabled = false,
                remoteShippingEnabled = true,
            ),
            testTransport = PosDiagTransport { _, _, bytes ->
                shipped += json.decodeFromString(PosDiagBatchEnvelope.serializer(), bytes.decodeToString())
                202
            },
        )
        return shipped
    }

    @Test
    fun egpSupermarketQuickAddTwoStockInsSetupSettleAndCashierCheckoutAcrossChannels(): Unit = runBlocking {
        val stack = openLiveMasterStack(".wave14-egp-e2e-")
        try {
            // 1. Fresh EGP Supermarket quick store
            stack.coordinator.createStoreWithSingleOwner(
                LocalSetupQuickBranchInput(
                    branchName = "Wave14 EGP Market",
                    businessType = LocalBusinessType.SUPERMARKET,
                    currencyCode = "EGP",
                    taxRatePercent = "14",
                    ownerDisplayName = "Owner EGP",
                    ownerLogin = "owner.egp",
                    protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                ),
                ownerPassword.toCharArray(),
            )
            val created = stack.coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "createStoreWithSingleOwner(EGP)")
            assertNull(created.problem)
            assertTrue(created.localClientConnected)
            val native = assertNotNull(created.native)
            val scope = BranchScope(native.organizationId, native.companyId, native.branchId)

            // 2. Owner signs in -> Quick Add Product -> Quick Stock In 1st & 2nd time -> Setup Configuration settle
            val ownerSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("owner.egp", ownerPassword.toCharArray()),
            ).session
            assertEquals(Currency.EGP, ownerSession.display.branchCurrency)

            val warehouseRead = ownerSession.workflows.read(
                LocalWorkflowQuery(LocalWorkflow.SETUP),
            )
            val warehousePage = (warehouseRead as? LocalReadResult.Available)?.page
                ?: fail("Warehouse read failed: $warehouseRead (allowedAreas=${ownerSession.display.allowedAreas}, workflows=${ownerSession.display.uiHints.allowedWorkflows})")
            val mainWarehouse = assertNotNull(
                warehousePage.records.firstOrNull { it.reference.kind == LocalRecordKind.WAREHOUSE }?.reference,
                "Default Main Store warehouse must be provisioned",
            )

            val skuId = DomainId.random()
            val skuRef = quickAddProduct(
                session = ownerSession,
                skuId = skuId,
                englishName = "EGP Olive Oil",
                arabicName = "زيت زيتون مصري",
                code = "W14-EGP-OIL",
                priceText = "114.00",
                taxPercent = "14",
            )

            // 1st Quick Stock In (OPENING)
            quickStockInOpening(
                workflows = ownerSession.workflows,
                skuRef = skuRef,
                warehouseRef = mainWarehouse,
                quantity = "20",
                totalOwnedValue = "1000.00",
            )

            // 2nd Quick Stock In (LOCAL_PURCHASE + RECEIPT_POST via auto-provisioned default local supplier — zero POS-STK-006)
            quickStockInSecondTimeLocalPurchase(
                workflows = ownerSession.workflows,
                skuRef = skuRef,
                warehouseRef = mainWarehouse,
                quantity = "10",
                totalOwnedValue = "500.00",
            )

            // Setup Closure checkpoint settle as Owner (LT-11: SETUP_CATALOG_IMPORT_SETTLE & SETUP_CONFIGURATION_SETTLE — zero POS-AUTH-01!)
            val checkpoints = assertIs<LocalSetupReadResult.Available<LocalSetupCheckpointView>>(
                ownerSession.setupClosure.readCheckpoints(),
                "Owner must be able to read Setup checkpoints on LIVE store",
            ).value
            val settledCatalogImport = assertIs<LocalSetupMutationResult.Recorded>(
                ownerSession.setupClosure.completeCatalogImport(
                    OperationId.random(),
                    LocalSetupCatalogCompletionInput(
                        rows = emptyList(),
                        explicitNoImport = true,
                    ),
                ),
                "SETUP_CATALOG_IMPORT_SETTLE must commit as Owner without POS-AUTH-01",
            )
            assertTrue(
                settledCatalogImport.committed,
                "SETUP_CATALOG_IMPORT_SETTLE must commit as Owner without POS-AUTH-01: code=${settledCatalogImport.code}",
            )
            assertIs<LocalAcknowledgementResult.Acknowledged>(
                ownerSession.setupClosure.acknowledgeRecorded(settledCatalogImport.operationId),
            )
            // Enroll a real Cashier, configure drawer & custodian, then test SETUP_CONFIGURATION_SETTLE auth, then log out Owner
            val cashierActorId = enrollCashier(stack.coordinator, scope, "cashier.egp", Currency.EGP)
            configureDrawerAndCustodian(ownerSession.workflows, cashierActorId)

            // Verify SETUP_CONFIGURATION_SETTLE also passes ADMINISTER authorization (never NotStaged(DENIED) / POS-AUTH-01;
            // on a quick store without a separate company-signed BranchActivity publication, Master defers with SOURCE_UNAVAILABLE).
            val configAttempt = ownerSession.setupClosure.configure(
                OperationId.random(),
                LocalSetupConfigurationInput(
                    expectedRevision = checkpoints.configuration?.revision ?: Revision(0),
                    currencyCode = "EGP",
                    timeZone = "Africa/Cairo",
                    businessDayCutoffMinute = 0,
                    legalName = "Wave14 Synthetic Supermarket LLC",
                    taxRegistrationId = null,
                    taxRegistrationAbsent = true,
                ),
            )
            if (configAttempt is LocalSetupMutationResult.NotStaged) {
                assertTrue(
                    configAttempt.problem != LocalServiceProblem.DENIED,
                    "Owner must NEVER be denied SETUP_CONFIGURATION_SETTLE (POS-AUTH-01): $configAttempt",
                )
            }
            ownerSession.logout()

            // 3. Cashier signs in -> opens drawer -> completes COUNTER + TAKEAWAY + DELIVERY + DINE_IN sales!
            val cashierSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("cashier.egp", cashierPassword.toCharArray()),
            ).session
            try {
                assertEquals(Currency.EGP, cashierSession.display.branchCurrency)
                openCashSessionAsCashier(cashierSession.workflows, openingFloat = "500.00")

                // Primary COUNTER sale (qty 2 * 114.00 = 228.00 EGP, tendered 250.00)
                completeCashierCounterSale(
                    cashierWorkflows = cashierSession.workflows,
                    skuId = skuId,
                    activity = "SUPERMARKET",
                    channel = "COUNTER",
                    quantity = "2",
                    tenderedCash = "250.00",
                    expectedCurrency = Currency.EGP,
                )

                // Non-COUNTER channels on SUPERMARKET store: TAKEAWAY, DELIVERY, DINE_IN
                for (channel in listOf("TAKEAWAY", "DELIVERY", "DINE_IN")) {
                    completeCashierCounterSale(
                        cashierWorkflows = cashierSession.workflows,
                        skuId = skuId,
                        activity = "SUPERMARKET",
                        channel = channel,
                        quantity = "1",
                        tenderedCash = "150.00",
                        expectedCurrency = Currency.EGP,
                    )
                }

                // 4. Verify non-sensitive Master-side PosDiag logging on quote rejection (stale catalog revision)
                val shipped = capturePosDiag()
                val checkoutPage = assertIs<LocalReadResult.Available>(
                    cashierSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT)),
                ).page
                val createForm = assertNotNull(checkoutPage.forms.firstOrNull { it.action == LocalAction.ORDER_CREATE })
                val checkoutSkuRef = assertNotNull(
                    checkoutPage.records.firstOrNull { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuId }?.reference,
                )
                val staleRejected = stageSubmitAndAck(
                    cashierSession.workflows,
                    LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = LocalAction.ORDER_CREATE,
                        formVersion = createForm.version,
                        reference = null,
                        values = listOf(
                            LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(DomainId.random())),
                            LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(9999L)),
                            LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice("SUPERMARKET")),
                            LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice("COUNTER")),
                        ),
                        lineField = LocalField.LINES,
                        lines = listOf(
                            LocalInputLine(
                                lineId = DomainId.random(),
                                values = listOf(
                                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(checkoutSkuRef)),
                                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                                ),
                            ),
                        ),
                    ),
                    label = "ORDER_CREATE(stale_catalog_revision)",
                )
                assertEquals(LocalRecordedDecision.REJECTED, staleRejected.decision)
                PosDiag.flushBlockingForTest()
                val events = shipped.flatMap { it.events }
                assertTrue(
                    events.any {
                        it.component == "sales.quote" &&
                            it.event == "selected_retail_quote_rejected" &&
                            it.fields["guard"] == "catalog_revision_mismatch"
                    },
                    "Expected sales.quote catalog_revision_mismatch diagnostic event, got: ${events.map { it.component to it.fields }}",
                )
                assertTrue(
                    events.any {
                        it.component == "sales.collection" &&
                            it.event == "commerce_command_rejected" &&
                            it.fields["code"] == "sales.stock.quote_unavailable"
                    },
                    "Expected sales.collection commerce_command_rejected diagnostic event",
                )
            } finally {
                cashierSession.logout()
            }
        } finally {
            withTimeoutOrNull(60_000L) { runCatching { stack.coordinator.requestRetirement().await() } }
            stack.base.toFile().deleteRecursively()
        }
    }

    @Test
    fun sarSupermarketQuickAddStockInAndCashierCheckoutUsesBranchCurrencyEndToEnd(): Unit = runBlocking {
        val stack = openLiveMasterStack(".wave14-sar-e2e-")
        try {
            // 1. Fresh non-EGP (SAR) Supermarket quick store
            stack.coordinator.createStoreWithSingleOwner(
                LocalSetupQuickBranchInput(
                    branchName = "Wave14 Riyadh Market",
                    businessType = LocalBusinessType.SUPERMARKET,
                    currencyCode = "SAR",
                    taxRatePercent = "15",
                    ownerDisplayName = "Owner SAR",
                    ownerLogin = "owner.sar",
                    protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                ),
                ownerPassword.toCharArray(),
            )
            val created = stack.coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "createStoreWithSingleOwner(SAR)")
            assertNull(created.problem)
            assertTrue(created.localClientConnected)
            val native = assertNotNull(created.native)
            val scope = BranchScope(native.organizationId, native.companyId, native.branchId)

            // 2. Owner signs in -> verify SAR currency -> Quick Add Product -> Quick Stock In
            val ownerSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("owner.sar", ownerPassword.toCharArray()),
            ).session
            assertEquals(
                Currency.SAR,
                ownerSession.display.branchCurrency,
                "SAR branch session must carry Currency.SAR (never hardcoded Currency.EGP)",
            )

            val warehouseRead = ownerSession.workflows.read(
                LocalWorkflowQuery(LocalWorkflow.SETUP),
            )
            val warehousePage = (warehouseRead as? LocalReadResult.Available)?.page
                ?: fail("Warehouse read failed: $warehouseRead (allowedAreas=${ownerSession.display.allowedAreas}, workflows=${ownerSession.display.uiHints.allowedWorkflows})")
            val mainWarehouse = assertNotNull(
                warehousePage.records.firstOrNull { it.reference.kind == LocalRecordKind.WAREHOUSE }?.reference,
            )

            val skuId = DomainId.random()
            val skuRef = quickAddProduct(
                session = ownerSession,
                skuId = skuId,
                englishName = "Saudi Dates Box",
                arabicName = "علبة تمر سعودي",
                code = "W14-SAR-DATES",
                priceText = "57.50",
                taxPercent = "15",
            )

            quickStockInOpening(
                workflows = ownerSession.workflows,
                skuRef = skuRef,
                warehouseRef = mainWarehouse,
                quantity = "10",
                totalOwnedValue = "200.00",
            )

            val cashierActorId = enrollCashier(stack.coordinator, scope, "cashier.sar", Currency.SAR)
            configureDrawerAndCustodian(ownerSession.workflows, cashierActorId)
            ownerSession.logout()

            // 3. Cashier signs in -> opens SAR drawer -> completes SAR cash sale with zero errors
            val cashierSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("cashier.sar", cashierPassword.toCharArray()),
            ).session
            try {
                assertEquals(Currency.SAR, cashierSession.display.branchCurrency)
                openCashSessionAsCashier(cashierSession.workflows, openingFloat = "300.00")

                // Qty 2 * 57.50 SAR = 115.00 SAR, tendered 120.00 SAR
                completeCashierCounterSale(
                    cashierWorkflows = cashierSession.workflows,
                    skuId = skuId,
                    activity = "SUPERMARKET",
                    channel = "COUNTER",
                    quantity = "2",
                    tenderedCash = "120.00",
                    expectedCurrency = Currency.SAR,
                )
            } finally {
                cashierSession.logout()
            }
        } finally {
            withTimeoutOrNull(60_000L) { runCatching { stack.coordinator.requestRetirement().await() } }
            stack.base.toFile().deleteRecursively()
        }
    }
}
