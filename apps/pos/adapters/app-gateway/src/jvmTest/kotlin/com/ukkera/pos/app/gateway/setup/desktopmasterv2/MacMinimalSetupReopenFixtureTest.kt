package com.ukkera.pos.app.gateway.setup.desktopmasterv2

import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalSessionEndResult
import com.ukkera.pos.app.SignInFailure
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.gateway.DesktopClientJournalStorages
import com.ukkera.pos.app.gateway.setup.DesktopLocalSetupExecution
import com.ukkera.pos.app.gateway.setup.DesktopMasterSetupNativeServices
import com.ukkera.pos.app.gateway.setup.DesktopMasterSetupPlatform
import com.ukkera.pos.app.gateway.setup.DesktopSetupStorages
import com.ukkera.pos.app.gateway.setup.LocalEmployeeSetupIntents
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLifecycleIntentStore
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
import com.ukkera.pos.app.setup.LocalSetupBranchReview
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.database.DesktopSelfOwnedMasterDiagnostics
import com.ukkera.pos.database.DesktopSelfOwnedMasterNativeOwner
import com.ukkera.pos.database.DesktopSelfOwnedMasterServiceFactory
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
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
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
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Linux-profile simulation fixture (classified separately from genuine macOS target custody;
 * see [MacOriginalSetupReopenNativeProbe] for E3-027 / #247 / #446 genuine macOS native custody).
 *
 * Uses `LinuxTestOs` with a macOS identity to exercise shared [LocalSetupCoordinator], Room v10,
 * simulated `os.nextBoot()`, cold reopen, and password sign-in on Linux CI hosts. This is NOT
 * macOS native target custody evidence (`MacDesktopOriginalOs`).
 */
class MacMinimalSetupReopenFixtureTest {
    private val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
    private val base: Path = Files.createTempDirectory(
        Path.of(System.getProperty("user.home")),
        ".mac-master-setup-reopen-",
        ownerOnly,
    )
    private val os = LinuxTestOs(base, N.binding(N.macIdentity))
    private val slot = LocalTrainingCompositionSlot.TRAINING_1
    private val profile = SelfOwnedNativeProfileV1.training(slot)
    private val installerSecret = "synthetic-mac-installer-pass"
    private val headSecret = "synthetic-mac-head-pass-2026"
    private val ownerPassword = "synthetic-mac-owner-pass-2026"

    @AfterTest fun clean() { base.toFile().deleteRecursively() }

    private fun compose(storages: DesktopSetupStorages): Pair<LocalSetupCoordinator, DesktopMasterSetupNativeServices> {
        val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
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
                identityStore = { error("LAN identity store is not exercised by this minimal setup/reopen fixture") },
                clientJournals = {
                    DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile))
                },
            ),
            slot,
        )
        return LocalSetupCoordinator(
            services = services,
            employeeSetupIntents = LocalEmployeeSetupIntents(storages.employee),
            launchRecord = LocalMasterLaunchRecord(storages.launch),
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

    private fun firstAccount(review: LocalSetupBranchReview): LocalAccountProvisioning {
        val scope = BranchScope(review.organizationId, review.companyId, review.branchId)
        val actor = review.firstActorId
        fun grant(action: SecurityAction, verb: PermissionVerb, targets: Set<DomainId>? = null) =
            PermissionGrant(Permission(action, verb), scope, GrantEffect.ALLOW, PermissionLimits(), OwnerAccess.OWN_ONLY, actor, targets, null)
        val grants = listOf(
            grant(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER, setOf(actor)),
            grant(SecurityAction.DEVICE_ADMINISTRATION, PermissionVerb.ADMINISTER, setOf(review.deviceId)),
            grant(SecurityAction.OPERATION_RESULT_RECOVERY, PermissionVerb.PERFORM),
        )
        return LocalAccountProvisioning(
            actor,
            LocalLoginIdentifier("owner.one"),
            ActivatedLocalPolicy(scope, actor, Revision(0), grants, LocalSessionPolicy(2), ThrottlePolicy(), approvalPolicy = null),
            LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
            setOf(review.deviceId),
        )
    }

    @Test
    fun macProfileMinimalGenuineSetupReopensAfterRebootAndAuthenticates(): Unit = runBlocking {
        // 1. Existing-only open MUST fail closed when no installation exists.
        val missing = assertIs<SelfOwnedNativeOpenResult.Unresolved>(
            DesktopSelfOwnedInstallationOwner.open(os, profile),
        )
        assertTrue(missing.reason != SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

        val storages = DesktopSetupStorages(Files.createDirectory(base.resolve("setup"), ownerOnly))

        // 2. Full minimal genuine setup + cohost local client enrollment + retirement.
        val (initial, _) = compose(storages)
        val installedBranchId: DomainId
        try {
            initial.chooseNewLocalCompany()
            initial.prepareNewLocalCompany(
                LocalSetupNewCompanyInput(
                    "Synthetic macOS Company",
                    "Synthetic Person",
                    "installer.one",
                    "Synthetic Head",
                    "head.one",
                    SelfOwnedKeyProtectionV1.OS_ISOLATED,
                ),
            )
            val company = assertNotNull(initial.settle(LocalSetupPhase.COMPANY_REVIEW, "prepare company").companyReview)
            initial.completeNewLocalCompany(company.reviewId, installerSecret.toCharArray(), headSecret.toCharArray())
            initial.settle(LocalSetupPhase.COMPANY_RETAINED, "complete company")
            initial.prepareOriginalBranch("macOS Main Branch")
            val branch = assertNotNull(initial.settle(LocalSetupPhase.BRANCH_REVIEW, "prepare branch").branchReview)
            installedBranchId = branch.branchId
            initial.issueOriginalBranch(branch.reviewId, installerSecret.toCharArray())
            initial.settle(LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED, "issue V2 grant")
            initial.prepareOriginalNativeTarget()
            initial.settle(LocalSetupPhase.ORIGINAL_TARGET_RETAINED, "prepare target")
            initial.openOriginalFirstAccount()
            initial.settle(LocalSetupPhase.FIRST_ACCOUNT_DETAILS, "open installation Master")
            initial.prepareFirstAccount(LocalSetupFirstAccountInput(firstAccount(branch), Revision(1)))
            val review = assertNotNull(initial.settle(LocalSetupPhase.FIRST_ACCOUNT_REVIEW, "review first account").definitionReview)
            initial.installFirstAccount(review.reviewId, headSecret.toCharArray(), ownerPassword.toCharArray())
            var installed = withTimeoutOrNull(180_000L) { initial.state.first { it.work == null } } ?: fail("install did not settle")
            if (installed.phase == LocalSetupPhase.INSTALLATION_ACK_PENDING) {
                initial.resumeOriginalInstallationAcknowledgement()
                installed = initial.settle(LocalSetupPhase.INSTALLATION_RETAINED, "resume ack")
            }
            assertEquals(LocalSetupPhase.INSTALLATION_RETAINED, installed.phase)
            initial.enrollOriginalLocalClient()
            assertTrue(initial.settle(LocalSetupPhase.INSTALLATION_RETAINED, "enroll client").localClientConnected)
        } finally {
            assertNotNull(withTimeoutOrNull(60_000L) { initial.requestRetirement().await(); true })
        }

        // 3. Simulate full OS reboot and cold reopen existing Master + Room v10 + Client.
        os.nextBoot()
        val (reopenedSetup, reopenedServices) = compose(storages)
        try {
            reopenedSetup.reopenRetainedMaster()
            val reopened = reopenedSetup.settle(LocalSetupPhase.INSTALLATION_RETAINED, "cold reopen after reboot")
            assertTrue(reopened.localClientConnected && reopened.locked)

            reopenedSetup.resumePresentation()
            assertFalse(reopenedSetup.state.value.locked)

            // 4. Real password authentication and authorized administration read on reopened Room v10.
            // Also exercises immediate sequential wrong->valid sign-in retries so signingIn release
            // happens-before the prior signIn() return (regression check for ownedWork completion race).
            repeat(3) { cycle ->
                val wrong = assertIs<SignInResult.Rejected>(
                    reopenedServices.localClient.signIn("owner.one", "wrong-synthetic-pass".toCharArray()),
                    "Wrong password must be rejected on cycle $cycle",
                )
                assertEquals(SignInFailure.DENIED, wrong.reason, "Wrong password on cycle $cycle must fail DENIED, not RETRY_LATER")
                val signedIn = assertIs<SignInResult.Authenticated<*>>(
                    reopenedServices.localClient.signIn("owner.one", ownerPassword.toCharArray()),
                    "Immediate valid password after wrong password on cycle $cycle must authenticate",
                )
                val session = signedIn.session as BranchUiSession
                try {
                    assertEquals(installedBranchId, session.display.branchId)
                    assertEquals("Synthetic macOS Company", session.display.companyName)
                    assertEquals("macOS Main Branch", session.display.branchName)
                    // Reopened Master enforces least-privilege authorization (ungranted directory read fails closed).
                    assertIs<LocalAdministrationReadResult.Denied>(
                        session.administration.read(LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS)),
                    )
                    if (cycle < 2) {
                        assertEquals(LocalSessionEndResult.REVOKED, session.logout())
                    }
                } finally {
                    session.close()
                }
            }
        } finally {
            assertNotNull(withTimeoutOrNull(60_000L) { reopenedSetup.requestRetirement().await(); true })
        }
    }
}
