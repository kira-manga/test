package com.ukkera.pos.ios

import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalEnrollmentResult
import com.ukkera.pos.app.LocalFoodUiQuery
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.app.gateway.setup.IosLocalSetupNativeServices
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
import com.ukkera.pos.app.gateway.setup.LocalSetupFreshDeviceTargetOpenResult
import com.ukkera.pos.app.gateway.setup.LocalSetupFreshDeviceTargetResult
import com.ukkera.pos.app.gateway.setup.LocalSetupMasterOpenResult
import com.ukkera.pos.app.setup.LocalSetupBranchReview
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.rpc.IosOriginalRpcHostOwner
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.IosFreshDevicePairingSdkFacts
import com.ukkera.pos.security.IosFreshDevicePairingTarget
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalDevicePairingMasterTransfer
import com.ukkera.pos.security.LocalDevicePairingPhase
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalMasterSdkOriginalV3
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalProvisioningStatus
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.LocalTokenPolicy
import com.ukkera.pos.security.NativeEmployeeClientJournalAction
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
import dev.p2pkit.core.AppId
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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
 * Full Option-2 iOS-as-Master parity tests exercising genuine Apple Keychain P-256 + AES-256-GCM
 * custody, Room v10, `RpcPlatform.ios()`, and cross-device cryptographic verification on iOS Simulator:
 * 1. iOS Master multi-device pairing (`prepareSdkBoundDevicePairing` -> `respond` ->
 *    `proveDevicePairingTarget` -> `approveDevicePairing` -> `admitOriginalDevice` ->
 *    `importApprovedMaster` verified via `NativeDevicePairingApprovedMasterPolicyV1`).
 * 2. iOS Master employee enrollment (`prepare` -> `approve` -> `enrollApprovedEmployee` ->
 *    `acquireEmployeeIntentJournal`), duplicate-username rejection, cohost sign-in, and
 *    employee policy activation (`Revision(0) -> Revision(1)`).
 * 3. iOS unlinked fresh-device target purge (`purgeUnlinkedFreshDeviceTarget`) vs linked-device refusal.
 */
@OptIn(ExperimentalForeignApi::class)
class IosMasterFullParityTest {
    private val expectedTarget = SelfOwnedIosActiveAppIdentityV2(
        bundleIdentifier = "com.ukkera.pos.local",
        appIdGroup = "TESTTEAM01.com.ukkera.pos.local",
    )
    private val composition = SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.LIVE, null)
    private val installerSecret = "SyntheticIosParityInst-2026!Aa"
    private val headSecret = "SyntheticIosParityHead-2026!Bb"
    private val ownerPassword = "SyntheticIosParityOwner-2026!Cc"

    private fun createTempRoot(tag: String): String {
        val dir = "${NSTemporaryDirectory().trimEnd('/')}/ukkera-ios-parity-$tag-${DomainId.random().value}"
        check(
            NSFileManager.defaultManager.createDirectoryAtPath(
                dir,
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            ),
        ) { "Failed to create temp root: $dir" }
        return dir
    }

    private fun removeTempRoot(path: String) {
        NSFileManager.defaultManager.removeItemAtPath(path, error = null)
    }

    private suspend fun LocalSetupCoordinator.settle(expectedPhase: LocalSetupPhase, label: String): LocalSetupView {
        val settled = withTimeoutOrNull(180_000L) {
            state.first { it.work == null }
        } ?: fail("$label did not settle; phase=${state.value.phase} work=${state.value.work}")
        if (settled.phase != expectedPhase) {
            fail("$label: expected $expectedPhase, got ${settled.phase} problem=${settled.problem} native=${settled.nativeProblem}")
        }
        return settled
    }

    private fun firstAccount(review: LocalSetupBranchReview): LocalAccountProvisioning {
        val scope = BranchScope(review.organizationId, review.companyId, review.branchId)
        return LocalAccountProvisioning(
            actorId = review.firstActorId,
            login = LocalLoginIdentifier("owner.one"),
            policy = ActivatedLocalPolicy(
                scope = scope,
                actorId = review.firstActorId,
                revision = Revision(0),
                grants = listOf(
                    PermissionGrant(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW),
                    PermissionGrant(Permission(SecurityAction.MASTER_LIFECYCLE, PermissionVerb.ADMINISTER), scope, GrantEffect.ALLOW),
                ),
                sessionPolicy = LocalSessionPolicy(2),
                throttlePolicy = ThrottlePolicy(),
                approvalPolicy = null,
            ),
            tokenPolicy = LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
            admittedDeviceIds = setOf(review.deviceId),
        )
    }

    private suspend fun bootstrapMaster(
        services: IosLocalSetupNativeServices,
        companyName: String,
        branchName: String,
    ): LocalSetupBranchReview {
        val coordinator = services.createCoordinator()
        try {
            coordinator.settle(LocalSetupPhase.CHOOSE_ROUTE, "initial empty")
            coordinator.chooseNewLocalCompany()
            coordinator.prepareNewLocalCompany(
                LocalSetupNewCompanyInput(
                    companyName = companyName,
                    installerName = "Synthetic Installer",
                    installerLogin = "installer.one",
                    headName = "Synthetic Head",
                    headLogin = "head.one",
                    protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                ),
            )
            val company = assertNotNull(coordinator.settle(LocalSetupPhase.COMPANY_REVIEW, "company review").companyReview)
            coordinator.completeNewLocalCompany(company.reviewId, installerSecret.toCharArray(), headSecret.toCharArray())
            coordinator.settle(LocalSetupPhase.COMPANY_RETAINED, "company retained")

            coordinator.prepareOriginalBranch(branchName)
            val branch = assertNotNull(coordinator.settle(LocalSetupPhase.BRANCH_REVIEW, "branch review").branchReview)
            coordinator.issueOriginalBranch(branch.reviewId, installerSecret.toCharArray())
            coordinator.settle(LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED, "prep retained")

            coordinator.prepareOriginalNativeTarget()
            coordinator.settle(LocalSetupPhase.ORIGINAL_TARGET_RETAINED, "target retained")

            coordinator.openOriginalFirstAccount()
            coordinator.settle(LocalSetupPhase.FIRST_ACCOUNT_DETAILS, "open master")
            val account = firstAccount(branch)
            coordinator.prepareFirstAccount(LocalSetupFirstAccountInput(account, Revision(0)))
            val review = assertNotNull(coordinator.settle(LocalSetupPhase.FIRST_ACCOUNT_REVIEW, "first account review").definitionReview)

            coordinator.installFirstAccount(review.reviewId, headSecret.toCharArray(), ownerPassword.toCharArray())
            coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "installed")

            coordinator.enrollOriginalLocalClient()
            assertTrue(coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "enrolled cohost").localClientConnected)
            return branch
        } finally {
            assertNotNull(withTimeoutOrNull(60_000L) { coordinator.requestRetirement().await(); true })
        }
    }

    @Test
    fun iosMasterMultiDevicePairingAdmissionAndUnlinkedResetRefusal(): Unit = runBlocking {
        val masterDir = createTempRoot("master-pair")
        val clientDir = createTempRoot("client-pair")
        try {
            val bootstrapServices = IosLocalSetupNativeServices.forSimulatorFixture(composition, expectedTarget, masterDir)
            val branch = bootstrapMaster(bootstrapServices, "Synthetic iOS Master Pair Co", "iOS Pair Branch")
            val scope = BranchScope(branch.organizationId, branch.companyId, branch.branchId)

            // Reopen operational iOS Master + cohost Client directly.
            val masterServices = IosLocalSetupNativeServices.forSimulatorFixture(composition, expectedTarget, masterDir)
            val targetOpen = assertIs<SelfOwnedNativeOpenResult.Opened>(masterServices.openTarget(preparation = false))
            val masterOpen = assertIs<LocalSetupMasterOpenResult.Opened>(masterServices.openMaster(targetOpen.context))
            val masterClient = assertNotNull(
                masterServices.connectClient(masterOpen.master, LocalOriginalClientJournalAction.REOPEN_EXISTING),
            )

            // Prepare fresh Client target in completely separate container.
            // Because Master and Client share one Simulator process Keychain in this unit test,
            // capture a second genuine P2pKit RpcPlatform.ios() X25519 identity under a distinct
            // simulator-peer AppId slot so Master and Client have distinct peerId/fingerprint values
            // (just as two physical devices always do).
            val clientServices = IosLocalSetupNativeServices.forSimulatorFixture(composition, expectedTarget, clientDir)
            val freshTarget = IosFreshDevicePairingTarget.prepareForSimulatorFixture(
                composition = composition,
                expectedTarget = expectedTarget,
                containerBase = clientDir,
                scope = scope,
                capabilities = emptySet(),
            )
            var freshClosed = false
            try {
                val appId = LocalMasterSdkProfileV1.appId(scope)
                val clientSdk = freshTarget.acquireSdkIdentity(appId, "iPad Counter 2") { exactAppId, exactDeviceName ->
                    val simScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
                    val lan = OrganizationLan(listOf("192.168.10.0/24"), "en0", "192.168.10.10", 0)
                    val simPeerOwner = IosOriginalRpcHostOwner(
                        scope = simScope,
                        appId = AppId("com.ukkera.pos.sim.client.${DomainId.random().value.take(8)}"),
                        deviceName = exactDeviceName,
                        lan = lan,
                        trustedClientsProvider = { emptySet() },
                        advertise = false,
                    )
                    try {
                        val identity = simPeerOwner.acquireIdentity()
                        IosFreshDevicePairingSdkFacts(
                            appId = exactAppId,
                            peerId = identity.peerId,
                            fingerprint = identity.fingerprint,
                            pairingQr = identity.pairingQr,
                            exactDeviceName = exactDeviceName,
                        )
                    } finally {
                        simPeerOwner.close()
                        simScope.cancel()
                    }
                }

                // 1. iOS Master prepares SDK-bound + Master-bound pairing challenge.
                val requestId = DomainId.random()
                val prepared = assertIs<LocalCompanyAuthorityResult.Value<*>>(
                    masterClient.prepareSdkBoundDevicePairing(requestId, clientSdk),
                ).value as com.ukkera.pos.security.LocalDevicePairingAction
                assertEquals(LocalDevicePairingPhase.PREPARED, prepared.phase)
                assertIs<LocalMasterSdkOriginalV3>(prepared.requested.masterSdkOriginal)

                // 2. Client proves private-key possession over the Master's challenge.
                val possession = freshTarget.respond(prepared.challenge)

                // 3. iOS Master cryptographically verifies possession and approves with Company Head + Root P-256.
                val proved = assertIs<LocalCompanyAuthorityResult.Value<*>>(
                    masterClient.proveDevicePairingTarget(prepared, possession),
                ).value as com.ukkera.pos.security.LocalDevicePairingAction
                assertEquals(LocalDevicePairingPhase.TARGET_PROVED, proved.phase)

                // A wrong head password MUST fail closed (AUTHENTICATION_REFUSED) with durable 1s
                // brute-force throttling WITHOUT bricking the ceremony so retry after cooldown succeeds.
                val badHead = assertIs<LocalCompanyAuthorityResult.Unavailable>(
                    masterClient.approveDevicePairing(proved, "head.one", "WrongHeadPassword-999!".toCharArray()),
                )
                assertEquals(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED, badHead.nativeReason)
                delay(1_250L)

                val approval = assertIs<LocalCompanyAuthorityResult.Value<*>>(
                    masterClient.approveDevicePairing(proved, "head.one", headSecret.toCharArray()),
                ).value as com.ukkera.pos.security.LocalDevicePairingApproval
                assertIs<LocalMasterSdkOriginalV3>(approval.masterSdkOriginal)

                // 4. iOS Master admits the Client into Room v10.
                val admitted = assertIs<LocalCredentialAdministrationResult.Applied>(
                    masterClient.admitOriginalDevice(approval),
                )
                assertEquals(requestId, admitted.eventId)
                assertIs<LocalProvisioningStatus.Applied>(
                    masterClient.lookupOriginalDeviceAdmission(approval.originalActionId),
                )
                val admittedDevices = assertNotNull(masterClient.currentAdmittedDeviceIds())
                assertTrue(clientSdk.target.admission.deviceId in admittedDevices)

                // 5. Client imports Master transfer -> full dual P-256 signature verification succeeds!
                val transfer = LocalDevicePairingMasterTransfer.capture(approval)
                val imported = freshTarget.importApprovedMaster(transfer)
                assertEquals(approval.originalActionId, imported.originalPairingActionId)
                assertEquals(approval.masterSdkOriginal?.fingerprint, imported.masterSdkOriginal.fingerprint)

                // 6. Close target and verify purgeUnlinked refuses an already-linked Client target.
                freshTarget.close()
                freshClosed = true
                assertFalse(
                    clientServices.purgeUnlinkedFreshDeviceTarget(),
                    "purgeUnlinkedFreshDeviceTarget must refuse an already-linked Client target",
                )
            } finally {
                if (!freshClosed) {
                    runCatching { freshTarget.close() }
                }
                masterClient.close()
                assertTrue(masterOpen.master.quiesceAndClose())
            }
        } finally {
            removeTempRoot(masterDir)
            removeTempRoot(clientDir)
        }
    }

    @Test
    fun iosMasterEmployeeEnrollmentDuplicateRejectionSignInAndPolicyActivation(): Unit = runBlocking {
        val masterDir = createTempRoot("master-emp")
        try {
            val bootstrapServices = IosLocalSetupNativeServices.forSimulatorFixture(composition, expectedTarget, masterDir)
            val branch = bootstrapMaster(bootstrapServices, "Synthetic iOS Staff Co", "iOS Staff Branch")
            val scope = BranchScope(branch.organizationId, branch.companyId, branch.branchId)

            val masterServices = IosLocalSetupNativeServices.forSimulatorFixture(composition, expectedTarget, masterDir)
            val targetOpen = assertIs<SelfOwnedNativeOpenResult.Opened>(masterServices.openTarget(preparation = false))
            val masterOpen = assertIs<LocalSetupMasterOpenResult.Opened>(masterServices.openMaster(targetOpen.context))
            var masterClient: com.ukkera.pos.app.gateway.setup.LocalSetupClient? = assertNotNull(
                masterServices.connectClient(masterOpen.master, LocalOriginalClientJournalAction.REOPEN_EXISTING),
            )
            var masterClosed = false
            val stationId = DomainId.random()
            val cashierPw = "CashierTwo-2026!Zz"
            try {
                val client1 = checkNotNull(masterClient)
                // Duplicate username check on existing owner vs fresh login.
                assertEquals(true, client1.isEmployeeLoginTaken(LocalLoginIdentifier("owner.one")))
                assertEquals(false, client1.isEmployeeLoginTaken(LocalLoginIdentifier("cashier.two")))

                val admittedDevices = assertNotNull(client1.currentAdmittedDeviceIds())
                val newActorId = DomainId.random()
                val newDef = LocalAccountProvisioning(
                    actorId = newActorId,
                    login = LocalLoginIdentifier("cashier.two"),
                    policy = ActivatedLocalPolicy(
                        scope = scope,
                        actorId = newActorId,
                        revision = Revision(0),
                        grants = listOf(
                            PermissionGrant(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW),
                            PermissionGrant(
                                Permission(SecurityAction.KITCHEN_TASK, PermissionVerb.PERFORM),
                                scope,
                                GrantEffect.ALLOW,
                                targetIds = setOf(stationId),
                            ),
                        ),
                        sessionPolicy = LocalSessionPolicy(2),
                        throttlePolicy = ThrottlePolicy(),
                        approvalPolicy = null,
                    ),
                    tokenPolicy = LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                    admittedDeviceIds = admittedDevices,
                )

                val enrollRequestId = DomainId.random()
                val preparedEmp = assertIs<LocalCompanyAuthorityResult.Value<*>>(
                    client1.prepareEmployeeEnrollment(enrollRequestId, newDef),
                ).value as com.ukkera.pos.security.LocalEmployeeEnrollmentAction
                val approvedConn = assertIs<LocalCompanyAuthorityResult.Value<*>>(
                    client1.approveEmployeeEnrollment(preparedEmp, "head.one", headSecret.toCharArray()),
                ).value as com.ukkera.pos.app.gateway.setup.LocalSetupEmployeeConnection
                assertTrue(masterServices.ownsEmployeeConnection(approvedConn))

                assertEquals(
                    LocalEnrollmentResult.Created,
                    client1.enrollApprovedEmployee(enrollRequestId, cashierPw.toCharArray()),
                )
                assertEquals(LocalEnrollmentResult.Created, client1.lookupEmployeeEnrollment(enrollRequestId))
                assertTrue(
                    client1.acquireEmployeeIntentJournal(
                        enrollRequestId,
                        NativeEmployeeClientJournalAction.ENROLL_EMPLOYEE,
                    ),
                )
                assertEquals(true, client1.isEmployeeLoginTaken(LocalLoginIdentifier("cashier.two")))

                // Duplicate login preparation must be refused cleanly.
                val dupActorId = DomainId.random()
                val dupDef = LocalAccountProvisioning(
                    actorId = dupActorId,
                    login = LocalLoginIdentifier("cashier.two"),
                    policy = ActivatedLocalPolicy(
                        scope = scope,
                        actorId = dupActorId,
                        revision = Revision(0),
                        grants = newDef.policy.grants,
                        sessionPolicy = newDef.policy.sessionPolicy,
                        throttlePolicy = newDef.policy.throttlePolicy,
                        approvalPolicy = null,
                    ),
                    tokenPolicy = newDef.tokenPolicy,
                    admittedDeviceIds = admittedDevices,
                )
                assertIs<LocalCompanyAuthorityResult.Unavailable>(
                    client1.prepareEmployeeEnrollment(DomainId.random(), dupDef),
                )

                // Publish cohost client, sign in as newly enrolled employee, exercise KDS STATION read
                // (verifying bindLocalDisplayDelivery on operational iOS Master!), and activate replacement
                // policy Revision(0) -> Revision(1) while published (withdrawClient denies client1!).
                val pubOwner = Any()
                masterServices.publishClient(pubOwner, client1)
                try {
                    val signIn = assertIs<SignInResult.Authenticated<*>>(
                        masterServices.localClient.signIn("cashier.two", cashierPw.toCharArray()),
                    )
                    val session = signIn.session as BranchUiSession
                    try {
                        assertEquals("Synthetic iOS Staff Co", session.display.companyName)
                        assertEquals("iOS Staff Branch", session.display.branchName)
                        val kdsRead = session.workflows.read(
                            LocalWorkflowQuery(LocalWorkflow.KITCHEN, food = LocalFoodUiQuery.StationTasks(stationId)),
                        )
                        assertIs<LocalReadResult.Available>(
                            kdsRead,
                            "iOS Master KDS STATION read must succeed after bindLocalDisplayDelivery, got $kdsRead",
                        )
                    } finally {
                        session.close()
                    }

                    // Activate replacement policy Revision(0) -> Revision(1) on iOS Master!
                    val nextPolicy = ActivatedLocalPolicy(
                        scope = scope,
                        actorId = newActorId,
                        revision = Revision(1),
                        grants = listOf(
                            PermissionGrant(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW),
                            PermissionGrant(Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW),
                            PermissionGrant(
                                Permission(SecurityAction.KITCHEN_TASK, PermissionVerb.PERFORM),
                                scope,
                                GrantEffect.ALLOW,
                                targetIds = setOf(stationId),
                            ),
                        ),
                        sessionPolicy = LocalSessionPolicy(1),
                        throttlePolicy = ThrottlePolicy(),
                        approvalPolicy = null,
                    )
                    val policyReqId = DomainId.random()
                    val prepPolicy = assertIs<LocalCompanyAuthorityResult.Value<*>>(
                        client1.prepareEmployeePolicy(policyReqId, nextPolicy),
                    ).value as com.ukkera.pos.security.LocalEmployeePolicyActivationAction
                    val approvedPolicy = assertIs<LocalCompanyAuthorityResult.Value<*>>(
                        client1.approveEmployeePolicy(prepPolicy, "head.one", headSecret.toCharArray()),
                    ).value as com.ukkera.pos.security.LocalEmployeePolicyActivationAuthorityReceipt
                    val activated = assertIs<LocalCredentialAdministrationResult.Applied>(
                        client1.activateEmployeePolicy(approvedPolicy, nextPolicy),
                    )
                    assertEquals(policyReqId, activated.eventId)
                    assertIs<LocalProvisioningStatus.Applied>(
                        client1.lookupEmployeePolicy(approvedPolicy, nextPolicy),
                    )
                } finally {
                    masterServices.withdrawClient(pubOwner)
                }

                // Close iOS Master cleanly, reopen fresh instance, reopen retained employee cohost
                // journals (`REOPEN_EXISTING_CLIENT`), and verify cashier.two signs in & reads KDS!
                client1.close()
                masterClient = null
                assertTrue(masterOpen.master.quiesceAndClose())
                masterClosed = true

                val masterServices2 = IosLocalSetupNativeServices.forSimulatorFixture(composition, expectedTarget, masterDir)
                val targetOpen2 = assertIs<SelfOwnedNativeOpenResult.Opened>(masterServices2.openTarget(preparation = false))
                val masterOpen2 = assertIs<LocalSetupMasterOpenResult.Opened>(masterServices2.openMaster(targetOpen2.context))
                val client2 = assertNotNull(
                    masterServices2.connectClient(masterOpen2.master, LocalOriginalClientJournalAction.REOPEN_EXISTING),
                )
                try {
                    val retained = assertIs<LocalCompanyAuthorityResult.Value<*>>(
                        client2.retainedEmployeeEnrollments(),
                    ).value as List<*>
                    assertEquals(1, retained.size, "Retained employee enrollment must survive iOS Master restart")
                    assertIs<LocalCompanyAuthorityResult.Value<*>>(
                        client2.recoverEmployeeEnrollmentConnection(approvedConn.originalActionId),
                    )
                    assertTrue(
                        client2.acquireEmployeeIntentJournal(
                            enrollRequestId,
                            NativeEmployeeClientJournalAction.REOPEN_EXISTING,
                        ),
                        "Enrolled employee intent journal must reopen cleanly after iOS Master restart",
                    )
                    val pubOwner2 = Any()
                    masterServices2.publishClient(pubOwner2, client2)
                    try {
                        val signInAfterRestart = assertIs<SignInResult.Authenticated<*>>(
                            masterServices2.localClient.signIn("cashier.two", cashierPw.toCharArray()),
                        )
                        val session2 = signInAfterRestart.session as BranchUiSession
                        try {
                            assertEquals("Synthetic iOS Staff Co", session2.display.companyName)
                            val kdsAfterRestart = session2.workflows.read(
                                LocalWorkflowQuery(LocalWorkflow.KITCHEN, food = LocalFoodUiQuery.StationTasks(stationId)),
                            )
                            assertIs<LocalReadResult.Available>(
                                kdsAfterRestart,
                                "iOS Master KDS STATION read after restart must succeed, got $kdsAfterRestart",
                            )
                        } finally {
                            session2.close()
                        }
                    } finally {
                        masterServices2.withdrawClient(pubOwner2)
                    }
                } finally {
                    client2.close()
                    assertTrue(masterOpen2.master.quiesceAndClose())
                }
            } finally {
                masterClient?.close()
                if (!masterClosed) {
                    assertTrue(masterOpen.master.quiesceAndClose())
                }
            }
        } finally {
            removeTempRoot(masterDir)
        }
    }

    @Test
    fun iosUnlinkedFreshDeviceTargetPurgesCleanly(): Unit = runBlocking {
        val clientDir = createTempRoot("client-unlinked-reset")
        try {
            val clientServices = IosLocalSetupNativeServices.forSimulatorFixture(composition, expectedTarget, clientDir)
            val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
            val opened = assertIs<LocalSetupFreshDeviceTargetOpenResult.Opened>(
                clientServices.prepareFreshDeviceTarget(scope, emptySet()),
            )
            opened.target.close()

            assertTrue(
                clientServices.purgeUnlinkedFreshDeviceTarget(),
                "Never-linked iOS fresh target must purge cleanly",
            )
            val reopen = assertIs<LocalSetupFreshDeviceTargetOpenResult.Unresolved>(
                clientServices.openOriginalFreshDeviceTarget(),
            )
            assertTrue(reopen.cleanPreOpenRefusal, "After purge, reopen must report cleanPreOpenRefusal=true")
        } finally {
            removeTempRoot(clientDir)
        }
    }
}
