package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalAcknowledgementResult
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalPendingOperation
import com.ukkera.pos.app.LocalPendingResult
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalRecord
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordReference
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.LocalSessionCheckResult
import com.ukkera.pos.app.LocalSessionEndResult
import com.ukkera.pos.app.LocalSessionWorkspaceMode
import com.ukkera.pos.app.LocalStageResult
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowGateway
import com.ukkera.pos.app.LocalWorkflowPage
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.SessionDisplayContext
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.gateway.setup.ADMINISTER_ACTIONS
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
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchStorage
import com.ukkera.pos.app.gateway.setup.LocalMasterLifecycleIntentStore
import com.ukkera.pos.app.gateway.setup.LocalSetupClient
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
import com.ukkera.pos.app.gateway.setup.LocalSetupEmployeeConnection
import com.ukkera.pos.app.gateway.setup.LocalSetupExecution
import com.ukkera.pos.app.gateway.setup.LocalSetupIntentStorage
import com.ukkera.pos.app.gateway.setup.LocalSetupMaster
import com.ukkera.pos.app.gateway.setup.LocalSetupMasterOpenResult
import com.ukkera.pos.app.gateway.setup.LocalSetupNativeServices
import com.ukkera.pos.app.gateway.setup.buildEmployeeAccountProvisioning
import com.ukkera.pos.app.gateway.setup.buildSuperUserAccountProvisioning
import com.ukkera.pos.app.gateway.setup.buildSuperUserCreationPolicyUpgrade
import com.ukkera.pos.app.gateway.setup.defaultActionsForRolePreset
import com.ukkera.pos.app.gateway.setup.provisionDefaultStoreDefaultsOnGateway
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.app.setup.LocalSetupExistingRoleState
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupQuickBranchInput
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.catalog.store.LocalConfigurationProfile
import com.ukkera.pos.database.DesktopSelfOwnedMasterDiagnostics
import com.ukkera.pos.database.DesktopSelfOwnedMasterNativeOwner
import com.ukkera.pos.database.DesktopSelfOwnedMasterServiceFactory
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.DesktopMasterClientJournalCustody
import com.ukkera.pos.security.DesktopSelfOwnedEnrollmentSource
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.LocalBranchInstallationWireV2
import com.ukkera.pos.security.LocalCompanyAuthority
import com.ukkera.pos.security.LocalCompanyAuthorityFailure
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompanyAuthorityView
import com.ukkera.pos.security.LocalCompanyFoundingAction
import com.ukkera.pos.security.LocalCompanyFoundingFactsV1
import com.ukkera.pos.security.LocalCompanyHeadPurposeV1
import com.ukkera.pos.security.LocalCompanyInstallationAction
import com.ukkera.pos.security.LocalCompanyInstallationApproval
import com.ukkera.pos.security.LocalCompanyPolicyAction
import com.ukkera.pos.security.LocalCompanyPolicyProposal
import com.ukkera.pos.security.LocalCompanyPolicyPublication
import com.ukkera.pos.security.LocalInstallationHumanReferenceV2
import com.ukkera.pos.security.LocalInstallationSignedAcknowledgementV2
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalProvisioner
import com.ukkera.pos.security.LocalProvisionerEnrollment
import com.ukkera.pos.security.LocalProvisionerGrant
import com.ukkera.pos.security.LocalProvisionerInspection
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.LocalProvisionerPendingAction
import com.ukkera.pos.security.LocalProvisionerPreparation
import com.ukkera.pos.security.LocalProvisionerWithdrawal
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.OriginalAttemptRetirement
import com.ukkera.pos.security.OriginalInstallationCompletion
import com.ukkera.pos.security.OriginalInstallationProposal
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedBranchFactsV1
import com.ukkera.pos.security.SelfOwnedCompanyFactsV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wave 14 Track A regression suite covering Wave 13 live-testing fixes:
 * - LT-11: Owner / Full Admin `PermissionVerb.ADMINISTER` grants & least-privilege role presets
 * - LT-01 (backend): Recovery probes on fresh/unenrolled devices return to CHOOSE_ROUTE cleanly,
 *   and incomplete leftover setups remain resettable from ORIGINAL_UNRESOLVED
 * - LT-03 (backend): Quick Store progress steps advance monotonically 0..4 and remain populated
 *   across the internal ORIGINAL_UNRESOLVED install-detachment state
 * - LT-09 & LT-10 (defaults): Default local supplier provisioning & complete sales routes
 */
class Wave14TrackASetupAndAuthTest {

    // -------------------------------------------------------------------------
    // LT-11: Owner / Full Admin ADMINISTER grants & least-privilege role presets
    // -------------------------------------------------------------------------

    @Test
    fun superUserPolicyGrantsAdministerAndPerformOnAllRequiredAdministerActions() {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val actorId = DomainId.random()
        val deviceId = DomainId.random()

        val provisioning = buildSuperUserAccountProvisioning(
            scope = scope,
            actorId = actorId,
            admittedDeviceIds = setOf(deviceId),
            ownerLogin = "owner.lt11",
            currency = Currency.USD,
        )
        val grantedPermissions = provisioning.policy.grants.map { it.permission }.toSet()

        val explicitlyConfirmedActions = setOf(
            SecurityAction.SETUP_CONFIGURATION_SETTLE,
            SecurityAction.SETUP_CATALOG_IMPORT_SETTLE,
            SecurityAction.SETUP_OPENING_SETTLE,
            SecurityAction.CASH_CONFIGURE,
            SecurityAction.FLOOR_READ,
            SecurityAction.OPERATION_RESULT_RECOVERY,
            SecurityAction.KITCHEN_TASK,
            SecurityAction.INVENTORY_ADJUST,
            SecurityAction.PURCHASING_APPROVE,
        )
        val allExpectedAdminister = ADMINISTER_ACTIONS + explicitlyConfirmedActions
        for (action in allExpectedAdminister) {
            assertTrue(
                Permission(action, PermissionVerb.ADMINISTER) in grantedPermissions,
                "Owner policy must grant PermissionVerb.ADMINISTER on $action",
            )
            assertTrue(
                Permission(action, PermissionVerb.PERFORM) in grantedPermissions,
                "Owner policy must grant PermissionVerb.PERFORM on $action",
            )
        }

        // Export permissions required by branch reports, purchasing docs, and purchasing/inventory exports.
        for (exportAction in setOf(
            SecurityAction.BRANCH_REPORT,
            SecurityAction.PURCHASING_DOCUMENT_READ,
            SecurityAction.PURCHASING_READ,
            SecurityAction.INVENTORY_QUANTITY_READ,
            SecurityAction.INVENTORY_COST_READ,
        )) {
            assertTrue(
                Permission(exportAction, PermissionVerb.EXPORT) in grantedPermissions,
                "Owner policy must grant PermissionVerb.EXPORT on $exportAction",
            )
        }

        // Frozen V2 genesis installation packet requires 74-action wire compatibility (excludes BRANCH_ACTIVITY_ACTIVATE).
        assertFalse(
            Permission(SecurityAction.BRANCH_ACTIVITY_ACTIVATE, PermissionVerb.ADMINISTER) in grantedPermissions,
            "Revision 0 genesis policy must keep BRANCH_ACTIVITY_ACTIVATE excluded for frozen V2 codec compatibility",
        )
        val encodedRev0 = LocalBranchInstallationWireV2.encodePolicy(provisioning.policy)
        assertTrue(encodedRev0.isNotEmpty(), "Revision 0 Owner policy must encode cleanly through LocalBranchInstallationWireV2")

        // Revision 1 policy upgrade attaches employeeCreationConfiguration AND BRANCH_ACTIVITY_ACTIVATE.
        val upgraded = buildSuperUserCreationPolicyUpgrade(provisioning.policy)
        assertEquals(Revision(1), upgraded.revision)
        assertNotNull(upgraded.employeeCreationConfiguration)
        val upgradedPermissions = upgraded.grants.map { it.permission }.toSet()
        assertTrue(upgradedPermissions.containsAll(grantedPermissions), "Revision 1 upgrade must preserve all Revision 0 grants")
        assertTrue(Permission(SecurityAction.BRANCH_ACTIVITY_ACTIVATE, PermissionVerb.ADMINISTER) in upgradedPermissions)
        assertTrue(Permission(SecurityAction.BRANCH_ACTIVITY_ACTIVATE, PermissionVerb.PERFORM) in upgradedPermissions)

        // Gateway display hints confirm Setup closure, Purchasing, People, Devices, Catalog, Warehouse are unlocked.
        val ctx = display(
            policy = provisioning.policy,
            login = LocalLoginIdentifier("owner.lt11"),
            labels = LocalBranchDisplayLabels(scope, "Synthetic Co", "Main Branch", Currency.USD),
            administrationAvailable = true,
            workspaceMode = LocalSessionWorkspaceMode.POLICY_FILTERED,
        )
        assertTrue(AppArea.SETUP in ctx.allowedAreas)
        assertTrue(AppArea.PURCHASING in ctx.allowedAreas)
        assertTrue(AppArea.PEOPLE in ctx.allowedAreas)
        assertTrue(AppArea.DEVICES in ctx.allowedAreas)
        assertTrue(ctx.uiHints.canOpenSetupClosure)
        assertTrue(ctx.uiHints.canConfigureWarehouse)
        assertTrue(ctx.uiHints.canAuthorCatalog)
        assertEquals(Currency.USD, ctx.branchCurrency)
    }

    @Test
    fun nonManagerRolePresetsKeepPerformWithoutUnintendedAdministerEscalation() {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val deviceId = DomainId.random()

        val cashier = buildEmployeeAccountProvisioning(
            scope = scope,
            actorId = DomainId.random(),
            admittedDeviceIds = setOf(deviceId),
            login = "cashier.lt11",
            actions = defaultActionsForRolePreset(LocalEmployeeRolePreset.CASHIER),
            enableSelfApproval = false,
        )
        val cashierPerms = cashier.policy.grants.map { it.permission }.toSet()
        assertTrue(Permission(SecurityAction.OPERATION_RESULT_RECOVERY, PermissionVerb.PERFORM) in cashierPerms)
        assertFalse(Permission(SecurityAction.OPERATION_RESULT_RECOVERY, PermissionVerb.ADMINISTER) in cashierPerms)

        val returnsClerk = buildEmployeeAccountProvisioning(
            scope = scope,
            actorId = DomainId.random(),
            admittedDeviceIds = setOf(deviceId),
            login = "returns.lt11",
            actions = defaultActionsForRolePreset(LocalEmployeeRolePreset.RETURNS_REFUNDS),
            enableSelfApproval = false,
        )
        val returnsPerms = returnsClerk.policy.grants.map { it.permission }.toSet()
        assertTrue(Permission(SecurityAction.OPERATION_RESULT_RECOVERY, PermissionVerb.PERFORM) in returnsPerms)
        assertFalse(Permission(SecurityAction.OPERATION_RESULT_RECOVERY, PermissionVerb.ADMINISTER) in returnsPerms)

        val inventory = buildEmployeeAccountProvisioning(
            scope = scope,
            actorId = DomainId.random(),
            admittedDeviceIds = setOf(deviceId),
            login = "inventory.lt11",
            actions = defaultActionsForRolePreset(LocalEmployeeRolePreset.INVENTORY),
            enableSelfApproval = false,
        )
        val inventoryPerms = inventory.policy.grants.map { it.permission }.toSet()
        assertTrue(Permission(SecurityAction.CASH_CONFIGURE, PermissionVerb.PERFORM) in inventoryPerms)
        assertFalse(Permission(SecurityAction.CASH_CONFIGURE, PermissionVerb.ADMINISTER) in inventoryPerms)
        assertTrue(Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM) in inventoryPerms)
        assertFalse(Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.ADMINISTER) in inventoryPerms)
        assertTrue(Permission(SecurityAction.CATALOG_ACTIVATE, PermissionVerb.ADMINISTER) in inventoryPerms)
        assertTrue(Permission(SecurityAction.WAREHOUSE_CONFIGURE, PermissionVerb.ADMINISTER) in inventoryPerms)
        assertTrue(Permission(SecurityAction.TENDER_CONFIGURE, PermissionVerb.ADMINISTER) in inventoryPerms)
        assertTrue(Permission(SecurityAction.OPENING_INVENTORY_APPROVE, PermissionVerb.ADMINISTER) in inventoryPerms)
    }

    // -------------------------------------------------------------------------
    // LT-01 Backend: Clean/absent recovery probes & resettable incomplete setup
    // -------------------------------------------------------------------------

    @Test
    fun recoveryProbesOnCleanFreshDeviceReturnToChooseRouteAndAllowCreateStore() = runBlocking {
        // 1. inspectOriginalCompany when openProvisioner(true) opens an Unenrolled provisioner
        val unenrolledProvisioner = UnenrolledFakeProvisioner()
        run {
            val services = ProbeServices(
                roleState = LocalSetupExistingRoleState.NONE,
                provisionerResult = { LocalProvisionerOpenResult.Opened(unenrolledProvisioner) },
                targetResult = { SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED) },
            )
            val coordinator = newProbeCoordinator(services)
            try {
                coordinator.inspectOriginalCompany()
                awaitCoordinatorIdle(coordinator)
                assertEquals(1, unenrolledProvisioner.closeCalls, "Empty unenrolled provisioner must be closed cleanly")
                assertEquals(LocalSetupPhase.CHOOSE_ROUTE, coordinator.state.value.phase)
                assertEquals(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED, coordinator.state.value.problem)
                assertNull(coordinator.state.value.nativeProblem)

                // User must still be able to immediately start creating a new store.
                coordinator.chooseNewLocalCompany()
                assertEquals(LocalSetupPhase.NEW_COMPANY_DETAILS, coordinator.state.value.phase)
                assertNull(coordinator.state.value.problem)
            } finally {
                coordinator.requestRetirement().await()
            }
        }

        // 2. inspectOriginalCompany when openProvisioner(true) returns clean Unavailable(ORIGINAL_ACTION_REQUIRED)
        run {
            val services = ProbeServices(
                roleState = LocalSetupExistingRoleState.NONE,
                provisionerResult = { LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED) },
                targetResult = { SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED) },
            )
            val coordinator = newProbeCoordinator(services)
            try {
                coordinator.inspectOriginalCompany()
                awaitCoordinatorIdle(coordinator)
                assertEquals(LocalSetupPhase.CHOOSE_ROUTE, coordinator.state.value.phase)
                assertEquals(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED, coordinator.state.value.problem)
                assertNull(coordinator.state.value.nativeProblem)

                coordinator.chooseNewLocalCompany()
                assertEquals(LocalSetupPhase.NEW_COMPANY_DETAILS, coordinator.state.value.phase)
            } finally {
                coordinator.requestRetirement().await()
            }
        }

        // 3. inspectOriginalInstallation when openTarget(false) returns clean Unresolved(ORIGINAL_ACTION_REQUIRED)
        run {
            val services = ProbeServices(
                roleState = LocalSetupExistingRoleState.NONE,
                provisionerResult = { LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED) },
                targetResult = { SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED) },
            )
            val coordinator = newProbeCoordinator(services)
            try {
                coordinator.inspectOriginalInstallation()
                awaitCoordinatorIdle(coordinator)
                assertEquals(LocalSetupPhase.CHOOSE_ROUTE, coordinator.state.value.phase)
                assertEquals(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED, coordinator.state.value.problem)
                assertNull(coordinator.state.value.nativeProblem)

                coordinator.chooseNewLocalCompany()
                assertEquals(LocalSetupPhase.NEW_COMPANY_DETAILS, coordinator.state.value.phase)
            } finally {
                coordinator.requestRetirement().await()
            }
        }

        // 4. openOriginalFirstAccount when openTarget(false) returns clean Unresolved(ORIGINAL_ACTION_REQUIRED)
        run {
            val services = ProbeServices(
                roleState = LocalSetupExistingRoleState.NONE,
                provisionerResult = { LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED) },
                targetResult = { SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED) },
            )
            val coordinator = newProbeCoordinator(services)
            try {
                coordinator.openOriginalFirstAccount()
                awaitCoordinatorIdle(coordinator)
                assertEquals(LocalSetupPhase.CHOOSE_ROUTE, coordinator.state.value.phase)
                assertEquals(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED, coordinator.state.value.problem)
                assertNull(coordinator.state.value.nativeProblem)

                coordinator.chooseNewLocalCompany()
                assertEquals(LocalSetupPhase.NEW_COMPANY_DETAILS, coordinator.state.value.phase)
            } finally {
                coordinator.requestRetirement().await()
            }
        }
    }

    @Test
    fun incompleteLeftoverSetupProbeEntersUnresolvedWithoutCloseUnconfirmedSoResetWorks() = runBlocking {
        val services = ProbeServices(
            roleState = LocalSetupExistingRoleState.INCOMPLETE_MASTER,
            provisionerResult = { LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN) },
            targetResult = { SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN) },
        )
        val coordinator = newProbeCoordinator(services)
        try {
            coordinator.openOriginalFirstAccount()
            awaitCoordinatorIdle(coordinator)
            assertEquals(LocalSetupPhase.ORIGINAL_UNRESOLVED, coordinator.state.value.phase)
            assertEquals(LocalSetupExistingRoleState.INCOMPLETE_MASTER, coordinator.state.value.existingLocalRoleState)
            assertEquals(LocalSetupProblem.STATE_UNCERTAIN, coordinator.state.value.problem)
            assertNotEquals(
                LocalSetupProblem.CLOSE_UNCONFIRMED,
                coordinator.state.value.problem,
                "Reset must not be disabled by CLOSE_UNCONFIRMED when no native handle was opened",
            )

            // Reset must succeed cleanly from ORIGINAL_UNRESOLVED and restore CHOOSE_ROUTE.
            coordinator.resetLocalDeviceRole(allowActiveReset = false, openClientAfter = false)
            awaitCoordinatorIdle(coordinator)
            assertEquals(1, services.resetCalls)
            assertEquals(LocalSetupPhase.CHOOSE_ROUTE, coordinator.state.value.phase)
            assertEquals(LocalSetupExistingRoleState.NONE, coordinator.state.value.existingLocalRoleState)
            assertNull(coordinator.state.value.problem)
        } finally {
            coordinator.requestRetirement().await()
        }
    }

    // -------------------------------------------------------------------------
    // LT-03 Backend: Quick Store monotonic progress steps 0..4 & non-null continuity
    // -------------------------------------------------------------------------

    @Test
    fun quickStoreEmitsMonotonicProgressStepsThroughAllFiveStagesAndKeepsStepDuringInstall() = runBlocking {
        val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
        val base = Files.createTempDirectory(Path.of(System.getProperty("user.home")), ".wave14-quickstore-", ownerOnly)
        try {
            val os = LinuxTestOs(base, N.binding(N.macIdentity))
            val slot = LocalTrainingCompositionSlot.TRAINING_2
            val profile = SelfOwnedNativeProfileV1.training(slot)
            val setupRoot = Files.createDirectory(base.resolve("setup-master"), ownerOnly)
            val storages = DesktopSetupStorages(setupRoot)
            val headCustody = FileLocalMasterHeadCustody(setupRoot.resolve("master-head-custody.dat").toFile())
            val factory = DesktopSelfOwnedMasterServiceFactory(
                DesktopSelfOwnedMasterNativeOwner,
                DesktopSelfOwnedMasterDiagnostics,
            )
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
                slot,
                headCustody,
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
            val observedViews = CopyOnWriteArrayList<LocalSetupView>()
            val collector = launch(Dispatchers.Unconfined) {
                coordinator.state.collect { observedViews += it }
            }
            try {
                coordinator.createStoreWithSingleOwner(
                    LocalSetupQuickBranchInput(
                        branchName = "Wave14 Quick Store",
                        businessType = LocalBusinessType.SUPERMARKET,
                        currencyCode = "USD",
                        taxRatePercent = "14",
                        ownerDisplayName = "Owner Wave14",
                        ownerLogin = "owner.w14",
                        protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                    ),
                    "OwnerPass#2026!".toCharArray(),
                )
                val ready = withTimeout(180_000L) {
                    coordinator.state.first { it.work == null && it.phase == LocalSetupPhase.INSTALLATION_RETAINED }
                }
                assertNull(ready.problem)
                assertTrue(ready.localClientConnected)
                assertNull(ready.quickStoreProgressStep, "quickStoreProgressStep must clear to null after completion")
                assertEquals(Currency.USD, ready.branchCurrency)

                val nonNullSteps = observedViews.mapNotNull { it.quickStoreProgressStep }
                assertTrue(nonNullSteps.isNotEmpty(), "Expected quickStoreProgressStep updates during Quick Store")
                assertTrue(
                    nonNullSteps.zipWithNext().all { (a, b) -> a <= b },
                    "quickStoreProgressStep must never regress: $nonNullSteps",
                )
                assertTrue(0 in nonNullSteps, "Expected step 0 (Creating company & branch) in $nonNullSteps")
                assertTrue(1 in nonNullSteps, "Expected step 1 (Starting branch service & owner account) in $nonNullSteps")
                assertTrue(2 in nonNullSteps, "Expected step 2 (Upgrading owner permissions) in $nonNullSteps")
                assertTrue(3 in nonNullSteps, "Expected step 3 (Setting up defaults) in $nonNullSteps")
                assertTrue(4 in nonNullSteps, "Expected step 4 (Finishing & opening store) in $nonNullSteps")

                // Any transient ORIGINAL_UNRESOLVED emission while Quick Store work is active must keep quickStoreProgressStep set.
                val unresolvedDuringWork = observedViews.filter {
                    it.work != null && it.phase == LocalSetupPhase.ORIGINAL_UNRESOLVED
                }
                assertTrue(
                    unresolvedDuringWork.all { it.quickStoreProgressStep != null },
                    "Transient ORIGINAL_UNRESOLVED during Quick Store must keep quickStoreProgressStep populated",
                )
            } finally {
                collector.cancel()
                coordinator.requestRetirement().await()
            }
        } finally {
            base.toFile().deleteRecursively()
        }
    }

    // -------------------------------------------------------------------------
    // LT-09 & LT-10 Defaults: Default local supplier & complete sales routes
    // -------------------------------------------------------------------------

    @Test
    fun defaultStoreProvisioningCreatesDefaultSupplierAndCompleteSalesRoutesForSupermarketAndClothing() = runBlocking {
        for (businessType in listOf(LocalBusinessType.SUPERMARKET, LocalBusinessType.CLOTHING, LocalBusinessType.CAFE)) {
            val expectedPrimary = when (businessType) {
                LocalBusinessType.SUPERMARKET, LocalBusinessType.RETAIL -> "SUPERMARKET"
                LocalBusinessType.CLOTHING -> "CLOTHING"
                LocalBusinessType.CAFE -> "CAFE"
                LocalBusinessType.RESTAURANT -> "RESTAURANT"
            }
            val stagedIntents = linkedMapOf<OperationId, LocalCommandIntent>()
            val committedWarehouses = mutableListOf<LocalRecord>()
            val committedSuppliers = mutableListOf<LocalRecord>()
            val committedRoutes = mutableListOf<Pair<String, String>>()
            val ackedOps = mutableSetOf<OperationId>()
            val readCalls = AtomicInteger(0)

            val workflows = object : LocalWorkflowGateway {
                override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
                    readCalls.incrementAndGet()
                    return when (query.cursor) {
                        null -> LocalReadResult.Available(
                            when (query.workflow) {
                                LocalWorkflow.PURCHASING -> LocalWorkflowPage(LocalWorkflow.PURCHASING, committedSuppliers.toList(), emptyList())
                                else -> LocalWorkflowPage(LocalWorkflow.SETUP, committedWarehouses.toList(), emptyList())
                            },
                        )
                        "cfg|${LocalConfigurationProfile.WAREHOUSE}|-" -> LocalReadResult.Available(
                            LocalWorkflowPage(LocalWorkflow.SETUP, committedWarehouses.toList(), emptyList()),
                        )
                        "cfg|${LocalConfigurationProfile.SUPPLIER}|-" -> LocalReadResult.Available(
                            LocalWorkflowPage(LocalWorkflow.PURCHASING, committedSuppliers.toList(), emptyList()),
                        )
                        "cfg|${LocalConfigurationProfile.SALES_ROUTE}|-" -> LocalReadResult.Available(
                            LocalWorkflowPage(
                                LocalWorkflow.SETUP,
                                committedRoutes.map { (a, c) ->
                                    LocalRecord(LocalRecordReference(LocalRecordKind.SALES_ROUTE, DomainId.random()), LocalText("$a/$c", "$a/$c"))
                                },
                                emptyList(),
                            ),
                        )
                        else -> LocalReadResult.Available(LocalWorkflowPage(query.workflow, emptyList(), emptyList()))
                    }
                }
                override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                    stagedIntents[intent.operationId] = intent
                    return LocalStageResult.Staged(LocalPendingOperation(intent.operationId, intent.action, LocalText("staged", "مجهز"), emptyList()))
                }
                override suspend fun submit(operationId: OperationId): LocalOperationResult {
                    val intent = stagedIntents.getValue(operationId)
                    return when (intent.action) {
                        LocalAction.WAREHOUSE_CONFIGURE -> {
                            val wid = (intent.values.first { it.field == LocalField.WAREHOUSE_ID }.value as LocalScalarValue.Identifier).value
                            val rec = LocalRecord(LocalRecordReference(LocalRecordKind.WAREHOUSE, wid), LocalText("Main Store", "المخزن الرئيسي"))
                            committedWarehouses += rec
                            LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("ok", "تم"), rec)
                        }
                        LocalAction.SUPPLIER_CREATE -> {
                            assertEquals(1, intent.formVersion, "Default supplier creation must use formVersion 1")
                            assertNull(intent.reference)
                            val sid = (intent.values.first { it.field == LocalField.SUPPLIER_ID }.value as LocalScalarValue.Identifier).value
                            val newItem = (intent.values.first { it.field == LocalField.NEW_ITEM }.value as LocalScalarValue.Flag).value
                            val nameEn = (intent.values.first { it.field == LocalField.NAME_ENGLISH }.value as LocalScalarValue.Text).value
                            val nameAr = (intent.values.first { it.field == LocalField.NAME_ARABIC }.value as LocalScalarValue.Text).value
                            val active = (intent.values.first { it.field == LocalField.ACTIVE }.value as LocalScalarValue.Flag).value
                            assertTrue(newItem)
                            assertEquals("General Local Supplier", nameEn)
                            assertEquals("مورد محلي عام", nameAr)
                            assertTrue(active)
                            val rec = LocalRecord(LocalRecordReference(LocalRecordKind.SUPPLIER, sid), LocalText(nameEn, nameAr))
                            committedSuppliers += rec
                            LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("ok", "تم"), rec)
                        }
                        LocalAction.SALES_ROUTE_CONFIGURE -> {
                            val act = (intent.values.first { it.field == LocalField.ACTIVITY }.value as LocalScalarValue.Choice).code
                            val ch = (intent.values.first { it.field == LocalField.CHANNEL }.value as LocalScalarValue.Choice).code
                            val active = (intent.values.first { it.field == LocalField.ACTIVE }.value as LocalScalarValue.Flag).value
                            assertTrue(active)
                            committedRoutes += (act to ch)
                            LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("ok", "تم"))
                        }
                        else -> error("Unexpected action ${intent.action}")
                    }
                }
                override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                    LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("ok", "تم"))
                override suspend fun pending(cursor: String?): LocalPendingResult = LocalPendingResult.Available(emptyList())
                override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                    ackedOps += operationId
                    return LocalAcknowledgementResult.Acknowledged(operationId)
                }
            }

            val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
            val displayCtx = SessionDisplayContext(
                actorId = DomainId.random(),
                companyId = scope.companyId,
                branchId = scope.branchId,
                actorName = "owner",
                companyName = "Synthetic Co",
                branchName = "Main Branch",
                allowedAreas = setOf(AppArea.SETUP, AppArea.PURCHASING, AppArea.CASHIER),
            )
            val session = object : BranchUiSession {
                override val display: SessionDisplayContext = displayCtx
                override val workflows: LocalWorkflowGateway = workflows
                override suspend fun refresh(): LocalSessionCheckResult = LocalSessionCheckResult.Current(displayCtx)
                override suspend fun mayRestore(route: AppRoute): Boolean = true
                override suspend fun logout(): LocalSessionEndResult = LocalSessionEndResult.REVOKED
                override fun close() = Unit
            }
            val gateway = object : BranchUiGateway {
                override val configured: Boolean = true
                override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                    SignInResult.Authenticated(session)
            }

            // Fresh store skips all read calls and provisions warehouse + default supplier + all 10 routes.
            provisionDefaultStoreDefaultsOnGateway(
                gateway = gateway,
                ownerLogin = "owner",
                ownerPassword = "synthetic-owner-pass".toCharArray(),
                businessType = businessType,
                isFreshStore = true,
            )

            assertEquals(0, readCalls.get(), "$businessType fresh store must skip read calls")
            assertEquals(1, committedWarehouses.size)
            assertEquals(1, committedSuppliers.size, "$businessType must create General Local Supplier")
            assertEquals(10, committedRoutes.size, "$businessType must provision 10 unique sales routes")
            assertEquals(committedRoutes.distinct().size, committedRoutes.size, "Sales routes must be deduplicated")
            for (ch in listOf("COUNTER", "DINE_IN", "TAKEAWAY", "DELIVERY")) {
                assertTrue((expectedPrimary to ch) in committedRoutes, "Missing primary route ($expectedPrimary, $ch)")
                assertTrue(("RESTAURANT" to ch) in committedRoutes, "Missing default RESTAURANT route (RESTAURANT, $ch)")
            }
            for (act in listOf("RESTAURANT", "CAFE", "CLOTHING", "SUPERMARKET")) {
                assertTrue((act to "COUNTER") in committedRoutes, "Missing COUNTER route for $act")
            }
            assertEquals(12, ackedOps.size, "Must acknowledge 1 warehouse + 1 supplier + 10 routes")

            // Non-fresh re-run must be idempotent (no duplicate warehouse, supplier, or routes).
            provisionDefaultStoreDefaultsOnGateway(
                gateway = gateway,
                ownerLogin = "owner",
                ownerPassword = "synthetic-owner-pass".toCharArray(),
                businessType = businessType,
                isFreshStore = false,
            )
            assertEquals(1, committedWarehouses.size)
            assertEquals(1, committedSuppliers.size)
            assertEquals(10, committedRoutes.size)
            assertEquals(12, ackedOps.size)
        }
    }

    // -------------------------------------------------------------------------
    // Test helpers
    // -------------------------------------------------------------------------

    private class InMemorySetupIntentStorage : LocalSetupIntentStorage {
        private val files = LinkedHashMap<String, ByteArray>()
        override fun names(): List<String> = files.keys.toList()
        override fun read(name: String): ByteArray = files.getValue(name).copyOf()
        override fun writeExclusive(name: String, bytes: ByteArray, allowExactExisting: Boolean) {
            val existing = files[name]
            if (existing != null) {
                if (!allowExactExisting || !existing.contentEquals(bytes)) {
                    throw IllegalStateException("Conflict on $name")
                }
                return
            }
            files[name] = bytes.copyOf()
        }
        override fun verify() = Unit
    }

    private class InMemoryMasterLaunchStorage : LocalMasterLaunchStorage {
        private var data: ByteArray? = null
        override fun read(): ByteArray? = data?.copyOf()
        override fun replaceAndForce(bytes: ByteArray) { data = bytes.copyOf() }
    }

    private class UnenrolledFakeProvisioner : LocalProvisioner {
        var closeCalls: Int = 0
        var denyNewIssuanceCalls: Int = 0
        var denyHeadIssuanceCalls: Int = 0

        override val companyAuthority: LocalCompanyAuthority = object : LocalCompanyAuthority {
            override suspend fun inspectCompanyAuthority(): LocalCompanyAuthorityResult<LocalCompanyAuthorityView> =
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            override suspend fun readOriginalCompanyAndHeadAction(): LocalCompanyAuthorityResult<LocalCompanyFoundingAction> =
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
            override suspend fun resumeOriginalCompanyAndHead(): LocalCompanyAuthorityResult<LocalCompanyFoundingAction> =
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
            override suspend fun readOriginalInstallationHumanReference(): LocalCompanyAuthorityResult<LocalInstallationHumanReferenceV2> =
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
            override suspend fun prepareNewCompanyAndHead(facts: LocalCompanyFoundingFactsV1): LocalCompanyAuthorityResult<LocalCompanyFoundingAction> =
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            override suspend fun completeNewCompanyAndHead(
                action: LocalCompanyFoundingAction,
                installerSecret: CharArray,
                headSecret: CharArray,
            ): LocalCompanyAuthorityResult<LocalCompanyAuthorityView> {
                installerSecret.fill('\u0000')
                headSecret.fill('\u0000')
                return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            }
            override suspend fun preparePolicyPublication(proposal: LocalCompanyPolicyProposal): LocalCompanyAuthorityResult<LocalCompanyPolicyAction> =
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            override suspend fun approvePolicyPublication(
                action: LocalCompanyPolicyAction,
                headLogin: String,
                secret: CharArray,
            ): LocalCompanyAuthorityResult<LocalCompanyPolicyPublication> {
                secret.fill('\u0000')
                return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            }
            override suspend fun recoverPolicyPublication(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalCompanyPolicyPublication> =
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            override suspend fun prepareOriginalInstallationDefinition(proposal: OriginalInstallationProposal): LocalCompanyAuthorityResult<LocalCompanyInstallationAction> =
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            override suspend fun approveOriginalInstallationDefinition(
                action: LocalCompanyInstallationAction,
                headLogin: String,
                secret: CharArray,
            ): LocalCompanyAuthorityResult<LocalCompanyInstallationApproval> {
                secret.fill('\u0000')
                return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            }
            override suspend fun readOriginalInstallationAttempt(): LocalCompanyAuthorityResult<LocalCompanyInstallationApproval> =
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            override suspend fun acknowledgeOriginalInstallationReceipt(completion: OriginalInstallationCompletion): LocalCompanyAuthorityResult<LocalInstallationSignedAcknowledgementV2> =
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            override suspend fun retireOriginalInstallationAttempt(retirement: OriginalAttemptRetirement): LocalCompanyAuthorityResult<Unit> =
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            override suspend fun withdrawHeadIssuance(purpose: LocalCompanyHeadPurposeV1?): LocalCompanyAuthorityResult<Unit> =
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            override fun denyHeadIssuance() {
                denyHeadIssuanceCalls++
            }
        }

        override suspend fun inspect(): LocalProvisionerInspection = LocalProvisionerInspection.Unenrolled
        override suspend fun prepareNewCompany(facts: SelfOwnedCompanyFactsV1): LocalProvisionerPreparation =
            LocalProvisionerPreparation.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        override suspend fun completeNewCompany(action: LocalProvisionerPendingAction, secret: CharArray): LocalProvisionerEnrollment {
            secret.fill('\u0000')
            return LocalProvisionerEnrollment.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        }
        override suspend fun prepareBranchWithEnrolledCompany(facts: SelfOwnedBranchFactsV1): LocalProvisionerPreparation =
            LocalProvisionerPreparation.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        override suspend fun issueOriginalPreparation(
            action: LocalProvisionerPendingAction,
            installerLogin: String,
            secret: CharArray,
        ): LocalProvisionerGrant {
            secret.fill('\u0000')
            return LocalProvisionerGrant.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        }
        override suspend fun recoverOriginalPreparation(): LocalProvisionerGrant =
            LocalProvisionerGrant.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        override suspend fun withdrawNewIssuance(): LocalProvisionerWithdrawal =
            LocalProvisionerWithdrawal.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        override fun denyNewIssuance() {
            denyNewIssuanceCalls++
        }
        override suspend fun close() {
            closeCalls++
        }
    }

    private class ProbeServices(
        var roleState: LocalSetupExistingRoleState,
        private val provisionerResult: suspend (Boolean) -> LocalProvisionerOpenResult,
        private val targetResult: suspend (Boolean) -> SelfOwnedNativeOpenResult,
    ) : LocalSetupNativeServices {
        override val compositionProfile = LocalMasterSdkProfileV1
        var resetCalls: Int = 0

        override suspend fun openProvisioner(originalOnly: Boolean): LocalProvisionerOpenResult = provisionerResult(originalOnly)
        override suspend fun openTarget(preparation: Boolean): SelfOwnedNativeOpenResult = targetResult(preparation)
        override suspend fun openMaster(context: SelfOwnedLocalSecurityContext): LocalSetupMasterOpenResult =
            LocalSetupMasterOpenResult.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        override suspend fun openOriginalReceipt(context: SelfOwnedLocalSecurityContext): LocalMasterInstallationReceiptOpenResult =
            LocalMasterInstallationReceiptOpenResult.Unresolved
        override suspend fun connectClient(
            master: LocalSetupMaster,
            action: LocalOriginalClientJournalAction,
        ): LocalSetupClient? = null
        override fun ownsEmployeeConnection(connection: LocalSetupEmployeeConnection): Boolean = false
        override fun publishClient(owner: Any, client: LocalSetupClient) = Unit
        override fun withdrawClient(owner: Any) = Unit
        override suspend fun inspectExistingLocalRoleState(): LocalSetupExistingRoleState = roleState
        override suspend fun resetLocalDeviceRole(allowActiveReset: Boolean): Boolean {
            resetCalls++
            if (!allowActiveReset && roleState == LocalSetupExistingRoleState.ACTIVE_MASTER) return false
            roleState = LocalSetupExistingRoleState.NONE
            return true
        }
    }

    private fun testExecution(): LocalSetupExecution = object : LocalSetupExecution {
        override val dispatcher: CoroutineDispatcher = Dispatchers.Default
        private val start = System.nanoTime()
        override fun elapsedMillis(): Long = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(0L)
        override fun startWatching(onTick: () -> Unit) = Unit
        override fun stopWatching() = Unit
    }

    private fun newProbeCoordinator(services: ProbeServices): LocalSetupCoordinator = LocalSetupCoordinator(
        services = services,
        employeeSetupIntents = LocalEmployeeSetupIntents(InMemorySetupIntentStorage()),
        launchRecord = LocalMasterLaunchRecord(InMemoryMasterLaunchStorage()),
        execution = testExecution(),
        beforeRetirement = { _, _ -> },
        beforeClientHosting = {},
    )

    private suspend fun awaitCoordinatorIdle(coordinator: LocalSetupCoordinator) {
        withTimeout(5_000L) {
            delay(20L)
            while (coordinator.state.value.work != null) {
                delay(15L)
            }
        }
    }
}
