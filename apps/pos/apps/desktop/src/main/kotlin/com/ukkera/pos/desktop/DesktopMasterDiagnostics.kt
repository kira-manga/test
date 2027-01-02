package com.ukkera.pos.desktop

import com.sun.jna.Platform
import com.ukkera.pos.app.setup.LocalMasterStartupDiagnostics
import com.ukkera.pos.app.setup.MasterDiagnosticCategory
import com.ukkera.pos.app.setup.MasterDiagnosticCheck
import com.ukkera.pos.app.setup.MasterDiagnosticFixKind
import com.ukkera.pos.app.setup.MasterDiagnosticSeverity
import com.ukkera.pos.app.ui.AppLanguage
import java.io.File
import java.util.Base64

/**
 * Real OS-level Master background service self-diagnostics and 1-click guided repair
 * for Windows, macOS, and Linux.
 *
 * Security invariant: never bypasses OS identity, key custody, or service privilege boundaries;
 * Windows service start invokes standard UAC elevation via `Start-Process -Verb RunAs`.
 */
internal object DesktopMasterDiagnostics {

    internal enum class WindowsServiceState {
        RUNNING,
        STOPPED,
        NOT_INSTALLED,
        UNKNOWN,
    }

    internal fun parseWindowsScQuery(exitCode: Int, output: String): WindowsServiceState {
        if (exitCode == 1060 || output.contains("1060") || output.contains("does not exist", ignoreCase = true)) {
            return WindowsServiceState.NOT_INSTALLED
        }
        val upper = output.uppercase()
        return when {
            upper.contains("RUNNING") -> WindowsServiceState.RUNNING
            upper.contains("STOPPED") || upper.contains("STOP_PENDING") || upper.contains("PAUSED") -> WindowsServiceState.STOPPED
            else -> WindowsServiceState.UNKNOWN
        }
    }

    internal fun hasPublicWindowsNetworkProfile(output: String): Boolean =
        output.lineSequence().any { it.trim().equals("Public", ignoreCase = true) }

    internal fun buildWindowsDiagnostics(
        serviceName: String,
        serviceState: WindowsServiceState,
        publicNetworkDetected: Boolean,
        isTestIdentity: Boolean = serviceName == DesktopWindowsServiceIdentity.TEST.serviceName,
    ): LocalMasterStartupDiagnostics {
        val checks = mutableListOf<MasterDiagnosticCheck>()
        val fixKind: MasterDiagnosticFixKind
        when (serviceState) {
            WindowsServiceState.RUNNING -> {
                checks += MasterDiagnosticCheck(MasterDiagnosticCategory.SERVICE_RUNNING, MasterDiagnosticSeverity.OK)
                checks += MasterDiagnosticCheck(MasterDiagnosticCategory.SOCKET_UNREACHABLE, MasterDiagnosticSeverity.WARNING)
                // Service is listed as running but its console pipe is unreachable: offer 1-click restart.
                fixKind = MasterDiagnosticFixKind.START_SERVICE
            }
            WindowsServiceState.STOPPED -> {
                checks += MasterDiagnosticCheck(MasterDiagnosticCategory.SERVICE_STOPPED, MasterDiagnosticSeverity.BLOCKING)
                fixKind = MasterDiagnosticFixKind.START_SERVICE
            }
            WindowsServiceState.UNKNOWN -> {
                checks += MasterDiagnosticCheck(MasterDiagnosticCategory.SERVICE_STOPPED, MasterDiagnosticSeverity.BLOCKING)
                fixKind = if (serviceName.isNotBlank()) MasterDiagnosticFixKind.START_SERVICE else MasterDiagnosticFixKind.NONE
            }
            WindowsServiceState.NOT_INSTALLED -> {
                checks += MasterDiagnosticCheck(MasterDiagnosticCategory.SERVICE_NOT_INSTALLED, MasterDiagnosticSeverity.BLOCKING)
                fixKind = MasterDiagnosticFixKind.NONE
            }
        }
        if (publicNetworkDetected) {
            checks += MasterDiagnosticCheck(MasterDiagnosticCategory.FIREWALL_PUBLIC_NETWORK, MasterDiagnosticSeverity.WARNING)
        } else {
            checks += MasterDiagnosticCheck(MasterDiagnosticCategory.FIREWALL_OK, MasterDiagnosticSeverity.OK)
        }
        val cmd = when {
            serviceState == WindowsServiceState.NOT_INSTALLED && isTestIdentity -> "Install-UkkeraPOS-Test.cmd"
            serviceState == WindowsServiceState.NOT_INSTALLED -> null
            serviceName.isBlank() -> null
            else -> "Start-Service -Name $serviceName; Get-NetConnectionProfile | Where-Object NetworkCategory -eq 'Public' | Set-NetConnectionProfile -NetworkCategory Private"
        }
        return LocalMasterStartupDiagnostics(
            platformName = "Windows",
            checks = checks,
            primaryFix = fixKind,
            repairCommand = cmd,
        )
    }

    internal fun buildMacDiagnostics(
        appPathRestricted: Boolean,
        serviceInstalled: Boolean,
    ): LocalMasterStartupDiagnostics {
        val checks = mutableListOf<MasterDiagnosticCheck>()
        val fixKind: MasterDiagnosticFixKind
        if (appPathRestricted) {
            checks += MasterDiagnosticCheck(MasterDiagnosticCategory.APP_LOCATION_RESTRICTED, MasterDiagnosticSeverity.BLOCKING)
            fixKind = MasterDiagnosticFixKind.NONE
        } else if (serviceInstalled) {
            checks += MasterDiagnosticCheck(MasterDiagnosticCategory.SERVICE_RUNNING, MasterDiagnosticSeverity.OK)
            checks += MasterDiagnosticCheck(MasterDiagnosticCategory.SOCKET_UNREACHABLE, MasterDiagnosticSeverity.WARNING)
            fixKind = MasterDiagnosticFixKind.START_SERVICE
        } else {
            checks += MasterDiagnosticCheck(MasterDiagnosticCategory.SERVICE_NOT_INSTALLED, MasterDiagnosticSeverity.BLOCKING)
            fixKind = MasterDiagnosticFixKind.INSTALL_AND_START_SERVICE
        }
        return LocalMasterStartupDiagnostics(
            platformName = "macOS",
            checks = checks,
            primaryFix = fixKind,
            repairCommand = if (appPathRestricted) null else "launchctl print gui/$(id -u)/${DesktopMacServiceAgent.LABEL}",
        )
    }

    internal fun buildLinuxDiagnostics(
        serviceRunning: Boolean,
    ): LocalMasterStartupDiagnostics {
        val checks = mutableListOf<MasterDiagnosticCheck>()
        val fixKind: MasterDiagnosticFixKind
        if (serviceRunning) {
            checks += MasterDiagnosticCheck(MasterDiagnosticCategory.SERVICE_RUNNING, MasterDiagnosticSeverity.OK)
            checks += MasterDiagnosticCheck(MasterDiagnosticCategory.SOCKET_UNREACHABLE, MasterDiagnosticSeverity.WARNING)
            fixKind = MasterDiagnosticFixKind.START_SERVICE
        } else {
            checks += MasterDiagnosticCheck(MasterDiagnosticCategory.SERVICE_STOPPED, MasterDiagnosticSeverity.BLOCKING)
            fixKind = MasterDiagnosticFixKind.INSTALL_AND_START_SERVICE
        }
        return LocalMasterStartupDiagnostics(
            platformName = "Linux",
            checks = checks,
            primaryFix = fixKind,
            repairCommand = "systemctl --user status ${DesktopLinuxServiceAgent.UNIT_NAME}",
        )
    }

    fun probe(): LocalMasterStartupDiagnostics = when {
        Platform.isWindows() -> probeWindows()
        Platform.isMac() -> probeMac()
        Platform.isLinux() -> probeLinux()
        else -> LocalMasterStartupDiagnostics(
            platformName = if (defaultDesktopLanguage() == AppLanguage.ARABIC) "سطح المكتب" else "Desktop",
            checks = listOf(MasterDiagnosticCheck(MasterDiagnosticCategory.SOCKET_UNREACHABLE, MasterDiagnosticSeverity.BLOCKING)),
        )
    }

    fun runAutoFix(): Result<Unit> = runCatching {
        when {
            Platform.isWindows() -> fixWindows().getOrThrow()
            Platform.isMac() -> DesktopMacServiceAgent.install().getOrThrow()
            Platform.isLinux() -> {
                if (DesktopLinuxServiceAgent.isInstalled()) {
                    DesktopLinuxServiceAgent.restart().getOrThrow()
                } else {
                    DesktopLinuxServiceAgent.install().getOrThrow()
                }
            }
            else -> error("Unsupported platform")
        }
    }

    private fun windowsSystemExecutable(relativePath: String): String {
        val root = System.getenv("SystemRoot")?.takeIf { it.isNotBlank() } ?: "C:\\Windows"
        val candidate = File(root, relativePath)
        return if (candidate.isFile) candidate.absolutePath else relativePath.substringAfterLast('\\')
    }

    internal fun encodePowerShellUtf16LeBase64(script: String): String =
        Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE))

    private fun probeWindows(): LocalMasterStartupDiagnostics {
        val identity = runCatching { DesktopWindowsServiceIdentity.current() }.getOrNull()
            ?: return buildWindowsDiagnostics(
                serviceName = "",
                serviceState = WindowsServiceState.UNKNOWN,
                publicNetworkDetected = false,
                isTestIdentity = false,
            )
        val serviceName = identity.serviceName
        val scExe = windowsSystemExecutable("System32\\sc.exe")
        val psExe = windowsSystemExecutable("System32\\WindowsPowerShell\\v1.0\\powershell.exe")
        val scResult = runCatching {
            DesktopProcessRunner.runBoundedProcess(
                listOf(scExe, "query", serviceName),
                timeoutMillis = 5_000L,
                maxOutputChars = 1024,
            )
        }.getOrElse { -1 to "" }
        val state = parseWindowsScQuery(scResult.first, scResult.second)
        val netProfileOut = runCatching {
            DesktopProcessRunner.runBoundedProcess(
                listOf(
                    psExe,
                    "-NoProfile",
                    "-NonInteractive",
                    "-Command",
                    "(Get-NetConnectionProfile -ErrorAction SilentlyContinue).NetworkCategory",
                ),
                timeoutMillis = 5_000L,
                maxOutputChars = 256,
            ).second
        }.getOrDefault("")
        return buildWindowsDiagnostics(
            serviceName = serviceName,
            serviceState = state,
            publicNetworkDetected = hasPublicWindowsNetworkProfile(netProfileOut),
            isTestIdentity = identity.isTestIdentity,
        )
    }

    private fun fixWindows(): Result<Unit> = runCatching {
        val serviceName = DesktopWindowsServiceIdentity.current().serviceName
        require(serviceName.all { it.isLetterOrDigit() || it in "._-" }) { "Invalid service name" }
        val psExe = windowsSystemExecutable("System32\\WindowsPowerShell\\v1.0\\powershell.exe")
        val innerScript = buildString {
            append("\$ErrorActionPreference='Stop'; ")
            append("\$svc = Get-Service -Name '").append(serviceName).append("' -ErrorAction Stop; ")
            append("if (\$svc.Status -eq 'Running') { Restart-Service -Name '").append(serviceName).append("' -Force -ErrorAction Stop } ")
            append("else { Start-Service -Name '").append(serviceName).append("' -ErrorAction Stop }; ")
            append("Get-NetConnectionProfile -ErrorAction SilentlyContinue | ")
            append("Where-Object { \$_.NetworkCategory -eq 'Public' } | ")
            append("ForEach-Object { Set-NetConnectionProfile -InterfaceIndex \$_.InterfaceIndex -NetworkCategory Private -ErrorAction SilentlyContinue }; ")
            append("if (-not (Get-NetFirewallRule -DisplayName 'Ukkera POS LAN Discovery (UDP 47471)' -ErrorAction SilentlyContinue)) { ")
            append("New-NetFirewallRule -DisplayName 'Ukkera POS LAN Discovery (UDP 47471)' -Direction Inbound -Protocol UDP -LocalPort 47471 -Profile Private -Action Allow | Out-Null }")
        }
        val encodedInner = encodePowerShellUtf16LeBase64(innerScript)
        val launcherScript = buildString {
            append("\$ErrorActionPreference='Stop'; ")
            append("\$p = Start-Process -FilePath '").append(psExe.replace("'", "''")).append("' ")
            append("-Verb RunAs -Wait -PassThru ")
            append("-ArgumentList @('-NoProfile','-ExecutionPolicy','Bypass','-EncodedCommand','").append(encodedInner).append("'); ")
            append("exit \$p.ExitCode")
        }
        val encodedLauncher = encodePowerShellUtf16LeBase64(launcherScript)
        val (code, output) = DesktopProcessRunner.runBoundedProcess(
            listOf(psExe, "-NoProfile", "-NonInteractive", "-EncodedCommand", encodedLauncher),
            timeoutMillis = 75_000L,
            maxOutputChars = 512,
        )
        check(code == 0) { output.ifBlank { "Administrator approval was declined or service start failed ($code)" } }
    }

    private fun probeMac(): LocalMasterStartupDiagnostics {
        val appRestricted = runCatching {
            DesktopMacServiceAgent.bundledLauncher()
            false
        }.getOrDefault(true)
        val installed = if (appRestricted) false else DesktopMacServiceAgent.isInstalled()
        return buildMacDiagnostics(appPathRestricted = appRestricted, serviceInstalled = installed)
    }

    private fun probeLinux(): LocalMasterStartupDiagnostics {
        val installed = DesktopLinuxServiceAgent.isInstalled()
        return buildLinuxDiagnostics(serviceRunning = installed)
    }
}
