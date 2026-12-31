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
import com.ukkera.pos.app.gateway.setup.defaultActionsForRolePreset
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.app.setup.LocalSelfRegistrationStatus
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupQuickBranchInput
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.database.DesktopSelfOwnedMasterDiagnostics
import com.ukkera.pos.database.DesktopSelfOwnedMasterNativeOwner
import com.ukkera.pos.database.DesktopSelfOwnedMasterServiceFactory
import com.ukkera.pos.security.DesktopMasterClientJournalCustody
import com.ukkera.pos.security.DesktopSelfOwnedEnrollmentSource
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Wave 16 Track W16-D Regression Suite:
 *
 * 1. Zero `[POS-CSH-05]` Owner Sign-In Flash:
 *    - Approving a Cashier while Owner is signed out queues custodian setup.
 *    - Signing in as Owner reconciles the queued Cashier SYNCHRONOUSLY before `signIn()` returns.
 *    - With ZERO `delay()` after `signIn()` returns `Authenticated`, `pendingCashCustodianActorIds()`
 *      is ALREADY empty, `ownerSession.workflows.pending()` has 0 pending operations, and the
 *      newly approved Cashier immediately sees `CASH_OPEN`.
 * 2. Instant Custodian Provisioning While Owner Session Is Active:
 *    - Approving a Cashier while an authorized Owner `BranchUiSession` IS active configures the
 *      Cashier's custodian record BEFORE approval settles (`work == null` and `status == APPROVED`),
 *      leaving 0 queued actors and 0 pending ops on the Owner session.
 * 3. Plain-Language Copy Cleanup in `LocalCashWorkflow`:
 *    - Verifies updated EN/AR labels for cash shift, drawer availability, and non-sale cash actions.
 */
class Wave16SetupCustodianAndZeroFlashTest {
    private val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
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

    private suspend fun StoreStack.createQuickStore(ownerLogin: String) {
        coordinator.createStoreWithSingleOwner(
            LocalSetupQuickBranchInput(
                branchName = "Wave16 Zero-Flash Market",
                businessType = LocalBusinessType.SUPERMARKET,
                currencyCode = "SAR",
                taxRatePercent = "15",
                ownerDisplayName = "Owner Wave16",
                ownerLogin = ownerLogin,
                protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
            ),
            ownerPassword.toCharArray(),
        )
        val created = coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "createStoreWithSingleOwner")
        assertNull(created.problem)
        assertTrue(created.localClientConnected)
    }

    private suspend fun StoreStack.submitAndApproveCashier(login: String, displayName: String) {
        val cashierActions = defaultActionsForRolePreset(LocalEmployeeRolePreset.CASHIER)
        coordinator.submitClientEmployeeRegistration(
            displayName = displayName,
            login = login,
            password = cashierPassword.toCharArray(),
            requestedRole = LocalEmployeeRolePreset.CASHIER,
            requestedActions = cashierActions,
            sourceDeviceName = "Front Counter",
        )
        val pendingView = withTimeoutOrNull(30_000L) {
            coordinator.state.first { view ->
                view.pendingEmployeeRegistrations.any {
                    it.login == login && it.status == LocalSelfRegistrationStatus.PENDING
                }
            }
        } ?: fail("Pending self-registration for $login did not appear")
        val pendingReg = pendingView.pendingEmployeeRegistrations.first { it.login == login }

        coordinator.approvePendingEmployeeRegistration(pendingReg.requestId, cashierActions)
        withTimeoutOrNull(60_000L) {
            coordinator.state.first { view ->
                view.work == null && view.pendingEmployeeRegistrations.any {
                    it.requestId == pendingReg.requestId && it.status == LocalSelfRegistrationStatus.APPROVED
                }
            }
        } ?: fail("approvePendingEmployeeRegistration for $login did not reach APPROVED")
    }

    @Test
    fun ownerSignInReconcilesQueuedCashierSynchronouslyWithZeroPendingOpsAndZeroFlash(): Unit = runBlocking {
        val stack = openLiveMasterStack(".wave16-zero-flash-")
        try {
            stack.createQuickStore("owner.w16a")

            // 1. Approve a Cashier while Owner is signed out -> safely queued for Owner sign-in.
            stack.submitAndApproveCashier("cashier.w16a", "Cashier ZeroFlash")
            assertTrue(
                stack.coordinator.pendingCashCustodianActorIds().isNotEmpty(),
                "Cashier approved while Owner is signed out must be queued for custodian reconciliation",
            )

            // 2. Owner signs in -> reconciliation MUST finish BEFORE signIn() returns Authenticated!
            val ownerSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("owner.w16a", ownerPassword.toCharArray()),
            ).session
            try {
                // ZERO delay() here: proves [POS-CSH-05] cannot flash on the first Cashier frame!
                assertTrue(
                    stack.coordinator.pendingCashCustodianActorIds().isEmpty(),
                    "pendingCashCustodianActorIds() must ALREADY be empty immediately upon Owner signIn() returning",
                )
                val ownerPending = assertIs<LocalPendingResult.Available>(ownerSession.workflows.pending())
                assertTrue(
                    ownerPending.operations.isEmpty(),
                    "ownerSession.workflows.pending() must have 0 pending operations immediately after signIn(), got: ${ownerPending.operations.map { it.action }}",
                )

                // Plain-language copy check on LocalCashWorkflow (custodian + available drawer).
                val cashPage = assertIs<LocalReadResult.Available>(
                    ownerSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
                ).page
                val custodianRecord = assertNotNull(
                    cashPage.records.firstOrNull { it.reference.kind == LocalRecordKind.CUSTODIAN },
                )
                assertEquals("Cash shift", custodianRecord.title.english)
                assertEquals("الوردية النقدية", custodianRecord.title.arabic)
                val drawerRecord = assertNotNull(
                    cashPage.records.firstOrNull { it.reference.kind == LocalRecordKind.DRAWER },
                )
                assertEquals("Available", drawerRecord.status?.english)
                assertEquals("متاح", drawerRecord.status?.arabic)
            } finally {
                ownerSession.logout()
            }

            // 3. Newly approved Cashier signs in -> immediately sees CASH_OPEN!
            val cashierSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("cashier.w16a", cashierPassword.toCharArray()),
            ).session
            try {
                val cashierCashPage = assertIs<LocalReadResult.Available>(
                    cashierSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
                ).page
                assertNotNull(
                    cashierCashPage.forms.firstOrNull { it.action == LocalAction.CASH_OPEN },
                    "Newly approved Cashier must immediately see CASH_OPEN after synchronous Owner sign-in reconciliation",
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
    fun approvingCashierWhileOwnerSessionActiveConfiguresCustodianBeforeApprovalReturns(): Unit = runBlocking {
        val stack = openLiveMasterStack(".wave16-instant-approve-")
        try {
            stack.createQuickStore("owner.w16b")

            // 1. Owner is ALREADY signed in (in-app Staff & Devices approval flow).
            val ownerSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("owner.w16b", ownerPassword.toCharArray()),
            ).session
            try {
                // 2. Approve Cashier while Owner session is active.
                stack.submitAndApproveCashier("cashier.w16b", "Cashier Instant")

                // ZERO delay() after approval settles: custodian is ALREADY provisioned!
                assertTrue(
                    stack.coordinator.pendingCashCustodianActorIds().isEmpty(),
                    "Approving Cashier while Owner session is active must provision custodian BEFORE approval returns",
                )
                val ownerPending = assertIs<LocalPendingResult.Available>(ownerSession.workflows.pending())
                assertTrue(
                    ownerPending.operations.isEmpty(),
                    "Owner session must have 0 pending operations after immediate approval custodian provisioning",
                )
            } finally {
                ownerSession.logout()
            }

            // 3. Cashier signs in immediately (without Owner signing in again) -> sees CASH_OPEN and can open shift!
            val cashierSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("cashier.w16b", cashierPassword.toCharArray()),
            ).session
            try {
                val cashierCashPage = assertIs<LocalReadResult.Available>(
                    cashierSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
                ).page
                val openForm = assertNotNull(
                    cashierCashPage.forms.firstOrNull { it.action == LocalAction.CASH_OPEN },
                    "Cashier approved while Owner was signed in must immediately see CASH_OPEN",
                )
                val scalars = openForm.fields.filterIsInstance<LocalFormField.Scalar>()
                val drawerChoice = assertNotNull(
                    scalars.firstOrNull { it.field == LocalField.DRAWER_ID }?.references?.firstOrNull(),
                )
                val custRev = assertNotNull(
                    scalars.firstOrNull { it.field == LocalField.EXPECTED_CUSTODIAN_REVISION }?.initialValue,
                )
                val nowIso = UtcInstant(Clock.System.now()).canonicalString()
                val staged = assertIs<LocalStageResult.Staged>(
                    cashierSession.workflows.stage(
                        LocalCommandIntent(
                            operationId = OperationId.random(),
                            action = LocalAction.CASH_OPEN,
                            formVersion = openForm.version,
                            reference = null,
                            values = listOf(
                                LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(DomainId.random())),
                                LocalScalarInput(LocalField.DRAWER_ID, LocalScalarValue.Reference(drawerChoice.reference)),
                                LocalScalarInput(LocalField.EXPECTED_CUSTODIAN_REVISION, custRev),
                                LocalScalarInput(LocalField.BUSINESS_DATE, LocalScalarValue.Date(nowIso.substring(0, 10))),
                                LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                                LocalScalarInput(LocalField.OPENING_FLOAT, LocalScalarValue.Decimal("0.00")),
                                LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                                LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(nowIso)),
                            ),
                        ),
                    ),
                )
                val opened = assertIs<LocalOperationResult.Recorded>(
                    cashierSession.workflows.submit(staged.operation.operationId),
                )
                assertIs<LocalAcknowledgementResult.Acknowledged>(
                    cashierSession.workflows.acknowledgeRecorded(opened.operationId),
                )
                assertEquals(LocalRecordedDecision.APPLIED, opened.decision, opened.message.english)

                // Verify plain-language non-sale cash labels on open shift.
                val openPage = assertIs<LocalReadResult.Available>(
                    cashierSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
                ).page
                val nonSaleForm = openPage.forms.firstOrNull { it.action == LocalAction.CASH_NON_SALE }
                if (nonSaleForm != null) {
                    val modeChoices = nonSaleForm.fields
                        .filterIsInstance<LocalFormField.Scalar>()
                        .firstOrNull { it.field == LocalField.MODE }
                        ?.choices
                        .orEmpty()
                    val payIn = assertNotNull(modeChoices.firstOrNull { it.code == "NON_SALE_PAY_IN" })
                    val expense = assertNotNull(modeChoices.firstOrNull { it.code == "OPERATING_EXPENSE" })
                    assertEquals("Cash in", payIn.label.english)
                    assertEquals("إيداع نقدي", payIn.label.arabic)
                    assertEquals("Cash out / Expense", expense.label.english)
                    assertEquals("مصروف / سحب", expense.label.arabic)
                }
            } finally {
                cashierSession.logout()
            }
        } finally {
            withTimeoutOrNull(60_000L) { runCatching { stack.coordinator.requestRetirement().await() } }
            stack.base.toFile().deleteRecursively()
        }
    }
}
