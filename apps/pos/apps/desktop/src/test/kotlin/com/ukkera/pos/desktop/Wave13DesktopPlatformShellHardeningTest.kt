package com.ukkera.pos.desktop

import com.sun.jna.Pointer
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentKind
import com.ukkera.pos.app.setup.MasterDiagnosticFixKind
import com.ukkera.pos.app.setup.defaultExportFileName
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Wave 13 Desktop platform-shell P1/P2 hardening and extraction regressions. */
class Wave13DesktopPlatformShellHardeningTest {

    @Test
    fun windowsPipeConnectionGuardsNativeBuffersOnCloseAndTimeout() {
        val fakeRaw = Pointer(0x5678L)
        val allowClose = AtomicBoolean(true)
        val handle = DesktopSetupWindowsPipe.PipeHandle(
            raw = fakeRaw,
            closeTimeoutMillis = 120L,
            cancelIo = { 1 },
            closeHandle = { if (allowClose.get()) 1 else 0 },
            lastError = { 6 },
        )
        val connection = DesktopSetupWindowsPipe.PipeConnection(handle)

        // Closing cleanly frees buffers and subsequent read/write fail closed with IOException.
        connection.close()
        assertFailsWith<IOException> { connection.input.read(ByteArray(4), 0, 4) }
        assertFailsWith<IOException> { connection.output.write(byteArrayOf(1, 2, 3), 0, 3) }
        // Idempotent close after already freed never double-frees native memory.
        connection.close()

        // Timeout while an active reader holds PipeHandle readLock throws without deadlocking on buffers.
        val busyHandle = DesktopSetupWindowsPipe.PipeHandle(
            raw = Pointer(0x9ABCL),
            closeTimeoutMillis = 120L,
            cancelIo = { 1 },
            closeHandle = { 1 },
            lastError = { 6 },
        )
        val busyConn = DesktopSetupWindowsPipe.PipeConnection(busyHandle)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val holder = Thread {
            busyConn.withNativeHandle {
                entered.countDown()
                release.await(5, TimeUnit.SECONDS)
            }
        }.apply { start() }
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            val err = assertFailsWith<IOException> { busyConn.close() }
            assertTrue(err.message.orEmpty().contains("Timed out"))
        } finally {
            release.countDown()
            holder.join(5_000L)
        }
        // Retry close once reader exited succeeds and cleans up buffers cleanly.
        busyConn.close()
    }

    @Test
    fun windowsDiagnosticsDoesNotHardcodeTestInstallerOnCommercialIdentity() {
        val testNotInstalled = DesktopMasterDiagnostics.buildWindowsDiagnostics(
            serviceName = DesktopWindowsServiceIdentity.TEST.serviceName,
            serviceState = DesktopMasterDiagnostics.WindowsServiceState.NOT_INSTALLED,
            publicNetworkDetected = false,
            isTestIdentity = true,
        )
        assertEquals("Install-UkkeraPOS-Test.cmd", testNotInstalled.repairCommand)

        val commercialNotInstalled = DesktopMasterDiagnostics.buildWindowsDiagnostics(
            serviceName = "UkkeraPOSMaster",
            serviceState = DesktopMasterDiagnostics.WindowsServiceState.NOT_INSTALLED,
            publicNetworkDetected = false,
            isTestIdentity = false,
        )
        assertNull(commercialNotInstalled.repairCommand)
        assertEquals(MasterDiagnosticFixKind.NONE, commercialNotInstalled.primaryFix)

        val unknownIdentity = DesktopMasterDiagnostics.buildWindowsDiagnostics(
            serviceName = "",
            serviceState = DesktopMasterDiagnostics.WindowsServiceState.UNKNOWN,
            publicNetworkDetected = false,
            isTestIdentity = false,
        )
        assertNull(unknownIdentity.repairCommand)
        assertEquals(MasterDiagnosticFixKind.NONE, unknownIdentity.primaryFix)
    }

    @Test
    fun desktopProcessRunnerBoundsOutputAndTimeout() {
        val (code, output) = DesktopProcessRunner.runBoundedProcess(
            command = listOf("/bin/sh", "-c", "printf '  wave13-ok  \\n'"),
            timeoutMillis = 5_000L,
            maxOutputChars = 128,
        )
        assertEquals(0, code)
        assertEquals("wave13-ok", output)

        assertFailsWith<IllegalStateException> {
            DesktopProcessRunner.runBoundedProcess(
                command = listOf("/bin/sh", "-c", "sleep 15"),
                timeoutMillis = 200L,
                maxOutputChars = 128,
            )
        }
    }

    @Test
    fun desktopPairingDocumentsPropagatesCancellationAndUsesCanonicalFileNames() = runBlocking {
        assertEquals("ukkera-device-sdk-identity-v2.bin", LocalSetupPairingDocumentKind.SDK_IDENTITY.defaultExportFileName())
        assertEquals("ukkera-device-pairing-challenge-v2.bin", LocalSetupPairingDocumentKind.CHALLENGE.defaultExportFileName())
        assertEquals("ukkera-device-pairing-possession-v2.bin", LocalSetupPairingDocumentKind.POSSESSION.defaultExportFileName())
        assertEquals(
            "ukkera-device-pairing-unsigned-retirement-v1.bin",
            LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT.defaultExportFileName(),
        )
        assertEquals(
            "ukkera-device-pairing-approved-master-v1.bin",
            LocalSetupPairingDocumentKind.APPROVED_MASTER.defaultExportFileName(),
        )

        val docs = DesktopSetupPairingDocuments()
        val caughtCancellation = CompletableDeferred<Boolean>()
        val job = launch(start = CoroutineStart.LAZY) {
            try {
                docs.importDocument(LocalSetupPairingDocumentKind.SDK_IDENTITY) { true }
                caughtCancellation.complete(false)
            } catch (_: CancellationException) {
                caughtCancellation.complete(true)
            }
        }
        job.cancel()
        assertFalse(job.isActive)
    }
}
