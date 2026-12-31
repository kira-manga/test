package com.ukkera.pos.database

import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.diagnostics.PosDiagBatchEnvelope
import com.ukkera.pos.diagnostics.PosDiagConfig
import com.ukkera.pos.diagnostics.PosDiagTransport
import com.ukkera.pos.security.NativeHistoryUnavailable
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class Wave15JcaDiagnosticsFatalSyncTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun reportRuntimeHistoryLoanFailureWritesSynchronouslyAndRedactsFailureMessage() {
        val tempDir = Files.createTempDirectory("ukkera-pos-db-fatal-sync").toFile()
        val prevProp = System.getProperty("ukkera.pos.diag.logDir")
        try {
            System.setProperty("ukkera.pos.diag.logDir", tempDir.absolutePath)
            PosDiag.resetForTest(
                testConfig = PosDiagConfig(
                    endpoint = "https://example.invalid/pos-logs/v1/ingest",
                    ingestToken = "",
                    deviceId = "db-fatal-sync",
                    sessionId = "s-db-fatal",
                    appVersion = "1.0",
                    role = "master-service",
                    platform = "WINDOWS",
                    localConsoleEnabled = true,
                    remoteShippingEnabled = false,
                ),
                testTransport = PosDiagTransport { _, _, _ -> -502 },
            )

            val secretFailure = IllegalStateException("SECRET_SQL_VALUE_12345 /var/private/master.db password=LeakMe")
            reportRuntimeHistoryLoanFailure(secretFailure)
            reportOriginalInstallationBodyFailure(
                NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN),
            )
            reportPhysicalRecordingFailure(IllegalArgumentException("RAW_PAYMENT_PAYLOAD_999"))

            // Read directly from disk WITHOUT any async flush — synchronous pre-halt guarantee.
            val logFile = File(tempDir, "pos-diag-master-service.log")
            assertTrue(logFile.exists(), "Expected synchronous fatal log file at ${logFile.absolutePath}")
            val text = logFile.readText()
            assertTrue(text.contains("[UkkeraPOS][FATAL][native.database.fatal]"))
            assertTrue(text.contains("Runtime history work refused: IllegalStateException; nativeReason=none;"))
            assertTrue(text.contains("Original installation body refused: NativeHistoryUnavailable; nativeReason=STATE_UNCERTAIN;"))
            assertTrue(text.contains("Physical recording refused: IllegalArgumentException; nativeReason=none;"))
            assertTrue(text.contains("com.ukkera.pos.database.Wave15JcaDiagnosticsFatalSyncTest"))

            // Strict redaction: failure.message must NEVER appear in the log.
            assertFalse(text.contains("SECRET_SQL_VALUE_12345"))
            assertFalse(text.contains("/var/private/master.db"))
            assertFalse(text.contains("LeakMe"))
            assertFalse(text.contains("RAW_PAYMENT_PAYLOAD_999"))
        } finally {
            if (prevProp == null) System.clearProperty("ukkera.pos.diag.logDir")
            else System.setProperty("ukkera.pos.diag.logDir", prevProp)
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun desktopMasterDiagnosticsWarnForwardsToPosDiag() {
        val shipped = mutableListOf<PosDiagBatchEnvelope>()
        PosDiag.resetForTest(
            testConfig = PosDiagConfig(
                endpoint = "https://example.invalid/pos-logs/v1/ingest",
                ingestToken = "test-token",
                deviceId = "db-warn-test",
                sessionId = "s-db-warn",
                appVersion = "1.0",
                role = "windows-master-service",
                platform = "WINDOWS",
                localConsoleEnabled = false,
                remoteShippingEnabled = true,
            ),
            testTransport = PosDiagTransport { _, _, bytes ->
                shipped += json.decodeFromString(PosDiagBatchEnvelope.serializer(), bytes.decodeToString())
                202
            },
        )

        DesktopSelfOwnedMasterDiagnostics.warn("Original history startup held: reason=STATE_UNCERTAIN")
        assertEquals(1, PosDiag.flushBlockingForTest())
        val event = shipped.single().events.single()
        assertEquals("WARN", event.level)
        assertEquals("native.database", event.component)
        assertEquals("warning", event.event)
        assertTrue(event.message.contains("Original history startup held: reason=STATE_UNCERTAIN"))
    }
}
