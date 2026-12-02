package com.ukkera.pos.security

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.darwin.sysctlbyname
import platform.posix.CLOCK_MONOTONIC_RAW
import platform.posix.clock_gettime_nsec_np
import platform.posix.size_tVar

/**
 * Native restart identity and monotonic sleep-inclusive elapsed time for an original iPhone/iPad
 * owner (E3-028 / #248). Neither wall-clock time nor an integer counter is used.
 *
 * The full Darwin kernel boot UUID (`kern.bootsessionuuid`) binds prior key intents;
 * `clock_gettime_nsec_np(CLOCK_MONOTONIC_RAW)` is monotonic and used only for invocation-local
 * elapsed-time checks. Any failed observation, changed boot UUID, or backward tick permanently
 * retires this observer. Retained identity is DATA only and grants no namespace, key, history,
 * or Master authority.
 */
@OptIn(ExperimentalForeignApi::class)
public class IosOriginalBootSession private constructor(
    private val session: SelfOwnedIosBootSessionV1,
    private var lastNanos: ULong,
) {
    private var retired: Boolean = false

    /** Retained original DATA only; currentness requires a fresh [elapsedMillis] observation. */
    public val identity: SelfOwnedIosBootSessionV1 get() = session

    public fun elapsedMillis(): Long {
        check(!retired) { "The iOS boot observer is retired" }
        return try {
            check(readBootId() == session) { "The original iOS boot session changed" }
            val nanos = readMonotonicNanos()
            check(nanos >= lastNanos) { "Native continuous time moved backwards" }
            val millis = nanos / 1_000_000uL
            check(millis <= Long.MAX_VALUE.toULong()) { "Native elapsed time exceeds capacity" }
            check(readBootId() == session) { "The original iOS boot session changed during observation" }
            lastNanos = nanos
            millis.toLong()
        } catch (failure: Throwable) {
            retired = true
            throw failure
        }
    }

    override fun toString(): String = "IosOriginalBootSession([REDACTED])"

    public companion object {
        public fun observe(): IosOriginalBootSession {
            val boot = readBootId()
            val nanos = readMonotonicNanos()
            check(readBootId() == boot) { "Native boot identity changed during observation" }
            return IosOriginalBootSession(boot, nanos).also { it.elapsedMillis() }
        }

        private fun readMonotonicNanos(): ULong {
            val nanos = clock_gettime_nsec_np(CLOCK_MONOTONIC_RAW.toUInt())
            check(nanos > 0uL) { "Native monotonic clock observation failed" }
            return nanos
        }

        private fun readBootId(): SelfOwnedIosBootSessionV1 = memScoped {
            val buffer = ByteArray(64)
            val size = alloc<size_tVar>()
            size.value = buffer.size.convert()
            val rc = buffer.usePinned { pinned ->
                sysctlbyname("kern.bootsessionuuid", pinned.addressOf(0), size.ptr, null, 0u)
            }
            check(rc == 0) { "Failed to read kern.bootsessionuuid" }
            val count = size.value.toInt()
            check(count in 2..buffer.size) { "Invalid kern.bootsessionuuid length: $count" }
            val trimmed = if (buffer[count - 1] == 0.toByte()) count - 1 else count
            SelfOwnedIosBootSessionV1(buffer.decodeToString(0, trimmed).trim().lowercase())
        }
    }
}
