package com.ukkera.pos.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sun.jna.Platform
import com.ukkera.pos.app.gateway.setup.ipc.DesktopRemoteSetupController
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcConnection
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupUnixIpc
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.app.setup.LocalSetupConnectionPhase
import com.ukkera.pos.app.setup.LocalSetupConnectionScreen
import com.ukkera.pos.app.setup.LocalSetupScreen
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.AppDependencies
import com.ukkera.pos.app.DesktopAppHost
import com.ukkera.pos.app.PlatformCapabilities
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.UkkeraApp
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.gateway.peripherals.createDesktopPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.UnavailableLocalPeripheralHardware
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.LocalTrainingSdkProfileV1
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Master console from the UI process: setup and existing employee administration screens over
 * the service-owned coordinator and exact native employee session.
 * Nothing here holds Master authority; an unreachable or unverified service stays UNAVAILABLE.
 */
@Composable
internal fun DesktopMasterConsole(composition: DesktopClientComposition, language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit, window: java.awt.Window, slot: LocalTrainingCompositionSlot?,
    onRuntime: (UkkeraRuntime?) -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var controller by remember { mutableStateOf<DesktopRemoteSetupController?>(null) }
    var unavailable by remember { mutableStateOf(false) }
    var employee by remember { mutableStateOf(false) }
    LaunchedEffect(attempt, slot) {
        employee = false
        unavailable = false
        controller?.close()
        controller = null
        controller = withContext(Dispatchers.IO) {
            runCatching {
                val profile = slot?.let(::LocalTrainingSdkProfileV1) ?: LocalMasterSdkProfileV1
                DesktopRemoteSetupController.connectMaster(openMasterConsole(slot), composition.pairingDocuments, scope, profile)
            }.getOrNull()
        }
        unavailable = controller == null
    }
    DisposableEffect(Unit) { onDispose { controller?.close() } }
    val current = controller
    if (current == null) {
        Column {
            if (unavailable && Platform.isMac()) MacServiceAgentActions(language, actionScope = scope) { attempt++ }
            if (unavailable && Platform.isLinux()) LinuxServiceAgentActions(language, actionScope = scope) { attempt++ }
            LocalSetupConnectionScreen(if (unavailable) LocalSetupConnectionPhase.UNAVAILABLE else LocalSetupConnectionPhase.CONNECTING,
                language, onLanguageChange, onRetry = { attempt++ }, onBack = onBack)
        }
    } else {
        val connected by current.connected.collectAsState()
        if (!connected) {
            LocalSetupConnectionScreen(LocalSetupConnectionPhase.UNAVAILABLE, language, onLanguageChange,
                onRetry = { current.close(); controller = null; attempt++ }, onBack = onBack)
        } else {
            if (employee) {
                val mode = if (slot == null) LocalSetupCompositionMode.LIVE else LocalSetupCompositionMode.TRAINING
                val host = remember(current, mode) { DesktopAppHost(AppDependencies(
                    platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                    branchGateway = current.employeeGateway,
                    centralServicesEnabled = false,
                    compositionMode = mode,
                    peripherals = if (slot == null) createDesktopPeripheralHardwareGateway() else UnavailableLocalPeripheralHardware,
                )).also { it.runtime.changeLanguage(language) } }
                DisposableEffect(host, window) {
                    val binding = host.bind(window)
                    onRuntime(host.runtime)
                    onDispose { onRuntime(null); binding.close(); host.close() }
                }
                val hostPresentation by host.runtime.presentation.collectAsState()
                LaunchedEffect(language, host) { host.runtime.changeLanguage(language) }
                LaunchedEffect(hostPresentation.language) {
                    if (hostPresentation.language != language) onLanguageChange(hostPresentation.language)
                }
                UkkeraApp(host.runtime, onExitRequest = { employee = false }, onLocalSetupRequest = { employee = false },
                    onEmployeePolicyRequest = { target ->
                        current.openEmployeePolicies(target)
                        employee = false
                    })
            } else {
                Column {
                    if (current.employeeConsoleSupported) {
                        Button(
                            onClick = { employee = true },
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                        ) {
                            Text(if (language == AppLanguage.ARABIC) "إدارة الخادم الرئيسي بحساب الموظف" else "Master employee administration")
                        }
                    } else {
                        Text(if (language == AppLanguage.ARABIC)
                            "أعد تشغيل خدمة الخادم الرئيسي بعد تحديث التطبيق لإتاحة إدارة الموظف."
                            else "Restart the Master service after updating the app to enable employee administration.", Modifier.padding(16.dp))
                        if (Platform.isMac()) MacServiceAgentActions(
                            language = language,
                            actionScope = scope,
                            onBeforeChange = {
                                current.close(); controller = null; employee = false
                            },
                        ) { attempt++ }
                        if (Platform.isLinux()) LinuxServiceAgentActions(
                            language = language,
                            actionScope = scope,
                            onBeforeChange = {
                                current.close(); controller = null; employee = false
                            },
                        ) { attempt++ }
                    }
                    androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                        LocalSetupScreen(current, language, onLanguageChange, onBack = onBack)
                    }
                }
            }
        }
    }
}

/** macOS (test only): register or remove the per-user LaunchAgent that runs the service mode. */
@Composable
private fun MacServiceAgentActions(
    language: AppLanguage,
    actionScope: kotlinx.coroutines.CoroutineScope,
    onBeforeChange: () -> Unit = {},
    onChanged: () -> Unit,
) {
    val arabic = language == AppLanguage.ARABIC
    var message by remember { mutableStateOf<String?>(null) }
    var installed by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        installed = withContext(Dispatchers.IO) { DesktopMacServiceAgent.isInstalled() }
        busy = false
    }
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (installed != true) Button(enabled = !busy && installed != null, onClick = {
            if (busy) return@Button
            busy = true
            // Launch on parent actionScope so disposing this composable inside onBeforeChange()
            // never cancels the install/uninstall coroutine mid-flight.
            actionScope.launch {
                onBeforeChange()
                val outcome = withContext(Dispatchers.IO) {
                    val error = DesktopMacServiceAgent.install().exceptionOrNull()?.message
                    error to DesktopMacServiceAgent.isInstalled()
                }
                message = outcome.first
                installed = outcome.second
                busy = false
                onChanged()
            }
        }) { Text(if (arabic) "تثبيت خدمة الخادم الرئيسي" else "Install Master service") }
        else OutlinedButton(enabled = !busy, onClick = {
            if (busy) return@OutlinedButton
            busy = true
            actionScope.launch {
                onBeforeChange()
                val outcome = withContext(Dispatchers.IO) {
                    val error = DesktopMacServiceAgent.uninstall().exceptionOrNull()?.message
                    error to DesktopMacServiceAgent.isInstalled()
                }
                message = outcome.first
                installed = outcome.second
                busy = false
                onChanged()
            }
        }) { Text(if (arabic) "إزالة خدمة الخادم الرئيسي" else "Remove Master service") }
        message?.let { Text(it) }
    }
}

/** Linux: install or remove the per-user systemd/background Master service. */
@Composable
private fun LinuxServiceAgentActions(
    language: AppLanguage,
    actionScope: kotlinx.coroutines.CoroutineScope,
    onBeforeChange: () -> Unit = {},
    onChanged: () -> Unit,
) {
    val arabic = language == AppLanguage.ARABIC
    var message by remember { mutableStateOf<String?>(null) }
    var installed by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        installed = withContext(Dispatchers.IO) { DesktopLinuxServiceAgent.isInstalled() }
        busy = false
    }
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (installed != true) Button(enabled = !busy && installed != null, onClick = {
            if (busy) return@Button
            busy = true
            actionScope.launch {
                onBeforeChange()
                val outcome = withContext(Dispatchers.IO) {
                    val error = DesktopLinuxServiceAgent.install().exceptionOrNull()?.message
                    error to DesktopLinuxServiceAgent.isInstalled()
                }
                message = outcome.first
                installed = outcome.second
                busy = false
                onChanged()
            }
        }) { Text(if (arabic) "تشغيل خدمة الخادم الرئيسي" else "Install & start Master service") }
        else OutlinedButton(enabled = !busy, onClick = {
            if (busy) return@OutlinedButton
            busy = true
            actionScope.launch {
                onBeforeChange()
                val outcome = withContext(Dispatchers.IO) {
                    val error = DesktopLinuxServiceAgent.uninstall().exceptionOrNull()?.message
                    error to DesktopLinuxServiceAgent.isInstalled()
                }
                message = outcome.first
                installed = outcome.second
                busy = false
                onChanged()
            }
        }) { Text(if (arabic) "إيقاف وإزالة خدمة الخادم الرئيسي" else "Stop & remove Master service") }
        message?.let { Text(it) }
    }
}

private fun openMasterConsole(slot: LocalTrainingCompositionSlot?): DesktopSetupIpcConnection = when {
    Platform.isWindows() -> DesktopSetupWindowsPipe.connect(DesktopWindowsPackageIdentity.TEST.target().packageFamilyName, slot)
    Platform.isMac() -> DesktopSetupUnixIpc.connect(DesktopMasterServiceHost.macConsoleDirectory(slot))
    Platform.isLinux() -> DesktopSetupUnixIpc.connect(DesktopMasterServiceHost.linuxConsoleDirectory(slot))
    else -> error("No desktop Master service on this platform")
}
