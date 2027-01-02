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
            } else if (view.phase !in setOf(LocalSetupPhase.FIRST_ACCOUNT_REVIEW, LocalSetupPhase.NEW_COMPANY_DETAILS, LocalSetupPhase.CHOOSE_ROUTE)) {
                stop()
            }
            StoreStep.REOPEN -> if (view.localClientConnected) {
                next = if (view.branchOperatingMode == LocalBranchOperatingMode.SOLO) null else StoreStep.NETWORK
                controller.reopenOperationalMasterForLanHost()
            } else if (view.phase != LocalSetupPhase.INSTALLATION_RETAINED || !view.firstClientEnrollmentAvailable) {
                stop()
            }
            StoreStep.NETWORK -> if (view.branchOperatingMode == LocalBranchOperatingMode.SOLO || !view.localClientConnected || !view.lan.hostAvailable) {
                stop()
            } else if (permission) {
                next = StoreStep.HOST
                controller.refreshLanNetworks()
            }
            StoreStep.HOST -> if (view.branchOperatingMode == LocalBranchOperatingMode.SOLO || !view.localClientConnected || !view.lan.hostAvailable) {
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

private val virtualInterfaceTokens = listOf(
    "vethernet", "docker", "br-", "virbr", "vmnet", "vbox", "tailscale", "utun", "wg", "wsl",
    "loopback", "hyper-v", "default switch", "cni", "flannel", "tun", "tap", "awdl", "llw",
)

private fun LocalSetupLanNetwork.lanPriority(): Int {
    val iface = interfaceName.lowercase()
    val virtualPenalty = if (isVirtual || virtualInterfaceTokens.any { it in iface }) 100 else 0
    val subnetRank = when {
        localAddress.startsWith("192.168.") -> 0
        localAddress.startsWith("10.") -> 10
        else -> 20
    }
    return virtualPenalty + subnetRank
}

internal fun LocalSetupLanView.privateNetwork(): LocalSetupLanNetwork? =
    networks.filter { it.localAddress.isPrivateStoreAddress() }.minByOrNull { it.lanPriority() }

/**
 * Returns the private LAN interface whose CIDR subnet contains [hostAddress], or `null` if no
 * observed interface directly shares that subnet. Used before calling `connectLanClient` so
 * `LocalSetupLanSettings.validateEndpoint` always matches the selected interface's `allowedSubnets`.
 */
internal fun LocalSetupLanView.privateNetworkForHost(hostAddress: String): LocalSetupLanNetwork? =
    networks
        .filter { it.localAddress.isPrivateStoreAddress() && ipv4InCidr(hostAddress, it.subnet) }
        .minByOrNull { it.lanPriority() }

internal fun ipv4InCidr(ipv4: String, cidr: String): Boolean {
    val slash = cidr.indexOf('/')
    if (slash <= 0 || slash >= cidr.lastIndex) return false
    val prefix = cidr.substring(slash + 1).toIntOrNull() ?: return false
    if (prefix !in 0..32) return false
    val hostInt = parseIpv4ToInt(ipv4) ?: return false
    val netInt = parseIpv4ToInt(cidr.substring(0, slash)) ?: return false
    val mask = if (prefix == 0) 0 else (-1 shl (32 - prefix))
    return (hostInt and mask) == (netInt and mask)
}

private fun parseIpv4ToInt(ipv4: String): Int? {
    val parts = ipv4.trim().split('.')
    if (parts.size != 4) return null
    var acc = 0
    for (part in parts) {
        val octet = part.toIntOrNull() ?: return null
        if (octet !in 0..255) return null
        acc = (acc shl 8) or octet
    }
    return acc
}

internal fun LocalSetupLanNetwork.hostInput(): LocalSetupLanInput =
    LocalSetupLanInput(listOf(subnet), interfaceName, localAddress, 0, advertiseHost = true)

/** Only for a newly verified target. Discovery must still match the retained Master. */
internal fun LocalSetupLanNetwork.newClientInput(): LocalSetupLanInput =
    LocalSetupLanInput(listOf(subnet), interfaceName, localAddress, 0,
        credentialAction = LocalPairedDeviceCredentialJournalAction.ENROLL,
        workflow = LocalSetupLanWorkflow.LAN_BUSINESS,
        actorIntentAction = LocalPairedDeviceCredentialJournalAction.ENROLL)
