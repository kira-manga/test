package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.setup.LocalSetupBranchReview
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.CompanyBusinessPublicationKind
import com.ukkera.pos.security.CompanyBusinessPublicationProposal
import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.IosSelfOwnedInstallationOwner
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalCompanyAuthorityFailure
import com.ukkera.pos.security.LocalCompanyAuthorityResult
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
import com.ukkera.pos.security.readOriginalBusinessPublications
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Genuine iOS Simulator qualification test for iOS Master commerce runtime verification and
 * native company business publication signing/verification:
 * - Proves [IosSelfOwnedMasterService] operational runtime verifier qualifies genuine reads
 *   across Catalog, Checkout, Orders, and Cash drawer (no `UnqualifiedMasterRuntime` refusal).
 * - Proves [IosSelfOwnedNativeContextController.readOriginalBusinessPublications] produces real
 *   CryptoKit Ed25519 + Keychain P-256 root-endorsed company publications, rejects wrong head
 *   passwords and tampered bytes, persists across cold reopen, and wires `companyCatalog.configured == true`.
 */
@OptIn(ExperimentalForeignApi::class)
class IosMasterCommerceAndPublicationsNativeTest {
    private val expectedTarget = SelfOwnedIosActiveAppIdentityV2(
        bundleIdentifier = "com.ukkera.pos.local",
        appIdGroup = "TESTTEAM01.com.ukkera.pos.local",
    )
    private val composition = SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.LIVE, null)
    private val installerSecret = "SyntheticIosInstaller-2026!Aa"
    private val headSecret = "SyntheticIosHead-2026!Bb"
    private val ownerPassword = "SyntheticIosOwner-2026!Cc"

    private fun createTempRoot(tag: String): String {
        val dir = "${NSTemporaryDirectory().trimEnd('/')}/ukkera-ios-commerce-$tag-${DomainId.random().value}"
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
            SecurityAction.CATALOG_READ,
            SecurityAction.CATALOG_ACTIVATE,
            SecurityAction.ORDER_READ,
            SecurityAction.ORDER_CREATE,
            SecurityAction.CASH_READ,
        ).map { action ->
            PermissionGrant(
                permission = Permission(action, PermissionVerb.PERFORM),
                scope = scope,
                effect = GrantEffect.ALLOW,
            )
        }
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
    fun iosMasterSignsVerifiesBusinessPublicationsAndServesOperationalCommerceReads(): Unit = runBlocking {
        val base = createTempRoot("master-commerce")
        try {
            val companyScope: CompanyScope
            val services = IosLocalSetupNativeServices.forSimulatorFixture(
                composition = composition,
                expectedTarget = expectedTarget,
                containerBase = base,
            )
            val coordinator = services.createCoordinator()
            try {
                coordinator.chooseNewLocalCompany()
                coordinator.prepareNewLocalCompany(
                    LocalSetupNewCompanyInput(
                        companyName = "Synthetic iOS Commerce Co",
                        installerName = "Synthetic Installer",
                        installerLogin = "installer.one",
                        headName = "Synthetic Head",
                        headLogin = "head.one",
                        protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                    ),
                )
                val company = assertNotNull(coordinator.settle(LocalSetupPhase.COMPANY_REVIEW, "prepare company").companyReview)
                coordinator.completeNewLocalCompany(company.reviewId, installerSecret.toCharArray(), headSecret.toCharArray())
                coordinator.settle(LocalSetupPhase.COMPANY_RETAINED, "complete company")

                coordinator.prepareOriginalBranch("iOS Commerce Branch")
                val branch = assertNotNull(coordinator.settle(LocalSetupPhase.BRANCH_REVIEW, "prepare branch").branchReview)
                companyScope = CompanyScope(branch.organizationId, branch.companyId)
                coordinator.issueOriginalBranch(branch.reviewId, installerSecret.toCharArray())
                coordinator.settle(LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED, "issue iOS branch grant")

                coordinator.prepareOriginalNativeTarget()
                coordinator.settle(LocalSetupPhase.ORIGINAL_TARGET_RETAINED, "prepare iOS target custody")

                coordinator.openOriginalFirstAccount()
                coordinator.settle(LocalSetupPhase.FIRST_ACCOUNT_DETAILS, "open operational iOS Master")
                coordinator.prepareFirstAccount(LocalSetupFirstAccountInput(firstAccount(branch), Revision(1)))
                val review = assertNotNull(coordinator.settle(LocalSetupPhase.FIRST_ACCOUNT_REVIEW, "review first account").definitionReview)

                coordinator.installFirstAccount(review.reviewId, headSecret.toCharArray(), ownerPassword.toCharArray())
                coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "install first account with explicit ACK")

                coordinator.enrollOriginalLocalClient()
                assertTrue(coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "enroll cohost client").localClientConnected)

                // Sign in as the operational iOS Master owner and verify commerce reads + publication wiring.
                val signedIn = assertIs<SignInResult.Authenticated<*>>(
                    services.localClient.signIn("owner.one", ownerPassword.toCharArray()),
                )
                val session = signedIn.session as BranchUiSession
                try {
                    assertTrue(session.companyCatalog.configured, "iOS Master must expose configured company publications")
                    for (workflow in listOf(
                        LocalWorkflow.CATALOG,
                        LocalWorkflow.CHECKOUT,
                        LocalWorkflow.ORDERS,
                        LocalWorkflow.CASH,
                    )) {
                        val result = session.workflows.read(LocalWorkflowQuery(workflow))
                        assertIs<LocalReadResult.Available>(
                            result,
                            "Operational iOS Master read for $workflow must succeed cleanly; got $result",
                        )
                    }
                } finally {
                    session.close()
                }
            } finally {
                assertNotNull(withTimeoutOrNull(60_000L) { coordinator.requestRetirement().await(); true })
            }

            // Direct native publication ceremony verification: prepare -> wrong password refused ->
            // real head approval -> Ed25519 + P-256 root endorsement -> tamper rejection -> cold reopen persistence.
            val openedContext = assertIs<SelfOwnedNativeOpenResult.Opened>(
                IosSelfOwnedInstallationOwner.openForSimulatorFixture(composition, expectedTarget, base),
            ).context
            val canonicalContent = (CompanyBusinessPublicationKind.CATALOG_SKU_V1.domain + "synthetic-sku-payload-v1").encodeToByteArray()
            val publicationId = DomainId.random()
            val entityId = DomainId.random()
            val signedKeyId: DomainId
            val signedHex: String
            try {
                val publications = assertIs<LocalCompanyAuthorityResult.Value<*>>(
                    openedContext.readOriginalBusinessPublications(),
                ).value as com.ukkera.pos.security.LocalCompanyBusinessPublications

                val proposal = CompanyBusinessPublicationProposal(
                    company = companyScope,
                    kind = CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    publicationId = publicationId,
                    entityId = entityId,
                    canonicalContent = canonicalContent,
                )
                val action = assertIs<LocalCompanyAuthorityResult.Value<*>>(
                    publications.prepare(proposal),
                ).value as com.ukkera.pos.security.CompanyBusinessPublicationAction

                val approved = assertIs<LocalCompanyAuthorityResult.Value<*>>(
                    publications.approve(action, "head.one", headSecret.toCharArray()),
                ).value as com.ukkera.pos.security.CompanyBusinessPublicationOutput
                signedKeyId = approved.signingKeyId
                signedHex = approved.signatureHex

                assertTrue(
                    publications.trust.verify(companyScope, signedKeyId, canonicalContent, signedHex),
                    "Genuine iOS Ed25519 + P-256 root-endorsed publication must verify",
                )
                val tamperedContent = canonicalContent.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 1).toByte() }
                assertFalse(
                    publications.trust.verify(companyScope, signedKeyId, tamperedContent, signedHex),
                    "Tampered canonical content must fail verification",
                )
                val tamperedSig = (if (signedHex.startsWith("0")) "1" else "0") + signedHex.drop(1)
                assertFalse(
                    publications.trust.verify(companyScope, signedKeyId, canonicalContent, tamperedSig),
                    "Tampered Ed25519 signature must fail verification",
                )

                // Verify wrong company-head password fails closed and activates durable throttling.
                val secondProposal = CompanyBusinessPublicationProposal(
                    company = companyScope,
                    kind = CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    publicationId = DomainId.random(),
                    entityId = DomainId.random(),
                    canonicalContent = (CompanyBusinessPublicationKind.CATALOG_SKU_V1.domain + "synthetic-sku-payload-v2").encodeToByteArray(),
                )
                val secondAction = assertIs<LocalCompanyAuthorityResult.Value<*>>(
                    publications.prepare(secondProposal),
                ).value as com.ukkera.pos.security.CompanyBusinessPublicationAction
                val wrongHead = assertIs<LocalCompanyAuthorityResult.Unavailable>(
                    publications.approve(secondAction, "head.one", "WrongHeadSecret-2026!Xx".toCharArray()),
                )
                assertEquals(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, wrongHead.reason)
                assertEquals(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED, wrongHead.nativeReason)

                val throttled = assertIs<LocalCompanyAuthorityResult.Unavailable>(
                    publications.approve(secondAction, "head.one", headSecret.toCharArray()),
                )
                assertEquals(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, throttled.reason)
                assertEquals(SelfOwnedInstallationFailureV1.THROTTLED, throttled.nativeReason)
            } finally {
                openedContext.close()
            }

            // Cold reopen must reload and cryptographically verify the persisted publication from encrypted storage.
            val reopenedContext = assertIs<SelfOwnedNativeOpenResult.Opened>(
                IosSelfOwnedInstallationOwner.openForSimulatorFixture(composition, expectedTarget, base),
            ).context
            try {
                val reopenedPubs = assertIs<LocalCompanyAuthorityResult.Value<*>>(
                    reopenedContext.readOriginalBusinessPublications(),
                ).value as com.ukkera.pos.security.LocalCompanyBusinessPublications
                assertTrue(
                    reopenedPubs.trust.verify(companyScope, signedKeyId, canonicalContent, signedHex),
                    "Persisted iOS publication must verify cleanly after cold reopen",
                )
            } finally {
                reopenedContext.close()
            }
        } finally {
            removeTempRoot(base)
        }
    }

    @Test
    fun iosMasterWithDefaultEpochZeroServesCommerceReadsAcrossInstallAndColdReopen(): Unit = runBlocking {
        val base = createTempRoot("master-epoch0")
        try {
            // Regression test: LocalSetupFirstAccountInputs defaults authorityEpoch to Revision(0).
            // IosSelfOwnedMasterService must bind RoomLocalMasterComposition and runtimeVerifier
            // to the committed receipt's actual authorityEpoch (not a hardcoded Revision(1)).
            val services = IosLocalSetupNativeServices.forSimulatorFixture(
                composition = composition,
                expectedTarget = expectedTarget,
                containerBase = base,
            )
            val coordinator = services.createCoordinator()
            try {
                coordinator.chooseNewLocalCompany()
                coordinator.prepareNewLocalCompany(
                    LocalSetupNewCompanyInput(
                        companyName = "Synthetic iOS Epoch0 Co",
                        installerName = "Synthetic Installer",
                        installerLogin = "installer.zero",
                        headName = "Synthetic Head",
                        headLogin = "head.zero",
                        protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                    ),
                )
                val company = assertNotNull(coordinator.settle(LocalSetupPhase.COMPANY_REVIEW, "prepare company").companyReview)
                coordinator.completeNewLocalCompany(company.reviewId, installerSecret.toCharArray(), headSecret.toCharArray())
                coordinator.settle(LocalSetupPhase.COMPANY_RETAINED, "complete company")

                coordinator.prepareOriginalBranch("iOS Epoch0 Branch")
                val branch = assertNotNull(coordinator.settle(LocalSetupPhase.BRANCH_REVIEW, "prepare branch").branchReview)
                coordinator.issueOriginalBranch(branch.reviewId, installerSecret.toCharArray())
                coordinator.settle(LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED, "issue iOS branch grant")

                coordinator.prepareOriginalNativeTarget()
                coordinator.settle(LocalSetupPhase.ORIGINAL_TARGET_RETAINED, "prepare iOS target custody")

                coordinator.openOriginalFirstAccount()
                coordinator.settle(LocalSetupPhase.FIRST_ACCOUNT_DETAILS, "open operational iOS Master")
                coordinator.prepareFirstAccount(LocalSetupFirstAccountInput(firstAccount(branch), Revision(0)))
                val review = assertNotNull(coordinator.settle(LocalSetupPhase.FIRST_ACCOUNT_REVIEW, "review first account").definitionReview)

                coordinator.installFirstAccount(review.reviewId, headSecret.toCharArray(), ownerPassword.toCharArray())
                coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "install first account epoch 0")

                coordinator.enrollOriginalLocalClient()
                assertTrue(coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "enroll cohost client").localClientConnected)

                val signedIn = assertIs<SignInResult.Authenticated<*>>(
                    services.localClient.signIn("owner.one", ownerPassword.toCharArray()),
                )
                val session = signedIn.session as BranchUiSession
                try {
                    assertTrue(session.companyCatalog.configured, "iOS Master (epoch 0) must expose configured company publications")
                    for (workflow in listOf(
                        LocalWorkflow.CATALOG,
                        LocalWorkflow.CHECKOUT,
                        LocalWorkflow.ORDERS,
                        LocalWorkflow.CASH,
                    )) {
                        val result = session.workflows.read(LocalWorkflowQuery(workflow))
                        assertIs<LocalReadResult.Available>(
                            result,
                            "Freshly installed iOS Master (epoch 0) read for $workflow must succeed; got $result",
                        )
                    }
                } finally {
                    session.close()
                }
            } finally {
                assertNotNull(withTimeoutOrNull(60_000L) { coordinator.requestRetirement().await(); true })
            }

            // Cold reopen must recover authorityEpoch == Revision(0) from the persisted Room receipt.
            val reopenedServices = IosLocalSetupNativeServices.forSimulatorFixture(
                composition = composition,
                expectedTarget = expectedTarget,
                containerBase = base,
            )
            val reopenedCoordinator = reopenedServices.createCoordinator()
            try {
                reopenedCoordinator.openOriginalFirstAccount()
                val retained = reopenedCoordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "reopen epoch 0 iOS Master")
                if (!retained.localClientConnected) {
                    reopenedCoordinator.reconnectOriginalLocalClient()
                    assertTrue(reopenedCoordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "reconnect cohost client").localClientConnected)
                }
                val signedIn = assertIs<SignInResult.Authenticated<*>>(
                    reopenedServices.localClient.signIn("owner.one", ownerPassword.toCharArray()),
                )
                val session = signedIn.session as BranchUiSession
                try {
                    for (workflow in listOf(
                        LocalWorkflow.CATALOG,
                        LocalWorkflow.CHECKOUT,
                        LocalWorkflow.ORDERS,
                        LocalWorkflow.CASH,
                    )) {
                        val result = session.workflows.read(LocalWorkflowQuery(workflow))
                        assertIs<LocalReadResult.Available>(
                            result,
                            "Cold-reopened iOS Master (epoch 0) read for $workflow must succeed; got $result",
                        )
                    }
                } finally {
                    session.close()
                }
            } finally {
                assertNotNull(withTimeoutOrNull(60_000L) { reopenedCoordinator.requestRetirement().await(); true })
            }
        } finally {
            removeTempRoot(base)
        }
    }
}
