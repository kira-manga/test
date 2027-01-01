package com.ukkera.pos.app.setup

import com.ukkera.pos.app.ui.ProblemSeverity
import com.ukkera.pos.app.ui.REVOCATION_PENDING_CAUTION_GRACE_MS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class Wave17PlatformDiagnosticsAndEntryTest {

    @Test
    fun macFirstTimeServiceInstallDoesNotFirePosDia002ErrorAlarm() {
        val notInstalled = MasterDiagnosticCheck(
            category = MasterDiagnosticCategory.SERVICE_NOT_INSTALLED,
            severity = MasterDiagnosticSeverity.BLOCKING,
        )
        // macOS first-time setup offers 1-click INSTALL_AND_START_SERVICE -> no alarm POS-DIA-002 error.
        assertNull(
            diagnosticProblem(
                check = notInstalled,
                title = "Master service not installed",
                primaryFix = MasterDiagnosticFixKind.INSTALL_AND_START_SERVICE,
            ),
        )

        // Windows MSIX without service installed has primaryFix=NONE -> still reports POS-DIA-002 ERROR.
        val windowsProblem = diagnosticProblem(
            check = notInstalled,
            title = "Master service not installed",
            primaryFix = MasterDiagnosticFixKind.NONE,
        )
        assertNotNull(windowsProblem)
        assertEquals("POS-DIA-002", windowsProblem.code)
        assertEquals(ProblemSeverity.ERROR, windowsProblem.severity)

        // App location restriction (macOS DMG / Translocation) still reports POS-DIA-004 ERROR.
        val restricted = diagnosticProblem(
            check = MasterDiagnosticCheck(
                category = MasterDiagnosticCategory.APP_LOCATION_RESTRICTED,
                severity = MasterDiagnosticSeverity.BLOCKING,
            ),
            title = "App location restricted",
            primaryFix = MasterDiagnosticFixKind.NONE,
        )
        assertNotNull(restricted)
        assertEquals("POS-DIA-004", restricted.code)
        assertEquals(ProblemSeverity.ERROR, restricted.severity)
    }

    @Test
    fun revocationPendingCautionGraceIs1500Millis() {
        assertEquals(1_500L, REVOCATION_PENDING_CAUTION_GRACE_MS)
    }
}
