package com.ukkera.pos.app.setup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable

/** Installation progress belongs to the controller. A navigation key never authorizes replay. */
@Serializable
internal enum class SetupDestination : NavKey {
    Locked, QuickStoreSetup, Company, Branch, FirstAccount, Connection, StoreReady,
    SetupRecovery, EmployeeEnrollment, EmployeePolicy, Readmission, Admission,
    PairingDiscovery, PairingInvite, PairingConfirmation, PairingApproval, PairingRecovery,
}

@Composable
internal fun SetupNavigation(
    destination: SetupDestination,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    val current by rememberUpdatedState(destination)
    val render by rememberUpdatedState(content)
    val backStack = remember(destination) { listOf(destination) }
    val provider = remember {
        entryProvider<SetupDestination> {
            entry<SetupDestination> { key -> if (key == current) render() }
        }
    }
    // Never compose outgoing credentials, or replay completed protected setup commands on Back.
    // The stack holds only the controller's current step, so NavDisplay itself never pops here:
    // each screen's own Back control (and PosBackHandler beside it) decides where Back leads.
    NavDisplay(
        backStack = backStack,
        onBack = onBack,
        entryProvider = provider,
    )
}
