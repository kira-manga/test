package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Wave1ParityCoordinatorTest {

    private class FakeExecution : LocalSetupExecution {
        override val dispatcher: CoroutineDispatcher = Dispatchers.Default
        private var elapsed = 1_000L
        override fun elapsedMillis(): Long = elapsed
        override fun startWatching(tick: () -> Unit) = Unit
        override fun stopWatching() = Unit
    }

    private class FakeServices(
        private val purgeAllowed: Boolean,
    ) : LocalSetupNativeServices {
        var purgeCalls: Int = 0
        override val compositionProfile = LocalMasterSdkProfileV1
        override suspend fun openProvisioner(originalOnly: Boolean): LocalProvisionerOpenResult =
            LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        override suspend fun openTarget(preparation: Boolean): SelfOwnedNativeOpenResult =
            SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        override suspend fun openMaster(context: SelfOwnedLocalSecurityContext): LocalSetupMasterOpenResult =
            LocalSetupMasterOpenResult.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        override suspend fun openOriginalReceipt(context: SelfOwnedLocalSecurityContext): LocalMasterInstallationReceiptOpenResult =
            error("unused")
        override suspend fun connectClient(master: LocalSetupMaster, action: LocalOriginalClientJournalAction): LocalSetupClient? = null
        override fun ownsEmployeeConnection(connection: LocalSetupEmployeeConnection): Boolean = false
        override fun publishClient(owner: Any, client: LocalSetupClient) = Unit
        override fun withdrawClient(owner: Any) = Unit
        override suspend fun purgeUnlinkedFreshDeviceTarget(): Boolean {
            purgeCalls++
            return purgeAllowed
        }
    }

    private suspend fun awaitIdle(coordinator: LocalSetupCoordinator) {
        withTimeout(5_000L) {
            while (coordinator.state.value.work != null) {
                delay(15L)
            }
        }
    }

    @Test
    fun resetUnlinkedFreshDeviceTargetPurgesStaleIntentsAndLandsOnZeroQrDiscoveryTargetInput() = runBlocking {
        val dir = Files.createTempDirectory("ukkera-wave1-reset-unlinked")
        try {
            val storages = DesktopSetupStorages(dir)
            val freshIntents = LocalFreshDevicePairingIntents(storages.freshTarget, storages.freshMaster)
            val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
            // Seed a stale unlinked pre-approval target intent on disk (simulating aborted pairing).
            freshIntents.beginTarget(
                intentId = DomainId.random(),
                scope = scope,
                capabilities = emptySet(),
                appId = LocalMasterSdkProfileV1.appId(scope).value,
                deviceName = "Stale Counter",
            )
            assertNotNull(freshIntents.target())

            val services = FakeServices(purgeAllowed = true)
            val coordinator = LocalSetupCoordinator(
                services = services,
                employeeSetupIntents = LocalEmployeeSetupIntents(storages.employee),
                launchRecord = LocalMasterLaunchRecord(storages.launch),
                execution = FakeExecution(),
                beforeRetirement = { _, _ -> },
                beforeClientHosting = {},
                deviceAdmissionIntents = LocalDeviceAdmissionIntents(storages.deviceAdmission),
                freshDevicePairingIntents = freshIntents,
            )
            try {
                // Choosing Register Device with stale intent enters ORIGINAL_UNAVAILABLE ("Continue earlier pairing").
                coordinator.chooseFreshDeviceTarget()
                awaitIdle(coordinator)
                assertEquals(LocalSetupPhase.FRESH_DEVICE_PAIRING, coordinator.state.value.phase)
                assertEquals(
                    LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE,
                    coordinator.state.value.freshDevicePairing?.stage,
                )

                // Clicking "Start new pairing session" invokes resetUnlinkedFreshDeviceTarget():
                // purges native target + unlinked intent files and drops straight into TARGET_INPUT (zero-QR discovery).
                coordinator.resetUnlinkedFreshDeviceTarget()
                awaitIdle(coordinator)
                assertEquals(1, services.purgeCalls)
                assertNull(freshIntents.target())
                assertEquals(LocalSetupPhase.FRESH_DEVICE_PAIRING, coordinator.state.value.phase)
                assertEquals(
                    LocalSetupFreshDevicePairingStage.TARGET_INPUT,
                    coordinator.state.value.freshDevicePairing?.stage,
                )
            } finally {
                coordinator.requestRetirement().await()
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun resetUnlinkedFreshDeviceTargetPreservesIntentsWhenNativePurgeRefusesLinkedDevice() = runBlocking {
        val dir = Files.createTempDirectory("ukkera-wave1-reset-refused")
        try {
            val storages = DesktopSetupStorages(dir)
            val freshIntents = LocalFreshDevicePairingIntents(storages.freshTarget, storages.freshMaster)
            val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
            freshIntents.beginTarget(
                intentId = DomainId.random(),
                scope = scope,
                capabilities = emptySet(),
                appId = LocalMasterSdkProfileV1.appId(scope).value,
                deviceName = "Linked Counter",
            )
            val services = FakeServices(purgeAllowed = false)
            val coordinator = LocalSetupCoordinator(
                services = services,
                employeeSetupIntents = LocalEmployeeSetupIntents(storages.employee),
                launchRecord = LocalMasterLaunchRecord(storages.launch),
                execution = FakeExecution(),
                beforeRetirement = { _, _ -> },
                beforeClientHosting = {},
                deviceAdmissionIntents = LocalDeviceAdmissionIntents(storages.deviceAdmission),
                freshDevicePairingIntents = freshIntents,
            )
            try {
                coordinator.chooseFreshDeviceTarget()
                awaitIdle(coordinator)
                coordinator.resetUnlinkedFreshDeviceTarget()
                awaitIdle(coordinator)
                assertEquals(1, services.purgeCalls)
                // Because native refused purge (e.g. linked device), target intent MUST remain intact.
                assertNotNull(freshIntents.target())
                assertEquals(LocalSetupPhase.CHOOSE_ROUTE, coordinator.state.value.phase)
            } finally {
                coordinator.requestRetirement().await()
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
