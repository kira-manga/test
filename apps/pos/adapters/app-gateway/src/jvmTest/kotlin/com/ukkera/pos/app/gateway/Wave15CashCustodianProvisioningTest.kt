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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Wave 15 Cash Custodian & Default Counter Drawer Auto-Provisioning E2E Regression Suite:
 *
 * 1. Fresh Quick Store (`Currency.SAR`):
 *    - Owner is automatically provisioned as cash custodian AND "Main Counter" drawer is created.
 *    - Zero manual `CUSTODIAN_CONFIGURE` / `DRAWER_CONFIGURE` needed before Owner can `CASH_OPEN`.
 *    - Calling `ensureCashCustodianConfigured` again returns `ALREADY_CONFIGURED` with 0 pending ops.
 * 2. Self-registration approval + Owner sign-in reconciliation:
 *    - Approving a Cashier self-registration queues the new Cashier's actorId for cash custodian setup.
 *    - Signing in as Owner automatically reconciles the queued Cashier (or `reconcilePendingCashCustodians`
 *      drains the queue) with zero stuck pending ops.
 *    - Cashier signs in and immediately sees `CASH_OPEN` with `"Main Counter"` drawer!
 *    - Calling `ensureCashCustodianConfigured` as an unauthorized Cashier returns `UNAUTHORIZED`
 *      cleanly without throwing or leaving pending ops.
 */
class Wave15CashCustodianProvisioningTest {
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

    @Test
    fun quickStoreAutoProvisionsOwnerCustodianAndMainCounterDrawerAndReconcilesApprovedCashier(): Unit = runBlocking {
        val stack = openLiveMasterStack(".wave15-cash-provision-")
        try {
            stack.coordinator.createStoreWithSingleOwner(
                LocalSetupQuickBranchInput(
                    branchName = "Wave15 Smooth Market",
                    businessType = LocalBusinessType.SUPERMARKET,
                    currencyCode = "SAR",
                    taxRatePercent = "15",
                    ownerDisplayName = "Owner Wave15",
                    ownerLogin = "owner.w15",
                    protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                ),
                ownerPassword.toCharArray(),
            )
            val created = stack.coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "createStoreWithSingleOwner(SAR)")
            assertNull(created.problem)
            assertTrue(created.localClientConnected)

            // 1. Owner signs in -> immediately sees CASH_OPEN with "Main Counter" drawer (zero manual setup!)
            val ownerSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("owner.w15", ownerPassword.toCharArray()),
            ).session
            try {
                assertEquals(Currency.SAR, ownerSession.display.branchCurrency)
                val cashPage = assertIs<LocalReadResult.Available>(
                    ownerSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
                ).page
                val drawerRecords = cashPage.records.filter { it.reference.kind == LocalRecordKind.DRAWER }
                assertTrue(
                    drawerRecords.any { it.title.english == "Main Counter" },
                    "Expected default 'Main Counter' drawer after Quick Store, got: ${drawerRecords.map { it.title.english }}",
                )
                assertNotNull(
                    cashPage.forms.firstOrNull { it.action == LocalAction.CASH_OPEN },
                    "Owner must immediately be offered CASH_OPEN after Quick Store",
                )

                // 2. Idempotent re-run returns ALREADY_CONFIGURED and leaves zero pending operations
                val repeatOutcome = ensureCashCustodianConfigured(
                    workflows = ownerSession.workflows,
                    actorId = ownerSession.display.actorId,
                    ensureDefaultDrawer = true,
                )
                assertEquals(CashCustodianProvisionStatus.ALREADY_CONFIGURED, repeatOutcome.custodianStatus)
                assertEquals(CashCustodianProvisionStatus.ALREADY_CONFIGURED, repeatOutcome.drawerStatus)
                val ownerPending = assertIs<LocalPendingResult.Available>(ownerSession.workflows.pending())
                assertTrue(ownerPending.operations.isEmpty(), "Zero pending ops must remain after idempotent check")
            } finally {
                ownerSession.logout()
            }

            // 3. Local Cashier self-registration + approval while Owner is signed out -> queued for reconciliation
            val cashierActions = defaultActionsForRolePreset(LocalEmployeeRolePreset.CASHIER)
            stack.coordinator.submitClientEmployeeRegistration(
                displayName = "Cashier Wave15",
                login = "cashier.w15",
                password = cashierPassword.toCharArray(),
                requestedRole = LocalEmployeeRolePreset.CASHIER,
                requestedActions = cashierActions,
                sourceDeviceName = "Front Counter",
            )
            val pendingView = withTimeoutOrNull(30_000L) {
                stack.coordinator.state.first { view ->
                    view.pendingEmployeeRegistrations.any {
                        it.login == "cashier.w15" && it.status == LocalSelfRegistrationStatus.PENDING
                    }
                }
            } ?: fail("Pending self-registration for cashier.w15 did not appear")
            val pendingReg = pendingView.pendingEmployeeRegistrations.first { it.login == "cashier.w15" }

            stack.coordinator.approvePendingEmployeeRegistration(pendingReg.requestId, cashierActions)
            withTimeoutOrNull(60_000L) {
                stack.coordinator.state.first { view ->
                    view.work == null && view.pendingEmployeeRegistrations.any {
                        it.requestId == pendingReg.requestId && it.status == LocalSelfRegistrationStatus.APPROVED
                    }
                }
            } ?: fail("approvePendingEmployeeRegistration did not reach APPROVED")

            assertTrue(
                stack.coordinator.pendingCashCustodianActorIds().isNotEmpty(),
                "Newly approved Cashier must be queued for automatic cash custodian reconciliation",
            )

            // 4. Owner signs in -> post-sign-in automatic reconciliation configures Cashier & drains queue
            val ownerReconcileSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("owner.w15", ownerPassword.toCharArray()),
            ).session
            try {
                // Wait briefly for the automatic post-sign-in reconciliation coroutine to drain the queue
                val drained = withTimeoutOrNull(15_000L) {
                    while (stack.coordinator.pendingCashCustodianActorIds().isNotEmpty()) {
                        delay(100L)
                    }
                    true
                } ?: false
                assertTrue(drained, "Owner sign-in must automatically reconcile and drain pendingCashCustodianActorIds")
                val ownerPendingAfter = assertIs<LocalPendingResult.Available>(ownerReconcileSession.workflows.pending())
                assertTrue(ownerPendingAfter.operations.isEmpty(), "Zero pending ops must remain after reconciliation")
            } finally {
                ownerReconcileSession.logout()
            }

            // 5. Cashier signs in -> immediately offered CASH_OPEN on "Main Counter" AND can open a 0.00 SAR shift!
            val cashierSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("cashier.w15", cashierPassword.toCharArray()),
            ).session
            try {
                val cashierCashPage = assertIs<LocalReadResult.Available>(
                    cashierSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
                ).page
                val openForm = assertNotNull(
                    cashierCashPage.forms.firstOrNull { it.action == LocalAction.CASH_OPEN },
                    "Approved Cashier must immediately see CASH_OPEN after automatic reconciliation",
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

                // 6. Unauthorized Cashier calling ensureCashCustodianConfigured skips cleanly with UNAUTHORIZED
                val unauthOutcome = ensureCashCustodianConfigured(
                    workflows = cashierSession.workflows,
                    actorId = DomainId.random(),
                    ensureDefaultDrawer = true,
                )
                assertEquals(CashCustodianProvisionStatus.UNAUTHORIZED, unauthOutcome.custodianStatus)
                assertEquals(CashCustodianProvisionStatus.UNAUTHORIZED, unauthOutcome.drawerStatus)
                val cashierPending = assertIs<LocalPendingResult.Available>(cashierSession.workflows.pending())
                assertTrue(cashierPending.operations.isEmpty())
            } finally {
                cashierSession.logout()
            }
        } finally {
            withTimeoutOrNull(60_000L) { runCatching { stack.coordinator.requestRetirement().await() } }
            stack.base.toFile().deleteRecursively()
        }
    }
}
