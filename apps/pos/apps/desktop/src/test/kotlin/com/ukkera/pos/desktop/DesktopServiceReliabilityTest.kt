package com.ukkera.pos.desktop

import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcConnection
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcDocuments
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcEndpoint
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcServer
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.types.DomainId
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Regressions for #450 (desktop Master retirement outcomes) and #449 (bounded launchctl process runner). */
class DesktopServiceReliabilityTest {

    // #450: Clean retirement reports Confirmed (exit code 0).
    @Test
    fun consoleRetirementReportsConfirmedWhenAllConsolesFinish() = runBlocking {
        val d1 = CompletableDeferred<Unit>().apply { complete(Unit) }
        val d2 = CompletableDeferred<Unit>().apply { complete(Unit) }
        val outcome = awaitDesktopConsoleRetirements(listOf({ d1 }, { d2 }), timeoutMillis = 2_000L)
        assertIs<DesktopMasterStopOutcome.Confirmed>(outcome)
        assertEquals(0, outcome.serviceExitCode)
    }

    // #450: Pending work past deadline reports TimedOut with nonzero service-specific exit code.
    @Test
    fun consoleRetirementReportsTimedOutWhenPendingWorkExceedsDeadline() = runBlocking {
        val done = CompletableDeferred<Unit>().apply { complete(Unit) }
        val hung = CompletableDeferred<Unit>()
        val outcome = awaitDesktopConsoleRetirements(listOf({ done }, { hung }), timeoutMillis = 150L)
        val timedOut = assertIs<DesktopMasterStopOutcome.TimedOut>(outcome)
        assertEquals(1, timedOut.remainingConsoles)
        assertTrue(timedOut.serviceExitCode != 0)
    }

    // #450: Exception requesting retirement or failing deferred reports Failed with nonzero exit code.
    @Test
    fun consoleRetirementReportsFailedWhenRequestOrAwaitThrows() = runBlocking {
        val failedDeferred = CompletableDeferred<Unit>().apply {
            completeExceptionally(IllegalStateException("native close refused"))
        }
        val requestThrows = awaitDesktopConsoleRetirements(
            listOf(
                { throw IllegalStateException("request failed") },
                { CompletableDeferred<Unit>().apply { complete(Unit) } },
            ),
            timeoutMillis = 2_000L,
        )
        assertIs<DesktopMasterStopOutcome.Failed>(requestThrows)
        assertTrue(requestThrows.serviceExitCode != 0)

        val awaitThrows = awaitDesktopConsoleRetirements(listOf({ failedDeferred }), timeoutMillis = 2_000L)
        assertIs<DesktopMasterStopOutcome.Failed>(awaitThrows)
        assertTrue(awaitThrows.serviceExitCode != 0)
    }

    // #449: Quiet child keeping stdout open past deadline is terminated and reaped at deadline.
    @Test
    fun boundedProcessTerminatesQuietStalledChildAtDeadline() {
        val started = System.nanoTime()
        val error = assertFailsWith<IllegalStateException> {
            DesktopMacServiceAgent.runBoundedProcess(
                command = listOf("/bin/sh", "-c", "sleep 30"),
                timeoutMillis = 300L,
                maxOutputChars = 400,
            )
        }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000L
        assertTrue(error.message.orEmpty().contains("timed out"), "Expected timeout error, got: ${error.message}")
        assertTrue(elapsedMs < 5_000L, "Bounded process must terminate promptly at deadline, took ${elapsedMs}ms")
    }

    // #449: Noisy child writing >256 KiB is drained concurrently without deadlock and capped to maxOutputChars.
    @Test
    fun boundedProcessDrainsNoisyChildWithinCapWithoutBlocking() {
        val (code, output) = DesktopMacServiceAgent.runBoundedProcess(
            command = listOf("/bin/sh", "-c", "head -c 262144 /dev/zero | tr '\\0' 'A'"),
            timeoutMillis = 10_000L,
            maxOutputChars = 400,
        )
        assertEquals(0, code)
        assertEquals(400, output.length)
        assertTrue(output.all { it == 'A' })
    }

    // #449: Ordinary successful child returns exit code and trimmed output.
    @Test
    fun boundedProcessReturnsOrdinarySuccessOutput() {
        val (code, output) = DesktopMacServiceAgent.runBoundedProcess(
            command = listOf("/bin/sh", "-c", "printf '  service-ready  \\n'"),
            timeoutMillis = 5_000L,
            maxOutputChars = 400,
        )
        assertEquals(0, code)
        assertEquals("service-ready", output)
    }

    private fun stubSetupController(): LocalSetupController = object : LocalSetupController {
        override val compositionProfile: LocalCompositionSdkProfileV1 = LocalMasterSdkProfileV1
        override val state: StateFlow<LocalSetupView> = MutableStateFlow(LocalSetupView(phase = LocalSetupPhase.CHOOSE_ROUTE, locked = false))
        override fun chooseNewLocalCompany() = Unit
        override fun inspectOriginalCompany() = Unit
        override fun resumeOriginalCompany() = Unit
        override fun inspectOriginalInstallation() = Unit
        override fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput) = Unit
        override fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray) = Unit
        override fun prepareOriginalBranch(branchName: String) = Unit
        override fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray) = Unit
        override fun prepareOriginalNativeTarget() = Unit
        override fun openOriginalFirstAccount() = Unit
        override fun prepareFirstAccount(input: LocalSetupFirstAccountInput) = Unit
        override fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray) = Unit
        override fun resumeOriginalInstallationAcknowledgement() = Unit
        override fun refreshOriginalStatus() = Unit
        override fun lockPresentation() = Unit
        override fun resumePresentation() = Unit
    }

    // #450 + #451: Production service stop path closes idle IPC connection, awaits worker join,
    // and reports Failed/TimedOut (never Confirmed) on IPC close failure or worker stall.
    @Test
    fun serviceStopPathAwaitsRealIdleIpcWorkerAndSurfacesIpcCloseFailureOrTimeout() = runBlocking {
        // 1. Clean stop with a real idle non-interruptible IPC connection awaits worker termination before Confirmed.
        run {
            val ipcScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val server = DesktopSetupIpcServer(stubSetupController(), DesktopSetupIpcDocuments(), ipcScope)
            val readEntered = CountDownLatch(1)
            val connClosed = CountDownLatch(1)
            val listenerClosed = AtomicBoolean(false)
            val servedOne = AtomicBoolean(false)
            val listener = object : DesktopSetupIpcEndpoint {
                override fun accept(): DesktopSetupIpcConnection {
                    if (servedOne.compareAndSet(false, true)) {
                        return object : DesktopSetupIpcConnection {
                            override val input: InputStream = object : InputStream() {
                                override fun read(): Int {
                                    readEntered.countDown()
                                    while (true) {
                                        try {
                                            if (connClosed.await(10, TimeUnit.SECONDS)) throw IOException("CancelIoEx")
                                            throw IOException("timeout")
                                        } catch (_: InterruptedException) { /* non-interruptible native wait */ }
                                    }
                                }
                            }
                            override val output: OutputStream = ByteArrayOutputStream()
                            override fun close() { connClosed.countDown() }
                        }
                    }
                    while (!listenerClosed.get()) Thread.sleep(10)
                    throw IOException("closed")
                }
                override fun close() { listenerClosed.set(true) }
            }
            try {
                server.serve(listener)
                assertTrue(readEntered.await(5, TimeUnit.SECONDS))
                val outcome = stopDesktopConsoles(
                    listOf(
                        DesktopStopConsoleTarget(
                            lockPresentation = {},
                            closeAndJoinIpc = { server.closeAndJoin() },
                            requestRetirement = { CompletableDeferred<Unit>().apply { complete(Unit) } },
                        ),
                    ),
                    timeoutMillis = 5_000L,
                )
                assertIs<DesktopMasterStopOutcome.Confirmed>(outcome)
                assertTrue(listenerClosed.get())
                assertEquals(0L, connClosed.count)
            } finally {
                server.close()
                ipcScope.cancel()
            }
        }

        // 2. Listener/connection close failure during IPC shutdown produces Failed (nonzero), never Confirmed.
        run {
            val ipcScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val server = DesktopSetupIpcServer(stubSetupController(), DesktopSetupIpcDocuments(), ipcScope)
            val accepted = CountDownLatch(1)
            val connClosed = CountDownLatch(1)
            val listenerClosed = AtomicBoolean(false)
            val listener = object : DesktopSetupIpcEndpoint {
                override fun accept(): DesktopSetupIpcConnection {
                    if (accepted.count > 0) {
                        return object : DesktopSetupIpcConnection {
                            override val input: InputStream = object : InputStream() {
                                override fun read(): Int {
                                    accepted.countDown()
                                    connClosed.await(5, TimeUnit.SECONDS)
                                    throw IOException("closed")
                                }
                            }
                            override val output: OutputStream = ByteArrayOutputStream()
                            override fun close() {
                                connClosed.countDown()
                                throw IOException("pipe-close-refused")
                            }
                        }
                    }
                    while (!listenerClosed.get()) Thread.sleep(10)
                    throw IOException("closed")
                }
                override fun close() { listenerClosed.set(true) }
            }
            try {
                server.serve(listener)
                assertTrue(accepted.await(5, TimeUnit.SECONDS))
                val outcome = stopDesktopConsoles(
                    listOf(
                        DesktopStopConsoleTarget(
                            lockPresentation = {},
                            closeAndJoinIpc = { server.closeAndJoin() },
                            requestRetirement = { CompletableDeferred<Unit>().apply { complete(Unit) } },
                        ),
                    ),
                    timeoutMillis = 5_000L,
                )
                val failed = assertIs<DesktopMasterStopOutcome.Failed>(outcome)
                assertTrue(failed.detail.contains("ipc#0"), "Expected ipc#0 failure detail, got: ${failed.detail}")
                assertTrue(failed.serviceExitCode != 0)
            } finally {
                server.close()
                ipcScope.cancel()
            }
        }

        // 3. Stalled IPC worker past deadline produces TimedOut (nonzero), never Confirmed.
        run {
            val outcome = stopDesktopConsoles(
                listOf(
                    DesktopStopConsoleTarget(
                        lockPresentation = {},
                        closeAndJoinIpc = { delay(30_000L) },
                        requestRetirement = { CompletableDeferred<Unit>().apply { complete(Unit) } },
                    ),
                ),
                timeoutMillis = 150L,
            )
            val timedOut = assertIs<DesktopMasterStopOutcome.TimedOut>(outcome)
            assertTrue(timedOut.remainingConsoles >= 1)
            assertTrue(timedOut.serviceExitCode != 0)
        }

        // 4. Late-accepted peer whose close() fails after shutdown starts prevents Confirmed on the
        //    first stop and retains ownership so a second stop finishes closing it and reports Confirmed.
        run {
            val ipcScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val server = DesktopSetupIpcServer(stubSetupController(), DesktopSetupIpcDocuments(), ipcScope)
            val acceptEntered = CountDownLatch(1)
            val releaseAccept = CountDownLatch(1)
            val failPeerClose = AtomicBoolean(true)
            val peerClosedCleanly = AtomicBoolean(false)
            val latePeer = object : DesktopSetupIpcConnection {
                override val input: InputStream = ByteArrayInputStream(ByteArray(0))
                override val output: OutputStream = ByteArrayOutputStream()
                override fun close() {
                    if (failPeerClose.get()) throw IOException("late-accepted-pipe-close-refused")
                    peerClosedCleanly.set(true)
                }
            }
            val listener = object : DesktopSetupIpcEndpoint {
                override fun accept(): DesktopSetupIpcConnection {
                    acceptEntered.countDown()
                    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                    while (releaseAccept.count > 0 && System.nanoTime() < deadline) {
                        try {
                            releaseAccept.await(50, TimeUnit.MILLISECONDS)
                        } catch (_: InterruptedException) {
                            // Native blocking accept ignores JVM Thread.interrupt(); wait for listener.close().
                        }
                    }
                    return latePeer
                }
                override fun close() {
                    releaseAccept.countDown()
                }
            }
            val target = DesktopStopConsoleTarget(
                lockPresentation = {},
                closeAndJoinIpc = { server.closeAndJoin() },
                requestRetirement = { CompletableDeferred<Unit>().apply { complete(Unit) } },
            )
            try {
                server.serve(listener)
                assertTrue(acceptEntered.await(5, TimeUnit.SECONDS))

                val firstStop = stopDesktopConsoles(listOf(target), timeoutMillis = 5_000L)
                val failed = assertIs<DesktopMasterStopOutcome.Failed>(
                    firstStop,
                    "First stop must NOT report Confirmed when late-accepted peer close failed",
                )
                assertTrue(failed.detail.contains("ipc#0"), "Expected ipc#0 detail, got: ${failed.detail}")
                assertTrue(failed.serviceExitCode != 0)
                assertFalse(peerClosedCleanly.get())

                // Second stop retries closeAndJoin on the retained peer and reports Confirmed.
                failPeerClose.set(false)
                val secondStop = stopDesktopConsoles(listOf(target), timeoutMillis = 5_000L)
                assertIs<DesktopMasterStopOutcome.Confirmed>(secondStop)
                assertTrue(peerClosedCleanly.get(), "Second stop must finish closing the retained late-accepted peer")
            } finally {
                failPeerClose.set(false)
                releaseAccept.countDown()
                server.close()
                ipcScope.cancel()
            }
        }

        // 5. Rejected peer inside the Windows native listener whose close() fails BEFORE handoff to
        //    DesktopSetupIpcServer remains retained inside WindowsPipeEndpointLifecycle, prevents Confirmed
        //    on the first stop (even after replacement pending handle closes), and completes on retry (#450/#451/#56).
        run {
            val ipcScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val server = DesktopSetupIpcServer(stubSetupController(), DesktopSetupIpcDocuments(), ipcScope)
            val failRejectedClose = AtomicBoolean(true)
            val rejectedCloseCompleted = AtomicBoolean(false)
            val rejectedPeerEntered = CountDownLatch(1)
            val secondPendingBlocked = CountDownLatch(1)
            val descriptorFreed = AtomicBoolean(false)
            var nextHandleId = 0

            class FakeWinHandle(val id: Int) : AutoCloseable {
                val closeSignal = CountDownLatch(1)
                @Volatile var isClosed = false
                override fun close() {
                    closeSignal.countDown()
                    if (id == 1 && failRejectedClose.get()) {
                        throw IOException("simulated-windows-rejected-peer-CloseHandle-failure")
                    }
                    isClosed = true
                    if (id == 1) rejectedCloseCompleted.set(true)
                }
            }

            val createdHandles = java.util.concurrent.CopyOnWriteArrayList<FakeWinHandle>()
            val windowsEndpoint = DesktopSetupWindowsPipe.WindowsPipeEndpointLifecycle(
                createHandle = { _ -> FakeWinHandle(++nextHandleId).also { createdHandles += it } },
                connectServer = { handle ->
                    if (handle.id == 1) {
                        // First peer connects immediately and will fail peer verification.
                    } else {
                        // Replacement pending instance waits until listener.close() cancels it.
                        secondPendingBlocked.countDown()
                        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                        while (handle.closeSignal.count > 0 && System.nanoTime() < deadline) {
                            try {
                                handle.closeSignal.await(50, TimeUnit.MILLISECONDS)
                            } catch (_: InterruptedException) {
                            }
                        }
                        throw IOException("pending-cancelled-by-close")
                    }
                },
                verifyPeer = { handle ->
                    if (handle.id == 1) {
                        rejectedPeerEntered.countDown()
                        throw DesktopSetupWindowsPipe.PeerFailure(
                            DesktopSetupWindowsPipe.PeerStep.PACKAGE_MISMATCH,
                            0,
                        )
                    }
                },
                wrapConnection = { error("Rejected peer must never be wrapped or handed off") },
                freeDescriptor = { descriptorFreed.set(true) },
            )
            val target = DesktopStopConsoleTarget(
                lockPresentation = {},
                closeAndJoinIpc = { server.closeAndJoin() },
                requestRetirement = { CompletableDeferred<Unit>().apply { complete(Unit) } },
            )
            try {
                server.serve(windowsEndpoint)
                assertTrue(rejectedPeerEntered.await(5, TimeUnit.SECONDS))
                // Wait for accept() loop to advance to the replacement pending handle (handle #2),
                // proving handle #1 already left `pending`, failed verification, failed close(),
                // threw before handoff to server, and remained retained inside WindowsPipeEndpointLifecycle.
                assertTrue(secondPendingBlocked.await(5, TimeUnit.SECONDS))
                assertFalse(rejectedCloseCompleted.get())
                assertTrue(windowsEndpoint.retainedUnclosedCountForTesting() >= 2)

                // First stop MUST fail (nonzero, NEVER Confirmed) because handle #1 is still unclosed,
                // even though replacement pending handle #2 closes cleanly!
                val firstStop = stopDesktopConsoles(listOf(target), timeoutMillis = 5_000L)
                val failed = assertIs<DesktopMasterStopOutcome.Failed>(
                    firstStop,
                    "Service stop must NOT report Confirmed while Windows listener retains an unclosed rejected peer handle",
                )
                assertTrue(failed.detail.contains("ipc#0"), "Expected ipc#0 detail, got: ${failed.detail}")
                assertTrue(failed.serviceExitCode != 0)
                assertFalse(rejectedCloseCompleted.get())
                assertFalse(descriptorFreed.get(), "Security descriptor must not be freed while a handle remains unclosed")
                assertEquals(1, windowsEndpoint.retainedUnclosedCountForTesting())

                // Transient native close error clears -> second stop closes retained handle #1, frees descriptor,
                // and reports Confirmed.
                failRejectedClose.set(false)
                val secondStop = stopDesktopConsoles(listOf(target), timeoutMillis = 5_000L)
                assertIs<DesktopMasterStopOutcome.Confirmed>(secondStop)
                assertTrue(rejectedCloseCompleted.get())
                assertTrue(descriptorFreed.get())
                assertEquals(0, windowsEndpoint.retainedUnclosedCountForTesting())
                assertTrue(createdHandles.all { it.isClosed })
            } finally {
                failRejectedClose.set(false)
                createdHandles.forEach { runCatching { it.close() } }
                runCatching { server.close() }
                ipcScope.cancel()
            }
        }
    }

    @Test
    fun windowsPipeHandleCloseEnforcesBoundedLockWaitChecksCloseHandleAndSupportsRetry() {
        val fakeRaw = com.sun.jna.Pointer(0x1234L)
        val cancelCalls = java.util.concurrent.atomic.AtomicInteger(0)
        val closeCalls = java.util.concurrent.atomic.AtomicInteger(0)
        val closeShouldSucceed = AtomicBoolean(false)

        val handle = DesktopSetupWindowsPipe.PipeHandle(
            raw = fakeRaw,
            closeTimeoutMillis = 150L,
            cancelIo = {
                cancelCalls.incrementAndGet()
                1
            },
            closeHandle = {
                closeCalls.incrementAndGet()
                if (closeShouldSucceed.get()) 1 else 0
            },
            lastError = { 6 }, // ERROR_INVALID_HANDLE
        )

        // 1. Stuck reader holding readLock past timeout: close() cancels I/O and throws IOException without marking closed.
        val readerEntered = CountDownLatch(1)
        val releaseReader = CountDownLatch(1)
        val readerThread = Thread {
            handle.use {
                readerEntered.countDown()
                releaseReader.await(5, TimeUnit.SECONDS)
            }
        }.apply { start() }
        try {
            assertTrue(readerEntered.await(5, TimeUnit.SECONDS))
            val timeoutErr = kotlin.runCatching { handle.close() }.exceptionOrNull()
            assertIs<IOException>(timeoutErr)
            assertTrue(timeoutErr.message.orEmpty().contains("Timed out"), "Unexpected timeout error: $timeoutErr")
            assertTrue(cancelCalls.get() >= 1, "CancelIoEx must be invoked while waiting for stuck reader")
            assertEquals(0, closeCalls.get(), "CloseHandle must not be called while reader still holds lock")
        } finally {
            releaseReader.countDown()
            readerThread.join(5_000L)
        }

        // 2. Once reader exits, CloseHandle returning 0 throws IOException and does NOT mark handle closed.
        val closeFailErr = kotlin.runCatching { handle.close() }.exceptionOrNull()
        assertIs<IOException>(closeFailErr)
        assertTrue(closeFailErr.message.orEmpty().contains("CloseHandle failed"), "Unexpected CloseHandle error: $closeFailErr")
        assertEquals(1, closeCalls.get())

        // 3. Retrying close() once CloseHandle returns non-zero succeeds, and subsequent close() is idempotent.
        closeShouldSucceed.set(true)
        handle.close()
        assertEquals(2, closeCalls.get())
        handle.close()
        assertEquals(2, closeCalls.get())
    }
}
