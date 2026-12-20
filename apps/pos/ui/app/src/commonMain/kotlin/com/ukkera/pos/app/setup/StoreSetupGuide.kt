package com.ukkera.pos.app.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ukkera.pos.security.LocalPairedDeviceCredentialJournalAction

internal enum class StoreStep { TARGET, ACCOUNT, ENROLL, REOPEN, NETWORK, HOST }

/** Only the foreground submission arms a sequence. Never infer permission to enroll from retained data. */
internal class StoreSetupGuide {
    var next by mutableStateOf<StoreStep?>(null)
    var offline by mutableStateOf(false)
        private set

    fun stop() { next = null }

    fun advance(controller: LocalSetupController, view: LocalSetupView, permission: Boolean) {
        val step = next ?: return
        if (view.locked || view.work != null) return
        if (view.nativeProblem != null || view.problem != null && !(
                step == StoreStep.ACCOUNT && view.problem == LocalSetupProblem.FULL_INSTALLATION_HELD ||
                step == StoreStep.ENROLL && view.problem == LocalSetupProblem.RUNTIME_PUBLICATION_HELD
            )) return stop()
        when (step) {
            StoreStep.TARGET -> if (view.phase == LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED) {
                next = StoreStep.ACCOUNT
                controller.prepareOriginalNativeTarget()
            } else if (view.phase != LocalSetupPhase.BRANCH_REVIEW) {
                stop()
            }
            StoreStep.ACCOUNT -> if (view.phase == LocalSetupPhase.ORIGINAL_TARGET_RETAINED) {
                stop()
                controller.openOriginalFirstAccount()
            } else if (view.phase != LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED) {
                stop()
            }
            StoreStep.ENROLL -> if (view.phase == LocalSetupPhase.INSTALLATION_RETAINED) {
                if (!view.firstClientEnrollmentAvailable || view.localClientConnected) return stop()
                next = StoreStep.REOPEN
                controller.enrollOriginalLocalClient()
            } else if (view.phase != LocalSetupPhase.FIRST_ACCOUNT_REVIEW) {
                stop()
            }
            StoreStep.REOPEN -> if (view.localClientConnected) {
                next = StoreStep.NETWORK
                controller.reopenOperationalMasterForLanHost()
            } else if (view.phase != LocalSetupPhase.INSTALLATION_RETAINED || !view.firstClientEnrollmentAvailable) {
                stop()
            }
            StoreStep.NETWORK -> if (!view.localClientConnected || !view.lan.hostAvailable) {
                stop()
            } else if (permission) {
                next = StoreStep.HOST
                controller.refreshLanNetworks()
            }
            StoreStep.HOST -> if (!view.localClientConnected || !view.lan.hostAvailable) {
                stop()
            } else if (permission) {
                stop()
                val network = view.lan.privateNetwork()
                offline = network == null
                if (network != null) controller.startLanHost(network.hostInput())
            }
        }
    }
}

internal fun String.isPrivateStoreAddress(): Boolean = LocalLanPairingInviteV1.isAllowedLanInviteHost(this) &&
    !startsWith("127.") && !startsWith("169.254.")

internal fun LocalSetupLanView.privateNetwork(): LocalSetupLanNetwork? =
    networks.firstOrNull { it.localAddress.isPrivateStoreAddress() }

internal fun LocalSetupLanNetwork.hostInput(): LocalSetupLanInput =
    LocalSetupLanInput(listOf(subnet), interfaceName, localAddress, 0, advertiseHost = true)

/** Only for a newly verified target. Discovery must still match the retained Master. */
internal fun LocalSetupLanNetwork.newClientInput(): LocalSetupLanInput =
    LocalSetupLanInput(listOf(subnet), interfaceName, localAddress, 0,
        credentialAction = LocalPairedDeviceCredentialJournalAction.ENROLL,
        workflow = LocalSetupLanWorkflow.LAN_BUSINESS,
        actorIntentAction = LocalPairedDeviceCredentialJournalAction.ENROLL)
