package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.gateway.DesktopClientJournalStorages
import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.app.setup.LocalSelfRegistrationStatus
import com.ukkera.pos.app.setup.LocalSetupEmployeeEnrollmentStage
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyStage
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupQuickBranchInput
import com.ukkera.pos.database.DesktopSelfOwnedMasterDiagnostics
import com.ukkera.pos.database.DesktopSelfOwnedMasterNativeOwner
import com.ukkera.pos.database.DesktopSelfOwnedMasterServiceFactory
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.DesktopMasterClientJournalCustody
import com.ukkera.pos.security.DesktopSelfOwnedEnrollmentSource
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalTokenPolicy
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Wave1ParityCoordinatorTest {

    private class FakeExecution : LocalSetupExecution {
        override val dispatcher: CoroutineDispatcher = Dispatchers.Default
        private var elapsed = 1_000L
        override fun elapsedMillis(): Long = elapsed
        override fun startWatching(tick: () -> Unit) = Unit
        override fun stopWatching() = Unit
    }

    private class FakeServices(
        private val purgeAllowed: Boolean,
    ) : LocalSetupNativeServices {
        var purgeCalls: Int = 0
        override val compositionProfile = LocalMasterSdkProfileV1
        override suspend fun openProvisioner(originalOnly: Boolean): LocalProvisionerOpenResult =
            LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        override suspend fun openTarget(preparation: Boolean): SelfOwnedNativeOpenResult =
            SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        override suspend fun openMaster(context: SelfOwnedLocalSecurityContext): LocalSetupMasterOpenResult =
            LocalSetupMasterOpenResult.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        override suspend fun openOriginalReceipt(context: SelfOwnedLocalSecurityContext): LocalMasterInstallationReceiptOpenResult =
            error("unused")
        override suspend fun connectClient(master: LocalSetupMaster, action: LocalOriginalClientJournalAction): LocalSetupClient? = null
        override fun ownsEmployeeConnection(connection: LocalSetupEmployeeConnection): Boolean = false
        override fun publishClient(owner: Any, client: LocalSetupClient) = Unit
        override fun withdrawClient(owner: Any) = Unit
        override suspend fun purgeUnlinkedFreshDeviceTarget(): Boolean {
            purgeCalls++
            return purgeAllowed
        }
    }

    private suspend fun awaitIdle(coordinator: LocalSetupCoordinator) {
        withTimeout(5_000L) {
            while (coordinator.state.value.work != null) {
                delay(15L)
            }
        }
    }

    @Test
    fun resetUnlinkedFreshDeviceTargetPurgesStaleIntentsAndLandsOnZeroQrDiscoveryTargetInput() = runBlocking {
        val dir = Files.createTempDirectory("ukkera-wave1-reset-unlinked")
        try {
            val storages = DesktopSetupStorages(dir)
            val freshIntents = LocalFreshDevicePairingIntents(storages.freshTarget, storages.freshMaster)
            val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
            // Seed a stale unlinked pre-approval target intent on disk (simulating aborted pairing).
            freshIntents.beginTarget(
                intentId = DomainId.random(),
                scope = scope,
                capabilities = emptySet(),
                appId = LocalMasterSdkProfileV1.appId(scope).value,
                deviceName = "Stale Counter",
            )
            assertNotNull(freshIntents.target())

            val services = FakeServices(purgeAllowed = true)
            val coordinator = LocalSetupCoordinator(
                services = services,
                employeeSetupIntents = LocalEmployeeSetupIntents(storages.employee),
                launchRecord = LocalMasterLaunchRecord(storages.launch),
                execution = FakeExecution(),
                beforeRetirement = { _, _ -> },
                beforeClientHosting = {},
                deviceAdmissionIntents = LocalDeviceAdmissionIntents(storages.deviceAdmission),
                freshDevicePairingIntents = freshIntents,
            )
            try {
                // Choosing Register Device with stale intent enters ORIGINAL_UNAVAILABLE ("Continue earlier pairing").
                coordinator.chooseFreshDeviceTarget()
                awaitIdle(coordinator)
                assertEquals(LocalSetupPhase.FRESH_DEVICE_PAIRING, coordinator.state.value.phase)
                assertEquals(
                    LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE,
                    coordinator.state.value.freshDevicePairing?.stage,
                )

                // Clicking "Start new pairing session" invokes resetUnlinkedFreshDeviceTarget():
                // purges native target + unlinked intent files and drops straight into TARGET_INPUT (zero-QR discovery).
                coordinator.resetUnlinkedFreshDeviceTarget()
                awaitIdle(coordinator)
                assertEquals(1, services.purgeCalls)
                assertNull(freshIntents.target())
                assertEquals(LocalSetupPhase.FRESH_DEVICE_PAIRING, coordinator.state.value.phase)
                assertEquals(
                    LocalSetupFreshDevicePairingStage.TARGET_INPUT,
                    coordinator.state.value.freshDevicePairing?.stage,
                )
            } finally {
                coordinator.requestRetirement().await()
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun resetUnlinkedFreshDeviceTargetPreservesIntentsWhenNativePurgeRefusesLinkedDevice() = runBlocking {
        val dir = Files.createTempDirectory("ukkera-wave1-reset-refused")
        try {
            val storages = DesktopSetupStorages(dir)
            val freshIntents = LocalFreshDevicePairingIntents(storages.freshTarget, storages.freshMaster)
            val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
            freshIntents.beginTarget(
                intentId = DomainId.random(),
                scope = scope,
                capabilities = emptySet(),
                appId = LocalMasterSdkProfileV1.appId(scope).value,
                deviceName = "Linked Counter",
            )
            val services = FakeServices(purgeAllowed = false)
            val coordinator = LocalSetupCoordinator(
                services = services,
                employeeSetupIntents = LocalEmployeeSetupIntents(storages.employee),
                launchRecord = LocalMasterLaunchRecord(storages.launch),
                execution = FakeExecution(),
                beforeRetirement = { _, _ -> },
                beforeClientHosting = {},
                deviceAdmissionIntents = LocalDeviceAdmissionIntents(storages.deviceAdmission),
                freshDevicePairingIntents = freshIntents,
            )
            try {
                coordinator.chooseFreshDeviceTarget()
                awaitIdle(coordinator)
                coordinator.resetUnlinkedFreshDeviceTarget()
                awaitIdle(coordinator)
                assertEquals(1, services.purgeCalls)
                // Because native refused purge (e.g. linked device), target intent MUST remain intact.
                assertNotNull(freshIntents.target())
                assertEquals(LocalSetupPhase.CHOOSE_ROUTE, coordinator.state.value.phase)
            } finally {
                coordinator.requestRetirement().await()
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun masterAddEmployeeDuplicatePreCheckOneClickCustodyAndDoubleTapSafety() = runBlocking {
        val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
        val base = Files.createTempDirectory(Path.of(System.getProperty("user.home")), ".wave1-parity-coord-", ownerOnly)
        try {
            val os = LinuxTestOs(base, N.binding(N.macIdentity))
            val slot = LocalTrainingCompositionSlot.TRAINING_1
            val profile = SelfOwnedNativeProfileV1.training(slot)
            val setupRoot = Files.createDirectory(base.resolve("setup-master"), ownerOnly)
            val storages = DesktopSetupStorages(setupRoot)
            val employeeIntents = LocalEmployeeSetupIntents(storages.employee)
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
                employeeSetupIntents = employeeIntents,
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
            try {
                // 1. Single-owner Create Store with OS-custodied Company Head.
                coordinator.createStoreWithSingleOwner(
                    LocalSetupQuickBranchInput(
                        branchName = "Custody Parity Cafe",
                        businessType = LocalBusinessType.CAFE,
                        currencyCode = "EGP",
                        taxRatePercent = "14",
                        ownerDisplayName = "Owner One",
                        ownerLogin = "owner.custody",
                        protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                    ),
                    "OwnerPass#2026!".toCharArray(),
                )
                val created = withTimeout(180_000L) { coordinator.state.first { it.work == null && it.phase == LocalSetupPhase.INSTALLATION_RETAINED } }
                assertNull(created.problem)
                assertTrue(created.localClientConnected)
                assertTrue(created.quickOwnerCustodyAvailable)
                val native = assertNotNull(created.native)
                val scope = BranchScope(native.organizationId, native.companyId, native.branchId)

                // 2. Master + Add Employee duplicate-username pre-check must refuse cleanly BEFORE
                //    markPreparing() without stranding intents or dropping localClientConnected.
                coordinator.openEmployeeEnrollment()
                awaitIdle(coordinator)
                coordinator.beginEmployeeEnrollment()
                awaitIdle(coordinator)
                val enrollmentDef = assertNotNull(coordinator.state.value.employeeEnrollment)
                val employeeActorId = enrollmentDef.actorId
                val dupAccount = LocalAccountProvisioning(
                    actorId = employeeActorId,
                    login = LocalLoginIdentifier("owner.custody"),
                    policy = ActivatedLocalPolicy(
                        scope = scope,
                        actorId = employeeActorId,
                        revision = Revision(0),
                        grants = listOf(PermissionGrant(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW)),
                        sessionPolicy = LocalSessionPolicy(2),
                        throttlePolicy = ThrottlePolicy(),
                        approvalPolicy = null,
                    ),
                    tokenPolicy = LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                    admittedDeviceIds = enrollmentDef.admittedDeviceIds,
                )
                coordinator.prepareEmployeeEnrollment(dupAccount)
                awaitIdle(coordinator)
                assertEquals(LocalSetupPhase.EMPLOYEE_ENROLLMENT, coordinator.state.value.phase)
                assertEquals(LocalSetupProblem.USERNAME_ALREADY_EXISTS, coordinator.state.value.problem)
                assertTrue(coordinator.state.value.localClientConnected)
                assertTrue(
                    employeeIntents.records(native.installationId, scope, native.deviceId).none { it.preparing },
                    "Duplicate username rejection must never strand a preparing intent marker",
                )

                // 3. Immediately retry with a fresh username and approve using 1-click OS custody
                //    (approveEmployeeEnrollmentWithCustody — zero manual Company Head password!).
                val cashierAccount = LocalAccountProvisioning(
                    actorId = employeeActorId,
                    login = LocalLoginIdentifier("cashier.custody"),
                    policy = ActivatedLocalPolicy(
                        scope = scope,
                        actorId = employeeActorId,
                        revision = Revision(0),
                        grants = listOf(PermissionGrant(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW)),
                        sessionPolicy = LocalSessionPolicy(2),
                        throttlePolicy = ThrottlePolicy(),
                        approvalPolicy = null,
                    ),
                    tokenPolicy = LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                    admittedDeviceIds = enrollmentDef.admittedDeviceIds,
                )
                coordinator.prepareEmployeeEnrollment(cashierAccount)
                awaitIdle(coordinator)
                val review = assertNotNull(coordinator.state.value.employeeEnrollment)
                assertEquals(LocalSetupEmployeeEnrollmentStage.REVIEW, review.stage)
                assertNull(coordinator.state.value.problem)

                coordinator.approveEmployeeEnrollmentWithCustody(review.reviewId)
                awaitIdle(coordinator)
                val approved = assertNotNull(coordinator.state.value.employeeEnrollment)
                assertEquals(LocalSetupEmployeeEnrollmentStage.APPROVED, approved.stage, "problem=${coordinator.state.value.problem}")

                coordinator.enrollApprovedEmployee(approved.reviewId, "CashierCustody#2026".toCharArray())
                awaitIdle(coordinator)
                val accountCreated = assertNotNull(coordinator.state.value.employeeEnrollment)
                assertEquals(LocalSetupEmployeeEnrollmentStage.ACCOUNT_CREATED, accountCreated.stage)

                coordinator.enrollEmployeeIntentJournal(accountCreated.reviewId)
                awaitIdle(coordinator)
                val journalOpened = assertNotNull(coordinator.state.value.employeeEnrollment)
                assertEquals(LocalSetupEmployeeEnrollmentStage.JOURNAL_OPENED, journalOpened.stage)

                coordinator.finishEmployeeEnrollment(journalOpened.reviewId)
                awaitIdle(coordinator)
                assertEquals(LocalSetupPhase.INSTALLATION_RETAINED, coordinator.state.value.phase)

                // Verify new cashier signs in cleanly.
                val signIn = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                    services.localClient.signIn("cashier.custody", "CashierCustody#2026".toCharArray()),
                )
                signIn.session.logout()

                // 4. Edit permissions with 1-click OS custody approval (approveEmployeePolicyWithCustody).
                coordinator.openEmployeePolicies()
                awaitIdle(coordinator)
                coordinator.beginEmployeePolicy()
                awaitIdle(coordinator)
                val policyDef = assertNotNull(coordinator.state.value.employeePolicy)
                assertEquals(LocalSetupEmployeePolicyStage.DEFINITION, policyDef.stage)
                val nextPolicy = ActivatedLocalPolicy(
                    scope = scope,
                    actorId = employeeActorId,
                    revision = Revision(1),
                    grants = listOf(
                        PermissionGrant(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW),
                        PermissionGrant(Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW),
                    ),
                    sessionPolicy = LocalSessionPolicy(2),
                    throttlePolicy = ThrottlePolicy(),
                    approvalPolicy = null,
                )
                coordinator.prepareEmployeePolicy(policyDef.reviewId, nextPolicy)
                awaitIdle(coordinator)
                val policyReview = assertNotNull(coordinator.state.value.employeePolicy)
                assertEquals(LocalSetupEmployeePolicyStage.REVIEW, policyReview.stage)

                coordinator.approveEmployeePolicyWithCustody(policyReview.reviewId)
                awaitIdle(coordinator)
                val policyApproved = assertNotNull(coordinator.state.value.employeePolicy)
                assertEquals(LocalSetupEmployeePolicyStage.APPROVED, policyApproved.stage, "problem=${coordinator.state.value.problem}")

                coordinator.activateApprovedEmployeePolicy(policyApproved.reviewId)
                awaitIdle(coordinator)
                val policyApplied = assertNotNull(coordinator.state.value.employeePolicy)
                assertEquals(LocalSetupEmployeePolicyStage.APPLIED, policyApplied.stage)

                coordinator.finishEmployeePolicy(policyApplied.reviewId)
                awaitIdle(coordinator)
                coordinator.closeEmployeePolicies()
                awaitIdle(coordinator)
                assertEquals(LocalSetupPhase.INSTALLATION_RETAINED, coordinator.state.value.phase)

                // 5. Rapid back-to-back Master cohost self-registrations must cleanly supersede
                //    an in-flight job without corrupting the latest PENDING status (P2 #5).
                coordinator.submitClientEmployeeRegistration(
                    displayName = "Rapid User A",
                    login = "rapid.user.a",
                    password = "RapidUserA#2026!".toCharArray(),
                    requestedRole = LocalEmployeeRolePreset.CASHIER,
                    requestedActions = emptySet(),
                    sourceDeviceName = "Master Register",
                )
                coordinator.submitClientEmployeeRegistration(
                    displayName = "Rapid User B",
                    login = "rapid.user.b",
                    password = "RapidUserB#2026!".toCharArray(),
                    requestedRole = LocalEmployeeRolePreset.CASHIER,
                    requestedActions = emptySet(),
                    sourceDeviceName = "Master Register",
                )
                withTimeout(10_000L) {
                    coordinator.state.first { s -> s.pendingEmployeeRegistrations.any { it.login == "rapid.user.b" } }
                }
                delay(250L)
                val settledRapid = coordinator.state.value
                assertEquals(LocalSelfRegistrationStatus.PENDING, settledRapid.clientRegistrationStatus)
                assertNull(settledRapid.clientRegistrationError)
                assertEquals(1, settledRapid.pendingEmployeeRegistrations.count { it.login == "rapid.user.b" })

                // 6. Missing head custody must fail closed with AUTHENTICATION_REFUSED and clear
                //    quickOwnerCustodyAvailable so the UI immediately falls back to manual head password.
                headCustody.clear()
                coordinator.approveEmployeeEnrollmentWithCustody(DomainId.random())
                assertEquals(LocalSetupProblem.AUTHENTICATION_REFUSED, coordinator.state.value.problem)
                assertEquals(false, coordinator.state.value.quickOwnerCustodyAvailable)
            } finally {
                withTimeout(60_000L) { coordinator.requestRetirement().await() }
            }
        } finally {
            base.toFile().deleteRecursively()
        }
    }
}
