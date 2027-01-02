@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.ukkera.pos.app

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.training.TrainingSandboxTestTags
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.security.BranchRolePolicyComposerV1
import com.ukkera.pos.security.BranchRoleTemplateDefaultsV1
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalAccountAdministrationDetail
import com.ukkera.pos.security.LocalAccountSummary
import com.ukkera.pos.security.LocalAdministrationCommand
import com.ukkera.pos.security.LocalAdministrationQuery
import com.ukkera.pos.security.LocalAdministrationReadResult
import com.ukkera.pos.security.LocalAdministrationView
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalTokenPolicy
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Wave 19 flagship visual verification suite.
 *
 * Verifies the Wave 19 UX overhaul (instant Training Sandbox + Intro + Simulated Pairing,
 * Staff Directory tappable PosListCards without raw "Open" buttons, Standalone Employee Detail
 * with single top-bar Back icon and grouped permissions grid, and Arabic RTL parity).
 *
 * Writes PNGs strictly when `-Dukkera.wave19.screenshotDir=<dir>` is provided (never inside git).
 */
class Wave19VisualVerificationTest {
    private fun screenshotDir(): File? {
        val raw = (System.getenv("UKKERA_WAVE19_SCREENSHOT_DIR")
            ?: System.getProperty("ukkera.wave19.screenshotDir"))?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return File(raw).also { it.mkdirs() }
    }

    private fun ComposeUiTest.captureIfRequested(dir: File?, fileName: String) {
        if (dir == null) return
        waitForIdle()
        val img = onAllNodes(isRoot()).onFirst().captureToImage().toAwtImage()
        val out = File(dir, fileName)
        ImageIO.write(img, "png", out)
        assertTrue(out.isFile && out.length() > 1024L, "Captured PNG $fileName must be non-empty")
    }

    @Test
    fun wave19FlagshipTrainingAndStaffDetailBilingualScreenshots() {
        val dir = screenshotDir()
        val viewports = listOf(
            Triple("desktop", 1440, 900),
            Triple("phone", 412, 915),
        )
        val languages = listOf(
            AppLanguage.ENGLISH to "en",
            AppLanguage.ARABIC to "ar",
        )

        for ((vpName, width, height) in viewports) {
            for ((lang, suffix) in languages) {
                val isEn = lang == AppLanguage.ENGLISH
                // 1. Instant Simulated Training Sandbox + Intro + Simulated Pairing modal
                runDesktopComposeUiTest(width = width, height = height) {
                    val rt = UkkeraRuntime(
                        AppDependencies(platform = PlatformCapabilities(if (vpName == "phone") PlatformFamily.ANDROID else PlatformFamily.DESKTOP)),
                    )
                    try {
                        runOnUiThread {
                            rt.changeLanguage(lang)
                            rt.openTraining(company = false, token = rt.navigator.token())
                        }
                        setContent { UkkeraApp(rt) }
                        waitForIdle()
                        waitUntil(timeoutMillis = 5_000L) {
                            onAllNodesWithTag(TrainingSandboxTestTags.INTRO_MODAL).fetchSemanticsNodes().isNotEmpty()
                        }
                        captureIfRequested(dir, "w19_${vpName}_01_training_sandbox_${suffix}.png")

                        if (vpName == "desktop") {
                            onNodeWithTag(TrainingSandboxTestTags.INTRO_SIMULATE_PAIRING).performClick()
                            waitUntil(timeoutMillis = 5_000L) {
                                onAllNodesWithTag(TrainingSandboxTestTags.PAIRING_MODAL).fetchSemanticsNodes().isNotEmpty()
                            }
                            captureIfRequested(dir, "w19_${vpName}_02_training_pairing_modal_${suffix}.png")
                        }
                    } finally {
                        runOnUiThread { rt.close() }
                    }
                }

                // 2. Staff Directory (tappable PosListCards) -> Standalone Employee Detail (single top-bar Back + GroupedPermissionsToggleGrid)
                runDesktopComposeUiTest(width = width, height = height) {
                    val orgId = DomainId("79000000-0000-4000-8000-000000000001")
                    val companyId = DomainId("79000000-0000-4000-8000-000000000002")
                    val branchId = DomainId("79000000-0000-4000-8000-000000000003")
                    val scope = BranchScope(orgId, companyId, branchId)
                    val ownerId = DomainId("79000000-0000-4000-8000-000000000010")
                    val cashierId = DomainId("79000000-0000-4000-8000-000000000021")
                    val supervisorId = DomainId("79000000-0000-4000-8000-000000000022")
                    val cashier = LocalAccountSummary(
                        actorId = cashierId,
                        login = LocalLoginIdentifier("mona.cashier"),
                        enabled = true,
                        credentialPresent = true,
                        accountRevision = Revision(2),
                        credentialRevision = Revision(1),
                        policyRevision = Revision(3),
                        configurationRevision = Revision(1),
                        activeSessionCount = 1,
                    )
                    val supervisor = LocalAccountSummary(
                        actorId = supervisorId,
                        login = LocalLoginIdentifier("karim.manager"),
                        enabled = true,
                        credentialPresent = true,
                        accountRevision = Revision(4),
                        credentialRevision = Revision(1),
                        policyRevision = Revision(2),
                        configurationRevision = Revision(1),
                        activeSessionCount = 0,
                    )
                    val managerTemplate = BranchRoleTemplateDefaultsV1.branchManagerTemplate(
                        templateId = DomainId("79000000-0000-4000-8000-000000000099"),
                        currency = Currency.EGP,
                    )
                    val cashierTemplate = BranchRoleTemplateDefaultsV1.cashierTemplate(
                        templateId = DomainId("79000000-0000-4000-8000-000000000098"),
                        currency = Currency.EGP,
                    )
                    val cashierPolicy = BranchRolePolicyComposerV1.composeNextPolicy(
                        scope = scope,
                        actorId = cashierId,
                        previousPolicyRevision = Revision(2),
                        roleTemplate = cashierTemplate,
                        revokedPermissions = emptySet(),
                        throttlePolicy = ThrottlePolicy(),
                        employeeCreationConfiguration = null,
                    )
                    val roleLane = object : LocalRoleTemplatesAndPoliciesUiGateway {
                        override val configured = true
                        override suspend fun listTemplates(
                            includeArchived: Boolean,
                            after: DomainId?,
                            limit: Int,
                        ): LocalRoleTemplateListResult =
                            LocalRoleTemplateListResult.Available(listOf(cashierTemplate, managerTemplate))
                        override suspend fun upsertTemplate(
                            operationId: OperationId,
                            template: com.ukkera.pos.security.BranchRoleTemplateV1,
                            expectedRevision: Revision?,
                        ): LocalRoleTemplateWriteResult = error("unused")
                        override suspend fun archiveTemplate(
                            operationId: OperationId,
                            templateId: DomainId,
                            expectedRevision: Revision,
                        ): LocalRoleTemplateWriteResult = error("unused")
                        override suspend fun updateEmployeePolicy(
                            requestId: DomainId,
                            nextPolicy: com.ukkera.pos.security.ActivatedLocalPolicy,
                        ): LocalEmployeePolicyUpdateResult = error("unused")
                    }
                    val adminGw = object : LocalAdministrationUiGateway {
                        override val configured = true
                        override val roleTemplatesAndPolicies: LocalRoleTemplatesAndPoliciesUiGateway = roleLane
                        override suspend fun read(query: LocalAdministrationQuery): LocalAdministrationReadResult =
                            LocalAdministrationReadResult.Available(
                                LocalAdministrationView(
                                    scope = scope,
                                    directory = query.directory,
                                    snapshot = PayloadDigest("a".repeat(64)),
                                    accounts = listOf(cashier, supervisor),
                                    devices = emptyList(),
                                    accountDetail = if (query.targetId == cashierId) {
                                        LocalAccountAdministrationDetail(
                                            account = cashier,
                                            policy = cashierPolicy,
                                            tokenPolicy = LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                                            sessions = emptyList(),
                                        )
                                    } else null,
                                    next = null,
                                ),
                            )
                        override suspend fun pending() = LocalAdministrationPendingResult.Available(null)
                        override suspend fun prepare(command: LocalAdministrationCommand) = error("unused")
                        override suspend fun submit(requestId: DomainId, newPassword: CharArray?) = error("unused")
                        override suspend fun lookup(requestId: DomainId) = error("unused")
                        override suspend fun cancel(requestId: DomainId) = error("unused")
                        override suspend fun acknowledge(requestId: DomainId) = error("unused")
                    }
                    val session = object : BranchUiSession {
                        override val administration: LocalAdministrationUiGateway = adminGw
                        override val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
                        override val display = SessionDisplayContext(
                            ownerId, companyId, branchId,
                            if (isEn) "Store Owner" else "مالك المتجر",
                            if (isEn) "Ukkera Market" else "سوق أوكيرا",
                            if (isEn) "Downtown Branch" else "فرع وسط البلد",
                            setOf(AppArea.PEOPLE, AppArea.CASHIER, AppArea.STOCK, AppArea.CATALOG, AppArea.REPORTS, AppArea.SETUP),
                        )
                        override fun isCurrent() = true
                        override suspend fun current(): LocalSessionCheckResult = awaitCancellation()
                        override suspend fun mayRestore(route: AppRoute) = false
                        override fun close() = Unit
                    }
                    val rt = UkkeraRuntime(
                        AppDependencies(
                            platform = PlatformCapabilities(if (vpName == "phone") PlatformFamily.ANDROID else PlatformFamily.DESKTOP),
                            branchGateway = object : BranchUiGateway {
                                override val configured = true
                                override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                                    SignInResult.Authenticated(session)
                            },
                        ),
                    )
                    try {
                        runOnUiThread {
                            rt.changeLanguage(lang)
                            rt.openSignIn(false, rt.navigator.token())
                            CoroutineScope(Dispatchers.Unconfined).launch {
                                rt.signIn("owner", "synthetic".toCharArray(), rt.navigator.token())
                            }
                        }
                        setContent { UkkeraApp(rt) }
                        waitUntil(timeoutMillis = 5_000L) { rt.navigator.state.value.isWorkspace }
                        runOnUiThread { rt.selectPrimaryArea(AppArea.PEOPLE, rt.navigator.token()) }
                        waitUntil(timeoutMillis = 5_000L) {
                            onAllNodesWithText("mona.cashier", substring = true).fetchSemanticsNodes().isNotEmpty()
                        }
                        // Verify raw "Open employee" / "فتح الموظف" buttons are completely gone!
                        assertEquals(0, onAllNodesWithText("Open employee").fetchSemanticsNodes().size)
                        assertEquals(0, onAllNodesWithText("فتح الموظف").fetchSemanticsNodes().size)
                        captureIfRequested(dir, "w19_${vpName}_03_staff_directory_cards_${suffix}.png")

                        // Tap the card directly to open Standalone Employee Detail (single top-bar Back icon)
                        onAllNodesWithText("mona.cashier", substring = true).onFirst().performClick()
                        waitUntil(timeoutMillis = 5_000L) {
                            onAllNodesWithTag("header-back").fetchSemanticsNodes().isNotEmpty()
                        }
                        // Verify no stacked inline "Back to employees" banner exists
                        assertEquals(0, onAllNodesWithText("Back to employees").fetchSemanticsNodes().size)
                        assertEquals(0, onAllNodesWithText("العودة إلى الموظفين").fetchSemanticsNodes().size)
                        captureIfRequested(dir, "w19_${vpName}_04_employee_detail_grouped_${suffix}.png")
                    } finally {
                        runOnUiThread { rt.close() }
                    }
                }
            }
        }
    }
}
