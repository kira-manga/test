package com.ukkera.pos.app.gateway.setup.ipc

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.setup.LocalLanPairingCourierView
import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingRole
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingView
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.types.DomainId
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * Deterministic verification for desktop setup IPC reliability, shutdown, and bounded queueing:
 * - #452: View-writer disconnect (`IOException: Broken pipe`) is bound to the connection, releases
 *   resources, locks presentation, and never escapes as an uncaught exception.
 * - #451: Server shutdown closes the active accepted connection (unblocking non-interruptible native
 *   reads such as Win32 `GetOverlappedResult(wait=true)`) and finishes worker teardown within bound.
 * - #429: Bounded pending frames/bytes on stalled remote writer, FIFO ordering for accepted commands,
 *   secret wiping on refused/abandoned frames, and fail-closed disconnect unblocking the writer.
 */
class DesktopSetupIpcReliabilityTest {
    private open class StubController : LocalSetupController {
        override val compositionProfile: LocalCompositionSdkProfileV1 = LocalMasterSdkProfileV1
        val mutableState = MutableStateFlow(LocalSetupView(phase = LocalSetupPhase.CHOOSE_ROUTE, locked = false))
        override val state: StateFlow<LocalSetupView> = mutableState
        val lockCalls = AtomicInteger(0)
        override fun lockPresentation() {
            lockCalls.incrementAndGet()
            mutableState.value = mutableState.value.copy(locked = true)
        }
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
        override fun resumePresentation() = Unit
    }

    private fun helloBytes(): ByteArray {
        val baos = ByteArrayOutputStream()
        DesktopSetupIpcWire.write(DataOutputStream(baos), DesktopSetupIpcWire.Frame(IpcMessage.Hello(null, master = true, employeeProtocol = 1)))
        return baos.toByteArray()
    }

    @Test
    fun disconnectDuringViewWriteIsContainedAndLocksPresentationWithoutUncaughtException(): Unit = runBlocking {
        val uncaught = CopyOnWriteArrayList<Throwable>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, t -> uncaught += t })
        val controller = StubController()
        val server = DesktopSetupIpcServer(controller, DesktopSetupIpcDocuments(), scope)

        val brokenPipeTriggered = CountDownLatch(1)
        val connectionClosed = CountDownLatch(1)
        val firstViewSent = CountDownLatch(1)
        val secondConnectionAccepted = CountDownLatch(1)
        val acceptCount = AtomicInteger(0)
        val listenerClosed = AtomicBoolean(false)

        val listener = object : DesktopSetupIpcEndpoint {
            override fun accept(): DesktopSetupIpcConnection {
                val n = acceptCount.incrementAndGet()
                if (n == 1) {
                    val closed = AtomicBoolean(false)
                    val writeCount = AtomicInteger(0)
                    return object : DesktopSetupIpcConnection {
                        override val input: InputStream = object : InputStream() {
                            override fun read(): Int {
                                // Stay idle until connection.close() terminates the session.
                                connectionClosed.await(5, TimeUnit.SECONDS)
                                throw IOException("closed")
                            }
                        }
                        override val output: OutputStream = object : OutputStream() {
                            override fun write(b: Int) = Unit
                            override fun write(b: ByteArray, off: Int, len: Int) {
                                if (closed.get()) throw IOException("Broken pipe")
                            }
                            override fun flush() {
                                val count = writeCount.incrementAndGet()
                                // Flush 1 = Hello, Flush 2 = initial View, Flush 3 = updated View -> Broken pipe!
                                if (count == 2) firstViewSent.countDown()
                                if (count >= 3) {
                                    brokenPipeTriggered.countDown()
                                    throw IOException("Broken pipe")
                                }
                            }
                        }
                        override fun close() {
                            if (closed.compareAndSet(false, true)) connectionClosed.countDown()
                        }
                    }
                }
                if (n == 2) {
                    secondConnectionAccepted.countDown()
                    throw IOException("test-stop-after-reconnect")
                }
                while (!listenerClosed.get()) Thread.sleep(10)
                throw IOException("closed")
            }

            override fun close() {
                listenerClosed.set(true)
            }
        }

        try {
            server.serve(listener)
            assertTrue(firstViewSent.await(5, TimeUnit.SECONDS), "Initial view was not sent")

            // Trigger a state emission whose view write hits Broken pipe.
            controller.mutableState.value = LocalSetupView(phase = LocalSetupPhase.COMPANY_REVIEW, locked = false)
            assertTrue(brokenPipeTriggered.await(5, TimeUnit.SECONDS), "Broken pipe was not triggered on view write")
            assertTrue(connectionClosed.await(5, TimeUnit.SECONDS), "Connection was not closed after view-write disconnect")
            assertTrue(secondConnectionAccepted.await(5, TimeUnit.SECONDS), "Server did not recover to accept next peer")

            withTimeout(5_000L) { server.closeAndJoin() }
            assertTrue(controller.lockCalls.get() >= 1, "Presentation must be locked on disconnect")
            assertTrue(uncaught.isEmpty(), "View-write disconnect escaped as uncaught exception: $uncaught")
        } finally {
            server.close()
            scope.cancel()
        }
    }

    @Test
    fun serverShutdownClosesIdleNonInterruptibleActiveConnectionWithinBound(): Unit = runBlocking {
        val uncaught = CopyOnWriteArrayList<Throwable>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, t -> uncaught += t })
        val controller = StubController()
        val server = DesktopSetupIpcServer(controller, DesktopSetupIpcDocuments(), scope)

        val readEntered = CountDownLatch(1)
        val activeClosed = CountDownLatch(1)
        val listenerClosed = AtomicBoolean(false)
        val servedOne = AtomicBoolean(false)

        val listener = object : DesktopSetupIpcEndpoint {
            override fun accept(): DesktopSetupIpcConnection {
                if (servedOne.compareAndSet(false, true)) {
                    return object : DesktopSetupIpcConnection {
                        override val input: InputStream = object : InputStream() {
                            override fun read(): Int {
                                readEntered.countDown()
                                // Model Win32 GetOverlappedResult(wait=true): ignores Thread.interrupt(),
                                // wakes ONLY when activeConnection.close() cancels the native pipe handle.
                                while (true) {
                                    try {
                                        if (activeClosed.await(10, TimeUnit.SECONDS)) throw IOException("CancelIoEx")
                                        throw IOException("timeout")
                                    } catch (_: InterruptedException) {
                                        // Intentionally ignored to simulate non-interruptible native wait.
                                    }
                                }
                            }
                        }
                        override val output: OutputStream = ByteArrayOutputStream()
                        override fun close() { activeClosed.countDown() }
                    }
                }
                while (!listenerClosed.get()) Thread.sleep(10)
                throw IOException("closed")
            }

            override fun close() { listenerClosed.set(true) }
        }

        try {
            server.serve(listener)
            assertTrue(readEntered.await(5, TimeUnit.SECONDS), "Server never entered idle peer read")

            withTimeout(3_000L) { server.closeAndJoin() }
            assertTrue(listenerClosed.get(), "Listener must be closed during shutdown")
            assertEquals(0L, activeClosed.count, "Active accepted pipe/connection must be closed during shutdown")
            assertTrue(controller.lockCalls.get() >= 1, "Presentation must be locked on server shutdown")
            assertTrue(uncaught.isEmpty(), "Unexpected uncaught exceptions on shutdown: $uncaught")
        } finally {
            server.close()
            scope.cancel()
        }
    }

    @Test
    fun remoteControllerPreservesFifoOrderBeforeSaturationAndFailsClosedWipingSecretsWhenStalled(): Unit = runBlocking {
        // Part A: FIFO ordering preserved for accepted commands while output pauses briefly.
        run {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val wireIn = PipedInputStream(65536)
            val wireOut = PipedOutputStream(wireIn)
            val releaseWrites = CountDownLatch(1)
            val firstWriteStarted = CountDownLatch(1)
            val connClosed = CountDownLatch(1)

            val connection = object : DesktopSetupIpcConnection {
                private val hello = ByteArrayInputStream(helloBytes())
                override val input: InputStream = object : InputStream() {
                    override fun read(): Int {
                        val b = hello.read()
                        if (b >= 0) return b
                        connClosed.await(5, TimeUnit.SECONDS)
                        return -1
                    }
                }
                override val output: OutputStream = object : OutputStream() {
                    override fun write(b: Int) { write(byteArrayOf(b.toByte()), 0, 1) }
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        firstWriteStarted.countDown()
                        releaseWrites.await(5, TimeUnit.SECONDS)
                        wireOut.write(b, off, len)
                    }
                    override fun flush() { wireOut.flush() }
                }
                override fun close() {
                    connClosed.countDown()
                    releaseWrites.countDown()
                    runCatching { wireOut.close() }
                }
            }

            val remote = DesktopRemoteSetupController.connectForTesting(
                connection = connection,
                documents = null,
                scope = scope,
                maxPendingFrames = 8,
                maxPendingBytes = 64 * 1024L,
            )
            try {
                assertTrue(firstWriteStarted.await(5, TimeUnit.SECONDS))
                remote.refreshOriginalStatus()
                remote.refreshLanNetworks()
                remote.refreshMasterBackups()
                releaseWrites.countDown()

                val reader = DataInputStream(wireIn)
                val methods = buildList {
                    repeat(5) {
                        val f = DesktopSetupIpcWire.read(reader)
                        add((f.message as IpcMessage.Command).method)
                        f.clear()
                    }
                }
                assertEquals(
                    listOf("observeLanDiscoveryV2", "observeEmployeeChangesV1", "refreshOriginalStatus", "refreshLanNetworks", "refreshMasterBackups"),
                    methods,
                )
            } finally {
                remote.close()
                scope.cancel()
            }
        }

        // Part B: Stalled output stream saturates bounded queue -> wipes secrets, closes connection,
        // unblocks stalled writer, and marks connected=false + locked=true (never silently drops account op).
        run {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val writerBlocked = CountDownLatch(1)
            val writerUnblocked = CountDownLatch(1)
            val connClosed = CountDownLatch(1)

            val connection = object : DesktopSetupIpcConnection {
                private val hello = ByteArrayInputStream(helloBytes())
                override val input: InputStream = object : InputStream() {
                    override fun read(): Int {
                        val b = hello.read()
                        if (b >= 0) return b
                        connClosed.await(5, TimeUnit.SECONDS)
                        return -1
                    }
                }
                override val output: OutputStream = object : OutputStream() {
                    override fun write(b: Int) { write(byteArrayOf(b.toByte()), 0, 1) }
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        writerBlocked.countDown()
                        try {
                            connClosed.await(5, TimeUnit.SECONDS)
                            throw IOException("connection closed")
                        } finally {
                            writerUnblocked.countDown()
                        }
                    }
                }
                override fun close() { connClosed.countDown() }
            }

            val remote = DesktopRemoteSetupController.connectForTesting(
                connection = connection,
                documents = null,
                scope = scope,
                maxPendingFrames = 3,
                maxPendingBytes = 8 * 1024L,
            )
            try {
                // First frame ("observeLanDiscoveryV2") is dequeued and stalls the writer;
                // "observeEmployeeChangesV1" occupies queue slot 1.
                assertTrue(writerBlocked.await(5, TimeUnit.SECONDS))
                // Queue slots 2 and 3 fit.
                remote.refreshOriginalStatus()
                remote.refreshLanNetworks()
                assertTrue(remote.connected.value)
                assertEquals(3, remote.pendingFrameCountForTesting())

                // 3rd queued frame (secret-bearing account op) hits saturation -> fails closed!
                val secret = "synthetic-head-secret".toCharArray()
                remote.approveDeviceAdmission(DomainId.random(), secret)

                // Caller's secret buffer MUST be zeroed immediately.
                assertTrue(secret.all { it == '\u0000' }, "Secret CharArray must be wiped on saturation")
                assertFalse(remote.connected.value, "Saturation must disconnect and surface failure safely")
                assertTrue(remote.state.value.locked, "Saturation must lock presentation view")
                assertEquals(0, remote.pendingFrameCountForTesting(), "Abandoned pending frames must be drained & cleared")
                assertEquals(0L, remote.pendingByteCountForTesting())
                assertTrue(connClosed.await(3, TimeUnit.SECONDS), "Disconnect must close connection")
                assertTrue(writerUnblocked.await(3, TimeUnit.SECONDS), "Disconnect must unblock stalled writer")
            } finally {
                remote.close()
                scope.cancel()
            }
        }
    }

    /**
     * #461: Enforce one exclusive Unix listener per console directory, recover genuinely stale
     * sockets after exit, and unlink only the socket inode owned by the closing listener.
     */
    @Test
    fun unixIpcRefusesCompetingListenerRecoversStaleSocketAndUnlinksOnlyOwnSocket() {
        val dir = java.nio.file.Files.createTempDirectory("ukkera-unix-ipc-461")
        try {
            java.nio.file.Files.setPosixFilePermissions(
                dir,
                java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"),
            )
            val listener1 = DesktopSetupUnixIpc.listen(dir)
            try {
                // Competing start in the same directory MUST be refused without unlinking listener1's socket!
                val competing = runCatching { DesktopSetupUnixIpc.listen(dir) }
                assertTrue(competing.isFailure, "Competing listener must fail while live listener owns setup.sock")

                // Surviving listener1 MUST remain reachable by a fresh client connection.
                val accepted = java.util.concurrent.CompletableFuture<Int>()
                val acceptThread = Thread {
                    runCatching {
                        listener1.accept().use { peer ->
                            accepted.complete(peer.input.read())
                        }
                    }.onFailure { accepted.completeExceptionally(it) }
                }.apply { isDaemon = true; start() }

                DesktopSetupUnixIpc.connect(dir).use { client ->
                    client.output.write(0x5A)
                    client.output.flush()
                }
                assertEquals(0x5A, accepted.get(5, TimeUnit.SECONDS))
                acceptThread.join(2_000L)
            } finally {
                listener1.close()
            }
            assertFalse(java.nio.file.Files.exists(dir.resolve("setup.sock")), "Closing owner must unlink its own socket")

            // Stale socket left behind with no active lock MUST be recovered cleanly on next listen.
            java.nio.file.Files.writeString(dir.resolve("setup.sock"), "stale")
            val listener2 = DesktopSetupUnixIpc.listen(dir)
            try {
                assertTrue(java.nio.file.Files.exists(dir.resolve("setup.sock")))
                // Simulate external replacement with a distinct inode; late close of listener2 must NOT unlink the replacement.
                val replacement = dir.resolve("setup.sock.replacement")
                java.nio.file.Files.writeString(replacement, "other-owner")
                java.nio.file.Files.move(
                    replacement,
                    dir.resolve("setup.sock"),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                )
            } finally {
                listener2.close()
            }
            assertTrue(
                java.nio.file.Files.exists(dir.resolve("setup.sock")),
                "Closing a listener must never unlink a socket inode it does not own",
            )
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    /**
     * #452 + #450/#451: Repeated disconnects must return the server job's child count to 0 (no
     * leaked intermediate Job(sessionJob)), unexpected non-IO session failures must surface to
     * diagnostics instead of being discarded, and closeAndJoin() must propagate close failures.
     */
    @Test
    fun repeatedDisconnectsLeaveZeroLeakedJobsReportUnexpectedFailureAndPropagateCloseErrors(): Unit = runBlocking {
        val uncaught = CopyOnWriteArrayList<Throwable>()
        val unexpectedFailures = CopyOnWriteArrayList<Throwable>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, t -> uncaught += t })
        val controller = StubController()
        val server = DesktopSetupIpcServer(
            controller = controller,
            documents = DesktopSetupIpcDocuments(),
            scope = scope,
            onUnexpectedSessionFailure = { unexpectedFailures += it },
        )

        val acceptCount = AtomicInteger(0)
        val baselineEntered = CountDownLatch(1)
        val releaseBaseline = CountDownLatch(1)
        val followUpPeerAccepted = CountDownLatch(1)
        val idleReached = CountDownLatch(1)
        val listenerClosed = AtomicBoolean(false)
        val allowFaultyClose = AtomicBoolean(false)
        val faultyPeerCloseAttempts = AtomicInteger(0)
        val faultyPeerCloseSucceeded = AtomicBoolean(false)

        val listener = object : DesktopSetupIpcEndpoint {
            override fun accept(): DesktopSetupIpcConnection {
                val n = acceptCount.incrementAndGet()
                if (n == 1) {
                    baselineEntered.countDown()
                    releaseBaseline.await(5, TimeUnit.SECONDS)
                }
                return when {
                    n <= 5 -> {
                        // Consecutive abrupt peer disconnects during read.
                        object : DesktopSetupIpcConnection {
                            override val input: InputStream = object : InputStream() {
                                override fun read(): Int = throw IOException("Broken pipe #$n")
                            }
                            override val output: OutputStream = ByteArrayOutputStream()
                            override fun close() = Unit
                        }
                    }
                    n == 6 -> {
                        // Unexpected non-IO failure inside session MUST still reach the diagnostic
                        // hook even when connection.close() throws IOException, and the peer must
                        // stay retained until a shutdown retry closes it cleanly (#452).
                        object : DesktopSetupIpcConnection {
                            override val input: InputStream = object : InputStream() {
                                override fun read(): Int = throw IllegalStateException("unexpected-session-fault")
                            }
                            override val output: OutputStream = ByteArrayOutputStream()
                            override fun close() {
                                faultyPeerCloseAttempts.incrementAndGet()
                                if (!allowFaultyClose.get()) {
                                    throw IOException("simulated-peer-close-io-error")
                                }
                                faultyPeerCloseSucceeded.set(true)
                            }
                        }
                    }
                    n == 7 -> {
                        // Verify a subsequent peer can still connect after session #6's fault + close error.
                        followUpPeerAccepted.countDown()
                        object : DesktopSetupIpcConnection {
                            override val input: InputStream = object : InputStream() {
                                override fun read(): Int = throw IOException("Broken pipe #7")
                            }
                            override val output: OutputStream = ByteArrayOutputStream()
                            override fun close() = Unit
                        }
                    }
                    else -> {
                        idleReached.countDown()
                        while (!listenerClosed.get()) Thread.sleep(10)
                        throw IOException("listener-closed")
                    }
                }
            }

            override fun close() {
                listenerClosed.set(true)
                if (!allowFaultyClose.get()) {
                    throw IOException("simulated-listener-close-error")
                }
            }
        }

        try {
            server.serve(listener)
            assertTrue(baselineEntered.await(5, TimeUnit.SECONDS), "Server did not enter initial accept()")
            val baselineChildren = server.activeServerChildCountForTesting()
            assertTrue(baselineChildren <= 1, "Expected at most 1 active accept child at baseline, got $baselineChildren")
            releaseBaseline.countDown()

            assertTrue(followUpPeerAccepted.await(5, TimeUnit.SECONDS), "Server must accept subsequent peer after session #6 fault + close error")
            assertTrue(idleReached.await(5, TimeUnit.SECONDS), "Server did not process all 7 sessions and return to accept")
            // Give the accept loop a moment to settle back to baseline.
            val deadline = System.currentTimeMillis() + 3_000L
            while (server.activeServerChildCountForTesting() != baselineChildren && System.currentTimeMillis() < deadline) {
                Thread.sleep(10)
            }
            assertEquals(
                baselineChildren,
                server.activeServerChildCountForTesting(),
                "Repeated disconnects must return server child-job count to baseline ($baselineChildren) with 0 leaks",
            )
            assertEquals(1, unexpectedFailures.size, "Unexpected non-IO session failure must be reported exactly once")
            val reported = unexpectedFailures.single()
            assertEquals("unexpected-session-fault", reported.message)
            assertTrue(
                reported.suppressed.any { it is IOException && it.message == "simulated-peer-close-io-error" },
                "Peer close IOException must be attached as suppressed on original session fault: ${reported.suppressed.toList()}",
            )
            assertTrue(faultyPeerCloseAttempts.get() >= 1, "Faulty peer close must have been attempted during session teardown")
            assertFalse(faultyPeerCloseSucceeded.get(), "Faulty peer must stay unclosed until shutdown retry succeeds")
            assertTrue(uncaught.isEmpty(), "No session failure may escape as uncaught: $uncaught")

            // First closeAndJoin() must await worker teardown AND propagate both listener and retained peer close failures.
            val closeError = kotlin.runCatching { withTimeout(5_000L) { server.closeAndJoin() } }.exceptionOrNull()
            assertTrue(closeError is IOException, "Expected IOException from closeAndJoin(), got: $closeError")
            val chain = generateSequence<Throwable>(closeError) { it.cause }.toList()
            val allErrors = chain + chain.flatMap { it.suppressed.toList() }
            assertTrue(
                allErrors.any { it.message == "simulated-listener-close-error" },
                "Listener close failure cause must be retained in closeAndJoin() error chain: $allErrors",
            )
            assertTrue(
                allErrors.any { it.message == "simulated-peer-close-io-error" },
                "Retained faulty peer close failure must be observed on closeAndJoin(): $allErrors",
            )
            assertFalse(faultyPeerCloseSucceeded.get(), "Retained faulty peer remains owned until close succeeds")

            // Retrying closeAndJoin() after the transient close fault clears must finish closing the retained peer.
            allowFaultyClose.set(true)
            withTimeout(5_000L) { server.closeAndJoin() }
            assertTrue(faultyPeerCloseSucceeded.get(), "Shutdown retry must close retained faulty peer")
            assertEquals(1, unexpectedFailures.size, "Shutdown retry must not duplicate the session failure report")
        } finally {
            allowFaultyClose.set(true)
            server.close()
            scope.cancel()
        }
    }

    @Test
    fun commandDispatchExceptionIsReportedToUnexpectedSessionFailureHook(): Unit = runBlocking {
        val unexpectedFailures = CopyOnWriteArrayList<Throwable>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val controller = object : StubController() {
            override fun refreshOriginalStatus() {
                throw IllegalStateException("command-dispatch-fault-452")
            }
        }
        val server = DesktopSetupIpcServer(
            controller = controller,
            documents = DesktopSetupIpcDocuments(),
            scope = scope,
            onUnexpectedSessionFailure = { unexpectedFailures += it },
        )

        val commandFrameBytes = ByteArrayOutputStream().also { out ->
            DesktopSetupIpcWire.write(
                DataOutputStream(out),
                DesktopSetupIpcWire.Frame(IpcMessage.Command(method = "refreshOriginalStatus")),
            )
        }.toByteArray()
        val listenerClosed = AtomicBoolean(false)
        val served = AtomicBoolean(false)
        val failureObserved = CountDownLatch(1)
        val serverWithLatch = DesktopSetupIpcServer(
            controller = controller,
            documents = DesktopSetupIpcDocuments(),
            scope = scope,
            onUnexpectedSessionFailure = {
                unexpectedFailures += it
                failureObserved.countDown()
            },
        )
        val listener = object : DesktopSetupIpcEndpoint {
            override fun accept(): DesktopSetupIpcConnection {
                if (served.compareAndSet(false, true)) {
                    return object : DesktopSetupIpcConnection {
                        override val input: InputStream = ByteArrayInputStream(commandFrameBytes)
                        override val output: OutputStream = ByteArrayOutputStream()
                        override fun close() = Unit
                    }
                }
                while (!listenerClosed.get()) Thread.sleep(10)
                throw IOException("closed")
            }
            override fun close() { listenerClosed.set(true) }
        }
        try {
            serverWithLatch.serve(listener)
            assertTrue(failureObserved.await(5, TimeUnit.SECONDS), "Command dispatch exception was swallowed instead of reported")
            assertEquals("command-dispatch-fault-452", unexpectedFailures.single().message)
            withTimeout(5_000L) { serverWithLatch.closeAndJoin() }
        } finally {
            server.close()
            serverWithLatch.close()
            scope.cancel()
        }
    }

    @Test
    fun closeAndJoinRespectsCallerTimeoutAndRetainsOwnershipForRetryWithActivePeer(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = DesktopSetupIpcServer(StubController(), DesktopSetupIpcDocuments(), scope)
        val blockListenerClose = AtomicBoolean(true)
        val listenerCloseEntered = CountDownLatch(1)
        val releaseListenerClose = CountDownLatch(1)
        val listenerCloseSucceeded = AtomicInteger(0)
        val peerReadEntered = CountDownLatch(1)
        val peerClosed = CountDownLatch(1)
        val peerCloseCalls = AtomicInteger(0)
        val servedPeer = AtomicBoolean(false)

        val peerConnection = object : DesktopSetupIpcConnection {
            override val input: InputStream = object : InputStream() {
                override fun read(): Int {
                    peerReadEntered.countDown()
                    // Simulate a blocking OS handle read that only unblocks when peer.close() runs.
                    while (peerClosed.count > 0) {
                        try {
                            peerClosed.await(50, TimeUnit.MILLISECONDS)
                        } catch (_: InterruptedException) {
                            // Native blocking I/O on a peer pipe/socket ignores coroutine cancellation until closed.
                        }
                    }
                    throw IOException("peer closed")
                }
            }
            override val output: OutputStream = ByteArrayOutputStream()
            override fun close() {
                peerCloseCalls.incrementAndGet()
                peerClosed.countDown()
            }
        }
        val listener = object : DesktopSetupIpcEndpoint {
            override fun accept(): DesktopSetupIpcConnection {
                if (servedPeer.compareAndSet(false, true)) return peerConnection
                releaseListenerClose.await(10, TimeUnit.SECONDS)
                throw IOException("listener closed")
            }
            override fun close() {
                listenerCloseEntered.countDown()
                if (blockListenerClose.get()) {
                    releaseListenerClose.await(10, TimeUnit.SECONDS)
                }
                listenerCloseSucceeded.incrementAndGet()
            }
        }
        try {
            server.serve(listener)
            assertTrue(peerReadEntered.await(5, TimeUnit.SECONDS), "Active peer must enter blocking session read")

            // First closeAndJoin times out while listener.close() is blocked; active peer & worker stay alive.
            val firstStop = kotlin.runCatching {
                withTimeout(250L) { server.closeAndJoin() }
            }
            assertTrue(
                firstStop.exceptionOrNull() is kotlinx.coroutines.TimeoutCancellationException,
                "Expected TimeoutCancellationException when endpoint.close() blocks, got: ${firstStop.exceptionOrNull()}",
            )
            assertTrue(listenerCloseEntered.await(2, TimeUnit.SECONDS))
            assertEquals(0, peerCloseCalls.get(), "Active peer must not be silently dropped when first closeAndJoin timed out")

            // Unblock listener close and call closeAndJoin() a SECOND time: it must still own and close
            // the listener, close the active peer connection, and join the worker to completion.
            blockListenerClose.set(false)
            releaseListenerClose.countDown()
            withTimeout(5_000L) { server.closeAndJoin() }

            assertTrue(listenerCloseSucceeded.get() >= 1, "Second closeAndJoin must complete listener.close()")
            assertTrue(peerCloseCalls.get() >= 1, "Second closeAndJoin must still close the retained active peer")
            assertEquals(0L, peerClosed.count, "Active peer close latch must be released")
            assertEquals(0, server.activeServerChildCountForTesting(), "Worker job must be fully joined")
        } finally {
            blockListenerClose.set(false)
            releaseListenerClose.countDown()
            peerClosed.countDown()
            server.close()
            scope.cancel()
        }
    }

    @Test
    fun lateAcceptedPeerWithFailingCloseRemainsRetainedUntilRetrySucceeds(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = DesktopSetupIpcServer(StubController(), DesktopSetupIpcDocuments(), scope)
        val acceptEntered = CountDownLatch(1)
        val releaseAcceptOnListenerClose = CountDownLatch(1)
        val failLatePeerClose = AtomicBoolean(true)
        val latePeerCloseAttempts = AtomicInteger(0)
        val latePeerClosedCleanly = AtomicBoolean(false)

        val latePeer = object : DesktopSetupIpcConnection {
            override val input: InputStream = ByteArrayInputStream(ByteArray(0))
            override val output: OutputStream = ByteArrayOutputStream()
            override fun close() {
                latePeerCloseAttempts.incrementAndGet()
                if (failLatePeerClose.get()) {
                    throw IOException("simulated-late-accepted-pipe-close-failure")
                }
                latePeerClosedCleanly.set(true)
            }
        }
        val listener = object : DesktopSetupIpcEndpoint {
            override fun accept(): DesktopSetupIpcConnection {
                acceptEntered.countDown()
                // Simulate a native blocking accept (e.g. Win32 ConnectNamedPipe) that ignores JVM
                // thread interrupts and returns a connected peer right after listener.close() fires.
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                while (releaseAcceptOnListenerClose.count > 0 && System.nanoTime() < deadline) {
                    try {
                        releaseAcceptOnListenerClose.await(50, TimeUnit.MILLISECONDS)
                    } catch (_: InterruptedException) {
                        // Native accept is not interrupted by JVM Thread.interrupt(); keep waiting for close().
                    }
                }
                return latePeer
            }
            override fun close() {
                releaseAcceptOnListenerClose.countDown()
            }
        }
        try {
            server.serve(listener)
            assertTrue(acceptEntered.await(5, TimeUnit.SECONDS))

            // First closeAndJoin triggers listener.close(), accept() returns latePeer after closing=true,
            // close fails -> closeAndJoin MUST fail and retain latePeer.
            val firstError = assertFailsWith<IOException> {
                withTimeout(5_000L) { server.closeAndJoin() }
            }
            assertTrue(
                generateSequence<Throwable>(firstError) { it.cause }.any {
                    it.message == "simulated-late-accepted-pipe-close-failure"
                },
                "Expected late-accepted peer close failure to propagate, got: $firstError",
            )
            assertFalse(latePeerClosedCleanly.get())
            assertTrue(latePeerCloseAttempts.get() >= 1, "closeAndJoin must have attempted to close the late-accepted peer")

            // Retry closeAndJoin() once the transient native close error clears -> retained peer closes cleanly.
            failLatePeerClose.set(false)
            withTimeout(5_000L) { server.closeAndJoin() }
            assertTrue(latePeerClosedCleanly.get(), "Second closeAndJoin must close the retained late-accepted peer")
        } finally {
            failLatePeerClose.set(false)
            releaseAcceptOnListenerClose.countDown()
            server.close()
            scope.cancel()
        }
    }

    @Test
    fun lanPairingCourierCommandsAndViewRoundTripOverDesktopSetupIpc(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val recorded = CopyOnWriteArrayList<String>()
        val commandsDone = CountDownLatch(7)
        val reviewId = DomainId.random()
        val invite = LocalLanPairingInviteV1(
            scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random()),
            hostAddress = "192.168.137.20",
            hostPort = 41234,
            pairingToken = "0123456789abcdef0123456789abcdef",
        )
        val expectedCourier = LocalLanPairingCourierView(
            active = true,
            invite = invite,
            identityReceivedOnLan = true,
            challengePublishedOnLan = true,
            possessionReceivedOnLan = false,
            approvedMasterPublishedOnLan = false,
            statusMessage = LocalText("LAN pairing active", "الاقتران عبر الشبكة نشط"),
            statusCaution = false,
        )
        val controller = object : StubController() {
            override fun startLanPairingCourier(bindAddress: String) {
                recorded += "startLanPairingCourier:$bindAddress"
                mutableState.value = LocalSetupView(
                    phase = LocalSetupPhase.FRESH_DEVICE_PAIRING,
                    locked = false,
                    freshDevicePairing = LocalSetupFreshDevicePairingView(
                        reviewId = reviewId,
                        role = LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER,
                        stage = LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_IMPORT,
                        lanCourier = expectedCourier,
                    ),
                )
                commandsDone.countDown()
            }
            override fun receiveFreshDeviceIdentityFromLan(reviewId: DomainId) {
                recorded += "receiveFreshDeviceIdentityFromLan:${reviewId.value}"; commandsDone.countDown()
            }
            override fun publishFreshDeviceChallengeToLan(reviewId: DomainId) {
                recorded += "publishFreshDeviceChallengeToLan:${reviewId.value}"; commandsDone.countDown()
            }
            override fun receiveFreshDevicePossessionFromLan(reviewId: DomainId) {
                recorded += "receiveFreshDevicePossessionFromLan:${reviewId.value}"; commandsDone.countDown()
            }
            override fun publishApprovedPairingMasterToLan(reviewId: DomainId) {
                recorded += "publishApprovedPairingMasterToLan:${reviewId.value}"; commandsDone.countDown()
            }
            override fun stopLanPairingCourier() {
                recorded += "stopLanPairingCourier"; commandsDone.countDown()
            }
            override fun reopenOperationalMasterForLanHost() {
                recorded += "reopenOperationalMasterForLanHost"; commandsDone.countDown()
            }
        }

        val c2sIn = PipedInputStream(65536)
        val c2sOut = PipedOutputStream(c2sIn)
        val s2cIn = PipedInputStream(65536)
        val s2cOut = PipedOutputStream(s2cIn)
        val serverPeer = object : DesktopSetupIpcConnection {
            override val input: InputStream = c2sIn
            override val output: OutputStream = s2cOut
            override fun close() {
                runCatching { c2sIn.close() }
                runCatching { s2cOut.close() }
            }
        }
        val clientPeer = object : DesktopSetupIpcConnection {
            override val input: InputStream = s2cIn
            override val output: OutputStream = c2sOut
            override fun close() {
                runCatching { s2cIn.close() }
                runCatching { c2sOut.close() }
            }
        }
        val served = AtomicBoolean(false)
        val listenerClosed = CountDownLatch(1)
        val endpoint = object : DesktopSetupIpcEndpoint {
            override fun accept(): DesktopSetupIpcConnection {
                if (served.compareAndSet(false, true)) return serverPeer
                listenerClosed.await(5, TimeUnit.SECONDS)
                throw IOException("closed")
            }
            override fun close() { listenerClosed.countDown() }
        }
        val server = DesktopSetupIpcServer(controller, DesktopSetupIpcDocuments(), scope)
        var remote: DesktopRemoteSetupController? = null
        try {
            server.serve(endpoint)
            val client = DesktopRemoteSetupController.connectForTesting(clientPeer, null, scope)
            remote = client
            client.startLanPairingCourier("192.168.137.20")
            withTimeout(5_000L) {
                while (client.state.value.freshDevicePairing?.lanCourier != expectedCourier) {
                    kotlinx.coroutines.delay(20L)
                }
            }
            assertEquals(expectedCourier, client.state.value.freshDevicePairing?.lanCourier)

            client.receiveFreshDeviceIdentityFromLan(reviewId)
            client.publishFreshDeviceChallengeToLan(reviewId)
            client.receiveFreshDevicePossessionFromLan(reviewId)
            client.publishApprovedPairingMasterToLan(reviewId)
            client.stopLanPairingCourier()
            client.reopenOperationalMasterForLanHost()
            assertTrue(commandsDone.await(5, TimeUnit.SECONDS), "Not all LAN pairing IPC commands arrived: $recorded")
            assertEquals(
                listOf(
                    "startLanPairingCourier:192.168.137.20",
                    "receiveFreshDeviceIdentityFromLan:${reviewId.value}",
                    "publishFreshDeviceChallengeToLan:${reviewId.value}",
                    "receiveFreshDevicePossessionFromLan:${reviewId.value}",
                    "publishApprovedPairingMasterToLan:${reviewId.value}",
                    "stopLanPairingCourier",
                    "reopenOperationalMasterForLanHost",
                ),
                recorded.toList(),
            )
        } finally {
            runCatching { remote?.close() }
            withTimeout(5_000L) { server.closeAndJoin() }
            scope.cancel()
        }
    }

    @Test
    fun ipcViewRoundTripsQuickStoreProgressStepMonotonically() {
        for (step in listOf(null, 0, 1, 2, 3, 4)) {
            val original = LocalSetupView(
                phase = LocalSetupPhase.NEW_COMPANY_DETAILS,
                quickStoreProgressStep = step,
            )
            val wire = ByteArrayOutputStream()
            DesktopSetupIpcWire.write(DataOutputStream(wire), DesktopSetupIpcWire.Frame(IpcMessage.View(IpcView.of(original))))
            val decoded = DesktopSetupIpcWire.read(DataInputStream(ByteArrayInputStream(wire.toByteArray())))
            val view = (decoded.message as IpcMessage.View).view.value()
            assertEquals(step, view.quickStoreProgressStep, "Desktop IPC wire must preserve quickStoreProgressStep=$step")
        }
    }
}
