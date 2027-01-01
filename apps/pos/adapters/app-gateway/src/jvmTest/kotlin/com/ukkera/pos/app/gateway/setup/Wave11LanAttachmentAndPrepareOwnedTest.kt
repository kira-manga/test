package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.app.gateway.setup.independent.applicationlanattachment.ApplicationLanEvents
import com.ukkera.pos.app.gateway.setup.independent.applicationlanattachment.ApplicationLanForbiddenStorage
import com.ukkera.pos.app.gateway.setup.independent.applicationlanattachment.ApplicationLanFreshTarget
import com.ukkera.pos.app.gateway.setup.independent.applicationlanattachment.ApplicationLanLaunchStorage
import com.ukkera.pos.app.gateway.setup.independent.applicationlanattachment.ApplicationLanMemoryIntents
import com.ukkera.pos.app.gateway.setup.independent.freshdevicepairingworkflow.FreshDevicePairingWorkflowData
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanInput
import com.ukkera.pos.app.setup.LocalSetupLanNetwork
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.diagnostics.PosDiagBatchEnvelope
import com.ukkera.pos.diagnostics.PosDiagConfig
import com.ukkera.pos.diagnostics.PosDiagTransport
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.types.DomainId
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class Wave11LanAttachmentAndPrepareOwnedTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val endpoint = LocalSetupLanEndpoint("192.168.1.50", 9443)
    private val lanInput = LocalSetupLanInput(
        allowedSubnets = listOf("192.168.1.0/24"),
        interfaceName = "wlan0",
        localAddress = "192.168.1.25",
        listenPort = 0,
    )
    private val wlanNetwork = LocalSetupLanNetwork(
        interfaceName = "wlan0",
        localAddress = "192.168.1.25",
        subnet = "192.168.1.0/24",
    )

    private fun TestScope.createHostAndLanClient(
        fakeClient: LocalSetupLanClient,
        observeNetworks: () -> List<LocalSetupLanNetwork>,
    ): Triple<SetupCoordinatorHost, LanClient, CoroutineScope> {
        val events = ApplicationLanEvents()
        val data = FreshDevicePairingWorkflowData()
        val gate = LocalSetupMonitor()
        val hostScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        val activeWorkFlag = AtomicBoolean(false)
        val services = object : LocalSetupNativeServices {
            override val compositionProfile = LocalMasterSdkProfileV1
            override suspend fun openProvisioner(originalOnly: Boolean) = error("unused")
            override suspend fun openTarget(preparation: Boolean): SelfOwnedNativeOpenResult = error("unused")
            override suspend fun openMaster(context: SelfOwnedLocalSecurityContext): LocalSetupMasterOpenResult = error("unused")
            override suspend fun openOriginalReceipt(context: SelfOwnedLocalSecurityContext): LocalMasterInstallationReceiptOpenResult = error("unused")
            override suspend fun connectClient(master: LocalSetupMaster, action: LocalOriginalClientJournalAction): LocalSetupClient? = null
            override fun ownsEmployeeConnection(connection: LocalSetupEmployeeConnection) = false
            override fun publishClient(owner: Any, client: LocalSetupClient) = Unit
            override fun withdrawClient(owner: Any) = Unit
            override suspend fun prepareFreshDeviceTarget(scope: BranchScope, capabilities: Set<String>) = error("unused")
            override suspend fun openOriginalFreshDeviceTarget() = error("unused")
            override fun retainLanHost(master: LocalSetupMaster, scope: CoroutineScope, settings: LocalSetupLanSettings) = error("unused")
            override fun retainLanClient(
                target: LocalSetupFreshDeviceTarget,
                scope: CoroutineScope,
                originalPairingActionId: DomainId,
                settings: LocalSetupLanSettings,
            ): LocalSetupLanClient = fakeClient
            override suspend fun observeLanNetworks(): List<LocalSetupLanNetwork> = observeNetworks()
        }

        lateinit var host: SetupCoordinatorHost
        host = SetupCoordinatorHost(
            services = services,
            employeeSetupIntents = LocalEmployeeSetupIntents(ApplicationLanForbiddenStorage(events, "employee")),
            launchRecord = LocalMasterLaunchRecord(ApplicationLanLaunchStorage(events)),
            beforeClientHosting = {},
            deviceAdmissionIntents = LocalDeviceAdmissionIntents(ApplicationLanForbiddenStorage(events, "admission")),
            freshDevicePairingIntents = LocalFreshDevicePairingIntents(
                ApplicationLanMemoryIntents(events, "target"),
                ApplicationLanMemoryIntents(events, "master"),
            ),
            pairingDocuments = null,
            lifecycleIntents = null,
            stopBindingIntents = null,
            lanLaunchRecord = null,
            gate = gate,
            scope = hostScope,
            activeWorkProvider = { activeWorkFlag.get() },
            activeWorkKindProvider = { if (activeWorkFlag.get()) LocalSetupWork.CONNECTING_LAN_CLIENT else null },
            retiringProvider = { false },
            startOp = { _, _, _, _, build ->
                val op = build()
                activeWorkFlag.set(true)
                hostScope.launch {
                    try { op.execute() } finally { op.clear(); activeWorkFlag.set(false) }
                }
            },
            canAdmitOp = { true },
            continueWorkOp = { true },
            changeOp = { fn -> host.view = fn(host.view) },
            failOp = {},
            acquisitionFailureOp = {},
            nativeFailureOp = {},
            authorityFailureOp = {},
            problemLockedOp = { problem -> host.view = host.view.copy(problem = problem) },
            publishLockedOp = {},
            lockPresentationOp = {},
            requestRetirementOp = { CompletableDeferred(Unit) },
            beginRetirementOp = { CompletableDeferred(Unit) },
        )
        val noOpQuickStore = SetupQuickStoreCoordinator(
            gate = gate,
            scope = hostScope,
            headCustody = InMemoryLocalMasterHeadCustody(),
            isRetiringLocked = { false },
            continueWork = { false },
            change = {},
            publishLocked = {},
            problemLocked = {},
            fail = {},
            nativeFailure = {},
            authorityFailure = {},
            start = { _, _, _ -> },
            host = object : SetupQuickStoreCoordinator.QuickStoreHost {
                override suspend fun acquireProvisioner(originalOnly: Boolean): SetupQuickStoreCoordinator.ProvisionerHandle? = null
                override fun retainFoundingAction(action: com.ukkera.pos.security.LocalCompanyFoundingAction) = Unit
                override fun retainBranchAction(action: com.ukkera.pos.security.LocalProvisionerPendingAction) = Unit
                override fun retainPreparationCoordinates(coordinates: com.ukkera.pos.security.SelfOwnedAllocationCoordinatesV1) = Unit
                override suspend fun prepareAndReadTarget(coordinates: com.ukkera.pos.security.SelfOwnedAllocationCoordinatesV1, branchName: String): Boolean = false
                override suspend fun openOriginalInstallation(keepPendingOwner: Boolean) = Unit
                override fun activeOperationalTargetLocked(): SetupQuickStoreCoordinator.OperationalTargetHandle? = null
                override suspend fun presentInstallationResult(outcome: com.ukkera.pos.database.LocalMasterInstallationOutcome) = Unit
                override suspend fun attachReopenedCohostClient(): Boolean = false
                override fun approveEmployeeEnrollment(reviewId: DomainId, headSecret: CharArray, managerAuthGate: SetupManagerAuthGate?) = Unit
                override fun approveEmployeePolicy(reviewId: DomainId, headSecret: CharArray, managerAuthGate: SetupManagerAuthGate?) = Unit
                override fun approveDeviceAdmission(reviewId: DomainId, headSecret: CharArray, managerAuthGate: SetupManagerAuthGate?) = Unit
                override fun canOrchestrateLanDeviceAcceptLocked(): Boolean = false
                override fun runOrchestratedLanDeviceAccept(reviewId: DomainId, secret: CharArray, managerAuthGate: SetupManagerAuthGate?) = Unit
            },
        )
        host.selfRegistration = SetupSelfRegistrationCoordinator(
            gate = gate,
            scope = hostScope,
            employeeSetupIntents = host.employeeSetupIntents,
            quickStore = noOpQuickStore,
            isRetiringLocked = { false },
            currentViewLocked = { host.view },
            elapsedOrNull = { 0L },
            activeLocalClientLocked = { null },
            activeTargetBranchNameLocked = { null },
            connectedLanClientLocked = { null },
            requireEmployeeTargetContextLocked = { error("unused") },
            publishLocked = {},
            problemLocked = {},
            start = { _, _, _ -> },
            employeeOpenPhases = emptySet(),
        )

        val origData = data.original()
        val actionId = origData.prepared.originalActionId
        val original = LocalSetupFreshDeviceTargetOriginal().apply {
            retainReference(data.responseReference(origData))
            retainIdentity(data.identityT)
            retainPossession(origData.possession)
            val masterPeer = "e".repeat(51) + "a"
            val masterFp = "f".repeat(51) + "a"
            val masterAppBinding = "g".repeat(51) + "a"
            fun adaptArgs(paramTypes: Array<Class<*>>, raw: List<Any?>): Array<Any?> {
                val out = arrayOfNulls<Any>(paramTypes.size)
                for (i in paramTypes.indices) {
                    if (i >= raw.size) {
                        out[i] = null // Kotlin DefaultConstructorMarker for value-class constructors
                    } else {
                        val arg = raw[i]
                        out[i] = if (paramTypes[i] == String::class.java && arg != null && arg !is String) {
                            arg.javaClass.getMethod("getValue").invoke(arg)
                        } else arg
                    }
                }
                return out
            }
            val captureMethod = com.ukkera.pos.security.LocalMasterSdkOriginalV1.Companion::class.java
                .declaredMethods.first { it.name.startsWith("capture") }.apply { isAccessible = true }
            val masterSdkOriginal = captureMethod.invoke(
                com.ukkera.pos.security.LocalMasterSdkOriginalV1.Companion,
                *adaptArgs(
                    captureMethod.parameterTypes,
                    listOf(
                        DomainId.random(),
                        checkNotNull(data.originalSetup.receipt).core.allocation,
                        data.identityT.nativeApplication,
                        dev.p2pkit.core.AppId(data.appId),
                        dev.p2pkit.core.PeerId("p2id2-$masterPeer"),
                        dev.p2pkit.core.PeerFingerprint("p2f1-$masterFp"),
                        "p2pkit:v2:p2a1-$masterAppBinding:p2f1-$masterFp",
                        "Test Master",
                    ),
                ),
            ) as com.ukkera.pos.security.LocalMasterSdkOriginal
            val identityClass = Class.forName("com.ukkera.pos.security.NativeDevicePairingApprovedMasterIdentityV1")
            val identityCtor = identityClass.declaredConstructors.maxBy { it.parameterCount }.apply { isAccessible = true }
            val approvedCtor = com.ukkera.pos.security.LocalDevicePairingApprovedMaster::class.java
                .declaredConstructors.single().apply { isAccessible = true }
            val nativeIdentity = identityCtor.newInstance(
                *adaptArgs(
                    identityCtor.parameterTypes,
                    listOf(
                        masterSdkOriginal,
                        data.identityT,
                        actionId,
                        FreshDevicePairingWorkflowData.id("master_request_A"),
                        data.scope,
                        data.identityT.target.admission.deviceId,
                        data.identityT.target.keyId,
                        data.rootId,
                        DomainId.random(),
                        DomainId.random(),
                        "a".repeat(64),
                        com.ukkera.pos.security.PayloadDigest("b".repeat(64)),
                        com.ukkera.pos.security.PayloadDigest("c".repeat(64)),
                        origData.challenge.challengeDigest,
                        com.ukkera.pos.security.PayloadDigest(freshPossessionDigest(origData.possession)),
                    ),
                ),
            )
            val approvedMaster = approvedCtor.newInstance(nativeIdentity) as com.ukkera.pos.security.LocalDevicePairingApprovedMaster
            retainVerifiedMaster(approvedMaster)
        }
        val freshTarget = FreshDeviceTarget(original).apply {
            capture(ApplicationLanFreshTarget(data, events))
        }
        val lanScope = CoroutineScope(hostScope.coroutineContext + SupervisorJob())
        val attachment = LanClient(
            target = freshTarget,
            original = original,
            actionId = actionId,
            settings = LocalSetupLanSettings.from(lanInput),
            selectedEndpoint = endpoint,
            retainedScope = lanScope,
        ).apply {
            capture(fakeClient)
        }
        host.native = freshTarget
        host.freshTargetOriginal = original
        host.lanAttachment = attachment
        host.view = host.view.copy(phase = LocalSetupPhase.FRESH_DEVICE_PAIRING)
        return Triple(host, attachment, hostScope)
    }

    @Test
    fun f02_failedInitialPrepareDoesNotLoopAutoRecoverAndPreparedOnceEnablesRecovery() = runTest {
        val recoverAttempts = AtomicInteger(0)
        val connectAttempts = AtomicInteger(0)
        val connectedFlag = AtomicBoolean(false)
        val fakeClient = object : LocalSetupLanClient {
            override suspend fun connect(endpoint: LocalSetupLanEndpoint) {
                connectAttempts.incrementAndGet()
                connectedFlag.set(true)
            }
            override suspend fun recoverTransport(replacement: LocalSetupLanSettings?) {
                recoverAttempts.incrementAndGet()
            }
            override fun transportConnectedNow(): Boolean = connectedFlag.get()
            override suspend fun close() { connectedFlag.set(false) }
        }

        val (host, attachment, hostScope) = createHostAndLanClient(fakeClient) { listOf(wlanNetwork) }
        try {
            // Simulate failed initial prepareOwned(): UNAVAILABLE with preparedOnce = false, connectedOnce = false.
            withSetupLock(host.gate) {
                attachment.status = LocalSetupLanStatus.UNAVAILABLE
                attachment.preparedOnce = false
                attachment.connectedOnce = false
                attachment.automaticResumeRequested = false
                host.lanAttachmentCoordinator.startLanClientMonitorLocked(attachment)
            }

            // Advance well past multiple monitor ticks -> ZERO monitor_auto_recover / recoverTransport loops!
            advanceTimeBy(65_000L)
            runCurrent()
            assertEquals(0, recoverAttempts.get(), "Failed initial preparation (preparedOnce=false) must NOT loop recoverTransport")

            // Once an explicit retry succeeds and sets preparedOnce = true, subsequent disconnect DOES auto-recover!
            withSetupLock(host.gate) {
                attachment.preparedOnce = true
            }
            advanceTimeBy(5_000L)
            runCurrent()
            assertTrue(recoverAttempts.get() >= 1, "Monitor must auto-recover once preparedOnce=true")
            assertTrue(connectAttempts.get() >= 1, "Monitor recovery must reconnect to endpoint")
            assertEquals(LocalSetupLanStatus.CONNECTED, attachment.status)
        } finally {
            hostScope.cancel()
            attachment.retainedScope.cancel()
        }
    }

    @Test
    fun f02_singleFlightPreparationClearsFailedSlotAndClosesPartialCustodyOnFailureAndRetriesCleanly() = runTest {
        val ownedScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        val gate = Mutex()
        var slot: Deferred<String>? = null
        var heldCustody: String? = null
        var heldCreds: String? = null
        val closedCustodies = mutableListOf<String>()
        val closedCreds = mutableListOf<String>()
        val attempts = AtomicInteger(0)

        suspend fun runPrepare(): String {
            val pending = gate.withLock {
                slot ?: runSingleFlightPreparation(
                    scope = ownedScope,
                    gate = gate,
                    assignSlot = { slot = it },
                    clearSlotIfSame = { if (slot === it) slot = null },
                    onCustodyAcquired = { heldCustody = it },
                    clearCustodyIfSame = { if (heldCustody === it) heldCustody = null },
                    onCredentialsAcquired = { heldCreds = it },
                    clearCredentialsIfSame = { if (heldCreds === it) heldCreds = null },
                    closeCustody = { closedCustodies += it },
                    closeCredentials = { closedCreds += it },
                ) { reportCustody, reportCredentials ->
                    val attempt = attempts.incrementAndGet()
                    reportCustody("custody-$attempt")
                    if (attempt == 1) {
                        throw IllegalStateException("Device credential journal is unavailable")
                    }
                    reportCredentials("creds-$attempt")
                    "rpc-ready-$attempt"
                }
            }
            return pending.await()
        }

        // Attempt 1 fails after acquiring custody-1 -> slot, heldCustody cleared and custody-1 closed!
        val error = assertFailsWith<IllegalStateException> { runPrepare() }
        assertEquals("Device credential journal is unavailable", error.message)
        assertNull(slot, "Failed preparing deferred must be cleared so retries are not poisoned")
        assertNull(heldCustody, "Partial custody reference must be cleared on failure")
        assertNull(heldCreds)
        assertEquals(listOf("custody-1"), closedCustodies, "Partial custody must be closed on failure")
        assertTrue(closedCreds.isEmpty())

        // Attempt 2 runs fresh preparation and succeeds cleanly!
        val ready = runPrepare()
        assertEquals("rpc-ready-2", ready)
        assertEquals(2, attempts.get())
        assertEquals("custody-2", heldCustody)
        assertEquals("creds-2", heldCreds)
        assertTrue(slot?.isCompleted == true && slot?.isCancelled == false)
        ownedScope.cancel()
    }

    @Test
    fun f13_lanClientMonitorDefersWhileInterfacesEmptyAndAutoRecoversWhenInterfaceReturns() = runTest {
        val observedNetworks = AtomicReference<List<LocalSetupLanNetwork>>(listOf(wlanNetwork))
        val transportAlive = AtomicBoolean(true)
        val recoverCalls = AtomicInteger(0)
        val connectCalls = AtomicInteger(0)

        val shipped = mutableListOf<PosDiagBatchEnvelope>()
        PosDiag.resetForTest(
            testConfig = PosDiagConfig(
                endpoint = "https://example.invalid/pos-logs/v1/ingest",
                ingestToken = "test-token",
                deviceId = "test-dev",
                sessionId = "sess-w11-f13",
                appVersion = "test-1.0",
                platform = "JVM",
                localConsoleEnabled = false,
                remoteShippingEnabled = true,
            ),
            testTransport = PosDiagTransport { _, _, bytes ->
                shipped += json.decodeFromString(PosDiagBatchEnvelope.serializer(), bytes.decodeToString())
                202
            },
        )

        val fakeClient = object : LocalSetupLanClient {
            override suspend fun connect(endpoint: LocalSetupLanEndpoint) {
                connectCalls.incrementAndGet()
                transportAlive.set(true)
            }
            override suspend fun recoverTransport(replacement: LocalSetupLanSettings?) {
                recoverCalls.incrementAndGet()
            }
            override fun transportConnectedNow(): Boolean = transportAlive.get()
            override suspend fun close() { transportAlive.set(false) }
        }

        val (host, attachment, hostScope) = createHostAndLanClient(fakeClient) { observedNetworks.get() }
        try {
            // 1. Start in CONNECTED state after having previously observed non-empty wlan0
            withSetupLock(host.gate) {
                attachment.status = LocalSetupLanStatus.CONNECTED
                attachment.connectedOnce = true
                attachment.preparedOnce = true
                attachment.observedNonEmptyLanNetworks = true
                host.lanNetworks = listOf(wlanNetwork)
                host.lanAttachmentCoordinator.startLanClientMonitorLocked(attachment)
            }

            // 2. Wi-Fi flaps down: transport disconnects AND observeLanNetworks() transitions non-empty -> empty
            observedNetworks.set(emptyList())
            transportAlive.set(false)
            advanceTimeBy(45_000L)
            runCurrent()

            assertEquals(LocalSetupLanStatus.UNAVAILABLE, attachment.status)
            assertTrue(attachment.networkReselectionRequired, "Empty interfaces must hold networkReselectionRequired=true")
            assertEquals(0, recoverCalls.get(), "Must defer recoverTransport() while all interfaces are down")
            PosDiag.flushBlockingForTest()
            val waitingLogs = shipped.flatMap { it.events }.filter {
                it.component == "setup.lan_client" && it.event == "network_interface_down_waiting"
            }
            assertEquals(1, waitingLogs.size, "Must emit a single calm network_interface_down_waiting log while down")

            // 3. wlan0 comes back up -> monitor automatically recovers and reconnects!
            observedNetworks.set(listOf(wlanNetwork))
            advanceTimeBy(35_000L)
            runCurrent()

            assertTrue(recoverCalls.get() >= 1, "Must auto-recover once wlan0 reappears")
            assertTrue(connectCalls.get() >= 1, "Must reconnect after interface returns")
            assertEquals(LocalSetupLanStatus.CONNECTED, attachment.status)
            assertFalse(attachment.networkReselectionRequired)
        } finally {
            hostScope.cancel()
            attachment.retainedScope.cancel()
        }
    }

    @Test
    fun w17_p02_foregroundProbePreservesPublishedAuthenticationAcrossInPlaceReconnect() = runTest {
        val transportAlive = AtomicBoolean(false)
        val inPlaceRecoverCalls = AtomicInteger(0)
        val fullRecoverCalls = AtomicInteger(0)
        val connectCalls = AtomicInteger(0)
        val abortGraceCalls = AtomicInteger(0)
        val denyAuthCalls = AtomicInteger(0)

        val fakeAuth = object : LocalSetupLanAuthentication {
            override val gateway: com.ukkera.pos.app.BranchUiGateway get() = error("unused")
            override fun isCurrent(): Boolean = denyAuthCalls.get() == 0
            override fun denyNewWork() { denyAuthCalls.incrementAndGet() }
        }
        val fakeClient = object : LocalSetupLanClient, InPlaceReconnectLanClient {
            override fun transportConnectedNow(): Boolean = transportAlive.get()
            override fun beginTransportReconnectGrace(): Boolean = true
            override suspend fun recoverTransportInPlace() { inPlaceRecoverCalls.incrementAndGet() }
            override fun abortTransportReconnectGrace() { abortGraceCalls.incrementAndGet() }
            override suspend fun recoverTransport(replacement: LocalSetupLanSettings?) { fullRecoverCalls.incrementAndGet() }
            override suspend fun connect(endpoint: LocalSetupLanEndpoint) {
                connectCalls.incrementAndGet()
                transportAlive.set(true)
            }
            override suspend fun authentication(): LocalSetupLanAuthentication = fakeAuth
            override suspend fun close() { transportAlive.set(false) }
        }

        val (host, attachment, hostScope) = createHostAndLanClient(fakeClient) { listOf(wlanNetwork) }
        try {
            withSetupLock(host.gate) {
                attachment.status = LocalSetupLanStatus.CONNECTED
                attachment.connectedOnce = true
                attachment.preparedOnce = true
                attachment.authentication = fakeAuth
                attachment.authenticationPublished = true
            }

            // Foreground probe detects dead iOS background socket -> must recover IN PLACE without denying auth!
            host.lanAttachmentCoordinator.probeLanClientLiveness()
            runCurrent()
            advanceTimeBy(100L)
            runCurrent()

            assertEquals(1, inPlaceRecoverCalls.get(), "Foreground probe disconnect must use recoverTransportInPlace")
            assertEquals(0, fullRecoverCalls.get(), "Must not call destructive recoverTransport on transient disconnect")
            assertEquals(0, denyAuthCalls.get(), "Active authentication must NOT be denied during in-place reconnect")
            assertEquals(0, abortGraceCalls.get(), "Reconnect grace must not abort on successful recovery")
            assertEquals(1, connectCalls.get(), "Must reconnect to pinned endpoint")
            assertEquals(LocalSetupLanStatus.CONNECTED, attachment.status)
            assertTrue(attachment.authenticationPublished)
        } finally {
            hostScope.cancel()
            attachment.retainedScope.cancel()
        }
    }
}
