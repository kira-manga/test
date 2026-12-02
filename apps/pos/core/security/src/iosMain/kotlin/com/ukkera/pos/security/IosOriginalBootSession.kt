package com.ukkera.pos.security

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.darwin.mach_continuous_time
import platform.darwin.mach_timebase_info
import platform.darwin.mach_timebase_info_data_t
import platform.darwin.sysctlbyname
import platform.posix.size_tVar

/**
 * Native restart identity and monotonic sleep-inclusive elapsed time for an original iPhone/iPad
 * owner (E3-028 / #248). Neither wall-clock time nor an integer counter is used.
 *
 * The full Darwin kernel boot UUID (`kern.bootsessionuuid`) binds prior key intents;
 * `mach_continuous_time` includes sleep and is used only for invocation-local expiry.
 * Any failed observation, changed boot UUID, or backward tick permanently retires this observer.
 * Retained identity is DATA only and grants no namespace, key, history, or Master authority.
 */
@OptIn(ExperimentalForeignApi::class)
public class IosOriginalBootSession private constructor(
    private val session: SelfOwnedIosBootSessionV1,
    private val numerator: ULong,
    private val denominator: ULong,
    private var lastTicks: ULong,
) {
    private var retired: Boolean = false

    /** Retained original DATA only; currentness requires a fresh [elapsedMillis] observation. */
    public val identity: SelfOwnedIosBootSessionV1 get() = session

    public fun elapsedMillis(): Long {
        check(!retired) { "The iOS boot observer is retired" }
        return try {
            check(readBootId() == session) { "The original iOS boot session changed" }
            val ticks = mach_continuous_time()
            check(ticks >= lastTicks) { "Native continuous time moved backwards" }
            val nanos = ticksToNanosExact(ticks, numerator, denominator)
            val millis = nanos / 1_000_000uL
            check(millis <= Long.MAX_VALUE.toULong()) { "Native elapsed time exceeds capacity" }
            check(readBootId() == session) { "The original iOS boot session changed during observation" }
            lastTicks = ticks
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
            val (numer, denom) = memScoped {
                val info = alloc<mach_timebase_info_data_t>()
                check(mach_timebase_info(info.ptr) == 0) { "Native timebase observation failed" }
                val n = info.numer.toULong()
                val d = info.denom.toULong()
                check(n > 0uL && d > 0uL) { "Invalid native timebase" }
                n to d
            }
            val ticks = mach_continuous_time()
            check(readBootId() == boot) { "Native boot identity changed during observation" }
            return IosOriginalBootSession(boot, numer, denom, ticks).also { it.elapsedMillis() }
        }

        private fun ticksToNanosExact(ticks: ULong, numerator: ULong, denominator: ULong): ULong {
            val whole = ticks / denominator
            val rem = ticks % denominator
            // Guard against overflow before multiplying whole * numerator.
            check(whole <= ULong.MAX_VALUE / numerator) { "Native elapsed time overflow" }
            val partA = whole * numerator
            val partB = (rem * numerator) / denominator
            check(partA <= ULong.MAX_VALUE - partB) { "Native elapsed time overflow" }
            return partA + partB
        }

        private fun readBootId(): SelfOwnedIosBootSessionV1 = memScoped {
            val buffer = ByteArray(64)
            val size = alloc<size_tVar>()
            size.value = buffer.size.convert()
            val rc = buffer.usePinned { pinned ->
                sysctlbyname("kern.bootsessionuuid", pinned.addressOf(0), size.ptr, null, 0u)
            }
            check(rc == 0) { "Native iOS boot UUID is unavailable" }
            val count = size.value.toInt()
            // Exact canonical 36-char UUID plus NUL terminator. No truncation or integer projection.
            check(count == 37 && buffer[36] == 0.toByte()) { "Invalid native iOS boot UUID length" }
            val text = try {
                for (i in 0 until 36) {
                    check(buffer[i].toInt() in 0x20..0x7e) { "Invalid native iOS boot UUID encoding" }
                }
                buffer.decodeToString(0, 36).lowercase()
            } finally {
                buffer.fill(0)
            }
            check(SelfOwnedInstalledIdentityGrammarV2.canonicalUuid(text)) { "Invalid native iOS boot UUID" }
            SelfOwnedIosBootSessionV1(text)
        }
    }
}
