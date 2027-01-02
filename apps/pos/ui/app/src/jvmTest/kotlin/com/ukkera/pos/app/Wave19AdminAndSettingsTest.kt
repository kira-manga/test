package com.ukkera.pos.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.peripherals.LocalLiveScaleReadResult
import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralConfigError
import com.ukkera.pos.app.peripherals.LocalPeripheralDriverCapabilities
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalReceiptPrintDocument
import com.ukkera.pos.app.peripherals.LocalSaleReceiptPrinter
import com.ukkera.pos.app.peripherals.LocalSaleReceiptSummary
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.PermissionCategory
import com.ukkera.pos.app.ui.buildCurrentPermissionsTemplate
import com.ukkera.pos.app.ui.computeLivePolicyPermissionDiff
import com.ukkera.pos.app.ui.findExactMatchingRoleTemplate
import com.ukkera.pos.app.ui.groupItemsByPermissionCategory
import com.ukkera.pos.app.ui.humanSecurityActionLabel
import com.ukkera.pos.app.ui.localizedPeripheralConfigError
import com.ukkera.pos.app.ui.localizedRoleTemplateDisplayName
import com.ukkera.pos.app.ui.permissionCategoryFor
import com.ukkera.pos.app.ui.upsertDraftGrantInPlace
import com.ukkera.pos.catalog.ScaleDecodeResultV1
import com.ukkera.pos.catalog.ScannerDecodeResultV1
import com.ukkera.pos.security.*
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Rule
import org.junit.Test
import org.koin.core.parameter.parametersOf
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class Wave19AdminAndSettingsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val orgId = DomainId("79000000-0000-4000-8000-000000000001")
    private val companyId = DomainId("79000000-0000-4000-8000-000000000002")
    private val branchId = DomainId("79000000-0000-4000-8000-000000000003")
    private val scope = BranchScope(orgId, companyId, branchId)
    private val operatorId = DomainId("79000000-0000-4000-8000-000000000010")
    private val managerId = DomainId("79000000-0000-4000-8000-000000000020")
    private val snapshotDigest = PayloadDigest("9".repeat(64))

    @Test
    fun groupedPermissionsCoversEverySecurityActionWithoutRawEnums() {
        val grouped = groupItemsByPermissionCategory(SecurityAction.entries) { it }
        assertEquals(
            PermissionCategory.entries.size,
            grouped.size,
            "All 7 store permission categories must contain at least one SecurityAction",
        )
        assertEquals(
            SecurityAction.entries.size,
            grouped.sumOf { it.second.size },
            "Every SecurityAction must belong to exactly one PermissionCategory",
        )
        SecurityAction.entries.forEach { action ->
            assertNotNull(permissionCategoryFor(action))
        }

        val enLabels = mutableMapOf<SecurityAction, String>()
        val arLabels = mutableMapOf<SecurityAction, String>()
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
                SecurityAction.entries.forEach { action ->
                    enLabels[action] = humanSecurityActionLabel(action, PermissionVerb.PERFORM)
                }
            }
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ARABIC) {
                SecurityAction.entries.forEach { action ->
                    arLabels[action] = humanSecurityActionLabel(action, PermissionVerb.PERFORM)
                }
            }
        }
        composeRule.waitForIdle()

        val rawEnumRegex = Regex("[A-Z]+_[A-Z0-9_]+")
        SecurityAction.entries.forEach { action ->
            val en = assertNotNull(enLabels[action])
            val ar = assertNotNull(arLabels[action])
            assertTrue(en.isNotBlank(), "EN label blank for $action")
            assertTrue(ar.isNotBlank(), "AR label blank for $action")
            assertFalse(rawEnumRegex.containsMatchIn(en), "Raw enum leaked in EN label for $action: $en")
            assertFalse(rawEnumRegex.containsMatchIn(ar), "Raw enum leaked in AR label for $action: $ar")
        }

        // Starter role names localize cleanly in Arabic while keeping EN intact
        assertEquals("كاشير", localizedRoleTemplateDisplayName("Cashier", AppLanguage.ARABIC))
        assertEquals("مدير فرع", localizedRoleTemplateDisplayName("Branch Manager", AppLanguage.ARABIC))
        assertEquals("Cashier", localizedRoleTemplateDisplayName("Cashier", AppLanguage.ENGLISH))
        assertEquals("Branch Manager", localizedRoleTemplateDisplayName("Branch Manager", AppLanguage.ENGLISH))
    }

    @Test
    fun liveEmployeePolicyEditorPreservesBranchManagerWithoutOverwritingWithCashier() {
        val cashier = BranchRoleTemplateDefaultsV1.cashierTemplate(
            DomainId("79000000-0000-4000-8000-000000000101"),
            currency = Currency.SAR,
        )
        val manager = BranchRoleTemplateDefaultsV1.branchManagerTemplate(
            DomainId("79000000-0000-4000-8000-000000000102"),
            currency = Currency.SAR,
        )
        val managerPolicy = BranchRolePolicyComposerV1.composeNextPolicy(
            scope = scope,
            actorId = managerId,
            previousPolicyRevision = Revision(1),
            roleTemplate = manager,
            additionalGrants = listOf(
                BranchRoleGrantTemplateV1(SecurityAction.BRANCH_ACTIVITY_ACTIVATE, PermissionVerb.PERFORM),
            ),
        )
        val managerSummary = LocalAccountSummary(
            actorId = managerId,
            login = LocalLoginIdentifier("branch.manager"),
            enabled = true,
            credentialPresent = true,
            accountRevision = Revision(1),
            credentialRevision = Revision(1),
            policyRevision = managerPolicy.revision,
            configurationRevision = Revision(1),
            activeSessionCount = 1,
        )
        val detail = LocalAccountAdministrationDetail(
            account = managerSummary,
            policy = managerPolicy,
            tokenPolicy = LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
            sessions = emptyList(),
        )

        // Customised Branch Manager must NOT match Cashier (and opens in "Current permissions" mode).
        val templates = listOf(cashier, manager)
        assertNull(findExactMatchingRoleTemplate(detail, templates))

        // Exact match detects unmodified Branch Manager (and never returns Cashier).
        val exactManagerPolicy = BranchRolePolicyComposerV1.composeNextPolicy(
            scope = scope,
            actorId = managerId,
            previousPolicyRevision = Revision(1),
            roleTemplate = manager,
        )
        val exactDetail = LocalAccountAdministrationDetail(
            account = managerSummary,
            policy = exactManagerPolicy,
            tokenPolicy = LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
            sessions = emptyList(),
        )
        assertEquals(manager.templateId, findExactMatchingRoleTemplate(exactDetail, templates)?.templateId)

        // Synthesized current-permissions template preserves every single manager permission.
        val currentTemplate = buildCurrentPermissionsTemplate(detail, "Current permissions")
        assertEquals(
            managerPolicy.grants.map { it.permission }.toSet(),
            currentTemplate.grants.map { Permission(it.action, it.verb) }.toSet(),
        )
        val noOpDiff = computeLivePolicyPermissionDiff(detail.policy.grants, currentTemplate, emptySet())
        assertFalse(noOpDiff.hasChanges, "Opening in Current permissions mode must have zero unintended diff")

        // Previewing Cashier explicitly reveals the exact removed permissions before Save.
        val cashierDiff = computeLivePolicyPermissionDiff(detail.policy.grants, cashier, emptySet())
        assertTrue(cashierDiff.removed.isNotEmpty(), "Switching a Manager to Cashier must show removed permissions")

        // In-place grant edit preserves list position instead of jumping to the bottom.
        val grantA = BranchRoleGrantTemplateV1(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM)
        val grantB = BranchRoleGrantTemplateV1(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM)
        val grantC = BranchRoleGrantTemplateV1(SecurityAction.ORDER_READ, PermissionVerb.PERFORM)
        val updatedA = grantA.copy(ownerAccess = OwnerAccess.ANY_OWNER)
        val updatedList = upsertDraftGrantInPlace(listOf(grantA, grantB, grantC), updatedA)
        assertEquals(listOf(updatedA, grantB, grantC), updatedList)
    }

    @Test
    fun pauseForBackgroundDoesNotWipeViewOrSetUnavailableOnIntentionalReadCancel() = runTest {
        val suspendedRead = CompletableDeferred<LocalAdministrationReadResult>()
        val rolePort = FakeRolePort()
        val adminGateway = BlockingReadAdminGateway(scope, managerId, snapshotDigest, rolePort)
        withController(adminGateway) { runtime, controller ->
            // Initial load succeeded with populated view and role templates.
            assertNotNull(controller.state.value.view)
            assertNull(controller.state.value.readProblem)
            assertEquals(1, rolePort.listCalls)

            // Start a silent refresh that suspends mid-flight, then intentionally background the app.
            adminGateway.nextReadDeferred = suspendedRead
            controller.refresh(runtime.navigator.token(), silent = true)
            runCurrent()
            assertEquals(LocalAdministrationBusy.READING, controller.state.value.busy)

            controller.pauseForBackground()
            runCurrent()

            assertNotNull(controller.state.value.view, "pauseForBackground must NOT wipe view = null on read cancel")
            assertNull(controller.state.value.readProblem, "pauseForBackground must NOT set readProblem = UNAVAILABLE")
            assertEquals(LocalAdministrationBusy.NONE, controller.state.value.busy)

            // Mutate branch data while backgrounded; resumeFromBackground refreshes both directory and roleTemplates.
            adminGateway.nextReadDeferred = null
            runtime.notifyBranchDataMutated()
            controller.resumeFromBackground()
            runCurrent()
            assertNotNull(controller.state.value.view)
            assertTrue(rolePort.listCalls >= 2, "resumeFromBackground must refresh roleTemplates on branchDataVersion bump")
        }
    }

    @Test
    fun localSaleReceiptPrinterFormatsTimestampsCleanlyAndNeverHardcodesEgp() = runBlocking {
        val config = LocalPeripheralStationConfig(
            printerEnabled = true,
            printerHost = "192.168.1.50",
            drawerEnabled = true,
        )
        val blankSummary = LocalSaleReceiptSummary(
            saleId = DomainId("79000000-0000-4000-8000-000000000501"),
            orderId = null,
            receiptNumber = "RCP-79000000",
            branchNameEn = "Riyadh Central",
            branchNameAr = "الرياض المركزي",
            cashierName = "Noor",
            timestampUtc = "",
            lines = emptyList(),
            subtotalText = "",
            totalText = "",
            currency = Currency.SAR,
        )
        val doc = LocalSaleReceiptPrinter.buildSaleReceiptDocument(blankSummary, config, isReprint = false, reprintSequence = 0)
        assertFalse(
            Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:").containsMatchIn(doc.timestampUtc),
            "Timestamp must not be raw ISO-8601: ${doc.timestampUtc}",
        )
        assertFalse(doc.timestampUtc.endsWith("Z"), "Timestamp must not end with raw Z: ${doc.timestampUtc}")
        assertTrue(doc.timestampUtc.endsWith(" UTC"), "Timestamp should be formatted cleanly: ${doc.timestampUtc}")
        assertEquals("0.00 SAR", doc.totalText)
        assertFalse(doc.totalText.contains("EGP"), "Must never hardcode EGP for a SAR branch")

        val noCurrencyDoc = LocalSaleReceiptPrinter.buildSaleReceiptDocument(
            blankSummary.copy(currency = null, timestampUtc = "2026-12-16T12:00:00Z"),
            config,
            isReprint = false,
            reprintSequence = 0,
        )
        assertEquals("2026-12-16 12:00:00 UTC", noCurrencyDoc.timestampUtc)
        assertEquals("0.00", noCurrencyDoc.totalText)
        assertFalse(noCurrencyDoc.totalText.contains("EGP"))

        // buildReceiptSummaryFromRecord honors active language, branchNameAr, currency, and formatted timestamp
        val record = LocalRecord(
            reference = LocalRecordReference(LocalRecordKind.SALE, DomainId("79000000-0000-4000-8000-000000000502")),
            title = LocalText("Sale", "بيع"),
            values = listOf(
                LocalRecordValue(LocalText("Payable total", "الإجمالي"), LocalText("45.00 SAR", "٤٥٫٠٠ ر.س")),
                LocalRecordValue(LocalText("Recorded at", "وقت التسجيل"), LocalText("2026-06-15T14:20:05Z", "2026-06-15T14:20:05Z")),
            ),
        )
        val fromRecordAr = LocalSaleReceiptPrinter.buildReceiptSummaryFromRecord(
            record = record,
            branchName = "فرع جدة",
            cashierName = "أحمد",
            language = AppLanguage.ARABIC,
            currency = Currency.SAR,
        )
        assertEquals("فرع جدة", fromRecordAr.branchNameAr)
        assertEquals("٤٥٫٠٠ ر.س", fromRecordAr.totalText)
        assertEquals("2026-06-15 14:20:05 UTC", fromRecordAr.timestampUtc)

        // Dispatch feedback never leaks raw English transportSummary into Arabic UI
        val gateway = FakePrinterGateway(config)
        val dispatched = LocalSaleReceiptPrinter.dispatchSaleReceipt(gateway, blankSummary, isReprint = false)
        assertFalse(dispatched.message.arabic.contains("TCP"), "Arabic feedback must not leak raw driver transportSummary")
        assertFalse(dispatched.message.arabic.contains("192.168."), "Arabic feedback must not leak raw IP address")

        val drawer = LocalSaleReceiptPrinter.dispatchDrawerKick(gateway, "No Sale")
        assertFalse(drawer.message.arabic.contains("TCP"))
    }

    @Test
    fun workspaceModePolicyAndPeripheralTypedErrorsCoverEveryEnumValue() {
        LocalSessionWorkspaceMode.entries.forEach { mode ->
            assertEquals(mode, WorkspaceModePolicy.forMode(mode).mode)
        }
        val cfg = LocalPeripheralStationConfig()
        LocalPeripheralConfigError.entries.forEach { err ->
            val en = localizedPeripheralConfigError(err, cfg, AppLanguage.ENGLISH)
            val ar = localizedPeripheralConfigError(err, cfg, AppLanguage.ARABIC)
            assertTrue(en.isNotBlank(), "EN message blank for $err")
            assertTrue(ar.isNotBlank(), "AR message blank for $err")
        }
    }

    private suspend fun TestScope.withController(
        gateway: LocalAdministrationUiGateway,
        block: suspend TestScope.(UkkeraRuntime, LocalAdministrationController) -> Unit,
    ) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val session = object : BranchUiSession {
            private var active = true
            override val administration: LocalAdministrationUiGateway = gateway
            override val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
            override val display = SessionDisplayContext(
                operatorId, companyId, branchId, "Branch Manager", "Test Co", "Main Branch",
                setOf(AppArea.PEOPLE, AppArea.CASHIER),
                branchCurrency = Currency.SAR,
            )
            override fun isCurrent() = active
            override suspend fun current(): LocalSessionCheckResult =
                if (active) LocalSessionCheckResult.Current(display)
                else LocalSessionCheckResult.Unavailable(LocalServiceProblem.SESSION_ENDED)
            override suspend fun mayRestore(route: AppRoute) = false
            override fun close() { active = false }
        }
        val runtime = UkkeraRuntime(
            AppDependencies(
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                branchGateway = object : BranchUiGateway {
                    override val configured = true
                    override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                        SignInResult.Authenticated(session)
                },
            ),
        )
        try {
            runtime.openSignIn(false, runtime.navigator.token())
            runtime.signIn("manager", "synthetic".toCharArray(), runtime.navigator.token())
            runCurrent()
            val token = runtime.navigator.token()
            val root = runtime.rootScope
            val entryId = runtime.navigator.state.value.activeEntry.id
            val provider = ViewModelProvider.create(
                root.viewModelStore,
                factory = viewModelFactory { initializer { root.koinScope.get<EntryViewModel> { parametersOf(entryId) } } },
            )
            val entry = provider["entry-$entryId", EntryViewModel::class]
            val controller = assertNotNull(entry.localAdministration(runtime, token))
            controller.activate(LocalAdministrationDirectory.ACCOUNTS)
            runCurrent()
            block(runtime, controller)
        } finally {
            runtime.close()
            Dispatchers.resetMain()
        }
    }

    private class FakeRolePort : LocalRoleTemplatesAndPoliciesUiGateway {
        override val configured: Boolean = true
        var listCalls: Int = 0
        private val templates = listOf(
            BranchRoleTemplateDefaultsV1.cashierTemplate(
                DomainId("79000000-0000-4000-8000-000000000100"),
                currency = Currency.SAR,
            ),
        )

        override suspend fun listTemplates(includeArchived: Boolean, after: DomainId?, limit: Int): LocalRoleTemplateListResult {
            listCalls++
            return LocalRoleTemplateListResult.Available(templates)
        }

        override suspend fun upsertTemplate(
            operationId: OperationId,
            template: BranchRoleTemplateV1,
            expectedRevision: Revision?,
        ): LocalRoleTemplateWriteResult = LocalRoleTemplateWriteResult.Saved(template)

        override suspend fun archiveTemplate(
            operationId: OperationId,
            templateId: DomainId,
            expectedRevision: Revision,
        ): LocalRoleTemplateWriteResult = LocalRoleTemplateWriteResult.Rejected("unused")

        override suspend fun updateEmployeePolicy(
            requestId: DomainId,
            nextPolicy: ActivatedLocalPolicy,
        ): LocalEmployeePolicyUpdateResult = LocalEmployeePolicyUpdateResult.Applied(requestId, nextPolicy.revision)
    }

    private class BlockingReadAdminGateway(
        private val scope: BranchScope,
        private val employeeId: DomainId,
        private val digest: PayloadDigest,
        override val roleTemplatesAndPolicies: FakeRolePort,
    ) : LocalAdministrationUiGateway {
        override val configured: Boolean = true
        var nextReadDeferred: CompletableDeferred<LocalAdministrationReadResult>? = null

        override suspend fun read(query: LocalAdministrationQuery): LocalAdministrationReadResult {
            nextReadDeferred?.let { return it.await() }
            val summary = LocalAccountSummary(
                actorId = employeeId,
                login = LocalLoginIdentifier("branch.manager"),
                enabled = true,
                credentialPresent = true,
                accountRevision = Revision(1),
                credentialRevision = Revision(1),
                policyRevision = Revision(1),
                configurationRevision = Revision(1),
                activeSessionCount = 0,
            )
            return LocalAdministrationReadResult.Available(
                LocalAdministrationView(
                    scope = scope,
                    directory = query.directory,
                    snapshot = digest,
                    accounts = listOf(summary),
                    devices = emptyList(),
                    accountDetail = null,
                    next = null,
                ),
            )
        }

        override suspend fun pending(): LocalAdministrationPendingResult = LocalAdministrationPendingResult.Available(null)
        override suspend fun prepare(command: LocalAdministrationCommand) = LocalAdministrationResult.NotPrepared(LocalServiceProblem.DENIED)
        override suspend fun submit(requestId: DomainId, newPassword: CharArray?): LocalAdministrationResult {
            newPassword?.fill('\u0000')
            return LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.DENIED)
        }
        override suspend fun lookup(requestId: DomainId) = LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.DENIED)
        override suspend fun cancel(requestId: DomainId) = LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.DENIED)
        override suspend fun acknowledge(requestId: DomainId): Boolean = false
    }

    private class FakePrinterGateway(initialConfig: LocalPeripheralStationConfig) : LocalPeripheralHardwareGateway {
        private val _config = MutableStateFlow(initialConfig)
        override val config: StateFlow<LocalPeripheralStationConfig> = _config.asStateFlow()
        override val capabilities = LocalPeripheralDriverCapabilities(
            platformFamily = PlatformFamily.DESKTOP,
            supportsTcpEscPos = true,
            supportsUsbEscPos = false,
            supportsBluetoothEscPos = false,
            supportsSerialScanner = false,
            supportsSerialScale = false,
            transportNotes = LocalText("Test", "اختبار"),
        )

        override fun updateConfig(config: LocalPeripheralStationConfig): Result<Unit> {
            _config.value = config
            return Result.success(Unit)
        }

        override suspend fun printReceipt(document: LocalReceiptPrintDocument): LocalPeripheralActionResult =
            LocalPeripheralActionResult.Acknowledged("TCP 192.168.1.50:9100", 256)

        override suspend fun kickCashDrawer(purpose: String): LocalPeripheralActionResult =
            LocalPeripheralActionResult.Acknowledged("TCP 192.168.1.50:9100", 5)

        override suspend fun readLiveScaleWeight(kilogramUnitId: DomainId, requirePositiveSaleWeight: Boolean) =
            LocalLiveScaleReadResult.Unavailable("unused")

        override fun decodeSerialScannerChunk(chunk: ByteArray): List<ScannerDecodeResultV1> = emptyList()

        override fun parseSerialScaleFrame(
            frameBytes: ByteArray,
            kilogramUnitId: DomainId,
            requirePositiveSaleWeight: Boolean,
        ): ScaleDecodeResultV1 = error("unused")
    }
}
