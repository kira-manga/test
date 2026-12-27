package com.ukkera.pos.diagnostics

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PosDiagJvmRollingFileSinkTest {
    @Test
    fun emitsRedactedLinesToRoleSpecificRollingLogFile() {
        val tempDir = Files.createTempDirectory("ukkera-pos-diag-test").toFile()
        val prevProp = System.getProperty("ukkera.pos.diag.logDir")
        try {
            System.setProperty("ukkera.pos.diag.logDir", tempDir.absolutePath)
            PosDiag.resetForTest(
                testConfig = PosDiagConfig(
                    endpoint = "https://example.invalid/pos-logs/v1/ingest",
                    ingestToken = "test-token",
                    deviceId = "win-test",
                    sessionId = "s-test",
                    appVersion = "1.0",
                    role = "windows-master-service",
                    platform = "WINDOWS",
                    localConsoleEnabled = true,
                    remoteShippingEnabled = false,
                ),
                testTransport = PosDiagTransport { _, _, _ -> -502 },
            )
            PosDiag.warn(
                component = "LocalRpcSelfReg",
                event = "auth_test",
                message = "Testing local rolling file with password=TopSecretValue99",
                fields = mapOf("token" to "tok_secret_value", "device" to "dev-1"),
            )
            PosDiagJvmRollingFileSink.flushForTest()
            val logFile = PosDiagJvmRollingFileSink.resolveLogFile("windows-master-service")
            assertNotNull(logFile)
            assertTrue(logFile.exists(), "Expected rolling log file at ${logFile.absolutePath}")
            val text = logFile.readText()
            assertTrue(text.contains("[UkkeraPOS][WARN][LocalRpcSelfReg.auth_test]"))
            assertTrue(text.contains("dev-1"))
            assertFalse(text.contains("TopSecretValue99"), "Raw password leaked into rolling log file")
            assertFalse(text.contains("tok_secret_value"), "Raw token leaked into rolling log file")
            assertTrue(text.contains("[REDACTED]"))
        } finally {
            PosDiagJvmRollingFileSink.flushForTest()
            if (prevProp == null) System.clearProperty("ukkera.pos.diag.logDir")
            else System.setProperty("ukkera.pos.diag.logDir", prevProp)
            tempDir.deleteRecursively()
        }
    }
}
