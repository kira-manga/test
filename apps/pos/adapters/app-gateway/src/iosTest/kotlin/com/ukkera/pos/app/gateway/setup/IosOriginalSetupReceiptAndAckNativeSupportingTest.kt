package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.setup.LocalSetupBranchReview
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.database.IosSelfOwnedMasterService
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.database.OriginalInstallationReceiptResult
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.IosSelfOwnedInstallationOwner
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalAdministrationDirectory
import com.ukkera.pos.security.LocalAdministrationQuery
import com.ukkera.pos.security.LocalAdministrationReadResult
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.LocalTokenPolicy
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedIosActiveAppIdentityV2
import com.ukkera.pos.security.SelfOwnedIosCompositionNamespaceV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Genuine iOS Simulator E3-034 qualification tests (#447):
 * - Full shared [LocalSetupCoordinator] setup on iOS native custody ([IosLocalSetupNativeServices],
 *   [IosSelfOwnedEnrollmentSource], [IosSelfOwnedInstallationOwner], [IosSelfOwnedMasterService],
 *   Room v10, Keychain P-256 + AES-256-GCM, encrypted client journals).
 * - Original `LocalBranchInstallationReceiptV2` persistence, signed explicit native issuer ACK
 *   ([IosRecordedOriginalAcknowledgementV1]), interrupted pre-ACK recovery (`INSTALLATION_ACK_PENDING`),
 *   existing-only receipt reopen, locked redaction, and owner sign-in + least-privilege denial.
 */
@OptIn(ExperimentalForeignApi::class)
class IosOriginalSetupReceiptAndAckNativeSupportingTest {
    private val expectedTarget = SelfOwnedIosActiveAppIdentityV2(
        bundleIdentifier = "com.ukkera.pos.local",
        appIdGroup = "TESTTEAM01.com.ukkera.pos.local",
    )
    private val composition = SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.LIVE, null)
    private val installerSecret = "SyntheticIosInstaller-2026!Aa"
    private val headSecret = "SyntheticIosHead-2026!Bb"
    private val ownerPassword = "SyntheticIosOwner-2026!Cc"

    private fun createTempRoot(tag: String): String {
        val dir = "${NSTemporaryDirectory().trimEnd('/')}/ukkera-ios-e3-034-$tag-${DomainId.random().value}"
        check(
            NSFileManager.defaultManager.createDirectoryAtPath(
                dir,
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            ),
        ) { "Failed to create synthetic iOS test root: $dir" }
        return dir
    }

    private fun removeTempRoot(path: String) {
        NSFileManager.defaultManager.removeItemAtPath(path, error = null)
    }

    private fun firstAccount(review: LocalSetupBranchReview): LocalAccountProvisioning {
        val scope = BranchScope(review.organizationId, review.companyId, review.branchId)
        val actor = review.firstActorId
        val grants = listOf(
            PermissionGrant(
                permission = Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
                scope = scope,
                effect = GrantEffect.ALLOW,
            ),
        )
        return LocalAccountProvisioning(
            actorId = actor,
            login = LocalLoginIdentifier("owner.one"),
            policy = ActivatedLocalPolicy(
                scope = scope,
                actorId = actor,
                revision = Revision(0),
                grants = grants,
                sessionPolicy = LocalSessionPolicy(2),
                throttlePolicy = ThrottlePolicy(),
                approvalPolicy = null,
            ),
            tokenPolicy = LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
            admittedDeviceIds = setOf(review.deviceId),
        )
    }

    private suspend fun LocalSetupCoordinator.settle(
        expectedPhase: LocalSetupPhase,
        label: String,
    ): LocalSetupView {
        val settled = withTimeoutOrNull(180_000L) {
            state.first { it.work == null }
        } ?: fail("$label did not settle; phase=${state.value.phase} work=${state.value.work}")
        if (settled.phase != expectedPhase) {
            fail("$label: expected $expectedPhase, was ${settled.phase} problem=${settled.problem} native=${settled.nativeProblem}")
        }
        return settled
    }

    @Test
    fun iosOriginalSetupRecordsReceiptAndExplicitNativeAckAndReopensCleanly(): Unit = runBlocking {
        val base = createTempRoot("full-ack")
        try {
            // 1. Existing-only open MUST fail closed when no installation exists.
            val missing = assertIs<SelfOwnedNativeOpenResult.Unresolved>(
                IosSelfOwnedInstallationOwner.openForSimulatorFixture(composition, expectedTarget, base),
            )
            assertTrue(missing.reason != SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

            // 2. Full minimal genuine setup + receipt + explicit native ACK + cohost Client enrollment.
            val initialServices = IosLocalSetupNativeServices.forSimulatorFixture(
                composition = composition,
                expectedTarget = expectedTarget,
                containerBase = base,
                pauseBeforeExplicitAck = false,
            )
            val initial = initialServices.createCoordinator()
            val installedBranchId: DomainId
            val originalReceiptDigest: String
            try {
                initial.chooseNewLocalCompany()
                initial.prepareNewLocalCompany(
                    LocalSetupNewCompanyInput(
                        companyName = "Synthetic iOS Company",
                        installerName = "Synthetic Person",
                        installerLogin = "installer.one",
                        headName = "Synthetic Head",
                        headLogin = "head.one",
                        protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                    ),
                )
                val company = assertNotNull(initial.settle(LocalSetupPhase.COMPANY_REVIEW, "prepare company").companyReview)
                initial.completeNewLocalCompany(company.reviewId, installerSecret.toCharArray(), headSecret.toCharArray())
                initial.settle(LocalSetupPhase.COMPANY_RETAINED, "complete company")

                initial.prepareOriginalBranch("iOS Main Branch")
                val branch = assertNotNull(initial.settle(LocalSetupPhase.BRANCH_REVIEW, "prepare branch").branchReview)
                installedBranchId = branch.branchId
                initial.issueOriginalBranch(branch.reviewId, installerSecret.toCharArray())
                initial.settle(LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED, "issue iOS preparation packet")

                initial.prepareOriginalNativeTarget()
                initial.settle(LocalSetupPhase.ORIGINAL_TARGET_RETAINED, "prepare iOS target custody")

                initial.openOriginalFirstAccount()
                initial.settle(LocalSetupPhase.FIRST_ACCOUNT_DETAILS, "open installation Master")
                initial.prepareFirstAccount(LocalSetupFirstAccountInput(firstAccount(branch), Revision(1)))
                val review = assertNotNull(initial.settle(LocalSetupPhase.FIRST_ACCOUNT_REVIEW, "review first account").definitionReview)

                initial.installFirstAccount(review.reviewId, headSecret.toCharArray(), ownerPassword.toCharArray())
                val installed = initial.settle(LocalSetupPhase.INSTALLATION_RETAINED, "install first account with explicit ACK")
                val initialReceipt = assertNotNull(installed.receipt, "Expected recorded original installation receipt")
                originalReceiptDigest = initialReceipt.receiptDigest

                initial.enrollOriginalLocalClient()
                assertTrue(initial.settle(LocalSetupPhase.INSTALLATION_RETAINED, "enroll cohost client").localClientConnected)
            } finally {
                assertNotNull(withTimeoutOrNull(60_000L) { initial.requestRetirement().await(); true })
            }

            // 3. Direct existing-only receipt + explicit native ACK custody reopen verification.
            val receiptOpen = assertIs<SelfOwnedNativeOpenResult.Opened>(
                IosSelfOwnedInstallationOwner.openForSimulatorFixture(composition, expectedTarget, base),
            )
            val attachedReceipt = assertIs<LocalMasterInstallationReceiptOpenResult.Opened>(
                IosSelfOwnedMasterService.attachOriginalReceipt(receiptOpen.context),
            )
            try {
                val found = assertIs<OriginalInstallationReceiptResult.Found>(
                    attachedReceipt.client.recoverOriginalReceipt(),
                )
                assertEquals(originalReceiptDigest, found.receipt.digest.value)
                val wireBytes = found.receipt.copyWireBytes()
                assertTrue(wireBytes.isNotEmpty())
                // Verify re-read wire stability.
                val foundAgain = assertIs<OriginalInstallationReceiptResult.Found>(
                    attachedReceipt.client.recoverOriginalReceipt(),
                )
                assertContentEquals(wireBytes, foundAgain.receipt.copyWireBytes())
            } finally {
                attachedReceipt.close()
            }

            // 4. Cold reopen via fresh coordinator: locked redaction + exact receipt + owner sign-in + denial.
            val reopenedServices = IosLocalSetupNativeServices.forSimulatorFixture(
                composition = composition,
                expectedTarget = expectedTarget,
                containerBase = base,
            )
            val reopened = reopenedServices.createCoordinator()
            try {
                reopened.reopenRetainedMaster()
                val state = reopened.settle(LocalSetupPhase.INSTALLATION_RETAINED, "cold reopen retained Master")
                assertTrue(state.localClientConnected, "Cohost client must reconnect on reopen")
                assertTrue(state.locked, "Reopened presentation must start locked")
                assertNull(state.receipt, "Locked presentation must redact receipt details")

                reopened.resumePresentation()
                val unlocked = reopened.state.value
                assertFalse(unlocked.locked)
                assertEquals(originalReceiptDigest, assertNotNull(unlocked.receipt).receiptDigest)

                assertIs<SignInResult.Rejected>(
                    reopenedServices.localClient.signIn("owner.one", "wrong-synthetic-pass".toCharArray()),
                )
                val signedIn = assertIs<SignInResult.Authenticated<*>>(
                    reopenedServices.localClient.signIn("owner.one", ownerPassword.toCharArray()),
                )
                val session = signedIn.session as BranchUiSession
                try {
                    assertEquals(installedBranchId, session.display.branchId)
                    assertEquals("Synthetic iOS Company", session.display.companyName)
                    assertEquals("iOS Main Branch", session.display.branchName)
                    assertIs<LocalAdministrationReadResult.Denied>(
                        session.administration.read(LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS)),
                    )
                } finally {
                    session.close()
                }
            } finally {
                assertNotNull(withTimeoutOrNull(60_000L) { reopened.requestRetirement().await(); true })
            }
        } finally {
            removeTempRoot(base)
        }
    }

    @Test
    fun iosOriginalSetupInterruptBeforeExplicitAckRecoversAndVerifiesAcrossReopen(): Unit = runBlocking {
        val base = createTempRoot("pre-ack-interrupt")
        try {
            // 1. Install with explicit pre-ACK pause: Room v10 + receipt commit, explicit native ACK deferred.
            val pausedServices = IosLocalSetupNativeServices.forSimulatorFixture(
                composition = composition,
                expectedTarget = expectedTarget,
                containerBase = base,
                pauseBeforeExplicitAck = true,
            )
            val paused = pausedServices.createCoordinator()
            try {
                paused.chooseNewLocalCompany()
                paused.prepareNewLocalCompany(
                    LocalSetupNewCompanyInput(
                        companyName = "Synthetic iOS Ack Recovery Co",
                        installerName = "Synthetic Person",
                        installerLogin = "installer.one",
                        headName = "Synthetic Head",
                        headLogin = "head.one",
                        protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                    ),
                )
                val company = assertNotNull(paused.settle(LocalSetupPhase.COMPANY_REVIEW, "prepare company").companyReview)
                paused.completeNewLocalCompany(company.reviewId, installerSecret.toCharArray(), headSecret.toCharArray())
                paused.settle(LocalSetupPhase.COMPANY_RETAINED, "complete company")

                paused.prepareOriginalBranch("iOS Ack Branch")
                val branch = assertNotNull(paused.settle(LocalSetupPhase.BRANCH_REVIEW, "prepare branch").branchReview)
                paused.issueOriginalBranch(branch.reviewId, installerSecret.toCharArray())
                paused.settle(LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED, "issue iOS grant")

                paused.prepareOriginalNativeTarget()
                paused.settle(LocalSetupPhase.ORIGINAL_TARGET_RETAINED, "prepare target")

                paused.openOriginalFirstAccount()
                paused.settle(LocalSetupPhase.FIRST_ACCOUNT_DETAILS, "open Master")
                paused.prepareFirstAccount(LocalSetupFirstAccountInput(firstAccount(branch), Revision(1)))
                val review = assertNotNull(paused.settle(LocalSetupPhase.FIRST_ACCOUNT_REVIEW, "review first account").definitionReview)

                paused.installFirstAccount(review.reviewId, headSecret.toCharArray(), ownerPassword.toCharArray())
                val pendingAck = paused.settle(LocalSetupPhase.INSTALLATION_ACK_PENDING, "install paused before explicit ACK")
                assertFalse(pendingAck.localClientConnected, "Pending-ACK installation must not claim client ready")
                assertNull(pendingAck.receipt, "Pending-ACK presentation must redact receipt until explicit ACK completes")
            } finally {
                // Close owner BEFORE explicit ACK is recorded to simulate process interruption.
                assertNotNull(withTimeoutOrNull(60_000L) { paused.requestRetirement().await(); true })
            }

            // 2. Reopen after interruption: automatic startup does not claim operational while ACK is pending;
            //    explicit existing-only open must surface INSTALLATION_ACK_PENDING, then complete explicit ACK.
            val recoveryServices = IosLocalSetupNativeServices.forSimulatorFixture(
                composition = composition,
                expectedTarget = expectedTarget,
                containerBase = base,
                pauseBeforeExplicitAck = false,
            )
            val recovery = recoveryServices.createCoordinator()
            val expectedReceiptDigest: String
            try {
                recovery.reopenRetainedMaster()
                val autoSkipped = recovery.settle(
                    LocalSetupPhase.CHOOSE_ROUTE,
                    "automatic reopen must stay at CHOOSE_ROUTE while ACK is pending",
                )
                assertFalse(autoSkipped.localClientConnected)

                recovery.openOriginalFirstAccount()
                val reopenedPending = recovery.settle(
                    LocalSetupPhase.INSTALLATION_ACK_PENDING,
                    "reopen interrupted pre-ACK installation",
                )
                assertFalse(reopenedPending.localClientConnected)
                assertNull(reopenedPending.receipt)

                recovery.resumeOriginalInstallationAcknowledgement()
                val acknowledged = recovery.settle(LocalSetupPhase.INSTALLATION_RETAINED, "complete explicit native ACK")
                expectedReceiptDigest = assertNotNull(acknowledged.receipt).receiptDigest

                recovery.enrollOriginalLocalClient()
                assertTrue(recovery.settle(LocalSetupPhase.INSTALLATION_RETAINED, "enroll client after ACK").localClientConnected)
            } finally {
                assertNotNull(withTimeoutOrNull(60_000L) { recovery.requestRetirement().await(); true })
            }

            // 3. Final cold reopen verifies ACK survived close/reopen and owner authenticates cleanly.
            val finalServices = IosLocalSetupNativeServices.forSimulatorFixture(
                composition = composition,
                expectedTarget = expectedTarget,
                containerBase = base,
            )
            val finalCoordinator = finalServices.createCoordinator()
            try {
                finalCoordinator.reopenRetainedMaster()
                val ready = finalCoordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "final cold reopen")
                assertTrue(ready.localClientConnected && ready.locked)
                finalCoordinator.resumePresentation()
                assertEquals(expectedReceiptDigest, assertNotNull(finalCoordinator.state.value.receipt).receiptDigest)

                val signedIn = assertIs<SignInResult.Authenticated<*>>(
                    finalServices.localClient.signIn("owner.one", ownerPassword.toCharArray()),
                )
                (signedIn.session as BranchUiSession).close()
            } finally {
                assertNotNull(withTimeoutOrNull(60_000L) { finalCoordinator.requestRetirement().await(); true })
            }
        } finally {
            removeTempRoot(base)
        }
    }
}
