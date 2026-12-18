package com.ukkera.pos.app.gateway.setup.independent.freshdevicepairingworkflow

import com.ukkera.pos.app.gateway.setup.LanPairingClientResult
import com.ukkera.pos.app.gateway.setup.LanPairingVerb
import com.ukkera.pos.app.gateway.setup.executeLanPairingClientRequest
import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingRole
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentKind
import com.ukkera.pos.app.setup.LocalSetupPhase
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class LocalLanPairingAdmissionRoundTripTest {
    private suspend fun reachAdmissionHandoffWithLiveCourier(
        target: FreshDevicePairingWorkflowHarness,
        master: FreshDevicePairingWorkflowHarness,
    ): LocalLanPairingInviteV1 {
        target.readyTarget()
        val identityBytes = target.export(LocalSetupPairingDocumentKind.SDK_IDENTITY)
        master.openMaster()
        master.coordinator.startLanPairingCourier("127.0.0.1")
        val invite = assertNotNull(master.view().lanCourier.invite, "LAN pairing courier must publish invite")
        master.importIdentity(identityBytes)
        master.prepareChallenge()
        val challengeBytes = master.export(LocalSetupPairingDocumentKind.CHALLENGE)
        target.importChallenge(challengeBytes)
        target.respond()
        val possessionBytes = target.export(LocalSetupPairingDocumentKind.POSSESSION)
        master.importPossession(possessionBytes)
        master.prove()
        master.coordinator.handoffFreshDeviceAdmission(master.view().reviewId)
        master.idle()
        assertEquals(LocalSetupPhase.DEVICE_ADMISSION, master.coordinator.state.value.phase)
        assertNotNull(master.coordinator.state.value.deviceAdmission)
        return invite
    }

    @Test
    fun lanPairingCourierSurvivesDeviceAdmissionHandoffRoundTripAndStopsOnClose(): Unit = runBlocking {
        val world = FreshDevicePairingWorkflowWorld()
        val target = FreshDevicePairingWorkflowHarness(world, LocalSetupFreshDevicePairingRole.FRESH_TARGET)
        val master = FreshDevicePairingWorkflowHarness(world, LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
        try {
            val invite = reachAdmissionHandoffWithLiveCourier(target, master)
            // Returning from the handed-off admission review must preserve the active LAN courier
            // so the Master can return to pairing and publish the approved root over LAN.
            master.coordinator.closeDeviceAdmissions()
            master.idle()
            assertEquals(LocalSetupPhase.INSTALLATION_RETAINED, master.coordinator.state.value.phase)

            master.coordinator.openFreshDevicePairing()
            master.idle()
            assertEquals(LocalSetupPhase.FRESH_DEVICE_PAIRING, master.coordinator.state.value.phase)
            assertEquals(invite, master.view().lanCourier.invite)
            assertEquals(
                LanPairingClientResult.Pending,
                executeLanPairingClientRequest(invite, LanPairingVerb.GET_APPROVED),
            )

            // Explicitly closing fresh device pairing must still stop the LAN courier.
            master.coordinator.closeFreshDevicePairing()
            master.idle()
            assertIs<LanPairingClientResult.Failed>(
                executeLanPairingClientRequest(invite, LanPairingVerb.GET_APPROVED),
            )
        } finally {
            master.cleanup()
            target.cleanup()
        }
    }

    @Test
    fun lockPresentationDuringDeviceAdmissionStillStopsLanPairingCourier(): Unit = runBlocking {
        val world = FreshDevicePairingWorkflowWorld()
        val target = FreshDevicePairingWorkflowHarness(world, LocalSetupFreshDevicePairingRole.FRESH_TARGET)
        val master = FreshDevicePairingWorkflowHarness(world, LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
        try {
            val invite = reachAdmissionHandoffWithLiveCourier(target, master)
            master.coordinator.lockPresentation()
            assertIs<LanPairingClientResult.Failed>(
                executeLanPairingClientRequest(invite, LanPairingVerb.GET_APPROVED),
            )
        } finally {
            master.cleanup()
            target.cleanup()
        }
    }
}
