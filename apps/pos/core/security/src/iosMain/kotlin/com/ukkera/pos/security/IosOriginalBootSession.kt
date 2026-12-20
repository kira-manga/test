package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.Foundation.NSLock
import platform.darwin.sysctlbyname
import platform.posix.CLOCK_MONOTONIC_RAW
import platform.posix.EACCES
import platform.posix.ENOENT
import platform.posix.EPERM
import platform.posix.clock_gettime_nsec_np
import platform.posix.errno
import platform.posix.size_tVar

/**
 * Native restart identity and monotonic sleep-inclusive elapsed time for an original iPhone/iPad
 * owner (E3-028 / #248). Neither wall-clock time nor an integer counter is used.
 *
 * The full Darwin kernel boot UUID (`kern.bootsessionuuid`) binds prior key intents whenever the
 * running iOS environment allows reading it. On physical iOS devices where the App Sandbox denies
 * `sysctlbyname("kern.bootsessionuuid", ...)` (`EPERM` / `EACCES` / `ENOENT`) before any kernel
 * boot UUID has been observed in this process, one process-scoped CSPRNG canonical UUID is minted
 * lazily and shared across all observers in the process so cold app restarts and device reboots
 * always yield a fresh session identity without falling back to wall-clock time. Once a kernel
 * boot UUID has been observed, subsequent `sysctlbyname` failures still fail closed without
 * downgrading. `clock_gettime_nsec_np(CLOCK_MONOTONIC_RAW)` is monotonic and used only for
 * invocation-local elapsed-time checks. All observation, monotonic comparison, update, and
 * permanent retirement steps are serialized under one per-observer [NSLock] so concurrent Room
 * and journal callers cannot interleave readings and falsely retire a healthy clock (#465). Any
 * failed observation, changed boot UUID, or genuine backward tick permanently retires this
 * observer. Retained identity is DATA only and grants no namespace, key, history, or Master
 * authority.
 */
@OptIn(ExperimentalForeignApi::class)
public class IosOriginalBootSession private constructor(
    private val session: SelfOwnedIosBootSessionV1,
    private var lastNanos: ULong,
    private val bootIdReader: () -> SelfOwnedIosBootSessionV1,
    private val monotonicNanosReader: () -> ULong,
) {
    private val observationLock: NSLock = NSLock()
    private var retired: Boolean = false

    /** Retained original DATA only; currentness requires a fresh [elapsedMillis] observation. */
    public val identity: SelfOwnedIosBootSessionV1 get() = session

    public fun elapsedMillis(): Long {
        observationLock.lock()
        try {
            check(!retired) { "The iOS boot observer is retired" }
            return try {
                check(bootIdReader() == session) { "The original iOS boot session changed" }
                val nanos = monotonicNanosReader()
                check(nanos > 0uL) { "Native monotonic clock observation failed" }
                check(nanos >= lastNanos) { "Native continuous time moved backwards" }
                val millis = nanos / 1_000_000uL
                check(millis <= Long.MAX_VALUE.toULong()) { "Native elapsed time exceeds capacity" }
                check(bootIdReader() == session) { "The original iOS boot session changed during observation" }
                lastNanos = nanos
                millis.toLong()
            } catch (failure: Throwable) {
                retired = true
                throw failure
            }
        } finally {
            observationLock.unlock()
        }
    }

    override fun toString(): String = "IosOriginalBootSession([REDACTED])"

    internal sealed interface SysctlBootUuidRead {
        data class Value(val uuid: String) : SysctlBootUuidRead
        data class Failed(val errorCode: Int) : SysctlBootUuidRead
    }

    internal class BootIdResolutionState {
        private val lock: NSLock = NSLock()
        private var kernelBootUuidObserved: Boolean = false
        private var processFallbackBootSession: SelfOwnedIosBootSessionV1? = null

        fun resolve(
            sysctlReader: () -> SysctlBootUuidRead,
            fallbackUuidGenerator: () -> String,
        ): SelfOwnedIosBootSessionV1 {
            lock.lock()
            try {
                return when (val read = sysctlReader()) {
                    is SysctlBootUuidRead.Value -> {
                        val observed = SelfOwnedIosBootSessionV1(read.uuid.trim().lowercase())
                        check(processFallbackBootSession == null) {
                            "Unexpected kern.bootsessionuuid availability after process-scoped fallback"
                        }
                        kernelBootUuidObserved = true
                        observed
                    }
                    is SysctlBootUuidRead.Failed -> {
                        check(!kernelBootUuidObserved) {
                            "Failed to read kern.bootsessionuuid after prior kernel observation (errno=${read.errorCode})"
                        }
                        check(isSandboxDeniedBootUuidErrno(read.errorCode)) {
                            "Failed to read kern.bootsessionuuid (errno=${read.errorCode})"
                        }
                        processFallbackBootSession ?: SelfOwnedIosBootSessionV1(
                            fallbackUuidGenerator().trim().lowercase(),
                        ).also { minted ->
                            processFallbackBootSession = minted
                        }
                    }
                }
            } finally {
                lock.unlock()
            }
        }

        private fun isSandboxDeniedBootUuidErrno(errorCode: Int): Boolean =
            errorCode == EPERM || errorCode == EACCES || errorCode == ENOENT
    }

    public companion object {
        private val processBootIdState: BootIdResolutionState = BootIdResolutionState()

        public fun observe(): IosOriginalBootSession =
            observeWith(::readBootId, ::readMonotonicNanos)

        internal fun observeWith(
            bootIdReader: () -> SelfOwnedIosBootSessionV1,
            monotonicNanosReader: () -> ULong,
        ): IosOriginalBootSession {
            val boot = bootIdReader()
            val nanos = monotonicNanosReader()
            check(nanos > 0uL) { "Native monotonic clock observation failed" }
            check(bootIdReader() == boot) { "Native boot identity changed during observation" }
            return IosOriginalBootSession(boot, nanos, bootIdReader, monotonicNanosReader).also {
                it.elapsedMillis()
            }
        }

        private fun readMonotonicNanos(): ULong {
            val nanos = clock_gettime_nsec_np(CLOCK_MONOTONIC_RAW.toUInt())
            check(nanos > 0uL) { "Native monotonic clock observation failed" }
            return nanos
        }

        private fun readBootId(): SelfOwnedIosBootSessionV1 =
            processBootIdState.resolve(::readSysctlBootUuid) { DomainId.random().value }

        private fun readSysctlBootUuid(): SysctlBootUuidRead = memScoped {
            val buffer = ByteArray(64)
            val size = alloc<size_tVar>()
            size.value = buffer.size.convert()
            var readErrno = 0
            val rc = buffer.usePinned { pinned ->
                val status = sysctlbyname("kern.bootsessionuuid", pinned.addressOf(0), size.ptr, null, 0u)
                if (status != 0) {
                    readErrno = errno
                }
                status
            }
            if (rc != 0) {
                return@memScoped SysctlBootUuidRead.Failed(readErrno)
            }
            val count = size.value.toInt()
            check(count in 2..buffer.size) { "Invalid kern.bootsessionuuid length: $count" }
            val trimmed = if (buffer[count - 1] == 0.toByte()) count - 1 else count
            SysctlBootUuidRead.Value(buffer.decodeToString(0, trimmed).trim().lowercase())
        }
    }
}
