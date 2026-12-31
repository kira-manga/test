package com.ukkera.pos.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupExistingRoleState
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupScreen
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.app.setup.isSetupResetEnabled
import com.ukkera.pos.app.setup.quickStoreProgressUi
import com.ukkera.pos.app.setup.shouldShowFreshPcRecoveryActions
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CatalogQuickAddBannerStore
import com.ukkera.pos.app.ui.DEFAULT_INLINE_SUPPLIER_AR
import com.ukkera.pos.app.ui.DEFAULT_INLINE_SUPPLIER_EN
import com.ukkera.pos.app.ui.QuickAddPublishedSummary
import com.ukkera.pos.app.ui.QuickOpeningStockOutcome
import com.ukkera.pos.app.ui.QuickStockInOutcome
import com.ukkera.pos.app.ui.QuickStockInPath
import com.ukkera.pos.app.ui.QuickSupplierCreateOutcome
import com.ukkera.pos.app.ui.createLocalSupplierInline
import com.ukkera.pos.app.ui.executeQuickStockIn
import com.ukkera.pos.app.ui.shouldAutoCloseQuickAddAfterSave
import com.ukkera.pos.app.ui.shouldShowAdministrationInitialSkeleton
import com.ukkera.pos.app.ui.shouldShowInitialPageSkeleton
import com.ukkera.pos.app.ui.shouldShowSetupClosureInitialSkeleton
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wave 14 Live Testing Fixes — UI/UX Regression Suite:
 * - LT-01: Fresh-PC Advanced recovery gating & Reset enablement on ORIGINAL_UNRESOLVED
 * - LT-03: Determinate 5-step Quick Store Progress Card visible across all phases
 * - LT-04: Frame-1 skeleton loading across Workflows, Reports, Administration, and SetupClosure
 * - LT-08: Quick Add Product auto-close gating & Catalog confirmation banner store
 * - LT-09: Quick Stock In inline default supplier fallback (no POS-STK-006 dead-end) & 1-click supplier create
 */
@OptIn(ExperimentalTestApi::class)
class Wave14UiLiveTestingFixesTest {

    private class FakeSetupController(initial: LocalSetupView) : LocalSetupController {
        val mutableState = MutableStateFlow(initial)
        override val state: StateFlow<LocalSetupView> = mutableState
        var resetCalls: Int = 0
        var lastResetAllowActive: Boolean? = null

        override fun resetLocalDeviceRole(allowActiveReset: Boolean, openClientAfter: Boolean) {
            resetCalls++
            lastResetAllowActive = allowActiveReset
        }

        override fun chooseNewLocalCompany() {}
        override fun inspectOriginalCompany() {}
        override fun resumeOriginalCompany() {}
        override fun inspectOriginalInstallation() {}
        override fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput) {}
        override fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray) {
            installerSecret.fill('\u0000'); headSecret.fill('\u0000')
        }
        override fun prepareOriginalBranch(branchName: String) {}
        override fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray) { installerSecret.fill('\u0000') }
        override fun prepareOriginalNativeTarget() {}
        override fun openOriginalFirstAccount() {}
        override fun prepareFirstAccount(input: LocalSetupFirstAccountInput) {}
        override fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray) {
            headSecret.fill('\u0000'); employeePassword.fill('\u0000')
        }
        override fun resumeOriginalInstallationAcknowledgement() {}
        override fun refreshOriginalStatus() {}
        override fun lockPresentation() {}
        override fun resumePresentation() {}
    }

    // ── LT-04: Frame-1 Initial Skeleton Loading ─────────────────────────────

    @Test
    fun lt04Frame1WorkflowStateShowsSkeletonBeforeLaunchedEffectStartsReading() {
        val frame1 = LocalWorkspaceState(
            workflow = LocalWorkflow.CATALOG,
            page = null,
            readProblem = null,
            busy = LocalWorkBusy.NONE,
        )
        assertTrue(shouldShowInitialPageSkeleton(loaded = false, state = frame1))

        val reading = frame1.copy(busy = LocalWorkBusy.READING)
        assertTrue(shouldShowInitialPageSkeleton(loaded = false, state = reading))

        val resolvedPage = frame1.copy(page = LocalWorkflowPage(LocalWorkflow.CATALOG, emptyList(), emptyList()))
        assertFalse(shouldShowInitialPageSkeleton(loaded = false, state = resolvedPage))

        val resolvedProblem = frame1.copy(readProblem = LocalServiceProblem.UNAVAILABLE)
        assertFalse(shouldShowInitialPageSkeleton(loaded = false, state = resolvedProblem))

        assertFalse(shouldShowInitialPageSkeleton(loaded = true, state = frame1))
    }

    @Test
    fun lt04Frame1AdministrationAndSetupClosureShowSkeletonBeforeFirstReadResolves() {
        val adminFrame1 = LocalAdministrationWorkspace(
            view = null,
            readProblem = null,
            busy = LocalAdministrationBusy.NONE,
        )
        assertTrue(
            shouldShowAdministrationInitialSkeleton(
                state = adminFrame1,
                creating = false,
                showHardwareSection = false,
                showRolesSection = false,
            ),
        )
        assertFalse(
            shouldShowAdministrationInitialSkeleton(
                state = adminFrame1.copy(readProblem = LocalServiceProblem.DENIED),
                creating = false,
                showHardwareSection = false,
                showRolesSection = false,
            ),
        )
        assertFalse(
            shouldShowAdministrationInitialSkeleton(
                state = adminFrame1,
                creating = false,
                showHardwareSection = true,
                showRolesSection = false,
            ),
        )

        val closureFrame1 = LocalSetupClosureState(
            availability = LocalSetupClosureAvailability.AVAILABLE,
            busy = false,
            result = null,
        )
        assertTrue(shouldShowSetupClosureInitialSkeleton(initialLoaded = false, state = closureFrame1, isSubRoute = false))
        assertFalse(shouldShowSetupClosureInitialSkeleton(initialLoaded = true, state = closureFrame1, isSubRoute = false))
        assertFalse(
            shouldShowSetupClosureInitialSkeleton(
                initialLoaded = false,
                state = closureFrame1.copy(availability = LocalSetupClosureAvailability.NOT_CONFIGURED),
                isSubRoute = false,
            ),
        )
        assertFalse(
            shouldShowSetupClosureInitialSkeleton(
                initialLoaded = false,
                state = closureFrame1.copy(checkpointsLoaded = true),
                isSubRoute = true,
            ),
        )
    }

    // ── LT-03: Quick Store 5-Step Progress Card Across All Phases ───────────

    @Test
    fun lt03QuickStoreProgressUiMapsAllFiveStepsDeterminately() {
        assertNull(quickStoreProgressUi(null))
        val expectedFractions = listOf(0.2f, 0.4f, 0.6f, 0.8f, 1.0f)
        for (stepIdx in 0..4) {
            val ui = assertNotNull(quickStoreProgressUi(stepIdx))
            assertEquals(stepIdx, ui.activeStepIndex)
            assertEquals(stepIdx + 1, ui.stepNumber)
            assertEquals(5, ui.totalSteps)
            assertEquals(expectedFractions[stepIdx], ui.progressFraction)
        }
    }

    @Test
    fun lt03QuickStoreProgressCardRemainsVisibleDuringOriginalUnresolvedPhase() = runComposeUiTest {
        val controller = FakeSetupController(
            LocalSetupView(
                phase = LocalSetupPhase.ORIGINAL_UNRESOLVED,
                work = LocalSetupWork.RETAINING_COMPANY,
                quickStoreProgressStep = 2,
            ),
        )
        setContent {
            LocalSetupScreen(
                controller = controller,
                language = AppLanguage.ENGLISH,
                onLanguageChange = {},
            )
        }
        waitForIdle()
        onNode(hasTestTag("quick-store-progress-card")).assertIsDisplayed()
        onNode(hasText("Step 3 of 5", substring = true)).assertIsDisplayed()
        onNode(hasText("Activating owner permissions", substring = true)).assertIsDisplayed()
    }

    // ── LT-01: Fresh PC Advanced Recovery Gating & Reset Enablement ─────────

    @Test
    fun lt01FreshPcHidesRecoveryActionsAndUnresolvedEnablesReset() {
        assertFalse(shouldShowFreshPcRecoveryActions(LocalSetupView(existingLocalRoleState = LocalSetupExistingRoleState.NONE)))
        assertTrue(shouldShowFreshPcRecoveryActions(LocalSetupView(existingLocalRoleState = LocalSetupExistingRoleState.INCOMPLETE_MASTER)))
        assertTrue(shouldShowFreshPcRecoveryActions(LocalSetupView(existingLocalRoleState = LocalSetupExistingRoleState.ACTIVE_MASTER)))
        assertTrue(shouldShowFreshPcRecoveryActions(LocalSetupView(existingLocalRoleState = LocalSetupExistingRoleState.INCOMPLETE_CLIENT)))
        assertTrue(shouldShowFreshPcRecoveryActions(LocalSetupView(existingLocalRoleState = LocalSetupExistingRoleState.LINKED_CLIENT)))

        assertTrue(
            isSetupResetEnabled(
                LocalSetupView(
                    phase = LocalSetupPhase.ORIGINAL_UNRESOLVED,
                    work = null,
                    problem = LocalSetupProblem.CLOSE_UNCONFIRMED,
                ),
            ),
        )
        assertFalse(
            isSetupResetEnabled(
                LocalSetupView(
                    phase = LocalSetupPhase.ORIGINAL_UNRESOLVED,
                    work = LocalSetupWork.RETAINING_COMPANY,
                ),
            ),
        )
        assertFalse(isSetupResetEnabled(LocalSetupView(phase = LocalSetupPhase.CLOSED)))
    }

    @Test
    fun lt01OriginalUnresolvedDisplaysClickableResetBackToStartButton() = runComposeUiTest {
        val controller = FakeSetupController(
            LocalSetupView(
                phase = LocalSetupPhase.ORIGINAL_UNRESOLVED,
                work = null,
                existingLocalRoleState = LocalSetupExistingRoleState.NONE,
            ),
        )
        setContent {
            LocalSetupScreen(
                controller = controller,
                language = AppLanguage.ENGLISH,
                onLanguageChange = {},
            )
        }
        waitForIdle()
        onNode(hasText("Reset & Back to Start")).performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
        assertEquals(1, controller.resetCalls)
        assertEquals(false, controller.lastResetAllowActive)
    }

    @Test
    fun lt01FreshPcChooseRouteHidesRecoveryButtonsInsideAdvancedTools() = runComposeUiTest {
        val controller = FakeSetupController(
            LocalSetupView(
                phase = LocalSetupPhase.CHOOSE_ROUTE,
                work = null,
                existingLocalRoleState = LocalSetupExistingRoleState.NONE,
            ),
        )
        setContent {
            LocalSetupScreen(
                controller = controller,
                language = AppLanguage.ENGLISH,
                onLanguageChange = {},
            )
        }
        waitForIdle()
        onNode(hasText("Support & recovery tools", substring = true)).performScrollTo().performClick()
        waitForIdle()
        onNode(hasText("No previous store setup was found on this device", substring = true)).performScrollTo().assertIsDisplayed()
        onAllNodes(hasText("Resume company setup")).assertCountEquals(0)
    }

    // ── LT-08: Quick Add Product Auto-Close & Confirmation Banner ───────────

    @Test
    fun lt08AutoCloseOnlyWhenAcknowledgedAndNotPendingRecovery() {
        assertTrue(shouldAutoCloseQuickAddAfterSave(ackConfirmed = true, stockOutcome = QuickOpeningStockOutcome.SKIPPED))
        assertTrue(shouldAutoCloseQuickAddAfterSave(ackConfirmed = true, stockOutcome = QuickOpeningStockOutcome.POSTED))
        assertFalse(shouldAutoCloseQuickAddAfterSave(ackConfirmed = false, stockOutcome = QuickOpeningStockOutcome.SKIPPED))
        assertFalse(shouldAutoCloseQuickAddAfterSave(ackConfirmed = true, stockOutcome = QuickOpeningStockOutcome.PENDING_RECOVERY))

        CatalogQuickAddBannerStore.dismiss()
        assertNull(CatalogQuickAddBannerStore.banner.value)
        val summary = QuickAddPublishedSummary(
            displayName = LocalText("Arabic Coffee", "قهوة عربية"),
            openingStockPosted = true,
        )
        CatalogQuickAddBannerStore.publish(attachmentKey = null, summary = summary)
        assertEquals(summary, CatalogQuickAddBannerStore.banner.value?.summary)
        CatalogQuickAddBannerStore.dismiss()
        assertNull(CatalogQuickAddBannerStore.banner.value)
    }

    // ── LT-09: Quick Stock In Inline Supplier Fallback & 1-Click Supplier ───

    @Test
    fun lt09QuickStockInRepeatRestockCreatesDefaultSupplierInlineWhenNoneExists() = runBlocking {
        val skuId = DomainId.random()
        val skuRef = LocalRecordReference(LocalRecordKind.SKU, skuId, Revision(1))
        val warehouseRef = LocalRecordReference(LocalRecordKind.WAREHOUSE, DomainId.random(), Revision(1))
        val unitId = DomainId.random()
        val stagedActions = mutableListOf<LocalAction>()
        var createdSupplierNameEn: String? = null
        var createdSupplierNameAr: String? = null
        var createdSupplierRef: LocalRecordReference? = null
        var capturedAllocId = DomainId.random()

        val gateway = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = when (query.workflow) {
                LocalWorkflow.CATALOG -> LocalReadResult.Available(
                    LocalWorkflowPage(LocalWorkflow.CATALOG, listOf(LocalRecord(skuRef, LocalText("Latte", "لاتيه"))), emptyList()),
                )
                LocalWorkflow.INVENTORY -> LocalReadResult.Available(
                    LocalWorkflowPage(LocalWorkflow.INVENTORY, listOf(LocalRecord(skuRef, LocalText("Existing stock", "مخزون حالي"))), emptyList()),
                )
                LocalWorkflow.PURCHASING -> {
                    val records = createdSupplierRef?.let { ref ->
                        listOf(LocalRecord(ref, LocalText(createdSupplierNameEn.orEmpty(), createdSupplierNameAr.orEmpty()), LocalText("Active", "نشط")))
                    }.orEmpty()
                    LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.PURCHASING, records, emptyList()))
                }
                LocalWorkflow.RECEIVING -> {
                    val line = LocalInputLine(
                        DomainId.random(),
                        listOf(
                            LocalScalarInput(LocalField.ALLOCATION_ID, LocalScalarValue.Identifier(capturedAllocId)),
                            LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Identifier(skuId)),
                            LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Identifier(warehouseRef.id)),
                            LocalScalarInput(LocalField.UNIT, LocalScalarValue.Identifier(unitId)),
                            LocalScalarInput(LocalField.QUANTITY_SCALE, LocalScalarValue.Integer(0)),
                            LocalScalarInput(LocalField.TRACKING, LocalScalarValue.Choice("QUANTITY")),
                            LocalScalarInput(LocalField.INSPECTION_REQUIRED, LocalScalarValue.Flag(false)),
                            LocalScalarInput(LocalField.EXPECTED_ITEM_STORAGE_REVISION, LocalScalarValue.Integer(1L)),
                            LocalScalarInput(LocalField.NEW_ITEM, LocalScalarValue.Flag(false)),
                        ),
                    )
                    val form = LocalActionForm(
                        action = LocalAction.RECEIPT_POST,
                        version = 1,
                        title = LocalText("Receive", "استلام"),
                        fields = listOf(
                            LocalFormField.Scalar(LocalField.EXPECTED_BASIS_REVISION, LocalText("Rev", "Rev"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(1L)),
                            testLinesField(line),
                        ),
                    )
                    LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.RECEIVING, emptyList(), listOf(form)))
                }
                else -> LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
            }

            override suspend fun references(query: LocalReferenceQuery): LocalReferenceResult {
                val choices = createdSupplierRef?.let { ref ->
                    listOf(LocalReferenceChoice(ref, LocalText(createdSupplierNameEn.orEmpty(), createdSupplierNameAr.orEmpty())))
                }.orEmpty()
                return LocalReferenceResult.Available(LocalReferencePage(query, choices))
            }

            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                stagedActions += intent.action
                if (intent.action == LocalAction.SUPPLIER_CREATE) {
                    val id = (intent.values.first { it.field == LocalField.SUPPLIER_ID }.value as LocalScalarValue.Identifier).value
                    createdSupplierNameEn = (intent.values.first { it.field == LocalField.NAME_ENGLISH }.value as LocalScalarValue.Text).value
                    createdSupplierNameAr = (intent.values.first { it.field == LocalField.NAME_ARABIC }.value as LocalScalarValue.Text).value
                    createdSupplierRef = LocalRecordReference(LocalRecordKind.SUPPLIER, id, Revision(0))
                } else if (intent.action == LocalAction.RECEIVING_APPROVE) {
                    capturedAllocId = intent.lines.first().lineId
                }
                return LocalStageResult.Staged(
                    LocalPendingOperation(intent.operationId, intent.action, LocalText(intent.action.name, intent.action.name)),
                )
            }

            override suspend fun submit(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("Applied", "تم التطبيق"))

            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult =
                LocalAcknowledgementResult.Acknowledged(operationId)
        }

        val outcome = executeQuickStockIn(
            workflows = gateway,
            skuId = skuId,
            warehouseRef = warehouseRef,
            rawQuantity = "30",
            normalizedUnitCost = "5.00",
            reasonCode = "quick_stock_in",
        )
        val posted = assertIs<QuickStockInOutcome.Posted>(outcome)
        assertEquals("30", posted.quantity)
        assertEquals(QuickStockInPath.RECEIPT_POST, posted.path)
        assertEquals(
            listOf(LocalAction.SUPPLIER_CREATE, LocalAction.RECEIVING_APPROVE, LocalAction.RECEIPT_POST),
            stagedActions,
        )
        assertEquals(DEFAULT_INLINE_SUPPLIER_EN, createdSupplierNameEn)
        assertEquals(DEFAULT_INLINE_SUPPLIER_AR, createdSupplierNameAr)
    }

    @Test
    fun lt09QuickStockInSurfacesSupplierRequiredOnlyWhenActorLacksSupplierCreatePermission() = runBlocking {
        val skuId = DomainId.random()
        val skuRef = LocalRecordReference(LocalRecordKind.SKU, skuId, Revision(1))
        val warehouseRef = LocalRecordReference(LocalRecordKind.WAREHOUSE, DomainId.random(), Revision(1))

        val deniedSupplierGateway = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = when (query.workflow) {
                LocalWorkflow.CATALOG -> LocalReadResult.Available(
                    LocalWorkflowPage(LocalWorkflow.CATALOG, listOf(LocalRecord(skuRef, LocalText("Latte", "لاتيه"))), emptyList()),
                )
                LocalWorkflow.INVENTORY -> LocalReadResult.Available(
                    LocalWorkflowPage(LocalWorkflow.INVENTORY, listOf(LocalRecord(skuRef, LocalText("Existing stock", "مخزون حالي"))), emptyList()),
                )
                else -> LocalReadResult.Available(LocalWorkflowPage(query.workflow, emptyList(), emptyList()))
            }

            override suspend fun references(query: LocalReferenceQuery): LocalReferenceResult =
                LocalReferenceResult.Available(LocalReferencePage(query, emptyList()))

            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult =
                LocalStageResult.NotStaged(LocalServiceProblem.DENIED)
        }

        val outcome = executeQuickStockIn(
            workflows = deniedSupplierGateway,
            skuId = skuId,
            warehouseRef = warehouseRef,
            rawQuantity = "10",
            normalizedUnitCost = "0.00",
            reasonCode = "quick_stock_in",
        )
        assertEquals(QuickStockInOutcome.SupplierRequired, outcome)
    }

    @Test
    fun lt09CreateLocalSupplierInlineFallsBackFromV2ToV1AndCommitsCleanly() = runBlocking {
        val seenVersions = mutableListOf<Int>()
        val gateway = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                seenVersions += intent.formVersion
                if (intent.formVersion == 2) return LocalStageResult.NotStaged(LocalServiceProblem.NOT_IMPLEMENTED)
                return LocalStageResult.Staged(
                    LocalPendingOperation(intent.operationId, intent.action, LocalText("Supplier", "مورد")),
                )
            }

            override suspend fun submit(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("Applied", "تم التطبيق"))

            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult =
                LocalAcknowledgementResult.Acknowledged(operationId)
        }

        val result = createLocalSupplierInline(
            workflows = gateway,
            englishName = "Delta Roasters",
            arabicName = "محامص الدلتا",
            supplierReference = "01001234567",
            preferredFormVersion = 2,
        )
        val created = assertIs<QuickSupplierCreateOutcome.Created>(result)
        assertEquals(listOf(2, 1), seenVersions)
        assertEquals("Delta Roasters", created.name.english)
        assertEquals("محامص الدلتا", created.name.arabic)
    }

    private fun testLinesField(line: LocalInputLine): LocalFormField.Lines = LocalFormField.Lines(
        field = LocalField.LINES,
        label = LocalText("Lines", "سطور"),
        columns = line.values.map { input ->
            val kind = when (input.value) {
                is LocalScalarValue.Identifier -> LocalInputKind.IDENTIFIER
                is LocalScalarValue.Reference -> LocalInputKind.REFERENCE
                is LocalScalarValue.Integer -> LocalInputKind.INTEGER
                is LocalScalarValue.Decimal -> LocalInputKind.DECIMAL
                is LocalScalarValue.Flag -> LocalInputKind.CHECKBOX
                is LocalScalarValue.Choice -> LocalInputKind.CHOICE
                else -> LocalInputKind.TEXT
            }
            LocalFormField.Scalar(
                field = input.field,
                label = LocalText(input.field.name, input.field.name),
                kind = kind,
                choices = (input.value as? LocalScalarValue.Choice)?.let {
                    listOf(LocalChoice(it.code, LocalText(it.code, it.code)))
                }.orEmpty(),
                references = (input.value as? LocalScalarValue.Reference)?.let {
                    listOf(LocalReferenceChoice(it.value, LocalText(it.value.id.value, it.value.id.value)))
                }.orEmpty(),
            )
        },
        initialLines = listOf(line),
    )
}
