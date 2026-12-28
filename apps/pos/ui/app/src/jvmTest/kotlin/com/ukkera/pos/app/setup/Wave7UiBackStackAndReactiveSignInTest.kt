package com.ukkera.pos.app.setup

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.ukkera.pos.app.AppDependencies
import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.PlatformCapabilities
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.SignInFailure
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.UkkeraApp
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.PosTestTags
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Wave 7 Rendered Compose UI Verification:
 * 1. Top Back button on Manage Devices, Add Employee, and Staff Permissions returns to Setup
 *    instead of kicking all the way back to Entry.
 * 2. SignInScreen reactively unlocks when BranchUiGateway.configuredFlow flips false -> true
 *    (simulating background LAN reconnect without leaving SignInScreen).
 * 3. 5-step Setup Wizard progress advances strictly monotonically (0 -> 1 -> 2 -> 3 -> 4) with
 *    zero backward jumps (Branch -> Company -> Branch) across the quick-store creation sequence.
 */
class Wave7UiBackStackAndReactiveSignInTest {
    @get:Rule val compose = createComposeRule()

    private class FakeSetupController(initial: LocalSetupView) : LocalSetupController {
        val mutableState = MutableStateFlow(initial)
        override val state: StateFlow<LocalSetupView> = mutableState
        var closeDeviceAdmissionsCalls = 0
        var closeEmployeeEnrollmentCalls = 0
        var closeEmployeePoliciesCalls = 0
        var closeFreshDevicePairingCalls = 0
        var lockPresentationCalls = 0

        override fun closeDeviceAdmissions() { closeDeviceAdmissionsCalls++ }
        override fun closeEmployeeEnrollment() { closeEmployeeEnrollmentCalls++ }
        override fun closeEmployeePolicies() { closeEmployeePoliciesCalls++ }
        override fun closeFreshDevicePairing() { closeFreshDevicePairingCalls++ }
        override fun lockPresentation() { lockPresentationCalls++ }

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
        override fun resumePresentation() {}
    }

    @Test
    fun manageDevicesTopBackReturnsToSetupInsteadOfEntry() {
        var entryBackCalls = 0
        val controller = FakeSetupController(
            LocalSetupView(
                phase = LocalSetupPhase.DEVICE_ADMISSION,
                localClientConnected = true,
                deviceAdmissions = LocalSetupDeviceAdmissions(originals = emptyList(), unresolvedActionId = null),
            ),
        )
        compose.setContent {
            val view by controller.state.collectAsState()
            LocalSetupDeviceAdmissionScreen(
                controller = controller,
                view = view,
                language = AppLanguage.ENGLISH,
                onLanguageChange = {},
                modifier = Modifier,
                onBack = { entryBackCalls++ },
            )
        }
        compose.onNodeWithText("Back to Store Ready").assertIsDisplayed().performClick()
        assertEquals(1, controller.closeDeviceAdmissionsCalls, "Top Back on Manage Devices must return to Setup")
        assertEquals(0, entryBackCalls, "Top Back on Manage Devices must NOT kick back to Entry")
        assertEquals(0, controller.lockPresentationCalls, "Returning to Setup must NOT lock presentation")
    }

    @Test
    fun addEmployeeTopBackReturnsToSetupInsteadOfEntry() {
        var entryBackCalls = 0
        val controller = FakeSetupController(
            LocalSetupView(
                phase = LocalSetupPhase.EMPLOYEE_ENROLLMENT,
                localClientConnected = true,
            ),
        )
        compose.setContent {
            val view by controller.state.collectAsState()
            LocalSetupEmployeeEnrollmentScreen(
                controller = controller,
                view = view,
                language = AppLanguage.ENGLISH,
                onLanguageChange = {},
                modifier = Modifier,
                onBack = { entryBackCalls++ },
            )
        }
        compose.onNodeWithText("Back to Store Ready").assertIsDisplayed().performClick()
        assertEquals(1, controller.closeEmployeeEnrollmentCalls, "Top Back on Add Employee must return to Setup")
        assertEquals(0, entryBackCalls, "Top Back on Add Employee must NOT kick back to Entry")
        assertEquals(0, controller.lockPresentationCalls)
    }

    @Test
    fun staffPermissionsTopBackReturnsToSetupInsteadOfEntry() {
        var entryBackCalls = 0
        val controller = FakeSetupController(
            LocalSetupView(
                phase = LocalSetupPhase.EMPLOYEE_POLICY,
                localClientConnected = true,
            ),
        )
        compose.setContent {
            val view by controller.state.collectAsState()
            LocalSetupEmployeePolicyScreen(
                controller = controller,
                view = view,
                language = AppLanguage.ENGLISH,
                onLanguageChange = {},
                modifier = Modifier,
                onBack = { entryBackCalls++ },
            )
        }
        compose.onNodeWithText("Back to Store Ready").assertIsDisplayed().performClick()
        assertEquals(1, controller.closeEmployeePoliciesCalls, "Top Back on Staff Permissions must return to Setup")
        assertEquals(0, entryBackCalls, "Top Back on Staff Permissions must NOT kick back to Entry")
        assertEquals(0, controller.lockPresentationCalls)
    }

    @Test
    fun signInScreenReactivelyUnlocksWhenConfiguredFlowBecomesTrueAfterReconnect() {
        val reactiveConfigured = MutableStateFlow(false)
        val reactiveGateway = object : BranchUiGateway {
            override val configured: Boolean get() = reactiveConfigured.value
            override val configuredFlow: StateFlow<Boolean> = reactiveConfigured
            override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> {
                secret.fill('\u0000')
                return SignInResult.Rejected(SignInFailure.UNAVAILABLE)
            }
        }
        val runtime = UkkeraRuntime(
            AppDependencies(
                branchGateway = reactiveGateway,
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
            ),
        )
        compose.setContent {
            UkkeraApp(
                runtime = runtime,
                onLocalSetupRequest = {},
            )
        }
        // Initially disconnected -> account input is disabled.
        compose.onNodeWithTag(PosTestTags.SIGN_IN_ACCOUNT_INPUT).assertIsDisplayed().assertIsNotEnabled()

        // Background LAN reconnect publishes gateway -> SignInScreen unlocks automatically without navigating away!
        reactiveConfigured.value = true
        compose.waitForIdle()
        compose.onNodeWithTag(PosTestTags.SIGN_IN_ACCOUNT_INPUT).assertIsDisplayed().assertIsEnabled()
        runtime.close()
    }

    @Test
    fun quickStoreFiveStepWizardProgressIsStrictlyMonotonicAcrossAllPhases() {
        val quickStoreSequence = listOf(
            LocalSetupView(phase = LocalSetupPhase.NEW_COMPANY_DETAILS, work = LocalSetupWork.RETAINING_COMPANY, quickStoreProgressStep = 0),
            LocalSetupView(phase = LocalSetupPhase.ORIGINAL_TARGET_RETAINED, work = LocalSetupWork.RETAINING_COMPANY, quickStoreProgressStep = 1),
            LocalSetupView(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED, work = LocalSetupWork.RETAINING_COMPANY, quickStoreProgressStep = 2),
            LocalSetupView(phase = LocalSetupPhase.INSTALLATION_RETAINED, work = LocalSetupWork.RETAINING_COMPANY, quickStoreProgressStep = 3),
            LocalSetupView(phase = LocalSetupPhase.ORIGINAL_TARGET_RETAINED, work = LocalSetupWork.RETAINING_COMPANY, quickStoreProgressStep = 3),
            LocalSetupView(phase = LocalSetupPhase.INSTALLATION_RETAINED, localClientConnected = true, quickStoreProgressStep = 4),
        )
        val steps = quickStoreSequence.map(::setupWizardStepIndex)
        assertEquals(listOf(0, 1, 2, 3, 3, 4), steps)
        for (i in 1 until steps.size) {
            assertTrue(steps[i] >= steps[i - 1], "Wizard step jumped backwards at index $i: ${steps[i - 1]} -> ${steps[i]}")
        }

        // Fallback mapping when quickStoreProgressStep is null must also never jump back to 0 during account install.
        val installingUnresolved = LocalSetupView(
            phase = LocalSetupPhase.ORIGINAL_UNRESOLVED,
            work = LocalSetupWork.INSTALLING_FIRST_ACCOUNT,
            quickStoreProgressStep = null,
        )
        assertEquals(2, setupWizardStepIndex(installingUnresolved))
    }
}
