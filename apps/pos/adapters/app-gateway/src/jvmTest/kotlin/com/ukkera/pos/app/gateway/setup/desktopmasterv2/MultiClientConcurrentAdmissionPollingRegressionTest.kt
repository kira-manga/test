package com.ukkera.pos.app.gateway.setup.desktopmasterv2

import com.sun.jna.Platform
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
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanInput
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupLanWorkflow
import com.ukkera.pos.app.setup.LocalSetupPhase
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
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.LocalTrainingSdkProfileV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Real 2-Client Concurrent Device Admission + Active Self-Registration Polling Regression Test (#882).
 *
 * Reproduces the exact real-device failure observed on Windows Master + Android Client:
 * 1. Client 1 pairs and connects over real P2pKit mTLS to Master, fetches branch_info, and submits
 *    a cashier self-registration (`cashier1` -> `PENDING`), with live polling active.
 * 2. While Client 1 is connected and actively polling `self_reg.status` against Master, Client 2
 *    performs the full real LAN pairing + Master single-flow `approveDeviceAdmissionWithCustody`
 *    (`runOrchestratedLanDeviceAccept`: PBKDF2/P-256 endorsement + `insertAdmission` + trust reload).
 * 3. Proves Client 1 NEVER gets `EXPIRED`, NEVER loses its mTLS connection (`CONNECTED`), Client 2
 *    connects cleanly over mTLS and fetches `branch_info`, AND Master's approval of `cashier1`
 *    propagates to Client 1's still-running poller as `APPROVED` without re-submitting!
 */
class MultiClientConcurrentAdmissionPollingRegressionTest {
    private val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
    private val base: Path = Files.createTempDirectory(
        Path.of(System.getProperty("user.home")),
        ".multi-client-admission-reg-",
        ownerOnly,
    )
    private val os = LinuxTestOs(base, N.binding(N.macIdentity))
    private val slot = LocalTrainingCompositionSlot.TRAINING_2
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

    private suspend fun pairAndConnectClient(
        master: LocalSetupCoordinator,
        client: LocalSetupCoordinator,
        branchScope: BranchScope,
        bindAddress: String,
        lanInput: LocalSetupLanInput,
        rpcEndpoint: LocalSetupLanEndpoint,
        deviceName: String,
    ) {
        master.openFreshDevicePairing()
        master.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master openFreshDevicePairing ($deviceName)")
        master.beginFreshDevicePairing()
        master.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master beginFreshDevicePairing ($deviceName)")
        master.startLanPairingCourier(bindAddress)
        val courierView = withTimeout(10_000L) {
            master.state.first { it.freshDevicePairing?.lanCourier?.invite != null }
        }
        val invite = assertNotNull(courierView.freshDevicePairing?.lanCourier?.invite)

        client.chooseFreshDeviceTarget()
        client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "$deviceName chooseFreshDeviceTarget")
        client.acceptLanPairingInvite(invite.toQrUri())
        client.reviewFreshDeviceTarget(
            LocalSetupFreshDeviceTargetInput(
                scope = branchScope,
                capabilities = setOf("pos_sale"),
                appId = LocalTrainingSdkProfileV1(slot).appId(branchScope).value,
                deviceName = deviceName,
            ),
        )
        var cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "$deviceName review")
        client.prepareFreshDeviceTarget(assertNotNull(cView.freshDevicePairing).reviewId)
        cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "$deviceName prepare")
        client.acquireFreshDeviceSdkIdentity(assertNotNull(cView.freshDevicePairing).reviewId)
        cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "$deviceName acquire sdk id")
        client.sendFreshDeviceIdentityOverLan(assertNotNull(cView.freshDevicePairing).reviewId)
        cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "$deviceName send identity")

        val mIdentityReady = withTimeout(10_000L) {
            master.state.first { it.freshDevicePairing?.lanCourier?.identityReceivedOnLan == true }
        }
        master.receiveFreshDeviceIdentityFromLan(assertNotNull(mIdentityReady.freshDevicePairing).reviewId)
        var mView = master.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master receive identity ($deviceName)")
        master.prepareFreshDeviceChallenge(assertNotNull(mView.freshDevicePairing).reviewId)
        mView = master.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master prepare challenge ($deviceName)")
        master.publishFreshDeviceChallengeToLan(assertNotNull(mView.freshDevicePairing).reviewId)
        master.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master publish challenge ($deviceName)")

        client.fetchFreshDeviceChallengeFromLan(assertNotNull(cView.freshDevicePairing).reviewId)
        cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "$deviceName fetch challenge")
        client.respondFreshDeviceChallenge(assertNotNull(cView.freshDevicePairing).reviewId)
        cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "$deviceName respond challenge")
        client.sendFreshDevicePossessionOverLan(assertNotNull(cView.freshDevicePairing).reviewId)
        cView = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "$deviceName send possession")

        val mProofReady = withTimeout(10_000L) {
            master.state.first { it.freshDevicePairing?.lanCourier?.possessionReceivedOnLan == true }
        }
        master.receiveFreshDevicePossessionFromLan(assertNotNull(mProofReady.freshDevicePairing).reviewId)
        mView = master.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master receive possession ($deviceName)")
        master.proveFreshDeviceTarget(assertNotNull(mView.freshDevicePairing).reviewId)
        mView = master.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master prove target ($deviceName)")
        master.handoffFreshDeviceAdmission(assertNotNull(mView.freshDevicePairing).reviewId)
        val admissionView = master.settle(LocalSetupPhase.DEVICE_ADMISSION, "master handoff ($deviceName)")
        val admissionReviewId = assertNotNull(admissionView.deviceAdmission).reviewId

        val cMasterReview = kotlinx.coroutines.coroutineScope {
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
            master.approveDeviceAdmissionWithCustody(admissionReviewId)
            master.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "master approveDeviceAdmissionWithCustody ($deviceName)")
            clientFetchJob.await()
        }
        client.verifyApprovedPairingMaster(assertNotNull(cMasterReview.freshDevicePairing).reviewId)
        val cVerified = client.settle(LocalSetupPhase.FRESH_DEVICE_PAIRING, "$deviceName verifyApprovedPairingMaster")
        assertEquals(LocalSetupFreshDevicePairingStage.TARGET_MASTER_VERIFIED, cVerified.freshDevicePairing?.stage)

        master.closeFreshDevicePairing()
        master.settle(LocalSetupPhase.INSTALLATION_RETAINED, "master closeFreshDevicePairing ($deviceName)")

        client.connectLanClient(lanInput, rpcEndpoint)
        val connected = withTimeout(30_000L) {
            client.state.first {
                it.work == null && it.lan.status == LocalSetupLanStatus.CONNECTED
            }
        }
        assertEquals(LocalSetupLanStatus.CONNECTED, connected.lan.status)
    }

    @Test
    fun client1ActiveSelfRegPollingSurvivesConcurrentClient2AdmissionAndConnect(): Unit = runBlocking {
        if (!Platform.isLinux()) return@runBlocking
        val lanNet = LocalSetupNativeLanNetworks.observe().firstOrNull() ?: return@runBlocking

        val client1DataRoot = Files.createDirectory(base.resolve("client1-xdg"), ownerOnly)
        val client1SetupRoot = Files.createDirectory(base.resolve("setup-client1"), ownerOnly)
        val client2DataRoot = Files.createDirectory(base.resolve("client2-xdg"), ownerOnly)
        val client2SetupRoot = Files.createDirectory(base.resolve("setup-client2"), ownerOnly)

        val (master, _) = openMasterStack()
        var client1: LocalSetupCoordinator? = null
        var client2: LocalSetupCoordinator? = null
        try {
            master.createStoreWithSingleOwner(
                LocalSetupQuickBranchInput(
                    branchName = "Multi-Client Cafe",
                    businessType = LocalBusinessType.CAFE,
                    currencyCode = "EGP",
                    taxRatePercent = "14",
                    ownerDisplayName = "Owner One",
                    ownerLogin = "owner1",
                    protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                ),
                ownerPassword.toCharArray(),
            )
            val created = master.settle(LocalSetupPhase.INSTALLATION_RETAINED, "createStoreWithSingleOwner")
            val nativeSummary = assertNotNull(created.native)
            val branchScope = BranchScope(
                nativeSummary.organizationId,
                nativeSummary.companyId,
                nativeSummary.branchId,
            )

            master.startLanHost(
                LocalSetupLanInput(
                    allowedSubnets = listOf(lanNet.subnet),
                    interfaceName = lanNet.interfaceName,
                    localAddress = lanNet.localAddress,
                    listenPort = 0,
                    advertiseHost = true,
                ),
            )
            val listening = master.settle(LocalSetupPhase.INSTALLATION_RETAINED, "startLanHost")
            assertEquals(LocalSetupLanStatus.LISTENING, listening.lan.status)
            val rpcEndpoint = assertNotNull(listening.lan.endpoint)
            val clientLanInput = LocalSetupLanInput(
                allowedSubnets = listOf(lanNet.subnet),
                interfaceName = lanNet.interfaceName,
                localAddress = lanNet.localAddress,
                listenPort = 0,
                workflow = LocalSetupLanWorkflow.AUTHENTICATION_ONLY,
            )

            // 1. Pair & connect Client 1 over real P2pKit mTLS.
            LinuxDesktopFiles.withIsolatedDataRootForTests(client1DataRoot) {
                runBlocking {
                    val (c1, _) = openLinuxClientStack(client1SetupRoot)
                    client1 = c1
                    pairAndConnectClient(
                        master = master,
                        client = c1,
                        branchScope = branchScope,
                        bindAddress = rpcEndpoint.address,
                        lanInput = clientLanInput,
                        rpcEndpoint = rpcEndpoint,
                        deviceName = "Counter 1",
                    )
                    // Wait for branch_info over mTLS, then submit cashier1 self-registration -> PENDING.
                    withTimeout(15_000L) {
                        c1.state.first { it.clientRegistrationBranchInfo != null }
                    }
                    c1.submitClientEmployeeRegistration(
                        displayName = "Cashier One",
                        login = "cashier1",
                        password = cashierPassword.toCharArray(),
                        requestedRole = LocalEmployeeRolePreset.CASHIER,
                        requestedActions = emptySet(),
                        sourceDeviceName = "Counter 1",
                    )
                    withTimeout(15_000L) {
                        c1.state.first { it.clientRegistrationStatus == LocalSelfRegistrationStatus.PENDING }
                    }
                }
            }

            val c1Active = checkNotNull(client1)
            val client1Anomalies = CopyOnWriteArrayList<String>()
            val monitoring = AtomicBoolean(true)
            val monitorJob = launch(Dispatchers.Default) {
                c1Active.state.collect { v ->
                    if (!monitoring.get()) return@collect
                    if (v.clientRegistrationStatus == LocalSelfRegistrationStatus.EXPIRED) {
                        client1Anomalies += "client1_self_reg_expired"
                    }
                    if (v.lan.status != LocalSetupLanStatus.CONNECTED) {
                        client1Anomalies += "client1_lan_status=${v.lan.status}"
                    }
                }
            }

            try {
                // 2. While Client 1 is actively polling self_reg.status every 2s against Master,
                //    pair, approve (approveDeviceAdmissionWithCustody), AND connect Client 2!
                LinuxDesktopFiles.withIsolatedDataRootForTests(client2DataRoot) {
                    runBlocking {
                        val (c2, _) = openLinuxClientStack(client2SetupRoot)
                        client2 = c2
                        pairAndConnectClient(
                            master = master,
                            client = c2,
                            branchScope = branchScope,
                            bindAddress = rpcEndpoint.address,
                            lanInput = clientLanInput,
                            rpcEndpoint = rpcEndpoint,
                            deviceName = "Counter 2",
                        )
                        val c2BranchInfo = withTimeout(15_000L) {
                            c2.state.first { it.clientRegistrationBranchInfo != null }.clientRegistrationBranchInfo
                        }
                        assertNotNull(c2BranchInfo)
                        assertEquals("Multi-Client Cafe", c2BranchInfo.branchName)
                    }
                }

                // Wait one full poll cycle after Client 2 admission & connect to ensure zero delayed disconnects.
                delay(2_500L)
                assertTrue(
                    client1Anomalies.isEmpty(),
                    "Client 1 suffered anomalies during concurrent Client 2 admission: $client1Anomalies",
                )
                assertEquals(LocalSetupLanStatus.CONNECTED, c1Active.state.value.lan.status)
                assertEquals(LocalSelfRegistrationStatus.PENDING, c1Active.state.value.clientRegistrationStatus)

                // 3. Approve cashier1 on Master -> Client 1's still-running poller MUST observe APPROVED!
                val pendingReq = withTimeout(10_000L) {
                    master.state.first { s -> s.pendingEmployeeRegistrations.any { it.login == "cashier1" } }
                        .pendingEmployeeRegistrations.first { it.login == "cashier1" }
                }
                master.approvePendingEmployeeRegistration(pendingReq.requestId, pendingReq.requestedActions)
                master.settle(LocalSetupPhase.INSTALLATION_RETAINED, "master approvePendingEmployeeRegistration")

                val approvedView = withTimeout(15_000L) {
                    c1Active.state.first { it.clientRegistrationStatus == LocalSelfRegistrationStatus.APPROVED }
                }
                assertEquals(LocalSelfRegistrationStatus.APPROVED, approvedView.clientRegistrationStatus)
                assertNull(approvedView.clientRegistrationError)
                assertTrue(
                    client1Anomalies.isEmpty(),
                    "Client 1 suffered anomalies before approval: $client1Anomalies",
                )
            } finally {
                monitoring.set(false)
                monitorJob.cancel()
            }
        } finally {
            client2?.let { withTimeoutOrNull(30_000L) { it.requestRetirement().await() } }
            client1?.let { withTimeoutOrNull(30_000L) { it.requestRetirement().await() } }
            withTimeoutOrNull(60_000L) { master.requestRetirement().await() }
        }
    }
}
