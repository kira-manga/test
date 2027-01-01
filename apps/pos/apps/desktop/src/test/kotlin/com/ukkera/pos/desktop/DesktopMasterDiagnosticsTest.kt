package com.ukkera.pos.desktop

import com.ukkera.pos.app.setup.MasterDiagnosticCategory
import com.ukkera.pos.app.setup.MasterDiagnosticFixKind
import com.ukkera.pos.app.setup.MasterDiagnosticSeverity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DesktopMasterDiagnosticsTest {

    @Test
    fun parseWindowsScQueryDetectsRunningStoppedAndNotInstalled() {
        assertEquals(
            DesktopMasterDiagnostics.WindowsServiceState.RUNNING,
            DesktopMasterDiagnostics.parseWindowsScQuery(0, "SERVICE_NAME: UkkeraPOSTestMaster\n STATE : 4  RUNNING"),
        )
        assertEquals(
            DesktopMasterDiagnostics.WindowsServiceState.STOPPED,
            DesktopMasterDiagnostics.parseWindowsScQuery(0, "SERVICE_NAME: UkkeraPOSTestMaster\n STATE : 1  STOPPED"),
        )
        assertEquals(
            DesktopMasterDiagnostics.WindowsServiceState.NOT_INSTALLED,
            DesktopMasterDiagnostics.parseWindowsScQuery(1060, "[SC] EnumQueryServicesStatus:OpenService FAILED 1060"),
        )
    }

    @Test
    fun windowsDiagnosticsFlagsStoppedServiceAndPublicNetworkWithStartFix() {
        val diag = DesktopMasterDiagnostics.buildWindowsDiagnostics(
            serviceName = "UkkeraPOSTestMaster",
            serviceState = DesktopMasterDiagnostics.WindowsServiceState.STOPPED,
            publicNetworkDetected = true,
        )
        assertEquals("Windows", diag.platformName)
        assertTrue(diag.hasBlockingIssue)
        assertEquals(MasterDiagnosticFixKind.START_SERVICE, diag.primaryFix)
        assertTrue(diag.checks.any { it.category == MasterDiagnosticCategory.SERVICE_STOPPED && it.severity == MasterDiagnosticSeverity.BLOCKING })
        assertTrue(diag.checks.any { it.category == MasterDiagnosticCategory.FIREWALL_PUBLIC_NETWORK && it.severity == MasterDiagnosticSeverity.WARNING })
        assertNotNull(diag.repairCommand)
        assertTrue(diag.repairCommand!!.contains("Start-Service"))

        val runningUnreachable = DesktopMasterDiagnostics.buildWindowsDiagnostics(
            serviceName = "UkkeraPOSTestMaster",
            serviceState = DesktopMasterDiagnostics.WindowsServiceState.RUNNING,
            publicNetworkDetected = false,
        )
        assertEquals(MasterDiagnosticFixKind.START_SERVICE, runningUnreachable.primaryFix)
        assertTrue(runningUnreachable.checks.any { it.category == MasterDiagnosticCategory.SOCKET_UNREACHABLE })
    }

    @Test
    fun macDiagnosticsDetectsDmgOrTranslocationBeforeServiceInstall() {
        val restricted = DesktopMasterDiagnostics.buildMacDiagnostics(appPathRestricted = true, serviceInstalled = false)
        assertTrue(restricted.hasBlockingIssue)
        assertEquals(MasterDiagnosticFixKind.NONE, restricted.primaryFix)
        assertTrue(restricted.checks.any { it.category == MasterDiagnosticCategory.APP_LOCATION_RESTRICTED })

        val readyToInstall = DesktopMasterDiagnostics.buildMacDiagnostics(appPathRestricted = false, serviceInstalled = false)
        assertTrue(readyToInstall.hasBlockingIssue)
        assertEquals(MasterDiagnosticFixKind.INSTALL_AND_START_SERVICE, readyToInstall.primaryFix)
    }

    @Test
    fun linuxDiagnosticsDetectsStoppedServiceAndOffersOneClickInstallStart() {
        val stopped = DesktopMasterDiagnostics.buildLinuxDiagnostics(serviceRunning = false)
        assertTrue(stopped.hasBlockingIssue)
        assertEquals(MasterDiagnosticFixKind.INSTALL_AND_START_SERVICE, stopped.primaryFix)

        val running = DesktopMasterDiagnostics.buildLinuxDiagnostics(serviceRunning = true)
        assertFalse(running.hasBlockingIssue)
        assertTrue(running.checks.any { it.category == MasterDiagnosticCategory.SERVICE_RUNNING && it.severity == MasterDiagnosticSeverity.OK })
    }

    @Test
    fun expectedMasterServiceNotRunningDistinguishesAbsentSocketFromSecurityFailures() {
        assertTrue(isExpectedMasterServiceNotRunning(java.nio.file.NoSuchFileException("/tmp/setup.sock")))
        assertTrue(isExpectedMasterServiceNotRunning(java.net.ConnectException("Connection refused")))
        assertTrue(
            isExpectedMasterServiceNotRunning(
                java.io.IOException("connect failed", java.nio.file.NoSuchFileException("/tmp/setup.sock")),
            ),
        )
        assertFalse(isExpectedMasterServiceNotRunning(IllegalStateException("IPC directory numeric UID mismatch")))
        assertFalse(isExpectedMasterServiceNotRunning(java.io.IOException("IPC peer UID mismatch: refused unauthorized local peer")))
    }
}
