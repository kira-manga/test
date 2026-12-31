package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.app.setup.LocalSelfRegistrationStatus
import com.ukkera.pos.app.setup.LocalSetupExistingRoleState
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.database.LocalMasterInstallationOutcome
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.security.LocalCompanyFoundingAction
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.LocalProvisionerPendingAction
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedAllocationCoordinatesV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit tests for Wave 4 real-device hardening (#882 client-side typed self-registration polling
 * and #884 safe Master <-> Client role-switch & incomplete-setup reset).
 */
class Wave4HardeningTest {

    private class InMemorySetupIntentStorage : LocalSetupIntentStorage {
        private val files = LinkedHashMap<String, ByteArray>()
        override fun names(): List<String> = files.keys.toList()
        override fun read(name: String): ByteArray = files.getValue(name).copyOf()
        override fun writeExclusive(name: String, bytes: ByteArray, allowExactExisting: Boolean) {
            val existing = files[name]
            if (existing != null) {
                if (!allowExactExisting || !existing.contentEquals(bytes)) {
                    throw IllegalStateException("Existing setup intent file conflict: $name")
                }
                return
            }
            files[name] = bytes.copyOf()
        }
        override fun verify() = Unit
    }

    private class InMemoryMasterLaunchStorage : LocalMasterLaunchStorage {
        private var data: ByteArray? = null
        override fun read(): ByteArray? = data?.copyOf()
        override fun replaceAndForce(bytes: ByteArray) { data = bytes.copyOf() }
    }

    private class FakeRoleResetServices(
        var roleState: LocalSetupExistingRoleState,
        var allowResetResult: Boolean = true,
    ) : LocalSetupNativeServices {
        override val compositionProfile = LocalMasterSdkProfileV1
        var lastResetAllowActive: Boolean? = null
        var resetCalls: Int = 0

        override suspend fun openProvisioner(originalOnly: Boolean) =
            LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)

        override suspend fun openTarget(preparation: Boolean) =
            SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)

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

        override suspend fun inspectExistingLocalRoleState(): LocalSetupExistingRoleState = roleState

        override suspend fun resetLocalDeviceRole(allowActiveReset: Boolean): Boolean {
            resetCalls++
            lastResetAllowActive = allowActiveReset
            if (!allowResetResult) return false
            if (!allowActiveReset && (roleState == LocalSetupExistingRoleState.ACTIVE_MASTER ||
                    roleState == LocalSetupExistingRoleState.LINKED_CLIENT)) {
                return false
            }
            roleState = LocalSetupExistingRoleState.NONE
            return true
        }
    }

    private fun testExecution(): LocalSetupExecution = object : LocalSetupExecution {
        override val dispatcher: CoroutineDispatcher = Dispatchers.Default
        override fun elapsedMillis(): Long = System.nanoTime() / 1_000_000L
        override fun startWatching(tick: () -> Unit) = Unit
        override fun stopWatching() = Unit
    }

    private fun noOpQuickStore(gate: LocalSetupMonitor, scope: CoroutineScope): SetupQuickStoreCoordinator =
        SetupQuickStoreCoordinator(
            gate = gate,
            scope = scope,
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
                override fun retainFoundingAction(action: LocalCompanyFoundingAction) = Unit
                override fun retainBranchAction(action: LocalProvisionerPendingAction) = Unit
                override fun retainPreparationCoordinates(coordinates: SelfOwnedAllocationCoordinatesV1) = Unit
                override suspend fun prepareAndReadTarget(coordinates: SelfOwnedAllocationCoordinatesV1, branchName: String): Boolean = false
                override suspend fun openOriginalInstallation(keepPendingOwner: Boolean) = Unit
                override fun activeOperationalTargetLocked(): SetupQuickStoreCoordinator.OperationalTargetHandle? = null
                override suspend fun presentInstallationResult(outcome: LocalMasterInstallationOutcome) = Unit
                override suspend fun attachReopenedCohostClient(): Boolean = false
                override fun approveEmployeeEnrollment(reviewId: DomainId, headSecret: CharArray, managerAuthGate: SetupManagerAuthGate?) = Unit
                override fun approveEmployeePolicy(reviewId: DomainId, headSecret: CharArray, managerAuthGate: SetupManagerAuthGate?) = Unit
                override fun approveDeviceAdmission(reviewId: DomainId, headSecret: CharArray, managerAuthGate: SetupManagerAuthGate?) = Unit
                override fun canOrchestrateLanDeviceAcceptLocked(): Boolean = false
                override fun runOrchestratedLanDeviceAccept(reviewId: DomainId, secret: CharArray, managerAuthGate: SetupManagerAuthGate?) = Unit
            },
        )

    private suspend fun awaitIdle(coordinator: LocalSetupCoordinator) {
        withTimeout(5_000L) {
            while (coordinator.state.value.work != null) {
                delay(15L)
            }
        }
    }

    @Test
    fun transientDisconnectPollsNeverExpirePendingSelfRegistrationAndRecoverOnReconnect(): Unit = runBlocking {
        val gate = LocalSetupMonitor()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val pollScript = ArrayDeque<LocalRemoteSelfRegistrationPollOutcome>(
            listOf(
                LocalRemoteSelfRegistrationPollOutcome.TransientUnavailable,
                LocalRemoteSelfRegistrationPollOutcome.TransientUnavailable,
                LocalRemoteSelfRegistrationPollOutcome.TransientUnavailable,
                LocalRemoteSelfRegistrationPollOutcome.TransientUnavailable,
                LocalRemoteSelfRegistrationPollOutcome.TransientUnavailable,
                LocalRemoteSelfRegistrationPollOutcome.TransientUnavailable,
                LocalRemoteSelfRegistrationPollOutcome.TransientUnavailable,
                LocalRemoteSelfRegistrationPollOutcome.Status(LocalSelfRegistrationStatus.APPROVED),
            ),
        )
        var pollsExecuted = 0
        val fakeClient = object : LocalSetupLanClient {
            override suspend fun connect(endpoint: LocalSetupLanEndpoint) = Unit
            override suspend fun close() = Unit
            override suspend fun submitRemoteEmployeeRegistration(
                requestId: DomainId,
                displayName: String,
                login: String,
                password: CharArray,
                requestedRole: LocalEmployeeRolePreset,
                requestedActions: Set<SecurityAction>,
                sourceDeviceName: String,
            ): LocalSelfRegistrationStatus {
                password.fill('\u0000')
                return LocalSelfRegistrationStatus.PENDING
            }

            override suspend fun queryRemoteEmployeeRegistrationStatusOutcome(
                requestId: DomainId,
            ): LocalRemoteSelfRegistrationPollOutcome {
                pollsExecuted++
                return pollScript.removeFirstOrNull()
                    ?: LocalRemoteSelfRegistrationPollOutcome.Status(LocalSelfRegistrationStatus.APPROVED)
            }
        }
        val quickStore = noOpQuickStore(gate, scope)
        var sawTransientReconnectNotice = false
        lateinit var coordinator: SetupSelfRegistrationCoordinator
        coordinator = SetupSelfRegistrationCoordinator(
            gate = gate,
            scope = scope,
            employeeSetupIntents = LocalEmployeeSetupIntents(InMemorySetupIntentStorage()),
            quickStore = quickStore,
            isRetiringLocked = { false },
            currentViewLocked = { LocalSetupView() },
            elapsedOrNull = { System.nanoTime() / 1_000_000L },
            activeLocalClientLocked = { null },
            activeTargetBranchNameLocked = { null },
            connectedLanClientLocked = {
                SetupSelfRegistrationCoordinator.ConnectedLanClientHandle(fakeClient, scope) { true }
            },
            requireEmployeeTargetContextLocked = { error("unused") },
            publishLocked = {
                if (coordinator.clientErrorLocked()?.english?.contains("reconnecting", ignoreCase = true) == true) {
                    sawTransientReconnectNotice = true
                }
            },
            problemLocked = {},
            start = { _, _, _ -> },
            employeeOpenPhases = emptySet(),
            pollIntervalMillis = 10L,
        )
        try {
            coordinator.submitClientEmployeeRegistration(
                displayName = "Cashier Ali",
                login = "ali_cashier",
                password = "Password#12345".toCharArray(),
                requestedRole = LocalEmployeeRolePreset.CASHIER,
                requestedActions = emptySet(),
                sourceDeviceName = "Android Register",
            )
            withTimeout(5_000L) {
                while (withSetupLock(gate) { coordinator.clientStatusLocked() } != LocalSelfRegistrationStatus.APPROVED) {
                    delay(10L)
                }
            }
            assertTrue(pollsExecuted >= 8, "Expected all 7 transient polls + 1 approved poll, got $pollsExecuted")
            assertTrue(sawTransientReconnectNotice, "Expected EN/AR transient reconnecting notice while disconnected")
            assertEquals(LocalSelfRegistrationStatus.APPROVED, withSetupLock(gate) { coordinator.clientStatusLocked() })
            assertNull(withSetupLock(gate) { coordinator.clientErrorLocked() })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun fiveConsecutiveConfirmedNotFoundPollsExpirePendingSelfRegistration(): Unit = runBlocking {
        val gate = LocalSetupMonitor()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var pollsExecuted = 0
        val fakeClient = object : LocalSetupLanClient {
            override suspend fun connect(endpoint: LocalSetupLanEndpoint) = Unit
            override suspend fun close() = Unit
            override suspend fun submitRemoteEmployeeRegistration(
                requestId: DomainId,
                displayName: String,
                login: String,
                password: CharArray,
                requestedRole: LocalEmployeeRolePreset,
                requestedActions: Set<SecurityAction>,
                sourceDeviceName: String,
            ): LocalSelfRegistrationStatus {
                password.fill('\u0000')
                return LocalSelfRegistrationStatus.PENDING
            }

            override suspend fun queryRemoteEmployeeRegistrationStatusOutcome(
                requestId: DomainId,
            ): LocalRemoteSelfRegistrationPollOutcome {
                pollsExecuted++
                return LocalRemoteSelfRegistrationPollOutcome.NotFound
            }
        }
        val quickStore = noOpQuickStore(gate, scope)
        val coordinator = SetupSelfRegistrationCoordinator(
            gate = gate,
            scope = scope,
            employeeSetupIntents = LocalEmployeeSetupIntents(InMemorySetupIntentStorage()),
            quickStore = quickStore,
            isRetiringLocked = { false },
            currentViewLocked = { LocalSetupView() },
            elapsedOrNull = { System.nanoTime() / 1_000_000L },
            activeLocalClientLocked = { null },
            activeTargetBranchNameLocked = { null },
            connectedLanClientLocked = {
                SetupSelfRegistrationCoordinator.ConnectedLanClientHandle(fakeClient, scope) { true }
            },
            requireEmployeeTargetContextLocked = { error("unused") },
            publishLocked = {},
            problemLocked = {},
            start = { _, _, _ -> },
            employeeOpenPhases = emptySet(),
            pollIntervalMillis = 10L,
        )
        try {
            coordinator.submitClientEmployeeRegistration(
                displayName = "Cashier Mona",
                login = "mona_cashier",
                password = "Password#12345".toCharArray(),
                requestedRole = LocalEmployeeRolePreset.CASHIER,
                requestedActions = emptySet(),
                sourceDeviceName = "Android Register",
            )
            withTimeout(5_000L) {
                while (withSetupLock(gate) { coordinator.clientStatusLocked() } != LocalSelfRegistrationStatus.EXPIRED) {
                    delay(10L)
                }
            }
            assertEquals(5, pollsExecuted)
            assertNotNull(withSetupLock(gate) { coordinator.clientErrorLocked() })
            Unit
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun resetLocalDeviceRoleProtectsActiveMasterUnlessExplicitlyConfirmedAndClearsIncompleteSetup(): Unit = runBlocking {
        val services = FakeRoleResetServices(LocalSetupExistingRoleState.ACTIVE_MASTER)
        val coordinator = LocalSetupCoordinator(
            services = services,
            employeeSetupIntents = LocalEmployeeSetupIntents(InMemorySetupIntentStorage()),
            launchRecord = LocalMasterLaunchRecord(InMemoryMasterLaunchStorage()),
            execution = testExecution(),
            beforeRetirement = { _, _ -> },
            beforeClientHosting = {},
        )
        try {
            coordinator.refreshExistingLocalRoleState()
            withTimeout(3_000L) {
                while (coordinator.state.value.existingLocalRoleState != LocalSetupExistingRoleState.ACTIVE_MASTER) {
                    delay(15L)
                }
            }

            // Unguarded reset MUST refuse active Master data.
            coordinator.resetLocalDeviceRole(allowActiveReset = false, openClientAfter = false)
            awaitIdle(coordinator)
            assertEquals(false, services.lastResetAllowActive)
            assertEquals(LocalSetupExistingRoleState.ACTIVE_MASTER, services.roleState)
            assertEquals(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED, coordinator.state.value.problem)

            // Guarded confirmed reset succeeds and returns cleanly to CHOOSE_ROUTE.
            coordinator.resetLocalDeviceRole(allowActiveReset = true, openClientAfter = false)
            awaitIdle(coordinator)
            assertEquals(true, services.lastResetAllowActive)
            assertEquals(LocalSetupExistingRoleState.NONE, services.roleState)
            assertEquals(LocalSetupPhase.CHOOSE_ROUTE, coordinator.state.value.phase)
            assertNull(coordinator.state.value.problem)

            // Incomplete Master setup CAN be cleared with 1-tap allowActiveReset = false and open Client pairing.
            services.roleState = LocalSetupExistingRoleState.INCOMPLETE_MASTER
            coordinator.resetLocalDeviceRole(allowActiveReset = false, openClientAfter = true)
            awaitIdle(coordinator)
            assertEquals(false, services.lastResetAllowActive)
            assertEquals(LocalSetupExistingRoleState.NONE, services.roleState)
            assertEquals(LocalSetupPhase.FRESH_DEVICE_PAIRING, coordinator.state.value.phase)
        } finally {
            coordinator.requestRetirement().await()
        }
    }

    @Test
    fun refreshExistingLocalRoleStateDoesNotOverwriteProblemOrInjectBusy(): Unit = runBlocking {
        val services = FakeRoleResetServices(LocalSetupExistingRoleState.ACTIVE_MASTER)
        val coordinator = LocalSetupCoordinator(
            services = services,
            employeeSetupIntents = LocalEmployeeSetupIntents(InMemorySetupIntentStorage()),
            launchRecord = LocalMasterLaunchRecord(InMemoryMasterLaunchStorage()),
            execution = testExecution(),
            beforeRetirement = { _, _ -> },
            beforeClientHosting = {},
        )
        try {
            // Induce a real setup problem (guarded refusal on active Master).
            coordinator.resetLocalDeviceRole(allowActiveReset = false, openClientAfter = false)
            awaitIdle(coordinator)
            assertEquals(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED, coordinator.state.value.problem)

            // Read-only background role inspection MUST update existingLocalRoleState
            // WITHOUT clearing or replacing the existing problem or injecting BUSY (#888).
            coordinator.refreshExistingLocalRoleState()
            withTimeout(3_000L) {
                while (coordinator.state.value.existingLocalRoleState != LocalSetupExistingRoleState.ACTIVE_MASTER) {
                    delay(15L)
                }
            }
            assertEquals(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED, coordinator.state.value.problem)
            assertNull(coordinator.state.value.work)
        } finally {
            coordinator.requestRetirement().await()
        }
    }
}
