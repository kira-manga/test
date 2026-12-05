package com.ukkera.pos.app.gateway.setup.desktopmasterv2

import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.gateway.DesktopClientJournalStorages
import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.app.gateway.setup.DesktopLocalSetupExecution
import com.ukkera.pos.app.gateway.setup.DesktopMasterSetupNativeServices
import com.ukkera.pos.app.gateway.setup.DesktopMasterSetupPlatform
import com.ukkera.pos.app.gateway.setup.DesktopSetupStorages
import com.ukkera.pos.app.gateway.setup.LocalEmployeeSetupIntents
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchStorage
import com.ukkera.pos.app.gateway.setup.LocalMasterLifecycleIntentStore
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
import com.ukkera.pos.app.gateway.setup.LocalSetupClient
import com.ukkera.pos.app.gateway.setup.LocalSetupMaster
import com.ukkera.pos.app.gateway.setup.LocalSetupMasterOpenResult
import com.ukkera.pos.app.gateway.setup.LocalSetupNativeServices
import com.ukkera.pos.app.gateway.setup.independent.existingonlystartup.ExistingOnlyStartupFixtures
import com.ukkera.pos.app.setup.LocalSetupBranchReview
import com.ukkera.pos.app.setup.LocalSetupEmployeeEnrollmentStage
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyOutcome
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyStage
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.database.DesktopSelfOwnedMasterDiagnostics
import com.ukkera.pos.database.DesktopSelfOwnedMasterNativeOwner
import com.ukkera.pos.database.DesktopSelfOwnedMasterServiceFactory
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.DesktopMasterClientJournalCustody
import com.ukkera.pos.security.DesktopSelfOwnedEnrollmentSource
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalAdministrationDirectory
import com.ukkera.pos.security.LocalAdministrationQuery
import com.ukkera.pos.security.LocalAdministrationReadResult
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalTokenPolicy
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.OwnerAccess
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionLimits
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Self-authored (NOT independent) Linux end-to-end check of the desktop Master SERVICE same-device
 * original (cohost) Client. After the shared coordinator installs the original branch it drives,
 * through the SAME coordinator: first local client enrollment -> employee enrollment ceremony
 * (open/begin/prepare/head approval/account/intent journal/finish) -> head-approved employee policy
 * activation -> employee password sign-in through the published client gateway -> a permission the
 * employee lacks is refused by the Master. Journals use the service's own custody from the SAME
 * [LinuxTestOs] the Master uses (POSIX and software-key stand-ins), never the UI-process stores.
 * The original Client also enrolls its retail physical journals on that custody. Synthetic data
 * only. Self-authored, NOT independent. This proves no Windows/macOS native custody.
 */
class DesktopMasterCohostCeremoniesV2EndToEndTest {
    private val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
    // The real physical adapter refuses shared writable ancestors such as the system temp root.
    private val base: Path = Files.createTempDirectory(Path.of(System.getProperty("user.home")),
        ".desktop-master-cohost-", ownerOnly)
    private val os = LinuxTestOs(base, N.binding(N.macIdentity)) { System.err.println("Desktop cohost fixture $it") }
    private val slot = LocalTrainingCompositionSlot.TRAINING_1
    private val profile = SelfOwnedNativeProfileV1.training(slot)
    private val installerSecret = "synthetic-installer-pass"
    private val headSecret = "synthetic-head-pass-2026"
    private val ownerPassword = "synthetic-owner-pass-2026"
    private val employeeLogin = "employee.two"
    private val employeePassword = "synthetic-employee-pass-2026"

    private var custody: DesktopMasterClientJournalCustody? = null

    @AfterTest fun clean() { base.toFile().deleteRecursively() }

    private fun compose(
        storages: DesktopSetupStorages = DesktopSetupStorages(Files.createDirectory(base.resolve("setup"), ownerOnly)),
        launchStorage: LocalMasterLaunchStorage = storages.launch,
        observe: (DesktopMasterSetupNativeServices) -> LocalSetupNativeServices = { it },
    ): Pair<LocalSetupCoordinator, DesktopMasterSetupNativeServices> {
        val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        val services = DesktopMasterSetupNativeServices(DesktopMasterSetupPlatform(
            openProvisioner = { originalOnly -> DesktopSelfOwnedEnrollmentSource.open(os, profile, existingOriginal = originalOnly) },
            openTarget = { preparation ->
                if (preparation) DesktopSelfOwnedInstallationOwner.prepare(os, profile) else DesktopSelfOwnedInstallationOwner.open(os, profile)
            },
            factory = factory,
            identityStore = { error("The LAN host is not exercised by this check") },
            clientJournals = { DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile).also { custody = it }) },
        ), slot)
        return LocalSetupCoordinator(
            services = observe(services),
            employeeSetupIntents = LocalEmployeeSetupIntents(storages.employee),
            launchRecord = LocalMasterLaunchRecord(launchStorage),
            execution = DesktopLocalSetupExecution(),
            beforeRetirement = { _, _ -> },
            beforeClientHosting = {},
            lifecycleIntents = LocalMasterLifecycleIntentStore(storages.lifecycle),
            stopBindingIntents = LocalMasterLifecycleIntentStore(storages.stopBinding),
        ) to services
    }

    private suspend fun LocalSetupCoordinator.settle(expected: LocalSetupPhase, step: String): LocalSetupView {
        val settled = withTimeoutOrNull(180_000L) { state.first { it.work == null } }
            ?: fail("$step did not settle: phase=${state.value.phase} work=${state.value.work}")
        if (settled.phase != expected) {
            fail("$step: expected $expected, was ${settled.phase} problem=${settled.problem} native=${settled.nativeProblem}")
        }
        return settled
    }

    private fun grant(scope: BranchScope, actor: DomainId, action: SecurityAction, verb: PermissionVerb,
        targets: Set<DomainId>? = null) =
        PermissionGrant(Permission(action, verb), scope, GrantEffect.ALLOW, PermissionLimits(), OwnerAccess.OWN_ONLY,
            actor, targets, null)

    private fun firstAccount(review: LocalSetupBranchReview): LocalAccountProvisioning {
        val scope = BranchScope(review.organizationId, review.companyId, review.branchId)
        val actor = review.firstActorId
        val grants = listOf(
            grant(scope, actor, SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER, setOf(actor)),
            grant(scope, actor, SecurityAction.DEVICE_ADMINISTRATION, PermissionVerb.ADMINISTER, setOf(review.deviceId)),
            grant(scope, actor, SecurityAction.OPERATION_RESULT_RECOVERY, PermissionVerb.PERFORM))
        return LocalAccountProvisioning(actor, LocalLoginIdentifier("owner.one"),
            ActivatedLocalPolicy(scope, actor, Revision(0), grants, LocalSessionPolicy(2), ThrottlePolicy(), approvalPolicy = null),
            LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L), setOf(review.deviceId))
    }

    /** Second synthetic employee: no grants at revision zero. */
    private fun employeeAccount(actor: DomainId, scope: BranchScope, deviceId: DomainId): LocalAccountProvisioning =
        LocalAccountProvisioning(actor, LocalLoginIdentifier(employeeLogin),
            ActivatedLocalPolicy(scope, actor, Revision(0), emptyList(), LocalSessionPolicy(2), ThrottlePolicy(), approvalPolicy = null),
            LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L), setOf(deviceId))

    /** Next revision adds one unrelated grant; it never includes local account administration. */
    private fun employeePolicy(actor: DomainId, scope: BranchScope): ActivatedLocalPolicy =
        ActivatedLocalPolicy(scope, actor, Revision(1),
            listOf(grant(scope, actor, SecurityAction.SETUP_RESULT_READ, PermissionVerb.PERFORM)),
            LocalSessionPolicy(2), ThrottlePolicy(), approvalPolicy = null)

    private suspend fun installOriginal(setup: LocalSetupCoordinator) {
        setup.chooseNewLocalCompany()
        setup.prepareNewLocalCompany(LocalSetupNewCompanyInput("Synthetic Company", "Synthetic Person", "installer.one",
            "Synthetic Head", "head.one", SelfOwnedKeyProtectionV1.OS_ISOLATED))
        val company = assertNotNull(setup.settle(LocalSetupPhase.COMPANY_REVIEW, "prepare company").companyReview)
        setup.completeNewLocalCompany(company.reviewId, installerSecret.toCharArray(), headSecret.toCharArray())
        setup.settle(LocalSetupPhase.COMPANY_RETAINED, "complete company")
        setup.prepareOriginalBranch("Main Branch")
        val branch = assertNotNull(setup.settle(LocalSetupPhase.BRANCH_REVIEW, "prepare branch").branchReview)
        setup.issueOriginalBranch(branch.reviewId, installerSecret.toCharArray())
        setup.settle(LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED, "issue V2 grant")
        setup.prepareOriginalNativeTarget()
        setup.settle(LocalSetupPhase.ORIGINAL_TARGET_RETAINED, "prepare original target")
        setup.openOriginalFirstAccount()
        setup.settle(LocalSetupPhase.FIRST_ACCOUNT_DETAILS, "open installation Master")
        setup.prepareFirstAccount(LocalSetupFirstAccountInput(firstAccount(branch), Revision(1)))
        val review = assertNotNull(setup.settle(LocalSetupPhase.FIRST_ACCOUNT_REVIEW, "review first account").definitionReview)
        setup.installFirstAccount(review.reviewId, headSecret.toCharArray(), ownerPassword.toCharArray())
        var installed = withTimeoutOrNull(180_000L) { setup.state.first { it.work == null } } ?: fail("install did not settle")
        if (installed.phase == LocalSetupPhase.INSTALLATION_ACK_PENDING) {
            setup.resumeOriginalInstallationAcknowledgement()
            installed = setup.settle(LocalSetupPhase.INSTALLATION_RETAINED, "resume acknowledgement")
        }
        assertEquals(LocalSetupPhase.INSTALLATION_RETAINED, installed.phase,
            "install: problem=${installed.problem} native=${installed.nativeProblem}")
    }

    @Test
    fun sharedCoordinatorDrivesDesktopMasterCohostCeremonies(): Unit = runBlocking {
        val (setup, services) = compose()
        try {
            installOriginal(setup)

            // 1. Same-device original Client over the service's own journal custody.
            setup.enrollOriginalLocalClient()
            val connected = setup.settle(LocalSetupPhase.INSTALLATION_RETAINED, "enroll original local client")
            assertTrue(connected.localClientConnected, "client: problem=${connected.problem} native=${connected.nativeProblem}")
            assertTrue(services.localClient.configured, "the connected client gateway is published")
            // Retail/FOOD physical recording enrolled its original catalogue on the service's own custody,
            // in this training slot's own namespace (never the live one).
            val parent = assertNotNull(custody).parentDirectory
            assertFalse(Files.exists(parent.resolve("ukkera-desktop-master-physical-journals-v1")), "no live physical namespace in training")
            val physicalRoot = parent.resolve("ukkera-desktop-master-physical-journals-training-v1")
            assertTrue(Files.isDirectory(physicalRoot, java.nio.file.LinkOption.NOFOLLOW_LINKS), "original physical journals enrolled")

            // 2. Employee enrollment ceremony for a second synthetic employee.
            setup.openEmployeeEnrollment()
            val opened = setup.settle(LocalSetupPhase.EMPLOYEE_ENROLLMENT, "open employee enrollment")
            assertEquals(true, opened.employeeEnrollments?.newDefinitionAvailable, "no prior enrollment blocks a new one")
            setup.beginEmployeeEnrollment()
            val definition = assertNotNull(setup.settle(LocalSetupPhase.EMPLOYEE_ENROLLMENT, "begin employee enrollment")
                .employeeEnrollment)
            assertEquals(LocalSetupEmployeeEnrollmentStage.DEFINITION, definition.stage)
            val employee = definition.actorId
            setup.prepareEmployeeEnrollment(employeeAccount(employee, definition.scope, definition.admittedDeviceIds.single()))
            val reviewed = assertNotNull(setup.settle(LocalSetupPhase.EMPLOYEE_ENROLLMENT, "prepare employee enrollment")
                .employeeEnrollment)
            assertEquals(LocalSetupEmployeeEnrollmentStage.REVIEW, reviewed.stage, "prepare: ${setup.state.value.problem}")
            setup.approveEmployeeEnrollment(reviewed.reviewId, headSecret.toCharArray())
            val approved = assertNotNull(setup.settle(LocalSetupPhase.EMPLOYEE_ENROLLMENT, "approve employee enrollment")
                .employeeEnrollment)
            assertEquals(LocalSetupEmployeeEnrollmentStage.APPROVED, approved.stage, "approve: ${setup.state.value.problem}")
            setup.enrollApprovedEmployee(approved.reviewId, employeePassword.toCharArray())
            val created = assertNotNull(setup.settle(LocalSetupPhase.EMPLOYEE_ENROLLMENT, "enroll employee account")
                .employeeEnrollment)
            assertEquals(LocalSetupEmployeeEnrollmentStage.ACCOUNT_CREATED, created.stage, "account: ${setup.state.value.problem}")
            setup.enrollEmployeeIntentJournal(created.reviewId)
            val journal = assertNotNull(setup.settle(LocalSetupPhase.EMPLOYEE_ENROLLMENT, "enroll employee intent journal")
                .employeeEnrollment)
            assertEquals(LocalSetupEmployeeEnrollmentStage.JOURNAL_OPENED, journal.stage, "journal: ${setup.state.value.problem}")
            setup.finishEmployeeEnrollment(journal.reviewId)
            setup.settle(LocalSetupPhase.INSTALLATION_RETAINED, "finish employee enrollment")

            // 3. Head-approved policy change for that employee.
            setup.openEmployeePolicies()
            setup.settle(LocalSetupPhase.EMPLOYEE_POLICY, "open employee policies")
            setup.beginEmployeePolicy()
            val policyDefinition = assertNotNull(setup.settle(LocalSetupPhase.EMPLOYEE_POLICY, "begin employee policy")
                .employeePolicy)
            assertEquals(LocalSetupEmployeePolicyStage.DEFINITION, policyDefinition.stage)
            val nextPolicy = employeePolicy(employee, definition.scope)
            setup.prepareEmployeePolicy(policyDefinition.reviewId, nextPolicy)
            val policyReview = assertNotNull(setup.settle(LocalSetupPhase.EMPLOYEE_POLICY, "prepare employee policy")
                .employeePolicy)
            assertEquals(LocalSetupEmployeePolicyStage.REVIEW, policyReview.stage, "policy prepare: ${setup.state.value.problem}")
            setup.approveEmployeePolicy(policyReview.reviewId, headSecret.toCharArray())
            val policyApproved = assertNotNull(setup.settle(LocalSetupPhase.EMPLOYEE_POLICY, "approve employee policy")
                .employeePolicy)
            assertEquals(LocalSetupEmployeePolicyStage.APPROVED, policyApproved.stage, "policy approve: ${setup.state.value.problem}")
            setup.activateApprovedEmployeePolicy(policyApproved.reviewId)
            val applied = assertNotNull(setup.settle(LocalSetupPhase.EMPLOYEE_POLICY, "activate employee policy")
                .employeePolicy)
            assertEquals(LocalSetupEmployeePolicyStage.APPLIED, applied.stage, "policy activate: ${setup.state.value.problem}")
            assertEquals(LocalSetupEmployeePolicyOutcome.APPLIED, applied.outcome)
            assertNotNull(applied.eventId)

            // 4. The employee authenticates through the published client gateway with its password.
            val signedIn = services.localClient.signIn(employeeLogin, employeePassword.toCharArray())
            val session = assertIs<SignInResult.Authenticated<*>>(signedIn, "employee sign-in: $signedIn").session
                as com.ukkera.pos.app.BranchUiSession
            try {
                assertEquals(employee, session.display.actorId)
                // 5. A permission it lacks (local account administration) is refused by the Master.
                val read = session.administration.read(LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS))
                assertEquals(LocalAdministrationReadResult.Denied, read, "administration read without the grant")
            } finally { session.close() }
            // A wrong password is never accepted.
            assertIs<SignInResult.Rejected>(services.localClient.signIn(employeeLogin, "wrong-synthetic-pass".toCharArray()))
        } finally {
            assertNotNull(withTimeoutOrNull(60_000L) { setup.requestRetirement().await(); true },
                "The original native service must confirm retirement")
        }
    }

    /**
     * Linux native supporting run of the frozen published-RUN mismatch expectation.
     * The recorder delegates to the actual services and returns the exact acquired owners.
     */
    @Test
    fun existingNativeMasterWithdrawsTheExactOwnerAfterForeignRun(): Unit = runBlocking {
        val storages = DesktopSetupStorages(Files.createDirectory(base.resolve("setup"), ownerOnly))
        val (initial, _) = compose(storages)
        try {
            installOriginal(initial)
            initial.enrollOriginalLocalClient()
            assertTrue(initial.settle(LocalSetupPhase.INSTALLATION_RETAINED, "enroll original client").localClientConnected)
        } finally {
            initial.retireAndAwait()
        }

        var launchWrites = 0
        val launch = object : LocalMasterLaunchStorage by storages.launch {
            override fun replaceAndForce(bytes: ByteArray) {
                storages.launch.replaceAndForce(bytes)
                launchWrites++
            }
        }
        lateinit var observed: ObservedStartupServices
        val (setup, services) = compose(storages, launch) {
            ObservedStartupServices(it).also { observation -> observed = observation }
        }
        try {
            setup.reopenRetainedMaster()
            val reopened = setup.settle(LocalSetupPhase.INSTALLATION_RETAINED, "automatic existing-only reopen")
            val target = observed.targets.single()
            val master = observed.masters.single()
            val client = observed.clients.single()
            val (publishedOwner, publishedClient) = observed.publications.single()
            assertSame(client, publishedClient)
            assertTrue(reopened.localClientConnected && reopened.locked)
            assertTrue(client.isCurrent() && services.localClient.configured)
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, master.mode.value)
            assertTrue(assertIs<LocalMasterLaunchRecord.Read.Running>(LocalMasterLaunchRecord(launch).read())
                .matches(target.materialAtOpen.coordinates))

            setup.resumePresentation()
            assertFalse(setup.state.value.locked)
            val foreign = assertNotNull(ExistingOnlyStartupFixtures.record("REC-RUN-FOREIGN-ALL").bytes)
            storages.launch.replaceAndForce(foreign)
            assertFalse(assertIs<LocalMasterLaunchRecord.Read.Running>(LocalMasterLaunchRecord(launch).read())
                .matches(target.materialAtOpen.coordinates))

            setup.openOriginalFirstAccount()
            val refused = setup.settle(LocalSetupPhase.CHOOSE_ROUTE, "refuse foreign retained RUN")
            assertEquals(LocalSetupProblem.STATE_UNCERTAIN, refused.problem)
            assertFalse(refused.localClientConnected || refused.localClientConnectionAvailable)
            assertFalse(services.localClient.configured || client.isCurrent())
            assertNull(services.localClient.role.first())
            assertEquals(LocalMasterLifecycleMode.UNRESOLVED, master.mode.value)
            assertEquals(1, observed.withdrawals.size, "Actual withdrawal attempts")
            assertSame(publishedOwner, observed.withdrawals.single())
            assertSame(target, observed.targets.single())
            assertSame(master, observed.masters.single())
            assertSame(client, observed.clients.single())
            assertEquals(1, observed.publications.size)
            assertEquals(listOf(false), observed.targetPreparations)
            assertEquals(1, observed.masterAttempts)
            assertEquals(listOf(LocalOriginalClientJournalAction.REOPEN_EXISTING), observed.clientActions)
            assertEquals(0, launchWrites)
            assertContentEquals(foreign, storages.launch.read())
            println("OWNED-PUBLISHED-RUN-MISMATCH STATE_UNCERTAIN exact withdrawal=1 replacement=0 launch writes=0")
        } finally {
            setup.retireAndAwait()
        }
        assertEquals(LocalMasterLifecycleMode.CLOSED, observed.masters.single().mode.value)
        assertEquals(1, observed.withdrawals.size, "Close must join the same withdrawal")
        println("OWNED-PUBLISHED-RUN-MISMATCH confirmed native close")
    }

    private suspend fun LocalSetupCoordinator.retireAndAwait() {
        assertNotNull(withTimeoutOrNull(60_000L) { requestRetirement().await(); true },
            "The original native service must confirm retirement")
    }

    private class ObservedStartupServices(private val actual: DesktopMasterSetupNativeServices) :
        LocalSetupNativeServices by actual {
        val targets = mutableListOf<SelfOwnedLocalSecurityContext>()
        val targetPreparations = mutableListOf<Boolean>()
        var masterAttempts = 0
            private set
        val clientActions = mutableListOf<LocalOriginalClientJournalAction>()
        val masters = mutableListOf<LocalSetupMaster>()
        val clients = mutableListOf<LocalSetupClient>()
        val publications = mutableListOf<Pair<Any, LocalSetupClient>>()
        val withdrawals = mutableListOf<Any>()

        override suspend fun openTarget(preparation: Boolean): SelfOwnedNativeOpenResult {
            targetPreparations += preparation
            return actual.openTarget(preparation).also { result ->
                if (result is SelfOwnedNativeOpenResult.Opened) targets += result.context
            }
        }

        override suspend fun openMaster(context: SelfOwnedLocalSecurityContext): LocalSetupMasterOpenResult {
            masterAttempts++
            return actual.openMaster(context).also { result ->
                if (result is LocalSetupMasterOpenResult.Opened) masters += result.master
            }
        }

        override suspend fun connectClient(master: LocalSetupMaster, action: LocalOriginalClientJournalAction): LocalSetupClient? {
            clientActions += action
            return actual.connectClient(master, action).also { client -> if (client != null) clients += client }
        }

        override fun publishClient(owner: Any, client: LocalSetupClient) {
            actual.publishClient(owner, client)
            publications += owner to client
        }

        override fun withdrawClient(owner: Any) {
            actual.withdrawClient(owner)
            withdrawals += owner
        }
    }
}
