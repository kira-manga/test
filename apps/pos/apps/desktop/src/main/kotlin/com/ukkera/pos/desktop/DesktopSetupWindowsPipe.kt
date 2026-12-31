package com.ukkera.pos.desktop

import com.ukkera.pos.security.LocalTrainingCompositionSlot

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcConnection
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcEndpoint
import com.ukkera.pos.diagnostics.PosDiag
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantReadWriteLock

/**
 * Windows setup-console transport between the packaged UI and the packaged Master service.
 * The service owns the pipe name from its first instance (FILE_FLAG_FIRST_PIPE_INSTANCE) and keeps
 * a next instance pending so the name is never released; remote clients are rejected; the protected
 * DACL grants ordinary packaged Users data read/write, read-attributes and synchronization, conditioned on
 * this exact OS-issued package identity. Service/administrator ownership rights remain separate.
 * Both ends verify that the
 * peer process carries this package's family name, so neither a squatting server nor a foreign
 * client is ever spoken to. The client requests SECURITY_IDENTIFICATION only (no impersonation).
 */
internal object DesktopSetupWindowsPipe {
    val NAME: String
        get() = "\\\\.\\pipe\\${DesktopWindowsServiceIdentity.current().serviceName}.setup"

    fun listen(expectedClientFamily: String, slot: LocalTrainingCompositionSlot? = null): DesktopSetupIpcEndpoint =
        Endpoint(expectedClientFamily, NAME + desktopMasterConsoleSuffix(slot))

    fun connect(expectedServerFamily: String, slot: LocalTrainingCompositionSlot? = null): DesktopSetupIpcConnection {
        DesktopWindowsConsolePeerAccess.grantUi(expectedServerFamily)
        val raw = Win.kernel.CreateFileW(WString(NAME + desktopMasterConsoleSuffix(slot)), DesktopMasterConsoleAccess.CLIENT_ACCESS, 0, null, OPEN_EXISTING,
            FILE_FLAG_OVERLAPPED or SECURITY_SQOS_PRESENT or SECURITY_IDENTIFICATION, null)
        if (invalid(raw)) throw ConnectFailure(Native.getLastError())
        val handle = PipeHandle(raw!!)
        try {
            val pid = IntByReference()
            if (Win.kernel.GetNamedPipeServerProcessId(raw, pid) == 0)
                throw PeerFailure(PeerStep.PIPE_SERVER_PID, Native.getLastError())
            if (observedPackageFamily(pid.value) != expectedServerFamily)
                throw PeerFailure(PeerStep.PACKAGE_MISMATCH, 0)
        } catch (failure: Throwable) { handle.close(); throw failure }
        return PipeConnection(handle)
    }

    /** Fixed Win32 outcome only; callers never need an exception message or peer data. */
    internal class ConnectFailure(val nativeCode: Int) : IOException("The Master setup console is unavailable")
    internal enum class PeerStep { PIPE_SERVER_PID, PIPE_CLIENT_PID, PROCESS_OPEN, TOKEN_OPEN, PACKAGE_QUERY, PACKAGE_MISMATCH }
    internal class PeerFailure(val step: PeerStep, val nativeCode: Int) : IOException("The Master peer cannot be verified")

    /** Test-runner observation of the actual Win32 wrapper's granted access, not a grant. */
    internal fun createdFileAccessForProbe(expectedServerFamily: String): Int {
        DesktopWindowsConsolePeerAccess.grantUi(expectedServerFamily)
        val raw = Win.kernel.CreateFileW(WString(NAME), 0x00100003, 0, null, OPEN_EXISTING,
            FILE_FLAG_OVERLAPPED or SECURITY_SQOS_PRESENT or SECURITY_IDENTIFICATION, null)
        if (invalid(raw)) throw ConnectFailure(Native.getLastError())
        try {
            val pid = IntByReference()
            if (Win.kernel.GetNamedPipeServerProcessId(raw!!, pid) == 0)
                throw PeerFailure(PeerStep.PIPE_SERVER_PID, Native.getLastError())
            if (observedPackageFamily(pid.value) != expectedServerFamily)
                throw PeerFailure(PeerStep.PACKAGE_MISMATCH, 0)
            Memory(16).use { io -> Memory(4).use { access ->
                check(Win.ntdll.NtQueryInformationFile(raw, io, access, 4, 8) == 0)
                return access.getInt(0)
            } }
        } finally { Win.kernel.CloseHandle(raw) }
    }

    /** Actual installed ordinary-token checks on the verified service process. */
    internal fun verifyPeerProcessRightsForProbe(connection: DesktopSetupIpcConnection, expected: String) {
        val actual = connection as? PipeConnection ?: error("No native pipe")
        actual.withNativeHandle { raw ->
            val pid = IntByReference()
            check(Win.kernel.GetNamedPipeServerProcessId(raw, pid) != 0)
            check(observedPackageFamily(pid.value) == expected)
            val observed = Win.kernel.OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid.value)
            check(!invalid(observed))
            try {
                val token = PointerByReference()
                check(Win.advapi.OpenProcessToken(observed, DesktopWindowsConsolePeerAccess.TOKEN_QUERY, token) != 0)
                Win.kernel.CloseHandle(token.value)
                // Reading package claims cannot lend the service token or modify its authority.
                for (access in listOf(0x1, 0x2, 0x4, 0x10, 0x20, 0x40, 0x80, 0x100, 0x40000, 0x80000)) {
                    val forbidden = PointerByReference()
                    if (Win.advapi.OpenProcessToken(observed, access, forbidden) != 0) {
                        Win.kernel.CloseHandle(forbidden.value); error("Unexpected token control access")
                    }
                    check(Native.getLastError() == 5)
                }
            } finally { Win.kernel.CloseHandle(observed) }
            for (access in listOf(0x1, 0x8, 0x10, 0x20, 0x40, 0x200, 0x400, 0x40000, 0x80000)) {
                val process = Win.kernel.OpenProcess(access, 0, pid.value)
                if (!invalid(process)) { Win.kernel.CloseHandle(process); error("Unexpected process control access") }
                check(Native.getLastError() == 5)
            }
        }
    }

    /** Failure-only native observation; never changes a descriptor or grants access. */
    internal fun integrityLabelForProbe(expectedServerFamily: String): String {
        val raw = Win.kernel.CreateFileW(WString(NAME), 0x00020000, 0, null, OPEN_EXISTING,
            FILE_FLAG_OVERLAPPED or SECURITY_SQOS_PRESENT or SECURITY_IDENTIFICATION, null)
        if (invalid(raw)) return "OPEN_REFUSED_${Native.getLastError().takeIf { it in 0..65535 } ?: -1}"
        try {
            val pid = IntByReference()
            if (Win.kernel.GetNamedPipeServerProcessId(raw!!, pid) == 0 || packageFamily(pid.value) != expectedServerFamily)
                return "UNVERIFIED_PEER"
            Memory(8192).use { sd ->
                val used = IntByReference()
                if (Win.advapi.GetKernelObjectSecurity(raw, 0x10, sd, sd.size().toInt(), used) == 0)
                    return "UNAVAILABLE"
                val present = IntByReference(); val defaulted = IntByReference(); val sacl = PointerByReference()
                if (Win.advapi.GetSecurityDescriptorSacl(sd, present, sacl, defaulted) == 0) return "UNAVAILABLE"
                if (present.value == 0 || sacl.value == null) return "UNLABELED"
                val acl = sacl.value
                val count = acl.getShort(4).toInt() and 0xffff
                if (count !in 0..16) return "UNAVAILABLE"
                for (i in 0 until count) {
                    val ace = PointerByReference()
                    if (Win.advapi.GetAce(acl, i, ace) == 0) return "UNAVAILABLE"
                    val actual = ace.value
                    if ((actual.getByte(0).toInt() and 0xff) == 17) {
                        val size = actual.getShort(2).toInt() and 0xffff
                        val subAuthorities = actual.getByte(9).toInt() and 0xff
                        if (subAuthorities !in 1..15 || size < 16 + 4 * subAuthorities) return "UNAVAILABLE"
                        return DesktopWindowsConsoleProbeAccess.integrityName(actual.getInt(16L + 4L * (subAuthorities - 1)))
                    }
                }
                return "UNLABELED"
            }
        } finally { Win.kernel.CloseHandle(raw) }
    }

    internal class WindowsPipeEndpointLifecycle<H : AutoCloseable>(
        private val createHandle: (first: Boolean) -> H,
        private val connectServer: (H) -> Unit,
        private val verifyPeer: (H) -> Unit,
        private val wrapConnection: (H) -> DesktopSetupIpcConnection,
        private val freeDescriptor: () -> Unit,
        private val onPeerRefusal: (PeerFailure) -> Unit = {},
    ) : DesktopSetupIpcEndpoint {
        private var closed = false
        private var pending: H?
        private val unclosedHandles = LinkedHashSet<H>()
        @Volatile private var closing = false
        private var descriptorFreed = false

        init {
            pending = try {
                createHandle(true)
            } catch (failure: Throwable) {
                freeDescriptor()
                descriptorFreed = true
                throw failure
            }
        }

        internal fun retainedUnclosedCountForTesting(): Int = synchronized(this) {
            unclosedHandles.size + (if (pending != null) 1 else 0)
        }

        internal fun isDescriptorFreedForTesting(): Boolean = synchronized(this) { descriptorFreed }

        override fun accept(): DesktopSetupIpcConnection {
            while (true) {
                val current = synchronized(this) {
                    if (closing || closed) throw IOException("closed")
                    pending ?: createHandle(false).also { pending = it }
                }
                try {
                    connectServer(current)
                } catch (connectFailure: Throwable) {
                    // Detach and close the failed pipe instance so a poisoned handle can never
                    // trap DesktopSetupIpcServer.serve() in a zero-backoff spin loop.
                    synchronized(this) {
                        if (pending === current) pending = null
                        unclosedHandles.add(current)
                    }
                    try {
                        current.close()
                        synchronized(this) { unclosedHandles.remove(current) }
                    } catch (closeFailure: Throwable) {
                        connectFailure.addSuppressed(closeFailure)
                    }
                    throw connectFailure
                }
                val shouldCloseImmediately = synchronized(this) {
                    if (pending === current) pending = null
                    unclosedHandles.add(current)
                    if (closing || closed) {
                        true
                    } else {
                        // Keep the name owned while this peer is served.
                        pending = runCatching { createHandle(false) }.getOrNull()
                        false
                    }
                }
                if (shouldCloseImmediately) {
                    try {
                        current.close()
                        synchronized(this) { unclosedHandles.remove(current) }
                    } catch (closeFailure: Throwable) {
                        // Keep handle in unclosedHandles so close() retries and prevents false Confirmed stop.
                        throw IOException("closed", closeFailure)
                    }
                    throw IOException("closed")
                }
                val failure = runCatching { verifyPeer(current) }.exceptionOrNull()
                if (failure == null) {
                    val handedOff = synchronized(this) {
                        if (closing || closed) {
                            false
                        } else {
                            unclosedHandles.remove(current)
                            true
                        }
                    }
                    if (handedOff) return wrapConnection(current)
                    try {
                        current.close()
                        synchronized(this) { unclosedHandles.remove(current) }
                    } catch (closeFailure: Throwable) {
                        throw IOException("closed", closeFailure)
                    }
                    throw IOException("closed")
                }
                if (failure is PeerFailure) onPeerRefusal(failure)
                try {
                    current.close()
                    synchronized(this) { unclosedHandles.remove(current) }
                } catch (closeFailure: Throwable) {
                    // Retain ownership of the unclosed rejected handle so close() retries it and fails closed.
                    throw closeFailure
                }
            }
        }

        override fun close() {
            val targets = synchronized(this) {
                if (closed) return
                closing = true
                val list = LinkedHashSet<H>()
                pending?.let { list.add(it) }
                list.addAll(unclosedHandles)
                list.toList()
            }
            val closeErrors = mutableListOf<Throwable>()
            for (handle in targets) {
                try {
                    handle.close()
                    synchronized(this) {
                        if (pending === handle) pending = null
                        unclosedHandles.remove(handle)
                    }
                } catch (failure: Throwable) {
                    closeErrors += failure
                }
            }
            synchronized(this) {
                if (closeErrors.isEmpty() && pending == null && unclosedHandles.isEmpty()) {
                    if (!descriptorFreed) {
                        freeDescriptor()
                        descriptorFreed = true
                    }
                    closed = true
                }
            }
            if (closeErrors.isNotEmpty()) {
                val summary = IOException(
                    "Windows setup pipe endpoint close failed (${closeErrors.size})",
                    closeErrors.first(),
                )
                closeErrors.drop(1).forEach(summary::addSuppressed)
                throw summary
            }
        }
    }

    private class Endpoint(private val expectedClient: String, private val name: String) : DesktopSetupIpcEndpoint {
        private val descriptor: Pointer
        private val attributes = Memory(24)
        private val lifecycle: WindowsPipeEndpointLifecycle<PipeHandle>

        init {
            val sd = PointerByReference()
            check(Win.advapi.ConvertStringSecurityDescriptorToSecurityDescriptorW(
                WString(DesktopMasterConsoleAccess.descriptor(expectedClient)), 1, sd, null) != 0) {
                "Cannot build the setup console security descriptor"
            }
            descriptor = sd.value
            attributes.clear(); attributes.setInt(0, 24); attributes.setPointer(8, descriptor); attributes.setInt(16, 0)
            lifecycle = WindowsPipeEndpointLifecycle(
                createHandle = ::create,
                connectServer = { it.connectServer() },
                verifyPeer = ::verifyClientPeer,
                wrapConnection = ::PipeConnection,
                freeDescriptor = {
                    runCatching { attributes.close() }
                    Win.kernel.LocalFree(descriptor)
                },
                onPeerRefusal = ::recordPeerRefusalForProbe,
            )
        }

        private fun create(first: Boolean): PipeHandle {
            val mode = PIPE_ACCESS_DUPLEX or FILE_FLAG_OVERLAPPED or (if (first) FILE_FLAG_FIRST_PIPE_INSTANCE else 0)
            var lastErr = 0
            // Allow up to 10s (40 x 250ms) on FIRST_PIPE_INSTANCE so a rapid Windows SCM service
            // restart never fails with ERROR_ACCESS_DENIED (5) while a prior UI client handle drains.
            val maxAttempts = if (first) 40 else 1
            for (attempt in 1..maxAttempts) {
                val raw = Win.kernel.CreateNamedPipeW(WString(name), mode, PIPE_REJECT_REMOTE_CLIENTS, 2, 65536, 65536, 0, attributes)
                if (!invalid(raw)) return PipeHandle(raw!!)
                lastErr = Native.getLastError()
                if (first && lastErr == 5 && attempt < maxAttempts) {
                    if (attempt == 1 || attempt % 8 == 0) {
                        PosDiag.warn(
                            component = "win.pipe",
                            event = "first_instance_retry",
                            fields = mapOf("attempt" to attempt.toString(), "win32" to lastErr.toString()),
                        )
                    }
                    try { Thread.sleep(250L) } catch (_: InterruptedException) { Thread.currentThread().interrupt(); break }
                } else {
                    break
                }
            }
            PosDiag.error(
                component = "win.pipe",
                event = "create_pipe_failed",
                fields = mapOf("first" to first.toString(), "win32" to lastErr.toString()),
            )
            throw IOException("Cannot own the setup console pipe ($lastErr)")
        }

        private fun verifyClientPeer(current: PipeHandle) {
            val pid = IntByReference()
            val observed = current.use { raw ->
                val result = Win.kernel.GetNamedPipeClientProcessId(raw, pid)
                result to (if (result == 0) Native.getLastError() else 0)
            }
            if (observed.first == 0) throw PeerFailure(PeerStep.PIPE_CLIENT_PID, observed.second)
            if (observedPackageFamily(pid.value) != expectedClient)
                throw PeerFailure(PeerStep.PACKAGE_MISMATCH, 0)
        }

        override fun accept(): DesktopSetupIpcConnection = lifecycle.accept()
        override fun close() = lifecycle.close()
    }

    /**
     * One overlapped handle. Operations run under a shared lock; [close] cancels outstanding I/O and
     * waits within a bounded deadline for those operations to leave before closing, so a handle value
     * is never reused under them and close failures remain observable/retryable.
     */
    internal class PipeHandle(
        private val raw: Pointer,
        private val closeTimeoutMillis: Long = DEFAULT_CLOSE_TIMEOUT_MILLIS,
        private val cancelIo: (Pointer) -> Int = { handle -> Win.kernel.CancelIoEx(handle, null) },
        private val closeHandle: (Pointer) -> Int = { handle -> Win.kernel.CloseHandle(handle) },
        private val lastError: () -> Int = { Native.getLastError() },
    ) : AutoCloseable {
        private val lock = ReentrantReadWriteLock()
        @Volatile private var closing = false
        @Volatile private var closed = false

        fun <T> use(block: (Pointer) -> T): T {
            lock.readLock().lock()
            try {
                if (closing || closed) throw IOException("closed")
                return block(raw)
            } finally { lock.readLock().unlock() }
        }

        /** Runs one overlapped operation to completion; returns the transferred count or -1 at end of pipe. */
        fun overlapped(start: (Pointer, Pointer) -> Int, acceptedError: Int = 0): Int = use { handle ->
            val event = Win.kernel.CreateEventW(null, 1, 0, null)
            if (invalid(event)) throw IOException("Cannot create an I/O event")
            val ov = Memory(32)
            var ioPending = false
            try {
                ov.clear(); ov.setPointer(24, event)
                if (start(handle, ov) == 0) {
                    when (val error = Native.getLastError()) {
                        ERROR_IO_PENDING -> ioPending = true
                        acceptedError -> return@use 0
                        ERROR_BROKEN_PIPE, ERROR_NO_DATA -> return@use -1
                        else -> throw IOException("Setup console I/O failed ($error)")
                    }
                }
                val done = IntByReference()
                val ok = Win.kernel.GetOverlappedResult(handle, ov, done, 1)
                ioPending = false
                if (ok == 0) {
                    when (val error = Native.getLastError()) {
                        ERROR_BROKEN_PIPE, ERROR_NO_DATA -> return@use -1
                        else -> throw IOException("Setup console I/O failed ($error)")
                    }
                }
                done.value
            } finally {
                if (ioPending) {
                    // Cancel and drain pending overlapped I/O before freeing `ov` / `event` so the
                    // kernel never writes into freed native memory.
                    Win.kernel.CancelIoEx(handle, ov)
                    Win.kernel.GetOverlappedResult(handle, ov, IntByReference(), 1)
                }
                Win.kernel.CloseHandle(event)
                ov.close()
            }
        }

        fun connectServer() {
            overlapped({ handle, ov -> Win.kernel.ConnectNamedPipe(handle, ov) }, acceptedError = ERROR_PIPE_CONNECTED)
        }

        override fun close() {
            if (closed) return
            closing = true
            val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(closeTimeoutMillis.coerceAtLeast(1L))
            var acquired = false
            while (!acquired) {
                val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime())
                if (remainingMs <= 0L) {
                    throw IOException("Timed out after ${closeTimeoutMillis}ms waiting to close Windows setup pipe handle")
                }
                val stepMs = minOf(50L, remainingMs)
                try {
                    acquired = lock.writeLock().tryLock(stepMs, TimeUnit.MILLISECONDS)
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("Interrupted waiting to close Windows setup pipe handle", interrupted)
                }
                if (!acquired) cancelIo(raw)
            }
            try {
                if (closed) return
                if (closeHandle(raw) == 0) {
                    throw IOException("CloseHandle failed for Windows setup pipe (${lastError()})")
                }
                closed = true
            } finally {
                lock.writeLock().unlock()
            }
        }

        companion object {
            const val DEFAULT_CLOSE_TIMEOUT_MILLIS: Long = 2_000L
        }
    }

    internal class PipeConnection(private val handle: PipeHandle) : DesktopSetupIpcConnection {
        fun <T> withNativeHandle(block: (Pointer) -> T): T = handle.use(block)
        private val readBuffer = Memory(65536)
        private val writeBuffer = Memory(65536)
        @Volatile private var closed = false
        private var readFreed = false
        private var writeFreed = false

        override val input: InputStream = object : InputStream() {
            override fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                synchronized(readBuffer) {
                    if (closed || readFreed) throw IOException("closed")
                    val count = minOf(len, readBuffer.size().toInt())
                    val read = handle.overlapped({ h, ov -> Win.kernel.ReadFile(h, readBuffer, count, null, ov) })
                    if (read <= 0) {
                        if (!readFreed) readBuffer.clear()
                        return -1
                    }
                    readBuffer.read(0, b, off, read)
                    readBuffer.clear(read.toLong())
                    return read
                }
            }
            override fun close() = this@PipeConnection.close()
        }

        override val output: OutputStream = object : OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int) = synchronized(writeBuffer) {
                if (closed || writeFreed) throw IOException("closed")
                var offset = off
                var remaining = len
                try {
                    while (remaining > 0) {
                        if (closed || writeFreed) throw IOException("closed")
                        val count = minOf(remaining, writeBuffer.size().toInt())
                        writeBuffer.write(0, b, offset, count)
                        val written = handle.overlapped({ h, ov -> Win.kernel.WriteFile(h, writeBuffer, count, null, ov) })
                        if (written <= 0) throw IOException("closed")
                        offset += written; remaining -= written
                    }
                } finally {
                    if (!writeFreed) writeBuffer.clear()
                }
            }
            override fun close() = this@PipeConnection.close()
        }

        override fun close() {
            closed = true
            // Only free native JNA buffers AFTER handle.close() confirms all overlapped I/O exited.
            // If handle.close() times out or throws while I/O still holds readBuffer/writeBuffer,
            // do not deadlock on their monitors or free memory still referenced by the kernel.
            handle.close()
            synchronized(readBuffer) {
                if (!readFreed) {
                    readFreed = true
                    runCatching { readBuffer.clear(); readBuffer.close() }
                }
            }
            synchronized(writeBuffer) {
                if (!writeFreed) {
                    writeFreed = true
                    runCatching { writeBuffer.clear(); writeBuffer.close() }
                }
            }
        }
    }

    private fun recordPeerRefusalForProbe(failure: PeerFailure) {
        runCatching {
            DesktopWindowsService.writeVerifiedTestProbeFile(
                DesktopWindowsServiceIdentity.current(),
                "service-peer-refusal.txt",
                "REFUSED step=${failure.step.name} win32=${failure.nativeCode.takeIf { it in 0..65535 } ?: -1}\n",
            )
        }
    }

    private fun packageFamily(pid: Int): String? = runCatching { observedPackageFamily(pid) }.getOrNull()

    private fun observedPackageFamily(pid: Int): String {
        val process = Win.kernel.OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid)
        if (invalid(process)) throw PeerFailure(PeerStep.PROCESS_OPEN, Native.getLastError())
        try {
            // The native package API reads this actual process's primary-token identity.
            // Its token object has a separate QUERY DACL; no caller DATA or fallback is used.
            val length = IntByReference(65)
            val buffer = CharArray(65)
            val result = Win.kernel.GetPackageFamilyName(process, length, buffer)
            if (result != 0) throw PeerFailure(PeerStep.PACKAGE_QUERY, result)
            if (length.value !in 2..65 || buffer[length.value - 1] != '\u0000')
                throw PeerFailure(PeerStep.PACKAGE_QUERY, 13)
            return String(buffer, 0, length.value - 1)
        } finally { Win.kernel.CloseHandle(process) }
    }

    private fun invalid(handle: Pointer?): Boolean = handle == null || Pointer.nativeValue(handle) == -1L

    private const val OPEN_EXISTING = 3
    private const val FILE_FLAG_OVERLAPPED = 0x40000000
    private const val SECURITY_SQOS_PRESENT = 0x00100000
    private const val SECURITY_IDENTIFICATION = 0x00010000
    private const val PIPE_ACCESS_DUPLEX = 3
    private const val FILE_FLAG_FIRST_PIPE_INSTANCE = 0x00080000
    private const val PIPE_REJECT_REMOTE_CLIENTS = 8
    private const val PROCESS_QUERY_LIMITED_INFORMATION = 0x1000
    private const val ERROR_IO_PENDING = 997
    private const val ERROR_PIPE_CONNECTED = 535
    private const val ERROR_BROKEN_PIPE = 109
    private const val ERROR_NO_DATA = 232

    @Suppress("FunctionName")
    private interface Kernel : StdCallLibrary {
        fun CreateNamedPipeW(name: WString, openMode: Int, pipeMode: Int, instances: Int, outSize: Int, inSize: Int,
            timeout: Int, attributes: Pointer?): Pointer?
        fun ConnectNamedPipe(handle: Pointer, overlapped: Pointer): Int
        fun CreateFileW(name: WString, access: Int, share: Int, attributes: Pointer?, disposition: Int, flags: Int, template: Pointer?): Pointer?
        fun ReadFile(handle: Pointer, buffer: Pointer, length: Int, read: Pointer?, overlapped: Pointer): Int
        fun WriteFile(handle: Pointer, buffer: Pointer, length: Int, written: Pointer?, overlapped: Pointer): Int
        fun GetOverlappedResult(handle: Pointer, overlapped: Pointer, transferred: IntByReference, wait: Int): Int
        fun CreateEventW(attributes: Pointer?, manual: Int, initial: Int, name: WString?): Pointer?
        fun CancelIoEx(handle: Pointer, overlapped: Pointer?): Int
        fun CloseHandle(handle: Pointer?): Int
        fun GetNamedPipeServerProcessId(handle: Pointer, pid: IntByReference): Int
        fun GetNamedPipeClientProcessId(handle: Pointer, pid: IntByReference): Int
        fun OpenProcess(access: Int, inherit: Int, pid: Int): Pointer?
        fun GetPackageFamilyName(process: Pointer?, length: IntByReference, name: CharArray): Int
        fun LocalFree(memory: Pointer?): Pointer?
    }

    @Suppress("FunctionName")
    private interface Advapi : StdCallLibrary {
        fun OpenProcessToken(process: Pointer?, access: Int, token: PointerByReference): Int
        fun ConvertStringSecurityDescriptorToSecurityDescriptorW(text: WString, revision: Int, descriptor: PointerByReference,
            size: Pointer?): Int
        fun GetKernelObjectSecurity(handle: Pointer, information: Int, descriptor: Pointer, capacity: Int, used: IntByReference): Int
        fun GetSecurityDescriptorSacl(descriptor: Pointer, present: IntByReference, sacl: PointerByReference, defaulted: IntByReference): Int
        fun GetAce(acl: Pointer, index: Int, ace: PointerByReference): Int
    }

    private interface Ntdll : StdCallLibrary {
        fun NtQueryInformationFile(handle: Pointer, ioStatus: Pointer, information: Pointer, length: Int, kind: Int): Int
    }

    private object Win {
        val kernel: Kernel by lazy { Native.load("kernel32", Kernel::class.java) }
        val advapi: Advapi by lazy { Native.load("advapi32", Advapi::class.java) }
        val ntdll: Ntdll by lazy { Native.load("ntdll", Ntdll::class.java) }
    }
}
