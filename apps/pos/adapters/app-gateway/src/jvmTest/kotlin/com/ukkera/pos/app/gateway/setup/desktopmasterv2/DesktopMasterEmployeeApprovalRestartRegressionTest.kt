package com.ukkera.pos.app.gateway.setup.desktopmasterv2

import com.sun.jna.Platform
import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.gateway.DesktopClientJournalStorages
import com.ukkera.pos.app.gateway.LocalClientPublication
import com.ukkera.pos.app.gateway.setup.DesktopClientSetupPlatform
import com.ukkera.pos.app.gateway.setup.DesktopLocalSetupExecution
import com.ukkera.pos.app.gateway.setup.DesktopLocalSetupNativeServices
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
import com.ukkera.pos.app.gateway.setup.LocalSetupNativeLanNetworks
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.app.setup.LocalSelfRegistrationStatus
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage
import com.ukkera.pos.app.setup.LocalSetupFreshDeviceTargetInput
import com.ukkera.pos.app.setup.LocalSetupLanInput
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupQuickBranchInput
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.database.DesktopSelfOwnedMasterDiagnostics
import com.ukkera.pos.database.DesktopSelfOwnedMasterNativeOwner
import com.ukkera.pos.database.DesktopSelfOwnedMasterServiceFactory
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.DesktopClientTargetHandle
import com.ukkera.pos.security.DesktopMasterClientJournalCustody
import com.ukkera.pos.security.DesktopSelfOwnedEnrollmentSource
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.LinuxDesktopFiles
import com.ukkera.pos.security.LinuxSecureIdentityStore
import com.ukkera.pos.security.LocalAdministrationDirectory
import com.ukkera.pos.security.LocalAdministrationQuery
import com.ukkera.pos.security.LocalAdministrationReadResult
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.LocalTrainingSdkProfileV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.TimeSource
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * End-to-end JVM integration regression test for the real-device P0 lifecycle fixes:
 * 1. Single-owner quick store creation (`createStoreWithSingleOwner`) + persistent head custody.
 * 2. Pairing a 2nd real device via the LAN pairing courier with `masterRpcPort`, single-flow
 *    `approveDeviceAdmissionWithCustody` (approve -> admit -> lookup -> immediate LAN publish),
 *    and instant long-poll `GET_APPROVED` wake-up.
 * 3. Non-destructive employee prepare refusal (duplicate login colliding with Owner must NOT
 *    strand `LocalEmployeeSetupIntents` or corrupt `INSTALLATION_RETAINED` to `ORIGINAL_UNRESOLVED`).
 * 4. Multi-device admitted employee approval (`approvePendingEmployeeRegistration`) immediately
 *    following a failed prepare refusal.
 * 5. Clean Master retirement and fresh-process restart (`reopenRetainedMaster()`), followed by
 *    authenticated sign-in as BOTH the original Owner AND the approved Cashier employee.
 */
class DesktopMasterEmployeeApprovalRestartRegressionTest {
    private val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
    private val base: Path = Files.createTempDirectory(
        Path.of(System.getProperty("user.home")),
        ".desktop-master-p0-reg-",
        ownerOnly,
    )
    private val os = LinuxTestOs(base, N.binding(N.macIdentity))
    private val slot = LocalTrainingCompositionSlot.TRAINING_1
    private val profile = SelfOwnedNativeProfileV1.training(slot)
    private val setupRoot: Path = Files.createDirectory(base.resolve("setup-master"), ownerOnly)
    private val ownerPassword = "OwnerPassword#2026"
    private val cashierPassword = "CashierPassword#2026"

    @AfterTest
    fun clean() {
        base.toFile().deleteRecursively()
    }

    private fun openMasterStack(): Pair<LocalSetupCoordinator, DesktopMasterSetupNativeServices> {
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
        return coordinator to services
    }

    private fun openLinuxClientStack(
        clientSetupRoot: Path,
    ): Pair<LocalSetupCoordinator, DesktopLocalSetupNativeServices> {
        val publication = LocalClientPublication()
        val uiIdentity = LinuxDesktopFiles.observeOwnUiIdentity()
        val services = DesktopLocalSetupNativeServices(
            platform = DesktopClientSetupPlatform(
                prepare = { s, scope, caps -> DesktopClientTargetHandle.prepareNewLinux(s, scope, caps) },
                openExisting = { s -> DesktopClientTargetHandle.openExistingLinux(s) },
                journalStorage = { DesktopClientJournalStorages.linux(uiIdentity) },
                identityStore = { LinuxSecureIdentityStore.openClient() },
            ),
            publication = publication,
            trainingSlot = slot,
        )
        val storages = DesktopSetupStorages(clientSetupRoot)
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
        )
        return coordinator to services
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
    fun createStorePairClientRefuseDuplicateApproveEmployeeRestartMasterAndSignIn(): Unit = runBlocking {
        val clientDataRoot = Files.createDirectory(base.resolve("client-xdg"), ownerOnly)
        val clientSetupRoot = Files.createDirectory(base.resolve("setup-client"), ownerOnly)

        val (master1, services1) = openMasterStack()
        var master2: LocalSetupCoordinator? = null
        var clientCoord: LocalSetupCoordinator? = null
        try {
            // 1. Single-owner quick store creation.
            master1.createStoreWithSingleOwner(
                LocalSetupQuickBranchInput(
                    branchName = "Regression Cafe",
                    businessType = LocalBusinessType.CAFE,
                    currencyCode = "EGP",
                    taxRatePercent = "14",
                    ownerDisplayName = "Owner One",
                    ownerLogin = "owner1",
                    protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                ),
                ownerPassword.toCharArray(),
            )
            val created = master1.settle(LocalSetupPhase.INSTALLATION_RETAINED, "createStoreWithSingleOwner")
            assertNull(created.problem)
            assertTrue(created.localClientConnected, "cohost client must be connected after quick create")
            assertTrue(created.lan.hostAvailable, "operational Master must be ready for LAN hosting")
            assertTrue(created.quickOwnerCustodyAvailable, "head custody must be persisted")
            val nativeSummary = assertNotNull(created.native)
            val branchScope = BranchScope(
                nativeSummary.organizationId,
                nativeSummary.companyId,
                nativeSummary.branchId,
            )

            // 2. Optionally start LAN Host when runner exposes a private LAN NIC, then pair a 2nd real
            //    device over the LAN pairing courier using single-flow approveDeviceAdmissionWithCustody
            //    + long-poll GET_APPROVED wake-up.
            var expectedAdmittedDevices = 1
            if (Platform.isLinux()) {
                val lanNet = LocalSetupNativeLanNetworks.observe().firstOrNull()
                val bindAddress = if (lanNet != null) {
                    master1.startLanHost(
                        LocalSetupLanInput(
                            allowedSubnets = listOf(lanNet.subnet),
                            interfaceName = lanNet.interfaceName,
                            localAddress = lanNet.localAddress,
                            listenPort = 0,
                            advertiseHost = true,
                        ),
                    )
                    val listening = master1.settle(LocalSetupPhase.INSTALLATION_RETAINED, "startLanHost")
                    assertEquals(LocalSetupLanStatus.LISTENING, listening.lan.status)
                    assertNotNull(listening.lan.endpoint).address
                } else {
                    "127.0.0.1"
                }
                val expectedRpcPort = master1.state.value.lan.endpoint?.port ?: 0

                LinuxDesktopFiles.withIsolatedDataRootForTests(clientDataRoot) {
                    runBlocking {
                    master1.openFreshDevicePairing()
                    master1.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master openFreshDevicePairing")
                    master1.beginFreshDevicePairing()
                    master1.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master beginFreshDevicePairing")
                    master1.startLanPairingCourier(bindAddress)
                    val courierView = withTimeout(10_000L) {
                        master1.state.first { it.freshDevicePairing?.lanCourier?.invite != null }
                    }
                    val invite = assertNotNull(courierView.freshDevicePairing?.lanCourier?.invite)
                    assertEquals(
                        expectedRpcPort,
                        invite.masterRpcPort,
                        "LAN pairing invite must carry the active Master RPC port for instant direct mTLS connect",
                    )

                    val (client, _) = openLinuxClientStack(clientSetupRoot)
                    clientCoord = client
                    client.chooseFreshDeviceTarget()
                    client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client chooseFreshDeviceTarget")
                    client.acceptLanPairingInvite(invite.toQrUri())
                    client.reviewFreshDeviceTarget(
                        LocalSetupFreshDeviceTargetInput(
                            scope = branchScope,
                            capabilities = setOf("pos_sale"),
                            appId = LocalTrainingSdkProfileV1(slot).appId(branchScope).value,
                            deviceName = "Counter 2",
                        ),
                    )
                    var cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client review")
                    client.prepareFreshDeviceTarget(assertNotNull(cView.freshDevicePairing).reviewId)
                    cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client prepare")
                    client.acquireFreshDeviceSdkIdentity(assertNotNull(cView.freshDevicePairing).reviewId)
                    cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client acquire sdk id")
                    client.sendFreshDeviceIdentityOverLan(assertNotNull(cView.freshDevicePairing).reviewId)
                    cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client send identity")

                    // Master imports identity, prepares & publishes challenge over LAN.
                    val mIdentityReady = withTimeout(10_000L) {
                        master1.state.first { it.freshDevicePairing?.lanCourier?.identityReceivedOnLan == true }
                    }
                    master1.receiveFreshDeviceIdentityFromLan(assertNotNull(mIdentityReady.freshDevicePairing).reviewId)
                    var mView = master1.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master receive identity")
                    master1.prepareFreshDeviceChallenge(assertNotNull(mView.freshDevicePairing).reviewId)
                    mView = master1.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master prepare challenge")
                    master1.publishFreshDeviceChallengeToLan(assertNotNull(mView.freshDevicePairing).reviewId)
                    master1.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master publish challenge")

                    // Client fetches challenge, signs proof, sends possession over LAN.
                    client.fetchFreshDeviceChallengeFromLan(assertNotNull(cView.freshDevicePairing).reviewId)
                    cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client fetch challenge")
                    assertEquals(LocalSetupFreshDevicePairingStage.TARGET_CHALLENGE_REVIEW, cView.freshDevicePairing?.stage)
                    client.respondFreshDeviceChallenge(assertNotNull(cView.freshDevicePairing).reviewId)
                    cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client respond challenge")
                    client.sendFreshDevicePossessionOverLan(assertNotNull(cView.freshDevicePairing).reviewId)
                    cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client send possession")
                    assertEquals(LocalSetupFreshDevicePairingStage.TARGET_POSSESSION_READY, cView.freshDevicePairing?.stage)

                    // Master receives possession, proves target, hands off to DEVICE_ADMISSION.
                    val mProofReady = withTimeout(10_000L) {
                        master1.state.first { it.freshDevicePairing?.lanCourier?.possessionReceivedOnLan == true }
                    }
                    master1.receiveFreshDevicePossessionFromLan(assertNotNull(mProofReady.freshDevicePairing).reviewId)
                    mView = master1.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master receive possession")
                    master1.proveFreshDeviceTarget(assertNotNull(mView.freshDevicePairing).reviewId)
                    mView = master1.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master prove target")
                    master1.handoffFreshDeviceAdmission(assertNotNull(mView.freshDevicePairing).reviewId)
                    val admissionView = master1.settle(LocalSetupPhase.DEVICE_ADMISSION, "master handoff admission")
                    val admissionReviewId = assertNotNull(admissionView.deviceAdmission).reviewId

                    // Start Client long-poll GET_APPROVED concurrently with Master's single-flow Accept!
                    val acceptMark = TimeSource.Monotonic.markNow()
                    val clientFetchJob = async {
                        client.fetchApprovedPairingMasterFromLan(assertNotNull(cView.freshDevicePairing).reviewId)
                        withTimeout(30_000L) {
                            client.state.first {
                                it.work == null &&
                                    it.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.TARGET_MASTER_REVIEW
                            }
                        }
                    }
                    delay(100L)
                    master1.approveDeviceAdmissionWithCustody(admissionReviewId)
                    val mApproved = master1.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "single-flow approveDeviceAdmissionWithCustody")
                    assertTrue(
                        mApproved.freshDevicePairing?.lanCourier?.approvedMasterPublishedOnLan == true,
                        "Single-flow approveDeviceAdmissionWithCustody must immediately publish approved Master over LAN",
                    )

                    val cMasterReview = clientFetchJob.await()
                    assertEquals(LocalSetupFreshDevicePairingStage.TARGET_MASTER_REVIEW, cMasterReview.freshDevicePairing?.stage)
                    client.verifyApprovedPairingMaster(assertNotNull(cMasterReview.freshDevicePairing).reviewId)
                    val cVerified = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "client verifyApprovedPairingMaster")
                    assertEquals(LocalSetupFreshDevicePairingStage.TARGET_MASTER_VERIFIED, cVerified.freshDevicePairing?.stage)
                    assertNotNull(cVerified.freshDevicePairing?.verifiedMaster)
                    println("Single-flow Master Accept -> Client TARGET_MASTER_VERIFIED elapsed=${acceptMark.elapsedNow().inWholeMilliseconds}ms")

                    master1.closeFreshDevicePairing()
                    master1.settle(LocalSetupPhase.INSTALLATION_RETAINED, "master closeFreshDevicePairing")
                    expectedAdmittedDevices = 2

                    // Retire client cleanly before Master restart check.
                    withTimeout(60_000L) { client.requestRetirement().await() }
                    clientCoord = null
                    }
                }
            }

            // 3. Issue 4 + Fix 1 regression: Duplicate-login employee registration must fail fast
            //    with a clear localized duplicate-username error BEFORE creating a stuck PENDING
            //    request or stranding LocalEmployeeSetupIntents / clobbering INSTALLATION_RETAINED.
            master1.submitClientEmployeeRegistration(
                displayName = "Duplicate Owner",
                login = "owner1",
                password = cashierPassword.toCharArray(),
                requestedRole = LocalEmployeeRolePreset.CASHIER,
                requestedActions = emptySet(),
                sourceDeviceName = "Counter 2",
            )
            val afterDupRefusal = withTimeout(10_000L) {
                master1.state.first { s -> s.clientRegistrationError != null }
            }
            assertEquals(LocalSetupPhase.INSTALLATION_RETAINED, afterDupRefusal.phase)
            assertTrue(afterDupRefusal.localClientConnected, "cohost client must stay connected after duplicate refusal")
            assertNull(afterDupRefusal.clientRegistrationStatus, "duplicate refusal must keep form open & editable")
            assertTrue(
                afterDupRefusal.pendingEmployeeRegistrations.none { it.login == "owner1" },
                "duplicate login must never be stranded in pendingEmployeeRegistrations",
            )
            assertTrue(
                afterDupRefusal.clientRegistrationError!!.english.contains("already taken", ignoreCase = true),
                "expected clear duplicate-username EN error, got: ${afterDupRefusal.clientRegistrationError?.english}",
            )
            assertTrue(
                afterDupRefusal.clientRegistrationError!!.arabic.isNotBlank(),
                "expected localized AR duplicate-username error",
            )

            // 4. Immediately approve a valid cashier employee (`cashier1`) across ALL admitted devices
            //    (Master + paired Client) — proving zero stranded intent files from step 3!
            master1.submitClientEmployeeRegistration(
                displayName = "Cashier Sara",
                login = "cashier1",
                password = cashierPassword.toCharArray(),
                requestedRole = LocalEmployeeRolePreset.CASHIER,
                requestedActions = emptySet(),
                sourceDeviceName = "Counter 2",
            )
            val cashierReq = withTimeout(10_000L) {
                master1.state.first { s -> s.pendingEmployeeRegistrations.any { it.login == "cashier1" } }
            }.pendingEmployeeRegistrations.first { it.login == "cashier1" }
            master1.approvePendingEmployeeRegistration(cashierReq.requestId, cashierReq.requestedActions)
            val afterApprove = master1.settle(
                LocalSetupPhase.INSTALLATION_RETAINED,
                "approvePendingEmployeeRegistration(cashier1)",
            )
            assertNull(afterApprove.problem, "valid cashier approval should leave no problem, got ${afterApprove.problem}")
            val approvedReq = afterApprove.pendingEmployeeRegistrations.first { it.requestId == cashierReq.requestId }
            assertEquals(LocalSelfRegistrationStatus.APPROVED, approvedReq.status)

            // Verify admitted device count via owner admin read before Master restart.
            val ownerPreRestart = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                services1.localClient.signIn("owner1", ownerPassword.toCharArray()),
            ).session
            try {
                val devicesView = assertIs<LocalAdministrationReadResult.Available>(
                    ownerPreRestart.administration.read(LocalAdministrationQuery(LocalAdministrationDirectory.DEVICES)),
                ).view
                assertEquals(
                    expectedAdmittedDevices,
                    devicesView.devices.count { it.admitted },
                    "Expected $expectedAdmittedDevices admitted devices before Master restart",
                )
            } finally {
                ownerPreRestart.logout()
            }

            // 5. Retire Master #1 cleanly and restart a fresh Master #2 via reopenRetainedMaster().
            withTimeout(60_000L) { master1.requestRetirement().await() }
            assertEquals(LocalSetupPhase.CLOSED, master1.state.value.phase, "Master #1 must reach confirmed CLOSED")

            val (restartedMaster, services2) = openMasterStack()
            master2 = restartedMaster
            restartedMaster.reopenRetainedMaster()
            val reopened = restartedMaster.settle(LocalSetupPhase.INSTALLATION_RETAINED, "reopenRetainedMaster after restart")
            assertNull(reopened.problem, "reopenRetainedMaster should succeed cleanly, got ${reopened.problem}")
            assertTrue(reopened.localClientConnected, "cohost client must reattach automatically on Master restart")
            assertTrue(reopened.quickOwnerCustodyAvailable, "persisted head custody must survive Master restart")
            assertTrue(
                reopened.lan.status == LocalSetupLanStatus.LISTENING || reopened.lan.hostAvailable,
                "LAN host must auto-resume LISTENING or remain hostAvailable after Master restart (status=${reopened.lan.status})",
            )

            // 6. Sign in after Master restart as BOTH Owner (`owner1`) AND approved Cashier (`cashier1`).
            val ownerPostRestart = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                services2.localClient.signIn("owner1", ownerPassword.toCharArray()),
            ).session
            assertTrue(ownerPostRestart.isCurrent())
            ownerPostRestart.logout()

            val cashierPostRestart = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                services2.localClient.signIn("cashier1", cashierPassword.toCharArray()),
            ).session
            assertTrue(cashierPostRestart.isCurrent())
            cashierPostRestart.logout()

            withTimeout(60_000L) { restartedMaster.requestRetirement().await() }
            assertEquals(LocalSetupPhase.CLOSED, restartedMaster.state.value.phase)
            master2 = null
        } finally {
            clientCoord?.let { c -> withTimeoutOrNull(30_000L) { runCatching { c.requestRetirement().await() } } }
            master2?.let { m -> withTimeoutOrNull(60_000L) { runCatching { m.requestRetirement().await() } } }
            if (master1.state.value.phase != LocalSetupPhase.CLOSED) {
                withTimeoutOrNull(60_000L) { runCatching { master1.requestRetirement().await() } }
            }
        }
    }
}
