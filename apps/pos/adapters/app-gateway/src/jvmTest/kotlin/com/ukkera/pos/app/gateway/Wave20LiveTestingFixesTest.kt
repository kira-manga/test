package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.gateway.setup.InMemoryLocalMasterHeadCustody
import com.ukkera.pos.app.gateway.setup.LocalEmployeeSetupIntents
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchStorage
import com.ukkera.pos.app.gateway.setup.LocalMasterQuickBranchProfile
import com.ukkera.pos.app.gateway.setup.LocalSetupClient
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
import com.ukkera.pos.app.gateway.setup.LocalSetupEmployeeConnection
import com.ukkera.pos.app.gateway.setup.LocalSetupExecution
import com.ukkera.pos.app.gateway.setup.LocalSetupIntentStorage
import com.ukkera.pos.app.gateway.setup.LocalSetupMaster
import com.ukkera.pos.app.gateway.setup.LocalSetupMasterOpenResult
import com.ukkera.pos.app.gateway.setup.LocalSetupMonitor
import com.ukkera.pos.app.gateway.setup.LocalSetupNativeServices
import com.ukkera.pos.app.gateway.setup.SetupCoordinatorConstants
import com.ukkera.pos.app.gateway.setup.SetupManagerAuthGate
import com.ukkera.pos.app.gateway.setup.SetupQuickStoreCoordinator
import com.ukkera.pos.app.gateway.setup.SetupSelfRegistrationCoordinator
import com.ukkera.pos.app.gateway.setup.ipc.DesktopMasterEmployeeData
import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.app.setup.LocalSelfRegistrationStatus
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.database.LocalMasterInstallationOutcome
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.rpc.PREFERRED_MASTER_LAN_PORT_MAX
import com.ukkera.pos.rpc.PREFERRED_MASTER_LAN_PORT_MIN
import com.ukkera.pos.rpc.derivePreferredMasterLanPort
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalCompanyFoundingAction
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.LocalProvisionerPendingAction
import com.ukkera.pos.security.SelfOwnedAllocationCoordinatesV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray

class Wave20LiveTestingFixesTest {

    private class InMemoryIntentStorage : LocalSetupIntentStorage {
        private val data = LinkedHashMap<String, ByteArray>()
        override fun names(): List<String> = data.keys.toList()
        override fun read(name: String): ByteArray = checkNotNull(data[name]).copyOf()
        override fun writeExclusive(name: String, bytes: ByteArray, allowExactExisting: Boolean) {
            val existing = data[name]
            if (existing != null) {
                check(allowExactExisting && existing.contentEquals(bytes))
            } else {
                data[name] = bytes.copyOf()
            }
        }
        override fun verify() = Unit
    }

    private class InMemoryLaunchStorage : LocalMasterLaunchStorage {
        private var stored: ByteArray? = null
        override fun read(): ByteArray? = stored?.copyOf()
        override fun replaceAndForce(bytes: ByteArray) { stored = bytes.copyOf() }
    }

    // -------------------------------------------------------------------------
    // W19-LT-01: Remote self-registration clones passwordCopy before caller wipe
    //            and rejects all-\u0000 passwords.
    // -------------------------------------------------------------------------

    @Test
    fun w19Lt01RemoteSelfRegistrationRetainsClonedPasswordAfterCallerWipeAndRejectsAllZero(): Unit = runBlocking {
        val gate = LocalSetupMonitor()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val viewRef = AtomicReference(
            LocalSetupView(
                phase = LocalSetupPhase.INSTALLATION_RETAINED,
                locked = false,
                branchOperatingMode = LocalBranchOperatingMode.TEAM,
                ownerOnboardingCompleted = true,
            ),
        )
        val quickCustody = InMemoryLocalMasterHeadCustody().apply {
            saveHeadCustody(
                "head.team",
                "TestHeadSecret_Wave20_1234567890".toCharArray(),
                LocalMasterQuickBranchProfile(
                    branchName = "Wave20 Store",
                    operatingMode = LocalBranchOperatingMode.TEAM,
                    ownerOnboardingCompleted = true,
                ),
            )
        }
        val intentStorage = InMemoryIntentStorage()
        try {
            val quickStore = SetupQuickStoreCoordinator(
                gate = gate,
                scope = scope,
                headCustody = quickCustody,
                isRetiringLocked = { false },
                continueWork = { true },
                change = {},
                publishLocked = {},
                problemLocked = {},
                fail = {},
                nativeFailure = {},
                authorityFailure = {},
                start = { _, _, _ -> },
                host = object : SetupQuickStoreCoordinator.QuickStoreHost {
                    override suspend fun acquireProvisioner(originalOnly: Boolean) = null
                    override fun retainFoundingAction(action: LocalCompanyFoundingAction) {}
                    override fun retainBranchAction(action: LocalProvisionerPendingAction) {}
                    override fun retainPreparationCoordinates(coordinates: SelfOwnedAllocationCoordinatesV1) {}
                    override suspend fun prepareAndReadTarget(coordinates: SelfOwnedAllocationCoordinatesV1, branchName: String) = false
                    override suspend fun openOriginalInstallation(keepPendingOwner: Boolean) {}
                    override fun activeOperationalTargetLocked() = null
                    override suspend fun presentInstallationResult(outcome: LocalMasterInstallationOutcome) {}
                    override suspend fun attachReopenedCohostClient() = false
                    override fun approveEmployeeEnrollment(reviewId: DomainId, headSecret: CharArray, managerAuthGate: SetupManagerAuthGate?) {}
                    override fun approveEmployeePolicy(reviewId: DomainId, headSecret: CharArray, managerAuthGate: SetupManagerAuthGate?) {}
                    override fun approveDeviceAdmission(reviewId: DomainId, headSecret: CharArray, managerAuthGate: SetupManagerAuthGate?) {}
                    override fun canOrchestrateLanDeviceAcceptLocked() = false
                    override fun runOrchestratedLanDeviceAccept(reviewId: DomainId, secret: CharArray, managerAuthGate: SetupManagerAuthGate?) {}
                },
            )
            val selfReg = SetupSelfRegistrationCoordinator(
                gate = gate,
                scope = scope,
                employeeSetupIntents = LocalEmployeeSetupIntents(intentStorage),
                quickStore = quickStore,
                isRetiringLocked = { false },
                currentViewLocked = { viewRef.get() },
                elapsedOrNull = { 10_000L },
                activeLocalClientLocked = { null },
                activeTargetBranchNameLocked = { "Wave20 Store" },
                connectedLanClientLocked = { null },
                requireEmployeeTargetContextLocked = { error("unused") },
                publishLocked = {},
                problemLocked = {},
                start = { _, _, _ -> },
                employeeOpenPhases = setOf(LocalSetupPhase.INSTALLATION_RETAINED),
                operatingModeLocked = { LocalBranchOperatingMode.TEAM },
            )
            val handler = selfReg.buildMasterSelfRegistrationHandler()
            val remoteDeviceId = DomainId.random()

            // 1. All-\u0000 password must be rejected outright.
            val zeroedResp = handler.submitRegistration(
                sourceDeviceId = remoteDeviceId,
                requestId = DomainId.random(),
                displayName = "Zero Cashier",
                login = "zero.cashier",
                passwordCopy = CharArray(12) { '\u0000' },
                requestedRole = LocalEmployeeRolePreset.CASHIER.name,
                requestedActions = emptyList(),
                sourceDeviceName = "Android Register",
            )
            assertNull(zeroedResp, "All-\\u0000 password must be rejected on submitRegistration")
            assertTrue(selfReg.pendingViewsLocked().isEmpty(), "Rejected all-\\u0000 request must not be enqueued")

            // 2. Real registration: caller immediately wipes passwordCopy in `finally` (simulating
            //    LocalRpcMasterSelfRegistrationIngress.kt:578). Stored pending record MUST keep
            //    the exact original password intact (NOT wiped to \u0000).
            val expectedSecret = "Cashier#Secret99"
            val callerBuffer = expectedSecret.toCharArray()
            val reqId = DomainId.random()
            val submitResp = assertNotNull(
                handler.submitRegistration(
                    sourceDeviceId = remoteDeviceId,
                    requestId = reqId,
                    displayName = "Live Cashier",
                    login = "live.cashier",
                    passwordCopy = callerBuffer,
                    requestedRole = LocalEmployeeRolePreset.CASHIER.name,
                    requestedActions = emptyList(),
                    sourceDeviceName = "Android Register",
                ),
            )
            // Simulate LocalRpcMasterSelfRegistrationIngress finally wipe.
            callerBuffer.fill('\u0000')
            assertEquals(LocalSelfRegistrationStatus.PENDING.name, submitResp.status)
            assertEquals(1, selfReg.pendingViewsLocked().size)

            val storedPassword = assertNotNull(
                selfReg.copyPendingPasswordForTest(reqId),
                "Pending self-registration must retain its owned password clone",
            )
            try {
                assertEquals(
                    expectedSecret,
                    storedPassword.concatToString(),
                    "Stored pending record must hold exact original password after caller wipes passwordCopy",
                )
            } finally {
                storedPassword.fill('\u0000')
            }
        } finally {
            scope.cancel()
        }
    }

    // -------------------------------------------------------------------------
    // W19-LT-03: Deterministic preferred Master LAN port & fast discovery fallback
    // -------------------------------------------------------------------------

    @Test
    fun w19Lt03PreferredMasterPortDerivationIsDeterministicInRangeAndFallbackThresholdIsOne() {
        val orgId = DomainId.random()
        val companyId = DomainId.random()
        val branchA = BranchScope(orgId, companyId, DomainId.random())
        val branchB = BranchScope(orgId, companyId, DomainId.random())
        val branchC = BranchScope(orgId, companyId, DomainId.random())

        val portA1 = derivePreferredMasterLanPort(branchA)
        val portA2 = derivePreferredMasterLanPort(branchA)
        val portB = derivePreferredMasterLanPort(branchB)
        val portC = derivePreferredMasterLanPort(branchC)

        assertEquals(portA1, portA2, "Same BranchScope must derive the exact same preferred port across restarts")
        for (port in listOf(portA1, portB, portC)) {
            assertTrue(
                port in PREFERRED_MASTER_LAN_PORT_MIN..PREFERRED_MASTER_LAN_PORT_MAX,
                "Preferred port $port must stay in $PREFERRED_MASTER_LAN_PORT_MIN..$PREFERRED_MASTER_LAN_PORT_MAX",
            )
        }
        assertTrue(setOf(portA1, portB, portC).size >= 2, "Distinct branches must not collapse onto a single fixed port")
        assertNotEquals(0, portA1)

        // Automatic reconnect must fall back to LAN discovery after 1 failed fast direct probe (not 3).
        assertEquals(
            1,
            SetupCoordinatorConstants.DIRECT_RECOVERY_DISCOVERY_FALLBACK_THRESHOLD,
            "Auto-recovery must trigger discovery fallback after 1 failed direct probe",
        )
    }

    // -------------------------------------------------------------------------
    // W19-LT-06: closeFreshDevicePairing & closeDeviceAdmissions out-of-phase no-op
    // -------------------------------------------------------------------------

    @Test
    fun w19Lt06CloseFreshDevicePairingAndDeviceAdmissionsOutOfPhaseNeverSetOriginalActionRequired(): Unit = runBlocking {
        val services = object : LocalSetupNativeServices {
            override val compositionProfile = LocalMasterSdkProfileV1
            override suspend fun openProvisioner(originalOnly: Boolean) =
                LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            override suspend fun openTarget(preparation: Boolean) =
                SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            override suspend fun openMaster(context: SelfOwnedLocalSecurityContext) =
                LocalSetupMasterOpenResult.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            override suspend fun openOriginalReceipt(context: SelfOwnedLocalSecurityContext) =
                LocalMasterInstallationReceiptOpenResult.Unresolved
            override suspend fun connectClient(
                master: LocalSetupMaster,
                action: LocalOriginalClientJournalAction,
            ): LocalSetupClient? = null
            override fun ownsEmployeeConnection(connection: LocalSetupEmployeeConnection): Boolean = false
            override fun publishClient(owner: Any, client: LocalSetupClient) = Unit
            override fun withdrawClient(owner: Any) = Unit
        }
        val execution = object : LocalSetupExecution {
            override val dispatcher: CoroutineDispatcher = Dispatchers.Default
            override fun elapsedMillis(): Long = 1_000L
            override fun startWatching(onTick: () -> Unit) = Unit
            override fun stopWatching() = Unit
        }
        val coordinator = LocalSetupCoordinator(
            services = services,
            employeeSetupIntents = LocalEmployeeSetupIntents(InMemoryIntentStorage()),
            launchRecord = LocalMasterLaunchRecord(InMemoryLaunchStorage()),
            execution = execution,
            beforeRetirement = { _, _ -> },
            beforeClientHosting = {},
        )
        try {
            assertEquals(LocalSetupPhase.CHOOSE_ROUTE, coordinator.state.value.phase)
            assertNull(coordinator.state.value.problem)

            // Calling closeFreshDevicePairing() / closeDeviceAdmissions() when not in those phases
            // must be a clean no-op instead of setting ORIGINAL_ACTION_REQUIRED.
            coordinator.closeFreshDevicePairing()
            assertEquals(LocalSetupPhase.CHOOSE_ROUTE, coordinator.state.value.phase)
            assertNull(coordinator.state.value.problem, "closeFreshDevicePairing out-of-phase must not set ORIGINAL_ACTION_REQUIRED")

            coordinator.closeDeviceAdmissions()
            assertEquals(LocalSetupPhase.CHOOSE_ROUTE, coordinator.state.value.phase)
            assertNull(coordinator.state.value.problem, "closeDeviceAdmissions out-of-phase must not set ORIGINAL_ACTION_REQUIRED")
        } finally {
            coordinator.requestRetirement().await()
        }
    }

    // -------------------------------------------------------------------------
    // W19-LT-07: Desktop IPC round-trip for LocalOperationResult.Recorded.rejectionCode
    // -------------------------------------------------------------------------

    @Test
    fun w19Lt07DesktopIpcRoundTripsRecordedRejectionCodeAndPreservesLegacyArities() {
        val opId = OperationId.random()
        val withCode = LocalOperationResult.Recorded(
            operationId = opId,
            decision = LocalRecordedDecision.REJECTED,
            message = LocalText("Duplicate allocation", "تخصيص مكرر"),
            result = null,
            replayed = false,
            originalAction = null,
            rejectionCode = "DUPLICATE_SOURCE_ALLOCATION",
        )
        val encodedWithCode = DesktopMasterEmployeeData.encode(withCode)
        val arrWithCode = assertIs<JsonArray>(encodedWithCode)
        assertEquals(11, arrWithCode.size, "Recorded with rejectionCode must emit arity-11 node")

        val decodedWithCode = assertIs<LocalOperationResult.Recorded>(DesktopMasterEmployeeData.decode(encodedWithCode))
        assertEquals(withCode, decodedWithCode)
        assertEquals("DUPLICATE_SOURCE_ALLOCATION", decodedWithCode.rejectionCode)

        // Backward compatibility: when all optional fields (including rejectionCode) are null, arity stays 7.
        val plain = LocalOperationResult.Recorded(
            operationId = opId,
            decision = LocalRecordedDecision.APPLIED,
            message = LocalText("Applied", "تم التطبيق"),
            result = null,
            replayed = false,
            originalAction = null,
            rejectionCode = null,
        )
        val encodedPlain = assertIs<JsonArray>(DesktopMasterEmployeeData.encode(plain))
        assertEquals(7, encodedPlain.size, "Recorded without optional fields must preserve legacy arity-7 node")
        assertEquals(plain, DesktopMasterEmployeeData.decode(encodedPlain))
    }
}
