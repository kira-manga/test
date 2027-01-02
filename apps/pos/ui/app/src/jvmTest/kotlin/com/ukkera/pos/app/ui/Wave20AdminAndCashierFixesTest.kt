package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupLanView
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import java.io.File
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Wave20AdminAndCashierFixesTest {
    @get:Rule
    val compose = createComposeRule()

    private var runtime: UkkeraRuntime? = null
    private var previousTelemetry: ((String?, String, String?, String) -> Unit)? = null

    private val orgId = DomainId("80000000-0000-4000-8000-000000000001")
    private val companyId = DomainId("80000000-0000-4000-8000-000000000002")
    private val branchId = DomainId("80000000-0000-4000-8000-000000000003")
    private val scope = BranchScope(orgId, companyId, branchId)
    private val ownerId = DomainId("80000000-0000-4000-8000-000000000010")
    private val cashierId = DomainId("80000000-0000-4000-8000-000000000020")
    private val drawerId = DomainId("80000000-0000-4000-8000-000000000030")

    @After
    fun tearDown() {
        PosNoticeTelemetry.onNoticeDisplayed = previousTelemetry
        previousTelemetry = null
        runtime?.let { value -> compose.runOnUiThread { value.close() } }
        runtime = null
    }

    /**
     * W19-LT-05: Employee Detail loads authoritative cash custodian state, replaces
     * "Enable Cash Handling" with the green "Cash Handling Enabled" / "التعامل النقدي مفعّل"
     * badge immediately after activation AND on reopen, and prevents duplicate CUSTODIAN_CONFIGURE taps.
     */
    @Test
    fun employeeDetailUpdatesCashHandlingStateImmediatelyAndOnReopenInEnAndAr() {
        val configuredCustodians = mutableSetOf(ownerId)
        val stagedCustodianTargets = mutableListOf<DomainId>()
        val pendingByOp = linkedMapOf<OperationId, LocalCommandIntent>()

        val workflows = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
                if (query.workflow != LocalWorkflow.CASH) {
                    return LocalReadResult.Available(LocalWorkflowPage(query.workflow, emptyList(), emptyList()))
                }
                val forms = listOf(
                    LocalActionForm(LocalAction.CUSTODIAN_CONFIGURE, 1, LocalText("Custodian", "عهدة"), emptyList()),
                    LocalActionForm(LocalAction.DRAWER_CONFIGURE, 1, LocalText("Drawer", "درج"), emptyList()),
                )
                return if (query.search == "custodians") {
                    val records = configuredCustodians.map { id ->
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.CUSTODIAN, id, Revision(0)),
                            title = LocalText("Cash handler", "أمين عهدة نقدية"),
                            status = LocalText("Enabled", "مفعّل"),
                            selectable = false,
                        )
                    }
                    LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.CASH, records, forms))
                } else {
                    val records = buildList {
                        add(
                            LocalRecord(
                                reference = LocalRecordReference(LocalRecordKind.CUSTODIAN, ownerId, Revision(0)),
                                title = LocalText("Cash shift", "الوردية النقدية"),
                            ),
                        )
                        add(
                            LocalRecord(
                                reference = LocalRecordReference(LocalRecordKind.DRAWER, drawerId, Revision(0)),
                                title = LocalText("Main Counter", "الصندوق الرئيسي"),
                            ),
                        )
                    }
                    LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.CASH, records, forms))
                }
            }

            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                pendingByOp[intent.operationId] = intent
                if (intent.action == LocalAction.CUSTODIAN_CONFIGURE) {
                    val target = (intent.values.firstOrNull { it.field == LocalField.CUSTODIAN_ID }?.value as? LocalScalarValue.Identifier)?.value
                    if (target != null) stagedCustodianTargets += target
                }
                return LocalStageResult.Staged(
                    LocalPendingOperation(intent.operationId, intent.action, LocalText(intent.action.name, intent.action.name)),
                )
            }

            override suspend fun submit(operationId: OperationId): LocalOperationResult {
                val intent = pendingByOp[operationId]
                    ?: return LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
                if (intent.action == LocalAction.CUSTODIAN_CONFIGURE) {
                    val target = (intent.values.firstOrNull { it.field == LocalField.CUSTODIAN_ID }?.value as? LocalScalarValue.Identifier)?.value
                    if (target != null) configuredCustodians += target
                }
                return LocalOperationResult.Recorded(
                    operationId = operationId,
                    decision = LocalRecordedDecision.APPLIED,
                    message = LocalText("Applied", "تم التطبيق"),
                )
            }

            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)

            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                pendingByOp.remove(operationId)
                return LocalAcknowledgementResult.Acknowledged(operationId)
            }

            override suspend fun pending(cursor: String?): LocalPendingResult =
                LocalPendingResult.Available(
                    pendingByOp.values.map {
                        LocalPendingOperation(it.operationId, it.action, LocalText(it.action.name, it.action.name))
                    },
                )
        }

        val admin = FakePeopleAdminGateway(scope, cashierId)
        val session = object : BranchUiSession {
            override val administration: LocalAdministrationUiGateway = admin
            override val workflows: LocalWorkflowGateway = workflows
            override val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
            override val display = SessionDisplayContext(
                actorId = ownerId,
                companyId = companyId,
                branchId = branchId,
                actorName = "Owner",
                companyName = "Test Store",
                branchName = "Main Branch",
                allowedAreas = setOf(AppArea.PEOPLE, AppArea.DRAWER),
            )
            override fun isCurrent() = true
            override suspend fun current(): LocalSessionCheckResult = awaitCancellation()
            override suspend fun mayRestore(route: AppRoute) = false
            override fun close() = Unit
        }
        val app = UkkeraRuntime(
            AppDependencies(
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                branchGateway = object : BranchUiGateway {
                    override val configured = true
                    override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
                },
            ),
        ).also { runtime = it }

        compose.setContent { UkkeraApp(app, preferredInitialArea = AppArea.PEOPLE) }
        compose.runOnIdle {
            app.openSignIn(company = false, app.navigator.token())
            CoroutineScope(Dispatchers.Unconfined).launch {
                app.signIn("owner", "synthetic".toCharArray(), app.navigator.token())
            }
        }
        compose.waitUntil(5_000) { app.navigator.state.value.isWorkspace }

        // Open cashier.one detail
        compose.waitUntil(5_000) { compose.onAllNodesWithText("cashier.one").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("cashier.one").onFirst().performClick()

        // Wait until authoritative custodian probe finishes and shows Enable Cash Handling button
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Enable Cash Handling").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(0, compose.onAllNodesWithTag("admin-cash-handling-enabled-badge").fetchSemanticsNodes().size)

        // Tap Enable Cash Handling -> immediately replaced by green Cash Handling Enabled badge
        compose.onNodeWithTag("admin-enable-cash-handling-button").performScrollTo().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("admin-cash-handling-enabled-badge").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Cash Handling Enabled").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithTag("admin-enable-cash-handling-button").fetchSemanticsNodes().size)
        assertEquals(listOf(cashierId), stagedCustodianTargets, "CUSTODIAN_CONFIGURE must execute exactly once")

        // Switch to Arabic and verify localized badge text
        compose.runOnIdle { app.changeLanguage(AppLanguage.ARABIC) }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("التعامل النقدي مفعّل").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("التعامل النقدي مفعّل").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithTag("admin-enable-cash-handling-button").fetchSemanticsNodes().size)

        // Navigate back to employee list and reopen cashier.one -> stays enabled from authoritative read!
        compose.onNodeWithTag("header-back").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("header-back").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithText("cashier.one").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText("cashier.one").onFirst().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("التعامل النقدي مفعّل").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("التعامل النقدي مفعّل").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithTag("admin-enable-cash-handling-button").fetchSemanticsNodes().size)

        // Switch back to EN on reopened detail -> "Cash Handling Enabled" badge still displayed
        compose.runOnIdle { app.changeLanguage(AppLanguage.ENGLISH) }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Cash Handling Enabled").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Cash Handling Enabled").assertIsDisplayed()
        assertEquals(1, stagedCustodianTargets.size, "Reopening must not fire duplicate CUSTODIAN_CONFIGURE")
    }

    /**
     * W19-LT-06: Dismissing the Devices pairing modal after pairing already returned to
     * INSTALLATION_RETAINED must NOT invoke closeFreshDevicePairing() or emit [POS-ADM-032].
     */
    @Test
    fun dismissingDevicesPairingModalAfterPhaseReturnedToRetainedDoesNotClosePairingOrEmitAdm032() {
        val telemetryCodes = mutableListOf<String>()
        previousTelemetry = PosNoticeTelemetry.onNoticeDisplayed
        PosNoticeTelemetry.onNoticeDisplayed = { code, _, _, _ -> if (code != null) telemetryCodes += code }

        val setupController = Wave20FakeSetupController(
            LocalSetupView(
                phase = LocalSetupPhase.INSTALLATION_RETAINED,
                locked = false,
                branchOperatingMode = LocalBranchOperatingMode.TEAM,
                ownerOnboardingCompleted = true,
                lan = LocalSetupLanView(status = LocalSetupLanStatus.LISTENING),
            ),
        )
        val admin = FakePeopleAdminGateway(scope, cashierId)
        val session = object : BranchUiSession {
            override val administration: LocalAdministrationUiGateway = admin
            override val workflows: LocalWorkflowGateway = UnavailableLocalWorkflows
            override val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
            override val display = SessionDisplayContext(
                actorId = ownerId,
                companyId = companyId,
                branchId = branchId,
                actorName = "Owner",
                companyName = "Test Store",
                branchName = "Main Branch",
                allowedAreas = setOf(AppArea.DEVICES),
            )
            override fun isCurrent() = true
            override suspend fun current(): LocalSessionCheckResult = awaitCancellation()
            override suspend fun mayRestore(route: AppRoute) = false
            override fun close() = Unit
        }
        val app = UkkeraRuntime(
            AppDependencies(
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                branchGateway = object : BranchUiGateway {
                    override val configured = true
                    override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
                },
            ),
        ).also { runtime = it }

        compose.setContent { UkkeraApp(app, localSetupController = setupController) }
        compose.runOnIdle {
            app.openSignIn(company = false, app.navigator.token())
            CoroutineScope(Dispatchers.Unconfined).launch {
                app.signIn("owner", "synthetic".toCharArray(), app.navigator.token())
            }
        }
        compose.waitUntil(5_000) { app.navigator.state.value.isWorkspace }

        // Open Pair New Device (LAN) modal -> setupController transitions to FRESH_DEVICE_PAIRING
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Pair New Device (LAN)").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Pair New Device (LAN)").performClick()
        compose.waitUntil(5_000) {
            setupController.state.value.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING
        }

        // Simulate pairing finishing cleanly and returning phase to INSTALLATION_RETAINED
        compose.runOnIdle {
            setupController.simulatePhase(LocalSetupPhase.INSTALLATION_RETAINED)
        }
        compose.waitForIdle()

        // Dismiss the pairing modal via Close -> must NOT call closeFreshDevicePairing() or emit POS-ADM-032
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitForIdle()

        assertEquals(
            0,
            setupController.closeFreshDevicePairingCalls,
            "closeFreshDevicePairing() must NOT be called when phase already returned to INSTALLATION_RETAINED",
        )
        assertFalse(
            telemetryCodes.contains("POS-ADM-032"),
            "Must not emit POS-ADM-032 when dismissing completed pairing modal, got: $telemetryCodes",
        )

        // Contrast check: opening pairing modal and dismissing while STILL in FRESH_DEVICE_PAIRING DOES close it
        compose.onNodeWithText("Pair New Device (LAN)").performClick()
        compose.waitUntil(5_000) {
            setupController.state.value.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING
        }
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitForIdle()
        assertEquals(1, setupController.closeFreshDevicePairingCalls)
    }

    /**
     * Silences the 1-second [POS-CSH-05] flash while Owner Onboarding is active or before the
     * post-onboarding checkout/pending snapshot has settled cleanly.
     */
    @Test
    fun cashierRegisterSilencesPosCsh05DuringOwnerOnboardingAndBeforeSnapshotSettles() {
        val telemetryCodes = mutableListOf<String>()
        previousTelemetry = PosNoticeTelemetry.onNoticeDisplayed
        PosNoticeTelemetry.onNoticeDisplayed = { code, _, _, _ -> if (code != null) telemetryCodes += code }

        val session = object : BranchUiSession {
            override val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
            override val display = SessionDisplayContext(
                actorId = ownerId,
                companyId = companyId,
                branchId = branchId,
                actorName = "Owner",
                companyName = "Test Store",
                branchName = "Main Branch",
                allowedAreas = setOf(AppArea.CASHIER),
            )
            override fun isCurrent() = true
            override suspend fun current(): LocalSessionCheckResult = awaitCancellation()
            override suspend fun mayRestore(route: AppRoute) = false
            override fun close() = Unit
        }
        val app = UkkeraRuntime(
            AppDependencies(
                branchGateway = object : BranchUiGateway {
                    override val configured = true
                    override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
                },
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
            ),
        ).also { runtime = it }

        val token = app.navigator.token()
        val wfController = LocalWorkflowController(app, session, token, CoroutineScope(Dispatchers.Unconfined))
        val regController = LocalCashierRegisterController(app, wfController, CoroutineScope(Dispatchers.Unconfined))

        val onboardingActive = mutableStateOf(true)
        val uiState = mutableStateOf(
            LocalWorkspaceState(
                workflow = LocalWorkflow.CHECKOUT,
                pendingLoaded = true,
                busy = LocalWorkBusy.NONE,
                pending = listOf(
                    LocalPendingOperation(OperationId.random(), LocalAction.DRAWER_CONFIGURE, LocalText("Drawer", "درج")),
                ),
            ),
        )

        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ENGLISH,
                LocalLayoutDirection provides AppLanguage.ENGLISH.direction,
                LocalOwnerOnboardingActive provides onboardingActive.value,
            ) {
                PosTheme {
                    Box(Modifier.size(1100.dp, 760.dp)) {
                        LocalCashierRegisterScreen(
                            runtime = app,
                            controller = wfController,
                            registerController = regController,
                            state = uiState.value,
                            token = token,
                            onOpenAdvanced = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        // 1. While Owner Onboarding Wizard is active, transient setup ops must NOT flash POS-CSH-05
        assertFalse(telemetryCodes.contains(PosUiNoticeCodes.CSH_PENDING_BANNER))
        assertEquals(0, compose.onAllNodesWithText("Resolve now").fetchSemanticsNodes().size)

        // 2. Right as Onboarding finishes and Checkout starts refreshing (working=true), still NO flash
        compose.runOnIdle {
            onboardingActive.value = false
            uiState.value = uiState.value.copy(busy = LocalWorkBusy.READING)
        }
        compose.waitForIdle()
        assertFalse(telemetryCodes.contains(PosUiNoticeCodes.CSH_PENDING_BANNER))
        assertEquals(0, compose.onAllNodesWithText("Resolve now").fetchSemanticsNodes().size)

        // 3. Once post-onboarding refresh settles cleanly with empty pending, still ZERO flash
        compose.runOnIdle {
            uiState.value = uiState.value.copy(busy = LocalWorkBusy.NONE, pendingLoaded = true, pending = emptyList())
        }
        compose.waitForIdle()
        assertFalse(telemetryCodes.contains(PosUiNoticeCodes.CSH_PENDING_BANNER))

        // 4. Genuine stuck operation after settle DOES surface Resolve now + POS-CSH-05
        compose.runOnIdle {
            uiState.value = uiState.value.copy(
                pending = listOf(
                    LocalPendingOperation(OperationId.random(), LocalAction.SALE_FINALIZE, LocalText("Sale", "بيع"), submitAllowed = true),
                ),
            )
        }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("Resolve now").fetchSemanticsNodes().isNotEmpty())
        assertTrue(telemetryCodes.contains(PosUiNoticeCodes.CSH_PENDING_BANNER))

        regController.close()
        wfController.close()
    }

    /**
     * Verifies exact EN/AR key parity for all composeResources string files including Wave 20 keys.
     */
    @Test
    fun composeStringResourcesMaintainExactEnArParityForWave20Keys() {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        var dir: File? = cwd
        var valuesDir: File? = null
        while (dir != null) {
            val candidateA = File(dir, "ui/app/src/commonMain/composeResources/values")
            val candidateB = File(dir, "apps/pos/ui/app/src/commonMain/composeResources/values")
            if (candidateA.isDirectory) {
                valuesDir = candidateA
                break
            }
            if (candidateB.isDirectory) {
                valuesDir = candidateB
                break
            }
            dir = dir.parentFile
        }
        val resolvedDir = requireNotNull(valuesDir) { "Could not locate composeResources/values from $cwd" }
        val xmlFiles = resolvedDir.listFiles { f -> f.isFile && f.name.endsWith(".xml") }?.sortedBy { it.name }.orEmpty()
        assertTrue(xmlFiles.isNotEmpty())

        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            isXIncludeAware = false
            isExpandEntityReferences = false
        }
        val entries = LinkedHashMap<String, String>()
        for (xmlFile in xmlFiles) {
            val doc = factory.newDocumentBuilder().parse(xmlFile)
            val nodes = doc.getElementsByTagName("string")
            for (i in 0 until nodes.length) {
                val node = nodes.item(i)
                val name = node.attributes?.getNamedItem("name")?.nodeValue ?: continue
                entries[name] = node.textContent ?: ""
            }
        }

        // Exact Wave 20 keys exist in both EN and AR
        assertEquals("Cash Handling Enabled", entries["pos_w20_admin_cash_handling_enabled_badge_en"])
        assertEquals("التعامل النقدي مفعّل", entries["pos_w20_admin_cash_handling_enabled_badge_ar"])
        assertTrue(!entries["pos_w20_admin_cash_handling_checking_en"].isNullOrBlank())
        assertTrue(!entries["pos_w20_admin_cash_handling_checking_ar"].isNullOrBlank())

        // 100% EN/AR pair parity across every string file
        val missingPairs = mutableListOf<String>()
        for (key in entries.keys) {
            if (key.endsWith("_en") && (key.removeSuffix("_en") + "_ar") !in entries) {
                missingPairs += "Missing _ar for $key"
            }
            if (key.endsWith("_ar") && (key.removeSuffix("_ar") + "_en") !in entries) {
                missingPairs += "Missing _en for $key"
            }
        }
        assertTrue(missingPairs.isEmpty(), "Mismatched EN/AR pairs: $missingPairs")
    }

    private class FakePeopleAdminGateway(
        private val scope: BranchScope,
        private val cashierId: DomainId,
    ) : LocalAdministrationUiGateway {
        override val configured: Boolean = true
        private val summary = LocalAccountSummary(
            actorId = cashierId,
            login = LocalLoginIdentifier("cashier.one"),
            enabled = true,
            credentialPresent = true,
            accountRevision = Revision(1),
            credentialRevision = Revision(1),
            policyRevision = Revision(1),
            configurationRevision = Revision(1),
            activeSessionCount = 0,
        )

        override suspend fun read(query: LocalAdministrationQuery): LocalAdministrationReadResult =
            LocalAdministrationReadResult.Available(
                LocalAdministrationView(
                    scope = scope,
                    directory = query.directory,
                    snapshot = PayloadDigest("2".repeat(64)),
                    accounts = if (query.directory == LocalAdministrationDirectory.ACCOUNTS) listOf(summary) else emptyList(),
                    devices = emptyList(),
                    accountDetail = if (query.directory == LocalAdministrationDirectory.ACCOUNTS && query.targetId == cashierId) {
                        LocalAccountAdministrationDetail(
                            account = summary,
                            policy = ActivatedLocalPolicy(
                                scope = scope,
                                actorId = cashierId,
                                revision = Revision(1),
                                grants = listOf(
                                    PermissionGrant(
                                        permission = Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM),
                                        scope = scope,
                                        effect = GrantEffect.ALLOW,
                                    ),
                                ),
                                sessionPolicy = LocalSessionPolicy(1),
                                throttlePolicy = ThrottlePolicy(),
                            ),
                            tokenPolicy = LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                            sessions = emptyList(),
                        )
                    } else null,
                    next = null,
                ),
            )

        override suspend fun pending(): LocalAdministrationPendingResult = LocalAdministrationPendingResult.Available(null)
        override suspend fun prepare(command: LocalAdministrationCommand): LocalAdministrationResult =
            LocalAdministrationResult.NotPrepared(LocalServiceProblem.UNAVAILABLE)
        override suspend fun submit(requestId: DomainId, newPassword: CharArray?): LocalAdministrationResult {
            newPassword?.fill('\u0000')
            return LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE)
        }
        override suspend fun lookup(requestId: DomainId): LocalAdministrationResult =
            LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE)
        override suspend fun cancel(requestId: DomainId): LocalAdministrationResult =
            LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE)
        override suspend fun acknowledge(requestId: DomainId): Boolean = false
    }

    private class Wave20FakeSetupController(initial: LocalSetupView) : LocalSetupController {
        private val mutableState = MutableStateFlow(initial)
        override val state: StateFlow<LocalSetupView> = mutableState.asStateFlow()
        var closeFreshDevicePairingCalls: Int = 0
            private set
        var closeDeviceAdmissionsCalls: Int = 0
            private set

        fun simulatePhase(phase: LocalSetupPhase) {
            mutableState.update { it.copy(phase = phase, work = null) }
        }

        override fun openFreshDevicePairing() {
            mutableState.update { it.copy(phase = LocalSetupPhase.FRESH_DEVICE_PAIRING, work = null) }
        }

        override fun closeFreshDevicePairing() {
            closeFreshDevicePairingCalls++
            if (mutableState.value.phase != LocalSetupPhase.FRESH_DEVICE_PAIRING) {
                PosNoticeTelemetry.onNoticeDisplayed?.invoke("POS-ADM-032", "WARN", "setup.pairing", "")
            } else {
                mutableState.update { it.copy(phase = LocalSetupPhase.INSTALLATION_RETAINED, work = null) }
            }
        }

        override fun openDeviceAdmissions() {
            mutableState.update { it.copy(phase = LocalSetupPhase.DEVICE_ADMISSION, work = null) }
        }

        override fun closeDeviceAdmissions() {
            closeDeviceAdmissionsCalls++
            if (mutableState.value.phase != LocalSetupPhase.DEVICE_ADMISSION) {
                PosNoticeTelemetry.onNoticeDisplayed?.invoke("POS-ADM-032", "WARN", "setup.admissions", "")
            } else {
                mutableState.update { it.copy(phase = LocalSetupPhase.INSTALLATION_RETAINED, work = null) }
            }
        }

        override fun chooseNewLocalCompany() {}
        override fun inspectOriginalCompany() {}
        override fun resumeOriginalCompany() {}
        override fun inspectOriginalInstallation() {}
        override fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput) {}
        override fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray) {
            installerSecret.fill('\u0000')
            headSecret.fill('\u0000')
        }
        override fun prepareOriginalBranch(branchName: String) {}
        override fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray) {
            installerSecret.fill('\u0000')
        }
        override fun prepareOriginalNativeTarget() {}
        override fun openOriginalFirstAccount() {}
        override fun prepareFirstAccount(input: LocalSetupFirstAccountInput) {}
        override fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray) {
            headSecret.fill('\u0000')
            employeePassword.fill('\u0000')
        }
        override fun resumeOriginalInstallationAcknowledgement() {}
        override fun refreshOriginalStatus() {}
        override fun lockPresentation() {}
        override fun resumePresentation() {}
    }
}
