package com.ukkera.pos.ios

import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.gateway.LocalClientRole
import com.ukkera.pos.app.gateway.setup.IosForegroundHostingState
import com.ukkera.pos.app.gateway.setup.IosPairedClientInstallation
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
import com.ukkera.pos.app.peripherals.UnavailableLocalPeripheralHardware
import com.ukkera.pos.app.setup.LocalSetupBranchReview
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.rpc.IosLanPackagingCheck
import com.ukkera.pos.rpc.IosOriginalRpcClientOwner
import com.ukkera.pos.rpc.IosOriginalRpcHostOwner
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalAdministrationDirectory
import com.ukkera.pos.security.LocalAdministrationQuery
import com.ukkera.pos.security.LocalAdministrationReadResult
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.LocalTokenPolicy
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedIosActiveAppIdentityV2
import com.ukkera.pos.security.SelfOwnedIosCompositionNamespaceV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.AppId
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSRunLoop
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runUntilDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Genuine iOS Simulator E3-032 & E3-033 qualification tests for the shipped [IosPosSceneHost] (#436):
 * - Unsigned production constructor fails closed cleanly without crashing or fabricating authority.
 * - Shipped scene Master setup, foreground hosting state (`HOSTING_FOREGROUND`), background lock
 *   (`LOCKED_BACKGROUND`), foreground resume, authenticated `STOP` / `RUN` lifecycle persistence
 *   across cold reopen, and confirmed retirement.
 * - Shipped scene paired LAN Client role (`LocalClientRole.CLIENT`, zero Master Room custody),
 *   official P2pKit `RpcPlatform.ios()` Host & Client Keychain identity acquisition/teardown,
 *   required Bonjour service contract (`_p2pkit2._tcp`), current employee authentication,
 *   wrong-password & least-privilege denial, background lock, and confirmed close.
 */
@OptIn(ExperimentalForeignApi::class)
class IosShippedSceneMasterAndClientNativeSupportingTest {
    private val expectedTarget = SelfOwnedIosActiveAppIdentityV2(
        bundleIdentifier = "com.ukkera.pos.local",
        appIdGroup = "TESTTEAM01.com.ukkera.pos.local",
    )
    private val composition = SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.LIVE, null)
    private val installerSecret = "SyntheticIosSceneInst-2026!Aa"
    private val headSecret = "SyntheticIosSceneHead-2026!Bb"
    private val ownerPassword = "SyntheticIosSceneOwner-2026!Cc"

    private fun createTempRoot(tag: String): String {
        val dir = "${NSTemporaryDirectory().trimEnd('/')}/ukkera-ios-e3-032-$tag-${DomainId.random().value}"
        check(
            NSFileManager.defaultManager.createDirectoryAtPath(
                dir,
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            ),
        ) { "Failed to create synthetic iOS scene test root: $dir" }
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
            PermissionGrant(
                permission = Permission(SecurityAction.MASTER_LIFECYCLE, PermissionVerb.ADMINISTER),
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

    private suspend fun completeMasterSetup(
        coordinator: LocalSetupCoordinator,
        companyName: String,
        branchName: String,
    ): Pair<LocalSetupBranchReview, DomainId> {
        coordinator.chooseNewLocalCompany()
        coordinator.prepareNewLocalCompany(
            LocalSetupNewCompanyInput(
                companyName = companyName,
                installerName = "Synthetic Person",
                installerLogin = "installer.one",
                headName = "Synthetic Head",
                headLogin = "head.one",
                protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
            ),
        )
        val company = assertNotNull(coordinator.settle(LocalSetupPhase.COMPANY_REVIEW, "prepare company").companyReview)
        coordinator.completeNewLocalCompany(company.reviewId, installerSecret.toCharArray(), headSecret.toCharArray())
        coordinator.settle(LocalSetupPhase.COMPANY_RETAINED, "complete company")

        coordinator.prepareOriginalBranch(branchName)
        val branch = assertNotNull(coordinator.settle(LocalSetupPhase.BRANCH_REVIEW, "prepare branch").branchReview)
        coordinator.issueOriginalBranch(branch.reviewId, installerSecret.toCharArray())
        coordinator.settle(LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED, "issue iOS preparation")

        coordinator.prepareOriginalNativeTarget()
        coordinator.settle(LocalSetupPhase.ORIGINAL_TARGET_RETAINED, "prepare target")

        coordinator.openOriginalFirstAccount()
        coordinator.settle(LocalSetupPhase.FIRST_ACCOUNT_DETAILS, "open Master")
        val account = firstAccount(branch)
        coordinator.prepareFirstAccount(LocalSetupFirstAccountInput(account, Revision(1)))
        val review = assertNotNull(coordinator.settle(LocalSetupPhase.FIRST_ACCOUNT_REVIEW, "review account").definitionReview)

        coordinator.installFirstAccount(review.reviewId, headSecret.toCharArray(), ownerPassword.toCharArray())
        coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "install first account")

        coordinator.enrollOriginalLocalClient()
        assertTrue(coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "enroll cohost client").localClientConnected)
        return branch to account.actorId
    }

    @Test
    fun iosShippedSceneMasterForegroundHostingAndAuthenticatedStopRunSurviveReopen(): Unit = runBlocking {
        // 1. Unsigned production constructor fails closed cleanly (never crashes or fabricates authority).
        assertNull(IosPosSceneHost.resolveExpectedProductionTarget())
        val prodHost = IosPosSceneHost()
        try {
            assertNull(prodHost.setupCoordinator)
            assertFalse(prodHost.isHostingForeground)
            assertEquals("INACTIVE", prodHost.hostingStateName)
        } finally {
            prodHost.closeConfirmed()
        }

        // 2. Shipped scene Master setup + foreground hosting + background lock + authenticated STOP.
        val base = createTempRoot("master-scene")
        try {
            val host1 = IosPosSceneHost.forSimulatorFixture(composition, expectedTarget, base)
            val coordinator1 = assertNotNull(host1.setupCoordinator)
            val observedStates = mutableListOf<String>()
            host1.onHostingStateChanged = { name -> observedStates += name }
            try {
                coordinator1.settle(LocalSetupPhase.CHOOSE_ROUTE, "initial empty reopen")
                completeMasterSetup(coordinator1, "Synthetic iOS Master Scene Co", "iOS Foreground Branch")
                host1.resumeForForeground()
                assertTrue(host1.isHostingForeground, "Operational Master in foreground must report HOSTING_FOREGROUND")
                assertEquals(IosForegroundHostingState.HOSTING_FOREGROUND, host1.hostingState.value)
                assertEquals(LocalClientRole.MASTER, host1.localClient.role.first())

                // Backgrounding locks private presentation and marks foreground hosting paused.
                host1.lockForBackground()
                assertFalse(host1.isHostingForeground)
                assertEquals(IosForegroundHostingState.LOCKED_BACKGROUND, host1.hostingState.value)
                assertTrue(coordinator1.state.value.locked)

                // Foreground resume restores foreground hosting status while keeping setup locked until explicit resume.
                host1.resumeForForeground()
                assertTrue(host1.isHostingForeground)
                assertTrue(coordinator1.state.value.locked)
                coordinator1.resumePresentation()
                assertFalse(coordinator1.state.value.locked)

                // Authenticated STOP must durably stop the Master, retire the coordinator to CLOSED, and clear foreground hosting.
                coordinator1.authenticateAndStopLocalMaster("owner.one", ownerPassword.toCharArray())
                val stopped = withTimeoutOrNull(120_000L) {
                    coordinator1.state.first { it.work == null && (it.phase == LocalSetupPhase.CLOSED || it.problem != null) }
                } ?: fail("Authenticated STOP did not settle; state=${coordinator1.state.value}")
                assertNull(stopped.problem, "Authenticated STOP failed with problem=${stopped.problem}")
                assertEquals(LocalSetupPhase.CLOSED, stopped.phase)
                host1.setupServices?.refreshHostingState()
                val stoppedHosting = withTimeoutOrNull(10_000L) {
                    host1.hostingState.first { it == IosForegroundHostingState.STOPPED_BY_LIFECYCLE }
                } ?: fail("Hosting state did not transition to STOPPED_BY_LIFECYCLE; current=${host1.hostingState.value}")
                assertFalse(host1.isHostingForeground)
                assertEquals(IosForegroundHostingState.STOPPED_BY_LIFECYCLE, stoppedHosting)
            } finally {
                host1.closeConfirmed()
            }

            // 3. Cold reopen must preserve durable STOP until explicit authenticated RUN.
            val host2 = IosPosSceneHost.forSimulatorFixture(composition, expectedTarget, base)
            val coordinator2 = assertNotNull(host2.setupCoordinator)
            try {
                val retainedStop = withTimeoutOrNull(120_000L) {
                    coordinator2.state.first { it.work == null && it.lifecycleStopped }
                } ?: fail("Cold reopen did not retain durable STOP; state=${coordinator2.state.value}")
                assertEquals(LocalSetupProblem.AUTOMATIC_REOPEN_STOPPED, retainedStop.problem)
                assertTrue(retainedStop.lifecycleStopped)
                assertFalse(host2.isHostingForeground)
                assertNull(host2.localClient.role.first(), "Stopped Master must not publish client role")

                // Authenticated RUN restores operational Master + foreground hosting + employee sign-in.
                coordinator2.resumePresentation()
                coordinator2.authenticateAndResumeLocalMaster("owner.one", ownerPassword.toCharArray())
                val resumed = coordinator2.settle(LocalSetupPhase.INSTALLATION_RETAINED, "authenticated RUN")
                assertFalse(resumed.lifecycleStopped)
                assertTrue(resumed.localClientConnected)
                host2.resumeForForeground()
                assertTrue(host2.isHostingForeground)
                assertEquals(IosForegroundHostingState.HOSTING_FOREGROUND, host2.hostingState.value)

                val signedIn = assertIs<SignInResult.Authenticated<*>>(
                    host2.localClient.signIn("owner.one", ownerPassword.toCharArray()),
                )
                val session = signedIn.session as BranchUiSession
                try {
                    assertEquals("Synthetic iOS Master Scene Co", session.display.companyName)
                    assertEquals("iOS Foreground Branch", session.display.branchName)
                } finally {
                    session.close()
                }
            } finally {
                host2.closeConfirmed()
            }
        } finally {
            removeTempRoot(base)
        }
    }

    @Test
    fun iosShippedScenePairedClientAuthenticatesAndEnforcesLeastPrivilegeWithoutMasterRoom(): Unit = runBlocking {
        // Verify exact P2pKit AuthenticatedV2 Bonjour constant expected in Info.plist (#436).
        assertEquals("_p2pkit2._tcp", IosLanPackagingCheck.REQUIRED_BONJOUR_SERVICE)

        // Verify genuine official P2pKit RpcPlatform.ios() Host & Client Keychain identity creation & clean teardown.
        val rpcScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val lan = OrganizationLan(listOf("192.168.10.0/24"), "en0", "192.168.10.10", 0)
        val masterRpcIdentity = IosOriginalRpcHostOwner(
            scope = rpcScope,
            appId = AppId("com.ukkera.pos.ios.test.host.${DomainId.random().value.take(8)}"),
            deviceName = "Ukkera-iOS-Master-Test",
            lan = lan,
            trustedClientsProvider = { emptySet() },
            advertise = false,
        ).let { owner ->
            try {
                owner.acquireIdentity()
            } finally {
                owner.close()
            }
        }
        val clientRpcIdentity = IosOriginalRpcClientOwner(
            scope = rpcScope,
            appId = AppId("com.ukkera.pos.ios.test.client.${DomainId.random().value.take(8)}"),
            deviceName = "Ukkera-iOS-Client-Test",
            lan = lan,
            approvedMasterFingerprint = masterRpcIdentity.fingerprint,
        ).let { owner ->
            try {
                owner.acquireIdentity()
            } finally {
                owner.close()
            }
        }
        assertTrue(masterRpcIdentity.fingerprint.value.isNotBlank())
        assertTrue(clientRpcIdentity.fingerprint.value.isNotBlank())
        rpcScope.cancel()

        val masterBase = createTempRoot("paired-master")
        val clientBase = createTempRoot("paired-client")
        try {
            // 1. Establish operational Master scene.
            val masterScene = IosPosSceneHost.forSimulatorFixture(composition, expectedTarget, masterBase)
            val masterCoordinator = assertNotNull(masterScene.setupCoordinator)
            val masterServices = assertNotNull(masterScene.setupServices)
            try {
                masterCoordinator.settle(LocalSetupPhase.CHOOSE_ROUTE, "initial empty master reopen")
                val (branch, actorId) = completeMasterSetup(
                    coordinator = masterCoordinator,
                    companyName = "Synthetic iOS Paired Co",
                    branchName = "iOS Paired Branch",
                )
                val branchScope = BranchScope(branch.organizationId, branch.companyId, branch.branchId)

                // 2. Establish SECOND independent Client-only iOS scene (containerBase = null -> ZERO Master custody!).
                val clientScene = IosPosSceneHost.forSimulatorFixture(
                    composition = composition,
                    expectedTarget = expectedTarget,
                    containerBase = null,
                )
                try {
                    val pairedClient = IosPairedClientInstallation.createOrReopenForSimulatorFixture(
                        composition = composition,
                        expectedTarget = expectedTarget,
                        containerBase = clientBase,
                        scope = branchScope,
                        actorId = actorId,
                        deviceName = "iPad Counter Client",
                        approvedMasterDeviceId = branch.deviceId,
                        approvedMasterPeerId = masterRpcIdentity.peerId,
                        approvedMasterFingerprint = masterRpcIdentity.fingerprint,
                        approvedMasterDeviceName = "iPhone Master",
                        localClient = clientScene.localClient,
                    )
                    // Verify no Master Room database file exists anywhere under clientBase!
                    val clientFiles = NSFileManager.defaultManager.subpathsAtPath(clientBase)
                        ?.map { it.toString() }
                        .orEmpty()
                    assertTrue(
                        clientFiles.none { it.endsWith("master.db") || it.contains("master-target-v1") },
                        "Client-only iOS installation must NEVER create Master Room custody: $clientFiles",
                    )

                    clientScene.attachPairedClient(pairedClient)
                    assertEquals(LocalClientRole.CLIENT, clientScene.localClient.role.first())
                    assertFalse(clientScene.isHostingForeground)

                    // Before an approved Master connection is attached, Client-only custody MUST fail closed.
                    val disconnectedResult = clientScene.localClient.signIn("owner.one", ownerPassword.toCharArray())
                    assertFalse(
                        disconnectedResult is SignInResult.Authenticated<*>,
                        "Unconnected Client-only scene must never authenticate locally: $disconnectedResult",
                    )

                    // Admit the paired Client device on the Master and attach the approved connection.
                    val actualClientConnection = masterServices.admitPairedClientConnection(
                        deviceId = pairedClient.target.deviceId,
                        peerFingerprint = clientRpcIdentity.fingerprint,
                    )
                    pairedClient.attachApprovedMasterConnection(actualClientConnection)

                    // Wrong password is rejected; valid current employee password authenticates via Master.
                    assertIs<SignInResult.Rejected>(
                        clientScene.localClient.signIn("owner.one", "wrong-password".toCharArray()),
                    )
                    val signedIn = assertIs<SignInResult.Authenticated<*>>(
                        clientScene.localClient.signIn("owner.one", ownerPassword.toCharArray()),
                    )
                    val session = signedIn.session as BranchUiSession
                    try {
                        assertEquals(branch.branchId, session.display.branchId)
                        assertEquals("Synthetic iOS Paired Co", session.display.companyName)
                        assertEquals("iOS Paired Branch", session.display.branchName)
                        assertIs<LocalAdministrationReadResult.Denied>(
                            session.administration.read(LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS)),
                        )
                    } finally {
                        session.close()
                    }

                    // Background lock + foreground resume on Client scene preserves Client role without Master hosting.
                    clientScene.lockForBackground()
                    clientScene.resumeForForeground()
                    assertEquals(LocalClientRole.CLIENT, clientScene.localClient.role.first())
                    assertFalse(clientScene.isHostingForeground)
                } finally {
                    clientScene.closeConfirmed()
                }
            } finally {
                masterScene.closeConfirmed()
            }
        } finally {
            removeTempRoot(clientBase)
            removeTempRoot(masterBase)
        }
    }

    @Test
    fun simulatorQualificationHostProvidesIsolatedTrainingCompositionAndPreservesFailClosedProductionDefault(): Unit = runBlocking {
        // Unsigned production constructor remains fail-closed even inside the simulator.
        val unsignedProd = IosPosSceneHost()
        try {
            assertNull(unsignedProd.setupCoordinator)
            assertNull(unsignedProd.setupServices)
        } finally {
            unsignedProd.closeConfirmed()
        }

        // Blank simulator qualification container path must be rejected fail-closed.
        assertFailsWith<IllegalArgumentException> {
            IosPosSceneHost.forSimulatorQualification("   ")
        }

        val simBase = createTempRoot("sim-qual")
        try {
            val host = IosPosSceneHost.forSimulatorQualification(simBase)
            try {
                assertNotNull(host.setupCoordinator)
                assertNotNull(host.setupServices)
                assertTrue(host.trainingLocalClient !== host.localClient)
                assertTrue(host.trainingRuntime !== host.runtime)
                assertEquals(LocalSetupCompositionMode.LIVE, host.runtime.dependencies.compositionMode)
                assertEquals(LocalSetupCompositionMode.TRAINING, host.trainingRuntime.dependencies.compositionMode)
                assertTrue(host.trainingRuntime.dependencies.peripherals === UnavailableLocalPeripheralHardware)

                // Selecting TRAINING_1 creates a coordinator; self-retirement evicts it so reopening allocates a fresh one.
                val firstTraining1 = withContext(Dispatchers.Main.immediate) {
                    host.selectTrainingSlotForTest(LocalTrainingCompositionSlot.TRAINING_1)
                    assertNotNull(host.activeTrainingCoordinatorForTest())
                }
                firstTraining1.requestRetirement().await()
                val evicted = withTimeoutOrNull(5_000L) {
                    while (host.activeTrainingCoordinatorForTest() != null) {
                        NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.02))
                        delay(20L)
                    }
                    true
                }
                assertEquals(true, evicted, "Self-retired training coordinator must be evicted")

                val secondTraining1 = withContext(Dispatchers.Main.immediate) {
                    host.selectTrainingSlotForTest(LocalTrainingCompositionSlot.TRAINING_1)
                    assertNotNull(host.activeTrainingCoordinatorForTest())
                }
                assertTrue(secondTraining1 !== firstTraining1, "Re-selecting retired training slot must create a fresh coordinator")

                // Switching TRAINING_1 -> TRAINING_2 retires TRAINING_1 and activates a fresh TRAINING_2 coordinator.
                withContext(Dispatchers.Main.immediate) {
                    host.selectTrainingSlotForTest(LocalTrainingCompositionSlot.TRAINING_2)
                }
                val training2 = withTimeoutOrNull(5_000L) {
                    while (true) {
                        NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.02))
                        val current = host.activeTrainingCoordinatorForTest()
                        if (current != null && current !== secondTraining1) return@withTimeoutOrNull current
                        delay(20L)
                    }
                }
                assertNotNull(training2, "Switching from TRAINING_1 to TRAINING_2 must retire slot 1 and activate slot 2")
            } finally {
                host.closeConfirmed()
            }
        } finally {
            removeTempRoot(simBase)
        }
    }
}
